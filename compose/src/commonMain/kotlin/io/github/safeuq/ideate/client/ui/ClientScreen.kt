@file:OptIn(kotlinx.coroutines.FlowPreview::class)

package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.BackendToolWindow
import io.github.safeuq.ideate.client.session.Breakpoints
import io.github.safeuq.ideate.client.session.ClientAction
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DEBUG_WINDOW
import io.github.safeuq.ideate.client.session.DOCUMENTATION_WINDOW
import io.github.safeuq.ideate.client.session.EditorTab
import io.github.safeuq.ideate.client.session.EditorWindow
import io.github.safeuq.ideate.client.session.ErrorStripe
import io.github.safeuq.ideate.client.session.FRONTEND_ONLY_CLIENT_ACTIONS
import io.github.safeuq.ideate.client.session.FocusedPane
import io.github.safeuq.ideate.client.session.HeaderActions
import io.github.safeuq.ideate.client.session.IdeateLayout
import io.github.safeuq.ideate.client.session.LayoutsMenu
import io.github.safeuq.ideate.client.session.LuxDialog
import io.github.safeuq.ideate.client.session.MORE_RUN_ACTIONS
import io.github.safeuq.ideate.client.session.NAVIGATION_CLIENT_ACTIONS
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.ProblemsView
import io.github.safeuq.ideate.client.session.ProcessClose
import io.github.safeuq.ideate.client.session.SavedLayout
import io.github.safeuq.ideate.client.session.SearchTab
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.SettingsOpen
import io.github.safeuq.ideate.client.session.SettingsTree
import io.github.safeuq.ideate.client.session.SplitActions
import io.github.safeuq.ideate.client.session.StructureViews
import io.github.safeuq.ideate.client.session.ToolWindowDefaultLayoutManager
import io.github.safeuq.ideate.client.session.WatchPlace
import io.github.safeuq.ideate.client.session.editorIn
import io.github.safeuq.ideate.client.session.hasTabLabels
import io.github.safeuq.ideate.client.session.previewOf
import io.github.safeuq.ideate.client.session.searchTabOf
import io.github.safeuq.ideate.client.session.stripsIn
import io.github.safeuq.ideate.client.session.terminal.TerminateQuestion
import io.github.safeuq.ideate.client.session.terminal.terminalIdOf
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.SearchHistory
import io.github.safeuq.ideate.client.ui.component.SplitPane
import io.github.safeuq.ideate.client.ui.component.SplitTreeView
import io.github.safeuq.ideate.client.ui.component.ThreePanes
import io.github.safeuq.ideate.client.ui.component.WindowKeys
import io.github.safeuq.ideate.client.ui.component.allowedPaneSize
import io.github.safeuq.ideate.client.ui.component.paneGap
import io.github.safeuq.ideate.client.ui.dialog.AssignShortcut
import io.github.safeuq.ideate.client.ui.keymap.KeyContext
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.lux.LuxDialogs
import io.github.safeuq.ideate.client.ui.lux.LuxPaneView
import io.github.safeuq.ideate.client.ui.lux.PopupOwner
import io.github.safeuq.ideate.client.ui.lux.luxFactor
import io.github.safeuq.ideate.client.ui.lux.topmostDialog
import io.github.safeuq.ideate.client.ui.popup.BackendPopups
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView
import io.github.safeuq.ideate.client.ui.terminal.BelowAnchorCentre
import io.github.safeuq.ideate.client.ui.terminal.EditorKeyBar
import io.github.safeuq.ideate.client.ui.terminal.TerminalCell
import io.github.safeuq.ideate.client.ui.terminal.TerminalFocus
import io.github.safeuq.ideate.client.ui.terminal.TerminalHeaderTabs
import io.github.safeuq.ideate.client.ui.terminal.TerminalKeyBar
import io.github.safeuq.ideate.client.ui.terminal.TerminalRenameBalloon
import io.github.safeuq.ideate.client.ui.terminal.TerminalSplits
import io.github.safeuq.ideate.client.ui.terminal.TerminalTabContent
import io.github.safeuq.ideate.client.ui.terminal.TerminalToolWindow
import io.github.safeuq.ideate.client.ui.terminal.TerminalWindowEffects
import io.github.safeuq.ideate.client.ui.terminal.terminalCellGap
import io.github.safeuq.ideate.client.ui.terminal.terminalEditorTabMenu
import io.github.safeuq.ideate.client.ui.terminal.terminalGearMenu
import io.github.safeuq.ideate.client.ui.theme.IdeScale
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.caretBlinking
import io.github.safeuq.ideate.client.ui.theme.changeStripeNames
import io.github.safeuq.ideate.client.ui.theme.chosenEditorFontSize
import io.github.safeuq.ideate.client.ui.theme.chosenStripeNames
import io.github.safeuq.ideate.client.ui.theme.consoleFont
import io.github.safeuq.ideate.client.ui.theme.editorFont
import io.github.safeuq.ideate.client.ui.theme.editorShown
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.ligatures
import io.github.safeuq.ideate.client.ui.theme.lineNumberFontSizeDelta
import io.github.safeuq.ideate.client.ui.theme.stripeNames
import io.github.safeuq.ideate.client.ui.theme.terminalFont
import io.github.safeuq.ideate.client.ui.theme.terminalOptions
import io.github.safeuq.ideate.client.ui.theme.uiFontSize
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// Only common Compose APIs here (no AWT, no desktop-only modules), so this screen can move to
// Android as is.

/** Phone upright shows one of these at a time; swipes move between them. */
private enum class Page {
  LEFT,
  /** The editor, or the bottom tool windows in its place. */
  MIDDLE,
  RIGHT,
}

private fun Side.page() =
  when (this) {
    Side.LEFT -> Page.LEFT
    Side.RIGHT -> Page.RIGHT
    Side.BOTTOM -> Page.MIDDLE
  }

/**
 * The main window: main toolbar, tool window bars, the editor island and open tool windows, status
 * line below. How they are arranged depends on the window's shape ([screenLayout],
 * docs/mobile-layout.md).
 */
