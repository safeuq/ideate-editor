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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.draw.clipToBounds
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
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.connect.locationRelativeToUserHome
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.BackendToolWindow
import io.github.safeuq.ideate.client.session.ClientAction
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.CloseButtonPosition
import io.github.safeuq.ideate.client.session.DEBUG_WINDOW
import io.github.safeuq.ideate.client.session.DOCUMENTATION_WINDOW
import io.github.safeuq.ideate.client.session.EditorTab
import io.github.safeuq.ideate.client.session.EditorTabActions
import io.github.safeuq.ideate.client.session.EditorWindow
import io.github.safeuq.ideate.client.session.FRONTEND_ONLY_CLIENT_ACTIONS
import io.github.safeuq.ideate.client.session.FocusedPane
import io.github.safeuq.ideate.client.session.HeaderActions
import io.github.safeuq.ideate.client.session.InspectedValue
import io.github.safeuq.ideate.client.session.LayoutsMenu
import io.github.safeuq.ideate.client.session.LuxDialog
import io.github.safeuq.ideate.client.session.MORE_RUN_ACTIONS
import io.github.safeuq.ideate.client.session.MainMenuClientItems
import io.github.safeuq.ideate.client.session.NAVIGATION_CLIENT_ACTIONS
import io.github.safeuq.ideate.client.session.PictureFile
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.ProcessClose
import io.github.safeuq.ideate.client.session.ProjectBehavior
import io.github.safeuq.ideate.client.session.SavedLayout
import io.github.safeuq.ideate.client.session.SearchTab
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.SettingsOpen
import io.github.safeuq.ideate.client.session.SettingsTree
import io.github.safeuq.ideate.client.session.SplitActions
import io.github.safeuq.ideate.client.session.SplitTree
import io.github.safeuq.ideate.client.session.StructureViews
import io.github.safeuq.ideate.client.session.TabPlacement
import io.github.safeuq.ideate.client.session.TabPreview
import io.github.safeuq.ideate.client.session.ToolWindowDefaultLayoutManager
import io.github.safeuq.ideate.client.session.ToolWindowFocus
import io.github.safeuq.ideate.client.session.ViewedText
import io.github.safeuq.ideate.client.session.canSplit
import io.github.safeuq.ideate.client.session.editorIn
import io.github.safeuq.ideate.client.session.hasTabLabels
import io.github.safeuq.ideate.client.session.previewOf
import io.github.safeuq.ideate.client.session.stripsIn
import io.github.safeuq.ideate.client.session.tabTitles
import io.github.safeuq.ideate.client.session.terminal.TerminateQuestion
import io.github.safeuq.ideate.client.session.terminal.terminalIdOf
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.LocalClipboardFocus
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.SWING_TOOLTIP_DELAY_MILLIS
import io.github.safeuq.ideate.client.ui.component.SearchHistory
import io.github.safeuq.ideate.client.ui.component.SplitPane
import io.github.safeuq.ideate.client.ui.component.SplitTreeView
import io.github.safeuq.ideate.client.ui.component.ThreePanes
import io.github.safeuq.ideate.client.ui.component.TooltipAlignment
import io.github.safeuq.ideate.client.ui.component.TooltipHover
import io.github.safeuq.ideate.client.ui.component.WindowKeys
import io.github.safeuq.ideate.client.ui.component.allowedPaneSize
import io.github.safeuq.ideate.client.ui.component.blankUnderDock
import io.github.safeuq.ideate.client.ui.component.endsLinePopups
import io.github.safeuq.ideate.client.ui.component.paneGap
import io.github.safeuq.ideate.client.ui.component.tooltipHover
import io.github.safeuq.ideate.client.ui.component.uncutByDock
import io.github.safeuq.ideate.client.ui.component.withClipboardOf
import io.github.safeuq.ideate.client.ui.dialog.AssignShortcut
import io.github.safeuq.ideate.client.ui.lux.LocalLeaveToolWindow
import io.github.safeuq.ideate.client.ui.lux.LuxDialogs
import io.github.safeuq.ideate.client.ui.lux.LuxPaneView
import io.github.safeuq.ideate.client.ui.lux.PopupOwner
import io.github.safeuq.ideate.client.ui.lux.luxFactor
import io.github.safeuq.ideate.client.ui.lux.topmostDialog
import io.github.safeuq.ideate.client.ui.popup.BackendBalloons
import io.github.safeuq.ideate.client.ui.popup.BackendHints
import io.github.safeuq.ideate.client.ui.popup.BackendPopups
import io.github.safeuq.ideate.client.ui.terminal.BelowAnchorCentre
import io.github.safeuq.ideate.client.ui.terminal.EditorKeyBar
import io.github.safeuq.ideate.client.ui.terminal.TerminalCell
import io.github.safeuq.ideate.client.ui.terminal.TerminalFocus
import io.github.safeuq.ideate.client.ui.terminal.TerminalHeaderTabs
import io.github.safeuq.ideate.client.ui.terminal.TerminalKeyBar
import io.github.safeuq.ideate.client.ui.terminal.TerminalRenameBalloon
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
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// Only common Compose APIs here (no AWT, no desktop-only modules), so this screen can move to
// Android as is.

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
  val windowInfo = LocalWindowInfo.current

  // Where the project gradient peaks: the project widget's icon, once laid out (IntelliJ's default
  // before that is 150).
  var gradientCenter by remember { mutableFloatStateOf(Float.NaN) }
  // The main toolbar's bottom edge in the window, px: how far the non-Islands header fill reaches.
  var toolbarBottom by remember { mutableFloatStateOf(0f) }
  // Between the stripes and the status bar, where the balloons are.
  var balloonArea by remember { mutableStateOf(Rect.Zero) }
  val projectColor = state.project.projectName?.let(::projectGradientColor)
  // The main menu with the selected editor's own Cut, Copy and Paste (EditorView sets it while it
  // shows a main editor); the backend's items stay as they are without one.
  // One per editor window, each with its own scroll places and focus; most below asks the current
  // window's.
  val sessionOnScreen by rememberUpdatedState(session)
  val shared = remember { SharedByFrames { sessionOnScreen } }
  val editorWindows = shared.editorWindows
  remember(state.splitters, state.renamedFiles) {
    editorWindows.settle(state.splitters, state.renamedFiles)
  }
  // This window's own editor; the menu and the actions go to the one the user works in, which may
  // be in a dock.
  val currentEditor = editorWindows.of(state.splitters.currentIn(null))
  val selectedHere =
    if (state.splitters.activeDock == null) state.selectedEditor
    else state.splitters.window(state.splitters.currentIn(null)).selected
  val editorOnScreen = editorWindows.of(state.splitters.currentId).shownEditor
  // Worked out where a menu is built, not here: the editor changes its part at each composition,
  // and
  // that would compose the whole screen a second time.
  val backendMenu = state.mainMenu
  val toolWindowKeys = shared.toolWindowKeys
  val clipboardFocus = LocalClipboardFocus.current
  val editorHadFocus = state.toolWindowsState.focusedPane == FocusedPane.EDITOR
  val mainMenu = {
    // A field, a shell or a console with the focus last: Cut, Copy and Paste are its own.
    val owner = clipboardFocus.owner
    val menus =
      (editorOnScreen.menu?.invoke(backendMenu, editorHadFocus && owner == null) ?: backendMenu)
        .let { if (owner == null) it else withClipboardOf(owner, it) }
    MainMenuClientItems.withToolWindows(menus, toolWindowKeys.menu())
  }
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
  val switcher = shared.switcher
  val quickSwitch = shared.quickSwitch
  val layoutActions = shared.layoutActions
  val selectIn = shared.selectIn
  SideEffect {
    shared.mainMenu = mainMenu
  }
  shared.popups.settle(
    state,
    listOfNotNull(
      switcher.host.takeIf { it.model != null },
      switcher.locations.takeIf { it.isOpen },
      quickSwitch.takeIf { it.step != null },
      layoutActions.takeIf { it.dialog != null },
    ),
  )
  val shownHere = shared.popups.shownIn(null, state)
  LaunchedEffect(state.splitters.docked.keys) {
    shared.popups.cancelAbandoned(state, session) { host ->
      if (host === switcher.host) switcher.host.close()
      if (host === switcher.locations) switcher.locations.close()
      if (host === quickSwitch) quickSwitch.close()
    }
  }
  // What the backend copies (ClipboardModel) goes to the system clipboard, as in JetBrains Client.
  val systemClipboard = LocalClipboardManager.current
  DisposableEffect(session, systemClipboard) {
    session.systemClipboard = { systemClipboard.getText()?.text }
    onDispose { session.systemClipboard = { null } }
  }
  LaunchedEffect(state.backendClipboard) {
    state.backendClipboard?.let { systemClipboard.setText(AnnotatedString(it.text)) }
  }
  EditorDocks(state, session, shared)
  // A desktop opens no soft keyboard, so its editor may take the focus before any press.
  val isDesktop = LocalPopupHost.current.framesPopups
  // And it takes it as soon as a file is shown (`EditorsSplitters.openFilesAsync`), on Android
  // only with a hardware keyboard.
  val hasKeyboard = isDesktop || LocalHardwareKeyboard.current
  val frame = remember {
    EditorFrame().apply {
      fingerPress = !isDesktop
      editorHadLast = hasKeyboard
    }
  }
  val keys =
    frameKeys(state, session, frame, shared) {
      val opens = mainMenuButton && !IS_MAC
      if (opens) openMainMenu(true)
      opens
    }
  // An action chosen in the main menu or in Search Everywhere's Actions tab, run once the popup has
  // closed (so Go to File can open it again): Ideate's own handler first, as KeymapDispatcher.run,
  // then the editor's, which has no focus now, else the backend. With the focus last in a tool
  // window a backend action such as Delete is about that window, not about the editor's text.
  LaunchedEffect(state.chosenAction) {
    val actionId = state.chosenAction ?: return@LaunchedEffect
    session.foundActionTaken()
    switcher.host.noKeys()
    if (session.runSplitAction(actionId)) return@LaunchedEffect
    if (shared.windowActions.perform(actionId)) return@LaunchedEffect
    // `GotoActionAction`: for the component that had the focus before Find Action.
    if (clipboardFocus.owner?.perform(actionId) == true) return@LaunchedEffect
    val pane = session.state.value.toolWindowsState.focusedPane
    val isEditors = pane == FocusedPane.EDITOR || MainMenuClientItems.isClientAction(actionId)
    if (!isEditors || editorOnScreen.perform?.invoke(actionId) != true)
      session.runFoundAction(actionId)
  }
  val focus = remember {
    ScreenFocus { sessionOnScreen.state.value.splitters.activeDock != null }
  }
  LaunchedEffect(chosenStripeNames) {
    val chosen = chosenStripeNames ?: return@LaunchedEffect
    // Written once a drag of the bar's edge rests.
    delay(300)
    withContext(Dispatchers.IO) { session.saveStripeNames(chosen) }
  }
  // IntelliJ's "Enable ligatures" of the project's JetBrains folder, read once per project.
  LaunchedEffect(state.project.projectId) {
    ligatures = withContext(Dispatchers.IO) { session.ligatures() }
    editorFont = withContext(Dispatchers.IO) { fonts.find(session.editorFont()) }
    consoleFont = withContext(Dispatchers.IO) { fonts.find(session.consoleFont()) }
    lineNumberFontSizeDelta = withContext(Dispatchers.IO) { session.lineNumberFontSizeDelta() }
    uiFontSize = withContext(Dispatchers.IO) { session.uiFontSize() }
    stripeNames = withContext(Dispatchers.IO) { session.stripeNames() }
    caretBlinking = withContext(Dispatchers.IO) { session.caretBlinking() }
    scrollToResults = withContext(Dispatchers.IO) { session.scrollToResults() }
    editorShown = withContext(Dispatchers.IO) { session.editorShown() }
    terminalFont = withContext(Dispatchers.IO) { fonts.find(session.terminalFont()) }
    terminalOptions = withContext(Dispatchers.IO) { session.terminalOptions() }
    // Only now, so that a size chosen meanwhile isn't overwritten by the one just read.
    snapshotFlow { chosenEditorFontSize }
      .filterNotNull()
      .collect { chosen ->
        val (editor, console) =
          withContext(Dispatchers.IO) {
            session.saveEditorFontSize(chosen.size)
            fonts.find(session.editorFont()) to fonts.find(session.consoleFont())
          }
        // Not over a size chosen meanwhile.
        if (chosen == chosenEditorFontSize && chosen.size == null) editorFont = editor
        consoleFont = console
      }
  }
  val drag = remember { ToolWindowDrag() }
  val tabDrag = rememberTabDrag(shared, dock = null, session)
  BoxWithConstraints(
    Modifier.fillMaxSize()
      .editorFrame(frame, keys, state, session, shared) {
        val isDragging = drag.isActive || tabDrag.dragged != null
        drag.cancel()
        tabDrag.cancel()
        isDragging
      }
      .placesTabDrag(tabDrag)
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
    ScreenDialogs(shownHere, session, keys.window, dock = null)
    val layout = screenLayout()
    val screenWidth = maxWidth.value
    // A phone, not a tablet: narrower than Android's tablet line (sw600dp), as in screenLayout.
    val phoneWidth = maxWidth.value < 600f
    val manager = remember { ToolWindowManagerState() }
    val paneDensity = LocalDensity.current
    val savedWeights = rememberPaneWeights(session)
    val panes = remember { PaneSizes(savedWeights) }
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
    // What Hide All Tool Windows hid, until its key brings it back; one per project.
    var hiddenLayout by remember(state.project.projectId) { mutableStateOf<HiddenLayout?>(null) }
    // A "W" in the label font: IntelliJ's stretch step (WindowAction.getPreferredDelta), in px.
    val letterW = rememberTextMeasurer().measure("W", LocalClientFonts.current.label()).size
    val buttons =
      remember(state.toolWindowsState.toolWindows, manager.buttonsLayout) {
        toolWindowButtons(state.toolWindowsState.toolWindows, manager.buttonsLayout)
      }
    val latestButtons = rememberUpdatedState(buttons)
    val latestLayout = rememberUpdatedState(layout)
    ToolWindowLayoutEffects(
      manager,
      state,
      session,
      windows,
      panes,
      buttons,
      layout,
      windowsRestored,
      awaitWindowPlace,
    )
    // Phone upright: the middle page shows the bottom windows instead of the editor when asked to
    // and any is open.
    val bottomShown =
      layout == ScreenLayout.PORTRAIT &&
        manager.showBottom &&
        windows.openOn(Side.BOTTOM).isNotEmpty()
    // Phone sideways: the one window beside the editor.
    val compactWindow =
      if (layout == ScreenLayout.COMPACT) windows.compactWindow(manager.compactPage, manager.recent)
      else null
    val openPanes =
      when (layout) {
        ScreenLayout.WIDE ->
          Side.entries.filter { windows.openOn(it).isNotEmpty() }.map { it.pane }.toSet()
        ScreenLayout.COMPACT -> setOfNotNull(Pane.COMPACT.takeIf { compactWindow != null })
        ScreenLayout.PORTRAIT -> emptySet()
      }
    val shownPanes = panes.shown(openPanes, windowSize, paneRoom)
    LaunchedEffect(shownPanes, windowSize, manager.layoutRestoredFor, state.project.projectId) {
      if (manager.layoutRestoredFor != null && manager.layoutRestoredFor == state.project.projectId)
        panes.saveShown(shownPanes, windowSize)
    }
    // ToolWindowPane.setComponent: another window on a side sets the side's size from the saved
    // share again. The phone layouts have no sides, so there the sizes wait for the wide one.
    LaunchedEffect(manager.layoutRestoredFor, state.project.projectId) {
      if (manager.layoutRestoredFor == null || manager.layoutRestoredFor != state.project.projectId)
        return@LaunchedEffect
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
    val editorCovered =
      layout == ScreenLayout.PORTRAIT && (manager.page != Page.MIDDLE || bottomShown)
    // A tool window covering the editor takes the keyboard away with it.
    val focusManager = LocalFocusManager.current
    LaunchedEffect(editorCovered) { if (editorCovered) focusManager.clearFocus() }

    // Phone upright, back to the editor: from a side page or the bottom windows, which stay open.
    fun backToEditor() {
      if (manager.page != Page.MIDDLE) manager.page = Page.MIDDLE else manager.showBottom = false
    }
    LocalBackHandler.current(editorCovered) { backToEditor() }

    val headerTabs = remember { mutableMapOf<String, HeaderTabList>() }
    val headerTabCounts = remember { mutableStateMapOf<String, Int>() }
    val toolWindowFocus = focus.activeWindow?.let { ToolWindowFocus(it, headerTabCounts[it] ?: 0) }
    SideEffect { session.toolWindowFocused(toolWindowFocus) }
    // The window with the place it has now. Compose keeps a click handler made with an older copy,
    // as two copies of a window are equal, so an action must not trust its [window]'s place.
    fun current(window: ToolWindow): ToolWindow =
      windows.open.values.firstOrNull { it == window }
        ?: latestButtons.value.run { byPlace.values.flatten() + more }.firstOrNull { it == window }
        ?: window

    val softKeyboard = rememberSoftKeyboard()
    val focusScope = rememberCoroutineScope()
    // Whether the soft keyboard was open when a click on a window's button took the focus from the
    // editor: without the focus the keyboard closes by itself. Null: it wasn't such a click.
    var keyboardBeforeWindow by remember { mutableStateOf<Boolean?>(null) }
    // The soft keyboard stays as it is: the focus opens it, also one the user had closed.
    fun focusEditor() {
      val keyboardWasOpen = keyboardBeforeWindow ?: softKeyboard.isOpen
      keyboardBeforeWindow = null
      // At once, as the caller may change what has the focus right after it.
      focusScope.launch(start = CoroutineStart.UNDISPATCHED) {
        softKeyboard.giveFocus(keyboardWasOpen, { currentEditor.hasFocus }) {
          frame.editorRequests++
        }
      }
    }

    // Closes [window]; on a phone upright the last one of a side page takes you back to the middle.
    // The window that had the focus gives it to the editor, as ToolWindowManagerImpl.hideToolWindow
    // does (moveFocusAfter → activateEditorComponent).
    fun closeWindow(window: ToolWindow) {
      val side = current(window).place.side
      // Or is about to get it: a press on the cross of its last tab asks for it.
      val getsFocus = focus.windowRequest == window.id
      if (getsFocus) focus.windowRequest = null
      if (getsFocus || focus.activeWindow == window.id) focusEditor()
      windows.close(window)
      if (
        layout == ScreenLayout.PORTRAIT &&
          side.page() != Page.MIDDLE &&
          windows.openOn(side).isEmpty()
      )
        manager.page = Page.MIDDLE
    }

    // The windows on screen, whose buttons are highlighted.
    val shown =
      when (layout) {
        ScreenLayout.COMPACT -> setOfNotNull(compactWindow)
        ScreenLayout.PORTRAIT ->
          windows.open.values
            .filter {
              it.place.side.page() == manager.page && (it.place.side != Side.BOTTOM || bottomShown)
            }
            .toSet()
        ScreenLayout.WIDE -> windows.open.values.toSet()
      }
    // The pages of an upright phone stay composed, and so does the focus in a window that slid away
    // (Back, the toolbar's arrow, a swipe): its keys would go to a row nobody sees. The editor gets
    // the focus, as from a window that is closed.
    fun focusIsHidden() = focus.activeWindow?.let { id -> shown.none { it.id == id } } == true
    val focusLeftScreen = !editorCovered && focusIsHidden()
    LaunchedEffect(focusLeftScreen) {
      if (focusLeftScreen && focusIsHidden() && focus.windowRequest == null) {
        // Also where no editor is open to take it.
        focusManager.clearFocus()
        focusEditor()
      }
    }
    SideEffect {
      val last = session.lastFocused
      // A tool window's focus: `toolWindowFocused`.
      if (focus.activeWindow != null) return@SideEffect
      if (frame.inEditor) session.lastFocused = FocusOwner.Editor
      // Also with the focus nowhere once the tool window is off the screen. The main menu is then
      // about the editor too.
      else if (last is FocusOwner.Window && shown.none { it.id == last.id }) {
        session.lastFocused = FocusOwner.Editor
        session.paneFocused(FocusedPane.EDITOR)
        // Its view with the focus went before the window did, e.g. Debug's frame at the end of the
        // run, so closing the window didn't move the focus (issue 1164).
        if (!editorCovered)
          focusScope.launch {
            // The editor may have been asked already.
            withFrameNanos {}
            val hasKeysElsewhere =
              frame.focusBeforePopup != null || session.state.value.luxDialogs.any { !it.popup }
            if (!frame.inScreen && focus.windowRequest == null && !hasKeysElsewhere) focusEditor()
          }
      }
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
      manager.buttonsLayout =
        manager.buttonsLayout.moved(latestButtons.value, window, place, before)
      if (wasOpen) windows.open(ToolWindow(window.id, window.title, window.icon, place))
    }

    SideEffect {
      drag.buttons = buttons
      drag.open = windows.open.toMap()
      drag.onDrop = { window, drop ->
        moveWindow(window, drop.place, drop.before, show = true)
        manager.touched(window)
      }
      drag.onMoreDrop = { side -> manager.buttonsLayout = manager.buttonsLayout.withMoreOn(side) }
      if (layout != ScreenLayout.WIDE) drag.panes = null
      drag.width = screenWidth
    }

    // Every shown window keeps its bar button from then on, however it was opened (⋯, a key, the
    // backend's show request): ToolWindowManagerImpl.showToolWindowImpl sets isShowStripeButton.
    LaunchedEffect(Unit) {
      snapshotFlow { windows.open.values.toList() }
        .collect { open ->
          manager.buttonsLayout = open.fold(manager.buttonsLayout) { saved, it -> saved.shown(it) }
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
      manager.maximized = null
      resize(window) { if (grow) it + step else it - step }
    }

    // Resize ▸ Maximize Tool Window: as ToolWindowPane.setMaximized, the side as large as the
    // editor's least size allows; the second time its size before.
    fun toggleMaximized(window: ToolWindow) {
      val before = manager.maximized?.takeIf { it.first == window.id }?.second?.div(IdeScale.factor)
      manager.maximized = null
      resize(window) { shown ->
        if (before == null) manager.maximized = window.id to shown * IdeScale.factor
        before ?: Float.MAX_VALUE
      }
    }

    fun removeFromSidebar(window: ToolWindow) {
      closeWindow(window)
      manager.buttonsLayout = manager.buttonsLayout.removedFromSidebar(window)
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
      manager.touched(window)
      when (layout) {
        ScreenLayout.PORTRAIT -> {
          manager.page = window.place.side.page()
          if (window.place.side == Side.BOTTOM) manager.showBottom = true
        }
        ScreenLayout.COMPACT -> manager.compactPage = window.place.side
        ScreenLayout.WIDE -> Unit
      }
    }

    // The next window that takes the focus leaves a closed soft keyboard closed.
    var keepsKeyboardClosed by remember { mutableStateOf(false) }
    fun focusByClick(id: String) {
      if (frame.inEditor) keyboardBeforeWindow = softKeyboard.isOpen
      keepsKeyboardClosed = !softKeyboard.isOpen
      focus.windowRequest = id
    }

    // A click on the window's own button: one that opens takes the focus too, as IntelliJ's button
    // does (activateToolWindow).
    fun buttonClick(clicked: ToolWindow) {
      barClick(clicked)
      if (windows.isOpen(clicked)) focusByClick(clicked.id)
    }

    // Told to the backend as JetBrains Client does (toolWindowModel.active): the window's id and,
    // for Project, its view's name; the other windows' tab names are not sent (null, as the trace's
    // Commit line).
    val activeContentName =
      if (focus.activeWindow == ToolWindow.PROJECT.id) state.projectViews.current?.name ?: "Project"
      else null
    LaunchedEffect(focus.activeWindow, activeContentName) {
      session.setActiveToolWindow(focus.activeWindow, activeContentName)
    }
    val bringToFront = LocalBringToFront.current
    suspend fun focusWindow(id: String) {
      // A window that just opened is composed only when the panes are laid out, after this started,
      // and Git's content, which the backend paints, comes later still.
      withTimeoutOrNull(FOCUS_WAIT_MS) {
        var frames = 0
        while (focus.windows[id]?.requestFocus() != true) {
          withFrameNanos {}
          // The soft keyboard closes with a focus that takes no text: it waits for the content.
          if (++frames == EMPTY_AFTER_FRAMES && !softKeyboard.isOpen) focus.emptyWindow = id
        }
        focus.emptyWindow = null
      }
      // It never came on screen.
      if (focus.activeWindow != id) focus.emptyWindow = null
      focus.windowFields.focusNext()
    }
    LaunchedEffect(focus.windowRequest) {
      val id = focus.windowRequest ?: return@LaunchedEffect
      val staysClosed = keepsKeyboardClosed
      keepsKeyboardClosed = false
      bringToFront()
      focusWindow(id)
      // A text field in the window opened it with the focus.
      if (staysClosed) softKeyboard.giveFocus(false, { focus.activeWindow == id }) {}
      focus.windowRequest = null
    }
    FocusRequestedEditor(frame, currentEditor)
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
    // For Search Everywhere's Actions tab. The window keeps its focus under the open popup.
    val resizeTarget =
      shown
        .firstOrNull { it.id == focus.activeWindow }
        // Upright a phone shows one window at a time: nothing to resize.
        ?.takeIf { layout != ScreenLayout.PORTRAIT }
    SideEffect {
      session.resizeActions =
        resizeTarget
          ?.let { resizeActions(current(it).place.side, manager.maximized?.first == it.id) }
          .orEmpty()
    }
    // HideAllToolWindowsAction: hides every open window; with none on screen, the ones it hid last
    // open again (`layoutToRestoreLater`, places and sizes too).
    // shortcut: kept while the project is on screen; IntelliJ also writes it to the workspace file.
    fun hideOrRestoreAll(): Boolean {
      if (shown.isEmpty()) {
        val hidden = hiddenLayout ?: return false
        hiddenLayout = null
        manager.buttonsLayout = hidden.buttonsLayout
        panes.weights = hidden.weights
        windows.open.clear()
        hidden.open.filter { it in buttons.all }.forEach(windows::open)
        return true
      }
      hiddenLayout =
        HiddenLayout(windows.open.values.toList(), manager.buttonsLayout, panes.weights)
      windows.open.values.toList().forEach(::closeWindow)
      focusEditor()
      return true
    }
    // Window | Layouts (ToolWindowManagerImpl.setLayout). On a phone the page in front stays, as
    // long as something is open on it.
    fun showActiveLayout() {
      val hadFocus = focus.activeWindow
      hiddenLayout = null
      manager.maximized = null
      manager.showWindows(
        ToolWindowDefaultLayoutManager.layoutFor(buttons.all, manager.buttonsLayout),
        state.toolWindowsState.toolWindows,
        windows,
        panes,
      )
      manager.leaveEmptyPage(windows)
      if (hadFocus != null && windows.open.values.none { it.id == hadFocus }) focusEditor()
    }
    val isLayoutRestored =
      manager.layoutRestoredFor != null && manager.layoutRestoredFor == state.project.projectId
    layoutActions.show = {
      if (isLayoutRestored) showActiveLayout() else manager.isLayoutWanted = true
    }
    LaunchedEffect(isLayoutRestored, manager.isLayoutWanted) {
      if (!isLayoutRestored || !manager.isLayoutWanted) return@LaunchedEffect
      manager.isLayoutWanted = false
      showActiveLayout()
    }
    layoutActions.current = {
      if (!isLayoutRestored) null
      else {
        val saved = manager.buttonsLayout
        val onScreen =
          savedLayout(
            windows,
            panes.weights,
            buttons,
            windowWeights =
              if (manager.rememberSizeForEachWindow) manager.windowWeights else emptyMap(),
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
          places = saved?.places.orEmpty() + manager.neverListed + onScreen.places,
          visible = onScreen.visible + manager.neverListed.keys,
          orders = saved?.orders.orEmpty() + onScreen.orders,
        )
      }
    }
    // The keys of IntelliJ's Window | Active Tool Window, each as its action class. False: disabled
    // now, so the key goes on to the focused view.
    fun runToolWindowAction(action: ToolWindowAction): Boolean {
      val active = buttons.all.firstOrNull { it.id == focus.activeWindow }
      // `lastActiveToolWindowId`: the first of the used windows that is available.
      val lastActive =
        active
          ?: manager.recent.firstNotNullOfOrNull { id -> buttons.all.firstOrNull { it.id == id } }
      when (action) {
        ToolWindowAction.HIDE_ACTIVE ->
          closeWindow(lastActive?.takeIf { it in shown } ?: return false)
        ToolWindowAction.HIDE_ALL -> return hideOrRestoreAll()
        ToolWindowAction.JUMP_TO_LAST -> {
          // Not one of the actions the terminal leaves to the window: F12 is the shell's.
          if (lastActive == null || focus.activeWindow == ToolWindow.TERMINAL.id) return false
          if (lastActive in shown) manager.touched(lastActive) else barClick(lastActive)
          focus.windowRequest = lastActive.id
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
    fun closeContent(): Boolean {
      val window = buttons.all.firstOrNull { it.id == focus.activeWindow }
      if (window == null) {
        val current = state.splitters.currentWindow
        session.closeEditor(current.selected ?: return false, current.id)
        shared.activeFrame?.let { it.editorRequests++ }
        return true
      }
      if (window == ToolWindow.TERMINAL) return false
      val debugTab = state.debug.selected.takeIf { window.id == DEBUG_WINDOW }
      val view = state.toolWindowsState.backendViews[window.id]
      fun tabCount(now: SessionState) =
        if (debugTab != null) now.debug.tabs.size
        else now.toolWindowsState.backendViews[window.id]?.closeable.orEmpty().size
      when {
        debugTab != null -> session.closeDebugTab(debugTab)
        view?.closeable?.getOrNull(view.selectedTab) == true ->
          session.closeBackendTabs(window.id, listOf(view.selectedTab), selected = null)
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
        if (left == 0) focusEditor() else if (left != null) focus.windowRequest = window.id
      }
      return true
    }
    // EditorsSplitters' ACTIVATE_EDITOR_ON_ESCAPE_HANDLER: Escape no view took.
    toolWindowKeys.focusEditor = {
      val takesFocus = focus.activeWindow != null || session.state.value.crumbBar != null
      if (takesFocus) focusEditor()
      takesFocus
    }
    // JetBrains Client's ActivateToolWindowAction, which runs on the frontend: the window that has
    // the focus hides and the focus goes back to the editor (hideToolWindow, moveFocus = true); any
    // other window opens, shows and takes the focus (activateToolWindow, autoFocusContents).
    toolWindowKeys.activate = activate@{ actionId ->
      if (actionId == EditorTabActions.CLOSE.id) return@activate closeContent()
      if (actionId == EditorTabActions.SHOW_HIDDEN.id) {
        val isOn = EditorTabActions.SHOW_HIDDEN.isOn(session.state.value)
        val current = session.state.value.splitters.currentId
        if (isOn) editorWindows.of(current).hiddenTabsOpen = true
        return@activate isOn
      }
      if (actionId == EditorTabActions.NEXT.id || actionId == EditorTabActions.PREVIOUS.id) {
        val id = focus.activeWindow
        val tabs = headerTabs[id]?.takeIf { it.names.size > 1 } ?: return@activate false
        tabs.selectNext(if (actionId == EditorTabActions.NEXT.id) 1 else -1)
        // The part with the focus may be gone with the old tab.
        focus.windowRequest = id
        return@activate true
      }
      val toolWindowAction = ToolWindowAction.of(actionId)
      if (toolWindowAction != null) return@activate runToolWindowAction(toolWindowAction)
      val window =
        buttons.all.firstOrNull { activateToolWindowActionId(it.id) == actionId }
          ?: return@activate false
      if (focus.activeWindow == window.id) {
        closeWindow(window)
        focus.activeWindow = null
        focusEditor()
      } else {
        if (window in shown) manager.touched(window) else barClick(window)
        focus.windowRequest = window.id
      }
      true
    }

    toolWindowKeys.menu = {
      toolWindowsMenu(
        buttons.all,
        state.toolWindowsState.toolWindows,
        session::chooseAction,
      )
    }
    switcher.stripeWindows = { buttons.byPlace.values.flatten() }
    switcher.openWindow = { window ->
      if (window in shown) manager.touched(window) else barClick(window)
      focus.windowRequest = window.id
    }
    switcher.hideWindow = { window -> if (window in shown) closeWindow(window) }

    // The backend builds the Structure tree only while the tool window shows. It hears of a hide
    // 30 s late: on a phone held upright a swipe to the editor and back would otherwise make the
    // phone's backend build the whole tree again.
    // When the backend serves Structure as Lux (structureIsLux) it builds that window instead, and
    // the native tree is not asked for.
    val structureLux = structureIsLux(state.toolWindowsState.toolWindows)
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
            it != ToolWindow.NOTIFICATIONS.id
        }
        .toSet()
    // Also after a request that changed nothing: hidden and shown again before the screen looked.
    // Not while the windows are still those of the project before: a false Hidden empties a window.
    val showsOtherProject =
      manager.layoutRestoredFor != null && manager.layoutRestoredFor != state.project.projectId
    LaunchedEffect(session, showsOtherProject, backendShown, session.handledShowRequest) {
      if (!showsOtherProject) session.setBackendToolWindowsShown(backendShown)
    }
    val badges = toolWindowBadges(session, state.debug.running)
    // The backend asks for a window to show, e.g. Run when a run starts (IntelliJ's "Activate tool
    // window"), or to hide, e.g. Build when its last tab closed. The window's own button does the
    // opening.
    // The request can come before the window has its button, so it waits for the button.
    LaunchedEffect(session, state.toolWindowsState.showRequest, buttons) {
      val request = state.toolWindowsState.showRequest ?: return@LaunchedEffect
      if (request.serial == session.handledShowRequest) return@LaunchedEffect
      val button = buttons.all.firstOrNull { it.id == request.windowId }
      // Hidden with its last tab, a window (Duplicates) loses its button at the same time.
      val withoutButton =
        windows.open.values.firstOrNull {
          button == null && !request.show && it.id == request.windowId
        }
      val window = button ?: withoutButton ?: return@LaunchedEffect
      session.handledShowRequest = request.serial
      if (request.show && window !in shown) barClick(window)
      if (request.focus) focus.windowRequest = window.id
      if (!request.show && windows.isOpen(window)) closeWindow(window)
      if (button == null) windows.forget(window.id)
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
      manager.page = Page.MIDDLE
      manager.showBottom = false
    }

    // Which terminal has the keyboard, for the keyboard bar under the tool window bar.
    val terminalFocus = remember { TerminalFocus() }
    fun onOpenedFromWindow() {
      onNavigated()
      focusEditor()
    }
    KeepEditorFocus(state, session, frame, currentEditor, softKeyboard, ::onNavigated)
    // Its line would stay behind the Debug window (D144). Elsewhere the focus stays, as in
    // IntelliJ.
    val isPortrait by rememberUpdatedState(layout == ScreenLayout.PORTRAIT)
    LaunchedEffect(session) {
      session.shownPoints.collect { if (isPortrait) session.focusEditor() }
    }
    // `XDebuggerSmartStepIntoHandler`: the call is chosen in the editor, which gets the keys. The
    // popup for calls without a place in the text takes them itself, but it needs the editor there.
    val choice = state.pausedTab?.pause?.smartStep
    val choiceNeedsEditor = choice != null && (choice.isInText || isPortrait)
    LaunchedEffect(session, choiceNeedsEditor) { if (choiceNeedsEditor) session.focusEditor() }
    KeepFocusInNewLayout(
      softKeyboard,
      focusedView = {
        val find = selectedHere?.let { currentEditor.places.of(it).find }
        focus.activeWindow?.let { FocusedWindow(it, focus.windowFields.focused) }
          ?: find?.focusedField
          ?: selectedHere
            .takeIf { frame.inEditor }
            // In the same frame, or Android closes the soft keyboard. Not when the user had closed
            // it: this opens it.
            ?.also { if (softKeyboard.isOpen) currentEditor.takesFocusOncePlaced = true }
      },
      hasFocus = { frame.inScreen && focus.windowFields.next == null },
    ) { view ->
      if (view is FocusedWindow) {
        val window = windows.open.values.firstOrNull { it.id == view.id }
        if (window != null) {
          focus.windowFields.next = view.field
          // Where one view shows at a time, it is the one that had the focus.
          return@KeepFocusInNewLayout switcher.openWindow(window)
        }
      }
      onNavigated()
      if (view is FindField) selectedHere?.let { currentEditor.places.of(it).find.focusAgain(view) }
      else frame.editorRequests++
    }
    val terminalSplits = session.terminalSplits
    // After a project switch the other project's windows stay until this one's layout is read.
    val hasOwnLayout =
      manager.layoutRestoredFor != null && manager.layoutRestoredFor == state.project.projectId
    val terminalTabs = rememberUpdatedState(state.terminalWindowTabs)
    LaunchedEffect(session, hasOwnLayout) {
      if (!hasOwnLayout) {
        // Also at the project's first opening. A reconnect keeps the layout and its focus.
        session.isComingToFront = true
        return@LaunchedEffect
      }
      // A restored Terminal gets its first tab some time later, unless someone goes to it before.
      val terminal = ToolWindow.TERMINAL.id
      snapshotFlow {
        terminalTabs.value.isNotEmpty() ||
          windows.open.values.none { it.id == terminal } ||
          focus.windowRequest == terminal ||
          focus.activeWindow == terminal
      }
        .first { it }
      // The restored windows are composed in the frame after.
      repeat(2) { withFrameNanos {} }
      session.isComingToFront = false
    }

    // Structure's folded rows, kept while the window hides and shows.
    var structureCollapsed by remember { mutableStateOf(emptySet<String>()) }
    // Null: Problems shows a tab the backend fills, or its tabs aren't there yet.
    val problemsView = state.toolWindowsState.backendViews[ToolWindow.PROBLEMS.id]
    val problemsTab = problemsView?.tabs?.getOrNull(problemsView.selectedTab)?.let(ProblemsTab::of)
    // The problem counter asked for the File tab, maybe before the window has its tabs.
    var wantsFileProblems by remember { mutableStateOf(false) }
    val fileProblems =
      problemsView?.tabs.orEmpty().indexOfFirst { ProblemsTab.of(it) == ProblemsTab.FILE }
    LaunchedEffect(wantsFileProblems, fileProblems, problemsTab) {
      if (!wantsFileProblems) return@LaunchedEffect
      // Its tabs come from the backend: until then the empty window has the focus.
      if (fileProblems < 0) return@LaunchedEffect focusByClick(ToolWindow.PROBLEMS.id)
      if (problemsTab != ProblemsTab.FILE)
        return@LaunchedEffect session.selectBackendTab(ToolWindow.PROBLEMS.id, fileProblems)
      // Only now: the focus would go with the tab from before.
      focusByClick(ToolWindow.PROBLEMS.id)
      wantsFileProblems = false
    }

    // The backend's word for another tab comes after the click or key that asked for it, and the
    // list with the focus goes with the old tab. Not by `windowRequest`: the key's own may just
    // end, and setting the same id again then starts nothing.
    LaunchedEffect(problemsTab) {
      if (session.lastFocused == FocusOwner.Window(ToolWindow.PROBLEMS.id))
        focusWindow(ToolWindow.PROBLEMS.id)
    }

    // ToggleContentUiTypeAction.hadSeveralContents: a window that ever had two tabs keeps the item.
    val hadSeveralTabs = remember { mutableSetOf<String>() }

    @Composable
    fun Window(window: ToolWindow, modifier: Modifier) {
      // Project's header picks the view: Project, Packages, Project Files, ….
      val views = state.projectViews.takeIf { window == ToolWindow.PROJECT && it.options.size > 1 }
      val ownFocus = remember(window.id) { FocusRequester() }
      val contentFocus =
        if (window == ToolWindow.TERMINAL) terminalSplits.active.focus else ownFocus
      DisposableEffect(window.id, contentFocus) {
        focus.windows[window.id] = contentFocus
        onDispose { if (focus.windows[window.id] === contentFocus) focus.windows.remove(window.id) }
      }
      DisposableEffect(window.id) {
        onDispose { focus.left(window.id) }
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
            !structureIsLux(state.toolWindowsState.toolWindows) &&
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
                onClose = { closed, selected ->
                  closed.forEach { session.closeDebugTab(sessions[it].id) }
                  selected?.let { session.selectDebugTab(sessions[it].id) }
                },
                pinned = sessions.map { it.pinned },
                onPin = { index, pinned -> session.pinDebugTab(sessions[index].id, pinned) },
              ) {
                session.selectDebugTab(sessions[it].id)
              }
            }
          window == ToolWindow.DOCUMENTATION -> documentationTab(session::closeDocumentationWindow)
          else ->
            state.toolWindowsState.backendViews[window.id]
              ?.takeIf {
                (it.panel != null || window == ToolWindow.PROBLEMS) && it.hasTabLabels()
              }
              ?.let { view ->
                HeaderTabList(
                  if (window == ToolWindow.PROBLEMS)
                    view.tabs.map { ProblemsTab.of(it)?.title ?: it }
                  else view.tabs,
                  view.selectedTab,
                  view.closeable,
                  onClose = { closed, selected ->
                    session.closeBackendTabs(window.id, closed, selected)
                  },
                  counts =
                    if (window == ToolWindow.PROBLEMS) problemCounts(state, view.tabs)
                    else emptyList(),
                  pinned = view.pinned,
                  onPin = { index, pinned -> session.pinBackendTab(window.id, index, pinned) },
                ) {
                  session.selectBackendTab(window.id, it)
                }
              }
        }
      val tabCount = tabs?.names?.size ?: 0
      val ownTabs =
        if (window == ToolWindow.TERMINAL)
          terminalSplits.active.let { cell ->
            val terminals = cell.tabs(state.terminalWindowTabs)
            HeaderTabList(
              terminals.map { it.title },
              terminals.indexOf(cell.tabsState.selected(terminals)),
            ) {
              cell.tabsState.selectedId = terminals[it].id
            }
          }
        else tabs
      SideEffect {
        if (ownTabs == null) headerTabs -= window.id else headerTabs[window.id] = ownTabs
        headerTabCounts[window.id] = ownTabs?.names?.size ?: 0
      }
      if (tabCount > 1) hadSeveralTabs += window.id
      val grouped = manager.buttonsLayout.groupsTabs(window.id)
      val closeAll =
        // shortcut: the terminals of the active split cell only, as Close All Tabs of a tab does.
        if (window == ToolWindow.TERMINAL)
          terminalSplits.active.tabs(state.terminalWindowTabs).let { terminals ->
            closeAllTabsItem(
              HeaderTabList(
                terminals.map { it.title },
                selected = 0,
                terminals.map { true },
                onClose = { _, _ -> session.closeTerminals(terminals.map { it.id }) },
              ) {},
            )
          }
        else closeAllTabsItem(tabs)
      // IntelliJ's group for every window (`createPopupGroup`): ends the gear menu and a tab's
      // menu, but not a Terminal tab's.
      val windowGroup =
        windowMenu(
          window.place,
          manager.maximized?.first == window.id,
          onMove = { place -> moveWindow(window, place) },
          onStretch = { grow -> stretch(window, grow) },
          onMaximize = { toggleMaximized(window) },
          onRemove = { removeFromSidebar(window) },
          grouped = grouped.takeIf { window.id in hadSeveralTabs },
          onGroup = { manager.buttonsLayout = manager.buttonsLayout.groupingTabs(window, it) },
          closeAll = closeAll,
        )
      val helpRows = windowHelpRows(window.id, session::openWebPage)
      // ToolWindowImpl's gear group: the window's own actions, then IntelliJ's for every window.
      // They end a tab's menu too (`ToolWindowContentUi.showContextMenu`).
      val speedSearches = remember(window.id) { mutableStateListOf<TreeSpeedSearch>() }
      val gearRows =
        when (window) {
          ToolWindow.DOCUMENTATION ->
            documentationGearMenu(
              state.documentationOptions,
              session::setDocumentationOptions,
              adjustFontSize = { at ->
                session.changeDocumentationWindow { it.withSlider(at) }
              },
            )
          ToolWindow.TERMINAL ->
            terminalGearMenu {
              // TerminalUtil.TERMINAL_CONFIGURABLE_ID
              session.openSettingsWindow(SettingsOpen("terminal"))
            }
          ToolWindow.NOTIFICATIONS -> notificationsGearMenu(session.notifications)
          ToolWindow.PROJECT ->
            projectGearMenu(state, session::setProjectBehavior, session::setPreviewTab)
          else -> emptyList()
        } +
          state.toolWindowsState.backendViews[window.id]
            ?.header
            ?.get(HeaderActions.GEAR)
            ?.takeIf { it.isNotEmpty() }
            ?.plus(MenuSeparator)
            .orEmpty() +
          speedSearchRow(speedSearches) +
          windowGroup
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
                state.toolWindowsState.backendViews[window.id]?.let {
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
                  grouped,
                )
              }
            } else
            // Project's drop-down is its title.
            tabs
                ?.takeIf { window != ToolWindow.PROJECT || !grouped }
                ?.let {
                  { isActive, _ ->
                    // A window's only tab has no Close All.
                    val rows = if (tabCount > 1) gearRows else gearRows.filter { it !== closeAll }
                    HeaderTabs(it, isActive, grouped, rows, helpRows) { barClick(window) }
                  }
                },
          actions = headerActions(window, state, session),
          onHeaderPress = {
            if (cell == null) focus.windowRequest = window.id else terminalSplits.activate(cell)
          },
          windowActive = cell != null && focus.activeWindow == window.id,
          alwaysShowsButtons = frame.fingerPress || state.toolWindowsState.alwaysShowsHeaderIcons,
          options =
            when {
              !hasButtons -> emptyList()
              // `CLEANED_TOOL_WINDOW_CONTEXT_MENUS`: Hide is in the ⋮, not in a tab's menu.
              window == ToolWindow.TERMINAL ->
                gearRows + MenuSeparator + hideWindowItem { barClick(window) }
              else -> gearRows + helpRows
            },
          titleButtons =
            if (window == ToolWindow.DOCUMENTATION)
              historyItems(state.documentationWindow, session::changeDocumentationWindow)
            else
              state.toolWindowsState.backendViews[window.id]
                ?.header
                ?.get(HeaderActions.TITLE)
                .orEmpty(),
          toolbarButtons =
            state.toolWindowsState.backendViews[window.id]
              ?.header
              ?.get(HeaderActions.TOOLBAR)
              .orEmpty(),
          // The window is on screen, so its stripe button's tap hides it (and on a phone held
          // upright, the last one of a side page goes back to the editor).
          onHide = { barClick(window) }.takeIf { hasButtons },
        ) {
          val scroll = scrollOf(window)
          if (focus.emptyWindow == window.id) EmptyWindowFocus()
          // The focus goes to the content, the tree or the shell, not to the header's buttons.
          Box(
            Modifier.fillMaxSize()
              .focusRequester(cell?.focus ?: contentFocus)
              .onGloballyPositioned {
                scroll.bounds = it.boundsInRoot()
              },
          ) {
            if (cell != null)
              TerminalToolWindow(state, session, terminalFocus, terminalSplits, cell)
            else
              CompositionLocalProvider(
                LocalWindowFields provides focus.windowFields,
                LocalTreeSpeedSearches provides speedSearches,
                LocalLeaveToolWindow provides { toolWindowKeys.focusEditor() },
              ) {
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
                  tabDrag = tabDrag,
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
            if (it.hasFocus) {
              focus.activeWindow = window.id
              // ToolWindowManagerImpl.updateToolWindow: the focus makes it the last one used.
              manager.touched(window)
            } else focus.left(window.id)
          }
          .pointerInput(window.id) {
            // A touch anywhere in the pane makes it the most recently used; never consumed.
            awaitEachGesture {
              awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
              manager.touched(window)
            }
          }
      if (window == ToolWindow.TERMINAL) {
        SplitTreeView(
          terminalSplits.root,
          terminalSplits::moveDivider,
          terminalCellGap(),
          windowModifier,
        ) { cell, cellModifier ->
          Panel(cell, cellModifier.takesTerminal(tabDrag, cell))
        }
        // Else a project whose Terminal is closed gets a shell from the other project's open one.
        if (hasOwnLayout)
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
              Side.LEFT -> panes.weights.leftSplit
              Side.RIGHT -> panes.weights.rightSplit
              Side.BOTTOM -> panes.weights.bottomSplit
            },
          onProportion = {
            panes.weights =
              when (side) {
                Side.LEFT -> panes.weights.copy(leftSplit = it)
                Side.RIGHT -> panes.weights.copy(rightSplit = it)
                Side.BOTTOM -> panes.weights.copy(bottomSplit = it)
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

    // ProblemsView.toggleCurrentFileProblems: hides the window only when its File tab shows.
    shared.showProblems = {
      val isShown = ToolWindow.PROBLEMS in shownNow
      val showsFile = problemsTab == ProblemsTab.FILE
      if (!isShown || !showsFile) wantsFileProblems = true
      if (!isShown || showsFile) barClick(ToolWindow.PROBLEMS)
    }
    switcher.fileChosen = {
      onNavigated()
      shared.activeFrame?.let { focusScope.launch { it.focusChosenEditor(softKeyboard) } }
    }

    @Composable
    fun Editor(modifier: Modifier) =
      EditorIsland(
        state.splitters.root,
        state,
        session,
        editorWindows,
        tabDrag,
        isPhoneWidth = phoneWidth,
        breadcrumbsFooter = layout == ScreenLayout.PORTRAIT,
        stripsScroll = phoneWidth || layout == ScreenLayout.COMPACT,
        onToggleProblems = shared.showProblems,
        modifier.onFocusChanged {
          frame.inEditor = it.hasFocus
          if (it.hasFocus) keyboardBeforeWindow = null
        },
        terminalFocus,
        selectIn,
      )

    val connectionOpen = remember { mutableStateOf(false) }
    ReverseForwardingQuestions(session, state.connectionWidget?.name) {
      connectionOpen.value = false
    }
    PasswordAccessQuestions(session) { connectionOpen.value = false }
    Column(Modifier.fillMaxSize()) {
      MainToolbar(
        state.project.projectName,
        state.project.projectWidget,
        windowInfo.isWindowFocused,
        disconnected = state.connectionState.disconnected,
        connection = state.connectionWidget,
        // Beside the project and the run widget there is no room for the text.
        connectionNarrow = layout == ScreenLayout.PORTRAIT,
        connectionOpen = connectionOpen,
        connectionDetails = {
          val details by session.connectionDetails.collectAsState()
          details?.let {
            ConnectionDetailsPopup(
              it,
              state.connectionState.disconnected,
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
        git = state.project.git,
        gitMenus = session.gitMenus,
        settings = { settingsEntryPointMenu(state.mainMenu, session::chooseAction) },
        onProjectIconCenter = { gradientCenter = it },
        islandsStart =
          if (layout == ScreenLayout.PORTRAIT) Islands.islandGap else Islands.stripeThickness,
        back =
          if (editorCovered)
            ToolbarBack(pointsRight = manager.page == Page.LEFT, onClick = ::backToEditor)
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
        file = filenameWidget(state, session, ::onOpenedFromWindow),
        mainMenu = if (mainMenuButton) mainMenu else null,
        mainMenuOpen = mainMenuOpen,
        onMainMenuOpen = openMainMenu,
      )
      PanelLine(vertical = false)
      if (layout == ScreenLayout.WIDE && state.project.openProjects.size > 1)
        ProjectTabs(
          state.project.openProjects,
          state.project.shownProject,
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
      val underEditor =
        Modifier.blankUnderDock(
          state.scheme?.let { Color(it.background) } ?: Islands.windowBackground,
          above = 1.dp,
        )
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
            current = manager.page,
            // A side page shows when it has windows open or to open again.
            neighbour = { step ->
              when (manager.page) {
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
              manager.page = target
            },
            // A sideways swipe scrolls the page's content (the editor's text, its tab row or a
            // tool window's tree, SidewaysScroll.canScroll) unless it is already at that edge.
            canSlide = { down, dragX ->
              !tabDrag.isHeld &&
                !when (manager.page) {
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
            alwaysRounded = twoIslands(manager.page),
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
            PanelLine(vertical = false, underEditor)
            ToolWindowBar(
              buttons,
              shown,
              ::buttonClick,
              vertical = false,
              windowInfo.isWindowFocused,
              underEditor.fillMaxWidth(),
              active = focus.activeWindow,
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
              ::buttonClick,
              vertical = true,
              windowInfo.isWindowFocused,
              Modifier.fillMaxHeight(),
              top = listOf(Place.LEFT_TOP, Place.LEFT_BOTTOM),
              foot = listOf(Place.BOTTOM_LEFT),
              active = focus.activeWindow,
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
              ::buttonClick,
              vertical = true,
              windowInfo.isWindowFocused,
              Modifier.fillMaxHeight(),
              top = listOf(Place.RIGHT_TOP, Place.RIGHT_BOTTOM),
              foot = listOf(Place.BOTTOM_RIGHT),
              mirrored = true,
              active = focus.activeWindow,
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
              ::buttonClick,
              vertical = true,
              windowInfo.isWindowFocused,
              Modifier.fillMaxHeight(),
              active = focus.activeWindow,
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
        val editor = state.keyBarEditor(frame.inEditor)
        when {
          terminal != null -> TerminalKeyBar(terminal)
          editor != null -> {
            LaunchedEffect(editor.path) { session.askUndo() }
            EditorKeyBar(
              editor.canUndo,
              editor.canRedo,
              session::undo,
              session::redo,
              underEditor,
            )
          }
        }
      }
      // IntelliJ's status bar: breadcrumbs, the info text or the newest task, the backend's
      // widgets.
      if (!(keyboardDocked && layout == ScreenLayout.PORTRAIT))
        StatusBar(
          withOwnFile(state, dock = null),
          session,
          info = frame.notice ?: state.connectionState.failure.orEmpty(),
          infoIsError = frame.notice == null && state.connectionState.failure != null,
          infoIsNotice = frame.notice != null,
          narrow = layout == ScreenLayout.PORTRAIT,
          windowFocused = windowInfo.isWindowFocused,
          modifier = underEditor.endsLinePopups(),
        )
    }
    SystemShortcutsNotice(session)
    val typesOnScreenKeyboard =
      frame.inEditor && WindowInsets.ime.getBottom(LocalDensity.current) > 0
    NotificationBalloons(
      session,
      balloonArea,
      isNarrow = phoneWidth,
      caretRow = {
        selectedHere
          ?.takeIf { typesOnScreenKeyboard }
          ?.let(currentEditor.places::of)
          ?.let { place ->
            place.caretRow?.let { (place.top + it.start)..(place.top + it.endInclusive) }
          }
      },
    )
    IdeScaleIndicator()
    ToolWindowDragOverlay(drag)
    EditorTabDragOverlay(tabDrag)
    FrameOverlays(
      shownHere,
      session,
      frame,
      shared,
      screenHeight = maxHeight,
      toolWindows = focus,
      ::onNavigated,
    )
  }
}

/** What stands over a window with editors: its share of the backend's and the client's popups. */
@Composable
internal fun FrameOverlays(
  /** [PopupOwners.shownIn] of the window. */
  state: SessionState,
  session: ClientSession,
  frame: EditorFrame,
  shared: SharedByFrames,
  screenHeight: Dp,
  toolWindows: ToolWindowsFocus? = null,
  onNavigated: () -> Unit,
) {
  FocusAfterPopup(state, frame, shared, toolWindows)
  // The backend's dialogs (Rename, New, Delete, …): windows of their own (docs/lux-protocol.md).
  // Here, over the screen, because a focusable popup with no dialog is drawn in the window on
  // Android (issue 453).
  // The topmost open dialog draws the popups and menus ([topmostDialog]).
  val popupOwner = topmostDialog(state)
  LuxDialogs(state, session) {
    if (popupOwner == PopupOwner.LUX_DIALOG)
      BackendOverlays(state, session, Modifier.overWindow(), frame.dock)
  }
  if (popupOwner == null) BackendOverlays(state, session, Modifier.fillMaxSize(), frame.dock)
  ScreenPopups(
    state,
    session,
    shared,
    frame,
    screenHeight,
    onNavigated,
  )
}

/** The questions and dialogs of the client's own that stand over the whole window. */
@Composable
internal fun ScreenDialogs(
  state: SessionState,
  session: ClientSession,
  windowKeys: WindowKeys,
  dock: Int?,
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
  if (state.breakpoints.breakpointsDialog.open) BreakpointsDialog(state, session, windowKeys)
  state.debug.evaluateDialog?.let { EvaluateDialog(it, state, session, windowKeys) }
  state.project.projectClosing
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
  state.debug.valueWindows.forEach { window ->
    key(window) {
      when (window) {
        is ViewedText -> ViewTextDialog(window, state, session, windowKeys)
        is InspectedValue -> InspectDialog(window, state, session, windowKeys)
      }
    }
  }
  state.debug.objectToMark?.let { MarkObjectDialog(it.name, session::answerMark) }
  state.debug.valueError?.let {
    ErrorDialog(it.message, session::closeDebugValueError, it.title)
  }
  state.cannotFindFile?.let { url ->
    key(url) { CannotFindFileDialog(url, session::closeCannotFindFile) }
  }
  if (state.filesToDownload.isNotEmpty())
    LocalDownloadChooser.current(
      state.filesToDownload.map { it.name },
      session::downloadTo,
      session::cancelDownload,
    )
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
    key(open) {
      SettingsWindow(
        state,
        session,
        open,
        onClose = session::settingsWindowClosed,
        dock = dock,
      )
    }
  }
}

/**
 * The popups the client draws itself: File Structure, the Switcher and Recent Files, Quick Switch
 * Scheme, Find in Files and Search Everywhere. [onNavigated] shows the editor when one of them
 * opened a file.
 */
@Composable
private fun ScreenPopups(
  state: SessionState,
  session: ClientSession,
  shared: SharedByFrames,
  frame: EditorFrame,
  screenHeight: Dp,
  onNavigated: () -> Unit,
) {
  val switcher = shared.switcher
  fun isHere(host: Any) = shared.popups.isIn(frame.dock, host)
  // Search Everywhere's earlier searches, per tab, for as long as this screen lives.
  val searchHistories = remember { mutableMapOf<SearchTab, SearchHistory>() }
  val softKeyboard = rememberSoftKeyboard()
  val focusScope = rememberCoroutineScope()
  state.fileStructure?.let { fileStructure ->
    Box(Modifier.fillMaxSize()) {
      FileStructurePopup(
        fileStructure,
        fileName = state.selectedEditor?.substringAfterLast('/').orEmpty(),
        change = session::onFileStructure,
        onNavigate = {
          session.navigateFromFileStructure(it)
          onNavigated()
          focusScope.launch { frame.focusChosenEditor(softKeyboard) }
        },
        onClose = session::closeFileStructure,
      )
    }
  }
  val switcherIsWindow = LocalPopupHost.current.framesPopups
  if (isHere(switcher.host))
    Box(Modifier.fillMaxSize()) { SwitcherPopup(switcher.host, state.recentFiles) }
  state.scheme
    ?.takeIf { isHere(switcher.locations) }
    ?.let { scheme ->
      Box(Modifier.fillMaxSize()) {
        RecentLocationsPopup(switcher.locations, scheme, { fileIconPath(state, it) }) {
          frame.fingerPress && !switcherIsWindow
        }
      }
    }
  if (isHere(shared.quickSwitch))
    Box(Modifier.fillMaxSize()) { QuickSwitchSchemePopup(shared.quickSwitch) }
  if (isHere(shared.layoutActions)) ToolWindowLayoutDialogs(shared.layoutActions)
  state.findInFiles?.let { opened ->
    FindInFilesPopup(
      opened,
      session,
      state.scheme,
      top = Islands.toolbarHeight + Islands.islandGap,
      screenHeight = screenHeight,
      findBar = {
        state.selectedEditor
          ?.let { shared.editorWindows.of(state.splitters.currentId).places.of(it).find }
          ?.takeIf { it.open }
      },
      onChosen = onNavigated,
    )
  }
  val search = session.searchEverywhere
  if (state.search != null && search != null) {
    SearchEverywherePopup(
      state.search,
      search,
      // Under the main toolbar, which the popup must not cover on a phone.
      top = Islands.toolbarHeight + Islands.islandGap,
      maxHeight = screenHeight * 0.6f,
      onChosen = onNavigated,
      history = searchHistories.getOrPut(state.search.tab) { SearchHistory(size = 50) },
    )
  }
}

/**
 * Over everything: the backend's BeControl popups (New ▸ File's name) and its own menu (a right
 * click in the Git log). [modifier] makes them fill the window, whose top left their places count
 * from: the screen's, or [overWindow] in a dialog.
 */
@Composable
internal fun BackendOverlays(
  state: SessionState,
  session: ClientSession,
  modifier: Modifier,
  /** The window's [EditorFrame.dock]. */
  dock: Int? = null,
) {
  val popups = state.backendPopups.filterNot { it.atCaret }
  val menu = state.contextMenu?.takeIf { it.sentByBackend }
  BackendPopups(
    popups,
    session,
    modifier,
    state.embeddedEditors,
    state.scheme,
  ) // no box around it, see PopupLayer
  BackendBalloons(session, dock, modifier)
  BackendHints(session, dock, modifier)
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
internal fun PanelLine(vertical: Boolean, modifier: Modifier = Modifier) {
  if (Islands.panelLine == 0.dp) return
  val width = Islands.panelLineWidth()
  Box(
    (if (vertical) modifier.fillMaxHeight().width(width) else modifier.fillMaxWidth().height(width))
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
    listOfNotNull(
      // `NewElementAction.update`: greyed without a selected row.
      HeaderAction(
        "expui/general/add.svg",
        IdeateBundle.message("project.view.new.element"),
        enabled = state.tree.selectedRows.isNotEmpty(),
        opensPopup = true,
        dividerAfter = true,
        onClick = session::newProjectElement,
      ),
      // `ProjectViewImpl.isSelectOpenedFileEnabled`
      HeaderAction("expui/general/locate.svg", "Select Opened File") {
          session.selectOpenedFile()
        }
        .takeIf {
          ProjectBehavior.ALWAYS_SELECT_OPENED_FILE !in state.projectViews.projectBehavior
        },
      HeaderAction("expui/general/expandAll.svg", "Expand Selected") { session.expandSelected() },
      HeaderAction("expui/general/collapseAll.svg", IdeateBundle.message("tree.collapse.all")) {
        session.collapseProjectTree()
      },
    )
  else emptyList()

/**
 * Project's own rows of ⋮, IntelliJ's group `ProjectView.ToolWindow.SecondaryActions`. Behavior's
 * actions run in the client, Appearance's and Sort By's in the backend (`ProjectViewImpl.Action`).
 */
internal fun projectGearMenu(
  state: SessionState,
  setBehavior: (ProjectBehavior, on: Boolean) -> Unit,
  setPreviewTab: (on: Boolean) -> Unit,
): List<MenuEntry> {
  val opensPreviews = state.splitters.options.opensPreviews
  val previewRow =
    MenuItem(
      IdeateBundle.message("project.view.enable.preview.tab"),
      checked = opensPreviews,
    ) {
      setPreviewTab(!opensPreviews)
    }
  val behaviorRows =
    ProjectBehavior.entries.map { behavior ->
      val on = behavior in state.projectViews.projectBehavior
      MenuItem(behavior.label(), checked = on) { setBehavior(behavior, !on) }
    }
  return listOf(
    SubMenu(IdeateBundle.message("project.view.behavior"), listOf(previewRow) + behaviorRows),
  ) + state.projectViews.projectViewGroups + MenuSeparator
}

private fun ProjectBehavior.label() =
  when (this) {
    ProjectBehavior.OPEN_FILES_WITH_SINGLE_CLICK ->
      IdeateBundle.message("project.view.open.files.with.single.click")
    ProjectBehavior.OPEN_DIRECTORIES_WITH_SINGLE_CLICK ->
      IdeateBundle.message("project.view.open.directories.with.single.click")
    ProjectBehavior.ALWAYS_SELECT_OPENED_FILE ->
      IdeateBundle.message("project.view.always.select.opened.file")
  }

/**
 * `SpeedSearchAction` in a tool window's ⋮, for the first of its trees that is searched by typing.
 */
internal fun speedSearchRow(searches: List<TreeSpeedSearch>): List<MenuEntry> {
  val search = searches.firstOrNull() ?: return emptyList()
  val shortcut = SwitcherHost.shortcutText("Find").orEmpty()
  return listOf(
    MenuItem(
      IdeateBundle.message("speed.search"),
      shortcut = shortcut + IdeateBundle.message("speed.search.any.symbol"),
      enabled = search.text == null,
      onClick = search::open,
    ),
    MenuSeparator,
  )
}

private const val PROJECT_PANE = "ProjectPane"

/**
 * Project's rows dropped on another one are moved or copied by the backend. Files dropped on an
 * editor window open there (`FileDropManager.openFiles`). Outside all of Ideate's windows they are
 * downloaded.
 *
 * shortcut: not on an editor window in another window of the system, add it with
 * `EditorTabDrag.toScreen` when it is asked for.
 */
@Composable
private fun projectRowDrops(
  session: ClientSession,
  tabDrag: EditorTabDrag,
  onOpened: () -> Unit,
): TreeRowDrops {
  val currentOnOpened by rememberUpdatedState(onOpened)
  return remember(session, tabDrag) {
    TreeRowDrops(
      onRow = { rows, target, copy -> session.dropRows(rows.map { it.id }, target.id, copy) },
      outside = { rows, position ->
        val files = rows.filter { !it.isDirectory && it.path != null }
        val window = tabDrag.windowAt(position)
        if (window != null && files.isNotEmpty()) {
          session.openNodes(files, inRightSplit = false, window)
          currentOnOpened()
        } else if (!tabDrag.isOverAWindow(position)) session.downloadRows(rows.map { it.id })
      },
      onFiles = { files, target -> session.dropFiles(files, target.id) },
    )
  }
}

@Composable
private fun ToolWindowContent(
  window: ToolWindow,
  state: SessionState,
  session: ClientSession,
  scroll: SidewaysScroll,
  onNavigated: () -> Unit,
  structureCollapsed: Set<String>,
  onStructureCollapsedChange: (Set<String>) -> Unit,
  /** Null: Problems shows a tab the backend fills. */
  problemsTab: ProblemsTab?,
  structureTab: String,
  portrait: Boolean,
  docked: Boolean,
  tabDrag: EditorTabDrag,
) {
  // The trees' functions hold these and not the state, which is another one for each typed letter.
  val opensFilesWithClick =
    ProjectBehavior.OPEN_FILES_WITH_SINGLE_CLICK in state.projectViews.projectBehavior
  val opensPreviews = state.splitters.options.opensPreviews
  val togglesOnClick =
    ProjectBehavior.OPEN_DIRECTORIES_WITH_SINGLE_CLICK in state.projectViews.projectBehavior
  val contextMenu = state.contextMenu
  val scheme = state.scheme
  val navigated by rememberUpdatedState(onNavigated)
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
        scroll = scroll,
      )
    // Packages, Scopes: rows the backend draws (a BeTreeGrid); it opens what is double-tapped.
    window == ToolWindow.PROJECT &&
      state.projectViews.current.let { it != null && it.paneId != PROJECT_PANE } ->
      ProjectTreeView(
        tree = state.projectViews.tree,
        onToggle = { session.paneToggle(it.id) },
        onSelect = { session.paneSelect(it.id) },
        // On a phone held upright the tree covers the editor.
        onClick = {
          if (portrait && opensFilesWithClick && !it.hasChildren) navigated()
        },
        toggleOnClick = togglesOnClick,
        onOpen = { node ->
          session.paneOpen(node.id)
          if (!node.hasChildren) navigated()
        },
        modifier = Modifier.fillMaxSize(),
        scroll = scroll,
        speedSearch = remember { TreeSpeedSearch() },
      )
    window == ToolWindow.PROJECT ->
      ProjectTreeView(
        tree = state.tree,
        onToggle = { session.toggle(it.id) },
        onSelect = { session.select(it.id) },
        onSelectRows = session::selectRows,
        picksRows = true,
        // On a phone held upright the tree covers the editor.
        onClick = {
          if (
            portrait && (opensFilesWithClick || opensPreviews) && !it.isDirectory && it.path != null
          )
            navigated()
        },
        toggleOnClick = togglesOnClick,
        // Opening a file also slides back to the editor on a phone held upright.
        onOpen = { node ->
          node.path
            ?.takeIf { !node.isDirectory }
            ?.let { path ->
              session.openNode(node.id, path)
              navigated()
            }
        },
        onOpenFiles = { files, inRightSplit ->
          session.openNodes(files, inRightSplit)
          navigated()
        },
        rowDrops =
          if (state.projectViews.projectRowsDrag)
            projectRowDrops(session, tabDrag, onOpened = { navigated() })
          else null,
        // shortcut: not a library's file, as for the right split ([ClientSession.openNode]).
        onOpenInNewWindow = { node ->
          node.path?.takeIf { "!/" !in it }?.let(session::openInNewWindow)
        },
        modifier =
          Modifier.fillMaxSize().onFocusChanged {
            if (it.hasFocus) session.paneFocused(FocusedPane.PROJECT)
          },
        scroll = scroll,
        speedSearch = remember { TreeSpeedSearch() },
        onMenu = { session.projectMenu(it?.id) },
        menuEntries = { contextMenu?.entries },
        menuTakesFocus = true,
        // The scheme's FILESTATUS_<id> colour, e.g. FILESTATUS_IDEA_FILESTATUS_IGNORED D69A6B.
        fileStatusColor = { status -> scheme?.color("FILESTATUS_$status")?.let(::Color) },
      )
    window == ToolWindow.STRUCTURE && !structureIsLux(state.toolWindowsState.toolWindows) ->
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
    window == ToolWindow.PROBLEMS && problemsTab != null ->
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
  val view = state.toolWindowsState.backendViews[window.id]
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
      speedSearch = remember { TreeSpeedSearch() },
    )
  }
}

/** The system's menu bar (macOS), a function of its own so that only it follows [menus]. */
@Composable
internal fun SystemMainMenu(
  bar: @Composable (List<MenuEntry>, () -> Unit, () -> Unit) -> Unit,
  menus: () -> List<MenuEntry>,
  session: ClientSession,
) = bar(menus(), session::refreshMainMenu, session::showSettings)

/** `EditorsSplitters`: the editor area's windows on one island, a line between them. */
@Composable
internal fun EditorIsland(
  tree: SplitTree<Int>,
  state: SessionState,
  session: ClientSession,
  editorWindows: EditorWindowStates,
  tabDrag: EditorTabDrag,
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
  // A phone with the soft keyboard open has no room for two: only the current window is seen.
  val density = LocalDensity.current
  val ime = WindowInsets.ime
  val keyboardOpen by remember(density, ime) { derivedStateOf { ime.getBottom(density) > 0 } }
  var height by remember { mutableStateOf(0.dp) }
  val only =
    state.splitters.currentId.takeIf {
      isPhoneWidth && keyboardOpen && height < TWO_EDITORS_HEIGHT
    }
  tabDrag.splitters = state.splitters
  tabDrag.shown = only?.let(::listOf) ?: tree.parts()
  SideEffect {
    editorWindows.only = only
    val length = { split: SplitTree.Split<Int> ->
      val bounds = split.parts().map { editorWindows.of(it).bounds }
      val pixels =
        if (split.stacked || isPhoneWidth) bounds.maxOf { it.bottom } - bounds.minOf { it.top }
        else bounds.maxOf { it.right } - bounds.minOf { it.left }
      with(density) { pixels.toDp().value }
    }
    tree.parts().forEach { session.splitLengths[it] = length }
  }
  SplitTreeView(
    tree,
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
    val areAbove = state.splitters.options.placement == TabPlacement.TOP
    windowState.view {
      CompositionLocalProvider(
        LocalPopupOwners provides editorWindows.popups,
        LocalTabsAreAbove provides areAbove,
      ) {
        EditorWindowView(
          state.splitters.window(id),
          windowState,
          tabDrag,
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
}

/** The least height of the editor area in which a phone shows two windows above the keyboard. */
private val TWO_EDITORS_HEIGHT = 300.dp

/**
 * Calls [onPress] for a press outside the tabs, or for a finger's tap or long press there, before
 * the view under it gets it. [tabs] is their height, at the top or [areTabsBelow]. Consumes
 * nothing: a finger that scrolls a window doesn't make it current.
 */
private fun Modifier.onPressBeside(tabs: () -> Dp, areTabsBelow: Boolean, onPress: () -> Unit) =
  pointerInput(tabs, areTabsBelow, onPress) {
    awaitEachGesture {
      // Any mouse button, as EditorImpl.mousePressed; `awaitFirstDown` waits for the left one.
      val down =
        awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull {
          it.changedToDownIgnoreConsumed()
        } ?: return@awaitEachGesture
      val fromTabsEdge = if (areTabsBelow) size.height - down.position.y else down.position.y
      if (fromTabsEdge < tabs().toPx()) return@awaitEachGesture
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
  tabDrag: EditorTabDrag,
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
  val placement = state.splitters.options.placement
  val hasTabs = window.paths.isNotEmpty() && placement != TabPlacement.NONE
  val areTabsBelow = placement == TabPlacement.BOTTOM
  val rowsHeight =
    remember(tabDrag, window.id, hasTabs) {
      { if (!hasTabs) 0.dp else Islands.tabRowsHeight(tabDrag.rowsOf(window.id)) }
    }
  Column(
    modifier
      .onGloballyPositioned { windowState.placed(it.boundsInRoot()) }
      .onFocusChanged {
        // The current window has the focus because the app gave it: told to the session, that would
        // undo a change it made meanwhile, e.g. a tab dropped into another window.
        if (it.hasFocus && !focused && !isCurrent) select()
        focused = it.hasFocus
        windowState.hasFocus = it.hasFocus
      }
      .onPressBeside(rowsHeight, areTabsBelow, select),
  ) {
    // Compose keeps a focus in each window of the system, IntelliJ has one for all.
    val isActive = focused && isCurrent
    val options = state.splitters.options
    val titles = state.tabTitles()
    val tabs =
      window.paths
        .filter { hasTabs }
        .mapNotNull { path ->
          state.editorIn(window.id, path)?.let {
            ShownTab(
              path,
              it.name,
              titles[path] ?: it.name,
              if (options.showsFileIcon) fileIconPath(state, path) else null,
              if (options.showsTooltip && it.title == null)
                fileTooltipText(path, path == window.preview)
              else null,
              it.tabColors.nameKey?.let { key -> state.scheme?.color(key) }?.let(::Color),
              scopeColor(it.tabColors.backgroundName, it.tabColors.background),
            )
          }
        }
    val strip: @Composable () -> Unit = {
      EditorTabs(
        window,
        // The same list while nothing in it changed, so that a typed letter doesn't compose the
        // tabs.
        remember(tabs) { tabs },
        window.selected?.let { state.previewOf(EditorTab(window.id, it)) },
        rememberUpdatedState(state),
        session,
        windowState,
        tabDrag,
        options.closeButton,
        options.separatesPinned,
        options.squeezes,
        areTabsBelow,
        isActive,
        isPhoneWidth,
      )
    }
    if (!areTabsBelow) strip()
    // JBEditorTabsBorder in the new UI: a line under the tab row in
    // EditorTabs.underTabsBorderColor. While pinned lines start right under it, it has their color
    // (user request, D143) and keeps its place, so the text doesn't move.
    var stickyShown by remember { mutableStateOf(false) }
    val scheme = state.scheme
    val stripAbove = selected != null && state.stripsIn(window.id, selected.path).any { it.top }
    if (!areTabsBelow && hasTabs)
      EditorBorder(
        if (stickyShown && !stripAbove && scheme != null) scheme.stickyLinesBackground
        else Islands.underTabsBorder,
      )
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
            place = editorPlaces.ofTerminal(selected.path),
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
          onToggleProblems,
          editorFocus,
          editorPlaces.ofDiff(selected.path, diff.sides.map { it.key }),
          Modifier.fillMaxWidth().weight(1f),
        )
    } else if (picture is PictureFile.Painted) {
      picture.inWindow(window.id)?.let {
        key(it.id) {
          DiffPanel(
            it,
            selected.path,
            state,
            session,
            Modifier.weight(1f).focusRequester(editorFocus).onFocusChanged { focus ->
              if (focus.hasFocus) session.paneFocused(FocusedPane.EDITOR)
            },
            windowState.paintedScroll,
          )
        }
      }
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
      TextEditorPane(
        window,
        selected,
        scheme,
        windowState,
        state,
        session,
        isCurrent,
        isPhoneWidth,
        isCrowded,
        breadcrumbsFooter,
        stripsScroll,
        onToggleProblems,
        { stickyShown = it },
        selectIn,
      )
    } else {
      if (state.project.welcomeProject)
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
    if (areTabsBelow) {
      if (hasTabs) EditorBorder(Islands.underTabsBorder)
      strip()
    }
  }
}

/** What a tab shows of its file: [title] is [name] as [tabTitles] writes it. */
private data class ShownTab(
  val path: String,
  val name: String,
  val title: String,
  val iconPath: String?,
  val tooltip: AnnotatedString?,
  /** `EditorsSplitters.applyTabColor`: by the file's status in the version control. */
  val nameColor: Color?,
  /** `TabInfo.tabColor`: of the scope the file is in. */
  val fileColor: Color?,
)

/**
 * `FileEditorManagerImpl.getFileTooltipText`: the file's path with `~` for the home folder, after
 * an italic "Preview Tab" for a preview. None for a tab that isn't a file (terminal, diff).
 */
internal fun fileTooltipText(path: String, isPreview: Boolean): AnnotatedString? {
  if ('/' !in path) return null
  return buildAnnotatedString {
    if (isPreview)
      withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
        append(IdeateBundle.message("editor.tabs.preview.tooltip"))
        append(' ')
      }
    append(locationRelativeToUserHome(path, CLIENT_HOME))
  }
}

/**
 * Editor tabs: file icon, name and a close button; the selected one is a rounded "pill" like
 * Islands Dark (measured on the real client). The close button shows only when the tab is selected
 * or hovered, a pinned tab's pin always (`ActionPanel.paint`; Ideate has no modified state for
 * editors). Tool window HeaderTabs keep their button always.
 */
@Composable
private fun EditorTabs(
  window: EditorWindow,
  editors: List<ShownTab>,
  /** The selected tab's preview. */
  preview: TabPreview?,
  /** For the menus only: read while composing, each letter would compose the tabs. */
  latestState: State<SessionState>,
  session: ClientSession,
  windowState: EditorWindowState,
  tabDrag: EditorTabDrag,
  closeButton: CloseButtonPosition,
  /** For [tabDrag], which reads it from its splitters: a change composes the rows. */
  separatesPinned: Boolean,
  /** Tabs that don't fit get narrower, instead of a row that scrolls. */
  squeezes: Boolean,
  areBelow: Boolean,
  /** The focus is in this editor window: the selected tab in its active colours. */
  focused: Boolean,
  isPhoneWidth: Boolean,
) {
  if (editors.isEmpty()) return
  val tabRow = windowState.tabRow
  val fonts = LocalClientFonts.current
  val icons = LocalIcons.current
  // The terminal's editor tab whose Rename Session balloon is open.
  var renaming by remember { mutableStateOf<String?>(null) }

  // IntelliJ's tab context menu (EditorTabPopupMenu); null until the backend's rows are there.
  fun tabMenu(path: String): List<MenuEntry>? {
    val state = latestState.value
    val paths = window.tabs
    val index = paths.indexOf(path)
    val left = paths.take(index) - window.pinned
    val right = paths.drop(index + 1) - window.pinned
    val unpinned = window.unpinned
    val pin = pinTabItem(path in window.pinned) { session.pinTab(window.id, path, it) }
    fun close(targets: List<String>) = session.closeEditors(targets, window.id)
    val configure =
      MenuItem(IdeateBundle.message("editor.tabs.configure")) {
        session.openSettingsWindow(SettingsOpen(SettingsTree.EDITOR_TABS))
      }
    val closeGroup =
      listOfNotNull(
        MenuItem(IdeateBundle.message("editor.tabs.close"), shortcut("⌘W", "Ctrl+F4")) {
          session.closeEditor(path, window.id)
        },
        MenuItem(IdeateBundle.message("editor.tabs.close.others"), enabled = paths.size > 1) {
          session.selectEditor(path, window.id)
          close(window.othersToClose(path))
        },
        MenuItem(IdeateBundle.message("editor.tabs.close.all")) { close(paths) },
        // `CloseAllUnpinnedEditorsAction`: here only with both kinds.
        MenuItem(IdeateBundle.message("editor.tabs.close.unpinned")) { close(unpinned) }
          .takeIf { unpinned.size in 1..<paths.size },
        MenuItem(IdeateBundle.message("editor.tabs.close.left"), enabled = left.isNotEmpty()) {
          close(left)
        },
        MenuItem(
          IdeateBundle.message("editor.tabs.close.right"),
          enabled = right.isNotEmpty(),
        ) {
          close(right)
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
        split(SplitActions.SPLIT_RIGHT, SPLIT_ICON),
        split(SplitActions.MOVE_RIGHT),
        split(SplitActions.SPLIT_DOWN, "expui/general/splitHorizontally.svg"),
        split(SplitActions.MOVE_DOWN),
        split(SplitActions.MOVE_OPPOSITE),
        split(SplitActions.OPEN_OPPOSITE),
        split(SplitActions.CHANGE_ORIENTATION),
        split(SplitActions.UNSPLIT),
        split(SplitActions.UNSPLIT_ALL),
      )
    terminalIdOf(path)?.let { id ->
      return terminalEditorTabMenu(
        closeGroup,
        splitGroup,
        rename = { renaming = id }.takeIf { session.canRenameTerminal(id) },
        pin = pin,
        configure = configure,
        returnToToolWindow = { session.moveTerminalToToolWindow(id) },
      )
    }
    // The backend has the rows for the file: Copy Path/Reference… above Ideate's own, the others
    // below them, as in JetBrains Client.
    val (copy, others) =
      state.contextMenu?.entries?.partition { (it as? MenuItem)?.id == "CopyReferencePopupGroup" }
        ?: return null
    val own =
      listOfNotNull(
        pin,
        MenuItem(EditorTabActions.KEEP_OPEN.label) { session.keepTab(path, window.id) }
          .takeIf { path == window.preview },
        MenuItem(
          IdeateBundle.message("action.EditSourceInNewWindow.text"),
          shortcut("⇧F4", "Shift+F4"),
          enabled = session.canOpenInNewWindow && state.canSplit(path),
        ) {
          session.openInNewWindow(path)
        },
        configure,
      )
    return ActionMenus.tidy(
      listOf(closeGroup, copy, splitGroup, own, others).flatMap { it + MenuSeparator },
    )
  }

  // IntelliJ's single-row tabs (ScrollableSingleRowLayout): one row that scrolls sideways, names on
  // one line, and the ▾ (TabListAction) listing the tabs that don't fully show. Above it the pinned
  // tabs can have a row of their own ([EditorTabRows]).
  val scroll = rememberScrollState()
  tabRow.scroll = scroll
  // Once the row is gone (the last tab closed), the page swiper must not ask the old row.
  DisposableEffect(tabRow) {
    onDispose {
      tabRow.scroll = null
      tabRow.bounds = Rect.Zero
      session.tabsHidden(window.id, false)
      windowState.hiddenTabsOpen = false
    }
  }
  val placed = windowState.tabs
  var viewport by remember { mutableIntStateOf(0) }
  // A tab dragged out of the row stays composed, without a width: it has the pointer.
  val away = window.paths.filter { tabDrag.isAway(window.id, it) }
  val entries = tabDrag.rowOf(window.id)
  val pinnedRow =
    if (separatesPinned) entries.take(tabDrag.pinnedRowSize(window.id)) else emptyList()
  val rows = tabDrag.rowsOf(window.id)
  fun shown(path: String): Boolean {
    if (path in pinnedRow) return true
    val (left, width) = placed[path] ?: return true
    return left >= scroll.value && left + width <= scroll.value + viewport
  }
  val rowPadding = with(LocalDensity.current) { firstTabOffset.roundToPx() }
  val overlap = with(LocalDensity.current) { tabOverlap.roundToPx() }
  // The selected tab scrolls into view whole; of one wider than the row, the start
  // (`ScrollableSingleRowLayout.doScrollToSelectedTab`).
  val isSelectedScrolled = window.selected !in pinnedRow
  LaunchedEffect(window.selected, placed[window.selected], viewport, isSelectedScrolled) {
    if (!isSelectedScrolled) return@LaunchedEffect
    val (left, width) = placed[window.selected] ?: return@LaunchedEffect
    if (tabDrag.dragged != null) return@LaunchedEffect
    when {
      left < scroll.value -> scroll.animateScrollTo(left - rowPadding)
      left + width + overlap > scroll.value + viewport ->
        scroll.animateScrollTo(
          if (width < viewport) left + width + overlap - viewport else left - rowPadding,
        )
    }
  }
  // Without Islands, JBEditorTabPainter with EditorTabTheme: the strip in EditorTabs.background,
  // full-height tabs, the selected one filled and underlined.
  val islands = Islands.isIslands
  Row(
    // Over the line below it, for the selected tab's underline.
    Modifier.zIndex(1f)
      .uncutByDock()
      .fillMaxWidth()
      .height(Islands.tabRowsHeight(rows))
      .then(if (islands) Modifier else Modifier.background(Islands.color("EditorTabs.background")))
      .then(if (rows == 2) Modifier.lineBetweenTabRows() else Modifier),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    val hasIcon = editors.any { it.iconPath != null }
    EditorTabRows(
      rows,
      squeezes,
      areBelow,
      scroll,
      { hasClose -> tabSlack(hasClose, closeButton == CloseButtonPosition.LEFT, hasIcon) },
      Modifier.weight(1f)
        .onGloballyPositioned { tabRow.bounds = it.boundsInRoot() }
        .onSizeChanged { viewport = it.width }
        .wheelScrollsSideways(scroll)
        .horizontalScroll(scroll)
        .padding(start = firstTabOffset, end = tabOverlap),
    ) {
      // Nothing beside the key in the loop, or a tab that changes places is made anew.
      for (path in entries + away) {
        key(path) {
          val isInPinnedRow = path in pinnedRow
          if (path == null)
            TabDropGap(
              tabDrag,
              Modifier.inTabRow(TabPlace(isInPinnedRow)),
            )
          editors
            .firstOrNull { it.path == path }
            ?.let { editor ->
              val selected = editor.path == window.selected
              val iconPath = editor.iconPath
              val isPinned = editor.path in window.pinned
              val pill = RoundedCornerShape(Islands.tabRadius)
              val interaction = remember { MutableInteractionSource() }
              val hovered by interaction.collectIsHoveredAsState()
              // EditorTabbedContainer.paintDimmed: an unselected tab that isn't hovered is dimmed.
              val dimmed = !selected && !hovered
              // EditorTabLabel.isShowTabActions, isTabActionsOnTheRight.
              val hasClose = isPinned || closeButton != CloseButtonPosition.NONE
              val closesOnLeft = closeButton == CloseButtonPosition.LEFT
              val closeOffset = if (closesOnLeft) Islands.byDensity(0.dp, 2.dp) else 0.dp
              val close =
                @Composable {
                  Box(Modifier.size(20.dp).offset(x = closeOffset)) {
                    if (editorTabShowsClose(selected, hovered, isPinned))
                      TabCloseButton(editor.name, isPinned) {
                        if (isPinned) session.pinTab(window.id, editor.path, false)
                        else session.closeEditor(editor.path, window.id)
                      }
                  }
                }
              val tab = EditorTab(window.id, editor.path)
              val byMouse = DraggedTab(tab, editor.title, iconPath, byTouch = false)
              val byFinger = DraggedTab(tab, editor.title, iconPath, byTouch = true)
              val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
              val tooltipHover = remember { TooltipHover() }
              // Measured on this wrapper: the row is its parent, and its padding doesn't count
              // there.
              Box(
                Modifier.inTabRow(TabPlace(isInPinnedRow, hasClose).takeIf { path !in away })
                  .onPlaced { coordinates ->
                    val left = coordinates.positionInParent().x.toInt()
                    placed[editor.path] =
                      rowPadding + left - (if (isInPinnedRow) scroll.value else 0) to
                        coordinates.size.width
                  }
                  .draggedInRow(tabDrag, tab)
                  .overlapsNextTab()
                  .then(
                    if (islands) Modifier.padding(top = Islands.editorTabShapeTop) else Modifier,
                  ),
              ) {
                val terminalId = terminalIdOf(editor.path)
                if (terminalId != null && terminalId == renaming) {
                  val close = { renaming = null }
                  BalloonPopup(BelowAnchorCentre, onDismissRequest = close, docks = true) {
                    TerminalRenameBalloon(
                      editor.name,
                      onRename = { session.renameTerminal(terminalId, it) },
                      onClose = close,
                      below = true,
                    )
                  }
                }
                ContextMenuArea(
                  entries = { tabMenu(editor.path) },
                  Modifier.onGloballyPositioned { coordinates[0] = it }.tooltipHover(tooltipHover),
                  onOpen = { _, _ ->
                    if (terminalIdOf(editor.path) == null) {
                      session.editorTabMenu(editor.path, window.id)
                    }
                  },
                  afterLongPress = { down, closeMenu ->
                    followTab(tabDrag, byFinger, down, { coordinates[0] }, closeMenu)
                  },
                ) {
                  editor.tooltip?.let {
                    HelpTooltip(
                      tooltipHover,
                      it,
                      TooltipAlignment.CURSOR,
                      SWING_TOOLTIP_DELAY_MILLIS,
                    )
                  }
                  var isCut by remember { mutableStateOf(false) }
                  EditorTabContent(
                    closesOnLeft,
                    close.takeIf { hasClose },
                    keepsClose = isPinned || !dimmed,
                    iconPath?.let(icons::painter)?.let {
                      {
                        Image(
                          it,
                          null,
                          // Cut at its end in a tab that is too narrow for it.
                          Modifier.clipToBounds()
                            .wrapContentWidth(Alignment.Start, unbounded = true)
                            .size(16.dp),
                          alpha = if (dimmed) Islands.editorTabUnselectedAlpha else 1f,
                        )
                      }
                    },
                    {
                      BasicText(
                        editor.title,
                        Modifier.fadesOut { isCut },
                        style =
                          fonts
                            .label(
                              if (dimmed)
                                Islands.blendColorsInRgb(
                                  Islands.color("EditorTabs.background"),
                                  editor.nameColor ?: Islands.text,
                                  Islands.editorTabUnselectedBlend,
                                )
                              else if (editor.nameColor != null) editor.nameColor
                              else if (islands && selected)
                                if (focused) Islands.editorTabSelectedForeground
                                else Islands.editorTabSelectedInactiveForeground
                              else Islands.text,
                            )
                            .copy(
                              fontSize = Islands.editorTabFontSize.sp,
                              // EditorsSplitters.applyTabColor
                              fontStyle =
                                if (editor.path == window.preview) FontStyle.Italic else null,
                            ),
                        maxLines = 1,
                        softWrap = false,
                        onTextLayout = { isCut = it.hasVisualOverflow },
                      )
                    },
                    Modifier.hoverable(interaction)
                      // EditorTabbedContainer.doProcessDoubleClick
                      .onSecondPress(byTouch = true) { session.keepTab(editor.path, window.id) }
                      .onCloseClick { others ->
                        val paths =
                          if (others) window.othersToClose(editor.path) else listOf(editor.path)
                        session.closeEditors(paths, window.id)
                      }
                      // The tab's editor takes the focus, not the tab.
                      .focusProperties { canFocus = false }
                      .clickable(interactionSource = null, indication = null) {
                        session.selectEditor(editor.path, window.id, requestFocus = true)
                      }
                      .dragsTab(tabDrag, byMouse)
                      // The label takes the pointer, also beside the tab's shape.
                      .padding(horizontal = tabShapeMargin)
                      .then(
                        if (islands) Modifier.height(Islands.editorTabShapeHeight).clip(pill)
                        else Modifier.height(Islands.tabRowHeight),
                      )
                      .editorTabShape(
                        selected,
                        focused,
                        hovered,
                        editor.fileColor,
                        islands,
                        areBelow,
                      ),
                  )
                }
              }
            }
        }
      }
    }
    val hidden = editors.filterNot { shown(it.path) }
    val hasHidden = scroll.maxValue > 0 && hidden.isNotEmpty()
    LaunchedEffect(session, hasHidden) {
      session.tabsHidden(window.id, hasHidden)
      if (!hasHidden) windowState.hiddenTabsOpen = false
    }
    val hiddenTabs =
      @Composable {
        if (hasHidden) {
          Box {
            IconButton(
              "expui/general/chevronDownLarge.svg",
              IdeateBundle.message("editor.tabs.show.hidden"),
              onClick = { windowState.hiddenTabsOpen = true },
              modifier = Modifier.padding(horizontal = 4.dp),
              size = Islands.tabHeight,
              iconSize = 16.dp,
            )
            if (windowState.hiddenTabsOpen) {
              // HiddenInfosListPopupStep: tabs cut off on the left, a separator, then those on the
              // right.
              val firstOnRight = hidden.indexOfFirst {
                (placed[it.path]?.first ?: 0) >= scroll.value
              }
              DropDownMenu(
                hidden.flatMapIndexed { index, editor ->
                  listOfNotNull(
                    MenuSeparator.takeIf { index == firstOnRight && index > 0 },
                    MenuItem(
                      editor.title,
                      iconPath = editor.iconPath,
                      labelColor = editor.nameColor,
                      rowColor = editor.fileColor,
                    ) {
                      session.selectEditor(editor.path, window.id)
                    },
                  )
                },
                beside = false,
              ) {
                windowState.hiddenTabsOpen = false
              }
            }
          }
        }
      }
    val selected = window.selected
    val layoutSwitch =
      @Composable {
        if (preview != null && selected != null)
          PreviewLayoutSwitch(preview, isPhoneWidth) {
            session.choosePreviewLayout(EditorTab(window.id, selected), it, isPhoneWidth)
          }
      }
    val entryPoint =
      @Composable {
        layoutSwitch()
        if (preview != null) EntryPointSeparator()
        EditorTabsEntryPoint { entryPointMenu(latestState.value, window, session) }
      }
    if (rows == 1) {
      hiddenTabs()
      if (hasHidden && preview != null) EntryPointSeparator()
      entryPoint()
    } else
      Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(1.dp),
      ) {
        val parts = listOf(entryPoint, hiddenTabs)
        for (part in if (areBelow) parts.reversed() else parts) Row(
          Modifier.height(Islands.tabRowHeight),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          part()
        }
      }
  }
}

/**
 * An editor tab's fill and frame, or its fill and underline without Islands.
 *
 * The selected tab follows the editor's focus: `IslandsTabPainterAdapter.paintBackground` passes
 * `active = tabs.isActiveTabs(info)`, which `EditorTabbedContainer` answers with whether the focus
 * is in that editor window. With Islands themes every tab gets its shape, not only the selected
 * one.
 */
private fun Modifier.editorTabShape(
  selected: Boolean,
  focused: Boolean,
  hovered: Boolean,
  fileColor: Color?,
  islands: Boolean,
  areBelow: Boolean,
): Modifier {
  if (!islands) {
    val filled = background(Islands.editorTabUnderlineFill(selected, focused, hovered, fileColor))
    if (!selected) return filled
    return filled.drawBehind {
      val height = Islands.editorTabUnderlineHeight.toPx()
      val radius = Islands.editorTabUnderlineRadius.toPx()
      drawRoundRect(
        Islands.editorTabUnderline(focused),
        // The edge at the editor: `JBEditorTabPainter.underlineRectangle`. It covers the line
        // between the tabs and the editor.
        topLeft = Offset(0f, if (areBelow) -1.dp.toPx() else size.height + 1.dp.toPx() - height),
        size = Size(size.width, height),
        cornerRadius = CornerRadius(radius, radius),
      )
    }
  }
  val (fill, border) = Islands.editorTabColors(selected, focused, hovered, fileColor)
  return background(fill)
    .then(
      if (!selected || fileColor == null) Modifier
      else
        Modifier.drawBehind {
          val inset = Islands.editorTabColoredInset.toPx()
          val radius = Islands.editorTabColoredRadius.toPx()
          drawRoundRect(
            Islands.editorTabColoredInside(focused, fileColor),
            topLeft = Offset(inset, inset),
            size = Size(size.width - inset * 2, size.height - inset * 2),
            cornerRadius = CornerRadius(radius, radius),
          )
        },
    )
    .border(1.dp, border, RoundedCornerShape(Islands.tabRadius))
}

/** The line between two rows; the one between them and the editor is `EditorWindowView`'s. */
private fun Modifier.lineBetweenTabRows() = drawBehind {
  drawRect(
    Islands.underTabsBorder,
    Offset(0f, Islands.tabRowHeight.toPx()),
    Size(size.width, 1.dp.toPx()),
  )
}

/**
 * `EditorTabbedContainer.TabMouseListener`: [close] on the release of the middle button or of
 * Shift+click over the tab; with Alt+Shift+click, `others`: the tab stays and the others close.
 */
internal fun Modifier.onCloseClick(close: (others: Boolean) -> Unit): Modifier = composed {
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
 * modified state for editors.
 */
internal fun editorTabShowsClose(
  selected: Boolean,
  hovered: Boolean,
  isPinned: Boolean = false,
): Boolean = selected || hovered || isPinned

/**
 * IntelliJ's tab close button: `closeSmall`, `closeSmallHovered` under the pointer. On a pinned tab
 * ([isPinned]) it is the pin, and a click takes the pin away
 * (`ContentTabLabel.CloseContentTabAction`, `CloseTab`).
 */
@Composable
internal fun TabCloseButton(fileName: String, isPinned: Boolean = false, onClose: () -> Unit) {
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val icon =
    LocalIcons.current.painter(
      when {
        isPinned -> "expui/general/pin.svg"
        hovered -> "expui/general/closeSmallHovered.svg"
        else -> "expui/general/closeSmall.svg"
      },
    ) ?: return
  Box(
    Modifier.size(20.dp)
      .hoverable(interaction)
      .clickable(interactionSource = interaction, indication = null, onClick = onClose),
    contentAlignment = Alignment.Center,
  ) {
    Image(
      icon,
      contentDescription =
        if (isPinned) IdeateBundle.message("action.unpin.tab.tooltip")
        else IdeateBundle.message("editor.tabs.close.named", fileName),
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

/** Which tool window has the keyboard focus, and which gets it next; [EditorFrame] has the rest. */
private class ScreenFocus(private val isInDock: () -> Boolean) : ToolWindowsFocus {
  /** The one that has the main window's focus. */
  private var focused by mutableStateOf<String?>(null)

  /**
   * The window the focus is in, IntelliJ's activeToolWindowId; null: the editor, nothing or a dock,
   * where no key is for a tool window.
   */
  override var activeWindow: String?
    get() = focused.takeUnless { isInDock() }
    set(value) {
      focused = value
    }

  /** The window [id] has the focus no more. */
  fun left(id: String) {
    if (focused == id) focused = null
    if (emptyWindow == id) emptyWindow = null
  }

  /** The window that is to take the focus, by id. */
  override var windowRequest by mutableStateOf<String?>(null)

  /** Each window on screen's focus, by id; a window that comes on screen takes it once composed. */
  val windows = mutableStateMapOf<String, FocusRequester>()
  val windowFields = WindowFields()

  /** The window that was to take the focus and has nothing yet that could, by id. */
  var emptyWindow by mutableStateOf<String?>(null)
}

/** Usual content takes the focus within two frames of the window's opening. */
private const val EMPTY_AFTER_FRAMES = 3

/**
 * Has the focus of a tool window without content, so that keys don't go to the editor any more
 * (`getShowingComponentToRequestFocus`: the window's container itself).
 */
@Composable
private fun EmptyWindowFocus() {
  val requester = remember { FocusRequester() }
  Box(Modifier.testTag("EmptyWindowFocus").focusRequester(requester).focusable())
  LaunchedEffect(Unit) { requester.requestFocus() }
}

/**
 * IntelliJ's `ActivateToolWindowAction.Manager.getActionIdForToolWindow`: `Problems View` →
 * `ActivateProblemsViewToolWindow`.
 */
internal fun activateToolWindowActionId(windowId: String) =
  "Activate${windowId.replace(" ", "")}ToolWindow"

/**
 * Whether a view gets the keys back when a popup closes (rows 124, 132): it had them before the
 * popup opened, the popup is gone, and nothing else took the focus meanwhile. A popup closed by
 * Escape or by choosing an item leaves the focus nowhere; one closed by a click on the terminal
 * leaves it there, and AWT keeps it there too.
 */
internal fun focusBackAfterPopup(
  hadKeys: Boolean,
  popupStillShown: Boolean,
  somethingFocused: Boolean,
) = hadKeys && !popupStillShown && !somethingFocused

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

/** A panel the backend paints in the tab [path], e.g. a diff's toolbar or a whole diagram. */
@Composable
private fun DiffPanel(
  panel: LuxDialog,
  path: String,
  state: SessionState,
  session: ClientSession,
  modifier: Modifier,
  scroll: SidewaysScroll = remember { SidewaysScroll() },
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
    scroll = scroll,
  )
