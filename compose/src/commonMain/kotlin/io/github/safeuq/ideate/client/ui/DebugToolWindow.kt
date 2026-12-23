package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DebugFrame
import io.github.safeuq.ideate.client.session.DebugPause
import io.github.safeuq.ideate.client.session.DebugTab
import io.github.safeuq.ideate.client.session.DebugThread
import io.github.safeuq.ideate.client.session.DebugVariables
import io.github.safeuq.ideate.client.session.DebugView
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.session.ValueStyle
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.GroupHeaderSeparator
import io.github.safeuq.ideate.client.ui.component.SplitPane
import io.github.safeuq.ideate.client.ui.lux.LuxPaneView
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import kotlinx.coroutines.delay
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
        debugToolbar(tab, session, state.disconnected),
        Modifier.weight(1f, fill = false).widthIn(max = DEBUG_TOOLBAR_WIDTH),
        buttonSize = DpSize(26.dp, 24.dp),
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
    val console = state.debugConsoles[consoleId]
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

/**
 * The part of the split the frames have. shortcut:
 * `debugger.layout.watches.defaultThreadsProportion` is kept until Ideate quits, until Ideate has a
 * place for such app-wide settings.
 */
private var framesProportion by mutableFloatStateOf(0.2f)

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
  SplitPane(
    stacked,
    framesProportion,
    onProportion = { framesProportion = it },
    modifier,
    gap = 1.dp,
    gapColor = Islands.toolbarSeparator,
    first = {
      FramesView(tab.pause, { session.selectDebugFrame(tab.id, it) }, Modifier.fillMaxSize()) {
        pause,
        thread ->
        ThreadBox(tab.id, thread, pause, session)
      }
    },
    second = { VariablesView(tab, state.scheme, session, scroll, Modifier.fillMaxSize()) },
  )
}

/** The variables' tree, or the backend's words for what the program does while it runs. */
@Composable
private fun VariablesView(
  tab: DebugTab,
  scheme: EditorScheme?,
  session: ClientSession,
  scroll: SidewaysScroll,
  modifier: Modifier,
) {
  val variables = tab.pause?.variables
  val shown = heldBack(variables, ready = variables?.settled == true)
  val message = tab.message?.takeIf { tab.pause == null }
  val theme = LafManager.currentTheme
  val tree =
    remember(shown, message, scheme, theme) {
      shown?.asTree(scheme) ?: message?.let(::messageTree) ?: ProjectTree()
    }
  // The tree stays while it is empty: the focus in it would go with it, and the keys with that.
  Box(modifier) {
    ProjectTreeView(
      tree,
      onToggle = { session.toggleDebugValue(tab.id, it.id) },
      onSelect = { session.selectDebugValue(tab.id, it.id) },
      onOpen = { session.moreDebugValues(tab.id, it.id) },
      Modifier.fillMaxSize(),
      scroll,
    )
    if (tree.nodes.isEmpty())
      EmptyText(IdeateBundle.message("debug.variables.not.available"), Modifier.fillMaxSize())
  }
}

/** `XValueContainerNode.setInfoMessage`: one row with the information icon. */
private fun messageTree(message: String) =
  ProjectTree(
    mapOf(
      0 to
        TreeNode(
          0,
          null,
          listOf(TextFragment(message, 0, null)),
          listOf("expui/status/info.svg"),
          hasChildren = false,
          isDirectory = false,
          path = null,
          sortKey = 0,
        ),
    ),
  )

/** The rows as the tree draws them, in the theme's and the editor scheme's colours. */
internal fun DebugVariables.asTree(scheme: EditorScheme?): ProjectTree {
  fun theme(name: String) = Islands.color("Debugger.Variables.$name").toArgb().toLong()
  fun editor(key: String) = scheme?.style(listOf(listOf(key)))?.foreground
  // XDebuggerUIConstants and XValueTextRendererImpl.
  val colours =
    ValueStyle.entries.associateWith { style ->
      when (style) {
        ValueStyle.NAME -> theme("valueForeground")
        ValueStyle.CHANGED_NAME -> theme("changedValueForeground")
        ValueStyle.TYPE -> theme("typeForeground")
        ValueStyle.LOADING -> theme("collectingDataForeground")
        ValueStyle.ERROR -> theme("errorMessageForeground")
        ValueStyle.STRING -> editor("DEFAULT_STRING")
        ValueStyle.NUMBER -> editor("DEFAULT_NUMBER")
        ValueStyle.KEYWORD -> editor("DEFAULT_KEYWORD")
        ValueStyle.ESCAPE -> editor("DEFAULT_VALID_STRING_ESCAPE")
        ValueStyle.PLAIN,
        ValueStyle.COMMENT -> null
      }
    }
  return ProjectTree(
    rows.mapValues { (id, row) ->
      TreeNode(
        id,
        row.parent,
        row.text.map {
          TextFragment(it.text, 0, colours[it.style], secondary = it.style == ValueStyle.COMMENT)
        },
        listOfNotNull(row.iconPath),
        row.hasChildren,
        isDirectory = false,
        path = null,
        sortKey = row.place.ordinal,
      )
    },
    expanded,
    selected,
  )
}

