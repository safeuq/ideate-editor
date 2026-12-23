package io.github.safeuq.ideate.client.ui.terminal

/**
 * A Find match in the terminal: [row] counts from the first history line, columns [start] until
 * [end]. An [end] past the width goes on in the next rows (a line the terminal wrapped).
 */
internal data class TerminalMatch(val row: Int, val start: Int, val end: Int) {
  /** The match cut at the edge of each row, for a terminal [columns] wide. */
  fun perRow(columns: Int): List<TerminalMatch> {
    if (columns <= 0 || end <= columns) return listOf(this)
    return (0..(end - 1) / columns).map {
      TerminalMatch(row + it, if (it == 0) start else 0, minOf(end - it * columns, columns))
    }
  }
}

/** The text Find searches: the logical lines, so a wrapped line is one line as in IntelliJ. */
internal fun terminalSearchText(lines: List<Pair<String, Int>>): String =
  lines.joinToString("\n") { it.first }

/**
 * IntelliJ's `TerminalSearchSession` (reworked terminal): the editor's find bar over the terminal's
 * logical [lines] (`terminalLogicalLines`), searched as one text ([terminalSearchText],
 * [io.github.safeuq.ideate.client.ui.findAll]). Each of [ranges] becomes its row and columns.
 * shortcut: a regex match across a line break is drawn on its first line only; split it per row if
 * people search across lines.
 */
internal fun terminalMatches(
  lines: List<Pair<String, Int>>,
  columns: Int,
  ranges: List<IntRange>,
): List<TerminalMatch> {
  val starts = IntArray(lines.size)
  var offset = 0
  lines.forEachIndexed { index, (text, _) ->
    starts[index] = offset
    offset += text.length + 1
  }
  return ranges.map { range ->
    val found = starts.binarySearch(range.first)
    val index = if (found >= 0) found else -found - 2
    val (text, firstRow) = lines[index]
    val from = range.first - starts[index]
    val to = minOf(range.last + 1 - starts[index], text.length)
    // The line break after a full last row is still on that row.
    val rowInLine = minOf(from, maxOf(0, text.length - 1)) / columns
    val rowStart = rowInLine * columns
    TerminalMatch(firstRow + rowInLine, from - rowStart, to - rowStart)
  }
}

/**
 * The match shown first, as `TerminalSearchResults.firstOccurrenceAtOrAfterCaret`: the first one
 * starting at or below the row three lines under the view's top ([topRow]); the last one when that
 * is the very first match (IntelliJ checks `index > 0`) or none is that low. -1 with no matches.
 */
internal fun firstTerminalMatch(matches: List<TerminalMatch>, topRow: Int): Int {
  val index = matches.indexOfFirst { it.row >= topRow + 3 }
  return if (index > 0) index else matches.lastIndex
}

/**
 * The view's top, in px, that shows the line at [lineTop]: unchanged while the line is in view,
 * else that line in the middle (`SelectionManager`'s `ScrollType.CENTER`), within 0 to [maxTop].
 */
internal fun terminalTopToShow(
  top: Float,
  lineTop: Float,
  lineHeight: Float,
  height: Float,
  maxTop: Float,
): Float =
  if (lineTop >= top && lineTop + lineHeight <= top + height) top
  else (lineTop + lineHeight / 2 - height / 2).coerceIn(0f, maxOf(0f, maxTop))
