package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.MenuHeading
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.MenuSeparator
import io.github.safeuq.ideate.client.ui.SubMenu
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.stringWidth
import io.github.safeuq.ideate.client.ui.theme.withLargerText
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * IntelliJ's popup menu (`IdeaPopupMenuUI`; rows as `PopupListElementRenderer` draws them in
 * platform/platform-impl/src/com/intellij/ui/popup/list/), Jewel's `Menu`: [entries] in a popup
 * frame. Submenus open in place with a back row on top, or with [cascade] beside their parent as
 * IntelliJ's `ListPopupImpl.showNextStepPopup` does (a window with room for it; the main menu
 * plan's addendum of 2026-11-26). [entries] null draws no rows; callers wait for the items before
 * they show the menu (MenuOrSpinner). Rows are IntelliJ's 24 dp whether a mouse or a finger opened
 * the menu: Ideate keeps IntelliJ's sizes and adds no padding for touch. [close] runs after an item
 * is chosen. Measurements: docs/intellij-look.md, section 13.
 *
 * Keys as ListPopupImpl's: Up and Down move the selection, Enter chooses, Right opens the selected
 * submenu, Left closes this cascade ([back]: WizardPopup.goBack, the parent's disposeChildren) or
 * the in-place submenu. A cascade selects its first row when it shows (selectFirstSelectableItem).
 */
@Composable
fun Menu(
  entries: () -> List<MenuEntry>?,
  rowHeight: Dp = Menus.rowHeight,
  cascade: Boolean = false,
  back: (() -> Unit)? = null,
  /**
   * True: the icon column stays without icons too, as in IntelliJ's main menu; also for its lists
   * (`PopupListElementRenderer`), whose place without icons isn't measured.
   */
  keepsIconColumn: Boolean = false,
  minWidth: Dp = if (keepsIconColumn) Menus.minWidth else 0.dp,
  close: () -> Unit,
) {
  val fonts = LocalClientFonts.current
  // Open in-place submenus, innermost last, by RowKey: callers rebuild their entries on any
  // recomposition (new enabled states, new onClick lambdas), so they are looked up again in the
  // current entries each time (row 135).
  var pathKeys by remember { mutableStateOf(emptyList<RowKey>()) }
  val path = resolvePath(entries(), pathKeys)
  // With [cascade]: the RowKey of the submenu open beside this menu (one at a time, as
  // WizardPopup's myChild). Not the SubMenu or its row index: an equality check closed the open
  // submenu on every rebuild (row 108), and an index on any row added above it (row 135).
  var child by remember { mutableStateOf<RowKey?>(null) }
  // The keyboard selection, by RowKey as ListPopupImpl keeps the selected value: rows that appear
  // or go above it don't move it to another row (row 133). The pointer moves it too, and it stays
  // on a submenu row while its cascade is open, so Left returns to that row.
  var selected by remember { mutableStateOf<RowKey?>(null) }
  val focus = remember { FocusRequester() }
  val text = fonts.label()
  val shown = path.lastOrNull()?.entries ?: entries()
  // ponytail: the root menu starts with no selection (Ideate's menus so far); only a cascade
  // selects its first row as ListPopupImpl does.
  LaunchedEffect(path.size) {
    selected =
      if (back != null || path.isNotEmpty())
        shown?.let { rows -> nextSelectable(rows, null, 1)?.let(rows::keyOf) }
      else null
  }
  // Again when a cascade closes, so this menu takes the keys back.
  LaunchedEffect(child == null) { if (child == null) runCatching { focus.requestFocus() } }
  fun open(key: RowKey?) {
    if (cascade) child = key else key?.let { pathKeys = pathKeys.take(path.size) + it }
  }
  // Where the last press was, on the screen; null after a key.
  val pressedAt = remember { arrayOfNulls<Offset>(1) }
  val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
  fun choose(key: RowKey?, entry: MenuEntry) {
    selected = key
    when (entry) {
      MenuSeparator,
      is MenuHeading -> {}
      is MenuItem -> {
        if (!entry.keepOpen) close()
        val runAt = entry.onClickAt
        if (runAt == null) entry.onClick() else runAt(pressedAt[0])
      }
      is SubMenu -> {
        val run = entry.onClick
        if (run != null) {
          close()
          run()
        } else open(key)
      }
    }
  }
  // Cascade submenu tracking.
  val tracker = remember { MouseMovementTracker() }
  var childBounds: IntBounds? by remember { mutableStateOf(null) }
  val rowBounds = remember { mutableMapOf<RowKey, Rect>() }
  var rootCoordinates: LayoutCoordinates? by remember { mutableStateOf(null) }
  var lastPointerKey: RowKey? by remember { mutableStateOf(null) }
  val scope = rememberCoroutineScope()
  val restJob = remember { arrayOfNulls<Job>(1) }
  val density = LocalDensity.current.density
  LaunchedEffect(child) {
    if (child == null) {
      childBounds = null
      tracker.reset()
    }
  }

  // IntelliJ's ListPopupImpl.MyMouseMotionListener.mouseMoved (748), isMovingToSubmenu (802).
  // Resting on a row opens the child after SUBMENU_HOVER_DELAY_MILLIS of rest,
  // as ListPopupImpl's disposeChildren / showNextStepPopup does for a resting pointer.
  fun handleMove(position: Offset) {
    val key =
      rowBounds.entries.firstOrNull { entry -> entry.value.contains(position) }?.key ?: return
    val screen = rootCoordinates?.localToScreen(position)?.takeIf { it.isValid() } ?: return
    val pointerOnScreen =
      IntOffset(
        (screen.x / density).roundToInt(),
        (screen.y / density).roundToInt(),
      )
    // IntelliJ returns false when there is no child (isMovingToSubmenu 802-812)
    val moving = child != null && tracker.isMovingTowards(pointerOnScreen, childBounds)
    if (pointerSelects(key, lastPointerKey, moving)) {
      selected = key
      restJob[0]?.cancel()
      restJob[0] = scope.launch {
        delay(SUBMENU_HOVER_DELAY_MILLIS)
        if (lastPointerKey == key) {
          child =
            if (key != null) {
              val currentRows = path.lastOrNull()?.entries ?: entries()
              val entry =
                currentRows
                  ?.indices
                  ?.firstOrNull { currentRows.keyOf(it) == key }
                  ?.let { currentRows[it] }
              if (entry is SubMenu && entry.enabled) key else null
            } else null
        }
      }
      lastPointerKey = key
    }
  }
  val currentHandleMove by rememberUpdatedState(::handleMove)
  // A cascade row's bounds in the menu's own coordinates, for the row under the pointer.
  fun Modifier.recordRowBounds(key: RowKey?): Modifier = onGloballyPositioned { coordinates ->
    val bounds = rootCoordinates?.localBoundingBoxOf(coordinates) ?: return@onGloballyPositioned
    key?.let { rowBounds[it] = bounds }
  }

  Column(
    Modifier.onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        pressedAt[0] = null
        val rows = shown ?: return@onPreviewKeyEvent false
        val index = rowToChoose(rows, selected)
        when (event.key) {
          Key.DirectionDown,
          Key.DirectionUp -> {
            val step = if (event.key == Key.DirectionDown) 1 else -1
            nextSelectable(rows, rows.indexOf(selected), step)?.let { selected = rows.keyOf(it) }
            true
          }
          Key.Enter,
          Key.NumPadEnter -> {
            index?.let { choose(selected, rows[it]) }
            true
          }
          // handleRightKeyPressed: handleSelect(false), which opens a submenu and chooses nothing.
          Key.DirectionRight -> {
            val entry = index?.let(rows::get)
            if (entry is SubMenu) open(selected)
            true
          }
          Key.DirectionLeft ->
            when {
              path.isNotEmpty() -> {
                pathKeys = pathKeys.take(path.size - 1)
                true
              }
              back != null -> {
                back()
                true
              }
              else -> false
            }
          else -> false
        }
      }
      .onGloballyPositioned { place[0] = it }
      .pointerInput(Unit) {
        awaitPointerEventScope {
          while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press)
              pressedAt[0] = place[0]?.localToScreen(event.changes.first().position)
          }
        }
      }
      .focusRequester(focus)
      .focusable()
      .width(IntrinsicSize.Max)
      .widthIn(min = minWidth, max = Menus.maxWidth)
      .heightIn(
        max = with(LocalDensity.current) { LocalPopupRoom.current?.toDp() ?: Dp.Unspecified },
      )
      .popupContainer(Menus.radius)
      .padding(horizontal = Menus.horizontalInset, vertical = Menus.verticalInset)
      .then(if (cascade) Modifier.onGloballyPositioned { rootCoordinates = it } else Modifier)
      .then(
        if (cascade)
          Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
              while (true) {
                val event = awaitPointerEvent()
                if (event.type == PointerEventType.Move) {
                  currentHandleMove(event.changes.first().position)
                }
              }
            }
          }
        else Modifier,
      )
      .verticalScroll(rememberScrollState()),
  ) {
    // The row to go back has an icon.
    val iconColumn = keepsIconColumn || path.isNotEmpty() || shown.orEmpty().any(::hasIcon)
    path.lastOrNull()?.let { submenu ->
      MenuRow(
        label = submenu.label,
        shortcut = null,
        enabled = true,
        iconPath = "expui/general/chevronLeft.svg",
        iconColumn = iconColumn,
        trailingChevron = false,
        rowHeight = rowHeight,
        text = text,
      ) {
        pathKeys = pathKeys.take(path.size - 1)
      }
      Separator()
    }
    // Callers show the menu only once the entries are there (MenuOrSpinner).
    val current = shown ?: return@Column
    for ((index, entry) in current.withIndex()) {
      val key = current.keyOf(index)
      when (entry) {
        MenuSeparator -> Separator()
        is MenuHeading -> GroupHeaderSeparator(entry.label, hideLine = index == 0)
        is MenuItem ->
          if (cascade)
            Box(
              Modifier.recordRowBounds(key),
            ) {
              MenuRow(
                entry.label,
                entry.shortcut,
                entry.enabled,
                // A toggle that is on shows IntelliJ's check mark in the icon column
                // (ActionMenuItem with Toggleable); one that is off keeps the column empty.
                entry.iconPath ?: CHECKED_ICON.takeIf { entry.checked == true },
                iconColumn,
                false,
                rowHeight,
                text,
                labelColor = entry.labelColor,
                rowColor = entry.rowColor,
                selected = selected == key,
                onHover = {},
                onHoverRest = null,
                labelIconPath = entry.labelIconPath,
              ) {
                choose(key, entry)
              }
            }
          else
            MenuRow(
              entry.label,
              entry.shortcut,
              entry.enabled,
              // A toggle that is on shows IntelliJ's check mark in the icon column (ActionMenuItem
              // with Toggleable); one that is off keeps the column empty.
              entry.iconPath ?: CHECKED_ICON.takeIf { entry.checked == true },
              iconColumn,
              false,
              rowHeight,
              text,
              labelColor = entry.labelColor,
              rowColor = entry.rowColor,
              selected = selected == key,
              onHover = { selected = key },
              onHoverRest = null,
              labelIconPath = entry.labelIconPath,
            ) {
              choose(key, entry)
            }
        is SubMenu ->
          if (cascade)
            // The Box spans the menu's width at the row's top, the child's anchor.
            Box(
              Modifier.fillMaxWidth().recordRowBounds(key),
            ) {
              MenuRow(
                entry.label,
                null,
                entry.enabled,
                entry.iconPath ?: CHECKED_ICON.takeIf { entry.checked },
                iconColumn,
                true,
                rowHeight,
                text,
                selected = selected == key || child == key,
                onHover = {},
                onHoverRest = null,
                onChevronClick = entry.onClick?.let { { open(key) } },
              ) {
                choose(key, entry)
              }
              if (child == key) {
                val position =
                  with(LocalDensity.current) {
                    SubmenuPosition(STEP_X_PADDING.roundToPx(), Menus.verticalInset.roundToPx())
                  }
                // Escape in the submenu, or a click on this menu, closes the submenu only.
                AppPopup(position, onDismissRequest = { child = null }) {
                  Box(
                    Modifier.onGloballyPositioned { coordinates ->
                      val positionOnScreen = coordinates.positionOnScreen()
                      // Unspecified (NaN) until the popup window has a place on screen.
                      if (!positionOnScreen.isValid()) return@onGloballyPositioned
                      childBounds =
                        IntBounds(
                          (positionOnScreen.x / density).roundToInt(),
                          (positionOnScreen.y / density).roundToInt(),
                          (coordinates.size.width / density).roundToInt(),
                          (coordinates.size.height / density).roundToInt(),
                        )
                    },
                  ) {
                    Menu(
                      { entry.entries },
                      rowHeight,
                      cascade = true,
                      keepsIconColumn = keepsIconColumn,
                      back = {
                        childBounds = null
                        tracker.reset()
                        child = null
                      },
                      close = close,
                    )
                  }
                }
              }
            }
          else
            MenuRow(
              entry.label,
              null,
              entry.enabled,
              entry.iconPath ?: CHECKED_ICON.takeIf { entry.checked },
              iconColumn,
              true,
              rowHeight,
              text,
              selected = selected == key,
              onHover = { selected = key },
              onChevronClick = entry.onClick?.let { { open(key) } },
            ) {
              choose(key, entry)
            }
      }
    }
  }
}