/** IntelliJ's `XFramesView`: the thread box, a line, and the selected thread's frames. */
@Composable
internal fun FramesView(
  next: DebugPause?,
  onSelect: (DebugFrame) -> Unit,
  modifier: Modifier,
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
      )
    }
    if (shown == null)
      EmptyText(IdeateBundle.message("debug.frames.not.available"), Modifier.fillMaxSize())
  }
}

private val NO_PAUSE = DebugPause(JsonNull, null, framesLoading = false)

/** IntelliJ's `XDebuggerFramesList`. */
@Composable
internal fun FrameList(pause: DebugPause, onSelect: (DebugFrame) -> Unit, modifier: Modifier) {
  val fonts = LocalClientFonts.current
  val listState = rememberLazyListState()
  val focusRequester = remember { FocusRequester() }
  var focused by remember { mutableStateOf(false) }
  val selected = pause.frames.indexOfFirst { it.id == pause.frame }
  LaunchedEffect(selected) {
    val visible = listState.layoutInfo.visibleItemsInfo
    if (selected >= 0 && visible.isNotEmpty() && visible.none { it.index == selected })
      listState.scrollToItem(selected)
  }
  LazyColumn(
    modifier
      .focusRequester(focusRequester)
      .onFocusChanged { focused = it.hasFocus }
      .focusable()
      .onPreviewKeyEvent { event ->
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
    listState,
    PaddingValues(vertical = 4.dp),
  ) {
    items(pause.frames.size) { index ->
      val frame = pause.frames[index]
      if (frame.separatorAbove) GroupHeaderSeparator(frame.caption, hideLine = index == 0)
      FrameRow(frame, index == selected, focused) {
        focusRequester.requestFocus()
        onSelect(frame)
      }
    }
    if (pause.framesLoading)
      item { ListText(IdeateBundle.message("debug.loading"), fonts.label(Islands.textSecondary)) }
    pause.framesError?.let { item { ListText(it, fonts.label(Islands.textError)) } }
  }
}

private fun KeyEvent.hasModifiers() =
  isAltPressed || isCtrlPressed || isMetaPressed || isShiftPressed

@Composable
private fun ListText(text: String, style: TextStyle) =
  Box(Modifier.height(FRAME_ROW_HEIGHT).padding(start = FRAME_TEXT_INSET), Alignment.CenterStart) {
    BasicText(text, style = style, maxLines = 1)
  }

private val FRAME_ROW_HEIGHT = 24.dp
private val FRAME_SELECTION_INSET = 8.dp
private val FRAME_TEXT_INSET = 16.dp

@Composable
private fun FrameRow(frame: DebugFrame, selected: Boolean, focused: Boolean, onClick: () -> Unit) {
  val icon = frame.iconPath?.let { LocalIcons.current.painter(it) }
  Row(
    Modifier.fillMaxWidth()
      .height(FRAME_ROW_HEIGHT)
      .background(frame.background?.let { Color(it) } ?: Color.Transparent)
      .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
      .padding(horizontal = FRAME_SELECTION_INSET)
      .background(
        when {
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
    Box(Modifier.size(16.dp)) { icon?.let { Image(it, null, Modifier.size(16.dp)) } }
    Spacer(Modifier.width(4.dp))
    BasicText(
      buildAnnotatedString {
        for (fragment in frame.text) {
          // A selected row's text is all in the selection's colour while the list has the focus.
          val color = fragment.foreground?.takeIf { !(selected && focused) }?.let { Color(it) }
          withStyle(
            SpanStyle(
              color = color ?: Islands.text,
              fontWeight = if (fragment.style and 1 != 0) FontWeight.SemiBold else null,
              fontStyle = if (fragment.style and 2 != 0) FontStyle.Italic else null,
            ),
          ) {
            append(fragment.text)
          }
        }
      },
      style = LocalClientFonts.current.label(),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

/** The thread box (`XDebuggerEmbeddedComboBox`): the other threads are asked for when it opens. */
@Composable
private fun ThreadBox(
  tabId: String,
  thread: DebugThread,
  pause: DebugPause,
  session: ClientSession,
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
      BasicText(
        thread.name,
        Modifier.weight(1f),
        style = LocalClientFonts.current.label(),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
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
              session.selectDebugThread(tabId, it)
              open = false
            }
          },
          onCancel = { open = false },
          width = maxWidth,
          // JComboBox.setMaximumRowCount's default in IntelliJ's ComboBox.
          maximumRows = 8,
        )
      }
    }
  }
  Spacer(Modifier.fillMaxWidth().height(1.dp).background(Islands.toolbarSeparator))
}

/** Eight buttons, two lines and the insets: `7 + 2 × 26 + 7 + 5 × 26 + 7 + 26 + 7`. */
private val DEBUG_TOOLBAR_WIDTH = 236.dp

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
      IdeateBundle.message("debug.mute.breakpoints"),
      enabled = !disconnected,
      iconPath = "expui/run/muteBreakpoints.svg",
      checked = tab.muted,
      onClick = { session.muteBreakpoints(tab.id, !tab.muted) },
    ),
  )
}
