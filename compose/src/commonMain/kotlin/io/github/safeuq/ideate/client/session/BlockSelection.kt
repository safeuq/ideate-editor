package io.github.safeuq.ideate.client.session

import kotlin.math.abs

/**
 * A line of the document and a column in it, which can be past the line's end (`LogicalPosition`).
 * Columns are as wide as a letter, so a tab counts for as many as it is drawn over.
 */
internal data class LinePlace(val line: Int, val column: Int)

/**
 * Where to put a caret, with [anchor] the other end of its selection (`CaretState`). [past] and
 * [anchorPast] are the columns each stands behind its line's end, in column selection mode only.
 */
data class CaretPlace(
  val offset: Int,
  val anchor: Int = offset,
  val past: Int = 0,
  val anchorPast: Int = if (anchor == offset) past else 0,
)

/** A place in the text: [offset], and how many columns behind it when it is a line's end. */
internal data class TextPlace(val offset: Int, val past: Int = 0)

/** The columns of a line's text as drawn, for places on other lines above or below each other. */
interface LineColumns {
  /** The column where the character at [index] of [line] starts. */
  fun columnOf(line: String, index: Int): Int

  /** The place in [line] nearest to [column]; past its length for a column behind its end. */
  fun indexAt(line: String, column: Int): Int
}

/**
 * The place at [place]'s column, not past the line's end unless with [virtualSpace]
 * (`EditorSettings.isVirtualSpace`, which column selection mode turns on).
 */
internal fun DocumentLines.at(
  place: LinePlace,
  columns: LineColumns,
  virtualSpace: Boolean,
): TextPlace {
  val line = text(place.line)
  val index = columns.indexAt(line, place.column)
  if (index < line.length) return TextPlace(starts[place.line] + index)
  val past = place.column - columns.columnOf(line, line.length)
  return TextPlace(end(place.line), if (virtualSpace) maxOf(0, past) else 0)
}

/** The line and column of [place]. */
internal fun DocumentLines.placeOf(place: TextPlace, columns: LineColumns): LinePlace {
  val line = lineOf(place.offset)
  return LinePlace(line, columns.columnOf(text(line), place.offset - starts[line]) + place.past)
}

/**
 * `EditorModificationUtil.calcBlockSelectionState`: a caret on every line from [start] to [end], in
 * that order, with the part between the two columns selected. Lines where nothing is selected get
 * none, unless that is so for every line or in [columnMode]. [at] gives the place of a column in a
 * line, the line's end for one past it when not in [columnMode].
 */
internal fun blockSelection(
  start: LinePlace,
  end: LinePlace,
  columnMode: Boolean = false,
  at: (LinePlace) -> TextPlace,
): List<CaretPlace> {
  val step = if (end.line < start.line) -1 else 1
  val places =
    List(abs(end.line - start.line) + 1) {
      val line = start.line + it * step
      val caret = at(LinePlace(line, end.column))
      val anchor = at(LinePlace(line, start.column))
      CaretPlace(caret.offset, anchor.offset, caret.past, anchor.past)
    }
  if (columnMode) return places
  return places.filter { it.offset != it.anchor }.ifEmpty { places }
}
