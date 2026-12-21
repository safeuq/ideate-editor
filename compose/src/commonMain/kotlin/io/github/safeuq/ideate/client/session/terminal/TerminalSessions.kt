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
import com.jetbrains.rd.util.lifetime.onTermination
import com.jetbrains.rd.util.reactive.IScheduler
import io.grpc.ManagedChannel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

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
  /** IJent's machine once it is connected (`RdProtocolEelMachine.machine`), else null. */
  private val ijentMachine: () -> IjentMachine? = { null },
  /** The backend calls a shell's start makes (project options, customization, folder). */
  private val startupBackend: TerminalStartupBackend =
    TerminalStartupBackend({ null }, { null }, { null }),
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
            scheduler.queue { session.size.set(RdTerminalSize(size.columns, size.rows)) }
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
  ) =
    TerminalTab(
      id,
      connector,
      lifetime,
      ticker,
      publish = { state -> change { tabs -> replace(tabs, state) } },
      initialSize = size,
      linksSession = linksSession,
      shellIntegration = shellIntegration,
      log = log,
    )

  /**
   * Opens a tab: a shell IJent runs when IJent is connected (docs/plans/ijent.md step 4), else the
   * backend's rd session (the classic terminal), which the log says.
   */
  fun open() {
    val terminalModel = checkNotNull(model) { "Terminal sessions aren't bound to a project yet" }
    val lifetime = checkNotNull(solutionLifetime)
    val machine = ijentMachine()
    if (machine != null) {
      // The start's calls block; the rd thread must not wait for them.
      thread(name = "IJent terminal", isDaemon = true) {
        try {
          val options =
            ReworkedLocalTerminalRunner(machine, startupBackend, log)
              .configureStartupOptions(newTabOptions())
          openIjent(machine.channel, lifetime, options)
        } catch (failure: Exception) {
          log("IJent: the shell didn't start, the terminal opens a classic session: $failure")
          scheduler.queue { openClassic(terminalModel) }
        }
      }
    } else {
      log("IJent: not connected, the terminal opens a classic session")
      openClassic(terminalModel)
    }
  }

  @Deprecated(CLASSIC_TERMINAL_DEPRECATION)
  private fun openClassic(terminalModel: com.jetbrains.codeWithMe.model.TerminalModel) {
    terminalModel.sessions[sessionId(run, ++counter)] =
      newClientSession(lastSize ?: TermSize(80, 24))
  }

  /**
   * A new tab's options before `configureStartupOptions`, as JetBrains Client's
   * `startTerminalProcess` builds them: no command, folder or env of its own, at the view's size.
   */
  private fun newTabOptions() =
    ShellStartupOptions(
      shellCommand = emptyList(),
      workingDirectory = null,
      envVariables = emptyMap(),
      initialTermSize = lastSize ?: TermSize(80, 24),
    )

  /**
   * Starts [options]' shell through IJent and opens its tab; returns the tab's id. The tab closes
   * when the shell exits (the log has the exit code) or with [parent]. Blocks until IJent answers;
   * a failed start throws.
   */
  internal fun openIjent(
    channel: ManagedChannel,
    parent: Lifetime,
    options: ShellStartupOptions,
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
    val id = ijentSessionId(run, ijentCounter.incrementAndGet())
    val tabLifetime = parent.createNested()
    log("Terminal $id started: ${options.shellCommand} through IJent, pid ${process.remotePid}")
    val tab = newTab(id, connector, tabLifetime, options.initialTermSize, options.shellIntegration)
    tabs[id] = tab
    ijentTabs[id] = tabLifetime to connector
    change { current -> replace(current, tab.snapshot()) }
    tabLifetime.onTermination {
      connector.close()
      tabs.remove(id)
      ijentTabs.remove(id)
      change { current -> current.filterNot { it.id == id } }
      log("Terminal $id removed")
    }
    process.exitCode.whenComplete { exit, _ ->
      log("Terminal $id: the shell exited with ${exit ?: "no exit code"}")
      tabLifetime.terminate()
    }
    return id
  }

  /**
   * Closes the tab: tells the backend (`closed = true`), then removes the entry as JetBrains Client
   * does when its widget goes away. docs: what the backend's shell does is spec 3.4.
   */
  fun close(id: String) {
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
    val tab = tabs[id] ?: return
    lastSize = TermSize(columns, rows)
    tab.resize(columns, rows)
  }

  private fun replace(
    tabs: List<TerminalTabState>,
    state: TerminalTabState,
  ): List<TerminalTabState> =
    if (tabs.any { it.id == state.id }) tabs.map { if (it.id == state.id) state else it }
    // A late snapshot of a tab that is already gone must not bring it back.
    else if (this.tabs.containsKey(state.id)) tabs + state else tabs
}