@Composable
private fun MenuRow(
  label: String,
  shortcut: String?,
  enabled: Boolean,
  iconPath: String?,
  iconColumn: Boolean,
  trailingChevron: Boolean,
  rowHeight: Dp,
  text: TextStyle,
  labelColor: Color? = null,
  rowColor: Color? = null,
  selected: Boolean = false,
  onHover: (() -> Unit)? = null,
  onHoverRest: (() -> Unit)? = null,
  /** Set: the chevron is a target of its own (a [SubMenu] whose row click runs an action). */
  onChevronClick: (() -> Unit)? = null,
  labelIconPath: String? = null,
  onClick: () -> Unit,
) {
  val icons = LocalIcons.current
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  // ListPopupImpl's submenu timer: the pointer resting 250 ms on a row.
  if (onHover != null) LaunchedEffect(hovered) { if (hovered) onHover() }
  if (onHoverRest != null)
    LaunchedEffect(hovered) {
      if (hovered) {
        delay(SUBMENU_HOVER_DELAY_MILLIS)
        onHoverRest()
      }
    }
  Box(
    Modifier.fillMaxWidth()
      .height(rowHeight.withLargerText())
      .then(if (rowColor == null) Modifier else Modifier.background(rowColor))
      .padding(horizontal = Menus.selectionInset, vertical = 1.dp)
      .hoverable(interaction, enabled)
      .then(
        // Rows with [onHover] show the selection only, so the pointer and the keys never light two
        // rows.
        if ((selected || (onHover == null && hovered)) && enabled)
          Modifier.background(Menus.selection, RoundedCornerShape(Menus.selectionRadius))
        else Modifier,
      )
      .clickable(
        interactionSource = interaction,
        indication = null,
        enabled = enabled,
        onClick = onClick,
      ),
  ) {
    // The label takes the room the menu has (its width comes from the widest row,
    // IntrinsicSize.Max);
    // the shortcut and the submenu chevron sit at the right end.
    Row(
      Modifier.fillMaxWidth().align(Alignment.CenterStart).padding(horizontal = Menus.itemInset),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // IntelliJ keeps an icon column (Menu.maxGutterIconWidth 18) so labels line up.
      if (iconColumn)
        Box(Modifier.width(Menus.iconColumn), contentAlignment = Alignment.Center) {
          iconPath?.let(icons::painter)?.let {
            Image(
              it,
              null,
              Modifier.size(16.dp),
              colorFilter = disabledIconFilter.takeIf { !enabled }, // ActionMenuItem.updateIcon
            )
          }
        }
      Spacer(Modifier.width(Menus.iconTextGap))
      labelIconPath?.let(icons::painter)?.let {
        Image(it, null, Modifier.padding(end = Menus.labelIconGap).size(16.dp))
      }
      val shown = swingText(label, colored = enabled)
      BasicText(
        shown,
        style = text.copy(color = if (enabled) labelColor ?: Islands.text else Menus.disabled),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
          Modifier.weight(1f)
            .then(if (shortcut != null) Modifier.wantsShortcutGap() else Modifier)
            .stringWidth(shown.text, text),
      )
      shortcut?.let {
        BasicText(
          it,
          modifier = Modifier.padding(start = Menus.leastShortcutGap).stringWidth(it, text),
          style = text.copy(color = if (enabled) Menus.shortcut else Menus.disabled),
          maxLines = 1,
        )
      }
      if (trailingChevron)
        icons.painter("expui/general/chevronRight.svg")?.let {
          Image(
            it,
            null,
            Modifier.size(16.dp)
              .then(
                if (onChevronClick != null && enabled) Modifier.clickable(onClick = onChevronClick)
                else Modifier,
              ),
          )
        }
    }
  }
}