@Composable
fun ClientScreen(
  state: SessionState,
  session: ClientSession,
  /**
   * Keeps the content clear of the system bars (Android), applied inside the background: the window
   * colour and the project gradient run up behind the status bar from the screen's top, as the
   * gradient runs behind the merged title bar on macOS.
   */
  insets: Modifier = Modifier,
  /** The open tool windows; the caller keeps it to save the layout (`ConnectController`). */
  windows: ToolWindowState = remember { ToolWindowState() },
  /** True when [windows] came from Android's process restore; the saved layout is then not read. */
  windowsRestored: Boolean = false,
  /** Returns once the window has the size the project's tool windows are laid out in. */
  awaitWindowPlace: suspend (projectId: String) -> Unit = {},
) {
  val fonts = LocalClientFonts.current
  var notice by remember { mutableStateOf<String?>(null) }
  LaunchedEffect(notice) {
    if (notice != null) {
      delay(3000)
      notice = null
    }
  }
  // The session's notices, e.g. "Type Hierarchy is not supported in Ideate yet".
  LaunchedEffect(state.notice) { state.notice?.let { notice = it.text } }
  // The window's focus, for the backend's frame, as JetBrains Client sends its frame's. No size:
  // deviation D1 (docs/deviations.md).
  val windowInfo = LocalWindowInfo.current
  LaunchedEffect(windowInfo.isWindowFocused) { session.setFrameFocused(windowInfo.isWindowFocused) }

  // Where the project gradient peaks: the project widget's icon, once laid out (IntelliJ's default
  // before that is 150).
  var gradientCenter by remember { mutableFloatStateOf(Float.NaN) }
  // The main toolbar's bottom edge in the window, px: how far the non-Islands header fill reaches.
  var toolbarBottom by remember { mutableFloatStateOf(0f) }
  // Between the stripes and the status bar, where the balloons are.
  var balloonArea by remember { mutableStateOf(Rect.Zero) }
  val projectColor = state.projectName?.let(::projectGradientColor)
  // The main menu with the selected editor's own Cut, Copy and Paste (EditorView sets it while it
  // shows a main editor); the backend's items stay as they are without one.
  // One per editor window, each with its own scroll places and focus; most below asks the current
  // window's.
  val editorWindows = remember { EditorWindowStates() }
  remember(state.splitters) { editorWindows.settle(state.splitters) }
  val currentEditor = editorWindows.of(state.splitters.currentId)
  val editorOnScreen = currentEditor.shownEditor
  // Worked out where a menu is built, not here: the editor changes its part at each composition,
  // and
  // that would compose the whole screen a second time.
  val backendMenu = state.mainMenu
  val mainMenu = { editorOnScreen.menu?.invoke(backendMenu) ?: backendMenu }
  val mainMenuBar = LocalMainMenuBar.current
  // The three-line button where there is no system menu bar. CLIENT_MAIN_MENU_BUTTON=1 shows it on
  // a Mac too, the only way to see it there.
  val mainMenuButton = mainMenuBar == null || MAIN_MENU_BUTTON_SWITCH
  var mainMenuOpen by remember { mutableStateOf(false) }
  val openMainMenu = { open: Boolean ->
    if (open) session.refreshMainMenu()
    mainMenuOpen = open
  }
  if (mainMenuBar != null) SystemMainMenu(mainMenuBar, mainMenu, session)
  // The tool windows' Activate…ToolWindow keys (Alt+F12 Terminal, ⌘1 Project, …), set below where
  // the windows are laid out.
  val toolWindowKeys = remember { ToolWindowKeys() }
  // Recent Files (⌘E) and the Switcher (⌃Tab).
  val switcher = remember { ScreenSwitcher(session) }
  val quickSwitch = remember {
    QuickSwitchScheme { session.openSettingsWindow(SettingsOpen(SettingsTree.KEYMAP)) }
  }
  val layoutActions = remember { ToolWindowLayoutActions() }
  val selectIn = remember {
    SelectIn(
      { session.state.value },
      { switcher.openWindow(it) },
      session::selectOpenedFile,
      session::selectEditor,
    )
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
        if (actionId == "MainMenuButton.ShowMenu" && mainMenuButton && !IS_MAC) {
          openMainMenu(true)
          return true
        }
        // The terminal splits its own tab with these keys.
        if (session.activeToolWindow != ToolWindow.TERMINAL.id && session.runSplitAction(actionId))
          return true
        return switcher.host.perform(actionId) ||
          quickSwitch.perform(actionId) ||
          layoutActions.perform(actionId) ||
          selectIn.perform(actionId) ||
          session.debugAction(actionId) ||
          toolWindowKeys.activate(actionId) ||
          IdeScale.perform(actionId)
      }

      override fun runOnBackend(actionId: String, answered: (enabled: Boolean) -> Boolean) =
        session.runWindowAction(actionId, answered)
    }
  DisposableEffect(rootKeys) {
    KeymapDispatcher.windowActions = rootKeys
    onDispose { KeymapDispatcher.windowActions = null }
  }
  // An action chosen in the main menu or in Search Everywhere's Actions tab, run once the popup has
  // closed (so Go to File can open it again): Ideate's own handler first, as KeymapDispatcher.run,
  // then the editor's, which has no focus now, else the backend.
  LaunchedEffect(state.chosenAction) {
    val actionId = state.chosenAction ?: return@LaunchedEffect
    session.foundActionTaken()
    switcher.host.noKeys()
    if (session.runSplitAction(actionId)) return@LaunchedEffect
    if (!rootKeys.perform(actionId) && editorOnScreen.perform?.invoke(actionId) != true)
      session.runFoundAction(actionId)
  }
  // Called by both key modifiers below; true when the event completes a keymap double-click
  // gesture and its action ran.
  val onGestureKey =
    onGestureKey@{ event: androidx.compose.ui.input.key.KeyEvent, beforeSoftKeyboard: Boolean ->
      if (state.search != null) return@onGestureKey false
      KeymapDispatcher.runGesture(event, beforeSoftKeyboard, rootKeys)
    }
  val windowKeys =
    WindowKeys(
      // The root sees a key before the focused view: it takes only its own actions here (Go to
      // Class, File, Symbol, the main menu), whichever keys the keymap gives them.
      preview = {
        switcher.host.onRootKey(it) ||
          onGestureKey(it, false) ||
          KeymapDispatcher.performOwn(it, rootKeys)
      },
      unhandled = { KeymapDispatcher.dispatch(it, rootKeys) },
    )
  // "Waiting for second stroke" after the first stroke of a two-stroke shortcut.
  LaunchedEffect(KeymapDispatcher.waitingText) { KeymapDispatcher.waitingText?.let { notice = it } }
  // IdeKeyEventDispatcher's init (lines 160-170): after two seconds a wait still running resets
  // and clears the status text; a new first stroke changes waitingText and restarts this effect.
  LaunchedEffect(KeymapDispatcher.waitingText) {
    val shown = KeymapDispatcher.waitingText ?: return@LaunchedEffect
    delay(2_000)
    if (KeymapDispatcher.expireWait(System.currentTimeMillis()) && notice == shown) notice = null
  }
  // "Reformat Code: no answer from the IDE Backend" after a key given up (deviation D31).
  LaunchedEffect(session) { KeymapDispatcher.backendAnswered() }
  LaunchedEffect(KeymapDispatcher.givenUp) {
    val shown = KeymapDispatcher.givenUp?.text ?: return@LaunchedEffect
    notice = shown
    delay(5_000)
    if (notice == shown) notice = null
  }
  // Search Everywhere's earlier searches, per tab, for as long as this screen lives.
  val searchHistories = remember { mutableMapOf<SearchTab, SearchHistory>() }
  // The root takes the focus when the screen first shows, so ⌘O and double Shift work before
  // anything is clicked: with nothing focused, no key event reaches onPreviewKeyEvent (row 46). A
  // click on the editor or a field moves the focus there; a focusable Box opens no soft keyboard.
  // Again each time nothing has the focus any more: a tool window covers the editor on a phone, or
  // the view that had it is gone (issue 552).
  val rootFocus = remember { FocusRequester() }
  var hasFocus by remember { mutableStateOf(false) }
  LaunchedEffect(hasFocus) { if (!hasFocus) rootFocus.requestFocus() }
  // A view in the screen has the focus, not the root itself: a click gave it to the terminal, a
  // tool window or a field (row 132).
  var focusInScreen by remember { mutableStateOf(false) }
  LaunchedEffect(chosenStripeNames) {
    val chosen = chosenStripeNames ?: return@LaunchedEffect
    // Written once a drag of the bar's edge rests.
    delay(300)
    withContext(Dispatchers.IO) { session.saveStripeNames(chosen) }
  }
  // IntelliJ's "Enable ligatures" of the project's JetBrains folder, read once per project.
  LaunchedEffect(state.projectId) {
    ligatures = withContext(Dispatchers.IO) { session.ligatures() }
    editorFont = withContext(Dispatchers.IO) { session.editorFont() }
    consoleFont = withContext(Dispatchers.IO) { session.consoleFont() }
    lineNumberFontSizeDelta = withContext(Dispatchers.IO) { session.lineNumberFontSizeDelta() }
    uiFontSize = withContext(Dispatchers.IO) { session.uiFontSize() }
    stripeNames = withContext(Dispatchers.IO) { session.stripeNames() }
    caretBlinking = withContext(Dispatchers.IO) { session.caretBlinking() }
    scrollToResults = withContext(Dispatchers.IO) { session.scrollToResults() }
    editorShown = withContext(Dispatchers.IO) { session.editorShown() }
    terminalFont = withContext(Dispatchers.IO) { session.terminalFont() }
    terminalOptions = withContext(Dispatchers.IO) { session.terminalOptions() }
    // Only now, so that a size chosen meanwhile isn't overwritten by the one just read.
    snapshotFlow { chosenEditorFontSize }
      .filterNotNull()
      .collect { chosen ->
        val (editor, console) =
          withContext(Dispatchers.IO) {
            session.saveEditorFontSize(chosen.size)
            session.editorFont() to session.consoleFont()
          }
        // Not over a size chosen meanwhile.
        if (chosen == chosenEditorFontSize && chosen.size == null) editorFont = editor
        consoleFont = console
      }
  }
  // The last press was a finger's; before any press too, so that a phone's keyboard stays closed.
  // Compose's InputMode can't tell: a mouse click counts as Touch there.
  var fingerPress by remember { mutableStateOf(true) }
  val drag = remember { ToolWindowDrag() }
  BoxWithConstraints(
    Modifier.fillMaxSize()
      // On Android, while the editor or the terminal takes text, a key goes to the keyboard app
      // before onPreviewKeyEvent: the keyboard app keeps `4` of a typed `$` (and commits "$") but
      // passes its Shift on, so two `$` looked like a double Shift. This sees every key first.
      .onPreInterceptKeyBeforeSoftKeyboard { event ->
        onGestureKey(event, true)
      }
      .onPreviewKeyEvent { event ->
        if (drag.isActive && event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
          drag.cancel()
          return@onPreviewKeyEvent true
        }
        windowKeys.preview(event)
      }
      // A key no view took, or the root's own when it has the focus: the whole keymap.
      .onKeyEvent { event ->
        windowKeys.unhandled(event) || (isFocusEditorKey(event) && toolWindowKeys.focusEditor())
      }
      // After the key handlers: they see the root's own events only as its parents.
      .onFocusChanged {
        hasFocus = it.hasFocus
        focusInScreen = it.hasFocus && !it.isFocused
      }
      .focusRequester(rootFocus)
      .focusable()
      // Where the pointer is, for a popup the backend places "at the mouse". It reads Compose
      // pointer events: the real mouse or touch screen, and also the agent MCP's injected clicks
      // and moves, so in an agent-driven run "at the mouse" is the agent's last point, on purpose.
      .trackPointer(session::pointerAt)
      .runsMouseShortcuts { rootKeys.takeIf { state.luxDialogs.all { it.popup } } }
      .pointerInput(Unit) {
        awaitPointerEventScope {
          while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press) {
              fingerPress = event.changes.any { it.type == PointerType.Touch }
              LastPress.isFinger = fingerPress
            }
          }
        }
      }
      .background(Islands.windowBackground)
      .drawBehind {
        val center = if (gradientCenter.isNaN()) 150.dp.toPx() else gradientCenter
        if (Islands.isIslands) {
          if (projectColor != null)
            drawProjectGradient(
              Islands.windowBackground,
              projectColor,
              center,
              alpha = if (windowInfo.isWindowFocused) 1f else Islands.inactiveAlpha,
            )
        } else
        // Without Islands the main toolbar is filled with MainToolbar.background (Light's is
        // dark), the project gradient over it, both only as tall as the toolbar.
        clipRect(bottom = toolbarBottom) {
            drawRect(Islands.headerBackground)
            if (projectColor != null)
              drawProjectGradient(Islands.headerBackground, projectColor, center)
          }
      }
      .then(insets),
  ) {
    state.exitQuestion?.let { question -> key(question) { ExitQuestionDialog(question, session) } }
    state.terminateQuestions.firstOrNull()?.let { question ->
      key(question) {
        TerminateProcessDialog(question) { terminate, doNotAsk ->
          session.answerTerminate(question, terminate, doNotAsk)
        }
      }
    }
    state.debug.closing
      ?.let { id -> state.debug.tabs.firstOrNull { it.id == id } }
      ?.let { tab ->
        key(tab.id) {
          TerminateProcessDialog(
            TerminateQuestion(listOf(tab.name), emptyList(), emptyList()),
            onDisconnect = { session.answerDebugClose(tab.id, ProcessClose.DISCONNECT, it) },
          ) { terminate, doNotAsk ->
            session.answerDebugClose(tab.id, ProcessClose.TERMINATE.takeIf { terminate }, doNotAsk)
          }
        }
      }
    if (state.breakpointsDialog.open) BreakpointsDialog(state, session, windowKeys)
    state.projectClosing
      ?.takeIf { it.asks }
      ?.let { closing ->
        key(closing) {
          TerminateProcessDialog(
            TerminateQuestion(listOf(closing.name), emptyList(), emptyList()),
            onDisconnect = { session.answerProjectClose(closing, ProcessClose.DISCONNECT, it) },
          ) { terminate, doNotAsk ->
            session.answerProjectClose(
              closing,
              ProcessClose.TERMINATE.takeIf { terminate },
              doNotAsk,
            )
          }
        }
      }
    state.debug.valueError?.let {
      ErrorDialog(it.message, session::closeDebugValueError, it.title)
    }
    state.cannotFindFile?.let { url ->
      key(url) { CannotFindFileDialog(url, session::closeCannotFindFile) }
    }
    UrlsToOpen(state.urlsToOpen, session::closeUrlQuestion, session::urlNotOpened)
    state.assignShortcut?.let { actionId ->
      key(actionId) {
        AssignShortcut(
          actionId,
          session.actionSearch::placeOf,
          onClose = session::assignShortcutClosed,
        )
      }
    }
    // The Settings window (row 157): the client's own dialog, never the backend's action.
    state.settings?.let { open ->
      key(open) { SettingsWindow(state, session, open, onClose = session::settingsWindowClosed) }
    }
    val layout = screenLayout()
    val screenWidth = maxWidth.value
    // A phone, not a tablet: narrower than Android's tablet line (sw600dp), as in screenLayout.
    val phoneWidth = maxWidth.value < 600f
    var page by remember { mutableStateOf(Page.MIDDLE) }
    // Phone upright: the middle page shows the bottom windows instead of the editor.
    var showBottom by remember { mutableStateOf(false) }
    // Phone sideways: the side whose window shows beside the editor; null: the editor alone.
    var compactPage by remember { mutableStateOf<Side?>(null) }
    // Phone upright on a page whose side has no open window (e.g. LEFT after Project closed):
    // back to the editor. Used after a restore and after a rotation.
    fun leaveEmptyPage() {
      val side =
        when (page) {
          Page.LEFT -> Side.LEFT
          Page.RIGHT -> Side.RIGHT
          Page.MIDDLE -> Side.BOTTOM.takeIf { showBottom }
        }
      if (side != null && windows.openOn(side).isEmpty()) {
        page = Page.MIDDLE
        showBottom = false
      }
    }
    // Window ids, most recently used first, as JetBrains Client's <recentWindows>: ["Structure",
    // "Project"]. COMPACT shows the side's window that comes first here.
    var recent by remember { mutableStateOf(emptyList<String>()) }
    fun touched(window: ToolWindow) {
      if (recent.firstOrNull() != window.id) recent = listOf(window.id) + (recent - window.id)
    }
    val paneDensity = LocalDensity.current
    val savedWeights = rememberPaneWeights(session)
    val panes = remember { PaneSizes(savedWeights) }
    var weights by panes::weights
    // The room of the panes and the editor, a gap larger than painted (ThreePanes); null: not
    // measured yet.
    var paneRoomPx by remember { mutableStateOf<IntSize?>(null) }
    val paneGap = paneGap()
    val paneRoom = paneRoomPx?.let {
      with(paneDensity) { DpSize(it.width.toDp() + paneGap, it.height.toDp() + paneGap) }
    }
    // Not maxWidth: for a moment after a zoom that is still in dp of the density before.
    val windowSize =
      with(paneDensity) { DpSize(constraints.maxWidth.toDp(), constraints.maxHeight.toDp()) }
    panes.follow(paneDensity.density)
    val measurePanes = Modifier.onSizeChanged { paneRoomPx = it }
    // One per tool window, so each keeps its position; the pager asks the ones on screen.
    val windowScrolls = remember { mutableMapOf<ToolWindow, SidewaysScroll>() }
    fun scrollOf(window: ToolWindow) = windowScrolls.getOrPut(window) { SidewaysScroll() }
    // The project's layout as read from JetBrains Client's file: the bars take its places and
    // order.
    var buttonsLayout by remember { mutableStateOf<SavedLayout?>(null) }
    // The window Resize ▸ Maximize Tool Window maximized, with its size before, in dp at 100 %.
    var maximized by remember { mutableStateOf<Pair<String, Float>?>(null) }
    // What Hide All Tool Windows hid, until its key brings it back; one per project.
    var hiddenLayout by remember(state.projectId) { mutableStateOf<HiddenLayout?>(null) }
    // A "W" in the label font: IntelliJ's stretch step (WindowAction.getPreferredDelta), in px.
    val letterW = rememberTextMeasurer().measure("W", LocalClientFonts.current.label()).size
    val buttons =
      remember(state.toolWindows, buttonsLayout) {
        toolWindowButtons(state.toolWindows, buttonsLayout)
      }
    val latestToolWindows = rememberUpdatedState(state.toolWindows)
    // The project whose layout was read from JetBrains Client's workspace file; saving waits for
    // it.
    var layoutRestoredFor by remember { mutableStateOf<String?>(null) }
    // Saved open windows the backend hadn't listed within LAYOUT_WAIT_MS (a plugin removed, Commit
    // in a project without version control, or just a slow backend), by id with the place the file
    // gave them. One that comes later opens then (the late restore below); the ones still missing
    // when the layout is next saved are written closed, so the next open doesn't wait for them.
    var neverListed by remember { mutableStateOf<Map<String, Place>>(emptyMap()) }
    // IntelliJ's "Remember size for each tool window", read with the layout; while on, each
    // window's own width by id, e.g. {"Commit": 0.4, "Project": 0.2}.
    var rememberSizeForEachWindow by remember { mutableStateOf(false) }
    var windowWeights by remember { mutableStateOf<Map<String, Float>>(emptyMap()) }
    val latestButtons = rememberUpdatedState(buttons)
    val latestLayout = rememberUpdatedState(layout)
    /** Opens and closes the windows as [saved] has them, with its places and sizes. */
    fun showWindows(saved: SavedLayout) {
      windowWeights = saved.windowWeights
      buttonsLayout = saved
      // Built here with the layout just read, not the previous composition's buttons, so a moved
      // window opens on its saved side.
      val buttons = toolWindowButtons(latestToolWindows.value, saved)
      weights = saved.toPaneWeights(weights, buttons)
      val known = buttons.byPlace.values.flatten() + buttons.more
      val knownIds = known.map { it.id }.toSet()
      neverListed =
        (saved.visible - knownIds).mapNotNull { id -> saved.places[id]?.let { id to it } }.toMap()
      windows.restore(
        known.filter { it.id in saved.visible }.associate { it.place.name to it.id },
        buttons,
      )
    }
    // A layout of Window | Layouts asked for while the project's own is still on its way, which
    // would replace it. Also before the project is known; a switch to another project drops it.
    var isLayoutWanted by remember { mutableStateOf(false) }
    LaunchedEffect(state.projectId) {
      val projectId = state.projectId ?: return@LaunchedEffect
      if (layoutRestoredFor == projectId) return@LaunchedEffect
      if (layoutRestoredFor != null) isLayoutWanted = false
      awaitWindowPlace(projectId)
      // The previous project's sides and order must not apply to this one while its file is read.
      buttonsLayout = null
      // Nothing saved: the defaults, or the older connection-keyed panes rememberPaneWeights read.
      // ponytail: parsed off the main thread; the tabs' own read still runs on the session's.
      val saved =
        if (windowsRestored) null
        else
          withContext(Dispatchers.IO) { session.savedLayout() }
            ?: ToolWindowDefaultLayoutManager.layoutForNewProject()
      neverListed = emptyMap()
      rememberSizeForEachWindow =
        withContext(Dispatchers.IO) { session.rememberSizeForEachToolWindow() }
      buttonsLayout = saved
      if (saved != null) {
        // The backend's windows (Commit, Problems View) come some time after the client's own: wait
        // for every saved one, at most LAYOUT_WAIT_MS, so none is left closed.
        withTimeoutOrNull(LAYOUT_WAIT_MS) {
          snapshotFlow { toolWindowButtons(latestToolWindows.value, saved) }
            .first { buttons ->
              val ids = (buttons.byPlace.values.flatten() + buttons.more).map { it.id }.toSet()
              ids.isNotEmpty() && ids.containsAll(saved.visible)
            }
        }
        showWindows(saved)
        recent = saved.recent
        val ideate = saved.ideate
        page =
          when (ideate?.portraitPage) {
            Side.LEFT -> Page.LEFT
            Side.RIGHT -> Page.RIGHT
            Side.BOTTOM,
            null -> Page.MIDDLE
          }
        showBottom = ideate?.portraitPage == Side.BOTTOM
        leaveEmptyPage()
        compactPage = ideate?.compactPage
        ideate?.compactWidth?.let { weights = weights.copy(compact = it) }
      }
      panes.changeProject(layoutRestoredFor, projectId)
      layoutRestoredFor = projectId
    }
    // A late restore: a saved open window the backend lists only after LAYOUT_WAIT_MS (a slow
    // backend still indexing) opens at its place when it comes, instead of being written closed.
    LaunchedEffect(buttons) {
      if (neverListed.isEmpty()) return@LaunchedEffect
      val arrived =
        (buttons.byPlace.values.flatten() + buttons.more).filter { it.id in neverListed }
      if (arrived.isEmpty()) return@LaunchedEffect
      for (window in arrived) {
        // Only into an empty place: a window the user opened while waiting stays.
        if (window.place !in windows.open) windows.open(window)
      }
      neverListed = neverListed - arrived.map { it.id }.toSet()
    }
    // "Remember size for each tool window" on: a side takes its new window's own width when the
    // window changes, and a drag is recorded for the window shown (nextSideWeights). Starts from no
    // windows, so the restored ones take their own widths too.
    LaunchedEffect(layoutRestoredFor, rememberSizeForEachWindow) {
      if (!rememberSizeForEachWindow || layoutRestoredFor == null) return@LaunchedEffect
      var previousWindows = emptyMap<Side, List<String>>()
      var previousWeights = weights
      snapshotFlow { sideWindows(windows) to weights }
        .collect { (currentWindows, currentWeights) ->
          val (nextWeights, nextWindowWeights) =
            nextSideWeights(
              previousWindows,
              currentWindows,
              previousWeights,
              currentWeights,
              windowWeights,
            )
          windowWeights = nextWindowWeights
          previousWindows = currentWindows
          previousWeights = nextWeights
          if (nextWeights != currentWeights) weights = nextWeights
        }
    }
    // Every layout writes the open windows (`visible`), each split's `sideWeight` and
    // <recentWindows>. WIDE also writes the widths (`unified_weights`, each window's `weight`), so
    // a phone's sizes never reach JetBrains Client; PORTRAIT and COMPACT write instead Ideate's own
    // component, e.g. <portrait page="left"/> <compact width="0.42" page="bottom"/>. Runs only once
    // this project's layout was restored: after a project switch, nothing of the old project's
    // screen is saved into the new project's file while the restore waits.
    LaunchedEffect(layoutRestoredFor, state.projectId, layout) {
      if (layoutRestoredFor == null || layoutRestoredFor != state.projectId) return@LaunchedEffect
      // The buttons are read when saving, not when this started: a window the backend lists later
      // and that was opened and closed again must be written closed.
      snapshotFlow {
          listOf(
            windows.saved(),
            weights,
            latestButtons.value,
            buttonsLayout?.grouped,
            buttonsLayout?.orders,
            buttonsLayout?.moreSide,
            recent,
            page,
            showBottom,
            compactPage,
          )
        }
        .drop(1)
        .debounce(PaneWeights.SAVE_DELAY_MS)
        .collect {
          val wide =
            savedLayout(
              windows,
              weights,
              latestButtons.value,
              neverListed,
              if (rememberSizeForEachWindow) windowWeights else emptyMap(),
              buttonsLayout?.hiddenButtons.orEmpty(),
              buttonsLayout?.grouped.orEmpty(),
              buttonsLayout?.orders.orEmpty(),
              buttonsLayout?.moreSide,
            )
          val saved =
            if (layout == ScreenLayout.WIDE) wide.copy(recent = recent)
            else {
              val portraitPage =
                when {
                  page == Page.LEFT -> Side.LEFT
                  page == Page.RIGHT -> Side.RIGHT
                  showBottom -> Side.BOTTOM
                  else -> null
                }
              wide.copy(
                unifiedWeights = emptyMap(),
                windowWeights = emptyMap(),
                recent = recent,
                ideate = IdeateLayout(portraitPage, weights.compact, compactPage),
              )
            }
          withContext(Dispatchers.IO) { session.saveLayout(saved) }
        }
    }
    // After a rotation: the open windows stay; a phone held upright on a page with nothing open
    // goes
    // to the editor.
    LaunchedEffect(layout) {
      if (layout != ScreenLayout.PORTRAIT) return@LaunchedEffect
      leaveEmptyPage()
    }
    // Phone upright: the middle page shows the bottom windows instead of the editor when asked to
    // and any is open.
    val bottomShown =
      layout == ScreenLayout.PORTRAIT && showBottom && windows.openOn(Side.BOTTOM).isNotEmpty()
    // Phone sideways: the one window beside the editor.
    val compactWindow =
      if (layout == ScreenLayout.COMPACT) windows.compactWindow(compactPage, recent) else null
    val openPanes =
      when (layout) {
        ScreenLayout.WIDE ->
          Side.entries.filter { windows.openOn(it).isNotEmpty() }.map { it.pane }.toSet()
        ScreenLayout.COMPACT -> setOfNotNull(Pane.COMPACT.takeIf { compactWindow != null })
        ScreenLayout.PORTRAIT -> emptySet()
      }
    val shownPanes = panes.shown(openPanes, windowSize, paneRoom)
    LaunchedEffect(shownPanes, windowSize, layoutRestoredFor, state.projectId) {
      if (layoutRestoredFor != null && layoutRestoredFor == state.projectId)
        panes.saveShown(shownPanes, windowSize)
    }
    // ToolWindowPane.setComponent: another window on a side sets the side's size from the saved
    // share again. The phone layouts have no sides, so there the sizes wait for the wide one.
    LaunchedEffect(layoutRestoredFor, state.projectId) {
      if (layoutRestoredFor == null || layoutRestoredFor != state.projectId) return@LaunchedEffect
      var before = sideWindows(windows)
      snapshotFlow { sideWindows(windows) }
        .collect { now ->
          for (side in Side.entries) {
            if (now[side] != before[side] && latestLayout.value == ScreenLayout.WIDE)
              panes.forget(side.pane)
          }
          before = now
        }
    }
    val editorCovered = layout == ScreenLayout.PORTRAIT && (page != Page.MIDDLE || bottomShown)
    // A tool window covering the editor takes the keyboard away with it.
    val focusManager = LocalFocusManager.current
    LaunchedEffect(editorCovered) { if (editorCovered) focusManager.clearFocus() }

    // Phone upright, back to the editor: from a side page or the bottom windows, which stay open.
    fun backToEditor() {
      if (page != Page.MIDDLE) page = Page.MIDDLE else showBottom = false
    }
    LocalBackHandler.current(editorCovered) { backToEditor() }

    // The window the focus is in, IntelliJ's activeToolWindowId; null: the editor or nothing.
    var activeWindow by remember { mutableStateOf<String?>(null) }
    SideEffect { session.activeToolWindow = activeWindow }
    // Asked for after the window closes; the editor composed anew without the bottom area would
    // drop a focus given before that.
    var editorFocusRequests by remember { mutableStateOf(0) }
    // The window with the place it has now. Compose keeps a click handler made with an older copy,
    // as two copies of a window are equal, so an action must not trust its [window]'s place.
    fun current(window: ToolWindow): ToolWindow =
      windows.open.values.firstOrNull { it == window }
        ?: latestButtons.value.run { byPlace.values.flatten() + more }.firstOrNull { it == window }
        ?: window

    // Closes [window]; on a phone upright the last one of a side page takes you back to the middle.
    // The window that had the focus gives it to the editor, as ToolWindowManagerImpl.hideToolWindow
    // does (moveFocusAfter → activateEditorComponent).
    fun closeWindow(window: ToolWindow) {
      val side = current(window).place.side
      if (activeWindow == window.id) editorFocusRequests++
      windows.close(window)
      if (
        layout == ScreenLayout.PORTRAIT &&
          side.page() != Page.MIDDLE &&
          windows.openOn(side).isEmpty()
      )
        page = Page.MIDDLE
    }

    // The windows on screen, whose buttons are highlighted.
    val shown =
      when (layout) {
        ScreenLayout.COMPACT -> setOfNotNull(compactWindow)
        ScreenLayout.PORTRAIT ->
          windows.open.values
            .filter {
              it.place.side.page() == page && (it.place.side != Side.BOTTOM || bottomShown)
            }
            .toSet()
        ScreenLayout.WIDE -> windows.open.values.toSet()
      }

    // Every way of showing, opening or closing a window goes through here: its button, the ⋯
    // popup, its header's hide button and the backend's show request (barAction).
    // Move To: the window's button and the window go to [place]; open, it stays open there (in
    // place of a window open at that place, as IntelliJ shows one window per place). Saved as the
    // window's anchor and side_tool, as JetBrains Client's setSideToolAndAnchor stores it.
    // A drop also shows a closed window ([show], AbstractDroppableStripe.finishDrop).
    fun moveWindow(
      window: ToolWindow,
      place: Place,
      before: ToolWindow? = null,
      show: Boolean = false,
    ) {
      val wasOpen = show || windows.isOpen(window)
      windows.close(window)
      buttonsLayout = buttonsLayout.moved(latestButtons.value, window, place, before)
      if (wasOpen) windows.open(ToolWindow(window.id, window.title, window.icon, place))
    }

    SideEffect {
      drag.buttons = buttons
      drag.open = windows.open.toMap()
      drag.onDrop = { window, drop ->
        moveWindow(window, drop.place, drop.before, show = true)
        touched(window)
      }
      drag.onMoreDrop = { side -> buttonsLayout = buttonsLayout.withMoreOn(side) }
      if (layout != ScreenLayout.WIDE) drag.panes = null
      drag.width = screenWidth
    }

    // Every shown window keeps its bar button from then on, however it was opened (⋯, a key, the
    // backend's show request): ToolWindowManagerImpl.showToolWindowImpl sets isShowStripeButton.
    LaunchedEffect(Unit) {
      snapshotFlow { windows.open.values.toList() }
        .collect { open ->
          buttonsLayout = open.fold(buttonsLayout) { saved, it -> saved.shown(it) }
        }
    }

    // ToolWindowPane.stretch: from the size on screen, as far as the editor and the other side
    // allow. Upright a phone shows one window at a time, so there is nothing to resize.
    fun resize(window: ToolWindow, size: (shown: Float) -> Float) {
      val side = current(window).place.side
      val pane = if (layout == ScreenLayout.COMPACT) Pane.COMPACT else side.pane
      val shown = shownPanes[pane] ?: return
      val room = paneRoom ?: return
      val other =
        when (pane) {
          Pane.LEFT -> Pane.RIGHT
          Pane.RIGHT -> Pane.LEFT
          Pane.BOTTOM,
          Pane.COMPACT -> null
        }
      panes.resize(
        pane,
        allowedPaneSize(
          size(shown),
          other?.takeIf { it in openPanes }?.let { panes.wanted(it, windowSize) } ?: 0f,
          (if (pane == Pane.BOTTOM) room.height else room.width).value,
        ),
      )
    }

    // Resize ▸ Stretch: by five widths (or heights) of a "W" label, as ResizeToolWindowAction
    // stretches by WindowAction.getPreferredDelta() × ide.windowSystem.hScrollChars (5).
    fun stretch(window: ToolWindow, grow: Boolean) {
      val letter = if (current(window).place.side == Side.BOTTOM) letterW.height else letterW.width
      val step = with(paneDensity) { (5 * letter).toDp() }.value
      maximized = null
      resize(window) { if (grow) it + step else it - step }
    }

    // Resize ▸ Maximize Tool Window: as ToolWindowPane.setMaximized, the side as large as the
    // editor's least size allows; the second time its size before.
    fun toggleMaximized(window: ToolWindow) {
      val before = maximized?.takeIf { it.first == window.id }?.second?.div(IdeScale.factor)
      maximized = null
      resize(window) { shown ->
        if (before == null) maximized = window.id to shown * IdeScale.factor
        before ?: Float.MAX_VALUE
      }
    }

    fun removeFromSidebar(window: ToolWindow) {
      closeWindow(window)
      buttonsLayout = buttonsLayout.removedFromSidebar(window)
    }

    SideEffect {
      drag.menuEntries = { window ->
        if (window == null) moreButtonMenu(buttons.moreSide, drag.onMoreDrop)
        else
          buttonMenu(
            window.place,
            onHide = { removeFromSidebar(window) },
            onMove = { place -> moveWindow(window, place) },
            showNames =
              if (layout == ScreenLayout.PORTRAIT) null
              else showNamesItem(stripeNames, ::changeStripeNames),
          )
      }
      drag.barMenuEntries = { listOf(showNamesItem(stripeNames, ::changeStripeNames)) }
    }

    // The bar keeps the barClick it got when it last composed, so the windows on screen are read
    // through a state: a plain [shown] there was the one from before the tap that opened a window,
    // and the next tap on its button showed it instead of closing it (issue 447).
    val shownNow by rememberUpdatedState(shown)

    fun barClick(clicked: ToolWindow) {
      val window = current(clicked)
      val action = barAction(windows.isOpen(window), window in shownNow)
      if (action == BarAction.CLOSE) return closeWindow(window)
      if (action == BarAction.OPEN) windows.open(window)
      touched(window)
      when (layout) {
        ScreenLayout.PORTRAIT -> {
          page = window.place.side.page()
          if (window.place.side == Side.BOTTOM) showBottom = true
        }
        ScreenLayout.COMPACT -> compactPage = window.place.side
        ScreenLayout.WIDE -> Unit
      }
    }

    // Told to the backend as JetBrains Client does (toolWindowModel.active): the window's id and,
    // for Project, its view's name; the other windows' tab names are not sent (null, as the trace's
    // Commit line).
    val activeContentName =
      if (activeWindow == ToolWindow.PROJECT.id) state.projectViews.current?.name ?: "Project"
      else null
    LaunchedEffect(activeWindow, activeContentName) {
      session.setActiveToolWindow(activeWindow, activeContentName)
    }
    // Each window on screen's focus, by id; a window that comes on screen takes it once composed.
    val windowFocus = remember { mutableStateMapOf<String, FocusRequester>() }
    val windowFields = remember { WindowFields() }
    var focusRequest by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(focusRequest) {
      val id = focusRequest ?: return@LaunchedEffect
      // A window that just opened is composed only when the panes are laid out, after this started,
      // and Git's content, which the backend paints, comes later still.
      withTimeoutOrNull(FOCUS_WAIT_MS) {
        while (windowFocus[id]?.requestFocus() != true) withFrameNanos {}
      }
      windowFields.focusNext()
      focusRequest = null
    }
    val editorFocus = currentEditor.focus
    var editorHadFocusLast by remember { mutableStateOf(false) }
    LaunchedEffect(editorFocusRequests) {
      if (editorFocusRequests == 0) return@LaunchedEffect
      editorHadFocusLast = true
      // The root keeps the keys working where the editor is off screen (phone upright).
      if (!editorFocus.requestFocus()) rootFocus.requestFocus()
    }
    // Ideate's own actions for Search Everywhere's Actions tab, the windows' Activate…ToolWindow
    // and Go to File and the like: in JetBrains Client they are frontend actions, which the backend
    // never registers.
    val allButtons = buttons.byPlace.values.flatten() + buttons.more
    val layoutClientActions = LayoutsMenu.clientActions()
    LaunchedEffect(allButtons, state.onlyWelcomeProject, layoutClientActions) {
      session.actionSearch.clientActionsShown(
        allButtons.map {
          ClientAction(activateToolWindowActionId(it.id), it.title, it.icon)
        } +
          NAVIGATION_CLIENT_ACTIONS +
          layoutClientActions +
          FRONTEND_ONLY_CLIENT_ACTIONS.filterNot {
            state.onlyWelcomeProject && it.actionId == ClientSession.CLOSE_PROJECT
          },
      )
    }
    // HideAllToolWindowsAction: hides every open window; with none on screen, the ones it hid last
    // open again (`layoutToRestoreLater`, places and sizes too).
    // shortcut: kept while the project is on screen; IntelliJ also writes it to the workspace file.
    fun hideOrRestoreAll(): Boolean {
      if (shown.isEmpty()) {
        val hidden = hiddenLayout ?: return false
        hiddenLayout = null
        buttonsLayout = hidden.buttonsLayout
        weights = hidden.weights
        windows.open.clear()
        hidden.open.filter { it in buttons.all }.forEach(windows::open)
        return true
      }
      hiddenLayout = HiddenLayout(windows.open.values.toList(), buttonsLayout, weights)
      windows.open.values.toList().forEach(::closeWindow)
      editorFocusRequests++
      return true
    }
    // Window | Layouts (ToolWindowManagerImpl.setLayout). On a phone the page in front stays, as
    // long as something is open on it.
    fun showActiveLayout() {
      val hadFocus = activeWindow
      hiddenLayout = null
      maximized = null
      showWindows(ToolWindowDefaultLayoutManager.layoutFor(buttons.all, buttonsLayout))
      leaveEmptyPage()
      if (hadFocus != null && windows.open.values.none { it.id == hadFocus }) editorFocusRequests++
    }
    val isLayoutRestored = layoutRestoredFor != null && layoutRestoredFor == state.projectId
    layoutActions.show = { if (isLayoutRestored) showActiveLayout() else isLayoutWanted = true }
    LaunchedEffect(isLayoutRestored, isLayoutWanted) {
      if (!isLayoutRestored || !isLayoutWanted) return@LaunchedEffect
      isLayoutWanted = false
      showActiveLayout()
    }
    layoutActions.current = {
      if (!isLayoutRestored) null
      else {
        val saved = buttonsLayout
        val onScreen =
          savedLayout(
            windows,
            weights,
            buttons,
            windowWeights = if (rememberSizeForEachWindow) windowWeights else emptyMap(),
            // A window under ⋯ has no button of its own.
            hiddenButtons = saved?.hiddenButtons.orEmpty() + buttons.more.map { it.id },
            grouped = saved?.grouped.orEmpty(),
            // `order` counts along the whole side, both halves.
            orders =
              buttons.byPlace.entries
                .sortedBy { it.key }
                .groupBy({ it.key.side }) { it.value }
                .values
                .flatMap { it.flatten().withIndex() }
                .associate { (order, window) -> window.id to order },
          )
        // Those the backend doesn't have now stay as they were.
        onScreen.copy(
          places = saved?.places.orEmpty() + neverListed + onScreen.places,
          visible = onScreen.visible + neverListed.keys,
          orders = saved?.orders.orEmpty() + onScreen.orders,
        )
      }
    }
    // The keys of IntelliJ's Window | Active Tool Window, each as its action class. False: disabled
    // now, so the key goes on to the focused view.
    fun runToolWindowAction(action: ToolWindowAction): Boolean {
      val active = buttons.all.firstOrNull { it.id == activeWindow }
      // `lastActiveToolWindowId`: the first of the used windows that is available.
      val lastActive =
        active ?: recent.firstNotNullOfOrNull { id -> buttons.all.firstOrNull { it.id == id } }
      when (action) {
        ToolWindowAction.HIDE_ACTIVE ->
          closeWindow(lastActive?.takeIf { it in shown } ?: return false)
        ToolWindowAction.HIDE_ALL -> return hideOrRestoreAll()
        ToolWindowAction.JUMP_TO_LAST -> {
          // Not one of the actions the terminal leaves to the window: F12 is the shell's.
          if (lastActive == null || activeWindow == ToolWindow.TERMINAL.id) return false
          if (lastActive in shown) touched(lastActive) else barClick(lastActive)
          focusRequest = lastActive.id
        }
        ToolWindowAction.MAXIMIZE -> toggleMaximized(active ?: return false)
        else -> {
          val window = active ?: return false
          stretch(window, action.grows(current(window).place.side) ?: return false)
        }
      }
      return true
    }
    // `CloseAction` with the `CloseTarget` of what has the focus: the selected tab of the editor
    // window (`EditorTabbedContainer`) or of the tool window, which hides when that tab can't be
    // closed (`ToolWindowContentUi.computeCloseTarget`). The terminal closes its own tab.
    val focusScope = rememberCoroutineScope()
    fun closeContent(): Boolean {
      val window = buttons.all.firstOrNull { it.id == activeWindow }
      if (window == null) {
        val current = state.splitters.currentWindow
        session.closeEditor(current.selected ?: return false, current.id)
        editorFocusRequests++
        return true
      }
      if (window == ToolWindow.TERMINAL) return false
      val debugTab = state.debug.selected.takeIf { window.id == DEBUG_WINDOW }
      val view = state.backendViews[window.id]
      fun tabCount(now: SessionState) =
        if (debugTab != null) now.debug.tabs.size
        else now.backendViews[window.id]?.closeable.orEmpty().size
      when {
        debugTab != null -> session.closeDebugTab(debugTab)
        view?.closeable?.getOrNull(view.selectedTab) == true ->
          session.closeBackendTab(window.id, view.selectedTab)
        else -> {
          closeWindow(window)
          return true
        }
      }
      // The focus goes away with the tab: to the next one, or to the editor after the last.
      val before = tabCount(state)
      focusScope.launch {
        val left =
          withTimeoutOrNull(FOCUS_WAIT_MS) {
            session.state.map(::tabCount).first { it < before }
          }
        if (left == 0) editorFocusRequests++ else if (left != null) focusRequest = window.id
      }
      return true
    }
    // EditorsSplitters' ACTIVATE_EDITOR_ON_ESCAPE_HANDLER: Escape no view took.
    toolWindowKeys.focusEditor = {
      val takesFocus = activeWindow != null || session.state.value.crumbBar != null
      if (takesFocus) editorFocusRequests++
      takesFocus
    }
    // JetBrains Client's ActivateToolWindowAction, which runs on the frontend: the window that has
    // the focus hides and the focus goes back to the editor (hideToolWindow, moveFocus = true); any
    // other window opens, shows and takes the focus (activateToolWindow, autoFocusContents).
    toolWindowKeys.activate = activate@{ actionId ->
      if (actionId == "CloseContent") return@activate closeContent()
      val toolWindowAction = ToolWindowAction.of(actionId)
      if (toolWindowAction != null) return@activate runToolWindowAction(toolWindowAction)
      val window =
        buttons.all.firstOrNull { activateToolWindowActionId(it.id) == actionId }
          ?: return@activate false
      if (activeWindow == window.id) {
        closeWindow(window)
        activeWindow = null
        editorFocusRequests++
      } else {
        if (window in shown) touched(window) else barClick(window)
        focusRequest = window.id
      }
      true
    }

    switcher.stripeWindows = { buttons.byPlace.values.flatten() }
    switcher.openWindow = { window ->
      if (window in shown) touched(window) else barClick(window)
      focusRequest = window.id
    }
    switcher.hideWindow = { window -> if (window in shown) closeWindow(window) }

    // The backend builds the Structure tree only while the tool window shows. It hears of a hide
    // 30 s late: on a phone held upright a swipe to the editor and back would otherwise make the
    // phone's backend build the whole tree again.
    // When the backend serves Structure as Lux (structureIsLux) it builds that window instead, and
    // the native tree is not asked for.
    val structureLux = structureIsLux(state.toolWindows)
    StructureVisibility(
      ToolWindow.STRUCTURE in shown && !structureLux,
      session::setStructureVisible,
    )
    // And builds a backend tool window's content (Gradle's tree and toolbar) only while it shows.
    val backendShown =
      shown
        .map { it.id }
        .filter {
          it != ToolWindow.PROJECT.id &&
            (it != ToolWindow.STRUCTURE.id || structureLux) &&
            it != ToolWindow.TERMINAL.id &&
            it != ToolWindow.NOTIFICATIONS.id &&
            it != ToolWindow.PROBLEMS.id
        }
        .toSet()
    LaunchedEffect(backendShown) { session.setBackendToolWindowsShown(backendShown) }
    val badges = toolWindowBadges(session, state.debug.running)
    // The backend asks for a window to show, e.g. Run when a run starts (IntelliJ's "Activate tool
    // window"), or to hide, e.g. Build when its last tab closed. The window's own button does the
    // opening.
    // The request can come before the window has its button, so it waits for the button.
    var handledRequest by remember { mutableStateOf(0) }
    LaunchedEffect(state.showRequest, buttons) {
      val request = state.showRequest ?: return@LaunchedEffect
      if (request.serial == handledRequest) return@LaunchedEffect
      val window = buttons.all.firstOrNull { it.id == request.windowId } ?: return@LaunchedEffect
      handledRequest = request.serial
      if (request.show && window !in shown) barClick(window)
      if (request.focus) focusRequest = window.id
      if (!request.show && windows.isOpen(window)) closeWindow(window)
    }

    // RunContentManagerImpl: the Debug window goes away with its last tab; Documentation too.
    val withoutTabs =
      listOfNotNull(
        DEBUG_WINDOW.takeIf { state.debug.tabs.isEmpty() },
        DOCUMENTATION_WINDOW.takeIf { state.documentationWindow == null },
      )
    LaunchedEffect(withoutTabs) {
      for (id in withoutTabs) {
        windows.open.values.firstOrNull { it.id == id }?.let(::closeWindow)
        windows.forget(id)
      }
    }

    // Opening a file from a tool window shows the editor on a phone held upright.
    fun onNavigated() {
      if (layout != ScreenLayout.PORTRAIT) return
      page = Page.MIDDLE
      showBottom = false
    }

    // A double click in a tool window also gives the editor the focus:
    // EditSourceOnDoubleClickHandler
    // → OpenSourceUtil.navigate(requestFocus = true). In a window the backend paints (Structure) it
    // asks for the focus itself. Not a finger's double tap: the focus would open the soft keyboard.
    // A diff's sides open none, and F7 works only with the focus in one.
    LaunchedEffect(state.editorFocusRequests) {
      if (state.editorFocusRequests == 0) return@LaunchedEffect
      onNavigated()
      if (!fingerPress || state.selectedEditor in state.diffs) editorFocusRequests++
    }
    fun onOpenedFromWindow() {
      onNavigated()
      if (!fingerPress) editorFocusRequests++
    }

    // Which terminal has the keyboard, for the keyboard bar under the tool window bar.
    val terminalFocus = remember { TerminalFocus() }
    // Whether the editor island has the keyboard, for the keyboard bar's Undo and Redo.
    var editorFocused by remember { mutableStateOf(false) }
    SideEffect { if (focusInScreen) editorHadFocusLast = editorFocused }
    // A file opened anew has no editor for a moment, and the focus goes with the old one's: the new
    // editor takes it, unless another view has it by then. The same for a diff's sides.
    val shownEditor = state.editors.firstOrNull { it.path == state.selectedEditor }?.path
    val softKeyboard = rememberSoftKeyboard()
    val shownSides = state.diffs[shownEditor]?.let { shownSides(it, state) }
    // And when another editor window becomes the current one, e.g. after a split, or the current
    // one's view moves to another place in the tree, which takes the focus from it.
    LaunchedEffect(shownEditor, shownSides, state.splitters.currentId, state.splitters.root) {
      if (shownEditor == null || !editorHadFocusLast) return@LaunchedEffect
      val keyboardWasOpen = softKeyboard.isOpen
      // Until the old editor's loss of the focus is known.
      withFrameNanos {}
      val isInOtherWindow = editorFocused && !currentEditor.hasFocus
      if (!focusInScreen || isInOtherWindow)
        softKeyboard.giveFocus(keyboardWasOpen, { focusInScreen }) { editorFocusRequests++ }
    }
    KeepFocusInNewLayout(
      softKeyboard,
      focusedView = {
        val find = state.selectedEditor?.let { currentEditor.places.of(it).find }
        activeWindow?.let { FocusedWindow(it, windowFields.focused) }
          ?: find?.focusedField
          ?: state.selectedEditor.takeIf { editorFocused }
      },
      hasFocus = { focusInScreen && windowFields.next == null },
    ) { view ->
      if (view is FocusedWindow) {
        val window = windows.open.values.firstOrNull { it.id == view.id }
        if (window != null) {
          windowFields.next = view.field
          // Where one view shows at a time, it is the one that had the focus.
          return@KeepFocusInNewLayout switcher.openWindow(window)
        }
      }
      onNavigated()
      if (view is FindField)
        state.selectedEditor?.let { currentEditor.places.of(it).find.focusAgain(view) }
      else editorFocusRequests++
    }
    val terminalSplits = remember { TerminalSplits() }

    // Structure's folded rows, kept while the window hides and shows.
    var structureCollapsed by remember { mutableStateOf(emptySet<String>()) }
    // The Problems window's selected tab, here for its header.
    var problemsTab by remember { mutableStateOf(ProblemsTab.FILE) }

    // ToggleContentUiTypeAction.hadSeveralContents: a window that ever had two tabs keeps the item.
    val hadSeveralTabs = remember { mutableSetOf<String>() }

    @Composable
    fun Window(window: ToolWindow, modifier: Modifier) {
      // Project's header picks the view: Project, Packages, Project Files, ….
      val views = state.projectViews.takeIf { window == ToolWindow.PROJECT && it.options.size > 1 }
      val ownFocus = remember(window.id) { FocusRequester() }
      val focus = if (window == ToolWindow.TERMINAL) terminalSplits.active.focus else ownFocus
      DisposableEffect(window.id, focus) {
        windowFocus[window.id] = focus
        onDispose { if (windowFocus[window.id] === focus) windowFocus.remove(window.id) }
      }
      DisposableEffect(window.id) {
        onDispose { if (activeWindow == window.id) activeWindow = null }
      }
      val tabs: HeaderTabList? =
        when {
          window == ToolWindow.TERMINAL ->
            HeaderTabList(state.terminalWindowTabs.map { it.title }, selected = 0) {}
          views != null ->
            HeaderTabList(views.options.map { it.name }, views.options.indexOf(views.current)) {
              session.chooseProjectView(views.options[it])
            }
          window == ToolWindow.STRUCTURE &&
            !structureIsLux(state.toolWindows) &&
            state.structurePhysical != null ->
            listOf(StructureViews.LOGICAL, StructureViews.PHYSICAL).let { names ->
              HeaderTabList(names, names.indexOf(state.structureTab)) {
                session.setStructureTab(names[it])
              }
            }
          window.id == DEBUG_WINDOW ->
            state.debug.tabs.let { sessions ->
              HeaderTabList(
                sessions.map { it.name },
                sessions.indexOfFirst { it.id == state.debug.selected },
                sessions.map { true },
                icons = sessions.map { HeaderTabIcon(it.iconPath, live = !it.stopped) },
                onClose = { session.closeDebugTab(sessions[it].id) },
              ) {
                session.selectDebugTab(sessions[it].id)
              }
            }
          window == ToolWindow.DOCUMENTATION -> documentationTab(session::closeDocumentationWindow)
          window == ToolWindow.PROBLEMS ->
            HeaderTabList(ProblemsTab.entries.map { it.title }, problemsTab.ordinal) {
              problemsTab = ProblemsTab.entries[it]
            }
          else ->
            state.backendViews[window.id]
              ?.takeIf { it.panel != null && it.hasTabLabels() }
              ?.let { view ->
                HeaderTabList(
                  view.tabs,
                  view.selectedTab,
                  view.closeable,
                  onClose = { session.closeBackendTab(window.id, it) },
                ) {
                  session.selectBackendTab(window.id, it)
                }
              }
        }
      val tabCount = tabs?.names?.size ?: 0
      if (tabCount > 1) hadSeveralTabs += window.id
      val grouped = buttonsLayout.groupsTabs(window.id)
      // IntelliJ's group for every window (`createPopupGroup`): ends the gear menu and a tab's
      // menu.
      val windowGroup =
        windowMenu(
          window.place,
          maximized?.first == window.id,
          onMove = { place -> moveWindow(window, place) },
          onStretch = { grow -> stretch(window, grow) },
          onMaximize = { toggleMaximized(window) },
          onRemove = { removeFromSidebar(window) },
          grouped = grouped.takeIf { window.id in hadSeveralTabs },
          onGroup = { buttonsLayout = buttonsLayout.groupingTabs(window, it) },
        )
      // The window, or one [cell] of a split Terminal window.
      @Composable
      fun Panel(cell: TerminalCell?, panelModifier: Modifier) {
        // `HIDE_COMMON_TOOLWINDOW_BUTTONS`: only in the cell at the window's right end.
        val hasButtons = cell == null || terminalSplits.isTopRight(cell)
        ToolWindowPanel(
          window,
          headerLine =
            headerLineShown(
              bottom = window.place.side == Side.BOTTOM,
              tabCount = if (grouped) 0 else cell?.ids?.size ?: tabCount,
              toolbar =
                state.backendViews[window.id]?.let {
                  it.panel == null && it.toolbar.isNotEmpty()
                } == true,
              portrait = layout == ScreenLayout.PORTRAIT,
            ),
          panelModifier.island(LocalIslandRadius.current).onFocusChanged {
            if (it.hasFocus && cell != null) terminalSplits.focused(cell)
          },
          headerModifier = Modifier.dragsWindow(drag, window),
          title =
            if (cell != null) window.title.takeIf { terminalSplits.isTopLeft(cell) }
            else if (views == null) window.title
            // Project's title is its drop-down; as tabs they have none.
            else if (grouped) views.current?.name ?: window.title else null,
          views =
            views
              ?.options
              ?.takeIf { grouped }
              ?.map { option ->
                MenuItem(
                  option.name,
                  iconPath = option.iconPath,
                  onClick = { session.chooseProjectView(option) },
                )
              },
          headerContent =
            if (cell != null) {
              { isActive, buttonsAlpha ->
                TerminalHeaderTabs(
                  state,
                  session,
                  terminalSplits,
                  cell,
                  isActive,
                  buttonsAlpha,
                  windowGroup,
                  grouped,
                )
              }
            } else
            // Project's drop-down is its title.
            tabs
                ?.takeIf { window != ToolWindow.PROJECT || !grouped }
                ?.let { { isActive, _ -> HeaderTabs(it, isActive, grouped) } },
          actions = headerActions(window, state, session),
          onHeaderPress = {
            if (cell == null) focusRequest = window.id else terminalSplits.activate(cell)
          },
          windowActive = cell != null && activeWindow == window.id,
          // ToolWindowImpl's gear group: the window's own actions, then IntelliJ's for every
          // window.
          options =
            if (!hasButtons) emptyList()
            else
              when (window) {
                ToolWindow.DOCUMENTATION ->
                  documentationGearMenu(
                    state.documentationOptions,
                    session::setDocumentationOptions,
                    adjustFontSize = { at ->
                      session.changeDocumentationWindow { it.withSlider(at) }
                    },
                    session::closeDocumentationWindow,
                  )
                ToolWindow.TERMINAL ->
                  terminalGearMenu {
                    // TerminalUtil.TERMINAL_CONFIGURABLE_ID
                    session.openSettingsWindow(SettingsOpen("terminal"))
                  }
                ToolWindow.NOTIFICATIONS -> notificationsGearMenu(session.notifications)
                else -> emptyList()
              } +
                state.backendViews[window.id]
                  ?.header
                  ?.get(HeaderActions.GEAR)
                  ?.takeIf { it.isNotEmpty() }
                  ?.plus(MenuSeparator)
                  .orEmpty() +
                windowGroup,
          titleButtons =
            if (window == ToolWindow.DOCUMENTATION)
              historyItems(state.documentationWindow, session::changeDocumentationWindow)
            else state.backendViews[window.id]?.header?.get(HeaderActions.TITLE).orEmpty(),
          toolbarButtons =
            state.backendViews[window.id]?.header?.get(HeaderActions.TOOLBAR).orEmpty(),
          // The window is on screen, so its stripe button's tap hides it (and on a phone held
          // upright, the last one of a side page goes back to the editor).
          onHide = { barClick(window) }.takeIf { hasButtons },
        ) {
          val scroll = scrollOf(window)
          // The focus goes to the content, the tree or the shell, not to the header's buttons.
          Box(
            Modifier.fillMaxSize().focusRequester(cell?.focus ?: focus).onGloballyPositioned {
              scroll.bounds = it.boundsInRoot()
            },
          ) {
            if (cell != null)
              TerminalToolWindow(state, session, terminalFocus, terminalSplits, cell)
            else
              CompositionLocalProvider(LocalWindowFields provides windowFields) {
                ToolWindowContent(
                  window,
                  state,
                  session,
                  scroll,
                  onNavigated = ::onOpenedFromWindow,
                  structureCollapsed = structureCollapsed,
                  onStructureCollapsedChange = { structureCollapsed = it },
                  problemsTab = problemsTab,
                  structureTab = state.structureTab,
                  portrait = layout == ScreenLayout.PORTRAIT && phoneWidth,
                  // A phone held sideways shows every window at the side.
                  docked = window.place.side != Side.BOTTOM || layout == ScreenLayout.COMPACT,
                )
              }
          }
        }
      }
      val screenDensity = LocalDensity.current
      val windowModifier =
        modifier
          .onGloballyPositioned {
            drag.windowBounds[window.id] = it.boundsInRoot().toDp(screenDensity)
          }
          .onFocusChanged {
            if (it.hasFocus) activeWindow = window.id
            else if (activeWindow == window.id) activeWindow = null
          }
          .pointerInput(window.id) {
            // A touch anywhere in the pane makes it the most recently used; never consumed.
            awaitEachGesture {
              awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
              touched(window)
            }
          }
      if (window == ToolWindow.TERMINAL) {
        SplitTreeView(
          terminalSplits.root,
          terminalSplits::moveDivider,
          terminalCellGap(),
          windowModifier,
        ) { cell, cellModifier ->
          Panel(cell, cellModifier)
        }
        TerminalWindowEffects(state, session, terminalSplits, onHide = { barClick(window) })
      } else Panel(null, windowModifier)
    }

    /**
     * The open windows of [side]: one fills the area; both halves share it, [stacked] one above the
     * other or side by side, split as the pane weights say.
     */
    @Composable
    fun Area(side: Side, stacked: Boolean, modifier: Modifier) {
      val (firstPlace, secondPlace) = Place.entries.filter { it.side == side }
      val first = windows.open[firstPlace]
      val second = windows.open[secondPlace]
      if (first != null && second != null) {
        SplitPane(
          stacked,
          proportion =
            when (side) {
              Side.LEFT -> weights.leftSplit
              Side.RIGHT -> weights.rightSplit
              Side.BOTTOM -> weights.bottomSplit
            },
          onProportion = {
            weights =
              when (side) {
                Side.LEFT -> weights.copy(leftSplit = it)
                Side.RIGHT -> weights.copy(rightSplit = it)
                Side.BOTTOM -> weights.copy(bottomSplit = it)
              }
          },
          modifier,
          first = { Window(first, Modifier.fillMaxSize()) },
          second = { Window(second, Modifier.fillMaxSize()) },
        )
      } else {
        (first ?: second)?.let { Window(it, modifier) }
      }
    }

    @Composable
    fun Editor(modifier: Modifier) =
      EditorIsland(
        state,
        session,
        editorWindows,
        isPhoneWidth = phoneWidth,
        breadcrumbsFooter = layout == ScreenLayout.PORTRAIT,
        stripsScroll = phoneWidth || layout == ScreenLayout.COMPACT,
        onToggleProblems = {
          problemsTab = ProblemsTab.FILE
          barClick(ToolWindow.PROBLEMS)
        },
        modifier.onFocusChanged { editorFocused = it.hasFocus },
        terminalFocus,
        selectIn,
      )

    val connectionOpen = remember { mutableStateOf(false) }
    ReverseForwardingQuestions(session, state.connectionWidget?.name) {
      connectionOpen.value = false
    }
    Column(Modifier.fillMaxSize()) {
      MainToolbar(
        state.projectName,
        state.projectWidget,
        windowInfo.isWindowFocused,
        disconnected = state.disconnected,
        connection = state.connectionWidget,
        // Beside the project and the run widget there is no room for the text.
        connectionNarrow = layout == ScreenLayout.PORTRAIT,
        connectionOpen = connectionOpen,
        connectionDetails = {
          val details by session.connectionDetails.collectAsState()
          details?.let {
            ConnectionDetailsPopup(
              it,
              state.disconnected,
              narrow = layout == ScreenLayout.PORTRAIT,
              scheme = state.scheme,
              ping = session::pingBackend,
              onSelect = session::selectPanelTab,
              onType = session::popupType,
              onClick = session::clickPanelButton,
              onLink = session::clickPanelLink,
              onSelectRow = session::selectPanelRow,
              onToolbarButton = session::panelMenu,
            )
          }
        },
        // Phone layouts have no project tab bar; a sideways drag that starts on this row slides
        // between the projects (EditorApp's SlidePager), so the row says where it is.
        modifier =
          Modifier.onGloballyPositioned { toolbarBottom = it.boundsInRoot().bottom }
            .then(
              LocalProjectSwipeArea.current?.let { area ->
                Modifier.onGloballyPositioned {
                  val bounds = it.boundsInRoot()
                  area.top = bounds.top
                  area.bottom = bounds.bottom
                }
              } ?: Modifier,
            ),
        onSearch =
          if (state.searchAvailable) {
            { session.searchEverywhere?.open(SearchTab.ALL) }
          } else null,
        onProjectIconCenter = { gradientCenter = it },
        islandsStart =
          if (layout == ScreenLayout.PORTRAIT) Islands.islandGap else Islands.stripeThickness,
        back =
          if (editorCovered) ToolbarBack(pointsRight = page == Page.LEFT, onClick = ::backToEditor)
          else null,
        runSelector = state.runSelector,
        runButtons = state.runButtons,
        onRunButton = { actionId, bounds ->
          // Upright the toolbar hides the connection widget, so the ⋮ menu opens its popup.
          val connectionRow =
            state.connectionWidget
              ?.takeIf { layout == ScreenLayout.PORTRAIT && actionId == MORE_RUN_ACTIONS }
              ?.let { look ->
                PopupRow(look.iconPath, IdeateBundle.message("connection.details.title")) {
                  connectionOpen.value = true
                }
              }
          session.runToolbarAction(actionId, bounds, connectionRow)
        },
        onRunConfigurations = session::runConfigurationsMenu,
        runConfigurationEntries = state.contextMenu?.entries,
        onProject = session::projectWidgetClicked,
        mainMenu = if (mainMenuButton) mainMenu else null,
        mainMenuOpen = mainMenuOpen,
        onMainMenuOpen = openMainMenu,
      )
      PanelLine(vertical = false)
      if (layout == ScreenLayout.WIDE && state.openProjects.size > 1)
        ProjectTabs(
          state.openProjects,
          state.shownProject,
          session::showProject,
          session::closeProject,
        )
      // Any open soft keyboard has a bottom inset. A floating one keeps only a strip for its back
      // and
      // switch buttons (about 50 dp on Gboard, Android 14); a docked one is 250 dp or more. Android
      // can't tell the two apart, so: docked when the keyboard reaches 100 dp above the navigation
      // bar. ponytail: a size rule; a docked keyboard under 100 dp would count as floating.
      val density = LocalDensity.current
      val keyboardOpen = WindowInsets.ime.getBottom(density) > 0
      val keyboardDocked =
        WindowInsets.ime.exclude(WindowInsets.navigationBars).getBottom(density) >=
          with(density) { 100.dp.roundToPx() }
      when (layout) {
        ScreenLayout.PORTRAIT -> {
          // Only the window the drag started on: Project over Structure each scroll on their own.
          fun scrolls(side: Side, dragX: Float, down: Offset) =
            windows.openOn(side).any { scrollOf(it).scrollsAt(down, dragX) }
          fun twoIslands(target: Page) =
            when (target) {
              Page.LEFT -> windows.openOn(Side.LEFT).size > 1
              Page.MIDDLE -> bottomShown && windows.openOn(Side.BOTTOM).size > 1
              Page.RIGHT -> windows.openOn(Side.RIGHT).size > 1
            }
          SlidePager(
            current = page,
            // A side page shows when it has windows open or to open again.
            neighbour = { step ->
              when (page) {
                Page.LEFT -> Page.MIDDLE.takeIf { step > 0 }
                Page.MIDDLE ->
                  if (step < 0) Page.LEFT.takeIf { windows.canShow(Side.LEFT) }
                  else Page.RIGHT.takeIf { windows.canShow(Side.RIGHT) }
                Page.RIGHT -> Page.MIDDLE.takeIf { step < 0 }
              }
            },
            order = { it.ordinal },
            onShow = { target ->
              // A swipe to an empty side page opens its last windows again.
              if (target != Page.MIDDLE)
                windows.reopen(if (target == Page.LEFT) Side.LEFT else Side.RIGHT)
              page = target
            },
            // A sideways swipe scrolls the page's content (the editor's text, its tab row or a
            // tool window's tree, SidewaysScroll.canScroll) unless it is already at that edge.
            canSlide = { down, dragX ->
              !when (page) {
                Page.LEFT -> scrolls(Side.LEFT, dragX, down)
                Page.MIDDLE ->
                  when {
                    bottomShown -> scrolls(Side.BOTTOM, dragX, down)
                    else -> editorWindows.scrollsAt(down, dragX)
                  }
                Page.RIGHT -> scrolls(Side.RIGHT, dragX, down)
              }
            },
            modifier =
              Modifier.weight(1f).fillMaxWidth().onGloballyPositioned {
                balloonArea = it.boundsInRoot()
              },
            keep = Page.entries,
            // Two islands on a page (the side's halves, or both bottom windows) keep their gap and
            // corners.
            alwaysRounded = twoIslands(page),
          ) { target, radius ->
            // A page with two islands is always inset by the gap, at rest and while it slides, so
            // no page changes size during a swipe.
            val area =
              Modifier.fillMaxSize()
                .padding(horizontal = if (twoIslands(target)) Islands.islandGap else 0.dp)
            CompositionLocalProvider(LocalIslandRadius provides radius) {
              when (target) {
                Page.LEFT -> Area(Side.LEFT, stacked = true, area)
                Page.MIDDLE ->
                  if (bottomShown) Area(Side.BOTTOM, stacked = true, area)
                  else Editor(Modifier.fillMaxSize())
                Page.RIGHT -> Area(Side.RIGHT, stacked = true, area)
              }
            }
          }
          // A docked keyboard leaves little height, so the bar and the status bar give way to the
          // keyboard bar; a floating keyboard changes nothing.
          if (!keyboardDocked) {
            PanelLine(vertical = false)
            ToolWindowBar(
              buttons,
              shown,
              ::barClick,
              vertical = false,
              windowInfo.isWindowFocused,
              Modifier.fillMaxWidth(),
              active = activeWindow,
              badges = badges,
              drag = drag,
            )
          }
        }
        ScreenLayout.WIDE ->
          Row(Modifier.weight(1f).fillMaxWidth()) {
            ToolWindowBar(
              buttons,
              shown,
              ::barClick,
              vertical = true,
              windowInfo.isWindowFocused,
              Modifier.fillMaxHeight(),
              top = listOf(Place.LEFT_TOP, Place.LEFT_BOTTOM),
              foot = listOf(Place.BOTTOM_LEFT),
              active = activeWindow,
              badges = badges,
              drag = drag,
              namesWidth = stripeNames.left,
              onNamesWidth = { changeStripeNames(stripeNames.copy(left = it)) },
            )
            PanelLine(vertical = true)
            // Left pane | editor | right pane, with the bottom area under all three, as IntelliJ's
            // default layout: ToolWindowPane's horizontalSplitter in its verticalSplitter.
            fun size(pane: Pane) = if (pane in openPanes) panes.wanted(pane, windowSize) else null
            ThreePanes(
              stacked = true,
              firstSize = null,
              lastSize = size(Pane.BOTTOM),
              onFirst = {},
              onLast = { panes.resize(Pane.BOTTOM, it) },
              Modifier.weight(1f)
                .fillMaxHeight()
                .onGloballyPositioned { balloonArea = it.boundsInRoot() }
                .padding(vertical = Islands.islandInset)
                .then(measurePanes)
                .onGloballyPositioned { drag.panes = it.boundsInRoot().toDp(density) },
              last = { Area(Side.BOTTOM, stacked = false, Modifier.fillMaxSize()) },
            ) {
              ThreePanes(
                stacked = false,
                firstSize = size(Pane.LEFT),
                lastSize = size(Pane.RIGHT),
                onFirst = { panes.resize(Pane.LEFT, it) },
                onLast = { panes.resize(Pane.RIGHT, it) },
                Modifier.fillMaxSize(),
                first = { Area(Side.LEFT, stacked = true, Modifier.fillMaxSize()) },
                last = { Area(Side.RIGHT, stacked = true, Modifier.fillMaxSize()) },
              ) {
                Editor(Modifier.fillMaxSize())
              }
            }
            PanelLine(vertical = true)
            ToolWindowBar(
              buttons,
              shown,
              ::barClick,
              vertical = true,
              windowInfo.isWindowFocused,
              Modifier.fillMaxHeight(),
              top = listOf(Place.RIGHT_TOP, Place.RIGHT_BOTTOM),
              foot = listOf(Place.BOTTOM_RIGHT),
              mirrored = true,
              active = activeWindow,
              badges = badges,
              drag = drag,
              namesWidth = stripeNames.right,
              onNamesWidth = { changeStripeNames(stripeNames.copy(right = it)) },
            )
          }
        ScreenLayout.COMPACT ->
          Row(Modifier.weight(1f).fillMaxWidth()) {
            // One bar with every group; left windows open left of the editor, right and bottom
            // ones right of it, at full height.
            ToolWindowBar(
              buttons,
              shown,
              ::barClick,
              vertical = true,
              windowInfo.isWindowFocused,
              Modifier.fillMaxHeight(),
              active = activeWindow,
              badges = badges,
              drag = drag,
              namesWidth = stripeNames.left,
              onNamesWidth = { changeStripeNames(stripeNames.copy(left = it)) },
            )
            PanelLine(vertical = true)
            val main =
              Modifier.weight(1f)
                .fillMaxHeight()
                .onGloballyPositioned { balloonArea = it.boundsInRoot() }
                .padding(
                  top = Islands.islandInset,
                  end = Islands.islandGap,
                  bottom = Islands.islandInset,
                )
            val window = compactWindow
            val onLeft = window?.place?.side == Side.LEFT
            val size = window?.let { panes.wanted(Pane.COMPACT, windowSize) }
            val content = @Composable { if (window != null) Window(window, Modifier.fillMaxSize()) }
            ThreePanes(
              stacked = false,
              firstSize = size.takeIf { onLeft },
              lastSize = size.takeIf { !onLeft },
              onFirst = { panes.resize(Pane.COMPACT, it) },
              onLast = { panes.resize(Pane.COMPACT, it) },
              main.then(measurePanes),
              first = content,
              last = content,
            ) {
              Editor(Modifier.fillMaxSize())
            }
          }
      }
      // The keyboard bar (docs/feature-parity-plan.md section 1): extra keys under the tool window
      // bar while the soft keyboard is open: a focused terminal's keys, or the editor's Undo and
      // Redo.
      if (keyboardOpen) {
        val terminal = terminalFocus.focused
        val editor = state.keyBarEditor(editorFocused)
        when {
          terminal != null -> TerminalKeyBar(terminal)
          editor != null -> {
            LaunchedEffect(editor.path) { session.askUndo() }
            EditorKeyBar(editor.canUndo, editor.canRedo, session::undo, session::redo)
          }
        }
      }
      // IntelliJ's status bar: breadcrumbs, the info text or the newest task, the backend's
      // widgets.
      if (!(keyboardDocked && layout == ScreenLayout.PORTRAIT))
        StatusBar(
          state,
          session,
          info = notice ?: state.failure.orEmpty(),
          infoIsError = notice == null && state.failure != null,
          infoIsNotice = notice != null,
          narrow = layout == ScreenLayout.PORTRAIT,
          windowFocused = windowInfo.isWindowFocused,
        )
    }
    SystemShortcutsNotice(session)
    val typesOnScreenKeyboard =
      editorFocused && WindowInsets.ime.getBottom(LocalDensity.current) > 0
    NotificationBalloons(
      session,
      balloonArea,
      isNarrow = phoneWidth,
      caretRow = {
        state.selectedEditor
          ?.takeIf { typesOnScreenKeyboard }
          ?.let(currentEditor.places::of)
          ?.let { place ->
            place.caretRow?.let { (place.top + it.start)..(place.top + it.endInclusive) }
          }
      },
    )
    IdeScaleIndicator()
    ToolWindowDragOverlay(drag)
    // A backend popup opened from the editor (a status bar widget's list) takes the keys; when the
    // last one closes they go back to the editor, as AWT gives the frame's focus back to the
    // component that had it before IntelliJ's popup window took it (row 124).
    // The File Structure popup and the Switcher are windows of their own as well.
    val backendPopupShown =
      state.backendPopups.any { !it.atCaret } ||
        state.fileStructure != null ||
        state.crumbBar?.hasKeyboard == true ||
        switcher.host.model != null ||
        quickSwitch.step != null
    var editorBeforeBackendPopup by remember { mutableStateOf(false) }
    // After composition, before the popup's own focus request runs.
    SideEffect { if (backendPopupShown && editorFocused) editorBeforeBackendPopup = true }
    LaunchedEffect(backendPopupShown) {
      if (!backendPopupShown && editorBeforeBackendPopup) {
        editorBeforeBackendPopup = false
        // Not when the click that closed it gave the focus to another view (the terminal), nor
        // while a backend dialog the popup's item opened has it (row 132).
        if (
          focusBackToEditor(
            editorHadKeys = true,
            popupStillShown = false,
            somethingFocused = focusInScreen || state.luxDialogs.any { !it.popup },
          )
        )
          editorFocusRequests++
      }
    }
    // The backend's dialogs (Rename, New, Delete, …): windows of their own (docs/lux-protocol.md).
    // Here, over the screen, because a focusable popup with no dialog is drawn in the window on
    // Android (issue 453).
    // The topmost open dialog draws the popups and menus ([topmostDialog]).
    val popupOwner = topmostDialog(state)
    LuxDialogs(state, session) {
      if (popupOwner == PopupOwner.LUX_DIALOG)
        BackendOverlays(state, session, Modifier.overWindow())
    }
    if (popupOwner == null) BackendOverlays(state, session, Modifier.fillMaxSize())
    state.fileStructure?.let { fileStructure ->
      val popupsAreWindows = LocalPopupHost.current.framesPopups
      Box(Modifier.fillMaxSize()) {
        FileStructurePopup(
          fileStructure,
          fileName = state.selectedEditor?.substringAfterLast('/').orEmpty(),
          change = session::onFileStructure,
          onNavigate = {
            session.navigateFromFileStructure(it)
            onNavigated()
            // Not for a finger: the focus would open the soft keyboard. A desktop has none, and the
            // press in the popup's own window isn't seen here.
            if (!fingerPress || popupsAreWindows) editorFocusRequests++
          },
          onClose = session::closeFileStructure,
        )
      }
    }
    val switcherIsWindow = LocalPopupHost.current.framesPopups
    switcher.fileChosen = {
      onNavigated()
      // As for the File Structure popup.
      if (!fingerPress || switcherIsWindow) editorFocusRequests++
    }
    Box(Modifier.fillMaxSize()) { SwitcherPopup(switcher.host, state.recentFiles) }
    Box(Modifier.fillMaxSize()) { QuickSwitchSchemePopup(quickSwitch) }
    ToolWindowLayoutDialogs(layoutActions)
    state.findInFiles?.let { opened ->
      FindInFilesPopup(
        opened.query,
        opened.replace,
        session,
        state.scheme,
        top = Islands.toolbarHeight + Islands.islandGap,
        screenHeight = maxHeight,
        onChosen = ::onNavigated,
      )
    }
    val search = session.searchEverywhere
    if (state.search != null && search != null) {
      SearchEverywherePopup(
        state.search,
        search,
        // Under the main toolbar, which the popup must not cover on a phone.
        top = Islands.toolbarHeight + Islands.islandGap,
        maxHeight = maxHeight * 0.6f,
        onChosen = ::onNavigated,
        history = searchHistories.getOrPut(state.search.tab) { SearchHistory(size = 50) },
      )
    }
  }
}

