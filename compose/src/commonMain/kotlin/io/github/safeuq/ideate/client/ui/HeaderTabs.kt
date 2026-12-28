package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.terminal.TerminalTabList
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.stringWidth
import io.github.safeuq.ideate.client.ui.theme.toolWindowTitle

/**
 * One tab of a tool window's header (Terminal's shells, Run's "Main", Problems' "File"), as
 * IntelliJ's Islands UI draws a ContentTabLabel: the label is the header row's height, and
 * IslandsTabPainter.paintTab fills a pill inside it, [Islands.headerTabHOffset] in from each side
 * and max(height - 28, 8) shorter, then outlines it in 1 dp. Its colours follow
 * [Islands.headerTabColors]: [isActive] is whether the tool window has the focus
 * (`window.isActive()` in TabContentLayout). [labelHeight]: the label's height, the tool window
 * header's by default; Search Everywhere's tabs are `TabbedPane.tabHeight` high. [onClose] null: no
 * close button; otherwise the close button is on the tab all the time, as ContentTabLabel's
 * CloseContentTabAction is available whenever the content can be closed (canBeClosed).
 */
@Composable
fun HeaderTab(
  title: String,
  isSelected: Boolean,
  isActive: Boolean,
  onSelect: () -> Unit,
  onClose: (() -> Unit)?,
  labelHeight: Dp = Islands.headerHeight,
  /** A left double-click on the tab (`ContentTabLabel`'s `doubleClickActions`). */
  onDoubleClick: (() -> Unit)? = null,
  /**
   * Whether the title is cut when there is no room for the whole tab. Not in a row that scrolls
   * sideways: its width has no limit, and Compose gives a weight there no width at all.
   */
  cutsTitle: Boolean = true,
  /** Before the title (`ToolWindow.SHOW_CONTENT_ICON`). */
  icon: HeaderTabIcon? = null,
  /** Shows the pin in place of the close button; [onClose] then takes the pin away. */
  isPinned: Boolean = false,
  /**
   * In grey after the title, e.g. File's 3 problems; 0 shows nothing. Not null: the label is HTML
   * (`ProblemsViewPanel.getName`), which keeps 2 dp more on each side of the text.
   */
  count: Int? = null,
) {
  val pill = RoundedCornerShape(Islands.headerTabRadius)
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val islands = Islands.isIslands
  val (fill, border) =
    if (islands) Islands.headerTabColors(isSelected, isActive, hovered)
    else Pair(Color.Transparent, Color.Transparent)
  // Without Islands, JBDefaultTabPainter fills the whole label and underlines it.
  val verticalOffset =
    if (islands) maxOf(labelHeight - Islands.headerTabFullHeight, Islands.headerTabMinVOffset)
    else 0.dp
  val underline =
    if (islands) Modifier
    else
      Modifier.drawBehind {
        Islands.headerTabUnderlineHover(isSelected, isActive, hovered)?.let { drawRect(it) }
        if (isSelected) {
          val height = Islands.headerTabUnderlineHeight.toPx()
          val radius = Islands.headerTabUnderlineRadius.toPx()
          drawRoundRect(
            Islands.headerTabUnderlineColor(isActive),
            topLeft = Offset(0f, size.height - height),
            size = Size(size.width, height),
            cornerRadius = CornerRadius(radius, radius),
          )
        }
      }
  Box(
    Modifier.height(labelHeight)
      .then(underline)
      .hoverable(interaction)
      .clickable(interaction, indication = null, onClick = onSelect)
      .then(onDoubleClick?.let { Modifier.onSecondPress(action = it) } ?: Modifier)
      .padding(horizontal = Islands.headerTabHOffset),
    contentAlignment = Alignment.Center,
  ) {
    val textInset = Islands.headerTabTextInset + if (count != null) 2.dp else 0.dp
    Row(
      Modifier.height(labelHeight - verticalOffset)
        .background(fill, pill)
        .border(1.dp, border, pill)
        // The close button's box is 20 dp around its 16 dp icon, so 2 dp less on each side of it.
        .padding(
          start = textInset,
          end = if (onClose == null) textInset else Islands.headerTabCloseEndInset - 2.dp,
        ),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      val style = LocalClientFonts.current.label()
      icon?.path?.let(LocalIcons.current::painter)?.let {
        // BaseLabel.updateTextAndIcon's half for a tab that isn't selected, and
        // RunContentManagerImpl's for a program that has ended.
        val alpha = (if (isSelected) 1f else 0.5f) * (if (icon.live) 1f else 0.5f)
        Image(it, null, Modifier.size(16.dp).alpha(alpha).liveBadge(icon.live))
        Spacer(Modifier.width(4.dp))
      }
      BasicText(
        title,
        (if (cutsTitle) Modifier.weight(1f, fill = false) else Modifier).stringWidth(title, style),
        style = style,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
      )
      TabCount(count, style)
      if (onClose != null) {
        Spacer(Modifier.width(Islands.headerTabCloseGap - 2.dp))
        TabCloseButton(title, isPinned, onClose)
      }
    }
  }
}

