package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DebugFrame
import io.github.safeuq.ideate.client.session.DebugPause
import io.github.safeuq.ideate.client.session.DebugTab
import io.github.safeuq.ideate.client.session.DebugThread
import io.github.safeuq.ideate.client.session.DebugValue
import io.github.safeuq.ideate.client.session.DebugVariables
import io.github.safeuq.ideate.client.session.DebugView
import io.github.safeuq.ideate.client.session.EVALUATE_EXPRESSION
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FORCE_RUN_TO_CURSOR
import io.github.safeuq.ideate.client.session.FullText
import io.github.safeuq.ideate.client.session.JavaRenderer
import io.github.safeuq.ideate.client.session.MainMenuClientItems
import io.github.safeuq.ideate.client.session.NEW_ELEMENT
import io.github.safeuq.ideate.client.session.PinnedMember
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.RESET_FRAME
import io.github.safeuq.ideate.client.session.RUN_TO_CURSOR
import io.github.safeuq.ideate.client.session.SMART_STEP_INTO
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.session.ValueStyle
import io.github.safeuq.ideate.client.session.ValueTree
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.GroupHeaderSeparator
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.SplitPane
import io.github.safeuq.ideate.client.ui.component.TooltipAlignment
import io.github.safeuq.ideate.client.ui.component.trimCenter
import io.github.safeuq.ideate.client.ui.keymap.isKeyOf
import io.github.safeuq.ideate.client.ui.lux.LuxPaneView
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull

/**
 * The Debug window's content for the selected session (IntelliJ's `XDebugSessionTab`), laid out as
 * measured in docs/plans/debug-tool-window.md section 3: the toolbar and the views' tabs in one
 * row, a line, then the view.
 */
@Composable
internal fun DebugToolWindow(
  state: SessionState,
  session: ClientSession,
  modifier: Modifier,
  scroll: SidewaysScroll,
  portrait: Boolean,
  /** In a side pane, not at the bottom. */
  docked: Boolean,
) {
  val tab = state.debug.selectedTab ?: return
  // The window's: its tabs are blue while the focus is in it.
  var active by remember { mutableStateOf(false) }
  Column(modifier.onFocusChanged { active = it.hasFocus }) {
    Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
      // On a phone the toolbar gives way to the tabs: its last buttons go behind ».
      ToolWindowToolbar(
        debugToolbar(tab, session, state.connectionState.disconnected) +
          SubMenu(
            IdeateBundle.message("debug.more"),
            moreDebugEntries(state) { session.debugAction(it) },
            iconPath = "expui/general/moreVertical.svg",
          ),
        Modifier.weight(1f, fill = false).widthIn(max = DEBUG_TOOLBAR_WIDTH),
      )
      Spacer(Modifier.width(5.dp))
      for (view in DebugView.entries) HeaderTab(
        if (view == DebugView.THREADS) IdeateBundle.message("debug.threads.variables")
        else IdeateBundle.message("debug.console"),
        isSelected = view == tab.view,
        isActive = active,
        onSelect = { session.showDebugView(tab.id, view) },
        onClose = null,
        labelHeight = 34.dp,
      )
    }
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(Islands.toolbarSeparator))
    if (tab.view == DebugView.THREADS)
      return@Column key(tab.id) {
        ThreadsView(
          tab,
          state,
          session,
          // XDebugSessionTab3.updateSplitterOrientation; and on a phone held upright (D32).
          stacked = docked || portrait,
          scroll,
          Modifier.fillMaxWidth().weight(1f),
        )
      }
    val consoleId = tab.consoleId
    val console = state.debug.debugConsoles[consoleId]
    if (consoleId != null && console != null)
      // A new panel gets its size only when the pane is laid out anew.
      key(console) {
        LuxPaneView(
          console,
          state,
          onResize = { x, y, width, height ->
            session.resizeDebugConsole(consoleId, x, y, width, height)
          },
          onRepaint = { session.repaintDebugConsole(consoleId) },
          send = { event -> session.debugConsoleEvent(consoleId, event) },
          session = session,
          modifier = Modifier.fillMaxWidth().weight(1f),
          portrait = portrait,
          scroll = scroll,
        )
      }
    else {
      // A console the backend is still making comes within this time.
      val missing by
        produceState(false, tab.id) {
          delay(1_000)
          value = true
        }
      if (missing)
        EmptyText(
          IdeateBundle.message("debug.console.not.shown"),
          Modifier.fillMaxWidth().weight(1f),
        )
    }
  }
}

@Composable
private fun EmptyText(text: String, modifier: Modifier) =
  Box(modifier, Alignment.Center) {
    BasicText(text, style = LocalClientFonts.current.label(Islands.textSecondary))
  }

/** `XDebugView.VIEW_CLEAR_DELAY`: a step's short run doesn't empty the list. */
private const val CLEAR_DELAY_MILLIS = 100L

/** [next], or what showed before it while [next] is not [ready], at most [CLEAR_DELAY_MILLIS]. */
@Composable
private fun <T> heldBack(next: T, ready: Boolean): T {
  var shown by remember { mutableStateOf(next) }
  val latest by rememberUpdatedState(next)
  LaunchedEffect(ready) {
    if (!ready) delay(CLEAR_DELAY_MILLIS)
    snapshotFlow { latest }.collect { shown = it }
  }
  return if (ready) next else shown
}

/** The part of the split the frames have, for all projects; null until the divider is moved. */
private var framesProportion by mutableStateOf<Float?>(null)

/** `XDebugSessionTab3`'s own start value. */
private const val FRAMES_PROPORTION = 0.35f

