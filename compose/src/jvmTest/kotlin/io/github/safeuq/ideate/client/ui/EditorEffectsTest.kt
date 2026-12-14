package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.TextEffect
import kotlin.test.Test
import kotlin.test.assertEquals

/** IntelliJ's effect geometry for JetBrains Mono 12 with 5 units under the baseline. */
class EditorEffectsTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/52
   *
   * Effect thickness and offset on a HiDPI screen, as IntelliJ's EffectPainter2D scales them.
   */
  @Test
  fun onAHiDpiScreen() {
    assertEquals(EffectLine(1.5f, 0.5f), underlineOf(TextEffect.LINE_UNDERSCORE, 12f, 5f, 2f))
    assertEquals(EffectLine(1.5f, 1.5f), underlineOf(TextEffect.BOLD_LINE_UNDERSCORE, 12f, 5f, 2f))
    assertEquals(EffectLine(1.5f, 1.5f), underlineOf(TextEffect.BOLD_DOTTED_LINE, 12f, 5f, 2f))
    // The wave rounds up: 3 × 0.923 = 2.77 → 3; offset 1.86 → 2.
    assertEquals(EffectLine(2f, 3f), underlineOf(TextEffect.WAVE_UNDERSCORE, 12f, 5f, 2f))
    assertEquals(EffectLine(-3.5f, 0.5f), strikeoutOf(12f, 2f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/52
   *
   * Effects at density 1: one unit thick, the wave's offset three units below the baseline.
   */
  @Test
  fun onAPlainScreen() {
    assertEquals(EffectLine(1f, 1f), underlineOf(TextEffect.LINE_UNDERSCORE, 12f, 5f, 1f))
    assertEquals(EffectLine(1f, 3f), underlineOf(TextEffect.WAVE_UNDERSCORE, 12f, 5f, 1f))
    assertEquals(EffectLine(-3f, 1f), strikeoutOf(12f, 1f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/52
   *
   * The wave moves up when the effect would fall outside the line's two units.
   */
  @Test
  fun staysInsideTheLineWhenThereIsLittleRoom() {
    // 2 units under the baseline: the wave moves up to fit.
    assertEquals(EffectLine(0.5f, 1.5f), underlineOf(TextEffect.WAVE_UNDERSCORE, 12f, 2f, 2f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/322
   *
   * Ends are cut to whole units.
   */
  @Test
  fun endsAreCutToWholeUnits() {
    // EditorPainter.paintTextEffect: (int) xFrom, (int) xTo. At density 2, 10.6 px is 5.3 units.
    assertEquals(10f, toWholeUnit(10.6f, 2f))
    assertEquals(20f, toWholeUnit(21.9f, 2f))
    assertEquals(7f, toWholeUnit(7.9f, 1f))
  }
}
