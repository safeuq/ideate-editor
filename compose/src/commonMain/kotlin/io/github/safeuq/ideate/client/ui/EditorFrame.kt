package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.SettingsOpen
import io.github.safeuq.ideate.client.session.SettingsTree
import io.github.safeuq.ideate.client.session.searchTabOf
import io.github.safeuq.ideate.client.ui.component.ForgetsClipboardOwner
import io.github.safeuq.ideate.client.ui.component.WindowKeys
import io.github.safeuq.ideate.client.ui.keymap.KeyContext
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.terminal.MODIFIER_KEYS
import io.github.safeuq.ideate.client.ui.theme.IdeScale
import kotlinx.coroutines.delay

// What each window of the system with editors needs of its own: the keys, the focus, the notices.
// The main window is the only one so far (docs/plans/editor-windows.md).

/**
 * What there is once for all windows: a key pressed in any of them finds the same popups. The wide
 * layout has one screen for all projects, so [session] gives the project's on screen at the moment.
 */
internal class SharedByFrames(session: () -> ClientSession) {
  /** Which window draws a dialog or popup. */
  val popups = PopupOwners()

  /** One per editor window, each with its own scroll places and focus. */
  val editorWindows = EditorWindowStates(popups)

  /** The tab drag of each window on screen, by its dock; null is the main window. */
  val tabDrags = mutableMapOf<Int?, EditorTabDrag>()

  /** The windows on screen, by their dock; null is the main window. */
  val frames = mutableMapOf<Int?, EditorFrame>()
  val rootKeys = mutableMapOf<Int?, KeyContext>()

  /** The main menu with the current editor's own Cut, Copy and Paste. */
  var mainMenu: () -> List<MenuEntry> = { emptyList() }

  /** Opens the Problems window, or closes it. */
  var showProblems: () -> Unit = {}

  private val activeDock = { session().state.value.splitters.activeDock }

  val activeFrame: EditorFrame?
    get() = frames[activeDock()]

  /** The own actions of the window the user works in, asked at each key. */
  val windowActions =
    object : KeyContext {
      override val editableText = false

      override fun perform(actionId: String) = rootKeys[activeDock()]?.perform(actionId) == true

      override fun runOnBackend(
        actionIds: List<String>,
        answered: (enabled: Boolean) -> Boolean,
      ) {
        rootKeys[activeDock()]?.runOnBackend(actionIds, answered)
      }
    }

  /** The user works in the window [dock] from now on: it got the focus or a press. */
  val activate = { dock: Int? ->
    val splitters = session().state.value.splitters
    if (dock == null || dock in splitters.docked) session().selectWindow(splitters.currentIn(dock))
  }

  /**
   * The tool windows' Activate…ToolWindow keys (Alt+F12 Terminal, ⌘1 Project, …), set where the
   * windows are laid out.
   */
  val toolWindowKeys = ToolWindowKeys()

  /** Recent Files (⌘E) and the Switcher (⌃Tab). */
  val switcher = ScreenSwitcher(session)
  val quickSwitch = QuickSwitchScheme {
    session().openSettingsWindow(SettingsOpen(SettingsTree.KEYMAP))
  }
  val layoutActions = ToolWindowLayoutActions()
  val selectIn =
    SelectIn(
      { session().state.value },
      { switcher.openWindow(it) },
      { session().selectOpenedFile(it) },
    )
}

/** Where the root's key handler finds the tool windows' Activate…ToolWindow actions. */
internal class ToolWindowKeys {
  /** Runs one; false when [actionId] is not one of the bar's windows. */
  var activate: (actionId: String) -> Boolean = { false }

  /** The rows of View | Tool Windows. */
  var menu: () -> List<MenuEntry> = { emptyList() }

  /** Gives the editor the focus a tool window has; false when none has it. */
  var focusEditor: () -> Boolean = { false }
}

/** A view that gets the focus back when a popup closes or its project comes to the front. */
internal sealed interface FocusOwner {
  data object Editor : FocusOwner

  data class Window(val id: String) : FocusOwner
}

