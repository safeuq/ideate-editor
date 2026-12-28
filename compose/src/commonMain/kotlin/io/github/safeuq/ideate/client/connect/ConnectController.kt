package io.github.safeuq.ideate.client.connect

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.util.lifetime.LifetimeStatus
import com.jetbrains.rd.util.lifetime.isAlive
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.connection.ClientCertificate
import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.connection.WireStatus
import io.github.safeuq.ideate.client.connection.isBackendRestart
import io.github.safeuq.ideate.client.session.BackendConnection
import io.github.safeuq.ideate.client.session.BreakpointsDialogState
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.CreatedFile
import io.github.safeuq.ideate.client.session.EditSession
import io.github.safeuq.ideate.client.session.FileNow
import io.github.safeuq.ideate.client.session.LostEdit
import io.github.safeuq.ideate.client.session.NotificationBalloon
import io.github.safeuq.ideate.client.session.NotificationsModel
import io.github.safeuq.ideate.client.session.OpenEditors
import io.github.safeuq.ideate.client.session.OpenProject
import io.github.safeuq.ideate.client.session.PutBack
import io.github.safeuq.ideate.client.session.Restored
import io.github.safeuq.ideate.client.session.SavedScreen
import io.github.safeuq.ideate.client.session.SavedSession
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TextChange
import io.github.safeuq.ideate.client.session.UnconfirmedFile
import io.github.safeuq.ideate.client.session.handOver
import io.github.safeuq.ideate.client.session.lostEditsOf
import io.github.safeuq.ideate.client.session.restoredEdits
import io.github.safeuq.ideate.client.session.sha256
import io.github.safeuq.ideate.client.session.terminal.RunningShells
import io.github.safeuq.ideate.client.ssh.SshPortForwarder
import io.github.safeuq.ideate.client.ui.ClientScreen
import io.github.safeuq.ideate.client.ui.LocalBackHandler
import io.github.safeuq.ideate.client.ui.LocalProjectSwipeArea
import io.github.safeuq.ideate.client.ui.LocalTitleBarArea
import io.github.safeuq.ideate.client.ui.MergeWindow
import io.github.safeuq.ideate.client.ui.MergeWork
import io.github.safeuq.ideate.client.ui.MissedDownloads
import io.github.safeuq.ideate.client.ui.ProjectSwipeArea
import io.github.safeuq.ideate.client.ui.ReportAppFocus
import io.github.safeuq.ideate.client.ui.ScreenLayout
import io.github.safeuq.ideate.client.ui.SlidePager
import io.github.safeuq.ideate.client.ui.TitleBarSpacer
import io.github.safeuq.ideate.client.ui.ToolWindowState
import io.github.safeuq.ideate.client.ui.WatchDragArea
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind
import io.github.safeuq.ideate.client.ui.neighbourProject
import io.github.safeuq.ideate.client.ui.screenLayout
import io.github.safeuq.ideate.client.ui.theme.ClientFonts
import io.github.safeuq.ideate.client.ui.theme.IdeScale
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.toolWindowButtons
import java.lang.ref.WeakReference
import kotlin.concurrent.thread
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The connect screen's logic, shared by the Android app and the desktop: link prompt, backends on
 * this device, history (docs/connections.md in safeuq/intellij-backend-android), then the session.
 * State is Compose state, changed on the main thread only.
 *
 * @param termux null where there is no Termux (the desktop)
 * @param ssh what the SSH page needs from the platform; null hides the page
 */
