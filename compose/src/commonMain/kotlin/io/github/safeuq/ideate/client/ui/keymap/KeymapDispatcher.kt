package io.github.safeuq.ideate.client.ui.keymap

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import com.jetbrains.rd.ide.model.KeyStrokeModel
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.KeyStrokes
import io.github.safeuq.ideate.client.ui.IS_MAC

/** What a view does with the actions a key stroke finds, IntelliJ's focused component context. */
interface KeyContext {
  /** Runs [actionId] if this view handles it itself; false for an id it doesn't know. */
  fun perform(actionId: String): Boolean

  /** Plain letters and digits are typing here, never shortcuts. */
  val editableText: Boolean

  /**
   * Runs the first one of [actionIds] that is on in this view's place and context, on the backend;
   * [answered] gets whether one is, on any thread, before it runs. When [answered] gives false the
   * action must not run: the key was given up meanwhile.
   */
  fun runOnBackend(actionIds: List<String>, answered: (enabled: Boolean) -> Boolean)
}

/**
 * IntelliJ's `IdeKeyEventDispatcher`: a key stroke is looked up in the active keymap
 * ([KeymapShortcuts]) and runs the first action the focused view handles, else the backend's.
 * States INIT and WAIT_FOR_SECOND_KEYSTROKE: the first stroke of a two-stroke shortcut, e.g. Emacs
 * `control X`, `control F`, waits for the second, for up to two seconds
 * (`actionSystem.secondKeystrokeTimeout`).
 *
 * One for the whole window, so a first stroke one view took can be finished by another (the root's
 * Go to File after the editor's `control X`). Touched on the UI thread only.
 */
object KeymapDispatcher {
  /** The status text while waiting for the second stroke; null otherwise. */
  var waitingText: String? by mutableStateOf(null)
    private set

  /**
   * For the status bar: the last key given up without an answer from the backend, or whose action
   * is one of [MISSING_ACTIONS].
   */
  internal var givenUp: GivenUp? by mutableStateOf(null)
    private set

  /** [number] tells two given up keys of the same action apart. */
  internal data class GivenUp(val text: String, val number: Int) {
    /** As `Notice.isShown`. */
    var isShown = false
  }

  /**
   * A key ran into [answerMs] and the backend has answered no key since: the next ones don't wait,
   * or each would block the window that long. Set back on the rd thread.
   */
  @Volatile private var backendSilent = false

  /** The backend answers again, or another session is shown. */
  internal fun backendAnswered() {
    backendSilent = false
  }

  private var firstStroke: KeyStrokeModel? = null
  private var waitStarted = 0L
  // One dispatcher per gesture of the active keymap and of MULTI_CARET_GESTURES; the action runs
  // in ClientScreen, which reads gestureActionIds, so the dispatcher's run only reports.
  private var gestureDispatchers: Map<DoubleClickShortcut, ModifierGestureDispatcher> = emptyMap()

  /**
   * IntelliJ registers six gestures besides the keymap's (`init`, ModifierKeyDoubleClickHandler.kt
   * lines 78-87): double press the multi-caret modifier, keep it held, then an action key.
   */
  private val MULTI_CARET_GESTURES =
    listOf(
      VK_UP to "EditorCloneCaretAbove",
      VK_DOWN to "EditorCloneCaretBelow",
      VK_LEFT to "EditorLeftWithSelection",
      VK_RIGHT to "EditorRightWithSelection",
      VK_HOME to "EditorLineStartWithSelection",
      VK_END to "EditorLineEndWithSelection",
    )

  /** `getMultiCaretActionModifier` (ModifierKeyDoubleClickHandler.kt line 616). */
  private val MULTI_CARET_MODIFIER = if (IS_MAC) VK_ALT else VK_CONTROL

  /** The gestures whose `run` was called by the last [gestureActionIds] event. */
  private val firedGestures = mutableListOf<DoubleClickShortcut>()

  /** Whether the last [gestureActionIds] event was consumed without an action running. */
  private var lastGestureConsumed = false

