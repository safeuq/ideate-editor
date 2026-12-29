package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionItemRow
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.ActionRow
import io.github.safeuq.ideate.client.session.BasicRow
import io.github.safeuq.ideate.client.session.ColorRef
import io.github.safeuq.ideate.client.session.LookupKey
import io.github.safeuq.ideate.client.session.SearchEverywhere
import io.github.safeuq.ideate.client.session.SearchPopup
import io.github.safeuq.ideate.client.session.SearchRow
import io.github.safeuq.ideate.client.session.SearchTab
import io.github.safeuq.ideate.client.session.TargetFilter
import io.github.safeuq.ideate.client.session.TargetRow
import io.github.safeuq.ideate.client.session.TextOptions
import io.github.safeuq.ideate.client.session.TextRow
import io.github.safeuq.ideate.client.session.TextScopes
import io.github.safeuq.ideate.client.session.canAssignShortcut
import io.github.safeuq.ideate.client.session.fileMaskOf
import io.github.safeuq.ideate.client.ui.component.BottomUp
import io.github.safeuq.ideate.client.ui.component.CheckboxRow
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.LayerPopup
import io.github.safeuq.ideate.client.ui.component.Link
import io.github.safeuq.ideate.client.ui.component.LocalDock
import io.github.safeuq.ideate.client.ui.component.SearchHistory
import io.github.safeuq.ideate.client.ui.component.SearchTextField
import io.github.safeuq.ideate.client.ui.component.SpinningProgress
import io.github.safeuq.ideate.client.ui.component.TextField
import io.github.safeuq.ideate.client.ui.component.TooltipAlignment
import io.github.safeuq.ideate.client.ui.component.disabledIconFilter
import io.github.safeuq.ideate.client.ui.component.isDockedAtBottom
import io.github.safeuq.ideate.client.ui.component.isNarrowWindow
import io.github.safeuq.ideate.client.ui.component.popupContainer
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.keyStrokeOf
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.stringWidth
import io.github.safeuq.ideate.client.ui.theme.uiFontSize
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText
import kotlin.math.roundToInt

/**
 * IntelliJ's Search Everywhere popup (platform/searchEverywhere/frontend/src/ui): the tabs on top,
 * the search field, then the results, a row per item as `SeTargetItemPresentationRenderer` draws
 * it. 700 wide (`search.everywhere.new.minimum.width`), narrower when the window is; placed as
 * `SeFrontendService.calcPopupPositionAndShow` places it: centred, its middle at a quarter of the
 * window's height, and kept clear of [top] (the main toolbar).
 *
 * Docked ([LocalDock], deviation D100) it has the same parts the other way round: the results with
 * the closest one lowest, the search field, the tabs.
 */