class ConnectController(
  private val history: ConnectionHistory,
  /** The link and file last typed into the Link page. */
  private val lastLink: StoredText,
  private val lastFile: StoredText,
  /** Each project's open editors, reopened on the next connection. */
  private val openEditors: OpenEditors,
  private val termux: Termux?,
  /**
   * The screen as it was when the app went to the background, for a start after Android ended the
   * process (docs/android-app.md, "Addendum (2026-11-23)"); null keeps none (the desktop).
   */
  private val savedSession: StoredText? = null,
  /** The exit answers kept by "Don't ask again" (ExitChoices); null keeps none. */
  private val exitChoices: StoredText? = null,
  /**
   * The typed text that may be lost ([LostEdit]s as JSON), until the user has read [lostEdits]: the
   * process can end before the backend confirms it. In a place no backup or other app reads
   * ([PrivateText]). Null keeps none.
   */
  private val storedLostEdits: StoredText? = null,
  /** The same edits with their files' texts, to put them back; null keeps none. */
  private val storedKeptEdits: KeptEdits? = null,
  ssh: SshSetup? = null,
) {
  /** The SSH page; it hands an opened project's forwarded link back to [connect]. */
  private val sshController = ssh?.let { setup ->
    SshController(setup, ::connectSsh)
  }

  internal fun connectSsh(
    link: String,
    projectPath: String?,
    hostName: String,
    tunnel: SshPortForwarder?,
    firstAction: String? = null,
    origin: String? = null,
  ) =
    connect(
      ConnectionKind.SSH,
      link,
      projectPath,
      openFile = null,
      identity = null,
      sshHost = hostName,
      tunnel = tunnel,
      firstAction = firstAction,
      origin = origin,
    )

  var session by mutableStateOf<ClientSession?>(null)
    private set

  /**
   * After a reconnect: the new session and the old session's last state, which the screen shows
   * while the new session catches up (`handOver`); null when not handing over. The pair says whose
   * state the screen may compare with: for a frame the screen can still have the old session, whose
   * full state would count as "the new session has sent everything".
   */
  internal var handOverFrom by mutableStateOf<Pair<ClientSession, SessionState>?>(null)

  /**
   * What the screen last showed for a session that still had its connection, so a new session that
   * breaks while filling in doesn't blank the screen: the next hand-over starts from this.
   */
  internal var lastShown: Pair<ClientSession, SessionState>? = null

  /** The editor window's open tool windows, kept for [saveScreen]. */
  internal var windows: ToolWindowState? = null

  /** After [restoreSaved]: the tool windows that were open, for the editor window to open again. */
  internal var restoredWindows: Map<String, String>? = null

  /** The connection being made or in use; saved to history once the backend accepts it. */
  @Volatile private var attempt: Attempt? = null
  private var accepted by mutableStateOf(false)

  private var link by mutableStateOf(lastLink.read().orEmpty())
  private var file by mutableStateOf(lastFile.read().orEmpty())
  private val messageState = mutableStateOf<ConnectMessage?>(null)
  /** The last message, shown as a popup; setting one ends the [opening] popup. */
  private var message: ConnectMessage?
    get() = messageState.value
    set(value) {
      messageState.value = value
      if (value != null) opening = null
    }

  private fun inform(text: String) {
    message = ConnectMessage(text, MessageKind.INFORMATION)
  }

  private fun warn(text: String) {
    message = ConnectMessage(text, MessageKind.WARNING)
  }

  private fun fail(text: String) {
    message = ConnectMessage(text, MessageKind.ERROR)
  }

  /** Shows [shown]; [detail] (command, exit code, output) goes to the log only. */
  private fun failLogged(shown: String, detail: String) {
    println(detail)
    fail(shown)
  }

  /**
   * Opening a project on this phone: one popup from the first `status --json` until the session
   * opens or fails; only its detail line changes ([step]).
   */
  private var opening by mutableStateOf<OpeningProgress?>(null)
  private var busy by mutableStateOf<String?>(null)
  /** `intellij-backend stop` is running for this project: the "Stopping IDE Backend" popup. */
  private var stopping by mutableStateOf<String?>(null)
  private var page by
    mutableStateOf(if (termux?.isInstalled == true) ConnectPage.PHONE else ConnectPage.LINK)
  private var saved by mutableStateOf(history.entries())
  private var localBackends by mutableStateOf(emptyList<DiscoveredBackend>())
  private var termuxDetails by mutableStateOf(emptyMap<String, ProjectDetails>())
  private var termuxAccess by mutableStateOf<TermuxAccess?>(null)
  /**
   * "Take over?" (another client has Termux's backend) or "Take back" (another client took it from
   * us).
   */
  private val questionState = mutableStateOf<Question?>(null)
  private var question: Question?
    get() = questionState.value
    set(value) {
      questionState.value = value
      if (value != null) opening = null
    }

  /** A running `intellij-backend start`. */
  private class Start(
    /** Null: a backend without a project. */
    val project: String?,
    /** It opens a project in a backend that already serves another: Cancel keeps that one. */
    val onRunningBackend: Boolean,
  )

  /** Null: nothing is starting. Cancel clears it, and the start's late result is then ignored. */
  private var starting by mutableStateOf<Start?>(null)

  /** What [Termux.startsWithoutProject] said of the installed `intellij-backend`. */
  private var startsWithoutProject by mutableStateOf(false)

  private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main)

  private companion object {
    /** How long a dropped connection is retried before the app shows the connect screen. */
    const val RECONNECT_FOR_MILLIS = 120_000L

    /** How long a project the backend was asked to open may take to be listed, as over SSH. */
    const val OPEN_PROJECT_MILLIS = 180_000L

    /**
     * How long [quit] waits for the connection to end, e.g. when the network is gone: its shells,
     * then 2 s.
     */
    const val QUIT_WAIT_NANOS = RunningShells.END_WAIT_NANOS + 2_000_000_000L

    /** The same for a project left just before: its window is gone, so the app should be soon. */
    const val QUIT_AFTER_LEAVE_WAIT_NANOS = 1_000_000_000L
  }

  /**
   * [resumed]: the saved link and identity of a Termux entry; if refused, the app asks Termux for a
   * fresh link.
   */
  private class Attempt(
    val kind: ConnectionKind,
    val link: JoinLink,
    val text: String,
    val project: String?,
    val openFile: String?,
    val resumed: Boolean,
    /** Where this project's open editors are kept, from [editorsKey]. */
    val editorsKey: String,
    /** What the link's port goes through; SSH connections only. */
    val tunnel: SshPortForwarder?,
    /** Runs once, when the backend shows its project; not again after a reconnect. */
    val firstAction: String? = null,
  ) {
    /**
     * The host without the project, e.g. `ssh:me@mac.local`, `termux`, `link:127.0.0.1:5990`. The
     * key names the project that was opened first, also when [project] is another one.
     */
    val address
      get() = if (kind == ConnectionKind.LINK) editorsKey else editorsKey.substringBefore(":/")

    /**
     * [address] without a link's port, which can be another one after each start of the backend.
     */
    val hostWithoutPort
      get() = if (kind == ConnectionKind.LINK) address.substringBeforeLast(':') else address

    /** The identity the backend accepted (encoded); a reconnect presents it again. */
    var identity: String? = null
  }

  /**
   * The connection dropped and Ideate is trying to get it back: the attempt number, shown under "No
   * connection to IDE Backend. Trying to reconnect…". Null otherwise.
   */
  var reconnecting by mutableStateOf<Int?>(null)
    private set

  /**
   * The project a new session is being opened for after a choice in the project widget's popup,
   * e.g. `beta`: the first try shows "Opening Project" instead of the lost-connection message.
   */
  var switching by mutableStateOf<String?>(null)
    private set

  private var reconnectJob: Job? = null

  /**
   * False while the app is in the background (Android: the activity is stopped). A reconnect waits
   * then: under Doze the network is off, so attempts would only fail and use up the 2 minutes.
   */
  var inForeground by mutableStateOf(true)
  /** The session a reconnect attempt is bringing up; shown once the backend accepts it. */
  private var pending: ClientSession? = null

  /**
   * A link that failed while a session stayed open: [EditorApp] shows it over the IDE screen, as
   * JetBrains Client's "Remote Development" window (issue 457). Null when there is none.
   */
  internal var joinFailed by mutableStateOf<ConnectMessage?>(null)

  /**
   * Makes a connection's session: link, file to open, identity, saved editors, project, in
   * foreground, project switch, accepted. The real [ClientSession]; a test passes its own (issue
   * 457).
   */
  internal var newSession:
    (
      JoinLink,
      String?,
      ClientCertificate?,
      OpenEditors.Slot?,
      String?,
      () -> Boolean,
      (String) -> Unit,
      (ClientCertificate) -> Unit,
    ) -> ClientSession =
    { link, openFile, identity, savedEditors, project, inForeground, onProjectSwitch, onAccepted ->
      ClientSession(
        link,
        openFile,
        identity,
        savedEditors,
        project,
        inForeground = inForeground,
        onProjectSwitch = onProjectSwitch,
        onAccepted = onAccepted,
        exitChoices = exitChoices,
        address = { attempt?.hostWithoutPort },
      )
    }

  val actions =
    ConnectActions(
      pageChanged = { page = it },
      linkChanged = { link = it },
      fileChanged = { file = it },
      connectLink = {
        lastLink.write(link)
        lastFile.write(file)
        connectLink(link, file.ifBlank { null })
      },
      openDiscovered = ::openDiscovered,
      openSaved = ::openSaved,
      removeSaved = { entry ->
        history.remove(entry)
        saved = history.entries()
      },
      allowTermux = { termux?.requestPermission() },
      openFolder = { folder -> if (busy == null) openTermux(folder) },
      runWithoutProject = { action ->
        if (busy == null && starting == null) termuxStatus(null, firstAction = action)
      },
      stopTermux = ::stopTermux,
      listFolders = { path, onResult -> requireTermux().listFolders(path, onResult) },
      refresh = ::refresh,
      answerQuestion = { question?.onConfirm?.invoke() },
      cancelQuestion = { question = null },
      dismissMessage = { message = null },
      cancelStart = ::cancelStart,
      discardEdits = ::discardEdits,
      ssh = sshController?.actions,
    )

  fun screenState() =
    ConnectScreenState(
      page,
      link,
      file,
      localBackends,
      saved,
      termuxAccess,
      busy,
      message,
      question,
      opening,
      sshController?.state ?: SshPageState(),
      stopping,
      termuxDetails,
      keptEdits,
      lostEdits,
      startsWithoutProject,
    )

  /**
   * A pasted link: reuses the identity of a saved connection with the same link, else makes a new
   * one. Not the open session's identity: the backend takes that for the same client starting again
   * and ends its wire, even if it then declines the link (issue 487). JetBrains Client makes a new
   * `ThinClientId` for each connection.
   */
  fun connectLink(text: String, openFile: String?) {
    val open =
      attempt?.identity.takeIf {
        session != null && accepted && reconnectJob?.isActive != true
      }
    val identity = saved.firstOrNull { it.lastLink == text.trim() }?.identity?.takeIf { it != open }
    connect(ConnectionKind.LINK, text, project = null, openFile, identity)
  }

  /** The user switched to another app: see [ClientSession.saveAllDocuments]. */
  fun saveAllDocuments() {
    session?.saveAllDocuments()
  }

  fun close() {
    pending?.stop()
    stopSessions()
    sshController?.close()
    main.cancel()
  }

  /**
   * Quits the app: an open session first asks the backend's exit question
   * ([ClientSession.exitApplication]), whose Cancel keeps the app. Then everything is closed, and
   * [exit] is called once the backend was told, on another thread.
   */
  fun quit(exit: () -> Unit) {
    val connected = connectedSession() ?: return closeAndExit(exit)
    connected.exitApplication { main.launch { closeAndExit(exit) } }
  }

  /** The editor window's close button and Android's Back: the questions of [quit], then [leave]. */
  fun closeEditorWindow() {
    val connected = connectedSession() ?: return leave()
    // Pressed twice, it may come twice; only the first still finds its session.
    connected.exitApplication { main.launch { if (session === connected) leave() } }
  }

  /** The session shown, when it can still ask the user something. */
  private fun connectedSession() = session?.takeIf {
    accepted &&
      it.state.value.connectionState.connectionLost == null &&
      it.connection.lifetime.isAlive
  }

  private fun closeAndExit(exit: () -> Unit) {
    val shown = (opener ?: session)?.connection
    val connection = shown ?: left?.get()?.also { it.closeNow() }
    val wait = if (shown != null) QUIT_WAIT_NANOS else QUIT_AFTER_LEAVE_WAIT_NANOS
    // Written before the connection has ended, which is waited for below.
    keepUnconfirmedEdits()
    close()
    // The connection ends on a daemon thread, which would die with the app before the backend is
    // told (SplitWire.terminate); the backend would then count this client as still connected.
    thread(name = "quit") {
      val deadline = System.nanoTime() + wait
      while (
        connection != null &&
          connection.lifetime.status != LifetimeStatus.Terminated &&
          System.nanoTime() < deadline
      ) Thread.sleep(20)
      exit()
    }
  }

  /**
   * Ends this client's session, without a question, and shows the connect screen. The backend and
   * its project keep running, and the history entry reconnects, unless the user's answer stopped
   * the backend ([ClientSession.stopsBackend]). While disconnected, edits the backend hasn't
   * confirmed end with the session: [lostEdits] keeps their text.
   */
  fun leave() {
    val stopsBackend = session?.stopsBackend == true
    endConnection()
    if (!stopsBackend) inform(IdeateBundle.message("connect.disconnected"))
  }

  private fun endConnection() {
    keepUnconfirmedEdits { files, address -> main.launch { warnAboutLostEdits(files, address) } }
    opening = null
    wantedProject = null
    openingWanted = false
    attempt = null
    reconnectJob?.cancel()
    reconnecting = null
    pending?.stop()
    pending = null
    stopSessions()
    endSession()
  }

  /** No session any more: the editor window closes, and there is nothing to restore later. */
  private fun endSession() {
    switching = null
    session = null
    // A "Project closed" waiting for OK belongs to this connection, not the next (row 140).
    closedProjects = emptyList()
    handOverFrom = null
    lastShown = null
    savedSession?.write("")
  }

  /**
   * The app goes to the background (Android: the editor window stops): keeps what the screen shows
   * and how to reconnect, in case Android ends the process there. [restoreSaved] reads it back.
   * Nothing for an SSH connection (its local forward is gone with the process).
   *
   * What was typed goes first and is on the disk before the rest starts: the process can end right
   * after this, and the screen is only a convenience.
   */
  fun saveScreen() {
    session?.connection?.let { connection ->
      storeUnconfirmedEditsNow(connection)
      storeUnconfirmedEdits(connection)
    }
    try {
      saveShownScreen()
    } catch (failure: Exception) {
      // An earlier screen would be older than this one. Its message could quote a text.
      println("The screen can't be saved: ${failure::class.simpleName}")
      savedSession?.write("")
    }
  }

  private fun saveShownScreen() {
    (joined.values + listOfNotNull(session)).toSet().forEach { it.saveEditorsNow() }
    val storage = savedSession ?: return
    val current = attempt ?: return
    val identity = current.identity ?: return
    if (session == null || current.kind == ConnectionKind.SSH) return
    val state = shownBeforeReconnect() ?: return
    val screen = SavedScreen.of(state, windows?.saved().orEmpty(), session?.viewPlaces.orEmpty())
    storage.write(
      SavedSession(
          current.kind,
          current.text,
          current.project,
          current.openFile,
          identity,
          current.editorsKey,
          screen,
        )
        .encode(),
    )
  }

  /**
   * The app started with the editor window open when it last went to the background: shows that
   * screen (not interactive, under the reconnect popup) and connects again with the saved link and
   * identity, as a lost connection would. True when there was one to restore.
   */
  fun restoreSaved(): Boolean {
    val saved = SavedSession.decode(savedSession?.read()) ?: return false
    val joinLink = runCatching { JoinLink.parse(saved.text) }.getOrNull()
    val certificate = runCatching { ClientCertificate.decode(saved.identity) }.getOrNull()
    if (joinLink == null || certificate == null) {
      savedSession?.write("")
      return false
    }
    val lost =
      Attempt(
        saved.kind,
        joinLink,
        saved.text,
        saved.project,
        saved.openFile,
        resumed = true,
        saved.editorsKey,
        tunnel = null,
      )
    lost.identity = saved.identity
    attempt = lost
    accepted = true
    restoredWindows = saved.screen.openWindows
    // A session that never starts stands in for the one the old process had; the reconnect below
    // replaces it, and the screen shows the saved state until then.
    val standIn =
      ClientSession(
        joinLink,
        saved.openFile,
        certificate,
        openEditors.slot(lost.editorsKey),
        saved.project,
        exitChoices = exitChoices,
        address = { attempt?.hostWithoutPort },
      )
    session = standIn
    opener = standIn
    val screen = saved.screen.toState()
    lastShown = standIn to screen
    handOverFrom = standIn to screen
    reconnect(lost, saved.identity, IdeateBundle.message("connect.lost.app.closed"))
    return true
  }

  /**
   * The session ended: back to the connect screen, or on to Termux when our saved link was refused.
   */
  internal fun connectionLost(lost: String) {
    // A reconnect is already replacing this session, e.g. [switchProject]'s: the backend closes the
    // old session when the new one connects.
    if (reconnectJob?.isActive == true) return
    session?.connection?.lostFiles?.let { warnAboutLostEdits(it, attempt?.address) }
    val failed = attempt
    stopSessions()
    // Like JetBrains Client ("No connection to IDE Backend. Trying to reconnect…"): keep the screen
    // and connect again with the same link and identity. Not when another client took the backend
    // over (that asks "Take back").
    val identity = failed?.identity
    if (accepted && failed != null && identity != null && "Backend terminated the wire" !in lost)
      return reconnect(failed, identity, lost)
    endSession()
    // A join token works once: after another client (e.g. Gateway) took over, the saved one is
    // declined.
    if (!accepted && failed?.resumed == true)
      return termuxStatus(failed.project, resumeTried = true, firstAction = failed.firstAction)
    // FORCE_TERMINATE_WIRE (SplitWire): the backend ends our session when another client connects
    // with a fresh token.
    if (
      accepted && failed?.kind == ConnectionKind.TERMUX && "Backend terminated the wire" in lost
    ) {
      question =
        Question(
          IdeateBundle.message("connect.taken.over.message"),
          IdeateBundle.message("connect.taken.over.take.back"),
          title = IdeateBundle.message("connect.taken.over.title"),
        ) {
          termuxStatus(failed.project, takingOver = true)
        }
      return
    }
    if (accepted) warn(IdeateBundle.message("connect.lost", lost))
    else
      fail(
        failed?.takeIf { it.kind == ConnectionKind.LINK }?.let { linkFailedText(it.link, lost) }
          ?: IdeateBundle.message("connect.failed", lost),
      )
  }

  /**
   * Text the backend never confirmed, of files whose own text isn't in [keptEdits], so that it can
   * only be read (docs/deviations.md D28); it stays until the user discards it.
   */
  internal var lostEdits by mutableStateOf(readLostEdits())
    private set

  private fun readLostEdits(): List<LostEdit> {
    val stored = storedLostEdits?.read()?.takeIf { it.isNotEmpty() } ?: return emptyList()
    return try {
      Json.decodeFromString<List<LostEdit>>(stored)
    } catch (unreadable: IllegalArgumentException) {
      // Its message quotes the text.
      println("The lost edits can't be read: ${unreadable::class.simpleName}")
      emptyList()
    }
  }

  /** Edits the backend never confirmed that aren't back in their files yet, oldest first. */
  internal var keptEdits by mutableStateOf(storedKeptEdits?.read().orEmpty())
    private set

  /** The [keptEdits] whose merge window was closed: it opens again at the next connection. */
  private var closedEdits = emptySet<KeptEdit>()
  private var puttingBack = emptySet<KeptEdit>()

  /** The notification about [lostEdits] was there on this connection. */
  private var toldOfLostEdits = false

  /** What a notification's Show Text shows. */
  internal class ShownText(val kept: List<KeptEdit>, val typed: List<LostEdit>)

  internal var shownText by mutableStateOf<ShownText?>(null)

  @Volatile private var writtenEdits: List<LostEdit>? = null

  /** Stores [lostEdits], [keptEdits] and the [unconfirmed] ones of [address], maybe lost next. */
  private fun keepEdits(
    unconfirmed: List<UnconfirmedFile> = emptyList(),
    address: String? = null,
  ) {
    val (kept, others) = keptEditsOf(unconfirmed, address)
    val leftOut = storedKeptEdits?.write(keptOnce(keptEdits + kept)).orEmpty()
    val edits = lostEdits + leftOut.flatMap { it.edits } + others
    if (edits == writtenEdits) return
    storedLostEdits?.write(if (edits.isEmpty()) "" else Json.encodeToString(edits))
    writtenEdits = edits
  }

  /** [files] to put back, and what was typed in those that can't be. */
  private fun keptEditsOf(
    files: List<UnconfirmedFile>,
    address: String?,
  ): Pair<List<KeptEdit>, List<LostEdit>> {
    val kept = mutableListOf<KeptEdit>()
    val others = mutableListOf<LostEdit>()
    for (file in files) {
      if (storedKeptEdits == null || address == null || file.project == null) others += file.edits
      else
        kept +=
          KeptEdit(
            address,
            file.path,
            file.base,
            file.result,
            file.savedHash,
            file.project,
            file.edits,
          )
    }
    return kept to others
  }

  /** An applied merge and the session's own unconfirmed edit of it are the same text. */
  private fun keptOnce(edits: List<KeptEdit>) = edits.distinctBy {
    listOf(it.address, it.project, it.path, it.base, it.result)
  }

  private fun warnAboutLostEdits(files: List<UnconfirmedFile>, address: String?) {
    storingEdits?.cancel()
    val (kept, others) = keptEditsOf(files, address)
    lostEdits += others
    if (others.isNotEmpty()) toldOfLostEdits = false
    keptEdits = keptOnce(keptEdits + kept)
    keepEdits()
  }

  /** The merge window for edits of an open file; they don't go back by themselves. */
  private fun mergeRefused(file: UnconfirmedFile) {
    val shownSession = session ?: return
    val (kept, others) = keptEditsOf(listOf(file), attempt?.address)
    lostEdits += others
    if (others.isNotEmpty()) toldOfLostEdits = false
    keptEdits = keptOnce(keptEdits + kept)
    puttingBack += kept
    keepEdits()
    main.launch(putBackJobs) {
      try {
        kept.forEach { ask(shownSession, it, PutBack.Refused) }
      } finally {
        puttingBack -= kept.toSet()
      }
    }
    // Tells of those that can only be read.
    putEditsBack()
  }

  private fun forget(edits: Collection<KeptEdit>) {
    keptEdits = keptEdits.filter { it !in edits }
    closedEdits -= edits.toSet()
    merges = merges.filter { it.first !in edits }
    keepEdits()
  }

  /** What puts edits back into the open connection's files; ends with it. */
  private var putBackJobs = SupervisorJob()

  /**
   * Puts the kept edits of the project on screen back into its files, one after another, and says
   * so in one notification; the user decides in the merge window about those that can't go back by
   * themselves, over a join link about all. A kept edit is deleted once its text is on disk: until
   * the backend saves the file, what it confirmed is only in its memory.
   */
  internal fun putEditsBack() {
    val shownSession = session ?: return
    val current = attempt?.takeIf { accepted } ?: return
    val shownState = shownSession.state.value
    val project = projectPath(shownSession)
    if (!shownState.loaded || shownState.connectionState.disconnected || project == null) return
    if (lostEdits.isNotEmpty() && !toldOfLostEdits) {
      toldOfLostEdits = true
      shownSession.balloons.add(
        showTextBalloon(
          if (lostEdits.any { it.shortened })
            IdeateBundle.message("connect.kept.edits.shortened", lostEdits.filesOfTyped())
          else IdeateBundle.message("connect.kept.edits.typed", lostEdits.filesOfTyped()),
          ShownText(emptyList(), lostEdits),
        ),
      )
    }
    val edits = keptEdits.filter {
      it !in closedEdits &&
        it.project == project &&
        it !in puttingBack &&
        merges.none { (merged) -> merged == it } &&
        if (it.isSameMachine) it.address == current.address else current.kind == ConnectionKind.LINK
    }
    if (edits.isEmpty()) return
    puttingBack += edits
    main.launch(putBackJobs) {
      try {
        // Ends when each file is saved.
        coroutineScope {
          val done = mutableListOf<Pair<String, Int>>()
          try {
            for (edit in edits) {
              if (!edit.isSameMachine) {
                launch { ask(shownSession, edit) }
                continue
              }
              when (val outcome = putBack(shownSession, edit, true)) {
                PutBack.Already -> launch { forgetOnceSaved(shownSession, edit) }
                is PutBack.Done -> {
                  launch { forgetOnceSaved(shownSession, edit) }
                  done += edit.path to outcome.offset
                }
                is PutBack.Conflict ->
                  // Read as empty: it can be a folder now.
                  if (outcome.now.isEmpty()) ask(shownSession, edit)
                  // The names and sides of `ApplyPatchUtil.applyContent`.
                  else merge(edit, MergeWork(edit.path, outcome.now, edit.base, edit.result))
                else -> ask(shownSession, edit, outcome)
              }
            }
          } finally {
            if (done.isNotEmpty())
              shownSession.notifications.notify(putBackBalloon(shownSession, done))
          }
        }
      } finally {
        puttingBack -= edits.toSet()
      }
    }
  }

  /** [ClientSession.putBack]; a test passes its own. */
  internal var putBack: suspend (ClientSession, KeptEdit, mayMerge: Boolean) -> PutBack =
    { shownSession, edit, mayMerge ->
      shownSession.putBack(edit.path, edit.base, edit.result, edit.savedHash, mayMerge)
    }

  /** [ClientSession.awaitSaved]; a test passes its own. */
  internal var awaitSaved: suspend (ClientSession, KeptEdit, onWritten: () -> Unit) -> PutBack =
    { shownSession, edit, onWritten ->
      shownSession.awaitSaved(edit.path, edit.base, edit.result, edit.savedHash, onWritten)
    }

  /** [ClientSession.fileNow]; a test passes its own. */
  internal var fileNow: suspend (ClientSession, path: String) -> FileNow = ClientSession::fileNow

  /** [ClientSession.makeWritable]; a test passes its own. */
  internal var makeWritable: suspend (ClientSession, path: String) -> Boolean =
    ClientSession::makeWritable

  /** [ClientSession.createFile]; a test passes its own. */
  internal var createFile: suspend (ClientSession, path: String, project: String) -> CreatedFile =
    ClientSession::createFile

  /** Asks about [edit] if the backend couldn't save it and dropped it from its document. */
  private suspend fun forgetOnceSaved(shownSession: ClientSession, edit: KeptEdit) {
    val outcome = awaitSaved(shownSession, edit) {}
    if (outcome == PutBack.Already) forget(listOf(edit)) else ask(shownSession, edit, outcome)
  }

  /**
   * The merge window for [edit], which can't go back by itself: [failure], or null when the file
   * may be another computer's. Nothing to ask when merging it into the file on disk changes
   * nothing.
   */
  private suspend fun ask(shownSession: ClientSession, edit: KeptEdit, failure: PutBack? = null) {
    val name = edit.path.substringAfterLast('/')
    val link = IdeateBundle.message("merge.other.computer").takeIf { !edit.isSameMachine }
    when (val file = fileNow(shownSession, edit.path)) {
      FileNow.Missing ->
        merge(
          edit,
          MergeWork(
            edit.path,
            left = "",
            base = "",
            edit.result,
            note = link,
            isDeleted = true,
            onDisk = "",
            startsMerged = true,
          ),
        )
      FileNow.Unreadable -> {
        closedEdits += edit
        shownSession.balloons.add(
          showTextBalloon(
            IdeateBundle.message("connect.kept.edits.unreadable", name),
            ShownText(listOf(edit), emptyList()),
          ),
        )
      }
      is FileNow.Text ->
        when {
          failure == null &&
            restoredEdits(file.onDisk, edit.base, edit.result, edit.savedHash) ==
              Restored.Already -> forgetOnceSaved(shownSession, edit)
          else -> {
            val reason =
              if (!file.isWritable) IdeateBundle.message("merge.read.only", name)
              else if (failure != null) IdeateBundle.message("merge.refused") else null
            merge(
              edit,
              MergeWork(
                edit.path,
                file.text,
                edit.base,
                edit.result,
                note = link,
                failure = reason,
                onDisk = file.onDisk,
                // Else a confirmed line that was never saved would be taken for a deletion.
                startsMerged = edit.savedHash == sha256(edit.base),
              ),
            )
          }
        }
    }
  }

  /** The edits the user merges into their files, the first one on the screen. */
  internal var merges by mutableStateOf(emptyList<Pair<KeptEdit, MergeWork>>())
    private set

  private fun merge(edit: KeptEdit, work: MergeWork) {
    merges += edit to work
    puttingBack -= edit
  }

  /**
   * Apply Changes: the [result] goes into the file if that still is the text it was merged with.
   * Until it is on disk ([awaitSaved]) the result is what is kept: after a connection or a backend
   * that ends in between it goes back, not the text from before the merge. The file's own text as
   * the result, with every change decided, leaves nothing to keep.
   */
  internal fun applyMerge(work: MergeWork, result: String) {
    val round = checkNotNull(work.round) { "A merge that is still compared has no result" }
    val shownSession = checkNotNull(session) { "The merge window is only open over a project" }
    val address = checkNotNull(attempt) { "A project is only open over a connection" }.address
    val edit = editOf(work)
    val base = round.left.text
    // An open tab can have the kept text while the file doesn't: then it still has to be saved.
    if (result == base && !work.isDeleted && (work.onDisk ?: base) == base)
      return if (round.state.changesLeft == 0) forget(listOf(edit)) else closeMerge(work)
    val change = TextChange.between(base, result)
    val merged =
      edit.copy(
        address = address,
        base = base,
        result = result,
        savedHash = if (base == work.onDisk) sha256(base) else null,
        edits =
          lostEditsOf(
            edit.path.substringAfterLast('/'),
            result,
            listOf(
              EditSession.TextEdit(change.start, change.removedLength, change.insertedLength),
            ),
          ),
      )
    merges = merges.map { if (it.second === work) merged to work else it }
    keptEdits = keptEdits.map { if (it == edit) merged else it }
    keepEdits()
    work.isApplying = true
    work.failure = null
    main.launch(putBackJobs) {
      try {
        applyResult(shownSession, work, merged)
      } finally {
        work.isApplying = false
        puttingBack -= merged
      }
    }
  }

  private suspend fun applyResult(shownSession: ClientSession, work: MergeWork, merged: KeptEdit) {
    val name = merged.path.substringAfterLast('/')
    if (work.isDeleted) {
      work.failure =
        when (createFile(shownSession, merged.path, merged.project)) {
          CreatedFile.THERE -> null
          CreatedFile.NAME_TAKEN -> IdeateBundle.message("merge.name.taken", name)
          CreatedFile.NO_FOLDER -> IdeateBundle.message("merge.no.folder", name)
          CreatedFile.FAILED -> IdeateBundle.message("merge.not.created", name)
        }
      if (work.failure != null) return
      work.isDeleted = false
    }
    var outcome = putBack(shownSession, merged, false)
    if (outcome == PutBack.ReadOnly && makeWritable(shownSession, merged.path))
      outcome = putBack(shownSession, merged, false)
    var isWritten = false
    if (outcome == PutBack.Already || outcome is PutBack.Done)
      outcome = coroutineScope {
        val written = {
          isWritten = true
          puttingBack += merged
          merges = merges.filter { it.second !== work }
        }
        // The backend has the text: a save that takes long must not hold the window.
        val slowSave = launch {
          delay(SAVE_SHOWN_MS)
          written()
        }
        awaitSaved(shownSession, merged, written).also { slowSave.cancel() }
      }
    when {
      outcome == PutBack.Already || outcome is PutBack.Done -> forget(listOf(merged))
      // The window is gone already.
      isWritten -> ask(shownSession, merged, outcome)
      outcome is PutBack.Conflict -> work.startAgain(outcome.now)
      outcome == PutBack.ReadOnly -> work.failure = IdeateBundle.message("merge.read.only", name)
      outcome == PutBack.Missing -> work.fileDeleted()
      else -> work.failure = IdeateBundle.message("merge.refused")
    }
  }

  /** Keep Deleted, for a file that is gone. */
  internal fun keepDeleted(work: MergeWork) = forget(listOf(editOf(work)))

  /** The merge window closed without Apply: the edit stays kept until the next connection. */
  internal fun closeMerge(work: MergeWork) {
    val edit = editOf(work)
    merges = merges.filter { it.second !== work }
    closedEdits += edit
  }

  private fun editOf(work: MergeWork) = merges.first { it.second === work }.first

  private fun putBackBalloon(shownSession: ClientSession, places: List<Pair<String, Int>>) =
    NotificationBalloon(
      NotificationsModel.UNCONFIRMED_CHANGES,
      NotificationBalloon.Type.INFORMATION,
      title = "",
      content =
        IdeateBundle.message(
          "connect.kept.edits.restored",
          places.withIndex().joinToString(", ") { (index, place) ->
            val name = place.first.substringAfterLast('/')
            "<a href=\"$index\">${name.replace("&", "&amp;").replace("<", "&lt;")}</a>"
          },
        ),
      onLink = { address ->
        val (path, offset) = places[address.toInt()]
        shownSession.openSelected(path, offset, 0)
      },
    )

  /** [content] with Show Text, which opens [text] to read, copy or discard. */
  private fun showTextBalloon(content: String, text: ShownText) =
    NotificationBalloon(
      "Unconfirmed text",
      NotificationBalloon.Type.WARNING,
      title = "",
      content = content.replace("&", "&amp;").replace("<", "&lt;"),
      actions =
        listOf(
          NotificationBalloon.Action(IdeateBundle.message("connect.kept.edits.show")) {
            shownText = text
          },
        ),
      fadeoutMillis = null,
    )

  /** Discard on the connect page. */
  internal fun discardEdits() = discard(ShownText(keptEdits, lostEdits))

  internal fun discard(text: ShownText) {
    lostEdits -= text.typed.toSet()
    forget(text.kept)
  }

  /**
   * The session is about to end. While disconnected, its unconfirmed edits end with it: they are
   * stored, also for the next start, and [lost] gets them on the rd thread. Others stored a moment
   * ago may be confirmed by now.
   */
  private fun keepUnconfirmedEdits(
    lost: (files: List<UnconfirmedFile>, address: String?) -> Unit = { _, _ -> },
  ) {
    val address = attempt?.address
    storingEdits?.cancel()
    keepEdits()
    val connection = session?.connection?.takeIf { it.disconnected.value } ?: return
    connection.askUnconfirmedEdits { files ->
      if (files.isEmpty()) return@askUnconfirmedEdits
      keepEdits(files, address)
      lost(files, address)
    }
  }

  private var storingEdits: Job? = null

  /**
   * Stores the unconfirmed edits, looking each second until [connection] ends, so that the next
   * start can show them however the process ended. With the connection up and the app in front only
   * files whose oldest edit was seen twice count: an edit is on its way for a moment each time a
   * key is pressed.
   */
  internal fun storeUnconfirmedEdits(connection: BackendConnection) {
    if (storedLostEdits == null) return
    storingEdits?.cancel()
    storingEdits = main.launch {
      var seen = emptySet<Pair<String, Long>>()
      while (connection.lifetime.isAlive) {
        // No answer: the connection ended between the question and its turn. The next one is told.
        val files = unconfirmedFiles(connection, UNCONFIRMED_EDITS_MILLIS) ?: continue
        val atOnce = connection.disconnected.value || !inForeground
        keepEdits(
          files.filter { atOnce || it.path to it.oldestRequest in seen },
          attempt?.address,
        )
        seen = files.mapTo(mutableSetOf()) { it.path to it.oldestRequest }
        delay(UNCONFIRMED_EDITS_MILLIS)
      }
    }
  }

  /** The unconfirmed edits, also those just typed, on the disk when this returns. */
  private fun storeUnconfirmedEditsNow(connection: BackendConnection) {
    if (storedLostEdits == null) return
    val files = runBlocking { unconfirmedFiles(connection, EDITS_AT_STOP_MILLIS) }
    if (files == null) println("The unconfirmed edits didn't come in time")
    else keepEdits(files, attempt?.address)
  }

  /** Null when the rd thread doesn't answer in [timeout] ms. */
  private suspend fun unconfirmedFiles(
    connection: BackendConnection,
    timeout: Long,
  ): List<UnconfirmedFile>? {
    val answer = CompletableDeferred<List<UnconfirmedFile>>()
    connection.askUnconfirmedEdits { answer.complete(it) }
    return withTimeoutOrNull(timeout) { answer.await() }
  }

  /**
   * The connection of [disconnected] is down and is being resumed, with no end as in JetBrains
   * Client. An SSH connection gives up when the host refuses to take it back. When the host says
   * that the backend was restarted on another port, the project is opened again from the start: the
   * new process can't resume the old connection. Gateway watches the backend's pid on the host
   * instead and points the forward at the new port ([SshController.backendMoved]). A project of
   * This device has no tunnel, but this computer is asked the same way.
   */
  internal suspend fun limitResume(disconnected: ClientSession) {
    // A link names no host to ask. Termux isn't asked: the command would start it again after the
    // user has ended it.
    val current = attempt?.takeIf { it.kind == ConnectionKind.SSH } ?: return
    while (true) {
      val refusal =
        withTimeoutOrNull(MOVED_LOOK_MILLIS) {
          current.tunnel?.refusal?.first { it != null } ?: awaitCancellation()
        }
      if (refusal != null) return disconnected.connection.giveUp()
      snapshotFlow { inForeground }.first { it }
      val ssh = sshController ?: continue
      if (withContext(Dispatchers.IO) { ssh.backendMoved() } && session === disconnected) {
        println("The backend listens on another port: opening the project again")
        endConnection()
        return ssh.openAgain()
      }
    }
  }

  /** The project of the history entry that made this link connection, until it is shown. */
  private var wantedProject: String? = null

  /** [wantedProject] isn't open and the backend was asked to open it. */
  private var openingWanted = false

  /** Has the backend open a project ([ClientSession.openOnBackend]); a test passes its own. */
  internal var openOnBackend: (ClientSession, String, (Boolean) -> Unit) -> Unit =
    { shownSession, hostPath, onResult ->
      shownSession.openOnBackend(hostPath, onResult)
    }

  /** The backend opens [wanted]; [projectsOpen] shows it once it is listed. */
  private fun openWanted(wanted: String) {
    val shownSession = session ?: return
    openingWanted = true
    openOnBackend(shownSession, wanted) { opened ->
      main.launch {
        if (opened) delay(OPEN_PROJECT_MILLIS)
        if (wantedProject != wanted || !openingWanted) return@launch
        wantedProject = null
        openingWanted = false
        val name = wanted.trimEnd('/').substringAfterLast('/')
        closedProjects =
          closedProjects +
            ConnectMessage(
              IdeateBundle.message("connect.project.not.open", name),
              MessageKind.INFORMATION,
            )
      }
    }
  }

  /**
   * The backend of a link or of Termux has [open] projects and [shown] is on screen: each gets a
   * history entry, `<project> · <host>:<port>` or `This device · <project>`, the shown one first.
   * An entry's own project is shown once it is listed; if it isn't by the time the shown one is
   * [loaded], the backend is asked to open it.
   */
  internal fun projectsOpen(open: List<OpenProject>, shown: String?, loaded: Boolean) {
    val current = attempt ?: return
    // The SSH page lists the host's projects itself.
    if (!accepted || current.kind == ConnectionKind.SSH || open.isEmpty()) return
    val address = "${current.link.host}:${current.link.port}"
    fun nameOf(project: OpenProject) =
      if (current.kind == ConnectionKind.TERMUX) termuxName(project.hostPath)
      else "${project.name} · $address"
    fun save(project: OpenProject) {
      val entry = entryOf(current, nameOf(project), project.hostPath) ?: return
      val before = saved.firstOrNull { it.key == entry.key }
      history.save(entry.copy(openFile = entry.openFile ?: before?.openFile))
      saved = history.entries()
    }
    open
      .filter { project ->
        project.hostPath != shown &&
          saved.none {
            it.project == project.hostPath &&
              it.kind == current.kind &&
              (it.kind == ConnectionKind.TERMUX || it.name.endsWith(" · $address"))
          }
      }
      .forEach(::save)
    wantedProject?.let { wanted ->
      val found = openProjectPath(open.map { it.hostPath }, null, wanted, started = false)
      if (found == null) {
        if (!loaded) return
        if (!openingWanted) openWanted(wanted)
      } else {
        wantedProject = null
        openingWanted = false
        if (found != shown) return showProject(found)
      }
    }
    open.firstOrNull { it.hostPath == shown }?.let(::save)
  }

  internal val isAccepted: Boolean
    get() = accepted

  private fun requireTermux(): Termux = checkNotNull(termux) { "No Termux on $THIS_DEVICE" }

  // ---- Connecting ----

  private fun connect(
    kind: ConnectionKind,
    text: String,
    project: String?,
    openFile: String?,
    identity: String?,
    resumed: Boolean = false,
    /** The SSH host's name, e.g. `me@mac.local`; SSH connections only. */
    sshHost: String? = null,
    tunnel: SshPortForwarder? = null,
    firstAction: String? = null,
    /** [JoinLink.origin]; only [SshController] knows one. */
    origin: String? = null,
  ) {
    val joinLink = runCatching {
      val parsed = JoinLink.parse(text)
      // The link of an SSH connection leads to its tunnel, at 127.0.0.1.
      if (sshHost == null) parsed
      else parsed.copy(remoteId = sshHost.substringAfterLast('@'), origin = origin)
    }
      .getOrElse { failure ->
        fail(failure.message ?: failure.toString())
        return
      }
    val certificate = identity?.let { encoded ->
      runCatching { ClientCertificate.decode(encoded) }
        .getOrElse { failure ->
          fail(
            IdeateBundle.message("connect.identity.unreadable", failure.message.toString()),
          )
          return
        }
    }
    val current =
      Attempt(
        kind,
        joinLink,
        text.trim(),
        project,
        openFile,
        resumed,
        editorsKey(kind, joinLink, project, sshHost),
        tunnel,
        firstAction,
      )
    startSession(current, certificate)
  }

  /**
   * Makes [current] the attempt and starts its session. The connect screen shows "Connecting to …"
   * until the backend accepts; only then does the session become [session] and the editor window
   * open. A failure before that shows its message on the connect screen.
   */
  private fun startSession(current: Attempt, certificate: ClientCertificate?) {
    // Like JetBrains Client, where a second join that the backend declines fails in a window of its
    // own and the first stays connected: a session that is open stays if this one fails (issue
    // 457).
    // Not for a reconnect, whose session is already lost.
    val kept = session.takeIf { accepted && reconnectJob?.isActive != true }
    wantedProject = null
    openingWanted = false
    val keptAttempt = attempt
    attempt = current
    accepted = false
    message = null
    question = null
    handOverFrom = null
    pending?.stop()
    opening =
      OpeningProgress(
        opening?.project ?: current.project ?: "${current.link.host}:${current.link.port}",
        IdeateBundle.message("connect.progress.handshake"),
        cancellable = true,
        title = IdeateBundle.message("connect.progress.title"),
      )
    var failure: Job? = null
    lateinit var candidate: ClientSession
    candidate =
      newSession(
        current.link,
        current.openFile,
        certificate,
        openEditors.slot(current.editorsKey),
        current.project,
        { inForeground },
        projectSwitch(current),
      ) { acceptedCertificate ->
        val encoded = acceptedCertificate.encode()
        main.launch {
          if (pending !== candidate || attempt !== current) return@launch
          failure?.cancel()
          pending = null
          // One window shows one connection: the one before ends (docs/deviations.md D23).
          stopSessions()
          closedProjects = emptyList()
          showOpened(candidate)
          onAccepted(current, encoded)
          current.firstAction?.let { firstAction ->
            val state =
              candidate.state.first { it.loaded || it.connectionState.connectionLost != null }
            if (state.connectionState.connectionLost == null) runFirstAction(candidate, firstAction)
          }
        }
      }
    pending = candidate
    failure = main.launch {
      val lost =
        candidate.state
          .first { it.connectionState.connectionLost != null }
          .connectionState
          .connectionLost
          .orEmpty()
      if (pending !== candidate) return@launch
      pending = null
      candidate.stop()
      if (kept != null && session === kept) {
        attempt = keptAttempt
        accepted = true
        opening = null
        joinFailed = joinFailedMessage(lost)
        return@launch
      }
      connectionLost(lost)
    }
    candidate.start()
  }

  /** Runs an action for the project shown; a test looks at what is asked for. */
  internal var runFirstAction: (ClientSession, String) -> Unit = ClientSession::runProjectAction

  private fun projectSwitch(current: Attempt): (String) -> Unit = { hostPath ->
    main.launch { switchProject(current, hostPath) }
  }

  /** The session that opened the connection; the others in [joined] show their project on it. */
  private var opener: ClientSession? = null

  private fun showOpened(candidate: ClientSession) {
    session = candidate
    opener = candidate
    // Each connection tries again and asks once.
    closedEdits = emptySet()
    toldOfLostEdits = false
    storeUnconfirmedEdits(candidate.connection)
    candidate.connection.editsRefused = { file -> main.launch { mergeRefused(file) } }
  }

  /** The sessions of the other open projects, by host path, e.g. `/work/beta`. */
  private val joined = mutableMapOf<String, ClientSession>()

  /**
   * The connection [stopSessions] ended last, for [closeAndExit]. Weak: its own thread holds it
   * until it has ended.
   */
  private var left: WeakReference<BackendConnection>? = null

  /** Ends every session of the connection: the joined ones, then the one that opened it. */
  private fun stopSessions() {
    // What was applied but not confirmed goes back as any kept edit does.
    merges = merges.filter { (_, work) -> !work.isApplying }
    putBackJobs.cancel()
    putBackJobs = SupervisorJob()
    joined.values.forEach { it.stop() }
    joined.clear()
    (opener ?: session)?.let {
      left = WeakReference(it.connection)
      it.stop()
    }
    opener = null
  }

  /**
   * Another open project is to be shown (a project tab, or a row of the project widget's popup).
   * The backend lists every open project on the one connection, so the project gets a session of
   * its own on it the first time, and after that the screen only changes which session it shows: no
   * new connection, nothing the backend could refuse. Every project stays live.
   *
   * ponytail: the tool window layout on screen is one for all projects (`ToolWindowState` belongs
   * to the screen); give each session its own when that matters. The first project of a link keeps
   * the link's own editors key, the others get `<key>:<host path>`.
   */
  private fun switchProject(current: Attempt, hostPath: String) {
    if (attempt?.link != current.link) return
    val shown = session
    val target = sessionFor(current, hostPath) ?: return
    if (session === target) return
    // A closed project's session goes with its tab; the one that opened the connection stays.
    val open = shown?.state?.value?.project?.openProjects.orEmpty().map { it.hostPath }
    joined.entries
      .filter { (path, session) -> session !== target && open.isNotEmpty() && path !in open }
      .forEach { (path, session) ->
        session.stop()
        joined.remove(path)
      }
    val next =
      Attempt(
        current.kind,
        current.link,
        current.text,
        project = hostPath,
        openFile = null,
        resumed = true,
        editorsKey = current.editorsKey,
        tunnel = current.tunnel,
      )
    next.identity = attempt?.identity ?: current.identity
    attempt = next
    handOverFrom = null
    target.restoreFocus()
    session = target
  }

  /**
   * The session that shows the open project at [hostPath], made on the open connection when the
   * project has none yet. It does not change what is on screen.
   */
  private fun sessionFor(current: Attempt, hostPath: String): ClientSession? {
    val first = opener ?: session ?: return null
    // Row 144: the connection is gone (the backend stopped); a session on it would throw.
    if (!first.connection.lifetime.isAlive) {
      println("No session for $hostPath: the connection is closed")
      return null
    }
    return (first.takeIf { it.state.value.project.shownProject == hostPath }
      ?: joined[hostPath]?.takeUnless { it.projectClosed }
      ?: run {
        // A session whose project was closed is never used again: the project opened again
        // starts from an empty screen.
        joined.remove(hostPath)?.stop()
        lateinit var made: ClientSession
        made =
          ClientSession(
            current.link,
            null,
            null,
            openEditors.slot("${current.editorsKey}:$hostPath"),
            hostPath,
            inForeground = { inForeground },
            onProjectSwitch = { path ->
              main.launch {
                // Its project was closed while another one is on screen (the close button of a
                // tab that is not selected): the screen stays, only the session ends.
                if (made.projectClosed && session !== made) {
                  if (joined[hostPath] === made) joined.remove(hostPath)
                  made.stop()
                } else switchProject(current, path)
              }
            },
            sharedConnection = first.connection,
            exitChoices = exitChoices,
            address = { attempt?.hostWithoutPort },
          )
        joined[hostPath] = made
        made.onStartFailure(main) { projectFailed(made) }
        made.start()
        made
      })
  }

  /** [sessionFor] for the screen: a project sliding in next to the one shown needs its session. */
  fun projectSession(hostPath: String): ClientSession? = attempt?.let { sessionFor(it, hostPath) }

  /** The open project [shownSession] shows, e.g. `/work/beta`; null before it knows. */
  fun projectPath(shownSession: ClientSession): String? =
    joined.entries.firstOrNull { it.value === shownSession }?.key
      ?: shownSession.state.value.project.shownProject

  /**
   * "Project closed: beta" over the remaining project after [projectFailed], oldest first; OK takes
   * the first away, so two projects failing together give two messages (row 125).
   */
  internal var closedProjects by mutableStateOf<List<ConnectMessage>>(emptyList())

  /**
   * A project's session failed to start (ConnectionState.startFailure, row 118). As JetBrains
   * Client's IJ Light handover (IjLightHandoverNotifications): the project is closed, as its tab's
   * close button does, through the session that opened the connection (the failed one has no
   * models), and the user is told. The connection's only project shows the same text on the connect
   * page.
   */
  internal fun projectFailed(failed: ClientSession) {
    val current = attempt ?: return
    val first = opener ?: session
    val path = joined.entries.firstOrNull { it.value === failed }?.key
    val firstState = first?.state?.value
    val step =
      failureStep(
        failedPath = path,
        failedIsFirst = failed === first,
        firstName =
          current.project
            ?: failed.state.value.project.shownProject
            ?: failed.state.value.project.projectName,
        failedShown = session === failed,
        openProjects = firstState?.project?.openProjects.orEmpty().map { it.hostPath },
        openerShown = firstState?.project?.shownProject,
        queued = closedProjects,
      )
    when (step) {
      FailureStep.Ignore -> Unit
      is FailureStep.Leave -> {
        leave()
        message = step.message
      }
      is FailureStep.Close -> {
        joined.remove(step.path)
        failed.stop()
        first?.closeProject(step.path)
        step.switchTo?.let { switchProject(current, it) }
        closedProjects = step.closed
      }
    }
  }

  /** Shows the open project at [hostPath] at once (the end of a slide on a phone). */
  fun showProject(hostPath: String) {
    attempt?.let { switchProject(it, hostPath) }
  }

  /** How the open session was opened, for the editor window's place ([WindowBoundsStore]). */
  fun openedAs(): OpenedAs {
    val current = checkNotNull(attempt) { "No connection" }
    val path = wantedProject ?: current.project
    return OpenedAs(current.address, path)
  }

  /**
   * Which project a connection's editors belong to. E.g. `link:192.168.0.105:5990`,
   * `termux:/data/data/com.termux/files/home/intellij/smoke`, `ssh:me@mac.local:/Users/me/smoke`.
   * An SSH link's port is a local forward that changes each time, so SSH uses the host instead.
   */
  private fun editorsKey(
    kind: ConnectionKind,
    link: JoinLink,
    project: String?,
    sshHost: String?,
  ): String =
    when (kind) {
      ConnectionKind.LINK -> "link:${link.host}:${link.port}"
      ConnectionKind.TERMUX -> "termux:${project ?: "/"}"
      ConnectionKind.SSH ->
        "ssh:${requireNotNull(sshHost) { "An SSH connection has a host" }}:${project ?: "/"}"
    }

  private fun onAccepted(current: Attempt, identity: String) {
    if (attempt !== current) return
    opening = null
    switching = null
    accepted = true
    current.identity = identity
    // Another connection than the saved one: after a crash the older one must not come back.
    if (SavedSession.decode(savedSession?.read())?.text != current.text) savedSession?.write("")
    // The SSH page lists the host's projects itself; a forwarded link is no use after a restart.
    if (current.kind == ConnectionKind.SSH) return
    if (current.kind == ConnectionKind.TERMUX) {
      // Started without a project: they get their entries once they are open ([projectsOpen]).
      val project = current.project ?: return
      entryOf(current, termuxName(project), project)?.let(history::save)
    } else {
      // The projects get their entries when the backend lists them ([projectsOpen]).
      val entry = entryOf(current, "${current.link.host}:${current.link.port}", null) ?: return
      if (!history.renew(entry)) history.save(entry)
    }
    saved = history.entries()
  }

  private fun termuxName(project: String) = "$THIS_DEVICE · ${project.substringAfterLast('/')}"

  /** A history entry for [project] on [current], connected now; null before it was accepted. */
  private fun entryOf(current: Attempt, name: String, project: String?): SavedConnection? =
    current.identity?.let { identity ->
      SavedConnection(
        kind = current.kind,
        name = name,
        host = current.link.host,
        port = current.link.port,
        project = project,
        fingerprint = current.link.fingerprint,
        lastLink = current.text,
        identity = identity,
        openFile = current.openFile,
        lastConnected = System.currentTimeMillis(),
      )
    }

  /**
   * Tries [lost]'s link and identity again, after 1 s, 2 s, 4 s, … (at most 10 s apart) until 2
   * minutes of the app being in the foreground have passed ([ForegroundClock]: time in the
   * background, or frozen by the phone, doesn't count), while the old session's screen stays under
   * the reconnect popup; the first session the backend accepts replaces it. The same identity is
   * allowed to use the join token again (docs/split-protocol.md, "Same join token, same client
   * id").
   */
  /** Set by [reconnectOnce] when the backend's certificate changed since the link was made. */
  private var backendRestarted = false

  private fun reconnect(
    lost: Attempt,
    identity: String,
    reason: String,
    /** How long to wait before the first try; see [switchProject]. */
    startAfterMillis: Long = 0,
  ) {
    val certificate = runCatching { ClientCertificate.decode(identity) }.getOrNull()
    if (certificate == null) {
      endSession()
      warn(IdeateBundle.message("connect.lost", reason))
      return
    }
    reconnectJob?.cancel()
    reconnectJob = main.launch {
      delay(startAfterMillis)
      val clock = ForegroundClock()
      val watching = launch { snapshotFlow { inForeground }.collect(clock::inForeground) }
      var pause = 1_000L
      var number = 0
      while (clock.elapsed() < RECONNECT_FOR_MILLIS) {
        lost.tunnel?.refusal?.value?.let { refusal ->
          watching.cancel()
          reconnecting = null
          endSession()
          warn(IdeateBundle.message("connect.lost.ssh", refusal))
          return@launch
        }
        if (!inForeground) {
          // Back in the foreground: try at once.
          snapshotFlow { inForeground }.first { it }
          pause = 1_000L
        }
        number++
        reconnecting = number
        if (reconnectOnce(lost, identity, certificate)) {
          watching.cancel()
          reconnecting = null
          return@launch
        }
        // The backend restarted: a new certificate, so the saved link can never work again.
        if (backendRestarted) {
          watching.cancel()
          reconnecting = null
          endSession()
          when (lost.kind) {
            ConnectionKind.TERMUX -> termuxStatus(lost.project, resumeTried = true)
            ConnectionKind.SSH -> sshController?.openAgain?.invoke()
            // Nothing to ask for the new link.
            ConnectionKind.LINK -> warn(IdeateBundle.message("connect.backend.restarted"))
          }
          return@launch
        }
        delay(pause)
        pause = (pause * 2).coerceAtMost(10_000L)
      }
      watching.cancel()
      reconnecting = null
      endSession()
      warn(
        IdeateBundle.message("connect.lost.reconnect.failed", reason),
      )
    }
  }

  /** One attempt: true once the backend accepted the new session, which then replaces the old. */
  private suspend fun reconnectOnce(
    lost: Attempt,
    identity: String,
    certificate: ClientCertificate,
  ): Boolean {
    val current =
      Attempt(
        lost.kind,
        lost.link,
        lost.text,
        lost.project,
        lost.openFile,
        resumed = true,
        lost.editorsKey,
        lost.tunnel,
      )
    current.identity = identity
    attempt = current
    // A project switch starts from an empty screen: the other project's tree, tabs and tool
    // windows are not this project's, and the new tree would never match the old one, so the old
    // one would stay (seen live: beta's tree under alpha's name). [onAccepted] clears [switching].
    val projectSwitch = switching != null
    val shownTree = if (projectSwitch) null else shownBeforeReconnect()?.tree
    val accepted = CompletableDeferred<Boolean>()
    val candidate =
      ClientSession(
        current.link,
        current.openFile,
        certificate,
        openEditors.slot(current.editorsKey),
        current.project,
        expandedPaths =
          shownTree
            ?.let { tree -> tree.expanded.mapNotNull { tree.nodes[it]?.path }.toSet() }
            .orEmpty(),
        selectedPath = shownTree?.let { tree -> tree.selected?.let { tree.nodes[it]?.path } },
        inForeground = { inForeground },
        onProjectSwitch = projectSwitch(current),
        exitChoices = exitChoices,
        address = { attempt?.hostWithoutPort },
      ) { acceptedCertificate ->
        val encoded = acceptedCertificate.encode()
        main.launch {
          onAccepted(current, encoded)
          accepted.complete(true)
        }
      }
    pending = candidate
    val failure = main.launch {
      candidate.state.first { it.connectionState.connectionLost != null }
      accepted.complete(false)
    }
    candidate.start()
    val connected =
      try {
        accepted.await()
      } finally {
        failure.cancel()
        pending = null
      }
    if (!connected) {
      backendRestarted = isBackendRestart(candidate.state.value.connectionState.connectionLost)
      candidate.stop()
      return false
    }
    handOverFrom = if (projectSwitch) null else shownBeforeReconnect()?.let { candidate to it }
    stopSessions()
    showOpened(candidate)
    return true
  }

  /** What the screen shows of the session being replaced. */
  private fun shownBeforeReconnect(): SessionState? =
    lastShown?.takeIf { it.first === session }?.second ?: session?.state?.value

  private fun openSaved(entry: SavedConnection) {
    if (busy != null) return
    when (entry.kind) {
      ConnectionKind.LINK -> {
        // Shown in the prompt, so that a refused link (the backend restarted) is easy to replace
        // with the new one.
        link = entry.lastLink
        connect(ConnectionKind.LINK, entry.lastLink, project = null, entry.openFile, entry.identity)
        wantedProject = entry.project
      }
      ConnectionKind.TERMUX -> openTermux(entry.project)
      // Never saved (onAccepted); kept for the exhaustive when.
      ConnectionKind.SSH -> page = ConnectPage.SSH
    }
  }

  /**
   * Like Gateway ("Checking for already running IDE Backend"): the backend's status first, so a
   * project that isn't open in the running backend is opened in it ([termuxStatus]).
   */
  private fun openTermux(project: String?) = termuxStatus(project)

  private fun openDiscovered(backend: DiscoveredBackend) {
    if (busy != null) return
    openTermux(backend.project)
  }

  // ---- Termux ----

  /**
   * `intellij-backend status --json`, then Gateway's steps (docs/connections.md, "What tapping an
   * entry does"):
   * - no backend: start one for [project];
   * - a backend without [project]: `start` opens it in that backend, as a second project. One
   *   backend serves all its projects over one connection and one join link, so the session then
   *   shows [project] (ClientSession's `project`);
   * - [project] is open: resume with our own identity for this backend, if we have one, so our own
   *   earlier connection isn't taken for another device; else connect, asking "Take over?" first
   *   when another client is connected. [takingOver]: the user already chose to. [resumeTried]: the
   *   backend refused our identity, so don't try it again.
   *
   * Without a [project] (New Project, Clone Repository, a backend nobody has joined): the backend
   * that runs, else one started without a project, which opens IntelliJ's Home once we join.
   * [firstAction] is run there once.
   */
  private fun termuxStatus(
    project: String?,
    takingOver: Boolean = false,
    resumeTried: Boolean = false,
    started: Boolean = false,
    firstAction: String? = null,
  ) {
    val termux = requireTermux()
    if (!termux.hasPermission) return termux.requestPermission()
    question = null
    busy = IdeateBundle.message("connect.termux.retrieving.link")
    step(project, IdeateBundle.message("connect.termux.retrieving.link"))
    termux.run(listOf("status", "--json")) { result ->
      busy = null
      result.fold(
        onSuccess = { output ->
          val status = parseStatus(output.stdout)
          when {
            output.exitCode != 0 || status == null ->
              failLogged(
                IdeateBundle.message("connect.termux.status.failed"),
                "intellij-backend status failed (exit ${output.exitCode}): ${output.stderr.ifBlank { output.stdout }}",
              )
            // Like Gateway: opening a project whose backend isn't running starts it.
            !status.flag("running") ->
              if (project != null || startsWithoutProject)
                startInTermux(project, takingOver, resumeTried, firstAction = firstAction)
              else inform(IdeateBundle.message("connect.termux.not.running"))
            // After `start` the project is open, whatever its path looks like here: no second
            // `start`, which would loop.
            project != null && !started && openProject(status, project, started) == null ->
              startInTermux(
                project,
                takingOver,
                resumeTried,
                onRunningBackend = true,
                firstAction = firstAction,
              )
            else -> {
              val shown =
                project?.let { openProject(status, it, started) }
                  ?: openProjects(status).firstOrNull()
              if (shown == null && project != null)
                failLogged(
                  IdeateBundle.message("connect.termux.no.project"),
                  "intellij-backend status names no project: ${output.stdout}",
                )
              else joinTermux(status, shown, takingOver, resumeTried, firstAction)
            }
          }
        },
        onFailure = { failure -> fail(failure.message ?: failure.toString()) },
      )
    }
  }

  /**
   * [project] is open in the running backend that [status] describes, null: none is; see
   * [termuxStatus].
   */
  private fun joinTermux(
    status: JsonObject,
    project: String?,
    takingOver: Boolean,
    resumeTried: Boolean,
    firstAction: String?,
  ) {
    val joinLink = status.getValue("joinLink").jsonPrimitive.content
    val backend = runCatching { JoinLink.parse(joinLink) }.getOrNull()
    // The newest identity this backend accepted from us, from any of its projects' entries: the
    // backend has one controller connection for all its projects. Not when taking the backend back
    // from another client: it refuses our old identity then.
    val ours =
      if (resumeTried || takingOver || backend == null) null
      else
        saved
          .filter {
            it.kind == ConnectionKind.TERMUX &&
              it.fingerprint == backend.fingerprint &&
              it.port == backend.port
          }
          .maxByOrNull { it.lastConnected }
    val openFile =
      saved.firstOrNull { it.kind == ConnectionKind.TERMUX && it.project == project }?.openFile
    step(project, IdeateBundle.message("connect.progress.connecting"))
    when {
      ours != null ->
        connect(
          ConnectionKind.TERMUX,
          ours.lastLink,
          project,
          openFile,
          ours.identity,
          resumed = true,
          firstAction = firstAction,
        )
      takingOver || !status.flag("controllerConnected") ->
        connectTermux(joinLink, project, firstAction)
      else ->
        question =
          Question(
            if (project == null) IdeateBundle.message("connect.take.over.no.project")
            else
              IdeateBundle.message(
                "connect.take.over.project",
                termuxDetails[project]?.name ?: project.trimEnd('/').substringAfterLast('/'),
              ),
            IdeateBundle.message("connect.take.over"),
            title = IdeateBundle.message("connect.take.over.title"),
          ) {
            connectTermux(joinLink, project, firstAction)
          }
    }
  }

  /**
   * The projects open in the backend: `projects[].projectPath`, or `project` from an
   * `intellij-backend` without `projects`.
   */
  private fun openProjects(status: JsonObject): List<String> =
    status["projects"]?.jsonArray?.mapNotNull {
      it.jsonObject["projectPath"]?.jsonPrimitive?.contentOrNull
    } ?: listOfNotNull(status["project"]?.jsonPrimitive?.contentOrNull)

  /**
   * [wanted]'s entry in `projects`, as the backend names it. `start` resolves symlinks, so after it
   * ([started]) `~/storage/shared/Files/Projects/Xflow/commons` is listed as
   * `/storage/emulated/0/Files/Projects/Xflow/commons`: then the one project with the same folder
   * name, else `project`, the backend's last opened. Null: not open.
   */
  private fun openProject(status: JsonObject, wanted: String, started: Boolean): String? =
    openProjectPath(
      openProjects(status),
      status["project"]?.jsonPrimitive?.contentOrNull,
      wanted,
      started,
    )

  /** The [opening] popup's next step for [project]. */
  private fun step(project: String?, detail: String, cancellable: Boolean = false) {
    opening = OpeningProgress(project ?: "Termux", detail, cancellable)
  }

  /**
   * `intellij-backend start [<project>]`: starts a backend, or opens [project] in the running one;
   * then [termuxStatus] again to connect.
   */
  private fun startInTermux(
    project: String?,
    takingOver: Boolean = false,
    resumeTried: Boolean = false,
    /** The backend already serves another project; Cancel must not stop it. */
    onRunningBackend: Boolean = false,
    firstAction: String? = null,
  ) {
    if (busy != null || starting != null) return
    message = null
    val start = Start(project, onRunningBackend)
    starting = start
    step(
      project,
      IdeateBundle.message("connect.termux.initializing"),
      cancellable = true,
    )
    requireTermux().run(listOfNotNull("start", project)) { result ->
      if (starting !== start) return@run
      starting = null
      result.fold(
        onSuccess = { output ->
          when (output.exitCode) {
            0 -> termuxStatus(project, takingOver, resumeTried, started = true, firstAction)
            Termux.EXIT_SETTINGS_IN_USE ->
              fail(
                output.stderr.trim().ifEmpty {
                  IdeateBundle.message("connect.termux.settings.in.use")
                },
              )
            else ->
              failLogged(
                IdeateBundle.message("connect.termux.start.failed"),
                "intellij-backend start failed (exit ${output.exitCode}): ${output.stderr}",
              )
          }
        },
        onFailure = { failure -> fail(failure.message ?: failure.toString()) },
      )
    }
  }

  /** The red square next to a running project. */
  private fun stopTermux() {
    if (busy != null || stopping != null) return
    stopping = localBackends.firstOrNull()?.project ?: "Termux"
    requireTermux().run(listOf("stop")) { result ->
      stopping = null
      result.fold(
        onSuccess = { output ->
          if (output.exitCode != 0)
            failLogged(
              IdeateBundle.message("connect.stop.failed"),
              "intellij-backend stop failed (exit ${output.exitCode}): ${output.stderr}",
            )
        },
        onFailure = { failure -> fail(failure.message ?: failure.toString()) },
      )
      refresh()
    }
  }

  /**
   * Like Gateway's Cancel: stops the backend that `start` is bringing up. A backend that already
   * served another project keeps running; the app only stops waiting.
   */
  private fun cancelStart() {
    opening = null
    // A first connection still waiting for the backend: stop it, no message.
    if (!accepted && pending != null) {
      pending?.stop()
      pending = null
      attempt = null
      return
    }
    if (starting?.onRunningBackend == true) {
      starting = null
      return
    }
    stopping = starting?.project ?: "Termux"
    starting = null
    requireTermux().run(listOf("stop")) { result ->
      stopping = null
      result.fold(
        onSuccess = { output ->
          if (output.exitCode == 0) inform(IdeateBundle.message("connect.termux.start.cancelled"))
          else
            failLogged(
              IdeateBundle.message("connect.stop.failed"),
              "intellij-backend stop failed (exit ${output.exitCode}): ${output.stderr}",
            )
        },
        onFailure = { failure -> fail(failure.message ?: failure.toString()) },
      )
    }
  }

  /**
   * A fresh join link from Termux, with a new client identity (resuming with the saved one is
   * [joinTermux]'s job). The backend prints `0.0.0.0` when it listens on every address; from this
   * phone it is `127.0.0.1`.
   */
  private fun connectTermux(printedLink: String, project: String?, firstAction: String?) {
    step(project, IdeateBundle.message("connect.progress.connecting"))
    val text = printedLink.trim().replace("tcp://0.0.0.0:", "tcp://127.0.0.1:")
    val entry = saved.firstOrNull { it.kind == ConnectionKind.TERMUX && it.project == project }
    connect(
      ConnectionKind.TERMUX,
      text,
      project,
      entry?.openFile ?: file.ifBlank { null },
      identity = null,
      firstAction = firstAction,
    )
  }

  // ---- Discovery ----

  /** Asks Termux for its backend (docs/connections.md, "Discovery"). */
  fun refresh() {
    termuxAccess = termux?.let {
      when {
        !it.isInstalled -> TermuxAccess.NOT_INSTALLED
        !it.hasPermission -> TermuxAccess.NO_PERMISSION
        else -> TermuxAccess.READY
      }
    }
    if (termuxAccess != TermuxAccess.READY) {
      localBackends = emptyList()
      return
    }
    requireTermux().run(listOf("status", "--json")) { result ->
      result.fold(
        onSuccess = { output ->
          val status = parseStatus(output.stdout)
          when {
            output.exitCode != 0 || status == null ->
              failLogged(
                IdeateBundle.message("connect.termux.status.failed"),
                "intellij-backend status failed (exit ${output.exitCode}): ${output.stderr.ifBlank { output.stdout }}",
              )
            status.flag("running") -> {
              val port = status.getValue("port").jsonPrimitive.int
              val joinLink = status.getValue("joinLink").jsonPrimitive.content
              val backends =
                openProjects(status).map { project ->
                  DiscoveredBackend(
                    termuxName(project),
                    port,
                    project,
                    joinLink,
                  )
                }
              // Nobody has joined it yet: a row all the same, so that it can be stopped.
              localBackends = backends.ifEmpty {
                listOf(DiscoveredBackend(THIS_DEVICE, port, null, joinLink))
              }
            }
            else -> localBackends = emptyList()
          }
          readTermuxDetails()
        },
        onFailure = { failure -> fail(failure.message ?: failure.toString()) },
      )
    }
    askWhetherItStartsWithoutProject()
  }

  /** Until it answers, and when it can't, the page has only Open: nothing is said about it. */
  private fun askWhetherItStartsWithoutProject() {
    if (startsWithoutProject) return
    requireTermux().run(listOf("help")) { result ->
      result
        .onSuccess { startsWithoutProject = Termux.startsWithoutProject(it) }
        .onFailure { println("intellij-backend help failed: ${it::class.simpleName}") }
    }
  }

  /** Names, branches and icons for the rows, which show already: a failure only leaves them out. */
  private fun readTermuxDetails() {
    val savedPaths = saved.filter { it.kind == ConnectionKind.TERMUX }.mapNotNull { it.project }
    val paths = (localBackends.mapNotNull { it.project } + savedPaths).distinct()
    if (paths.isEmpty()) return
    requireTermux().readDetails(paths) { result ->
      result
        .onSuccess { termuxDetails = it }
        .onFailure { println("Names, branches and icons not read: ${it::class.simpleName}") }
    }
  }

  private fun parseStatus(stdout: String): JsonObject? = runCatching {
    Json.parseToJsonElement(stdout).jsonObject
  }
    .getOrNull()

  private fun JsonObject.flag(key: String) = get(key)?.jsonPrimitive?.booleanOrNull == true
}

