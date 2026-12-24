package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdCaretId
import kotlin.math.abs

/** `editor.max.caret.count`. shortcut: over it nothing happens, without the client's message. */
internal const val MAX_CARETS = 1000

/**
 * The actions that add and remove carets, which JetBrains Client runs itself
 * (`ActionRemoteBehaviorSpecification.Frontend`); one for each editor.
 */
internal class CaretActions {
  /**
   * What the last of these actions left (`isRepeatedActionInvocation`). shortcut: Find Next and
   * Find Previous between two of them end it, which the client's don't.
   */
  private data class Last(
    val text: String,
    val carets: List<EditorCaret>,
    val wholeWords: Boolean,
    val notFound: Boolean,
  )

  private var last: Last? = null

  /** Whether the last action looked for one more occurrence and found none after the caret. */
  val notFound
    get() = last?.notFound == true

  /**
   * [carets] after [actionId]; the newest is the primary one, before and after. [offset] is where
   * the mouse was clicked and [newest] the highest number an own caret of this editor ever had.
   */
  fun run(
    actionId: String,
    offset: Int,
    text: String,
    carets: List<EditorCaret>,
    primary: EditorCaret,
    newest: Long,
  ): List<EditorCaret> {
    val repeated = last?.takeIf { it.text == text && it.carets == carets }
    last = null
    fun new(number: Int, offset: Int, start: Int = offset, end: Int = offset) =
      EditorCaret(RdCaretId(true, newest + number), offset, start, end)
    val oldestFirst = carets.sortedBy { it.id.number }
    return when (actionId) {
      // EditorImpl.processMousePressed, toggleCaret.
      "EditorAddOrRemoveCaret" -> {
        val there = carets.find { it.offset == offset }
        val added = new(1, offset)
        when {
          there != null -> if (carets.size > 1) carets - there else carets
          carets.size >= MAX_CARETS || carets.any { it.overlaps(added) } -> carets
          else -> carets + added
        }
      }
      // EscapeAction: the oldest caret stays.
      "EditorEscape" -> listOf(oldestFirst.first().withoutSelection())
      // SwapSelectionBoundariesAction, for each caret.
      "EditorSwapSelectionBoundaries" ->
        carets.map {
          it.copy(
            offset = if (it.offset == it.selectionStart) it.selectionEnd else it.selectionStart,
            past = it.anchorPast,
            anchorPast = it.past,
          )
        }
      "UnselectPreviousOccurrence" -> {
        val after = if (carets.size > 1) carets - primary else listOf(primary.withoutSelection())
        last = Last(text, after, repeated?.wholeWords == true, notFound = false)
        after
      }
      "SelectNextOccurrence" -> {
        var wholeWords = repeated?.wholeWords == true
        var notFound = false
        val after =
          if (!primary.hasSelection) {
            val word = wordAt(text, primary.offset) ?: return carets
            wholeWords = true
            carets - primary + primary.selecting(word)
          } else {
            val fromTop = repeated?.notFound == true
            val start = if (fromTop) 0 else primary.selectionEnd
            val found = nextOccurrence(text, primary, start, wholeWords)
            val added = found?.let {
              new(1, minOf(it.first + primary.shift, it.last + 1), it.first, it.last + 1)
            }
            val adds =
              added != null && carets.size < MAX_CARETS && carets.none { it.overlaps(added) }
            notFound = added == null || (!adds && fromTop)
            if (added != null && adds) carets + added else carets
          }
        last = Last(text, after.sortedBy { it.offset }, wholeWords, notFound)
        after
      }
      "SelectAllOccurrences" -> {
        val word = if (primary.hasSelection) null else wordAt(text, primary.offset)
        val selected = word?.let { primary.selecting(it) } ?: primary
        if (!selected.hasSelection) return carets
        val found =
          generateSequence(nextOccurrence(text, selected, 0, word != null)) {
              nextOccurrence(text, selected, it.last + 1, word != null)
            }
            .take(MAX_CARETS + 1)
            .toList()
        selecting(found, selected.shift, carets, newest)
      }
      else -> error("Not a caret action: $actionId")
    }
  }

