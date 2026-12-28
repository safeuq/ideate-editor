package io.github.safeuq.ideate.client.session

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.intellij.diff.comparison.ByLineRt
import com.intellij.diff.comparison.ByWordRt
import com.intellij.diff.comparison.CancellationChecker
import com.intellij.diff.comparison.ComparisonPolicy
import com.intellij.diff.comparison.DiffTooBigException
import com.jetbrains.ide.model.popups.RdCustomDiffPreviewInfo
import com.jetbrains.ide.model.popups.RdHighlightingType
import com.jetbrains.ide.model.popups.RdHtmlPreviewInfo
import com.jetbrains.ide.model.popups.RdIntentionPreviewDiffResult
import com.jetbrains.ide.model.popups.RdIntentionPreviewInfo
import com.jetbrains.ide.model.popups.RdPopupMenuModelBase
import com.jetbrains.ide.model.popups.RdPopupMenuModelItem
import com.jetbrains.ide.model.popups.RdPopupMenuSessionParameters
import com.jetbrains.rd.ide.model.AltEnterModel
import com.jetbrains.rd.ide.model.DiffMarkerType
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.lifetime.SequentialLifetimes
import com.jetbrains.rd.util.lifetime.isAlive
import com.jetbrains.rd.util.reactive.OptProperty
import com.jetbrains.rd.util.reactive.adviseOnce
import io.github.safeuq.ideate.client.ui.component.swingText

/** What stands beside a row of Alt+Enter's list (`IntentionPreviewInfo`). */
internal sealed interface IntentionPreview {
  data object Loading : IntentionPreview

  /** `IntentionPreviewInfo.EMPTY`, or a kind Ideate doesn't know. */
  data object NoPreview : IntentionPreview

  data class Html(val html: String) : IntentionPreview

  /** `IntentionPreviewDiffResult`: the changed places, one under the other. */
  data class Code(val pieces: List<CodePiece>) : IntentionPreview {
    /** At most [maxLines] lines, the last one "..." when there were more. */
    fun shorten(maxLines: Int): List<CodePiece> {
      var length = 0
      pieces.forEachIndexed { index, piece ->
        val left = maxLines - length
        if (piece.length < left || piece.length == left && index == pieces.lastIndex) {
          length += piece.length
          return@forEachIndexed
        }
        return pieces.take(index) + piece.cutLines(left) + CodePiece("...", null, 1, emptyList())
      }
      return pieces
    }
  }
}

/**
 * `IntentionPreviewDiffResult.DiffInfo`: [length] lines of code, which start at [firstLine] of the
 * file (0-based; null: shown without numbers), with the colours of the language and of the change.
 */
internal data class CodePiece(
  val text: String,
  val firstLine: Int?,
  val length: Int,
  val highlights: List<ClientSession.RawHighlight>,
) {
  fun cutLines(length: Int): CodePiece {
    if (this.length <= length) return this
    val shorter = text.split('\n').take(length).joinToString("\n")
    return CodePiece(
      shorter,
      firstLine,
      length,
      highlights
        .filter { it.start < shorter.length }
        .map { it.copy(end = minOf(it.end, shorter.length)) },
    )
  }
}

/**
 * The previews of Alt+Enter's list (`PreviewHandler` and `IntentionPreviewPopupUpdateProcessor`):
 * asked for the selected row only, kept while the list is open. The list doesn't wait for them.
 *
 * Touched on the rd scheduler thread, but for what is read to draw.
 */