/** What has the keyboard focus in one window, and what the window shows for a moment. */
internal class EditorFrame(
  /** The dock it is; null: the main window. */
  val dock: Int? = null,
) {
  /** The window's root: with nothing else focused, its keys work through it. */
  val root = FocusRequester()

  /** The root or a view in the window has the focus. */
  var hasFocus by mutableStateOf(false)

  /**
   * A view in the window has the focus, not the root itself: a click gave it to the terminal, a
   * tool window or a field (row 132).
   */
  var inScreen by mutableStateOf(false)

  /** Whether the editor island has the keyboard, for the keyboard bar's Undo and Redo. */
  var inEditor by mutableStateOf(false)
  /** Null on Android. */
  var windowFocus: WindowFocus? = null

  /** The editor had the focus before it went to no view, e.g. when a file is opened anew. */
  var editorHadLast by mutableStateOf(false)

  /** What had the focus before the popup that shows now, for [FocusAfterPopup]. */
  var focusBeforePopup: FocusOwner? = null

  /** The soft keyboard was open then. */
  var keyboardBeforePopup = false

  /**
   * The editor of a file chosen in a popup gets the focus, whichever view had it before
   * (`Switcher.navigate`, `FileStructurePopup`: `requestFocus = true`); a finger's choice too. The
   * soft keyboard stays as it was before the popup.
   */
  suspend fun focusChosenEditor(softKeyboard: SoftKeyboard) {
    focusBeforePopup = FocusOwner.Editor
    softKeyboard.giveFocus(keyboardBeforePopup, { inEditor }) { editorRequests++ }
  }

  /**
   * Counts the requests to focus the editor. Asked for after the window closes; the editor composed
   * anew without the bottom area would drop a focus given before that.
   */
  var editorRequests by mutableStateOf(0)

  /** The status bar's text for a few seconds, e.g. "Waiting for second stroke". */
  var notice by mutableStateOf<String?>(null)

  /**
   * The last press was a finger's; before any press too, so that a phone's keyboard stays closed.
   * Compose's InputMode can't tell: a mouse click counts as Touch there.
   */
  var fingerPress by mutableStateOf(true)
}

/** A window's own actions ([root]) and what its root does with a key. */
internal class FrameKeys(
  val root: KeyContext,
  val window: WindowKeys,
  /** True when the event completes a keymap double-click gesture and its action ran. */
  val onGesture: (event: KeyEvent, beforeSoftKeyboard: Boolean) -> Boolean,
)

/**
 * The keys of [frame], and the effects that go with the window as a whole: its notices, and the
 * focus told to the backend. [showMainMenu] opens the menu of the three-line button; false without.
 */
