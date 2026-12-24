package io.github.safeuq.ideate.client.session

import kotlin.math.abs

/**
 * A line of the document and a column in it, which can be past the line's end (`LogicalPosition`).
 * Columns are as wide as a letter, so a tab counts for as many as it is drawn over.
 */
internal data class LinePlace(val line: Int, val column: Int)

/** Where to put a caret, with [anchor] the other end of its selection (`CaretState`). */
data class CaretPlace(val offset: Int, val anchor: Int = offset)

/**
 * `EditorModificationUtil.calcBlockSelectionState` without column selection mode: a caret on every
 * line from [start] to [end], in that order, with the part between the two columns selected. Lines
 * where nothing is selected get none, unless that is so for every line. [offsetAt] gives the offset
 * of a column in a line, the line's end for one past it.
 */
internal fun blockSelection(
  start: LinePlace,
  end: LinePlace,
  offsetAt: (line: Int, column: Int) -> Int,
): List<CaretPlace> {
  val step = if (end.line < start.line) -1 else 1
  val places =
    List(abs(end.line - start.line) + 1) {
      val line = start.line + it * step
      CaretPlace(offsetAt(line, end.column), anchor = offsetAt(line, start.column))
    }
  return places.filter { it.offset != it.anchor }.ifEmpty { places }
}