/**
 * Over everything: the backend's BeControl popups (New ▸ File's name) and its own menu (a right
 * click in the Git log). [modifier] makes them fill the window, whose top left their places count
 * from: the screen's, or [overWindow] in a dialog.
 */
@Composable
internal fun BackendOverlays(state: SessionState, session: ClientSession, modifier: Modifier) {
  val popups = state.backendPopups.filterNot { it.atCaret }
  val menu = state.contextMenu?.takeIf { it.sentByBackend }
  BackendPopups(popups, session, modifier) // no box around it, see PopupLayer
  menu?.let {
    Box(modifier) {
      val anchor =
        it.anchor?.let { with(LocalDensity.current) { Offset(it.x.toPx(), it.y.toPx()) } }
      MenuAt(anchor, { state.contextMenu?.entries }, close = session::closeBackendMenu)
    }
  }
}

/** Fills the window from its top left, wherever the parent is in it, and takes no room itself. */
@Composable
internal fun Modifier.overWindow(): Modifier {
  val window = LocalWindowInfo.current.containerSize
  return layout { measurable, _ ->
    val placeable = measurable.measure(Constraints.fixed(window.width, window.height))
    layout(0, 0) {
      val parent = coordinates?.positionInWindow() ?: Offset.Zero
      placeable.place(-parent.x.roundToInt(), -parent.y.roundToInt())
    }
  }
}

