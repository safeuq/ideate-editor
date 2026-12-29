package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jetbrains.rd.ide.model.RdCaretId
import io.github.safeuq.ideate.client.session.EditorCaret
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.VisualLines
import kotlin.math.roundToInt

/**
 * Where a move takes one caret. [keptX] is the x the next Up or Down aims at when the row reached
 * is too short for it (px, see [RowGeometry]); null for the place the caret then stands at. With
 * [beforeWrap] the caret stands at the end of the row that a soft wrap at [offset] ends, else at
 * the start of the next one. [hintsPassed]: how many of the inline hints at [offset] it stands
 * behind; null for the place its offset alone gives. In column selection mode it can stand [past]
 * columns behind the end of the line.
 */
internal data class CaretMove(
  val offset: Int,
  val keptX: Float? = null,
  val beforeWrap: Boolean = false,
  val hintsPassed: Int? = null,
  val past: Int = 0,
)

/**
 * Where the columns of a visual row stand: px from the text area's left edge, with the row's hints
 * and the indent of a row after a soft wrap (`EditorCoordinateMapper.visualPositionToXY` and
 * `xyToVisualPosition`). Without arguments every column is 1 px wide and there are no hints.
 */
internal class RowGeometry(
  val caretX: (row: Int, column: Int, hintsPassed: Int?) -> Float = { _, column, _ ->
    column.toFloat()
  },
  val columnAt: (row: Int, x: Float) -> Int = { _, x -> x.roundToInt() },
  /** [CaretMove.hintsPassed] of a caret put at an x of a row, in its column. */
  val hintsPassed: (row: Int, column: Int, x: Float) -> Int? = { _, _, _ -> null },
)

/**
 * The x each caret keeps while it goes up and down (`CaretImpl.myDesiredX`), which carets stand
 * before a soft wrap, and on which side of the inline hints at its offset each one stands
 * (`CaretImpl.myVisualColumnAdjustment`). All hold only as long as the caret stands where that move
 * left it: typing, a click or the backend sets `myDesiredX` back to -1.
 */
internal class KeptColumns {
  private val xs = mutableMapOf<RdCaretId, Pair<Int, Float>>()
  /** The offset of the wrap each caret stands before. Drawn, so changes are seen. */
  private val beforeWrap = mutableStateMapOf<RdCaretId, Int>()

  /**
   * [CaretMove.hintsPassed] by offset, for the place of each caret and the one before it: that is
   * drawn until the session has the new one.
   */
  private val hintsPassed = mutableStateMapOf<RdCaretId, Map<Int, Int>>()

  /**
   * Where a caret was just added, and the newest caret until then: the session gives the new one
   * its id, a higher number.
   */
  private var added by mutableStateOf<Pair<CaretMove, Long>?>(null)

  /** Changes with every caret that changes its side of a wrap or a hint. */
  val sides: Any
    get() = Triple(beforeWrap.toMap(), hintsPassed.toMap(), added)

  fun isBeforeWrap(caret: EditorCaret) =
    beforeWrap[caret.id] == caret.offset || justAdded(caret)?.beforeWrap == true

  /** [EditorFile.typedAt] of the file drawn. */
  var typedAt: Set<Int> = emptySet()

  /** [CaretMove.hintsPassed] of [caret]. */
  fun hintsPassed(caret: EditorCaret): Int? =
    hintsPassed[caret.id]?.get(caret.offset)
      ?: justAdded(caret)?.hintsPassed
      ?: 0.takeIf { caret.offset in typedAt }

  /** The place [caret] was just added at; null for every other caret. */
  private fun justAdded(caret: EditorCaret) = added?.let { (move, newest) ->
    move.takeIf { caret.offset == it.offset && caret.id.number > newest }
  }

  /**
   * A caret is being added to [carets] where [move] says: `CaretModel.addCaret` takes the visual
   * position clicked, which tells the sides apart.
   */
  fun adding(move: CaretMove, carets: List<EditorCaret>) {
    settle(carets)
    added = move to carets.maxOf { it.id.number }
  }

  /** Keeps the place of the caret just added by its id, now that it is one of [carets]. */
  fun settle(carets: List<EditorCaret>) {
    for (caret in carets) justAdded(caret)?.let { moved(caret.id, caret.offset, it) }
    added = null
  }

  fun rowOf(caret: EditorCaret, visual: VisualLines) =
    visual.visualRowOf(caret.offset, isBeforeWrap(caret))

