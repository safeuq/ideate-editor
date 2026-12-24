package io.github.safeuq.ideate.client.ui.component

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.test.Test
import kotlin.test.assertEquals

/** [PopupPlacement]: a popup under the caret's line. */
class PopupPlacementTest {
  /** The top of a popup [height] high, in a window 1200 high, for a line from 432 to 464. */
  private fun top(height: Int) =
    PopupPlacement(IntOffset(100, 464), flipBy = 32)
      .calculatePosition(
        IntRect.Zero,
        IntSize(2000, 1200),
        LayoutDirection.Ltr,
        IntSize(700, height),
      )
      .y

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/717
   *
   * 750 fits neither below (736) nor above (432): it ends at the window's bottom, not at its top
   * over the line. IntelliJ's `getLocationAboveEditorLineIfPopupIsClippedAtTheBottom`.
   */
  @Test
  fun aPopupThatFitsNowhereStaysBelow() {
    assertEquals(464, top(700))
    assertEquals(450, top(750))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/717
   *
   * With the line further down there is room above, and it goes there.
   */
  @Test
  fun aPopupWithRoomAboveGoesThere() {
    val placement = PopupPlacement(IntOffset(100, 964), flipBy = 32)
    val at =
      placement.calculatePosition(
        IntRect.Zero,
        IntSize(2000, 1200),
        LayoutDirection.Ltr,
        IntSize(700, 750),
      )
    assertEquals(IntOffset(100, 182), at)
  }
}
