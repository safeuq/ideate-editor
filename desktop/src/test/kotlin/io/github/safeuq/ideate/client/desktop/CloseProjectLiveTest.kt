package io.github.safeuq.ideate.client.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.ui.ClientScreen
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.lux.PngDecoder
import io.github.safeuq.ideate.client.ui.lux.pngDecoder
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import org.jetbrains.skia.Image
import org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * Close Project against a live backend with two projects open: `DRIVER_PROJECT` (shown) and
 * `DRIVER_OTHER`, host paths. Skipped unless `DRIVER_LINK` is set; the log and a screenshot of the
 * exit question go to `DRIVER_OUT`.
 */
@OptIn(ExperimentalTestApi::class)
class CloseProjectLiveTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/455
   *
   * The other project closes on the backend; closing the last one asks the backend's question, and
   * Close and Keep Running ends the session.
   */
  @Test
  fun closeProjectAsTheClientDoes() {
    val link = System.getenv("DRIVER_LINK")
    assumeTrue(link != null, "DRIVER_LINK is not set")
    val shown = requireNotNull(System.getenv("DRIVER_PROJECT"))
    val other = requireNotNull(System.getenv("DRIVER_OTHER"))
    val out = File(System.getenv("DRIVER_OUT") ?: "build/driver").apply { mkdirs() }
    val clientLib = File(requireNotNull(System.getProperty("jetbrains.client.lib")))
    val fonts = DesktopResources.fonts(clientLib)
    pngDecoder = PngDecoder { bytes ->
      runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
    }
    val session = ClientSession(JoinLink.parse(requireNotNull(link)), null, project = shown)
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
        fun open() = session.state.value.project.openProjects.map { it.hostPath.trimEnd('/') }
        poll(50_000) { open().size == 2 }
        session.closeProject(
          session.state.value.project.openProjects
            .first { it.hostPath.trimEnd('/') == other }
            .hostPath,
        )
        poll(30_000) { open() == listOf(shown) }

        session.closeProject(session.state.value.project.openProjects.single().hostPath)
        poll(30_000) { session.state.value.exitQuestion != null }
        waitForIdle()
        // The question is a window of its own: one image per root.
        onAllNodes(isRoot()).fetchSemanticsNodes().indices.forEach { index ->
          val image = onAllNodes(isRoot())[index].captureToImage().toAwtImage()
          ImageIO.write(image, "png", out.resolve("exit-question-$index.png"))
        }
        assertEquals(listOf(shown), open())
        onNodeWithText("Close and Keep Running").performClick()
        poll(30_000) { session.state.value.exited }
        assertTrue(session.state.value.exitQuestion == null)
      }
    } finally {
      out.resolve("closeProject-log.txt").writeText(session.logLines.value.joinToString("\n"))
      session.stop()
    }
  }
}