@Composable
internal fun frameKeys(
  state: SessionState,
  session: ClientSession,
  frame: EditorFrame,
  shared: SharedByFrames,
  showMainMenu: () -> Boolean,
): FrameKeys {
  LaunchedEffect(frame.notice) {
    if (frame.notice != null) {
      delay(3000)
      frame.notice = null
    }
  }
  val isActive = state.splitters.activeDock == frame.dock
  // The session's notices, e.g. "Type Hierarchy is not supported in Ideate yet".
  LaunchedEffect(state.notice) {
    val notice = state.notice ?: return@LaunchedEffect
    if (!isActive || notice.isShown) return@LaunchedEffect
    notice.isShown = true
    frame.notice = notice.text
  }
  val isFocused = LocalWindowInfo.current.isWindowFocused
  val windowFocus = LocalWindowFocus.current
  frame.windowFocus = windowFocus
  LaunchedEffect(isFocused) {
    if (!isFocused) return@LaunchedEffect
    shared.activate(frame.dock)
    if (windowFocus != null) session.useFocus(windowFocus)
  }
  // The window's own actions for the keymap's keys; any other goes to the backend in the project's
  // context (IntelliJ runs it with the focused component's data, here none).
  val rootKeys =
    object : KeyContext {
      override val editableText = false

      override fun perform(actionId: String): Boolean {
        val searchTab = searchTabOf(actionId)
        if (searchTab != null) {
          // Taken even when Search Everywhere can't open now, so the backend's own Go to popup
          // never starts from a view below.
          val search = session.searchEverywhere
          if (search != null && state.search == null) search.open(searchTab)
          return true
        }
        if (actionId == ClientSession.SHOW_SETTINGS) {
          session.openSettingsWindow(SettingsOpen())
          return true
        }
        if (actionId == ClientSession.CONFIGURE_EDITOR_TABS) {
          session.openSettingsWindow(SettingsOpen(SettingsTree.EDITOR_TABS))
          return true
        }
        if (actionId == ClientSession.FIND_IN_PATH) {
          session.openFindInFiles()
          return true
        }
        if (actionId == ClientSession.REPLACE_IN_PATH) {
          session.openFindInFiles(replace = true)
          return true
        }
        if (actionId == ClientSession.VIEW_BREAKPOINTS) {
          session.viewBreakpoints()
          return true
        }
        if (actionId == ClientSession.GOTO_LINE) {
          session.goToLine()
          return true
        }
        if (actionId == ClientSession.FILE_STRUCTURE) {
          session.openFileStructure()
          return true
        }
        // A dock has none.
        if (actionId == ClientSession.SHOW_NAV_BAR && frame.dock == null) {
          session.jumpToNavigationBar()
          return true
        }
        if (actionId == ClientSession.QUICK_DOCUMENTATION) {
          session.openQuickDocumentation()
          return true
        }
        if (actionId == ClientSession.CLOSE_PROJECT) {
          session.runFoundAction(actionId)
          return true
        }
        if (actionId == "MainMenuButton.ShowMenu" && showMainMenu()) return true
        // A tool window's own first: the Project tree opens its row.
        if (actionId == OPEN_IN_NEW_WINDOW && session.activeToolWindow == null) {
          session.state.value.selectedEditor?.let(session::openInNewWindow)
          return true
        }
        // The terminal splits its own tab with these keys.
        if (session.activeToolWindow != ToolWindow.TERMINAL.id && session.runSplitAction(actionId))
          return true
        return session.runTabAction(actionId) ||
          shared.switcher.perform(actionId) ||
          shared.quickSwitch.perform(actionId) ||
          shared.layoutActions.perform(actionId) ||
          shared.selectIn.perform(actionId) ||
          session.debugAction(actionId) ||
          session.toggleInEditor(actionId) ||
          shared.toolWindowKeys.activate(actionId) ||
          IdeScale.perform(actionId)
      }

      override fun runOnBackend(
        actionIds: List<String>,
        answered: (enabled: Boolean) -> Boolean,
      ) = session.runWindowAction(actionIds, answered)
    }
  SideEffect {
    shared.frames[frame.dock] = frame
    shared.rootKeys[frame.dock] = rootKeys
  }
  DisposableEffect(shared) {
    if (frame.dock == null) KeymapDispatcher.windowActions = shared.windowActions
    onDispose {
      shared.frames -= frame.dock
      shared.rootKeys -= frame.dock
      if (frame.dock == null && KeymapDispatcher.windowActions === shared.windowActions)
        KeymapDispatcher.windowActions = null
    }
  }
  val onGestureKey = onGestureKey@{ event: KeyEvent, beforeSoftKeyboard: Boolean ->
    if (state.search != null) return@onGestureKey false
    KeymapDispatcher.runGesture(event, beforeSoftKeyboard, rootKeys)
  }
  val windowKeys =
    WindowKeys(
      // The root sees a key before the focused view: it takes only its own actions here (Go to
      // Class, File, Symbol, the main menu), whichever keys the keymap gives them.
      preview = {
        shared.switcher.host.onRootKey(it) ||
          onGestureKey(it, false) ||
          KeymapDispatcher.performOwn(it, rootKeys)
      },
      unhandled = { KeymapDispatcher.dispatch(it, rootKeys) },
    )
  // "Waiting for second stroke" after the first stroke of a two-stroke shortcut.
  LaunchedEffect(KeymapDispatcher.waitingText) {
    KeymapDispatcher.waitingText?.takeIf { isActive }?.let { frame.notice = it }
  }
  // IdeKeyEventDispatcher's init (lines 160-170): after two seconds a wait still running resets
  // and clears the status text; a new first stroke changes waitingText and restarts this effect.
  LaunchedEffect(KeymapDispatcher.waitingText) {
    val shown = KeymapDispatcher.waitingText ?: return@LaunchedEffect
    delay(2_000)
    if (KeymapDispatcher.expireWait(System.currentTimeMillis()) && frame.notice == shown)
      frame.notice = null
  }
  // "Reformat Code: no answer from the IDE Backend" after a key given up (deviation D31).
  LaunchedEffect(session) { if (frame.dock == null) KeymapDispatcher.backendAnswered() }
  LaunchedEffect(KeymapDispatcher.givenUp) {
    val givenUp = KeymapDispatcher.givenUp ?: return@LaunchedEffect
    if (!isActive || givenUp.isShown) return@LaunchedEffect
    givenUp.isShown = true
    val shown = givenUp.text
    frame.notice = shown
    delay(5_000)
    if (frame.notice == shown) frame.notice = null
  }
  // The root takes the focus when the window first shows, so ⌘O and double Shift work before
  // anything is clicked: with nothing focused, no key event reaches onPreviewKeyEvent (row 46). A
  // click on the editor or a field moves the focus there; a focusable Box opens no soft keyboard.
  // Again each time nothing has the focus any more: a tool window covers the editor on a phone, or
  // the view that had it is gone (issue 552).
  // Not while the user works in another window: asking would take the focus from that one.
  LaunchedEffect(frame.hasFocus, isActive) {
    if (isActive && !frame.hasFocus) frame.root.requestFocus()
  }
  return FrameKeys(rootKeys, windowKeys, onGestureKey)
}