/**
 * The label asks for [Menus.shortcutGap] when the menu's width is worked out. In a menu that can't
 * get so wide, the gap shrinks to [Menus.leastShortcutGap] before the label is cut.
 */
private fun Modifier.wantsShortcutGap() = layout { measurable, constraints ->
  val placeable = measurable.measure(constraints)
  val more =
    if (constraints.hasBoundedWidth) 0 else (Menus.shortcutGap - Menus.leastShortcutGap).roundToPx()
  layout(placeable.width + more, placeable.height) { placeable.placeRelative(0, 0) }
}

/** `IdeaPopupMenuUI.hideEmptyIcon`: a toggle that is off counts, its icon is an empty one. */
private fun hasIcon(entry: MenuEntry) =
  when (entry) {
    is MenuItem -> entry.iconPath != null || entry.checked != null
    is SubMenu -> entry.iconPath != null || entry.checked
    MenuSeparator,
    is MenuHeading -> false
  }

private fun selectable(entry: MenuEntry) =
  (entry is MenuItem && entry.enabled) || (entry is SubMenu && entry.enabled)

/**
 * A row's key for the selection and the open submenus: its label and how many earlier rows in its
 * menu level have the same label. It stays with the row when rows are added above it (row 135) and
 * still tells two rows with one label apart. Example: [Run, Debug, Run] → (Run, 0), (Debug, 0),
 * (Run, 1).
 */