/** `ProblemsViewPanel.getName`: 8 dp after a tab's name its number in grey, in the name's font. */
@Composable
private fun TabCount(count: Int?, style: TextStyle) {
  if (count == null || count <= 0) return
  Spacer(Modifier.width(8.dp))
  BasicText(
    count.toString(),
    style = style.copy(color = Islands.textSecondary),
    maxLines = 1,
    softWrap = false,
  )
}

/**
 * One tab of a `TabbedPaneHeader` (ui/dsl/builder/components/TabbedPaneHeader.kt), Search
 * Everywhere's tab row. Its `HeaderTabbedPaneUI` is a `DarculaTabbedPaneUI`: with Islands,
 * `paintTabBackground` hands the tab to the Islands customization, which draws the [HeaderTab]
 * pill. Otherwise the underline style: the selected tab keeps the pane's background and gets a
 * `TabbedPane.underlineColor` bar `TabbedPane.tabSelectionHeight` (3 dp, High Contrast 5) high
 * along its bottom; a hovered tab, selected or not, is filled with `TabbedPane.hoverColor`. The tab
 * pane never has the focus here (the search field keeps it), so `TabbedPane.focusColor` is not
 * used.
 */
@Composable
fun TabbedPaneHeaderTab(title: String, isSelected: Boolean, onSelect: () -> Unit) {
  if (Islands.isIslands) {
    HeaderTab(
      title,
      isSelected = isSelected,
      isActive = true,
      onSelect = onSelect,
      onClose = null,
      labelHeight = TABBED_PANE_TAB_HEIGHT,
      cutsTitle = false,
    )
    return
  }
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  Box(
    Modifier.height(TABBED_PANE_TAB_HEIGHT)
      .drawBehind {
        // paintTabBackground fills a hovered tab, selected or not; paintTabBorder then draws the
        // bar.
        if (hovered) drawRect(Islands.color("TabbedPane.hoverColor"))
        if (isSelected) {
          val height = TABBED_PANE_SELECTION_HEIGHT.toPx()
          drawRect(
            Islands.color("TabbedPane.underlineColor"),
            topLeft = Offset(0f, size.height - height),
            size = Size(size.width, height),
          )
        }
      }
      .hoverable(interaction)
      .clickable(interaction, indication = null, onClick = onSelect)
      // TabbedPane.tabInsets 0,12,0,12; getTabLabelShiftY moves the label 1 down.
      .padding(start = 12.dp, end = 12.dp, top = 1.dp),
    contentAlignment = Alignment.Center,
  ) {
    val style = LocalClientFonts.current.label()
    BasicText(
      title,
      Modifier.stringWidth(title, style),
      style = style,
      maxLines = 1,
      softWrap = false,
    )
  }
}

/**
 * `TabbedPane.tabHeight` of the current theme (40 in the Islands and expUI themes, 32 in Darcula),
 * else 32, the `JBUI.CurrentTheme.TabbedPane.TAB_HEIGHT` default.
 */
