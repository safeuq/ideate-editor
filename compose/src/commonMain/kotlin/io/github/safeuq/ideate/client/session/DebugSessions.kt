package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.kernel.DebugApis
import io.github.safeuq.ideate.client.kernel.JsonWithFlows
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** A place in a file, `XSourcePositionDto`. */
data class DebugPosition(
  /** The file's `VirtualFileId` JSON. */
  val fileId: JsonElement,
  /** From 0. */
  val line: Int,
  /** The caret's place in the file, or -1. */
  val offset: Int,
) {
  companion object {
    /**
     * The start of [line] of [text], `XSourcePositionImpl.create`: the backend finds the class of
     * the line by the offset. Null when the text has no such line any more.
     */
    fun ofLine(fileId: JsonElement, text: String, line: Int): DebugPosition? =
      TextAnnotations.lineStarts(text).getOrNull(line)?.let { DebugPosition(fileId, line, it) }
  }
}

/** A thread of a paused program, `XExecutionStackDto`. */
data class DebugThread(val id: JsonElement, val name: String, val iconPath: String?)

/** A row of the frame list, `XStackFrameDto`. */
data class DebugFrame(
  val id: JsonElement,
  val text: List<TextFragment>,
  val iconPath: String? = null,
  val position: DebugPosition? = null,
  val separatorAbove: Boolean = false,
  /** The separator's text, e.g. "Async stack trace". */
  val caption: String? = null,
  /** The file's scope colour, e.g. a library's. */
  val background: ColorRef? = null,
  /** Equal for the same method at the next pause (`XStackFrame.getEqualityObject`). */
  val sameAs: JsonElement? = null,
  /** Whether Reset Frame can go back from it; null until the backend is asked (`UNSURE`). */
  val canDrop: Boolean? = false,
)

/** Where a paused program stands, and what its Threads & Variables view shows. */
data class DebugPause(
  /** `XSuspendContextId`; a new one for each pause. */
  val context: JsonElement,
  /** The selected thread. */
  val thread: DebugThread?,
  /** The current frame's [DebugFrame.id]. */
  val frame: JsonElement? = null,
  val position: DebugPosition? = null,
  val isTopFrame: Boolean = true,
  /** Counts the choices of a frame: choosing the current one again shows its line again. */
  val chosen: Int = 0,
  val threads: List<DebugThread> = listOfNotNull(thread),
  val threadsLoading: Boolean = true,
  val frames: List<DebugFrame> = emptyList(),
  val framesLoading: Boolean = true,
  /** The backend's words when it couldn't get the frames. */
  val framesError: String? = null,
  /** The current frame's [DebugFrame.sameAs]. */
  val frameSameAs: JsonElement? = null,
  /** Null until they are asked for. */
  val variables: DebugVariables? = null,
  /** Where the program stopped (`getTopFramePosition`), whichever frame is chosen. */
  val top: DebugPosition? = null,
  /** The choice of Smart Step Into while it is open. */
  val smartStep: SmartStep? = null,
) {
  val currentFrame: DebugFrame?
    get() = frames.firstOrNull { it.id == frame }

  /** Copy Stack's text (`XDebuggerFramesList.copyStack`): a line for each frame and separator. */
  fun stackText(): String =
    frames
      .flatMap { frame ->
        listOfNotNull(
          " - ${frame.caption.orEmpty()}".takeIf { frame.separatorAbove },
          frame.text.joinToString("") { it.text },
        )
      }
      .joinToString("\n")
}

/** The views of a session's tab. */
enum class DebugView {
  THREADS,
  CONSOLE,
}

/** One tab of the Debug window. It stays after its session has stopped, as in IntelliJ. */
data class DebugTab(
  /** The `XDebugSessionId` as JSON text, e.g. `{"uid":9}`. */
  val id: String,
  /** The run configuration's name, e.g. "Main". */
  val name: String,
  val paused: Boolean = false,
  val stopped: Boolean = false,
  /** No new run takes its place. */
  val pinned: Boolean = false,
  val canPause: Boolean = true,
  val canStepOver: Boolean = true,
  val canStepOut: Boolean = true,
  val canRunToCursor: Boolean = true,
  val canForceStepInto: Boolean = true,
  /** The title of Smart Step Into's popup; null for a debugger without it. */
  val smartStepTitle: String? = null,
  /** The run configuration's icon. */
  val iconPath: String? = null,
  /** Null for a session that can't be run again. */
  val rerunIconPath: String? = null,
  /** A rerun has begun: the button waits until it is done. */
  val starting: Boolean = false,
  val muted: Boolean = false,
  /**
   * Its frames can be filtered (`isLibraryFrameFilterSupported`): the thread box has the button.
   */
  val libraryFilter: Boolean = false,
  /** Stop was pressed and the program still runs: the next Stop kills it. */
  val stopping: Boolean = false,
  /** The key in [DebugState.debugConsoles]; null for a session without a console. */
  val consoleId: Int? = null,
  /** Null while the program runs. */
  val pause: DebugPause? = null,
  val view: DebugView = DebugView.CONSOLE,
  /** A breakpoint has brought up the Threads view; it does so once (`FocusOnce`). */
  val threadsShown: Boolean = false,
  /**
   * What the variables show without a [pause]: the watches, and the backend's words for what the
   * program does, e.g. "The application is running".
   */
  val withoutFrame: DebugVariables = DebugVariables.withoutFrame,
  /** Null for a program that Java's debugger doesn't run. */
  val java: JavaSession? = null,
  /** The opened rows of the variables, by [DebugFrame.sameAs]. */
  val memories: Map<JsonElement, VariablesMemory> = emptyMap(),
  /** Whose watches it shows: the run configuration's type, e.g. `Application`. */
  val configurationName: String = name,
) {
  val variables: DebugVariables?
    get() = if (pause == null) withoutFrame else pause.variables
}

/** `SharedJavaDebuggerSession`, as the backend last said. */
data class JavaSession(
  val canEvaluate: Boolean = false,
  val renderersMuted: Boolean = false,
  /** `DebuggerSettings.ENABLE_MEMORY_AGENT`, which Calculate Retained Size needs. */
  val memoryAgent: Boolean = false,
)

/** Why the program did not take a value (`Messages.showErrorDialog`). */
data class ValueError(val message: String, val title: String)

/** A window about one value, which stays until the user closes it. Each is a window of its own. */
sealed interface ValueWindow

/** View Text shows [text]; [set] gives the value another one, null when it can't be changed. */
class ViewedText(val text: String, val set: ((String) -> Unit)?) : ValueWindow

/** Inspect… shows the value [name] of session [id] as [tree]. */
class InspectedValue(val id: String, val name: String, val tree: ValueTree) : ValueWindow

/** Mark Object… asks for the label of the value [valueId], and suggests its [name]. */
data class ObjectToMark(val valueId: JsonObject, val name: String)

/** The Debug window: no tabs, no window. */
data class DebugState(
  val tabs: List<DebugTab> = emptyList(),
  /** The selected tab's [DebugTab.id]. */
  val selected: String? = null,
  /** The tab asked to close while its program runs: the question shows. */
  val closing: String? = null,
  /** `isShowLibraryStackFrames`: false folds the libraries' frames. */
  val libraryFrames: Boolean = false,
  /** Why the program didn't take the value of Set Value: a dialog shows it. */
  val valueError: ValueError? = null,
  /** The open windows of View Text and Inspect…, the newest last. */
  val valueWindows: List<ValueWindow> = emptyList(),
  /** The dialog of Mark Object… is open for it. */
  val objectToMark: ObjectToMark? = null,
  /** The members that show first in every value of their type, the project's. */
  val pinned: Set<PinnedMember> = emptySet(),
  /**
   * The debug sessions' consoles (`DebuggerConsoleInfoModel`) by [DebugTab.consoleId]: a panel the
   * backend paints, with the text as a [PanelConsole], as Run's.
   */
  val debugConsoles: Map<Int, LuxDialog> = emptyMap(),
  /** The line the selected debug session stands at. */
  val executionPoint: ExecutionPoint? = null,
  /** The Evaluate dialog; null while it is closed. */
  val evaluateDialog: EvaluateDialogState? = null,
  /**
   * The Debug window's Evaluate field, by its key in [SessionState.embeddedEditors]; null until it
   * is there.
   */
  val evaluateEditor: String? = null,
  /** The same for the editor in a watch's row ([DebugVariables.editing]). */
  val watchEditor: String? = null,
  /** The field for an inline watch in its line; its editor is [watchEditor]. */
  val inlineWatchField: InlineWatchField? = null,
) {
  /** What [DebugSessions] publishes in [sessions], with this one's other fields. */
  fun withSessions(sessions: DebugState) =
    copy(
      tabs = sessions.tabs,
      selected = sessions.selected,
      closing = sessions.closing,
      libraryFrames = sessions.libraryFrames,
      valueError = sessions.valueError,
      objectToMark = sessions.objectToMark,
      valueWindows = sessions.valueWindows,
      pinned = sessions.pinned,
    )

  val selectedTab: DebugTab?
    get() = tabs.firstOrNull { it.id == selected }

  /** A program runs: the window's button has the green dot. */
  val running: Boolean
    get() = tabs.any { !it.stopped }
}

/** The project at [hostPath] is to close, and its program [name] in tab [tabId] still runs. */
data class ProjectClosing(
  val hostPath: String,
  val tabId: String,
  val name: String,
  /** The question shows; false once it is answered and the program is ending. */
  val asks: Boolean,
)

/** What to do with a running program whose tab closes (`ProcessCloseConfirmation`). */
enum class ProcessClose {
  ASK,
  TERMINATE,
  DISCONNECT,
}

/**
 * The project's debug sessions, as IntelliJ's `FrontendXDebuggerManager` and
 * `FrontendXDebuggerSession` follow them: [follow] reads the running ones and then every event; the
 * other functions are the window's buttons. [scope] ends with the connection, and every stream with
 * it; the session after a reconnect gets the running sessions from `sessions` again.
 *
 * The log gets names of message types only: a session's messages hold the program's values.
 */