internal data class RowKey(val label: String, val nth: Int)

private val MenuEntry.rowLabel: String?
  get() =
    when (this) {
      is MenuItem -> label
      is SubMenu -> label
      MenuSeparator,
      is MenuHeading -> null
    }

/** The key of row [index]; null for a separator. */
internal fun List<MenuEntry>.keyOf(index: Int): RowKey? {
  val label = this[index].rowLabel ?: return null
  return RowKey(label, (0 until index).count { this[it].rowLabel == label })
}

/** The row with [key], or null when it is gone. */
internal fun List<MenuEntry>.indexOf(key: RowKey?): Int? = key?.let {
  indices.firstOrNull { index -> keyOf(index) == key }
}

/**
 * The row Up or Down goes to from [from] by [step]: the next selectable one, wrapping from the last
 * row to the first and back, as ScrollingUtil does with UISettings.cycleScrolling (the advanced
 * setting `ide.cycle.scrolling`, on by default) for ListPopupImpl (row 134). Null when no row is
 * selectable. Example: rows [A, separator, B], from B down → A.
 */
internal fun nextSelectable(rows: List<MenuEntry>, from: Int?, step: Int): Int? {
  var next = from ?: if (step > 0) -1 else rows.size
  repeat(rows.size) {
    next = (next + step).mod(rows.size)
    if (selectable(rows[next])) return next
  }
  return null
}

