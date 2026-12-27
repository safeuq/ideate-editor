package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.BackgroundTask
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.Crumb
import io.github.safeuq.ideate.client.session.CrumbBar
import io.github.safeuq.ideate.client.session.NO_CRUMB_NODE
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.RowInsets
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.StatusWidget
import io.github.safeuq.ideate.client.session.isOfFile
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.DeterminateHorizontalProgressBar
import io.github.safeuq.ideate.client.ui.component.IndeterminateHorizontalProgressBar
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.ZoomedLayer
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.stringWidth
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText

/**
 * IntelliJ's status bar in the new UI (`IdeStatusBarImpl`, docs/status-bar.md): the breadcrumbs on
 * the left (`NavBar`), the info text or the newest background task in the middle
 * (`InfoAndProgressPanel`), and the backend's widgets on the right (Position, LF, UTF-8, indent,
 * read-only). On a phone held upright ([narrow]) the breadcrumbs are the editor's footer instead
 * ([EditorBreadcrumbs]), and the bar scrolls sideways: the task's short bar, then Position and the
 * rest. Sizes are IntelliJ's for mouse and touch alike.
 */
@Composable
fun StatusBar(
  state: SessionState,
  session: ClientSession,
  /**
   * A notice or the session's failure; shown while no task runs. When it is empty, the last log
   * line, a debugging aid; not on a phone ([narrow]), so Position stays in view.
   */
  info: String,
  infoIsError: Boolean,
  /** The answer to a key or click: for its few seconds it goes before a running task. */
  infoIsNotice: Boolean = false,
  narrow: Boolean,
  windowFocused: Boolean,
  modifier: Modifier = Modifier,
  /** A window with only editors: nothing but the file's widgets and the notices. */
  isOnlyFile: Boolean = false,
) {
  var processesShown by remember { mutableStateOf(false) }
  val tasks = if (isOnlyFile) emptyList() else state.tasks
  if (tasks.isEmpty()) processesShown = false
  val progress = if (infoIsNotice) null else inlineProgress(tasks, processesShown)
  val bar = Modifier.fillMaxWidth().height(Look.height).padding(horizontal = Look.barInset)
  // The Box makes the bar the Processes popup's anchor, so the popup sits just above it.
  Box(
    modifier
      .fillMaxWidth()
      .alpha(if (Islands.isIslands && !windowFocused) Islands.inactiveAlpha else 1f),
  ) {
    if (narrow) {
      Row(
        bar.horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (progress != null)
          InlineProgressPanel(
            progress,
            withText = false,
            session,
            onClick = { processesShown = !processesShown },
          )
        else if (info.isNotEmpty())
          Info(info, infoIsError, Modifier.widthIn(max = Look.narrowInfoWidth))
        // Position first, as the one widget a phone needs most; the rest after it.
        val widgets = state.shownStatusWidgets.sortedBy { if (it.id == "Position") 0 else 1 }
        for (widget in widgets) Widget(widget, session)
      }
    } else {
      Row(bar, verticalAlignment = Alignment.CenterVertically) {
        // The breadcrumbs take the free space; the task or the info text sits before the widgets,
        // at its own width (at most Look.infoMaxWidth), as InfoAndProgressPanel does.
        Box(Modifier.weight(1f)) { if (!isOnlyFile) Breadcrumbs(state, session, Modifier) }
        if (progress != null)
          InlineProgressPanel(
            progress,
            withText = true,
            session,
            onClick = { processesShown = !processesShown },
            // InfoAndProgressPanelImpl's wrapper: JBUI.Borders.empty(0, 40, 0, 4).
            modifier = Modifier.padding(start = 40.dp, end = 4.dp),
          )
        else {
          val place = Modifier.padding(horizontal = Look.gap).widthIn(max = Look.infoMaxWidth)
          if (info.isNotEmpty()) Info(info, infoIsError, place)
          else if (!isOnlyFile) LastLogLine(session, place)
        }
        for (widget in state.shownStatusWidgets) if (!isOnlyFile || isOfFile(widget))
          Widget(widget, session)
      }
    }
    if (processesShown && tasks.isNotEmpty())
      ProcessesPopup(tasks, session, onDismiss = { processesShown = false })
  }
}

