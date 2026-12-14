package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TextAnnotationsTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/55
   *
   * The line numbers start after IntelliJ's empty annotation area and a gap, not at the island's
   * edge.
   */
  @Test
  fun withoutAnnotationsTheNumbersStartAfterTheEmptyAreaAndAGap() {
    val columns = TextAnnotations.columns(emptyList(), 4f, 4f, 5f)
    assertEquals(8f, columns.numbersLeft)
    assertEquals(emptyList(), columns.lefts)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Empty providers take no room.
   */
  @Test
  fun emptyProvidersTakeNoRoom() {
    assertEquals(8f, TextAnnotations.columns(listOf(0f, 0f), 4f, 4f, 5f).numbersLeft)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Columns get their text width plus the gap between annotations.
   */
  @Test
  fun columnsGetTheirTextWidthPlusTheGapBetweenAnnotations() {
    // Blame: an empty provider, then "01/12/26 demo" (100) and a 40 wide one.
    val columns = TextAnnotations.columns(listOf(0f, 100f, 40f), 4f, 4f, 5f)
    assertEquals(listOf(4f, 4f, 109f), columns.lefts)
    assertEquals(listOf(0f, 105f, 45f), columns.widths)
    assertEquals(158f, columns.numbersLeft)
    assertEquals(1, columns.columnAt(50f))
    assertEquals(2, columns.columnAt(109f))
    assertNull(columns.columnAt(2f))
    assertNull(columns.columnAt(154f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Offsets map to lines.
   */
  @Test
  fun offsetsMapToLines() {
    val starts = TextAnnotations.lineStarts("a\nbc\n\nd")
    assertEquals(listOf(0, 2, 5, 6), starts.toList())
    assertEquals(0, TextAnnotations.lineOf(starts, 1))
    assertEquals(1, TextAnnotations.lineOf(starts, 2))
    assertEquals(3, TextAnnotations.lineOf(starts, 7))
  }
}
