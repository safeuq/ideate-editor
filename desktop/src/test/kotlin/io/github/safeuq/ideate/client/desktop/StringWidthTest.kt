package io.github.safeuq.ideate.client.desktop

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import io.github.safeuq.ideate.client.ui.popup.listPopupMinimumWidth
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.stringWidth
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `stringWidth` gives Swing's `FontMetrics.stringWidth` with the real Inter files from the JBR
 * (Skiko renders here; :compose:jvmTest has no Skiko native library).
 */
class StringWidthTest {
  private val fonts =
    DesktopResources.fonts(File(requireNotNull(System.getProperty("jetbrains.client.lib"))))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Rename Session's bold "Session name:" is 91 wide as JetBrains Client measured, at density 1 and
   * 2 alike; Compose's own width rounds each glyph up to a pixel first (92, and 91.5 at 2).
   */
  @Test
  fun aLabelIsSwingsWidthAtEveryDensity() {
    for (density in listOf(1f, 2f, 2.625f)) {
      val measurer = TextMeasurer(createFontFamilyResolver(), Density(density), LayoutDirection.Ltr)
      val bold = fonts.label().copy(fontWeight = FontWeight.Bold)
      assertEquals(91, measurer.stringWidth("Session name:", bold), "density $density")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A list popup is at least as wide as JBList's empty text "Nothing to show"
   * (`JBList.getPreferredSize`): JetBrains Client's Show List of Tabs with "Remote", "Remote (2)",
   * "Remote (3)" was 108 wide while its widest row was 101. Ideate gets 107: Skia's advance of
   * "Nothing to show" is 101.0, Swing's 101.157
   * (https://github.com/safeuq/ideate-editor/issues/501).
   */
  @Test
  fun aListPopupIsAtLeastItsEmptyTextWide() {
    for (density in listOf(1f, 2f)) {
      val measurer = TextMeasurer(createFontFamilyResolver(), Density(density), LayoutDirection.Ltr)
      assertEquals(107, measurer.listPopupMinimumWidth(fonts.label()), "density $density")
    }
  }
}
