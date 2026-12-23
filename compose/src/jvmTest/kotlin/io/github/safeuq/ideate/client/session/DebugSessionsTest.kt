package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.kernel.DebugApis
import io.github.safeuq.ideate.client.kernel.DebuggerJsonApi
import io.github.safeuq.ideate.client.kernel.JsonWithFlows
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull

private const val RPC = "com.intellij.platform.debugger.impl.rpc"

/** `Main.java`'s `VirtualFileId`, with backendId 307. */
private const val FILE = "RErg1wOBqwcQAAAAMwEAADMBAADP6KigogEAAAAAAAAAAAAAAAAAAA=="

/** The messages are those a 263.7307.200 backend sent for our own `Main`, shortened. */
class DebugSessionsTest {
  private val calls = mutableListOf<String>()
  private val log = mutableListOf<String>()
  private var shown = 0
  private val managerEvents = Channel<JsonWithFlows>(Channel.UNLIMITED)
  private val sessionEvents = mutableMapOf<Int, Channel<JsonWithFlows>>()
  private val paused = Channel<JsonWithFlows>(Channel.UNLIMITED)
  private val threads = Channel<JsonWithFlows>(Channel.UNLIMITED)
  private val frames = Channel<JsonWithFlows>(Channel.UNLIMITED)
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
  private var running = message("""{"list":[],"currentSessionId":null,"eventFlow":"events"}""")

  private fun message(json: String, vararg flows: Pair<String, Flow<JsonWithFlows>>) =
    JsonWithFlows(
      Json.parseToJsonElement(json),
      mapOf("events" to managerEvents.receiveAsFlow()) + flows,
    )

  private fun api(name: String, answer: (String) -> Any? = { Unit }) =
    DebuggerJsonApi { method, args ->
      calls += "$name.$method ${args.last()}"
      answer(method)
    }

  private val debug =
    DebugSessions(
      DebugApis(
        manager = api("manager") { if (it == "sessions") running else Unit },
        session =
          api("session") { if (it == "computeExecutionStacks") threads.receiveAsFlow() else Unit },
        stack = api("stack") { frames.receiveAsFlow() },
        tab =
          api("tab") {
            flowOf(
              message(
                """{"tabInfo":{"showTab":"show"},"pausedInfo":"paused"}""",
                "show" to flowOf(message("{}")),
                "paused" to paused.receiveAsFlow(),
              ),
            )
          },
        process = api("process") { JsonNull },
      ),
      JsonNull,
      scope,
      { shown++ },
      log::add,
    )

  private fun state(paused: Boolean = false, stopped: Boolean = false) =
    """{"isPaused":$paused,"isStopped":$stopped,"isPauseActionSupported":true,
      "isStepOverActionAllowed":true,"isStepOutActionAllowed":true}"""

  private fun session(id: Int, name: String = "Main", state: String = state()): String {
    sessionEvents[id] = Channel(Channel.UNLIMITED)
    return """{"id":{"uid":$id},"runContentDescriptorId":{"uid":${id + 100}},
      "initialSessionState":$state,"sessionName":"$name","sessionEvents":"session$id",
      "sessionDataDto":{"id":{"uid":10}},
      "consoleViewData":{"remoteData":{"consoleId":$id}},
      "processHandlerDto":{"processHandlerId":{"uid":17},"killableProcessInfo":{"canKillProcess":true}}}"""
  }

  private fun flowOf(id: Int) = "session$id" to sessionEvents.getValue(id).receiveAsFlow()

  private fun start(id: Int, name: String = "Main") {
    val session = session(id, name)
    managerEvents.trySend(
      message(
        """{"type":"$RPC.XDebuggerManagerSessionEvent.ProcessStarted","sessionDto":$session}""",
        flowOf(id),
      ),
    )
  }

  private fun event(id: Int, name: String, state: String) {
    sessionEvents
      .getValue(id)
      .trySend(message("""{"type":"$RPC.XDebuggerSessionEvent.$name","state":$state}"""))
  }

  private fun position(line: Int) =
    """{"line":$line,"offset":128,"fileId":{"serializedValue":"$FILE"},"textRangeDto":null}"""

  private fun thread(id: Int, name: String) =
    """{"executionStackId":{"uid":$id},"displayName":"$name","icon":null}"""

  private fun frame(id: Int, text: String, line: Int?) =
    """{"stackFrameId":{"uid":$id},"sourcePosition":${line?.let(::position)},
      "textPresentation":${presentation(text)},
      "captionInfo":{"hasSeparatorAbove":false,"caption":null},"backgroundColor":null}"""

  private fun presentation(text: String) =
    """{"fragments":[{"text":"$text","textAttributes":{"bgColor":null,"fgColor":null,"waveColor":null,"style":0}}],
      "iconId":null,"tooltipText":null}"""

