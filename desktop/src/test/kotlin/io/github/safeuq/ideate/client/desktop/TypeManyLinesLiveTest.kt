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
import io.github.safeuq.ideate.client.session.EditorKey
import io.github.safeuq.ideate.client.ui.ClientScreen
import io.github.safeuq.ideate.client.ui.LocalIcons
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
 * Typing many lines in one burst against a live backend. Skipped unless `DRIVER_LINK` and
 * `DRIVER_FILE` (a Java file on the backend whose line 1 is `public class Main {`) are set; the log
 * goes to `DRIVER_OUT`.
 */
@OptIn(ExperimentalTestApi::class)
class TypeManyLinesLiveTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/278
   *
   * ui's input from the report (a newline, then `// line 1` to `// line 40`, line 20 wider than the
   * view), typed at the end of `public class Main {` the way the keyboard sends it: one typed key
   * per character and Enter for each newline, all at once. Every newline lands, and the client's
   * text is the backend's. The garbling was fixed before its cause was isolated, so this guards the
   * safety net in `EditSession.retry` and the file editor id fix (2a8a6b0).
   */
  @Test
  fun fortyLinesInOneBurstLandWhole() {
    val link = System.getenv("DRIVER_LINK")
    val path = System.getenv("DRIVER_FILE")
    assumeTrue(link != null && path != null, "DRIVER_LINK or DRIVER_FILE is not set")
    val before = File(path).readText()
    val clientLib = File(requireNotNull(System.getProperty("jetbrains.client.lib")))
    val fonts = DesktopResources.fonts(clientLib)
    pngDecoder = PngDecoder { bytes ->
      runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
    }
    val input =
      (1..40).joinToString("\n", prefix = "\n") { number ->
        if (number == 20)
          "// line 20 a very long line that goes far to the right so that it is wider than the view"
        else "// line $number"
      }
    val session = ClientSession(JoinLink.parse(requireNotNull(link)), initialFile = null)
    session.start()
    try {
      runDesktopComposeUiTest(width = 1200, height = 800, testTimeout = 3.minutes) {
        val icons = DesktopResources.JarIcons(clientLib, Density(1f))
        setContent {
          CompositionLocalProvider(LocalClientFonts provides fonts, LocalIcons provides icons) {
            val state by session.state.collectAsState()
            ClientScreen(state, session)
          }
        }
        fun poll(timeoutMillis: Long, condition: () -> Boolean) =
          waitUntil(timeoutMillis = timeoutMillis) {
            waitForIdle()
            condition()
          }
        poll(50_000) { session.logLines.value.any { line -> line.endsWith(") added") } }
        session.open(requireNotNull(path))
        poll(50_000) { session.state.value.selectedEditor != null }
        Thread.sleep(3_000)
        session.moveCaret("public class Main {".length)
        for (character in input) {
          if (character == '\n') session.key(EditorKey.ENTER) else session.type(character)
        }
        fun clientText() = session.state.value.editors.first { it.path == path }.text
        poll(50_000) { clientText().count { it == '\n' } >= before.count { it == '\n' } + 40 }
        Thread.sleep(5_000)
        session.runEditorAction(listOf("SaveAll"))
        poll(20_000) { File(path).readText() != before }
        Thread.sleep(2_000)
        val saved = File(path).readText()
        println("[retries] ${session.logLines.value.count { "beyond recovering" in it }}")
        println("[saved lines] ${saved.lines().size}")
        assertEquals(saved, clientText(), "client text differs from the backend's file")
        assertEquals(40, saved.lines().count { it.trim().startsWith("// line ") }, saved)
      }
    } finally {
      File(System.getenv("DRIVER_OUT") ?: "build/driver")
        .apply { mkdirs() }
        .resolve("typeManyLines-log.txt")
        .writeText(session.logLines.value.joinToString("\n"))
      session.stop()
    }
  }
}
