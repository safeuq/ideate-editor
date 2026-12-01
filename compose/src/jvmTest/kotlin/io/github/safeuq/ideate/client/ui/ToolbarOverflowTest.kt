package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** Which toolbar buttons show before the » mark, as IntelliJ's `AutoLayoutStrategy` places them. */
class ToolbarOverflowTest {
  @Test fun hidesWhatDoesNotFit() = assertEquals(5, fitCount(List(8) { 24 }, 136, 12))

  @Test fun lastNeedsNoReserve() = assertEquals(3, fitCount(List(3) { 24 }, 72, 12))

  @Test fun nothingFits() = assertEquals(0, fitCount(listOf(24), 10, 12))
}
