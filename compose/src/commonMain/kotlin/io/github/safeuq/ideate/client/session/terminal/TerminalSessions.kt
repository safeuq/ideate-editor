package io.github.safeuq.ideate.client.session.terminal

import com.jediterm.core.util.TermSize
import com.jediterm.terminal.TtyConnector
import com.jetbrains.codeWithMe.model.RdTerminalSession
import com.jetbrains.codeWithMe.model.RdTerminalSessionOrigin
import com.jetbrains.codeWithMe.model.RdTerminalSize
import com.jetbrains.codeWithMe.model.terminalModel
import com.jetbrains.rd.ide.model.Solution
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.lifetime.LifetimeDefinition
import com.jetbrains.rd.util.lifetime.isAlive
import com.jetbrains.rd.util.lifetime.onTermination
import com.jetbrains.rd.util.reactive.IScheduler
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.TerminalSessionPersistedTab
import io.github.safeuq.ideate.client.session.queueUnlessStopped
import io.grpc.ManagedChannel
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.future.await
import kotlinx.coroutines.launch

/**
 * The terminal tabs of one project, over `solution.terminalModel.sessions` (spec 3.2), as JetBrains
 * Client's `ThinClientTerminalHost` does: a tab opens by putting an `RdTerminalSession(Client)`
 * into the map under `SessionId#<n>`, and the backend starts a shell for it. Sessions the backend
 * puts there itself (`origin = Host`, e.g. Open in Terminal) get a tab too. Both come through the
 * same `view` callback, which makes the [TerminalTab]. [change] edits the tab list the UI reads.
 * Call [bind] on the rd thread; [open] and [close] too.
 */
