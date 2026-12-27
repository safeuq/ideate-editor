package io.github.safeuq.ideate.client.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.session.BreakpointClick
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.LookupKey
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
 * A new logpoint's box against a live backend. Skipped unless `DRIVER_LINK` and `DRIVER_FILE` (a
 * Java file on the backend with at least four lines and no breakpoints) are set; the log goes to
 * `DRIVER_OUT`.
 */
@OptIn(ExperimentalTestApi::class)
class LogpointFocusLiveTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/472
   *
   * A logpoint added between lines 2 and 3 opens its box with focus, so Esc right away removes it
   * (`shouldRemoveLogpointOnEscape`). Issue 444: typed text goes to the box's backend document and
   * becomes the breakpoint's log expression.
   */
  @Test
  fun aNewLogpointsBoxTakesFocusAndEscRemovesIt() {
    val link = System.getenv("DRIVER_LINK")
    val path = System.getenv("DRIVER_FILE")
    assumeTrue(link != null && path != null, "DRIVER_LINK or DRIVER_FILE is not set")
    val clientLib = File(requireNotNull(System.getProperty("jetbrains.client.lib")))
    val fonts = DesktopResources.fonts(clientLib)
    pngDecoder = PngDecoder { bytes ->
      runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
    }
    // LafManager's state is created by its first reader; the session thread inside a snapshot fails
    // the first frame ("Reading a state that was created after the snapshot was taken").
    LafManager.currentTheme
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
        session.breakpointClick(BreakpointClick.Install(3, interLine = true))
        poll(20_000) { session.state.value.breakpoints.logpointBoxes.isNotEmpty() }
        Thread.sleep(1_000)
        waitForIdle()
        val shot = onRoot().captureToImage().asSkiaBitmap()
        File(System.getenv("DRIVER_OUT") ?: "build/driver")
          .apply { mkdirs() }
          .resolve("logpointFocus.png")
          .writeBytes(Image.makeFromBitmap(shot).encodeToData()!!.bytes)
        // The field is the backend document's embedded editor (issue 444): focus is inside it.
        poll(10_000) { session.state.value.focusedEmbedded != null }
        println("[added] ${session.state.value.breakpoints.addedLogpointBox}")
        onNodeWithTag("logpointField").performKeyInput { pressKey(Key.Escape) }
        poll(20_000) { session.state.value.breakpoints.breakpoints.isEmpty() }
        // Issue 444: typing goes to the box's backend document, and the breakpoint keeps its text.
        session.breakpointClick(BreakpointClick.Install(3, interLine = true))
        poll(20_000) { session.state.value.focusedEmbedded != null }
        "1 + 2".forEach(session::type)
        poll(20_000) {
          session.state.value.breakpoints.breakpoints.values.any { "1 + 2" in it.toString() }
        }
        Thread.sleep(500)
        waitForIdle()
        File(System.getenv("DRIVER_OUT") ?: "build/driver")
          .resolve("logpointTyped.png")
          .writeBytes(
            Image.makeFromBitmap(onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap())
              .encodeToData()!!
              .bytes,
          )
        // Completion in the box: the lookup belongs to the field, and Enter takes its item.
        " + tot".forEach(session::type)
        session.complete()
        poll(20_000) {
          session.state.value.lookup?.let { lookup ->
            lookup.path in session.state.value.embeddedEditors &&
              lookup.items.any { it.lookupString == "total" }
          } == true
        }
        Thread.sleep(500)
        waitForIdle()
        onAllNodes(isRoot()).fetchSemanticsNodes().indices.forEach { index ->
          File(System.getenv("DRIVER_OUT") ?: "build/driver")
            .resolve("logpointLookup$index.png")
            .writeBytes(
              Image.makeFromBitmap(onAllNodes(isRoot())[index].captureToImage().asSkiaBitmap())
                .encodeToData()!!
                .bytes,
            )
        }
        session.lookupKey(LookupKey.ACCEPT)
        poll(20_000) {
          session.state.value.breakpoints.breakpoints.values.any {
            "1 + 2 + total" in it.toString()
          }
        }
      }
    } finally {
      File(System.getenv("DRIVER_OUT") ?: "build/driver")
        .apply { mkdirs() }
        .resolve("logpointFocus-log.txt")
        .writeText(session.logLines.value.joinToString("\n"))
      session.stop()
    }
  }
}
