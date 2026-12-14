package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.ui.graphics.Color
import com.jetbrains.rd.ide.model.DualColor
import com.jetbrains.rd.ide.model.RgbaColor
import io.github.safeuq.ideate.client.ui.theme.LafManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class LuxPainterTest {
  @AfterTest fun backToDark() = LafManager.setCurrentLookAndFeel(LafManager.defaultDarkTheme)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * A DualColor gives its light half in a light theme and its dark half in a dark one.
   */
  @Test
  fun `a DualColor gives its light half in a light theme and its dark half in a dark one`() {
    val color = DualColor(RgbaColor(255, 255, 255, 255), RgbaColor(0, 0, 0, 255))
    LafManager.setCurrentLookAndFeel(LafManager.defaultLightTheme)
    assertEquals(Color.White, resolveLuxColor(color))
    LafManager.setCurrentLookAndFeel(LafManager.defaultDarkTheme)
    assertEquals(Color.Black, resolveLuxColor(color))
  }
}