/** IntelliJ's `XDebugSessionTab3`: the frames, a line, and the current frame's variables. */
@Composable
private fun ThreadsView(
  tab: DebugTab,
  state: SessionState,
  session: ClientSession,
  stacked: Boolean,
  scroll: SidewaysScroll,
  modifier: Modifier,
) {
  DisposableEffect(session) {
    session.watchDebugThreads(true)
    onDispose { session.watchDebugThreads(false) }
  }
  val saved = remember(session) { session.debugFramesProportion() ?: FRAMES_PROPORTION }
  LaunchedEffect(framesProportion) {
    val moved = framesProportion ?: return@LaunchedEffect
    // Written once the drag rests.
    delay(300)
    session.saveDebugFramesProportion(moved)
  }
  SplitPane(
    stacked,
    framesProportion ?: saved,
    onProportion = { framesProportion = it },
    modifier,
    gap = 1.dp,
    gapColor = Islands.toolbarSeparator,
    first = {
      FramesView(
        tab.pause,
        { session.selectDebugFrame(tab.id, it) },
        Modifier.fillMaxSize(),
        onAskDrop = { session.askCanDropDebugFrame(tab.id, it) },
        onDrop = { session.dropDebugFrame(tab.id, it) },
      ) { pause, thread ->
        ThreadBox(tab, thread, pause, session, state.debug.libraryFrames)
      }
    },
    second = {
      Column(Modifier.fillMaxSize()) {
        EvaluateField(tab, state, session)
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Islands.toolbarSeparator))
        VariablesView(
          tab,
          state,
          session,
          scroll,
          Modifier.fillMaxWidth().weight(1f),
        )
      }
    },
  )
}