/**
 * The breadcrumbs as the editor island's footer on a phone held upright, where the status bar has
 * no room for them, as IntelliJ can put its editor breadcrumbs below the editor (Settings › Editor
 * › General › Breadcrumbs › Bottom). The status bar's height and crumbs; the end stays in view.
 * Above them a 1 dp line in [borderColor], as `BreadcrumbsXmlWrapper` draws in the new UI
 * (`insetsTop(1)` in the scheme's `BREADCRUMBS_BORDER_COLOR`).
 */
@Composable
fun EditorBreadcrumbs(
  state: SessionState,
  session: ClientSession,
  borderColor: Color,
  modifier: Modifier = Modifier,
) {
  if (state.shownBreadcrumbs.isEmpty()) return
  Column(modifier.fillMaxWidth()) {
    EditorBorder(borderColor)
    Box(
      Modifier.fillMaxWidth().height(Look.footerHeight).padding(horizontal = Look.footerInset),
      contentAlignment = Alignment.CenterStart,
    ) {
      Breadcrumbs(state, session, Modifier)
    }
  }
}

/**
 * A 1 dp line across the editor island, drawn as the gutter's line is (EditorView): a 1 dp stroke
 * centred half a dp in, so both look the same at any density.
 */
@Composable
internal fun EditorBorder(color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier.fillMaxWidth().height(1.dp)) {
    val y = 0.5.dp.toPx()
    drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
  }
}

/**
 * IntelliJ's status bar breadcrumbs (`NavBarItemComponent`): icon and text, 4 dp apart, inside a
 * 2/4 dp padding that takes the hover fill, a chevron before every crumb but the first. A tap lists
 * the crumb's children; a file or member there opens in the editor, a folder becomes the last crumb
 * and lists its own. When they don't fit, the start is cut and the end (the file and member) stays.
 *
 * With a crumb selected and no list open, the bar takes the keys itself.
 */