  /** The x [caret] aims at. */
  fun of(caret: EditorCaret, visual: VisualLines, geometry: RowGeometry): Float =
    xs[caret.id]?.takeIf { it.first == caret.offset }?.second
      ?: rowOf(caret, visual).let {
        geometry.caretX(it, visual.columnOf(it, caret.offset), hintsPassed(caret))
      }

  /** The caret [id] goes to [offset], as [move] says. */
  fun moved(id: RdCaretId, offset: Int, move: CaretMove) {
    if (move.keptX == null) xs -= id else xs[id] = offset to move.keptX
    // A caret that leaves the wrap keeps its entry: the old place is drawn until the session has
    // the new one.
    if (move.beforeWrap) beforeWrap[id] = offset else if (beforeWrap[id] == offset) beforeWrap -= id
    val last = hintsPassed[id].orEmpty().entries.lastOrNull { it.key != offset }?.toPair()
    val places = listOfNotNull(last, move.hintsPassed?.let { offset to it }).toMap()
    if (places.isEmpty()) hintsPassed -= id else hintsPassed[id] = places
  }
}

/** The carets that a move by [actions] moves: only the primary one in an editor for one caret. */
internal fun EditorFile.movedCarets(actions: EditorActions): List<EditorCaret> =
  if (actions.moveCarets == null) listOf(primaryCaret) else carets

/**
 * Where the carets are once every move sent so far is done. The file the view draws follows a
 * moment later, and a second quick press of a key must start where the first one ends. Every file
 * drawn goes through [latest] too: a move that was drawn is no longer on its way, also when the
 * caret goes back to where it was before.
 */
internal class SentMoves {
  private var text = ""
  private val steps = mutableListOf<List<EditorCaret>>()

  /** The carets to move, when the file drawn has [shown] in [shownText]. */
  fun latest(shown: List<EditorCaret>, shownText: String): List<EditorCaret> {
    val reached = if (shownText == text) steps.lastIndexOf(shown) else -1
    if (reached < 0) {
      // The carets went elsewhere by something other than these moves.
      text = shownText
      steps.clear()
      steps += shown
    } else steps.subList(0, reached).clear()
    return steps.last()
  }

  fun sent(carets: List<EditorCaret>) {
    steps += carets
  }

  fun clear() = steps.clear()
}

/**
 * The column Home moves the caret to on a logical line, as IntelliJ's `moveCaretToLineStart` does
 * (`EditorActionUtil.java`:440-488; no soft wrap and no fold before the caret here): with Smart
 * Home off (`SMART_HOME`, `EditorSettingsExternalizable.java`:99) column 0; at column 0 the smart
 * indent column ([findSmartIndentColumn], `EditorActionUtil.java`:546-554) — the first non-space
 * column of this line, of the line above, and so on up; otherwise the first non-space column of
 * this line when it is before the caret, else 0. Non-space means not `' '`, `'\t'`, `'\n'` or
 * `'\r'` ([findFirstNonSpaceOffsetInRange], `EditorActionUtil.java`:582-590).
 *
 * The column is clamped to this line's length: without virtual space the caret cannot go past the
 * end of a blank line (IntelliJ's own step, not part of `moveCaretToLineStart`).
 */
internal fun homeColumn(
  lineText: (Int) -> String,
  line: Int,
  caretColumn: Int,
  smartHome: Boolean,
): Int {
  if (!smartHome) return 0
  val text = lineText(line)
  val column =
    if (caretColumn == 0) {
      var searchLine = line
      var found = -1
      while (searchLine >= 0 && found < 0) {
        found = firstNonSpaceColumn(lineText(searchLine))
        searchLine--
      }
      if (found < 0) 0 else found
    } else {
      val firstNonSpace = firstNonSpaceColumn(text)
      if (firstNonSpace in 0 until caretColumn) firstNonSpace else 0
    }
  return minOf(column, text.length)
}

/**
 * The first column of `text` that is not `' '`, `'\t'`, `'\n'` or `'\r'`, -1 when the line has none
 * (`findFirstNonSpaceOffsetInRange`, `EditorActionUtil.java`:582-590).
 */
private fun firstNonSpaceColumn(text: String): Int {
  for (column in text.indices) {
    val character = text[column]
    if (character != ' ' && character != '\t' && character != '\n' && character != '\r')
      return column
  }
  return -1
}