@Composable
internal fun SearchEverywherePopup(
  popup: SearchPopup,
  search: SearchEverywhere,
  top: Dp,
  maxHeight: Dp,
  onChosen: () -> Unit,
  /** The tab's earlier searches (SearchHistoryList: per tab, newest first, at most 50). */
  history: SearchHistory,
) {
  val fonts = LocalClientFonts.current
  val density = LocalDensity.current
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  // SeFrontendService saves the query to the tab's history when the popup closes.
  val query by rememberUpdatedState(popup.query)
  DisposableEffect(history) { onDispose { history.add(query) } }
  val listState = rememberLazyListState()
  // SePopupContentPane.updateFrozenCount: the rows above the view plus DEFAULT_FROZEN_VISIBLE_PART
  // (1.1) of the visible height, in rows of List.rowHeight.
  LaunchedEffect(listState, search) {
    val rowPx = with(density) { Looks.rowHeight.toPx() }
    snapshotFlow {
      val info = listState.layoutInfo
      ((listState.firstVisibleItemIndex * rowPx +
          listState.firstVisibleItemScrollOffset +
          info.viewportSize.height * FROZEN_VISIBLE_PART) / rowPx)
        .roundToInt()
    }
      .collect { search.rowsToFreeze = it }
  }
  LaunchedEffect(listState, search) {
    snapshotFlow {
      listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
    }
      .collect { search.listAtTop = it }
  }
  LaunchedEffect(popup.selected) {
    val visible = listState.layoutInfo.visibleItemsInfo
    if (visible.isNotEmpty() && popup.selected !in visible.first().index..visible.last().index)
      listState.scrollToItem(popup.selected)
  }
  fun choose(row: SearchRow, modifiers: Int = 0) {
    search.choose(row, popup, modifiers)
    onChosen()
  }
  val isNarrow = isNarrowWindow()
  LayerPopup(
    position = remember(top, density) { SearchPosition(with(density) { top.roundToPx() }) },
    onDismissRequest = search::close,
    docks = true,
  ) {
    val isDocked = isDockedAtBottom()
    Column(
      (if (isDocked) Modifier.fillMaxWidth()
        else
          Modifier.widthIn(max = Looks.width)
            .fillMaxWidth()
            .padding(horizontal = Looks.windowMargin))
        .popupContainer(Looks.radius),
    ) {
      // Docked, the same parts from the bottom up, so the search field doesn't move with the
      // results.
      Column(
        if (isDocked) Modifier.weight(1f, fill = false) else Modifier,
        if (isDocked) BottomUp else Arrangement.Top,
      ) {
        SearchHeaderRow(
          Modifier.fillMaxWidth()
            .padding(start = Looks.headerStart, end = Looks.headerEnd, top = Looks.headerTop)
            // The header is as high as its tabs (TabbedPane.tabHeight).
            .height(TABBED_PANE_TAB_HEIGHT),
          tabCount = SearchTab.entries.size,
          selected = popup.tab.ordinal,
          tab = { index ->
            // SePopupHeaderPane's tabbedPaneHeader().
            val tab = SearchTab.entries[index]
            TabbedPaneHeaderTab(
              tab.title,
              isSelected = tab == popup.tab,
              // The search field keeps the focus, as SePopupContentPane's does.
              onSelect = {
                search.tab(tab)
                focus.requestFocus()
              },
            )
          },
        ) {
          // SeActionsTab's filter: the
          // "Include disabled actions" check box at the
          // header's end,
          // ticked
          // by itself when nothing enabled matched (SeActionsFilter.isAutoTogglePossible).
          // SeTextFilterEditor.getHeaderActions: the scope chooser and the type filter.
          if (popup.tab == SearchTab.TEXT) {
            TextHeaderFilters(popup, onType = search::textOptions) {
              search.textOptions(it)
              focus.requestFocus()
            }
          }
          // SeTargetsFilterEditor.getHeaderActions: the scope chooser and the type filter.
          popup.targets[popup.tab]?.let { target ->
            TargetHeaderFilters(popup, target) {
              search.targetFilter(popup.tab, it)
              focus.requestFocus()
            }
          }
          // SeAllFilterEditor's CheckBoxSearchEverywhereToggleAction.
          if (popup.tab.isAllTab) {
            CheckboxRow(
              if (isNarrow) IdeateBundle.message("search.everywhere.non.project")
              else IdeateBundle.message("search.everywhere.include.non.project.items"),
              popup.everywhere,
            ) {
              search.everywhere(it)
              focus.requestFocus()
            }
            // SeAllFilterEditor.getFilterTypesAction: the providers, by name.
            FilterFunnel(
              popup.providers.map { (id, name) -> FilterChoice(id, name) },
              popup.disabledProviders,
              search::disabledProviders,
            )
          }
          if (popup.tab == SearchTab.ACTIONS) {
            CheckboxRow(
              IdeateBundle.message("search.everywhere.include.disabled.actions"),
              popup.includeDisabled,
            ) {
              search.includeDisabled(it)
              focus.requestFocus()
            }
          }
        }
        Separator()
        SearchTextField(
          popup.query,
          search::query,
          Modifier.focusRequester(focus)
            .onPreviewKeyEvent { event ->
              if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
              // SePopupContentPane: SearchEverywhere.NextTab and PrevTab, Tab and Shift+Tab in the
              // keymaps.
              val keyActions = keyStrokeOf(event)?.let(KeymapShortcuts::actionIdsFor).orEmpty()
              val tabAction = keyActions.firstOrNull {
                it == "SearchEverywhere.NextTab" || it == "SearchEverywhere.PrevTab"
              }
              if (
                ASSIGN_SHORTCUT_KEY_ACTION in keyActions &&
                  search.assignShortcut(popup.rows.getOrNull(popup.selected))
              )
                return@onPreviewKeyEvent true
              // SePopupContentPane.registerMnemonicShortcut: the Text toggles' mnemonics, Alt+C,
              // Alt+W and Alt+X (KeymapUtil.getShortcutsForMnemonicCode, see isTextToggleMnemonic).
              if (popup.tab == SearchTab.TEXT && isMnemonic(event)) {
                textToggleFor(event.key, popup.textOptions)?.let {
                  search.textOptions(it)
                  return@onPreviewKeyEvent true
                }
              }
              if (tabAction != null) {
                if (tabAction == "SearchEverywhere.PrevTab") search.selectPreviousTab(popup)
                else search.selectNextTab(popup)
                return@onPreviewKeyEvent true
              }
              val key =
                when (event.key) {
                  // The arrows go the way the rows are seen.
                  Key.DirectionUp -> if (isDocked) LookupKey.DOWN else LookupKey.UP
                  Key.DirectionDown -> if (isDocked) LookupKey.UP else LookupKey.DOWN
                  Key.Enter,
                  Key.NumPadEnter -> LookupKey.ACCEPT
                  Key.Escape -> LookupKey.CANCEL
                  else -> return@onPreviewKeyEvent false
                }
              // registerSelectItemAction: Enter with each modifier, which the backend looks at.
              if (key == LookupKey.ACCEPT)
                popup.rows.getOrNull(popup.selected)?.let { choose(it, modifiersOf(event)) }
              else search.key(key, popup)
              true
            }
            .padding(horizontal = Looks.fieldPadding, vertical = Looks.fieldVerticalPadding),
          placeholder = "",
          undecorated = true,
          // SePopupContentPane.addHistoryExtensionToTextField: the search-with-history icon, a 6
          // gap;
          // a click lists the tab's earlier searches.
          history = history,
          iconGap = 6.dp,
          // The soft keyboard's action key, as Enter: opens the selected row (the first one
          // unless the arrows moved it).
          onSubmit = { popup.rows.getOrNull(popup.selected)?.let { choose(it) } },
          trailing =
            if (popup.tab != SearchTab.TEXT) null
            else {
              { TextToggles(popup.textOptions, search::textOptions) }
            },
        )
        if (popup.rows.isNotEmpty() || (popup.query.isNotBlank() && !popup.searching)) Separator()
        if (popup.rows.isEmpty() && popup.query.isNotBlank() && !popup.searching) {
          // SeEmptyResultInfo's text when nothing matched in the tab.
          BasicText(
            if (popup.unavailable)
              IdeateBundle.message("search.everywhere.unavailable", popup.tab.title.lowercase())
            else IdeateBundle.message("search.everywhere.nothing.found"),
            style = fonts.uiWrappedText(color = Islands.textSecondary),
            modifier = Modifier.padding(horizontal = Looks.rowInset * 2, vertical = 12.dp),
          )
        }
        LazyColumn(
          state = listState,
          reverseLayout = isDocked,
          modifier =
            (if (isDocked) Modifier.weight(1f, fill = false)
              else Modifier.heightIn(max = minOf(Looks.maxListHeight, maxHeight)))
              .fillMaxWidth()
              .padding(vertical = if (popup.rows.isEmpty()) 0.dp else Looks.listVerticalPadding),
        ) {
          // No keys: as a JList it keeps its place, not the row there, when a closer match comes.
          items(popup.rows.size) { position ->
            ResultRow(
              popup.rows[position],
              popup.rows.getOrNull(position - 1),
              position == popup.selected,
              popup.query.trim(),
            ) {
              choose(popup.rows[position])
            }
          }
          if (popup.moreRow)
            item {
              // SeDefaultListItemRenderer: `icon(AnimatedIcon.Default.INSTANCE)` and no text.
              Row(
                Modifier.fillMaxWidth()
                  .height(Looks.rowHeight)
                  .padding(horizontal = Looks.rowInset * 2),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                SpinningProgress(16.dp)
              }
            }
        }
      }
      if (popup.tab == SearchTab.ACTIONS)
        ActionFooter(
          (popup.rows.getOrNull(popup.selected) as? ActionItemRow)?.action?.description,
          popup.rows.getOrNull(popup.selected)?.takeIf(::canAssignShortcut)?.let { row ->
            { search.assignShortcut(row) }
          },
        )
    }
  }
}

