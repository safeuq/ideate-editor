package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jetbrains.ide.model.uiautomation.BeProgressColor
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ConnectionDetails
import io.github.safeuq.ideate.client.session.ConnectionWidget
import io.github.safeuq.ideate.client.session.ConnectionWidgetLook
import io.github.safeuq.ideate.client.session.PanelButton
import io.github.safeuq.ideate.client.session.PanelButtonRoom
import io.github.safeuq.ideate.client.session.PanelCell
import io.github.safeuq.ideate.client.session.PanelGrid
import io.github.safeuq.ideate.client.session.PanelMargin
import io.github.safeuq.ideate.client.session.PanelMeter
import io.github.safeuq.ideate.client.session.PanelNode
import io.github.safeuq.ideate.client.session.PanelTab
import io.github.safeuq.ideate.client.session.PanelText
import io.github.safeuq.ideate.client.session.PanelTextField
import io.github.safeuq.ideate.client.session.PopupTextField
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.DeterminateHorizontalProgressBar
import io.github.safeuq.ideate.client.ui.component.OutlinedButton
import io.github.safeuq.ideate.client.ui.component.TextField
import io.github.safeuq.ideate.client.ui.component.popupContainer
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.ThemeKeys
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.small
import io.github.safeuq.ideate.client.ui.theme.withLargerText
import kotlinx.coroutines.delay

/**
 * JetBrains Client's connection widget (`ConnectionLabelDropdown`), first in the main toolbar: the
 * backend's icon, the host name and a chevron. While the connection is down the icon is red and
 * `StatusLabel`'s "No connection" stands before the name, 15 high with round ends, its font one
 * smaller than the toolbar's. A click opens [details]. [narrow] (a phone held upright): the icon
 * alone, and only while the connection is down, so that the run selector keeps its room; a row of
 * the ⋮ menu then sets [open] (deviations.md, D42).
 */
@Composable
internal fun ConnectionWidget(
  look: ConnectionWidgetLook?,
  disconnected: Boolean,
  narrow: Boolean,
  control: Modifier,
  open: MutableState<Boolean>,
  details: @Composable () -> Unit,
) {
  if (look == null && !disconnected) return
  val icons = LocalIcons.current
  val fonts = LocalClientFonts.current
  val noConnection = IdeateBundle.message("toolbar.no.connection")
  var isOpen by open
  // As high as the button when that is hidden: the popup goes under it.
  Box(Modifier.height(Islands.toolbarButton)) {
    if (!narrow || disconnected)
      ToolbarDropdown(control, onClick = { isOpen = look != null }, selected = isOpen) {
        val iconPath = if (disconnected) "expui/status/error.svg" else look?.iconPath
        iconPath?.let(icons::painter)?.let {
          Image(it, if (disconnected) noConnection else look?.name, Modifier.size(16.dp))
        }
        if (narrow) return@ToolbarDropdown
        if (disconnected)
          BasicText(
            noConnection,
            Modifier.padding(start = 5.dp)
              .height(15.dp.withLargerText())
              .background(Islands.dangerStatusBackground, RoundedCornerShape(50))
              .padding(horizontal = 7.dp),
            style =
              fonts
                .label(Islands.dangerStatusForeground)
                .copy(fontSize = (Islands.toolbarFontSize - 1).sp),
            maxLines = 1,
          )
        if (look == null) return@ToolbarDropdown
        BasicText(
          look.name,
          // The icon label's 5 after the icon, then the name label's own 5.
          Modifier.padding(start = 10.dp),
          style = fonts.label(Islands.headerText).copy(fontSize = Islands.toolbarFontSize.sp),
          maxLines = 1,
        )
        icons.painter("expui/general/chevronDown.svg")?.let {
          Image(it, null, Modifier.padding(start = 4.dp, end = 4.dp).size(16.dp))
        }
      }
    if (isOpen)
      AppPopup(
        DropDownPosition(beside = false),
        onDismissRequest = { isOpen = false },
      ) {
        details()
      }
  }
}

/**
 * The widget's popup (`PopupKt.createPopup`): the title, the backend's header and its tabs. [ping]
 * measures one round trip in ms; it runs every second while the popup is open
 * (`rdct.connection.diagnostic.service.ping.interval.seconds`). [narrow] (a phone held upright): 16
 * from the window's sides, as the backend's popups are there.
 */