/**
 * An island: its area in [Islands.islandBackground] and, round, its border line
 * ([Islands.islandEdge]). Its content starts [Islands.islandContentInset] inside the painted area.
 */
private fun Modifier.island(radius: Dp) = drawBehind {
  if (radius > 0.dp && Islands.isIslands && !Islands.isSquareIslands)
    drawPath(
      Path().apply {
        addRoundRect(Islands.islandEdge(size.width, size.height, radius.toPx(), density))
      },
      Islands.panelLineColor,
    )
}
  .clip(RoundedCornerShape(radius))
  .background(Islands.islandBackground)
  .padding(Islands.islandContentInset)

/**
 * The islands' corner radius: IntelliJ's everywhere, except on a phone held upright, where a page
 * with one island at rest draws it square and flush with the screen's sides ([SwipePager]).
 */
/**
 * Without Islands, the 1 dp line in [Islands.panelLineColor] on a stripe's or the main toolbar's
 * side that faces the panels (`ToolWindowLeftToolbar`'s `customLineRight`, `ToolWindowToolbar`'s
 * `customLineTop`); with square islands the islands' own border line there; nothing with round
 * islands.
 */
@Composable
internal fun PanelLine(vertical: Boolean) {
  if (Islands.panelLine == 0.dp) return
  val width = Islands.panelLineWidth()
  Box(
    (if (vertical) Modifier.fillMaxHeight().width(width) else Modifier.fillMaxWidth().height(width))
      .background(Islands.panelLineColor),
  )
}