internal class TerminalSessions(
  private val scheduler: IScheduler,
  private val change: ((List<TerminalTabState>) -> List<TerminalTabState>) -> Unit,
  private val log: (String) -> Unit,
  measured: TermSize?,
  /** Each tab's links session; null without a project kernel. */
  private val linksSession: TerminalLinksSession? = null,
  /** How IJent's deploy ends (`BackendMachine.outcome`): its machine, or null. */
  private val ijentMachine: () -> CompletableFuture<IjentMachine?> = {
    CompletableFuture.completedFuture(null)
  },
  /** The backend calls a shell's start makes (project options, customization, folder). */
  private val startupBackend: TerminalStartupBackend =
    TerminalStartupBackend({ null }, { null }, { null }),
  /** The project's stored tabs; null stores none. */
  private val tabsStorage: TerminalTabsStorage? = null,
  /** The backend's `HostIdeInfo.rdMachineId`, which stored folders name; null before it came. */
  private val rdMachineId: () -> String? = { null },
  /** What [editorTabs] stores for the tabs in the editor changed. */
  private val editorTabsChanged: () -> Unit = {},
) {
  private var model: com.jetbrains.codeWithMe.model.TerminalModel? = null
  private val tabs = ConcurrentHashMap<String, TerminalTab>()
  private val sessions = ConcurrentHashMap<String, RdTerminalSession>()
  private var counter = 0
  private var solutionLifetime: Lifetime? = null
  private val ijentCounter = AtomicInteger()
  /** IJent tabs by id: each one's lifetime and connector. */
  private val ijentTabs =
    ConcurrentHashMap<String, Pair<LifetimeDefinition, LocalTerminalTtyConnector>>()
  /** What looks for the ports of the shell in each IJent tab, by the tab's id. */
  private val portWatchers = ConcurrentHashMap<String, ProcessPortsWatcher>()
  val ports = TerminalPorts { changed ->
    change { current ->
      current.map {
        if (changed == null || it.id == changed) it.copy(ports = of(it.id)) else it
      }
    }
  }
  /** Tabs [open] shows while they wait for IJent: id to title. */
  private val pending = ConcurrentHashMap<String, String>()
  /**
   * Each IJent tab's requested options as they are stored (`TerminalToolWindowTab.processOptions`
   * and name), waiting ones too, in tab order; under `tabs`' lock.
   */
  private val requested = LinkedHashMap<String, TerminalSessionPersistedTab>()
  /** Restored tabs not selected yet, JetBrains Client's pending tabs (`getPendingTerminalTab`). */
  private val notStarted = ConcurrentHashMap.newKeySet<String>()
  /** The tabs that show in the editor (Open as Editor Tab), by id. */
  private val inEditor = ConcurrentHashMap.newKeySet<String>()
  @Volatile private var isTabsRestorePending = true
  /** Saving starts after the restore, so the empty window can't write over the stored tabs. */
  @Volatile private var persisting = false
  /**
   * The project's lifetime from [toolWindowShown]: restored tabs start in it, saves stop with it.
   */
  @Volatile private var tabsLifetime: Lifetime? = null
  private val saveScheduled = AtomicBoolean()
  /** The editor tabs' titles and records at the last [editorTabsChanged]; the ticker's. */
  private var reportedEditorTabs = emptyMap<String, Pair<String?, TerminalSessionPersistedTab>>()

  /** Makes this run's ids differ from every earlier run's: see [sessionId]. */
  private val run = java.lang.Long.toString(System.currentTimeMillis(), 36)

  // Draws the screens of all tabs, one thread for all of them.
  private val ticker = Executors.newSingleThreadScheduledExecutor { task ->
    Thread(task, "terminal-publish").apply { isDaemon = true }
  }

  /**
   * The last grid the view measured, kept by the [ClientSession] while no project was bound yet:
   * the view sizes itself before the terminals bind after a reconnect, and that size must not be
   * lost.
   */
  @Volatile private var lastSize: TermSize? = measured

  fun bind(solutionLifetime: Lifetime, solution: Solution) {
    val terminalModel = solution.terminalModel
    model = terminalModel
    this.solutionLifetime = solutionLifetime
    solutionLifetime.onTermination { ticker.shutdown() }
    terminalModel.sessions.view(solutionLifetime) { sessionLifetime, id, session ->
      log("Terminal $id added (${session.origin})")
      val connector =
        RdTtyConnector(
          sendInput = { bytes -> session.input.fire(bytes.toList()) },
          // The size property belongs to the rd thread; the emulator calls from its own.
          sendSize = { size ->
            scheduler.queueUnlessStopped(log) {
              session.size.set(RdTerminalSize(size.columns, size.rows))
            }
          },
        )
      // A session from before a reconnect has the size its screen was laid out at: start there,
      // so the restored screen doesn't reflow.
      val initialSize =
        session.size.valueOrNull?.let { TermSize(it.width, it.height) }
          ?: lastSize
          ?: TermSize(80, 24)
      val tab = newTab(id, connector, sessionLifetime, initialSize)
      bindRdSession(tab, connector, session, sessionLifetime, scheduler, initialSize)
      tabs[id] = tab
      // Then to the view's grid, which reflows that screen as a resize does (null before the view
      // measured anything).
      lastSize?.let { size -> tab.resize(size.columns, size.rows) }
      sessions[id] = session
      // The backend ends a session by closing it (the shell exited): the tab goes too.
      session.closed.advise(sessionLifetime) { closed ->
        if (closed) terminalModel.sessions.remove(id)
      }
      change { current -> replace(current, tab.snapshot()) }
      sessionLifetime.onTermination {
        tabs.remove(id)
        sessions.remove(id)
        change { current -> current.filterNot { it.id == id } }
        log("Terminal $id removed")
      }
    }
  }

  private fun newTab(
    id: String,
    connector: TtyConnector,
    lifetime: Lifetime,
    size: TermSize,
    shellIntegration: Boolean = false,
    defaultTitle: String? = null,
    userDefinedTitle: String? = null,
  ) =
    TerminalTab(
      id,
      connector,
      lifetime,
      ticker,
      publish = { state ->
        change { tabs -> replace(tabs, state) }
        val screen = state.screen
        portWatchers[id]?.caretAt(screen.discardedLines + screen.screenTop + screen.cursor.row)
        // The title and the folder change with the output: TerminalTabsPersistence's listeners.
        requestSave()
      },
      initialSize = size,
      linksSession = linksSession,
      shellIntegration = shellIntegration,
      log = log,
      defaultTitle = defaultTitle,
      userDefinedTitle = userDefinedTitle,
    )

  /**
   * Opens a tab: a shell IJent runs when IJent is connected (docs/plans/ijent.md step 4), else the
   * backend's rd session (the classic terminal), which the log says. As JetBrains Client's
   * `createTerminalView`, the tab shows at once with an empty screen, and its shell starts once
   * IJent's deploy has ended ([ijentMachine]; step 7). The view measures the empty screen
   * meanwhile, so the shell starts at the view's size.
   */
  fun open(
    shellCommand: List<String>? = null,
    tabName: String? = null,
    origin: TerminalTabOrigin? = null,
    workingDirectory: String? = null,
  ) {
    open(
      checkNotNull(solutionLifetime) { "Terminal sessions aren't bound to a project yet" },
      shellCommand,
      tabName,
      origin,
      workingDirectory,
    )
  }

  /**
   * [open] with the tab's parent lifetime; returns the tab's id. [shellCommand] and [tabName] are
   * New Predefined Session ▾'s row (`createTerminalTab(shellCommand, tabName)`), e.g. `[/bin/zsh,
   * --login, -i]` and `zsh`; without them the tab starts the project's shell as "Remote". A split
   * ([origin]) starts it in the folder of the tab it was opened from
   * (`TerminalToolWindowSplitContentProvider.createContentCopy`). [workingDirectory], a folder on
   * the backend's machine, is Open in Terminal's (`createTerminalTab(workingDirectory)`). shortcut:
   * the classic session that opens without IJent starts in the project's folder, as its model has
   * no folder.
   */
  internal fun open(
    lifetime: Lifetime,
    shellCommand: List<String>? = null,
    tabName: String? = null,
    origin: TerminalTabOrigin? = null,
    workingDirectory: String? = null,
  ): String {
    val (id, title) = addTab(shellCommand, tabName, origin, workingDirectory)
    startWhenIjentEnds(id, title, lifetime)
    requestSave()
    return id
  }

  /** A new tab, waiting with an empty screen: its id and title. */
  private fun addTab(
    shellCommand: List<String>? = null,
    tabName: String? = null,
    origin: TerminalTabOrigin? = null,
    workingDirectory: String? = null,
  ): Pair<String, String> {
    val directory =
      if (workingDirectory != null)
        rdEelPath(
          checkNotNull(rdMachineId()) { "The backend hasn't named its machine yet" },
          workingDirectory,
        )
      else
        origin
          ?.takeIf { it.place != TerminalTabPlace.BESIDE }
          ?.let { persistedTabs()[it.tabId]?.workingDirectory }
    val id = ijentSessionId(run, ijentCounter.incrementAndGet())
    val title =
      synchronized(tabs) {
        (tabName ?: nextRemoteTitle()).also {
          pending[id] = it
          // A new tab's requested options: a folder only for a split or Open in Terminal, no env,
          // and only a chosen command.
          requested[id] =
            TerminalSessionPersistedTab(
              it,
              shellCommand = shellCommand,
              workingDirectory = directory,
              envVariables = emptyMap(),
              processType = SHELL,
            )
        }
      }
    change { current ->
      current + TerminalTabState(id, title, TerminalScreen.EMPTY, origin = origin)
    }
    return id to title
  }

  /**
   * New Predefined Session ▾'s rows (`TerminalNewPredefinedSessionAction.detectShells`): the shells
   * on the backend's machine once IJent's deploy has ended. None without IJent, as JetBrains
   * Client's `RemoteProjectShellsDetector` finds none without its machine.
   */
  suspend fun detectShells(): List<OpenShellAction> {
    val machine = ijentMachine().await() ?: return emptyList()
    return createOpenShellActions(TerminalShellsDetectionUtil.detectUnixShells(machine))
  }

  private fun startWhenIjentEnds(id: String, title: String, lifetime: Lifetime) {
    ijentMachine().whenComplete { machine, _ ->
      // The start's calls block; neither the rd thread nor IJent's connect may wait for them.
      thread(name = "IJent terminal", isDaemon = true) { start(id, title, machine, lifetime) }
    }
  }

  /**
   * JetBrains Client's `onToolWindowShown`: on the first show the stored tabs come back
   * ([restoreTabs]) and saving starts (`installTabsPersistence`); then a tab opens if there is
   * none. The first show can wait up to 2 s for the backend's stored tabs
   * ([TerminalTabsStorageMigration]): call it off the rd thread.
   */
  fun toolWindowShown() {
    toolWindowShown(
      checkNotNull(solutionLifetime) { "Terminal sessions aren't bound to a project yet" },
    )
  }

  /** [toolWindowShown] with the project's lifetime. */
  internal fun toolWindowShown(lifetime: Lifetime) {
    tabsLifetime = lifetime
    if (isTabsRestorePending) {
      isTabsRestorePending = false
      // D21: the restore waits off the rd thread, not behind JetBrains Client's modal progress; an
      // empty window shows a waiting tab meanwhile, which stays as the new tab when none come back.
      val waiting = if (isWindowEmpty()) addTab() else null
      val restored = restoreTabs(replacing = waiting?.first)
      persisting = true
      if (waiting != null && !restored) {
        startWhenIjentEnds(waiting.first, waiting.second, lifetime)
      }
      requestSave()
    }
    if (isWindowEmpty()) open(lifetime)
  }

  /** No open or waiting tab in the Terminal window; the ones in the editor don't count. */
  private fun isWindowEmpty() = (tabs.keys + pending.keys).all { it in inEditor }

  /**
   * Tab [id] shows in the editor from now on. shortcut: the view is made anew there, so its scroll
   * position and selection are lost where JetBrains Client moves the component; keep them outside
   * the view when that is missed.
   */
  fun moveToEditor(id: String) {
    check(tabs.containsKey(id) || pending.containsKey(id)) { "No terminal tab $id" }
    inEditor += id
    change { current ->
      current.map {
        if (it.id == id) it.copy(inEditor = true, restored = false, origin = null) else it
      }
    }
    requestSave()
  }

  /**
   * A stored editor tab comes back under its stored id (`ToolWindowEditorTabManager
   * .addPendingState`): it shows [title], and its shell starts in [lifetime] when it is first
   * selected ([select]).
   */
  fun restoreInEditor(
    id: String,
    title: String,
    tab: TerminalSessionPersistedTab,
    lifetime: Lifetime,
  ) {
    tabsLifetime = lifetime
    synchronized(tabs) {
      pending[id] = tab.name ?: title
      requested[id] = tab
    }
    notStarted += id
    inEditor += id
    val state = TerminalTabState(id, title, TerminalScreen.EMPTY, restored = true, inEditor = true)
    change { current -> current.filterNot { it.id == id } + state }
  }

  /** [restoreInEditor] with the project's lifetime. */
  fun restoreInEditor(id: String, title: String, tab: TerminalSessionPersistedTab) =
    restoreInEditor(
      id,
      title,
      tab,
      checkNotNull(solutionLifetime) { "Terminal sessions aren't bound to a project yet" },
    )

  /** Tab [id] is back in the Terminal window, as its last tab (`ContentManager.addContent`). */
  fun moveToToolWindow(id: String) {
    check(inEditor.remove(id)) { "Terminal tab $id isn't in the editor" }
    synchronized(tabs) { requested.remove(id)?.let { requested[id] = it } }
    change { current ->
      val (moved, others) = current.partition { it.id == id }
      others + moved.map { it.copy(inEditor = false, restored = false) }
    }
    requestSave()
  }

  /**
   * The Terminal window's tabs are in the order of [ids], cell by cell, and are stored so
   * (`contentsRecursively`).
   */
  fun order(ids: List<String>) {
    synchronized(tabs) {
      val ordered = requested.entries.map { it.toPair() }.sortedBy { ids.indexOf(it.first) }
      requested.clear()
      requested.putAll(ordered)
    }
    requestSave()
  }

  /**
   * `restoreTabs`: each stored tab comes back as a pending tab before the open ones, with its
   * stored name; it starts when it is first selected ([select]). They take the place of the waiting
   * tab [replacing] in the same change, so the window selects the first of them.
   */
  private fun restoreTabs(replacing: String? = null): Boolean {
    val stored = tabsStorage?.getStoredTabs().orEmpty()
    if (stored.isEmpty()) return false
    val states =
      synchronized(tabs) {
        val restored = stored.associateBy { ijentSessionId(run, ijentCounter.incrementAndGet()) }
        replacing?.let {
          pending.remove(it)
          requested.remove(it)
        }
        val open = requested.toMap()
        requested.clear()
        requested.putAll(restored)
        requested.putAll(open)
        restored.map { (id, tab) ->
          val title = tab.name ?: nextRemoteTitle()
          pending[id] = title
          notStarted += id
          TerminalTabState(id, title, TerminalScreen.EMPTY, restored = true)
        }
      }
    log("Terminal: ${states.size} stored tabs restored")
    change { current -> states + current.filterNot { it.id == replacing } }
    return true
  }

  /** Tab [id] became selected: a restored tab starts now (`buildPendingTerminalTab`). */
  fun select(id: String) {
    if (!notStarted.remove(id)) return
    val title = pending[id] ?: return
    startWhenIjentEnds(id, title, checkNotNull(tabsLifetime))
  }

  /** `TerminalTabsPersistence`: the tabs are stored at most every 300 ms (`sample`). */
  private fun requestSave() {
    if (tabsLifetime?.isAlive != true) return
    if (saveScheduled.compareAndSet(false, true))
      ticker.schedule(
        {
          saveScheduled.set(false)
          persistTabs()
        },
        SAVE_DELAY_MS,
        TimeUnit.MILLISECONDS,
      )
  }

  /** `persistTerminalTabs` with `computePersistedTab`: each IJent tab, its shell's folder first. */
  private fun persistTabs() {
    // The project closing ends every tab; that mustn't write over the stored ones.
    if (tabsLifetime?.isAlive != true) return
    val (editor, window) = persistedTabs().entries.partition { it.key in inEditor }
    if (persisting) tabsStorage?.updateStoredTabs(window.map { it.value })
    val editorTabs = editor.associate { (id, tab) -> id to (tabs[id]?.currentTitle to tab) }
    if (editorTabs == reportedEditorTabs) return
    reportedEditorTabs = editorTabs
    editorTabsChanged()
  }

  /**
   * The records of the IJent tabs in the editor, by id, stored with their editor tabs instead of
   * the Terminal window's (`TerminalToolWindowEditorTabPersistenceProvider.serialize`).
   */
  fun editorTabs(): Map<String, TerminalSessionPersistedTab> =
    persistedTabs().filterKeys { it in inEditor }

  private fun persistedTabs(): Map<String, TerminalSessionPersistedTab> {
    val machineId = rdMachineId()
    return synchronized(tabs) {
      requested.mapValues { (id, tab) ->
        val directory =
          tabs[id]?.workingDirectory?.let { path -> machineId?.let { rdEelPath(it, path) } }
        if (directory == null) tab else tab.copy(workingDirectory = directory)
      }
    }
  }

  private fun start(id: String, title: String, machine: IjentMachine?, lifetime: Lifetime) {
    if (!pending.containsKey(id)) return // closed while it waited
    if (machine == null) {
      log("IJent: not connected, the terminal opens a classic session")
      return openClassicInstead(id)
    }
    try {
      val stored = synchronized(tabs) { requested[id] }
      val options =
        ReworkedLocalTerminalRunner(machine, startupBackend, log)
          .configureStartupOptions(newTabOptions(stored))
      openIjent(
        machine.channel,
        lifetime,
        options,
        id,
        title,
        stored?.takeIf { it.isUserDefinedName }?.name,
        machine.shells,
      )
      if (stored?.processType != NON_SHELL) watchPorts(id, machine.isMac)
    } catch (failure: Exception) {
      log("IJent: the shell didn't start, the terminal opens a classic session: $failure")
      openClassicInstead(id)
    }
  }

  /** The pending tab [id] goes, and a classic session opens in its place. */
  private fun openClassicInstead(id: String) {
    pending.remove(id)
    // The backend restores its classic sessions itself: not stored.
    synchronized(tabs) { requested.remove(id) }
    requestSave()
    change { current -> current.filterNot { it.id == id } }
    scheduler.queueUnlessStopped(log) { openClassic() }
  }

  @Deprecated(CLASSIC_TERMINAL_DEPRECATION)
  private fun openClassic() {
    val terminalModel = checkNotNull(model) { "Terminal sessions aren't bound to a project yet" }
    terminalModel.sessions[sessionId(run, ++counter)] =
      newClientSession(lastSize ?: TermSize(80, 24))
  }

  /**
   * A new IJent tab's name, as JetBrains Client names it in split mode
   * (`TerminalOptionsProvider.tabName`): "Remote", then the first free "Remote (2)", "Remote (3)",
   * … among the open and waiting tabs. Call it holding `tabs`' lock.
   */
  private fun nextRemoteTitle() =
    uniqueTabName(
      IdeateBundle.message("terminal.tab.remote"),
      tabs.values.map { it.currentTitle } + pending.values,
    )

  /**
   * A tab's options before `configureStartupOptions`, as JetBrains Client's `startTerminalProcess`
   * builds them: a new tab has no command, folder or env of its own; a restored one has [stored]'s
   * (`applyPersistedTab`), its folder only on this backend's machine. At the view's size. shortcut:
   * `processType` NON_SHELL is not used (Ideate makes no such tab), honour it when a stored
   * non-shell tab needs to start without the shell integration.
   */
  internal fun newTabOptions(stored: TerminalSessionPersistedTab?) =
    ShellStartupOptions(
      shellCommand = stored?.shellCommand.orEmpty(),
      workingDirectory =
        stored?.workingDirectory?.let { path ->
          val local = rdMachineId()?.let { rdEelLocalPath(it, path) }
          if (local == null) log("Terminal: the stored folder isn't on this backend's machine")
          local
        },
      envVariables = stored?.envVariables.orEmpty(),
      initialTermSize = lastSize ?: TermSize(80, 24),
    )

  /** `installPortForwarding`: finds the ports of tab [id]'s programs until the tab closes. */
  private fun watchPorts(id: String, isMac: Boolean) {
    // The shell can have exited already.
    val (tabLifetime, connector) = ijentTabs[id] ?: return
    val watcher =
      ProcessPortsWatcher(
        connector.shellPid,
        isMac,
        connector::helperOutput,
        onPorts = { ports.opened(id, it) },
        log,
      )
    portWatchers[id] = watcher
    val job = CoroutineScope(Dispatchers.Default).launch { watcher.watch() }
    fun stop() {
      job.cancel()
      portWatchers.remove(id)
      ports.tabClosed(id)
    }
    if (!tabLifetime.onTerminationIfAlive(::stop)) stop()
  }

  /**
   * Starts [options]' shell through IJent and opens its tab; returns the tab's id. The tab closes
   * when the shell exits (the log has the exit code) or with [parent]. Blocks until IJent answers;
   * a failed start throws. [pendingTitle] is the title [open] gave tab [id] while it waited.
   */
  internal fun openIjent(
    channel: ManagedChannel,
    parent: Lifetime,
    options: ShellStartupOptions,
    id: String = ijentSessionId(run, ijentCounter.incrementAndGet()),
    pendingTitle: String? = null,
    userDefinedTitle: String? = null,
    shells: RunningShells = RunningShells(),
  ): String {
    val process =
      IjentChildPtyProcessAdapter.start(
        channel,
        options.shellCommand,
        options.workingDirectory,
        options.envVariables,
        options.initialTermSize,
      )
    val connector =
      LocalTerminalTtyConnector(
        process,
        startHelper = { command ->
          IjentChildPtyProcessAdapter.start(channel, command, null, emptyMap(), ptySize = null)
        },
        log,
      )
    shells.add(connector, process.exitCode)
    val tabLifetime = parent.createNested()
    log("Terminal $id started: ${options.shellCommand} through IJent, pid ${process.remotePid}")
    var closedWhileStarting = false
    val tab =
      synchronized(tabs) {
        closedWhileStarting = pendingTitle != null && pending.remove(id) == null
        newTab(
            id,
            connector,
            tabLifetime,
            options.initialTermSize,
            options.shellIntegration,
            pendingTitle ?: nextRemoteTitle(),
            userDefinedTitle,
          )
          .also { tabs[id] = it }
      }
    // The view's size may have changed while the shell started (as `bind` does for a backend
    // session); the start used the size from when its options were made.
    lastSize?.let { size -> tab.resize(size.columns, size.rows) }
    ijentTabs[id] = tabLifetime to connector
    change { current -> replace(current, tab.snapshot()) }
    tabLifetime.onTermination {
      connector.close()
      synchronized(tabs) {
        tabs.remove(id)
        requested.remove(id)
      }
      requestSave()
      ijentTabs.remove(id)
      change { current -> current.filterNot { it.id == id } }
      log("Terminal $id removed")
    }
    process.exitCode.whenComplete { exit, _ ->
      log("Terminal $id: the shell exited with ${exit ?: "no exit code"}")
      if (!shells.isEnding) tabLifetime.terminate()
    }
    if (closedWhileStarting) tabLifetime.terminate()
    return id
  }

  /**
   * Closes the tab: tells the backend (`closed = true`), then removes the entry as JetBrains Client
   * does when its widget goes away. docs: what the backend's shell does is spec 3.4.
   */
  fun close(id: String) {
    if (pending.remove(id) != null) {
      notStarted.remove(id)
      synchronized(tabs) { requested.remove(id) }
      change { current -> current.filterNot { it.id == id } }
      requestSave()
      return
    }
    ijentTabs[id]?.let { (tabLifetime, _) ->
      tabLifetime.terminate()
      return
    }
    val terminalModel = checkNotNull(model) { "Terminal sessions aren't bound to a project yet" }
    val session = checkNotNull(sessions[id]) { "No terminal session $id" }
    session.closed.set(true)
    terminalModel.sessions.remove(id)
  }

  fun tab(id: String): TerminalTab? = tabs[id]

  /**
   * `TerminalTabCloseListenerImpl.shouldConfirmClosing`: whether tab [id] has a command running, by
   * the shell integration, else by the shell's child processes (blocks, see
   * [LocalTerminalTtyConnector.hasRunningCommands]). A tab that hasn't started has none; a program
   * that isn't a shell, e.g. a stored agent tab, always counts. With [isConnected] false only what
   * the shell integration last said counts: the backend can't answer.
   *
   * shortcut: a classic (rd) tab closes without the question; the backend's shell isn't asked. Add
   * it if classic tabs stay in use.
   */
  fun shouldConfirmClosing(id: String, isConnected: Boolean = true): Boolean {
    val (_, connector) = ijentTabs[id] ?: return false
    if (synchronized(tabs) { requested[id] }?.processType == NON_SHELL) return true
    return tabs[id]?.isCommandRunning ?: (isConnected && connector.hasRunningCommands())
  }

  /**
   * Rename Session (`TerminalRenameTabAction.applyTerminalContentDisplayName`): the tab shows
   * [name] over the program's title and is stored with it as a user-defined name. A tab that hasn't
   * started yet keeps the name for its start.
   *
   * shortcut: IJent tabs only; a classic (rd) tab's title is the backend's `title` property, which
   * Ideate doesn't write yet. Add it when classic tabs need renaming.
   */
  fun canRename(id: String) = pending.containsKey(id) || ijentTabs.containsKey(id)

  fun renameTab(id: String, name: String) {
    require(name.isNotEmpty()) { "A tab's name can't be empty" }
    check(canRename(id)) { "Only IJent tabs can be renamed: $id" }
    val waiting =
      synchronized(tabs) {
        requested.computeIfPresent(id) { _, tab -> tab.copy(name = name, isUserDefinedName = true) }
        pending.replace(id, name) != null
      }
    if (waiting)
      change { current -> current.map { if (it.id == id) it.copy(title = name) else it } }
    else tabs[id]?.rename(name)
    requestSave()
  }

  companion object {
    /**
     * `SessionId#<run>-<n>`, e.g. `SessionId#mhxk2v1c-1`: [run] is the app run's start time, so an
     * id is never used twice for this backend. The backend starts no shell for an id it has had
     * before, and the new tab stays blank as "Local" (seen on the S24 2026-11-23): first when a new
     * tab took the id of a session restored from before a restart (`SessionId#1`, counter back at
     * 1), then when a tab took the id of a restored session that `exit` had closed. JetBrains
     * Client does the same with `<its client id><n>` (`ThinClientTerminalHost.getOrCreate`).
     */
    @Deprecated(CLASSIC_TERMINAL_DEPRECATION)
    internal fun sessionId(run: String, number: Int) = "SessionId#$run-$number"

    private const val SHELL = "SHELL"
    private const val NON_SHELL = "NON_SHELL"
    private const val SAVE_DELAY_MS = 300L

    /** An IJent tab's id, e.g. `IjentSession#mhxk2v1c-1`; never in the rd sessions map. */
    internal fun ijentSessionId(run: String, number: Int) = "IjentSession#$run-$number"

    /**
     * A session the client starts (spec 3.4): the size and `outputConnected` are set before the
     * session goes into the map, so the backend starts its shell at that size. `shellCommand` null:
     * the backend's login shell, in the project folder.
     */
    @Deprecated(CLASSIC_TERMINAL_DEPRECATION)
    internal fun newClientSession(size: TermSize) =
      RdTerminalSession(RdTerminalSessionOrigin.Client, null).also { session ->
        session.size.set(RdTerminalSize(size.columns, size.rows))
        session.outputConnected.set(true)
      }
  }

  fun resize(id: String, columns: Int, rows: Int) {
    // Kept for a tab that hasn't started yet too (restored or waiting): the view sends its size
    // once, and the tab's shell starts with it (`newTabOptions`).
    lastSize = TermSize(columns, rows)
    tabs[id]?.resize(columns, rows)
  }

  private fun replace(
    tabs: List<TerminalTabState>,
    state: TerminalTabState,
  ): List<TerminalTabState> =
    // A tab's snapshot doesn't know where the tab shows.
    if (tabs.any { it.id == state.id })
      tabs.map {
        if (it.id == state.id)
          state.copy(
            inEditor = state.id in inEditor,
            origin = it.origin,
            ports = ports.of(it.id),
          )
        else it
      }
    // A late snapshot of a tab that is already gone must not bring it back.
    else if (this.tabs.containsKey(state.id)) tabs + state else tabs
}