/**
 * SeActionsTab's advertiser footer: the selected action's description on one line, shortened as
 * `StringUtil.shortenTextWithEllipsis(text, 80, 0)`. Kept one line high when there is none.
 */
@Composable
private fun ActionFooter(description: String?, onAssignShortcut: (() -> Unit)?) =
  PopupAdText(shortenWithEllipsis(description, 80)) {
    if (onAssignShortcut == null) return@PopupAdText
    // ExtendedInfoComponent's action panel: the link, 2, then its shortcut.
    Link(IdeateBundle.message("label.assign.shortcut"), onAssignShortcut)
    ActionMenus.shortcutText(ASSIGN_SHORTCUT_KEY_ACTION)?.let {
      BasicText(
        it,
        Modifier.padding(start = 2.dp),
        style = LocalClientFonts.current.label(Islands.contextHelpForeground),
        maxLines = 1,
      )
    }
  }

/** `AssignShortcutAction` has Show Context Actions' shortcut, ⌥↩. */
private const val ASSIGN_SHORTCUT_KEY_ACTION = "ShowIntentionActions"

/** A popup's advertiser line (`JBPopup.setAdText`), with [end] at its right. */
@Composable
internal fun PopupAdText(text: String, end: @Composable RowScope.() -> Unit = {}) {
  // JBUI.CurrentTheme.Advertiser: borderInsets new-UI default insets(6, 20), FONT_SIZE_OFFSET -2.
  val (top, left, bottom, right) =
    Islands.insets("Popup.Advertiser.borderInsets", listOf(6, 20, 6, 20))
  val fontSizeOffset = Islands.int("Popup.Advertiser.fontSizeOffset", -2)
  Row(
    Modifier.fillMaxWidth()
      .background(Islands.color("Popup.Advertiser.background"))
      .padding(start = left.dp, top = top.dp, end = right.dp, bottom = bottom.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    BasicText(
      text,
      Modifier.weight(1f),
      style =
        LocalClientFonts.current
          .label(Islands.color("Popup.Advertiser.foreground"))
          .copy(fontSize = (uiFontSize + fontSizeOffset).sp),
      maxLines = 1,
    )
    end()
  }
}

/** `StringUtil.shortenTextWithEllipsis(text, maxLength, 0)`; null gives "". */
internal fun shortenWithEllipsis(text: String?, maxLength: Int): String =
  when {
    text == null -> ""
    text.length <= maxLength -> text
    else -> text.take(maxLength - 1) + "…"
  }

@Composable
private fun Separator() {
  Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.popupBorder))
}

/**
 * The selectable row every renderer draws into, 24 high (`List.rowHeight`), the selection a rounded
 * fill inset as `SelectablePanel` insets it; the content is the renderer of the row's presentation.
 */
@Composable
private fun ResultRow(
  row: SearchRow,
  above: SearchRow?,
  selected: Boolean,
  pattern: String,
  onClick: () -> Unit,
) {
  Row(
    Modifier.fillMaxWidth()
      .height(Looks.rowHeight)
      .padding(horizontal = Looks.rowInset)
      .background(
        if (selected) Islands.selectionBackground else Color.Transparent,
        RoundedCornerShape(Looks.selectionRadius),
      )
      .clickable(onClick = onClick)
      .padding(horizontal = Looks.rowInset),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    when (row) {
      is TargetRow -> SeTargetItemPresentationRenderer(row, selected)
      is TextRow -> SeTextSearchItemPresentationRenderer(row, above as? TextRow, selected)
      is BasicRow -> SeDefaultListItemRenderer(row, selected)
      is ActionItemRow -> SeActionItemPresentationRenderer(row.action, selected, pattern)
    }
  }
}

/**
 * IntelliJ's `SeTargetItemPresentationRenderer` (frontend/src/presentations): icon, name, the
 * folder in grey, the location on the right.
 */
