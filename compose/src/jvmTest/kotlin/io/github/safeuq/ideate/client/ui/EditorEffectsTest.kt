package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFont
import io.github.safeuq.ideate.client.session.TextEffect
import io.github.safeuq.ideate.client.testing.showUi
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
   * An underline from 10.6 to 21.9 px at density 2 is drawn from 10 to 20 px, as
   * EditorPainter.paintTextEffect cuts its ends to whole units, with no half-covered pixel at
   * either end.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun anUnderlinesEndsAreCutToWholeUnits() {
    lateinit var pixels: PixelMap
    showUi(
      40,
      40,
      {
        CompositionLocalProvider(LocalDensity provides Density(2f)) {
          Canvas(Modifier.size(20.dp)) {
            drawTextEffect(
              TextEffect.LINE_UNDERSCORE,
              Color.Red,
              10.6f,
              21.9f,
              20f,
              30f,
              EditorFont(12f),
            )
          }
        }
      },
    ) {
      pixels = onRoot().captureToImage().toPixelMap()
    }
    val row = (0 until 40).first { y -> pixels[15, y].alpha > 0f }
    val alphas = (8..22).map { x -> pixels[x, row].alpha }
    assertEquals(List(2) { 0f } + List(10) { 1f } + List(3) { 0f }, alphas, "x 8 to 22")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1117
   *
   * A frame from 11 to 23 px at density 2 stands there, not at 10 to 22: EditorPainter's
   * drawSimpleBorder cuts nothing.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun aFrameIsNotCutToWholeUnits() {
    lateinit var pixels: PixelMap
    showUi(
      40,
      40,
      {
        CompositionLocalProvider(LocalDensity provides Density(2f)) {
          Canvas(Modifier.size(20.dp)) {
            drawTextEffect(TextEffect.BOXED, Color.Red, 11f, 23f, 20f, 30f, EditorFont(12f))
          }
        }
      },
    ) {
      pixels = onRoot().captureToImage().toPixelMap()
    }
    val alphas = (9..24).map { x -> pixels[x, 15].alpha }
    val side = List(2) { 1f }
    assertEquals(
      List(2) { 0f } + side + List(8) { 0f } + side + List(2) { 0f },
      alphas,
      "x 9 to 24",
    )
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