internal val TABBED_PANE_TAB_HEIGHT: Dp
  get() = Islands.int("TabbedPane.tabHeight", 32).dp

/** `TabbedPane.tabSelectionHeight` of the current theme (3; High Contrast 5), else the JBUI 3. */
private val TABBED_PANE_SELECTION_HEIGHT: Dp
  get() = Islands.int("TabbedPane.tabSelectionHeight", 3).dp

/**
 * The tabs in a tool window's header: [names], e.g. Run's `["Main", "Slow"]`, and the [selected]
 * one's index. [onSelect] and [onClose] get a tab's index; only the [closeable] ones have a close
 * button.
 */
class HeaderTabList(
  val names: List<String>,
  val selected: Int,
  val closeable: List<Boolean> = emptyList(),
  val icons: List<HeaderTabIcon> = emptyList(),
  /** Closes these tabs, then selects the second argument, an index from before; null: as is. */
  val onClose: (List<Int>, Int?) -> Unit = { _, _ -> },
  /** [HeaderTab]'s `count` of each, e.g. how many problems the File tab lists; 0: none. */
  val counts: List<Int?> = emptyList(),
  val pinned: List<Boolean> = emptyList(),
  /** Pins (true) or unpins a tab; null: these tabs have no pin. */
  val onPin: ((Int, Boolean) -> Unit)? = null,
  val onSelect: (Int) -> Unit,
) {
  fun isCloseable(index: Int) = closeable.getOrNull(index) == true

  fun isPinned(index: Int) = pinned.getOrNull(index) == true

  /** The tab [by] further than the selected one, round and round (`TabNavigationActionBase`). */
  fun selectNext(by: Int) = onSelect((selected.coerceAtLeast(0) + by).mod(names.size))
}

/** A run's tab icon: its configuration's, with the green dot while the program is [live]. */
data class HeaderTabIcon(val path: String?, val live: Boolean)

/**
 * `LiveIndicatorIcons.withLiveIndicatorIcon` in the New UI: the success badge
 * (`IconManager.withIconBadge(icon, IconBadge.SUCCESS)`), a dot in `IconBadge.successBackground` at
 * `BadgeDotProvider`'s place (x 16.5/20, y 3.5/20, radius 3.5/20 of the icon) with a 1.5/20 ring
 * cut out of the icon round it.
 */
internal fun Modifier.liveBadge(shown: Boolean): Modifier =
  iconBadge(if (shown) Islands.color("IconBadge.successBackground") else null)

/** The badge of [liveBadge] in [color] (`IconBadge`); null: none. */
internal fun Modifier.iconBadge(color: Color?): Modifier =
  if (color == null) this
  else
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
      drawContent()
      val side = size.minDimension
      val center = Offset(size.width * 16.5f / 20, size.height * 3.5f / 20)
      drawCircle(Color.Black, side * (3.5f + 1.5f) / 20, center, blendMode = BlendMode.Clear)
      drawCircle(color, side * 3.5f / 20, center)
    }

/**
 * The [tabs] of a tool window's header: a [HeaderTab] each (`TabContentLayout`), or [grouped] into
 * one [ComboHeaderTab] (`ComboContentLayout`). A right click on one opens [headerTabMenu], then
 * [windowRows], the ⋮ menu's, and Hide, which only this menu has
 * (`ToolWindowImpl.createPopupGroup`).
 */
