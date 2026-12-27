package io.github.safeuq.ideate.client.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import io.github.safeuq.ideate.client.connection.JoinLink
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
 * Links in the Run window's console against a live backend. Skipped unless `DRIVER_LINK` is set;
 * the project needs an `Application.Main` run configuration whose program prints a stack trace of
 * `Main.java:9` and `https://www.jetbrains.com/`. Screenshots and the log go to `DRIVER_OUT`.
 */
@OptIn(ExperimentalTestApi::class)
class ConsoleLinksLiveTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/494
   *
   * A click on a stack trace's link opens the file at that line; one on a URL asks, then opens it.
   */
  @Test
  fun aClickFollowsAConsolesLink() {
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
    val opened = mutableListOf<String>()
    val session = ClientSession(JoinLink.parse(requireNotNull(link)), initialFile = null)
    session.start()
    try {
      runDesktopComposeUiTest(width = 1200, height = 800, testTimeout = 3.minutes) {
        val icons = DesktopResources.JarIcons(clientLib, Density(1f))
        setContent {
          CompositionLocalProvider(
            LocalClientFonts provides fonts,
            LocalIcons provides icons,
            // Not the Mac's browser.
            LocalUriHandler provides
              object : UriHandler {
                override fun openUri(uri: String) {
                  opened += uri
                }
              },
          ) {
            val state by session.state.collectAsState()
            ClientScreen(state, session)
          }
        }
        fun poll(condition: () -> Boolean) =
          waitUntil(timeoutMillis = 50_000) {
            waitForIdle()
            condition()
          }
        fun shot(name: String) {
          Thread.sleep(500)
          waitForIdle()
          val image = onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()
          out.resolve("$name.png").writeBytes(Image.makeFromBitmap(image).encodeToData()!!.bytes)
        }
        poll { session.state.value.project.projectName != null }
        // The backend drops a run asked for while it indexes a project it just opened.
        Thread.sleep(8_000)
        session.runConfiguration("Application.Main")
        fun console() =
          session.state.value.consoles.entries.firstOrNull { "Main.java:9" in it.value.text }
        fun links() =
          console()
            ?.value
            ?.let { console ->
              console.highlights
                .filter { it.link }
                .associate { console.text.substring(it.start, it.end) to it.id }
            }
            .orEmpty()
        poll { "Main.java:9" in links() && links().keys.any { it.startsWith("https://") } }
        println("[links] ${links().keys}")
        shot("consoleLinks")
        // The links are the only text in their colours (followed or not), one link a line. The
        // output and the stack
        // trace come from two streams, in either order, so a link is found by its line's place.
        val linkColors =
          listOf("HYPERLINK_ATTRIBUTES", "FOLLOWED_HYPERLINK_ATTRIBUTES").map {
            session.state.value.scheme!!.style(listOf(listOf(it))).foreground!!.toULong()
          }
        fun clickLink(text: String) {
          val shown = console()!!.value
          val linkTexts =
            shown.highlights
              .filter { it.link }
              .sortedBy { it.start }
              .map { shown.text.substring(it.start, it.end) }
              .distinct()
          val node = onNode(SemanticsMatcher("the console") { "Main.java:9" in it.consoleText() })
          val pixels = node.captureToImage().toPixelMap()
          fun columns(y: Int) =
            (0 until pixels.width).filter { x -> pixels[x, y].value shr 32 in linkColors }
          val rows = (0 until pixels.height).filter { columns(it).size > 20 }
          // A line's last such row is its underline; the next line's are more than 8 px below.
          val underlines = rows.filterIndexed { index, y ->
            (rows.getOrNull(index + 1) ?: 9999) > y + 8
          }
          assertEquals(linkTexts.size, underlines.size, "$linkTexts")
          val row = underlines[linkTexts.indexOf(text)]
          val spot = columns(row).let { Offset((it.first() + it.last()) / 2f, row - 4f) }
          node.performMouseInput { click(spot) }
        }
        clickLink("Main.java:9")
        poll {
          session.state.value.editors.any {
            it.name == "Main.java" && it.text.take(it.caret).count { char -> char == '\n' } == 8
          }
        }
        assertEquals("Main.java", session.state.value.selectedEditor?.substringAfterLast('/'))
        // The colour comes in its own message, after the editor (issue 506).
        poll {
          val pixels =
            onNode(SemanticsMatcher("the console") { "Main.java:9" in it.consoleText() })
              .captureToImage()
              .toPixelMap()
          (0 until pixels.height).any { y ->
            (0 until pixels.width).count { x -> pixels[x, y].value shr 32 == linkColors[1] } > 20
          }
        }
        shot("consoleLinks-followed")
        clickLink("https://www.jetbrains.com/")
        poll { session.state.value.urlsToOpen == listOf("https://www.jetbrains.com/") }
        shot("consoleLinks-url")
        assertEquals(emptyList(), opened)
        onNodeWithText("Open").performClick()
        poll { opened == listOf("https://www.jetbrains.com/") }
        assertEquals(emptyList(), session.state.value.urlsToOpen)
      }
    } finally {
      out.resolve("consoleLinks-log.txt").writeText(session.logLines.value.joinToString("\n"))
      session.stop()
    }
  }
}

private fun SemanticsNode.consoleText() =
  config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString()