  /**
   * A caret for each of [ranges], with it selected and [shift] into it; null: at its end
   * (`FindUtil.selectSearchResultsInEditor`). As `CaretModelImpl.setCaretsAndSelections` does it:
   * first the carets there are, oldest first, then new ones.
   */
  fun selecting(
    ranges: List<IntRange>,
    shift: Int?,
    carets: List<EditorCaret>,
    newest: Long,
  ): List<EditorCaret> {
    if (ranges.isEmpty() || ranges.size > MAX_CARETS) return carets
    val ids = ids(carets, newest)
    return ranges.mapIndexed { index, range ->
      val end = range.last + 1
      EditorCaret(
        ids(index),
        if (shift == null) end else minOf(range.first + shift, end),
        range.first,
        end,
      )
    }
  }

  /** The carets at [places], the last one the primary: `CaretModelImpl.setCaretsAndSelections`. */
  fun placing(places: List<CaretPlace>, carets: List<EditorCaret>, newest: Long) =
    ids(carets, newest).let { ids ->
      places.take(MAX_CARETS).mapIndexed { index, (offset, anchor, past, anchorPast) ->
        EditorCaret(
          ids(index),
          offset,
          minOf(offset, anchor),
          maxOf(offset, anchor),
          past,
          anchorPast,
        )
      }
    }

  /** How often each caret was cloned from one that was there before: above negative. */
  private val levels = mutableMapOf<RdCaretId, Int>()

  /**
   * ⇧↑ and ⇧↓ in column selection mode (`CloneCaretActionHandler.doExecute`): one more caret above
   * or below the outermost ones, or those taken away again. [repeated]: the action before was one
   * of its `OUR_ACTIONS`; without it every caret starts anew. [clone] gives the caret on the next
   * line, null outside the text.
   */
  fun cloning(
    above: Boolean,
    repeated: Boolean,
    carets: List<EditorCaret>,
    newest: Long,
    clone: (EditorCaret, RdCaretId) -> EditorCaret?,
  ): List<EditorCaret> {
    if (!repeated) levels.clear()
    val level = carets.map { levels[it.id] ?: 0 }.maxBy(::abs)
    val outermost = carets.filter { abs(levels[it.id] ?: 0) == abs(level) }
    if (if (above) level > 0 else level < 0) return carets - outermost.toSet()
    val after = carets.toMutableList()
    var number = newest
    for (caret in outermost) {
      if (after.size >= MAX_CARETS) break
      val added = clone(caret, RdCaretId(true, number + 1)) ?: continue
      if (after.any { it.overlaps(added) }) continue
      after += added
      levels[added.id] = if (above) level - 1 else level + 1
      number++
    }
    return after
  }

  /** The ids of [carets], oldest first, then new ones. */
  private fun ids(carets: List<EditorCaret>, newest: Long): (index: Int) -> RdCaretId {
    val ids = carets.map { it.id }.sortedBy { it.number }
    return { ids.getOrNull(it) ?: RdCaretId(true, newest + it - ids.size + 1) }
  }

  private val EditorCaret.shift
    get() = offset - selectionStart

  private fun EditorCaret.withoutSelection() = EditorCaret(id, offset, past = past)

  private fun EditorCaret.selecting(range: IntRange) =
    copy(selectionStart = range.first, selectionEnd = range.last + 1)

  private fun isWordPart(text: String, index: Int) =
    index in text.indices && Character.isJavaIdentifierPart(text[index])

  /** `SelectWordUtil.getWordSelectionRange` with `JAVA_IDENTIFIER_PART_CONDITION`. */
  private fun wordAt(text: String, caret: Int): IntRange? {
    val inside = if (!isWordPart(text, caret) && isWordPart(text, caret - 1)) caret - 1 else caret
    if (!isWordPart(text, inside)) return null
    var start = inside
    while (isWordPart(text, start - 1)) start--
    var end = inside
    while (isWordPart(text, end + 1)) end++
    return start..end
  }

  /** `FindManager.findString` for what [caret] selects, case-sensitive, from [from] on. */
  private fun nextOccurrence(
    text: String,
    caret: EditorCaret,
    from: Int,
    wholeWords: Boolean,
  ): IntRange? {
    val wanted = text.substring(caret.selectionStart, caret.selectionEnd)
    return generateSequence(text.indexOf(wanted, from)) { text.indexOf(wanted, it + 1) }
      .takeWhile { it >= 0 }
      .firstOrNull {
        !wholeWords || (!isWordPart(text, it - 1) && !isWordPart(text, it + wanted.length))
      }
      ?.let { it until it + wanted.length }
  }
}
