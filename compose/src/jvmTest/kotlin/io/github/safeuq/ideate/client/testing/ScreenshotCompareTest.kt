package io.github.safeuq.ideate.client.testing

import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals

/** The pixel compare behind [assertScreenshot]. */
class ScreenshotCompareTest {
  private fun image(width: Int, height: Int, rgb: Int) =
    BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).apply {
      for (y in 0 until height) for (x in 0 until width) setRGB(x, y, rgb)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/365
   *
   * Channels within the tolerance match; one beyond it, or another size, differs.
   */
  @Test
  fun countsPixelsBeyondTheTolerance() {
    val grey = image(2, 2, 0xFF808080.toInt())
    assertEquals(0, differentPixels(grey, image(2, 2, 0xFF888888.toInt()), tolerance = 8))
    assertEquals(4, differentPixels(grey, image(2, 2, 0xFF898989.toInt()), tolerance = 8))
    assertEquals(6, differentPixels(grey, image(3, 2, 0xFF808080.toInt()), tolerance = 8))
  }
}
