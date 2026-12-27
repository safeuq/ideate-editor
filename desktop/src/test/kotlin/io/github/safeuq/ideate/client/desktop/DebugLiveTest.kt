package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.connect.ConnectController
import io.github.safeuq.ideate.client.connect.ConnectionHistory
import io.github.safeuq.ideate.client.connect.EditorApp
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.session.BreakpointClick
import io.github.safeuq.ideate.client.session.Breakpoints
import io.github.safeuq.ideate.client.session.DebugFrame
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
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import org.jetbrains.skia.Image
import org.junit.jupiter.api.Assumptions.assumeTrue

/** `{String[0]@937}` without the number, which each run picks anew. */
private fun unnumbered(value: String) = value.replace(Regex("@\\d+"), "")

private fun DebugFrame.name() = text.joinToString("") { it.text }

/**
 * Debug against a live backend. Skipped unless `DRIVER_LINK` is set; `DRIVER_FILE` is
 * `<project>/src/Main.java`, which runs line 5, a call of its method `same`, five times, prints
 * "done", calls a lambda whose body is line 11 through the JDK, and writes `out/ended.txt` last.
 * `Application.Main` is the selected run configuration. Screenshots go to `DRIVER_OUT`.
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
    val isConnected
      get() = sockets.isNotEmpty()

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
    // The test's body ends after 1 minute otherwise, whatever testTimeout says.
    System.setProperty("kotlinx.coroutines.test.default_timeout", "5m")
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
      runDesktopComposeUiTest(width = 1200, height = 800, testTimeout = 5.minutes) {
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
        fun pressText(text: String) {
          poll(text) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
          onNodeWithText(text).performClick()
        }
        fun tab() = state()?.debug?.selectedTab
        fun variables() =
          tab()?.pause?.variables?.rows?.values.orEmpty().map { row ->
            unnumbered(row.text.joinToString("") { it.text })
          }
        fun breakpointIcons() =
          state()!!
            .breakpoints
            .breakpoints
            .values
            .map {
              Breakpoints.iconPath(Breakpoints.inSession(it, tab()))
            }
            .toSet()
        fun console() =
          tab()?.consoleId?.let { id ->
            state()?.let { state ->
              state.debug.debugConsoles[id]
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
        poll("a project") { state()?.project?.projectName != null }
        // The backend drops a run asked for while it indexes a project it just opened.
        Thread.sleep(8_000)
        controller.session!!.open(requireNotNull(System.getenv("DRIVER_FILE")))
        poll("the editor") { state()?.selectedEditor != null }
        Thread.sleep(2_000)
        for ((count, line) in listOf(4, 10).withIndex()) {
          controller.session!!.breakpointClick(BreakpointClick.Install(line))
          poll("a breakpoint at $line") { state()?.breakpoints?.breakpoints?.size == count + 1 }
        }

        pressDebug()
        poll("paused") { tab()?.paused == true && console()?.text?.isNotEmpty() == true }
        poll("the frames") {
          tab()?.pause?.let { !it.framesLoading && it.frames.size == 1 } == true
        }
        poll("the line") { state()?.debug?.executionPoint?.line == 4 }
        poll("the variables") {
          variables() ==
            listOf("args = {String[0]@937} []", "total = 0", "index = 0").map(::unnumbered)
        }
        shot("debug-window")
        onAllNodesWithContentDescription("Step Over", substring = true).onLast().performClick()
        poll("a step") { state()?.debug?.executionPoint?.line == 3 }
        poll("the step's variables") { variables().size == 3 }
        shot("debug-stepped")
        controller.session!!.debugResume(tab()!!.id)
        poll("the next turn") { state()?.debug?.executionPoint?.line == 4 }
        // Into `same`, and back to before its call.
        controller.session!!.debugStepInto(tab()!!.id)
        poll("the called method") { tab()?.pause?.frames?.firstOrNull()?.canDrop == true }
        shot("debug-reset-frame")
        onAllNodesWithContentDescription("Reset Frame").onLast().performClick()
        poll("before the call") {
          state()?.debug?.executionPoint?.line == 4 && tab()?.pause?.frames?.size == 1
        }
        onNodeWithText("Console").performClick()
        shot("debug-console")
        onNodeWithText("Threads & Variables").performClick()
        size.value = Modifier.size(411.dp, 780.dp)
        shot("debug-phone-editor")
        controller.session!!.showToolWindow("Debug")
        shot("debug-phone")
        size.value = Modifier.size(620.dp, 780.dp)
        shot("debug-narrow")
        size.value = Modifier
        waitForIdle()

        val before = controller.session
        val text = console()!!.text
        relay.drop()
        // Too quick to be seen as disconnected.
        poll("the connection again") {
          relay.isConnected && state()?.connectionState?.disconnected == false
        }
        assertSame(before, controller.session)
        assertTrue(tab()?.paused == true && console()?.text == text)
        poll("the line again") { state()?.debug?.executionPoint?.line == 4 }
        poll("the frames again") { tab()?.pause?.frames?.size == 1 }
        shot("debug-reconnected")
        // The streams are the old ones: a step's news comes through them.
        onAllNodesWithContentDescription("Step Over", substring = true).onLast().performClick()
        poll("a step after the reconnect") {
          state()?.debug?.executionPoint?.line == 3 && variables().contains("total = 1")
        }

        onAllNodesWithContentDescription("Resume Program", substring = true).onLast().performClick()
        // A lambda the JDK calls.
        poll("the lambda") {
          tab()?.let {
            if (it.paused && state()?.debug?.executionPoint?.line == 4)
              controller.session!!.debugResume(it.id)
          }
          Thread.sleep(200)
          state()?.debug?.executionPoint?.line == 10 && (tab()?.pause?.frames?.size ?: 0) > 1
        }
        poll("the frames' names") { tab()!!.pause!!.frames.last().name() == "main:10, Main" }
        // The test's frame clock leaves out the grown list's layout after the reconnect (the app,
        // tried
        // the same way, doesn't); showing the view again lays it out.
        pressText("Console")
        pressText("Threads & Variables")
        val item = tab()!!.pause!!.variables!!
        controller.session!!.toggleDebugValue(
          tab()!!.id,
          item.rows.values.first { it.name == "item" }.id,
        )
        poll("the item's own value") { variables().any { it.startsWith("value = ") } }
        shot("debug-lambda")
        // The JDK's frames, folded as in IntelliJ: they have no line.
        pressText("2 hidden frames")
        poll("no line") { state()?.debug?.executionPoint == null }
        pressText("main:10, Main")
        poll("the caller's line") {
          state()?.debug?.executionPoint?.let { it.line == 9 && !it.isTopFrame } == true
        }
        shot("debug-caller")
        // Every frame of the JDK, and folded again; the chosen frame stays selected.
        fun chosen() = tab()?.pause?.currentFrame
        onAllNodesWithContentDescription("Show All Frames").onLast().performClick()
        poll("the JDK's frames") { (tab()?.pause?.frames?.size ?: 0) > 3 }
        poll("the same frame") { chosen()?.name() == "main:10, Main" }
        shot("debug-all-frames")
        onAllNodesWithContentDescription("Hide Frames from Libraries").onLast().performClick()
        poll("the folded frames") { tab()?.pause?.frames?.size == 3 }
        poll("the same frame, folded") { chosen()?.name() == "main:10, Main" }

        val paused = tab()!!.pause!!.thread!!
        pressText(paused.name)
        poll("the other threads") {
          tab()?.pause?.let { it.threads.size > 1 && !it.threadsLoading } == true
        }
        shot("debug-threads")
        // Without frames: another thread's are in the JDK, and going there makes the backend ask
        // about
        // its decompiler's licence.
        val other = tab()!!.pause!!.threads.first { "Signal Dispatcher" in it.name }
        pressText(other.name)
        poll("the other thread's frames") {
          tab()?.pause?.let { it.thread?.name == other.name && !it.framesLoading } == true
        }
        shot("debug-other-thread")
        // Every turn of the loop pauses at the breakpoint.
        poll("the end") {
          tab()?.let { if (it.paused) controller.session!!.debugResume(it.id) }
          Thread.sleep(200)
          tab()?.stopped == true && console()?.text?.contains("done") == true
        }
        shot("debug-ended")

        fun pressTool(name: String) =
          onAllNodesWithContentDescription(name, substring = true).onLast().performClick()
        pressTool("Rerun 'Main'")
        poll("the second run") { tab()?.paused == true }
        // The keys, first with the focus in the window, then in the editor.
        fun press(key: Key, shift: Boolean = false) =
          onAllNodes(isRoot())[0].performKeyInput {
            if (shift) withKeyDown(Key.ShiftLeft) { pressKey(key) } else pressKey(key)
          }
        fun at(line: Int, vararg values: String) =
          state()?.debug?.executionPoint?.line == line && variables().containsAll(values.toList())
        poll("the first turn") { at(4, "index = 0") }
        pressText("main:5, Main")
        press(Key.F8)
        poll("F8 in the window") { at(3, "index = 0") }
        // As fast as a person can. Faster, one can fall in the program's run and is dropped, as in
        // IntelliJ, where the action is off then.
        repeat(5) {
          press(Key.F8)
          Thread.sleep(400)
          waitForIdle()
        }
        poll("five quick F8") { at(4, "index = 3") }
        Thread.sleep(2_000)
        assertTrue(at(4, "index = 3"), "a key stepped twice")
        // In the editor's text.
        onAllNodes(isRoot())[0].performMouseInput { click(Offset(700f, 420f)) }
        press(Key.F9)
        poll("F9 in the editor") { at(4, "index = 4") }
        press(Key.F7)
        poll("F7 in the editor") { at(16, "value = 4") }
        press(Key.F9)
        poll("the lambda again") { state()?.debug?.executionPoint?.line == 10 }
        press(Key.F8, shift = true)
        // The debugger's own stop: past the JDK's frames and the rest of the caller's statement.
        poll("⇧F8 in the editor") { state()?.debug?.executionPoint?.line == 12 }
        // Closing the last project asks the backend's own question; the session stays until then.
        controller.session!!.closeProject(state()!!.project.openProjects.single().hostPath)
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

        val ended =
          File(requireNotNull(System.getenv("DRIVER_FILE")))
            .resolve("../../out/ended.txt")
            .normalize()
        ended.delete()
        pressDebug()
        poll("the third run") { tab()?.paused == true }
        poll("its frames") { tab()?.pause?.frames?.isNotEmpty() == true }
        Thread.sleep(3_000)
        controller.session!!.closeDebugTab(tab()!!.id)
        poll("the question again") { state()?.debug?.closing != null }
        waitForIdle()
        onNodeWithText("Disconnect").performClick()
        poll("no tab after Disconnect") { state()?.debug?.tabs?.isEmpty() == true }
        // The backend often leaves the program suspended, with JetBrains Client too (issue 523).
        val goesOn = System.nanoTime() + 10_000_000_000
        while (!ended.exists() && System.nanoTime() < goesOn) Thread.sleep(200)
        if (!ended.exists()) {
          println("Issue 523: the program stayed suspended after Disconnect")
          val classes = ended.parentFile.path
          ProcessHandle.allProcesses()
            .filter { it.info().commandLine().orElse("").contains(classes) }
            .forEach { it.destroyForcibly() }
        }

        ended.delete()
        pressDebug()
        poll("the fourth run") { tab()?.paused == true && variables().size == 3 }
        val valid = "expui/breakpoints/breakpointValid.svg"
        assertEquals(setOf<String?>(valid), breakpointIcons())
        shot("debug-valid")
        val first = tab()!!.id
        pressTool("Rerun 'Main'")
        poll("a rerun of the paused program") {
          tab()?.let { it.id != first && it.paused } == true && variables().size == 3
        }
        assertEquals(1, state()!!.debug.tabs.size)
        pressTool("Mute Breakpoints")
        poll("muted") { tab()?.muted == true }
        assertEquals(setOf<String?>("expui/breakpoints/breakpointMuted.svg"), breakpointIcons())
        shot("debug-muted")
        pressTool("Resume Program")
        poll("the end without a pause") {
          check(tab()?.pause?.position?.line != 10) { "paused at a muted breakpoint" }
          tab()?.stopped == true && ended.exists()
        }
        shot("debug-muted-ended")
      }
    } finally {
      controller.session?.logLines?.value?.let {
        out.resolve("debug-log.txt").writeText(it.joinToString("\n"))
      }
      javax.swing.SwingUtilities.invokeAndWait { controller.close() }
      relay.close()
      folder.deleteRecursively()
    }
  }
}