  /**
   * IntelliJ's `runningAction` (ModifierKeyDoubleClickHandler.kt lines 76, 93, 540-546): while any
   * gesture's own action performs, `MyAnActionListener.beforeActionPerformed` skips the dispatcher
   * reset, so a held arrow key runs again on each press (`repeatedInvocationOnKeyHold`).
   */
  private var runningAction = false

  /**
   * An event has come from the platform's pre-keyboard stage (Android). Once one has, only those
   * count: the later delivery repeats them, and more Shift events arrive there too (most likely the
   * keyboard app's own), which made a real double Shift fail some of the time.
   */
  private var seenBeforeSoftKeyboard = false

  /**
   * [event] as a shortcut for [context]: true when it matched one (it never types then), or started
   * or ended a two-stroke shortcut. [allowed] limits the actions looked at (the terminal's list).
   */
  fun dispatch(
    event: KeyEvent,
    context: KeyContext,
    allowed: (String) -> Boolean = { true },
  ): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val stroke = keyStrokeOf(event) ?: return false
    return dispatch(stroke, context, System.currentTimeMillis(), allowed)
  }

  /** What [stroke] can run: `IdeMouseEventDispatcher.fillActionsList`. */
  internal fun mouseActionIds(stroke: MouseStroke): List<String> =
    KeymapShortcuts.mouseActionIds(stroke) - EDITOR_MOUSE_ACTIONS

  /** The window's own actions, which a click gets as a key does through [performOwn]. */
  var windowActions: KeyContext? = null

  /**
   * `IdeMouseEventDispatcher.processEvent`: runs the first enabled action of [stroke]. False when
   * there is none, and the click does what it does without a shortcut.
   */
  fun dispatch(stroke: MouseStroke, context: KeyContext): Boolean {
    val ids = mouseActionIds(stroke)
    if (ids.any { windowActions?.perform(it) == true }) return true
    return ids.isNotEmpty() && run(stroke.toText(), ids, context)
  }

  internal fun dispatch(
    stroke: KeyStrokeModel,
    context: KeyContext,
    now: Long,
    allowed: (String) -> Boolean = { true },
  ): Boolean {
    val first = waitingFirstStroke(now)
    if (first != null) {
      val ids = secondStrokeIds(first, stroke).filter(allowed)
      // IntelliJ eats a second stroke that matches nothing and keeps waiting.
      if (ids.isEmpty()) return true
      SystemShortcuts.onUserPressedShortcut(ids, first, stroke)
      reset()
      run("Key ${stroke.keyCode}/${stroke.modifiers}", ids, context)
      return true
    }
    if (context.editableText && stroke.modifiers == 0 && isLetterOrDigit(stroke.keyCode)) {
      return false
    }
    val ids = KeymapShortcuts.actionIdsFor(stroke).filter(allowed)
    if (ids.isEmpty()) {
      if (!KeymapShortcuts.hasSecondStroke(stroke, allowed)) return false
      firstStroke = stroke
      waitStarted = now
      val entries =
        KeymapShortcuts.secondStrokesAfter(stroke, allowed).mapNotNull { (actionId, second) ->
          // IntelliJ always has a presentation text; Ideate knows only what the backend
          // registered, so an id stands in for it when it sent none.
          val text = KeymapShortcuts.backendTexts[actionId] ?: actionId
          KeyStrokes.text(second, IS_MAC)?.let { text to it }
        }
      waitingText = if (entries.isEmpty()) WAITING_TEXT else secondStrokeMessage(entries)
      return true
    }
    SystemShortcuts.onUserPressedShortcut(ids, stroke)
    return run("Key ${stroke.keyCode}/${stroke.modifiers}", ids, context)
  }

  private fun giveUp(text: String) {
    givenUp = GivenUp(text, (givenUp?.number ?: 0) + 1)
  }

  /** The status bar's notice about something Ideate doesn't have, e.g. "Recent Locations". */
  internal fun sayMissing(name: String) =
    giveUp(IdeateBundle.message("keymap.action.missing", name))

  /** Whether a first stroke waits for its second. */
  fun isWaiting(): Boolean = waitingFirstStroke(System.currentTimeMillis()) != null

  /**
   * Only [context]'s own actions for [event], nothing sent to the backend and no waiting started:
   * the window root sees every key before the focused view does, and takes only what it handles
   * itself (Go to Class, File, Symbol), as it did before keymaps.
   */
  fun performOwn(event: KeyEvent, context: KeyContext): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val stroke = keyStrokeOf(event) ?: return false
    val first = waitingFirstStroke(System.currentTimeMillis())
    val ids =
      if (first != null) secondStrokeIds(first, stroke) else KeymapShortcuts.actionIdsFor(stroke)
    if (!ids.any(context::perform)) return false
    SystemShortcuts.onUserPressedShortcut(ids, first ?: stroke, stroke.takeIf { first != null })
    gestureDispatchers.values.forEach { it.resetState() }
    reset()
    return true
  }

  /**
   * [event] as a keymap key, run like one: true when an action ran, false when no gesture
   * completed, the backend lacks the action, or every action was disabled. [beforeSoftKeyboard]:
   * [event] comes from the platform's pre-keyboard stage (Android).
   */
  fun runGesture(event: KeyEvent, beforeSoftKeyboard: Boolean, context: KeyContext): Boolean {
    val gestureEvent = gestureKeyEventOf(event) ?: return false
    return runGesture(gestureEvent, beforeSoftKeyboard, context)
  }

  /**
   * [runGesture] after the conversion, run through [run] as a keymap key; tests call it, since a
   * Compose KeyEvent can't be built in one. True when an action ran, false when no gesture
   * completed, the backend lacks the action, or every action was disabled.
   */
  internal fun runGesture(
    event: GestureKeyEvent,
    beforeSoftKeyboard: Boolean,
    context: KeyContext,
  ): Boolean {
    val ids = gestureActionIds(event, beforeSoftKeyboard)
    // A gesture with an action key consumes the action key's release and typed events without
    // running (dispatch returns true, run is not called); those must not go on to the keymap.
    if (ids.isEmpty()) return lastGestureConsumed
    runningAction = true
    try {
      return run("Gesture", ids, context)
    } finally {
      runningAction = false
    }
  }

  /**
   * The actions of the keymap's double-click gestures (`shift SHIFT`, `ctrl control`, `dblClick`)
   * when this key event completes one, else none; [ModifierGestureDispatcher] tells.
   * [beforeSoftKeyboard]: [event] comes from the platform's pre-keyboard stage (Android). A gesture
   * whose key is not a modifier (`meta 1`) is skipped, as in IntelliJ.
   */
  internal fun gestureActionIds(
    event: GestureKeyEvent,
    beforeSoftKeyboard: Boolean,
  ): List<String> {
    if (beforeSoftKeyboard) seenBeforeSoftKeyboard = true
    else if (seenBeforeSoftKeyboard) {
      lastGestureConsumed = false
      return emptyList()
    }
    val wanted = LinkedHashMap<DoubleClickShortcut, MutableList<String>>()
    for ((text, actionIds) in KeymapShortcuts.gestureActionIds()) {
      val shortcut = KeyStrokeText.parse(text)?.let(::doubleClickShortcutOf) ?: continue
      wanted.getOrPut(shortcut) { mutableListOf() } += actionIds
    }
    for ((actionKeyCode, actionId) in MULTI_CARET_GESTURES) {
      wanted.getOrPut(DoubleClickShortcut(MULTI_CARET_MODIFIER, 0, actionKeyCode)) {
        mutableListOf()
      } += actionId
    }
    // retainKeymapShortcuts (lines 272-287): an unchanged shortcut keeps its dispatcher, so a
    // keymap reload doesn't end a double click.
    val retained = gestureDispatchers.filterKeys { it in wanted }
    val dispatchers = LinkedHashMap(retained)
    for (shortcut in wanted.keys - retained.keys) {
      dispatchers[shortcut] =
        ModifierGestureDispatcher(
          shortcut.modifierKeyCode,
          shortcut.actionKeyCode,
          shortcut.requiredModifiers,
        ) {
          firedGestures += shortcut
          true
        }
    }
    gestureDispatchers = dispatchers
    firedGestures.clear()
    // MyEventDispatcher.dispatch (lines 105-133) offers the event to every dispatcher, even after
    // one returned true.
    // With an action key, dispatch also returns true for the action key's KEY_RELEASED and
    // KEY_TYPED, but only calls run on KEY_PRESSED: the ids come from the run calls.
    var consumed = false
    for ((_, dispatcher) in gestureDispatchers) {
      if (dispatcher.dispatch(event)) consumed = true
    }
    lastGestureConsumed = consumed
    return firedGestures.flatMap { wanted.getValue(it) }
  }

  /**
   * IntelliJ asks every candidate's `update` and runs the first enabled one, and keeps the key only
   * when one ran: `IdeKeyEventDispatcher.processAction` returns `chosen != null`, after
   * `Utils.runUpdateSessionForInputEvent` has waited for the updates on the UI thread. A key whose
   * actions are all disabled goes on to the focused field or the system. Ideate waits the same way;
   * the backend answers on the rd thread. Keys pressed meanwhile wait in the UI thread's queue, so
   * they come after the action, as in IntelliJ. After [answerMs] the key is given up: it is kept,
   * the status bar says so and nothing runs, also when the answer comes later. The next keys are
   * given up at once until the backend has answered one (deviation D31).
   *
   * A wait over [SLOW_ANSWER_MS] is logged with the key, the action ids and the time.
   */
  private fun run(what: String, ids: List<String>, context: KeyContext): Boolean {
    // MyAnActionListener.beforeActionPerformed (ModifierKeyDoubleClickHandler.kt lines 89-99);
    // runningAction (lines 92-95) skips the reset while a gesture's own action runs.
    if (!runningAction) gestureDispatchers.values.forEach { it.resetState() }
    if (ids.any(context::perform)) return true
    val backendIds =
      promote(ids.filter { KeymapShortcuts.isBackendAction(it) || it == EXPAND_BY_TAB })
    fun sayWhatIsMissing() =
      ids.firstNotNullOfOrNull(MISSING_ACTIONS::get)?.let {
        sayMissing(it)
      }
    if (backendIds.isEmpty()) {
      sayWhatIsMissing()
      return false
    }
    val answer = java.util.concurrent.CompletableFuture<Boolean>()
    val start = System.nanoTime()
    val wasSilent = backendSilent
    // Only the first answer counts: a failed action can answer again when it is dropped (row 151).
    // Also false when the wait ended just now.
    context.runOnBackend(backendIds) { enabled ->
      backendAnswered()
      answer.complete(enabled) && enabled
    }
    val ran = runCatching {
      answer.get(if (wasSilent) 0 else answerMs, java.util.concurrent.TimeUnit.MILLISECONDS)
    }
    // No answer in time: ends the wait for good, unless the answer came just now.
    .getOrElse { if (answer.complete(false)) null else answer.get() }
    if (ran == null) {
      backendSilent = true
      // Tab's own name, not one of the template actions before it.
      val named = backendIds.lastOrNull { it in TAB_ORDER } ?: backendIds.first()
      val action = KeymapShortcuts.backendTexts[named] ?: named
      giveUp(IdeateBundle.message("keymap.no.answer.from.backend", action))
    }
    // E.g. ⌘E: the backend's RecentFilesFallback is disabled for this client.
    if (ran == false) sayWhatIsMissing()
    val waited = (System.nanoTime() - start) / 1_000_000
    if (waited > SLOW_ANSWER_MS)
      log(
        "$what: waited $waited ms for $backendIds, " +
          when (ran) {
            true -> "ran"
            false -> "all disabled"
            null -> "no answer, given up"
          },
      )
    return ran ?: true
  }

  /**
   * IntelliJ's `VcsActionPromoter` pairs: when a key has both, the first is asked before the second
   * (`reorderActionPair`), e.g. ⌘D on the Commit list: Compare.SameVersion (the diff with the
   * repository version) before CompareTwoFiles, which keymap order puts first. ponytail: only these
   * pairs, [PRIORITY_ACTIONS] and [TAB_ORDER]; the other promoters (diff, editor, terminal) are not
   * copied.
   */
  private val PROMOTED_PAIRS =
    listOf(
      "Vcs.MoveChangedLinesToChangelist" to "ChangesView.Move",
      "Vcs.RollbackChangedLines" to "ChangesView.Revert",
      "Vcs.ShowDiffChangedLines" to "Diff.ShowDiff",
      "Compare.SameVersion" to "CompareTwoFiles",
    )

  /**
   * The backend doesn't name this one to its clients (`BLACK_LISTED_ACTION_IDS`), since JetBrains
   * Client expands an abbreviation itself; asked for it, the backend expands it.
   */
  private const val EXPAND_BY_TAB = "ExpandLiveTemplateByTab"

  /**
   * IntelliJ registers these before all others (`PriorityEditorLangActions.xml`, in this order),
   * and of a key's actions the first registered is asked first (`KeymapImpl.getActionIds`). So Tab
   * goes to a live template's next field before it indents the selected one.
   */
  private val PRIORITY_ACTIONS =
    listOf(
      "EditorChooseLookupItem",
      "EditorChooseLookupItemReplace",
      EXPAND_BY_TAB,
      "NextTemplateVariable",
      "PreviousTemplateVariable",
      "NextParameter",
      "PrevParameter",
      "EditorIndentSelection",
    )

  /** IntelliJ's `TabActionsPromoter`: these come last, the lower number first. */
  private val TAB_ORDER =
    mapOf("BraceOrQuoteOut" to 1, "EditorTab" to 2, "NextParameter" to 2, "EmacsStyleIndent" to 2)

  internal fun promote(ids: List<String>): List<String> =
    PROMOTED_PAIRS.fold(ids) { order, (high, low) ->
        val highIndex = order.indexOf(high)
        val lowIndex = order.indexOf(low)
        if (highIndex < 0 || lowIndex < 0 || highIndex < lowIndex) order
        else order.toMutableList().apply { add(lowIndex, removeAt(highIndex)) }
      }
      .sortedBy { id ->
        PRIORITY_ACTIONS.indexOf(id).let { if (it < 0) PRIORITY_ACTIONS.size else it }
      }
      .sortedBy { TAB_ORDER[it] ?: 0 }

  /** Where a slow wait is written; System.out, which the app's log file takes. */
  internal var log: (String) -> Unit = { message ->
    println(
      "${java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss.SSS"))} $message",
    )
  }

  /**
   * The actions for [first] then [second]; when none and both have modifiers, also [second] without
   * them, for a user still holding the first stroke's (`updateCurrentContext`'s "little trick").
   */
  private fun secondStrokeIds(first: KeyStrokeModel, second: KeyStrokeModel): List<String> {
    val ids = KeymapShortcuts.actionIdsFor(first, second)
    if (ids.isNotEmpty() || second.modifiers == 0 || first.modifiers == 0) return ids
    val bare = KeyStrokeModel(second.keyChar, second.keyCode, 0, second.onKeyRelease)
    return KeymapShortcuts.actionIdsFor(first, bare)
  }

  private fun waitingFirstStroke(now: Long): KeyStrokeModel? {
    if (firstStroke != null && now - waitStarted > SECOND_STROKE_TIMEOUT_MS) reset()
    return firstStroke
  }

  /**
   * IntelliJ's `init` (IdeKeyEventDispatcher.kt lines 160-170): a coroutine waits
   * `actionSystem.secondKeystrokeTimeout` after the first stroke and, if the dispatcher still
   * waits, resets it and clears the status text. Whether this call ended a wait that timed out, so
   * the screen can clear its notice; the timeout check itself stays in [waitingFirstStroke].
   */
  fun expireWait(now: Long): Boolean {
    val waiting = firstStroke != null
    waitingFirstStroke(now)
    return waiting && firstStroke == null
  }

  internal fun reset() {
    firstStroke = null
    waitingText = null
    givenUp = null
  }

  /**
   * Tests only: forget the soft-keyboard stage and every dispatcher, so nothing of one test's
   * gestures (in particular the other-key memory, which [ModifierGestureDispatcher.resetState]
   * keeps, as IntelliJ's does) leaks into the next test's.
   */
  internal fun resetDoubleShift() {
    seenBeforeSoftKeyboard = false
    gestureDispatchers = emptyMap()
  }

  private fun isLetterOrDigit(keyCode: Int) = keyCode in 0x30..0x39 || keyCode in 0x41..0x5A

  private const val SECOND_STROKE_TIMEOUT_MS = 2_000L

  /**
   * How long a key waits for the backend: until `PotemkinOverlayProgress` shows in IntelliJ
   * (`DEFAULT_PROGRESS_DELAY_MILLIS` * 10) and drops the keys typed meanwhile. Shorter on Android,
   * which offers to close an app whose main thread is blocked for 5 s.
   */
  internal var answerMs = if (System.getProperty("java.vm.name") == "Dalvik") 1_000L else 3_000L

  /** A wait longer than this is logged. */
  private const val SLOW_ANSWER_MS = 100L
  private const val WAITING_TEXT = "Waiting for second stroke"
}

