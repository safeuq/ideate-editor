package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.connect.ConnectController
import io.github.safeuq.ideate.client.connect.ConnectionHistory
import io.github.safeuq.ideate.client.connect.EditorApp
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.session.BreakpointClick
import io.github.safeuq.ideate.client.session.ExitAnswer
import io.github.safeuq.ideate.client.session.JetBrainsWorkspace
import io.github.safeuq.ideate.client.session.OpenEditors
import io.github.safeuq.ideate.client.session.PanelConsole
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.lux.PngDecoder
import io.github.safeuq.ideate.client.ui.lux.pngDecoder
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertNotSame
import kotlin.time.Duration.Companion.minutes
import org.jetbrains.skia.Image
import org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * Debug against a live backend. Skipped unless `DRIVER_LINK` is set; `DRIVER_FILE` is a `Main.java`
 * that runs line 5 five times and prints "done", and `Application.Main` is the selected run
 * configuration. Screenshots go to `DRIVER_OUT`.
 */
@OptIn(ExperimentalTestApi::class)
class DebugLiveTest {
  private class Text : StoredText {
    @Volatile private var text: String? = null

    override fun read() = text

    override fun write(text: String) {
      this.text = text
    }
  }

  /** Passes connections on to [port]; [drop] cuts them all, as a lost network does. */
  private class Relay(private val port: Int) : AutoCloseable {
    private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    private val sockets = CopyOnWriteArrayList<Socket>()
    val localPort = server.localPort

    init {
      thread(isDaemon = true) {
        while (!server.isClosed) {
          val client = runCatching { server.accept() }.getOrNull() ?: break
          val backend = Socket(InetAddress.getLoopbackAddress(), port)
          sockets += listOf(client, backend)
          pump(client, backend)
          pump(backend, client)
        }
      }
    }

    private fun pump(from: Socket, to: Socket) =
      thread(isDaemon = true) {
        runCatching { from.getInputStream().transferTo(to.getOutputStream()) }
        runCatching { from.close() }
        runCatching { to.close() }
      }

    fun drop() {
      sockets.forEach { it.close() }
      sockets.clear()
    }

    override fun close() {
      server.close()
      drop()
    }
  }