/** The variables' tree, or the backend's words for what the program does while it runs. */
@Composable
private fun VariablesView(
  tab: DebugTab,
  state: SessionState,
  session: ClientSession,
  scroll: SidewaysScroll,
  modifier: Modifier,
) {
  val scheme = state.scheme
  val variables = tab.variables
  // While stepping the old values stay for a moment, not the watches without theirs.
  val shown = heldBack(variables, ready = tab.pause != null && variables?.settled == true)
  val theme = LafManager.currentTheme
  val clipboard = LocalClipboardManager.current
  val scope = rememberCoroutineScope()
  var menuRow by remember { mutableStateOf<Int?>(null) }
  var reading by remember { mutableStateOf<Pair<Flow<FullText>, Offset>?>(null) }
  var origin by remember { mutableStateOf(Offset.Zero) }
  val editing = variables?.editing?.takeIf { shown?.editing == it }
  /** The edited row's middle, and where its field starts, in this view. */
  var editedAt by remember(editing) { mutableStateOf<Offset?>(null) }
  val treeFocus = remember { FocusRequester() }
  val clicks = remember(session, tab.id) { WatchClicks(scope) { session.editWatch(tab.id, it) } }
  clicks.interval = LocalViewConfiguration.current.doubleTapTimeoutMillis
  LaunchedEffect(shown?.selected, shown?.alsoSelected) { clicks.quiet() }
  val density = LocalDensity.current
  val pinned = state.debug.pinned
  val tree =
    remember(shown, scheme, theme, pinned) { shown?.asTree(scheme, pinned) ?: ProjectTree() }
  val selected = tree.selectedRows.mapNotNull { shown?.rows?.get(it) }
  val watchDrag = LocalWatchDrag.current
  val currentTab by rememberUpdatedState(tab.id)
  DisposableEffect(watchDrag) { onDispose { watchDrag.target = null } }
  val paused = tab.pause != null
  val actions =
    remember(session, tab.id, paused, tab.java, pinned) {
      ValueActions(
        edit = { session.editDebugValue(tab.id, it) },
        copy = { rows ->
          scope.launch {
            session.debugValuesToCopy(tab.id, rows)?.let { clipboard.setText(AnnotatedString(it)) }
          }
        },
        compareWithClipboard = {
          session.compareDebugValue(tab.id, it, clipboard.getText()?.text.orEmpty())
        },
        copyName = { clipboard.setText(AnnotatedString(it)) },
        evaluate = { row: Int? -> session.evaluateDebugValue(tab.id, row) }.takeIf { paused },
        focused = session.focusedValues,
        watch = { session.watchDebugValues(tab.id, it) },
        jump = { row, type -> session.jumpToDebugSource(tab.id, row, type) },
        createRenderer = { session.createRenderer(tab.id, it) },
        setRenderer = { rows, renderer -> session.setRenderer(tab.id, rows, renderer) },
        java = javaActions(session, tab),
        pins = Pins(pinned, session::togglePinned),
        viewText = { session.viewDebugText(tab.id, it) },
        mark = { session.markObject(tab.id, it) },
        inspect = { session.inspect(tab.id, it) },
      )
    }
  // The tree stays while it is empty: the focus in it would go with it, and the keys with that.
  BoxWithConstraints(
    modifier.onGloballyPositioned { view ->
      origin = view.positionInWindow()
      watchDrag.target =
        WatchDrag.Target(view.boundsInWindow()) { text -> session.watchText(currentTab, text) }
    },
  ) {
    ProjectTreeView(
      tree,
      onToggle = { session.toggleDebugValue(tab.id, it.id) },
      onSelect = { session.selectDebugValue(tab.id, it.id) },
      onOpen = { session.moreDebugValues(tab.id, it.id) },
      Modifier.fillMaxSize()
        .focusRequester(treeFocus)
        .onFocusChanged { if (it.hasFocus) clicks.quiet() else clicks.cancel() }
        .then(with(actions) { Modifier.evaluatesSelected(selected.firstOrNull()) })
        // The rows take their own clicks: this is the space below them.
        .pointerInput(session, tab.id) {
          detectTapGestures(onDoubleTap = { session.newWatch(tab.id) })
        }
        .onPreviewKeyEvent { event ->
          val watches = selected.filter { it.watch != null }.map { it.id }
          // XEditWatchAction, XMoveWatchUp and XMoveWatchDown.
          val row = watches.singleOrNull()
          val action: (() -> Unit)? =
            actions.ofKey(event, selected)
              ?: when {
                event.isNewWatch() -> {
                  { session.newWatch(tab.id) }
                }
                shown != null && event.isKeyOf("\$Paste") -> {
                  { clipboard.getText()?.let { session.pasteWatch(tab.id, it.text) } }
                }
                selected.isNotEmpty() && event.isKeyOf("EditorDuplicate") -> {
                  { session.duplicateWatches(tab.id, selected.map { it.id }) }
                }
                watches.isNotEmpty() && event.isKeyOf(REMOVE_WATCH_KEYS) -> {
                  { session.removeWatches(tab.id, watches) }
                }
                row == null -> null
                event.isKeyOf("MoveLineUp") -> {
                  { session.moveWatch(tab.id, row, -1) }
                }
                event.isKeyOf("MoveLineDown") -> {
                  { session.moveWatch(tab.id, row, 1) }
                }
                event.isKeyOf(SET_VALUE) -> {
                  { session.editWatch(tab.id, row) }
                }
                else -> null
              }
          if (event.type == KeyEventType.KeyDown) action?.invoke()
          action != null
        },
      scroll,
      speedSearch = remember { TreeSpeedSearch(searchesGreyText = true) },
      onMenu = { menuRow = it?.id },
      menuEntries = {
        val values = shown?.valuesFor(menuRow, tree).orEmpty()
        val chosen = values.filter { it.watch != null }.map { it.id }
        val pausable = values.filter { it.watch?.canBePaused == true && it.watch.place == null }
        val paused = pausable.all { it.watch?.paused == true }
        listOfNotNull(
          // XDebugger.Watches.Tree.Popup.
          MenuItem(
            IdeateBundle.message("debug.watch.new"),
            shortcut = ActionMenus.shortcutText(NEW_WATCH),
            enabled = shown != null,
            iconPath = "expui/general/add.svg",
          ) {
            session.newWatch(tab.id)
          },
          MenuItem(
              IdeateBundle.message("debug.watch.remove"),
              shortcut = ActionMenus.shortcutText(REMOVE_WATCH_KEYS),
            ) {
              session.removeWatches(tab.id, chosen)
            }
            .takeIf { chosen.isNotEmpty() },
          MenuItem(
            IdeateBundle.message("debug.watch.remove.all"),
            enabled = shown?.canRemoveAllWatches == true,
          ) {
            session.removeAllWatches(tab.id)
          },
          MenuItem(
              IdeateBundle.message("debug.watch.edit"),
              shortcut = ActionMenus.shortcutText(SET_VALUE),
            ) {
              session.editWatch(tab.id, chosen.single())
            }
            .takeIf { chosen.size == 1 },
          MenuItem(
              when {
                pausable.size > 1 && paused -> IdeateBundle.message("debug.watches.resume")
                pausable.size > 1 -> IdeateBundle.message("debug.watches.pause")
                paused -> IdeateBundle.message("debug.watch.resume")
                else -> IdeateBundle.message("debug.watch.pause")
              },
              enabled = pausable.any { !it.waiting },
              iconPath = if (paused) "expui/toolwindows/run.svg" else "expui/run/pause.svg",
            ) {
              session.pauseWatches(tab.id, pausable.map { it.id })
            }
            .takeIf { pausable.isNotEmpty() },
          MenuSeparator,
        ) + actions.entries(values, shown)
      },
      onIcon = { node -> shown?.let { actions.pins.toggle(it, node.id) } },
      onSelectRows = { session.selectDebugValues(tab.id, it) },
      onTrailingLink = { node, place ->
        val row = shown?.rows?.get(node.id)
        val watchPlace = row?.watch?.place
        if (watchPlace != null) session.open(watchPlace.path, watchPlace.line, 0)
        else if (row?.canEvaluateOnce == true) session.evaluatePausedWatch(tab.id, row.id)
        else
          row?.fullValue?.let { value ->
            if (value.popup) reading = session.fullDebugValue(value) to place.center - origin
            else scope.launch { session.fullDebugValue(value).collect {} }
          }
      },
      onClick = {
        // [shown] is still from before the click: its selection is the one the click found.
        val wasSelected = shown?.selected == it.id && shown.alsoSelected.isEmpty()
        if (wasSelected && shown.rows[it.id]?.watch != null) clicks.click(it.id)
      },
      placedRow = editing ?: tree.selected,
      onRowPlaced =
        editing?.let {
          { row, rendererX ->
            val top = row.positionInWindow() - origin
            editedAt = Offset(with(density) { rendererX.toPx() }, top.y + row.size.height / 2)
          }
        },
      rowModifier = { node ->
        Modifier.dragsToWatches(node.id, watchDrag) { own ->
          val values = shown?.valuesFor(node.id, tree).orEmpty().filter { it.canBeWatched }
          val add = { _: WatchDrag.Target ->
            session.watchDebugValues(tab.id, values.map { it.id })
          }
          when (values.size) {
            0 -> null
            1 -> {
              val text = values.single().text.joinToString("") { it.text }
              WatchDrag.Dragged(text, node.iconPaths.firstOrNull(), own, add)
            }
            // XDebuggerTreePanel.createDraggedImage.
            else ->
              WatchDrag.Dragged(
                IdeateBundle.message("debug.watch.dragged", values.size),
                iconPath = null,
                own = null,
                drop = add,
              )
          }
        }
      },
    )
    editedAt?.let { at ->
      if (editing == null) return@let
      shown?.rows?.get(editing)?.let {
        RowField(it, at, tab, state, session, maxWidth) { treeFocus.requestFocus() }
      }
    }
    reading?.let { (text, at) -> FullValuePopup(text, at, scheme) { reading = null } }
    if (tree.nodes.isEmpty())
      EmptyText(IdeateBundle.message("debug.variables.not.available"), Modifier.fillMaxSize())
  }
}