@Composable
fun HeaderTabs(
  tabs: HeaderTabList,
  isActive: Boolean,
  grouped: Boolean,
  windowRows: List<MenuEntry> = emptyList(),
  onHide: () -> Unit = {},
) {
  var listShown by remember { mutableStateOf(false) }
  @Composable
  fun Tab(index: Int, tab: @Composable () -> Unit) =
    ContextMenuArea(
      entries = {
        headerTabMenu(tabs, index) { listShown = true } +
          windowRows +
          MenuSeparator +
          MenuItem(
            IdeateBundle.message("toolwindow.button.hide"),
            ActionMenus.shortcutText("HideActiveWindow"),
            onClick = onHide,
          )
      },
    ) {
      tab()
      if (listShown && index == tabs.selected) {
        TabListPopup(tabs.names, tabs.selected, tabs.onSelect, tabs.counts) { listShown = false }
      }
    }
  if (grouped) {
    Tab(tabs.selected) { ComboHeaderTab(tabs.names, tabs.selected, tabs.counts, tabs.onSelect) }
    return
  }
  HeaderTabRow(tabs.names, tabs.selected, tabs.onSelect, counts = tabs.counts) {
    tabs.names.forEachIndexed { index, name ->
      Tab(index) {
        HeaderTab(
          name,
          isSelected = index == tabs.selected,
          isActive = isActive,
          onSelect = { tabs.onSelect(index) },
          onClose =
            when {
              !tabs.isCloseable(index) -> null
              tabs.isPinned(index) -> ({ tabs.onPin?.invoke(index, false) })
              else -> ({ tabs.onClose(listOf(index), null) })
            },
          isPinned = tabs.isPinned(index),
          icon = tabs.icons.getOrNull(index),
          count = tabs.counts.getOrNull(index),
        )
      }
    }
  }
}

/** Show List of Tabs (`TabContentLayout.showContentPopup`: `showUnderneathOf` the selected tab). */
@Composable
internal fun TabListPopup(
  names: List<String>,
  selected: Int,
  onSelect: (Int) -> Unit,
  counts: List<Int?> = emptyList(),
  onClose: () -> Unit,
) =
  AppPopup(DropDownPosition(beside = false), onDismissRequest = onClose) {
    TerminalTabList(names, selected, onSelect = onSelect, onClose = onClose, counts = counts)
  }

/** The menu of tab [index], as `ToolWindowContentUi.initContentActionGroup`. */
internal fun headerTabMenu(tabs: HeaderTabList, index: Int, showList: () -> Unit) =
  closeTabItems(tabs, index) +
    MenuSeparator +
    pinTabItems(tabs, index) +
    selectTabItems(tabs.names.size, tabs.selected, tabs.onSelect, showList) +
    MenuSeparator

/**
 * Close Tab, only for a tab that can be closed (`TabbedContentAction.CloseAction`), Close All
 * (`ToolWindowCloseAllTabsAction`) and Close Others, which selects the clicked tab
 * (`ToolWindowCloseOtherTabsAction`).
 */
internal fun closeTabItems(tabs: HeaderTabList, index: Int): List<MenuEntry> {
  val closeable = tabs.names.indices.filter(tabs::isCloseable)
  return listOfNotNull(
    MenuItem(
        IdeateBundle.message("terminal.menu.close.tab"),
        ActionMenus.shortcutText("CloseActiveTab"),
        onClick = { tabs.onClose(listOf(index), null) },
      )
      .takeIf { index in closeable },
    MenuItem(
      IdeateBundle.message("terminal.tab.menu.close.all"),
      ActionMenus.shortcutText("TW.CloseAllTabs"),
      enabled = closeable.isNotEmpty(),
      onClick = { tabs.onClose(closeable, null) },
    ),
    MenuItem(
      IdeateBundle.message("editor.tabs.close.others"),
      ActionMenus.shortcutText("TW.CloseOtherTabs"),
      enabled = (closeable - index).isNotEmpty(),
      onClick = { tabs.onClose(closeable - index, index) },
    ),
  )
}

/**
 * Pin Tab, or Unpin Tab with a check mark, and a separator (`PinActiveTabAction.TW`). Closing asks
 * only whether a tab can be closed, so the rows for that stay.
 */
private fun pinTabItems(tabs: HeaderTabList, index: Int): List<MenuEntry> {
  val onPin = tabs.onPin ?: return emptyList()
  return listOf(pinTabItem(tabs.isPinned(index)) { onPin(index, it) }, MenuSeparator)
}

internal fun pinTabItem(pinned: Boolean, onPin: (Boolean) -> Unit) =
  MenuItem(
    if (pinned) IdeateBundle.message("action.unpin.tab")
    else IdeateBundle.message("action.pin.tab"),
    ActionMenus.shortcutText("PinActiveTab"),
    checked = pinned,
    onClick = { onPin(!pinned) },
  )