/**
 * The offset End moves the caret to, as IntelliJ's `moveCaretToLineEnd(editor, isWithSelection,
 * ignoreTrailingWhitespace)` does (`EditorActionUtil.java`:604-660): `newOffset` starts at the
 * row's end and walks back over `' '` and `'\t'` only, not below the line's start (:636-645); the
 * caret goes to the row's end when there is no trailing whitespace, it is already at `newOffset`,
 * or the action does not ignore trailing whitespace, and to `newOffset` otherwise (:647-658).
 * `LineEndAction.java`:22 and `LineEndWithSelectionAction.java`:30 both pass `!(editor instanceof
 * TextComponentEditor)`, true for a real editor.
 */
internal fun endOffset(
  text: String,
  rowEnd: Int,
  lineStart: Int,
  caret: Int,
  ignoreTrailingWhitespace: Boolean = true,
): Int {
  var newOffset = rowEnd
  var index = rowEnd - 1
  while (index >= lineStart && (text[index] == ' ' || text[index] == '\t')) {
    newOffset = index
    index--
  }
  return if (newOffset == rowEnd || newOffset == caret || !ignoreTrailingWhitespace) rowEnd
  else newOffset
}

/**
 * Where EditorSwapSelectionBoundaries moves the caret, as `SwapSelectionBoundariesAction.Handler`
 * does: with no selection — [selectionStart] equal to [selectionEnd] — nothing happens and the
 * result is null; otherwise the caret goes to the other end of the selection — the end when it sits
 * at the start, the start otherwise — while the selection itself stays the same and only the end
 * holding the caret changes.
 */
internal fun swappedCaret(caret: Int, selectionStart: Int, selectionEnd: Int): Int? {
  val low = minOf(selectionStart, selectionEnd)
  val high = maxOf(selectionStart, selectionEnd)
  if (low == high) return null
  return if (caret == low) high else low
}

/**
 * What Escape gives the caret, as `EscapeAction` does it (`EscapeAction.java`:27-57): with a
 * selection the caret stays where it is and the selection drops (`removeSelection()`, :27-39), and
 * a sticky selection would also end in the same method; Ideate has none. null without a selection —
 * `isEnabledForCaret` (:48-57) is false there and the key goes on to the next Escape handler, which
 * in Ideate means `performEditorAction` returns false.
 */
internal fun escapeCaret(caret: Int, selectionStart: Int, selectionEnd: Int): Int? {
  if (selectionStart == selectionEnd) return null
  return caret
}

/**
 * End in a view with soft wraps (`EditorActionUtil.moveCaretToLineEnd`): the end of the caret's
 * [row], and from there the end of the line's last row.
 */
internal fun lineEndMove(
  visual: VisualLines,
  text: String,
  lineStartOf: (offset: Int) -> Int,
  row: Int,
  caret: Int,
): CaretMove {
  val target =
    if (visual.isBeforeWrap(row, caret)) visual.lastRowOfLine(visual.lineOfRow(row)) else row
  val end = visual.row(target).end
  val rowStart = visual.row(target).start
  val offset = endOffset(text, end, maxOf(lineStartOf(end), rowStart), caret)
  // Only spaces since a wrap: they stay.
  val isBlank = offset == rowStart && visual.row(target).wrap != null
  return (if (isBlank) end else offset).let {
    CaretMove(it, beforeWrap = visual.isBeforeWrap(target, it))
  }
}

/**
 * One step to the side (`CaretImpl.moveCaretRelatively`). At a soft wrap the caret first changes
 * its side, at the same offset: the end of a row and the start of the next are two places. Each
 * inline hint is a column of its own, so there is a place before and behind each of the [hintsAt]
 * an offset; the caret stands behind [passed] of them.
 */
internal fun sideMove(
  visual: VisualLines,
  caret: Int,
  beforeWrap: Boolean,
  right: Boolean,
  passed: Int = 0,
  hintsAt: (offset: Int) -> Int = { 0 },
): CaretMove {
  fun isWrap(offset: Int) =
    offset > 0 && visual.isBeforeWrap(visual.visualRowOf(offset, true), offset)
  fun behind(offset: Int, passed: Int) = passed.takeIf { hintsAt(offset) > 0 }
  return when {
    right && beforeWrap && isWrap(caret) -> CaretMove(caret, hintsPassed = behind(caret, 0))
    right && passed < hintsAt(caret) -> CaretMove(caret, hintsPassed = passed + 1)
    right ->
      CaretMove(caret + 1, beforeWrap = isWrap(caret + 1), hintsPassed = behind(caret + 1, 0))
    !beforeWrap && passed > 0 -> CaretMove(caret, hintsPassed = passed - 1)
    !beforeWrap && isWrap(caret) -> CaretMove(caret, beforeWrap = true)
    else -> CaretMove(caret - 1, hintsPassed = behind(caret - 1, hintsAt(caret - 1)))
  }
}

