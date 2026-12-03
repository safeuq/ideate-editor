package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** IntelliJ's line metrics (EditorView.createNewMetrics) for JetBrains Mono, line spacing 1.2. */
class EditorLineMetricsTest {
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

  @Test
  fun textIsDrawnSoItsGlyphsSitOnTheBaseline() {
    // JetBrains Mono 12 at density 2 reports its first baseline at 24.8 px and Skia draws the
    // glyphs at 24: for a baseline at 30 px the layout goes 6 px down, not 5.2 (1 px too high).
    assertEquals(6f, textTop(30f, 24.799927f))
  }
}