internal class DebugSessions(
  private val apis: DebugApis,
  private val projectId: JsonElement,
  private val scope: CoroutineScope,
  /** Shows the Debug window, when a session starts or stops at a breakpoint. */
  private val showWindow: () -> Unit,
  private val log: (String) -> Unit,
  libraryFrames: Boolean = false,
  /** By [DebugTab.configurationName] (`XDebuggerWatchesManagerImpl.watches`). */
  watches: Map<String, List<DebugWatch>> = emptyMap(),
  private val saveWatches: (configurationName: String, List<DebugWatch>) -> Unit = { _, _ -> },
  /** The project's (`XDebuggerWatchesManagerImpl.inlineWatches`), each with its place. */
  inlineWatches: List<DebugWatch> = emptyList(),
  private val saveInlineWatches: (List<DebugWatch>) -> Unit = {},
  /** The path of a position's file; null when the backend has none. */
  private val pathOf: suspend (DebugPosition) -> String? = { null },
  private val memoryAgent: Boolean = false,
  pinned: Set<PinnedMember> = emptySet(),
  private val savePinned: (Set<PinnedMember>) -> Unit = {},
) {
  val state = MutableStateFlow(DebugState(libraryFrames = libraryFrames, pinned = pinned))

  private val watches = MutableStateFlow(watches)
  private val inlineWatches = MutableStateFlow(inlineWatches)

  private class Handles(
    val sessionId: JsonElement,
    val process: JsonElement?,
    val canKill: Boolean,
    val descriptorId: JsonElement?,
    /** `XDebugSessionDataId`: what stays the same when the program is run again. */
    val dataId: JsonElement?,
    val following: Job,
  ) {
    /** `ExecutionEnvironmentProxyDto.restartRequest`. */
    @Volatile var restart: SendChannel<Unit>? = null
  }

  /** By [DebugTab.id]. */
  private val handles = MutableStateFlow(emptyMap<String, Handles>())

  /** Whether the Threads & Variables view is on the screen: only then its parts are asked for. */
  private val watching = MutableStateFlow(false)

  /** Whether an editor shows the paused line's file: the values behind its lines are asked for. */
  private val showingInline = MutableStateFlow(false)

  /** Whether the thread box is open: IntelliJ asks for the other threads only then. */
  private val choosingThread = MutableStateFlow(false)

  /** The Evaluate field's expressions; lost while no variables show. */
  private val evaluations =
    MutableSharedFlow<JsonObject>(
      extraBufferCapacity = 1,
      onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

  /** The paused watches to evaluate once. */
  private val pausedEvaluations = MutableSharedFlow<DebugWatch>(extraBufferCapacity = 8)

  /** The text of the watch that Copy Value copied last, and its expression. */
  @Volatile private var copiedWatches: Pair<String, List<RecentExpression>>? = null

  /** `XDebuggerUtilImpl.rebuildAllSessionsViews`: a value was set, so others may have changed. */
  private val rebuilds = MutableSharedFlow<Unit>()

  private val reported = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

  suspend fun follow() {
    launch {
      followPart(watching, { it.thread?.run { id to state.value.libraryFrames } }, ::loadFrames)
    }
    launch {
      val shown = combine(watching, showingInline) { window, editor -> window || editor }
      followPart(shown, { it.frame }, ::loadVariables)
    }
    launch {
      followPart(choosingThread, { it.context.takeIf { _ -> it.threadsLoading } }, ::loadThreads)
    }
    val sessions = apis.manager.call("sessions", projectId) as JsonWithFlows
    val json = sessions.json.jsonObject
    json.getValue("list").jsonArray.forEach { start(it.jsonObject, sessions) }
    val events = checkNotNull(sessions.flow(json["eventFlow"])) { "No stream of debug sessions" }
    events.collect { event ->
      val fields = event.json.jsonObject
      when (val type = typeOf(fields)) {
        "ProcessStarted" -> start(fields.getValue("sessionDto").jsonObject, event)
        // The session's own SessionStopped says so too; the tab stays either way.
        "ProcessStopped",
        "CurrentSessionChanged" -> Unit
        else -> unknown("event", type)
      }
    }
  }

  private fun start(session: JsonObject, message: JsonWithFlows) {
    val sessionId = session.getValue("id")
    val id = sessionId.toString()
    val process = session["processHandlerDto"] as? JsonObject
    val data = session.getValue("sessionDataDto").jsonObject
    // Started below, once its handles are there for select.
    val following =
      launch(CoroutineStart.LAZY) {
        val info =
          (apis.tab.call("sessionTabInfo", data["id"]) as Flow<*>).firstOrNull() as JsonWithFlows?
            ?: return@launch
        val fields = info.json.jsonObject
        val tabInfo = fields["tabInfo"] as? JsonObject
        info.flow(tabInfo?.get("showTab"))?.firstOrNull()
          ?: return@launch log("Debug: a session without a tab")
        val environment = tabInfo?.get("executionEnvironmentProxyDto") as? JsonObject
        val restart = info.signal(environment?.get("restartRequest"))
        handles.value[id]?.restart = restart
        add(session) { tab ->
          tab.copy(
            iconPath = iconPath(tabInfo?.get("iconId")),
            rerunIconPath =
              if (restart == null) null
              else iconPath(environment?.get("rerunIcon")) ?: "expui/run/restartDebug.svg",
            starting = environment?.get("isStartingInitial")?.jsonPrimitive?.boolean == true,
            smartStepTitle =
              (session["smartStepIntoHandlerDto"] as? JsonObject)
                ?.getValue("title")
                ?.jsonPrimitive
                ?.content,
            muted = data["initialBreakpointsMuted"]?.jsonPrimitive?.boolean == true,
          )
        }
        fun follow(flow: Flow<JsonWithFlows>?, change: DebugTab.(Boolean) -> DebugTab) = launch {
          flow?.collect { now ->
            state.update { it.changing(id) { tab -> tab.change(now.json.jsonPrimitive.boolean) } }
          }
        }
        follow(info.flow(environment?.get("isStarting"))) { copy(starting = it) }
        follow(message.flow(data["breakpointsMutedFlow"])) { copy(muted = it) }
        launch { message.flow(session["processDescriptor"])?.firstOrNull()?.let { java(id, it) } }
        launch {
          info.flow(fields["pausedInfo"])?.collect { paused ->
            // False while stepping: IntelliJ then leaves the window as it is.
            if (paused.json.jsonObject["pausedByUser"]?.jsonPrimitive?.boolean == true) {
              state.update { it.changing(id, DebugTab::atBreakpoint) }
              select(id)
              showWindow()
            }
          }
        }
        launch {
          message.flow(session["currentStateMessageFlow"])?.collect { words ->
            state.update {
              it.changing(id) { tab ->
                val message = words.json.jsonPrimitive.contentOrNull
                tab.copy(withoutFrame = tab.withoutFrame.saying(message))
              }
            }
          }
        }
        launch {
          watchesOf(id).collect { shown ->
            state.update {
              it.changing(id) { tab -> tab.copy(withoutFrame = tab.withoutFrame.watching(shown)) }
            }
          }
        }
        message.flow(session["sessionEvents"])?.collect { onSessionEvent(id, it.json.jsonObject) }
      }
    handles.update {
      it +
        (id to
          Handles(
            sessionId,
            process?.get("processHandlerId"),
            (process?.get("killableProcessInfo") as? JsonObject)
              ?.get("canKillProcess")
              ?.jsonPrimitive
              ?.boolean == true,
            session["runContentDescriptorId"]?.takeIf { it !is JsonNull },
            data["id"],
            following,
          ))
    }
    following.start()
  }

  /** Follows a `JavaDebuggerSessionDto`; another debugger's descriptor has another kind. */
  private suspend fun java(id: String, message: JsonWithFlows) = coroutineScope {
    val fields = message.json.jsonObject
    if (fields["kind"]?.jsonPrimitive?.content != "JavaSession") return@coroutineScope
    fun change(change: JavaSession.() -> JavaSession) = state.update {
      it.changing(id) { tab ->
        tab.copy(java = (tab.java ?: JavaSession(memoryAgent = memoryAgent)).change())
      }
    }
    fun canEvaluate(now: JsonElement) =
      now.jsonObject.getValue("isEvaluationPossible").jsonPrimitive.boolean
    change {
      copy(
        canEvaluate = canEvaluate(fields.getValue("initialState")),
        renderersMuted = fields.getValue("areRenderersMutedInitial").jsonPrimitive.boolean,
      )
    }
    launch {
      message.flow(fields["stateFlow"])?.collect { now ->
        change { copy(canEvaluate = canEvaluate(now.json)) }
      }
    }
    launch {
      message.flow(fields["areRenderersMutedFlow"])?.collect { now ->
        change { copy(renderersMuted = now.json.jsonPrimitive.boolean) }
      }
    }
  }

  private fun add(session: JsonObject, complete: (DebugTab) -> DebugTab) {
    val console =
      ((session["consoleViewData"] as? JsonObject)?.get("remoteData") as? JsonObject)?.get(
        "consoleId",
      )
    val tab =
      DebugTab(
          session.getValue("id").toString(),
          session.getValue("sessionName").jsonPrimitive.content,
          consoleId = (console as? JsonPrimitive)?.int,
          libraryFilter = session["isLibraryFrameFilterSupported"]?.jsonPrimitive?.boolean == true,
          configurationName =
            session
              .getValue("sessionDataDto")
              .jsonObject
              .getValue("configurationName")
              .jsonPrimitive
              .content,
        )
        .let(complete)
        .with(session.getValue("initialSessionState").jsonObject)
        .let { tab ->
          // After a reconnect: a program that is already paused.
          (session["initialSuspendData"] as? JsonObject)?.let { tab.atPause(it).atBreakpoint() }
            ?: tab
        }
    val before = state.getAndUpdate { it.adding(tab) }
    before.replacedBy(tab)?.let(::forget)
    select(tab.id)
    showWindow()
  }

  private fun onSessionEvent(id: String, event: JsonObject) {
    when (val type = typeOf(event)) {
      "SessionPaused",
      "SessionResumed",
      "BeforeSessionResume",
      "SettingsChanged",
      "StackFrameChanged",
      "SessionStopped" -> {
        val fields = event["state"] as? JsonObject ?: return
        val before = state.getAndUpdate {
          it.changing(id) { tab ->
            val next = tab.with(fields)
            when (type) {
              "SessionPaused" -> (event["suspendData"] as? JsonObject)?.let(next::atPause) ?: next
              "StackFrameChanged" -> next.withoutSmartStep().atFrame(event)
              else -> next.withoutSmartStep()
            }
          }
        }
        // `XDebugViewSessionListener.settingsChanged`: e.g. other renderers, so other texts.
        if (type == "SettingsChanged") launch { rebuilds.emit(Unit) }
        // The program ended while the question was open: the tab closes, as asked.
        if (type == "SessionStopped" && before.closing == id) remove(id)
      }
      // breakpointsMutedFlow says so too.
      "BreakpointsMuted" -> Unit
      else -> unknown("session event", type)
    }
  }

  private fun unknown(what: String, type: String?) {
    if (reported.add("$what $type")) log("Debug: unknown $what $type")
  }

  /**
   * Runs [load] for the selected tab's pause while [shown], anew for each pause and each [part];
   * its streams end when the program goes on, the tab changes or the view goes.
   */
  private suspend fun followPart(
    shown: Flow<Boolean>,
    part: (DebugPause) -> Any?,
    load: suspend (id: String, pause: DebugPause) -> Unit,
  ) =
    combine(shown, state) { isShown, debug ->
        debug.selectedTab
          ?.takeIf { isShown }
          ?.let { tab ->
            tab.pause?.let { pause -> part(pause)?.let { Triple(tab.id, pause.context, it) } }
          }
      }
      .distinctUntilChanged()
      .collectLatest { key ->
        val (id, context) = key ?: return@collectLatest
        val pause = pauseOf(id)?.takeIf { it.context == context } ?: return@collectLatest
        try {
          load(id, pause)
        } catch (failure: Exception) {
          if (failure is CancellationException) throw failure
          log("Debug: a call failed with ${failure::class.simpleName}")
        }
      }

  private fun pauseOf(id: String) = state.value.tabs.firstOrNull { it.id == id }?.pause

  private fun variablesOf(id: String) = state.value.tabs.firstOrNull { it.id == id }?.variables

  /** Changes [id]'s pause unless the program has gone on since [pause]. */
  private fun change(id: String, pause: DebugPause, change: (DebugPause) -> DebugPause) =
    state.update {
      it.changing(id) { tab ->
        val now = tab.pause
        if (now == null || now.context != pause.context) tab else tab.copy(pause = change(now))
      }
    }

  /** `XDebugSessionProxy.computeExecutionStacks`: the threads next to the selected one. */
  private suspend fun loadThreads(id: String, pause: DebugPause) {
    (apis.session.call("computeExecutionStacks", pause.context) as Flow<*>).collect { message ->
      val event = (message as JsonWithFlows).json.jsonObject
      when (val type = typeOf(event)) {
        "NewExecutionStacksEvent" -> {
          val threads = event.getValue("stacks").jsonArray.map { threadOf(it.jsonObject) }
          val last = event.getValue("last").jsonPrimitive.boolean
          change(id, pause) { now ->
            val known = now.threads.map { it.id }.toSet()
            now.copy(
              threads = now.threads + threads.filter { it.id !in known },
              threadsLoading = now.threadsLoading && !last,
            )
          }
        }
        "ErrorOccurredEvent" -> change(id, pause) { it.copy(threadsLoading = false) }
        else -> unknown("threads event", type)
      }
    }
  }

  /** `XFramesView.StackFramesListBuilder`: the selected thread's frames. */
  private suspend fun loadFrames(id: String, pause: DebugPause) {
    val thread = pause.thread ?: return
    fun ofThread(change: (DebugPause) -> DebugPause) =
      change(id, pause) { if (it.thread?.id == thread.id) change(it) else it }
    ofThread { it.copy(frames = emptyList(), framesLoading = true, framesError = null) }
    val config = buildJsonObject { put("includeLibraryFrames", state.value.libraryFrames) }
    (apis.stack.call("computeStackFrames", thread.id, 0, config) as Flow<*>).collect { message ->
      val event = (message as JsonWithFlows).json.jsonObject
      when (val type = typeOf(event)) {
        "XNewStackFrames" -> {
          val frames = event.getValue("frames").jsonArray.map { frameOf(it.jsonObject) }
          val last = event.getValue("last").jsonPrimitive.boolean
          ofThread {
            it.copy(frames = it.frames + frames, framesLoading = it.framesLoading && !last)
          }
          val now = pauseOf(id)?.takeIf { it.context == pause.context } ?: return@collect
          val toSelect =
            event["frameToSelectId"]?.takeIf { it !is JsonNull }
              ?: now.frames.firstOrNull()?.id.takeIf { now.frame == null }
              // Loaded again, a frame has a new id.
              ?: now.frames
                .takeIf { last && it.none { frame -> frame.id == now.frame } }
                ?.firstOrNull { it.sameAs != null && it.sameAs == now.frameSameAs }
                ?.id
          if (toSelect != null && toSelect != now.frame) selectFrame(id, toSelect)
        }
        "ErrorOccurred" ->
          ofThread {
            it.copy(
              framesLoading = false,
              framesError = event.getValue("errorMessage").jsonPrimitive.content,
            )
          }
        "NewPresentation" -> {
          val frameId = event.getValue("stackFrameId")
          val presentation = event.getValue("presentation").jsonObject
          ofThread { now ->
            now.copy(
              frames =
                now.frames.map { if (it.id == frameId) it.presentedAs(presentation) else it },
            )
          }
        }
        else -> unknown("frames event", type)
      }
    }
  }

  /** Changes the variables of [frame], unless another frame or pause has taken over. */
  private fun changeVariables(
    id: String,
    pause: DebugPause,
    frame: JsonElement,
    change: (DebugVariables) -> DebugVariables,
  ) = state.update {
    it.changing(id) { tab ->
      val now = tab.pause?.takeIf { it.context == pause.context && it.frame == frame }
      val variables = now?.variables?.takeIf { it.frame == frame } ?: return@changing tab
      tab.with(now, change(variables))
    }
  }

  /** The current frame's variables, and what is evaluated in it. */
  private suspend fun loadVariables(id: String, pause: DebugPause) = coroutineScope {
    val frame = pause.frame ?: return@coroutineScope
    val evaluated = MutableStateFlow(0)
    // Undispatched: an expression sent as soon as the variables show has to find its collector.
    launch(start = CoroutineStart.UNDISPATCHED) {
      evaluations.collectLatest { expression ->
        changeVariables(id, pause, frame) { it.evaluating() }
        evaluate(id, pause, frame, null, expression) { evaluated.update { it + 1 } }
      }
    }
    launch(start = CoroutineStart.UNDISPATCHED) { rebuilds.collect { evaluated.update { it + 1 } } }
    evaluated.collectLatest { times -> loadRows(id, pause, frame, isFirst = times == 0) }
  }

  /** The frame's rows, and the children of every row that is open. */
  private suspend fun loadRows(
    id: String,
    pause: DebugPause,
    frame: JsonElement,
    isFirst: Boolean,
  ) = coroutineScope {
    change(id, pause) { now ->
      if (now.frame != frame) now
      else {
        val memory =
          now.frameSameAs?.let { same ->
            state.value.tabs.firstOrNull { it.id == id }?.memories?.get(same)
          }
        val old = now.variables?.takeIf { it.frame == frame }
        // The view was hidden: what it still waited for doesn't come any more.
        now.copy(
          variables = DebugVariables.of(frame, memory).keepingResult(old, evenWaiting = !isFirst),
        )
      }
    }
    launch { loadWatches(id, pause, frame) }
    fun change(change: (DebugVariables) -> DebugVariables) =
      changeVariables(id, pause, frame, change)
    launch { loadChildren(null, containerId("XStackFrameId", frame), ::change) }
    launch { loadInlinePlaces(id, pause, frame) }
    loadOpened(state.map { pauseOf(id)?.variables?.takeIf { it.frame == frame } }, ::change)
  }

  /** The children of every row that is opened in [variables]; [change] puts them there. */
  private suspend fun loadOpened(
    variables: Flow<DebugVariables?>,
    change: ((DebugVariables) -> DebugVariables) -> Unit,
  ) = coroutineScope {
    // A closed row's children stay, as in IntelliJ: opening it again asks for nothing.
    val asked = mutableMapOf<Int, Pair<Int, Job>>()
    variables
      .distinctUntilChangedBy { now -> now?.expanded?.associateWith { now.childrenToLoad(it) } }
      .collect { now ->
        now?.expanded?.forEach { id ->
          val renewed = now.childrenToLoad(id) ?: return@forEach
          val container = now.rows[id]?.container ?: return@forEach
          val before = asked[id]
          if (before?.first == renewed) return@forEach
          before?.second?.cancel()
          change { it.loading(id) }
          asked[id] = renewed to launch { loadChildren(id, container, change) }
        }
      }
  }

  /** The tree for the popup of [value] in the current frame; null while the program runs. */
  fun valueTree(id: String, value: DebugValue): ValueTree? {
    val variables = pauseOf(id)?.variables ?: return null
    val path = variables.path(value)
    val root =
      state
        .mapNotNull { pauseOf(id)?.variables?.takeIf { it.frame == variables.frame } }
        .distinctUntilChangedBy { it.rows }
        .mapNotNull { now -> now.rows.values.firstOrNull { now.path(it) == path } }
        .distinctUntilChanged()
    return ValueTree(
      DebugVariables.ofValue(variables.frame, value),
      root,
      loadOpened = ::loadOpened,
    )
  }

  /** The variables of [id]'s frame, or those in the popup [tree]. */
  fun variablesIn(id: String, tree: ValueTree?): DebugVariables? =
    if (tree != null) tree.variables.value else variablesOf(id)

  /** `XValueNodeImpl.updateInlineDebuggerData`: where in the frame's file each value shows. */
  private suspend fun loadInlinePlaces(id: String, pause: DebugPause, frame: JsonElement) =
    coroutineScope {
      val asked = mutableSetOf<Int>()
      state
        .map { pauseOf(id)?.variables?.takeIf { it.frame == frame }?.rows }
        .distinctUntilChanged()
        .collect { rows ->
          rows
            ?.values
            ?.filter { it.canBeInline && asked.add(it.id) }
            ?.forEach { row ->
              launch { loadInlinePlaces(id, pause, frame, row) }
              launch {
                row.textProvider?.collect { text ->
                  changeVariables(id, pause, frame) {
                    it.withPlainText(row.id, text.json.jsonObject)
                  }
                }
              }
            }
        }
    }

  private suspend fun loadInlinePlaces(
    id: String,
    pause: DebugPause,
    frame: JsonElement,
    row: DebugValue,
  ) {
    fun shownAt(position: JsonElement?) {
      val place = positionOf(position) ?: return
      if (place.line < 0 || place.fileId != pauseOf(id)?.position?.fileId) return
      changeVariables(id, pause, frame) { it.shownAt(row.id, place) }
    }
    try {
      val value = row.valueId
      val answer = apis.value.call("computeInlineData", value) as JsonWithFlows? ?: return
      val data = answer.json.jsonObject
      if (data["canCompute"]?.jsonPrimitive?.contentOrNull == "UNSURE")
        shownAt(apis.value.call("computeSourcePosition", value) as JsonElement?)
      else answer.flow(data["sourcePositionsFlow"])?.collect { shownAt(it.json) }
    } catch (failure: Exception) {
      if (failure is CancellationException) throw failure
      log("Debug: a value's place failed with ${failure::class.simpleName}")
    }
  }

  private fun watchesOf(id: String): Flow<List<DebugWatch>> =
    combine(watches, inlineWatches) { byName, inline ->
        inline + byName[configurationNameOf(id)].orEmpty()
      }
      .distinctUntilChanged()

  /** The watches' rows; a watch is evaluated when its row is new. */
  private suspend fun loadWatches(id: String, pause: DebugPause, frame: JsonElement) =
    coroutineScope {
      val evaluating = mutableMapOf<DebugWatch, Job>()
      fun evaluate(watch: DebugWatch) {
        evaluating[watch] = launch {
          val position = pauseOf(id)?.position
          // XInlineWatchValue.sessionIsInOtherFileThanNode.
          if (watch.place != null && position != null && pathOf(position) != watch.place.path)
            changeVariables(id, pause, frame) { it.elsewhere(watch) }
          else evaluate(id, pause, frame, watch, expressionJson(watch.expression)) {}
        }
      }
      launch(start = CoroutineStart.UNDISPATCHED) {
        pausedEvaluations.collect { watch ->
          changeVariables(id, pause, frame) { it.evaluatingOnce(watch) }
          evaluating[watch]?.cancel()
          evaluate(watch)
        }
      }
      watchesOf(id).collect { shown ->
        changeVariables(id, pause, frame) { it.watching(shown) }
        (evaluating.keys - shown.toSet()).forEach { evaluating.remove(it)?.cancel() }
        for (watch in shown) {
          if (!watch.paused && watch !in evaluating) evaluate(watch)
        }
      }
    }

  private fun configurationNameOf(id: String) =
    state.value.tabs.firstOrNull { it.id == id }?.configurationName

  private fun changeWatches(id: String, change: (List<DebugWatch>) -> List<DebugWatch>) {
    val name = configurationNameOf(id) ?: return
    val now = change(watches.value[name].orEmpty())
    watches.update { it + (name to now) }
    saveWatches(name, now)
    onVariables(id) { it.watching(inlineWatches.value + now) }
  }

  private fun changeInlineWatches(id: String, change: (List<DebugWatch>) -> List<DebugWatch>) {
    val name = configurationNameOf(id) ?: return
    val now = change(inlineWatches.value)
    inlineWatches.value = now
    saveInlineWatches(now)
    onVariables(id) { it.watching(now + watches.value[name].orEmpty()) }
  }

  /** Changes the list [watch] is in. */
  private fun changeWatchesWith(
    watch: DebugWatch,
    id: String,
    change: (List<DebugWatch>) -> List<DebugWatch>,
  ) = if (watch.place == null) changeWatches(id, change) else changeInlineWatches(id, change)

  /** `XDebuggerWatchesManagerImpl.addInlineWatchExpression`; the new watch is selected. */
  fun addInlineWatch(id: String, expression: RecentExpression, place: WatchPlace) {
    val watch = DebugWatch(expression, place = place)
    changeInlineWatches(id) { it + watch }
    onVariables(id) { it.selecting(watch) }
  }

  /**
   * `InlineWatchInplaceEditor.doOKAction`: [expression] takes the place of the edited watch. An
   * empty one leaves no watch, but one emptied and left ([isLeft]) stays (docs/deviations.md D74).
   */
  fun finishInlineWatch(field: InlineWatchField, expression: RecentExpression, isLeft: Boolean) {
    val isEmpty = expression.text.isBlank()
    if (isEmpty && isLeft) return
    field.replaced?.let { old -> changeInlineWatches(field.id) { it - old } }
    if (!isEmpty) addInlineWatch(field.id, expression, field.place)
  }

  /**
   * `XAddToWatchesFromEditorActionHandler.getTextToEvaluate` without a selection: [onAnswer] gets
   * the expression at [offset] of [document] (a `DocumentId`), whose text is [text]; null for none.
   */
  fun expressionAt(
    id: String,
    document: JsonElement,
    text: String,
    offset: Int,
    onAnswer: (String?) -> Unit,
  ) {
    val frame = pauseOf(id)?.frame ?: return
    launch {
      val info = expressionInfo(frame, document, offset, sideEffects = true)
      onAnswer(info?.let { expressionText(it, text) }?.ifBlank { null })
    }
  }

  /**
   * `XQuickEvaluateHandler.createValueHintAsync`: [onAnswer] gets the value of [selection], or
   * without one of the expression at [offset] of [document] (a `DocumentId`), whose text is [text];
   * null for none. Without [sideEffects] an expression that could change something, e.g. a call, is
   * none. [positionAt] gives an offset's place.
   *
   * shortcut: a debugger that evaluates by place and not by text (`evaluateInDocument`) isn't asked
   * that way, Java's isn't one; do it when such a debugger's tips are wrong.
   */
  fun quickValue(
    id: String,
    document: JsonElement,
    text: String,
    offset: Int,
    selection: IntRange?,
    sideEffects: Boolean,
    positionAt: (offset: Int) -> DebugPosition,
    onAnswer: (QuickValue?) -> Unit,
  ) {
    val frame = pauseOf(id)?.frame ?: return onAnswer(null)
    launch {
      val info =
        if (selection != null) null
        else expressionInfo(frame, document, offset, sideEffects) ?: return@launch onAnswer(null)
      val range = selection ?: info?.let(::expressionRange)?.takeIf { it.last < text.length }
      val expression = if (info != null) expressionText(info, text) else range?.let(text::substring)
      if (range == null || expression.isNullOrBlank()) return@launch onAnswer(null)
      val start = DebugVariables(frame).evaluating(expression)
      val rows = channelFlow {
        rebuilds
          .onSubscription { emit(Unit) }
          .collectLatest {
            val variables = MutableStateFlow(start)
            launch { variables.collect { send(it.rows.getValue(DebugVariables.ROOT)) } }
            evaluateInto(
              frame,
              null,
              expressionJson(expression),
              sourcePositionJson(positionAt(range.first)),
              "EDITOR",
              {},
              { change -> variables.update(change) },
            )
          }
      }
      // Open as soon as it has children (`XDebuggerTreeCreator.createTree`).
      val opened = start.copy(expanded = setOf(DebugVariables.ROOT))
      onAnswer(QuickValue(range, ValueTree(opened, loadOpened = ::loadOpened), rows))
    }
  }

  private suspend fun expressionInfo(
    frame: JsonElement,
    document: JsonElement,
    offset: Int,
    sideEffects: Boolean,
  ): JsonObject? =
    try {
      apis.evaluator.call("expressionInfoAtOffset", frame, document, offset, sideEffects)
        as? JsonObject
    } catch (failure: Exception) {
      currentCoroutineContext().ensureActive()
      log("Debug: no expression at the caret, ${failure::class.simpleName}")
      null
    }

  /** The expression of [value], else the one of [root], whose popup it is in; null for none. */
  fun expressionIn(value: DebugValue, root: DebugValue, onAnswer: (RecentExpression?) -> Unit) {
    launch { onAnswer(expressionOf(value) ?: expressionOf(root)) }
  }

  /**
   * `XDebuggerWatchesManagerImpl.updateInlines`: the text of [path] has changed. [lineOf] tells
   * where a line is now; null removes the watch.
   */
  fun moveInlineWatches(path: String, lineOf: (Int) -> Int?) {
    val before = inlineWatches.value
    val now = before.mapNotNull { watch ->
      val place = checkNotNull(watch.place)
      val line = if (place.path == path) lineOf(place.line) else place.line
      when (line) {
        null -> null
        place.line -> watch
        else ->
          DebugWatch(watch.expression, watch.paused, place = place.copy(line = line)).also { moved
            ->
            state.value.tabs.forEach { tab -> onVariables(tab.id) { it.moved(watch, moved) } }
          }
      }
    }
    if (now == before) return
    inlineWatches.value = now
    saveInlineWatches(now)
  }

  /** The text of the shown frame's file has changed (`XDebuggerInlayUtil`'s inlays go with it). */
  // shortcut: values of another session paused in this file stay; when users pause two in one file.
  fun moveInlineValues(lineOf: (Int) -> Int?) {
    state.value.selectedTab?.let { tab -> onVariables(tab.id) { it.withInlineMoved(lineOf) } }
  }

  fun hasInlineWatches(path: String) = inlineWatches.value.any { it.place?.path == path }

  /**
   * `XWatchesViewImpl.addWatchExpression`: below [above], else below the other watches, and
   * selected.
   */
  /** A watch of [expression], the [index]th one or else the last. */
  fun addWatch(id: String, expression: RecentExpression, index: Int = Int.MAX_VALUE) {
    val watch = DebugWatch(expression)
    changeWatches(id) { it.take(index) + watch + it.drop(index) }
    onVariables(id) { it.selecting(watch) }
  }

  private fun watchRow(id: String, row: Int) =
    variablesOf(id)?.rows?.get(row)?.takeIf { it.watch != null }

  /**
   * `XPauseWatchAction`: a paused watch keeps the value it has until the next pause of the program;
   * a resumed one is evaluated again. Nothing while it is being evaluated. Of several [rows] the
   * watches are resumed when all of them are paused, else those that aren't yet are paused.
   */
  fun pauseWatches(id: String, rows: List<Int>) {
    val values = rows.mapNotNull { watchRow(id, it) }.filter { it.watch?.canBePaused == true }
    val resumes = values.all { it.watch?.paused == true }
    val changed = mutableMapOf<Int, DebugWatch>()
    for (value in values) {
      val watch = checkNotNull(value.watch)
      if (value.waiting || watch.paused != resumes) continue
      val now = DebugWatch(watch.expression, paused = !resumes, place = watch.place)
      changed[value.id] = now
      // The row of a paused watch stays: known before the list changes, no new one comes for it.
      if (now.paused) onVariables(id) { it.pausing(value.id, now) }
      changeWatchesWith(watch, id) { before -> before.map { if (it === watch) now else it } }
    }
    if (!resumes || changed.isEmpty()) return
    // A resumed watch has a new row, which is selected as the old one was.
    onVariables(id) { variables ->
      val selected = rows.mapNotNull { row ->
        val watch = changed[row] ?: return@mapNotNull row
        variables.rows.values.firstOrNull { it.watch === watch }?.id
      }
      variables.selecting(selected.firstOrNull(), selected.drop(1).toSet(), null)
    }
  }

  /** `WatchNodeImpl.EvaluateLink`. */
  fun evaluatePausedWatch(id: String, row: Int) {
    val value = watchRow(id, row)?.takeIf { it.canEvaluateOnce } ?: return
    pausedEvaluations.tryEmit(checkNotNull(value.watch))
  }

  /**
   * `XMoveWatchUp` ([by] -1) and `XMoveWatchDown` (1): the watch swaps places with the next one; an
   * inline watch stays.
   */
  fun moveWatch(id: String, row: Int, by: Int) {
    val watch = watchRow(id, row)?.watch ?: return
    val before = watches.value[configurationNameOf(id) ?: return].orEmpty()
    val index = before.indexOf(watch).takeIf { it >= 0 } ?: return
    val other = before.getOrNull(index + by) ?: return
    changeWatches(id) {
      it.toMutableList().apply {
        this[index] = other
        this[index + by] = watch
      }
    }
  }

  /**
   * `XCopyWatchAction`: a new watch of a value's expression, else of its name; a watch's own is
   * right below it.
   */
  fun duplicateWatches(id: String, rows: List<Int>) {
    val rowsNow = pauseOf(id)?.variables?.rows ?: return
    val before = watches.value[configurationNameOf(id)].orEmpty()
    val (watched, values) = rows.mapNotNull(rowsNow::get).partition { it.watch != null }
    // As in XCopyWatchAction each place is from before the first copy.
    for (watch in watched.mapNotNull { it.watch }) {
      val index = before.indexOf(watch).takeIf { it >= 0 }?.plus(1) ?: Int.MAX_VALUE
      addWatch(id, watch.expression, index)
    }
    launch {
      for (value in values) {
        if (value.container?.jsonObject?.let(::typeOf) != "XValueId") continue
        val expression = expressionOf(value)
        if (expression != null || value.place != DebugValue.Place.RESULT)
          addWatch(id, expression ?: RecentExpression(value.name))
      }
    }
  }

  /** `DebuggerUIUtil.addToWatches`: values dropped on the variables, below the other watches. */
  fun watchValues(id: String, rows: List<Int>, tree: ValueTree? = null) {
    val values = variablesIn(id, tree)?.rows?.let { rows.mapNotNull(it::get) }.orEmpty()
    // One after the other: the answers of several questions come in any order.
    launch {
      for (value in values.filter { it.canBeWatched }) {
        (value.watch?.expression ?: expressionOf(value))?.let { addWatch(id, it) }
      }
    }
  }

  /** Tells [onAnswer] the expression of a row's watch or value; null when there is none. */
  fun withExpression(
    id: String,
    row: Int?,
    tree: ValueTree?,
    onAnswer: (RecentExpression?) -> Unit,
  ) {
    val value =
      variablesIn(id, tree)?.rows?.get(row)?.takeIf { it.canBeWatched } ?: return onAnswer(null)
    value.watch?.let {
      return onAnswer(it.expression)
    }
    launch { onAnswer(expressionOf(value)) }
  }

  /** `XValueNodeImpl.calculateEvaluationExpression`; null when there is none. */
  private suspend fun expressionOf(value: DebugValue): RecentExpression? =
    try {
      (apis.value.call("computeExpression", value.valueId) as JsonElement?)
        ?.let { it as? JsonObject }
        ?.let { recentExpression(it.getValue("expression").jsonPrimitive.content, it) }
    } catch (failure: Exception) {
      currentCoroutineContext().ensureActive()
      log("Debug: a value's expression failed with ${failure::class.simpleName}")
      null
    }

  /**
   * Paste in the variables, with [text] on the clipboard: the watches that Copy Value copied are
   * added below the others (`XWatchTransferable`).
   */
  // shortcut: a watch copied in another window isn't known here; when users ask for it.
  fun pasteWatch(id: String, text: String) {
    copiedWatches?.takeIf { it.first == text }?.second?.forEach { addWatch(id, it) }
  }

  /**
   * Remove Watch (`XWatchesViewImpl.removeWatches`); the watch that takes the first one's place is
   * selected, else the last one.
   */
  fun removeWatches(id: String, rows: List<Int>) {
    val (ordinary, inline) =
      rows.mapNotNull { watchRow(id, it)?.watch }.partition { it.place == null }
    var next: DebugWatch? = null
    for (gone in listOf(inline, ordinary)) {
      changeWatchesWith(gone.firstOrNull() ?: continue, id) { before ->
        val left = before - gone.toSet()
        val first = before.indexOfFirst { it in gone }
        next = left.getOrNull(first) ?: left.lastOrNull() ?: next
        left
      }
    }
    if (inline.isNotEmpty() || ordinary.isNotEmpty()) onVariables(id) { it.selecting(next) }
  }

  /** New Watch: a row for its expression, which [finishWatch] puts there. */
  fun newWatch(id: String) = onVariables(id) { it.addingWatch() }

  fun editWatch(id: String, row: Int) = onVariables(id) { it.editingWatch(row) }

  /** `WatchInplaceEditor.cancelEditing`. */
  fun cancelWatch(id: String, tree: ValueTree? = null) {
    if (tree != null) tree.change { it.notEditing() } else onVariables(id) { it.notEditing() }
  }

  /**
   * `WatchInplaceEditor.doOKAction`: a new watch of [expression] in place of the one edited in
   * [row]; null leaves none. Nothing when [row] isn't being edited any more.
   */
  fun finishWatch(id: String, row: Int, expression: RecentExpression?) {
    val variables = variablesOf(id)?.takeIf { it.editing == row } ?: return
    val edited = variables.rows.getValue(row)
    val place = edited.watch?.place
    val index =
      variables.rows.values.count {
        it.watch != null && it.parent == edited.parent && it.order < edited.order
      }
    val watch = expression?.let { DebugWatch(it, place = place) }
    cancelWatch(id)
    if (watch == null && edited.watch == null) return
    changeWatchesWith(watch ?: checkNotNull(edited.watch), id) { before ->
      val others = before - listOfNotNull(edited.watch).toSet()
      others.take(index) + listOfNotNull(watch) + others.drop(index)
    }
    // A click on another row ended it: that row stays selected.
    onVariables(id) { now ->
      if (now.selected == null || now.selected == row) now.selecting(watch) else now
    }
  }

  /**
   * `SetValueInplaceEditor.show`: the field for [row]'s value, once its text is known; with [tree]
   * the row is in a popup.
   */
  fun editValue(id: String, row: Int, tree: ValueTree? = null) {
    val value = variablesIn(id, tree)?.rows?.get(row)?.takeIf { it.canBeModified } ?: return
    val change = changeIn(id, tree) ?: return
    launch {
      val text = apis.modifier.call("initialValueEditorText", value.valueId) as String?
      change { it.editingValue(row, text) }
    }
  }

  /** Changes [variablesIn] unless the program has gone on since now. */
  private fun changeIn(
    id: String,
    tree: ValueTree?,
  ): (((DebugVariables) -> DebugVariables) -> Unit)? {
    if (tree != null) return tree::change
    val pause = pauseOf(id) ?: return null
    val frame = pause.frame ?: return null
    return { changeVariables(id, pause, frame, it) }
  }

  /**
   * `DebuggerUIUtil.setTreeNodeValue`: gives [row] the value of [expression] (`XExpressionDto`) and
   * asks for all the variables again, also after an error. Nothing when [row] isn't being edited
   * any more.
   */
  fun finishValue(id: String, row: Int, expression: JsonObject, tree: ValueTree? = null) {
    val before = variablesIn(id, tree)?.takeIf { it.editing == row }?.rows?.get(row) ?: return
    val change = changeIn(id, tree) ?: return
    change { it.notEditing() }
    setValue(before, expression, IdeateBundle.message("title.error"), change)
  }

  /** `XDebuggerTextPopup.SetTextValueAction`: the value of the popup [tree] becomes [text]. */
  fun setText(id: String, tree: ValueTree, text: String) {
    val before = tree.variables.value.rows.getValue(DebugVariables.ROOT)
    val expression = before.textExpression(text) ?: return
    val change = changeIn(id, tree) ?: return
    setValue(
      before,
      expressionJson(expression),
      IdeateBundle.message("debug.set.text.failed"),
      change,
    )
  }

  private fun setValue(
    before: DebugValue,
    expression: JsonObject,
    errorTitle: String,
    change: ((DebugVariables) -> DebugVariables) -> Unit,
  ) {
    change { it.modifying(before.id) }
    launch {
      setValue(before.valueId, expression)?.let { error ->
        // The result's row isn't asked for again.
        change { it.with(before) }
        state.update { it.copy(valueError = ValueError(error, errorTitle)) }
      }
      // The backend tells only a new text of a result.
      change { it.modified(before) }
      rebuilds.emit(Unit)
    }
  }

  /** The error, or null when the value was set. */
  private suspend fun setValue(value: JsonObject, expression: JsonObject): String? {
    val failed = IdeateBundle.message("debug.set.value.failed")
    return try {
      val answer = apis.modifier.call("setValue", value, expression) as Deferred<*>
      val result = (answer.await() as JsonElement).jsonObject
      when (val type = typeOf(result)) {
        "Success" -> null
        "ErrorOccurred" -> result.getValue("message").jsonPrimitive.content
        else -> failed.also { unknown("set value answer", type) }
      }
    } catch (failure: Exception) {
      currentCoroutineContext().ensureActive()
      log("Debug: a value could not be set, ${failure::class.simpleName}")
      failed
    }
  }

  fun closeValueError() = state.update { it.copy(valueError = null) }

  fun removeAllWatches(id: String) {
    changeInlineWatches(id) { emptyList() }
    changeWatches(id) { emptyList() }
  }

  /** Evaluates [expression] (`XExpressionDto`) in the current frame (`addExpressionResultNode`). */
  fun evaluate(id: String, expression: JsonObject) {
    if (state.value.selected == id) evaluations.tryEmit(expression)
  }

  /** The Evaluate dialog's result; null without one. */
  private val dialogResult = MutableStateFlow<ValueTree?>(null)

  /**
   * Evaluates [expression] in the current frame, for the Evaluate dialog
   * (`XDebuggerEvaluationDialog.startEvaluation`). What the next one, or [dropDialogResult], takes
   * the place of is still waited for, as it may change the variables, but its answer shows nowhere.
   */
  fun evaluateInDialog(id: String, expression: JsonObject): ValueTree {
    val pause = pauseOf(id)
    val frame = pause?.frame
    val tree =
      ValueTree(
        DebugVariables(frame ?: JsonNull).evaluatingInDialog(),
        loadOpened = ::loadOpened,
      )
    dialogResult.value = tree
    if (frame == null) {
      tree.change { it.evaluationFailed(null, IdeateBundle.message("debug.evaluate.no.frame")) }
      return tree
    }
    val position = pause.position?.let(::sourcePositionJson) ?: JsonNull
    launch {
      val answered = CompletableDeferred<Unit>()
      val evaluation = launch {
        val onEvaluated: () -> Unit = { answered.complete(Unit) }
        evaluateInto(frame, null, expression, position, "DIALOG", onEvaluated, tree::change)
      }
      evaluation.invokeOnCompletion { answered.complete(Unit) }
      answered.await()
      // `evaluationDone`: also after an error, which can come after a change.
      rebuilds.emit(Unit)
      // `EvaluatingExpressionRootNode.rebuild`, not for the dialog's own evaluation.
      val renewal = launch { rebuilds.collect { tree.change(DebugVariables::rebuilt) } }
      dialogResult.first { it !== tree }
      renewal.cancel()
      evaluation.cancel()
    }
    return tree
  }

  fun dropDialogResult() {
    dialogResult.value = null
  }

  /**
   * The value of [watch]'s row, or without one of the result's; [onEvaluated]: the expression may
   * have changed the variables.
   */
  private suspend fun evaluate(
    id: String,
    pause: DebugPause,
    frame: JsonElement,
    watch: DebugWatch?,
    expression: JsonObject,
    onEvaluated: () -> Unit,
  ) {
    val stoppedAt = pauseOf(id)?.position
    val origin =
      when {
        watch == null -> "INLINE"
        watch.place != null -> "INLINE_WATCH"
        else -> "WATCH"
      }
    val position = stoppedAt?.let(::sourcePositionJson) ?: JsonNull
    evaluateInto(frame, watch, expression, position, origin, onEvaluated) { change ->
      changeVariables(id, pause, frame) {
        val changed = change(it)
        if (watch == null || stoppedAt == null) changed
        else changed.showingInline(watch, stoppedAt.fileId)
      }
    }
  }

  /** [origin] is an `XEvaluationOrigin`; [change] changes the variables with the row. */
  private suspend fun evaluateInto(
    frame: JsonElement,
    watch: DebugWatch?,
    expression: JsonObject,
    position: JsonElement,
    origin: String,
    onEvaluated: () -> Unit,
    change: ((DebugVariables) -> DebugVariables) -> Unit,
  ) = coroutineScope {
    val answer =
      try {
        (apis.evaluator.call(
            "evaluateXExpression",
            frame,
            expression,
            position,
            JsonPrimitive(origin),
          ) as Deferred<*>)
          .await() as JsonWithFlows
      } catch (failure: Exception) {
        ensureActive()
        log("Debug: an evaluation failed with ${failure::class.simpleName}")
        change { it.evaluationFailed(watch, IdeateBundle.message("debug.evaluation.failed")) }
        return@coroutineScope
      }
    val result = answer.json.jsonObject
    fun error(key: String) = result.getValue(key).jsonPrimitive.content
    when (val type = typeOf(result)) {
      "Evaluated" -> {
        val value = result.getValue("xValue").jsonObject
        val dto = value.getValue("value").jsonObject
        val valueId = dto.getValue("id")
        val shown = value.getValue("presentationData").jsonObject
        change { it.evaluated(watch, valueId) }
        onEvaluated()
        launch { askMore(answer, dto, change) }
        launch {
          answer.flow(shown["fullValueEvaluator"])?.collect { full ->
            change { it.withFullValue(valueId, full.json) }
          }
        }
        if (watch == null)
          launch {
            answer.flow(dto["textProvider"])?.collect { text ->
              change { it.resultText(text.json) }
            }
          }
        answer.flow(shown["presentation"])?.collect { presentation ->
          change { it.presented(valueId, presentation.json) }
        }
      }
      "EvaluationError" -> change { it.evaluationFailed(watch, error("errorMessage")) }
      "InvalidExpression" ->
        change {
          // An inline watch has XEvaluationCallbackBase's answer for it, which is an error's.
          if (watch == null || watch.place != null) it.evaluationFailed(watch, error("error"))
          else it.invalidWatch(watch, error("error"))
        }
      else -> {
        unknown("evaluation", type)
        change { it.evaluationFailed(watch, IdeateBundle.message("debug.evaluation.failed")) }
      }
    }
  }

  /**
   * `XDebugSessionApi.createDocument` for an expression's field, with [expression]
   * (`XExpressionDto`) in it, without a [position] while the program runs; [onReply] gets the
   * `XExpressionDocumentDto`, or null when there is none.
   */
  fun createDocument(
    id: String,
    frontendDocumentId: String,
    expression: JsonObject,
    position: DebugPosition?,
    mode: EvaluationMode = EvaluationMode.EXPRESSION,
    onReply: (JsonWithFlows?) -> Unit,
  ) {
    val session = handles.value[id] ?: return onReply(null)
    launch {
      onReply(
        try {
          apis.session.call(
            "createDocument",
            buildJsonObject { put("uid", frontendDocumentId) },
            session.sessionId,
            expression,
            position?.let(::sourcePositionJson) ?: JsonNull,
            JsonPrimitive(mode.name),
          ) as JsonWithFlows?
        } catch (failure: Exception) {
          ensureActive()
          log("Debug: no document for an expression, ${failure::class.simpleName}")
          null
        },
      )
    }
  }

  /** `FrontendXValueContainer.computeChildren`. The stream stays open: values can change. */
  private suspend fun loadChildren(
    parent: Int?,
    container: JsonElement,
    change: ((DebugVariables) -> DebugVariables) -> Unit,
  ) = coroutineScope {
    try {
      (apis.value.call("computeChildren", container) as Flow<*>).collect { message ->
        val event = message as JsonWithFlows
        change {
          it.with(parent, event)
            ?: it.also { unknown("value event", typeOf(event.json.jsonObject)) }
        }
        listOf("topValues", "children")
          .flatMap { event.json.jsonObject[it]?.jsonArray.orEmpty() }
          .forEach { launch { askMore(event, it.jsonObject, change) } }
      }
    } catch (failure: Exception) {
      if (failure is CancellationException) throw failure
      log("Debug: a value's children failed with ${failure::class.simpleName}")
      change { it.failed(parent) }
    }
  }

  /** What comes later of the value [dto] (`XValueDto`) in [message]. */
  private suspend fun askMore(
    message: JsonWithFlows,
    dto: JsonObject,
    change: ((DebugVariables) -> DebugVariables) -> Unit,
  ) = coroutineScope {
    fun follow(
      key: String,
      answers: Flow<JsonWithFlows>?,
      set: DebugValue.(JsonElement) -> DebugValue,
    ) = launch {
      try {
        answers?.collect { answer ->
          change { variables -> variables.with(dto.getValue("id")) { it.set(answer.json) } }
        }
      } catch (failure: Exception) {
        if (failure is CancellationException) throw failure
        log("Debug: $key of a value is unknown, ${failure::class.simpleName}")
      }
    }
    fun ask(key: String, set: DebugValue.(JsonElement) -> DebugValue) =
      follow(key, message.flow(dto[key])?.take(1), set)
    if (dto["canNavigateToSource"]?.jsonPrimitive?.boolean == true)
      change { variables -> variables.with(dto.getValue("id")) { it.copy(hasSource = true) } }
    ask("canNavigateToTypeSource") { copy(hasTypeSource = it.jsonPrimitive.boolean) }
    ask("pinToTopData") { copy(pin = (it as? JsonObject)?.let(::pinData)) }
    ask("canMarkValue") { copy(canBeMarked = it.jsonPrimitive.boolean) }
    follow("valueMark", message.flow(dto["valueMark"])) { marker ->
      val fields = marker as? JsonObject
      copy(
        mark =
          fields?.let {
            ValueMark(it.getValue("text").jsonPrimitive.content, colorRef(it["colorId"]))
          },
      )
    }
    ask("canBeModified") { copy(canBeModified = it.jsonPrimitive.boolean) }
    val descriptor =
      message.flow(dto["descriptor"])?.take(1)?.onEach { answer ->
        // `JavaValueDescriptorState`; another debugger's descriptor has neither.
        val fields = answer.json.jsonObject
        follow("rendererFlow", answer.flow(fields["rendererFlow"])) {
          copy(renderer = javaRenderer(it))
        }
        follow("applicableRenderersFlow", answer.flow(fields["applicableRenderersFlow"])) {
          copy(renderers = it.jsonArray.mapNotNull(::javaRenderer))
        }
      }
    follow("descriptor", descriptor) {
      val fields = it.jsonObject
      copy(
        kind = fields.getValue("kind").jsonPrimitive.content,
        isString = fields["isString"]?.jsonPrimitive?.boolean == true,
        javaObject =
          (fields["objectReferenceInfo"] as? JsonObject)?.let { info ->
            JavaObject(
              info.getValue("typeName").jsonPrimitive.content,
              info.getValue("canGetInstanceInfo").jsonPrimitive.boolean,
            )
          },
      )
    }
  }

  private fun pinData(dto: JsonObject): PinData {
    fun text(key: String) = dto[key]?.jsonPrimitive?.contentOrNull
    return PinData(
      dto.getValue("canBePinned").jsonPrimitive.boolean,
      text("tag"),
      dto["pinned"]?.jsonPrimitive?.booleanOrNull,
      text("customMemberName"),
      text("customParentTag"),
    )
  }

  private fun javaRenderer(dto: JsonElement) =
    (dto as? JsonObject)?.let {
      JavaRenderer(it.getValue("id"), it.getValue("name").jsonPrimitive.content)
    }

  /**
   * `XJumpToSourceAction`, and `XJumpToTypeSourceAction` with [type]: the backend opens the file.
   */
  fun jumpToSource(id: String, row: Int, type: Boolean, tree: ValueTree? = null) {
    val value = variablesIn(id, tree)?.rows?.get(row) ?: return
    if (!(if (type) value.hasTypeSource else value.hasSource)) return
    launch {
      try {
        val method = if (type) "navigateToXValueType" else "navigateToXValue"
        (apis.navigation.call(method, value.valueId) as Deferred<*>).await()
      } catch (failure: Exception) {
        currentCoroutineContext().ensureActive()
        log("Debug: a value's source didn't open, ${failure::class.simpleName}")
      }
    }
  }

  /** `CreateRendererAction`: the backend opens its Java Type Renderers dialog. */
  fun createRenderer(id: String, row: Int, tree: ValueTree?) {
    val value = variablesIn(id, tree)?.rows?.get(row) ?: return
    askJava { javaActions.call("showCreateRendererDialog", value.valueId) }
  }

  /** `ShowInstancesByClassAction`: the backend lists the objects of the value's class. */
  fun showInstances(id: String, row: Int, tree: ValueTree?) {
    val value = variablesIn(id, tree)?.rows?.get(row) ?: return
    askJava { javaActions.call("showInstancesDialog", value.valueId) }
  }

  /** `CalculateRetainedSizeAction`: the backend works it out in a dialog of its own. */
  fun calculateRetainedSize(id: String, row: Int, tree: ValueTree?) {
    val value = variablesIn(id, tree)?.rows?.get(row) ?: return
    askJava { javaActions.call("showCalculateRetainedSizeDialog", value.valueId, value.name) }
  }

  /** `CustomizeContextViewAction`: the backend opens its settings for Java's data views. */
  fun customizeDataViews() = askJava { javaActions.call("showCustomizeDataViewsDialog", projectId) }

  /** `MuteRenderersAction`; the mark in the menu changes once the backend says so. */
  fun muteRenderers(id: String, muted: Boolean) =
    onSession(id) { apis.javaSession.call("muteRenderers", it.sessionId, muted) }

  private fun askJava(call: suspend DebugApis.() -> Unit) {
    launch {
      try {
        apis.call()
      } catch (failure: Exception) {
        currentCoroutineContext().ensureActive()
        log("Debug: a dialog of Java's debugger failed, ${failure::class.simpleName}")
      }
    }
  }

  /**
   * `XMarkObjectActionHandler`: takes the mark away, or asks for its label. The backend tells every
   * value of the same object.
   */
  fun markObject(id: String, row: Int, tree: ValueTree? = null) {
    val value = variablesIn(id, tree)?.rows?.get(row)?.takeIf { it.canBeMarked } ?: return
    if (value.mark != null) launch { apis.markup.call("unmarkValue", value.valueId) }
    else state.update { it.copy(objectToMark = ObjectToMark(value.valueId, value.name)) }
  }

  /** Ends the dialog; a null or empty [label] marks nothing. */
  fun answerMark(label: String?) {
    val target = state.getAndUpdate { it.copy(objectToMark = null) }.objectToMark ?: return
    if (label.isNullOrEmpty()) return
    val marker = buildJsonObject {
      put("text", label)
      // The backend takes red then. shortcut: always red; the colour chooser is issue 1004.
      put("colorId", JsonNull)
      put("tooltipText", JsonNull)
    }
    launch { apis.markup.call("markValue", target.valueId, marker) }
  }

  /** `ViewAsGroup.setRendererForNodes`: shows a Java value with [renderer], or null for Auto. */
  fun setRenderer(
    id: String,
    rows: List<Int>,
    renderer: JavaRenderer?,
    tree: ValueTree? = null,
  ) {
    val values = variablesIn(id, tree)?.rows?.let { rows.mapNotNull(it::get) }.orEmpty()
    if (values.isEmpty()) return
    val change = changeIn(id, tree) ?: return
    launch {
      try {
        apis.javaSession.call("setRenderer", renderer?.id, JsonArray(values.map { it.valueId }))
        change { values.fold(it) { now, value -> now.renewing(value.container) } }
      } catch (failure: Exception) {
        currentCoroutineContext().ensureActive()
        log("Debug: a renderer wasn't set, ${failure::class.simpleName}")
      }
    }
  }

  private fun onVariables(id: String, change: (DebugVariables) -> DebugVariables) {
    val pause = pauseOf(id)
    if (pause != null) return changeVariables(id, pause, pause.frame ?: return, change)
    state.update {
      it.changing(id) { tab ->
        if (tab.pause != null) tab else tab.copy(withoutFrame = change(tab.withoutFrame))
      }
    }
  }

  /** Opens or closes a row of the variables. */
  fun toggleValue(id: String, row: Int) = onVariables(id) { it.toggled(row) }

  fun selectValue(id: String, row: Int) = onVariables(id) { it.selecting(row) }

  fun selectValues(id: String, tree: ProjectTree) =
    onVariables(id) { it.selecting(tree.selected, tree.alsoSelected, tree.anchor) }

  /** A double click on "more items": the next ones come, with "Collecting data…" until then. */
  fun moreValues(id: String, row: Int) {
    val value = pauseOf(id)?.variables?.rows?.get(row) ?: return
    val more = value.more ?: return
    onVariables(id) { it.loading(value.parent) }
    more()
  }

  /**
   * The whole text of a value (`FrontendXFullValueEvaluator.startEvaluation`); the backend may send
   * it more than once.
   */
  fun fullText(value: FullValue): Flow<FullText> = flow {
    emitAll(apis.value.call("evaluateFullValue", value.id) as Flow<*>)
  }
    .mapNotNull { answer ->
      val result = (answer as JsonElement).jsonObject
      fun text(key: String) = result.getValue(key).jsonPrimitive.content
      when (typeOf(result)) {
        "Evaluated" -> FullText(text("fullValue"))
        "EvaluationError" -> FullText(text("errorMessage"), failed = true)
        else -> null.also { unknown("full value", typeOf(result)) }
      }
    }
    .catch { failure ->
      log("Debug: a full value failed with ${failure::class.simpleName}")
      emit(FullText(IdeateBundle.message("debug.full.value.failed"), failed = true))
    }

  /**
   * What Copy Value copies (`AbstractXFetchValueAction`), also the backend's words for a failure;
   * null when the row has no value yet.
   */
  suspend fun textToCopy(id: String, rows: List<Int>, tree: ValueTree? = null): String? {
    val all = variablesIn(id, tree)?.rows ?: return null
    val values = rows.mapNotNull(all::get)
    val text = textOf(rows, all)
    if (text != null) copiedWatches = text to values.mapNotNull { it.watch?.expression }
    return text
  }

  /** `ViewTextActionBase`: a dialog with the text that Copy Value copies; only a String changes. */
  fun viewText(id: String, rows: List<Int>, tree: ValueTree? = null) {
    val all = variablesIn(id, tree)?.rows ?: return
    val change = changeIn(id, tree) ?: return
    val value = rows.singleOrNull()?.let(all::get)?.takeIf { it.isString && it.canBeModified }
    launch {
      val text = textOf(rows, all) ?: return@launch
      val set = value?.let { before ->
        { changed: String ->
          val expression = expressionJson(javaStringLiteral(changed))
          setValue(before, expression, IdeateBundle.message("title.error"), change)
        }
      }
      open(ViewedText(text, set))
    }
  }

  /** Gives [use] what Copy Value would copy; nothing for a row without a value yet. */
  fun withText(id: String, rows: List<Int>, tree: ValueTree?, use: (String) -> Unit) {
    val all = variablesIn(id, tree)?.rows ?: return
    launch { textOf(rows, all)?.let(use) }
  }

  private fun open(window: ValueWindow) = state.update {
    it.copy(valueWindows = it.valueWindows + window)
  }

  /** Closes [window]; a [text] that is not null becomes the value of a [ViewedText]. */
  fun closeValueWindow(window: ValueWindow, text: String? = null) {
    val before = state.getAndUpdate { it.copy(valueWindows = it.valueWindows - window) }
    if (text != null && window in before.valueWindows) (window as ViewedText).set?.invoke(text)
  }

  /** `XInspectAction`: a window with the value of [row], also for one that has a window already. */
  fun inspect(id: String, row: Int, source: ValueTree? = null) {
    val value = variablesIn(id, source)?.rows?.get(row) ?: return
    open(InspectedValue(id, value.name, inspectedTree(id, row, source) ?: return))
  }

  /**
   * `XDebuggerTreeCreator.createTree` for [row] of the variables, or of [source]. It is asked for
   * again when a value was changed, and at each later pause (`XInspectDialog`'s `sessionPaused`).
   * The backend forgets a pause's values when the program goes on, so the value's expression is
   * evaluated again then. Without an answer the tree stays as it was, and is [ValueTree.past].
   */
  fun inspectedTree(id: String, row: Int, source: ValueTree? = null): ValueTree? {
    val variables = variablesIn(id, source) ?: return null
    val value = variables.rows[row]?.takeIf { it.canBeWatched && it.container != null }
    val pause = pauseOf(id)
    if (value == null || pause == null) return null
    val path = variables.path(value)
    val sources = source?.variables ?: state.mapNotNull { pauseOf(id)?.variables }
    val root =
      sources
        .filter { it.frame == variables.frame }
        .distinctUntilChangedBy { it.rows }
        .mapNotNull { now -> now.rows.values.firstOrNull { now.path(it) == path } }
        .distinctUntilChanged()
    // A typed expression could change something each time, e.g. `counter.incrementAndGet()`.
    val isOfTyped = source?.isOfTyped == true || variables.isOfTyped(value)
    val expression = CompletableDeferred<RecentExpression?>()
    // Now: later the backend doesn't know the value.
    launch {
      expression.complete(
        if (isOfTyped) null else expressionOf(value)?.takeUnless { CALL in it.text },
      )
    }
    return ValueTree(
      DebugVariables.ofValue(variables.frame, value),
      root,
      { renewInspected(it, id, pause, value, expression) },
      isOfTyped,
      ::loadOpened,
    )
  }

  /** Keeps [tree] with [value] of the pause [opened] up to date. */
  private suspend fun renewInspected(
    tree: ValueTree,
    id: String,
    opened: DebugPause,
    value: DebugValue,
    expression: Deferred<RecentExpression?>,
  ) =
    state
      .map { pauseOf(id)?.context }
      .distinctUntilChanged()
      .collectLatest { context ->
        if (context == opened.context)
          return@collectLatest rebuilds.collect { tree.change(DebugVariables::rebuilt) }
        coroutineScope {
          // Most steps are over sooner: the tree doesn't flicker then.
          val fading = launch {
            delay(PAST_DELAY_MS)
            tree.setPast(true)
          }
          if (context == null) return@coroutineScope
          val pauses =
            state.mapNotNull { pauseOf(id) }.filter { it.context == context && it.frame != null }
          // The frames aren't loaded while the Debug window is closed.
          val pause =
            withTimeoutOrNull(PAST_DELAY_MS) { pauses.first { !it.framesLoading } }
              ?: pauses.first()
          val again =
            expression.await()?.takeIf { opened.isInSameCall(pause) } ?: return@coroutineScope
          rebuilds
            .onSubscription { emit(Unit) }
            .collectLatest {
              evaluateAgain(pause, value, again) { row ->
                fading.cancel()
                if (row.container != null)
                  tree.change { it.copy(frame = checkNotNull(pause.frame)).withRoot(row) }
                tree.setPast(row.container == null)
              }
            }
        }
      }

  /** Tells [onRow] the row of [value], as [expression] gives it in [pause]. */
  private suspend fun evaluateAgain(
    pause: DebugPause,
    value: DebugValue,
    expression: RecentExpression,
    onRow: (DebugValue) -> Unit,
  ) = coroutineScope {
    val frame = checkNotNull(pause.frame)
    val variables = MutableStateFlow(DebugVariables.evaluatingAgain(frame, value))
    launch {
      variables
        .map { it.rows.getValue(DebugVariables.ROOT) }
        .distinctUntilChanged()
        .filter { !it.waiting }
        // It is still the variable, not a result.
        .collect {
          onRow(it.copy(place = value.place, watch = value.watch, iconPath = value.iconPath))
        }
    }
    evaluateInto(
      frame,
      null,
      expressionJson(expression),
      pause.position?.let(::sourcePositionJson) ?: JsonNull,
      "WATCH",
      {},
      { change -> variables.update(change) },
    )
  }

  private suspend fun textOf(rows: List<Int>, all: Map<Int, DebugValue>): String? {
    val values = rows.mapNotNull(all::get)
    return if (values.size > 1) textOf(values, all) else values.singleOrNull()?.let { textOf(it) }
  }

  /** `ValueCollector.finish`: a line for each row as it shows, those inside another indented. */
  private fun textOf(values: List<DebugValue>, all: Map<Int, DebugValue>): String {
    val depths = values.map { value ->
      generateSequence(value) { row -> row.parent?.let(all::get) }.count()
    }
    return values.zip(depths).joinToString("\n") { (value, depth) ->
      " ".repeat(depth - depths.min()) + value.text.joinToString("") { it.text }
    }
  }

  private suspend fun textOf(value: DebugValue): String? {
    val full = value.fullValue?.takeIf { it.popup }
    return if (full == null) value.raw else value.raw?.let { fullText(full).firstOrNull()?.text }
  }

  /** Tells whether the Threads & Variables view shows. */
  fun watch(shown: Boolean) {
    watching.value = shown
  }

  /** Tells whether an editor shows the paused line's file. */
  fun showInline(shown: Boolean) {
    showingInline.value = shown
  }

  /** Tells whether the thread box is open. */
  fun chooseThread(open: Boolean) {
    choosingThread.value = open
  }

  fun show(id: String, view: DebugView) = state.update {
    it.changing(id) { tab -> tab.copy(view = view) }
  }

  /** The thread box's choice: its frames show and its first one becomes the current one. */
  fun selectThread(id: String, thread: DebugThread) {
    val pause = pauseOf(id) ?: return
    if (thread.id == pause.thread?.id) return
    change(id, pause) {
      it.copy(
        thread = thread,
        frame = null,
        frameSameAs = null,
        frames = emptyList(),
        framesLoading = true,
      )
    }
  }

  /** A click on a frame: it becomes the session's current one, here at once. */
  fun selectFrame(id: String, frameId: JsonElement) {
    val pause = pauseOf(id) ?: return
    val thread = pause.thread ?: return
    val index = pause.frames.indexOfFirst { it.id == frameId }
    if (index < 0) return
    change(id, pause) {
      it.copy(
        frame = frameId,
        frameSameAs = pause.frames[index].sameAs,
        position = pause.frames[index].position,
        isTopFrame = index == 0,
        chosen = it.chosen + 1,
      )
    }
    onSession(id) {
      apis.session.call(
        "setCurrentStackFrame",
        it.sessionId,
        pause.context,
        thread.id,
        frameId,
        index == 0,
      )
    }
  }

  /**
   * `ShowExecutionPointAction`: the thread's top frame becomes the current one, and its line shows
   * again. Without frames (the Debug window hasn't asked for them) the current one is the top one.
   */
  fun showExecutionPoint(id: String) {
    val pause = pauseOf(id) ?: return
    val top = pause.frames.firstOrNull()
    if (top != null) selectFrame(id, top.id)
    else change(id, pause) { it.copy(chosen = it.chosen + 1) }
  }

  /** `XDebuggerPinToTopAction`: pins [member], or takes its pin away. */
  fun togglePinned(member: PinnedMember) {
    val pinned =
      state
        .updateAndGet {
          it.copy(pinned = if (member in it.pinned) it.pinned - member else it.pinned + member)
        }
        .pinned
    savePinned(pinned)
  }

  /** The thread box's filter: every frame list is asked for again. */
  fun showLibraryFrames(show: Boolean) = state.update { it.copy(libraryFrames = show) }

  /** `FrontendDropFrameHandler.canBeDropped`: asks once for a frame the backend was unsure of. */
  fun askCanDrop(id: String, frameId: JsonElement) {
    val pause = pauseOf(id) ?: return
    if (pause.frames.none { it.id == frameId && it.canDrop == null }) return
    fun answer(canDrop: Boolean) =
      change(id, pause) { now ->
        now.copy(
          frames = now.frames.map { if (it.id == frameId) it.copy(canDrop = canDrop) else it },
        )
      }
    answer(false)
    onSession(id) { answer(apis.stack.call("canDrop", it.sessionId, frameId) as Boolean) }
  }

  /** Reset Frame: the program goes back to before the frame's call. */
  fun dropFrame(id: String, frameId: JsonElement) {
    if (pauseOf(id)?.frames?.none { it.id == frameId && it.canDrop == true } != false) return
    onSession(id) { apis.stack.call("dropFrame", it.sessionId, frameId) }
  }

  fun stepOver(id: String, ignoreBreakpoints: Boolean = false) =
    onSession(id) { apis.session.call("stepOver", it.sessionId, ignoreBreakpoints) }

  fun runToPosition(id: String, position: DebugPosition, ignoreBreakpoints: Boolean) =
    onSession(id) {
      apis.session.call(
        "runToPosition",
        it.sessionId,
        sourcePositionJson(position),
        ignoreBreakpoints,
      )
    }

  fun stepInto(id: String) = onSession(id) { apis.session.call("stepInto", it.sessionId) }

  /** `ForceStepIntoAction`: also into methods that the stepping filters pass over. */
  fun forceStepInto(id: String) = onSession(id) { apis.session.call("forceStepInto", it.sessionId) }

  /**
   * `XDebuggerSmartStepIntoHandler.perform`: asks for the calls of the paused line. One is stepped
   * into at once, of more the user chooses one; the action again takes the chosen one. Without an
   * answer, or when the line's file isn't in front ([isShown]), it is Step Into.
   */
  fun smartStepInto(id: String, isShown: (path: String?) -> Boolean) =
    onSession(id) { session ->
      val pause = pauseOf(id) ?: return@onSession
      if (pause.smartStep != null) return@onSession stepIntoTarget(id, pause.smartStep.chosen)
      val targets =
        if (!isShown(pause.top?.let { pathOf(it) })) null
        else
          try {
            SmartStep.targets(
              apis.session.call("computeSmartStepTargets", session.sessionId) as JsonElement?,
            )
          } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            log("Debug: no targets for Smart Step Into: ${failure::class.simpleName}")
            null
          }
      // The program went on meanwhile: the answer is for a line it has left.
      if (pauseOf(id)?.context != pause.context) return@onSession
      when (targets?.size) {
        null -> apis.session.call("stepInto", session.sessionId)
        0 -> apis.session.call("smartStepIntoEmpty", session.sessionId)
        1 -> apis.session.call("smartStepInto", targets.single().id)
        else -> change(id, pause) { it.copy(smartStep = SmartStep.of(targets)) }
      }
    }

  /** Changes the open choice of Smart Step Into; null closes it. */
  fun chooseSmartStep(id: String, choose: (SmartStep) -> SmartStep?) = state.update { debug ->
    debug.changing(id) { tab ->
      tab.copy(pause = tab.pause?.copy(smartStep = tab.pause.smartStep?.let(choose)))
    }
  }

  /** `SmartStepData.stepInto`: the choice closes and the program goes into target [index]. */
  fun stepIntoTarget(id: String, index: Int) {
    val target = pauseOf(id)?.smartStep?.targets?.getOrNull(index) ?: return
    chooseSmartStep(id) { null }
    onSession(id) { apis.session.call("smartStepInto", target.id) }
  }

  fun stepOut(id: String) = onSession(id) { apis.session.call("stepOut", it.sessionId) }

  /** Pin Tab: the next run leaves tab [id] alone. Only the client knows of it, as in IntelliJ. */
  fun pin(id: String, pinned: Boolean) = state.update { debug ->
    debug.changing(id) { it.copy(pinned = pinned) }
  }

  fun select(id: String) {
    if (state.value.selected == id) return
    state.update { it.copy(selected = id) }
    tellSelected(id)
  }

  private fun tellSelected(id: String) =
    onSession(id) { apis.manager.call("sessionTabSelected", projectId, it.sessionId) }

  fun resume(id: String) = onSession(id) { apis.session.call("resume", it.sessionId) }

  fun pause(id: String) = onSession(id) { apis.session.call("pause", it.sessionId) }

  /** `FakeRerunAction`: the backend stops the program if it still runs, and starts it again. */
  fun rerun(id: String) = onSession(id) { it.restart?.send(Unit) }

  /** `XDebuggerMuteBreakpointsHandler`; the button changes once the backend says so. */
  fun muteBreakpoints(id: String, muted: Boolean) =
    onSession(id) { session ->
      session.dataId?.let { apis.session.call("muteBreakpoints", it, muted) }
    }

  /** Stop: `destroyProcess`; pressed again while the program still runs, `killProcess`. */
  fun stop(id: String) =
    onSession(id) { session ->
      val process = session.process ?: return@onSession log("Debug: no process to stop")
      val before = state.getAndUpdate { it.changing(id) { tab -> tab.copy(stopping = true) } }
      val again = before.tabs.any { it.id == id && it.stopping }
      apis.process.call(if (again && session.canKill) "killProcess" else "destroyProcess", process)
    }

  /**
   * The tab's close button (`RunContentManagerImpl.CloseListener.closeQuery`): a stopped session's
   * tab closes; a running one asks first unless [close] says what to do.
   */
  fun close(id: String, close: ProcessClose) {
    val tab = state.value.tabs.firstOrNull { it.id == id } ?: return
    when {
      tab.stopped -> remove(id)
      close == ProcessClose.ASK -> state.update { it.copy(closing = id) }
      else -> {
        // The tab goes when the program has ended, as IntelliJ waits for it (WaitForProcessTask).
        if (close == ProcessClose.TERMINATE) stop(id)
        else
          onSession(id) { session ->
            session.process?.let { apis.process.call("detachProcess", it) }
          }
        state.update { it.copy(closing = null) }
        closeWhenStopped(id)
      }
    }
  }

  fun cancelClose() = state.update { it.copy(closing = null) }

  private fun closeWhenStopped(id: String) = whenStopped(id) { remove(id) }

  fun whenStopped(id: String, action: () -> Unit) = launch {
    state.first { current -> current.tabs.none { it.id == id && !it.stopped } }
    action()
  }

  private fun remove(id: String) {
    val before = state.getAndUpdate { it.removing(id) }
    if (before.selected == id) state.value.selected?.let(::tellSelected)
    forget(id)
  }

  /** `sessionTabClosed`: the backend drops the run's content, with its console. */
  private fun forget(id: String) {
    val session = handles.getAndUpdate { it - id }[id] ?: return
    session.following.cancel()
    session.descriptorId?.let { launch { apis.manager.call("sessionTabClosed", it) } }
  }

  private fun onSession(id: String, action: suspend (Handles) -> Unit) {
    val session = handles.value[id] ?: return
    launch { action(session) }
  }

  /** A failed call ends only itself. Its message can quote the program's values: not logged. */
  private fun launch(
    start: CoroutineStart = CoroutineStart.DEFAULT,
    block: suspend CoroutineScope.() -> Unit,
  ): Job =
    scope.launch(start = start) {
      try {
        block()
      } catch (failure: Exception) {
        if (failure is CancellationException) throw failure
        log("Debug: a call failed with ${failure::class.simpleName}")
      }
    }
}