/**
 * [sideMove] with Shift: it goes past hints and one character at once, and the hints at the new
 * place are outside the selection (`CaretImpl.moveCaretRelatively` with `withSelection`).
 */
internal fun sideMoveSelecting(
  visual: VisualLines,
  caret: EditorCaret,
  beforeWrap: Boolean,
  right: Boolean,
  hintsAt: (offset: Int) -> Int,
): CaretMove {
  val here = hintsAt(caret.offset)
  val move = sideMove(visual, caret.offset, beforeWrap, right, if (right) here else 0, hintsAt)
  if (hintsAt(move.offset) == 0) return move
  // The selection's end stands before the hints at its offset, its start behind them.
  val hasSelection = caret.selectionStart < caret.selectionEnd
  val isEnd = if (hasSelection) caret.offset == caret.selectionEnd else right
  return move.copy(hintsPassed = if (isEnd) 0 else hintsAt(move.offset))
}

/**
 * Where Left and Right move the caret with a selection, as `MoveCaretLeftOrRightHandler.doExecute`
 * does (`MoveCaretLeftOrRightHandler.java`:32-67): with a selection and the caret inside it,
 * endpoints included (:37-48), the caret drops the selection and goes to the selection's end for
 * right and its start for left; otherwise null, and it steps one character (:67, [sideMove]).
 */
internal fun leftRightTarget(
  caret: Int,
  selectionStart: Int,
  selectionEnd: Int,
  right: Boolean,
): Int? {
  val low = minOf(selectionStart, selectionEnd)
  val high = maxOf(selectionStart, selectionEnd)
  return if (low != high && caret in low..high) if (right) high else low else null
}

/**
 * The offset Up and Down start from with a selection, as `MoveCaretUpOrDownHandler.doExecute` does
 * (`MoveCaretUpOrDownHandler.java`:23-33): the caret first goes to the selection's end for down and
 * its start for up — whichever way the selection was made — and then moves one line from there;
 * without a selection it stays where it is.
 */
internal fun upDownOrigin(
  caret: Int,
  selectionStart: Int,
  selectionEnd: Int,
  down: Boolean,
): Int {
  if (selectionStart == selectionEnd) return caret
  return if (down) maxOf(selectionStart, selectionEnd) else minOf(selectionStart, selectionEnd)
}

/**
 * Where the plain Up and Down arrows go and the column they keep, exactly what EditorView's
 * `arrowWithSelection` did: from the caret's row without a selection, or from the [upDownOrigin]'s
 * row with one (its column then becomes the kept one); one row up or down via
 * [VisualLines.offsetAt], which clamps a column past the row's end to that end. On the first row up
 * the target is 0 and on the last row down `textLength`, and the kept column is the column of that
 * target, as `moveTo`'s `keepColumn = false` branch sets it
 * (`currentVisual.columnOf(currentVisual.visualRowOf(target), target)`).
 */
internal fun verticalArrowTarget(
  visual: VisualLines,
  textLength: Int,
  caret: Int,
  selectionStart: Int,
  selectionEnd: Int,
  preferredX: Float,
  upward: Boolean,
  beforeWrap: Boolean = false,
  geometry: RowGeometry = RowGeometry(),
): CaretMove {
  val origin = upDownOrigin(caret, selectionStart, selectionEnd, down = !upward)
  val row = visual.visualRowOf(origin, beforeWrap && origin == caret)
  val x =
    if (selectionStart == selectionEnd) preferredX
    else geometry.caretX(row, visual.columnOf(row, origin), null)
  val target = if (upward) row - 1 else row + 1
  if (target in 0 until visual.rowCount) return rowMove(visual, target, x, geometry)
  val end = if (upward) 0 else textLength
  val last = visual.visualRowOf(end)
  return CaretMove(end, geometry.caretX(last, visual.columnOf(last, end), null))
}

/** To [x] of [row]. */
internal fun rowMove(
  visual: VisualLines,
  row: Int,
  x: Float,
  geometry: RowGeometry,
): CaretMove {
  val offset = visual.offsetAt(row, maxOf(0, geometry.columnAt(row, x)))
  val passed = geometry.hintsPassed(row, visual.columnOf(row, offset), x)
  return CaretMove(offset, x, visual.isBeforeWrap(row, offset), passed)
}

