package io.github.safeuq.ideate.client.session.terminal

import com.jediterm.core.input.MouseEvent
import com.jediterm.core.util.TermSize
import com.jediterm.terminal.CursorShape
import com.jediterm.terminal.RequestOrigin
import com.jediterm.terminal.TerminalColor
import com.jediterm.terminal.TerminalDisplay
import com.jediterm.terminal.TerminalExecutorServiceManager
import com.jediterm.terminal.TerminalStarter
import com.jediterm.terminal.TextStyle
import com.jediterm.terminal.TtyBasedArrayDataStream
import com.jediterm.terminal.TtyConnector
import com.jediterm.terminal.emulator.mouse.MouseEventProcessingSettings
import com.jediterm.terminal.emulator.mouse.MouseFormat
import com.jediterm.terminal.emulator.mouse.MouseMode
import com.jediterm.terminal.emulator.mouse.TerminalMouseEventEncoder
import com.jediterm.terminal.model.CharBuffer
import com.jediterm.terminal.model.JediTerminal
import com.jediterm.terminal.model.StyleState
import com.jediterm.terminal.model.TerminalLine
import com.jediterm.terminal.model.TerminalSelection
import com.jediterm.terminal.model.TerminalTextBuffer
import com.jetbrains.codeWithMe.model.BeTerminalColor
import com.jetbrains.codeWithMe.model.BeTerminalEntryStyle
import com.jetbrains.codeWithMe.model.BeTerminalLine
import com.jetbrains.codeWithMe.model.BeTerminalScreenState
import com.jetbrains.codeWithMe.model.RdTerminalSession
import com.jetbrains.codeWithMe.model.RdTerminalSize
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.lifetime.onTermination
import com.jetbrains.rd.util.reactive.IScheduler
import com.jetbrains.rd.util.reactive.adviseNotNull
import java.util.EnumSet
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * What the UI gets of one terminal tab: [title] is the tab's text (see [terminalTabTitle]); [links]
 * are the backend's links in the output (see [TerminalHyperlinksDocument]), not saved; [bells]
 * counts the program's BEL characters since the tab opened (IntelliJ's `TerminalBeepEvent`), not
 * saved, so a restored tab doesn't ring.
 */
@Serializable
data class TerminalTabState(
  val id: String,
  val title: String,
  val screen: TerminalScreen,
  @Transient val links: List<TerminalHyperlink> = emptyList(),
  /** The backend filters' colour-only results ([TerminalHyperlinksDocument.highlightings]). */
  @Transient val highlightings: List<TerminalHyperlink> = emptyList(),
  @Transient val bells: Int = 0,
  /** A stored tab the restore brought back that hasn't been selected yet (a pending tab). */
  @Transient val restored: Boolean = false,
  /** The tab shows in the editor (Open as Editor Tab), not in the Terminal window. */
  val inEditor: Boolean = false,
  /** Where the tab was opened from; null when not from a tab, e.g. for a restored one. */
  @Transient val origin: TerminalTabOrigin? = null,
  /** The ports the programs started in the tab listen on, for the bar above the output. */
  @Transient val ports: List<TerminalPort> = emptyList(),
)

/** A tab opened from tab [tabId]: [place] is where it goes, seen from that tab. */
data class TerminalTabOrigin(val tabId: String, val place: TerminalTabPlace)

/** The same cell of the Terminal window (New Tab), or a new one (Split Right, Split Down). */
enum class TerminalTabPlace {
  BESIDE,
  RIGHT,
  DOWN,
}

/**
 * Opens a tab's links session on the backend (`SearchKernel.terminalHyperlinks`): events to send,
 * link ids clicked, hovered lines to find invisible links in, where the backend's events go, and
 * what gets the session's id once it is open. Cancel the job to close it; null when there is no
 * kernel.
 */
internal typealias TerminalLinksSession =
  (
    ReceiveChannel<JsonElement>,
    ReceiveChannel<Long>,
    ReceiveChannel<JsonObject>,
    (JsonElement) -> Unit,
    (JsonElement) -> Unit,
  ) -> Job?