/** `…XDebuggerSessionEvent.SessionPaused` → `SessionPaused`. */
/**
 * `XDebuggerEvaluateActionHandler.getExpressionText`: an `ExpressionInfo`'s own text, else what it
 * covers of the document's [text], e.g. `{"textRange":{"first":8,"second":13},…}`.
 */
internal fun expressionText(info: JsonObject, text: String): String? {
  (info["expressionText"] as? JsonPrimitive)?.contentOrNull?.let {
    return it
  }
  val range = info.getValue("textRange").jsonObject
  val start = range.getValue("first").jsonPrimitive.int
  val end = range.getValue("second").jsonPrimitive.int
  // The backend's text may be a few keys behind.
  return if (start in 0..end && end <= text.length) text.substring(start, end) else null
}

/** What an `ExpressionInfo` covers of the text; null for nothing. */
private fun expressionRange(info: JsonObject): IntRange? {
  val range = info.getValue("textRange").jsonObject
  fun end(name: String) = range.getValue(name).jsonPrimitive.int
  return (end("first") until end("second")).takeIf { !it.isEmpty() && it.first >= 0 }
}

internal fun typeOf(message: JsonObject) =
  message["type"]?.jsonPrimitive?.content?.substringAfterLast('.')

/** The tab with an `XDebugSessionState`. A session stopped while paused still says `isPaused`. */
private fun DebugTab.with(sessionState: JsonObject): DebugTab {
  fun flag(name: String) = sessionState.getValue(name).jsonPrimitive.boolean
  val wasStopped = stopped
  val stopped = wasStopped || flag("isStopped")
  val paused = !stopped && flag("isPaused")
  return copy(
    stopped = stopped,
    paused = paused,
    pause = pause.takeIf { paused },
    // LAYOUT_VIEW_FINISH_CONDITION: the console comes up when the program has ended.
    view = if (stopped && !wasStopped) DebugView.CONSOLE else view,
    canStepOver = flag("isStepOverActionAllowed"),
    canStepOut = flag("isStepOutActionAllowed"),
    canRunToCursor = flag("isRunToCursorActionAllowed"),
    canForceStepInto = flag("isForceStepIntoActionAllowed"),
    canPause = flag("isPauseActionSupported"),
    stopping = stopping && !stopped,
  )
}