private val LocalIslandRadius = compositionLocalOf { Islands.islandRadius }

/** `RdProjectViewAsyncPane` "ProjectPane": the Project view, the one with [SessionState.tree]. */
/**
 * The header buttons IntelliJ shows; the backend sends none for Project
 * (BeIdeaToolWindow.headerToolbar is empty), JetBrains Client draws them itself. Structure has
 * none: JetBrains Client's header shows only view options, Options and Hide, and its Options menu
 * has no Expand All or Collapse All (docs/plans/structure-views.md).
 */
internal fun headerActions(
  window: ToolWindow,
  state: SessionState,
  session: ClientSession,
): List<HeaderAction> =
  if (
    window == ToolWindow.PROJECT &&
      state.projectViews.current.let { it == null || it.paneId == PROJECT_PANE }
  )
    listOf(
      HeaderAction("expui/general/locate.svg", "Select Opened File") {
        session.selectOpenedFile()
      },
      HeaderAction("expui/general/expandAll.svg", "Expand Selected") { session.expandSelected() },
      HeaderAction("expui/general/collapseAll.svg", IdeateBundle.message("tree.collapse.all")) {
        session.collapseProjectTree()
      },
    )
  else emptyList()

private const val PROJECT_PANE = "ProjectPane"

@Composable
private fun ToolWindowContent(
  window: ToolWindow,
  state: SessionState,
  session: ClientSession,
  scroll: SidewaysScroll,
  onNavigated: () -> Unit,
  structureCollapsed: Set<String>,
  onStructureCollapsedChange: (Set<String>) -> Unit,
  problemsTab: ProblemsTab,
  structureTab: String,
  portrait: Boolean,
  docked: Boolean,
) =
  when {
    // A pane the backend paints, e.g. the welcome project's "Projects and Files".
    window == ToolWindow.PROJECT && state.projectViews.panel != null ->
      LuxPaneView(
        state.projectViews.panel,
        state,
        onResize = session::resizeProjectPanel,
        onRepaint = session::repaintProjectPanel,
        send = session::projectPanelEvent,
        session = session,
        modifier = Modifier.fillMaxSize(),
      )
    // Packages, Scopes: rows the backend draws (a BeTreeGrid); it opens what is double-tapped.
    window == ToolWindow.PROJECT &&
      state.projectViews.current.let { it != null && it.paneId != PROJECT_PANE } ->
      ProjectTreeView(
        tree = state.projectViews.tree,
        onToggle = { session.paneToggle(it.id) },
        onSelect = { session.paneSelect(it.id) },
        onOpen = { node ->
          session.paneOpen(node.id)
          if (!node.hasChildren) onNavigated()
        },
        modifier = Modifier.fillMaxSize(),
        scroll = scroll,
      )
    window == ToolWindow.PROJECT ->
      ProjectTreeView(
        tree = state.tree,
        onToggle = { session.toggle(it.id) },
        onSelect = { session.select(it.id) },
        // Opening a file also slides back to the editor on a phone held upright.
        onOpen = { node ->
          node.path
            ?.takeIf { !node.isDirectory }
            ?.let { path ->
              session.openNode(node.id, path)
              onNavigated()
            }
        },
        modifier =
          Modifier.fillMaxSize().onFocusChanged {
            if (it.hasFocus) session.paneFocused(FocusedPane.PROJECT)
          },
        scroll = scroll,
        onMenu = { session.projectMenu(it.id) },
        menuEntries = { state.contextMenu?.entries },
        // The scheme's FILESTATUS_<id> colour, e.g. FILESTATUS_IDEA_FILESTATUS_IGNORED D69A6B.
        fileStatusColor = { status -> state.scheme?.color("FILESTATUS_$status")?.let(::Color) },
      )
    window == ToolWindow.STRUCTURE && !structureIsLux(state.toolWindows) ->
      StructureView(
        state,
        session,
        structureTab,
        onNavigated,
        Modifier.fillMaxSize(),
        scroll,
        structureCollapsed,
        onStructureCollapsedChange,
      )
    window == ToolWindow.PROBLEMS ->
      ProblemsToolWindow(state, session, problemsTab, onNavigated, Modifier.fillMaxSize(), scroll)
    window == ToolWindow.NOTIFICATIONS -> NotificationsToolWindow(session, Modifier.fillMaxSize())
    window == ToolWindow.DOCUMENTATION ->
      DocumentationToolWindow(
        state.documentationWindow,
        state.scheme,
        state.selectedEditor to
          state.editors.firstOrNull { it.path == state.selectedEditor }?.caret,
        onCaretMoved = session::updateDocumentationWindow,
        session::changeDocumentationWindow,
        openLink = { session.openDocumentationLink(it, inWindow = true) },
        state.documentationOptions,
        session::setDocumentationOptions,
      )
    window.id == DEBUG_WINDOW ->
      DebugToolWindow(
        state,
        session,
        Modifier.fillMaxSize(),
        scroll,
        portrait,
        docked,
      )
    else -> BackendToolWindowContent(window, state, session, scroll, portrait)
  }