/**
 * The field in [value]'s row, whose middle and field start are at [at] of a tree [treeWidth] wide.
 * With [tree] the row is in a popup.
 */
@Composable
internal fun RowField(
  value: DebugValue,
  at: Offset,
  tab: DebugTab,
  state: SessionState,
  session: ClientSession,
  treeWidth: Dp,
  tree: ValueTree? = null,
  onClosed: () -> Unit,
) {
  // WatchInplaceEditor.getEditorBounds: after the icon, to the right edge; 34 high with the
  // combo's border of 3 around its frame.
  // XDebuggerTreeValueNodeInplaceEditor: a value's starts after the name and the " = ".
  val name = if (value.isWatch) "" else value.nameAndSeparator.joinToString("") { it.text }
  val measurer = rememberTextMeasurer()
  val style = LocalClientFonts.current.label()
  val nameWidth = remember(name, style, measurer) { measurer.measure(name, style).size.width }
  val density = LocalDensity.current
  val start = with(density) { (at.x + nameWidth).toDp() } + 23.dp
  WatchField(
    tab,
    value.id,
    state,
    session,
    treeWidth - start - 3.dp,
    Modifier.offset(start, with(density) { at.y.toDp() } - 14.dp),
    tree,
    onClosed,
  )
}

/**
 * `XWatchesViewImpl`'s mouse listener: a click on the watch that was already selected edits it,
 * once it can't be a double click any more, and not right after the tree got the focus.
 */
internal class WatchClicks(private val scope: CoroutineScope, private val edit: (Int) -> Unit) {
  var interval = 0L
  private var quiet: Job? = null
  private var waiting: Job? = null

  fun quiet() {
    quiet?.cancel()
    quiet = scope.launch { delay(interval) }
  }

  fun cancel() {
    waiting?.cancel()
  }

  fun click(row: Int) {
    val isSecond = waiting?.isActive == true
    cancel()
    if (isSecond || quiet?.isActive == true) return
    waiting = scope.launch {
      delay(interval)
      edit(row)
    }
  }
}

/** The rows as the tree draws them, in the theme's and the editor scheme's colours. */
internal fun DebugVariables.asTree(
  scheme: EditorScheme?,
  pinned: Set<PinnedMember> = emptySet(),
): ProjectTree {
  // Whole keys, so that IslandsTest finds them.
  fun theme(key: String) = Islands.color(key).toArgb().toLong()
  fun editor(key: String) = scheme?.style(listOf(listOf(key)))?.foreground
  // XDebuggerUIConstants and XValueTextRendererImpl.
  val colours =
    ValueStyle.entries.associateWith { style ->
      when (style) {
        ValueStyle.NAME -> theme("Debugger.Variables.valueForeground")
        ValueStyle.CHANGED_NAME -> theme("Debugger.Variables.changedValueForeground")
        ValueStyle.TYPE -> theme("Debugger.Variables.typeForeground")
        ValueStyle.MODIFYING -> theme("Debugger.Variables.modifyingValueForeground")
        ValueStyle.LOADING -> theme("Debugger.Variables.collectingDataForeground")
        ValueStyle.ERROR -> theme("Debugger.Variables.errorMessageForeground")
        ValueStyle.STRING -> editor("DEFAULT_STRING")
        ValueStyle.NUMBER -> editor("DEFAULT_NUMBER")
        ValueStyle.KEYWORD -> editor("DEFAULT_KEYWORD")
        ValueStyle.ESCAPE -> editor("DEFAULT_VALID_STRING_ESCAPE")
        ValueStyle.PLAIN,
        ValueStyle.COMMENT -> null
      }
    }
  val order =
    rows.values
      .sortedWith(compareBy({ it.place }, { it.order }, { !isPinned(it, pinned) }, { it.id }))
      .withIndex()
      .associate { (index, row) -> row.id to index }
  return ProjectTree(
    rows.mapValues { (id, row) ->
      TreeNode(
        id,
        row.parent,
        // The field over the value has a border around it that the value would show through.
        // XValueNodeImpl.updateText: the mark comes before the name.
        listOfNotNull(
          row.mark?.let { TextFragment("[${it.label}] ", BOLD, null, themed = it.color) },
        ) +
          (if (id == editing && !row.isWatch) row.nameAndSeparator else row.text).map {
            TextFragment(it.text, 0, colours[it.style], secondary = it.style == ValueStyle.COMMENT)
          },
        listOfNotNull(if (isPinned(row, pinned)) Pins.PINNED_ICON else row.iconPath),
        row.hasChildren,
        isDirectory = false,
        path = null,
        sortKey = order.getValue(id),
        trailingLink =
          // InlineWatchNodeImpl.getLink: it is always this one.
          row.watch?.place?.let { " ${it.path.substringAfterLast('/')}:${it.line + 1}" }
            ?: if (row.canEvaluateOnce) IdeateBundle.message("debug.watch.evaluate.once")
            else row.fullValue?.link,
        hoverIconPath =
          when {
            pinnedMember(row) == null -> null
            isPinned(row, pinned) -> Pins.PINNED_ICON
            else -> Pins.UNPINNED_ICON
          },
      )
    },
    expanded,
    selected,
    alsoSelected,
    anchor,
  )
}

