package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isPopup
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/320
 *
 * A menu with no rows (the backend's answer failed, or every row was hidden) shows nothing and
 * closes, as IntelliJ's `ActionPopupMenuImpl.show`; it was an empty 180 × 12 menu window.
 */
@OptIn(ExperimentalTestApi::class)
class EmptyMenuTest {
  @Test
  fun anEmptyMenuShowsNothingAndCloses() {
    var closed = 0
    showUi(400, 400, { MenuAt(Offset(50f, 50f), { emptyList() }, close = { closed++ }) }) {
      onAllNodes(isPopup()).fetchSemanticsNodes().let { assertEquals(0, it.size) }
      assertEquals(1, closed)
    }
  }

  @Test
  fun aMenuWithRowsShowsAndStaysOpen() {
    var closed = 0
    showUi(
      400,
      400,
      { MenuAt(Offset(50f, 50f), { listOf(MenuItem("Copy")) }, close = { closed++ }) },
    ) {
      onAllNodes(isPopup()).fetchSemanticsNodes().let { assertEquals(1, it.size) }
      assertEquals(0, closed)
    }
  }
}
