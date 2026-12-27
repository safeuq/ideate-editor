package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.DocumentLines
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.touching

/**
 * The highlights of each line, in layer order, put together when the line is drawn
 * (`IterationState` for the lines `EditorPainter` paints). A line whose highlights are as in
 * [previous] keeps its list from there.
 */
internal class HighlightsByLine(
  private val highlights: List<Highlight>,
  private val lines: DocumentLines,
  private val executionLine: Int?,
  private val previous: HashMap<Int, List<Highlight>>,
) {
  private val byLine = HashMap<Int, List<Highlight>>()

  operator fun get(line: Int): List<Highlight> =
    byLine.getOrPut(line) {
      if (line !in 0 until lines.count) return@getOrPut emptyList()
      // To the next line's start: an empty block there is drawn under this line.
      val to = if (line + 1 < lines.count) lines.starts[line + 1] else lines.end(line)
      val ofLine = highlights.touching(lines.starts[line], to).filter { line in linesOf(it, lines) }
      val shown = if (line == executionLine) onExecutionLine(ofLine) else ofLine
      previous[line]?.takeIf { it == shown } ?: shown.also { previous[line] = it }
    }

  /** Those of a row with a fold, which can hide thousands of lines: asked for once. */
  fun of(range: IntRange): List<Highlight> {
    if (executionLine != null && executionLine in range) return range.flatMap(::get).distinct()
    val to =
      if (range.last + 1 < lines.count) lines.starts[range.last + 1] else lines.end(range.last)
    return highlights.touching(lines.starts[range.first], to).filter {
      val its = linesOf(it, lines)
      !its.isEmpty() && its.first <= range.last && its.last >= range.first
    }
  }
}

/** The lines [highlight] is drawn in. */
private fun linesOf(highlight: Highlight, lines: DocumentLines): IntRange =
  when {
    // An empty block's line goes below the line before it, or above line 0.
    highlight.emptyBlock -> {
      val line = lines.lineOf(highlight.start)
      val atLineStart = highlight.start == lines.starts[line]
      if (atLineStart && line > 0) (line - 1)..(line - 1) else line..line
    }
    // LINES_IN_RANGE: every line from the start's to the end's, an empty line too.
    highlight.wholeLines -> lines.lineOf(highlight.start)..lines.lineOf(highlight.end)
    highlight.end <= highlight.start -> IntRange.EMPTY
    else -> lines.lineOf(highlight.start)..lines.lineOf(highlight.end - 1)
  }