internal class IntentionPreviews(
  /** The list's. */
  private val lifetime: Lifetime,
  private val altEnter: AltEnterModel,
  private val offset: Int,
  /** The file, whose extension names the language of the code. */
  private val path: String?,
  /** "Show preview for intention actions when available" (`isShowIntentionPreview`). */
  isOn: Boolean,
  private val saveIsOn: (Boolean) -> Unit,
  private val log: (String) -> Unit,
  private val later: (Long, () -> Unit) -> Unit,
) {
  /** A row by its name; the second one of the same name has 1. */
  private data class Row(val text: String, val occurrence: Int)

  private class Menu(val model: RdPopupMenuModelBase?, val items: List<RdPopupMenuModelItem>)

  var isOn by mutableStateOf(isOn)
    private set

  /** What the box shows; null: there is no box. */
  var shown by mutableStateOf<IntentionPreview?>(IntentionPreview.Loading)
    private set

  /** `justActivated`: the next row says it when it has no preview. */
  private var isJustSwitchedOn = false

  private var selected: Row? = null
  private val answers = mutableMapOf<Row, IntentionPreview>()
  private val requests = SequentialLifetimes(lifetime)

  /** The rows with their ids: the popup's own rows can't all be asked for a preview. */
  private val menu by lazy { OptProperty<Menu>().also(::open) }

  private fun open(opened: OptProperty<Menu>) {
    altEnter.altEnterPopup.start(lifetime, RdPopupMenuSessionParameters(offset)).result.advise(
      lifetime,
    ) { result ->
      val model = runCatching { result.unwrap() }.getOrNull() as? RdPopupMenuModelBase
      if (model == null) {
        log("Intention previews: no list")
        return@advise opened.set(Menu(null, emptyList()))
      }
      model.items.adviseOnce(lifetime) { items ->
        opened.set(Menu(model, items.value.filterNot { it.isSeparator }))
      }
    }
  }

  /** [row] of [rows] is the selected one now. */
  fun select(rows: List<PopupRow>, row: PopupRow) {
    val occurrence = rows.takeWhile { it !== row }.count { it.text == row.text }
    selected = Row(row.text, occurrence)
    ask()
  }

  /** F1 (`PreviewHandler.maybeShowPreview`): kept for the next lists too. */
  fun toggle() {
    val show = !isOn || shown == null
    isOn = show
    saveIsOn(show)
    if (show) {
      isJustSwitchedOn = true
      shown = IntentionPreview.Loading
      ask()
    } else requests.terminateCurrent()
  }

  private fun ask() {
    // The answer for the row before is late now.
    val request = requests.next()
    val row = selected ?: return
    if (!isOn) return
    answers[row]?.let {
      return show(it)
    }
    // The arrow keys may only pass the row.
    later(REST_MS) {
      if (!request.isAlive) return@later
      menu.adviseOnce(request) { menu ->
        val item = menu.items.filter { nameOf(it) == row.text }.getOrNull(row.occurrence)
        if (menu.model == null || item == null) return@adviseOnce answered(row, null)
        menu.model.previewItem.start(request, item.itemId).result.advise(request) { result ->
          val answer = runCatching { result.unwrap() }
          // Never the preview itself: it is the user's code.
          answer.exceptionOrNull()?.let { log("Intention preview failed: ${it::class.simpleName}") }
          answered(row, answer.getOrNull())
        }
      }
    }
  }

  private fun answered(row: Row, info: RdIntentionPreviewInfo?) {
    val preview = previewOf(info, path) ?: IntentionPreview.NoPreview
    answers[row] = preview
    show(preview)
  }

  private fun show(preview: IntentionPreview) {
    shown = preview.takeIf { it != IntentionPreview.NoPreview || isJustSwitchedOn }
    isJustSwitchedOn = false
  }

  private fun nameOf(item: RdPopupMenuModelItem) =
    swingText(item.text?.parts.orEmpty().joinToString("") { it.text }).text

  companion object {
    /** IntelliJ asks at once and gives the question up; it has no network in between. */
    private const val REST_MS = 100L

    /**
     * Null: no preview.
     *
     * shortcut: previews of several files and the framed ones (`RdMultiFileDiffPreviewInfo`,
     * `RdModernPreviewInfo`, `RdDiffPreviewInfo`) show nothing, add one when a backend sends it.
     */
    fun previewOf(info: RdIntentionPreviewInfo?, path: String?): IntentionPreview? =
      when (info) {
        is RdHtmlPreviewInfo -> IntentionPreview.Html(info.html)
        is RdCustomDiffPreviewInfo ->
          codeOf(changedPieces(info.originalText, info.modifiedText, info.lineNumbers, path))
        is RdIntentionPreviewDiffResult ->
          codeOf(
            info.diffs.map { diff ->
              val marks = diff.fragments.map { Mark(typeOf(it.type), it.start, it.end) }
              piece(diff.fileText, diff.startLine, diff.length, marks, path)
            },
          )
        else -> null
      }

    private fun codeOf(pieces: List<CodePiece>) =
      pieces.takeIf { it.isNotEmpty() }?.let { IntentionPreview.Code(it) }
  }
}

private fun typeOf(type: RdHighlightingType) =
  when (type) {
    RdHighlightingType.ADDED -> DiffMarkerType.INSERTED
    RdHighlightingType.UPDATED -> DiffMarkerType.MODIFIED
    RdHighlightingType.DELETED -> DiffMarkerType.DELETED
  }

/** `IntentionPreviewDiffResult.Fragment`. */
private data class Mark(val type: DiffMarkerType, val start: Int, val end: Int)