  private fun suspended(context: Int) =
    """{"suspendContextDto":{"id":{"uid":$context},"isStepping":false},
      "executionStack":${thread(19, "main")},"stackFrame":${frame(20, "at Main.main(Main.java:5)", 4)},
      "topSourcePositionDto":${position(4)}}"""

  private fun pauseAt(id: Int, context: Int) {
    sessionEvents
      .getValue(id)
      .trySend(
        message(
          """{"type":"$RPC.XDebuggerSessionEvent.SessionPaused","state":${state(paused = true)},
            "suspendData":${suspended(context)}}""",
        ),
      )
  }

  private fun newFrames(last: Boolean, vararg sent: String) {
    frames.trySend(
      message(
        """{"type":"$RPC.XStackFramesEvent.XNewStackFrames","frames":[${sent.joinToString()}],
          "frameToSelectId":null,"last":$last}""",
      ),
    )
  }

  private fun pause() = checkNotNull(tab().pause)

  private fun follow() = scope.launch { debug.follow() }

  private fun tab() = debug.state.value.tabs.single()

  /**
   * A paused program showed no line and no frames.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun aPauseHasItsLineAndTheFramesOnceTheyShow() {
    follow()
    start(9)
    pauseAt(9, 18)
    assertEquals(4, pause().position?.line)
    assertEquals(307, fileIdOf(pause().position!!.fileId)?.backendId)
    assertFalse(calls.any { it.startsWith("stack") }, "frames asked for with the view hidden")
    debug.watch(true)
    newFrames(false, frame(20, "at Main.main(Main.java:5)", 4), frame(21, "caller", 7))
    assertTrue(pause().framesLoading)
    newFrames(true)
    assertFalse(pause().framesLoading)
    frames.trySend(
      message(
        """{"type":"$RPC.XStackFramesEvent.NewPresentation","stackFrameId":{"uid":20},
          "presentation":${presentation("main:5, Main")}}""",
      ),
    )
    assertEquals(
      listOf("main:5, Main", "caller"),
      pause().frames.map { frame -> frame.text.joinToString("") { it.text } },
    )
    event(9, "SessionResumed", state())
    assertNull(tab().pause)
  }

  /**
   * A click on a caller shows its line, not as the top frame's, and tells the backend.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun aClickedFrameIsTheCurrentOne() {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    newFrames(true, frame(20, "top", 4), frame(21, "caller", 7))
    debug.selectFrame(tab().id, pause().frames[1].id)
    assertEquals(7, pause().position?.line)
    assertFalse(pause().isTopFrame)
    assertTrue("session.setCurrentStackFrame false" in calls)
  }

  /**
   * The other threads are asked for when the thread box opens; the chosen one's first frame becomes
   * the current one.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun aChosenThreadShowsItsFrames() {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    newFrames(true, frame(20, "top", 4))
    assertFalse(calls.any { "computeExecutionStacks" in it })
    debug.chooseThread(true)
    threads.trySend(
      message(
        """{"type":"$RPC.NewExecutionStacksEvent","last":true,
          "stacks":[${thread(19, "main")},${thread(22, "Finalizer")}]}""",
      ),
    )
    assertEquals(listOf("main", "Finalizer"), pause().threads.map { it.name })
    debug.selectThread(tab().id, pause().threads[1])
    newFrames(true, frame(30, "wait", null))
    assertEquals("""{"uid":30}""", pause().frame.toString())
    assertNull(pause().position)
    assertTrue("session.setCurrentStackFrame true" in calls)
  }

  /**
   * The first breakpoint brings up the Threads view, a later one leaves the chosen view, and the
   * console comes up at the end (`LayoutAttractionPolicy.FocusOnce`).
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun theViewsComeUpAsInIntelliJ() {
    follow()
    start(9)
    assertEquals(DebugView.CONSOLE, tab().view)
    val byUser = """{"pausedByUser":true,"topFrameIsAbsent":false}"""
    paused.trySend(message(byUser))
    assertEquals(DebugView.THREADS, tab().view)
    debug.show(tab().id, DebugView.CONSOLE)
    paused.trySend(message(byUser))
    assertEquals(DebugView.CONSOLE, tab().view)
    debug.show(tab().id, DebugView.THREADS)
    event(9, "SessionStopped", state(stopped = true))
    assertEquals(DebugView.CONSOLE, tab().view)
  }

  /**
   * A message of a type Ideate doesn't know is named once and ends nothing.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun anUnknownTypeIsLoggedOnce() {
    follow()
    start(9)
    event(9, "Something", state())
    event(9, "Something", state())
    assertEquals(listOf("Debug: unknown session event Something"), log)
    event(9, "SessionPaused", state(paused = true))
    assertTrue(tab().paused)
  }

  @AfterTest fun stop() = scope.cancel()

  /**
   * Debug ran the program and showed no session.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun aSessionGetsATabThatFollowsIt() {
    follow()
    start(9)
    assertEquals(
      DebugTab("""{"uid":9}""", "Main", consoleId = 9),
      debug.state.value.selectedTab,
    )
    assertEquals(1, shown)
    event(9, "SessionPaused", state(paused = true))
    assertTrue(tab().paused)
    event(9, "SessionResumed", state())
    assertFalse(tab().paused)
  }

  /**
   * A program stopped while paused still says `isPaused`: Resume must not stay on.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun aSessionStoppedWhilePausedIsStopped() {
    follow()
    start(9)
    event(9, "SessionPaused", state(paused = true))
    event(9, "SessionStopped", state(paused = true, stopped = true))
    assertTrue(tab().stopped)
    assertFalse(tab().paused)
  }

  /**
   * After a reconnect the running sessions come in `list`, not as events.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun aRunningSessionComesBackPaused() {
    val session = session(9, state = state(paused = true))
    running =
      message(
        """{"list":[$session],"currentSessionId":{"uid":9},"eventFlow":"events"}""",
        flowOf(9),
      )
    follow()
    assertTrue(tab().paused)
    event(9, "SessionResumed", state())
    assertFalse(tab().paused)
  }

  /**
   * The window comes up at a breakpoint, and stays as it is while stepping (`pausedByUser` false).
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun aBreakpointShowsTheWindow() {
    follow()
    start(9)
    paused.trySend(message("""{"pausedByUser":false,"topFrameIsAbsent":false}"""))
    assertEquals(1, shown)
    paused.trySend(message("""{"pausedByUser":true,"topFrameIsAbsent":false}"""))
    assertEquals(2, shown)
  }

  /**
   * A new run of "Main" takes the ended one's tab; one that still runs keeps its own.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun aNewRunTakesTheEndedOnesTab() {
    follow()
    start(9)
    start(10)
    assertEquals(2, debug.state.value.tabs.size)
    event(9, "SessionStopped", state(stopped = true))
    start(11)
    assertEquals(
      listOf("""{"uid":11}""", """{"uid":10}"""),
      debug.state.value.tabs.map { it.id },
    )
    assertEquals("""{"uid":11}""", debug.state.value.selected)
    assertTrue("""manager.sessionTabClosed {"uid":109}""" in calls)
  }

  /**
   * Stop ends the program; a second Stop, while it still runs, kills it.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun aSecondStopKills() {
    follow()
    start(9)
    debug.stop(tab().id)
    debug.stop(tab().id)
    assertEquals(
      listOf("""process.destroyProcess {"uid":17}""", """process.killProcess {"uid":17}"""),
      calls.filter { it.startsWith("process") },
    )
  }

  /**
   * Closing a running session's tab asks; Terminate closes it once the program has ended.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun closingARunningSessionAsks() {
    follow()
    start(9)
    val id = tab().id
    debug.close(id, ProcessClose.ASK)
    assertEquals(id, debug.state.value.closing)
    debug.cancelClose()
    assertNull(debug.state.value.closing)
    assertFalse(calls.any { it.startsWith("process") })
    debug.close(id, ProcessClose.TERMINATE)
    assertEquals(id, tab().id)
    event(9, "SessionStopped", state(stopped = true))
    assertEquals(DebugState(), debug.state.value)
    assertEquals(1, calls.count { it == """manager.sessionTabClosed {"uid":109}""" })
  }

  /**
   * The tab left of a closed one is selected, and the backend is told.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun closingSelectsTheLeftNeighbour() {
    follow()
    start(9, "First")
    start(10, "Second")
    event(10, "SessionStopped", state(stopped = true))
    debug.close("""{"uid":10}""", ProcessClose.ASK)
    assertEquals("""{"uid":9}""", debug.state.value.selected)
    assertEquals("""manager.sessionTabSelected {"uid":9}""", calls.last { "Selected" in it })
  }

  /**
   * An event type we don't know is skipped, by name only: its fields can hold the program's values.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun anUnknownEventIsSkipped() {
    follow()
    start(9)
    sessionEvents
      .getValue(9)
      .trySend(message("""{"type":"$RPC.XDebuggerSessionEvent.Future","value":"secret"}"""))
    managerEvents.trySend(message("""{"type":"$RPC.XDebuggerManagerSessionEvent.Future"}"""))
    event(9, "SessionPaused", state(paused = true))
    assertTrue(tab().paused)
    assertEquals(listOf("Debug: unknown session event Future", "Debug: unknown event Future"), log)
  }
}