/** What a press on [row] of [tree] is for: all selected values if it is one of them. */
internal fun DebugVariables.valuesFor(row: Int?, tree: ProjectTree): List<DebugValue> =
  (if (row in tree.selectedRows) tree.selectedRows else listOfNotNull(row)).mapNotNull(rows::get)

/** IntelliJ's `XFramesView`: the thread box, a line, and the selected thread's frames. */
@Composable
internal fun FramesView(
  next: DebugPause?,
  onSelect: (DebugFrame) -> Unit,
  modifier: Modifier,
  onAskDrop: (DebugFrame) -> Unit = {},
  onDrop: (DebugFrame) -> Unit = {},
  threadBox: @Composable (DebugPause, DebugThread) -> Unit,
) {
  val shown = heldBack(next, ready = next != null && !(next.framesLoading && next.frames.isEmpty()))
  Box(modifier) {
    Column(Modifier.fillMaxSize()) {
      shown?.thread?.takeIf { it.name.isNotEmpty() }?.let { threadBox(shown, it) }
      // Stays without a pause, as the variables' tree does.
      FrameList(
        shown ?: NO_PAUSE,
        onSelect,
        Modifier.fillMaxWidth().weight(1f),
        onAskDrop,
        onDrop,
      )
    }
    if (shown == null)
      EmptyText(IdeateBundle.message("debug.frames.not.available"), Modifier.fillMaxSize())
  }
}

private val NO_PAUSE = DebugPause(JsonNull, null, framesLoading = false)

/** IntelliJ's `XDebuggerFramesList`, with the `ListSpeedSearch` that `XFramesView` gives it. */
@Composable
internal fun FrameList(
  pause: DebugPause,
  onSelect: (DebugFrame) -> Unit,
  modifier: Modifier,
  onAskDrop: (DebugFrame) -> Unit = {},
  onDrop: (DebugFrame) -> Unit = {},
) {
  val fonts = LocalClientFonts.current
  val listState = rememberLazyListState()
  val focusRequester = remember { FocusRequester() }
  var focused by remember { mutableStateOf(false) }
  val selected = pause.frames.indexOfFirst { it.id == pause.frame }
  val search = remember { TreeSpeedSearch(searchesGreyText = true) }
  val nodes = remember(pause.frames) { pause.frames.mapIndexed(::searchedNode) }
  val matcher = remember(search.text) { search.matcher() }
  SideEffect {
    search.rows = nodes
    search.selectedId = selected
    search.select = { node -> pause.frames.getOrNull(node.id)?.let(onSelect) }
    search.focusTree = focusRequester::requestFocus
  }
  val searches = LocalTreeSpeedSearches.current
  DisposableEffect(search, searches) {
    searches?.add(search)
    onDispose { searches?.remove(search) }
  }
  // As in ProjectTreeView: not in onFocusChanged (issue 857).
  LaunchedEffect(focused) { if (!focused) search.focusLeft() }
  var hovered by remember { mutableStateOf<FrameHover?>(null) }
  // The row with Reset Frame's arrow: the one under the mouse, without one the selected row.
  val arrow = hovered?.index ?: selected
  pause.frames.getOrNull(arrow)?.let { frame ->
    LaunchedEffect(frame.id, frame.canDrop) { if (frame.canDrop == null) onAskDrop(frame) }
  }
  val clipboard = LocalClipboardManager.current
  // XDebugger.Frames.Tree.Popup, for the selected row: a right click selects its row first.
  val menu = {
    listOf(
      MenuItem(
        IdeateBundle.message("debug.reset.frame"),
        ActionMenus.shortcutText(RESET_FRAME),
        enabled = pause.currentFrame?.canDrop == true,
        iconPath = RESET_FRAME_ICON,
      ) {
        pause.currentFrame?.let(onDrop)
      },
      MenuItem(IdeateBundle.message("debug.copy.stack")) {
        clipboard.setText(AnnotatedString(pause.stackText()))
      },
    )
  }
  LaunchedEffect(selected) {
    val visible = listState.layoutInfo.visibleItemsInfo
    if (selected >= 0 && visible.isNotEmpty() && visible.none { it.index == selected })
      // scrollToItem would lay the list out at once, inside the composition that starts this.
      listState.requestScrollToItem(selected)
  }
  Box(
    modifier
      .onFocusChanged { focused = it.hasFocus }
      // Before the list's keys: Backspace resets a frame on macOS.
      .onPreviewKeyEvent(search::onKey)
      .onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.isDelete()) {
          pause.frames.getOrNull(selected)?.takeIf { it.canDrop == true }?.let(onDrop)
          return@onPreviewKeyEvent true
        }
        val next =
          when {
            event.type != KeyEventType.KeyDown || event.hasModifiers() -> null
            event.key == Key.DirectionDown -> selected + 1
            event.key == Key.DirectionUp -> selected - 1
            else -> null
          } ?: return@onPreviewKeyEvent false
        pause.frames.getOrNull(next)?.let { onSelect(it) }
        true
      },
  ) {
    LazyColumn(
      Modifier.fillMaxSize().focusRequester(focusRequester).focusable(),
      listState,
      PaddingValues(vertical = 4.dp),
    ) {
      items(pause.frames.size) { index ->
        val frame = pause.frames[index]
        if (frame.separatorAbove) GroupHeaderSeparator(frame.caption, hideLine = index == 0)
        val canDrop = index == arrow && frame.canDrop == true
        ContextMenuArea(
          menu,
          onOpen = { _, _ ->
            focusRequester.requestFocus()
            if (index != selected) onSelect(frame)
          },
        ) {
          FrameRow(
            frame,
            if (matcher == null) frame.text else search.marked(nodes[index], matcher),
            index == selected,
            focused,
            // The frames that Reset Frame would leave.
            goes =
              hovered?.let { it.onIcon && index <= it.index } == true &&
                pause.frames.getOrNull(arrow)?.canDrop == true,
            onHover = { onIcon ->
              if (onIcon != null) hovered = FrameHover(index, onIcon)
              else if (hovered?.index == index) hovered = null
            },
            onDrop = { onDrop(frame) }.takeIf { canDrop },
          ) {
            focusRequester.requestFocus()
            onSelect(frame)
          }
        }
      }
      if (pause.framesLoading)
        item { ListText(IdeateBundle.message("debug.loading"), fonts.label(Islands.textSecondary)) }
      pause.framesError?.let { item { ListText(it, fonts.label(Islands.textError)) } }
    }
    if (search.text != null)
      TreeSpeedSearchField(
        search,
        hasMatch =
          remember(nodes, matcher) { matcher == null || nodes.any { search.matches(it, matcher) } },
        onEnter = {},
      )
  }
}

