package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.kernel.DebugApis
import io.github.safeuq.ideate.client.kernel.JsonWithFlows
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One tab of the Debug window. It stays after its session has stopped, as in IntelliJ. */
data class DebugTab(
  /** The `XDebugSessionId` as JSON text, e.g. `{"uid":9}`. */
  val id: String,
  /** The run configuration's name, e.g. "Main". */
  val name: String,
  val paused: Boolean = false,
  val stopped: Boolean = false,
  val canPause: Boolean = true,
  /** Stop was pressed and the program still runs: the next Stop kills it. */
  val stopping: Boolean = false,
  /** The key in [SessionState.debugConsoles]; null for a session without a console. */
  val consoleId: Int? = null,
)

/** The Debug window: no tabs, no window. */
data class DebugState(
  val tabs: List<DebugTab> = emptyList(),
  /** The selected tab's [DebugTab.id]. */
  val selected: String? = null,
  /** The tab asked to close while its program runs: the question shows. */
  val closing: String? = null,
) {
  val selectedTab: DebugTab?
    get() = tabs.firstOrNull { it.id == selected }
}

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
) {
  val state = MutableStateFlow(DebugState())

  private class Handles(
    val sessionId: JsonElement,
    val process: JsonElement?,
    val canKill: Boolean,
    val descriptorId: JsonElement?,
    val following: Job,
  )

  /** By [DebugTab.id]. */
  private val handles = MutableStateFlow(emptyMap<String, Handles>())

  suspend fun follow() {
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
        else -> log("Debug: unknown event $type")
      }
    }
  }

  private fun start(session: JsonObject, message: JsonWithFlows) {
    val sessionId = session.getValue("id")
    val id = sessionId.toString()
    val process = session["processHandlerDto"] as? JsonObject
    // Started below, once its handles are there for select.
    val following =
      launch(CoroutineStart.LAZY) {
        val info =
          (apis.tab.call("sessionTabInfo", session.getValue("sessionDataDto").jsonObject["id"])
              as Flow<*>)
            .firstOrNull() as JsonWithFlows? ?: return@launch
        val fields = info.json.jsonObject
        info.flow((fields["tabInfo"] as? JsonObject)?.get("showTab"))?.firstOrNull()
          ?: return@launch log("Debug: a session without a tab")
        add(session)
        launch {
          info.flow(fields["pausedInfo"])?.collect { paused ->
            // False while stepping: IntelliJ then leaves the window as it is.
            if (paused.json.jsonObject["pausedByUser"]?.jsonPrimitive?.boolean == true) {
              select(id)
              showWindow()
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
            following,
          ))
    }
    following.start()
  }

  private fun add(session: JsonObject) {
    val console =
      ((session["consoleViewData"] as? JsonObject)?.get("remoteData") as? JsonObject)?.get(
        "consoleId",
      )
    val tab =
      DebugTab(
          session.getValue("id").toString(),
          session.getValue("sessionName").jsonPrimitive.content,
          consoleId = (console as? JsonPrimitive)?.int,
        )
        .with(session.getValue("initialSessionState").jsonObject)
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
        val before = state.getAndUpdate { it.changing(id) { tab -> tab.with(fields) } }
        // The program ended while the question was open: the tab closes, as asked.
        if (type == "SessionStopped" && before.closing == id) remove(id)
      }
      "BreakpointsMuted" -> Unit
      else -> log("Debug: unknown session event $type")
    }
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

  private fun closeWhenStopped(id: String) = launch {
    state.firstOrNull { current -> current.tabs.none { it.id == id && !it.stopped } }
    remove(id)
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
private fun typeOf(message: JsonObject) =
  message["type"]?.jsonPrimitive?.content?.substringAfterLast('.')

/** The tab with an `XDebugSessionState`. A session stopped while paused still says `isPaused`. */
private fun DebugTab.with(sessionState: JsonObject): DebugTab {
  fun flag(name: String) = sessionState.getValue(name).jsonPrimitive.boolean
  val stopped = stopped || flag("isStopped")
  return copy(
    stopped = stopped,
    paused = !stopped && flag("isPaused"),
    canPause = flag("isPauseActionSupported"),
    stopping = stopping && !stopped,
  )
}

/** The ended tab a new run takes the place of (`chooseReuseContentForDescriptor`). */
private fun DebugState.replacedBy(tab: DebugTab): String? =
  tabs.firstOrNull { it.stopped && it.name == tab.name }?.id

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
