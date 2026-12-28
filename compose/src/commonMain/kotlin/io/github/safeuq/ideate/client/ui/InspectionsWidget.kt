package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.AnalysisState
import io.github.safeuq.ideate.client.session.DaemonStatus
import io.github.safeuq.ideate.client.session.InspectionsLevel
import io.github.safeuq.ideate.client.session.ProblemsView
import io.github.safeuq.ideate.client.session.StatusItem
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.IconButtonLook
import io.github.safeuq.ideate.client.ui.component.keep
import io.github.safeuq.ideate.client.ui.component.tooltipBox
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.uiFontSize
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText
import kotlinx.coroutines.delay

/**
 * What the counter keeps showing, translucent, while [path]'s new analysis has found nothing yet:
 * that file's own last finished counts, never another file's. Each IntelliJ editor has its own
 * TrafficLightButton; here one widget serves the selected tab, so the counts carry their path. A
 * switch to a file still being analysed shows "Analyzing…" instead of the previous file's 3 errors
 * (row 138). Example: last finished ("/p/A.java", [3 errors]); path "/p/B.java" → null.
 */
internal fun heldItems(
  lastFinished: Pair<String, List<StatusItem>>?,
  path: String,
  emptyRun: Boolean,
): List<StatusItem>? = lastFinished?.takeIf { emptyRun && it.first == path }?.second

/**
 * `DaemonCodeAnalyzerImpl.isHighlightingAvailable`: a compiled file is never analysed, so its
 * editor has no state in the corner (`ErrorStripeUpdateManager.isEditorEligible`) and the backend
 * sends none.
 */
// shortcut: by the ending; use the backend's `RdFileType.isBinary` once another such type opens.
private fun isHighlightingAvailable(path: String) = !path.endsWith(".class", ignoreCase = true)

/**
 * IntelliJ's `TrafficLightButton` with its `NavigationGroup` (EditorMarkupModelImpl.kt): the
 * problem counts at the editor's corner, and `TrafficLightPopup` while the pointer rests on them.
 */