/** `debugger.tree.states.depth`. */
private const val MOST_MEMORIES = 100

/**
 * A method call in an expression, e.g. `list.get(0)`, but not a cast, e.g. `((Point)value).x`: it
 * could change the program.
 *
 * shortcut: Java's calls only; Kotlin's `run { }` and operators aren't found. Upgrade when a
 * backend gives such an expression for a row.
 */
private val CALL = Regex("""[\p{L}\p{N}_$>\]]\s*\(""")

/**
 * Whether [later] stands in the same method, thread and depth of the stack: the same name elsewhere
 * is another variable. What isn't known yet counts as the same.
 */
private fun DebugPause.isInSameCall(later: DebugPause): Boolean {
  // e.g. `"main"@1 in group "main": RUNNING`
  fun DebugPause.threadName() = thread?.name?.substringBeforeLast(": ")
  fun DebugPause.depth() =
    frames
      .indexOfFirst { it.id == frame }
      .takeIf { it >= 0 && !framesLoading }
      ?.let {
        frames.size - it
      }
  val depth = depth()
  val laterDepth = later.depth()
  return (frameSameAs == null || frameSameAs == later.frameSameAs) &&
    threadName() == later.threadName() &&
    (depth == null || laterDepth == null || depth == laterDepth)
}

/** How long a value of an earlier pause looks current: longer than most steps take. */
internal const val PAST_DELAY_MS = 500L

