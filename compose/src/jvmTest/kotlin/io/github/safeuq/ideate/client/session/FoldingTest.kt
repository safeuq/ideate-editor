package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FoldingTest {
  private val text =
    """
    class A {
      void f() {
        int x;
      }
      void g() { y(); }
    }
    """
      .trimIndent()

  private val starts =
    (listOf(0) + text.indices.filter { text[it] == '\n' }.map { it + 1 }).toIntArray()

  private fun lineOf(offset: Int) = starts.indexOfLast { it <= offset }

  private fun region(id: Long, from: String, to: String, expanded: Boolean, after: Int = 0) =
    FoldRegion(
      id,
      text.indexOf(from, after),
      text.indexOf(to, text.indexOf(from, after)) + to.length,
      "{...}",
      expanded,
    )

  // f's body: from its "{" to its "}" (lines 1..3).
  private val fBody =
    FoldRegion(1, text.indexOf("{", 10), text.indexOf("}", 20) + 1, "{...}", false)
  // g's body, on one line.
  private val gBody = region(2, "{ y", "}", expanded = false)
  // The class body, lines 0..5.
  private val classBody = FoldRegion(3, 8, text.length, "{...}", true)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Collapsed region joins its lines into one row.
   */
  @Test
  fun collapsedRegionJoinsItsLinesIntoOneRow() {
    val visual = VisualLines(starts, text.length, listOf(fBody, classBody))
    assertEquals(4, visual.rowCount)
    assertEquals("  void f() {...}", visual.text(1, text))
    assertEquals(1, visual.rowOfLine(3))
    assertTrue(visual.isHidden(2))
    assertFalse(visual.isHidden(1))
    assertEquals(4, visual.lineOfRow(2))
    // Columns and offsets through the placeholder.
    assertEquals(fBody.start, visual.offsetAt(1, 12))
    assertEquals(fBody.end, visual.offsetAt(1, 16))
    assertEquals(16, visual.columnOf(1, fBody.end))
    assertEquals(fBody, visual.placeholderAt(1, 13))
    assertNull(visual.placeholderAt(1, 3))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Region on one line keeps the row count.
   */
  @Test
  fun regionOnOneLineKeepsTheRowCount() {
    val visual = VisualLines(starts, text.length, listOf(gBody))
    assertEquals(6, visual.rowCount)
    assertEquals("  void g() {...}", visual.text(4, text))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Region inside a collapsed one is hidden with it.
   */
  @Test
  fun regionInsideACollapsedOneIsHiddenWithIt() {
    val visual =
      VisualLines(starts, text.length, listOf(fBody, gBody, classBody.copy(expanded = false)))
    assertEquals(1, visual.rowCount)
    assertEquals("class A {...}", visual.text(0, text))
    assertEquals(listOf(3L), visual.collapsed.map { it.id })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Caret inside a collapsed region expands it.
   */
  @Test
  fun caretInsideACollapsedRegionExpandsIt() {
    val regions = listOf(fBody, classBody)
    assertEquals(mapOf(1L to true), Folding.toExpandForCaret(regions, fBody.start + 3))
    // At its edges the region stays collapsed, as IntelliJ.
    assertEquals(emptyMap(), Folding.toExpandForCaret(regions, fBody.start))
    assertEquals(emptyMap(), Folding.toExpandForCaret(regions, fBody.end))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Groups toggle together and never expands stays.
   */
  @Test
  fun groupsToggleTogetherAndNeverExpandsStays() {
    val first = fBody.copy(groupId = 7)
    val second = gBody.copy(groupId = 7)
    val fixed = classBody.copy(id = 9, expanded = false, neverExpands = true)
    val regions = listOf(first, second, fixed)
    assertEquals(mapOf(1L to true, 2L to true), Folding.toggle(regions, first, true))
    assertEquals(emptyMap(), Folding.toggle(regions, fixed, true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Collapse and expand at the caret line.
   */
  @Test
  fun collapseAndExpandAtTheCaretLine() {
    val regions = listOf(fBody.copy(expanded = true), classBody)
    // Line 2 is inside f and the class: f, the innermost, collapses.
    assertEquals(mapOf(1L to false), Folding.collapseAt(regions, 2, ::lineOf))
    assertEquals(mapOf(1L to true), Folding.expandAt(listOf(fBody), 1, ::lineOf))
    assertEquals(mapOf(1L to true), Folding.expandAt(listOf(fBody), 3, ::lineOf))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Collapsed by default shows collapsed on arrival.
   */
  @Test
  fun collapsedByDefaultShowsCollapsedOnArrival() {
    // The session sets expanded = !collapsedByDefault until the user toggles; such a region shows
    // as one row from the start.
    val arrived = fBody.copy(expanded = !true)
    assertEquals(4, VisualLines(starts, text.length, listOf(arrived)).rowCount)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Anchors at start lines of regions over lines.
   */
  @Test
  fun anchorsAtStartLinesOfRegionsOverLines() {
    val anchors = Folding.anchors(listOf(fBody.copy(expanded = true), gBody, classBody), ::lineOf)
    // g's body is on one line: no anchor; the class body wins line 0.
    assertEquals(setOf(0, 1), anchors.keys)
    assertEquals(3L, anchors.getValue(0).id)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Hidden lines map to the fold's row for stripe and gutter.
   */
  @Test
  fun hiddenLinesMapToTheFoldsRowForStripeAndGutter() {
    val visual = VisualLines(starts, text.length, listOf(fBody))
    // A mark on line 2 (hidden in f's body) sits on f's row 1; line 4 moves up to row 2.
    assertEquals(1, visual.visualRowOf(text.indexOf("int x")))
    assertEquals(2, visual.visualRowOf(text.indexOf("void g")))
    // A modified line 2 is drawn on row 1; lines 2..4 become rows 1..2; a deletion stays empty.
    val modified = ChangeLines(ChangeMarker(1, 0, 0, ChangeMarkers.MODIFIED), 2, 3)
    assertEquals(1 to 2, visual.rowRange(modified).let { it.line1 to it.line2 })
    assertEquals(
      1 to 3,
      visual.rowRange(modified.copy(line1 = 2, line2 = 5)).let { it.line1 to it.line2 },
    )
    assertEquals(
      1 to 1,
      visual.rowRange(modified.copy(line1 = 3, line2 = 3)).let { it.line1 to it.line2 },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Collapse with the caret inside moves it to the outermost region's start.
   */
  @Test
  fun collapseWithTheCaretInsideMovesItToTheOutermostRegionsStart() {
    val fOpen = fBody.copy(expanded = true)
    val inBody = text.indexOf("int x")
    // ⌘- in f's body: the caret goes to the region's start, so the caret effect keeps it collapsed.
    assertEquals(
      fOpen.start,
      Folding.caretAfterCollapse(listOf(fOpen, classBody), mapOf(1L to false), inBody),
    )
    // Collapse All: the outermost collapsed region wins.
    assertEquals(
      classBody.start,
      Folding.caretAfterCollapse(listOf(fOpen, classBody), mapOf(1L to false, 3L to false), inBody),
    )
    // At the region's start, or outside it, the caret stays.
    assertNull(Folding.caretAfterCollapse(listOf(fOpen), mapOf(1L to false), fOpen.start))
    assertNull(Folding.caretAfterCollapse(listOf(fOpen), mapOf(1L to false), 2))
    // Expanding moves nothing.
    assertNull(Folding.caretAfterCollapse(listOf(fBody), mapOf(1L to true), inBody))
  }
}