/**
 * The connections window: the connect screen under the window's title bar strip. It stays as it is
 * while a session is open; the session shows in its own window ([EditorApp]). Fonts and icons come
 * from the platform; [modifier] goes inside the window background (Android: the system bar insets).
 */
@Composable
fun ConnectApp(controller: ConnectController, fonts: ClientFonts, modifier: Modifier = Modifier) {
  // The zoom's keys come only to a window with something focused, which no page but This device
  // has.
  val focus = remember { FocusRequester() }
  Box(
    Modifier.fillMaxSize()
      .background(Gateway.background)
      .onPreviewKeyEvent(IdeScale::onKey)
      .focusRequester(focus)
      .focusTarget(),
  ) {
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(Unit) { controller.refresh() }
    Column(modifier) {
      // Where the app draws the window's title bar (ui/TitleBar.kt): a strip titled "Ideate" that
      // drags
      // the window, with IntelliJ's welcome screen separator under it.
      if (LocalTitleBarArea.current != null) {
        TitleBarSpacer("Ideate")
        Box(Modifier.fillMaxWidth().height(1.dp).background(Gateway.divider))
      }
      ConnectScreen(controller.screenState(), controller.actions, fonts)
    }
  }
}

/**
 * How long after the new session says it has loaded that panels it hasn't sent anything for show
 * its (empty) value: the status bar and breadcrumbs arrive a little after the project loads.
 */
