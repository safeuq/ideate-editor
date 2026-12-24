package io.github.safeuq.ideate.client.desktop

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopPictureDecoderTest {
  private fun png(width: Int, height: Int): ByteArray =
    ByteArrayOutputStream().use { output ->
      ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY), "png", output)
      output.toByteArray()
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/768
   *
   * A picture has its size and kind; one too large for a phone's memory keeps the file's size but
   * has fewer pixels.
   */
  @Test
  fun aHugePictureHasFewerPixels() {
    val small = checkNotNull(DesktopPictureDecoder.decode(png(64, 32)))
    assertEquals(listOf(64, 32, 64), listOf(small.width, small.height, small.image.width))
    assertEquals("PNG", small.format)
    val huge = checkNotNull(DesktopPictureDecoder.decode(png(9000, 100)))
    assertEquals(listOf(9000, 100), listOf(huge.width, huge.height))
    assertEquals(listOf(4500, 50), listOf(huge.image.width, huge.image.height))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/768
   *
   * Bytes that are no picture fail, which the view shows as a text.
   */
  @Test
  fun brokenBytesGiveNoPicture() {
    assertTrue(runCatching { DesktopPictureDecoder.decode(ByteArray(3)) }.getOrNull() == null)
  }
}