  /**
   * Debug ran the program and showed nothing. Now: the session's tab and console, the same after a
   * dropped connection, Resume to the end, and the question when a running session's tab closes.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun aSessionShowsAndComesBackAfterAReconnect() {
    val link = System.getenv("DRIVER_LINK")
    assumeTrue(link != null, "DRIVER_LINK is not set")
    val port = Regex(":(\\d+)").find(requireNotNull(link))!!.groupValues[1]
    val clientLib = File(requireNotNull(System.getProperty("jetbrains.client.lib")))
    val out = File(System.getenv("DRIVER_OUT") ?: "build/driver").apply { mkdirs() }
    val fonts = DesktopResources.fonts(clientLib)
    pngDecoder = PngDecoder { bytes ->
      runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
    }
    // LafManager's state is created by its first reader (LogpointFocusLiveTest).
    LafManager.currentTheme
    val folder = Files.createTempDirectory("ideate-debug").toFile()
    val relay = Relay(port.toInt())
    val controller =
      ConnectController(
        history = ConnectionHistory(Text()),
        lastLink = Text(),
        lastFile = Text(),
        openEditors = OpenEditors(Text(), JetBrainsWorkspace(emptyList(), folder)),
        termux = null,
      )
    try {
      runDesktopComposeUiTest(width = 1200, height = 800, testTimeout = 4.minutes) {
        val icons = DesktopResources.JarIcons(clientLib, Density(1f))
        val size = mutableStateOf<Modifier>(Modifier)
        setContent {
          CompositionLocalProvider(LocalIcons provides icons, LocalClientFonts provides fonts) {
            Box(size.value) { controller.session?.let { EditorApp(controller, it, fonts) } }
          }
        }
        fun state() = controller.session?.state?.value
        fun shot(name: String) {
          Thread.sleep(700)
          waitForIdle()
          val image = onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()
          out.resolve("$name.png").writeBytes(Image.makeFromBitmap(image).encodeToData()!!.bytes)
        }
        fun poll(what: String, condition: () -> Boolean) {
          val deadline = System.nanoTime() + 40_000_000_000L
          while (!condition()) {
            waitForIdle()
            if (System.nanoTime() >= deadline) shot("debug-failed")
            check(System.nanoTime() < deadline) { "Not within 40 s: $what; ${state()?.debug}" }
            Thread.sleep(50)
          }
        }
        // The main toolbar's: the topmost one, for the window's stripe button is a "Debug" too.
        fun pressDebug() {
          val buttons = onAllNodesWithContentDescription("Debug", substring = true)
          poll("the Debug button") { buttons.fetchSemanticsNodes().isNotEmpty() }
          val tops = buttons.fetchSemanticsNodes().map { it.boundsInRoot.top }
          buttons[tops.indexOf(tops.min())].performClick()
        }
        fun tab() = state()?.debug?.selectedTab
        fun console() =
          tab()?.consoleId?.let { id ->
            state()?.let { state ->
              state.debugConsoles[id]
                ?.locals
                ?.filterIsInstance<PanelConsole>()
                ?.firstOrNull()
                ?.let {
                  state.consoles[it.kernelEditorId]
                }
            }
          }
        runOnUiThread {
          controller.connectLink(link.replace(":$port", ":${relay.localPort}"), null)
        }
        poll("a project") { state()?.projectName != null }
        // The backend drops a run asked for while it indexes a project it just opened.
        Thread.sleep(8_000)
        controller.session!!.open(requireNotNull(System.getenv("DRIVER_FILE")))
        poll("the editor") { state()?.selectedEditor != null }
        Thread.sleep(2_000)
        controller.session!!.breakpointClick(BreakpointClick.Install(4))
        poll("the breakpoint") { state()?.breakpoints?.isNotEmpty() == true }

        pressDebug()
        poll("paused") { tab()?.paused == true && console()?.text?.isNotEmpty() == true }
        shot("debug-window")
        size.value = Modifier.size(411.dp, 780.dp)
        shot("debug-phone-editor")
        controller.session!!.showToolWindow("Debug")
        shot("debug-phone")
        size.value = Modifier
        waitForIdle()

        val before = controller.session
        val text = console()!!.text
        relay.drop()
        poll("a new session") { controller.session !== before }
        poll("paused again") { tab()?.paused == true && console()?.text == text }
        assertNotSame(before, controller.session)
        shot("debug-reconnected")

        onAllNodesWithContentDescription("Resume Program", substring = true).onLast().performClick()
        // Every turn of the loop pauses at the breakpoint.
        poll("the end") {
          tab()?.let { if (it.paused) controller.session!!.debugResume(it.id) }
          Thread.sleep(200)
          tab()?.stopped == true && console()?.text?.contains("done") == true
        }
        shot("debug-ended")

        pressDebug()
        poll("the second run") { tab()?.paused == true }
        // Closing the last project asks the backend's own question; the session stays until then.
        controller.session!!.closeProject(state()!!.openProjects.single().hostPath)
        poll("the exit question") { state()?.exitQuestion != null }
        shot("debug-close-project")
        controller.session!!.answerExit(ExitAnswer.CANCEL, false)
        poll("no exit question") { state()?.exitQuestion == null && tab()?.paused == true }
        controller.session!!.closeDebugTab(tab()!!.id)
        poll("the question") { state()?.debug?.closing != null }
        shot("debug-close-question")
        onNodeWithText("Terminate").performClick()
        poll("no tab") { state()?.debug?.tabs?.isEmpty() == true }
        waitForIdle()
        onNodeWithText("Debug").assertDoesNotExist()
        shot("debug-closed")
      }
    } finally {
      controller.session?.state?.value?.log?.let {
        out.resolve("debug-log.txt").writeText(it.joinToString("\n"))
      }
      javax.swing.SwingUtilities.invokeAndWait { controller.close() }
      relay.close()
      folder.deleteRecursively()
    }
  }
}