/**
 * The status text while a two-stroke shortcut waits for its second, IntelliJ's
 * `IdeKeyEventDispatcher.getSecondStrokeMessage` (IdeKeyEventDispatcher.kt lines 576-597): `Prefix
 * key pressed: `, then each entry as `<presentation text> (<second stroke>)`, joined by `", "`.
 */
internal fun secondStrokeMessage(entries: List<Pair<String, String>>): String =
  "Prefix key pressed: " + entries.joinToString(", ") { "${it.first} (${it.second})" }

/** [event] as the gesture detectors take it; null for one that is neither a press nor a release. */
internal fun gestureKeyEventOf(event: KeyEvent): GestureKeyEvent? {
  val id = gestureEventId(event.type) ?: return null
  return GestureKeyEvent(
    gestureKeyCode(event),
    id,
    gestureModifiers(event),
    System.currentTimeMillis(),
  )
}

private fun gestureEventId(type: KeyEventType): KeyEventId? =
  when (type) {
    KeyEventType.KeyDown -> KeyEventId.KEY_PRESSED
    KeyEventType.KeyUp -> KeyEventId.KEY_RELEASED
    else -> null
  }

/** AWT's key code; 0 (VK_UNDEFINED) for a key no keymap names, "another key" as in AWT. */
private fun gestureKeyCode(event: KeyEvent): Int =
  when (event.key) {
    Key.ShiftLeft,
    Key.ShiftRight -> VK_SHIFT
    Key.CtrlLeft,
    Key.CtrlRight -> VK_CONTROL
    Key.AltLeft,
    Key.AltRight -> VK_ALT
    Key.MetaLeft,
    Key.MetaRight -> VK_META
    else -> keyStrokeOf(event)?.keyCode ?: 0
  }

/** On a Shift release `isShiftPressed` is false already, as in AWT. */
private fun gestureModifiers(event: KeyEvent): Int {
  var modifiers = 0
  if (event.isShiftPressed) modifiers = modifiers or SHIFT_DOWN_MASK
  if (event.isCtrlPressed) modifiers = modifiers or CTRL_DOWN_MASK
  if (event.isAltPressed) modifiers = modifiers or ALT_DOWN_MASK
  if (event.isMetaPressed) modifiers = modifiers or META_DOWN_MASK
  return modifiers
}
