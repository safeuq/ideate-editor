package io.github.safeuq.ideate.client.android

import androidx.compose.ui.graphics.painter.Painter
import io.github.safeuq.ideate.client.ui.IconJar
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ProjectIconTest {
  private fun withPainter(check: ((svg: String) -> Painter?) -> Unit) {
    val jar = Files.createTempFile("icons", ".jar").toFile()
    try {
      ZipOutputStream(jar.outputStream()).use { it.putNextEntry(ZipEntry("empty")) }
      val icons = AndroidResources.SvgIcons(IconJar(jar), density = 2f)
      check { svg ->
        icons.painter(checkNotNull(IconJar.rememberProjectIcon(svg.toByteArray(), isSvg = true)))
      }
    } finally {
      jar.delete()
    }
  }

  private fun svg(width: String, height: String) =
    """<svg xmlns="http://www.w3.org/2000/svg" width="$width" height="$height"><rect width="9" height="9"/></svg>"""

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/642
   *
   * A project's own icon that is broken threw while the row was drawn. It gives no painter, so the
   * row draws the avatar, as on the desktop.
   */
  @Test
  fun aBrokenProjectIconGivesNoPainter() = withPainter { painter ->
    assertNotNull(painter(svg("16", "16")))
    val entities = "<!DOCTYPE svg [<!ENTITY a \"b\">]>" + svg("16", "16")
    for (broken in listOf("", "no picture", "<svg", "<html></html>", entities)) assertNull(
      painter(broken),
      broken,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/642
   *
   * An SVG's own size is only a number in the file: a huge one is drawn with fewer pixels, since
   * Android can't draw a bitmap of more than 100 MB.
   */
  @Test
  fun aHugeProjectIconIsDrawnSmaller() = withPainter { painter ->
    val small = checkNotNull(painter(svg("16", "8"))).intrinsicSize
    assertEquals(32f to 16f, small.width to small.height)
    val huge = checkNotNull(painter(svg("20000", "10000"))).intrinsicSize
    assertTrue(huge.width in 1f..2048f && huge.height in 1f..2048f, "$huge")
  }
}
