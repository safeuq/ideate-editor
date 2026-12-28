package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.CodeVisionLayout
import io.github.safeuq.ideate.client.session.DocumentLines
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.MarkKind
import io.github.safeuq.ideate.client.session.VisualLines
import io.github.safeuq.ideate.client.session.eachOfKind
import io.github.safeuq.ideate.client.session.touching

/**
 * Which rows have Code Vision entries; none for a line inside a fold. The heights need only that of
 * the whole file. The entries themselves are looked up for a row that is drawn, as
 * `InlayModelImpl.getBlockElementsForVisualLine` asks its tree: a large file has thousands, and
 * each letter moves all those below it (issue 911).
 */
internal class VisionRows(
  private val highlights: List<Highlight>,
  private val layout: CodeVisionLayout,
  private val lines: DocumentLines,
  private val visual: VisualLines,
) {
  /** The rows with entries above them. */
  val above: Set<Int>
  /** The last row of a line with entries behind it → that line. */
  private val linesAfter: Map<Int, Int>

  init {
    val above = HashSet<Int>()
    val after = HashMap<Int, Int>()
    eachEntry { _, line, row, isAfter ->
      if (isAfter) {
        if (layout.mostAfterLine > 0) after[visual.lastRowOfLine(line)] = line
      } else if (layout.mostAbove > 0) above += row
    }
    this.above = above
    linesAfter = after
  }

  fun isAfter(row: Int) = row in linesAfter

  /** The entries above [row] as they show; empty for none. */
  fun entriesAbove(row: Int): List<Highlight> =
    if (row in above) ofLine(visual.lineOfRow(row)).first else emptyList()

  /** The entries behind [row]'s text. */
  fun entriesAfter(row: Int): List<Highlight> = linesAfter[row]?.let { ofLine(it).second }.orEmpty()

  /** The ids of all entries above rows, also of those over [CodeVisionLayout.mostAbove]. */
  fun idsAbove(): Set<Long> {
    val ids = HashSet<Long>()
    eachEntry { id, _, _, isAfter -> if (!isAfter) ids += id }
    return ids
  }

  private fun ofLine(line: Int): Pair<List<Highlight>, List<Highlight>> =
    layout.ofLine(
      highlights.touching(lines.starts[line], lines.end(line), MarkKind.CODE_VISION).filter {
        lines.lineOf(it.start) == line
      },
    )

  private fun eachEntry(action: (id: Long, line: Int, row: Int, isAfter: Boolean) -> Unit) {
    val isAfter = HashMap<String?, Boolean>()
    highlights.eachOfKind(MarkKind.CODE_VISION) { highlight, start ->
      val line = lines.lineOf(start)
      val row = visual.visualRowOf(lines.starts[line])
      if (visual.lineOfRow(row) != line) return@eachOfKind
      val provider = highlight.codeVision?.providerId
      action(highlight.id, line, row, isAfter.getOrPut(provider) { layout.isAfterLine(provider) })
    }
  }
}