@Composable
private fun RowScope.SeTargetItemPresentationRenderer(row: TargetRow, selected: Boolean) {
  val fonts = LocalClientFonts.current
  val style = fonts.label(Islands.text)
  val secondary = if (selected) Islands.text else Islands.textSecondary
  // SeTargetItemPresentationRenderer: the name in full, the folder shortened to what is left
  // after the name and the location (less 16 and 20), the location last and cut at the row's end.
  BoxWithConstraints(Modifier.weight(1f)) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    fun width(value: String) =
      with(density) { measurer.stringWidth(value, style, density).dp.roundToPx() }
    val container =
      remember(row, constraints.maxWidth, density) {
        row.container?.let { text ->
          val room =
            with(density) {
              constraints.maxWidth -
                (Looks.iconSize + Looks.gap * 2).roundToPx() -
                width(row.name) -
                16.dp.roundToPx() -
                (row.location?.let(::width) ?: 0) -
                20.dp.roundToPx()
            }
          shortenContainerText(text, room, ::width)
        }
      }
    // The location's icon only when the name and the folder leave the row some room, as the
    // renderer does (nonLocationContentWidth < width). The room goes, in order, to the name, the
    // location's icon, the folder and last the location's text, which is cut at the row's end.
    val widths =
      remember(row, container, constraints.maxWidth, density) {
        with(density) {
          val gap = Looks.gap.roundToPx()
          val icon = Looks.iconSize.roundToPx()
          val name = width(row.name)
          val folder = container?.let { gap + width(it) } ?: 0
          var left = constraints.maxWidth - icon - gap - name
          val locationIcon =
            if (row.locationIconPath != null && left - folder > 0) gap + icon else 0
          left -= locationIcon
          val folderShown = folder.coerceIn(0, maxOf(left, 0))
          left -= folderShown
          RowWidths(folderShown, maxOf(left, 0), locationIcon > 0)
        }
      }
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(row.iconPath)
      Spacer(Modifier.width(Looks.gap))
      BasicText(
        if (selected) matched(row.name, row.nameMatches) else AnnotatedString(row.name),
        style = style,
        maxLines = 1,
        softWrap = false,
      )
      if (container != null && widths.folder > 0) {
        BasicText(
          container,
          style = style.copy(color = Islands.textSecondary),
          maxLines = 1,
          softWrap = false,
          modifier =
            Modifier.width(with(density) { widths.folder.toDp() }).padding(start = Looks.gap),
        )
      }
      Spacer(Modifier.weight(1f))
      row.location?.let {
        BasicText(
          it,
          style = style.copy(color = secondary),
          maxLines = 1,
          softWrap = false,
          modifier =
            Modifier.widthIn(max = with(density) { widths.location.toDp() })
              .padding(start = Looks.gap),
        )
      }
      if (widths.locationIcon) {
        Spacer(Modifier.width(Looks.gap))
        Icon(row.locationIconPath)
      }
    }
  }
}

/**
 * IntelliJ's `SeDefaultListItemRenderer` (frontend/src/ui) for `SeBasicItemPresentationImpl`: icon,
 * the text chunk in its colour and font style (the selected chunk on the selected row), the
 * description on the right in grey (`GRAYED_ATTRIBUTES`).
 */
@Composable
private fun RowScope.SeDefaultListItemRenderer(row: BasicRow, selected: Boolean) {
  val fonts = LocalClientFonts.current
  val chunk = if (selected) row.selectedChunk ?: row.chunk else row.chunk
  Icon(row.iconPath)
  Spacer(Modifier.width(Looks.gap))
  BasicText(
    chunk.text,
    style =
      fonts
        .label(chunk.foreground?.color() ?: Islands.text)
        .copy(
          fontWeight = if (chunk.bold) FontWeight.Bold else null,
          fontStyle = if (chunk.italic) FontStyle.Italic else null,
        ),
    maxLines = 1,
    softWrap = false,
    modifier = Modifier.weight(1f, fill = false),
  )
  Spacer(Modifier.weight(1f))
  row.description?.let {
    BasicText(
      it,
      style = fonts.label(Islands.textSecondary),
      maxLines = 1,
      softWrap = false,
      modifier = Modifier.padding(start = Looks.gap),
    )
  }
}

/**
 * IntelliJ's `SeActionItemPresentationRenderer` (frontend/src/tabs/actions): icon, the action's
 * text, its shortcut just after it (smaller, bold, grey), and on the right the group in grey; a
 * toggle reads "group: text" and has its on/off switch on the right instead of the group. A
 * disabled action, unless selected, has grey text, its shortcut dimmed (`Label.disabledForeground`)
 * and its icon grey (`GotoActionModel.createLayeredIcon`). Example: `Reformat Code ⌥⌘L` … `Code`.
 */
