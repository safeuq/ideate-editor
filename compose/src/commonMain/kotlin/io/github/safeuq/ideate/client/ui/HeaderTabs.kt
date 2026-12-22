package io.github.safeuq.ideate.client.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.BackendToolWindowView
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label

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
      BasicText(title, style = LocalClientFonts.current.label(), maxLines = 1, softWrap = false)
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
    BasicText(title, style = LocalClientFonts.current.label(), maxLines = 1, softWrap = false)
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
 * The tabs of a backend tool window with a painted panel (Run, Build) in its header: a chip per
 * `BeTab`, e.g. "Main" and "Slow". [onClose] gets the index of a tab closed by its button (only
 * tabs that are closeable have one).
 */
@Composable
fun BackendHeaderTabs(
  view: BackendToolWindowView,
  isActive: Boolean,
  onSelect: (Int) -> Unit,
  onClose: (Int) -> Unit,
) {
  Row(
    Modifier.horizontalScroll(rememberScrollState()),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    view.tabs.forEachIndexed { index, name ->
      HeaderTab(
        name,
        isSelected = index == view.selectedTab,
        isActive = isActive,
        onSelect = { onSelect(index) },
        onClose = if (view.closeable.getOrNull(index) == true) ({ onClose(index) }) else null,
      )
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
