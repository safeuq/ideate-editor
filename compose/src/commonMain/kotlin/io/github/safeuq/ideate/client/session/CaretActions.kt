package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdCaretId
import kotlin.math.abs

/** `editor.max.caret.count`. */
internal const val MAX_CARETS = 1000

/**
 * The actions that add and remove carets, which JetBrains Client runs itself
 * (`ActionRemoteBehaviorSpecification.Frontend`); one for each editor.
 */
internal class CaretActions(private val tooManyCarets: () -> Unit = {}) {
  /** What the last of these actions left. */
  private data class Last(
    val text: String,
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
   * [repeated]: the action before was one of [SELECT_ACTIONS] (`isRepeatedActionInvocation`).
   */
  fun run(
    actionId: String,
    offset: Int,
    text: String,
    carets: List<EditorCaret>,
    primary: EditorCaret,
    newest: Long,
    repeated: Boolean,
  ): List<EditorCaret> {
    val before = last?.takeIf { repeated && it.text == text }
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
          isFull(carets) || carets.any { it.overlaps(added) } -> carets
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
        last = Last(text, before?.wholeWords == true, notFound = false)
        after
      }
      "SelectNextOccurrence" -> {
        var wholeWords = before?.wholeWords == true
        var notFound = false
        val after =
          if (!primary.hasSelection) {
            val word = wordAt(text, primary.offset) ?: return carets
            wholeWords = true
            carets - primary + primary.selecting(word)
          } else {
            val fromTop = before?.notFound == true
            val start = if (fromTop) 0 else primary.selectionEnd
            val found = nextOccurrence(text, primary, start, wholeWords)
            val added = found?.let {
              new(1, minOf(it.first + primary.shift, it.last + 1), it.first, it.last + 1)
            }
            val adds = added != null && !isFull(carets) && carets.none { it.overlaps(added) }
            notFound = added == null || (!adds && fromTop)
            if (added != null && adds) carets + added else carets
          }
        last = Last(text, wholeWords, notFound)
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
      "EditorAddCaretPerSelectedLine" -> perSelectedLine(text, oldestFirst, newest)
      else -> error("Not a caret action: $actionId")
    }
  }

  /**
   * `AddCaretPerSelectedLineAction`: instead of each caret one at the end of every line it selects.
   * The first line's is the primary one when the caret stood where its selection starts, else the
   * last line's; the numbers follow from that.
   */
  private fun perSelectedLine(
    text: String,
    oldestFirst: List<EditorCaret>,
    newest: Long,
  ): List<EditorCaret> {
    fun lineEnd(offset: Int) = text.indexOf('\n', offset).let { if (it < 0) text.length else it }
    val after = oldestFirst.toMutableList()
    for (caret in oldestFirst.sortedBy { it.selectionStart }) {
      // A selection that ends where a line starts doesn't take that line.
      val endsBeforeLine = caret.hasSelection && text[caret.selectionEnd - 1] == '\n'
      val end = if (endsBeforeLine) caret.selectionEnd - 1 else caret.selectionEnd
      val lineEnds =
        generateSequence(lineEnd(caret.selectionStart)) { if (it < end) lineEnd(it + 1) else null }
          .take(MAX_CARETS + 1)
          .toList()
      if (after.size - 1 + lineEnds.size > MAX_CARETS) {
        tooManyCarets()
        continue
      }
      after -= caret
      for (offset in lineEnds) {
        val added = EditorCaret(caret.id, offset)
        if (after.any { it.overlaps(added) }) continue
        after.add(if (caret.offset == caret.selectionStart) 0 else after.size, added)
      }
    }
    return after.mapIndexed { index, caret -> caret.copy(id = RdCaretId(true, newest + index + 1)) }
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
    if (ranges.size > MAX_CARETS) tooManyCarets()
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
      if (places.size > MAX_CARETS) tooManyCarets()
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
      if (isFull(after)) break
      val added = clone(caret, RdCaretId(true, number + 1)) ?: continue
      if (after.any { it.overlaps(added) }) continue
      after += added
      levels[added.id] = if (above) level - 1 else level + 1
      number++
    }
    return after
  }

  /** `EditorUtil.checkMaxCarets`. */
  private fun isFull(carets: List<EditorCaret>): Boolean {
    if (carets.size < MAX_CARETS) return false
    tooManyCarets()
    return true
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

  companion object {
    /** `SelectOccurrencesActionHandler.SELECT_ACTIONS`. */
    val SELECT_ACTIONS =
      setOf(
        "SelectNextOccurrence",
        "UnselectPreviousOccurrence",
        "FindNext",
        "FindPrevious",
      )
  }
}