/**
 * Tells [report] when Ideate gets or loses the focus, once each. Between two of its windows none
 * has it for a moment, so a loss counts only after [FOCUS_SETTLES_MS].
 *
 * Only the project on screen, [shown], has it: another one takes it over, as between the frames of
 * JetBrains Client. The backend analyses the files of the project with the active frame only
 * (`DaemonCodeAnalyzerImpl.isInActiveProject`).
 */
@Composable
fun <T : Any> ReportAppFocus(shown: T, report: (project: T, focused: Boolean) -> Unit) {
  val hasFocus = LocalAppHasFocus.current?.invoke() ?: LocalWindowInfo.current.isWindowFocused
  var reported by remember { mutableStateOf<Pair<T, Boolean>?>(null) }
  LaunchedEffect(shown, hasFocus) {
    reported?.let { (before, hadFocus) -> if (before != shown && hadFocus) report(before, false) }
    if (reported?.first != shown) reported = null
    if (!hasFocus) delay(FOCUS_SETTLES_MS)
    if (hasFocus != reported?.second) report(shown, hasFocus)
    reported = shown to hasFocus
  }
}

internal const val FOCUS_SETTLES_MS = 100L

/**
 * The root of [frame]: its keys, its focus and where the pointer is. [onEscape] gets Escape before
 * anything else, e.g. to end a drag; true when it did something.
 */
internal fun Modifier.editorFrame(
  frame: EditorFrame,
  keys: FrameKeys,
  state: SessionState,
  session: ClientSession,
  shared: SharedByFrames,
  onEscape: () -> Boolean,
): Modifier =
// On Android, while the editor or the terminal takes text, a key goes to the keyboard app
// before onPreviewKeyEvent: the keyboard app keeps `4` of a typed `$` (and commits "$") but
// passes its Shift on, so two `$` looked like a double Shift. This sees every key first.
onPreInterceptKeyBeforeSoftKeyboard { event ->
  hideBalloonsByKey(event, session)
  keys.onGesture(event, true)
}
  .onPreviewKeyEvent { event ->
    hideBalloonsByKey(event, session)
    val isEscape = event.key == Key.Escape && event.type == KeyEventType.KeyDown
    (isEscape && (onEscape() || cancelUnfocusedPopup(session, shared.popups))) ||
      keys.window.preview(event)
  }
// A key no view took, or the root's own when it has the focus: the whole keymap.
.onKeyEvent { event ->
    keys.window.unhandled(event) || (isFocusEditorKey(event) && shared.toolWindowKeys.focusEditor())
  }
// After the key handlers: they see the root's own events only as its parents.
.onFocusChanged {
    frame.hasFocus = it.hasFocus
    frame.inScreen = it.hasFocus && !it.isFocused
  }
  .focusRequester(frame.root)
  .focusable()
// Where the pointer is, for a popup the backend places "at the mouse". It reads Compose
// pointer events: the real mouse or touch screen, and also the agent MCP's injected clicks
// and moves, so in an agent-driven run "at the mouse" is the agent's last point, on purpose.
.trackPointer(session::pointerAt)
  .runsMouseShortcuts { keys.root.takeIf { state.luxDialogs.all { it.popup } } }
  .pointerInput(Unit) {
    awaitPointerEventScope {
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        if (event.type == PointerEventType.Press) {
          frame.fingerPress = event.changes.any { it.type == PointerType.Touch }
          LastPress.isFinger = frame.fingerPress
          shared.activate(frame.dock)
          // Before the click: a dialog's field in another window may have the keys.
          frame.windowFocus?.let(session::useFocus)
        }
      }
    }
  }

