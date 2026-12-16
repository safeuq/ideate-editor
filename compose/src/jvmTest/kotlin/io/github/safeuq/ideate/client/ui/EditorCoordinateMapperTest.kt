package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class EditorCoordinateMapperTest {
  // JetBrains Client, normal density: line height 22, the logpoint box a 62 px block inlay above
  // line 4 (0-based). Measured line tops 0, 22, 44, 66, 150, 172
  // (docs/plans/logpoint-inline-box.md).
  private val plain = EditorCoordinateMapper(lineHeight = 22, visibleLineCount = 10)
  private val logpoint =
    EditorCoordinateMapper(
      lineHeight = 22,
      visibleLineCount = 10,
      blockInlaysAbove = mapOf(4 to 62),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/460
   *
   * Without inlays a line starts at line × line height, and y maps back to its line.
   */
  @Test
  fun withoutInlaysLinesAreLineHeightApart() {
    assertEquals(listOf(0, 22, 44, 66, 88, 110), (0..5).map(plain::visualLineToY))
    assertContentEquals(intArrayOf(88, 110), plain.visualLineToYRange(4))
    assertEquals(listOf(0, 0, 0, 1, 4, 4), listOf(-5, 0, 21, 22, 88, 109).map(plain::yToVisualLine))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/460
   *
   * An inlay above a line pushes that line and every later line down by its height.
   */
  @Test
  fun anInlayAboveALinePushesItAndLaterLinesDown() {
    assertEquals(listOf(0, 22, 44, 66, 150, 172), (0..5).map(logpoint::visualLineToY))
    assertContentEquals(intArrayOf(150, 172), logpoint.visualLineToYRange(4))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/460
   *
   * A y inside the inlay belongs to the line below it, as in
   * `EditorCoordinateMapper.yToVisualLine`.
   */
  @Test
  fun aYInsideTheInlayBelongsToTheLineBelowIt() {
    assertEquals(3, logpoint.yToVisualLine(87))
    assertEquals(listOf(4, 4, 4, 4), listOf(88, 120, 149, 171).map(logpoint::yToVisualLine))
    assertEquals(5, logpoint.yToVisualLine(172))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/460
   *
   * Past the last line, y keeps counting whole lines.
   */
  @Test
  fun pastTheLastLineYKeepsCountingLines() {
    // 10 lines end at 10 × 22 + 62 = 282.
    assertEquals(282, logpoint.visualLineToY(10))
    assertEquals(listOf(9, 10, 11), listOf(281, 282, 304).map(logpoint::yToVisualLine))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/460
   *
   * A line's list item starts above its inlays, and a scroll y maps to an item and the px into it.
   */
  @Test
  fun scrollPositionsCountTheInlayInItsLinesItem() {
    assertEquals(listOf(66, 88, 172), listOf(3, 4, 5).map(logpoint::itemTop))
    assertEquals(98, logpoint.scrollY(firstIndex = 4, firstOffset = 10))
    assertEquals(
      listOf(0 to 0, 3 to 21, 4 to 0, 4 to 70, 5 to 0),
      listOf(-3, 87, 88, 158, 172).map(logpoint::scrollPosition),
    )
    assertEquals(listOf(4 to 0, 4 to 21, 5 to 0), listOf(88, 109, 110).map(plain::scrollPosition))
  }
}