/** The tab with [variables] at [pause], and what is to be remembered of them. */
private fun DebugTab.with(pause: DebugPause, variables: DebugVariables): DebugTab {
  val same = pause.frameSameAs
  return copy(
    pause = pause.copy(variables = variables),
    memories =
      if (same == null) memories
      else
        (memories - same + (same to variables.memory)).let {
          if (it.size > MOST_MEMORIES) it - it.keys.first() else it
        },
  )
}

/** The tab at a pause's `SuspendData`. */
private fun DebugTab.atPause(suspended: JsonObject): DebugTab {
  val context = suspended["suspendContextDto"] as? JsonObject ?: return this
  val frame = (suspended["stackFrame"] as? JsonObject)?.let(::frameOf)
  return copy(
    pause =
      DebugPause(
        context.getValue("id"),
        (suspended["executionStack"] as? JsonObject)?.let(::threadOf),
        frame?.id,
        frame?.position ?: positionOf(suspended["topSourcePositionDto"]),
        frameSameAs = frame?.sameAs,
        top = positionOf(suspended["topSourcePositionDto"]),
      ),
  )
}

/** Any news of the session closes Smart Step Into's choice (`XDebugSessionListener`). */
private fun DebugTab.withoutSmartStep() = copy(pause = pause?.copy(smartStep = null))