@Composable
private fun RowScope.SeActionItemPresentationRenderer(
  row: ActionRow,
  selected: Boolean,
  pattern: String,
) {
  val fonts = LocalClientFonts.current
  val disabled = !selected && !row.enabled
  // GotoActionModel.defaultActionForeground: the selection's foreground when selected, the
  // inactive text colour (Component.infoForeground) when disabled.
  val text = if (selected || row.enabled) Islands.text else Islands.textSecondary
  val group =
    when {
      selected -> Islands.text
      disabled -> Islands.textDisabled
      else -> Islands.textSecondary
    }
  val name =
    if (row.toggle != null && !row.location.isNullOrEmpty()) "${row.location}: ${row.text}"
    else row.text
  Icon(row.iconPath, disabled)
  Spacer(Modifier.width(Looks.gap))
  // The name and the shortcut take what the right-hand group or switch leaves.
  Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
    BasicText(
      actionNameMatch(name, pattern, selected),
      style = fonts.label(text),
      maxLines = 1,
      softWrap = false,
      modifier = Modifier.weight(1f, fill = false),
    )
    row.shortcut?.let {
      val label = fonts.label(group)
      BasicText(
        it,
        // SimpleTextAttributes.STYLE_SMALLER | STYLE_BOLD
        style = label.copy(fontWeight = FontWeight.Bold, fontSize = label.fontSize * 0.9f),
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.padding(start = Looks.gap),
      )
    }
  }
  if (row.toggle != null) OnOffSwitch(row.toggle, row.enabled)
  else
    row.location?.let {
      BasicText(
        it,
        style = fonts.label(if (selected) Islands.text else Islands.textSecondary),
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.padding(start = Looks.gap),
      )
    }
}

/**
 * IntelliJ's `OnOffButton` as the new UI draws it (`DarculaOnOffButtonUI`, the `toggleOn.svg` and
 * `toggleOff.svg` icons): on a 32 x 22 canvas, a 26 x 16 pill in `ColorPalette.toggle-on-bg` with a
 * 10 dp white dot on the right when on; in `toggle-off-bg` with an 8 dp ring (2 dp line) on the
 * left when off. A disabled row uses the `toggle-on-disabled-*` and `toggle-off-disabled-*`
 * colours, e.g. `toggle-on-bg = #3871E1` in Islands Dark.
 */
@Composable
private fun OnOffSwitch(on: Boolean, enabled: Boolean) {
  val prefix = "ColorPalette.toggle-" + (if (on) "on" else "off") + if (enabled) "" else "-disabled"
  val fill = Islands.color("$prefix-bg")
  val border = Islands.color("$prefix-border")
  val notch = Islands.color("$prefix-notch")
  Canvas(Modifier.size(32.dp, 22.dp)) {
    val unit = size.width / 32f
    val track = Size(26 * unit, 16 * unit)
    drawRoundRect(fill, Offset(3 * unit, 3 * unit), track, CornerRadius(8 * unit))
    drawRoundRect(
      border,
      Offset(3.5f * unit, 3.5f * unit),
      Size(25 * unit, 15 * unit),
      CornerRadius(7.5f * unit),
      style = Stroke(unit),
    )
    if (on) drawCircle(notch, 5 * unit, Offset(21 * unit, 11 * unit))
    else drawCircle(notch, 3 * unit, Offset(11 * unit, 11 * unit), style = Stroke(2 * unit))
  }
}

/**
 * IntelliJ's `SeTextSearchItemPresentationRenderer` (frontend/src/tabs/text), which draws a
 * `UsagePresentation` with `TextSearchListAgnosticRenderer`: the TextArea icon, the line's chunks
 * after the first (the first is the line number) as [UsageLineText] draws them, the match marked
 * only when the row is selected; on the right `FileAndLineTextRenderer` as [UsageFileText].
 * Example: `class Main { void run() {} }` … `Main.java 1`.
 */
@Composable
private fun RowScope.SeTextSearchItemPresentationRenderer(
  row: TextRow,
  above: TextRow?,
  selected: Boolean,
) {
  Icon("expui/nodes/textArea.svg")
  Spacer(Modifier.width(Looks.gap))
  UsageLineText(
    remember(row) { row.chunks.drop(1) },
    selected,
    marked = selected,
    Modifier.weight(1f),
  )
  UsageFileText(
    row.fileString,
    row.chunks.firstOrNull()?.text.orEmpty(),
    repeated = row.fileString == above?.fileString,
    selected,
    Modifier.padding(start = Looks.gap),
  )
}

/** A `ColorId`'s colour: its theme key in the current theme, else its own colour for that theme. */
internal fun ColorRef.color(): Color =
  key?.let { runCatching { Islands.color(it) }.getOrNull() }
    ?: Color(if (LafManager.currentTheme.isDark) dark else argb)

/** A result row's widths in px: the folder (with its gap), the location's text, its icon. */
private class RowWidths(val folder: Int, val location: Int, val locationIcon: Boolean)

/**
 * IntelliJ's `SETextShortener.getShortenContainerText`: [text] as it is when it fits in [maxWidth]
 * px (or [maxWidth] is negative); otherwise parts from the middle, split at `/`, `.`, `-` or a
 * space, give way to `..` (`...` for other separators) until it fits; then the middle of the text
 * goes. Example: `of org.junit.jupiter.api.function` → `of org.junit..api.function` → `of
 * org...api.function`. A leading `in ` is kept.
 */
internal fun shortenContainerText(text: String, maxWidth: Int, width: (String) -> Int): String {
  val startsWithIn = text.startsWith("in ")
  val left = if (startsWithIn) "in " else ""
  val body = if (startsWithIn) text.substring(3) else text
  val whole = left + body
  if (maxWidth < 0) return whole
  val fullWidth = width(whole)
  if (fullWidth < maxWidth) return whole
  val separator =
    when {
      "/" in body -> "/"
      "." in body -> "."
      "-" in body -> "-"
      else -> " "
    }
  val dots = if (separator != ".") "..." else ".."
  val parts = body.split(separator).toMutableList()
  while (parts.size > 1) {
    val index = parts.size / 2 - 1
    parts.removeAt(index)
    if (width(left + parts.joinToString(separator) + dots + separator) < maxWidth) {
      parts.add(index, dots)
      return left + parts.joinToString(separator)
    }
  }
  // StringUtil.trimMiddle: keep the start and the end, "…" between them.
  val keep = maxOf(whole.length * maxWidth / fullWidth - 1, left.length + 3)
  if (keep >= whole.length) return whole
  val head = (keep - 1) / 2
  return whole.take(head) + "…" + whole.takeLast(keep - 1 - head)
}