/**
 * One terminal: a shell's output from [connector], emulated by JediTerm here (spec 3.3, 4). The
 * connector is the backend's rd session ([RdTtyConnector], see [bindRdSession]) or a shell IJent
 * runs ([LocalTerminalTtyConnector], docs/plans/ijent.md step 4). A thread of its own runs the
 * read-and-emulate loop; every change to the screen publishes a new [TerminalTabState] through
 * [publish], at most every [PUBLISH_DELAY_MS] ms, from the [ticker] thread. Keys, text and pastes
 * can be sent from any thread.
 */
internal class TerminalTab(
  val id: String,
  private val connector: TtyConnector,
  sessionLifetime: Lifetime,
  private val ticker: ScheduledExecutorService,
  private val publish: (TerminalTabState) -> Unit,
  initialSize: TermSize,
  linksSession: TerminalLinksSession?,
  /** Whether the shell was started with the integration scripts, so its folder is awaited. */
  private val shellIntegration: Boolean,
  log: (String) -> Unit,
  /**
   * The tab's default name when the client names it (an IJent tab: "Remote", "Remote (2)", …); null
   * when the backend's `title` property names it (see [bindRdSession]).
   */
  private val defaultTitle: String? = null,
  /** A name the user gave the tab, kept over the program's title (`userDefinedTitle`). */
  userDefinedTitle: String? = null,
) {
  @Volatile private var userDefinedTitle = userDefinedTitle
  @Volatile private var title = terminalTabTitle(userDefinedTitle, null, defaultTitle)
  // An IJent tab's title parts, as JetBrains Client's `TerminalTitle`: the program's title (OSC 0
  // or 2) shows only while a command runs (`isCommandRunning`, the WHEN_COMMAND_RUNNING default).
  @Volatile private var applicationTitle: String? = null
  @Volatile private var commandRunning = false
  @Volatile private var bracketedPaste = false
  private val bells = AtomicInteger()
  // The mouse reports the program asked for (DECSET 1000 to 1003, 1006 …), as JediTerm's display
  // keeps them for JediTerminalSession.processMouseEvent.
  @Volatile private var mouseMode = MouseMode.MOUSE_REPORTING_NONE
  @Volatile private var mouseFormat = MouseFormat.MOUSE_FORMAT_XTERM
  private val mouseEncoder = TerminalMouseEventEncoder()
  @Volatile private var cursorVisible = true
  @Volatile private var cursorShape = CursorShape.BLINK_BLOCK
  private val publishQueued = AtomicBoolean()

  private val styleState = StyleState()
  private val buffer =
    TerminalTextBuffer(
      initialSize.columns,
      initialSize.rows,
      styleState,
      TERMINAL_HISTORY_LINES,
    )
  private val reader = TerminalScreenReader(buffer)

  /**
   * One buffer's links: the document, its events to the backend, the links clicked and the hovered
   * lines, as JetBrains Client's `TerminalViewImpl.installBufferEditorFeatures` installs
   * `installHyperlinksProcessing` for each buffer's editor. The document is changed under its own
   * lock, from the ticker and the kernel's thread.
   */
  private inner class BufferLinks(open: TerminalLinksSession) {
    val input = Channel<JsonElement>(Channel.UNLIMITED)
    val clicks = Channel<Long>(Channel.UNLIMITED)
    val hovers = Channel<JsonObject>(Channel.UNLIMITED)
    val document = TerminalHyperlinksDocument()

    /** The backend's `TerminalHyperlinksSessionId` (`{"id": 3}`) once the links session is open. */
    @Volatile var sessionId: JsonElement? = null

    /** The folder last sent; changed under the document's lock. */
    var sentDirectory: String? = null
    val job = open(input, clicks, hovers, ::onOutput) { sessionId = it }

    private fun onOutput(event: JsonElement) {
      synchronized(document) { document.onOutput(event.jsonObject)?.let(input::trySend) }
      queuePublish()
    }

    fun close() {
      job?.cancel()
      input.close()
      clicks.close()
    }
  }

  private val linksSession = linksSession
  // No document without a session (no kernel).
  private val mainLinks = linksSession?.let { BufferLinks(it) }?.takeIf { it.job != null }
  /**
   * The alternate screen's links, made on the first switch (`getOrCreateAlternateBufferEditor`).
   */
  @Volatile private var alternateLinks: BufferLinks? = null
  /** The links of the buffer last published, where clicks and hovers go. */
  @Volatile private var shownLinks: BufferLinks? = mainLinks

  /** The shown buffer's `TerminalHyperlinksSessionId` once its links session is open. */
  val linksSessionId: JsonElement?
    get() = shownLinks?.sessionId

  // The shell's folder from OSC 1341 (docs/plans/ijent.md step 6), sent to the links session as
  // `WorkingDirectoryChanged` before the output, as `trackOutputModelChanges` does: the first one
  // is awaited for up to INITIAL_DIRECTORY_WAIT_MS, so the first output resolves relative paths.
  private val shellIntegrationController = TerminalShellIntegrationController(log)
  @Volatile private var currentDirectory: String? = null

  /** The shell's folder from OSC 1341 on the backend's machine; null before the first prompt. */
  val workingDirectory: String?
    get() = currentDirectory

  private val startedNanos = System.nanoTime()

  private val display =
    object : TerminalDisplay {
      override fun setCursor(x: Int, y: Int) = queuePublish()

      override fun setCursorShape(shape: CursorShape?) {
        cursorShape = shape ?: CursorShape.BLINK_BLOCK
        queuePublish()
      }

      override fun setCursorVisible(visible: Boolean) {
        cursorVisible = visible
        queuePublish()
      }

      override fun scrollArea(top: Int, height: Int, dy: Int) = queuePublish()

      override fun useAlternateScreenBuffer(enabled: Boolean) = queuePublish()

      override fun setBracketedPasteMode(enabled: Boolean) {
        bracketedPaste = enabled
      }

      // The tab's title is the backend's `title` property, which reads the same escape codes
      // itself.
      override fun getWindowTitle(): String = title

      override fun setWindowTitle(windowTitle: String) {
        if (defaultTitle == null) return
        applicationTitle = windowTitle
        updateClientTitle()
      }

      override fun beep() {
        bells.incrementAndGet()
        queuePublish()
      }

      override fun getSelection(): TerminalSelection? = null

      override fun terminalMouseModeSet(mouseMode: MouseMode) {
        this@TerminalTab.mouseMode = mouseMode
      }

      override fun setMouseFormat(mouseFormat: MouseFormat) {
        this@TerminalTab.mouseFormat = mouseFormat
      }

      override fun ambiguousCharsAreDoubleWidth() = false
    }

  private val terminal =
    JediTerminal(display, buffer, styleState).apply {
      setUrlHyperlinkFilter(TerminalOsc8HyperlinkFilter())
      addCustomCommandListener(shellIntegrationController::processCustomCommand)
    }
  private val executors = TerminalExecutors()
  // No type-ahead manager (JetBrains Client passes none either): the predicted-typing feature
  // needs the shell's prompt text. JediTerm's parameter is annotated non-null, hence the
  // suppression; every send below says `userInput = false`, the one place the manager is used.
  @Suppress("NULL_FOR_NONNULL_TYPE")
  private val starter =
    TerminalStarter(
      terminal,
      connector,
      TtyBasedArrayDataStream(connector),
      null,
      executors,
    )

  init {
    buffer.addModelListener { queuePublish() }
    shellIntegrationController.addListener(
      object : TerminalShellIntegrationEventsListener {
        override fun commandStarted(command: String) {
          commandRunning = true
          updateClientTitle()
        }

        override fun commandFinished(command: String, exitCode: Int, currentDirectory: String?) {
          commandRunning = false
          updateClientTitle()
        }
      },
    )
    addWorkingDirectoryListener(shellIntegrationController) { directory ->
      currentDirectory = directory
      queuePublish()
    }
    if (mainLinks != null && shellIntegration) {
      // Sends the output held back while the folder was awaited, if it never came.
      ticker.schedule(::queuePublish, INITIAL_DIRECTORY_WAIT_MS, TimeUnit.MILLISECONDS)
    }
    sessionLifetime.onTermination {
      mainLinks?.close()
      alternateLinks?.close()
    }
    Thread(starter::start, "terminal-$id").apply { isDaemon = true }.start()
    sessionLifetime.onTermination {
      starter.requestEmulatorStop()
      connector.close()
      executors.shutdownWhenAllExecuted()
    }
  }

  /**
   * The backend sends whole lines, not cut at any width (a 168-character prompt is one entry list),
   * so each wraps at this grid's width here; the cursor moves down by the rows the lines above it
   * gained, and rows beyond the screen's height go to the history.
   */
  fun restore(state: BeTerminalScreenState) {
    val columns = terminal.size.columns
    val history = state.historyLines.orEmpty().flatMap { line -> terminalLines(line, columns) }
    var cursorY = state.cursorY
    val screen =
      state.screenLines.flatMapIndexed { index, line ->
        terminalLines(line, columns).also { rows ->
          if (index < state.cursorY - 1) cursorY += rows.size - 1
        }
      }
    val overflow = (screen.size - terminal.size.rows).coerceAtLeast(0)
    buffer.lock()
    try {
      buffer.clearScreenAndHistoryBuffers()
      buffer.historyBuffer.addLines(history + screen.take(overflow))
      buffer.screenBuffer.addLines(screen.drop(overflow))
    } finally {
      buffer.unlock()
    }
    terminal.cursorPosition(state.cursorX, cursorY - overflow)
    queuePublish()
  }

  /** An IJent tab's title from its parts (`TerminalTitleUpdating.getTitleText`). */
  private fun updateClientTitle() {
    if (defaultTitle == null) return
    setTitle(
      terminalTabTitle(userDefinedTitle, applicationTitle?.takeIf { commandRunning }, defaultTitle),
    )
  }

  /** Rename Session on an IJent tab: `title.change { userDefinedTitle = newName }`. */
  fun rename(name: String) {
    userDefinedTitle = name
    updateClientTitle()
  }

  /** The text the tab shows now, e.g. `Remote (2)`. */
  val currentTitle: String
    get() = title

  /** [currentTitle] with a long program title whole (`TerminalView.getFullTitleText`). */
  val fullTitle: String
    get() = userDefinedTitle ?: applicationTitle?.takeIf { commandRunning } ?: defaultTitle ?: title

  /** Whether a command runs, by the shell integration; null when the shell has none (yet). */
  val isCommandRunning: Boolean?
    get() = commandRunning.takeIf { shellIntegrationController.isShellIntegrationEnabled }

  fun setTitle(tabTitle: String) {
    title = tabTitle
    queuePublish()
  }

  fun resize(columns: Int, rows: Int) {
    if (columns == terminal.size.columns && rows == terminal.size.rows) return
    starter.postResize(TermSize(columns, rows), RequestOrigin.User)
  }

  /**
   * A key as AWT numbers it (`KeyEvent.VK_UP` = 38) with AWT's modifier bits; see [TerminalKeys].
   */
  fun sendKey(keyCode: Int, modifiers: Int) {
    starter.getCode(keyCode, modifiers)?.let { starter.sendBytes(it, false) }
  }

  fun sendText(text: String) = starter.sendString(text, false)

  /**
   * A mouse [event] at screen cell [column], [row] (0-based, the visible screen's first row is 0)
   * sent to the program as `JediTerminalSession.processMouseEvent` encodes it: a report in the mode
   * and format the program set, or arrow keys for the wheel in the alternate screen. False when
   * nothing was sent (no report asked for, Shift held, [reporting] off), so the view handles the
   * event itself.
   */
  fun mouseReport(event: MouseEvent, column: Int, row: Int, reporting: Boolean): Boolean {
    val settings =
      MouseEventProcessingSettings(
        reporting,
        buffer.isUsingAlternateBuffer,
        // JediTerm's default; IntelliJ doesn't change it.
        true,
      )
    val bytes =
      mouseEncoder.encode(event, column, row, mouseMode, mouseFormat, terminal, settings)
        ?: return false
    starter.sendBytes(bytes, false)
    return true
  }

  /** Line breaks go as Enter (`\r`); wrapped in `\e[200~` … `\e[201~` when the program asked. */
  fun paste(text: String) {
    val lines = text.replace("\r\n", "\n").replace('\n', '\r')
    sendText(if (bracketedPaste) "\u001b[200~$lines\u001b[201~" else lines)
  }

  /** IntelliJ's Clear Buffer: see [clearTerminalBuffer]. */
  fun clearBuffer() {
    clearTerminalBuffer(buffer, terminal)
    queuePublish()
  }

  fun snapshot(): TerminalTabState {
    val alternate = buffer.isUsingAlternateBuffer
    val cursor =
      TerminalCursor(
        column = terminal.cursorX - 1,
        row = terminal.cursorY - 1,
        visible = cursorVisible,
        shape = cursorShape.toShape(),
        blinking = cursorShape.isBlinking,
      )
    val screen = reader.read(cursor, alternate)
    val links = if (alternate) alternateLinks() else mainLinks
    shownLinks = links
    val (shown, highlightings) =
      links?.let { synchronized(it.document) { it.update(screen) } }
        ?: (emptyList<TerminalHyperlink>() to emptyList())
    return TerminalTabState(id, title, screen, shown, highlightings, bells.get())
  }

  /** Sends the folder and the text if changed; returns the links and the highlightings. */
  private fun BufferLinks.update(
    screen: TerminalScreen,
  ): Pair<List<TerminalHyperlink>, List<TerminalHyperlink>> {
    if (!awaitsInitialDirectory()) {
      currentDirectory
        ?.takeIf { it != sentDirectory }
        ?.let { directory ->
          sentDirectory = directory
          input.trySend(TerminalHyperlinksDocument.workingDirectoryChanged(directory))
        }
      document.update(screen)?.let {
        input.trySend(it)
        document.hoverRequest()?.let(hovers::trySend)
      }
    }
    return (document.links + document.invisibleLinks) to document.highlightings
  }

  @Synchronized
  private fun alternateLinks(): BufferLinks? =
    alternateLinks
      ?: linksSession
        ?.let { BufferLinks(it) }
        ?.takeIf { it.job != null }
        ?.also { alternateLinks = it }

  private fun BufferLinks.awaitsInitialDirectory() =
    shellIntegration &&
      sentDirectory == null &&
      currentDirectory == null &&
      System.nanoTime() - startedNanos < TimeUnit.MILLISECONDS.toNanos(INITIAL_DIRECTORY_WAIT_MS)

  /** `handleHyperlinkClick` for the link [linkId]. */
  fun followLink(linkId: Long) {
    shownLinks?.clicks?.trySend(linkId)
  }

  /** The mouse is over the logical line [line] (absolute), or over no text when null. */
  fun hoverLine(line: Long?) {
    val links = shownLinks ?: return
    synchronized(links.document) { links.document.hover(line) }?.let(links.hovers::trySend)
  }

  private fun queuePublish() {
    if (!publishQueued.compareAndSet(false, true)) return
    try {
      ticker.schedule(
        {
          publishQueued.set(false)
          publish(snapshot())
        },
        PUBLISH_DELAY_MS,
        TimeUnit.MILLISECONDS,
      )
    } catch (stopped: RejectedExecutionException) {
      // The project closed and the ticker stopped; the emulator's last callbacks land here.
    }
  }

  private companion object {
    /** About 30 screens a second while a program floods the output. */
    const val PUBLISH_DELAY_MS = 33L

    /** How long the links wait for the shell's first folder: `trackOutputModelChanges`'s 5 s. */
    const val INITIAL_DIRECTORY_WAIT_MS = 5_000L
  }
}