/**
 * `BalloonImpl.myAwtActivityListener`: a key anywhere outside closes a balloon with
 * `hideOnKeyOutside`, e.g. "Nothing found" beside the Find button, and still does its own work. Not
 * Android's Back, which would also leave the screen.
 */
private fun hideBalloonsByKey(event: KeyEvent, session: ClientSession) {
  if (event.type != KeyEventType.KeyDown) return
  if (event.key in MODIFIER_KEYS || event.key == Key.Back) return
  session.backendBalloons.value
    .filter { it.settings.hideOnKeyOutside }
    .forEach(session::hideBalloon)
}

/**
 * Escape closes the newest popup also when it was opened without the focus, e.g. Quick Definition
 * from the Project view (`StackingPopupDispatcherImpl.dispatchKeyEvent`), before the editor's own
 * Escape, as `IdeEventQueue` asks the popups first. A popup or dialog with the keyboard takes it
 * itself.
 */
private fun cancelUnfocusedPopup(session: ClientSession, owners: PopupOwners): Boolean {
  if (owners.withKeyboard.isNotEmpty()) return false
  val popup = session.state.value.backendPopups.lastOrNull() ?: return false
  if (!popup.model.settings.cancelKeyEnabled) return false
  session.popupCancel(popup, byKey = true)
  return true
}

/** The keys go to what has the focus in the window that is used again. */
private fun ClientSession.useFocus(focus: WindowFocus) {
  focusEmbedded(focus.embeddedEditor)
  focusedValues.evaluate = focus.evaluateValue
}

/** Gives the focus to [editor] at each of [EditorFrame.editorRequests]. */
@Composable
internal fun FocusRequestedEditor(frame: EditorFrame, editor: EditorWindowState) {
  LaunchedEffect(frame.editorRequests) { if (frame.editorRequests > 0) frame.focusEditor(editor) }
}

private suspend fun EditorFrame.focusEditor(editor: EditorWindowState) {
  editorHadLast = true
  editor.takesFocusOncePlaced = false
  // The root keeps the keys working where the editor is off screen (phone upright).
  if (!editor.focus.requestFocus()) root.requestFocus()
  // A window that just opened has laid out no editor yet.
  if (dock != null && !inEditor) editor.focus.requestWhenShown()
}

/** Asks for the focus for [editor], the current one, where the user goes on typing in it. */
@Composable
internal fun KeepEditorFocus(
  state: SessionState,
  session: ClientSession,
  frame: EditorFrame,
  editor: EditorWindowState,
  softKeyboard: SoftKeyboard,
  onNavigated: () -> Unit,
) {
  // Only the window the current editor is in takes the focus.
  val isActive = state.splitters.activeDock == frame.dock
  // Another window can have become the current one since a request: then the focus is that one's.
  // Taken here all the same, it would make this window current again, and the two would take the
  // focus from each other without end.
  var requests by remember { mutableStateOf(0) }
  LaunchedEffect(requests) { if (requests > 0 && isActive) frame.focusEditor(editor) }
  val bringToFront = LocalBringToFront.current
  // A double click in a tool window also gives the editor the focus:
  // EditSourceOnDoubleClickHandler
  // → OpenSourceUtil.navigate(requestFocus = true). In a window the backend paints (Structure) it
  // asks for the focus itself.
  LaunchedEffect(session, state.editorFocusRequests) {
    if (state.editorFocusRequests == 0 || !isActive) return@LaunchedEffect
    if (frame.dock == null) {
      // An editor window that opens takes the focus with a request from before it was there.
      if (state.editorFocusRequests == session.handledFocusRequests) return@LaunchedEffect
      session.handledFocusRequests = state.editorFocusRequests
    }
    val keyboardWasOpen = softKeyboard.isOpen
    onNavigated()
    bringToFront()
    softKeyboard.giveFocus(keyboardWasOpen, { editor.hasFocus }) { requests++ }
  }
  ForgetsClipboardOwner { frame.inScreen }
  SideEffect { if (frame.inScreen) frame.editorHadLast = frame.inEditor }
  // A file opened anew has no editor for a moment, and the focus goes with the old one's: the new
  // editor takes it, unless another view has it by then. The same for a diff's sides.
  val shownEditor = state.editors.firstOrNull { it.path == state.selectedEditor }?.path
  val shownSides = state.diffs[shownEditor]?.let { shownSides(it, state) }
  // And when another editor window becomes the current one, e.g. after a split, or the current
  // one's view moves to another place in the tree, which takes the focus from it.
  val tree = state.splitters.docked[frame.dock] ?: state.splitters.root
  LaunchedEffect(shownEditor, shownSides, state.splitters.currentId, tree) {
    if (shownEditor == null || !frame.editorHadLast || !isActive) return@LaunchedEffect
    val keyboardWasOpen = softKeyboard.isOpen
    // Until the old editor's loss of the focus is known. Often it is by now: then the new one takes
    // it in this frame, before the next letter (issue 951).
    if (frame.inScreen) withFrameNanos {}
    val isInOtherWindow = frame.inEditor && !editor.hasFocus
    if (!frame.inScreen || isInOtherWindow)
      softKeyboard.giveFocus(keyboardWasOpen, { frame.inScreen }) {
        if (!editor.focus.requestFocus()) {
          editor.takesFocusOncePlaced = true
          requests++
        }
      }
  }
}

