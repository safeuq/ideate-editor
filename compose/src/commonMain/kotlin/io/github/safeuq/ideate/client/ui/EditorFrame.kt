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
import io.github.safeuq.ideate.client.ui.component.WindowKeys
import io.github.safeuq.ideate.client.ui.keymap.KeyContext
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.theme.IdeScale
import kotlinx.coroutines.delay

// What each window of the system with editors needs of its own: the keys, the focus, the notices.
// The main window is the only one so far (docs/plans/editor-windows.md).

/** What there is once for all windows: a key pressed in any of them finds the same popups. */
internal class SharedByFrames(session: ClientSession) {
  /** One per editor window, each with its own scroll places and focus. */
  val editorWindows = EditorWindowStates()

  /**
   * The tool windows' Activate…ToolWindow keys (Alt+F12 Terminal, ⌘1 Project, …), set where the
   * windows are laid out.
   */
  val toolWindowKeys = ToolWindowKeys()

  /** Recent Files (⌘E) and the Switcher (⌃Tab). */
  val switcher = ScreenSwitcher(session)
  val quickSwitch = QuickSwitchScheme {
    session.openSettingsWindow(SettingsOpen(SettingsTree.KEYMAP))
  }
  val layoutActions = ToolWindowLayoutActions()
  val selectIn =
    SelectIn(
      { session.state.value },
      { switcher.openWindow(it) },
      session::selectOpenedFile,
      session::selectEditor,
    )
}

/** Where the root's key handler finds the tool windows' Activate…ToolWindow actions. */
internal class ToolWindowKeys {
  /** Runs one; false when [actionId] is not one of the bar's windows. */
  var activate: (actionId: String) -> Boolean = { false }

  /** Gives the editor the focus a tool window has; false when none has it. */
  var focusEditor: () -> Boolean = { false }
}

/** What has the keyboard focus in one window, and what the window shows for a moment. */
internal class EditorFrame {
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

  /** The editor had the focus before it went to no view, e.g. when a file is opened anew. */
  var editorHadLast by mutableStateOf(false)

  /** The editor had the focus when the first of the backend's popups opened. */
  var editorBeforePopup by mutableStateOf(false)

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
  // The session's notices, e.g. "Type Hierarchy is not supported in Ideate yet".
  LaunchedEffect(state.notice) { state.notice?.let { frame.notice = it.text } }
  // The window's focus, for the backend's frame, as JetBrains Client sends its frame's. No size:
  // deviation D1 (docs/deviations.md).
  ReportAppFocus(session::setFrameFocused)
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
        if (actionId == ClientSession.SHOW_NAV_BAR) {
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
        // The terminal splits its own tab with these keys.
        if (session.activeToolWindow != ToolWindow.TERMINAL.id && session.runSplitAction(actionId))
          return true
        return shared.switcher.perform(actionId) ||
          shared.quickSwitch.perform(actionId) ||
          shared.layoutActions.perform(actionId) ||
          shared.selectIn.perform(actionId) ||
          session.debugAction(actionId) ||
          shared.toolWindowKeys.activate(actionId) ||
          IdeScale.perform(actionId)
      }

      override fun runOnBackend(actionId: String, answered: (enabled: Boolean) -> Boolean) =
        session.runWindowAction(actionId, answered)
    }
  DisposableEffect(rootKeys) {
    KeymapDispatcher.windowActions = rootKeys
    onDispose { KeymapDispatcher.windowActions = null }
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
    KeymapDispatcher.waitingText?.let { frame.notice = it }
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
  LaunchedEffect(session) { KeymapDispatcher.backendAnswered() }
  LaunchedEffect(KeymapDispatcher.givenUp) {
    val shown = KeymapDispatcher.givenUp?.text ?: return@LaunchedEffect
    frame.notice = shown
    delay(5_000)
    if (frame.notice == shown) frame.notice = null
  }
  // The root takes the focus when the window first shows, so ⌘O and double Shift work before
  // anything is clicked: with nothing focused, no key event reaches onPreviewKeyEvent (row 46). A
  // click on the editor or a field moves the focus there; a focusable Box opens no soft keyboard.
  // Again each time nothing has the focus any more: a tool window covers the editor on a phone, or
  // the view that had it is gone (issue 552).
  LaunchedEffect(frame.hasFocus) { if (!frame.hasFocus) frame.root.requestFocus() }
  return FrameKeys(rootKeys, windowKeys, onGestureKey)
}

/**
 * Tells [report] when Ideate gets or loses the focus, once each. Between two of its windows none
 * has it for a moment, so a loss counts only after [FOCUS_SETTLES_MS].
 */
