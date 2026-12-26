package io.github.safeuq.ideate.client.connect

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.ssh.HiddenRecentProjects
import io.github.safeuq.ideate.client.ssh.HostKeyCheck
import io.github.safeuq.ideate.client.ssh.HostStatus
import io.github.safeuq.ideate.client.ssh.IdeateKey
import io.github.safeuq.ideate.client.ssh.InstalledIde
import io.github.safeuq.ideate.client.ssh.KnownHosts
import io.github.safeuq.ideate.client.ssh.LaunchFailure
import io.github.safeuq.ideate.client.ssh.LoginMethod
import io.github.safeuq.ideate.client.ssh.OpenSshFiles
import io.github.safeuq.ideate.client.ssh.OpenSshKeyState
import io.github.safeuq.ideate.client.ssh.OpenSshPublicKey
import io.github.safeuq.ideate.client.ssh.RecentProject
import io.github.safeuq.ideate.client.ssh.RemoteFolder
import io.github.safeuq.ideate.client.ssh.RemoteHost
import io.github.safeuq.ideate.client.ssh.RemoteHostException
import io.github.safeuq.ideate.client.ssh.RunningBackend
import io.github.safeuq.ideate.client.ssh.SecretNames
import io.github.safeuq.ideate.client.ssh.SecretStore
import io.github.safeuq.ideate.client.ssh.SshHostEntry
import io.github.safeuq.ideate.client.ssh.SshHosts
import io.github.safeuq.ideate.client.ssh.SshLogins
import io.github.safeuq.ideate.client.ssh.SshPortForwarder
import io.github.safeuq.ideate.client.ssh.SshSession
import io.github.safeuq.ideate.client.ui.dialog.MessageKind
import java.security.PublicKey
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import net.schmizz.sshj.userauth.UserAuthException

/** What the platform gives the SSH page (docs/ssh-connections.md, "Design"). */
class SshSetup(
  /** The saved hosts. */
  val hosts: StoredText,
  /** Ideate's known_hosts. */
  val knownHosts: StoredText,
  /** Rows removed from Recent Projects ([HiddenRecentProjects]), e.g. `hidden-projects.json`. */
  val hiddenProjects: StoredText,
  val secrets: SecretStore,
  /**
   * The user's `~/.ssh`: the desktop's own, or Termux's on Android. Asked each time it is needed,
   * because on Android it exists only while Termux is installed and has the permission. Null when
   * OPEN_SSH isn't offered. Its `read` may block, so it is only used on background threads.
   */
  val openSsh: () -> OpenSshFiles?,
  /** The OPEN_SSH radio button's text. */
  val openSshLabel: String = IdeateBundle.message("ssh.openssh.label"),
  /** Names `~/.ssh` in the New Connection dialog: `~/.ssh`, or `Termux's ~/.ssh`. */
  val openSshFolder: String = "~/.ssh",
  /** The sentence that says how to make a key, shown when `~/.ssh` has none. */
  val openSshMakeKeyAdvice: String = IdeateBundle.message("ssh.openssh.make.key"),
  /** Whether OPEN_SSH, when offered, is the log-in method a new connection starts with. */
  val openSshIsDefault: Boolean = false,
  /** More trusted known_hosts text (`~/.ssh/known_hosts`). Background threads only. */
  val alsoKnownHosts: () -> String? = { null },
  /** Picks the worker or the shell for a connected host (RemoteHosts.forSession). */
  val remoteHostFor: (SshSession) -> RemoteHost,
  /** Ends Ideate's public key line, like ssh-keygen's user@host: `Pixel 3a`, `safeuq-mac`. */
  val deviceName: String,
  /**
   * This computer as a host, for the desktop's This device page: the same scripts run by the local
   * `/bin/sh` (docs/local-backends.md). Null where there is none (Windows, Android).
   */
  val localHost: (() -> RemoteHost)? = null,
  /**
   * A project of [localHost]'s name, branch and icon; null when its folder can't be read. Blocking;
   * one call per project at a time.
   */
  val projectDetails: (projectPath: String) -> ProjectDetails? = ::readProjectDetails,
)

/** [localEntry]'s id: this computer, reached without SSH. */
const val LOCAL_HOST_ID = "local"

/** This computer as a host entry. Never saved to `ssh-hosts.json`. */
val localEntry = SshHostEntry(LOCAL_HOST_ID, "localhost", 0, "", LoginMethod.GENERATED_KEY)

/** A host's line in the SSH page, like Gateway's host panel. */
data class SshHostView(
  val entry: SshHostEntry,
  val phase: Phase,
  /** Why the host is unreachable or needs a log-in, e.g. `Connection refused`. */
  val error: String? = null,
  val projects: List<RecentProject> = emptyList(),
  val ides: List<InstalledIde> = emptyList(),
  /** The host's `$HOME`, e.g. `/Users/me`; null until the first refresh. */
  val home: String? = null,
  /** This computer's backends that none of [projects] runs in: nobody has joined them yet. */
  val unlistedBackends: List<RunningBackend> = emptyList(),
) {
  /** The IDEs that have a backend running. */
  val runningIdes: Set<String>
    get() =
      (projects.filter { it.running }.map { it.idePath } + unlistedBackends.map { it.idePath })
        .toSet()

  enum class Phase {
    /** Gateway's "Connecting…" / "Getting projects…". */
    CONNECTING,
    READY,
    /** Gateway's red "Host unreachable", with Reconnect. */
    UNREACHABLE,
    /** Gateway's "Authenticate…": the password or passphrase isn't saved, or was refused. */
    AUTHENTICATE,
  }
}