@Composable
internal fun InspectionsWidget(
  /** The editor's file; the held status belongs to one file (row 138). */
  path: String,
  items: List<StatusItem>,
  daemon: DaemonStatus,
  onToggleProblemsView: () -> Unit,
  runAction: (String) -> Unit,
  setLevel: (InspectionsLevel) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!isHighlightingAvailable(path)) return
  val counted = countedItems(items, daemon)
  val running = daemon.analysis == AnalysisState.RUNNING
  // TrafficLightAction.update: once an analysis has finished, a new one with nothing found yet
  // keeps the last status, translucent, for QUICK_ANALYSIS_TIMEOUT_MS before "Analyzing…" shows.
  var lastFinished by remember { mutableStateOf<Pair<String, List<StatusItem>>?>(null) }
  var holdExpired by remember { mutableStateOf(false) }
  val emptyRun = running && counted.isEmpty()
  LaunchedEffect(emptyRun) {
    holdExpired = false
    if (emptyRun) {
      delay(InspectionsWidgetLook.QUICK_ANALYSIS_TIMEOUT_MS)
      holdExpired = true
    }
  }
  SideEffect {
    when {
      daemon.analysis == AnalysisState.FINISHED -> lastFinished = path to counted
      daemon.analysis == AnalysisState.OFF -> lastFinished = null
      emptyRun && holdExpired -> lastFinished = null
    }
  }
  val held = heldItems(lastFinished, path, emptyRun)
  val shownItems = held ?: counted
  val textStatus = if (held != null) null else ProblemsView.textStatus(daemon)
  // translucent unless AnalyzingType.COMPLETE: running, or paused with no items
  val translucent = running || (counted.isEmpty() && daemon.analysis == AnalysisState.PAUSED)

  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val pressed by interaction.collectIsPressedAsState()
  val background =
    when {
      pressed -> IconButtonLook.pressedBackground
      hovered -> IconButtonLook.hoverBackground
      else -> Color.Transparent
    }
  val icons = LocalIcons.current
  val countStyle =
    LocalClientFonts.current.label(Islands.iconTextForeground).let {
      it.copy(fontSize = (uiFontSize - 2).sp)
    }
  Row(
    modifier.padding(InspectionsWidgetLook.toolbarPadding),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Row(
      Modifier.heightIn(min = InspectionsWidgetLook.buttonMinHeight)
        .background(background, IconButtonLook.shape)
        .hoverable(interaction)
        .focusProperties { canFocus = false }
        .clickable(
          interactionSource = interaction,
          indication = null,
          onClick = onToggleProblemsView,
        )
        .semantics { contentDescription = IdeateBundle.message("inspections.widget") },
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (shownItems.isNotEmpty() || textStatus != null) {
        Row(
          Modifier.padding(
              start = InspectionsWidgetLook.startPadding,
              // insets right 2 when there are no arrows (showNavigation false)
              end = InspectionsWidgetLook.endPadding + if (counted.isEmpty()) 2.dp else 0.dp,
            )
            .alpha(if (translucent) InspectionsWidgetLook.translucentAlpha else 1f),
          horizontalArrangement = Arrangement.spacedBy(InspectionsWidgetLook.itemGap),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          // A text status is one StatusItem with text and no icon (AnalyzerStatus.withTextStatus).
          if (shownItems.isEmpty()) BasicText(textStatus.orEmpty(), style = countStyle)
          for (item in shownItems) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              item.iconPaths.firstOrNull()?.let(icons::painter)?.let { icon ->
                Image(
                  icon,
                  contentDescription = null,
                  modifier = Modifier.size(InspectionsWidgetLook.iconSize),
                )
              }
              BasicText(
                item.count.toString(),
                Modifier.padding(start = InspectionsWidgetLook.iconTextGap),
                style = countStyle,
              )
            }
          }
        }
      } else {
        icons.painter("expui/general/inspections/inspectionsOK.svg")?.let { icon ->
          Image(
            icon,
            contentDescription = null,
            modifier =
              Modifier.padding(InspectionsWidgetLook.emptyPadding)
                .alpha(if (translucent) InspectionsWidgetLook.translucentAlpha else 1f)
                .size(InspectionsWidgetLook.iconSize),
          )
        }
      }
      TrafficLightPopupOnHover(
        interaction,
        ProblemsView.popupLines(counted, daemon),
        daemon.level,
        setLevel,
        runAction,
      )
    }
    if (counted.isNotEmpty()) {
      IconButton(
        "expui/general/chevronUp.svg",
        IdeateBundle.message("inspections.previous.error"),
        { runAction("GotoPreviousError") },
        size = InspectionsWidgetLook.arrowSize,
        width = InspectionsWidgetLook.previousWidth,
        iconSize = InspectionsWidgetLook.arrowIconSize,
      )
      IconButton(
        "expui/general/chevronDown.svg",
        IdeateBundle.message("inspections.next.error"),
        { runAction("GotoNextError") },
        size = InspectionsWidgetLook.arrowSize,
        width = InspectionsWidgetLook.nextWidth,
        iconSize = InspectionsWidgetLook.arrowIconSize,
      )
    }
  }
}

/**
 * UNSUPPORTED, DISABLED and a heavy process clear the counts
 * (`fillDaemonCodeAnalyzerErrorsStatus`).
 */
private fun countedItems(items: List<StatusItem>, daemon: DaemonStatus): List<StatusItem> =
  if (daemon.analysis == AnalysisState.OFF || daemon.heavyProcess != null) emptyList() else items

/**
 * `AnalyzerStatus.icon` (`TrafficLightRenderer.getStatus`): the most severe problem's, else the
 * analysis state's, e.g. the pause bars while it is suspended.
 */
internal fun statusIconPath(items: List<StatusItem>, daemon: DaemonStatus): String =
  countedItems(items, daemon).firstOrNull()?.iconPaths?.firstOrNull()
    ?: when (daemon.analysis) {
      AnalysisState.FINISHED -> "expui/general/inspections/inspectionsOK.svg"
      AnalysisState.RUNNING -> "expui/general/inspections/inspectionsEye.svg"
      AnalysisState.PAUSED -> "expui/general/inspections/inspectionsPause.svg"
      AnalysisState.OFF -> "expui/general/inspections/inspectionsTrafficOff.svg"
    }

