package io.github.safeuq.ideate.client.desktop

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.counterSpareRoom
import io.github.safeuq.ideate.client.ui.popup.listPopupMinimumWidth
import io.github.safeuq.ideate.client.ui.settingsTreeTextWidth
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.stringWidth
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `stringWidth` gives Swing's `FontMetrics.stringWidth` with the real Inter files from the JBR
 * (Skiko renders here; :compose:jvmTest has no Skiko native library).
 */
@OptIn(InternalComposeUiApi::class)
class StringWidthTest {
  init {
    // The app and runComposeUiTest do this themselves; without it these tests fail when run alone.
    registerSkikoComposeImplementation()
  }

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
      assertEquals(
        91,
        measurer.stringWidth("Session name:", bold, Density(density)),
        "density $density",
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/501
   *
   * Labels as wide as JetBrains Client 263.7307.200 measured them (each label's preferred width
   * less its insets). Swing doesn't kern: with kerning "Text" is 26, "Tests" 33, "Markdown" 64.
   */
  @Test
  fun labelsAreAsWideAsJetBrainsClients() {
    val measured =
      mapOf(
        // Search Everywhere's tabs and result row
        "All" to 15,
        "Classes" to 48,
        "Files" to 28,
        "Symbols" to 53,
        "Actions" to 46,
        "Text" to 28,
        "src" to 19,
        // Project's header tabs
        "Project" to 43,
        "Packages" to 60,
        "Project Files" to 75,
        "Production" to 67,
        "Tests" to 34,
        "Markdown" to 65,
        "Open Files" to 65,
        "Scratches and Consoles" to 149,
        // the status bar and the Keyboard Shortcut dialog
        "LF" to 15,
        "1:1" to 16,
        "UTF-8" to 40,
        "Already assigned to:" to 125,
      )
    for (density in listOf(1f, 2f, 2.625f)) {
      val measurer = TextMeasurer(createFontFamilyResolver(), Density(density), LayoutDirection.Ltr)
      assertEquals(
        measured,
        measured.mapValues { measurer.stringWidth(it.key, fonts.label(), Density(density)) },
        "density $density",
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/501
   *
   * A list popup is at least as wide as JBList's empty text "Nothing to show"
   * (`JBList.getPreferredSize`): JetBrains Client's Show List of Tabs with "Remote", "Remote (2)",
   * "Remote (3)" was 108 wide while its widest row was 101.
   */
  @Test
  fun aListPopupIsAtLeastItsEmptyTextWide() {
    for (density in listOf(1f, 2f)) {
      val measurer = TextMeasurer(createFontFamilyResolver(), Density(density), LayoutDirection.Ltr)
      assertEquals(
        108,
        measurer.listPopupMinimumWidth(fonts.label(), Density(density)),
        "density $density",
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/501
   *
   * Settings' widest row, "Build, Execution, Deployment", has a 187 wide text in JetBrains Client,
   * which makes the tree 244 with its scroll bar; the bare text is 184.3.
   */
  @Test
  fun theSettingsTreesWidestTextIsTheClients() {
    for (density in listOf(1f, 2f)) {
      val measurer = TextMeasurer(createFontFamilyResolver(), Density(density), LayoutDirection.Ltr)
      val topLevel = fonts.label().copy(fontWeight = FontWeight.SemiBold)
      assertEquals(
        187.dp,
        measurer.settingsTreeTextWidth("Build, Execution, Deployment", topLevel, Density(density)),
        "density $density",
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/501
   *
   * The counter's spare room is in whole dp at every density (`CounterLabel` measures with
   * `FontMetrics.stringWidth`). By that rule, not measured: "+1" is 15 and the widest digit 17.
   */
  @Test
  fun theCountersSpareRoomIsTheSameAtEveryDensity() {
    for (density in listOf(1f, 2f, 2.625f)) {
      val measurer = TextMeasurer(createFontFamilyResolver(), Density(density), LayoutDirection.Ltr)
      assertEquals(
        listOf(2, 2),
        listOf(1 to "+1", 10 to "+10").map { (number, text) ->
          measurer.counterSpareRoom(number, text, fonts.label(), Density(density))
        },
        "density $density",
      )
    }
  }
}
