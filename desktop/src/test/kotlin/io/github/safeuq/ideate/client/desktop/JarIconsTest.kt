package io.github.safeuq.ideate.client.desktop

import androidx.compose.ui.unit.Density
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class JarIconsTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1114
   *
   * The terminal's icon is in its plugin's jar, not in the icons jar. In one colour, as the button
   * of the active window draws it, it is found there too.
   */
  @Test
  fun aPluginsIconInOneColourIsFound() {
    val client = createTempDirectory("JarIconsTest").toFile()
    try {
      writeJar(client.resolve("lib/intellij.platform.icons.jar"), "platform.svg")
      writeJar(client.resolve("plugins/terminal/lib/terminal.jar"), "icons/terminal.svg")
      val icons = DesktopResources.JarIcons(client.resolve("lib"), Density(1f))
      for (path in listOf("icons/terminal.svg", "/icons/terminal.svg")) {
        assertNotNull(icons.painter(path), path)
        assertNotNull(icons.painter("stroke/FFFFFF/$path"), "stroke $path")
        assertNotNull(icons.painter("colorize/FFFFFF/$path"), "colorize $path")
      }
      assertNull(icons.painter("stroke/FFFFFF/icons/missing.svg"))
    } finally {
      client.deleteRecursively()
    }
  }

  private fun writeJar(file: File, icon: String) {
    file.parentFile.mkdirs()
    ZipOutputStream(file.outputStream()).use { zip ->
      zip.putNextEntry(ZipEntry(icon))
      zip.write(
        """<svg xmlns="http://www.w3.org/2000/svg" width="16" height="16"><path d="M1 1H9" stroke="#6C707E"/></svg>"""
          .toByteArray(),
      )
    }
  }
}
