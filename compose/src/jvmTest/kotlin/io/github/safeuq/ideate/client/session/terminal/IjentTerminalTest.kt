package io.github.safeuq.ideate.client.session.terminal

import com.google.protobuf.ByteString
import com.intellij.platform.ijent.impl.proto.ExitStatus
import com.intellij.platform.ijent.impl.proto.IjentGrpcGrpc
import com.intellij.platform.ijent.impl.proto.MessageFromProcess
import com.intellij.platform.ijent.impl.proto.MessageFromProcessStream
import com.intellij.platform.ijent.impl.proto.MessageToProcess
import com.intellij.platform.ijent.impl.proto.Nothing as ProtoNothing
import com.intellij.platform.ijent.impl.proto.Pid
import com.intellij.platform.ijent.impl.proto.ResizePtyRequest
import com.intellij.platform.ijent.impl.proto.ResizePtyResponse
import com.intellij.platform.ijent.impl.proto.StartProcessRequest
import com.jediterm.core.util.TermSize
import com.jetbrains.rd.util.lifetime.LifetimeDefinition
import com.jetbrains.rd.util.lifetime.isAlive
import com.jetbrains.rd.util.lifetime.onTermination
import com.jetbrains.rd.util.threading.SynchronousScheduler
import io.github.safeuq.ideate.client.session.TerminalSessionPersistedTab
import io.github.safeuq.ideate.client.session.loopbackServerBuilder
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.grpc.InsecureChannelCredentials
import io.grpc.InsecureServerCredentials
import io.grpc.ManagedChannel
import io.grpc.Server
import io.grpc.okhttp.OkHttpChannelBuilder
import io.grpc.stub.StreamObserver
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * A shell IJent runs, behind the terminal tab (docs/plans/ijent.md step 4), against a local gRPC
 * server that answers as IJent does.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/492
 */
class IjentTerminalTest {
  private val ijent = FakeIjent()
  private val server: Server =
    loopbackServerBuilder(InsecureServerCredentials.create()).addService(ijent).build().start()
  private val channel: ManagedChannel =
    OkHttpChannelBuilder.forAddress("127.0.0.1", server.port, InsecureChannelCredentials.create())
      .build()
  private val lifetime = LifetimeDefinition()
  private val logLines = LinkedBlockingQueue<String>()
  private val tabs = AtomicReference<List<TerminalTabState>>(emptyList())
  private val sessions =
    TerminalSessions(
      SynchronousScheduler,
      { edit -> tabs.updateAndGet(edit) },
      { line -> logLines += line },
      measured = null,
    )
  /** The events each tab sends to its links session, in order. */
  private val linkEvents = LinkedBlockingQueue<JsonObject>()
  private val sessionsWithLinks =
    TerminalSessions(
      SynchronousScheduler,
      { edit -> tabs.updateAndGet(edit) },
      { line -> logLines += line },
      measured = null,
      linksSession = { input, _, _, _, _ ->
        thread(isDaemon = true) {
          runBlocking { for (event in input) linkEvents += event.jsonObject }
        }
        Job()
      },
    )
  private val options =
    ShellStartupOptions(
      shellCommand = listOf("/bin/zsh", "-l"),
      workingDirectory = "/Users/me/project",
      envVariables = mapOf("TERM" to "xterm-256color"),
      initialTermSize = TermSize(120, 30),
    )