@Composable
internal fun ConnectionDetailsPopup(
  details: ConnectionDetails,
  disconnected: Boolean,
  narrow: Boolean,
  onSelect: (PanelTab) -> Unit = {},
  onType: (PopupTextField, String) -> Unit = { _, _ -> },
  onClick: (PanelButton) -> Unit = {},
  ping: suspend () -> Long,
) {
  var latency by remember { mutableStateOf<Long?>(null) }
  LaunchedEffect(disconnected) {
    while (!disconnected) {
      latency = ping()
      delay(PING_INTERVAL_MILLIS)
    }
  }
  val client = ClientValues(latency, disconnected, onType, onClick)
  val fonts = LocalClientFonts.current
  val radius = 8.dp
  Column(
    Modifier.padding(horizontal = if (narrow) 16.dp else 0.dp)
      .widthIn(max = DetailsLook.width)
      .fillMaxWidth()
      .height(DetailsLook.height)
      .popupContainer(radius)
      .clip(RoundedCornerShape(radius))
      .background(Islands.color("Panel.background")),
  ) {
    Box(
      Modifier.fillMaxWidth()
        .height(DetailsLook.titleHeight.withLargerText())
        .background(Islands.color("Popup.Header.activeBackground")),
      contentAlignment = Alignment.Center,
    ) {
      BasicText(
        IdeateBundle.message("connection.details.title"),
        style = fonts.label().copy(fontWeight = FontWeight.Bold),
        maxLines = 1,
      )
    }
    details.header?.let { Panel(it, client) }
    var selected by remember { mutableStateOf(0) }
    val tab = details.tabs.getOrNull(selected) ?: details.tabs.firstOrNull() ?: return@Column
    LaunchedEffect(tab.index) { onSelect(tab) }
    Row(Modifier.padding(start = 10.dp, top = DetailsLook.gap)) {
      details.tabs.forEachIndexed { index, each ->
        HeaderTab(
          each.title,
          isSelected = each === tab,
          isActive = true,
          onSelect = { selected = index },
          onClose = null,
          labelHeight = DetailsLook.tabHeight.withLargerText(),
          cutsTitle = false,
        )
      }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.popupBorder))
    Box(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
      Panel(tab.content, client)
    }
  }
}

/** What the client itself puts into the backend's panel, and where typing and clicks go. */
private class ClientValues(
  val latency: Long?,
  val disconnected: Boolean,
  val onType: (PopupTextField, String) -> Unit,
  val onClick: (PanelButton) -> Unit,
) {
  /**
   * [text] as `PopupCustomValuesKt.insertCustomValuesFromClient` leaves it, null when hidden: the
   * measured latency in `PingLabel`, `NoConnectionLabel` only while the connection is down, and no
   * load or usage then.
   */
  fun of(text: PanelText): PanelText? =
    when {
      text.controlId == ConnectionWidget.NO_CONNECTION_LABEL -> text.takeIf { disconnected }
      text.controlId == "PingLabel" ->
        when {
          disconnected -> text.copy(text = IdeateBundle.message("toolbar.no.connection"))
          latency != null ->
            text.copy(text = IdeateBundle.message("connection.details.ping", latency))
          else -> text
        }
      disconnected && hiddenOffline.matches(text.controlId) -> null
      else -> text
    }

  private companion object {
    val hiddenOffline = Regex("LoadAverage.*Label|.*ControlProvider(ValueText|Percentage)")
  }
}