@Composable
private fun Breadcrumbs(state: SessionState, session: ClientSession, modifier: Modifier) {
  val crumbs = state.shownBreadcrumbs
  if (crumbs.isEmpty()) return
  val scroll = rememberScrollState()
  LaunchedEffect(crumbs, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
  val focus = remember { FocusRequester() }
  var isFocused by remember { mutableStateOf(false) }
  val bar = state.crumbBar
  val takesKeys = bar?.hasKeyboard == true && bar.items == null
  LaunchedEffect(takesKeys) { if (takesKeys) runCatching { focus.requestFocus() } }
  Row(
    modifier
      .onKeyEvent { takesKeys && it.type == KeyEventType.KeyDown && crumbKey(it.key, bar, session) }
      .onFocusChanged {
        // The keyboard went elsewhere, e.g. to the editor with Escape. An opening list takes it
        // too.
        if (isFocused && !it.isFocused && session.state.value.crumbBar?.items == null)
          session.closeCrumbBar()
        isFocused = it.isFocused
      }
      .focusRequester(focus)
      .focusable(takesKeys)
      .horizontalScroll(scroll),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    crumbs.forEachIndexed { index, crumb ->
      if (index > 0) Icon("expui/general/chevronRight.svg", null)
      // Only the first, the last and those in a file have an icon (`effectiveIcon`).
      val hasIcon = index == 0 || index == crumbs.lastIndex || crumb.inFile
      CrumbItem(index, if (hasIcon) crumb else crumb.copy(iconPath = null), bar, session)
    }
  }
}

/** The keys of `NavBarActionHandlerImpl`, in the bar and in an open list; true when taken. */
// shortcut: fixed keys, not those the keymap has for EditorLeft etc., read it when a keymap that
// moves the caret with other keys (Emacs) matters here.
private fun crumbKey(key: Key, bar: CrumbBar?, session: ClientSession): Boolean {
  if (bar == null) return false
  when (key) {
    Key.DirectionLeft -> session.selectCrumb(bar.selected - 1)
    Key.DirectionRight -> session.selectCrumb(bar.selected + 1)
    Key.MoveHome -> session.selectCrumb(0)
    Key.MoveEnd -> session.selectCrumb(bar.crumbs.lastIndex)
    Key.DirectionUp,
    Key.DirectionDown,
    Key.Enter,
    Key.NumPadEnter -> session.openCrumb(bar.selected)
    else -> return false
  }
  return true
}

@Composable
private fun CrumbItem(index: Int, crumb: Crumb, bar: CrumbBar?, session: ClientSession) {
  val fonts = LocalClientFonts.current
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val selected = bar?.selected == index
  val active = selected && bar?.hasKeyboard == true && bar.items == null
  val intoView = remember { BringIntoViewRequester() }
  LaunchedEffect(selected) { if (selected) intoView.bringIntoView() }
  Box(Modifier.bringIntoViewRequester(intoView)) {
    Row(
      Modifier.background(
          when {
            hovered -> Look.hover
            selected -> Look.crumbSelection(active)
            else -> Color.Transparent
          },
          Look.shape,
        )
        .hoverable(interaction)
        // The keyboard is the bar's.
        .focusProperties { canFocus = false }
        .clickable(interaction, indication = null, enabled = crumb.nodeId != NO_CRUMB_NODE) {
          session.openCrumb(index)
        }
        .semantics { this.selected = selected }
        .padding(horizontal = 4.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      crumb.iconPath?.let { Icon(it, null) }
      if (crumb.iconPath != null) Spacer(Modifier.width(4.dp))
      BasicText(
        crumb.text,
        maxLines = 1,
        style =
          fonts.label(
            when {
              hovered -> Look.hoverText
              selected -> Look.crumbSelectionText(active)
              else -> Look.text
            },
          ),
      )
    }
    val items = bar?.items
    if (selected && items != null) CrumbList(index, bar, items, session)
  }
}

/** The list of a crumb's children (`NewNavBarPanel.showPopup`), 20 rows at most. */
@Composable
private fun CrumbList(index: Int, bar: CrumbBar, items: List<Crumb>, session: ClientSession) {
  val list =
    remember(items) {
      PopupList(
          items.map { PopupRow(it.iconPath, it.text, insets = Look.crumbRowInsets) },
          listPopup = true,
          searchEnabled = true,
        )
        .apply { selected = bar.selectedItem }
    }
  // IntelliJ's crumb starts at its chevron (16), and all but the first open 5 to the left.
  val offset = with(LocalDensity.current) { if (index == 0) 0 else -21.dp.roundToPx() }
  AppPopup(
    DropDownPosition(beside = false, offsetX = offset, above = true),
    onDismissRequest = { session.closeCrumbList(keepKeyboard = false) },
  ) {
    ClientListPopupView(
      list,
      onChoose = { row -> session.chooseCrumbItem(items[list.rows.indexOf(row)]) },
      onCancel = { session.closeCrumbList(keepKeyboard = true) },
      maximumRows = 20,
      listInset = 5.dp,
      rowHeight = 21.dp,
      // While something is typed, Home and End are the search's (`NavBarActions.Home`).
      onOtherKey = {
        val isEnd = it.key == Key.MoveHome || it.key == Key.MoveEnd
        !(isEnd && list.filter.isNotEmpty()) && crumbKey(it.key, bar, session)
      },
    )
  }
}

/** A function of its own: only this text is composed again for a log line. */
@Composable
private fun LastLogLine(session: ClientSession, modifier: Modifier) {
  val lines by session.logLines.collectAsState()
  lines.lastOrNull()?.let { Info(it, false, modifier) }
}

/** The status text IntelliJ shows in the middle when no task runs, e.g. a notice. */
@Composable
private fun Info(text: String, isError: Boolean, modifier: Modifier) {
  BasicText(
    text,
    modifier,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    style = LocalClientFonts.current.label(if (isError) Islands.textError else Look.text),
  )
}

/**
 * What IntelliJ's `InlineProgressPanel` shows, in the counter mode IntelliJ uses by default
 * (registry `progresses.show.counter.icon.instead.of.show.link` = true).
 */
internal data class InlineProgress(
  /** `setInlineProgressByWeight`'s choice. */
  val indicator: BackgroundTask,
  /** False while the Processes popup is open, or when the task isn't for the status bar. */
  val indicatorVisible: Boolean,
  /** `CounterLabel.getNumberToShow`: sizes the counter even when it shows nothing. */
  val counterNumber: Int,
  /** `CounterLabel.refreshPanelText`: "+2" after the indicator, "3" without it, often "". */
  val counterText: String,
  /** `multiProcessLink` while the popup is open: "Hide processes (3)". */
  val hideLink: String?,
)

/**
 * IntelliJ's `InfoAndProgressPanel.setInlineProgressByWeight` and
 * `InlineProgressPanel.updateState`: the tasks for the status bar first, in the order they started,
 * then the first one not paused. Null without tasks. The backend doesn't send
 * `statusBarIndicatorWeight`, so the start order decides.
 */
internal fun inlineProgress(tasks: List<BackgroundTask>, popupShown: Boolean): InlineProgress? {
  if (tasks.isEmpty()) return null
  val sorted = tasks.sortedBy { if (it.inStatusBar) 0 else 1 }
  val indicator = sorted.firstOrNull { !it.paused } ?: sorted.first()
  val visible = !popupShown && indicator.inStatusBar
  val number = if (visible) tasks.size - 1 else tasks.size
  val text =
    when {
      popupShown -> ""
      number <= 0 -> ""
      !visible && number == 1 -> ""
      visible -> "+$number"
      else -> "$number"
    }
  return InlineProgress(
    indicator,
    visible,
    number,
    text,
    if (popupShown) IdeateBundle.message("status.processes.hide.count", tasks.size.toString())
    else null,
  )
}

/**
 * IntelliJ's `InlineProgressPanel`: the widget insets (`StatusBar.Widget.border()`, 8 at the sides
 * in the new UI), then from the left the "Hide processes" link while the popup is open, the
 * indicator, and the counter, which keeps its width with no text. That width and the insets are the
 * room IntelliJ leaves after the bar's buttons. A tap opens or closes the Processes popup
 * (`triggerPopupShowing`). [withText] false (a phone held upright) leaves the task's text out.
 * Hover effect bounds: `InfoAndProgressPanel.kt:1389` (`getWidgetEffectBounds`): the panel bounds
 * minus the spare room the counter reserves for alignment outside the fill.
 */
// ponytail: no spinner (`AsyncProcessIcon`) for a task that isn't for the status bar.
@Composable
private fun InlineProgressPanel(
  progress: InlineProgress,
  withText: Boolean,
  session: ClientSession,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val fonts = LocalClientFonts.current
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val measurer = rememberTextMeasurer()
  val counterStyle = fonts.label()
  val density = LocalDensity.current
  val spareRoom =
    remember(progress.counterNumber, progress.counterText, counterStyle, density) {
      measurer
        .counterSpareRoom(progress.counterNumber, progress.counterText, counterStyle, density)
        .dp
    }
  Row(
    modifier
      .hoverable(interaction)
      .focusProperties { canFocus = false }
      .clickable(interaction, null, onClick = onClick)
      .semantics { contentDescription = IdeateBundle.message("status.processes.show.all") }
      .padding(horizontal = Look.widgetInset),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Row(
      Modifier.background(if (hovered) Look.hover else Color.Transparent, Look.shape),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      progress.hideLink?.let {
        BasicText(it, maxLines = 1, style = fonts.label(statusBarTextColor(hovered)))
      }
      if (progress.indicatorVisible)
        ProgressIndicator(progress.indicator, withText, session, statusBarTextColor(hovered))
      Counter(progress.counterText, statusBarTextColor(hovered))
    }
    Spacer(Modifier.width(spareRoom))
  }
}

/**
 * IntelliJ's compact `ProgressComponent` (`InfoAndProgressPanel.MyProgressComponent`): a
 * `BorderLayout(2, 0)` with the text and the bar in the centre and the buttons east. The text is
 * the task's text, or its title without one; the bar is 104 wide in a wrapper with 8 before and 4
 * after.
 */
@Composable
private fun ProgressIndicator(
  task: BackgroundTask,
  withText: Boolean,
  session: ClientSession,
  textColor: Color,
) {
  if (withText)
    BasicText(
      task.text?.takeIf { it.isNotEmpty() } ?: task.title,
      Modifier.widthIn(max = Look.titleMaxWidth),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      style = LocalClientFonts.current.label(textColor),
    )
  Box(Modifier.padding(start = 8.dp, end = 4.dp)) {
    Bar(task, Modifier.width(Look.compactBarWidth))
  }
  Spacer(Modifier.width(2.dp))
  TaskButtons(task, session)
}

/**
 * IntelliJ's `CounterLabel`: its text 4 after the indicator (`emptyLeft(4)`), as wide as the real
 * text only. The spare alignment room is taken by a Spacer outside this composable.
 */
@Composable
private fun Counter(text: String, textColor: Color) {
  val style = LocalClientFonts.current.label(textColor)
  BasicText(
    text,
    Modifier.padding(start = 4.dp).stringWidth(text, style),
    maxLines = 1,
    style = style,
  )
}

@Composable
private fun Bar(task: BackgroundTask, modifier: Modifier) {
  val fraction = task.fraction
  if (fraction == null || task.paused && fraction <= 0.0)
    IndeterminateHorizontalProgressBar(modifier)
  else DeterminateHorizontalProgressBar(fraction.toFloat(), modifier)
}

/**
 * A task's buttons, as `MyProgressComponent.createEastButtons`: pause or resume when it can pause,
 * then × when it can be cancelled, each with 2 after (`createButtonPanel`). The new UI's icons
 * (PlatformIconMappings.json: `process/progressPauseSmall` → `expui/progress/pause`, …), brighter
 * under the pointer.
 */
@Composable
private fun TaskButtons(task: BackgroundTask, session: ClientSession) {
  if (task.suspendable)
    if (task.paused)
      TaskButton("expui/progress/resume", IdeateBundle.message("status.task.resume")) {
        session.resumeTask(task.id)
      }
    else
      TaskButton("expui/progress/pause", IdeateBundle.message("status.task.pause")) {
        session.pauseTask(task.id)
      }
  if (task.cancellable)
    TaskButton("expui/progress/stop", IdeateBundle.message("dialog.cancel")) {
      session.cancelTask(task.id)
    }
}

@Composable
private fun TaskButton(icon: String, description: String, action: () -> Unit) {
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  Box(
    Modifier.padding(end = 2.dp)
      .hoverable(interaction)
      .focusProperties { canFocus = false }
      .clickable(interaction, indication = null, onClick = action)
      .semantics { contentDescription = description },
    contentAlignment = Alignment.Center,
  ) {
    Icon(if (hovered) "${icon}Hovered.svg" else "$icon.svg", null)
  }
}

/**
 * A backend widget, as `StatusBarWidget`'s text or icon component: the text's baseline 18 below the
 * bar's top, as `TextPanel.paintComponent` places it with `UIUtil.getStringY` in the client's 29
 * high bar (5 above and 8 below Ideate's 16 high line), and 8 dp at the sides
 * (`StatusBar.Widget.widgetInsets`), the muted text turning default with a hover fill inset 3, 4,
 * 1, 4 (`StatusBar.Widget.hoverInsets`). A tap goes to the backend with where the widget is.
 * Compact: the bar is 23 high and the baseline 15 below its top (3 above Ideate's line).
 */
@Composable
private fun Widget(widget: StatusWidget, session: ClientSession) {
  val fonts = LocalClientFonts.current
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val density = LocalDensity.current
  var bounds by remember { mutableStateOf(IntRect.Zero) }
  Box(
    Modifier.onGloballyPositioned { bounds = it.boundsInWindow().toDp(density).roundToIntRect() }
      .hoverable(interaction)
      .focusProperties { canFocus = false }
      .clickable(interaction, indication = null) {
        session.clickStatusWidget(widget.id, bounds)
      }
      .semantics { contentDescription = widget.tooltip ?: widget.text ?: widget.id },
  ) {
    Row(
      Modifier.padding(start = 4.dp, top = 3.dp, end = 4.dp, bottom = 1.dp)
        .background(if (hovered) Look.hover else Color.Transparent, Look.shape)
        .padding(
          start = 4.dp,
          top = Islands.byDensity(2.dp, 0.dp),
          end = 4.dp,
          bottom = Islands.byDensity(7.dp, 4.dp),
        ),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      widget.iconPath?.let { Icon(it, null) }
      if (widget.iconPath != null && widget.text != null) Spacer(Modifier.width(4.dp))
      widget.text?.let {
        val style =
          fonts
            .label(if (hovered) Look.hoverText else Look.text)
            .copy(fontSize = Islands.statusBarFontSize.sp)
        BasicText(it, Modifier.stringWidth(it, style), maxLines = 1, style = style)
      }
    }
  }
}

/**
 * IntelliJ's Processes popup (`ProcessPopup`): "Processes" and a hide button on top, then each task
 * as `ProgressComponent` shows it: its title, a full-width bar with its button, and its text and
 * details below, a line between tasks. 300 to 500 dp wide, at the window's right above the status
 * bar.
 */
@Composable
private fun ProcessesPopup(
  tasks: List<BackgroundTask>,
  session: ClientSession,
  onDismiss: () -> Unit,
) {
  val fonts = LocalClientFonts.current
  Popup(
    popupPositionProvider = ProcessesPosition,
    onDismissRequest = onDismiss,
    properties = LocalPopupProperties.current(PopupProperties(focusable = true)),
  ) {
    ZoomedLayer {
      Column(
        Modifier.widthIn(min = 300.dp, max = 500.dp)
          .background(Islands.popupBackground, Look.popupShape)
          .border(1.dp, Islands.popupBorder, Look.popupShape),
      ) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
          BasicText(
            IdeateBundle.message("status.processes"),
            Modifier.fillMaxWidth().align(Alignment.Center),
            style =
              fonts.label().copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
          )
          Box(
            Modifier.align(Alignment.CenterEnd).clickable(onClick = onDismiss).semantics {
              contentDescription = IdeateBundle.message("status.processes.hide")
            },
          ) {
            Icon("expui/general/hide.svg", null)
          }
        }
        Column(Modifier.verticalScroll(rememberScrollState())) {
          tasks.asReversed().forEachIndexed { index, task ->
            if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.popupBorder))
            Column(
              Modifier.fillMaxWidth()
                .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 18.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              BasicText(task.title, maxLines = 2, style = fonts.uiWrappedText())
              Row(verticalAlignment = Alignment.CenterVertically) {
                Bar(task, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                TaskButtons(task, session)
              }
              val lines = listOfNotNull(task.text?.takeIf { it != task.title }, task.details)
              if (lines.isNotEmpty())
                BasicText(
                  lines.joinToString("\n"),
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                  style = fonts.uiWrappedText(color = Islands.textSecondary),
                )
            }
          }
        }
      }
    }
  }
}