/**
 * Where Next Word moves the caret to, as `NextPrevWordHandler` runs it with the default stop policy
 * (`NextPrevWordHandler.java`:42-47; `CaretStopOptions.kt`:48-49, 80 — forward: word end, line
 * start), with camel humps when [camelWords] is on (`EditorActionUtil.java`:942-958, 960-975): the
 * limit is the next line's start, the text's length on the last line
 * (`EditorActionUtil.java`:363-377); a caret already at the limit stays there; otherwise the step
 * starts at caret + 1 and goes forward while before the limit until [isWordEnd]
 * (`EditorActionUtil.java`:190-210, 250-268), so the result may be the limit itself.
 */
// shortcut: no lexeme/quote stops (need the highlighter), no RTL; add when a user hits them.
internal fun nextWordStop(text: String, caret: Int, camelWords: Boolean): Int {
  val newline = text.indexOf('\n', caret)
  val limit = if (newline == -1) text.length else newline + 1
  if (caret == limit) return limit
  var stop = caret + 1
  while (stop < limit && !isWordEnd(text, stop, camelWords)) stop++
  return stop
}

/**
 * Where Previous Word moves the caret to, the same steps backwards (`CaretStopOptions.kt`:48-49, 80
 * — backward: word start, line end): the limit is 0 on the first line, else the end of the previous
 * line — the `\n` that ends it (`EditorActionUtil.java`:390-405); a caret already at the limit
 * stays there; otherwise the step starts at caret - 1 and goes back while after the limit until
 * [isWordStart] (`EditorActionUtil.java`:222-248, 250-268), camel humps when [camelWords] is on.
 */
internal fun previousWordStop(text: String, caret: Int, camelWords: Boolean): Int {
  val previousNewline = text.lastIndexOf('\n', caret - 1)
  val limit = if (previousNewline == -1) 0 else previousNewline
  if (caret == limit) return limit
  var stop = caret - 1
  while (stop > limit && !isWordStart(text, stop, camelWords)) stop--
  return stop
}

/**
 * The range Delete to Word Start and Delete to Word End delete, as
 * `DeleteToWordBoundaryHandler.java`:37-60 does: the caller deletes a selection itself, else this
 * range — equal when nothing is deleted. `EditorActionUtil.getRangeToWordEnd` (:166-171) is
 * caret..`getNextCaretStopOffset(CaretStopPolicy.BOTH)` and `getRangeToWordStart` (:173-177) is
 * `getPreviousCaretStopOffset(CaretStopPolicy.WORD_START)`..caret; the line limits with line stop
 * BOTH (`getNextLineStopOffset` / `getPreviousLineStopOffset`, :340-405): forward, the text's
 * length on the last line, else the line's end (the `\n` offset) unless the caret is at the line's
 * end, when it is the next line's start; backward, 0 on the first line, else the line's start
 * unless the caret is at it, when it is the previous line's end. A caret already at the limit
 * deletes nothing; otherwise the step starts one character away and goes while before the limit
 * until the policy's stop (:191-269, 271-281) — forward [isWordStart] or [isWordEnd]
 * (`CaretStopOptions.kt`:24-27, BOTH), backward [isWordStart] only (WORD_START). The same shortcut
 * as [nextWordStop] applies: no lexeme/quote stops, no RTL.
 */
internal fun deleteToWordRange(
  text: String,
  caret: Int,
  camelWords: Boolean,
  toStart: Boolean,
): Pair<Int, Int> {
  if (!toStart) {
    val newline = text.indexOf('\n', caret)
    val limit = if (newline == -1) text.length else if (caret == newline) newline + 1 else newline
    if (caret == limit) return caret to caret
    var stop = caret + 1
    while (
      stop < limit && !isWordStart(text, stop, camelWords) && !isWordEnd(text, stop, camelWords)
    ) stop++
    return caret to stop
  }
  val previousNewline = text.lastIndexOf('\n', caret - 1)
  val lineStart = if (previousNewline == -1) 0 else previousNewline + 1
  val limit =
    if (previousNewline == -1) 0 else if (caret == lineStart) previousNewline else lineStart
  if (caret == limit) return caret to caret
  var stop = caret - 1
  while (stop > limit && !isWordStart(text, stop, camelWords)) stop--
  return stop to caret
}

private fun isWordStart(text: String, offset: Int, camelWords: Boolean) =
  isWordBoundary(text, offset, camelWords, isStart = true)

private fun isWordEnd(text: String, offset: Int, camelWords: Boolean) =
  isWordBoundary(text, offset, camelWords, isStart = false)

