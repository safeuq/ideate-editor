package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.theme.Islands
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

class ProjectGradientTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/353
   *
   * Under the project icon the gradient is the project colour blended in at 85 % the client's way
   * (`ColorUtil.blendColorsInRgb`), not a straight lerp.
   */
  @Test
  fun theCentreIsBlendedAsTheClientDoes() {
    val background = Color(0xFF191A1C)
    val project = Color(0xFF2B5FAA)
    showUi(
      200,
      20,
      {
        Canvas(Modifier.fillMaxSize()) { drawProjectGradient(background, project, centerX = 100f) }
      },
    ) {
      val pixel = onRoot().captureToImage().toAwtImage().getRGB(100, 0)
      val expected = Islands.blendColorsInRgb(background, project, 0.85f)
      fun channel(argb: Int, shift: Int) = argb shr shift and 0xFF
      fun expectedChannel(value: Float) = (value * 255).toInt()
      val wanted =
        listOf(
          expectedChannel(expected.red),
          expectedChannel(expected.green),
          expectedChannel(expected.blue),
        )
      val got = listOf(channel(pixel, 16), channel(pixel, 8), channel(pixel, 0))
      assertTrue(wanted.zip(got).all { (a, b) -> abs(a - b) <= 2 }, "wanted $wanted, got $got")
    }
  }
}
