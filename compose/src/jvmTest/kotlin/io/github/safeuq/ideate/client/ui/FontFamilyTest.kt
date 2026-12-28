package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.text.font.FontFamily
import io.github.safeuq.ideate.client.session.EditorFont
import io.github.safeuq.ideate.client.session.EditorScheme.Companion.toModel
import io.github.safeuq.ideate.client.session.FontShape
import io.github.safeuq.ideate.client.ui.theme.ClientFonts
import io.github.safeuq.ideate.client.ui.theme.InstalledFont
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The font family of IntelliJ's settings. The line numbers are JetBrains Client 263.7307.200's on
 * macOS; the shapes are what Java reports there.
 */
class FontFamilyTest {
  private val menlo = shape(ascent = 0.9282f, descent = 0.2358f)
  private val courierNew = shape(ascent = 0.8325f, descent = 0.3003f)
  private val fonts =
    ClientFonts(FontFamily.Monospace, FontFamily.SansSerif) { name ->
      when (name) {
        "Menlo" -> InstalledFont(FontFamily.Serif, menlo)
        "Courier New" -> InstalledFont(FontFamily.Cursive, courierNew)
        else -> null
      }
    }

  private fun shape(ascent: Float, descent: Float) =
    FontShape(
      ascent = ascent,
      descent = descent,
      leading = 0f,
      underlineOffset = 1 / 18f,
      underlineThickness = 1 / 12f,
      strikeoutOffset = ascent * 0.4f,
      strikeoutThickness = 1 / 12f,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/497
   *
   * The editor in Menlo and the terminal in Courier New: each line is as high as its own font asks.
   */
  @Test
  fun anInstalledFamilyGivesItsOwnLine() {
    val editor = fonts.find(EditorFont(family = "Menlo"))
    val terminal = fonts.find(EditorFont(lineSpacing = 1f, family = "Courier New"))
    assertEquals(FontFamily.Serif, fonts.family(editor))
    assertEquals(FontFamily.Cursive, fonts.family(terminal))
    assertEquals(21 to 15, EditorLineMetrics.of(editor).let { it.lineHeight to it.baseline })
    assertEquals(15 to 11, EditorLineMetrics.of(terminal).let { it.lineHeight to it.baseline })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/497
   *
   * A family that isn't installed, or none, is JetBrains Mono with the numbers it always had.
   */
  @Test
  fun aMissingFamilyIsJetBrainsMono() {
    for (family in listOf("No Such Editor", null)) {
      val editor = fonts.find(EditorFont(family = family))
      assertEquals(EditorFont(), editor)
      assertEquals(FontFamily.Monospace, fonts.family(editor))
      assertEquals(22 to 16, EditorLineMetrics.of(editor).let { it.lineHeight to it.baseline })
      val terminal = fonts.find(EditorFont(lineSpacing = 1f, family = family))
      assertEquals(18 to 14, EditorLineMetrics.of(terminal).let { it.lineHeight to it.baseline })
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/497
   *
   * `FontDesignMetrics` rounds the leading together with the descent. Monaco 13: ascent 13, descent
   * 4 and leading 1 make 18, times 1.2 is 22; 4 + (22 - 18) / 2 = 6 under the baseline.
   */
  @Test
  fun aFontsLeadingMakesTheLineHigher() {
    val monaco = shape(ascent = 1f, descent = 0.25f).copy(leading = 0.0835f)
    val line = EditorLineMetrics.of(EditorFont(shape = monaco))
    assertEquals(22 to 16, line.lineHeight to line.baseline)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/497
   *
   * At size 26 on a 2x screen: Menlo's underline is 1.44 (26 / 18) under the baseline, so 1.0;
   * JetBrains Mono's is 4.03, so 4.0. The strikeouts are at 9.65 and 8.32.
   */
  @Test
  fun theLinesOfAnEffectComeFromTheFont() {
    val effect = io.github.safeuq.ideate.client.session.TextEffect.LINE_UNDERSCORE
    assertEquals(1f, underlineOf(effect, 26f, 12f, 2f, menlo).top)
    assertEquals(4f, underlineOf(effect, 26f, 12f, 2f).top)
    assertEquals(-9.5f, strikeoutOf(26f, 2f, menlo).top)
    assertEquals(-8f, strikeoutOf(26f, 2f).top)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/497
   *
   * The backend is told the family that is drawn, for the code in its dialogs.
   */
  @Test
  fun theBackendGetsTheFamily() {
    assertEquals(
      listOf("Menlo"),
      fonts.find(EditorFont(family = "Menlo")).toModel().effectiveFontFamilies,
    )
    assertEquals(
      listOf("JetBrains Mono"),
      fonts.find(EditorFont(family = "No Such Editor")).toModel().effectiveFontFamilies,
    )
  }
}
