package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.DiffChange
import io.github.safeuq.ideate.client.session.DiffFolding
import io.github.safeuq.ideate.client.session.DocumentLines
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.UnifiedLineNumbers
import io.github.safeuq.ideate.client.session.VisualLines
import io.github.safeuq.ideate.client.ui.DiffFolds.Description
import io.github.safeuq.ideate.client.ui.DiffFolds.Lines
import kotlin.test.Test
import kotlin.test.assertEquals

class DiffFoldsTest {
  /** ChangedC.java of the measured diff: line 22 changed, two lines added before line 40. */
  private val changes = listOf(DiffChange(21, 22, 21, 22), DiffChange(39, 39, 39, 41))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/634
   *
   * The unchanged lines fold on both sides together, in up to three steps; a part that is too short
   * for a step has none.
   */
  @Test
  fun theUnchangedPartsFoldOnBothSides() {
    val blocks = DiffFolds.blocks(changes, listOf(45, 47), contextRange = 4)
    assertEquals(
      listOf(
        0L to listOf(Lines(0, 17), Lines(0, 17)),
        1L to listOf(Lines(0, 13), Lines(0, 13)),
        2L to listOf(Lines(0, 5), Lines(0, 5)),
        3L to listOf(Lines(26, 35), Lines(26, 35)),
        6L to listOf(Lines(43, 45), Lines(45, 47)),
      ),
      blocks.map { it.id to it.sides },
    )
    assertEquals(emptyList(), DiffFolds.blocks(changes, listOf(45, 47), contextRange = -1))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/634
   *
   * A collapsed part is one row, and lines and rows match in both directions, below the text too.
   * With the outer fold open the next one inside it is joined over the divider.
   */
  @Test
  fun aCollapsedPartIsOneRow() {
    val text = (0 until 45).joinToString("\n") { "line $it" }
    val starts = DocumentLines.of(text).starts
    val blocks = DiffFolds.blocks(changes, listOf(45, 47), contextRange = 4)
    val regions = DiffFolds.regions(blocks, side = 0, text, starts) { it == 0L }
    val visual = VisualLines(starts, text.length, regions)
    assertEquals(
      listOf(0 to 12, 26 to 34, 43 to 44),
      visual.rows.filter { it.isFolded }.map { it.firstLine to it.lastLine },
    )
    assertEquals(1, DiffFolds.rowOfLine(visual, 13))
    assertEquals(13, DiffFolds.lineOfRow(visual, 1))
    val last = visual.rowCount - 1
    assertEquals(last + 3, DiffFolds.rowOfLine(visual, 47))
    assertEquals(47, DiffFolds.lineOfRow(visual, last + 3))
    assertEquals(
      listOf(
        DiffFolds.Joined(1, 0, 0),
        DiffFolds.Joined(3, 26, 26),
        DiffFolds.Joined(6, 43, 45),
      ),
      DiffFolds.joined(blocks) { it == 0L },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/634
   *
   * In a Unified pane the lines that only one file has are the changes, not the empty last line,
   * which is in neither.
   */
  @Test
  fun aUnifiedPanesChangesAreTheLinesOfOneFile() {
    val left = listOf(DiffChange(0, 4, 0, 4), DiffChange(4, 5, 4, 5), DiffChange(6, 9, 5, 8))
    val right = listOf(DiffChange(0, 4, 0, 4), DiffChange(5, 6, 4, 5), DiffChange(6, 9, 5, 8))
    assertEquals(
      listOf(DiffChange(4, 6, 4, 6)),
      DiffFolds.unifiedChanges(UnifiedLineNumbers(left, right), lineCount = 10),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/634
   *
   * The label is where the fold ends, unless it starts there too, below that place's first line.
   */
  @Test
  fun theLabelIsWhereTheFoldEnds() {
    val method = Description("ChangedC > method2()", anchorLine = 14)
    assertEquals("ChangedC > method2()", DiffFolds.label(0, null, method))
    assertEquals("ChangedC > method2()", DiffFolds.label(14, method, method))
    assertEquals(null, DiffFolds.label(15, method, method))
    assertEquals(null, DiffFolds.label(0, method, null))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/643
   *
   * A fold the user opened stays open when an edit makes another change: the parts inside the old
   * one's lines take its state, by the side whose lines the edit didn't move. The parts they were
   * not in follow the setting, as all do once that is switched.
   */
  @Test
  fun anOpenedFoldStaysOpenAfterAnEdit() {
    val place = DiffPlace(listOf("left", "right"))
    val folding = DiffFolding(contextRange = 4, isExpanded = false)
    fun show(changes: List<DiffChange>, rightLines: Int, folding: DiffFolding) =
      DiffFolds.blocks(changes, listOf(100, rightLines), folding.contextRange).also {
        place.showBlocks(it, folding)
      }
    fun expanded(blocks: List<DiffFolds.Block>) =
      blocks.filter { place.isExpanded(it.id) }.mapNotNull { it.sides[0] }

    val first = show(listOf(DiffChange(50, 51, 50, 51)), 100, folding)
    // Lines 0 to 46, with the ones inside.
    first.filter { it.group == 0 }.forEach { place.foldStates[it.id] = true }
    // A line added after line 20.
    val second = show(listOf(DiffChange(20, 20, 20, 21), DiffChange(50, 51, 51, 52)), 101, folding)
    assertEquals(
      listOf(Lines(0, 16), Lines(0, 12), Lines(0, 4), Lines(24, 46), Lines(28, 42)),
      expanded(second),
    )
    assertEquals(emptyList(), expanded(second).filter { it.start > 50 })
    val third =
      show(
        listOf(DiffChange(20, 20, 20, 21), DiffChange(50, 51, 51, 52)),
        101,
        folding.copy(isExpanded = true),
      )
    assertEquals(third.size, expanded(third).size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/635
   *
   * The divider paints a change as the side that has lines of it does, also a deleted and an added
   * one.
   */
  @Test
  fun aChangeIsPaintedAsItsBlock() {
    val starts = listOf(intArrayOf(0, 10, 20, 30), intArrayOf(0, 10, 20, 30))
    fun block(id: Long, start: Int, end: Int, isEmpty: Boolean = false) =
      Highlight(id, start, end, 0, TextStyle(), wholeLines = true, emptyBlock = isEmpty)
    val deleted = block(1, 10, 19)
    val added = block(2, 20, 29)
    val highlights =
      listOf(
        listOf(deleted, block(3, 20, 20, isEmpty = true)),
        listOf(block(4, 10, 10, isEmpty = true), added, block(5, 20, 20, isEmpty = true)),
      )
    assertEquals(
      listOf(deleted, added, null),
      changeBlocks(
        listOf(DiffChange(1, 2, 1, 1), DiffChange(2, 2, 2, 3), DiffChange(3, 4, 3, 4)),
        highlights,
        starts,
      ),
    )
  }
}