/**
 * Select Next and Previous Tab from the [selected] one, wrapping (`TabNavigationActionBase`), and
 * Show List of Tabs, only there with two tabs or more (`ShowContentAction`).
 */
internal fun selectTabItems(
  count: Int,
  selected: Int,
  select: (Int) -> Unit,
  showList: () -> Unit,
): List<MenuEntry> {
  fun step(by: Int) = select((selected.coerceAtLeast(0) + by).mod(count))
  return listOfNotNull(
    MenuItem(
      IdeateBundle.message("terminal.tab.menu.next"),
      ActionMenus.shortcutText("NextTab"),
      enabled = count > 1,
      onClick = { step(1) },
    ),
    MenuItem(
      IdeateBundle.message("terminal.tab.menu.previous"),
      ActionMenus.shortcutText("PreviousTab"),
      enabled = count > 1,
      onClick = { step(-1) },
    ),
    MenuItem(
        IdeateBundle.message("terminal.tab.menu.list"),
        ActionMenus.shortcutText("ShowContent"),
        onClick = showList,
      )
      .takeIf { count > 1 },
  )
}

/**
 * The tabs of a header that don't fit ([indices]), listed by its Show Hidden Tabs button
 * (IntelliJ's `TabListAction`, `MorePopupAware`).
 */
class HiddenHeaderTabs {
  var indices by mutableStateOf(emptyList<Int>())
  var listShown by mutableStateOf(false)

  /** The button's place in the window, px. */
  var button: IntRect? = null
}

/** The [HiddenHeaderTabs] of the tool window around; the tabs report to it. */
val LocalHiddenHeaderTabs = staticCompositionLocalOf { HiddenHeaderTabs() }

/** `TabContentLayout.MORE_ICON_BORDER`: from the last shown tab to the list of the hidden ones. */
private val MORE_ICON_BORDER = 6.dp

/**
 * The widths `TabContentLayout.layout` gives tabs of the [preferred] widths in [room], 0 for a
 * hidden one. While they don't fit, the first goes, or the last once the [selected] one is first;
 * the selected one always stays. A tab that goes counts [extra] (1 dp) more than its width, so the
 * last one left may not fit whole and is cut, e.g. Production to 90 of its 91.
 */
internal fun headerTabWidths(
  preferred: List<Int>,
  selected: Int,
  room: Int,
  extra: Int,
): List<Int> {
  var first = 0
  var last = preferred.lastIndex
  var required = preferred.sum()
  while (required > room && first < last) {
    required -= extra + if (first != selected) preferred[first++] else preferred[last--]
  }
  var used = 0
  return preferred.mapIndexed { index, width ->
    val given = if (index in first..last) minOf(width, room - used) else 0
    used += given
    given
  }
}

/**
 * The tabs of a header in the room there is ([headerTabWidths]); [tabs] has one element for each of
 * [names]. The hidden ones are in the list of the header's Show Hidden Tabs button
 * (`TabContentLayout.showMorePopup`).
 */