/** The log-in method a new connection starts with. */
fun defaultLoginMethod(offersOpenSsh: Boolean, openSshIsDefault: Boolean) =
  if (offersOpenSsh && openSshIsDefault) LoginMethod.OPEN_SSH else LoginMethod.GENERATED_KEY

/** The new-connection form, Gateway's "Connect to SSH". */
data class SshForm(
  val user: String = "",
  val host: String = "",
  val port: String = "22",
  val method: LoginMethod = LoginMethod.GENERATED_KEY,
  /** KEY_FILE: the pasted private key. */
  val privateKey: String = "",
  val passphrase: String = "",
  val password: String = "",
  val savePassword: Boolean = true,
)

sealed interface SshDialog {
  /** Gateway's "Connect to SSH". [publicKey]: Ideate's key to show for GENERATED_KEY. */
  data class NewConnection(
    val form: SshForm,
    val publicKey: String?,
    /** `~/.ssh`'s public key for OPEN_SSH; null until it is asked for. */
    val openSshKey: OpenSshKeyState? = null,
    val checking: Boolean = false,
    val error: String? = null,
  ) : SshDialog

  /** Gateway's "Choose IDE and Project". */
  data class ChooseIde(
    val host: SshHostEntry,
    val ides: List<InstalledIde>,
    val ide: InstalledIde?,
    val projectPath: String,
    /** The host's `$HOME` and the folder browser's top folder (`/`, or Termux's files folder). */
    val home: String,
    val root: String,
    val error: String? = null,
    /**
     * This computer has one IDE: only the folder is asked for, as Open on IntelliJ's welcome screen
     * does.
     */
    val folderOnly: Boolean = false,
    /**
     * New Project and Clone Repository: the backend's action to run once connected. No project
     * directory is asked for.
     */
    val firstAction: String? = null,
  ) : SshDialog

  /** Gateway's "Authentication": [prompt] is `Password:` or `Key passphrase for the file:`. */
  data class Authenticate(val host: SshHostEntry, val prompt: String, val error: String? = null) :
    SshDialog
}

/**
 * Gateway's deploy progress: title "Connecting to IDE Backend", detail the step, e.g. "Starting the
 * IDE Backend".
 */
data class SshProgress(val title: String, val detail: String)

data class SshPageState(
  val hosts: List<SshHostView> = emptyList(),
  /** This computer, for the This device page; null without [SshSetup.localHost]. Not in [hosts]. */
  val local: SshHostView? = null,
  /** [local]'s projects' names, branches and icons by path; they come after the list. */
  val localDetails: Map<String, ProjectDetails> = emptyMap(),
  val dialog: SshDialog? = null,
  val progress: SshProgress? = null,
  /** Host key questions, worded like IntelliJ's SshBundle. */
  val question: Question? = null,
  /** The last message, shown as a popup. */
  val message: ConnectMessage? = null,
  val offersOpenSsh: Boolean = false,
  val openSshLabel: String = "",
  val openSshFolder: String = "",
  val openSshMissingKeyText: String = "",
)

class SshActions(
  /** Gateway's polling: every call refreshes reachable hosts, [includeUnreachable] every third. */
  val poll: (includeUnreachable: Boolean) -> Unit,
  val authenticateHost: (SshHostEntry) -> Unit,
  val reconnect: (SshHostEntry) -> Unit,
  val newConnection: () -> Unit,
  val newProjectOn: (SshHostEntry) -> Unit,
  /** New Project or Clone Repository on this computer: the backend's action of that id. */
  val runWithoutProject: (actionId: String) -> Unit,
  /** A click on, and Stop for, one of [SshHostView.unlistedBackends]. */
  val openBackend: (RunningBackend) -> Unit,
  val stopBackend: (RunningBackend) -> Unit,
  val formChanged: (SshForm) -> Unit,
  val checkAndContinue: () -> Unit,
  val ideChosen: (InstalledIde) -> Unit,
  val projectPathChanged: (String) -> Unit,
  val startAndConnect: () -> Unit,
  val authenticate: (String) -> Unit,
  val cancelDialog: () -> Unit,
  /** OK or Escape on the dialog's error popup: clears the error, the dialog stays. */
  val dialogErrorClosed: () -> Unit,
  val openProject: (SshHostEntry, RecentProject) -> Unit,
  val removeRecent: (SshHostEntry, RecentProject) -> Unit,
  /** Stops a **Running** project's backend, then refreshes the host. */
  val stopProject: (SshHostEntry, RecentProject) -> Unit,
  val removeHost: (SshHostEntry) -> Unit,
  val listFolders: (SshHostEntry) -> (String, (Result<List<Termux.Folder>>) -> Unit) -> Unit,
  val answerQuestion: () -> Unit,
  val cancelQuestion: () -> Unit,
  val cancelProgress: () -> Unit,
  val dismissMessage: () -> Unit,
)

/**
 * The SSH page's logic: saved hosts, their sessions and projects, the new-connection and
 * open-project flows (docs/ssh-connections.md). SSH work runs on a background thread; state changes
 * on the main thread. [connect] hands the forwarded join link to [ConnectController].
 */
