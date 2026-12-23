package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Density
import com.jetbrains.rd.ide.model.DualColor
import com.jetbrains.rd.ide.model.RgbaColor
import io.github.safeuq.ideate.client.ui.theme.ClientFonts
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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/561
   *
   * Android puts letters on whole pixels unless the style asks otherwise; only a device shows it.
   */
  @OptIn(InternalComposeUiApi::class)
  @Test
  fun `text asks Android for letter positions between whole pixels`() {
    registerSkikoComposeImplementation()
    val painter =
      LuxPainter(
        LuxImages(),
        ClientFonts(FontFamily.Monospace, FontFamily.SansSerif),
        createFontFamilyResolver(),
        Density(2f),
      )
    assertEquals(TextMotion.Animated, painter.textStyle(null).textMotion)
  }
}