/**
 * `EditorMarkupModelImpl.smallIconLabel`, what a diff side has instead of the [InspectionsWidget]
 * (`TrafficLightRenderer.createUIController`: no toolbar in `EditorKind.DIFF`).
 */
@Composable
internal fun InspectionsIcon(
  items: List<StatusItem>,
  daemon: DaemonStatus,
  onToggleProblemsView: () -> Unit,
) {
  val interaction = remember { MutableInteractionSource() }
  Box(
    Modifier.hoverable(interaction)
      .focusProperties { canFocus = false }
      .clickable(interactionSource = interaction, indication = null, onClick = onToggleProblemsView)
      .semantics { contentDescription = IdeateBundle.message("inspections.widget") }
      .padding(vertical = 1.dp)
      .size(16.dp),
  ) {
    LocalIcons.current.painter(statusIconPath(items, daemon))?.let {
      Image(it, contentDescription = null, modifier = Modifier.size(16.dp))
    }
    TrafficLightPopupOnHover(
      interaction,
      ProblemsView.popupLines(countedItems(items, daemon), daemon),
    )
  }
}

/** The [TrafficLightPopup] of the button with [interaction], while the pointer rests on either. */
@Composable
private fun TrafficLightPopupOnHover(
  interaction: MutableInteractionSource,
  lines: List<String>,
  level: InspectionsLevel? = null,
  setLevel: (InspectionsLevel) -> Unit = {},
  runAction: (String) -> Unit = {},
) {
  val hovered by interaction.collectIsHoveredAsState()
  val pressed by interaction.collectIsPressedAsState()
  // TrafficLightPopup.scheduleShow / scheduleHide: shown after ide.tooltip.initialReshowDelay,
  // hidden ide.tooltip.initialDelay.highlighter after the pointer leaves the button and the popup.
  var overPopup by remember { mutableStateOf(false) }
  var popupShown by remember { mutableStateOf(false) }
  // canClose: not while a menu of the popup is open (StackingPopupDispatcher.isPopupFocused).
  var menuShown by remember { mutableStateOf(false) }
  val keepPopup = hovered || overPopup || menuShown
  LaunchedEffect(keepPopup, pressed) {
    if (pressed) popupShown = false
    else if (keepPopup && !popupShown) {
      delay(InspectionsWidgetLook.SHOW_DELAY_MS)
      popupShown = true
    } else if (!keepPopup) {
      delay(InspectionsWidgetLook.HIDE_DELAY_MS)
      popupShown = false
    }
  }
  if (popupShown)
    AppPopup(TrafficLightPopupPosition(LocalDensity.current.density), focusable = false) {
      TrafficLightPopup(
        lines,
        level,
        setLevel,
        runAction,
        onMenu = { menuShown = it },
        onPointerOver = { overPopup = it },
      )
    }
}

/**
 * `TrafficLightPopup`'s content: each text row as a `JLabel` with insets 10 (the first) or 0 above
 * and 10 left and below, at least 296 wide, on `Editor.ToolTip.background`. Under them
 * `createLowerPanel`'s strip with the link to [level], which offers the others.
 */
@Composable
private fun TrafficLightPopup(
  lines: List<String>,
  level: InspectionsLevel?,
  setLevel: (InspectionsLevel) -> Unit,
  runAction: (String) -> Unit,
  onMenu: (Boolean) -> Unit,
  onPointerOver: (Boolean) -> Unit,
) {
  val style = LocalClientFonts.current.uiWrappedText()
  Column(
    Modifier.tooltipBox(Islands.editorTooltipBackground, Islands.popupBorder)
      .pointerInput(Unit) {
        awaitPointerEventScope {
          while (true) {
            val event = awaitPointerEvent()
            when (event.type) {
              PointerEventType.Enter -> onPointerOver(true)
              PointerEventType.Exit -> onPointerOver(false)
            }
          }
        }
      }
      .widthIn(min = InspectionsWidgetLook.popupMinWidth)
      .width(IntrinsicSize.Max),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      BasicText(
        lines.firstOrNull().orEmpty(),
        Modifier.padding(start = 10.dp, top = 10.dp, bottom = 10.dp).weight(1f),
        style = style,
      )
      // DefaultUIController.menuActions: a diff side has none
      if (level != null)
        MenuButton(runAction, onMenu, Modifier.padding(horizontal = 6.dp, vertical = 10.dp))
    }
    for (line in lines.drop(1)) BasicText(
      line,
      Modifier.padding(start = 10.dp, end = 6.dp, bottom = 10.dp),
      style = style,
    )
    if (level != null)
      Box(
        Modifier.fillMaxWidth()
          .background(Islands.color("ToolTip.Actions.background"))
          .height(InspectionsWidgetLook.levelStripHeight)
          .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart,
      ) {
        DropDownLink(
          IdeateBundle.message("problems.level.highlight", level.label),
          InspectionsLevel.entries.map { MenuItem(it.label) { setLevel(it) } },
          onOpen = onMenu,
        )
      }
  }
}

