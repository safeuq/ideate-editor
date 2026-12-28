package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.CodeVisionEntry
import io.github.safeuq.ideate.client.session.CodeVisionLayout
import io.github.safeuq.ideate.client.session.DocumentLines
import io.github.safeuq.ideate.client.session.DocumentMarks
import io.github.safeuq.ideate.client.session.EditSession
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.LineWraps
import io.github.safeuq.ideate.client.session.MarkKind
import io.github.safeuq.ideate.client.session.SoftWrap
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.VisualLines
import io.github.safeuq.ideate.client.session.ofKind
import io.github.safeuq.ideate.client.session.with
import java.lang.management.ManagementFactory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The rows with Code Vision entries, and what they add to the heights. */
class VisionRowsTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFF080808, background = 0xFFFFFFFF))),
      listOf(emptyMap()),
      emptyMap(),
    )

  private fun mark(id: Long, start: Int, end: Int, provider: String?) =
    ClientSession.RawHighlight(id, start, end, 0, emptyList(), emptyList(), null, false, "Test")
      .copy(codeVision = provider?.let { CodeVisionEntry(it, "$id $it") })

  /** All entries of the file, sorted into the rows: as it was done with each letter before. */
  private fun allByRow(
    highlights: List<Highlight>,
    layout: CodeVisionLayout,
    lines: DocumentLines,
    visual: VisualLines,
  ): Pair<Map<Int, List<Highlight>>, Map<Int, List<Highlight>>> {
    val above = HashMap<Int, List<Highlight>>()
    val after = HashMap<Int, List<Highlight>>()
    for ((line, entries) in
      highlights.ofKind(MarkKind.CODE_VISION).groupBy { lines.lineOf(it.start) }) {
      val row = visual.visualRowOf(lines.starts[line])
      if (visual.lineOfRow(row) != line) continue
      val (first, second) = layout.ofLine(entries)
      if (first.isNotEmpty()) above[row] = first
      if (second.isNotEmpty()) after[visual.lastRowOfLine(line)] = second
    }
    return above to after
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/911
   *
   * The entries of a row are looked up for that row alone. With random edits, folds, soft wraps and
   * settings each row has to get what it gets when all entries are sorted into rows, and each line
   * has to stand at the same height.
   */
  @Test
  fun eachRowHasTheEntriesOfTheWholeFilesList() {
    val random = Random(911)
    val providers = listOf("usages", "inheritors", "author", "problems", "other", null)
    val marks = DocumentMarks()
    marks.scheme = scheme
    var text = "0123456789012345678\n".repeat(200)
    var rowsAbove = 0
    var rowsAfter = 0
    repeat(3_000) { step ->
      when (random.nextInt(6)) {
        0 ->
          repeat(random.nextInt(8)) {
            val id = random.nextLong(900)
            val start = random.nextInt(text.length + 1)
            val end = minOf(start + random.nextInt(60), text.length)
            marks.markup("document")[id] = mark(id, start, end, providers.random(random))
          }
        1 -> marks.markup("document").remove(random.nextLong(900))
        else -> {
          val offset = random.nextInt(text.length + 1)
          val removed =
            if (text.length < 3_000 || random.nextInt(3) > 0) 0
            else minOf(random.nextInt(60), text.length - offset)
          val inserted = if (text.length > 6_000) "" else listOf("a", "b\n", "\n\n").random(random)
          text = text.replaceRange(offset, offset + removed, inserted)
          marks.move(listOf(EditSession.TextEdit(offset, removed, inserted.length)))
        }
      }
      if (step % 5 != 0) return@repeat
      val lines = DocumentLines.of(text)
      val folds =
        List(random.nextInt(4)) { index ->
          val start = random.nextInt(text.length)
          val end = minOf(start + random.nextInt(200), text.length)
          FoldRegion(index.toLong(), start, end, "...", expanded = random.nextInt(4) == 0)
        }
      val wrap = LineWraps { _, start, end, folded ->
        if (folded != null) emptyList() else (12 until end - start step 12).map { SoftWrap(it, 2f) }
      }
      val visual = VisualLines(lines.starts, text.length, folds, wrap.takeIf { step % 2 == 0 })
      val layout =
        CodeVisionLayout(
          providers.filterNotNull().dropLast(1).shuffled(random),
          setOf("author", "problems").filterTo(HashSet()) { random.nextBoolean() },
          afterLineByDefault = random.nextBoolean(),
          mostAbove = random.nextInt(4),
          mostAfterLine = random.nextInt(4),
        )
      val shown = marks.shown(text.length) { true }.highlights(scheme)
      // Drawn by the editor itself, on top of the file's.
      val own = Highlight(-1, 30, 35, 0, TextStyle(), codeVision = CodeVisionEntry("usages", "own"))
      val highlights = if (random.nextBoolean()) shown else shown.with(listOf(own))
      val (above, after) = allByRow(highlights, layout, lines, visual)
      for (asked in listOf(highlights, highlights.toList())) {
        val rows = VisionRows(asked, layout, lines, visual)
        assertEquals(above.keys, rows.above, "above at step $step")
        for (row in 0 until visual.rowCount) {
          assertEquals(above[row].orEmpty(), rows.entriesAbove(row), "above $row at step $step")
          assertEquals(after[row].orEmpty(), rows.entriesAfter(row), "after $row at step $step")
          assertEquals(row in after, rows.isAfter(row), "after $row at step $step")
        }
        assertTrue(rows.idsAbove().containsAll(above.values.flatten().map { it.id }))
        val before = EditorCoordinateMapper(20, visual.rowCount, above.mapValues { 20 })
        val now = EditorCoordinateMapper(20, visual.rowCount, rows.above.associateWith { 20 })
        for (row in 0..visual.rowCount) assertEquals(before.itemTop(row), now.itemTop(row))
      }
      rowsAbove += above.size
      rowsAfter += after.size
    }
    assertTrue(rowsAbove > 1_000 && rowsAfter > 1_000, "only $rowsAbove and $rowsAfter rows")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/911
   *
   * A letter at the top of a file with 5,000 entries made each of them anew, and the clean-ups that
   * followed held up the next letters.
   */
  @Test
  fun aLetterDoesNotMakeAllEntriesAgain() {
    val marks = DocumentMarks()
    marks.scheme = scheme
    val text = "0123456789012345678\n".repeat(20_000)
    for (id in 0L until 5_000L) {
      val start = id.toInt() * 80
      marks.markup("document")[id] = mark(id, start, start + 10, "usages")
    }
    val lines = DocumentLines.of(text)
    val visual = VisualLines(lines.starts, text.length, emptyList())
    fun rows() =
      VisionRows(
        marks.shown(text.length) { true }.highlights(scheme),
        CodeVisionLayout(listOf("usages")),
        lines,
        visual,
      )
    val before = rows()
    marks.move(listOf(EditSession.TextEdit(3, 0, 1)))
    val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
    val start = threads.currentThreadAllocatedBytes
    val typed = rows()
    val allocated = threads.currentThreadAllocatedBytes - start
    // One entry alone is about 200 bytes.
    assertTrue(allocated < 700_000, "$allocated bytes for one letter")
    assertEquals(before.above, typed.above)
    assertEquals(listOf(81L), typed.entriesAbove(324).map { it.id })
  }
}