@Composable
fun HeaderTabRow(
  names: List<String>,
  selected: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
  counts: List<Int?> = emptyList(),
  tabs: @Composable () -> Unit,
) {
  val hidden = LocalHiddenHeaderTabs.current
  DisposableEffect(hidden) { onDispose { hidden.indices = emptyList() } }
  Layout(
    contents =
      listOf(
        tabs,
        {
          Box {
            if (hidden.listShown) {
              val shown = remember { hidden.indices }
              val close = { hidden.listShown = false }
              val position = remember { DropDownPosition(beside = false, button = hidden.button) }
              AppPopup(position, onDismissRequest = close) {
                TerminalTabList(
                  shown.mapNotNull(names::getOrNull),
                  selected = 0,
                  onSelect = { onSelect(shown[it]) },
                  onClose = close,
                  counts = shown.map(counts::getOrNull),
                )
              }
            }
          }
        },
      ),
    modifier,
  ) { (tabMeasurables, listMeasurables), constraints ->
    val widths =
      headerTabWidths(
        tabMeasurables.map { it.maxIntrinsicWidth(constraints.maxHeight) },
        // `getContents()[0]` when none is selected.
        selected.coerceAtLeast(0),
        constraints.maxWidth,
        extra = 1.dp.roundToPx(),
      )
    val indices = widths.indices.filter { widths[it] <= 0 }
    if (hidden.indices != indices) hidden.indices = indices
    val placeables =
      tabMeasurables.zip(widths).mapNotNull { (tab, width) ->
        if (width > 0) tab.measure(Constraints(width, width, 0, constraints.maxHeight)) else null
      }
    val list = listMeasurables.single().measure(Constraints())
    val height = placeables.maxOfOrNull { it.height } ?: 0
    val width = placeables.sumOf { it.width }
    layout(width, height) {
      var x = 0
      for (tab in placeables) {
        tab.place(x, 0)
        x += tab.width
      }
      list.place(x + MORE_ICON_BORDER.roundToPx(), height)
    }
  }
}

/**
 * A window's tabs as one drop-down (Group Tabs), IntelliJ's `ContentComboLabel`: the [selected]
 * tab's name in bold and a chevron. A click opens the list of [names] under it, at least as wide as
 * the label (`ComboContentLayout.showContentPopup`); a row calls [onSelect] with its index. With
 * one tab it is only the name (`isToDrawCombo`).
 */
@Composable
fun ComboHeaderTab(
  names: List<String>,
  selected: Int,
  counts: List<Int?> = emptyList(),
  onSelect: (Int) -> Unit,
) {
  var listShown by remember { mutableStateOf(false) }
  var width by remember { mutableStateOf(0) }
  val several = names.size > 1
  Box(Modifier.onSizeChanged { width = it.width }) {
    Row(
      Modifier.height(Islands.headerHeight)
        .focusProperties { canFocus = false }
        .then(
          if (several)
            Modifier.clickable(
              remember { MutableInteractionSource() },
              indication = null,
              onClick = { listShown = true },
            )
          else Modifier,
        )
        .padding(start = Islands.headerComboStartInset),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      val title = names.getOrNull(selected).orEmpty()
      val style = LocalClientFonts.current.toolWindowTitle()
      BasicText(
        title,
        Modifier.weight(1f, fill = false).stringWidth(title, style),
        style = style,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      TabCount(counts.getOrNull(selected), style)
      Spacer(Modifier.width(Islands.headerComboIconGap))
      if (several)
        LocalIcons.current.painter("expui/general/chevronDown.svg")?.let {
          Image(it, null, Modifier.size(16.dp))
        }
    }
    if (listShown) {
      val close = { listShown = false }
      AppPopup(DropDownPosition(beside = false), onDismissRequest = close) {
        TerminalTabList(
          names,
          selected,
          onSelect = onSelect,
          onClose = close,
          minimumWidth = with(LocalDensity.current) { width.toDp() },
          counts = counts,
        )
      }
    }
  }
}

/**
 * Calls [action] on a second left press within the double-tap time. It only watches, so the first
 * click still selects the tab at once, as `ContentTabLabel` selects on the press and runs its
 * double-click actions on `getClickCount() == 2`. [byTouch]: a double tap too.
 */
internal fun Modifier.onSecondPress(byTouch: Boolean = false, action: () -> Unit) = composed {
  val current by rememberUpdatedState(action)
  pointerInput(Unit) {
    var lastPress: Long? = null
    awaitPointerEventScope {
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val isTap = byTouch && event.changes.first().type == PointerType.Touch
        if (event.type != PointerEventType.Press || !isTap && !event.buttons.isPrimaryPressed)
          continue
        val time = event.changes.first().uptimeMillis
        val previous = lastPress
        if (previous != null && time - previous <= viewConfiguration.doubleTapTimeoutMillis) {
          lastPress = null
          current()
        } else lastPress = time
      }
    }
  }
}