/** `TrafficLightPopup.MenuAction`: the menu at the right of the popup's first row. */
// shortcut: only the entry the backend can run; the others are the client's own settings (#1072)
@Composable
private fun MenuButton(
  runAction: (String) -> Unit,
  onOpen: (Boolean) -> Unit,
  modifier: Modifier,
) {
  var isOpen by remember { mutableStateOf(false) }
  LaunchedEffect(isOpen) { onOpen(isOpen) }
  Box(modifier) {
    IconButton(
      "expui/general/moreVertical.svg",
      IdeateBundle.message("problems.counter.more"),
      { isOpen = true },
      size = InspectionsWidgetLook.arrowSize,
    )
    if (isOpen)
      DropDownMenu(
        listOf(
          MenuItem(IdeateBundle.message("problems.counter.configure")) {
            runAction("ConfigureInspectionsAction")
          },
        ),
        beside = false,
      ) {
        isOpen = false
      }
  }
}

/**
 * `TrafficLightPopup.getPopupPoint`: the popup's right edge [DELTA] right of the button's, its top
 * [DELTA] under the button's bottom.
 */
private class TrafficLightPopupPosition(private val density: Float) : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset {
    val delta = (DELTA * density).toInt()
    return windowSize.keep(
      anchorBounds.right + delta - popupContentSize.width,
      anchorBounds.bottom + delta,
      popupContentSize,
    )
  }

  private companion object {
    const val DELTA = 6 // TrafficLightPopup.DELTA_X, DELTA_Y
  }
}

/** Sizes in dp, measured on the real JetBrains Client and read from IntelliJ's sources. */
private object InspectionsWidgetLook {
  val toolbarPadding = 2.dp // the toolbar's JBUI.Borders.empty(2)
  val buttonMinHeight = 22.dp // statusIconSize 18 + insets 2 + 2 (TrafficLightButton)
  val startPadding = 7.dp // insets left 2 + LEFT_RIGHT_INDENT 5 (EditorMarkupModelImpl)
  val endPadding = 5.dp // LEFT_RIGHT_INDENT 5 (EditorMarkupModelImpl)
  val itemGap = 6.dp // INTER_GROUP_OFFSET (EditorMarkupModelImpl)
  val iconSize =
    14.dp // measured: an item is 22 wide on the real JetBrains Client (icon, 1, one digit)
  val iconTextGap = 1.dp // iconTextGap (EditorMarkupModelImpl)
  val emptyPadding = 2.dp // the single status icon's insets
  const val translucentAlpha = 0.5f // TrafficLightButton's translucent labels
  const val QUICK_ANALYSIS_TIMEOUT_MS = 3000L // EditorMarkupModelImpl
  const val SHOW_DELAY_MS = 500L // ide.tooltip.initialReshowDelay
  const val HIDE_DELAY_MS = 150L // ide.tooltip.initialDelay.highlighter
  val popupMinWidth = 296.dp // TrafficLightPopup.showPopup
  val levelStripHeight = 25.dp // measured on the real JetBrains Client
  val arrowSize = 22.dp // ActionToolbar.DEFAULT_MINIMUM_BUTTON_SIZE (NavigationGroup)
  val previousWidth = 21.dp // measured on the real JetBrains Client
  val nextWidth = 20.dp // measured on the real JetBrains Client
  val arrowIconSize = 16.dp
}
