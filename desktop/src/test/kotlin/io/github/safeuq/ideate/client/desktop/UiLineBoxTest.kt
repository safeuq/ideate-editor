package io.github.safeuq.ideate.client.desktop

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.UiDensity
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.toolWindowTitle
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText
import java.io.File
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Wrapped UI text gets Swing's line box (row 171): Inter 13 lines are 13 + 4 = 17 apart with the
 * first baseline 13 below the top, Inter 12 lines 12 + 3 = 15, as `FontMetrics` gives JetBrains
 * Client. Single-line text (label()) keeps Compose's own box. Measured with the real Inter files
 * from the JBR (Skiko renders here; :compose:jvmTest has no Skiko native library).
 */
@OptIn(InternalComposeUiApi::class)
class UiLineBoxTest {
  init {
    // The app and runComposeUiTest do this themselves; without it these tests fail when run alone.
    registerSkikoComposeImplementation()
  }

  private val fonts =
    DesktopResources.fonts(File(requireNotNull(System.getProperty("jetbrains.client.lib"))))

  private fun measurer(density: Float) =
    TextMeasurer(createFontFamilyResolver(), Density(density), LayoutDirection.Ltr)

  private fun wrapped(style: TextStyle, density: Float) =
    measurer(density)
      .measure(
        "Customize IDE appearance and behavior: change themes and font size",
        style,
        constraints = Constraints(maxWidth = (150 * density).toInt()),
      )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/194
   *
   * Label keeps compose box.
   */
  @Test
  fun labelKeepsComposeBox() {
    // Today's box (label() on main, measured 2026-12-05): 16 px with the baseline at 12.860765 at
    // density 1, 31 px and 24.72153 at density 2, Regular and SemiBold alike.
    val today = mapOf(1f to (16 to 12.860765f), 2f to (31 to 24.72153f))
    for (weight in listOf(null, FontWeight.SemiBold)) {
      for ((density, expected) in today) {
        val layout =
          measurer(density)
            .measure("Build, Execution, Deployment", fonts.label().copy(fontWeight = weight))
        val actual = layout.size.height to layout.firstBaseline
        assertEquals(expected, actual, "Inter 13 ${weight ?: "Regular"} at density $density")
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/194
   *
   * Wrapped text has swing line box.
   */
  @Test
  fun wrappedTextHasSwingLineBox() {
    for ((size, pitch) in listOf(13f to 17, 12f to 15)) {
      for (density in listOf(1f, 2f, 2.625f)) {
        val layout = wrapped(fonts.uiWrappedText(size), density)
        val measured = layout.getLineBaseline(1) - layout.getLineBaseline(0)
        println(
          "Inter $size d $density: pitch $measured px, first baseline ${layout.firstBaseline}",
        )
        if (density != 2.625f) {
          assertEquals(pitch * density, measured, 0.01f, "Inter $size at density $density: pitch")
        }
      }
    }
    // Measured first baselines, Inter 13: 13.00007 at density 1, 25.683 at density 2. Skia snaps an
    // axis-aligned text's baseline to a whole device px when drawing, so the drawn one is rounded.
    for ((density, baseline) in listOf(1f to 13, 2f to 26)) {
      val layout = wrapped(fonts.uiWrappedText(13f), density)
      assertEquals(
        baseline,
        layout.firstBaseline.roundToInt(),
        "first baseline at density $density",
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/434
   *
   * Tool window title has swing line box.
   */
  @Test
  fun toolWindowTitleHasSwingLineBox() {
    // Row 182: the header's title takes Swing's line box (Inter 13: 17 high) so centring it in the
    // 41 high header puts its baseline 25 below the header's top.
    val savedDensity = Islands.density
    Islands.density = UiDensity.NORMAL
    try {
      assertEquals(17.sp, fonts.toolWindowTitle().lineHeight)
    } finally {
      Islands.density = savedDensity
    }
  }
}