/**
 * Over the status bar at the window's right, as `ProcessPopup` places itself 20 dp from the edge.
 */
private object ProcessesPosition : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset {
    val x = (windowSize.width - popupContentSize.width - anchorBounds.height).coerceAtLeast(0)
    val y = (anchorBounds.top - popupContentSize.height).coerceAtLeast(0)
    return IntOffset(x, y)
  }
}

@Composable
private fun Icon(path: String, description: String?) {
  LocalIcons.current.painter(path)?.let {
    Image(it, contentDescription = description, modifier = Modifier.size(16.dp))
  }
}

/** IntelliJ's values for the new UI status bar in Islands Dark (docs/status-bar.md). */
private object Look {
  /** `IdeStatusBarImpl`'s height on JetBrains Client: 29, compact 23. */
  val height
    get() = Islands.byDensity(29.dp, 23.dp)

  /** The editor footer's row (the crumbs): not read on the client, kept at its old 28. */
  val footerHeight = 28.dp
  /** `IdeStatusBarImpl`: `JBUI.Borders.empty(0, 10)` in the new UI. */
  val barInset = 10.dp
  /** The info text's gap to its neighbours (`InlineProgressPanel`'s gap). */
  val gap = 10.dp
  /** `StatusBar.Widget.widgetInsets` at the sides in the new UI. */
  val widgetInset = 8.dp
  /** `InlineProgressIndicator`'s compact bar: 104 wide. */
  val compactBarWidth = 104.dp
  val titleMaxWidth = 320.dp
  /** The editor footer's crumbs: 4 in from the island's edge, as the editor gutter's first gap. */
  val footerInset = 4.dp
  val narrowInfoWidth = 220.dp
  val infoMaxWidth = 400.dp
  val text
    get() = Islands.color("StatusBar.Widget.foreground") // text-muted = gray-100