/**
 * `SeTextFilterEditor.getSearchFieldActions`: `CaseSensitiveAction`, `WordAction` and
 * `RegexpAction` (`TextSearchRightActionAction`), with `AllIcons.Actions.MatchCase`, `Words` and
 * `Regex` (New UI: `expui/inline/matchCase.svg`, `exactWords.svg`, `regex.svg` for the plain,
 * hovered and selected icons alike) and the tooltip `getTooltip()`: the name and its shortcut.
 */
@Composable
internal fun TextToggles(
  options: TextOptions,
  onChange: (TextOptions) -> Unit,
  /** `SearchTextArea` has 4 between them, Search Everywhere none. */
  spaced: Boolean = false,
) {
  @Composable
  fun Toggle(icon: String, name: String, key: Char, on: Boolean, toggled: TextOptions) =
    HelpTooltip(name, TooltipAlignment.BOTTOM, shortcut = if (IS_MAC) "⌃⌥$key" else "Alt+$key") {
      IconButton("expui/inline/$icon.svg", name, { onChange(toggled) }, selected = on)
    }
  Row(
    if (spaced) Modifier else Modifier.padding(start = 4.dp),
    Arrangement.spacedBy(if (spaced) 4.dp else 0.dp),
  ) {
    Toggle(
      "matchCase",
      IdeateBundle.message("search.everywhere.match.case"),
      'C',
      options.matchCase,
      options.copy(matchCase = !options.matchCase),
    )
    Toggle(
      "exactWords",
      IdeateBundle.message("search.everywhere.words"),
      'W',
      options.words,
      options.copy(words = !options.words),
    )
    Toggle(
      "regex",
      IdeateBundle.message("search.everywhere.regex"),
      'X',
      options.regex,
      options.copy(regex = !options.regex),
    )
  }
}

/**
 * `SeTextFilterEditor.getHeaderActions`: `SeScopeChooserActionProvider`'s scope chooser (the
 * backend's scopes, separators as lines) and `JComboboxAction`'s type filter ("All file types" then
 * the masks), each a dropdown of the existing [DropDownMenu].
 */
@Composable
private fun TextHeaderFilters(
  popup: SearchPopup,
  /** A mask typed in the type filter's field: the field keeps the focus. */
  onType: (TextOptions) -> Unit,
  onChange: (TextOptions) -> Unit,
) {
  val options = popup.textOptions
  popup.scopes[SearchTab.TEXT]?.let { info ->
    ScopeChooser(info, options.scopeId ?: info.selectedId) {
      onChange(options.copy(scopeId = it))
    }
  }
  if (popup.fileMasks.isNotEmpty()) {
    val all = IdeateBundle.message("search.everywhere.all.file.types")
    // JComboboxAction: an editable combo box, 125 wide; each typed letter filters again
    // (ComboboxActionComponent.rebuild). An empty field shows "All file types", as its focusLost.
    var open by remember { mutableStateOf(false) }
    val icons = LocalIcons.current
    Box {
      TextField(
        options.fileMask.orEmpty(),
        { onType(options.copy(fileMask = fileMaskOf(it, all))) },
        Modifier.padding(start = 4.dp).width(125.dp),
        placeholder = all,
        trailingIcon = {
          icons.painter("expui/general/chevronDown.svg")?.let {
            Image(it, null, Modifier.size(16.dp).clickable { open = true })
          }
        },
      )
      if (open)
        DropDownMenu(
          (listOf<String?>(null) + popup.fileMasks).map { mask ->
            MenuItem(mask ?: all, checked = mask == options.fileMask) {
              onChange(options.copy(fileMask = mask))
            }
          },
          beside = false,
        ) {
          open = false
        }
    }
  }
}

/**
 * `SePopupHeaderPane`: the tabs, then the header actions at the row's end. The tabs take the width
 * the actions leave and scroll sideways when they don't fit (row 145): at phone width the scope
 * chooser and the funnel keep IntelliJ's sizes instead of being squeezed to nothing, and the
 * [selected] tab is scrolled into view.
 */
@Composable
fun SearchHeaderRow(
  modifier: Modifier,
  tabCount: Int,
  selected: Int,
  tab: @Composable (index: Int) -> Unit,
  actions: @Composable RowScope.() -> Unit,
) {
  val scroll = rememberScrollState()
  // The selected tab's span in the tabs' unscrolled row, in px.
  var selectedSpan by remember { mutableStateOf<IntRange?>(null) }
  // The selected tab scrolls into view, e.g. Text once its wider header actions came.
  LaunchedEffect(selectedSpan, scroll.viewportSize) {
    val span = selectedSpan ?: return@LaunchedEffect
    val viewport = scroll.viewportSize
    if (span.first < scroll.value) scroll.scrollTo(span.first)
    else if (span.last > scroll.value + viewport) scroll.scrollTo(span.last - viewport)
  }
  Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    Row(
      Modifier.weight(1f).horizontalScroll(scroll),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      repeat(tabCount) { index ->
        Box(
          if (index != selected) Modifier
          else
            Modifier.onPlaced { placed ->
              val left = placed.positionInParent().x.roundToInt()
              selectedSpan = left..(left + placed.size.width)
            },
        ) {
          tab(index)
        }
      }
    }
    actions()
  }
}