private const val SETTLE_MS = 2_000L

/** How often an SSH host is asked for the backend while the connection is down. */
private const val MOVED_LOOK_MILLIS = 10_000L

/** How often the files with unconfirmed edits are looked at. */
private const val UNCONFIRMED_EDITS_MILLIS = 1_000L

/** How long the UI thread waits for them when the app stops; Android gives it 5 s and more. */
private const val EDITS_AT_STOP_MILLIS = 1_000L

/** After that, the project name, tree and terminals show the new value even if none came. */
private const val FORCE_MS = 15_000L

/** How long the merge window waits for the file to be on disk. */
private const val SAVE_SHOWN_MS = 5_000L

/**
 * The editor window for [session]: the IDE screen, which paints its own background (with the
 * project tint) and takes [modifier] inside it. Back does what the window's close button does; once
 * the session has ended the platform closes this window, and the connections window is there again.
 */
@Composable
fun EditorApp(
  controller: ConnectController,
  session: ClientSession,
  fonts: ClientFonts,
  modifier: Modifier = Modifier,
  /** Returns once the window has the size the project's tool windows are laid out in. */
  awaitWindowPlace: suspend (projectId: String) -> Unit = {},
) {
  BoxWithConstraints(Modifier.fillMaxSize().background(Islands.windowBackground)) {
    val phone = screenLayout() != ScreenLayout.WIDE
    // collectAsState alone keeps the old session's last value for a frame after [session] changes,
    // which looked like "the new session has sent everything"; so read the value itself. Reading
    // the collected value is what makes this recompose on a change.
    val collected by session.state.collectAsState()
    val current = collected.let { session.state.value }
    val source = controller.handOverFrom
    val previous = source?.second
    // False for a frame after a reconnect: the screen still has the old session.
    val incoming = source?.first === session
    var switched by remember(previous) { mutableStateOf(emptySet<String>()) }
    var settled by remember(previous) { mutableStateOf(false) }
    var forced by remember(previous) { mutableStateOf(false) }
    LaunchedEffect(previous, incoming && current.loaded) {
      if (previous != null && incoming && current.loaded) {
        delay(SETTLE_MS)
        settled = true
        delay(FORCE_MS)
        forced = true
      }
    }
    val handedOver = previous?.let {
      handOver(it, if (incoming) current else SessionState(), switched, settled, forced)
    }
    val shown = handedOver?.shown ?: current
    // A session that broke clears its own state; keep showing what was there before.
    val state =
      if (current.connectionState.connectionLost != null)
        controller.lastShown
          ?.takeIf { it.first === session }
          ?.second
          // Windows of their own would stay above the reconnect message.
          ?.let {
            it.copy(
              breakpoints = it.breakpoints.copy(breakpointsDialog = BreakpointsDialogState()),
              debug = it.debug.copy(evaluateDialog = null, valueWindows = emptyList()),
            )
          } ?: shown
      else shown
    if (current.connectionState.connectionLost == null && (source == null || incoming))
      controller.lastShown = session to shown
    LaunchedEffect(handedOver?.switched, handedOver?.done) {
      handedOver?.let {
        switched = it.switched
        if (it.done) controller.handOverFrom = null
      }
    }
    LocalBackHandler.current(true) { controller.closeEditorWindow() }
    LaunchedEffect(current.connectionState.connectionLost) {
      current.connectionState.connectionLost?.let(controller::connectionLost)
    }
    LaunchedEffect(session, current.connectionState.disconnected) {
      if (current.connectionState.disconnected) controller.limitResume(session)
    }
    // The last project closed: the connect screen is Ideate's welcome (docs/deviations.md D15).
    LaunchedEffect(current.exited) { if (current.exited) controller.leave() }
    MissedDownloads(session, current.loaded)
    LaunchedEffect(
      session,
      current.project.openProjects,
      current.project.shownProject,
      current.loaded,
      current.project.welcomeProject,
      controller.isAccepted,
    ) {
      val shown = controller.projectPath(session)
      // The welcome project (IntelliJ IDEA Home) is no project to come back to.
      val open =
        current.project.openProjects.filterNot {
          current.project.welcomeProject && it.hostPath == shown
        }
      controller.projectsOpen(open, shown, current.loaded)
      controller.putEditsBack()
    }
    val windows = remember {
      ToolWindowState().also { opened ->
        controller.restoredWindows?.let {
          opened.restore(it, toolWindowButtons(state.toolWindowsState.toolWindows))
        }
      }
    }
    controller.windows = windows
    // A phone has no project tabs: the projects are pages that slide, title bar included, as
    // the island pages do (SlidePager). A drag that starts on the title bar moves them with the
    // finger; a project chosen in the project popup slides in as well. The wide layout goes
    // through the pager too: the screen, with an open Settings window, stays when a tablet is
    // turned.
    val titleBar = remember { ProjectSwipeArea() }
    // The focus, for the project's frame on the backend, as JetBrains Client sends its frame's. No
    // size: deviation D1 (docs/deviations.md). Here and not in the screen: the wide layout has one
    // screen for all projects, and while a phone's pages slide two of them are there.
    ReportAppFocus(session, ClientSession::setFrameFocused)
    SlidePager(
      current = session,
      neighbour = { step ->
        neighbourProject(state.project.openProjects, controller.projectPath(session), step)
          ?.let(controller::projectSession)
      },
      order = { shownSession ->
        state.project.openProjects.indexOfFirst {
          it.hostPath == controller.projectPath(shownSession)
        }
      },
      onShow = { target -> controller.projectPath(target)?.let(controller::showProject) },
      canSlide = { down, _ ->
        phone &&
          state.project.openProjects.size > 1 &&
          down.y >= titleBar.top &&
          down.y <= titleBar.bottom
      },
      // Shows in the gap and behind the rounded corners while the projects slide.
      modifier = Modifier.fillMaxSize().background(Islands.islandBackground),
      slides = phone,
    ) { shownSession, radius ->
      // The project sliding in or out shows its own state.
      val shownState =
        if (shownSession === session) state else shownSession.state.collectAsState().value
      val shape = RoundedCornerShape(radius)
      Box(Modifier.fillMaxSize().clip(shape)) {
        CompositionLocalProvider(LocalProjectSwipeArea provides titleBar) {
          WatchDragArea {
            ClientScreen(
              shownState,
              shownSession,
              insets = modifier,
              windows = windows,
              windowsRestored = controller.restoredWindows != null,
              awaitWindowPlace = awaitWindowPlace,
            )
          }
        }
        // An outline while the project slides, fading in and out with the corners: the backdrop
        // alone is nearly the editor's colour, so the gap would not show between two editors.
        if (radius > 0.dp)
          Box(
            Modifier.matchParentSize()
              .border(
                1.dp,
                Islands.controlBorder.copy(alpha = radius / Islands.islandRadius),
                shape,
              ),
          )
      }
    }
    // The connection's first project failed to start (row 118); the joined ones close themselves.
    LaunchedEffect(current.connectionState.startFailure) {
      if (current.connectionState.startFailure != null) controller.projectFailed(session)
    }
    controller.joinFailed?.let { failed ->
      val close = { controller.joinFailed = null }
      MessageDialog(
        failed.title,
        failed.text,
        failed.kind,
        listOf(DialogAction(IdeateBundle.message("dialog.close"), onClick = close)),
        onCancel = close,
      )
    }
    controller.closedProjects.firstOrNull()?.let { closed ->
      MessageDialogOk(closed) { controller.closedProjects = controller.closedProjects.drop(1) }
    }
    controller.shownText?.let { text ->
      val close = { controller.shownText = null }
      KeptEditsDialog(text.kept, text.typed, close) {
        close()
        controller.discard(text)
      }
    }
    val scheme = session.state.collectAsState().value.scheme
    controller.merges
      .firstOrNull { (edit) -> edit.project == controller.projectPath(session) }
      ?.takeIf { scheme != null }
      ?.let { (_, work) ->
        key(work) {
          MergeWindow(
            work,
            checkNotNull(scheme) { "Checked above" },
            apply = { controller.applyMerge(work, it) },
            close = { controller.closeMerge(work) },
            keepDeleted = { controller.keepDeleted(work) },
          )
        }
      }
    controller.reconnecting?.let { attemptNumber ->
      val project = controller.switching
      if (project != null)
        StartProgress(
          IdeateBundle.message("connect.reconnect.opening.project"),
          IdeateBundle.message("connect.reconnect.detail"),
          fonts,
          onCancel = controller::leave,
        )
      else
        StartProgress(
          IdeateBundle.message("connect.reconnect.title"),
          IdeateBundle.message("connect.reconnect.attempt", attemptNumber.toString()),
          fonts,
          onCancel = controller::leave,
        )
    }
  }
}

