package io.github.safeuq.ideate.client.ui.terminal

/**
 * A Find match in the terminal: [row] counts from the first history line, columns [start] until
 * [end].
 */
internal data class TerminalMatch(val row: Int, val start: Int, val end: Int)

/**
 * IntelliJ's `TerminalSearchSession` (reworked terminal): the editor's find bar over the terminal's
 * lines, searched as one text joined by line breaks ([io.github.safeuq.ideate.client.ui.findAll]).
 * Each of [ranges] becomes its row and columns. shortcut: a regex match across a line break is
 * drawn on its first line only; split it per row if people search across lines.
 */
internal fun terminalMatches(lines: List<String>, ranges: List<IntRange>): List<TerminalMatch> {
  val starts = IntArray(lines.size)
  var offset = 0
  lines.forEachIndexed { row, line ->
    starts[row] = offset
    offset += line.length + 1
  }
  return ranges.map { range ->
    val found = starts.binarySearch(range.first)
    val row = if (found >= 0) found else -found - 2
    val start = range.first - starts[row]
    TerminalMatch(row, start, minOf(range.last + 1 - starts[row], lines[row].length))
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