/** `SeScopeChooserActionProvider`'s scope chooser: the backend's scopes, separators as lines. */
@Composable
private fun ScopeChooser(info: TextScopes, selected: String?, onChoose: (String) -> Unit) {
  if (info.scopes.isEmpty()) return
  HeaderDropdown(info.scopes.firstOrNull { it.id == selected }?.name.orEmpty()) {
    info.scopes.map { scope ->
      if (scope.separator) MenuSeparator
      else MenuItem(scope.name, checked = scope.id == selected) { onChoose(scope.id) }
    }
  }
}

/**
 * `SeTargetsFilterEditor.getHeaderActions` of Files, Classes and Symbols: the scope chooser and
 * `SearchEverywhereFiltersAction`, a funnel opening the checkable type list with its "All", "None"
 * and "Invert" buttons (`ShowFilterAction`), here as rows after the types that keep the menu open.
 */
@Composable
private fun TargetHeaderFilters(
  popup: SearchPopup,
  target: TargetFilter,
  onChange: (TargetFilter) -> Unit,
) {
  popup.scopes[popup.tab]?.let { info ->
    ScopeChooser(info, target.scopeId) { onChange(target.copy(scopeId = it, autoToggle = false)) }
  }
  FilterFunnel(
    popup.types[popup.tab].orEmpty().map { FilterChoice(it.name, it.name, it.iconPath) },
    target.hiddenTypes,
  ) {
    onChange(target.copy(hiddenTypes = it))
  }
}

/**
 * A row of `SearchEverywhereFiltersAction`'s list: [id] goes in the hidden list, e.g. a type name
 * (`Java`) or a provider id (`TextSearchContributor`, shown as [name] `Text`).
 */
internal data class FilterChoice(val id: String, val name: String, val iconPath: String? = null)

/**
 * `SearchEverywhereFiltersAction`: a funnel, badged while something is unticked, opening the
 * checkable list ([filterEntries]). Nothing when there is nothing to list.
 */
@Composable
private fun FilterFunnel(
  choices: List<FilterChoice>,
  hidden: List<String>,
  onHide: (List<String>) -> Unit,
) {
  if (choices.isEmpty()) return
  var open by remember { mutableStateOf(false) }
  val icons = LocalIcons.current
  Box {
    ToolbarDropdown(Modifier, onClick = { open = true }, height = 24.dp, selected = open) {
      icons.painter("expui/general/filter.svg")?.let {
        Image(it, null, Modifier.size(16.dp).liveBadge(filterActive(choices, hidden)))
      }
    }
    if (open) DropDownMenu(filterEntries(choices, hidden, onHide), beside = false) { open = false }
  }
}

/**
 * `SearchEverywhereFiltersAction.isActive`: something is unticked (`getAllElements().size !=
 * getSelectedElements().size`), e.g. Java and XML with `["XML"]` hidden.
 */
internal fun filterActive(choices: List<FilterChoice>, hidden: List<String>): Boolean =
  choices.any {
    it.id in hidden
  }

/**
 * The filter's rows: each choice as `ElementsChooser` draws it (the tick, the icon, the name), then
 * "All", "None" and "Invert" (ShowFilterAction 115-131); every row keeps the menu open. [hide] gets
 * the ids to hide, e.g. `["XML"]`.
 */
internal fun filterEntries(
  choices: List<FilterChoice>,
  hidden: List<String>,
  hide: (List<String>) -> Unit,
): List<MenuEntry> {
  val ids = choices.map { it.id }
  return choices.map { choice ->
    val shown = choice.id !in hidden
    MenuItem(choice.name, checked = shown, keepOpen = true, labelIconPath = choice.iconPath) {
      hide(if (shown) hidden + choice.id else hidden - choice.id)
    }
  } +
    MenuSeparator +
    MenuItem(IdeateBundle.message("search.everywhere.filter.all"), keepOpen = true) {
      hide(emptyList())
    } +
    MenuItem(IdeateBundle.message("search.everywhere.filter.none"), keepOpen = true) {
      hide(ids)
    } +
    MenuItem(IdeateBundle.message("search.everywhere.filter.invert"), keepOpen = true) {
      hide(ids - hidden.toSet())
    }
}

@Composable
private fun HeaderDropdown(label: String, entries: () -> List<MenuEntry>) {
  var open by remember { mutableStateOf(false) }
  val icons = LocalIcons.current
  Box {
    ToolbarDropdown(Modifier, onClick = { open = true }, height = 24.dp, selected = open) {
      BasicText(label, style = LocalClientFonts.current.label(), maxLines = 1)
      icons.painter("expui/general/chevronDown.svg")?.let {
        Image(it, null, Modifier.padding(start = 2.dp).size(16.dp))
      }
    }
    if (open) DropDownMenu(entries(), beside = false) { open = false }
  }
}

/** The options after a mnemonic key: C, W or X flips its toggle; null for any other key. */
/**
 * Whether the modifiers make a mnemonic, as `KeymapUtil.getShortcutsForMnemonicCode` builds them:
 * on a Mac Ctrl+Alt, or Alt alone (`ide.mac.alt.mnemonic.without.ctrl`, on by default); elsewhere
 * Alt alone, since Ctrl+Alt is AltGr there and types letters such as ć (row 128). Never with Shift
 * or Meta.
 */
internal fun isTextToggleMnemonic(
  alt: Boolean,
  ctrl: Boolean,
  shift: Boolean,
  meta: Boolean,
  isMac: Boolean = IS_MAC,
): Boolean = alt && !shift && !meta && (isMac || !ctrl)