/**
 * Which of the backend's [open] projects is [wanted] (see `ConnectController.openProject`);
 * [lastOpened] is status's `project`.
 */
internal fun openProjectPath(
  open: List<String>,
  lastOpened: String?,
  wanted: String,
  started: Boolean,
): String? {
  fun withoutSlash(path: String) = path.trimEnd('/')
  open
    .firstOrNull { withoutSlash(it) == withoutSlash(wanted) }
    ?.let {
      return it
    }
  if (!started) return null
  val name = withoutSlash(wanted).substringAfterLast('/')
  return open.singleOrNull { withoutSlash(it).substringAfterLast('/') == name } ?: lastOpened
}

/** What [ConnectController.projectFailed] does with a project whose session failed to start. */
internal sealed interface FailureStep {
  /** The project was closed already. */
  data object Ignore : FailureStep

  /** No project is left to show: back to the connect page, which shows [message]. */
  data class Leave(val message: ConnectMessage) : FailureStep

  /**
   * Close the project at [path] through the first session, show [switchTo] when not null, and queue
   * the messages [closed] (the ones already queued plus this one).
   */
  data class Close(val path: String, val switchTo: String?, val closed: List<ConnectMessage>) :
    FailureStep
}

/**
 * The decision of [ConnectController.projectFailed]. [failedPath] is the failed joined project's
 * path, null when it is not (or no longer) joined; [openProjects] are the backend's open projects
 * as the first session sees them, [openerShown] the first session's own project, which stays set
 * after that project was closed. When the failed project is on screen ([failedShown]), the screen
 * goes to [openerShown] if it is still open, else to another open project (row 126); with none
 * left, back to the connect page. Example: alpha (first, closed by the user) and beta open, gamma
 * fails while shown → close gamma, show beta.
 */