class SshController(
  private val setup: SshSetup,
  /**
   * Opens [link]; `hostName` is the SSH host's name, e.g. `me@mac.local`, and `tunnel` what
   * [link]'s port goes through, null for this computer. No `projectPath`: whatever the backend has
   * open. `firstAction` runs once the project is shown. `origin`: of the host that named the link.
   */
  private val connect:
    (
      link: String,
      projectPath: String?,
      hostName: String,
      tunnel: SshPortForwarder?,
      firstAction: String?,
      origin: String?,
    ) -> Unit,
) {
  private val deviceName = setup.deviceName
  var state by
    mutableStateOf(
      SshPageState(
        openSshLabel = setup.openSshLabel,
        openSshFolder = setup.openSshFolder,
        openSshMissingKeyText =
          OpenSshPublicKey.missingText(setup.openSshFolder, setup.openSshMakeKeyAdvice),
      ),
    )
    private set

  private val hosts = SshHosts(setup.hosts)
  private val knownHosts = KnownHosts(setup.knownHosts, setup.alsoKnownHosts)
  private val hidden = HiddenRecentProjects(setup.hiddenProjects)
  private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private val work = Executors.newCachedThreadPool { runnable ->
    Thread(runnable, "ssh").apply { isDaemon = true }
  }
  private val sessions = ConcurrentHashMap<String, SshSession>()
  private val remotes = ConcurrentHashMap<String, RemoteHost>()
  private val forwards = mutableListOf<SshPortForwarder>()
  @Volatile private var pendingAnswer: CompletableFuture<Boolean>? = null
  /** The open-project run the progress popup's Cancel stops. */
  @Volatile private var openRun = 0

  /**
   * Opens the last connected project again with the link its backend has now, as [openProject] did:
   * the backend was restarted (e.g. by Save and restart), so the old link is of no use.
   */
  var openAgain: () -> Unit = {}
    private set

  /**
   * Whether the last connected project's backend listens on another port now, so it was restarted.
   * Gateway watches the backend's pid for this. Blocking; false when the host can't tell.
   */
  var backendMoved: () -> Boolean = { false }
    private set

  val actions =
    SshActions(
      poll = { includeUnreachable -> if (includeUnreachable) refresh() else refreshReachable() },
      authenticateHost = ::askLogin,
      reconnect = { entry -> refreshHost(entry, forceReconnect = true) },
      newConnection = {
        val offered = setup.openSsh() != null
        state = state.copy(offersOpenSsh = offered)
        showNewConnection(
          SshForm(method = defaultLoginMethod(offered, setup.openSshIsDefault)),
        )
      },
      newProjectOn = { entry -> chooseIde(entry) },
      runWithoutProject = { actionId -> chooseIde(localEntry, firstAction = actionId) },
      openBackend = { backend -> openProject(localEntry, backend.idePath, projectPath = null) },
      stopBackend = ::stopBackend,
      formChanged = { form ->
        updateDialog<SshDialog.NewConnection> { it.copy(form = form, error = null) }
      },
      checkAndContinue = ::checkAndContinue,
      ideChosen = { ide -> updateDialog<SshDialog.ChooseIde> { it.copy(ide = ide, error = null) } },
      projectPathChanged = { path ->
        updateDialog<SshDialog.ChooseIde> { dialog ->
          // A listed folder brings its row's IDE; another one can still be chosen.
          val listed = listedOnThisDevice(dialog.host, path)
          val ide = dialog.ides.firstOrNull { it.idePath == listed?.idePath } ?: dialog.ide
          dialog.copy(projectPath = path, ide = ide, error = null)
        }
      },
      startAndConnect = ::startAndConnect,
      authenticate = ::authenticate,
      cancelDialog = { state = state.copy(dialog = null) },
      dialogErrorClosed = {
        updateDialog<SshDialog> { dialog ->
          when (dialog) {
            is SshDialog.NewConnection -> dialog.copy(error = null)
            is SshDialog.ChooseIde -> dialog.copy(error = null)
            is SshDialog.Authenticate -> dialog.copy(error = null)
          }
        }
      },
      openProject = { entry, project -> openProject(entry, project.idePath, project.projectPath) },
      removeRecent = ::removeRecent,
      stopProject = ::stopProject,
      removeHost = ::removeHost,
      listFolders = { entry -> { path, onResult -> listFolders(entry, path, onResult) } },
      answerQuestion = { answer(true) },
      cancelQuestion = { answer(false) },
      cancelProgress = {
        openRun++
        state =
          state.copy(
            progress = null,
            message =
              ConnectMessage(IdeateBundle.message("ssh.cancelled"), MessageKind.INFORMATION),
          )
      },
      dismissMessage = { state = state.copy(message = null) },
    )

  init {
    state =
      state.copy(
        hosts = hosts.entries().map { SshHostView(it, SshHostView.Phase.CONNECTING) },
        local = setup.localHost?.let { SshHostView(localEntry, SshHostView.Phase.CONNECTING) },
      )
  }

  /**
   * Gateway refreshes every 10 s while the page shows (30 s for unreachable hosts); see SshPage.
   */
  fun refresh() {
    hosts.entries().forEach { refreshHost(it, forceReconnect = false) }
    if (setup.localHost != null) refreshHost(localEntry, forceReconnect = false)
  }

  /** Unreachable hosts are retried less often, like Gateway's 30 s. */
  fun refreshReachable() =
    (state.hosts + listOfNotNull(state.local))
      .filter { it.phase != SshHostView.Phase.UNREACHABLE }
      .forEach { refreshHost(it.entry, false) }

  /** Stops forwarding and closes the sessions: when the activity or window goes away. */
  fun close() {
    forwards.forEach { runCatching { it.close() } }
    sessions.values.forEach { runCatching { it.close() } }
    work.shutdownNow()
    main.cancel()
  }

  // ---- Hosts and their projects ----

  private fun refreshHost(entry: SshHostEntry, forceReconnect: Boolean, typed: String? = null) {
    if (forceReconnect) sessions.remove(entry.id)?.let { runCatching { it.close() } }
    setHost(entry) {
      it.copy(
        phase = if (it.phase == SshHostView.Phase.READY) it.phase else SshHostView.Phase.CONNECTING,
      )
    }
    work.execute {
      val result = runCatching {
        // One login shell per refresh (RemoteHost.projectsAndIdes).
        val remote = remoteFor(entry, typed)
        val both = remote.projectsAndIdes()
        Triple(hidden.visible(entry.id, both.recent), both.ides, remote.home())
      }
      main.launch {
        result.fold(
          onSuccess = { (projects, ides, home) ->
            if (entry.id == LOCAL_HOST_ID) {
              val reads = projects.mapNotNull { readDetails(it.projectPath) }
              // Folders that are gone answer within this time, so they don't show for a moment.
              withContext(Dispatchers.Default) {
                withTimeoutOrNull(FOLDER_ANSWER_MILLIS) { reads.joinAll() }
              }
            }
            val running = projects.filter { it.running }.map { it.idePath }.toSet()
            setHost(entry) { shown ->
              SshHostView(
                entry,
                SshHostView.Phase.READY,
                null,
                projects.sortedByDescending { p -> p.dateLastOpened },
                ides,
                home,
                shown.unlistedBackends.filter { it.idePath !in running },
              )
            }
            if (entry.id == LOCAL_HOST_ID)
              findUnlistedBackends(ides.map { it.idePath }.filter { it !in running })
          },
          onFailure = { failure ->
            setHost(entry) { it.copy(phase = phaseOf(failure), error = failure.message) }
          },
        )
      }
    }
  }

  /** After the list is shown, so that it doesn't wait for the launcher. */
  private fun findUnlistedBackends(idePaths: List<String>) {
    work.execute {
      val found = runCatching { remoteFor(localEntry).runningBackends(idePaths) }
      main.launch {
        found
          .onSuccess { backends -> setHost(localEntry) { it.copy(unlistedBackends = backends) } }
          .onFailure { println("Can't look for running backends: ${it.javaClass.name}") }
      }
    }
  }

  /**
   * Projects whose files are being read: one on a network folder that hangs is asked only once. One
   * that can't be read stays in here, so it isn't tried again until Ideate restarts.
   */
  private val detailsBeingRead = mutableSetOf<String>()

  /**
   * The read, done when [SshPageState.localDetails] has its result; null while one is under way.
   */
  private fun readDetails(projectPath: String): Job? {
    if (!detailsBeingRead.add(projectPath)) return null
    val done = Job()
    work.execute {
      val details = runCatching { setup.projectDetails(projectPath) }
      main.launch {
        details.getOrNull()?.let { read ->
          detailsBeingRead -= projectPath
          if (state.localDetails[projectPath] != read)
            state = state.copy(localDetails = state.localDetails + (projectPath to read))
        }
        done.complete()
      }
    }
    return done
  }

  private fun phaseOf(failure: Throwable) =
    if (failure is SshLogins.MissingSecret || failure is UserAuthException)
      SshHostView.Phase.AUTHENTICATE
    else SshHostView.Phase.UNREACHABLE

  /**
   * The host's session and RemoteHost, connecting and logging in when needed. Background thread.
   */
  private fun remoteFor(entry: SshHostEntry, typed: String? = null): RemoteHost {
    if (entry.id == LOCAL_HOST_ID) {
      val localHost = checkNotNull(setup.localHost) { "No local host on this platform" }
      return remotes.getOrPut(LOCAL_HOST_ID, localHost)
    }
    val existing = sessions[entry.id]
    if (existing != null && existing.isConnected)
      remotes[entry.id]?.let {
        return it
      }
    val login = SshLogins.resolve(entry, setup.secrets, setup.openSsh(), deviceName, typed)
    val session = SshSession.open(login.host, login.port, login.user, login.logins, hostKeyCheck())
    sessions.put(entry.id, session)?.let { runCatching { it.close() } }
    return setup.remoteHostFor(session).also { remotes[entry.id] = it }
  }

  private fun setHost(entry: SshHostEntry, change: (SshHostView) -> SshHostView) {
    if (entry.id == LOCAL_HOST_ID) {
      state =
        state.copy(local = change(state.local ?: SshHostView(entry, SshHostView.Phase.CONNECTING)))
      return
    }
    val current =
      state.hosts.firstOrNull { it.entry.id == entry.id }
        ?: SshHostView(entry, SshHostView.Phase.CONNECTING)
    val updated = change(current)
    state =
      state.copy(
        hosts =
          if (state.hosts.any { it.entry.id == entry.id })
            state.hosts.map { if (it.entry.id == entry.id) updated else it }
          else state.hosts + updated,
      )
  }

  private fun removeHost(entry: SshHostEntry) {
    hosts.remove(entry, setup.secrets)
    sessions.remove(entry.id)?.let { runCatching { it.close() } }
    remotes.remove(entry.id)
    state = state.copy(hosts = state.hosts.filter { it.entry.id != entry.id })
  }

  private fun removeRecent(entry: SshHostEntry, project: RecentProject) {
    work.execute {
      val result = runCatching {
        val remote = remoteFor(entry)
        val productCode =
          remote.installedIdes().firstOrNull { it.idePath == project.idePath }?.productCode ?: "IU"
        remote.removeRecent(project.projectPath, productCode)
        // The IDE's recentProjects.xml would bring the row back; Ideate hides it instead.
        hidden.hide(entry.id, project.projectPath, System.currentTimeMillis())
      }
      main.launch {
        result.exceptionOrNull()?.let {
          state =
            state.copy(
              message =
                ConnectMessage(
                  IdeateBundle.message(
                    "ssh.remove.failed",
                    project.projectPath,
                    it.message.toString(),
                  ),
                  MessageKind.ERROR,
                ),
            )
        }
        refreshHost(entry, forceReconnect = false)
      }
    }
  }

  private fun stopProject(entry: SshHostEntry, project: RecentProject) =
    stop(entry, project.projectPath) { it.stop(project.idePath, project.projectPath) }

  /** Only the backend the row stands for: another may have taken its place since. */
  private fun stopBackend(backend: RunningBackend) =
    stop(localEntry, "the backend without a project") { remote ->
      if (remote.status(backend.idePath, null)?.appPid == backend.pid)
        remote.stop(backend.idePath, null)
    }

  private fun stop(entry: SshHostEntry, what: String, stop: (RemoteHost) -> Unit) {
    work.execute {
      val result = runCatching { stop(remoteFor(entry)) }
      main.launch {
        result.exceptionOrNull()?.let { failure ->
          println("Couldn't stop $what on ${entry.name}: $failure")
          state =
            state.copy(
              message =
                ConnectMessage(
                  failure.message ?: IdeateBundle.message("connect.stop.failed"),
                  MessageKind.ERROR,
                ),
            )
        }
        refreshHost(entry, forceReconnect = false)
      }
    }
  }

  // ---- Host keys and log-in ----

  /**
   * IntelliJ's host key questions (SshBundle), answered in the page; the SSH thread waits for them.
   * Worded as Gateway's, e.g. "… ssh-ed25519 key fingerprint is c0:ec:02:…:1b:5a." with OK.
   */
  private fun hostKeyCheck() = HostKeyCheck { host, port, key ->
    val type = SshSession.keyType(key)
    val fingerprint = SshSession.fingerprint(key)
    when (knownHosts.check(host, port, key)) {
      KnownHosts.Verdict.KNOWN -> true
      KnownHosts.Verdict.UNKNOWN ->
        ask(unknownHostKeyText(host, port, key), IdeateBundle.message("dialog.ok")).also { trusted
          ->
          if (trusted) knownHosts.trust(host, port, key)
        }
      KnownHosts.Verdict.CHANGED ->
        ask(
            IdeateBundle.message("ssh.host.key.changed", type, fingerprint),
            IdeateBundle.message("ssh.host.key.update"),
            MessageKind.WARNING,
          )
          .also { trusted ->
            if (trusted) {
              knownHosts.forget(host, port)
              knownHosts.trust(host, port, key)
            }
          }
    }
  }

  /** The same check without the questions: only a key the user has trusted. */
  private val knownHostKey = HostKeyCheck { host, port, key ->
    knownHosts.check(host, port, key) == KnownHosts.Verdict.KNOWN
  }

  /**
   * Shows [text] with [confirm] and Cancel; blocks the SSH thread until answered (Gateway: 30 s).
   */
  private fun ask(
    text: String,
    confirm: String,
    kind: MessageKind = MessageKind.QUESTION,
  ): Boolean {
    val answer = CompletableFuture<Boolean>()
    pendingAnswer = answer
    main.launch { state = state.copy(question = Question(text, confirm, kind) { answer(true) }) }
    return runCatching { answer.get(QUESTION_TIMEOUT_SECONDS, TimeUnit.SECONDS) }
      .getOrDefault(false)
      .also {
        main.launch { state = state.copy(question = null) }
      }
  }

  private fun answer(value: Boolean) {
    pendingAnswer?.complete(value)
    pendingAnswer = null
    state = state.copy(question = null)
  }

  /** Gateway's "Authenticate…": asks for what isn't saved, then connects with it. */
  private fun askLogin(entry: SshHostEntry) {
    val prompt =
      if (entry.method == LoginMethod.PASSWORD) IdeateBundle.message("ssh.password.prompt")
      else IdeateBundle.message("ssh.passphrase.prompt")
    state = state.copy(dialog = SshDialog.Authenticate(entry, prompt))
  }

  private fun authenticate(typed: String) {
    val dialog = state.dialog as? SshDialog.Authenticate ?: return
    state = state.copy(dialog = null)
    refreshHost(dialog.host, forceReconnect = true, typed = typed)
  }

  // ---- New connection ----

  private fun showNewConnection(form: SshForm) {
    val publicKey =
      if (form.method == LoginMethod.GENERATED_KEY)
        IdeateKey.get(setup.secrets, "Ideate on $deviceName").publicKey
      else null
    state = state.copy(dialog = SshDialog.NewConnection(form, publicKey))
    if (form.method == LoginMethod.OPEN_SSH) loadOpenSshKey()
  }

  @Volatile private var keyRun = 0

  /** Reads `~/.ssh`'s public key on the worker thread; the dialog shows "Reading…" meanwhile. */
  private fun loadOpenSshKey() {
    val files = setup.openSsh()
    if (files == null) {
      updateDialog<SshDialog.NewConnection> {
        it.copy(
          openSshKey =
            OpenSshKeyState.Failed(
              IdeateBundle.message("ssh.openssh.unavailable", setup.openSshFolder),
            ),
        )
      }
      return
    }
    val run = ++keyRun
    updateDialog<SshDialog.NewConnection> { it.copy(openSshKey = OpenSshKeyState.Loading) }
    work.execute {
      val loaded = OpenSshPublicKey.load(files)
      main.launch {
        if (run == keyRun) updateDialog<SshDialog.NewConnection> { it.copy(openSshKey = loaded) }
      }
    }
  }

  private inline fun <reified T : SshDialog> updateDialog(change: (T) -> SshDialog) {
    val dialog = state.dialog as? T ?: return
    var changed = change(dialog)
    // Switching to OPEN_SSH reads ~/.ssh's key, once, or again after a failed read.
    if (
      dialog is SshDialog.NewConnection &&
        changed is SshDialog.NewConnection &&
        changed.form.method == LoginMethod.OPEN_SSH &&
        dialog.form.method != LoginMethod.OPEN_SSH &&
        (changed.openSshKey == null || changed.openSshKey is OpenSshKeyState.Failed)
    ) {
      state = state.copy(dialog = changed)
      loadOpenSshKey()
      return
    }
    // The generated key's public line is shown as soon as that method is picked.
    if (
      changed is SshDialog.NewConnection &&
        changed.form.method == LoginMethod.GENERATED_KEY &&
        changed.publicKey == null
    ) {
      changed =
        changed.copy(publicKey = IdeateKey.get(setup.secrets, "Ideate on $deviceName").publicKey)
    }
    state = state.copy(dialog = changed)
  }

  /**
   * Gateway's "Check Connection and Continue": saves the host once it logs in, then "Choose IDE and
   * Project".
   */
  private fun checkAndContinue() {
    val dialog = state.dialog as? SshDialog.NewConnection ?: return
    val form = dialog.form
    val port = form.port.trim().toIntOrNull()
    val problem =
      when {
        form.host.isBlank() -> IdeateBundle.message("ssh.form.error.host")
        form.user.isBlank() && form.method != LoginMethod.OPEN_SSH ->
          IdeateBundle.message("ssh.form.error.username")
        port == null || port !in 1..65535 -> IdeateBundle.message("ssh.form.error.port")
        form.method == LoginMethod.KEY_FILE && !form.privateKey.contains("PRIVATE KEY") ->
          IdeateBundle.message("ssh.form.error.private.key")
        form.method == LoginMethod.PASSWORD && form.password.isEmpty() ->
          IdeateBundle.message("ssh.form.error.password")
        else -> null
      }
    if (problem != null) return run { state = state.copy(dialog = dialog.copy(error = problem)) }
    val entry =
      SshHostEntry(
        UUID.randomUUID().toString(),
        form.host.trim(),
        port!!,
        form.user.trim(),
        form.method,
      )
    when (form.method) {
      LoginMethod.KEY_FILE -> {
        setup.secrets.write(SecretNames.key(entry), form.privateKey.trim() + "\n")
        if (form.passphrase.isNotEmpty())
          setup.secrets.write(SecretNames.passphrase(entry), form.passphrase)
      }
      LoginMethod.PASSWORD ->
        if (form.savePassword) setup.secrets.write(SecretNames.password(entry), form.password)
      LoginMethod.GENERATED_KEY,
      LoginMethod.OPEN_SSH -> Unit
    }
    state = state.copy(dialog = dialog.copy(checking = true, error = null))
    val typed = if (form.method == LoginMethod.PASSWORD) form.password else null
    work.execute {
      val result = runCatching {
        val remote = remoteFor(entry, typed)
        // $HOME comes with RemoteHosts' probe; projects and IDEs are one more login shell.
        val both = remote.projectsAndIdes()
        Triple(both.ides, both.recent, remote.home())
      }
      main.launch {
        result.fold(
          onSuccess = { (ides, projects, home) ->
            hosts.save(entry)
            setHost(entry) { SshHostView(entry, SshHostView.Phase.READY, null, projects, ides) }
            showChooseIde(entry, ides, home)
          },
          onFailure = { failure ->
            // Not saved: nothing is kept for a host that never logged in.
            listOf(
                SecretNames.key(entry),
                SecretNames.passphrase(entry),
                SecretNames.password(entry),
              )
              .forEach(setup.secrets::delete)
            sessions.remove(entry.id)?.let { runCatching { it.close() } }
            state =
              state.copy(
                dialog =
                  dialog.copy(
                    checking = false,
                    error = IdeateBundle.message("ssh.check.failed", failure.message.toString()),
                  ),
              )
          },
        )
      }
    }
  }

  private fun showChooseIde(
    entry: SshHostEntry,
    ides: List<InstalledIde>,
    home: String,
    firstAction: String? = null,
  ) {
    val root = if (home.startsWith(TERMUX_FILES)) TERMUX_FILES else "/"
    state =
      state.copy(
        dialog =
          SshDialog.ChooseIde(
            entry,
            ides,
            ides.firstOrNull(),
            projectPath = "",
            home = home,
            root = root,
            error = if (ides.isEmpty()) IdeateBundle.message("ssh.no.ide") else null,
            folderOnly = entry.id == LOCAL_HOST_ID && ides.size == 1 && firstAction == null,
            firstAction = firstAction,
          ),
      )
  }

  /** [path]'s row on the This device page, whether or not [path] ends with a slash. */
  private fun listedOnThisDevice(entry: SshHostEntry, path: String) =
    state.local
      ?.takeIf { entry.id == LOCAL_HOST_ID }
      ?.projects
      ?.firstOrNull { it.projectPath.trimEnd('/') == path.trim().trimEnd('/') }

  /**
   * "+" on a host, Open on the This device page: Choose IDE and Project, or only the folder. With
   * [firstAction] nothing is asked when one IDE has a running backend, or only one is installed
   * (docs/deviations.md D108).
   */
  private fun chooseIde(entry: SshHostEntry, firstAction: String? = null) {
    work.execute {
      val result = runCatching {
        val remote = remoteFor(entry)
        // $HOME comes with RemoteHosts' probe: no extra login shell.
        remote.installedIdes() to remote.home()
      }
      main.launch {
        result.fold(
          onSuccess = { (ides, home) ->
            val running = state.local?.runningIdes.orEmpty()
            val ide = ides.filter { it.idePath in running }.ifEmpty { ides }.singleOrNull()
            if (firstAction != null && ide != null)
              openProject(entry, ide.idePath, projectPath = null, firstAction)
            else showChooseIde(entry, ides, home, firstAction)
          },
          onFailure = { failure ->
            setHost(entry) { it.copy(phase = phaseOf(failure), error = failure.message) }
          },
        )
      }
    }
  }

  private fun startAndConnect() {
    val dialog = state.dialog as? SshDialog.ChooseIde ?: return
    val ide =
      dialog.ide
        ?: return run {
          state =
            state.copy(dialog = dialog.copy(error = IdeateBundle.message("ssh.choose.ide.error")))
        }
    if (dialog.firstAction != null) {
      state = state.copy(dialog = null)
      return openProject(dialog.host, ide.idePath, projectPath = null, dialog.firstAction)
    }
    val path = dialog.projectPath.trim().replaceFirst(Regex("^~(?=/|$)"), dialog.home)
    if (!path.startsWith("/"))
      return run {
        state = state.copy(dialog = dialog.copy(error = IdeateBundle.message("ssh.path.error")))
      }
    state = state.copy(dialog = null)
    val listed = listedOnThisDevice(dialog.host, path)
    openProject(dialog.host, ide.idePath, listed?.projectPath ?: path)
  }

  private fun listFolders(
    entry: SshHostEntry,
    path: String,
    onResult: (Result<List<Termux.Folder>>) -> Unit,
  ) {
    work.execute {
      val result = runCatching {
        remoteFor(entry).listFolders(path).map { folder: RemoteFolder ->
          Termux.Folder(folder.name, folder.isProject, folder.hasFolders, folder.hasHiddenFolders)
        }
      }
      main.launch { onResult(result) }
    }
  }

  // ---- Opening a project ----

  /**
   * Gateway's flow (docs/ssh-connections.md, "Opening a project"): the backend's status; if none
   * runs, start one and poll its status once a second; then forward its port and connect to the
   * forwarded link. Without a [projectPath]: the backend that runs, else one started without a
   * project, which opens IntelliJ's Home; [firstAction] is run there once.
   */
  private fun openProject(
    entry: SshHostEntry,
    idePath: String,
    projectPath: String?,
    firstAction: String? = null,
  ) {
    val run = ++openRun
    val isLocal = entry.id == LOCAL_HOST_ID
    val hostName = if (isLocal) THIS_DEVICE else entry.name
    val ideName =
      (state.hosts + listOfNotNull(state.local))
        .firstOrNull { it.entry.id == entry.id }
        ?.ides
        ?.firstOrNull { it.idePath == idePath }
        ?.name ?: IdeateBundle.message("ssh.the.ide")
    state =
      state.copy(
        progress =
          SshProgress(
            IdeateBundle.message("connect.progress.connecting.to.backend"),
            IdeateBundle.message("ssh.progress.connecting.host"),
          ),
        message = null,
      )
    fun progress(detail: String) = main.launch {
      if (run == openRun)
        state =
          state.copy(
            progress =
              SshProgress(IdeateBundle.message("connect.progress.connecting.to.backend"), detail),
          )
    }
    work.execute {
      val result = runCatching {
        val remote = remoteFor(entry)
        progress(IdeateBundle.message("ssh.progress.checking"))
        var status = anyStatus(remote, hostName, idePath, projectPath)
        // A running backend serves every project it has open over one join link; Gateway's launch
        // for another project hands it to that backend (the launcher exits 0 at once) and the
        // project shows up in projects[].
        fun hasProject(candidate: HostStatus?) =
          candidate?.isReady == true &&
            (projectPath == null ||
              candidate.projects.any { it.projectPath.trimEnd('/') == projectPath.trimEnd('/') })
        val wasRunning = status?.isReady == true
        if (!hasProject(status)) {
          progress(IdeateBundle.message("ssh.progress.starting"))
          val logs = remote.launch(idePath, projectPath)
          progress(IdeateBundle.message("ssh.progress.waiting"))
          val deadline = System.currentTimeMillis() + START_TIMEOUT_MILLIS
          while (!hasProject(status)) {
            check(run == openRun) { "Cancelled" }
            check(System.currentTimeMillis() < deadline) {
              IdeateBundle.message("ssh.start.timeout", (START_TIMEOUT_MILLIS / 60_000).toString())
            }
            Thread.sleep(1_000)
            status = anyStatus(remote, hostName, idePath, projectPath)
            if (!hasProject(status))
              remote
                .launchFailure(logs)
                // Handing the project to the running backend ends the launcher with 0.
                ?.takeUnless { wasRunning && it.exitCode == 0 && !it.settingsInUse }
                ?.let { failure ->
                  throw RemoteHostException(launchFailureMessage(failure, ideName))
                }
          }
        }
        checkNotNull(status)
        val link =
          joinLinkOf(status, projectPath)
            ?: error("The backend for ${projectPath ?: "no project"} has no join link")
        if (
          otherClientConnected(wasRunning, status, projectPath) &&
            !ask(TAKE_OVER, IdeateBundle.message("connect.take.over"))
        )
          return@runCatching null
        val joinLink = JoinLink.parse(link)
        val moved = { hasMoved(entry, hostName, idePath, projectPath, joinLink.port) }
        // This computer's backend already listens on 127.0.0.1: its link is used as is.
        if (isLocal) return@runCatching Opened(link, null, remote.origin, moved)
        progress(IdeateBundle.message("ssh.progress.port.forwarding"))
        val forward = sessions.getValue(entry.id).forward(joinLink.port, hostKeys = knownHostKey)
        synchronized(forwards) { forwards += forward }
        // Gateway's rewrite: same fragment, local loopback port.
        val local = "tcp://127.0.0.1:${forward.localPort}#" + link.substringAfter('#')
        Opened(local, forward, remote.origin, moved)
      }
      main.launch {
        if (run != openRun) return@launch
        state = state.copy(progress = null)
        result.fold(
          // null: the user kept the other client's session.
          onSuccess = { local ->
            local?.let { (link, tunnel, origin, moved) ->
              backendMoved = moved
              openAgain = { openProject(entry, idePath, projectPath) }
              connect(link, projectPath, hostName, tunnel, firstAction, origin)
            }
          },
          onFailure = { failure ->
            println("$hostName: $failure")
            state =
              state.copy(
                message = ConnectMessage(failure.message ?: failure.toString(), MessageKind.ERROR),
              )
          },
        )
      }
    }
  }

  private data class Opened(
    val link: String,
    val tunnel: SshPortForwarder?,
    /** From the same [RemoteHost] as [link]: the entry's host may be another by now. */
    val origin: String?,
    val moved: () -> Boolean,
  )

  private fun joinLinkOf(status: HostStatus, projectPath: String?) =
    status.joinLink?.takeIf { it.isNotEmpty() }
      ?: status.projects
        .firstOrNull { projectPath == null || it.projectPath == projectPath }
        ?.joinLink

  private fun hasMoved(
    entry: SshHostEntry,
    hostName: String,
    idePath: String,
    projectPath: String?,
    port: Int,
  ): Boolean =
    try {
      // Not [remoteFor]: nobody asked for this, so it must not ask for a password or a host key.
      sessions[entry.id]
        ?.takeUnless { it.isConnected }
        ?.let { ended ->
          val again = ended.reopen(knownHostKey)
          sessions[entry.id] = again
          remotes[entry.id] = setup.remoteHostFor(again)
        }
      remotes[entry.id]
        ?.let { anyStatus(it, hostName, idePath, projectPath) }
        ?.takeIf { it.isReady }
        ?.let { joinLinkOf(it, projectPath) }
        ?.let { JoinLink.parse(it).port != port } ?: false
    } catch (failure: Exception) {
      // The network is still down, or the answer can't be read: asked again later.
      println("$hostName: can't ask for the backend of $projectPath: ${failure.javaClass.name}")
      false
    }

  /**
   * Gateway's `HostRunMethods.getAnyStatus`: a failed `status` (e.g. exit 3 with "Problems found
   * loading plugins" while the backend starts) counts as no status, so the open flow launches or
   * keeps polling. The command's output is already logged by ShellHost.checked.
   */
  private fun anyStatus(
    remote: RemoteHost,
    hostName: String,
    idePath: String,
    projectPath: String?,
  ): HostStatus? =
    try {
      remote.status(idePath, projectPath)
    } catch (failure: RemoteHostException) {
      println("anyStatus on $hostName for $projectPath: ${failure.message}")
      null
    }

  /**
   * The launch ended without a backend. An IDE already open with the same settings takes `run` and
   * answers `status` itself, without a link, so without this check the wait runs to its timeout.
   */
  private fun launchFailureMessage(failure: LaunchFailure, ideName: String) =
    if (failure.settingsInUse) IdeateBundle.message("ssh.settings.in.use", ideName)
    else {
      println(
        "The IDE Backend stopped before it was ready (exit code ${failure.exitCode}):\n${failure.output}",
      )
      IdeateBundle.message("ssh.stopped.before.ready")
    }

  private companion object {
    const val QUESTION_TIMEOUT_SECONDS = 120L
    /** The Termux page's words for the same question (ConnectController.termuxStatus). */
    val TAKE_OVER
      get() = IdeateBundle.message("connect.take.over.message")

    const val FOLDER_ANSWER_MILLIS = 500L

    /** Termux's `intellij-backend start` waits up to 180 s; a phone backend can take that long. */
    const val START_TIMEOUT_MILLIS = 180_000L
    const val TERMUX_FILES = "/data/data/com.termux/files"
  }
}

/**
 * Whether [projectPath] on a backend that was already running has another client (Gateway on a
 * laptop, or Ideate on another device): as for Termux's backend, it is handed over only if the user
 * says so. A backend this connection just started has none. Without a [projectPath]: whether any of
 * its projects has one.
 */
internal fun otherClientConnected(
  wasRunning: Boolean,
  status: HostStatus,
  projectPath: String?,
): Boolean =
  wasRunning &&
    status.projects.any {
      (projectPath == null || it.projectPath == projectPath) && it.controllerConnected
    }

/**
 * Gateway's question for a host not in known_hosts, e.g. "The authenticity of host 'mac' cannot be
 * established. ssh-ed25519 key fingerprint is c0:ec:02:…:1b:5a." (the key type as OpenSSH names it,
 * the MD5 fingerprint in colon hex).
 */
internal fun unknownHostKeyText(host: String, port: Int, key: PublicKey): String =
  IdeateBundle.message(
    "ssh.host.key.unknown",
    KnownHosts.pattern(host, port),
    SshSession.keyType(key),
    SshSession.fingerprint(key),
  )
