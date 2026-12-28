package io.github.safeuq.ideate.client.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.ui.ClientScreen
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.ReportAppFocus
import io.github.safeuq.ideate.client.ui.lux.PngDecoder
import io.github.safeuq.ideate.client.ui.lux.pngDecoder
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import org.jetbrains.skia.Image
import org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * Save against a live backend whose project has `note.txt` = `// note\nclass Note {}\n`. Skipped
 * unless `DRIVER_LINK` and `DRIVER_FILE` (the file's path on the backend) are set; the log goes to
 * `DRIVER_OUT`.
 */
@OptIn(ExperimentalTestApi::class)
class SaveCaretLineLiveTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/448
   *
   * Save All keeps the trailing space typed on the caret line, as IntelliJ does for a focused
   * editor.
   */
  @Test
  fun saveKeepsTheCaretLinesTrailingSpace() {
    val link = System.getenv("DRIVER_LINK")
    val path = System.getenv("DRIVER_FILE")
    assumeTrue(link != null && path != null, "DRIVER_LINK or DRIVER_FILE is not set")
    val clientLib = File(requireNotNull(System.getProperty("jetbrains.client.lib")))
    val fonts = DesktopResources.fonts(clientLib)
    pngDecoder = PngDecoder { bytes ->
      runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
    }
    val session = ClientSession(JoinLink.parse(requireNotNull(link)), initialFile = null)
    session.start()
    try {
      runDesktopComposeUiTest(width = 1200, height = 800, testTimeout = 3.minutes) {
        val icons = DesktopResources.JarIcons(clientLib, Density(1f))
        setContent {
          CompositionLocalProvider(LocalClientFonts provides fonts, LocalIcons provides icons) {
            val state by session.state.collectAsState()
            ReportAppFocus(session, ClientSession::setFrameFocused)
            ClientScreen(state, session)
          }
        }
        fun poll(timeoutMillis: Long, condition: () -> Boolean) =
          waitUntil(timeoutMillis = timeoutMillis) {
            waitForIdle()
            condition()
          }
        // Every wait stays under runTest's one minute without a dispatch.
        poll(50_000) { session.logLines.value.any { line -> line.endsWith(") added") } }
        session.open(requireNotNull(path))
        poll(50_000) { session.state.value.selectedEditor != null }
        Thread.sleep(3_000)
        session.moveCaret("// note".length)
        // A letter first, so the file on disk changes whether or not the space is stripped.
        session.type('x')
        session.type(' ')
        Thread.sleep(1_000)
        session.runEditorAction(listOf("SaveAll"))
        poll(20_000) { File(path).readText() != "// note\nclass Note {}\n" }
        assertEquals("// notex \nclass Note {}\n", File(path).readText())
      }
    } finally {
      File(System.getenv("DRIVER_OUT") ?: "build/driver")
        .apply { mkdirs() }
        .resolve("saveCaretLine-log.txt")
        .writeText(session.logLines.value.joinToString("\n"))
      session.stop()
    }
  }
}
