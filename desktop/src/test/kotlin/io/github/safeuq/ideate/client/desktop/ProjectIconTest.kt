package io.github.safeuq.ideate.client.desktop

import androidx.compose.ui.unit.Density
import io.github.safeuq.ideate.client.ui.IconJar
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class ProjectIconTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * A project's own icon is drawn from its file; a broken one gives no painter, so the row draws
   * the avatar.
   */
  @Test
  fun aBrokenProjectIconGivesNoPainter() {
    val library = Files.createTempDirectory("client").toFile()
    try {
      ZipOutputStream(library.resolve("intellij.platform.icons.jar").outputStream()).use {
        it.putNextEntry(ZipEntry("empty"))
      }
      val icons = DesktopResources.JarIcons(library, Density(1f))
      fun painter(svg: String) =
        icons.painter(checkNotNull(IconJar.rememberProjectIcon(svg.toByteArray(), isSvg = true)))
      assertNotNull(
        painter(
          """<svg xmlns="http://www.w3.org/2000/svg" width="16" height="16"><rect width="9" height="9"/></svg>""",
        ),
      )
      for (broken in listOf("", "no picture", "<svg", "<html></html>")) assertEquals(
        null,
        painter(broken),
        broken,
      )
    } finally {
      library.deleteRecursively()
    }
  }
}
