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
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.session.BreakpointAdd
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
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import org.jetbrains.skia.Image
import org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * The breakpoint balloon's fields against a live backend. Skipped unless `DRIVER_LINK` and
 * `DRIVER_FILE` (a Java file on the backend with no breakpoints, a local `total` in scope on line
 * 5) are set; screenshots and the log go to `DRIVER_OUT`.
 */
@OptIn(ExperimentalTestApi::class)
class BreakpointBalloonLiveTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/444
   *
   * Text typed into Condition and "Evaluate and log" goes to their backend documents, completion
   * works there, Enter takes its item, and the next Enter saves the breakpoint.
   */
  @Test
  fun theFieldsAreBackendDocuments() {
    val link = System.getenv("DRIVER_LINK")
    val path = System.getenv("DRIVER_FILE")
    assumeTrue(link != null && path != null, "DRIVER_LINK or DRIVER_FILE is not set")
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
        fun shot(name: String) {
          Thread.sleep(500)
          waitForIdle()
          onAllNodes(isRoot()).fetchSemanticsNodes().indices.forEach { index ->
            val image = onAllNodes(isRoot())[index].captureToImage().asSkiaBitmap()
            out
              .resolve("$name-$index.png")
              .writeBytes(Image.makeFromBitmap(image).encodeToData()!!.bytes)
          }
        }
        poll(50_000) { session.state.value.log.any { line -> line.endsWith(") added") } }
        session.open(requireNotNull(path))
        poll(50_000) { session.state.value.selectedEditor != null }
        Thread.sleep(3_000)
        for ((add, tag) in
          listOf(
            BreakpointAdd.CONDITIONAL to "conditionField",
            BreakpointAdd.LOGGING to "logField",
          )) {
          session.breakpointClick(BreakpointClick.Install(4, add))
          poll(20_000) { session.state.value.focusedEmbedded != null }
          "1 + 2 > tot".forEach(session::type)
          session.complete()
          poll(20_000) {
            session.state.value.lookup?.let { lookup ->
              lookup.path in session.state.value.embeddedEditors &&
                lookup.items.any { it.lookupString == "total" }
            } == true
          }
          shot(tag)
          onNodeWithTag(tag).performKeyInput { pressKey(Key.Enter) }
          poll(10_000) {
            session.state.value.embeddedEditors.values.any { it.text == "1 + 2 > total" }
          }
          poll(10_000) { session.state.value.lookup == null }
          shot("$tag-typed")
          onNodeWithTag(tag).performKeyInput { pressKey(Key.Enter) }
          poll(20_000) {
            session.state.value.breakpoints.values.any { "1 + 2 > total" in it.toString() }
          }
          assertEquals(null, session.state.value.breakpointEditor)
          val breakpoint = session.state.value.breakpoints.values.single()
          println("[saved] $breakpoint")
          // The balloon's documents go with it; a logpoint's own Log box then opens one.
          val left = if (add == BreakpointAdd.LOGGING) 1 else 0
          poll(10_000) { session.state.value.embeddedEditors.size == left }
          session.breakpointClick(BreakpointClick.Remove(breakpoint))
          poll(20_000) { session.state.value.breakpoints.isEmpty() }
        }
      }
    } finally {
      out.resolve("breakpointBalloon-log.txt").writeText(session.state.value.log.joinToString("\n"))
      session.stop()
    }
  }
}