/**
 * A tool window the backend fills, e.g. Gradle: its action toolbar above its tree, as JetBrains
 * Client shows them. While it loads, the text of its label ("Initializing Gradle projects data…");
 * a window whose content Ideate can't draw yet says so, with its header as any other.
 */
@Composable
private fun BackendToolWindowContent(
  window: ToolWindow,
  state: SessionState,
  session: ClientSession,
  scroll: SidewaysScroll,
  portrait: Boolean,
) {
  val view = state.backendViews[window.id]
  // Run, Build: the backend paints the panel; its console is drawn by the client inside it.
  if (view?.panel != null) {
    LuxPaneView(
      view.panel,
      state,
      onResize = { x, y, width, height ->
        session.resizeBackendPanel(window.id, x, y, width, height)
      },
      onRepaint = { session.repaintBackendPanel(window.id) },
      send = { event -> session.backendPanelEvent(window.id, event) },
      session = session,
      modifier = Modifier.fillMaxSize(),
      portrait = portrait,
      scroll = scroll,
    )
    return
  }
  if (view == null || (view.tree.nodes.isEmpty() && view.toolbar.isEmpty())) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      BasicText(
        // Empty until the backend's content arrives, a moment after the window opens.
        view?.label ?: "",
        style = LocalClientFonts.current.uiWrappedText(color = Islands.textSecondary),
      )
    }
    return
  }
  Column(Modifier.fillMaxSize()) {
    ToolWindowToolbar(view.toolbar, rightSide = window.place.side == Side.RIGHT)
    ProjectTreeView(
      tree = view.tree,
      onToggle = { session.backendToggle(window.id, it.id) },
      onSelect = { session.backendSelect(window.id, it.id) },
      // E.g. Gradle runs the task; the window stays, as in IntelliJ.
      onOpen = { session.backendOpen(window.id, it.id) },
      modifier = Modifier.fillMaxWidth().weight(1f),
      scroll = scroll,
    )
  }
}

/** The system's menu bar (macOS), a function of its own so that only it follows [menus]. */
@Composable
private fun SystemMainMenu(
  bar: @Composable (List<MenuEntry>, () -> Unit, () -> Unit) -> Unit,
  menus: () -> List<MenuEntry>,
  session: ClientSession,
) = bar(menus(), session::refreshMainMenu, session::showSettings)

/** `EditorsSplitters`: the editor area's windows on one island, a line between them. */
@Composable
private fun EditorIsland(
  state: SessionState,
  session: ClientSession,
  editorWindows: EditorWindowStates,
  /** No room for two editors side by side: they are drawn one above the other. */
  isPhoneWidth: Boolean,
  /** A phone held upright: the breadcrumbs under the editor, not in the status bar. */
  breadcrumbsFooter: Boolean,
  /** The phone's layout, upright or sideways: a too wide strip scrolls ([EditorStrips]). */
  stripsScroll: Boolean,
  /** A click on the problem counter at the editor's corner. */
  onToggleProblems: () -> Unit,
  modifier: Modifier,
  terminalFocus: TerminalFocus,
  selectIn: SelectIn,
) {
  // What the backend copies (ClipboardModel) goes to the system clipboard, as in JetBrains Client.
  val systemClipboard = LocalClipboardManager.current
  LaunchedEffect(state.backendClipboard) {
    state.backendClipboard?.let { systemClipboard.setText(AnnotatedString(it.text)) }
  }
  // A phone with the soft keyboard open has no room for two: only the current window is seen.
  val density = LocalDensity.current
  val ime = WindowInsets.ime
  val keyboardOpen by remember(density, ime) { derivedStateOf { ime.getBottom(density) > 0 } }
  var height by remember { mutableStateOf(0.dp) }
  val only =
    state.splitters.currentId.takeIf {
      isPhoneWidth && keyboardOpen && height < TWO_EDITORS_HEIGHT
    }
  SideEffect { editorWindows.only = only }
  SplitTreeView(
    state.splitters.root,
    session::moveSplitDivider,
    gap = 1.dp,
    modifier
      .onSizeChanged { height = with(density) { it.height.toDp() } }
      .island(LocalIslandRadius.current),
    gapColor = Islands.color("EditorPane.splitBorder"),
    isStacked = isPhoneWidth,
    only = only,
  ) { id, partModifier ->
    val windowState = editorWindows.of(id)
    windowState.view {
      EditorWindowView(
        state.splitters.window(id),
        windowState,
        state,
        session,
        isPhoneWidth,
        isCrowded = only != null,
        breadcrumbsFooter,
        stripsScroll,
        onToggleProblems,
        partModifier,
        terminalFocus,
        selectIn,
      )
    }
  }
}

/** The least height of the editor area in which a phone shows two windows above the keyboard. */
private val TWO_EDITORS_HEIGHT = 300.dp

/**
 * Calls [onPress] for a press below [top], or for a finger's tap or long press there, before the
 * view under it gets it. Consumes nothing: a finger that scrolls a window doesn't make it current.
 */
private fun Modifier.onPressBelow(top: Dp, onPress: () -> Unit) =
  pointerInput(top, onPress) {
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false, PointerEventPass.Initial)
      if (down.position.y < top.toPx()) return@awaitEachGesture
      if (down.type != PointerType.Touch) return@awaitEachGesture onPress()
      // A little before the long press, which already works with the current window.
      val isScroll =
        withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis - 50) {
          var finger = down
          while (
            finger.pressed &&
              (finger.position - down.position).getDistance() <= viewConfiguration.touchSlop
          ) finger =
            awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
              ?: break
          finger.pressed
        }
      if (isScroll != true) onPress()
    }
  }

/** `EditorWindow`: one row of tabs and the selected one's editor. */
@Composable
private fun EditorWindowView(
  window: EditorWindow,
  windowState: EditorWindowState,
  state: SessionState,
  session: ClientSession,
  isPhoneWidth: Boolean,
  /** The soft keyboard is open and leaves no room for two. */
  isCrowded: Boolean,
  breadcrumbsFooter: Boolean,
  stripsScroll: Boolean,
  onToggleProblems: () -> Unit,
  modifier: Modifier,
  terminalFocus: TerminalFocus,
  selectIn: SelectIn,
) {
  // Popups, hints and what belongs to the caret are only in the window the user works in.
  val isCurrent = window.id == state.splitters.currentId
  val selected = state.editorIn(window.id, window.selected)
  val editorPlaces = windowState.places
  val editorFocus = windowState.focus
  // EditorTabbedContainer.isActiveTabs: the focus is somewhere in this editor window.
  var focused by remember { mutableStateOf(false) }
  val select = remember(session, window.id) { { session.selectWindow(window.id) } }
  Column(
    modifier
      .onFocusChanged {
        if (it.hasFocus && !focused) select()
        focused = it.hasFocus
        windowState.hasFocus = it.hasFocus
      }
      .onPressBelow(if (window.paths.isEmpty()) 0.dp else Islands.tabRowHeight, select),
  ) {
    EditorTabs(window, state, session, windowState.tabRow, focused, isPhoneWidth, selectIn)
    // JBEditorTabsBorder in the new UI: a line under the tab row in
    // EditorTabs.underTabsBorderColor. Not while sticky lines show at the editor's top (user
    // request): their panel starts right there.
    var stickyShown by remember { mutableStateOf(false) }
    // The floating toolbar's auto-hiding boxes show on pointer moves and hide on Esc.
    var editorPointerMoves by remember { mutableIntStateOf(0) }
    var editorPointer by remember {
      mutableStateOf(androidx.compose.ui.geometry.Offset.Unspecified)
    }
    var editorOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var editorEscapes by remember { mutableIntStateOf(0) }
    if (underTabsBorderShown(window.paths.isNotEmpty(), stickyShown))
      EditorBorder(Islands.underTabsBorder)
    val scheme = state.scheme
    val diff = selected?.let { state.diffs[it.path] }
    val picture = selected?.let { state.pictures[it.path] }
    val terminalId = selected?.let { terminalIdOf(it.path) }
    if (terminalId != null) {
      state.terminals
        .firstOrNull { it.id == terminalId }
        ?.let { tab ->
          TerminalTabContent(
            tab,
            state,
            session,
            terminalFocus,
            Modifier.weight(1f).focusRequester(editorFocus),
            closeTab = { session.closeEditor(selected.path, window.id) },
          )
        }
    } else if (diff != null && scheme != null) {
      // The diff toolbar the backend paints (previous/next difference, viewer settings). Its panel
      // is sized by the frontend at the 42 dp it asks for (preferred 296 × 42): at 30 the paint was
      // cut at the bottom of the viewer buttons' box (row 69 live check).
      diff.toolbar?.let {
        DiffPanel(it, selected.path, state, session, Modifier.height((42 * luxFactor).dp))
      }
      val painted = diff.paintedViewer
      if (painted != null)
        DiffPanel(
          painted,
          selected.path,
          state,
          session,
          Modifier.weight(1f).focusRequester(editorFocus),
        )
      else
        DiffPanes(
          state,
          diff,
          scheme,
          session::diffFoldLabel,
          session::moveDiffCaret,
          session::diffSideFocused,
          remember(session) {
            DiffIconActions(
              session::diffGutterAction,
              session::gutterHover,
              session::gutterTooltip,
              session::clickDiffTick,
            )
          },
          remember(session) { typingActions(session) },
          session::closeReadOnlyHint,
          editorFocus,
          editorPlaces.ofDiff(selected.path, diff.sides.map { it.key }),
          Modifier.fillMaxWidth().weight(1f),
        )
    } else if (picture != null && scheme != null) {
      PictureView(
        picture,
        scheme,
        editorPlaces.ofPicture(selected.path),
        Modifier.weight(1f).focusRequester(editorFocus).onFocusChanged {
          if (it.hasFocus) session.paneFocused(FocusedPane.EDITOR)
        },
      )
    } else if (selected != null && scheme != null) {
      val actions =
        remember(session, selected.path, window.id) {
          val path = selected.path
          EditorActions(
            session::type,
            session::key,
            { offset, anchor -> session.moveCaret(offset, anchor) },
            session::undo,
            session::redo,
            session::complete,
            session::lookupKey,
            session::chooseLookupItem,
            session::paste,
            session::pasteSimple,
            session::copied,
            session::editorMenu,
            session::runEditorAction,
            { offset, found -> session.linkAt(path, offset, found) },
            session::usagesKey,
            session::chooseUsage,
            session::closeUsages,
            { file, fromTop -> session.caretFromTop(file, fromTop, window.id) },
            session::closeParameterInfo,
            { offset, found -> session.hoverFix(path, offset, found) },
            session::bulbAt,
            session::gutterAction,
            session::gutterMenu,
            session::gutterHover,
            session::gutterTooltip,
            session::gutterAreaMenu,
            session::changeMarkerOldContent,
            session::changeMarkerActionsEnabled,
            session::changeMarkerAction,
            { changes -> session.setFoldsExpanded(path, changes) },
            { providerId, line -> session.annotationAction(providerId, line) },
            { point -> session.annotationMenu(point) },
            session::breakpointClick,
            { actionId, toStart, camelWords ->
              session.deleteToWord(actionId, toStart, camelWords)
            },
            session::duplicateLine,
            session::deleteLine,
            session::startNewLine,
            session::splitLine,
            moveCarets = session::moveCarets,
            caretAction = session::caretAction,
            cutAtCarets = session::cut,
            dropText = session::dropText,
            selectRanges = session::selectRanges,
            placeCarets = session::placeCarets,
            toggleColumnMode = session::toggleColumnMode,
            toggleInsertMode = session::toggleInsertMode,
            cloneCarets = session::cloneCarets,
            hintClicked = session::hintClicked,
            hintMenu = session::hintMenu,
            codeVisionClicked = session::codeVisionClicked,
            hintTooltip = session::hintTooltip,
            hoverDocumentation = { session.hoverDocumentation(path, it) },
            lineTakesBreakpoint = { line, answer ->
              session.lineTakesBreakpoint(path, line, answer)
            },
            editBreakpoint = session::editBreakpoint,
            breakpointEnabled = session::setBreakpointEnabled,
            closeBreakpointEditor = session::closeBreakpointEditor,
            saveLogpointExpression = session::saveLogpointExpression,
            openExpressionEditor = session::openExpressionEditor,
            viewBreakpoints = session::viewBreakpoints,
            closeExpressionEditor = session::closeExpressionEditor,
            recentExpressions = session::recentExpressions,
            replaceExpression = session::replaceExpression,
            focusEmbedded = session::focusEmbedded,
            replaceText = { change, caretAfter, wholeText ->
              session.replaceText(
                change.offset,
                change.oldText,
                change.newText,
                caretAfter,
                wholeText,
              )
            },
            replacedAll = session::showReplaced,
            saveScrollToResults = session::saveScrollToResults,
          )
        }
      if (selected.path in state.editedWhileDisconnected)
        EditorNotificationPanel(IdeateBundle.message("editor.waiting.for.network"))
      EditorStrips(
        state.stripsIn(window.id, selected.path).filter { it.top },
        state,
        session,
        stripsScroll,
        editorPlaces,
      )
      Box(
        Modifier.fillMaxWidth()
          .weight(1f)
          .onGloballyPositioned { editorOrigin = it.positionInRoot() }
          // Watched only, nothing consumed: EditorMouseMotionListener.mouseMoved.
          .pointerInput(Unit) {
            awaitPointerEventScope {
              var lastPosition: androidx.compose.ui.geometry.Offset? = null
              while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull()
                if (
                  showsFloatingToolbar(event.type, change?.type, change?.position, lastPosition)
                ) {
                  change?.let { editorPointer = editorOrigin + it.position }
                  editorPointerMoves++
                }
                lastPosition = change?.position
              }
            }
          }
          .onPreviewKeyEvent { event ->
            if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) editorEscapes++
            false
          },
      ) {
        // Not `state` in the callback: the editor would run again at every change.
        val contextMenu = state.contextMenu
        TextEditorWithPreviewView(
          EditorTab(window.id, selected.path),
          state,
          session,
          editorPlaces,
          isPhoneWidth,
          isCrowded,
          editorFocus,
        ) {
          EditorView(
            selected,
            scheme,
            actions,
            Modifier.fillMaxSize().onFocusChanged {
              if (it.hasFocus) session.paneFocused(FocusedPane.EDITOR)
            },
            state.lookup?.takeIf { isCurrent && it.path == selected.path },
            state.usages?.takeIf { isCurrent && it.path == selected.path },
            windowState.scroll,
            places = editorPlaces,
            textFocus = editorFocus,
            parameterInfo = state.parameterInfo?.takeIf { isCurrent && it.path == selected.path },
            closeReadOnlyHint =
              session::closeReadOnlyHint.takeIf {
                isCurrent && state.readOnlyHint == selected.path
              },
            closeNotFoundHint =
              session::closeNotFoundHint.takeIf {
                isCurrent && state.notFoundHint == selected.path
              },
            backendMenu = {
              val debugged = session.state.value.debug.selectedTab?.takeIf { it.paused }
              if (debugged == null) contextMenu?.entries
              else
                contextMenu?.withDebugItems(debugged.canRunToCursor, { session.debugAction(it) }) {
                  inline ->
                  session.addWatchFromEditor(selected.path, inline)
                }
            },
            onStickyShown = { stickyShown = it },
            shownEditor = windowState.shownEditor,
            caretPopup =
              if (!isCurrent) null
              else
                state.backendPopups
                  .filter { it.atCaret }
                  .takeIf { it.isNotEmpty() }
                  ?.let { popups ->
                    { io.github.safeuq.ideate.client.ui.popup.CaretBackendPopups(popups, session) }
                  }
                  ?: selectIn.list?.let { list ->
                    {
                      ClientListPopupView(
                        list,
                        onChoose = selectIn::choose,
                        onCancel = selectIn::close,
                        title = IdeateBundle.message("select.in.title"),
                      )
                    }
                  }
                  ?: state.quickDocumentation
                    ?.takeIf { it.path == selected.path && !it.isHover }
                    ?.let { documentation ->
                      {
                        QuickDocumentationPopup(
                          documentation,
                          state.scheme,
                          session::changeDocumentation,
                          openLink = { session.openDocumentationLink(it) },
                          state.documentationOptions,
                          session::setDocumentationOptions,
                          openWindow = session::moveDocumentationToWindow,
                        )
                      }
                    },
            onCaretPopupDismiss = {
              // Not `state`: the editor would run again at every change.
              val popup = session.state.value.backendPopups.lastOrNull { it.atCaret }
              if (popup != null) session.popupCancel(popup)
              else if (selectIn.list != null) selectIn.close()
              else session.closeQuickDocumentation()
            },
            hoverDocumentation =
              state.quickDocumentation
                ?.takeIf { it.path == selected.path && it.isHover }
                ?.let { documentation ->
                  { isJoint ->
                    HoverDocumentation(
                      documentation,
                      isJoint,
                      state.scheme,
                      session::changeDocumentation,
                      openLink = { session.openDocumentationLink(it) },
                      state.documentationOptions,
                      session::setDocumentationOptions,
                      openWindow = session::moveDocumentationToWindow,
                    )
                  }
                },
            breakpoints =
              state.debug.selectedTab.let { tab ->
                remember(state.breakpoints, selected.path, tab?.stopped, tab?.muted) {
                  state.breakpoints.values
                    .filter { it.path == selected.path }
                    .map { Breakpoints.inSession(it, tab) }
                }
              },
            executionPoint = state.executionPoint?.takeIf { it.path == selected.path },
            inlineValues = inlineValues(state, selected.path, session),
            codeVision = state.codeVision,
            breakpointEditor = state.breakpointEditor.takeIf { isCurrent },
            logpointBoxes = state.logpointBoxes,
            addedLogpointBox = state.addedLogpointBox,
            isCurrentWindow = isCurrent,
            embeddedEditors = state.embeddedEditors,
            embeddedLookup = state.lookup?.takeIf { isCurrent && it.path in state.embeddedEditors },
            topEndOverlay = {
              InspectionsWidget(
                selected.path,
                remember(selected.highlights, state.severities) {
                  ProblemsView.statusItems(selected.highlights, state.severities)
                },
                selected.daemon,
                onToggleProblems,
                session::runEditorAction,
                // Over the editor's top right corner, left of the scrollbar's marks strip.
                Modifier.padding(end = ErrorStripe.THICKNESS.dp),
              )
              EditorFloatingToolbars(
                state.floatingToolbars.filter { isCurrent && it.path == selected.path },
                editorPointerMoves,
                editorEscapes,
                // EditorFloatingToolbar: 20 from the pane's layout plus FlowLayout's 20 gap.
                Modifier.padding(top = 40.dp, end = ErrorStripe.THICKNESS.dp + 40.dp),
                editorPointer,
              )
            },
          )
        }
      }
      EditorStrips(
        state.stripsIn(window.id, selected.path).filterNot { it.top },
        state,
        session,
        stripsScroll,
        editorPlaces,
      )
      if (breadcrumbsFooter && isCurrent)
        EditorBreadcrumbs(
          state,
          session,
          // EditorColors.BREADCRUMBS_BORDER_COLOR falls back to INDENT_GUIDE_COLOR.
          (scheme.color("BREADCRUMBS_BORDER_COLOR") ?: scheme.color("INDENT_GUIDE"))?.let(::Color)
            ?: Islands.popupBorder,
        )
    } else {
      if (state.welcomeProject)
        WelcomeScreenRightTab(IDEA_FEATURE_BUTTONS, Modifier.fillMaxSize()) { model ->
          if (model.featureKey == TERMINAL_FEATURE_KEY)
            session.showToolWindow(ToolWindow.TERMINAL.id)
          else session.welcomeFeatureClick(model.featureKey)
        }
      else
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          BasicText(
            if (state.tree.nodes.isEmpty()) IdeateBundle.message("editor.connecting")
            else IdeateBundle.message("editor.empty.hint"),
            style = LocalClientFonts.current.uiWrappedText(color = Islands.textSecondary),
            modifier = Modifier.padding(16.dp),
          )
        }
    }
  }
}

