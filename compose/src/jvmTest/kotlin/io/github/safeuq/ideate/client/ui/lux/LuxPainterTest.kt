package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Density
import com.jetbrains.rd.ide.model.DualColor
import com.jetbrains.rd.ide.model.LxClipStateChange
import com.jetbrains.rd.ide.model.LxColorPaint
import com.jetbrains.rd.ide.model.LxDrawOperation
import com.jetbrains.rd.ide.model.LxFillShapeCommand
import com.jetbrains.rd.ide.model.LxPaintStateChange
import com.jetbrains.rd.ide.model.LxRectShape
import com.jetbrains.rd.ide.model.LxShape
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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/669
   *
   * A part painted again at density 1.5, whose clip starts and ends on half pixels, leaves nothing
   * of its old colour at the edges.
   */
  @OptIn(InternalComposeUiApi::class)
  @Test
  fun `a part painted again leaves no edge of its old colour`() {
    registerSkikoComposeImplementation()
    val painter =
      LuxPainter(
        LuxImages(),
        ClientFonts(FontFamily.Monospace, FontFamily.SansSerif),
        createFontFamilyResolver(),
        Density(1.5f),
      )
    val bitmap = ImageBitmap(60, 60)
    fun fill(shade: Int, clip: LxShape?) =
      painter.paint(
        Canvas(bitmap),
        luxScreenScale,
        listOf(
          LxDrawOperation(
            LxFillShapeCommand(LxRectShape(0.0, 0.0, 60.0, 60.0)),
            listOf(
              LxClipStateChange(clip),
              LxPaintStateChange(LxColorPaint(RgbaColor(shade, shade, shade, 255))),
            ),
          ),
        ),
      )
    val part = LxRectShape(10.5, 10.5, 30.0, 30.0)
    fill(255, null)
    fill(0, part)
    fill(255, part)
    val pixels = bitmap.toPixelMap()
    assertEquals(
      setOf(Color.White),
      (0 until 60).flatMap { x -> (0 until 60).map { y -> pixels[x, y] } }.toSet(),
    )
  }
}