/** [isWordBoundary] (`EditorActionUtil.java`:942-958); [camelWords] adds the camel hump check. */
private fun isWordBoundary(
  text: String,
  offset: Int,
  camelWords: Boolean,
  isStart: Boolean,
): Boolean {
  if (offset < 0 || offset > text.length) return false
  val previous = if (offset > 0) text[offset - 1] else '\u0000'
  val current = if (offset < text.length) text[offset] else '\u0000'
  val word = if (isStart) current else previous
  val neighbor = if (isStart) previous else current
  if (isIdentifierPart(word)) {
    if (!isIdentifierPart(neighbor)) return true
    if (camelWords && isHumpBound(text, offset, isStart)) return true
  }
  return isPunctuation(word) && !isPunctuation(neighbor)
}

/**
 * [isHumpBound] (`EditorActionUtil.java`:960-975): a camel hump, `_`/`$` run or an acronym edge.
 */
private fun isHumpBound(text: String, offset: Int, isStart: Boolean): Boolean {
  if (offset <= 0 || offset >= text.length) return false
  val previous = text[offset - 1]
  val current = text[offset]
  val next = if (offset + 1 < text.length) text[offset + 1] else '\u0000'
  val hump = if (isStart) current else previous
  val neighbor = if (isStart) previous else current
  return (previous.isLowerCase() || previous.isDigit()) && current.isUpperCase() ||
    neighbor == '_' && hump != '_' ||
    neighbor == '$' && hump.isLetterOrDigit() ||
    previous.isUpperCase() && current.isUpperCase() && next.isLowerCase()
}

/** commonMain has no `isJavaIdentifierPart`; underscore and dollar are identifier parts in Java. */
private fun isIdentifierPart(character: Char) =
  character.isLetterOrDigit() || character == '_' || character == '$'

/** Punctuation is anything that is neither an identifier part nor whitespace (:972). */
private fun isPunctuation(character: Char) =
  !(isIdentifierPart(character) || character.isWhitespace())

/**
 * Where a word move lands, jumping over collapsed folds (`EditorActionUtil.moveToNextCaretStop`,
 * :676-705, forward; `moveToPreviousCaretStop`, :770-794, backward): forward, a caret at the text's
 * length stays and a caret inside a collapsed region jumps to the region's end, else the
 * [nextWordStop] result stays unless a region sits at it, in which case the region's start takes
 * it; backward, a caret at 0 stays and a caret past a region's first character jumps to the
 * region's start, else the [previousWordStop] result stays unless a region sits at it past its
 * start, in which case the region's end takes it. A region is "at" an offset when it is collapsed
 * and holds it — `start <= offset < end`; among those the widest wins
 * (`FoldRegionsCache.java`:212-225, 125-152 — the cache stores `end - 1` and compares inclusively).
 */
internal fun wordMoveTarget(
  text: String,
  caret: Int,
  camelWords: Boolean,
  folds: List<FoldRegion>,
  forward: Boolean,
): Int {
  if (forward) {
    if (caret == text.length) return caret
    collapsedRegionAt(folds, caret)?.let {
      return it.end
    }
    val stop = nextWordStop(text, caret, camelWords)
    if (stop == caret) return stop
    return collapsedRegionAt(folds, stop)?.start ?: stop
  }
  if (caret == 0) return caret
  collapsedRegionAt(folds, caret - 1)?.let {
    return it.start
  }
  val stop = previousWordStop(text, caret, camelWords)
  if (stop == caret) return stop
  val region = collapsedRegionAt(folds, stop)
  return if (region != null && stop > region.start) region.end else stop
}

/**
 * The widest collapsed region holding [offset], as `FoldRegionsCache` scans (:125-152, 212-225).
 */
private fun collapsedRegionAt(folds: List<FoldRegion>, offset: Int): FoldRegion? =
  folds
    .filter { !it.expanded && it.start <= offset && offset < it.end }
    .maxByOrNull { it.end - it.start }

/** Where a Page Up / Page Down leaves the caret and the first visible row. */
internal data class PageMove(val caretRow: Int, val firstVisibleRow: Int)

/**
 * Where Page Up and Page Down move the caret and the view, as `EditorActionUtil.moveCaretPageUp`
 * (:811-818) and `moveCaretPageDown` (:820-829) do, in visual rows: up, the caret and the first
 * visible row each go up a page, clamped to the first row (the scroll stays "not above the top");
 * down, the caret goes down a page clamped to the last row and the first visible row goes down a
 * page no further than `rowCount + emptyRows - pageRows` — the `contentSize.height -
 * visibleArea.height` bottom the scroll is capped at — and never below the first row. A [pageRows]
 * of 0 moves nothing.
 */