/**
 * The line under the editor tabs is the tab row's border (JBEditorTabsBorder), so with no file open
 * there is none, as JetBrains Client's empty editor has no tab row (issue 361). Not while sticky
 * lines show either: their panel starts right there.
 */
internal fun underTabsBorderShown(hasTabs: Boolean, stickyShown: Boolean): Boolean =
  hasTabs && !stickyShown

/**
 * Editor tabs: file icon, name and a close button; the selected one is a rounded "pill" like
 * Islands Dark (measured on the real client). The close button shows only when the tab is selected
 * or hovered (`ActionPanel.paint` hides it on unselected, unhovered, non-modified, unpinned tabs;
 * Ideate has no modified/pinned state for editors). Tool window HeaderTabs keep their button
 * always.
 */
@Composable
private fun EditorTabs(
  window: EditorWindow,
  state: SessionState,
  session: ClientSession,
  tabRow: TabRowScroll,
  /** The focus is in this editor window: the selected tab in its active colours. */
  focused: Boolean,
  isPhoneWidth: Boolean,
  selectIn: SelectIn,
) {
  val editors = window.paths.mapNotNull { state.editorIn(window.id, it) }
  if (editors.isEmpty()) return
  val fonts = LocalClientFonts.current
  val icons = LocalIcons.current
  val clipboard = LocalClipboardManager.current

  // The terminal's editor tab whose Rename Session balloon is open.
  var renaming by remember { mutableStateOf<String?>(null) }

  // IntelliJ's tab context menu (EditorTabPopupMenu); what Ideate can't do yet is greyed out.
  fun tabMenu(path: String, name: String): List<MenuEntry> {
    val paths = window.paths
    val index = paths.indexOf(path)
    fun close(targets: List<String>) = session.closeEditors(targets, window.id)
    val closeGroup =
      listOf(
        MenuItem(IdeateBundle.message("editor.tabs.close"), shortcut("⌘W", "Ctrl+F4")) {
          session.closeEditor(path, window.id)
        },
        MenuItem(IdeateBundle.message("editor.tabs.close.others"), enabled = paths.size > 1) {
          session.selectEditor(path, window.id)
          close(paths - path)
        },
        MenuItem(IdeateBundle.message("editor.tabs.close.all")) { close(paths) },
        MenuItem(IdeateBundle.message("editor.tabs.close.left"), enabled = index > 0) {
          close(paths.take(index))
        },
        MenuItem(
          IdeateBundle.message("editor.tabs.close.right"),
          enabled = index < paths.size - 1,
        ) {
          close(paths.drop(index + 1))
        },
      )
    // Those that are off are hidden here (`SplitAction.update`, `SplitterAction.update`).
    fun split(action: SplitActions, icon: String? = null) =
      MenuItem(action.label, iconPath = icon) {
          session.runSplitAction(action.id, window.id, path)
        }
        .takeIf { action.isShownInTabMenu(state, window, path) }
    val splitGroup =
      listOfNotNull(
        split(SplitActions.SPLIT_RIGHT, "expui/general/splitVertically.svg"),
        split(SplitActions.MOVE_RIGHT),
        split(SplitActions.SPLIT_DOWN, "expui/general/splitHorizontally.svg"),
        split(SplitActions.MOVE_DOWN),
        split(SplitActions.UNSPLIT),
        split(SplitActions.UNSPLIT_ALL),
      )
    terminalIdOf(path)?.let { id ->
      return terminalEditorTabMenu(
        closeGroup,
        splitGroup,
        rename = { renaming = id }.takeIf { session.canRenameTerminal(id) },
        returnToToolWindow = { session.moveTerminalToToolWindow(id) },
      )
    }
    return closeGroup +
      listOf(
        MenuSeparator,
        MenuItem(
          IdeateBundle.message("editor.copy.absolute.path"),
          shortcut("⇧⌘C", "Ctrl+Shift+C"),
        ) {
          clipboard.setText(AnnotatedString(path))
        },
        MenuItem(IdeateBundle.message("editor.copy.file.name")) {
          clipboard.setText(AnnotatedString(name))
        },
        MenuItem(
          IdeateBundle.message("editor.tabs.select.in"),
          shortcut("⌥F1", "Alt+F1"),
          // The list opens at the caret of the text editor on screen.
          enabled = path !in state.diffs && state.selectedTextFile != null,
        ) {
          selectIn.open(path)
        },
        SubMenu(IdeateBundle.message("editor.open.in"), emptyList(), enabled = false),
        MenuSeparator,
      ) +
      splitGroup +
      listOf(
        MenuSeparator,
        MenuItem(
          IdeateBundle.message("editor.tabs.pin"),
          enabled = false,
          iconPath = "expui/general/pin.svg",
        ),
        MenuItem(IdeateBundle.message("editor.tabs.configure"), enabled = false),
      )
  }

  // IntelliJ's single-row tabs (ScrollableSingleRowLayout): one row that scrolls sideways, names on
  // one line, and the ▾ (TabListAction) listing the tabs that don't fully show.
  val scroll = rememberScrollState()
  tabRow.scroll = scroll
  // Once the row is gone (the last tab closed), the page swiper must not ask the old row.
  DisposableEffect(tabRow) {
    onDispose {
      tabRow.scroll = null
      tabRow.bounds = Rect.Zero
    }
  }
  // Each tab's left edge and width in the scrolling row, in px.
  val placed = remember { mutableStateMapOf<String, Pair<Int, Int>>() }
  var viewport by remember { mutableIntStateOf(0) }
  fun shown(path: String): Boolean {
    val (left, width) = placed[path] ?: return true
    return left >= scroll.value && left + width <= scroll.value + viewport
  }
  // The selected tab scrolls into view, as JBTabsImpl does on selection.
  LaunchedEffect(window.selected, placed[window.selected], viewport) {
    val (left, width) = placed[window.selected] ?: return@LaunchedEffect
    when {
      left < scroll.value -> scroll.animateScrollTo(left)
      left + width > scroll.value + viewport -> scroll.animateScrollTo(left + width - viewport)
    }
  }
  // Without Islands, JBEditorTabPainter with EditorTabTheme: the strip in EditorTabs.background,
  // full-height tabs, the selected one filled and underlined.
  val islands = Islands.isIslands
  Row(
    Modifier.fillMaxWidth()
      .height(Islands.tabRowHeight)
      .then(if (islands) Modifier else Modifier.background(Islands.color("EditorTabs.background"))),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Row(
      // Full height, so a tab can sit at the row's top (Islands: [Islands.editorTabShapeTop]).
      Modifier.weight(1f)
        .fillMaxHeight()
        .onGloballyPositioned { tabRow.bounds = it.boundsInRoot() }
        .onSizeChanged { viewport = it.width }
        .horizontalScroll(scroll)
        .padding(start = 4.dp, end = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      for (editor in editors) {
        val selected = editor.path == window.selected
        val iconPath = fileIconPath(state, editor.path)
        val pill = RoundedCornerShape(Islands.tabRadius)
        val interaction = remember { MutableInteractionSource() }
        val hovered by interaction.collectIsHoveredAsState()
        // EditorTabbedContainer.paintDimmed: an unselected tab that isn't hovered is dimmed.
        val dimmed = !selected && !hovered
        // Measured on this wrapper: the row is its parent.
        Box(
          Modifier.onPlaced { coordinates ->
              placed[editor.path] =
                coordinates.positionInParent().x.toInt() to coordinates.size.width
            }
            .then(
              if (islands) Modifier.align(Alignment.Top).padding(top = Islands.editorTabShapeTop)
              else Modifier,
            ),
        ) {
          val terminalId = terminalIdOf(editor.path)
          if (terminalId != null && terminalId == renaming) {
            val close = { renaming = null }
            AppPopup(BelowAnchorCentre, onDismissRequest = close) {
              TerminalRenameBalloon(
                editor.name,
                onRename = { session.renameTerminal(terminalId, it) },
                onClose = close,
                below = true,
              )
            }
          }
          ContextMenuArea(entries = { tabMenu(editor.path, editor.name) }) {
            Box(
              Modifier.then(
                  if (islands) Modifier.height(Islands.editorTabShapeHeight).clip(pill)
                  else Modifier.height(Islands.tabRowHeight),
                )
                .then(
                  when {
                    // The selected editor tab follows the editor's focus:
                    // IslandsTabPainterAdapter.paintBackground (platform-impl …/islands/
                    // IslandsTabPainter.kt:49-62) passes `active = tabs.isActiveTabs(info)`, which
                    // EditorTabbedContainer (line 747) answers with whether the focus is in that
                    // editor window; IslandsTabPainter.getColors (lines 253-261) then picks
                    // underlinedTabBackground / underlinedBorderColor, else
                    // inactiveUnderlinedTabBackground / inactiveUnderlinedTabBorderColor. The
                    // border is RectanglePainter2D.DRAW's 1-unit stroke (line 195). With Islands
                    // themes every tab gets its pill, not only the selected one.
                    islands ->
                      Islands.headerTabColors(
                          selected = selected,
                          active = focused,
                          hovered = hovered,
                        )
                        .let { (fill, border) ->
                          Modifier.background(fill).border(1.dp, border, pill)
                        }
                    !selected -> Modifier
                    else ->
                      Modifier.background(Islands.tabSelectedBackground).drawBehind {
                        val height = Islands.editorTabUnderlineHeight.toPx()
                        val radius = Islands.editorTabUnderlineRadius.toPx()
                        drawRoundRect(
                          Islands.editorTabUnderline(focused),
                          topLeft = Offset(0f, size.height - height),
                          size = Size(size.width, height),
                          cornerRadius = CornerRadius(radius, radius),
                        )
                      }
                  },
                )
                .hoverable(interaction)
                .onCloseClick { others ->
                  val paths = if (others) window.paths - editor.path else listOf(editor.path)
                  session.closeEditors(paths, window.id)
                }
                // The tab's editor takes the focus, not the tab.
                .focusProperties { canFocus = false }
                .clickable { session.selectEditor(editor.path, window.id, requestFocus = true) }
                // Measured on JetBrains Client (row 189): icon box 8 (compact 4) in from the shape,
                // close box 4 (compact 2) from its right edge; TabCloseButton's box is 2 wider on
                // each side than its icon. Compact end is 0: with 1 the tab measured 199 px wide
                // against the client's 196 (scale 2); with 0 it is 197.
                .padding(
                  start = Islands.byDensity(8.dp, 4.dp),
                  end = Islands.byDensity(2.dp, 0.dp),
                ),
            ) {
              Row(
                Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                icons.painter(iconPath)?.let {
                  Image(
                    it,
                    null,
                    Modifier.size(16.dp),
                    alpha = if (dimmed) Islands.editorTabUnselectedAlpha else 1f,
                  )
                }
                Spacer(Modifier.width(5.dp))
                BasicText(
                  editor.name,
                  style =
                    fonts
                      .label(
                        if (dimmed)
                          Islands.blendColorsInRgb(
                            Islands.color("EditorTabs.background"),
                            Islands.text,
                            Islands.editorTabUnselectedBlend,
                          )
                        else if (islands && selected)
                          if (focused) Islands.editorTabSelectedForeground
                          else Islands.editorTabSelectedInactiveForeground
                        else Islands.text,
                      )
                      .copy(fontSize = Islands.editorTabFontSize.sp),
                  maxLines = 1,
                  softWrap = false,
                )
                Spacer(Modifier.width(Islands.byDensity(2.dp, 0.dp)))
                if (editorTabShowsClose(selected, hovered))
                  TabCloseButton(editor.name) { session.closeEditor(editor.path, window.id) }
                else Spacer(Modifier.size(20.dp))
              }
            }
          }
        }
      }
    }
    val hidden = editors.filterNot { shown(it.path) }
    if (scroll.maxValue > 0 && hidden.isNotEmpty()) {
      var open by remember { mutableStateOf(false) }
      Box {
        IconButton(
          "expui/general/chevronDownLarge.svg",
          IdeateBundle.message("editor.tabs.show.hidden"),
          onClick = { open = true },
          modifier = Modifier.padding(horizontal = 4.dp),
          size = Islands.tabHeight,
          iconSize = 16.dp,
        )
        if (open) {
          // HiddenInfosListPopupStep: tabs cut off on the left, a separator, then those on the
          // right.
          val firstOnRight = hidden.indexOfFirst { (placed[it.path]?.first ?: 0) >= scroll.value }
          DropDownMenu(
            hidden.flatMapIndexed { index, editor ->
              listOfNotNull(
                MenuSeparator.takeIf { index == firstOnRight && index > 0 },
                MenuItem(editor.name, iconPath = fileIconPath(state, editor.path)) {
                  session.selectEditor(editor.path, window.id)
                },
              )
            },
            beside = false,
          ) {
            open = false
          }
        }
      }
    }
    val tab = window.selected?.let { EditorTab(window.id, it) }
    val preview = tab?.let(state::previewOf)
    if (preview != null)
      PreviewLayoutSwitch(preview, isPhoneWidth) {
        session.choosePreviewLayout(tab, it, isPhoneWidth)
      }
  }
}

/**
 * `EditorTabbedContainer.TabMouseListener`: [close] on the release of the middle button or of
 * Shift+click over the tab; with Alt+Shift+click, `others`: the tab stays and the others close.
 */
private fun Modifier.onCloseClick(close: (others: Boolean) -> Unit): Modifier = composed {
  val latest by rememberUpdatedState(close)
  pointerInput(Unit) {
    awaitEachGesture {
      val press = awaitPointerEvent(PointerEventPass.Initial)
      val keys = press.keyboardModifiers
      val isShiftClick = press.buttons.isPrimaryPressed && keys.isShiftPressed
      if (press.type != PointerEventType.Press) return@awaitEachGesture
      if (!press.buttons.isTertiaryPressed && !isShiftClick) return@awaitEachGesture
      press.changes.forEach { it.consume() }
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        event.changes.forEach { it.consume() }
        if (event.changes.any { it.pressed }) continue
        if (event.changes.none { it.isOutOfBounds(size, extendedTouchPadding) })
          latest(isShiftClick && keys.isAltPressed)
        break
      }
    }
  }
}

