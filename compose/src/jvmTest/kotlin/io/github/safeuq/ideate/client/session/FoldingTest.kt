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

  @Test
  fun regionOnOneLineKeepsTheRowCount() {
    val visual = VisualLines(starts, text.length, listOf(gBody))
    assertEquals(6, visual.rowCount)
    assertEquals("  void g() {...}", visual.text(4, text))
  }

  @Test
  fun regionInsideACollapsedOneIsHiddenWithIt() {
    val visual =
      VisualLines(starts, text.length, listOf(fBody, gBody, classBody.copy(expanded = false)))
    assertEquals(1, visual.rowCount)
    assertEquals("class A {...}", visual.text(0, text))
    assertEquals(listOf(3L), visual.collapsed.map { it.id })
  }

  @Test
  fun caretInsideACollapsedRegionExpandsIt() {
    val regions = listOf(fBody, classBody)
    assertEquals(mapOf(1L to true), Folding.toExpandForCaret(regions, fBody.start + 3))
    // At its edges the region stays collapsed, as IntelliJ.
    assertEquals(emptyMap(), Folding.toExpandForCaret(regions, fBody.start))
    assertEquals(emptyMap(), Folding.toExpandForCaret(regions, fBody.end))
  }

  @Test
  fun groupsToggleTogetherAndNeverExpandsStays() {
    val first = fBody.copy(groupId = 7)
    val second = gBody.copy(groupId = 7)
    val fixed = classBody.copy(id = 9, expanded = false, neverExpands = true)
    val regions = listOf(first, second, fixed)
    assertEquals(mapOf(1L to true, 2L to true), Folding.toggle(regions, first, true))
    assertEquals(emptyMap(), Folding.toggle(regions, fixed, true))
  }

  @Test
  fun collapseAndExpandAtTheCaretLine() {
    val regions = listOf(fBody.copy(expanded = true), classBody)
    // Line 2 is inside f and the class: f, the innermost, collapses.
    assertEquals(mapOf(1L to false), Folding.collapseAt(regions, 2, ::lineOf))
    assertEquals(mapOf(1L to true), Folding.expandAt(listOf(fBody), 1, ::lineOf))
    assertEquals(mapOf(1L to true), Folding.expandAt(listOf(fBody), 3, ::lineOf))
  }

  @Test
  fun collapsedByDefaultShowsCollapsedOnArrival() {
    // The session sets expanded = !collapsedByDefault until the user toggles; such a region shows
    // as one row from the start.
    val arrived = fBody.copy(expanded = !true)
    assertEquals(4, VisualLines(starts, text.length, listOf(arrived)).rowCount)
  }

  @Test
  fun anchorsAtStartLinesOfRegionsOverLines() {
    val anchors = Folding.anchors(listOf(fBody.copy(expanded = true), gBody, classBody), ::lineOf)
    // g's body is on one line: no anchor; the class body wins line 0.
    assertEquals(setOf(0, 1), anchors.keys)
    assertEquals(3L, anchors.getValue(0).id)
  }
}