internal fun pageMove(
  caretRow: Int,
  rowCount: Int,
  firstVisibleRow: Int,
  pageRows: Int,
  down: Boolean,
  /** The empty lines below the last row. */
  emptyRows: Int = 0,
): PageMove {
  if (down) {
    return PageMove(
      minOf(rowCount - 1, caretRow + pageRows),
      minOf(firstVisibleRow + pageRows, maxOf(0, rowCount + emptyRows - pageRows)),
    )
  }
  return PageMove(
    maxOf(0, caretRow - pageRows),
    maxOf(0, firstVisibleRow - pageRows),
  )
}

/**
 * The row Page Top moves the caret to, as `EditorActionUtil.moveCaretPageTop` (:892-904) does: the
 * row at the view's top, [scrollY] (`yToVisualLine`); when that row is partly scrolled out —
 * [scrollY] past its top — and the next row's top is inside the view, the row below takes the
 * caret. The view does not scroll.
 */
internal fun pageTopRow(scrollY: Int, viewportHeight: Int, mapper: EditorCoordinateMapper): Int {
  val row = mapper.yToVisualLine(scrollY)
  return if (
    scrollY > mapper.visualLineToY(row) && scrollY + viewportHeight > mapper.visualLineToY(row + 1)
  )
    row + 1
  else row
}

/**
 * The row Page Bottom moves the caret to, as `EditorActionUtil.moveCaretPageBottom` (:907-920)
 * does: the row at `maxY`, one line height above the view's bottom, one row up when `maxY` falls in
 * the inlays above that row and the row above starts inside the view; clamped to the rows the way
 * `moveToVisualPosition` clamps past the end. The view does not scroll.
 */
internal fun pageBottomRow(scrollY: Int, viewportHeight: Int, mapper: EditorCoordinateMapper): Int {
  val maxY = scrollY + viewportHeight - mapper.lineHeight
  var row = mapper.yToVisualLine(maxY)
  if (row > 0 && maxY < mapper.visualLineToY(row) && scrollY <= mapper.visualLineToY(row - 1)) {
    row--
  }
  return row.coerceIn(0, mapper.visibleLineCount - 1)
}

/**
 * Where Scroll to Center leaves the view's scroll `y`, in pixels, as `ScrollToCenterAction.java`:32
 * does through `ScrollPositionCalculatorImpl` (:120-147, :186-188, `addVerticalOffsetToPosition`
 * :200-216): the caret's row at `caretY`, a `topBound` at the row [scrollOffset] rows above it, and
 * one third of the viewport below the caret — `oneThird = caretY - viewportHeight / 3`; when that
 * third would scroll above `topBound` the view takes `oneThird`, else the true centre `caretY -
 * max(0, viewportHeight - lineHeight) / 2`, clamped to `0..contentHeight - viewportHeight`. The
 * caret does not move.
 */
internal fun centerScrollY(
  caretRow: Int,
  viewportHeight: Int,
  mapper: EditorCoordinateMapper,
  scrollOffset: Int,
): Int {
  val caretY = mapper.visualLineToY(caretRow)
  val topBound = mapper.visualLineToY(maxOf(0, caretRow - scrollOffset))
  val oneThird = caretY - viewportHeight / 3
  val center =
    if (oneThird < topBound) oneThird else caretY - maxOf(0, viewportHeight - mapper.lineHeight) / 2
  return center.coerceIn(0, maxOf(0, mapper.contentHeight - viewportHeight))
}

/** The line [duplicatedLine] inserts, and where the caret ends up after the insertion. */
internal data class DuplicatedLine(val offset: Int, val inserted: String, val caretAfter: Int)

/**
 * What Duplicate Line inserts for a caret without a selection, as
 * `DuplicateAction.duplicateLinesRange` (`DuplicateAction.java`:62-81) does: the caret's line —
 * from its start to the next line's start, or the text's length on the last line — is copied right
 * after itself, the caret moves to the same column on the copy, and on the last line a `\n` is
 * prefixed to the copy. null when a collapsed fold touches the line, since
 * `EditorUtil.calcSurroundingTextRange` (`EditorUtil.java`:590-640) widens the line over it and
 * that needs the backend.
 */
// shortcut: any collapsed fold touching the line goes to the backend, even one inside the line.
internal fun duplicatedLine(text: String, caret: Int, folds: List<FoldRegion>): DuplicatedLine? {
  val lineStart = text.lastIndexOf('\n', caret - 1) + 1
  val rangeEnd = text.indexOf('\n', caret).let { if (it == -1) text.length else it + 1 }
  if (folds.any { !it.expanded && it.start < rangeEnd && it.end >= lineStart }) return null
  val line = text.substring(lineStart, rangeEnd)
  return if (line.endsWith('\n')) DuplicatedLine(rangeEnd, line, caret + line.length)
  else DuplicatedLine(rangeEnd, "\n$line", caret + line.length + 1)
}

