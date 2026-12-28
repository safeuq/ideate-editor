package io.github.safeuq.ideate.client.desktop

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.session.EditorFont
import io.github.safeuq.ideate.client.ui.EditorLineMetrics
import io.github.safeuq.ideate.client.ui.textTop
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The fonts of this computer. A family that isn't there is left out: only macOS has them all. */
@OptIn(InternalComposeUiApi::class)
class InstalledFontTest {
  init {
    registerSkikoComposeImplementation()
  }

  private val fonts =
    DesktopResources.fonts(File(requireNotNull(System.getProperty("jetbrains.client.lib"))))

  private fun installed(name: String, lineSpacing: Float = 1.2f): EditorFont? =
    fonts.find(EditorFont(lineSpacing = lineSpacing, family = name)).takeIf { it.family != null }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/497
   *
   * Lines as JetBrains Client 263.7307.200 measured them: Menlo in the editor, Courier New in the
   * terminal.
   */
  @Test
  fun linesAreAsHighAsJetBrainsClients() {
    installed("Menlo")?.let { font ->
      assertEquals(21 to 15, EditorLineMetrics.of(font).let { it.lineHeight to it.baseline })
    }
    installed("Courier New", lineSpacing = 1f)?.let { font ->
      assertEquals(15 to 11, EditorLineMetrics.of(font).let { it.lineHeight to it.baseline })
    }
    assertNull(installed("No Such Editor"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/497
   *
   * The letters stand on the baseline, which the caret, underlines and hints are placed by: the
   * lowest row of an "H" is the one above it.
   */
  @Test
  fun lettersStandOnTheBaseline() {
    val wrong = mutableListOf<String>()
    for (name in listOf("Menlo", "Courier New", "Monaco", "PT Mono", "Andale Mono")) {
      val found = installed(name) ?: continue
      for (density in listOf(1f, 2f)) for (size in 9..20) {
        val font = found.copy(size = size.toFloat())
        val lowest = lowestRow(font, density)
        if (lowest != BASELINE - 1) wrong += "$name $size at $density: $lowest"
      }
    }
    assertEquals(emptyList(), wrong)
  }

  private fun lowestRow(font: EditorFont, density: Float): Int {
    val screen = Density(density)
    val measurer = TextMeasurer(createFontFamilyResolver(), screen, LayoutDirection.Ltr)
    val style = TextStyle(Color.Black, font.size.sp, fontFamily = fonts.family(font))
    val text = measurer.measure("H", style)
    val image = ImageBitmap(100, 100)
    CanvasDrawScope().draw(screen, LayoutDirection.Ltr, Canvas(image), Size(100f, 100f)) {
      drawText(text, topLeft = Offset(0f, textTop(BASELINE.toFloat(), text, font)))
    }
    val pixels = image.toPixelMap()
    // A thin leg between two columns is pale (PT Mono 10), a trace under the edge is paler still.
    return (0 until 100).last { y -> (0 until 100).any { x -> pixels[x, y].alpha > 0.25f } }
  }

  private companion object {
    const val BASELINE = 60
  }
}