/** `XFramesView.getStackFramePresentableText`: all of the row's text. */
private fun searchedNode(position: Int, frame: DebugFrame) =
  TreeNode(
    position,
    null,
    frame.text,
    emptyList(),
    hasChildren = false,
    isDirectory = false,
    path = null,
    position,
  )

/** `CommonShortcuts.getDelete()`; a Mac's Delete key is Backspace. */
internal fun KeyEvent.isDelete() =
  !hasModifiers() && (key == Key.Delete || IS_MAC && key == Key.Backspace)

internal fun KeyEvent.hasModifiers() =
  isAltPressed || isCtrlPressed || isMetaPressed || isShiftPressed

@Composable
private fun ListText(text: String, style: TextStyle) =
  Box(Modifier.height(FRAME_ROW_HEIGHT).padding(start = FRAME_TEXT_INSET), Alignment.CenterStart) {
    BasicText(text, style = style, maxLines = 1)
  }

private val FRAME_ROW_HEIGHT = 24.dp
private val FRAME_SELECTION_INSET = 8.dp
private val FRAME_TEXT_INSET = 16.dp

/** The row under the mouse, and whether the mouse is on its icon (`isIconHovered`). */
private data class FrameHover(val index: Int, val onIcon: Boolean)

/** Tells whether the mouse is on the row's icon, null once it has left the row. */
private fun Modifier.frameHover(onHover: (Boolean?) -> Unit) =
  pointerInput(Unit) {
    awaitPointerEventScope {
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.first()
        if (change.type != PointerType.Mouse) continue
        val icon = FRAME_TEXT_INSET.toPx()..(FRAME_TEXT_INSET + 16.dp).toPx()
        onHover(if (event.type == PointerEventType.Exit) null else change.position.x in icon)
      }
    }
  }

@Composable
private fun FrameRow(
  frame: DebugFrame,
  text: List<TextFragment>,
  selected: Boolean,
  focused: Boolean,
  goes: Boolean,
  onHover: (Boolean?) -> Unit,
  onDrop: (() -> Unit)?,
  onClick: () -> Unit,
) {
  val currentOnHover by rememberUpdatedState(onHover)
  val icon = frame.iconPath?.let { LocalIcons.current.painter(it) }
  Row(
    Modifier.fillMaxWidth()
      .height(FRAME_ROW_HEIGHT)
      .background(frame.background?.takeIf { !goes }?.color() ?: Color.Transparent)
      .frameHover { currentOnHover(it) }
      .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
      .padding(horizontal = FRAME_SELECTION_INSET)
      .background(
        when {
          !selected && goes ->
            Islands.color(if (focused) "List.hoverBackground" else "List.hoverInactiveBackground")
          !selected -> Color.Transparent
          focused -> Islands.selectionBackground
          else -> Islands.selectionInactiveBackground
        },
        RoundedCornerShape(4.dp),
      )
      .padding(horizontal = FRAME_TEXT_INSET - FRAME_SELECTION_INSET),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // Kept free without an icon too, as IntelliJ's empty icon does.
    if (onDrop == null)
      Box(Modifier.size(16.dp)) { icon?.let { Image(it, null, Modifier.size(16.dp)) } }
    else ResetFrameArrow(selected && goes, onDrop)
    Spacer(Modifier.width(4.dp))
    val label = buildAnnotatedString {
      for (fragment in text) {
        // ColoredListCellRenderer.append: a selected row's text is all in the selection's colour.
        val color = fragment.themed?.takeIf { !selected }?.color()
        val start = length
        withStyle(
          SpanStyle(
            color = if (fragment.searchMatch) Islands.searchMatchText else color ?: Islands.text,
            fontWeight = if (fragment.style and 1 != 0) FontWeight.SemiBold else null,
            fontStyle = if (fragment.style and 2 != 0) FontStyle.Italic else null,
          ),
        ) {
          append(fragment.text)
        }
        if (fragment.searchMatch) addStringAnnotation(SEARCH_MATCH, "", start, length)
      }
    }
    var laidOut by remember { mutableStateOf<TextLayoutResult?>(null) }
    BasicText(
      label,
      Modifier.drawBehind { laidOut?.let { drawSearchMatches(it, label, FRAME_ROW_HEIGHT) } },
      style = LocalClientFonts.current.label(),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      onTextLayout = { laidOut = it },
    )
  }
}