/** JediTerm's threads for one terminal; they stop with the tab. */
private class TerminalExecutors : TerminalExecutorServiceManager {
  private val single = Executors.newSingleThreadScheduledExecutor { task ->
    Thread(task, "terminal-emulator").apply { isDaemon = true }
  }
  private val unbounded = Executors.newCachedThreadPool { task ->
    Thread(task, "terminal-io").apply { isDaemon = true }
  }

  override fun getSingleThreadScheduledExecutor() = single

  override fun getUnboundedExecutorService() = unbounded

  override fun shutdownWhenAllExecuted() {
    single.shutdown()
    unbounded.shutdown()
  }
}

/** One line of a backend screen state (spec 3.3), as JetBrains Client's `fromModel` builds it. */
/**
 * One backend line as rows of [columns] cells, all but the last marked wrapped as JediTerm marks a
 * line the shell's output ran past the edge of.
 */
// shortcut: the backend strips the wide-character filler (`TerminalWidgetConverterKt.normalize`)
// and
// JetBrains Client's `TerminalWidgetControlKt.fromModel` doesn't add it back, so a restored line
// with wide (CJK) characters sits one cell left per wide character, as in JetBrains Client; add
// the fillers back (`CharUtils.isDoubleWidthCharacter`) if head wants it better than JBC (#492).
internal fun terminalLines(line: BeTerminalLine, columns: Int): List<TerminalLine> {
  val rows = mutableListOf(TerminalLine())
  var column = 0
  line.entries.forEach { entry ->
    val style = textStyle(entry.style)
    var start = 0
    while (start < entry.text.length) {
      if (column == columns) {
        rows.last().isWrapped = true
        rows += TerminalLine()
        column = 0
      }
      val end = minOf(entry.text.length, start + columns - column)
      rows.last().insertString(column, CharBuffer(entry.text.substring(start, end)), style)
      column += end - start
      start = end
    }
  }
  return rows
}