/**
 * The row Enter chooses: the selected one, only while it can be chosen (ListPopupImpl.handleSelect
 * checks isSelectable). Null when it is gone or disabled (row 133).
 */
internal fun rowToChoose(rows: List<MenuEntry>, selected: RowKey?): Int? =
  rows.indexOf(selected)?.takeIf { selectable(rows[it]) }

/**
 * The open in-place submenus for [keys] in the current [entries], outermost first: each key is
 * looked up among the previous level's rows, so their enabled states and actions are the current
 * ones (row 135); the path stops at the first key no longer there.
 */
internal fun resolvePath(entries: List<MenuEntry>?, keys: List<RowKey>): List<SubMenu> {
  val path = mutableListOf<SubMenu>()
  var rows = entries ?: return path
  for (key in keys) {
    val submenu = rows.indexOf(key)?.let(rows::get) as? SubMenu ?: break
    path += submenu
    rows = submenu.entries
  }
  return path
}

/** Whether the pointer move should select [key] and switch from [lastPointerKey]. */
internal fun pointerSelects(
  key: RowKey?,
  lastPointerKey: RowKey?,
  movingToChild: Boolean,
): Boolean {
  return key != null && key != lastPointerKey && !movingToChild
}

@Composable
private fun Separator() {
  // PopupMenuSeparator: 9 high, a 1 px line 10 from the sides.
  Box(Modifier.fillMaxWidth().height(9.dp).padding(horizontal = Menus.separatorInset)) {
    Box(Modifier.fillMaxWidth().height(1.dp).align(Alignment.Center).background(Menus.border))
  }
}