  @AfterTest
  fun stop() {
    lifetime.terminate()
    channel.shutdownNow()
    server.shutdownNow()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The start sends the command, the folder, the environment and the PTY size; the shell's output
   * reaches the tab's screen and the keys reach the shell's stdin.
   */
  @Test
  fun theShellStartsWithItsOptionsAndItsOutputReachesTheTab() {
    val id = sessions.openIjent(channel, lifetime, options)

    val start = ijent.starts.poll(10, TimeUnit.SECONDS)!!
    assertEquals(listOf("/bin/zsh", "-l"), start.argvList)
    assertEquals("/Users/me/project", start.workingDirectory.path)
    assertEquals(mapOf("TERM" to "xterm-256color"), start.envMap)
    assertEquals(120, start.pty.columns)
    assertEquals(30, start.pty.rows)

    ijent.output("me@mac project % ")
    awaitTrue {
      tabs.get().singleOrNull { it.id == id }?.screen?.lines?.firstOrNull()?.text ==
        "me@mac project %"
    }
    sessions.tab(id)!!.sendText("ls\r")
    assertEquals("ls\r", ijent.stdin.poll(10, TimeUnit.SECONDS))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Output after Open as Editor Tab leaves the tab in the editor: the tab's snapshots don't know
   * where it is shown.
   */
  @Test
  fun outputKeepsAMovedTabInTheEditor() {
    val id = sessions.openIjent(channel, lifetime, options)
    sessions.moveToEditor(id)
    ijent.output("still here")
    awaitTrue { tabs.get().single().screen.lines.firstOrNull()?.text == "still here" }
    assertEquals(true, tabs.get().single().inEditor)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/833
   *
   * A terminal that goes from the editor back to the Terminal window keeps its shell and all its
   * text: what was printed before, in the editor and after.
   */
  @Test
  fun aTabMovedBackKeepsItsShellAndItsText() {
    val id = sessions.openIjent(channel, lifetime, options)
    fun texts() = tabs.get().single().screen.lines.map { it.text }.filter { it.isNotBlank() }
    ijent.output("one\r\n")
    awaitTrue { texts() == listOf("one") }
    sessions.moveToEditor(id)
    ijent.output("two\r\n")
    awaitTrue { texts() == listOf("one", "two") }
    sessions.moveToToolWindow(id)
    ijent.output("three\r\n")
    awaitTrue { texts() == listOf("one", "two", "three") }
    assertEquals(false, tabs.get().single().inEditor)
    sessions.tab(id)!!.sendText("ls\r")
    assertEquals("ls\r", ijent.stdin.poll(10, TimeUnit.SECONDS))
    assertEquals(1, ijent.starts.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The view sends its size once, while a restored or waiting tab hasn't started yet; that size is
   * what the tab's shell starts with, not 80 × 24 (seen live: lines wrapped at column 80 in a
   * 150-column view).
   */
  @Test
  fun aSizeSentBeforeTheTabStartsIsTheStartSize() {
    sessions.resize("not-started-yet", 150, 40)
    assertEquals(TermSize(150, 40), sessions.newTabOptions(null).initialTermSize)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A size the view sends while the shell is starting (after its options were made, before its tab
   * exists) reaches the shell once the tab is there (seen live: `stty size` said 24 80 in a
   * 150-column view).
   */
  @Test
  fun aSizeSentWhileTheShellStartsReachesIt() {
    sessions.resize("starting", 150, 40)
    val id = sessions.openIjent(channel, lifetime, options)
    ijent.starts.poll(10, TimeUnit.SECONDS)!!

    val resize = ijent.resizes.poll(10, TimeUnit.SECONDS)!!
    assertEquals(150, resize.columns)
    assertEquals(40, resize.rows)
    assertEquals(150, sessions.tab(id)!!.snapshot().screen.columns)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A new grid size goes to IJent as `ResizePty` for the shell's pid.
   */
  @Test
  fun aResizeSendsResizePty() {
    val id = sessions.openIjent(channel, lifetime, options)
    ijent.starts.poll(10, TimeUnit.SECONDS)!!

    sessions.resize(id, 100, 40)

    val resize = ijent.resizes.poll(10, TimeUnit.SECONDS)!!
    assertEquals(FakeIjent.SHELL_PID, resize.pid.pid)
    assertEquals(100, resize.columns)
    assertEquals(40, resize.rows)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The shell's exit status reaches the tab: the log has the exit code (a signal as 128 + its
   * number, as JetBrains Client reads it) and the tab closes.
   */
  @Test
  fun theExitStatusReachesTheTabAndClosesIt() {
    val id = sessions.openIjent(channel, lifetime, options)
    ijent.starts.poll(10, TimeUnit.SECONDS)!!
    awaitTrue { tabs.get().any { it.id == id } }

    ijent.exit(ExitStatus.newBuilder().setSignal("SIGKILL").build())

    awaitTrue { logLines.any { it == "Terminal $id: the shell exited with 137" } }
    awaitTrue { tabs.get().none { it.id == id } }
    assertEquals(null, sessions.tab(id))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Closing the tab runs `kill -HUP <pid>` through IJent, as JetBrains Client's
   * `terminateRemotePosixProcess` does.
   */
  @Test
  fun closingTheTabSendsSighup() {
    val id = sessions.openIjent(channel, lifetime, options)
    ijent.starts.poll(10, TimeUnit.SECONDS)!!

    sessions.close(id)

    val kill = ijent.starts.poll(10, TimeUnit.SECONDS)!!
    assertEquals(listOf("kill", "-HUP", FakeIjent.SHELL_PID.toString()), kill.argvList)
    assertTrue(kill.redirectStderr)
    awaitTrue { tabs.get().none { it.id == id } }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The links session gets the shell's folder from OSC 1341 `initialized` before any output, as
   * JetBrains Client's `trackOutputModelChanges` sends it: output printed before the folder waits
   * for it, so `src/Main.java:12` in the first output resolves from the project.
   */
  @Test
  fun theShellsFolderReachesTheLinksBeforeTheOutput() {
    sessionsWithLinks.openIjent(channel, lifetime, options.copy(shellIntegration = true))
    ijent.starts.poll(10, TimeUnit.SECONDS)!!

    ijent.output("src/Main.java:12\r\n")
    assertNull(linkEvents.poll(500, TimeUnit.MILLISECONDS), "output sent before the folder")
    ijent.output(
      osc1341("initialized", "current_directory=${hex("/Users/me/проект")}", "history_path="),
    )

    val first = linkEvents.poll(10, TimeUnit.SECONDS)!!
    assertEquals(TerminalHyperlinksDocument.WORKING_DIRECTORY_CHANGED, first.type())
    assertEquals("/Users/me/проект", first.getValue("workingDirectory").jsonPrimitive.content)
    assertEquals(
      TerminalHyperlinksDocument.CONTENT_UPDATED,
      linkEvents.poll(10, TimeUnit.SECONDS)!!.type(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * `cd sub` then `command_finished` with the new folder sends `WorkingDirectoryChanged` again; a
   * `command_finished` with the same folder sends nothing.
   */
  @Test
  fun aCommandThatChangesTheFolderSendsItAgain() {
    sessionsWithLinks.openIjent(channel, lifetime, options.copy(shellIntegration = true))
    ijent.starts.poll(10, TimeUnit.SECONDS)!!
    ijent.output(
      osc1341("initialized", "current_directory=${hex("/project")}", "history_path=") + "% ",
    )
    awaitDirectory("/project")

    ijent.output(osc1341("command_started", "command=${hex("ls")}") + "ls\r\n")
    ijent.output(
      osc1341("command_finished", "exit_code=0", "current_directory=${hex("/project")}") + "% ",
    )
    awaitContentWithoutFolder("ls")
    ijent.output(osc1341("command_started", "command=${hex("cd sub")}") + "cd sub\r\n")
    ijent.output(
      osc1341("command_finished", "exit_code=0", "current_directory=${hex("/project/sub")}") + "% ",
    )

    awaitDirectory("/project/sub")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A shell started without the integration (the scripts failed to upload) doesn't hold the output
   * back.
   */
  @Test
  fun withoutTheIntegrationTheOutputIsNotHeldBack() {
    sessionsWithLinks.openIjent(channel, lifetime, options)
    ijent.starts.poll(10, TimeUnit.SECONDS)!!

    ijent.output("% ")

    assertEquals(
      TerminalHyperlinksDocument.CONTENT_UPDATED,
      linkEvents.poll(2, TimeUnit.SECONDS)?.type(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The alternate screen gets a links session of its own on the first switch, as JetBrains Client's
   * `getOrCreateAlternateBufferEditor` installs one for its editor; a link clicked there goes to
   * that session, and one clicked after the switch back goes to the first.
   */
  @Test
  fun theAlternateScreenGetsALinksSessionOfItsOwn() {
    val opened = LinkedBlockingQueue<Pair<LinkedBlockingQueue<JsonObject>, ReceiveChannel<Long>>>()
    val perSession =
      TerminalSessions(
        SynchronousScheduler,
        { edit -> tabs.updateAndGet(edit) },
        { line -> logLines += line },
        measured = null,
        linksSession = { input, clicks, _, _, _ ->
          val events = LinkedBlockingQueue<JsonObject>()
          opened += events to clicks
          thread(isDaemon = true) {
            runBlocking { for (event in input) events += event.jsonObject }
          }
          Job()
        },
      )
    val id = perSession.openIjent(channel, lifetime, options)
    ijent.starts.poll(10, TimeUnit.SECONDS)!!
    val (main, mainClicks) = opened.poll(10, TimeUnit.SECONDS)!!
    ijent.output("% ")
    assertEquals(
      TerminalHyperlinksDocument.CONTENT_UPDATED,
      main.poll(10, TimeUnit.SECONDS)?.type(),
    )

    ijent.output("\u001b[?1049h\u001b[Hsee /a.txt")

    val (alternate, alternateClicks) =
      checkNotNull(opened.poll(10, TimeUnit.SECONDS)) { "No second links session" }
    val update = alternate.poll(10, TimeUnit.SECONDS)!!.getValue("update").jsonObject
    assertTrue(update.getValue("text").jsonPrimitive.content.startsWith("see /a.txt"))
    assertEquals(0L, update.getValue("startOffset").jsonPrimitive.long)
    val tab = perSession.tab(id)!!
    tab.followLink(7)
    assertEquals(7L, runBlocking { withTimeout(10_000) { alternateClicks.receive() } })

    ijent.output("\u001b[?1049l")
    awaitTrue { tabs.get().single { it.id == id }.screen.alternate.not() }
    tab.followLink(8)
    assertEquals(8L, runBlocking { withTimeout(10_000) { mainClicks.receive() } })
  }

  /** Skips content updates until a `WorkingDirectoryChanged`; fails on any other folder first. */
  private fun awaitDirectory(directory: String) {
    while (true) {
      val event =
        checkNotNull(linkEvents.poll(10, TimeUnit.SECONDS)) {
          "No folder $directory; log: $logLines"
        }
      if (event.type() != TerminalHyperlinksDocument.WORKING_DIRECTORY_CHANGED) continue
      assertEquals(directory, event.getValue("workingDirectory").jsonPrimitive.content)
      return
    }
  }

  /** Waits for a content update holding [text]; fails on a `WorkingDirectoryChanged` before it. */
  private fun awaitContentWithoutFolder(text: String) {
    while (true) {
      val event =
        checkNotNull(linkEvents.poll(10, TimeUnit.SECONDS)) { "No \"$text\"; log: $logLines" }
      check(event.type() != TerminalHyperlinksDocument.WORKING_DIRECTORY_CHANGED) {
        "Folder sent again: $event"
      }
      if (event.getValue("update").jsonObject.getValue("text").jsonPrimitive.content.contains(text))
        return
    }
  }

  private fun JsonObject.type() = getValue("type").jsonPrimitive.content

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * IJent tabs are named as JetBrains Client names them in split mode: "Remote", then "Remote (2)".
   */
  @Test
  fun theTabsAreNamedRemoteThenRemoteTwo() {
    // The fake IJent ends every shell after the first at once, so each tab's first title is kept.
    val firstTitles = java.util.concurrent.ConcurrentHashMap<String, String>()
    val naming =
      TerminalSessions(
        SynchronousScheduler,
        { edit ->
          tabs.updateAndGet(edit).forEach { firstTitles.putIfAbsent(it.id, it.title) }
        },
        { line -> logLines += line },
        measured = null,
      )

    val first = naming.openIjent(channel, lifetime, options)
    val second = naming.openIjent(channel, lifetime, options)

    assertEquals("Remote", firstTitles[first])
    assertEquals("Remote (2)", firstTitles[second])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The program's title (OSC 0) shows only between `command_started` and `command_finished`, as
   * JetBrains Client's WHEN_COMMAND_RUNNING default shows it; at the prompt the tab is "Remote".
   */
  @Test
  fun theProgramsTitleShowsOnlyWhileACommandRuns() {
    val id = sessions.openIjent(channel, lifetime, options)
    ijent.starts.poll(10, TimeUnit.SECONDS)!!
    fun title() = tabs.get().singleOrNull { it.id == id }?.title

    ijent.output("\u001b]0;me@mac:~/project\u0007% ")
    awaitTrue { title() == "Remote" && logLines.isEmpty().not() }
    Thread.sleep(300)
    assertEquals("Remote", title())

    ijent.output(osc1341("command_started", "command=${hex("vim a")}") + "\u001b]0;vim a\u0007")
    awaitTrue { title() == "vim a" }

    ijent.output(
      osc1341("command_finished", "exit_code=0", "current_directory=${hex("/project")}") + "% ",
    )
    awaitTrue { title() == "Remote" }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Rename Session (`TerminalRenameTabAction`) shows the new name at once, and the name stays over
   * the program's title while a command runs (`userDefinedTitle` wins in `getTitleText`).
   */
  @Test
  fun aRenamedTabKeepsItsNameOverTheProgramsTitle() {
    val id = sessions.openIjent(channel, lifetime, options)
    ijent.starts.poll(10, TimeUnit.SECONDS)!!
    fun title() = tabs.get().singleOrNull { it.id == id }?.title

    sessions.renameTab(id, "Build")
    awaitTrue { title() == "Build" }

    ijent.output(osc1341("command_started", "command=${hex("vim a")}") + "\u001b]0;vim a\u0007")
    Thread.sleep(300)
    assertEquals("Build", title())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Closing asks while a command runs, by the shell integration, and not at the prompt.
   */
  @Test
  fun closingAsksWhileACommandRuns() {
    val id = sessions.openIjent(channel, lifetime, options)
    ijent.starts.poll(10, TimeUnit.SECONDS)!!
    ijent.output(osc1341("initialized") + osc1341("command_started", "command=${hex("vim a")}"))
    awaitTrue { sessions.tab(id)?.isCommandRunning == true }
    assertTrue(sessions.shouldConfirmClosing(id))
    assertTrue(sessions.shouldConfirmClosing(id, isConnected = false))

    ijent.output(osc1341("command_finished", "exit_code=0", "current_directory=${hex("/p")}"))
    awaitTrue { sessions.tab(id)?.isCommandRunning == false }
    assertFalse(sessions.shouldConfirmClosing(id))
    assertTrue(ijent.starts.isEmpty(), "ps isn't needed")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Without the integration (`sh`) the shell's child processes decide, from `ps` on its machine.
   */
  @Test
  fun withoutTheIntegrationClosingAsksPs() {
    val id = sessions.openIjent(channel, lifetime, options)
    ijent.starts.poll(10, TimeUnit.SECONDS)!!
    ijent.helperOutput = " PPID   PID\n    1  4711\n"
    assertFalse(sessions.shouldConfirmClosing(id))
    assertEquals(
      listOf("ps", "-e", "-o", "ppid,pid"),
      ijent.starts.poll(10, TimeUnit.SECONDS)!!.argvList,
    )
    ijent.helperOutput = " PPID   PID\n 4711  4720\n"
    assertTrue(sessions.shouldConfirmClosing(id))
    ijent.starts.clear()
    assertFalse(sessions.shouldConfirmClosing(id, isConnected = false))
    assertTrue(ijent.starts.isEmpty(), "nobody can run ps without a connection")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A stored tab that runs a program instead of a shell always asks, without `ps`.
   */
  @Test
  fun aTabThatIsNoShellAlwaysAsks() {
    val stored =
      TerminalSessionPersistedTab(
        "Agent",
        shellCommand = listOf("agent"),
        workingDirectory = null,
        envVariables = emptyMap(),
        processType = "NON_SHELL",
      )
    sessions.restoreInEditor("agent", "Agent", stored, lifetime)
    sessions.openIjent(channel, lifetime, options, "agent", "Agent")
    ijent.starts.poll(10, TimeUnit.SECONDS)!!
    assertTrue(sessions.shouldConfirmClosing("agent"))
    assertTrue(sessions.shouldConfirmClosing("agent", isConnected = false))
    assertTrue(ijent.starts.isEmpty(), "ps isn't needed")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/516
   *
   * While the connection is down, or IJent hangs, even the start of `ps` gets no answer. The tab
   * closes after 10 s without asking, not after 40 s.
   */
  @Test
  fun closingWaitsTenSecondsForASilentIjent() {
    val id = sessions.openIjent(channel, lifetime, options)
    assertEquals(listOf("/bin/zsh", "-l"), ijent.starts.poll(10, TimeUnit.SECONDS)!!.argvList)
    ijent.silent = true
    val start = System.nanoTime()
    assertFalse(sessions.shouldConfirmClosing(id))
    assertTrue(System.nanoTime() - start < TimeUnit.SECONDS.toNanos(20))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/558
   *
   * Leaving a session ends its shells before the connection, whose end nothing on the backend's
   * machine takes as a hang-up: `sh tick.sh` went on running there after Terminate. The tabs stay
   * open until the connection ends, so they are stored and come back at the next connect.
   */
  @Test
  fun theShellEndsBeforeTheConnection() {
    val connection = FakeBackend().connection
    val machine = IjentMachine(channel, "darwin")
    connection.backendMachine.outcome.complete(machine)
    val events = CopyOnWriteArrayList<String>()
    connection.lifetime.onTermination { events += "connection ended, ${tabs.get().size} tab" }
    ijent.beforeHangup = {
      Thread.sleep(500)
      events += "shell ended"
    }
    sessions.openIjent(channel, lifetime, options, shells = machine.shells)

    connection.close()

    awaitTrue { events.size == 2 }
    assertEquals(listOf("shell ended", "connection ended, 1 tab"), events.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/558
   *
   * While the connection is down nothing can reach the shell, so its end isn't waited for.
   */
  @Test
  fun aLostConnectionEndsWithoutWaitingForTheShell() {
    val connection = FakeBackend().connection
    val machine = IjentMachine(channel, "darwin")
    connection.backendMachine.outcome.complete(machine)
    ijent.silent = true
    sessions.openIjent(channel, lifetime, options, shells = machine.shells)
    connection.disconnected.set(true)
    val start = System.nanoTime()

    connection.close()

    awaitTrue { !connection.lifetime.isAlive }
    assertTrue(System.nanoTime() - start < RunningShells.END_WAIT_NANOS / 2)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1005
   *
   * A program that ignores the hang-up holds the connection for seconds after a project was left.
   * Quitting the app then ends the connection at once, or the backend would never hear of it.
   */
  @Test
  fun quittingEndsTheConnectionWithoutWaitingForTheShell() {
    val connection = FakeBackend().connection
    val machine = IjentMachine(channel, "darwin")
    connection.backendMachine.outcome.complete(machine)
    ijent.silent = true
    sessions.openIjent(channel, lifetime, options, shells = machine.shells)
    connection.close()
    Thread.sleep(500)
    assertTrue(connection.lifetime.isAlive, "the shell is waited for")
    val start = System.nanoTime()

    connection.closeNow()

    awaitTrue { !connection.lifetime.isAlive }
    assertTrue(System.nanoTime() - start < RunningShells.END_WAIT_NANOS / 2)
  }

  private fun osc1341(vararg parts: String) = "\u001b]1341;" + parts.joinToString(";") + "\u0007"

  private fun hex(text: String) = java.util.HexFormat.of().formatHex(text.toByteArray())

  private fun awaitTrue(condition: () -> Boolean) {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
    while (!condition()) {
      check(System.nanoTime() < deadline) { "Timed out; log: $logLines, tabs: ${tabs.get()}" }
      Thread.sleep(20)
    }
  }
}

/**
 * IJent's process calls for one shell (pid [SHELL_PID]) and its helpers: the first `StartProcess`
 * is the shell, later ones (e.g. `kill -HUP`) exit at once, and a `kill -HUP` ends the shell.
 */
private class FakeIjent : IjentGrpcGrpc.IjentGrpcImplBase() {
  val starts = LinkedBlockingQueue<StartProcessRequest>()
  val stdin = LinkedBlockingQueue<String>()
  val resizes = LinkedBlockingQueue<ResizePtyRequest>()
  private val shell = AtomicReference<StreamObserver<MessageFromProcess>>()
  private val outputs = CopyOnWriteArrayList<StreamObserver<MessageFromProcessStream>>()
  private val attached = CountDownLatch(1)
  @Volatile var helperOutput = ""
  /** Helpers get no answer. */
  @Volatile var silent = false
  @Volatile var beforeHangup = {}

  override fun startProcess(
    response: StreamObserver<MessageFromProcess>,
  ): StreamObserver<MessageToProcess> =
    object : StreamObserver<MessageToProcess> {
      override fun onNext(message: MessageToProcess) {
        when (message.messageCase) {
          MessageToProcess.MessageCase.START_PROCESS -> {
            val request = message.startProcess
            starts += request
            if (shell.compareAndSet(null, response)) {
              response.onNext(started(SHELL_PID))
            } else if (!silent) {
              response.onNext(started(SHELL_PID + 1))
              response.onNext(exited(ExitStatus.newBuilder().setCode(0).build()))
              response.onCompleted()
              if (request.argvList.take(2) == listOf("kill", "-HUP")) {
                beforeHangup()
                exit(ExitStatus.newBuilder().setSignal("SIGHUP").build())
              }
            }
          }
          MessageToProcess.MessageCase.STDIN -> stdin += message.stdin.toStringUtf8()
          else -> Unit
        }
      }

      override fun onError(failure: Throwable) = Unit

      override fun onCompleted() = Unit
    }

  override fun attachProcessStdout(
    request: Pid,
    response: StreamObserver<MessageFromProcessStream>,
  ) {
    if (request.pid != SHELL_PID) {
      response.onNext(
        MessageFromProcessStream.newBuilder()
          .setData(ByteString.copyFromUtf8(helperOutput))
          .build(),
      )
      response.onNext(
        MessageFromProcessStream.newBuilder().setEof(ProtoNothing.getDefaultInstance()).build(),
      )
      return response.onCompleted()
    }
    outputs += response
    attached.countDown()
  }

  override fun resizePty(request: ResizePtyRequest, response: StreamObserver<ResizePtyResponse>) {
    resizes += request
    response.onNext(ResizePtyResponse.newBuilder().setOk(true).build())
    response.onCompleted()
  }

  override fun killProcess(request: Pid, response: StreamObserver<ProtoNothing>) {
    exit(ExitStatus.newBuilder().setSignal("SIGKILL").build())
    response.onNext(ProtoNothing.getDefaultInstance())
    response.onCompleted()
  }

  fun output(text: String) {
    check(attached.await(10, TimeUnit.SECONDS)) { "Nothing attached to the shell's stdout" }
    outputs.forEach { output ->
      output.onNext(
        MessageFromProcessStream.newBuilder().setData(ByteString.copyFromUtf8(text)).build(),
      )
    }
  }

  fun exit(status: ExitStatus) {
    outputs.forEach { output ->
      output.onNext(
        MessageFromProcessStream.newBuilder().setEof(ProtoNothing.getDefaultInstance()).build(),
      )
      output.onCompleted()
    }
    shell.get()?.let { response ->
      response.onNext(exited(status))
      response.onCompleted()
    }
  }

  private fun started(pid: Long) =
    MessageFromProcess.newBuilder().setStartSuccess(Pid.newBuilder().setPid(pid)).build()

  private fun exited(status: ExitStatus) =
    MessageFromProcess.newBuilder().setExitStatus(status).build()

  companion object {
    const val SHELL_PID = 4711L
  }
}