/** Bit `n` of `optionsMask` is JediTerm's `TextStyle.Option` number `n` (bold, italic, …). */
private fun textStyle(style: BeTerminalEntryStyle): TextStyle {
  val options = EnumSet.noneOf(TextStyle.Option::class.java)
  TextStyle.Option.entries
    .filter { option -> style.optionsMask and (1 shl option.ordinal) != 0 }
    .forEach(options::add)
  return TextStyle(
    style.foreground?.let(::terminalColor),
    style.background?.let(::terminalColor),
    options,
  )
}

/** A palette index (0 to 255), or an RGB color when the index is negative. */
private fun terminalColor(color: BeTerminalColor): TerminalColor =
  if (color.index >= 0) TerminalColor(color.index) else TerminalColor(color.r, color.g, color.b)

/**
 * IntelliJ's Clear Buffer (`TerminalClearAction` → `TerminalClearBufferEvent`, handled in the
 * frontend's `TerminalSessionInput`): drops the history and the screen, and keeps only the cursor's
 * line, moved to the top. The cursor is 1-based and the lines 0-based, so a cursor row of 0 means
 * the cursor isn't valid yet and the screen is left alone.
 */
internal fun clearTerminalBuffer(buffer: TerminalTextBuffer, terminal: JediTerminal) {
  buffer.lock()
  try {
    buffer.clearHistory()
    if (terminal.cursorY > 0) {
      val lastLine = buffer.getLine(terminal.cursorY - 1)
      buffer.clearScreenBuffer()
      buffer.addLine(lastLine)
      terminal.linePositionAbsolute(1)
    }
  } finally {
    buffer.unlock()
  }
}

