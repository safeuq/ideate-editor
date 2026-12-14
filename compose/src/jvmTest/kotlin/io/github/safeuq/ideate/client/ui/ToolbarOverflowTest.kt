package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.test.Test
import kotlin.test.assertEquals

/** Which toolbar buttons show before the » mark, as IntelliJ's `AutoLayoutStrategy` places them. */
class ToolbarOverflowTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/214
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/246
   *
   * Hides what does not fit.
   */
  @Test fun hidesWhatDoesNotFit() = assertEquals(5, fitCount(List(8) { 24 }, 136, 12))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/214
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/246
   *
   * Last needs no reserve.
   */
  @Test fun lastNeedsNoReserve() = assertEquals(3, fitCount(List(3) { 24 }, 72, 12))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/214
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/246
   *
   * Nothing fits.
   */
  @Test fun nothingFits() = assertEquals(0, fitCount(listOf(24), 10, 12))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/246
   *
   * Row 97: toolbar popup positioning — horizontal left-aligns by default, right-aligns when the
   * tool window is on the right side (`ActionToolbarImpl.showAutoPopup`, IntelliJ 263).
   */
  @Test
  fun popupPositionRightAlignsForRightSide() {
    val window = IntSize(1920, 1080)
    val content = IntSize(300, 60)
    val ltr = LayoutDirection.Ltr

    // Left side: horizontal, x = anchor left (1600).
    assertEquals(
      IntOffset(1600, 50),
      calculateToolbarPopupPosition(
        anchorBounds = IntRect(1600, 50, 1800, 80),
        windowSize = window,
        layoutDirection = ltr,
        popupContentSize = content,
        vertical = false,
        rightSide = false,
      ),
    )

    // Right side: horizontal, x = anchor right (1800) - content width (300) = 1500.
    assertEquals(
      IntOffset(1500, 50),
      calculateToolbarPopupPosition(
        anchorBounds = IntRect(1600, 50, 1800, 80),
        windowSize = window,
        layoutDirection = ltr,
        popupContentSize = content,
        vertical = false,
        rightSide = true,
      ),
    )

    // Vertical: same for both sides, y anchored to toolbar bottom.
    assertEquals(
      IntOffset(1600, 400),
      calculateToolbarPopupPosition(
        anchorBounds = IntRect(1600, 400, 1800, 500),
        windowSize = window,
        layoutDirection = ltr,
        popupContentSize = IntSize(300, 100),
        vertical = true,
        rightSide = false,
      ),
    )
    assertEquals(
      IntOffset(1600, 400),
      calculateToolbarPopupPosition(
        anchorBounds = IntRect(1600, 400, 1800, 500),
        windowSize = window,
        layoutDirection = ltr,
        popupContentSize = IntSize(300, 100),
        vertical = true,
        rightSide = true,
      ),
    )
  }
}
