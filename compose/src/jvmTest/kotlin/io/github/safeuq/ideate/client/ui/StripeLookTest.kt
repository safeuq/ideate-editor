package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.graphics.Color
import io.github.safeuq.ideate.client.ui.theme.HIGH_CONTRAST
import io.github.safeuq.ideate.client.ui.theme.ISLANDS_DARK
import io.github.safeuq.ideate.client.ui.theme.UiTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** SquareStripeButtonLook's states (row 51 e). */
class StripeLookTest {
  private fun look(theme: UiTheme, visible: Boolean, focused: Boolean, hovered: Boolean) =
    stripeLook({ key -> checkNotNull(theme.color(key)) { key } }, visible, focused, hovered)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/8
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/225
   *
   * An open tool window whose button isn't focused is PUSHED, not the focused blue.
   */
  @Test
  fun highContrast() {
    assertEquals(
      StripeLook(Color(0xFF000000), Color(0xFF1AEBFF), null),
      look(HIGH_CONTRAST, visible = true, focused = false, hovered = false),
    )
    assertEquals(
      StripeLook(Color(0xFF3333FF), null, Color(0xFFFFFFFF)),
      look(HIGH_CONTRAST, visible = true, focused = true, hovered = true),
    )
    assertEquals(
      StripeLook(Color(0xFF000000), Color(0xFF1AEBFF), null),
      look(HIGH_CONTRAST, visible = false, focused = false, hovered = true),
    )
    assertEquals(
      StripeLook(null, null, null),
      look(HIGH_CONTRAST, visible = false, focused = false, hovered = false),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/8
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/225
   *
   * An open tool window whose button isn't focused is PUSHED, not the focused blue.
   */
  @Test
  fun islandsDark() {
    assertEquals(
      StripeLook(Color(0x29FFFFFF), Color(0x00191A1C), null),
      look(ISLANDS_DARK, visible = true, focused = false, hovered = false),
    )
    assertEquals(
      StripeLook(Color(0xFF3871E1), null, Color(0xFFFFFFFF)),
      look(ISLANDS_DARK, visible = true, focused = true, hovered = false),
    )
    assertEquals(
      StripeLook(Color(0x17FFFFFF), Color(0x00191A1C), null),
      look(ISLANDS_DARK, visible = false, focused = false, hovered = true),
    )
    assertEquals(
      StripeLook(null, null, null),
      look(ISLANDS_DARK, visible = false, focused = false, hovered = false),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/225
   *
   * Only tool window icons are tinted when focused.
   */
  @Test
  fun onlyToolWindowIconsAreTintedWhenFocused() {
    val white = androidx.compose.ui.graphics.Color.White
    kotlin.test.assertEquals(
      "colorize/FFFFFF/expui/toolwindows/project.svg",
      stripeIconPath("expui/toolwindows/project.svg", white),
    )
    kotlin.test.assertEquals(
      "icons/database/toolWindowDatabase.svg",
      stripeIconPath("icons/database/toolWindowDatabase.svg", white),
    )
    kotlin.test.assertEquals(
      "expui/toolwindows/project.svg",
      stripeIconPath("expui/toolwindows/project.svg", null),
    )
  }
}
