package io.github.safeuq.ideate.client.ui.component

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import io.github.safeuq.ideate.client.ui.BesideList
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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1129
   *
   * The numbers of a phone 2460 px high, for eight earlier searches of a docked field from 2050 to
   * 2128: they end over the field, not on it.
   */
  @Test
  fun aListOfADockedFieldLeavesItFree() {
    val at =
      InDockRoom(PopupPlacement(IntOffset(0, 84), flipBy = 84), IntSize(1080, 2413))
        .calculatePosition(
          IntRect(0, 2050, 1080, 2128),
          IntSize(200_000, 200_000),
          LayoutDirection.Ltr,
          IntSize(330, 562),
        )
    assertEquals(IntOffset(0, 1488), at)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/990
   *
   * The coverage hint is measured against its window, here from 300 to 780 of a screen 1200 high.
   * The editor begins 80 under the window's top. With no room below, the hint ends at the line's
   * top; where it fits on neither side it goes to the one with more room and stays in the window.
   */
  @Test
  fun aHintStaysInsideItsWindow() {
    fun top(lineTop: Int, height: Int) =
      PopupPlacement(IntOffset(0, lineTop + 22), flipBy = 22, window = -80..400)
        .calculatePosition(
          IntRect(0, 380, 900, 780),
          IntSize(2000, 1200),
          LayoutDirection.Ltr,
          IntSize(134, height),
        )
        .y
    assertEquals(380 + 122, top(lineTop = 100, height = 78), "room below")
    assertEquals(380 + 330 - 78, top(lineTop = 330, height = 78), "above the line")
    assertEquals(300, top(lineTop = 200, height = 300), "more room above")
    assertEquals(780 - 330, top(lineTop = 60, height = 330), "more room below")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1017
   *
   * A hint that goes above the caret's line first, in the same window from 300 to 780: under the
   * line with no room above in the window, though the screen has room there.
   */
  @Test
  fun aHintAboveTheLineStaysInsideItsWindow() {
    fun top(lineTop: Int, height: Int) =
      PopupPlacement(IntOffset(0, lineTop), flipBy = 22, above = true, window = -80..400)
        .calculatePosition(
          IntRect(0, 380, 900, 780),
          IntSize(2000, 1200),
          LayoutDirection.Ltr,
          IntSize(134, height),
        )
        .y
    assertEquals(380 + 100 - 78, top(lineTop = 100, height = 78), "room above")
    assertEquals(380 + 22, top(lineTop = 0, height = 100), "under the line")
    assertEquals(780 - 330, top(lineTop = 60, height = 330), "more room below")
    assertEquals(300, top(lineTop = 200, height = 300), "more room above")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/953
   *
   * Parameter Info beside the completion list, in a window from 300 to 780: over the line with 70
   * to spare, else 10 under the list, or over the line if that isn't on the screen. With the list
   * over the line it goes under it, or 10 over the list.
   */
  @Test
  fun parameterInfoLeavesTheCompletionListFree() {
    fun place(lineTop: Int, list: IntRect?, isListAbove: Boolean = false, screen: Int = 1200) =
      BesideList(IntOffset(50, lineTop), 22, -80..400, list, isListAbove, 50, 70, 10)
        .calculatePosition(
          IntRect(0, 380, 900, 780),
          IntSize(2000, screen),
          LayoutDirection.Ltr,
          IntSize(134, 30),
        )
    val under = IntRect(40, 422, 440, 622)
    assertEquals(IntOffset(50, 380 + 20 - 30), place(20, under), "over the line")
    assertEquals(IntOffset(40, 632), place(19, under), "under the list")
    assertEquals(IntOffset(50, 369), place(19, under, screen = 661), "no room under the list")
    assertEquals(IntOffset(50, 369), place(19, null), "a small screen")
    val over = IntRect(40, 450, 440, 650)
    assertEquals(IntOffset(50, 672), place(270, over, isListAbove = true), "under the line")
    assertEquals(IntOffset(40, 410), place(300, over, isListAbove = true), "over the list")
  }
}