/** The tab with a `StackFrameChanged` event's frame, chosen on the backend or here. */
private fun DebugTab.atFrame(event: JsonObject): DebugTab {
  val pause = pause ?: return this
  val frame = (event["stackFrame"] as? JsonObject)?.let(::frameOf) ?: return this
  // The echo of a frame chosen here.
  if (frame.id == pause.frame) return this
  val thread = (event["executionStack"] as? JsonObject)?.let(::threadOf) ?: pause.thread
  val sameThread = thread?.id == pause.thread?.id
  return copy(
    pause =
      pause.copy(
        thread = thread,
        frame = frame.id,
        frameSameAs = frame.sameAs,
        position = frame.position,
        isTopFrame = event["isTopFrame"]?.jsonPrimitive?.boolean ?: true,
        threads =
          if (thread == null || pause.threads.any { it.id == thread.id }) pause.threads
          else pause.threads + thread,
        frames = if (sameThread) pause.frames else emptyList(),
        framesLoading = !sameThread || pause.framesLoading,
      ),
  )
}

/** `LAYOUT_VIEW_BREAKPOINT_CONDITION`: the first breakpoint brings up the Threads view. */
private fun DebugTab.atBreakpoint() =
  if (threadsShown) this else copy(view = DebugView.THREADS, threadsShown = true)