internal fun failureStep(
  failedPath: String?,
  failedIsFirst: Boolean,
  firstName: String?,
  failedShown: Boolean,
  openProjects: List<String>,
  openerShown: String?,
  queued: List<ConnectMessage>,
): FailureStep {
  if (failedPath == null)
    return if (failedIsFirst) FailureStep.Leave(closedProjectMessage(firstName))
    else FailureStep.Ignore
  val message = closedProjectMessage(failedPath)
  if (!failedShown) return FailureStep.Close(failedPath, null, queued + message)
  val stillOpen = openProjects.filter { it != failedPath }
  val target = openerShown?.takeIf { it in stillOpen } ?: stillOpen.firstOrNull()
  return if (target == null) FailureStep.Leave(message)
  else FailureStep.Close(failedPath, target, queued + message)
}

/**
 * What JetBrains Client says when a project cannot be prepared for the remote session
 * (PlatformFrontendSplitConnectionBundle `ij.light.handover.failed.title` / `.by.client`), e.g.
 * title `Project closed: beta` for `/work/beta`.
 */
/**
 * JetBrains Client's window for a link that failed while a session is open (issue 457): the
 * backend's DECLINED (a join token works once) reads as the client's "Connection Declined by Host:
 * User Declined"; any other failure keeps its own text.
 */