/** The range [deletedLines] deletes, and where the caret ends up after the deletion. */
internal data class DeletedLines(val start: Int, val end: Int, val caretAfter: Int)

/**
 * What Delete Line deletes for one caret, as `DeleteLineAction` does it
 * (`DeleteLineAction.java`:37-100): the line of `selectionStart`, with a selection's end stepped
 * back one character so a selection ending at a line's start leaves that line, up to the line end
 * plus its `\n`, or the previous line's `\n` on the last line; the caret keeps its column on the
 * line that holds `start` in the new text, clamped to that line's length. null when a collapsed
 * fold touches the range — `EditorUtil.getNotFoldedLineStartOffset` / `getNotFoldedLineEndOffset`
 * (`EditorUtil.java`:695-740) widen it over folds — or a tab stands where a visual column would
 * expand.
 */
// shortcut: a collapsed fold touching [start, end] and a tab in the caret's line before the
// caret or anywhere in the target line go to the backend, which expands the tabs.
internal fun deletedLines(
  text: String,
  caret: Int,
  selectionStart: Int,
  selectionEnd: Int,
  folds: List<FoldRegion>,
): DeletedLines? {
  var start = text.lastIndexOf('\n', selectionStart - 1) + 1
  val endBase =
    if (selectionEnd > 0 && selectionEnd != selectionStart) selectionEnd - 1 else selectionEnd
  var end = text.indexOf('\n', endBase).let { if (it == -1) text.length else it }
  if (end < text.length) end++ else if (start > 0) start--
  if (folds.any { !it.expanded && it.start <= end && it.end >= start }) return null
  val newText = text.removeRange(start, end)
  val targetStart = newText.lastIndexOf('\n', start - 1) + 1
  val targetEnd = newText.indexOf('\n', start).let { if (it == -1) newText.length else it }
  val caretLineStart = text.lastIndexOf('\n', caret - 1) + 1
  if (
    text.substring(caretLineStart, caret).contains('\t') ||
      newText.substring(targetStart, targetEnd).contains('\t')
  )
    return null
  if (start == end) return DeletedLines(start, start, caret)
  val column = caret - caretLineStart
  return DeletedLines(start, end, targetStart + minOf(column, targetEnd - targetStart))
}

/**
 * What Start New Line inserts at the caret, as `StartNewLineAction` (:28-38) ends up doing: the
 * selection drops without being deleted, the caret goes to the line's end, and the Enter handler
 * runs there, so the insert goes at the line end — the next `\n` at or after [caret], or
 * `text.length` — as `"\n"` plus the line's leading ' '/'\t' run, following the indent
 * `EditSession.enter()` guesses; the backend's smart indent can differ and replaces the guess.
 */
internal fun startNewLineInsert(text: String, caret: Int): Pair<Int, String> {
  val lineEnd = text.indexOf('\n', caret).let { if (it == -1) text.length else it }
  val lineStart = text.lastIndexOf('\n', lineEnd - 1) + 1
  val indent = text.substring(lineStart, lineEnd).takeWhile { it == ' ' || it == '\t' }
  return lineEnd to "\n$indent"
}

/**
 * What Split Line inserts: the offset, the inserted text, and whether the Enter handler does it.
 */
internal data class SplitLine(val offset: Int, val inserted: String, val viaEnter: Boolean)

/**
 * What Split Line inserts at the caret, as `SplitLineAction.executeWriteAction` does it: when the
 * text from the line's start to the caret is only ' '/'\t' (or empty), a copy of it plus a `\n`
 * goes at the line's start; otherwise the Enter handler runs at the caret with the same indent
 * guess `EditSession.enter()` makes — `"\n"` plus that leading ' '/'\t' run — and the Enter handler
 * renames the command to "Typing" (`EnterHandler.java`:103).
 */
internal fun splitLineInsert(text: String, caret: Int): SplitLine {
  val lineStart = text.lastIndexOf('\n', caret - 1) + 1
  val beforeCaret = text.substring(lineStart, caret)
  if (beforeCaret.all { it == ' ' || it == '\t' })
    return SplitLine(lineStart, beforeCaret + "\n", false)
  return SplitLine(caret, "\n" + beforeCaret.takeWhile { it == ' ' || it == '\t' }, true)
}
