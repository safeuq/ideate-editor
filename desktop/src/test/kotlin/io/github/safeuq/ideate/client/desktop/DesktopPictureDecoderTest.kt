package io.github.safeuq.ideate.client.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import com.sun.net.httpserver.HttpServer
import io.github.safeuq.ideate.client.ui.DecodedPicture
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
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

  private fun svg(attributes: String, content: String = RED, before: String = "") = runCatching {
    DesktopPictureDecoder.decodeSvg(
      "$before<svg xmlns=\"http://www.w3.org/2000/svg\" " +
        "xmlns:xlink=\"http://www.w3.org/1999/xlink\" $attributes>$content</svg>",
    )
  }
    .getOrNull()

  private fun DecodedPicture.middle() = image.toPixelMap()[image.width / 2, image.height / 2]

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * An SVG has the size it names, else its view box's, and fills it.
   */
  @Test
  fun anSvgHasItsSize() {
    val sizes =
      listOf(
        "width=\"64\" height=\"32\"",
        "viewBox=\"0 0 24 12\"",
        "width=\"48\" height=\"24\" viewBox=\"0 0 24 12\"",
        "width=\"100%\" height=\"100%\" viewBox=\"0 0 24 12\"",
      )
    assertEquals(
      listOf(64 to 32, 24 to 12, 48 to 24, 24 to 12),
      sizes.map { attributes ->
        val picture = checkNotNull(svg(attributes)) { attributes }
        assertEquals(Color.Red, picture.middle(), attributes)
        picture.width to picture.height
      },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * A huge size, or a few lines of nested entities, don't fill the memory.
   */
  @Test
  fun aSmallSvgCantFillTheMemory() {
    val huge = checkNotNull(svg("width=\"1000000000\" height=\"1000000000\""))
    assertEquals(2048 to 2048, huge.image.width to huge.image.height)
    val line = checkNotNull(svg("width=\"1000000000\" height=\"1\""))
    assertEquals(2048 to 1, line.image.width to line.image.height)
    val entities = (1..9).joinToString("") { "<!ENTITY e$it \"${"&e${it - 1};".repeat(10)}\">" }
    val doctype = "<!DOCTYPE svg [<!ENTITY e0 \"<g/>\">$entities]>"
    assertNull(svg("width=\"8\" height=\"8\"", "&e9;", doctype))
    val one = "<!DOCTYPE svg [<!ENTITY red \"#f00\">]>"
    assertNull(svg("width=\"8\" height=\"8\"", "<path fill=\"&red;\"/>", one))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * Neither a web address nor another file is loaded; what isn't loaded isn't painted.
   */
  @Test
  fun anSvgLoadsNothing() {
    val asked = AtomicInteger()
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/") {
      asked.incrementAndGet()
      it.sendResponseHeaders(200, -1)
      it.close()
    }
    server.start()
    val file = File.createTempFile("outside", ".png")
    try {
      ImageIO.write(
        BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB).apply { setRGB(4, 4, 0xFFFFFF) },
        "png",
        file,
      )
      val addresses =
        listOf("http://127.0.0.1:${server.address.port}/a.png", file.toURI().toString(), file.path)
      for (address in addresses) for (name in listOf("href", "xlink:href")) {
        val picture =
          svg("width=\"8\" height=\"8\"", "<image $name=\"$address\" width=\"8\" height=\"8\"/>")
        assertEquals(Color.Transparent, picture?.middle() ?: Color.Transparent, address)
      }
      assertEquals(0, asked.get())
    } finally {
      server.stop(0)
      file.delete()
    }
  }

  private companion object {
    const val RED = "<rect width=\"100%\" height=\"100%\" fill=\"#f00\"/>"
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