/** Draws a backend panel as `GridViewControl` lays it out: 5 between a grid's cells. */
@Composable
private fun Panel(node: PanelNode, client: ClientValues) {
  when (node) {
    is PanelGrid ->
      if (node.vertical)
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(DetailsLook.gap)) {
          node.cells.forEach { cell ->
            Box { cell.content?.let { Panel(it, client) } }
          }
        }
      else if (node.cells.none { it.fill })
        // Under each other where a phone has no room for the latency and the load in one row.
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(DetailsLook.gap),
          verticalArrangement = Arrangement.spacedBy(DetailsLook.gap),
          itemVerticalAlignment = Alignment.CenterVertically,
        ) {
          groups(node.cells).forEach { group ->
            Row(
              horizontalArrangement = Arrangement.spacedBy(DetailsLook.gap),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              group.forEach { cell ->
                // A field gives way where a phone has no room for it.
                Box(
                  if (cell.content is PanelTextField) Modifier.weight(1f, fill = false)
                  else Modifier,
                ) {
                  cell.content?.let { Panel(it, client) }
                }
              }
            }
          }
        }
      else
        Row(
          horizontalArrangement = Arrangement.spacedBy(DetailsLook.gap),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          node.cells.forEach { cell ->
            Box(if (cell.fill) Modifier.weight(1f) else Modifier) {
              cell.content?.let { Panel(it, client) }
            }
          }
        }
    is PanelMargin ->
      Box(
        Modifier.padding(node.left.dp, node.top.dp, node.right.dp, node.bottom.dp),
      ) {
        node.content?.let { Panel(it, client) }
      }
    is PanelText -> client.of(node)?.let { PanelLabel(it) }
    is PanelTextField ->
      TextField(
        node.field.text,
        { client.onType(node.field, it) },
        Modifier.padding(DetailsLook.inset).widthIn(max = DetailsLook.fieldWidth).fillMaxWidth(),
        enabled = !client.disconnected,
      )
    is PanelButton ->
      OutlinedButton(
        node.text,
        Modifier.padding(DetailsLook.inset),
        enabled = !client.disconnected,
      ) {
        client.onClick(node)
      }
    is PanelButtonRoom -> Spacer(Modifier.size(24.dp))
    is PanelMeter ->
      DeterminateHorizontalProgressBar(
        if (client.disconnected) 0f else (node.percent / 100).toFloat(),
        Modifier.fillMaxWidth(),
        color = meterColor(node.color),
      )
  }
}

/**
 * A row's cells that stay together: a margin after a cell ends its group, e.g. the 25 after "Total
 * latency: 7ms", before "Load average: 9.14 11.44 12.55".
 */
private fun groups(cells: List<PanelCell>): List<List<PanelCell>> =
  cells
    .fold(listOf(emptyList<PanelCell>())) { groups, cell ->
      val grown = groups.dropLast(1).plusElement(groups.last() + cell)
      val endsHere = (cell.content as? PanelMargin)?.let { it.right > 0 } == true
      if (endsHere) grown.plusElement(emptyList()) else grown
    }
    .filter { it.isNotEmpty() }

@Composable
private fun PanelLabel(text: PanelText) {
  Row(
    // A coloured text is a SimpleColoredComponent, 2 taller on both sides.
    when {
      text.small -> Modifier.padding(start = 3.dp).heightIn(min = 20.dp)
      text.secondary -> Modifier.heightIn(min = 21.dp)
      else -> Modifier
    },
    verticalAlignment = Alignment.CenterVertically,
  ) {
    text.iconPath?.let(LocalIcons.current::painter)?.let {
      Image(it, null, Modifier.size(16.dp))
      if (text.text.isNotEmpty()) Spacer(Modifier.size(4.dp))
    }
    val color = if (text.secondary) Islands.textSecondary else Islands.text
    val fonts = LocalClientFonts.current
    val style = if (text.small) fonts.small(color) else fonts.label(color)
    BasicText(
      text.text,
      style = if (text.bold) style.copy(fontWeight = FontWeight.Bold) else style,
      maxLines = if (text.wraps) Int.MAX_VALUE else 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

/**
 * `DarculaProgressBarUI`'s colour for the `ColorProgressBar` one `ProgressViewControl` sets, with
 * `JBUI.CurrentTheme.ProgressBar`'s defaults; null: the bar's own.
 */
private fun meterColor(color: BeProgressColor): Color? {
  fun named(key: String, light: Long, dark: Long) =
    ThemeKeys.color(key) ?: Color(if (LafManager.currentTheme.isDark) dark else light)
  return when (color) {
    BeProgressColor.Green -> named("ProgressBar.passedColor", 0xFF55A76A, 0xFF4E8052)
    BeProgressColor.Yellow -> named("ProgressBar.warningColor", 0xFFF0A732, 0xFFD9A343)
    BeProgressColor.Red -> named("ProgressBar.failedColor", 0xFFE55765, 0xFF9C4E4E)
    BeProgressColor.Default -> null
  }
}

private const val PING_INTERVAL_MILLIS = 1_000L

private object DetailsLook {
  val width = 500.dp // PopupKt's minimum size
  val height = 430.dp
  val titleHeight = 39.dp
  val tabHeight = 29.dp
  val gap = 5.dp
  val inset = 3.dp // a Swing field's and button's room for the focus ring
  val fieldWidth = 220.dp
}