internal object Menus {
  val rowHeight = 24.dp // PopupMenu rows, the same for mouse and touch
  val labelIconGap = 2.dp // SimpleColoredComponent's iconTextGap (ElementsChooser's rows)
  val border
    get() = Islands.popupBorder // Separator.separatorColor = popup-border

  val selection
    get() = Islands.selectionBackground // MenuItem.selectionBackground

  val shortcut
    get() = Islands.textSecondary // MenuItem.acceleratorForeground = text-secondary

  val disabled
    get() = Islands.textDisabled // MenuItem.disabledForeground

  val radius = 8.dp // PopupMenu.borderCornerRadius
  val verticalInset = 6.dp // PopupMenu.borderInsets 6,1,6,1
  val horizontalInset = 1.dp
  val selectionInset = 7.dp // PopupMenu.Selection.outerInsets 1,7
  val selectionRadius = 4.dp // PopupMenu.Selection.arc 8
  val itemInset = 6.dp // PopupMenu.Selection.innerInsets 0,6
  val textInset = 13.dp
  val iconColumn = 18.dp // Menu.maxGutterIconWidth
  val iconTextGap = 4.dp
  val separatorInset = 10.dp
  val shortcutGap = 42.dp // measured, docs/intellij-look.md (issue 1051)
  val leastShortcutGap = 24.dp
  val minWidth = 180.dp // menuPopupMinWidth; the client's context menus have none (issue 1051)
  val maxWidth = 360.dp
}

private const val CHECKED_ICON = "expui/actions/checked.svg"

private const val SUBMENU_HOVER_DELAY_MILLIS = 250L

private val STEP_X_PADDING = 2.dp // WizardPopup.STEP_X_PADDING

/**
 * A submenu beside the row that opened it ([anchorBounds]: the row across the whole menu), as
 * `ListPopupImpl.showNextStepPopup` and `WizardPopup.show` place it: right of the menu, overlapping
 * it by [stepPadding] px, top raised by [verticalInset] so its first row is level with the row;
 * with no room on the right, left of the menu; then kept inside the window ([keep]).
 */
internal class SubmenuPosition(private val stepPadding: Int, private val verticalInset: Int) :
  PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset {
    var x = anchorBounds.right - stepPadding
    if (x + popupContentSize.width > windowSize.width)
      x = anchorBounds.left - popupContentSize.width + stepPadding
    return windowSize.keep(x, anchorBounds.top - verticalInset, popupContentSize)
  }
}