/**
 * Joins [tab] to the backend's rd [session] through its [RdTtyConnector] (spec 3.3): the output,
 * the screen from before a reconnect and the title come from the session.
 */
@Deprecated(CLASSIC_TERMINAL_DEPRECATION)
internal fun bindRdSession(
  tab: TerminalTab,
  connector: RdTtyConnector,
  session: RdTerminalSession,
  sessionLifetime: Lifetime,
  scheduler: IScheduler,
  initialSize: TermSize,
) {
  // A session the client opened has both set already, before it went into the map (spec 3.4,
  // TerminalSessions.newClientSession). Only a session the backend opened (`origin = Host`) gets
  // them here.
  if (session.size.valueOrNull == null)
    session.size.set(RdTerminalSize(initialSize.columns, initialSize.rows))
  if (session.outputConnected.valueOrNull != true) session.outputConnected.set(true)
  // A session that was open before this connection (a reconnect, or the app started again) comes
  // with the screen so far; the client takes it and clears it, as JetBrains Client's
  // `setInitialState` does. Advised before the output, which continues from that screen.
  session.initialState.adviseNotNull(sessionLifetime) { state ->
    tab.restore(state)
    session.initialState.set(null)
  }
  session.output.adviseOn(sessionLifetime, scheduler) { bytes ->
    connector.onOutput(bytes.toByteArray())
  }
  session.title.advise(sessionLifetime) { backendTitle ->
    tab.setTitle(
      terminalTabTitle(
        backendTitle?.userDefinedTitle,
        backendTitle?.applicationTitle,
        backendTitle?.defaultTitle,
      ),
    )
  }
}
