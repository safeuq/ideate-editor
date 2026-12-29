package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.jetbrains.ide.model.uiautomation.BeProgressColor
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ConnectionDetails
import io.github.safeuq.ideate.client.session.ConnectionPopupState
import io.github.safeuq.ideate.client.session.ConnectionWidget
import io.github.safeuq.ideate.client.session.ConnectionWidgetLook
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.EditorScheme.Companion.toArgb
import io.github.safeuq.ideate.client.session.PanelButton
import io.github.safeuq.ideate.client.session.PanelButtonRoom
import io.github.safeuq.ideate.client.session.PanelCell
import io.github.safeuq.ideate.client.session.PanelGrid
import io.github.safeuq.ideate.client.session.PanelIcon
import io.github.safeuq.ideate.client.session.PanelLink
import io.github.safeuq.ideate.client.session.PanelMargin
import io.github.safeuq.ideate.client.session.PanelMeter
import io.github.safeuq.ideate.client.session.PanelNode
import io.github.safeuq.ideate.client.session.PanelReadOnlyText
import io.github.safeuq.ideate.client.session.PanelTab
import io.github.safeuq.ideate.client.session.PanelTable
import io.github.safeuq.ideate.client.session.PanelTableRow
import io.github.safeuq.ideate.client.session.PanelText
import io.github.safeuq.ideate.client.session.PanelTextField
import io.github.safeuq.ideate.client.session.PanelToolbar
import io.github.safeuq.ideate.client.session.PanelToolbarButton
import io.github.safeuq.ideate.client.session.PopupTextField
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.DeterminateHorizontalProgressBar
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.Link
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.OutlinedButton
import io.github.safeuq.ideate.client.ui.component.PopupFrame
import io.github.safeuq.ideate.client.ui.component.TextField
import io.github.safeuq.ideate.client.ui.component.TooltipAlignment
import io.github.safeuq.ideate.client.ui.component.TooltipPanel
import io.github.safeuq.ideate.client.ui.component.popupContainer
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.ThemeKeys
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.small
import io.github.safeuq.ideate.client.ui.theme.withLargerText
import kotlin.math.roundToInt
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
  val nameStyle = fonts.label(Islands.headerText).copy(fontSize = Islands.toolbarFontSize.sp)
  val nameShown = look?.name?.takeIf { !narrow }
  val compressible = nameShown?.let { Modifier.compressible(rememberTextMeasurer(), it, nameStyle) }
  var isOpen by open
  // As high as the button when that is hidden: the popup goes under it.
  Box((compressible ?: Modifier).height(Islands.toolbarButton)) {
    if (!narrow || disconnected)
      ToolbarDropdown(control, onClick = { isOpen = look != null }, selected = isOpen) { hover ->
        val iconPath = if (disconnected) "expui/status/error.svg" else look?.iconPath
        val icon = iconPath?.let(icons::painter)
        icon?.let {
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
        // The icon label's 5 after the icon, then the name label's own 5.
        CompressibleText(
          look.name,
          nameStyle,
          hover,
          hasIcon = icon != null,
          Modifier.padding(start = 10.dp),
        )
        icons.painter("expui/general/chevronDown.svg")?.let {
          Image(it, null, Modifier.padding(start = 4.dp, end = 4.dp).size(16.dp))
        }
      }
    if (isOpen)
      AppPopup(
        DropDownPosition(beside = false),
        onDismissRequest = { isOpen = false },
        frame =
          PopupFrame(
            pinned = ConnectionPopupState.isDetached,
            titleHeight = DetailsLook.titleHeight.withLargerText(),
            minimum = DpSize(DetailsLook.width, DetailsLook.height),
            size = ConnectionPopupState.size?.let { DpSize(it.width.dp, it.height.dp) },
            onResized = {
              ConnectionPopupState.resized(
                ConnectionPopupState.Size(
                  it.width.value.roundToInt(),
                  it.height.value.roundToInt(),
                ),
              )
            },
          ),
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
  scheme: EditorScheme? = null,
  onSelect: (PanelTab) -> Unit = {},
  onType: (PopupTextField, String) -> Unit = { _, _ -> },
  onClick: (PanelButton) -> Unit = {},
  onLink: (PanelLink) -> Unit = {},
  onSelectRow: (PanelTable, PanelTableRow) -> Unit = { _, _ -> },
  onToolbarButton: (PanelToolbarButton, (List<MenuEntry>) -> Unit) -> Unit = { _, _ -> },
  ping: suspend () -> Long,
) {
  var latency by remember { mutableStateOf<Long?>(null) }
  LaunchedEffect(disconnected) {
    while (!disconnected) {
      latency = ping()
      delay(PING_INTERVAL_MILLIS)
    }
  }
  val client =
    ClientValues(
      latency,
      disconnected,
      scheme,
      onType,
      onClick,
      onLink,
      onSelectRow,
      onToolbarButton,
    )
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
      val hasPin = LocalPopupHost.current.framesPopups
      BasicText(
        IdeateBundle.message("connection.details.title"),
        // In the middle of the room left of the button's panel, as TitlePanel lays it out.
        Modifier.padding(end = if (hasPin) DetailsLook.pinPanel else 0.dp),
        style = fonts.label().copy(fontWeight = FontWeight.Bold),
        maxLines = 1,
      )
      if (hasPin) PinButton(Modifier.align(Alignment.CenterEnd))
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
    // A table takes the room there is and scrolls by itself; everything else scrolls as a whole.
    if (hasTable(tab.content))
      Box(Modifier.fillMaxWidth().weight(1f)) { Panel(tab.content, client) }
    else
      key(tab.index) {
        Box(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
          Panel(tab.content, client)
        }
      }
  }
}

/** The title's one action (`PopupSettingsKt.getPopupSettingsActions`). */
@Composable
private fun PinButton(modifier: Modifier) {
  val pinned = ConnectionPopupState.isDetached
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  IconButton(
    "expui/general/pin.svg",
    if (pinned) IdeateBundle.message("connection.details.unpin")
    else IdeateBundle.message("connection.details.pin"),
    onClick = ConnectionPopupState::toggleDetached,
    modifier.padding(end = DetailsLook.pinGap).hoverable(interaction),
    size = DetailsLook.pinHeight,
    width = DetailsLook.pinWidth,
    selected = pinned || hovered, // IdeaActionButtonLookBCC has one colour for both
  )
}

/** What the client itself puts into the backend's panel, and where typing and clicks go. */
private class ClientValues(
  val latency: Long?,
  val disconnected: Boolean,
  val scheme: EditorScheme?,
  val onType: (PopupTextField, String) -> Unit,
  val onClick: (PanelButton) -> Unit,
  val onLink: (PanelLink) -> Unit,
  val onSelectRow: (PanelTable, PanelTableRow) -> Unit,
  val onToolbarButton: (PanelToolbarButton, (List<MenuEntry>) -> Unit) -> Unit,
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
            Box(if (hasTable(cell.content)) Modifier.weight(1f) else Modifier) {
              cell.content?.let { Panel(it, client) }
            }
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
    is PanelReadOnlyText -> PanelReadOnlyTextView(node.text, client.scheme)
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
        enabled = node.enabled && !client.disconnected,
      ) {
        client.onClick(node)
      }
    is PanelLink -> Link(node.text, { client.onLink(node) }, enabled = !client.disconnected)
    is PanelIcon -> PanelStateIcon(node)
    is PanelToolbar ->
      Column(Modifier.fillMaxSize()) {
        PanelToolbarRow(node, client)
        Box(Modifier.fillMaxWidth().weight(1f)) { node.content?.let { Panel(it, client) } }
      }
    is PanelTable -> PanelTableView(node, client)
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
 * `TextControlWithLanguageViewControl`'s editor for a read-only text (`MethodSignatureComponent`):
 * as high as its text, on the caret row's colour, with a text field's border. A wrapped row starts
 * one character further right.
 */
@Composable
private fun PanelReadOnlyTextView(text: String, scheme: EditorScheme?) {
  val style =
    editorTextStyle(scheme?.let { Color(it.foreground) } ?: Islands.text)
      .copy(textIndent = TextIndent(restLine = 0.6.em))
  SelectionContainer {
    Column(
      Modifier.fillMaxWidth()
        .padding(DetailsLook.inset)
        .background(scheme?.color("CARET_ROW_COLOR")?.let(::Color) ?: Color.Transparent)
        .border(1.dp, Islands.controlBorder)
        .padding(horizontal = 5.dp, vertical = 3.dp),
    ) {
      text.lines().forEach { BasicText(it, style = style) }
    }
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
    val color =
      text.color?.toArgb(LafManager.currentTheme.isDark)?.let(::Color)
        ?: if (text.secondary) Islands.textSecondary else Islands.text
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

/** Whether [node] is or holds a table, which fills the height instead of having its own. */
private fun hasTable(node: PanelNode?): Boolean =
  when (node) {
    is PanelTable -> true
    is PanelToolbar -> hasTable(node.content)
    is PanelMargin -> hasTable(node.content)
    is PanelGrid -> node.cells.any { hasTable(it.content) }
    else -> false
  }

/** `ToolbarViewControl`'s row: a button, or one that opens its group's menu under it. */
@Composable
private fun PanelToolbarRow(toolbar: PanelToolbar, client: ClientValues) {
  Row(
    Modifier.height(DetailsLook.toolbarHeight).padding(start = 7.dp, top = DetailsLook.gap),
  ) {
    toolbar.buttons.forEach { button ->
      var menu by remember { mutableStateOf<List<MenuEntry>?>(null) }
      Box(contentAlignment = Alignment.Center) {
        val enabled = button.enabled && !client.disconnected
        button.iconPath?.let {
          IconButton(
            it,
            button.text,
            { client.onToolbarButton(button) { entries -> menu = entries } },
            size = 24.dp,
            width = 26.dp,
            enabled = enabled,
            selected = menu != null,
          )
        }
        if (button.groupId != null)
          LocalIcons.current.painter("expui/general/dropdown.svg")?.let {
            Image(it, null, Modifier.size(16.dp))
          }
        menu?.let { entries -> DropDownMenu(entries, beside = false) { menu = null } }
      }
    }
  }
}

/**
 * `BeTreeTable` without a header: 24 high rows, one selected cell. A column is as wide as its
 * widest cell, the filling ones share the rest (`BeTreeGridSizeAdjuster`).
 */
@Composable
private fun PanelTableView(table: PanelTable, client: ClientValues) {
  // The cell clicked last; a new row starts in its first field (`autoStartEditing`).
  var selectedColumn by remember { mutableStateOf<Int?>(null) }
  Box(
    Modifier.fillMaxSize()
      .border(1.dp, Islands.borders)
      .background(Islands.color("Tree.background"))
      .padding(1.dp),
  ) {
    if (table.rows.isEmpty())
      BasicText(
        table.emptyText,
        // StatusText: a third of the way down.
        Modifier.align(BiasAlignment(0f, -1 / 3f)),
        style = LocalClientFonts.current.label(Islands.textSecondary),
      )
    Row(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
      table.columns.forEachIndexed { index, column ->
        Column(if (column.fill) Modifier.weight(1f) else Modifier.width(IntrinsicSize.Max)) {
          table.rows.forEach { row ->
            val cell = row.cells.getOrNull(index)
            val isText = fieldOf(cell) != null
            val firstField = row.cells.indexOfFirst { fieldOf(it) != null }
            val isSelected = row.selected && index == (selectedColumn ?: firstField)
            fun select() {
              selectedColumn = index
              if (!row.selected && !client.disconnected) client.onSelectRow(table, row)
            }
            key(row.line) {
              Box(
                Modifier.fillMaxWidth()
                  .height(DetailsLook.rowHeight.withLargerText())
                  .background(if (isSelected) Islands.selectionBackground else Color.Transparent)
                  .then(
                    if (isText || cell is PanelLink) Modifier
                    else Modifier.pointerInput(row) { detectTapGestures { select() } },
                  )
                  .padding(horizontal = if (isText) 0.dp else 2.dp),
                contentAlignment = if (column.right) Alignment.CenterEnd else Alignment.CenterStart,
              ) {
                val field = fieldOf(cell)
                if (field == null) cell?.let { Panel(it, client) }
                else
                  PanelCellField(
                    field,
                    client,
                    startsHere = row.selected && index == firstField,
                    onFocus = ::select,
                  )
              }
            }
          }
        }
      }
    }
  }
}

/** The text field in a table's cell; the backend puts Forwarded To's into a grid of its own. */
private fun fieldOf(cell: PanelNode?): PopupTextField? =
  when (cell) {
    is PanelTextField -> cell.field
    is PanelGrid -> fieldOf(cell.cells.singleOrNull()?.content)
    else -> null
  }

/**
 * `BeTextBoxRenderer`: a text that is a field over the whole cell while it has the focus. A bad
 * value is red, with the reason as a tooltip. [startsHere]: an empty field takes the focus.
 */
@Composable
private fun PanelCellField(
  field: PopupTextField,
  client: ClientValues,
  startsHere: Boolean,
  onFocus: () -> Unit,
) {
  val requester = remember { FocusRequester() }
  var focused by remember { mutableStateOf(false) }
  val enabled = field.enabled && !client.disconnected
  // The backend selects a new row just after it added it.
  LaunchedEffect(field, startsHere) {
    if (startsHere && enabled && field.text.isEmpty()) requester.requestFocus()
  }
  val outline = if (field.isError) Islands.textError else Islands.focusBorder
  Box(Modifier.fillMaxSize()) {
    TextField(
      field.text,
      { client.onType(field, it) },
      Modifier.fillMaxSize()
        .focusRequester(requester)
        .onFocusChanged {
          if (it.isFocused && !focused) {
            onFocus()
            // The cell's editor opens: the backend checks the port, so an empty one disables Apply.
            client.onType(field, field.text)
          }
          focused = it.isFocused
        }
        .background(if (focused) Islands.color("TextField.background") else Color.Transparent)
        .then(if (focused || field.isError) Modifier.border(1.dp, outline) else Modifier)
        .padding(horizontal = 4.dp),
      enabled = enabled,
      undecorated = true,
    )
    field.problem?.let { problem ->
      if (focused)
        AppPopup(DropDownPosition(beside = false), focusable = false) {
          TooltipPanel(AnnotatedString(problem))
        }
    }
  }
}

/** A port's state, e.g. blue "i": the backend's text is the icon's tooltip and description. */
@Composable
private fun PanelStateIcon(icon: PanelIcon) {
  val painter = icon.iconPath?.let(LocalIcons.current::painter) ?: return
  HelpTooltip(icon.tooltip, TooltipAlignment.BOTTOM, Modifier.padding(end = 7.dp)) {
    Image(painter, icon.tooltip, Modifier.size(16.dp))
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
  val pinWidth = 24.dp // PopupSettingsKt.createCustomComponent
  val pinHeight = 26.dp
  val pinGap = 12.dp // TitlePanel's 10 and the toolbar button's 2
  val pinPanel = 32.dp
  val tabHeight = 29.dp
  val toolbarHeight = 34.dp
  val rowHeight = 24.dp
  val gap = 5.dp
  val inset = 3.dp // a Swing field's and button's room for the focus ring
  val fieldWidth = 220.dp
}