private fun threadOf(stack: JsonObject) =
  DebugThread(
    stack.getValue("executionStackId"),
    stack.getValue("displayName").jsonPrimitive.content,
    iconPath(stack["icon"]),
  )

private fun positionOf(position: JsonElement?): DebugPosition? {
  val fields = position as? JsonObject ?: return null
  return DebugPosition(
    fields.getValue("fileId"),
    fields.getValue("line").jsonPrimitive.int,
    fields.getValue("offset").jsonPrimitive.int,
  )
}

private fun frameOf(frame: JsonObject): DebugFrame {
  val caption = frame["captionInfo"] as? JsonObject
  return DebugFrame(
      frame.getValue("stackFrameId"),
      emptyList(),
      position = positionOf(frame["sourcePosition"]),
      separatorAbove = caption?.get("hasSeparatorAbove")?.jsonPrimitive?.boolean == true,
      caption = caption?.get("caption")?.jsonPrimitive?.contentOrNull,
      background = colorRef(frame["backgroundColor"]),
      sameAs = frame["equalityObject"]?.takeIf { it !is JsonNull },
      canDrop =
        when (frame["canDrop"]?.jsonPrimitive?.content) {
          "YES" -> true
          "UNSURE" -> null
          else -> false
        },
    )
    .presentedAs(frame.getValue("textPresentation").jsonObject)
}