/** The tool windows' part of the focus, for [FocusAfterPopup]; an editor dock has none. */
internal interface ToolWindowsFocus {
  /** The window the focus is in, by id; null: none. */
  val activeWindow: String?

  /** The window that is to take the focus, by id. */
  var windowRequest: String?
}

/**
 * A popup opened from the editor or a tool window takes the keys; when the last one closes they go
 * back to the view that had them, as AWT gives the frame's focus back to the component that had it
 * before IntelliJ's popup window took it (row 124, issue 892). The File Structure popup and the
 * Switcher are windows of their own as well.
 */
@Composable
internal fun FocusAfterPopup(
  state: SessionState,
  frame: EditorFrame,
  shared: SharedByFrames,
  toolWindows: ToolWindowsFocus?,
) {
  val popupShown =
    state.backendPopups.any { !it.atCaret } ||
      // One the backend paints, e.g. the branches of Git > Branches….
      state.luxDialogs.any { it.popup && it.focusableWindowState } ||
      state.fileStructure != null ||
      state.crumbBar?.hasKeyboard == true && frame.dock == null ||
      shared.popups.isIn(frame.dock, shared.switcher.host) ||
      shared.popups.isIn(frame.dock, shared.switcher.locations) ||
      shared.popups.isIn(frame.dock, shared.quickSwitch)
  val softKeyboard = rememberSoftKeyboard()
  fun noteFocus() {
    val before =
      if (frame.inEditor) FocusOwner.Editor
      else toolWindows?.activeWindow?.let(FocusOwner::Window) ?: return
    if (before == frame.focusBeforePopup) return
    frame.focusBeforePopup = before
    frame.keyboardBeforePopup = softKeyboard.isOpen
  }
  // While composing: this stands before the popups, which take the focus once composed. And later,
  // when the user goes to another view while a popup stays open.
  remember(popupShown) {
    if (!popupShown) return@remember
    // Also where no view had the focus: a file chosen in the popup gets it.
    frame.keyboardBeforePopup = softKeyboard.isOpen
    noteFocus()
  }
  SideEffect { if (popupShown) noteFocus() }
  LaunchedEffect(popupShown) {
    if (popupShown) return@LaunchedEffect
    val before = frame.focusBeforePopup ?: return@LaunchedEffect
    frame.focusBeforePopup = null
    // Not when the click that closed it gave the focus to another view (the terminal), nor
    // while a backend dialog the popup's item opened has it (row 132), nor when the item opened
    // a tool window.
    val somethingFocused =
      frame.inScreen || state.luxDialogs.any { !it.popup } || toolWindows?.windowRequest != null
    if (!focusBackAfterPopup(hadKeys = true, popupStillShown = false, somethingFocused))
      return@LaunchedEffect
    softKeyboard.giveFocus(frame.keyboardBeforePopup, { frame.inScreen }) {
      when (before) {
        FocusOwner.Editor -> frame.editorRequests++
        is FocusOwner.Window -> toolWindows?.windowRequest = before.id
      }
    }
  }
}
