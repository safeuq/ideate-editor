package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
      .then(onDoubleClick?.let { Modifier.onSecondPress(it) } ?: Modifier)
      .padding(horizontal = Islands.headerTabHOffset),
    contentAlignment = Alignment.Center,
  ) {
    Row(
      Modifier.height(labelHeight - verticalOffset)
        .background(fill, pill)
        .border(1.dp, border, pill)
        // The close button's box is 20 dp around its 16 dp icon, so 2 dp less on each side of it.
        .padding(
          start = Islands.headerTabTextInset,
          end =
            if (onClose == null) Islands.headerTabTextInset
            else Islands.headerTabCloseEndInset - 2.dp,
        ),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      val style = LocalClientFonts.current.label()
      BasicText(
        title,
        Modifier.stringWidth(title, style),
        style = style,
        maxLines = 1,
        softWrap = false,
      )
      if (onClose != null) {
        Spacer(Modifier.width(Islands.headerTabCloseGap - 2.dp))
        TabCloseButton(title, onClose)
      }
    }
  }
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
  val onClose: (Int) -> Unit = {},
  val onSelect: (Int) -> Unit,
)

/**
 * The [tabs] of a tool window's header: a [HeaderTab] each (`TabContentLayout`), or [grouped] into
 * one [ComboHeaderTab] (`ComboContentLayout`).
 */
@Composable
fun HeaderTabs(tabs: HeaderTabList, isActive: Boolean, grouped: Boolean) {
  if (grouped) {
    ComboHeaderTab(tabs.names, tabs.selected, tabs.onSelect)
    return
  }
  Row(
    Modifier.horizontalScroll(rememberScrollState()),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    tabs.names.forEachIndexed { index, name ->
      HeaderTab(
        name,
        isSelected = index == tabs.selected,
        isActive = isActive,
        onSelect = { tabs.onSelect(index) },
        onClose = if (tabs.closeable.getOrNull(index) == true) ({ tabs.onClose(index) }) else null,
      )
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
fun ComboHeaderTab(names: List<String>, selected: Int, onSelect: (Int) -> Unit) {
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
        )
      }
    }
  }
}

/**
 * Calls [action] on a second left press within the double-tap time. It only watches, so the first
 * click still selects the tab at once, as `ContentTabLabel` selects on the press and runs its
 * double-click actions on `getClickCount() == 2`.
 */
private fun Modifier.onSecondPress(action: () -> Unit) = composed {
  val current by rememberUpdatedState(action)
  pointerInput(Unit) {
    var lastPress: Long? = null
    awaitPointerEventScope {
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        if (event.type != PointerEventType.Press || !event.buttons.isPrimaryPressed) continue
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