/**
 * Whether [event] is a letter key with the modifiers of a mnemonic. On Android AltGr is an Alt like
 * the left one, so there a key that types a character isn't one.
 */
internal fun isMnemonic(
  event: KeyEvent,
  isMac: Boolean = IS_MAC,
  isAndroid: Boolean = System.getProperty("java.vm.name") == "Dalvik",
): Boolean =
  isTextToggleMnemonic(
    alt = event.isAltPressed,
    ctrl = event.isCtrlPressed,
    shift = event.isShiftPressed,
    meta = event.isMetaPressed,
    isMac = isMac,
  ) && !(isAndroid && event.utf16CodePoint != 0)

internal fun textToggleFor(key: Key, options: TextOptions): TextOptions? =
  when (key) {
    Key.C -> options.copy(matchCase = !options.matchCase)
    Key.W -> options.copy(words = !options.words)
    Key.X -> options.copy(regex = !options.regex)
    else -> null
  }

@Composable
private fun Icon(path: String?, disabled: Boolean = false) {
  val icons = LocalIcons.current
  // requiredSize: a row out of room cuts the icon, never squashes it.
  Box(Modifier.requiredSize(Looks.iconSize)) {
    path?.let(icons::painter)?.let {
      Image(
        it,
        null,
        Modifier.size(Looks.iconSize),
        colorFilter = disabledIconFilter.takeIf { disabled },
      )
    }
  }
}

/**
 * `SeActionItemPresentationRenderer.speedSearchRange`: on the selected row only, the first place
 * the whole query appears in the name, ignoring case, e.g. "reformat code" in "Reformat Code" or
 * "code" in "Reformat Code"; nothing when the query matched by its words or initials instead ("refo
 * co").
 */
internal fun actionNameMatch(name: String, pattern: String, selected: Boolean): AnnotatedString {
  if (!selected || pattern.isEmpty()) return AnnotatedString(name)
  val start = name.indexOf(pattern, ignoreCase = true)
  return if (start < 0) AnnotatedString(name)
  else matched(name, listOf(start until start + pattern.length))
}

/**
 * The selected row's name with the matched letters painted as IntelliJ's speed search paints them:
 * on `SearchMatch.startBackground` (`search-match-bg`), in black.
 */
private fun matched(text: String, ranges: List<IntRange>): AnnotatedString = buildAnnotatedString {
  var position = 0
  for (range in ranges.sortedBy { it.first }) {
    val start = range.first.coerceIn(position, text.length)
    val end = (range.last + 1).coerceIn(start, text.length)
    append(text.substring(position, start))
    withStyle(SpanStyle(background = Looks.matchBackground, color = Color.Black)) {
      append(text.substring(start, end))
    }
    position = end
  }
  append(text.substring(position))
}

/**
 * Centred; the top a quarter down the window less half the popup's height (IntelliJ's place for the
 * popup while it shows no results), but not above [top] px. Measured once, on the first layout, so
 * the popup grows downward as results come; one that would grow past the bottom less [bottomGap] px
 * moves up, but not above [top].
 *
 * The bottom is the window's, or the anchor's if that is higher: the anchor is the area the main
 * window draws in, which ends at the soft keyboard. In Android's desktop mode the window's size
 * leaves the keyboard out. Both, and the place, count from the window's top, title bar included.
 */
internal class SearchPosition(private val top: Int, private val bottomGap: Int = 0) :
  PopupPositionProvider {
  private var y: Int? = null

  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset {
    val x = ((windowSize.width - popupContentSize.width) / 2).coerceAtLeast(0)
    val placed =
      y ?: maxOf(windowSize.height / 4 - popupContentSize.height / 2, top).also { y = it }
    val bottom = minOf(windowSize.height, anchorBounds.bottom)
    val lowest = bottom - bottomGap - popupContentSize.height
    return IntOffset(x, minOf(placed, lowest).coerceAtLeast(top))
  }
}

/**
 * Sizes from IntelliJ's sources (JBUI.CurrentTheme.BigPopup, Popup.Selection) and colours from
 * ManyIslandsDark.
 */
private object Looks {
  val width = 700.dp // Registry search.everywhere.new.minimum.width
  val radius = 8.dp
  val windowMargin = 8.dp // from the window's sides when it is narrower than the popup
  val headerStart = 4.dp // SearchEverywhere.Header.insets 2,4,0,9
  val headerEnd = 9.dp
  val headerTop = 2.dp
  // ComplexPopup.TextField.borderInsets 0,12, then textFieldInputInsets' 2 inside: the icon is 14
  // in.
  val fieldPadding = 14.dp
  val fieldVerticalPadding = 2.dp // with the field's own 4: ComplexPopup.TextField.inputInsets 6,2
  val maxListHeight = 600.dp // BigPopup.maxListHeight
  val listVerticalPadding = 4.dp
  val rowInset = 8.dp // Popup.Selection.leftRightInset, then innerInsets 0,8

  val rowHeight
    get() = Islands.int("List.rowHeight", 24).dp // JBUI.CurrentTheme.List.rowHeight()

  val selectionRadius = 4.dp // Popup.Selection.arc 8
  val iconSize = 16.dp
  val gap = 6.dp // the renderer's defaultGapWidth
  val matchBackground
    get() = Islands.color("SearchMatch.startBackground") // search-match-bg
}

/** `SePopupContentPane.DEFAULT_FROZEN_VISIBLE_PART`. */
private const val FROZEN_VISIBLE_PART = 1.1f
