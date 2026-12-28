package io.github.safeuq.ideate.client.session

import fleet.rpc.RemoteApiDescriptor
import io.github.safeuq.ideate.client.kernel.DebugApis
import io.github.safeuq.ideate.client.kernel.DebugSessionApiDescriptor
import io.github.safeuq.ideate.client.kernel.DebugSessionTabApiDescriptor
import io.github.safeuq.ideate.client.kernel.DebugSessionsApiDescriptor
import io.github.safeuq.ideate.client.kernel.DebuggerEvaluatorApiDescriptor
import io.github.safeuq.ideate.client.kernel.DebuggerJsonApi
import io.github.safeuq.ideate.client.kernel.DebuggerNavigationApiDescriptor
import io.github.safeuq.ideate.client.kernel.DebuggerValueMarkupApiDescriptor
import io.github.safeuq.ideate.client.kernel.DebuggerValueModifierApiDescriptor
import io.github.safeuq.ideate.client.kernel.ExecutionStackApiDescriptor
import io.github.safeuq.ideate.client.kernel.JavaDebuggerActionsApiDescriptor
import io.github.safeuq.ideate.client.kernel.JavaDebuggerSessionApiDescriptor
import io.github.safeuq.ideate.client.kernel.JsonWithFlows
import io.github.safeuq.ideate.client.kernel.ProcessHandlerApiDescriptor
import io.github.safeuq.ideate.client.kernel.ValueApiDescriptor
import io.github.safeuq.ideate.client.ui.JavaActions
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.Pins
import io.github.safeuq.ideate.client.ui.ValueActions
import io.github.safeuq.ideate.client.ui.asTree
import io.github.safeuq.ideate.client.ui.viewAs
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

private const val RPC = "com.intellij.platform.debugger.impl.rpc"

/** `Main.java`'s `VirtualFileId`, with backendId 307. */
private const val FILE = "RErg1wOBqwcQAAAAMwEAADMBAADP6KigogEAAAAAAAAAAAAAAAAAAA=="

private val ADDED =
  listOf(
    "Show Instances",
    "Show ArrayList Objects…",
    "Calculate Retained Size…",
    "Mute Renderers",
    "Customize Data Views…",
  )

/** The messages are those a 263.7307.200 backend sent for our own `Main`, shortened. */
class DebugSessionsTest {
  private val calls = mutableListOf<String>()
  private val log = mutableListOf<String>()
  private var shown = 0
  private var savedPins: Set<PinnedMember>? = null
  private var savedInline = emptyList<Pair<String, WatchPlace?>>()

  /** The path of the file the program stops in. */
  private var stoppedIn = "/Main.java"

  /** The watches as they were saved, each time. */
  private val saved = mutableListOf<Pair<String, List<String>>>()
  private val managerEvents = Channel<JsonWithFlows>(Channel.UNLIMITED)
  private val sessionEvents = mutableMapOf<Int, Channel<JsonWithFlows>>()
  private val paused = Channel<JsonWithFlows>(Channel.UNLIMITED)
  private val restart = Channel<Unit>(Channel.UNLIMITED)
  private val starting = Channel<JsonWithFlows>(Channel.UNLIMITED)
  private val muted = Channel<JsonWithFlows>(Channel.UNLIMITED)
  private val threads = Channel<JsonWithFlows>(Channel.UNLIMITED)
  private val frames = Channel<JsonWithFlows>(Channel.UNLIMITED)
  /** The children asked for, by the container's uid. */
  private val children = mutableMapOf<Int, Channel<JsonWithFlows>>()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
  private var running = message("""{"list":[],"currentSessionId":null,"eventFlow":"events"}""")

  private fun message(json: String, vararg flows: Pair<String, Flow<JsonWithFlows>>) =
    JsonWithFlows(
      Json.parseToJsonElement(json),
      mapOf("events" to managerEvents.receiveAsFlow(), "muted" to muted.receiveAsFlow()) + flows,
    )

  /** The place `runToPosition` was last asked for. */
  private var ranTo: Any? = null

  private fun api(
    name: String,
    descriptor: RemoteApiDescriptor<DebuggerJsonApi>,
    answer: suspend (String) -> Any? = { Unit },
  ) =
    fake(descriptor) { method, args ->
      calls += "$name.$method ${args.last()}"
      if (method == "runToPosition") ranTo = args[1]
      answer(method)
    }

  /**
   * Refuses what [descriptor] does not declare, as the RPC client does: Duplicate Watch asked for
   * an undeclared method and took the bare name instead.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/582
   */
  private fun fake(
    descriptor: RemoteApiDescriptor<DebuggerJsonApi>,
    answer: suspend (String, Array<Any?>) -> Any?,
  ) = DebuggerJsonApi { method, args ->
    assertEquals(descriptor.getSignature(method).parameters.size, args.size, method)
    answer(method, args)
  }

  /** The answers of `evaluateFullValue`. */
  private val fullValues = Channel<JsonElement>(Channel.UNLIMITED)

  /** The answers of `computeInlineData`, by the value's uid, and the values it was asked for. */
  private val places = mutableMapOf<Int, JsonWithFlows>()
  private val placesAsked = mutableListOf<Int>()

  /** The answers of `computeExpression`, by the value's uid. */
  private val expressions = mutableMapOf<Int, JsonElement>()

  /** The uids whose `computeExpression` waits for this. */
  private val slowExpressions = mutableMapOf<Int, CompletableDeferred<Unit>>()

  /** The answer of `expressionInfoAtOffset`. */
  private var expressionInfo: JsonElement? = null

  /** What `evaluateXExpression` gave, one for each call. */
  private val answers = mutableListOf<CompletableDeferred<JsonWithFlows>>()

  /** What `setValue` gave, one for each call. */
  private val valueAnswers = mutableListOf<CompletableDeferred<JsonElement>>()

  /** The answer of `computeSmartStepTargets`. */
  private var smartTargets = CompletableDeferred<JsonElement?>()

  private fun target(id: Int, start: Int? = null, end: Int = 0) =
    """{"id":{"uid":$id},"iconId":null,"text":"call$id()","description":null,
      "textRange":${start?.let { """{"startOffset":$it,"endOffset":$end}""" }},
      "needsForcedSmartStepInto":false}"""

  private fun answerTargets(vararg targets: String) {
    smartTargets.complete(Json.parseToJsonElement("[${targets.joinToString()}]"))
  }

  /** A paused program that was asked for the calls of its line. */
  private fun smartStepAsked() {
    follow()
    start(9)
    pauseAt(9, context = 18)
    debug.smartStepInto(tab().id) { it == stoppedIn }
    assertEquals("""session.computeSmartStepTargets {"uid":9}""", calls.last())
  }

  private val debug =
    DebugSessions(
      DebugApis(
        manager =
          api("manager", DebugSessionsApiDescriptor) { if (it == "sessions") running else Unit },
        session =
          api("session", DebugSessionApiDescriptor) {
            when (it) {
              "computeExecutionStacks" -> threads.receiveAsFlow()
              "computeSmartStepTargets" -> smartTargets.await()
              "createDocument" -> message("""{"expressionFlow":"events"}""")
              else -> Unit
            }
          },
        stack =
          api("stack", ExecutionStackApiDescriptor) {
            when (it) {
              "canDrop" -> true
              "dropFrame" -> Unit
              else -> frames.receiveAsFlow()
            }
          },
        value =
          fake(ValueApiDescriptor) { method, args ->
            val uid = (args.last() as JsonObject).getValue("uid").jsonPrimitive.int
            if (method == "computeInlineData") {
              assertEquals("""{"uid":$uid}""", args.last().toString())
              return@fake places.also { placesAsked += uid }[uid]
            }
            calls += "value.$method ${args.last()}"
            if (method == "evaluateFullValue") return@fake fullValues.receiveAsFlow()
            if (method == "computeExpression") {
              slowExpressions[uid]?.await()
              return@fake expressions[uid]
            }
            Channel<JsonWithFlows>(Channel.UNLIMITED).also { children[uid] = it }.receiveAsFlow()
          },
        tab =
          api("tab", DebugSessionTabApiDescriptor) {
            flowOf(
              JsonWithFlows(
                Json.parseToJsonElement(
                  """{"tabInfo":{"showTab":"show","iconId":null,"executionEnvironmentProxyDto":
                    {"rerunIcon":null,"isStartingInitial":false,"isStarting":"starting",
                    "restartRequest":"restart"}},"pausedInfo":"paused"}""",
                ),
                mapOf(
                  "show" to flowOf(message("{}")),
                  "paused" to paused.receiveAsFlow(),
                  "starting" to starting.receiveAsFlow(),
                ),
                mapOf("restart" to restart),
              ),
            )
          },
        process = api("process", ProcessHandlerApiDescriptor) { JsonNull },
        evaluator =
          fake(DebuggerEvaluatorApiDescriptor) { method, args ->
            calls += "evaluator.$method ${args.joinToString(" ")}"
            if (method == "expressionInfoAtOffset") return@fake expressionInfo
            CompletableDeferred<JsonWithFlows>().also { answers += it }
          },
        modifier =
          fake(DebuggerValueModifierApiDescriptor) { method, args ->
            calls += "modifier.$method ${args.joinToString(" ")}"
            if (method == "initialValueEditorText") "7"
            else CompletableDeferred<JsonElement>().also { valueAnswers += it }
          },
        navigation =
          fake(DebuggerNavigationApiDescriptor) { method, args ->
            calls += "navigation.$method ${args.joinToString(" ")}"
            CompletableDeferred(true)
          },
        javaActions =
          fake(JavaDebuggerActionsApiDescriptor) { method, args ->
            calls += "java.$method ${args.joinToString(" ")}"
            Unit
          },
        javaSession =
          fake(JavaDebuggerSessionApiDescriptor) { method, args ->
            calls += "java.$method ${args.joinToString(" ")}"
            Unit
          },
        markup =
          fake(DebuggerValueMarkupApiDescriptor) { method, args ->
            calls += "markup.$method ${args.joinToString(" ")}"
            Unit
          },
      ),
      JsonNull,
      scope,
      { shown++ },
      log::add,
      saveWatches = { name, watches -> saved += name to watches.map { it.expression.text } },
      saveInlineWatches = {
        savedInline = it.map { watch -> watch.expression.text to watch.place }
      },
      pathOf = { stoppedIn },
      memoryAgent = true,
      savePinned = { savedPins = it },
    )

  private fun state(
    paused: Boolean = false,
    stopped: Boolean = false,
    forceStepInto: Boolean = true,
  ) =
    """{"isPaused":$paused,"isStopped":$stopped,"isPauseActionSupported":true,
      "isStepOverActionAllowed":true,"isStepOutActionAllowed":true,"isRunToCursorActionAllowed":true,
      "isForceStepIntoActionAllowed":$forceStepInto}"""

  private fun session(id: Int, name: String = "Main", state: String = state()): String {
    sessionEvents[id] = Channel(Channel.UNLIMITED)
    return """{"id":{"uid":$id},"runContentDescriptorId":{"uid":${id + 100}},
      "initialSessionState":$state,"sessionName":"$name","isLibraryFrameFilterSupported":true,"smartStepIntoHandlerDto":{"title":"Step Into"},"sessionEvents":"session$id","processDescriptor":"process",
      "sessionDataDto":{"id":{"uid":10},"configurationName":"Application","initialBreakpointsMuted":false,"breakpointsMutedFlow":"muted"},
      "consoleViewData":{"remoteData":{"consoleId":$id}},
      "processHandlerDto":{"processHandlerId":{"uid":17},"killableProcessInfo":{"canKillProcess":true}}}"""
  }

  private fun flowOf(id: Int) = "session$id" to sessionEvents.getValue(id).receiveAsFlow()

  /** `XDebugSessionDto.processDescriptor` of the programs that start next. */
  private var process: JsonWithFlows? = null

