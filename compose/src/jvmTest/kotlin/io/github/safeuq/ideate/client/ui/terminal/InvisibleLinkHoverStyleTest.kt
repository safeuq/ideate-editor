package io.github.safeuq.ideate.client.ui.terminal

import io.github.safeuq.ideate.client.session.TextEffect
import kotlin.test.Test
import kotlin.test.assertEquals

class InvisibleLinkHoverStyleTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A hovered OSC 8 link gets `getDefaultHoveredLinkAttrs`: an underline in the default foreground
   * at `ColorUtil.withAlpha`'s truncated alpha, 102 (0.4) light and 127 (0.5) dark.
   */
  @Test
  fun hoveredInvisibleLinkIsUnderlinedInFadedForeground() {
    val light = invisibleLinkHoverStyle(0xFF112233, dark = false)
    assertEquals(TextEffect.LINE_UNDERSCORE, light.effect)
    assertEquals(0x66112233L, light.effectColor)
    assertEquals(0x7FBBBBBBL, invisibleLinkHoverStyle(0xFFBBBBBB, dark = true).effectColor)
    assertEquals(null, light.foreground)
  }
}