/** `XDebuggerPopFrameIcon`, in the place of the frame's icon. */
@Composable
private fun ResetFrameArrow(filled: Boolean, onDrop: () -> Unit) {
  val name = IdeateBundle.message("debug.reset.frame")
  HelpTooltip(name, TooltipAlignment.BOTTOM) {
    Box(
      Modifier.size(16.dp, FRAME_ROW_HEIGHT)
        .pointerHoverIcon(PointerIcon.Hand)
        .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDrop),
      Alignment.Center,
    ) {
      LocalIcons.current.painter(RESET_FRAME_ICON)?.let {
        val fill = if (filled) Islands.text.copy(alpha = 0.2f) else Color.Transparent
        Image(it, name, Modifier.size(16.dp).background(fill, RoundedCornerShape(2.5.dp)))
      }
    }
  }
}

/** The thread box (`XDebuggerEmbeddedComboBox`): the other threads are asked for when it opens. */
@Composable
private fun ThreadBox(
  tab: DebugTab,
  thread: DebugThread,
  pause: DebugPause,
  session: ClientSession,
  libraryFrames: Boolean,
) {
  val icons = LocalIcons.current
  var open by remember { mutableStateOf(false) }
  DisposableEffect(open, session) {
    session.chooseDebugThread(open)
    onDispose { session.chooseDebugThread(false) }
  }
  BoxWithConstraints {
    Row(
      Modifier.fillMaxWidth()
        .height(32.dp)
        .clickable(remember { MutableInteractionSource() }, indication = null) { open = true }
        .padding(start = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      thread.iconPath?.let(icons::painter)?.let { Image(it, null, Modifier.size(16.dp)) }
      Spacer(Modifier.width(4.dp))
      BoxWithConstraints(Modifier.weight(1f)) {
        val measurer = rememberTextMeasurer()
        val style = LocalClientFonts.current.label()
        val name =
          remember(thread.name, constraints.maxWidth, style, measurer) {
            trimCenter(thread.name, constraints.maxWidth) {
              measurer.measure(it, style, maxLines = 1, softWrap = false).size.width
            }
          }
        BasicText(name, style = style, maxLines = 1, softWrap = false)
      }
      if (tab.libraryFilter) {
        // `ShowLibraryFramesAction`, on while the libraries' frames are folded.
        IconButton(
          "expui/general/filter.svg",
          if (libraryFrames) IdeateBundle.message("debug.hide.library.frames")
          else IdeateBundle.message("debug.show.all.frames"),
          onClick = { session.showLibraryFrames(!libraryFrames) },
          size = 24.dp,
          width = 26.dp,
          selected = !libraryFrames,
        )
        Spacer(Modifier.width(7.dp))
      }
      Box(Modifier.size(30.dp, 32.dp), Alignment.Center) {
        icons.painter("expui/general/chevronDown.svg")?.let {
          Image(it, null, Modifier.size(16.dp))
        }
      }
    }
    if (open) {
      val list =
        remember(pause.threads, pause.threadsLoading) {
          val rows = pause.threads.map { PopupRow(it.iconPath, it.name) }
          val loading = PopupRow(null, IdeateBundle.message("debug.loading"))
          PopupList(if (pause.threadsLoading) rows + loading else rows, listPopup = true).also {
            it.selected = pause.threads.indexOfFirst { each -> each.id == thread.id }
          }
        }
      AppPopup(DropDownPosition(beside = false), onDismissRequest = { open = false }) {
        ClientListPopupView(
          list,
          onChoose = { row ->
            pause.threads.getOrNull(list.rows.indexOf(row))?.let {
              session.selectDebugThread(tab.id, it)
              open = false
            }
          },
          onCancel = { open = false },
          width = maxWidth,
          // JComboBox.setMaximumRowCount's default in IntelliJ's ComboBox.
          maximumRows = 8,
          plainInset = 0.dp,
        )
      }
    }
  }
  Spacer(Modifier.fillMaxWidth().height(1.dp).background(Islands.toolbarSeparator))
}

/** Ten buttons, two lines and the insets: `7 + 2 × 26 + 7 + 5 × 26 + 7 + 3 × 26 + 7`. */
private val DEBUG_TOOLBAR_WIDTH = 288.dp

/**
 * The rows of the toolbar's ⋮ (`XDebugger.ToolWindow.TopToolbar3.Extra`) that Ideate can run, in
 * IntelliJ's order. The Run menu's rows say their names and when they are on.
 */
internal fun moreDebugEntries(
  state: SessionState,
  run: (actionId: String) -> Unit,
): List<MenuEntry> {
  fun row(actionId: String, icon: String): MenuItem {
    val row = MainMenuClientItems.ROWS.first { it.actionId == actionId }
    return MenuItem(
      row.label,
      ActionMenus.shortcutText(actionId),
      enabled = row.on?.test?.invoke(state) == true,
      iconPath = icon,
      id = actionId,
    ) {
      run(actionId)
    }
  }
  return listOf(
    row("ForceStepOver", "expui/run/forceStepOver.svg"),
    row("ForceStepInto", "expui/run/forceStepInto.svg"),
    row(SMART_STEP_INTO, "expui/run/smartStepInto.svg"),
    MenuSeparator,
    row(RUN_TO_CURSOR, "expui/run/runToCursor.svg"),
    row(FORCE_RUN_TO_CURSOR, "expui/run/forceRunToCursor.svg"),
    MenuSeparator,
    row("ShowExecutionPoint", "expui/run/showCurrentFrame.svg"),
    MenuSeparator,
    row(EVALUATE_EXPRESSION, "expui/run/evaluateExpression.svg"),
    row(RESET_FRAME, RESET_FRAME_ICON),
  )
}

private const val RESET_FRAME_ICON = "actions/inlineDropFrame.svg"

/** Stop, Resume, Pause and the steps; each is there all the time and works when it can. */
internal fun debugToolbar(
  tab: DebugTab,
  session: ClientSession,
  disconnected: Boolean,
): List<MenuEntry> {
  // Off while there is no connection: a click would act on the program once it is back.
  val tab = if (disconnected) tab.copy(stopped = true, paused = false) else tab
  return listOf(
    MenuItem(
      IdeateBundle.message("debug.rerun", tab.name),
      enabled = !disconnected && tab.rerunIconPath != null && !tab.starting && !tab.stopping,
      iconPath = tab.rerunIconPath ?: "expui/run/restartDebug.svg",
      onClick = { session.debugRerun(tab.id) },
    ),
    MenuItem(
      IdeateBundle.message("debug.stop", tab.name),
      enabled = !tab.stopped,
      iconPath = "expui/run/stop.svg",
      onClick = { session.debugStop(tab.id) },
    ),
    MenuSeparator,
    MenuItem(
      IdeateBundle.message("debug.resume"),
      enabled = tab.paused,
      iconPath = "expui/run/resume.svg",
      onClick = { session.debugResume(tab.id) },
    ),
    MenuItem(
      IdeateBundle.message("debug.pause"),
      enabled = !tab.paused && !tab.stopped && tab.canPause,
      iconPath = "expui/run/pause.svg",
      onClick = { session.debugPause(tab.id) },
    ),
    MenuItem(
      IdeateBundle.message("debug.step.over"),
      enabled = tab.paused && tab.canStepOver,
      iconPath = "expui/run/stepOver.svg",
      onClick = { session.debugStepOver(tab.id) },
    ),
    MenuItem(
      IdeateBundle.message("debug.step.into"),
      enabled = tab.paused,
      iconPath = "expui/run/stepInto.svg",
      onClick = { session.debugStepInto(tab.id) },
    ),
    MenuItem(
      IdeateBundle.message("debug.step.out"),
      enabled = tab.paused && tab.canStepOut,
      iconPath = "expui/run/stepOut.svg",
      onClick = { session.debugStepOut(tab.id) },
    ),
    MenuSeparator,
    MenuItem(
      IdeateBundle.message("debug.view.breakpoints"),
      enabled = !disconnected,
      iconPath = "expui/run/viewBreakpoints.svg",
      onClick = { session.viewBreakpoints() },
    ),
    MenuItem(
      IdeateBundle.message("debug.mute.breakpoints"),
      enabled = !disconnected,
      iconPath = "expui/run/muteBreakpoints.svg",
      checked = tab.muted,
      onClick = { session.muteBreakpoints(tab.id, !tab.muted) },
    ),
  )
}

private const val NEW_WATCH = "XDebugger.NewWatch"

/** `XWatchesViewImpl`: in the tree of variables New… adds a watch too. */
internal fun KeyEvent.isNewWatch() = isKeyOf(NEW_WATCH) || isKeyOf(NEW_ELEMENT)

/** The action whose keys Remove Watch has (`use-shortcut-of`). */
private const val REMOVE_WATCH_KEYS = "\$Delete"

/**
 * `ViewAsGroup` with the renderers that all Java values of [selected] have. It can't be opened
 * while no renderer fits, as an IntelliJ group without entries. [onRenderer] with null is Auto.
 */
internal fun viewAs(
  selected: List<DebugValue>,
  onCreate: (row: Int) -> Unit,
  onRenderer: (rows: List<Int>, JavaRenderer?) -> Unit,
): SubMenu? {
  val values = selected.filter { it.isJava }
  if (values.isEmpty()) return null
  val rows = values.map { it.id }
  val common =
    values.first().renderers.filter { renderer ->
      values.all { value -> value.renderers.any { it.id == renderer.id } }
    }
  val auto =
    MenuItem(IdeateBundle.message("debug.view.as.auto")) { onRenderer(rows, null) }
      .takeIf { common.size > 1 }
  val renderers = common.map { renderer ->
    val isUsed = values.all { it.renderer?.id == renderer.id }
    MenuItem(renderer.name, checked = isUsed) { if (!isUsed) onRenderer(rows, renderer) }
  }
  // CreateRendererAction is there for one value only.
  val create =
    values.singleOrNull()?.let { value ->
      MenuItem(IdeateBundle.message("debug.view.as.create")) { onCreate(value.id) }
    }
  return SubMenu(
    IdeateBundle.message("debug.view.as"),
    if (renderers.isEmpty()) emptyList()
    else
      listOfNotNull(
        create,
        MenuSeparator.takeIf { create != null && auto != null },
        auto,
        MenuSeparator.takeIf { create != null || auto != null },
      ) + renderers,
    enabled = renderers.isNotEmpty(),
  )
}