private fun piece(text: String, line: Int, length: Int, marks: List<Mark>, path: String?) =
  CodePiece(
    text,
    line.takeIf { it >= 0 },
    length,
    syntaxColours(path, text) +
      marks.mapIndexed { index, mark ->
        ClientSession.RawHighlight(
          id = -1L - index,
          start = mark.start,
          end = mark.end,
          layer = 1,
          keyChains = emptyList(),
          gutterIconPaths = emptyList(),
          info = null,
          thinErrorStripeMark = false,
          modelName = "",
          diffMark = DiffMark(mark.type, block = false),
        )
      },
  )

private fun compareWords(old: String, new: String): List<Pair<IntRange, IntRange>> {
  fun compare(policy: ComparisonPolicy) =
    ByWordRt.compare(old, new, policy, CancellationChecker.EMPTY)
  return compare(ComparisonPolicy.IGNORE_WHITESPACES)
    .ifEmpty { compare(ComparisonPolicy.DEFAULT) }
    .map { (it.startOffset1..<it.endOffset1) to (it.startOffset2..<it.endOffset2) }
}

private fun compareLines(old: String, new: String): List<DiffChange> {
  fun compare(policy: ComparisonPolicy) =
    ByLineRt.compare(old.split('\n'), new.split('\n'), policy, CancellationChecker.EMPTY)
      .iterateChanges()
      .map { DiffChange(it.start1, it.end1, it.start2, it.end2) }
  return compare(ComparisonPolicy.TRIM_WHITESPACES).ifEmpty { compare(ComparisonPolicy.DEFAULT) }
}

/** `IntentionPreviewDiffResult.squash`: changes with one line between them are one. */
private fun squash(changes: List<DiffChange>): List<DiffChange> {
  val result = mutableListOf<DiffChange>()
  var previous: DiffChange? = null
  for (change in changes) {
    if (
      previous != null && change.start1 - previous.end1 == 1 && change.start2 - previous.end2 == 1
    ) {
      val merged = result.removeLast()
      result += DiffChange(merged.start1, change.end1, merged.start2, change.end2)
    } else result += change
    previous = change
  }
  return result
}

/**
 * `IntentionPreviewDiffResult.create`: the places where [new] differs from [old], each as its new
 * lines, or the old ones where something only goes. Texts too different to compare give none.
 */
internal fun changedPieces(
  old: String,
  new: String,
  hasLineNumbers: Boolean,
  path: String?,
): List<CodePiece> =
  try {
    squash(compareLines(old, new)).mapNotNull { changedPiece(old, new, it, hasLineNumbers, path) }
  } catch (_: DiffTooBigException) {
    emptyList()
  }

private fun changedPiece(
  old: String,
  new: String,
  change: DiffChange,
  hasLineNumbers: Boolean,
  path: String?,
): CodePiece? {
  fun lines(text: String, first: Int, end: Int): String {
    val starts = DocumentLines.of(text).starts
    fun offset(line: Int) = starts.getOrElse(line) { text.length }
    return text.substring(offset(first), offset(end)).trim('\n').trimIndent()
  }
  val oldText = lines(old, change.start1, change.end1)
  val newText = lines(new, change.start2, change.end2)
  val oldLength = change.end1 - change.start1
  val newLength = change.end2 - change.start2
  val firstLine = if (hasLineNumbers) change.start1 else -1
  fun onOld(marks: List<Mark>) = piece(oldText, firstLine, oldLength, marks, path)
  fun onNew(marks: List<Mark>) = piece(newText, firstLine, newLength, marks, path)
  if (newText.isBlank())
    return if (oldText.isBlank()) null
    else onOld(listOf(Mark(DiffMarkerType.DELETED, 0, oldText.length)))
  if ((oldLength != 1 || newLength != 1) && newText !in oldText) return onNew(emptyList())
  val words = compareWords(oldText, newText)
  return when {
    words.all { (_, after) -> after.isEmpty() } ->
      onOld(
        words.map { (before, _) -> Mark(DiffMarkerType.DELETED, before.first, before.last + 1) },
      )
    words.any { (_, after) -> after.isEmpty() } ->
      onNew(
        listOf(
          Mark(DiffMarkerType.MODIFIED, words.first().second.first, words.last().second.last + 1),
        ),
      )
    else ->
      onNew(
        words.map { (before, after) ->
          val type = if (before.isEmpty()) DiffMarkerType.INSERTED else DiffMarkerType.MODIFIED
          Mark(type, after.first, after.last + 1)
        },
      )
  }
}