internal fun joinFailedMessage(lost: String) =
  ConnectMessage(
    if ("DECLINED" in lost) IdeateBundle.message("connect.join.declined")
    else IdeateBundle.message("connect.failed", lost),
    MessageKind.INFORMATION,
    IdeateBundle.message("connect.join.failed.title"),
  )

/**
 * What to do about a link the backend didn't accept (issue 510), by why [lost] says it failed; null
 * for a reason without an answer. A join token works once: when another client has connected since,
 * the backend declines ours, saved identity or not.
 */
internal fun linkFailedText(link: JoinLink, lost: String): String? {
  val address = "${link.host}:${link.port}"
  val reason =
    when {
      WireStatus.USER_DECLINED.name in lost ->
        IdeateBundle.message("connect.link.declined", address)
      isBackendRestart(lost) -> IdeateBundle.message("connect.link.restarted", address)
      "ConnectException" in lost -> IdeateBundle.message("connect.link.not.running", address)
      else -> return null
    }
  return reason + "\n\n" + IdeateBundle.message("connect.link.get.new")
}

internal fun closedProjectMessage(project: String?) =
  ConnectMessage(
    IdeateBundle.message("project.closed.message"),
    MessageKind.ERROR,
    // The first project's path is unknown before its models: then only
    // "Project closed".
    title =
      project?.let {
        IdeateBundle.message("project.closed.title", it.trimEnd('/').substringAfterLast('/'))
      } ?: IdeateBundle.message("project.closed.title.no.name"),
  )
