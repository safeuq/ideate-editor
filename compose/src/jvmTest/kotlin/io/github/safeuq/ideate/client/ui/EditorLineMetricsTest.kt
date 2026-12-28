package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** IntelliJ's line metrics (EditorView.createNewMetrics) for JetBrains Mono, line spacing 1.2. */
class EditorLineMetricsTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/322
   *
   * Size12 is what jet brains client measured.
   */
  @Test
  fun size12IsWhatJetBrainsClientMeasured() {
    // Font height 13 + 4 = 17; ceil(17 × 1.2) = 21; descent 4 + (21 − 17) / 2 = 6.
    assertEquals(
      EditorLineMetrics(
        lineHeight = 21,
        baseline = 15,
        descent = 6,
        caretTop = 2,
        caretHeight = 17,
      ),
      EditorLineMetrics.of(12f, 1.2f),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/393
   *
   * Full line height caret.
   */
  @Test
  fun fullLineHeightCaret() {
    // IS_FULL_LINE_HEIGHT_CURSOR (EditorView.java:829, 847-850): the caret starts at the line's
    // top and is the line height; the rest of the metrics do not change.
    assertEquals(
      EditorLineMetrics(
        lineHeight = 21,
        baseline = 15,
        descent = 6,
        caretTop = 0,
        caretHeight = 21,
      ),
      EditorLineMetrics.of(12f, 1.2f, fullLineHeightCaret = true),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/322
   *
   * Size13.
   */
  @Test
  fun size13() {
    // Font height 14 + 4 = 18; ceil(18 × 1.2) = 22; descent 4 + 2 = 6.
    assertEquals(
      EditorLineMetrics(
        lineHeight = 22,
        baseline = 16,
        descent = 6,
        caretTop = 2,
        caretHeight = 18,
      ),
      EditorLineMetrics.of(13f, 1.2f),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/322
   *
   * Text is drawn so its glyphs sit on the baseline.
   */
  @Test
  fun textIsDrawnSoItsGlyphsSitOnTheBaseline() {
    // JetBrains Mono 12 at density 2 reports its first baseline at 24.8 px and Skia draws the
    // glyphs at 24: for a baseline at 30 px the layout goes 6 px down, not 5.2 (1 px too high).
    assertEquals(6f, textTop(30f, 24.799927f, 24f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/850
   *
   * The glyphs' place is the rounded ascent, above or below what the layout reports: the text was 1
   * px too low at size 13, the terminal's.
   */
  @Test
  fun textOfEverySizeSitsOnTheBaseline() {
    // Font size in px, the baseline the layout reports, the row Skia draws the glyphs on.
    listOf(
        Triple(13f, 13.09996f, 13),
        Triple(20f, 19.999939f, 20),
        Triple(26f, 26.19992f, 27),
        Triple(28f, 28.599915f, 29),
        Triple(32f, 32.399902f, 33),
        Triple(36f, 37.19989f, 37),
        Triple(34.125f, 34.762398f, 35),
        Triple(39f, 39.29988f, 40),
      )
      .forEach { (pixels, reported, drawn) ->
        assertEquals(50f - drawn, textTop(50f, reported, pixels), "$pixels px")
      }
  }
}
