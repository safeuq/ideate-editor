package io.github.safeuq.ideate.client.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.session.BreakpointClick
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.ui.ClientScreen
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.lux.PngDecoder
import io.github.safeuq.ideate.client.ui.lux.pngDecoder
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.io.File
import kotlin.test.Test
import kotlin.time.Duration.Companion.minutes
import org.jetbrains.skia.Image
import org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * Debug against a live backend. Skipped unless `DRIVER_LINK` is set; `DRIVER_FILE` is `Main.java`
 * with code on line 5, and `Application.Main` is the selected run configuration.
 */
@OptIn(ExperimentalTestApi::class)
class DebugLiveTest {
  /**
   * Debug ran the program and Ideate said nothing.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun debugSaysThatASessionStarted() {
    val link = System.getenv("DRIVER_LINK")
    assumeTrue(link != null, "DRIVER_LINK is not set")
    val clientLib = File(requireNotNull(System.getProperty("jetbrains.client.lib")))
    val out = File(System.getenv("DRIVER_OUT") ?: "build/driver").apply { mkdirs() }
    val fonts = DesktopResources.fonts(clientLib)
    pngDecoder = PngDecoder { bytes ->
      runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
    }
    // LafManager's state is created by its first reader (LogpointFocusLiveTest).
    LafManager.currentTheme
    val session = ClientSession(JoinLink.parse(requireNotNull(link)), initialFile = null)
    session.start()
    try {
      runDesktopComposeUiTest(width = 1200, height = 800, testTimeout = 2.minutes) {
        val icons = DesktopResources.JarIcons(clientLib, Density(1f))
        setContent {
          CompositionLocalProvider(LocalClientFonts provides fonts, LocalIcons provides icons) {
            val state by session.state.collectAsState()
            ClientScreen(state, session)
          }
        }
        fun poll(condition: () -> Boolean) =
          waitUntil(timeoutMillis = 50_000) {
            waitForIdle()
            condition()
          }
        poll { session.state.value.projectName != null }
        // The backend drops a run asked for while it indexes a project it just opened.
        Thread.sleep(8_000)
        session.open(requireNotNull(System.getenv("DRIVER_FILE")))
        poll { session.state.value.selectedEditor != null }
        Thread.sleep(2_000)
        session.breakpointClick(BreakpointClick.Install(4))
        poll { session.state.value.breakpoints.isNotEmpty() }
        onNodeWithContentDescription("Debug", substring = true).performClick()
        poll { session.state.value.notice?.text?.startsWith("Debugging Main") == true }
        waitForIdle()
        val image = onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()
        out
          .resolve("debug-notice.png")
          .writeBytes(Image.makeFromBitmap(image).encodeToData()!!.bytes)
      }
    } finally {
      session.stop()
    }
  }
}