/**
 * The editor's tab row for the page swiper: a sideways drag that starts on it scrolls the tabs
 * until they reach that end, as [SidewaysScroll] does for the editor's text.
 */
class TabRowScroll {
  internal var scroll: ScrollState? = null
  internal var bounds = Rect.Zero

  fun contains(point: Offset) = bounds.contains(point)

  fun canScroll(dragX: Float): Boolean {
    val current = scroll ?: return false
    return if (dragX > 0) current.value > 0 else current.value < current.maxValue
  }
}

/** The file's icon from the Project tree, or the plain text icon. */
internal fun fileIconPath(state: SessionState, path: String) =
  // `getTabPresentationFlow`: the Terminal window's icon.
  terminalIdOf(path)?.let { ToolWindow.TERMINAL.icon }
    ?: state.tabIcons[path]
    // DiffFileType: AllIcons.Actions.Diff.
    ?: "expui/vcs/diff.svg".takeIf { path in state.diffs }
    ?: state.tree.nodes.values.firstOrNull { it.path == path }?.iconPaths?.firstOrNull()
    ?: "expui/fileTypes/text.svg"

/**
 * Editor tab close button visibility: shown when the tab is selected or hovered, matching
 * IntelliJ's `ActionPanel.paint` which hides the close button on unselected, unhovered,
 * non-modified, unpinned tabs (platform-api …/ui/tabs/impl/ActionPanel.java:91-104). Ideate has no
 * modified/pinned state for editors.
 */
internal fun editorTabShowsClose(selected: Boolean, hovered: Boolean): Boolean = selected || hovered

/** IntelliJ's tab close button: `closeSmall`, `closeSmallHovered` under the pointer. */
@Composable
internal fun TabCloseButton(fileName: String, onClose: () -> Unit) {
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val icon =
    LocalIcons.current.painter(
      if (hovered) "expui/general/closeSmallHovered.svg" else "expui/general/closeSmall.svg",
    ) ?: return
  Box(
    Modifier.size(20.dp)
      .hoverable(interaction)
      .clickable(interactionSource = interaction, indication = null, onClick = onClose),
    contentAlignment = Alignment.Center,
  ) {
    Image(
      icon,
      contentDescription = IdeateBundle.message("editor.tabs.close.named", fileName),
      modifier = Modifier.size(16.dp),
    )
  }
}

/**
 * Backend windows whose backend-painted panels come in tabs, one per run or build; they get the tab
 * chips in the header. ponytail: a fixed list; the backend has no flag for it.
 */
private val RUN_WINDOWS = setOf("Run", "Build")

/**
 * Whether Structure is the backend's Lux window, as in JetBrains Client: the backend lists it in
 * `availableToolWindows` only when `BackendToolWindowModeProvider` gives it `PROJECTOR_INSTANCING`
 * (`remoteDev.toolwindow.structure.lux.enabled`). With `FALLBACK` it is not listed and Ideate shows
 * its own tree ([StructureView]), as JetBrains Client shows its frontend one.
 */
internal fun structureIsLux(toolWindows: List<BackendToolWindow>): Boolean = toolWindows.any {
  it.id == ToolWindow.STRUCTURE.id
}

/**
 * Tells [setVisible] whether the Structure tool window shows: at once when it shows, 30 s late when
 * it hides, so a swipe to the editor and back on a phone held upright doesn't make the backend
 * build the whole tree again.
 */
@Composable
internal fun StructureVisibility(shown: Boolean, setVisible: (Boolean) -> Unit) {
  LaunchedEffect(shown) {
    if (!shown) delay(STRUCTURE_HIDE_DELAY_MS)
    setVisible(shown)
  }
}

internal const val STRUCTURE_HIDE_DELAY_MS = 30_000L

/** CLIENT_MAIN_MENU_BUTTON=1: the main menu button also where the system menu bar has the menu. */
private val MAIN_MENU_BUTTON_SWITCH = System.getenv("CLIENT_MAIN_MENU_BUTTON") == "1"

/**
 * The layout as JetBrains Client's `ToolWindowManager` keeps it ([SavedLayout]): every window with
 * a button and its place; a split side's two open windows get `sideWeight` = the split and 1 minus
 * it, as IntelliJ's `ToolWindowManagerDecorators.movedOrResized` stores them. Example: Project and
 * Structure open, `leftSplit` 0.6 → `sideWeights = {"Project": 0.6, "Structure": 0.4}`.
 * [neverListed]: saved open windows the backend never listed, written closed. [windowWeights]: each
 * window's own width, empty unless "Remember size for each tool window" is on. [hiddenButtons]: the
 * windows without a bar button by the user's choice. [orders]: the buttons' order, as read from the
 * file or set by a move ([moved]).
 */
internal fun savedLayout(
  windows: ToolWindowState,
  weights: PaneWeights,
  buttons: ToolWindowButtons,
  neverListed: Map<String, Place> = emptyMap(),
  windowWeights: Map<String, Float> = emptyMap(),
  hiddenButtons: Set<String> = emptySet(),
  grouped: Map<String, Boolean> = emptyMap(),
  orders: Map<String, Int> = emptyMap(),
  moreSide: Side? = null,
): SavedLayout {
  val sideWeights = mutableMapOf<String, Float>()
  for (side in Side.entries) {
    val first = windows.open[Place.entries.first { it.side == side && !it.split }] ?: continue
    val second = windows.open[Place.entries.first { it.side == side && it.split }] ?: continue
    val split = weights.split(side)
    sideWeights[first.id] = split
    sideWeights[second.id] = 1f - split
  }
  return SavedLayout(
    visible = windows.open.values.map { it.id }.toSet(),
    unifiedWeights =
      mapOf("left" to weights.left, "right" to weights.right, "bottom" to weights.bottom),
    sideWeights = sideWeights,
    windowWeights = windowWeights,
    hiddenButtons = hiddenButtons,
    grouped = grouped,
    orders = orders,
    moreSide = moreSide,
    places =
      neverListed +
        (buttons.byPlace.values.flatten() + buttons.more + windows.open.values).associate {
          it.id to it.place
        },
  )
}

/**
 * The window each side's width belongs to: left is the `LEFT_TOP` window, else `LEFT_BOTTOM`; right
 * likewise; bottom is `BOTTOM_LEFT`, else `BOTTOM_RIGHT`. The list holds every open window of the
 * side, that one first; a side with nothing open is left out, e.g. `{LEFT: ["Commit", "Structure"],
 * BOTTOM: ["Run"]}`.
 */
internal fun sideWindows(windows: ToolWindowState): Map<Side, List<String>> =
  Side.entries
    .mapNotNull { side ->
      val open =
        Place.entries
          .filter { it.side == side }
          .sortedBy { it.split }
          .mapNotNull { windows.open[it]?.id }
      open.takeIf { it.isNotEmpty() }?.let { side to it }
    }
    .toMap()

/**
 * The width a tool window has before it was ever resized: IntelliJ's
 * `WindowInfoImpl.DEFAULT_WEIGHT`.
 */
private const val DEFAULT_WINDOW_WEIGHT = 0.33f

/**
 * One step of "Remember size for each tool window" (IntelliJ's `ToolWindowManagerImpl`
 * `activateToolWindow`, which leaves a window its own `weight` when the setting is on, and
 * `ToolWindowManagerDecorators.movedOrResized`, which records it). Per side: when its window
 * changes, the side takes the new window's saved width (none saved: 0.33); when the width changes
 * and the window stays, the width is recorded for every open window of that side (both halves of a
 * split side, as `movedOrResized` resizes both decorators). A switch never records the old width
 * under the new window. Example: left Commit at 0.4, `{"Project": 0.2}` saved, Project opened →
 * left 0.2; dragged to 0.25 → `{"Commit": 0.4, "Project": 0.25}`.
 */
internal fun nextSideWeights(
  previousWindows: Map<Side, List<String>>,
  currentWindows: Map<Side, List<String>>,
  previousWeights: PaneWeights,
  currentWeights: PaneWeights,
  windowWeights: Map<String, Float>,
): Pair<PaneWeights, Map<String, Float>> {
  var nextWeights = currentWeights
  val nextWindowWeights = windowWeights.toMutableMap()
  for (side in Side.entries) {
    val open = currentWindows[side] ?: continue
    val window = open.first()
    if (window != previousWindows[side]?.firstOrNull()) {
      val own = windowWeights[window] ?: DEFAULT_WINDOW_WEIGHT
      nextWeights =
        when (side) {
          Side.LEFT -> nextWeights.copy(left = own)
          Side.RIGHT -> nextWeights.copy(right = own)
          Side.BOTTOM -> nextWeights.copy(bottom = own)
        }
    } else {
      val width = currentWeights.width(side)
      // As movedOrResized does for every resized decorator: both windows of a split side.
      if (width != previousWeights.width(side)) open.forEach { nextWindowWeights[it] = width }
    }
  }
  return nextWeights to nextWindowWeights
}

private val Side.pane
  get() =
    when (this) {
      Side.LEFT -> Pane.LEFT
      Side.RIGHT -> Pane.RIGHT
      Side.BOTTOM -> Pane.BOTTOM
    }

private fun PaneWeights.width(side: Side) =
  when (side) {
    Side.LEFT -> left
    Side.RIGHT -> right
    Side.BOTTOM -> bottom
  }

/** How long the layout restore waits for the backend's tool windows to be listed. */
private const val LAYOUT_WAIT_MS = 5000L

/** The tool window with the focus, and its text field that has it (`WindowFields`). */
private data class FocusedWindow(val id: String, val field: String?)

/** How long a tool window that was opened may take to come on screen and still get the focus. */
internal const val FOCUS_WAIT_MS = 1_000L

private fun PaneWeights.split(side: Side) =
  when (side) {
    Side.LEFT -> leftSplit
    Side.RIGHT -> rightSplit
    Side.BOTTOM -> bottomSplit
  }

/**
 * [current] with the sizes from the file: the unified weights, and each split from the first
 * window's `sideWeight` (or 1 minus the second's). Windows go by their buttons' places.
 */
private fun SavedLayout.toPaneWeights(
  current: PaneWeights,
  buttons: ToolWindowButtons,
): PaneWeights {
  val known = buttons.byPlace.values.flatten() + buttons.more
  fun split(side: Side, default: Float): Float {
    val onSide = known.filter { it.place.side == side }
    onSide
      .firstOrNull { !it.place.split && it.id in visible }
      ?.let { window ->
        sideWeights[window.id]?.let {
          return it
        }
      }
    onSide
      .firstOrNull { it.place.split && it.id in visible }
      ?.let { window ->
        sideWeights[window.id]?.let {
          return 1f - it
        }
      }
    return default
  }
  val fixed =
    PaneWeights.from(
      mapOf(
        "left" to (unifiedWeights["left"] ?: current.left),
        "right" to (unifiedWeights["right"] ?: current.right),
        "bottom" to (unifiedWeights["bottom"] ?: current.bottom),
        "leftSplit" to split(Side.LEFT, current.leftSplit),
        "rightSplit" to split(Side.RIGHT, current.rightSplit),
        "bottomSplit" to split(Side.BOTTOM, current.bottomSplit),
      ),
    )
  return fixed.copy(compact = current.compact)
}

/** Where the root's key handler finds the tool windows' Activate…ToolWindow actions. */
private class ToolWindowKeys {
  /** Runs one; false when [actionId] is not one of the bar's windows. */
  var activate: (actionId: String) -> Boolean = { false }

  /** Gives the editor the focus a tool window has; false when none has it. */
  var focusEditor: () -> Boolean = { false }
}

/**
 * IntelliJ's `ActivateToolWindowAction.Manager.getActionIdForToolWindow`: `Problems View` →
 * `ActivateProblemsViewToolWindow`.
 */
internal fun activateToolWindowActionId(windowId: String) =
  "Activate${windowId.replace(" ", "")}ToolWindow"

/**
 * Whether the editor gets the keys back when a backend popup closes (rows 124, 132): it had them
 * before the popup opened, the popup is gone, and nothing else took the focus meanwhile. A popup
 * closed by Escape or by choosing an item leaves the focus nowhere; one closed by a click on the
 * terminal leaves it there, and AWT keeps it there too.
 */
internal fun focusBackToEditor(
  editorHadKeys: Boolean,
  popupStillShown: Boolean,
  somethingFocused: Boolean,
) = editorHadKeys && !popupStillShown && !somethingFocused

/**
 * Calls [at] with the pointer's place in the window, in dp, on every move, press and enter inside
 * this node, as `MouseInfo.getPointerInfo()` for PopupViewControl.showPopup. It reads each event
 * first (Initial pass) and consumes nothing.
 */
fun Modifier.trackPointer(at: (x: Double, y: Double) -> Unit): Modifier = composed {
  var origin by remember { mutableStateOf(Offset.Zero) }
  val currentAt by rememberUpdatedState(at)
  onGloballyPositioned { origin = it.positionInWindow() }
    .pointerInput(Unit) {
      awaitPointerEventScope {
        while (true) {
          val event = awaitPointerEvent(PointerEventPass.Initial)
          if (
            event.type == PointerEventType.Move ||
              event.type == PointerEventType.Press ||
              event.type == PointerEventType.Enter
          ) {
            val point = (origin + event.changes.first().position) / density
            currentAt(point.x.toDouble(), point.y.toDouble())
          }
        }
      }
    }
}

/** The values to show in the file at [path]; asked for while it has the debugger's line. */
@Composable
private fun inlineValues(
  state: SessionState,
  path: String,
  session: ClientSession,
): InlineValueLinks {
  val variables = state.debug.selectedTab?.pause?.variables
  val isShown = state.executionPoint?.path == path
  DisposableEffect(session, isShown) {
    session.showInlineValues(isShown)
    onDispose { session.showInlineValues(false) }
  }
  val values =
    remember(variables, isShown) { variables?.takeIf { isShown }?.inlineValues().orEmpty() }
  val tab = state.debug.selectedTab
  val field =
    state.inlineWatchField?.takeIf { it.place.path == path && it.id == tab?.id && tab.paused }
  val links =
    rememberInlineValueLinks(
      path,
      values,
      remove = { value -> tab?.let { session.removeWatch(it.id, value) } },
      fieldLine = field?.place?.line,
      field = { width ->
        if (field != null) {
          val finish = { isLeft: Boolean -> session.finishInlineWatch(field, isLeft) }
          InlineWatchFieldEditor(
            field,
            state,
            remember(session, field) { expressionActions(session) { finish(false) } },
            session::recentInlineWatches,
            session::replaceExpression,
            onShown = { session.showInlineWatchField(field) },
            onFinish = finish,
            onClose = { session.closeInlineWatchField(field) },
            width,
          )
        }
      },
      askQuick =
        if (tab?.paused != true) null
        else
          { offset, sideEffects, onAnswer ->
            session.quickValue(tab.id, path, offset, sideEffects, onAnswer)
          },
      frame = tab?.pause?.frame,
      runToCursor =
        if (tab?.paused != true) null
        else
          RunToCursorActions(
            state.executionPoint?.takeIf { it.path == path }?.line,
            session::canRunTo,
            runTo = { line -> session.debugRunTo(tab.id, line) },
            resume = { session.debugResume(tab.id) },
          ),
      quickPopup = { value, position, close ->
        if (tab != null) ValuePopup(tab, value.tree, state, session, position, close)
      },
    ) { value, line, position, close ->
      InlineValuePopup(state, value, WatchPlace(path, line), session, position, close)
    }
  LaunchedEffect(links, session) {
    session.quickEvaluations.collect { (at, caret) ->
      if (at == path) links.quick.showAtCaret(caret)
    }
  }
  return links
}

/** A panel the backend paints in the diff tab [path], e.g. its toolbar. */
@Composable
private fun DiffPanel(
  panel: LuxDialog,
  path: String,
  state: SessionState,
  session: ClientSession,
  modifier: Modifier,
) =
  LuxPaneView(
    panel,
    state,
    onResize = { x, y, width, height ->
      session.resizeDiffPanel(path, panel.id, x, y, width, height)
    },
    onRepaint = { session.repaintDiffPanel(path, panel.id) },
    send = { event -> session.diffPanelEvent(path, panel.id, event) },
    session = session,
    modifier = modifier.fillMaxWidth(),
  )