  val hoverText
    get() = Islands.color("StatusBar.Widget.hoverForeground") // text-default = gray-130

  val hover
    get() = Islands.color("StatusBar.Widget.hoverBackground") // toolbar-bg-hovered

  /** `NavBarItemComponent.highlightColor`; [active]: the bar has the keyboard. */
  fun crumbSelection(active: Boolean): Color {
    val state = if (active) "selection" else "selectionInactive"
    return Islands.color("StatusBar.Breadcrumbs.${state}Background") {
      Islands.color("List.${state}Background")
    }
  }

  fun crumbSelectionText(active: Boolean): Color {
    val state = if (active) "selection" else "selectionInactive"
    return Islands.color("StatusBar.Breadcrumbs.${state}Foreground") {
      Islands.color("List.${state}Foreground")
    }
  }

  /** `NavBarPopupItemComponent`: 3 from the selection's edge (ipad 2, border 1), icon gap 4. */
  val crumbRowInsets = RowInsets(left = 11, right = 11, iconGap = 4)

  val shape = RoundedCornerShape(4.dp)
  val popupShape = RoundedCornerShape(8.dp)
}

/**
 * The counter's spare alignment room: the extra width the widest digit takes over the real text, as
 * `CounterLabel.getWidthAdditionForAlignmemt` derives it. Zero when the real text is at least as
 * wide as the widest.
 */
internal fun counterSpareRoom(widestTextWidth: Int, textWidth: Int): Int =
  (widestTextWidth - textWidth).coerceAtLeast(0)

/** The status bar text colour: hover when the pointer is over the bar, normal otherwise. */
internal fun statusBarTextColor(hovered: Boolean): Color =
  if (hovered) Look.hoverText else Look.text

/** [counterSpareRoom] of [text] (e.g. "+1") against the widest "+N" with as many digits. */
fun TextMeasurer.counterSpareRoom(
  number: Int,
  text: String,
  style: TextStyle,
  density: Density,
): Int {
  val widest =
    when (number.toString().length) {
      1 -> 0..9
      2 -> 10..99
      3 -> 100..999
      else -> return 0
    }.maxOf { stringWidth("+$it", style, density) }
  return counterSpareRoom(widest, stringWidth(text, style, density))
}