@Composable
internal fun ReportAppFocus(report: (focused: Boolean) -> Unit) {
  val hasFocus = LocalAppHasFocus.current?.invoke() ?: LocalWindowInfo.current.isWindowFocused
  var reported by remember { mutableStateOf<Boolean?>(null) }
  LaunchedEffect(hasFocus) {
    if (!hasFocus) delay(FOCUS_SETTLES_MS)
    if (hasFocus != reported) report(hasFocus)
    reported = hasFocus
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
  keys.onGesture(event, true)
}
  .onPreviewKeyEvent { event ->
    val isEscape = event.key == Key.Escape && event.type == KeyEventType.KeyDown
    (isEscape && onEscape()) || keys.window.preview(event)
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
        }
      }
    }
  }

/** Gives the focus to [editor] at each of [EditorFrame.editorRequests]. */
@Composable
internal fun FocusRequestedEditor(frame: EditorFrame, editor: EditorWindowState) {
  val editorFocus = editor.focus
  LaunchedEffect(frame.editorRequests) {
    if (frame.editorRequests == 0) return@LaunchedEffect
    frame.editorHadLast = true
    // The root keeps the keys working where the editor is off screen (phone upright).
    if (!editorFocus.requestFocus()) frame.root.requestFocus()
  }
}

/** Asks for the focus for [editor], the current one, where the user goes on typing in it. */
@Composable
internal fun KeepEditorFocus(
  state: SessionState,
  frame: EditorFrame,
  editor: EditorWindowState,
  softKeyboard: SoftKeyboard,
  onNavigated: () -> Unit,
) {
  // A double click in a tool window also gives the editor the focus:
  // EditSourceOnDoubleClickHandler
  // → OpenSourceUtil.navigate(requestFocus = true). In a window the backend paints (Structure) it
  // asks for the focus itself. Not a finger's double tap: the focus would open the soft keyboard.
  // A diff's sides open none, and F7 works only with the focus in one.
  LaunchedEffect(state.editorFocusRequests) {
    if (state.editorFocusRequests == 0) return@LaunchedEffect
    onNavigated()
    if (!frame.fingerPress || state.selectedEditor in state.diffs) frame.editorRequests++
  }
  SideEffect { if (frame.inScreen) frame.editorHadLast = frame.inEditor }
  // A file opened anew has no editor for a moment, and the focus goes with the old one's: the new
  // editor takes it, unless another view has it by then. The same for a diff's sides.
  val shownEditor = state.editors.firstOrNull { it.path == state.selectedEditor }?.path
  val shownSides = state.diffs[shownEditor]?.let { shownSides(it, state) }
  // And when another editor window becomes the current one, e.g. after a split, or the current
  // one's view moves to another place in the tree, which takes the focus from it.
  LaunchedEffect(shownEditor, shownSides, state.splitters.currentId, state.splitters.root) {
    if (shownEditor == null || !frame.editorHadLast) return@LaunchedEffect
    val keyboardWasOpen = softKeyboard.isOpen
    // Until the old editor's loss of the focus is known.
    withFrameNanos {}
    val isInOtherWindow = frame.inEditor && !editor.hasFocus
    if (!frame.inScreen || isInOtherWindow)
      softKeyboard.giveFocus(keyboardWasOpen, { frame.inScreen }) { frame.editorRequests++ }
  }
}

/**
 * A backend popup opened from the editor (a status bar widget's list) takes the keys; when the last
 * one closes they go back to the editor, as AWT gives the frame's focus back to the component that
 * had it before IntelliJ's popup window took it (row 124). The File Structure popup and the
 * Switcher are windows of their own as well.
 */
@Composable
internal fun FocusEditorAfterPopup(
  state: SessionState,
  frame: EditorFrame,
  shared: SharedByFrames,
) {
  val backendPopupShown =
    state.backendPopups.any { !it.atCaret } ||
      state.fileStructure != null ||
      state.crumbBar?.hasKeyboard == true ||
      shared.switcher.host.model != null ||
      shared.switcher.locations.isOpen ||
      shared.quickSwitch.step != null
  // After composition, before the popup's own focus request runs.
  SideEffect { if (backendPopupShown && frame.inEditor) frame.editorBeforePopup = true }
  LaunchedEffect(backendPopupShown) {
    if (!backendPopupShown && frame.editorBeforePopup) {
      frame.editorBeforePopup = false
      // Not when the click that closed it gave the focus to another view (the terminal), nor
      // while a backend dialog the popup's item opened has it (row 132).
      if (
        focusBackToEditor(
          editorHadKeys = true,
          popupStillShown = false,
          somethingFocused = frame.inScreen || state.luxDialogs.any { !it.popup },
        )
      )
        frame.editorRequests++
    }
  }
}