private fun DebugFrame.presentedAs(presentation: JsonObject) =
  copy(
    text =
      presentation.getValue("fragments").jsonArray.map { fragment ->
        val attributes = fragment.jsonObject["textAttributes"] as? JsonObject
        TextFragment(
          fragment.jsonObject.getValue("text").jsonPrimitive.content,
          attributes?.get("style")?.jsonPrimitive?.int ?: 0,
          foreground = null,
          themed = colorRef(attributes?.get("fgColor")),
        )
      },
    iconPath = iconPath(presentation["iconId"]),
  )

/**
 * The ended tab a new run takes the place of: one with its name, else any; the selected one first
 * (`RunContentManagerImpl.getContentFromManager`).
 */
private fun DebugState.replacedBy(tab: DebugTab): String? {
  val ended = tabs.filter { it.stopped && !it.pinned }.sortedByDescending { it.id == selected }
  return (ended.firstOrNull { it.name == tab.name } ?: ended.firstOrNull())?.id
}

private fun DebugState.adding(tab: DebugTab): DebugState {
  val replaced = replacedBy(tab) ?: return copy(tabs = tabs + tab)
  return copy(tabs = tabs.map { if (it.id == replaced) tab else it })
}

private fun DebugState.changing(id: String, change: (DebugTab) -> DebugTab) =
  copy(tabs = tabs.map { if (it.id == id) change(it) else it })

/**
 * Without tab [id]; its left neighbour is selected in its place, else the first tab
 * (`ContentManagerImpl.doRemoveContent`, without its selection history).
 */
private fun DebugState.removing(id: String): DebugState {
  val index = tabs.indexOfFirst { it.id == id }
  if (index < 0) return this
  val left = tabs - tabs[index]
  return copy(
    tabs = left,
    selected =
      if (selected != id) selected else (left.getOrNull(index - 1) ?: left.firstOrNull())?.id,
    closing = closing.takeIf { it != id },
  )
}

internal const val DEBUG_WINDOW = "Debug"

/**
 * With the Debug window while it has tabs: IntelliJ's client registers it itself
 * (`RunContentManagerImpl.registerToolWindow`), so the backend doesn't list it.
 */
internal fun List<BackendToolWindow>.withDebug(debug: DebugState): List<BackendToolWindow> {
  val others = filter { it.id != DEBUG_WINDOW }
  if (debug.tabs.isEmpty()) return others
  return others +
    BackendToolWindow(DEBUG_WINDOW, DEBUG_WINDOW, "expui/toolwindows/debug.svg", "BOTTOM")
}