  private fun start(id: Int, name: String = "Main") {
    val session = session(id, name)
    managerEvents.trySend(
      message(
        """{"type":"$RPC.XDebuggerManagerSessionEvent.ProcessStarted","sessionDto":$session}""",
        flowOf(id),
        "process" to listOfNotNull(process).asFlow(),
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

  private fun frame(id: Int, text: String, line: Int?, canDrop: String = "NO") =
    """{"stackFrameId":{"uid":$id},"canDrop":"$canDrop","sourcePosition":${line?.let(::position)},
      "textPresentation":${presentation(text)},
      "equalityObject":{"type":"$RPC.XStackFrameStringEqualityObject","value":"Main.main"},
      "captionInfo":{"hasSeparatorAbove":false,"caption":null},"backgroundColor":null}"""

  private fun presentation(text: String, color: String = "null") =
    """{"fragments":[{"text":"$text","textAttributes":{"bgColor":null,"fgColor":$color,"waveColor":null,"style":0}}],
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

  /** `XValueDto.descriptor` of the values that are added next. */
  private var descriptors = emptyList<JsonWithFlows>()

  /** `AddChildren`: values by uid and name. */
  private fun addValues(
    container: Int,
    vararg values: Pair<Int, String>,
    last: Boolean = true,
    modifiable: Boolean = false,
    source: Boolean = false,
    typeSource: Boolean = false,
    /** The type for Pin to Top; null when the debugger pins nothing. */
    tag: String? = null,
    canBePinned: Boolean = true,
    /** The mark of the values, now and later; null when they can't be marked. */
    mark: Flow<JsonWithFlows>? = null,
  ) {
    val pin = tag?.let { """{"canBePinned":$canBePinned,"tag":"$it","pinned":null}""" }
    val dtos = values.joinToString { (id, _) ->
      """{"id":{"uid":$id},"name":null,"canBeModified":"modifiable",
        "canNavigateToSource":$source,"canNavigateToTypeSource":"typeSource",
        "pinToTopData":"pin","canMarkValue":"markable","valueMark":"mark","descriptor":"java"}"""
    }
    children
      .getValue(container)
      .trySend(
        message(
          """{"type":"$RPC.XValueComputeChildrenEvent.AddChildren","isLast":$last,
            "names":[${values.joinToString { "\"${it.second}\"" }}],"children":[$dtos],
            "topGroups":[],"bottomGroups":[],"topValues":[]}""",
          "modifiable" to flowOf(message("$modifiable")),
          "typeSource" to flowOf(message("$typeSource")),
          "java" to descriptors.asFlow(),
          "pin" to flowOf(message("$pin")),
          "markable" to flowOf(message("${mark != null}")),
          "mark" to (mark ?: flowOf(message("null"))),
        ),
      )
  }

  private fun present(
    container: Int,
    id: Int,
    part: String,
    hasChildren: Boolean = false,
    modified: Boolean = false,
    type: String? = null,
  ) {
    val shown =
      """{"icon":null,"inlayIcon":null,"hasChildren":$hasChildren,"separator":" = ",
        "isShownName":true,"presentationType":${type?.let { "\"$it\"" }},"isAsync":false,
        "isTemporary":false,"parts":[$part]}"""
    children
      .getValue(container)
      .trySend(
        message(
          """{"type":"$RPC.XValueComputeChildrenEvent.XValuePresentationEvent","xValueId":{"uid":$id},
            "presentation":{"type":"$RPC.XValueSerializedPresentation.ExtendedPresentation",
            "presentation":$shown,"isModified":$modified}}""",
        ),
      )
  }

  private fun part(type: String, text: String) =
    """{"type":"$RPC.XValueAdvancedPresentationPart.$type","text":"$text"}"""

  /** The variables' rows as text, a level deeper with two spaces. */
  private fun variables() =
    checkNotNull(pause().variables).asTree(null).visibleRows().map { (row, depth) ->
      "  ".repeat(depth - 1) + row.fragments.joinToString("") { it.text }
    }

  private fun row(name: String) = pause().variables!!.rows.values.single { it.name == name }

  private fun pause() = checkNotNull(tab().pause)

  private fun follow() = scope.launch { debug.follow() }

  private fun tab() = debug.state.value.tabs.single()

  private fun fullValueLink(container: Int, id: Int, evaluator: String?) =
    children
      .getValue(container)
      .trySend(
        message(
          """{"type":"$RPC.XValueComputeChildrenEvent.XValueFullValueEvaluatorEvent",
            "xValueId":{"uid":$id},"fullValueEvaluator":$evaluator}""",
        ),
      )

  private fun answerFullValue(type: String, key: String, text: String) =
    fullValues.trySend(
      Json.parseToJsonElement("""{"type":"$RPC.XFullValueEvaluatorResult.$type","$key":"$text"}"""),
    )

  /**
   * A variable's value couldn't be copied, and the "View" link of a long text was left out.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/532
   */
  @Test
  fun aValueIsCopiedWholeAndWithoutQuotes() = runBlocking {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    addValues(20, 31 to "short", 32 to "long")
    assertNull(
      debug.textToCopy(tab().id, listOf(row("short").id)),
      "copied before the value was there",
    )
    present(20, 31, part("StringValue", "a\\nb"))
    assertEquals("a\nb", debug.textToCopy(tab().id, listOf(row("short").id)))
    assertTrue(calls.none { "evaluateFullValue" in it }, "asked for a text that is all there")

    present(20, 32, part("StringValue", "start"))
    val evaluator = """{"id":{"uid":77},"linkText":"View","isEnabledFlow":"on","attributes":null"""
    fullValueLink(20, 32, """$evaluator,"isShowValuePopup":true}""")
    assertEquals("View", row("long").fullValue?.link)
    answerFullValue("Evaluated", "fullValue", "start and end")
    assertEquals("start and end", debug.textToCopy(tab().id, listOf(row("long").id)))
    assertEquals("""value.evaluateFullValue {"uid":77}""", calls.last())
    answerFullValue("EvaluationError", "errorMessage", "gone")
    assertEquals(FullText("gone", failed = true), debug.fullText(row("long").fullValue!!).first())
    // Without a popup the link only loads something: the row's own value is copied.
    fullValueLink(20, 32, """$evaluator,"isShowValuePopup":false}""")
    assertEquals("start", debug.textToCopy(tab().id, listOf(row("long").id)))
    fullValueLink(20, 32, null)
    assertNull(row("long").fullValue)
    assertTrue(log.none { "start" in it }, "a value is in the log: $log")
  }

  /**
   * The window had no Rerun and no Mute Breakpoints.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/524
   */
  @Test
  fun rerunAndMuteAskTheBackendAndShowItsAnswer() {
    follow()
    start(9)
    assertEquals("expui/run/restartDebug.svg", tab().rerunIconPath)
    debug.rerun(tab().id)
    assertTrue(restart.tryReceive().isSuccess)
    starting.trySend(message("true"))
    assertTrue(tab().starting)
    debug.muteBreakpoints(tab().id, true)
    assertEquals("session.muteBreakpoints true", calls.last())
    assertFalse(tab().muted, "muted before the backend said so")
    muted.trySend(message("true"))
    assertTrue(tab().muted)
    // An ended program can be run again too.
    event(9, "SessionStopped", state(stopped = true))
    assertFalse(debug.state.value.running)
    debug.rerun(tab().id)
    assertTrue(restart.tryReceive().isSuccess)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/747 (`runToPosition`) */
  @Test
  fun runToCursorTellsThePlaceAndWhetherBreakpointsCount() {
    follow()
    start(9)
    val place = DebugPosition(JsonPrimitive("file"), 4, 78)
    debug.runToPosition(tab().id, place, ignoreBreakpoints = true)
    assertEquals("session.runToPosition true", calls.last())
    assertEquals(sourcePositionJson(place), ranTo)
  }

  /**
   * With the offset -1 the program ran to its end instead of to the line.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/756
   */
  @Test
  fun theButtonAtALineTellsTheLinesStart() {
    val file = JsonPrimitive("file")
    assertEquals(DebugPosition(file, 1, 4), DebugPosition.ofLine(file, "one\n  two\n", 1))
    assertNull(DebugPosition.ofLine(file, "one", 1))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/678 (`stepOver(ignoreBreakpoints)`) */
  @Test
  fun forceStepOverPassesOverBreakpoints() {
    follow()
    start(9)
    debug.stepOver(tab().id)
    assertEquals("session.stepOver false", calls.last())
    debug.stepOver(tab().id, ignoreBreakpoints = true)
    assertEquals("session.stepOver true", calls.last())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1103
   *
   * A debugger without an answer: Smart Step Into is Step Into.
   */
  @Test
  fun smartStepIntoWithoutAnAnswerIsStepInto() {
    smartStepAsked()
    smartTargets.complete(null)
    assertEquals("""session.stepInto {"uid":9}""", calls.last())
    assertNull(pause().smartStep)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1103
   *
   * With another file in front there is nothing to choose in: Step Into, and nothing is asked.
   */
  @Test
  fun smartStepIntoNeedsTheLinesFileInFront() {
    follow()
    start(9)
    pauseAt(9, context = 18)
    debug.smartStepInto(tab().id) { false }
    assertEquals("""session.stepInto {"uid":9}""", calls.last())
    assertFalse(calls.any { "computeSmartStepTargets" in it })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1103
   *
   * One call is stepped into at once; for a line without any the backend decides.
   */
  @Test
  fun smartStepIntoTakesTheOnlyCall() {
    smartStepAsked()
    answerTargets(target(5, 10, 14))
    assertEquals("""session.smartStepInto {"uid":5}""", calls.last())
    assertNull(pause().smartStep)
    smartTargets = CompletableDeferred()
    answerTargets()
    debug.smartStepInto(tab().id) { true }
    assertEquals("""session.smartStepIntoEmpty {"uid":9}""", calls.last())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1103
   *
   * Several calls: in the order of the text, the backend's first one chosen; the action again takes
   * the chosen one.
   */
  @Test
  fun smartStepIntoAgainTakesTheChosenCall() {
    smartStepAsked()
    answerTargets(target(5, 20, 24), target(6, 10, 30), target(7, 10, 14))
    val step = checkNotNull(pause().smartStep)
    assertEquals(listOf("call7()", "call6()", "call5()"), step.targets.map { it.text })
    assertEquals(2, step.chosen)
    debug.chooseSmartStep(tab().id) { it.next(forward = true) }
    debug.smartStepInto(tab().id) { true }
    assertEquals("""session.smartStepInto {"uid":7}""", calls.last())
    assertNull(pause().smartStep)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1103
   *
   * Escape closes the choice, and so does a new pause; nothing is stepped into.
   */
  @Test
  fun aNewPauseClosesTheSmartStepChoice() {
    smartStepAsked()
    answerTargets(target(5, 10, 14), target(6, 20, 24))
    debug.chooseSmartStep(tab().id) { null }
    assertNull(pause().smartStep)
    debug.smartStepInto(tab().id) { true }
    assertEquals(2, pause().smartStep?.targets?.size)
    pauseAt(9, context = 19)
    assertNull(pause().smartStep)
    assertFalse(calls.any { "smartStepInto" in it })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1103
   *
   * The calls of a line that the program has left open no choice, and nothing is stepped into.
   */
  @Test
  fun aLateAnswerOfAnEarlierPauseIsDropped() {
    smartStepAsked()
    pauseAt(9, context = 19)
    answerTargets(target(5, 10, 14), target(6, 20, 24))
    assertNull(pause().smartStep)
    assertFalse(calls.any { "smartStepInto" in it || "stepInto" in it })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1100
   *
   * Force Step Into has a call of its own; the backend says whether the program allows it.
   */
  @Test
  fun forceStepIntoIsAskedOfTheBackend() {
    follow()
    start(9)
    debug.forceStepInto(tab().id)
    assertEquals("""session.forceStepInto {"uid":9}""", calls.last())
    assertTrue(tab().canForceStepInto)
    event(9, "SessionPaused", state(paused = true, forceStepInto = false))
    assertFalse(tab().canForceStepInto)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1099
   *
   * Show Execution Point goes back to the top frame after a look at a caller, and shows its line
   * again when it is the current one already.
   */
  @Test
  fun showExecutionPointSelectsTheTopFrame() {
    follow()
    start(9)
    pauseAt(9, 18)
    val before = pause().chosen
    debug.showExecutionPoint(tab().id)
    assertEquals(before + 1, pause().chosen, "without frames")
    debug.watch(true)
    newFrames(true, frame(20, "top", 4), frame(21, "caller", 7))
    debug.selectFrame(tab().id, pause().frames[1].id)
    debug.showExecutionPoint(tab().id)
    assertEquals(4, pause().position?.line)
    assertTrue(pause().isTopFrame)
    assertEquals("session.setCurrentStackFrame true", calls.last())
    val chosen = pause().chosen
    debug.showExecutionPoint(tab().id)
    assertEquals(chosen + 1, pause().chosen)
  }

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
    val grey =
      Base64.getEncoder()
        .encodeToString(byteArrayOf(120, 0, 0, 0, 120, 0, 0, 0, 120, 0, 0, 0, -1, 0, 0, 0))
    frames.trySend(
      message(
        """{"type":"$RPC.XStackFramesEvent.NewPresentation","stackFrameId":{"uid":20},
          "presentation":${presentation("main:5, Main", """{"serializedValue":"$grey"}""")}}""",
      ),
    )
    assertEquals(
      listOf("main:5, Main", "caller"),
      pause().frames.map { frame -> frame.text.joinToString("") { it.text } },
    )
    assertEquals(ColorRef(null, 0xFF787878), pause().frames.first().text.single().themed)
    event(9, "SessionResumed", state())
    assertNull(tab().pause)
  }

  /**
   * A paused program's variables didn't show.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun aPausesVariablesShowAndOpen() {
    follow()
    start(9)
    pauseAt(9, 18)
    assertTrue(children.isEmpty(), "variables asked for with the view hidden")
    debug.watch(true)
    // Without the type the backend can't read the id.
    assertTrue("""value.computeChildren {"type":"$RPC.XStackFrameId","uid":20}""" in calls)
    assertEquals(listOf("Collecting data…"), variables())
    addValues(20, 31 to "args", 32 to "text")
    assertEquals(listOf("args = Collecting data…", "text = Collecting data…"), variables())
    present(20, 31, part("Value", "[]"), hasChildren = true, type = "String[1]@937")
    present(20, 32, part("StringValue", "a\\nb"))
    assertEquals(listOf("args = {String[1]@937} []", "text = \"a\\nb\""), variables())
    debug.toggleValue(tab().id, row("args").id)
    addValues(31, 40 to "0")
    present(31, 40, part("StringValue", "x"))
    assertEquals("  0 = \"x\"", variables()[1])
    debug.toggleValue(tab().id, row("args").id)
    assertEquals(2, variables().size)
  }

  /**
   * At the next pause in the same method the opened rows are open again, and a changed value's name
   * is marked.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun theNextPauseOpensTheSameRows() {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    addValues(20, 31 to "args", 32 to "total")
    present(20, 31, part("Value", "[]"), hasChildren = true)
    present(20, 32, part("NumericValue", "0"))
    debug.toggleValue(tab().id, row("args").id)
    debug.selectValue(tab().id, row("total").id)
    event(9, "SessionResumed", state())
    children.clear()
    pauseAt(9, 19)
    addValues(20, 51 to "args", 52 to "total")
    present(20, 51, part("Value", "[]"), hasChildren = true)
    present(20, 52, part("NumericValue", "1"), modified = true)
    assertTrue(51 in children, "the opened row's children weren't asked for")
    assertEquals(row("total").id, pause().variables!!.selected)
    assertEquals(ValueStyle.CHANGED_NAME, row("total").text.first().style)
    assertEquals(ValueStyle.NAME, row("args").text.first().style)
  }

  /**
   * An array's first 100 items end with a row that brings the next ones.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun moreItemsComeWhenAskedFor() {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    addValues(20, 31 to "0", last = false)
    present(20, 31, part("NumericValue", "7"))
    val next = Channel<Unit>(1)
    children
      .getValue(20)
      .trySend(
        JsonWithFlows(
          Json.parseToJsonElement(
            """{"type":"$RPC.XValueComputeChildrenEvent.TooManyChildren","remaining":1,"addNextChildren":"more"}""",
          ),
          emptyMap(),
          mapOf("more" to next),
        ),
      )
    assertEquals(listOf("0 = 7", "... (1 more item. Double-click to see)"), variables())
    debug.moreValues(tab().id, pause().variables!!.rows.values.single { it.more != null }.id)
    assertTrue(next.tryReceive().isSuccess)
    assertEquals(listOf("0 = 7", "Collecting data…"), variables())
    addValues(20, 32 to "1")
    present(20, 32, part("NumericValue", "8"))
    assertEquals(listOf("0 = 7", "1 = 8"), variables())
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
      DebugTab(
        """{"uid":9}""",
        "Main",
        smartStepTitle = "Step Into",
        rerunIconPath = "expui/run/restartDebug.svg",
        libraryFilter = true,
        consoleId = 9,
        configurationName = "Application",
      ),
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

  private fun uids() = debug.state.value.tabs.map { it.id.filter(Char::isDigit).toInt() }

  private fun end(id: Int) = event(id, "SessionStopped", state(stopped = true))

  /**
   * A pinned tab stays when the next run starts, also with the same name.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/817
   */
  @Test
  fun aPinnedTabStaysBesideTheNextRun() {
    follow()
    start(9)
    end(9)
    debug.pin("""{"uid":9}""", true)
    start(10)
    assertEquals(listOf(9, 10), uids())
    assertFalse(calls.any { "sessionTabClosed" in it })
    end(10)
    start(11)
    assertEquals(listOf(9, 11), uids())
    end(11)
    debug.pin("""{"uid":9}""", false)
    debug.select("""{"uid":9}""")
    start(12)
    assertEquals(listOf(12, 11), uids())
  }

  /**
   * Every run of another program left one more ended tab. IntelliJ takes the ended tab with the
   * same name, else any ended one; of several, the selected one.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/817
   */
  @Test
  fun aNewRunTakesTheEndedTabOfAnotherProgram() {
    follow()
    start(9, "First")
    end(9)
    start(10, "Second")
    assertEquals(listOf(10), uids())
    start(11, "Third")
    start(12, "Fourth")
    end(10)
    end(11)
    debug.select("""{"uid":11}""")
    start(13, "Second")
    assertEquals(listOf(13, 11, 12), uids(), "the same name goes before the selected tab")
    end(13)
    debug.select("""{"uid":11}""")
    start(14, "Fifth")
    assertEquals(listOf(13, 14, 12), uids())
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

  /**
   * The frame list had no Reset Frame arrow: the backend is asked once about a frame it was unsure
   * of, and only a frame it allows is dropped.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/524
   */
  @Test
  fun aFrameIsResetOnlyWhenTheBackendAllowsIt() {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    newFrames(true, frame(20, "top", 4, canDrop = "UNSURE"), frame(21, "caller", 7))
    val (top, caller) = pause().frames
    debug.dropFrame(tab().id, top.id)
    debug.dropFrame(tab().id, caller.id)
    debug.askCanDrop(tab().id, caller.id)
    assertFalse(calls.any { "canDrop" in it || "dropFrame" in it }, "$calls")
    debug.askCanDrop(tab().id, top.id)
    debug.askCanDrop(tab().id, top.id)
    assertEquals(1, calls.count { it.startsWith("stack.canDrop") })
    assertEquals(listOf<Boolean?>(true, false), pause().frames.map { it.canDrop })
    debug.dropFrame(tab().id, top.id)
    assertEquals("""stack.dropFrame {"uid":20}""", calls.last())
  }

  /**
   * The thread box had no filter for the libraries' frames. Its choice loads the frames again; they
   * have new ids then, and the current one stays selected.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/524
   */
  @Test
  fun theFilterLoadsTheFramesAgain() {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    assertTrue(tab().libraryFilter)
    assertEquals("""stack.computeStackFrames {"includeLibraryFrames":false}""", calls.framesCall())
    newFrames(true, frame(20, "main:5", 4))
    debug.showLibraryFrames(true)
    assertEquals("""stack.computeStackFrames {"includeLibraryFrames":true}""", calls.framesCall())
    newFrames(true, frame(30, "main:5", 4))
    assertEquals(pause().frames.single().id, pause().frame)
  }

  private val presentations = Channel<JsonWithFlows>(Channel.UNLIMITED)

  /** An `XEvaluationResult.Evaluated` with the value [id]. */
  private fun evaluated(id: Int, presentations: Channel<JsonWithFlows> = this.presentations) =
    message(
      """{"type":"$RPC.XEvaluationResult.Evaluated","xValue":{"value":{"id":{"uid":$id},"name":"total"},
        "presentationData":{"presentation":"shown","fullValueEvaluator":"full","additionalLink":"link"}}}""",
      "shown" to presentations.receiveAsFlow(),
      "full" to flowOf(message("null")),
    )

  private fun presentResult(part: String, hasChildren: Boolean = false) =
    presentations.trySend(
      message(
        """{"type":"$RPC.XValueSerializedPresentation.ExtendedPresentation","isModified":false,
          "presentation":{"icon":null,"hasChildren":$hasChildren,"separator":" = ","isShownName":true,
          "presentationType":null,"parts":[$part]}}""",
      ),
    )

  /** Paused, with the variable `total` on the screen. */
  private fun pausedWithTotal() {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    addValues(20, 31 to "total")
    present(20, 31, part("NumericValue", "3"))
  }

  /**
   * The Debug window had no field to evaluate an expression in. Its result is the first row; the
   * variables are asked for again, as the expression may have changed them, and the result stays.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun anExpressionsResultIsTheFirstRow() {
    pausedWithTotal()
    debug.evaluate(tab().id, expressionJson("secret = total"))
    assertEquals(listOf("result = Collecting data…", "total = 3"), variables())
    assertEquals(row("result").id, pause().variables?.selected)
    assertEquals(
      """evaluator.evaluateXExpression {"uid":20} ${expressionJson("secret = total")} """ +
        """${Json.parseToJsonElement(position(4))} "INLINE"""",
      calls.last(),
    )
    answers.single().complete(evaluated(41))
    presentResult(part("NumericValue", "3"), hasChildren = true)
    assertEquals(
      2,
      calls.count {
        it ==
          """value.computeChildren ${containerId("XStackFrameId", Json.parseToJsonElement("{\"uid\":20}"))}"""
      },
    )
    addValues(20, 51 to "total")
    present(20, 51, part("NumericValue", "3"))
    assertEquals(listOf("result = 3", "total = 3"), variables())
    assertEquals(row("result").id, pause().variables?.selected)
    // Its children are asked for as any value's.
    debug.toggleValue(tab().id, row("result").id)
    addValues(41, 42 to "field")
    present(41, 42, part("NumericValue", "1"))
    assertEquals(listOf("result = 3", "  field = 1", "total = 3"), variables())
    assertTrue(log.none { "secret" in it }, "an expression is in the log: $log")
  }

  private fun placeAt(vararg lines: Int, file: String = FILE) =
    message(
      """{"canCompute":"YES","sourcePositionsFlow":"places"}""",
      "places" to lines.map { message(position(it).replace(FILE, file)) }.asFlow(),
    )

  private fun inline() =
    pause().variables!!.inlineValues().mapValues { (_, values) ->
      values.map { value ->
        value.name +
          ": " +
          value.pieces.joinToString("") { if (it.changed) "<${it.text}>" else it.text }
      }
    }

  /**
   * The values showed only in the Debug window. They show in the editor too, at the lines of the
   * frame's file the backend names, also while the window is hidden; a changed one stays marked.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/534
   */
  @Test
  fun valuesAreShownAtTheirLines() {
    follow()
    start(9)
    places[31] = placeAt(2, 4)
    places[32] = placeAt(2)
    places[33] = placeAt(7, file = "Other.java")
    pauseAt(9, 18)
    assertNull(pause().variables, "asked for the values while nothing shows them")
    debug.showInline(true)
    addValues(20, 31 to "total", 32 to "numbers", 33 to "elsewhere")
    assertEquals(emptyMap(), inline(), "shown before there was a value")
    present(20, 31, part("NumericValue", "3"))
    present(20, 32, part("Value", "[1, 2]"))
    present(20, 33, part("Value", "x"))
    assertEquals(
      mapOf(2 to listOf("total: 3", "numbers: [1, 2]"), 4 to listOf("total: 3")),
      inline(),
    )
    assertEquals(listOf(31, 32, 33), placesAsked)

    pauseAt(9, 19)
    addValues(20, 31 to "total", 32 to "numbers")
    present(20, 31, part("NumericValue", "4"))
    present(20, 32, part("Value", "[1, 5]"))
    assertEquals(
      mapOf(2 to listOf("total: <4>", "numbers: [1, <5>]"), 4 to listOf("total: <4>")),
      inline(),
    )
    pauseAt(9, 20)
    addValues(20, 31 to "total")
    present(20, 31, part("NumericValue", "4"))
    assertEquals(listOf("total: <4>"), inline()[4], "forgot that it had changed")
    assertTrue(log.isEmpty(), "$log")
  }

  /**
   * A result takes the older one's place, an error is told in its row, and all of it goes when the
   * program goes on.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun aResultIsReplacedAndGoesWithThePause() {
    pausedWithTotal()
    debug.evaluate(tab().id, expressionJson("first"))
    debug.evaluate(tab().id, expressionJson("second"))
    answers[1].complete(
      message(
        """{"type":"$RPC.XEvaluationResult.InvalidExpression","error":"Unknown: second"}""",
      ),
    )
    assertEquals(listOf("result = Unknown: second", "total = 3"), variables())
    assertEquals(ValueStyle.ERROR, row("result").text.last().style)
    debug.evaluate(tab().id, expressionJson("third"))
    answers[2].completeExceptionally(IllegalStateException("third"))
    assertEquals("result = The expression could not be evaluated", variables().first())
    pauseAt(9, 19)
    addValues(20, 31 to "total")
    present(20, 31, part("NumericValue", "3"))
    assertEquals(listOf("total = 3"), variables())
    assertTrue(log.none { "third" in it || "second" in it }, "an expression is in the log: $log")
  }

  private fun ValueTree.rows() =
    variables.value.rows.values.map { row -> row.text.joinToString("") { it.text } }

  /**
   * The Evaluate dialog has a result of its own, evaluated once. It stays when the program goes on,
   * and the variables are asked for again.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/755
   */
  @Test
  fun theDialogsResultStaysWhenTheProgramGoesOn() {
    pausedWithTotal()
    fun asked() = calls.count { it.startsWith("value.computeChildren") && "XStackFrameId" in it }
    val before = asked()
    val tree = debug.evaluateInDialog(tab().id, expressionJson("secret()"))
    val loading = scope.launch { tree.load() }
    assertEquals(listOf("Evaluating…"), tree.rows())
    assertEquals(
      """evaluator.evaluateXExpression {"uid":20} ${expressionJson("secret()")} """ +
        """${Json.parseToJsonElement(position(4))} "DIALOG"""",
      calls.last(),
    )
    answers.single().complete(evaluated(41))
    presentResult(part("NumericValue", "3"), hasChildren = true)
    addValues(41, 42 to "field")
    present(41, 42, part("NumericValue", "1"))
    assertEquals(listOf("result = 3", "field = 1"), tree.rows())
    assertEquals(before + 1, asked())

    event(9, "SessionResumed", state())
    assertEquals(listOf("result = 3", "field = 1"), tree.rows())
    pauseAt(9, 19)
    assertEquals(listOf("result = 3", "field = 1"), tree.rows())
    assertEquals(1, answers.size, "evaluated a second time")
    assertTrue(log.none { "secret" in it }, "an expression is in the log: $log")
    loading.cancel()
  }

  /**
   * Set Value, Copy Value and the other actions work on the values of the dialog's result too. When
   * a value was set anywhere, what is in the result is asked for again; the expression isn't
   * evaluated again, and what was open or selected is so afterwards.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/755
   */
  @Test
  fun aValueInTheDialogsResultCanBeSet() {
    pausedWithTotal()
    val id = tab().id
    fun asked() = calls.count { it.startsWith("value.computeChildren") && "\"uid\":41" in it }
    fun success(call: Int) =
      valueAnswers[call].complete(
        Json.parseToJsonElement("""{"type":"$RPC.SetValueResult.Success"}"""),
      )
    val tree = debug.evaluateInDialog(id, expressionJson("order()"))
    val loading = scope.launch { tree.load() }
    answers.single().complete(evaluated(41))
    presentResult(part("NumericValue", "3"), hasChildren = true)
    addValues(41, 42 to "field", modifiable = true, source = true)
    present(41, 42, part("NumericValue", "1"))
    assertEquals(1, asked(), "asked again after its own evaluation")
    fun field() = tree.variables.value.rows.values.single { it.name == "field" }
    tree.select(field().id)
    assertEquals("1", runBlocking { debug.textToCopy(id, listOf(field().id), tree) })
    debug.jumpToSource(id, field().id, type = false, tree)
    assertContains(calls.last(), "navigateToXValue")
    assertContains(calls.last(), "\"uid\":42")

    debug.editValue(id, field().id, tree)
    debug.finishValue(id, field().id, expressionJson("8"), tree)
    assertEquals("""modifier.setValue {"uid":42} ${expressionJson("8")}""", calls.last())
    success(0)
    assertEquals(2, asked())
    addValues(41, 43 to "field", modifiable = true)
    present(41, 43, part("NumericValue", "8"))
    assertEquals(listOf("result = 3", "field = 8"), tree.rows())
    assertEquals(field().id, tree.variables.value.selected)
    assertEquals(1, answers.size, "evaluated a second time")

    // The backend sends no new text for the same value.
    val root = tree.variables.value.rows.getValue(DebugVariables.ROOT)
    tree.change { it.with(root.copy(canBeModified = true)) }
    debug.editValue(id, root.id, tree)
    debug.finishValue(id, root.id, expressionJson("3"), tree)
    assertEquals("result = Modifying value…", tree.rows().first())
    success(1)
    assertEquals("result = 3", tree.rows().first())
    loading.cancel()
  }

  /**
   * An answer to an expression that another one took the place of shows nowhere, but its changes to
   * the variables do. An error is a row of its own, also when the program goes on meanwhile or runs
   * already.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/755
   */
  @Test
  fun aLateAnswerDoesNotShowInTheDialog() {
    pausedWithTotal()
    fun asked() = calls.count { it.startsWith("value.computeChildren") && "XStackFrameId" in it }
    fun fail(call: Int, error: String) =
      answers[call].complete(
        message(
          """{"type":"$RPC.XEvaluationResult.EvaluationError","errorMessage":"$error"}""",
        ),
      )
    val slow = debug.evaluateInDialog(tab().id, expressionJson("slow()"))
    val next = debug.evaluateInDialog(tab().id, expressionJson("missing"))
    fail(1, "Cannot find local variable 'missing'")
    assertEquals(listOf("Cannot find local variable 'missing'"), next.rows())
    val before = asked()
    answers[0].complete(evaluated(41))
    presentResult(part("NumericValue", "3"))
    assertEquals(listOf("Evaluating…"), slow.rows())
    assertEquals(listOf("Cannot find local variable 'missing'"), next.rows())
    assertEquals(before + 1, asked())

    val cut = debug.evaluateInDialog(tab().id, expressionJson("slow()"))
    event(9, "SessionResumed", state())
    fail(2, "Resumed")
    assertEquals(listOf("Resumed"), cut.rows())

    val running = debug.evaluateInDialog(tab().id, expressionJson("total"))
    assertEquals(
      listOf("Cannot evaluate, current stack frame doesn't support evaluation"),
      running.rows(),
    )
    assertEquals(3, answers.size)
  }

  /**
   * Nothing is evaluated while the view is hidden. A result stays for when it shows again, unless
   * its value had not come.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun aResultOutlivesTheViewOnlyWithItsValue() {
    pausedWithTotal()
    debug.evaluate(tab().id, expressionJson("total"))
    answers.single().complete(evaluated(41))
    presentResult(part("NumericValue", "3"))
    debug.watch(false)
    debug.evaluate(tab().id, expressionJson("hidden"))
    assertEquals(1, answers.size)
    debug.watch(true)
    assertEquals("result = 3", variables().first())
    debug.evaluate(tab().id, expressionJson("slow"))
    debug.watch(false)
    debug.watch(true)
    assertEquals(listOf("Collecting data…"), variables())
  }

  /**
   * The Evaluate field had no document for the names to complete in.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun theFieldsDocumentIsMadeAtTheFramesLine() {
    pausedWithTotal()
    var replies = 0
    debug.createDocument(tab().id, "front", expressionJson("to"), pause().position!!) { replies++ }
    assertEquals("session.createDocument \"EXPRESSION\"", calls.last())
    val mode = EvaluationMode.CODE_FRAGMENT
    debug.createDocument(tab().id, "front", expressionJson("to"), null, mode) { replies++ }
    assertEquals("session.createDocument \"CODE_FRAGMENT\"", calls.last())
    debug.createDocument("gone", "front", expressionJson("to"), pause().position!!) {
      assertNull(it)
      replies++
    }
    assertEquals(3, replies)
  }

  private fun watch(text: String) = debug.addWatch(tab().id, RecentExpression(text, "JAVA"))

  /**
   * The Debug window had no watches. They are between the result and the variables, a new one is
   * selected, and each pause evaluates them again.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun watchesAreEvaluatedAtEachPause() {
    pausedWithTotal()
    watch("secret * 2")
    assertEquals(listOf("secret * 2 = Collecting data…", "total = 3"), variables())
    assertEquals(row("secret * 2").id, pause().variables?.selected)
    val expression =
      """{"expression":"secret * 2","language":{"id":"JAVA"},"customInfo":null,"mode":"EXPRESSION"}"""
    assertEquals(
      """evaluator.evaluateXExpression {"uid":20} $expression """ +
        """${Json.parseToJsonElement(position(4))} "WATCH"""",
      calls.last(),
    )
    answers.single().complete(evaluated(41))
    presentResult(part("NumericValue", "6"))
    assertEquals("expui/debugger/watch.svg", row("secret * 2").iconPath)
    watch("total")
    assertEquals(2, answers.size, "the older watch was evaluated again")
    answers[1].complete(
      message("""{"type":"$RPC.XEvaluationResult.EvaluationError","errorMessage":"gone"}"""),
    )
    assertEquals(listOf("secret * 2 = 6", "total = gone", "total = 3"), variables())
    debug.evaluate(tab().id, expressionJson("1"))
    assertEquals("result = Collecting data…", variables().first())
    assertEquals("Application" to listOf("secret * 2", "total"), saved.last())

    pauseAt(9, 19)
    assertEquals(5, answers.size)
    assertEquals(
      listOf("secret * 2 = Collecting data…", "total = Collecting data…", "Collecting data…"),
      variables(),
    )
    // What can't be evaluated here is grey, the name too.
    answers[3].complete(
      message("""{"type":"$RPC.XEvaluationResult.InvalidExpression","error":"Unknown"}"""),
    )
    assertEquals(setOf(ValueStyle.COMMENT), row("secret * 2").text.map { it.style }.toSet())
    assertTrue(log.none { "secret" in it }, "an expression is in the log: $log")
  }

  /**
   * Remove Watch selects the watch that takes its place, else the last one. Two watches of the same
   * expression are two watches, and no watch is evaluated while the view is hidden.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun aRemovedWatchGoesAloneAndIsNotEvaluatedAgain() {
    pausedWithTotal()
    listOf("a", "a", "b").forEach(::watch)
    val rows = pause().variables!!.rows.values.filter { it.watch != null }.map { it.id }
    debug.removeWatches(tab().id, listOf(rows[0]))
    assertEquals(rows[1], pause().variables?.selected)
    assertEquals("Application" to listOf("a", "b"), saved.last())
    debug.removeWatches(tab().id, listOf(rows[2]))
    assertEquals(rows[1], pause().variables?.selected)
    assertEquals(listOf("a = Collecting data…", "total = 3"), variables())
    assertEquals(3, answers.size)
    debug.watch(false)
    watch("hidden")
    assertEquals(3, answers.size)
    debug.watch(true)
    assertEquals(5, answers.size)
    debug.removeAllWatches(tab().id)
    assertEquals("Application" to emptyList(), saved.last())
    assertEquals(listOf("Collecting data…"), variables())
  }

  private fun inlineWatch(text: String, line: Int, path: String = "/Main.java") =
    debug.addInlineWatch(tab().id, RecentExpression(text, "JAVA"), WatchPlace(path, line))

  /**
   * There were no watches at a line of the editor. They are in "Inline Watches", the first row
   * while there are any, and their values show behind their lines as the leftmost ones.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/582
   */
  @Test
  fun inlineWatchesShowInTheirGroupAndBehindTheirLines() {
    places[31] = placeAt(2)
    pausedWithTotal()
    debug.showInline(true)
    watch("ordinary")
    inlineWatch("total * 2", 2)
    assertEquals(
      listOf(
        "Inline Watches",
        "  total * 2 = Collecting data…",
        "ordinary = Collecting data…",
        "total = 3",
      ),
      variables(),
    )
    assertEquals(row("total * 2").id, pause().variables?.selected)
    assertEquals(listOf("total: 3"), inline()[2], "shown before there was a value")
    assertTrue("INLINE_WATCH" in calls.last { it.startsWith("evaluator.") }, "$calls")
    answers[1].complete(evaluated(41))
    presentResult(part("NumericValue", "6"))
    assertEquals(listOf("total * 2: 6", "total: 3"), inline()[2])
    assertEquals(listOf(true, false), pause().variables!!.inlineValues()[2]?.map { it.isWatch })
    assertEquals(listOf("total * 2" to WatchPlace("/Main.java", 2)), savedInline)
    assertEquals(listOf("ordinary"), saved.last().second)

    debug.moveWatch(tab().id, row("total * 2").id, 1)
    assertEquals("  total * 2 = 6", variables()[1])
    debug.duplicateWatches(tab().id, listOf(row("total * 2").id))
    assertEquals(listOf("ordinary", "total * 2"), saved.last().second)
    assertEquals(1, savedInline.size)

    debug.removeAllWatches(tab().id)
    assertEquals(listOf("total = 3"), variables())
    assertEquals(listOf("total: 3"), inline()[2])
    assertEquals(emptyList(), savedInline)
    assertTrue(log.isEmpty(), "$log")
  }

  /**
   * An inline watch is evaluated only while the program stands in its file; elsewhere it is a name.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/582
   */
  @Test
  fun anInlineWatchIsForItsFile() {
    pausedWithTotal()
    debug.showInline(true)
    inlineWatch("a", 2, "/Other.java")
    assertEquals(listOf("Inline Watches", "  a", "total = 3"), variables())
    assertTrue(answers.isEmpty())
    assertEquals(emptyMap(), inline())
    stoppedIn = "/Other.java"
    pauseAt(9, 19)
    assertEquals(1, answers.size)
  }

  /**
   * An inline watch goes with the text of its file, and away with it.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/582
   */
  @Test
  fun anInlineWatchFollowsItsLine() {
    pausedWithTotal()
    debug.showInline(true)
    inlineWatch("a", 2)
    inlineWatch("b", 4)
    inlineWatch("c", 2, "/Other.java")
    answers[0].complete(evaluated(41))
    presentResult(part("NumericValue", "6"))
    debug.moveInlineWatches("/Main.java") { if (it == 4) null else it + 3 }
    assertEquals(
      listOf("a" to WatchPlace("/Main.java", 5), "c" to WatchPlace("/Other.java", 2)),
      savedInline,
    )
    assertEquals(listOf("a: 6"), inline()[5])
    assertEquals(setOf(5), inline().keys)
    assertEquals(2, variables().count { it.startsWith("  ") })
  }

  /**
   * The values behind the lines go with the text, an inline watch's with its watch, and are gone
   * with their line. Seen when Enter above the paused line left them all one line too high.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/741
   */
  @Test
  fun theValuesFollowTheirLines() {
    places[31] = placeAt(2, 4)
    pausedWithTotal()
    debug.showInline(true)
    inlineWatch("a", 2)
    answers[0].complete(evaluated(41))
    presentResult(part("NumericValue", "6"))
    val before = inline()
    assertEquals(listOf("a: 6", "total: 3"), before[2])
    fun move(lineOf: (Int) -> Int?) {
      debug.moveInlineValues(lineOf)
      debug.moveInlineWatches("/Main.java", lineOf)
    }
    move { it + 1 }
    assertEquals(before.mapKeys { it.key + 1 }, inline())
    move { it - 1 }
    assertEquals(before, inline(), "after Undo")
    move { if (it == 2) null else it }
    assertEquals(before - 2, inline())
  }

  /**
   * Edit in an inline watch's row keeps its place; an empty field removes it.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/582
   */
  @Test
  fun anEditedInlineWatchKeepsItsPlace() {
    pausedWithTotal()
    watch("ordinary")
    inlineWatch("a", 2)
    inlineWatch("b", 2)
    fun edit(name: String, to: String?) {
      val row = row(name).id
      debug.editWatch(tab().id, row)
      debug.finishWatch(tab().id, row, to?.let { RecentExpression(it, "JAVA") })
    }
    edit("a", "c")
    assertEquals(listOf("c", "b"), savedInline.map { it.first })
    assertEquals(WatchPlace("/Main.java", 2), savedInline.first().second)
    edit("c", null)
    assertEquals(listOf("b"), savedInline.map { it.first })
    assertEquals(listOf("ordinary"), saved.last().second)
  }

  /**
   * The field in an inline watch's line changes it. Emptied, it removes the watch with Enter but
   * not when it is only left.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/582
   */
  @Test
  fun anInlineWatchIsEditedInItsLine() {
    pausedWithTotal()
    inlineWatch("a", 2)
    val place = WatchPlace("/Main.java", 2)
    fun finish(text: String, isLeft: Boolean) {
      val field = InlineWatchField(tab().id, place, replaced = row(savedInline[0].first).watch)
      debug.finishInlineWatch(field, RecentExpression(text), isLeft)
    }
    finish("b", isLeft = true)
    assertEquals(listOf("b" to place), savedInline)
    finish("c", isLeft = false)
    assertEquals(listOf("c" to place), savedInline)
    finish(" ", isLeft = true)
    assertEquals(listOf("c" to place), savedInline)
    finish(" ", isLeft = false)
    assertEquals(emptyList(), savedInline)
  }

  /**
   * The editor's menu could not add a watch. The backend says what is at the caret, by its text or
   * by where it is in the document.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/582
   */
  @Test
  fun theExpressionAtTheCaretIsFound() {
    pausedWithTotal()
    fun at(info: String?): String? {
      expressionInfo = info?.let(Json::parseToJsonElement)
      var found: String? = "no answer"
      debug.expressionAt(tab().id, JsonPrimitive("document"), "int total = 1;", 5) { found = it }
      return found
    }
    val range = """"textRange":{"first":4,"second":9}"""
    assertEquals("total", at("""{$range,"expressionText":null}"""))
    assertEquals("""evaluator.expressionInfoAtOffset {"uid":20} "document" 5 true""", calls.last())
    assertEquals("a.total", at("""{$range,"expressionText":"a.total"}"""))
    assertEquals(null, at(null))
    // The backend's text was longer than ours.
    assertEquals(null, at("""{"textRange":{"first":4,"second":90}}"""))
  }

  /**
   * The value of what is under the mouse or at the caret could not be asked for. Only a hover must
   * not run a method, and the value follows a change of a variable.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/743
   */
  @Test
  fun theValueOfAnExpressionInTheText() {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    addValues(20, 31 to "total", modifiable = true)
    present(20, 31, part("NumericValue", "3"))
    fun ask(info: String?, selection: IntRange? = null): QuickValue? {
      expressionInfo = info?.let(Json::parseToJsonElement)
      var found: QuickValue? = null
      debug.quickValue(
        tab().id,
        JsonPrimitive("document"),
        "int total = 1;",
        5,
        selection,
        sideEffects = selection != null,
        { DebugPosition(JsonPrimitive("file"), 0, it) },
      ) {
        found = it
      }
      return found
    }
    assertNull(ask(null))
    assertEquals("""evaluator.expressionInfoAtOffset {"uid":20} "document" 5 false""", calls.last())
    // The backend's text was longer than ours.
    assertNull(ask("""{"textRange":{"first":4,"second":90}}"""))
    assertEquals(4..12, ask(null, 4..12)?.range)

    val value = checkNotNull(ask("""{"textRange":{"first":4,"second":9}}"""))
    assertEquals(4..8, value.range)
    assertEquals(0, answers.size, "evaluated before it is shown")
    val shown = scope.launch { value.evaluate() }
    val call = calls.last()
    assertContains(call, "evaluateXExpression")
    assertContains(call, "\"total\"")
    assertContains(call, "\"EDITOR\"")
    answers.single().complete(evaluated(40))
    presentResult(part("NumericValue", "3"))
    fun text() = value.tree.variables.value.rows.getValue(DebugVariables.ROOT).text
    assertEquals("total = 3", text().joinToString("") { it.text })

    val total = row("total").id
    debug.editValue(tab().id, total)
    debug.finishValue(tab().id, total, expressionJson("7"))
    valueAnswers
      .single()
      .complete(Json.parseToJsonElement("""{"type":"$RPC.SetValueResult.Success"}"""))
    assertEquals("total = 3", text().joinToString("") { it.text }, "the old value went too early")
    answers.last().complete(evaluated(41))
    presentResult(part("NumericValue", "7"))
    assertEquals("total = 7", text().joinToString("") { it.text })
    shown.cancel()
  }

  /**
   * `TargetElementUtilBase.adjustOffset`: the caret right behind a name is at the name.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/743
   */
  @Test
  fun theCaretBehindANameIsAtTheName() {
    assertEquals(8, onIdentifier("int total = 1;", 9))
    assertEquals(4, onIdentifier("int total = 1;", 4))
    assertEquals(10, onIdentifier("int total = 1;", 10))
    assertEquals(4, onIdentifier("total", 5))
  }

  /**
   * A watch could not be paused. It keeps the value it has until the next pause of the program,
   * where a link evaluates it once; a resumed one is evaluated again.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/582
   */
  @Test
  fun aPausedWatchIsNotEvaluated() {
    fun watchIcon() = row("a").iconPath
    pausedWithTotal()
    watch("a")
    debug.pauseWatches(tab().id, listOf(row("a").id))
    assertEquals(false, row("a").watch?.paused, "paused while it was evaluated")
    answers.single().complete(evaluated(41))
    presentResult(part("NumericValue", "6"))
    debug.pauseWatches(tab().id, listOf(row("a").id))
    assertEquals(listOf("a = 6", "total = 3"), variables())
    assertEquals("expui/run/pause.svg", watchIcon())
    assertEquals(false, row("a").canEvaluateOnce)
    assertEquals(row("a").id, pause().variables?.selected)
    assertEquals(1, answers.size)

    pauseAt(9, 19)
    assertEquals("a The watch is paused", variables().first())
    assertEquals(1, answers.size, "a paused watch was evaluated")
    debug.evaluatePausedWatch(tab().id, row("a").id)
    assertEquals("a = Collecting data…", variables().first())
    answers[1].complete(evaluated(42))
    presentResult(part("NumericValue", "7"))
    assertEquals("a = 7", variables().first())
    debug.evaluatePausedWatch(tab().id, row("a").id)
    assertEquals(2, answers.size)

    debug.pauseWatches(tab().id, listOf(row("a").id))
    assertEquals("a = Collecting data…", variables().first())
    assertEquals(false, row("a").watch?.paused)
    assertEquals(row("a").id, pause().variables?.selected)
    assertEquals(3, answers.size)
  }

  /**
   * A watch stayed where it was added, and there was no way to copy one.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/582
   */
  @Test
  fun aWatchIsMovedAndCopied() {
    pausedWithTotal()
    listOf("a", "b", "c").forEach(::watch)
    val moved = row("c").id
    debug.moveWatch(tab().id, moved, -1)
    debug.moveWatch(tab().id, moved, -1)
    // It is the first one: nothing to swap it with.
    debug.moveWatch(tab().id, moved, -1)
    assertEquals("Application" to listOf("c", "a", "b"), saved.last())
    debug.moveWatch(tab().id, moved, 1)
    assertEquals("Application" to listOf("a", "c", "b"), saved.last())
    assertEquals(
      listOf("a", "c", "b", "total"),
      variables().map { it.substringBefore(" =") },
    )
    assertEquals(moved, pause().variables?.selected)
    assertEquals(3, answers.size, "a moved watch was evaluated again")

    debug.duplicateWatches(tab().id, listOf(moved))
    assertEquals("Application" to listOf("a", "c", "c", "b"), saved.last())
    // A value's expression, else its name.
    expressions[31] = expressionJson("this.total")
    debug.duplicateWatches(tab().id, listOf(row("total").id))
    assertEquals("this.total", saved.last().second.last())
    expressions.clear()
    debug.duplicateWatches(tab().id, listOf(row("total").id))
    assertEquals("total", saved.last().second.last())
  }

  private fun select(vararg names: String) {
    val rows = names.map { row(it).id }
    debug.selectValues(
      tab().id,
      ProjectTree(selected = rows.first(), alsoSelected = rows.drop(1).toSet()),
    )
  }

  private fun selected() =
    pause().variables!!.run {
      (setOfNotNull(selected) + alsoSelected).mapNotNull { rows[it]?.name }.sorted()
    }

  private fun idsOf(vararg names: String) = names.map { row(it).id }

  /**
   * Only one row of the variables could be selected. Several stay selected at the next pause, and
   * Remove Watch takes all the watches among them.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/952
   */
  @Test
  fun severalRowsAreSelected() {
    pausedWithTotal()
    listOf("a", "b", "c", "d").forEach(::watch)
    select("b", "c", "total")
    assertEquals(listOf("b", "c", "total"), selected())
    pauseAt(9, 19)
    addValues(20, 31 to "total")
    present(20, 31, part("NumericValue", "3"))
    // Both wait for a value before the first one comes: the test's channel is one for all.
    listOf(5, 6).forEach { answers[it].complete(evaluated(41 + it)) }
    repeat(2) { presentResult(part("NumericValue", "7")) }
    assertEquals(listOf("b", "c", "total"), selected())

    debug.removeWatches(tab().id, idsOf("b", "c", "total"))
    assertEquals(listOf("a", "d"), saved.last().second)
    assertEquals(listOf("d"), selected())
    debug.removeWatches(tab().id, idsOf("total"))
    assertEquals(listOf("d"), selected())
    debug.removeWatches(tab().id, idsOf("a", "d"))
    assertEquals(emptyList(), saved.last().second)
    assertEquals(emptyList(), selected())
  }

  /**
   * Pause Watches pauses those that aren't yet; when all are, they are resumed and stay selected.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/952
   */
  @Test
  fun severalWatchesArePausedAndResumed() {
    fun paused() = listOf("a", "b", "c").filter { row(it).watch?.paused == true }
    fun pauseAll() = debug.pauseWatches(tab().id, idsOf("a", "b", "c", "total"))
    pausedWithTotal()
    listOf("a", "b", "c").forEach(::watch)
    answers[0].complete(evaluated(41))
    presentResult(part("NumericValue", "6"))
    select("a", "b", "c", "total")
    // b and c are still being evaluated.
    pauseAll()
    assertEquals(listOf("a"), paused())
    // Both wait for a value before the first one comes: the test's channel is one for all.
    listOf(1, 2).forEach { answers[it].complete(evaluated(41 + it)) }
    repeat(2) { presentResult(part("NumericValue", "7")) }
    pauseAll()
    assertEquals(listOf("a", "b", "c"), paused())
    // At the next pause they are selected again, though no value comes for them.
    pauseAt(9, 19)
    addValues(20, 31 to "total")
    present(20, 31, part("NumericValue", "3"))
    assertEquals(listOf("a", "b", "c", "total"), selected())
    pauseAll()
    assertEquals(emptyList(), paused())
    assertEquals(listOf("a", "b", "c", "total"), selected())
  }

  /**
   * Copy Value of several rows has a line for each, as it shows, and Paste adds the watches among
   * them. The copies of Ctrl+D go where their watches were.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/952
   */
  @Test
  fun severalValuesAreCopied() {
    pausedWithTotal()
    listOf("a", "b").forEach(::watch)
    answers[0].complete(evaluated(41))
    presentResult(part("NumericValue", "6"))
    val rows = idsOf("a", "total")
    assertEquals("a = 6\ntotal = 3", runBlocking { debug.textToCopy(tab().id, rows) })
    debug.pasteWatch(tab().id, "a = 6\ntotal = 3")
    assertEquals(listOf("a", "b", "a"), saved.last().second)
    debug.removeAllWatches(tab().id)

    listOf("a", "b").forEach(::watch)
    fun watches() =
      pause().variables!!.rows.values.filter { it.watch != null }.sortedBy { it.order }
    val before = watches().map { it.watch }
    debug.duplicateWatches(tab().id, idsOf("a", "b"))
    assertEquals(listOf("a", "a", "b", "b"), saved.last().second)
    // The copy of b is above b: both places are counted before the first copy is there.
    assertEquals(listOf(true, false, false, true), watches().map { it.watch in before })
    assertEquals(listOf("b"), selected())
  }

  /**
   * A row that is closed is selected in place of the selected ones in it, and Copy Value indents
   * the rows that are inside another one.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/952
   */
  @Test
  fun rowsInsideAnotherAreSelected() {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    addValues(20, 32 to "list", 35 to "other")
    present(20, 32, part("Value", "size = 1"), hasChildren = true)
    present(20, 35, part("Value", "x"))
    debug.toggleValue(tab().id, row("list").id)
    addValues(32, 33 to "0")
    present(32, 33, part("Value", "one"))
    val rows = idsOf("list", "0")
    assertEquals("list = size = 1\n 0 = one", runBlocking { debug.textToCopy(tab().id, rows) })
    select("0", "other")
    debug.toggleValue(tab().id, row("list").id)
    assertEquals(listOf("list", "other"), selected())
  }

  /**
   * "View as" of several Java values has the renderers all of them can have, without Create
   * Renderer.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/952
   */
  @Test
  fun severalJavaValuesShareTheirRenderers() {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    addValues(20, 32 to "one", 33 to "two")
    present(20, 32, part("Value", "1"))
    present(20, 33, part("Value", "2"))
    fun renderer(id: Int, name: String) = JavaRenderer(JsonPrimitive(id), name)
    fun java(name: String, vararg renderers: JavaRenderer) =
      row(name).copy(kind = "JavaValue", renderers = renderers.toList())
    val both = renderer(1, "Both")
    val one = java("one", renderer(2, "Mine"), both).copy(renderer = both)
    val two = java("two", both, renderer(3, "Other"))
    val item = checkNotNull(menuOf(one, two)).entries.single() as MenuItem
    assertEquals("Both", item.label)
    assertEquals(false, item.checked)
    item.onClick()
    assertEquals(
      """java.setRenderer 1 [{"uid":32},{"uid":33}]""",
      calls.last { "setRenderer" in it },
    )
  }

  /**
   * A value can be dropped on the variables: a watch of its expression, last in the list.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/748
   */
  @Test
  fun aDroppedValueBecomesAWatch() {
    pausedWithTotal()
    listOf("a", "b").forEach(::watch)
    debug.watchValues(tab().id, listOf(row("a").id))
    assertEquals("Application" to listOf("a", "b", "a"), saved.last())
    val before = saved.size
    // Without an expression there is none.
    debug.watchValues(tab().id, listOf(row("total").id))
    assertEquals(before, saved.size)
    expressions[31] = expressionJson("this.total")
    debug.watchValues(tab().id, listOf(row("total").id))
    assertEquals("Application" to listOf("a", "b", "a", "this.total"), saved.last())
  }

  /**
   * Several values become watches in the order of their rows, also when the first one's expression
   * comes last.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/952
   */
  @Test
  fun severalValuesBecomeWatchesInOrder() {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    addValues(20, 31 to "alpha", 32 to "beta")
    present(20, 31, part("NumericValue", "1"))
    present(20, 32, part("NumericValue", "2"))
    expressions += mapOf(31 to expressionJson("alpha"), 32 to expressionJson("beta"))
    for (add in listOf(debug::duplicateWatches, { id, rows -> debug.watchValues(id, rows) })) {
      val slow = CompletableDeferred<Unit>().also { slowExpressions[31] = it }
      add(tab().id, idsOf("alpha", "beta"))
      slow.complete(Unit)
      assertEquals(listOf("alpha", "beta"), saved.last().second.takeLast(2))
      debug.removeAllWatches(tab().id)
    }
  }

  /**
   * Evaluate Expression… of a value gets the value's own expression, of a watch the watch's, and
   * none with nothing selected.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun aValueTellsItsExpression() {
    pausedWithTotal()
    watch("a")
    val told = mutableListOf<RecentExpression?>()
    fun ask(name: String) = debug.withExpression(tab().id, row(name).id, null) { told += it }
    ask("a")
    ask("total")
    expressions[31] = expressionJson("this.total")
    ask("total")
    debug.withExpression(tab().id, null, null) { told += it }
    assertEquals(listOf("a", null, "this.total", null), told.map { it?.text })
    assertTrue(log.none { "this.total" in it }, "an expression is in the log: $log")
  }

  /**
   * New Watch did nothing while the program ran, as no variables showed. The watches are there
   * without values, above what the program does.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/748
   */
  @Test
  fun aWatchIsWrittenWhileTheProgramRuns() {
    fun shown() =
      tab().variables!!.asTree(null).visibleRows().map { (row, _) ->
        row.fragments.joinToString("") { it.text }
      }
    pausedWithTotal()
    watch("a")
    val asked = answers.size
    event(9, "SessionResumed", state())
    debug.newWatch(tab().id)
    val row = checkNotNull(tab().variables?.editing)
    // The field finds its row, and its document is made without a position.
    checkNotNull(debug.variablesIn(tab().id, null)?.rows?.get(row))
    var document: JsonWithFlows? = null
    debug.createDocument(tab().id, "front", expressionJson(""), null) { document = it }
    checkNotNull(document)
    debug.finishWatch(tab().id, row, RecentExpression("b", "JAVA"))
    assertEquals("Application" to listOf("a", "b"), saved.last())
    assertEquals(listOf("a", "b"), shown())
    assertEquals(asked, answers.size, "a watch was evaluated without a frame")
    val added = tab().variables!!.rows.values.single { it.name == "b" }
    debug.removeWatches(tab().id, listOf(added.id))
    assertEquals("Application" to listOf("a"), saved.last())
    val running = "The application is running"
    val saying = tab().variables!!.saying("Connecting").saying(running)
    assertEquals(
      listOf("a", running),
      saying.asTree(null).visibleRows().map { (row, _) -> row.fragments.single().text },
    )
  }

  /**
   * Copy Value on a watch copied its value alone: now Paste adds the watch again.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/582
   */
  @Test
  fun aCopiedWatchIsPasted() {
    pausedWithTotal()
    listOf("a", "b").forEach(::watch)
    answers[0].complete(evaluated(41))
    presentResult(part("NumericValue", "6"))
    fun copy(name: String) = runBlocking { debug.textToCopy(tab().id, listOf(row(name).id)) }
    assertEquals("6", copy("a"))
    debug.pasteWatch(tab().id, "something else")
    assertEquals(listOf("a", "b"), saved.last().second)
    debug.pasteWatch(tab().id, "6")
    assertEquals(listOf("a", "b", "a"), saved.last().second)
    // A value that is no watch is a text only.
    assertEquals("3", copy("total"))
    debug.pasteWatch(tab().id, "3")
    debug.pasteWatch(tab().id, "6")
    assertEquals(listOf("a", "b", "a"), saved.last().second)
  }

  /**
   * New Watch and Edit had no place for the expression. A new watch goes below the selected one,
   * and an edited one keeps its place; a cancelled or empty one leaves the others alone.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun aWatchIsWrittenInItsRow() {
    fun editing() = pause().variables!!.editing
    fun watches() =
      pause()
        .variables!!
        .asTree(null)
        .visibleRows()
        .map { (row, _) -> row }
        .mapNotNull { row ->
          pause().variables!!.rows.getValue(row.id).watch?.expression?.text
        }
    fun finish(row: Int, text: String?) =
      debug.finishWatch(tab().id, row, text?.let { RecentExpression(it, "JAVA") })
    pausedWithTotal()
    listOf("a", "c").forEach(::watch)
    debug.selectValue(tab().id, row("a").id)
    debug.newWatch(tab().id)
    val row = checkNotNull(editing())
    assertEquals(
      listOf("a", "", "c"),
      pause().variables!!.asTree(null).visibleRows().take(3).map { (node, _) ->
        pause().variables!!.rows.getValue(node.id).name
      },
    )
    finish(row, "b")
    assertEquals("Application" to listOf("a", "b", "c"), saved.last())
    assertEquals(listOf("a", "b", "c"), watches())
    assertEquals(row("b").id, pause().variables?.selected)
    assertEquals(null, editing())

    debug.editWatch(tab().id, row("b").id)
    val edited = checkNotNull(editing())
    finish(edited, "b2")
    // A second end, e.g. of the focus that goes with the field, changes nothing.
    finish(edited, "b3")
    assertEquals("Application" to listOf("a", "b2", "c"), saved.last())
    assertEquals(listOf("a", "b2", "c"), watches())

    val before = saved.size
    debug.newWatch(tab().id)
    debug.cancelWatch(tab().id)
    debug.newWatch(tab().id)
    finish(checkNotNull(editing()), null)
    debug.editWatch(tab().id, row("total").id)
    assertEquals(null, editing())
    assertEquals(before, saved.size)
    assertEquals(listOf("a", "b2", "c"), watches())

    debug.editWatch(tab().id, row("a").id)
    val total = row("total").id
    debug.selectValue(tab().id, total)
    finish(row("a").id, null)
    assertEquals(total, pause().variables?.selected)
    assertEquals("Application" to listOf("b2", "c"), saved.last())
  }

  /**
   * A variable's value couldn't be changed. Only a value the program lets go gets the field; after
   * the answer all the variables are asked for again, and an error is shown and not logged.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/532
   */
  @Test
  fun aValueIsSet() {
    fun edit(name: String) = debug.editValue(tab().id, row(name).id)
    fun set(text: String) {
      edit("total")
      val editing = checkNotNull(pause().variables?.editing)
      debug.finishValue(tab().id, editing, expressionJson(text))
      // A second end, e.g. of the focus that goes with the field, changes nothing.
      debug.finishValue(tab().id, editing, expressionJson("again"))
    }
    fun answer(type: String, more: String = "") =
      valueAnswers
        .last()
        .complete(Json.parseToJsonElement("""{"type":"$RPC.SetValueResult.$type"$more}"""))
    fun load(value: String) {
      addValues(20, 31 to "args")
      addValues(20, 32 to "total", modifiable = true)
      present(20, 31, part("Value", "[]"))
      present(20, 32, part("NumericValue", value))
    }
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    load("7")
    edit("args")
    assertNull(pause().variables?.editing)
    assertTrue(calls.none { it.startsWith("modifier.") }, "asked for a value that can't be set")

    edit("total")
    assertEquals(row("total").id, pause().variables?.editing)
    assertEquals("7", pause().variables?.initialValue)
    debug.cancelWatch(tab().id)
    assertEquals(listOf("args = []", "total = 7"), variables())

    set("8")
    assertEquals("""modifier.setValue {"uid":32} ${expressionJson("8")}""", calls.last())
    assertEquals(listOf("args = []", "total = Modifying value…"), variables())
    children.clear()
    answer("Success")
    load("8")
    assertEquals(listOf("args = []", "total = 8"), variables())
    assertNull(debug.state.value.valueError)

    set("secret")
    children.clear()
    answer("ErrorOccurred", ""","message":"No secret"""")
    load("8")
    assertEquals(listOf("args = []", "total = 8"), variables())
    assertEquals("No secret", debug.state.value.valueError?.message)
    debug.closeValueError()
    assertNull(debug.state.value.valueError)
    assertEquals(2, valueAnswers.size)
    assertTrue(log.none { "secret" in it }, "a value is in the log: $log")
  }

  /**
   * The popup of a value in the editor had no Set Value. What is set there is asked for again in
   * the popup too, where what was open is opened again; a text is sent as a string literal.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/532
   */
  @Test
  fun aValueIsSetInItsPopup() {
    fun loadPoint(id: Int) {
      addValues(20, id to "point")
      present(20, id, part("Value", "Point"), hasChildren = true)
    }
    fun loadX(point: Int, id: Int, value: String) {
      addValues(point, id to "x", modifiable = true)
      present(point, id, part("NumericValue", value))
    }
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    loadPoint(32)
    val tree = checkNotNull(debug.valueTree(tab().id, row("point")))
    val loading = scope.launch { tree.load() }
    loadX(32, 33, "7")
    fun shown() =
      tree.variables.value.asTree(null).visibleRows().map { (row, _) ->
        row.fragments.joinToString("") { it.text }
      }
    fun x() = tree.variables.value.rows.values.single { it.name == "x" }.id
    debug.createRenderer(tab().id, x(), tree)
    assertEquals("""java.showCreateRendererDialog {"uid":33}""", calls.last())
    debug.editValue(tab().id, x(), tree)
    assertEquals(x(), tree.variables.value.editing)
    assertNull(pause().variables?.editing, "the Debug window has a field too")
    debug.finishValue(tab().id, x(), expressionJson("8"), tree)
    assertEquals("""modifier.setValue {"uid":33} ${expressionJson("8")}""", calls.last())
    assertEquals(listOf("point = Point", "x = Modifying value…"), shown())

    children.clear()
    val success = Json.parseToJsonElement("""{"type":"$RPC.SetValueResult.Success"}""")
    valueAnswers.last().complete(success)
    loadPoint(42)
    loadX(42, 43, "8")
    assertEquals(listOf("point = Point", "x = 8"), shown())
    loading.cancel()
  }

  /**
   * The Variables view had no Jump To Source and Jump To Type Source. The backend opens the place;
   * a value without one isn't asked about.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/532
   */
  @Test
  fun aValuesSourceOpens() {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    addValues(20, 32 to "total", source = true, last = false)
    addValues(20, 33 to "name", typeSource = true)
    fun asked() = calls.filter { it.startsWith("navigation.") }
    debug.jumpToSource(tab().id, row("total").id, type = true)
    debug.jumpToSource(tab().id, row("name").id, type = false)
    assertEquals(emptyList(), asked())
    debug.jumpToSource(tab().id, row("total").id, type = false)
    debug.jumpToSource(tab().id, row("name").id, type = true)
    assertEquals(
      listOf(
        """navigation.navigateToXValue {"uid":32}""",
        """navigation.navigateToXValueType {"uid":33}""",
      ),
      asked(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/532
   *
   * A text set in its popup has to reach the program as it is, and only Java's debugger takes one.
   */
  @Test
  fun aTextBecomesAStringLiteral() {
    assertEquals(
      """"the \\"world\\"\\n\\t\\\\ é \\u0007\\uD83D\\uDE00"""".replace("\\\\", "\\"),
      javaStringLiteral("the \"world\"\n\t\\ é \u0007😀"),
    )
    val value = DebugValue(0, null, DebugValue.Place.VALUE, "name", emptyList(), plainText = "a")
    assertNull(value.copy(canBeModified = true, kind = "PyValue").textExpression("b"))
    assertNull(value.copy(kind = "JavaValue").textExpression("b"))
    val java = value.copy(canBeModified = true, kind = "JavaValue")
    assertEquals("\"b\"", java.textExpression("b"))
    assertNull(java.copy(plainText = null).textExpression("b"))
  }

  /**
   * The Variables view's menu had no "Create Renderer", which only a value of Java's debugger has.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/742
   */
  @Test
  fun aJavaValueHasCreateRendererInItsMenu() {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    addValues(20, 32 to "point")
    present(20, 32, part("Value", "Point"))
    val value = row("point")
    val renderers = listOf(JavaRenderer(JsonNull, "Object"))
    assertNull(menuOf(value.copy(kind = "PyValue", renderers = renderers)))
    assertNull(menuOf())
    val menu = checkNotNull(menuOf(value.copy(kind = "JavaValue", renderers = renderers)))
    assertEquals("View as", menu.label)
    val item = menu.entries.first() as MenuItem
    assertEquals("Create Renderer", item.label)
    item.onClick()
    assertEquals("""java.showCreateRendererDialog {"uid":32}""", calls.last())
  }

  /**
   * A value's menu lacked four entries of Java's debugger, which the backend answers with dialogs
   * of its own. Which are there depends on what the backend says about the program and the value.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun aJavaValuesMenuHasTheActionsOfJavasDebugger() {
    val states = Channel<JsonWithFlows>(Channel.UNLIMITED)
    val mutes = Channel<JsonWithFlows>(Channel.UNLIMITED)
    process =
      message(
        """{"kind":"JavaSession","initialState":{"isAttached":true,"isEvaluationPossible":false},
          "stateFlow":"states","areRenderersMutedInitial":false,"areRenderersMutedFlow":"mutes"}""",
        "states" to states.receiveAsFlow(),
        "mutes" to mutes.receiveAsFlow(),
      )
    descriptors =
      listOf(
        message(
          """{"kind":"JavaValue","objectReferenceInfo":
            {"typeName":"java.util.ArrayList","canGetInstanceInfo":true}}""",
        ),
      )
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    addValues(20, 32 to "list")
    present(20, 32, part("Value", "size = 1"), hasChildren = true)
    fun added(row: DebugValue = row("list"), customize: Boolean = true, agent: Boolean = true) =
      ValueActions(
          java =
            tab().java?.let { java ->
              JavaActions(
                java.copy(memoryAgent = agent),
                { debug.showInstances(tab().id, it, tree = null) },
                { debug.calculateRetainedSize(tab().id, it, tree = null) },
                { debug.muteRenderers(tab().id, it) },
                if (customize) debug::customizeDataViews else null,
              )
            },
        )
        .entries(listOf(row))
        .filterIsInstance<MenuItem>()
        .filter { it.label in ADDED }
    fun choose(label: String) = added().single { it.label == label }.onClick()

    assertEquals(
      listOf("Show ArrayList Objects…", "Mute Renderers", "Customize Data Views…"),
      added().map { it.label },
    )
    states.trySend(message("""{"isAttached":true,"isEvaluationPossible":true}"""))
    assertEquals(ADDED - "Show Instances", added().map { it.label })
    assertTrue(added().all { it.enabled })
    assertEquals(3, added(customize = false).size)
    assertFalse(added(agent = false).any { it.label == "Calculate Retained Size…" })
    val number = added(row("list").copy(javaObject = null)).take(2)
    assertEquals(
      listOf("Show Instances" to false, "Calculate Retained Size…" to false),
      number.map { it.label to it.enabled },
    )

    calls.clear()
    choose("Show ArrayList Objects…")
    choose("Calculate Retained Size…")
    choose("Customize Data Views…")
    choose("Mute Renderers")
    assertEquals(
      listOf(
        """java.showInstancesDialog {"uid":32}""",
        """java.showCalculateRetainedSizeDialog {"uid":32} list""",
        "java.showCustomizeDataViewsDialog null",
        """java.muteRenderers {"uid":9} true""",
      ),
      calls,
    )
    fun muted() = added().single { it.label == "Mute Renderers" }.checked
    assertEquals(false, muted())
    mutes.trySend(message("true"))
    assertEquals(true, muted())
    calls.clear()
    choose("Mute Renderers")
    assertEquals(listOf("""java.muteRenderers {"uid":9} false"""), calls)
  }

  /**
   * A value couldn't be pinned. A pinned member is the first one in every value of that type, with
   * a pin for its icon, and stays so until Unpin. What has no parent with a type can't be pinned.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun aPinnedMemberShowsFirst() {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    addValues(20, 32 to "list", 33 to "args", tag = "ArrayList")
    present(20, 32, part("Value", "size = 1"), hasChildren = true)
    present(20, 33, part("Value", "String[1]"), hasChildren = true)
    debug.toggleValue(tab().id, row("list").id)
    addValues(32, 34 to "elementData", 35 to "size", tag = "int")
    present(32, 34, part("Value", "Object[1]"))
    present(32, 35, part("NumericValue", "1"))
    debug.toggleValue(tab().id, row("args").id)
    addValues(33, 36 to "0", tag = "String", canBePinned = false)
    present(33, 36, part("Value", "a"))

    fun entry(name: String) =
      ValueActions(pins = Pins(debug.state.value.pinned, debug::togglePinned))
        .entries(listOf(row(name)), pause().variables)
        .filterIsInstance<MenuItem>()
        .singleOrNull { it.label == "Pin to Top" || it.label == "Unpin" }
    fun members() =
      pause()
        .variables!!
        .asTree(null, debug.state.value.pinned)
        .visibleRows()
        .map { (row, _) -> row }
        .filter { it.parentId == row("list").id }
        .map { it.fragments.first().text to it.iconPaths }

    assertNull(entry("0"))
    assertEquals(false, entry("list")!!.enabled)
    assertEquals(listOf("elementData", "size"), members().map { it.first })
    entry("size")!!.onClick()
    val pin = setOf(PinnedMember("ArrayList", "size"))
    assertEquals(pin, savedPins)
    assertEquals(
      listOf("size" to listOf(Pins.PINNED_ICON), "elementData" to emptyList()),
      members(),
    )
    assertEquals("Unpin", entry("size")!!.label)
    entry("size")!!.onClick()
    assertEquals(emptySet(), savedPins)
    assertEquals(listOf("elementData", "size"), members().map { it.first })
  }

  /**
   * An object couldn't be marked. Its label shows in front of every row with that object, in the
   * colour the backend tells, and Unmark takes it away. An int has no such entry.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun aMarkedObjectShowsItsLabel() {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    val marks = MutableStateFlow(message("null"))
    addValues(20, 32 to "list", mark = marks)
    present(20, 32, part("Value", "size = 1"))
    addValues(20, 33 to "count")
    present(20, 33, part("NumericValue", "1"))
    fun entry(name: String) =
      ValueActions(mark = { debug.markObject(tab().id, it) })
        .entries(listOf(row(name)), pause().variables)
        .filterIsInstance<MenuItem>()
        .singleOrNull { it.label == "Mark Object…" || it.label == "Unmark Object" }
    fun start(name: String) =
      pause().variables!!.asTree(null).nodes.getValue(row(name).id).fragments.first()

    assertNull(entry("count"))
    entry("list")!!.onClick()
    assertEquals("list", debug.state.value.objectToMark?.name)
    debug.answerMark("")
    assertNull(debug.state.value.objectToMark)
    entry("list")!!.onClick()
    calls.clear()
    debug.answerMark("first")
    val marker = """{"text":"first","colorId":null,"tooltipText":null}"""
    assertEquals(listOf("""markup.markValue {"uid":32} $marker"""), calls)
    assertEquals("list", start("list").text)

    // The colour another client chose: R 0, G 128, B 255 and A 255, each an int of four bytes.
    val color =
      Base64.getEncoder()
        .encodeToString(byteArrayOf(0, 0, 0, 0, -128, 0, 0, 0, -1, 0, 0, 0, -1, 0, 0, 0))
    marks.value =
      message("""{"text":"first","colorId":{"serializedValue":"$color"},"tooltipText":null}""")
    assertEquals(
      TextFragment("[first] ", 1, null, themed = ColorRef(null, 0xFF0080FF)),
      start("list"),
    )
    assertEquals("Unmark Object", entry("list")!!.label)
    calls.clear()
    entry("list")!!.onClick()
    assertEquals(listOf("""markup.unmarkValue {"uid":32}"""), calls)
    marks.value = message("null")
    assertEquals("list", start("list").text)
  }

  /**
   * The menu of a value had no View Text. A String's can be edited, and Set sends it as a Java
   * literal; of what is no String the text only shows, also of several rows. Each opens a window of
   * its own, so what was typed in another one stays.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun aValuesTextShowsInAWindowOfItsOwn() {
    descriptors = listOf(message("""{"kind":"JavaValue","isString":true}"""))
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    addValues(20, 32 to "greeting", modifiable = true)
    present(20, 32, part("StringValue", "say \\\"hi\\\""))
    descriptors = emptyList()
    addValues(20, 33 to "count", modifiable = true)
    present(20, 33, part("NumericValue", "1"))
    fun entry(vararg names: String) =
      ValueActions(viewText = { debug.viewText(tab().id, it) })
        .entries(names.map(::row), pause().variables)
        .filterIsInstance<MenuItem>()
        .single { it.label == "View Text" || it.label == "View/Edit Text" }
    fun windows() = debug.state.value.valueWindows
    fun viewed() = windows().lastOrNull() as ViewedText?

    assertEquals("View Text", entry("count").label)
    entry("count").onClick()
    assertEquals("1" to null, viewed()?.let { it.text to it.set })
    entry("greeting", "count").onClick()
    assertEquals("greeting = \"say \"hi\"\"\ncount = 1", viewed()?.text)

    assertEquals("View/Edit Text", entry("greeting").label)
    entry("greeting").onClick()
    assertEquals("say \"hi\"", viewed()?.text)
    calls.clear()
    val open = windows()
    assertEquals(3, open.size)
    debug.closeValueWindow(open[1])
    assertEquals(listOf(open[0], open[2]), windows())
    assertEquals(emptyList(), calls)
    debug.closeValueWindow(open[2], "a\n\"b\"")
    assertEquals(listOf(open[0]), windows())
    val literal = expressionJson("\"a\\n\\\"b\\\"\"")
    assertEquals(listOf("""modifier.setValue {"uid":32} $literal"""), calls)
  }

  /**
   * The menu of a value had no Compare Value with Clipboard. It takes the text Copy Value copies:
   * the whole one, or the backend's words when that can't be had.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun aValueIsComparedWithWhatCopyValueCopies() {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    addValues(20, 32 to "greeting", 33 to "waiting")
    present(20, 32, part("StringValue", "say \\\"hi\\\""))
    val compared = mutableListOf<String>()
    fun entry(vararg names: String) =
      ValueActions(
          compareWithClipboard = { rows ->
            debug.withText(tab().id, rows, tree = null) { compared += it }
          },
        )
        .entries(names.map(::row), pause().variables)
        .filterIsInstance<MenuItem>()
    val labels = entry("greeting").map { it.label }
    val at = labels.indexOf("Compare Value with Clipboard")
    assertEquals(listOf("Copy Value", "Copy Name"), listOf(labels[at - 1], labels[at + 1]))

    entry("greeting")[at].onClick()
    assertEquals(listOf("say \"hi\""), compared)
    assertFalse(entry("waiting").single { it.label == labels[at] }.enabled)

    val evaluator = """{"id":{"uid":77},"linkText":"View","isEnabledFlow":"on","attributes":null"""
    fullValueLink(20, 32, """$evaluator,"isShowValuePopup":true}""")
    answerFullValue("EvaluationError", "errorMessage", "gone")
    entry("greeting")[at].onClick()
    assertEquals("gone", compared.last())
    answerFullValue("EvaluationError", "errorMessage", "gone")
    assertEquals("gone", runBlocking { debug.textToCopy(tab().id, listOf(row("greeting").id)) })
    assertTrue(log.none { "hi" in it || "gone" in it }, "a value is in the log: $log")
  }

  /**
   * The menu of a value had no Inspect…. Its window asks for the value's children again after a
   * change. When the program goes on, the backend forgets the values and would answer nothing: the
   * window keeps what it showed.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun anInspectedValueStaysWhenTheProgramGoesOn() {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    addValues(20, 32 to "point", 33 to "count", modifiable = true)
    present(20, 32, part("Value", "Point"), hasChildren = true)
    val inspect =
      ValueActions(inspect = { debug.inspect(tab().id, it) })
        .entries(listOf(row("point")), pause().variables)
        .first() as MenuItem
    assertEquals("Inspect…" to true, inspect.label to inspect.enabled)
    inspect.onClick()
    inspect.onClick()
    val windows = debug.state.value.valueWindows.map { it as InspectedValue }
    assertEquals(listOf("point", "point"), windows.map { it.name })
    fun asked() = calls.count { it.startsWith("value.computeChildren") && "\"uid\":32" in it }
    val tree = windows.first().tree
    val loading = scope.launch { tree.load() }
    addValues(32, 34 to "corner")
    present(32, 34, part("Value", "Corner"), hasChildren = true)
    assertEquals(listOf("point = Point", "corner = Corner"), tree.rows())
    assertEquals(1, asked())

    debug.editValue(tab().id, row("count").id)
    debug.finishValue(tab().id, row("count").id, expressionJson("8"))
    valueAnswers
      .single()
      .complete(Json.parseToJsonElement("""{"type":"$RPC.SetValueResult.Success"}"""))
    assertEquals(2, asked(), "not asked again after a change")
    addValues(32, 35 to "corner")
    present(32, 35, part("Value", "Corner"), hasChildren = true)

    val corner = tree.variables.value.rows.values.single { it.name == "corner" }.id
    val inside = checkNotNull(debug.inspectedTree(tab().id, corner, tree))
    assertEquals(listOf("corner = Corner"), inside.rows())

    // No expression gives this value: nothing is asked for, and the old tree says that it is old.
    tree.toggle(tree.variables.value.rows.values.single { it.name == "corner" }.id)
    assertContains(tree.rows().last(), "Collecting data")
    event(9, "SessionResumed", state())
    assertFalse(tree.past.value, "a step makes the tree flicker")
    pauseAt(9, 19)
    awaitPast(tree)
    assertEquals(listOf("point = Point", "corner = Corner"), tree.rows())
    val before = calls.size
    val old = tree.variables.value.rows.values.single { it.name == "corner" }.id
    tree.toggle(old)
    assertFalse(old in tree.variables.value.expanded, "opens with nothing in it")
    assertEquals(listOf("point = Point", "corner = Corner"), tree.rows())
    assertEquals(before, calls.size, "asked for a value that the backend has forgotten")
    debug.closeValueWindow(windows.first())
    assertEquals(windows.drop(1), debug.state.value.valueWindows)
    loading.cancel()
  }

  private fun awaitPast(tree: ValueTree, past: Boolean = true) = runBlocking {
    withTimeout(10_000) { tree.past.first { it == past } }
  }

  /**
   * After a step the window of Inspect… kept the old values, and a row opened then stayed at
   * "Collecting data…": the value's expression has to be evaluated again at each pause.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun anInspectedValueIsEvaluatedAgainAtEachPause() {
    expressions[31] = expressionJson("this.total")
    pausedWithTotal()
    val icon = row("total").iconPath
    val tree = checkNotNull(debug.inspectedTree(tab().id, row("total").id))
    val loading = scope.launch { tree.load() }
    event(9, "SessionResumed", state())
    pauseAt(9, 19)
    newFrames(true, frame(20, "at Main.main(Main.java:5)", 4))
    assertContains(calls.last(), "evaluator.evaluateXExpression")
    assertContains(calls.last(), "\"this.total\"")
    answers.last().complete(evaluated(41))
    presentResult(part("NumericValue", "4"), hasChildren = true)
    assertEquals("total = 4", tree.rows().first())
    assertEquals(icon, tree.variables.value.rows.getValue(DebugVariables.ROOT).iconPath)
    assertFalse(tree.past.value)
    tree.toggle(DebugVariables.ROOT)
    addValues(41, 42 to "field")
    present(41, 42, part("NumericValue", "7"))
    assertEquals(listOf("total = 4", "field = 7"), tree.rows())

    event(9, "SessionResumed", state())
    pauseAt(9, 20)
    newFrames(true, frame(20, "at Main.main(Main.java:5)", 4))
    answers
      .last()
      .complete(
        message("""{"type":"$RPC.XEvaluationResult.EvaluationError","errorMessage":"gone"}"""),
      )
    awaitPast(tree)
    assertEquals(listOf("total = 4", "field = 7"), tree.rows())
    assertTrue(
      tree.variables.value.grey().rows.values.all { row ->
        row.text.all { it.style == ValueStyle.COMMENT }
      },
    )

    // It can be had again in a later pause.
    pauseAt(9, 21)
    newFrames(true, frame(20, "at Main.main(Main.java:5)", 4))
    answers.last().complete(evaluated(43))
    presentResult(part("NumericValue", "5"))
    awaitPast(tree, false)
    assertEquals("total = 5", tree.rows().first())
    loading.cancel()
  }

  /**
   * After Step Out the list in the window was closed: its first presentation had no children yet,
   * the second one, with its size, did.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun anInspectedValueStaysOpenWhenItsChildrenComeLate() {
    expressions[31] = expressionJson("total")
    pausedWithTotal()
    present(20, 31, part("Value", "List"), hasChildren = true)
    val tree = checkNotNull(debug.inspectedTree(tab().id, row("total").id))
    val loading = scope.launch { tree.load() }
    addValues(31, 32 to "field")
    present(31, 32, part("NumericValue", "6"))
    assertEquals(listOf("total = List", "field = 6"), tree.rows())
    event(9, "SessionResumed", state())
    pauseAt(9, 19)
    newFrames(true, frame(20, "at Main.main(Main.java:5)", 4))
    answers.last().complete(evaluated(41))
    presentResult(part("Value", "List"))
    presentResult(part("Value", "List size = 1"), hasChildren = true)
    addValues(41, 42 to "field")
    present(41, 42, part("NumericValue", "7"))
    assertEquals(listOf("total = List size = 1", "field = 7"), tree.rows())
    loading.cancel()
  }

  /** Inspects [row] at the first pause, goes on to a second one, and tells what it asked then. */
  private fun inspectedOverAStep(
    row: DebugValue,
    source: ValueTree? = null,
    frameNow: String = frame(20, "at Main.main(Main.java:5)", 4),
  ): Int {
    val before = answers.size
    val tree = checkNotNull(debug.inspectedTree(tab().id, row.id, source))
    val loading = scope.launch { tree.load() }
    event(9, "SessionResumed", state())
    pauseAt(9, 19)
    newFrames(true, frameNow)
    awaitPast(tree)
    loading.cancel()
    return answers.size - before
  }

  /**
   * An expression that someone typed, e.g. `counter.incrementAndGet()`, would change the program at
   * each step if Inspect… evaluated it again.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun anInspectedResultIsNotEvaluatedAgain() {
    pausedWithTotal()
    debug.evaluate(tab().id, expressionJson("counter.incrementAndGet()"))
    answers.single().complete(evaluated(41))
    presentResult(part("NumericValue", "1"))
    expressions[41] = expressionJson("counter")
    val result = pause().variables!!.rows.values.single { it.place == DebugValue.Place.RESULT }
    assertEquals(0, inspectedOverAStep(result))
  }

  /**
   * So would a value inside a result, whose expression has the typed one in it.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun aValueInsideAResultIsNotEvaluatedAgain() {
    pausedWithTotal()
    debug.evaluate(tab().id, expressionJson("next()"))
    answers.single().complete(evaluated(41))
    presentResult(part("Value", "Point"), hasChildren = true)
    val result = pause().variables!!.rows.values.single { it.place == DebugValue.Place.RESULT }
    debug.toggleValue(tab().id, result.id)
    addValues(41, 42 to "corner")
    present(41, 42, part("Value", "Corner"), hasChildren = true)
    expressions[42] = expressionJson("corner")
    expressions[43] = expressionJson("corner.x")
    // Set As Root in the window of `corner`: that tree doesn't have the result's row any more.
    val corner = checkNotNull(debug.inspectedTree(tab().id, row("corner").id))
    val loading = scope.launch { corner.load() }
    addValues(42, 43 to "x")
    present(42, 43, part("NumericValue", "1"))
    loading.cancel()
    val x = corner.variables.value.rows.values.single { it.name == "x" }
    assertEquals(0, inspectedOverAStep(x, corner))
  }

  /**
   * A watch is typed too.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun anInspectedWatchIsNotEvaluatedAgain() {
    pausedWithTotal()
    debug.addWatch(tab().id, RecentExpression("next()"))
    answers.single().complete(evaluated(41))
    presentResult(part("NumericValue", "6"))
    expressions[41] = expressionJson("next")
    val watch = pause().variables!!.rows.values.single { it.watch != null }
    // The variables themselves evaluate the watch again, as they always do: once.
    assertEquals(1, inspectedOverAStep(watch))
  }

  /**
   * A list's element can be `list.get(0)` to the backend: a call could change something.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun anInspectedValueOfACallIsNotEvaluatedAgain() {
    pausedWithTotal()
    expressions[31] = expressionJson("list.get(0)")
    assertEquals(0, inspectedOverAStep(row("total")))
  }

  /**
   * `this.total` in a method that has called itself may be another object's.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun anInspectedValueIsNotEvaluatedInADeeperCall() {
    pausedWithTotal()
    newFrames(true, frame(20, "at Main.main(Main.java:5)", 4))
    expressions[31] = expressionJson("this.total")
    val deeper = listOf(20, 21).joinToString { frame(it, "at Main.main(Main.java:5)", 4) }
    assertEquals(0, inspectedOverAStep(row("total"), frameNow = deeper))
  }

  /**
   * A cast is no call.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun anInspectedValueWithACastIsEvaluatedAgain() {
    pausedWithTotal()
    expressions[31] = expressionJson("((Point)this.total).x")
    assertEquals(1, inspectedOverAStep(row("total")))
  }

  /**
   * After Mute Renderers and Customize Data Views the values kept their old texts: the backend says
   * that its settings changed, and the values have to be asked for again.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun changedSettingsShowTheValuesAnew() {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    addValues(20, 32 to "list")
    present(20, 32, part("Value", "size = 1"))
    event(9, "SettingsChanged", state(paused = true))
    addValues(20, 33 to "list")
    present(20, 33, part("Value", "ArrayList@12"))
    assertEquals(listOf("list = ArrayList@12"), variables())
  }

  /**
   * A program of another debugger has none of them.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun anotherDebuggersProgramHasNoJavaActions() {
    process = message("""{"kind":"PySession"}""")
    follow()
    start(9)
    assertNull(tab().java)
  }

  private fun menuOf(vararg values: DebugValue) =
    viewAs(
      values.toList(),
      onCreate = { debug.createRenderer(tab().id, it, tree = null) },
      onRenderer = { rows, renderer -> debug.setRenderer(tab().id, rows, renderer) },
    )

  /**
   * "View as" had only "Create Renderer": neither Auto nor the renderers that fit the value, with a
   * mark at the one in use. What is under the value is asked for again, as the new renderer may
   * show other children.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/745
   */
  @Test
  fun aJavaValueCanBeShownWithAnotherRenderer() {
    fun menu() =
      checkNotNull(menuOf(row("list"))).entries.map {
        if (it !is MenuItem) "-" else if (it.checked == true) "✓ ${it.label}" else it.label
      }
    fun choose(label: String) =
      menuOf(row("list"))!!
        .entries
        .filterIsInstance<MenuItem>()
        .single { it.label == label }
        .onClick()
    val used = Channel<JsonWithFlows>(Channel.UNLIMITED)
    val fitting = Channel<JsonWithFlows>(Channel.UNLIMITED)
    descriptors =
      listOf(
        message(
          """{"kind":"JavaValue","rendererFlow":"used","applicableRenderersFlow":"fitting"}""",
          "used" to used.receiveAsFlow(),
          "fitting" to fitting.receiveAsFlow(),
        ),
      )
    follow()
    start(9)
    pauseAt(9, 18)
    debug.watch(true)
    addValues(20, 32 to "list")
    present(20, 32, part("Value", "size = 1"), hasChildren = true)
    assertFalse(menuOf(row("list"))!!.enabled)

    val collection = """{"id":{"uid":7},"name":"Collection"}"""
    fitting.trySend(message("[$collection]"))
    assertEquals(listOf("Create Renderer", "-", "Collection"), menu())
    fitting.trySend(message("""[$collection,{"id":{"uid":8},"name":"Object"}]"""))
    used.trySend(message(collection))
    assertTrue(menuOf(row("list"))!!.enabled)
    assertEquals(listOf("Create Renderer", "-", "Auto", "-", "✓ Collection", "Object"), menu())
    calls.clear()
    choose("Collection")
    assertEquals(emptyList(), calls.filter { "setRenderer" in it })
    used.trySend(message("null"))
    assertEquals(listOf("Create Renderer", "-", "Auto", "-", "Collection", "Object"), menu())

    descriptors = emptyList()
    debug.toggleValue(tab().id, row("list").id)
    addValues(32, 33 to "0")
    present(32, 33, part("Value", "one"))
    assertEquals(listOf("list = size = 1", "  0 = one"), variables())
    calls.clear()
    choose("Object")
    assertEquals("""java.setRenderer {"uid":8} [{"uid":32}]""", calls.first())
    present(20, 32, part("Value", "ArrayList"), hasChildren = true)
    assertEquals(listOf("list = ArrayList", "  Collecting data…"), variables())
    addValues(32, 34 to "elementData")
    present(32, 34, part("Value", "Object[1]"))
    assertEquals(listOf("list = ArrayList", "  elementData = Object[1]"), variables())
    choose("Auto")
    assertEquals("""java.setRenderer null [{"uid":32}]""", calls.last { "setRenderer" in it })
  }

  private fun List<String>.framesCall() = last { "computeStackFrames" in it }

  /**
   * A value in the editor couldn't be opened. Its popup has a tree of its own, open at the value:
   * what is opened there stays closed in the Debug window (`XDebuggerTreeCreator`).
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/584
   */
  @Test
  fun aValuesPopupHasItsOwnTree() {
    pausedWithTotal()
    addValues(20, 32 to "point")
    present(20, 32, part("Value", "Point"), hasChildren = true)
    val before = variables()
    val tree = checkNotNull(debug.valueTree(tab().id, row("point")))
    val loading = scope.launch { tree.load() }
    addValues(32, 33 to "x")
    present(32, 33, part("NumericValue", "7"), hasChildren = true)
    fun shown() =
      tree.variables.value.asTree(null).visibleRows().map { (row, _) ->
        row.fragments.joinToString("") { it.text }
      }
    assertEquals(listOf("point = Point", "x = 7"), shown())
    tree.toggle(tree.variables.value.rows.values.single { it.name == "x" }.id)
    addValues(33, 34 to "sign")
    present(33, 34, part("NumericValue", "1"))
    assertEquals(listOf("point = Point", "x = 7", "sign = 1"), shown())
    assertEquals(before, variables(), "the Debug window's rows changed too")
    loading.cancel()
  }

  /**
   * Only the backend knows whether a value is a text, which the popup shows as such.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/584
   */
  @Test
  fun aTextIsKnownByItsProvider() {
    follow()
    start(9)
    pauseAt(9, 18)
    debug.showInline(true)
    fun text(isText: Boolean) =
      flowOf(message("""{"shouldShowTextValue":$isText,"textValue":"a\nb"}"""))
    children
      .getValue(20)
      .trySend(
        message(
          """{"type":"$RPC.XValueComputeChildrenEvent.AddChildren","isLast":true,
            "names":["name","total"],"children":[{"id":{"uid":31},"textProvider":"first"},
            {"id":{"uid":32},"textProvider":"second"}],
            "topGroups":[],"bottomGroups":[],"topValues":[]}""",
          "first" to text(true),
          "second" to text(false),
        ),
      )
    present(20, 31, part("StringValue", "a"))
    present(20, 32, part("NumericValue", "3"))
    assertEquals("a\nb", row("name").plainText)
    assertNull(row("total").plainText)
  }
}
