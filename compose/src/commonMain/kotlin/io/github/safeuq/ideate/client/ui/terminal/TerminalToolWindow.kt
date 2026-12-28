package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.SettingsOpen
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.terminal.OpenShellAction
import io.github.safeuq.ideate.client.session.terminal.TerminalKeyInput
import io.github.safeuq.ideate.client.session.terminal.TerminalTabOrigin
import io.github.safeuq.ideate.client.session.terminal.TerminalTabPlace
import io.github.safeuq.ideate.client.session.terminal.TerminalTabState
import io.github.safeuq.ideate.client.ui.BalloonPopup
import io.github.safeuq.ideate.client.ui.ComboHeaderTab
import io.github.safeuq.ideate.client.ui.ContextMenuArea
import io.github.safeuq.ideate.client.ui.DropDownPosition
import io.github.safeuq.ideate.client.ui.HeaderTab
import io.github.safeuq.ideate.client.ui.HeaderTabList
import io.github.safeuq.ideate.client.ui.HeaderTabRow
import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.MenuSeparator
import io.github.safeuq.ideate.client.ui.SPLIT_ICON
import io.github.safeuq.ideate.client.ui.TabListPopup
import io.github.safeuq.ideate.client.ui.closeTabItems
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView
import io.github.safeuq.ideate.client.ui.selectTabItems
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Which terminal tab shows. It lives above the window so the tabs in the header and the terminal in
 * the content agree.
 */
class TerminalTabsState {
  var selectedId by mutableStateOf<String?>(null)

  /** Show List of Tabs is open, under the selected tab; the tab menu and the shortcut open it. */
  var listOpen by mutableStateOf(false)
  /** The window's tabs, in order, when the selection was last settled. */
  internal var knownIds = emptyList<String>()
  /** The tabs selected so far, the latest first (`ContentManagerImpl.mySelectionHistory`). */
  internal var history = emptyList<String>()

  /**
   * The selected tab. When it is gone, the one `ContentManagerImpl.doRemoveContent` selects: the
   * tab selected before it, else its left neighbour, else the first.
   */
  fun selected(tabs: List<TerminalTabState>): TerminalTabState? {
    fun open(id: String?) = tabs.firstOrNull { it.id == id }
    return open(selectedId)
      ?: history.firstNotNullOfOrNull(::open)
      ?: knownIds.takeWhile { it != selectedId }.asReversed().firstNotNullOfOrNull(::open)
      ?: tabs.firstOrNull()
  }
}

/**
 * The tabs of the Terminal window as IntelliJ's new UI puts them: in the tool window's header,
 * after the title: a tab per shell with its close button, then New Tab (+). A tab's right-click
 * menu ends with [windowGroup], the window's own items, as `ToolWindowContentUi.showContextMenu`
 * adds them. After + comes New Predefined Session ▾, the shells on the backend's machine. A split
 * window has one header per [cell].
 */
@Composable
fun TerminalHeaderTabs(
  state: SessionState,
  session: ClientSession,
  splits: TerminalSplits,
  cell: TerminalCell,
  isActive: Boolean,
  /** The header buttons' alpha: + fades with them, as IntelliJ's `tabToolbar` does. */
  buttonsAlpha: Float,
  windowGroup: List<MenuEntry>,
  /** Group Tabs: the tabs are one drop-down; its right-click menu is the selected tab's. */
  grouped: Boolean,
) {
  val tabsState = cell.tabsState
  val tabs = cell.tabs(state.terminalWindowTabs)
  val selected = tabsState.selected(tabs)
  // A new tab opens in the cell whose button was used.
  val origin = selected?.let { TerminalTabOrigin(it.id, TerminalTabPlace.BESIDE) }
  val fonts = LocalClientFonts.current
  // The tab whose Rename Session balloon is open.
  var renaming by remember { mutableStateOf<String?>(null) }
  // New Predefined Session ▾'s rows once found; null while its list is closed.
  var shells by remember { mutableStateOf<List<OpenShellAction>?>(null) }
  val scope = rememberCoroutineScope()
  Row(verticalAlignment = Alignment.CenterVertically) {
    val shown = if (grouped) listOfNotNull(selected) else tabs
    HeaderTabRow(
      shown.map { it.title },
      shown.indexOf(selected),
      { tabsState.selectedId = shown[it].id },
      Modifier.weight(1f, fill = false),
    ) {
      val ids = tabs.map { it.id }
      for (tab in shown) {
        val rename = { _: String -> renaming = tab.id }.takeIf { session.canRenameTerminal(tab.id) }
        ContextMenuArea(
          entries = {
            terminalTabMenu(
              ids,
              tab.id,
              selected?.id,
              windowGroup,
              session::closeTerminals,
              rename,
              showList = { tabsState.listOpen = true },
              openInEditor = { session.moveTerminalToEditor(it) },
              canUnsplit = splits.canUnsplit(cell),
              splitAction = { actionId ->
                splits.perform(actionId, tab.id) { session.openTerminal(origin = it) }
              },
            ) {
              tabsState.selectedId = it
            }
          },
        ) {
          Box {
            if (grouped)
              ComboHeaderTab(tabs.map { it.title }, tabs.indexOf(tab)) {
                tabsState.selectedId = tabs[it].id
              }
            else
              HeaderTab(
                tab.title,
                isSelected = tab.id == selected?.id,
                isActive = isActive,
                onSelect = { tabsState.selectedId = tab.id },
                onClose = { session.closeTerminals(listOf(tab.id)) },
                onDoubleClick = rename?.let { { it(tab.id) } },
              )
            if (renaming == tab.id) {
              val close = { renaming = null }
              BalloonPopup(
                AboveAnchorCentre,
                onDismissRequest = close,
                docks = true,
                pointerAtBottom = { true },
              ) {
                TerminalRenameBalloon(
                  tab.title,
                  onRename = { session.renameTerminal(tab.id, it) },
                  onClose = close,
                )
              }
            }
            if (tabsState.listOpen && tab.id == selected?.id) {
              TabListPopup(
                tabs.map { it.title },
                tabs.indexOf(tab),
                onSelect = { tabsState.selectedId = tabs[it].id },
                onClose = { tabsState.listOpen = false },
              )
            }
          }
        }
      }
    }
    IconButton(
      "expui/general/add.svg",
      IdeateBundle.message("terminal.new.tab"),
      onClick = { if (state.terminalsReady) session.openTerminal(origin = origin) },
      modifier = Modifier.padding(start = 4.dp).alpha(buttonsAlpha),
      size = Islands.tabHeight,
    )
    // JetBrains Client's toolbar buttons are 26 wide: the two centres are 26 apart.
    Box(Modifier.padding(start = 2.dp, end = 4.dp)) {
      IconButton(
        "expui/general/chevronDownLarge.svg",
        IdeateBundle.message("terminal.new.predefined.session"),
        onClick = {
          // `actionPerformed`: the list shows once the shells are found.
          if (state.terminalsReady && shells == null)
            scope.launch { shells = session.detectTerminalShells() }
        },
        modifier = Modifier.alpha(buttonsAlpha),
        size = Islands.tabHeight,
      )
      shells?.let { found ->
        val close = { shells = null }
        AppPopup(DropDownPosition(beside = false), onDismissRequest = close) {
          TerminalPredefinedSessionList(
            found,
            onOpen = { session.openTerminal(it.shellCommand, it.presentableName, origin) },
            // TerminalUtil.TERMINAL_CONFIGURABLE_ID
            onSettings = { session.openSettingsWindow(SettingsOpen("terminal")) },
            onClose = close,
          )
        }
      }
    }
  }
}

/**
 * New Predefined Session ▾ (`TerminalNewPredefinedSessionAction.createPopup`):
 * `createActionGroupPopup` of the [shells], then a separator when there are any, then
 * `Terminal.Settings`. A shell's row calls [onOpen]; Settings calls [onSettings]; either then calls
 * [onClose].
 */
@Composable
internal fun TerminalPredefinedSessionList(
  shells: List<OpenShellAction>,
  onOpen: (OpenShellAction) -> Unit,
  onSettings: () -> Unit,
  onClose: () -> Unit,
) {
  val list =
    remember(shells) {
      val settings =
        PopupRow(
          "expui/general/settings.svg",
          IdeateBundle.message("terminal.menu.settings"),
          header = "".takeIf { shells.isNotEmpty() },
        )
      PopupList(
          shells.map { PopupRow(null, it.presentableName) } + settings,
          listPopup = true,
          searchEnabled = true,
        )
        .also { it.selected = 0 }
    }
  ClientListPopupView(
    list,
    onChoose = { row ->
      shells.getOrNull(list.rows.indexOf(row))?.let(onOpen) ?: onSettings()
      onClose()
    },
    onCancel = onClose,
  )
}

/**
 * Show List of Tabs (`ShowContentAction`): `SelectContentStep`'s list popup of the tabs' [titles],
 * with speed search and the [selected] tab chosen at the start (`setDefaultOptionIndex`). A row
 * calls [onSelect] with its tab's index, then [onClose]. Tabs have no icon. Also the list of a
 * grouped header ([ComboHeaderTab]).
 */
@Composable
internal fun TerminalTabList(
  titles: List<String>,
  selected: Int,
  onSelect: (Int) -> Unit,
  onClose: () -> Unit,
  minimumWidth: Dp = 0.dp,
  /** [HeaderTabList.counts]. */
  counts: List<Int> = emptyList(),
) {
  val gray = Islands.textSecondary.toArgb().toLong() and 0xFFFFFFFFL
  val list =
    remember(titles, counts, gray) {
      val rows = titles.mapIndexed { index, title ->
        val count = counts.getOrElse(index) { 0 }
        if (count <= 0) PopupRow(null, title)
        else
          PopupRow(
            null,
            "$title  $count",
            fragments =
              listOf(
                TextFragment(title, 0, null),
                TextFragment("  $count", 0, gray),
              ),
          )
      }
      PopupList(rows, listPopup = true, searchEnabled = true).also {
        it.selected = selected
      }
    }
  ClientListPopupView(
    list,
    onChoose = { row ->
      onSelect(list.rows.indexOf(row))
      onClose()
    },
    onCancel = onClose,
    minimumWidth = minimumWidth,
  )
}

/**
 * Which terminal tab is selected. A tab that opens is selected. Restored tabs keep the selection,
 * as `restoreTabs` does, unless there was none: then the first of them is. When the selected tab
 * goes, the one [TerminalTabsState.selected] shows instead is. [onSelected] gets each selection, so
 * a restored tab starts when it is first selected (`installPendingTabsBuilding`). It is keyed on
 * the selection settled here, not on the frame's fallback, which can show another tab for one frame
 * and would start it too.
 */
@Composable
internal fun TerminalTabSelection(
  tabs: List<TerminalTabState>,
  tabsState: TerminalTabsState,
  onSelected: (String) -> Unit,
) {
  LaunchedEffect(tabs.map { it.id }) {
    val ids = tabs.map { it.id }
    val new = tabs.filter { it.id !in tabsState.knownIds }
    val opened = new.lastOrNull { !it.restored }
    if (opened != null) tabsState.selectedId = opened.id
    else if (ids.none { it == tabsState.selectedId })
      tabsState.selectedId = new.firstOrNull()?.id ?: tabsState.selected(tabs)?.id
    tabsState.knownIds = ids
  }
  LaunchedEffect(tabsState.selectedId) {
    val id = tabsState.selectedId ?: return@LaunchedEffect
    tabsState.history = listOf(id) + (tabsState.history - id)
    onSelected(id)
  }
}

/**
 * The window hides when its last tab goes: closed, moved to the editor, or its shell ended. Not
 * before the first tab opens, nor when the project closes ([ready] goes false before the tabs go).
 */
@Composable
internal fun HideWithLastTab(hasTabs: Boolean, ready: Boolean, onHide: () -> Unit) {
  var hadTabs by remember { mutableStateOf(false) }
  LaunchedEffect(hasTabs, ready) {
    if (hadTabs && !hasTabs && ready) onHide()
    hadTabs = hasTabs
  }
}

/**
 * The bar button is there before the project is bound; once it is, each show restores the stored
 * tabs the first time and opens a tab when there is none (`onToolWindowShown`, [onShown]). It reads
 * the session's own [states]: after a reconnect the screen still shows the old session's ones.
 */
@Composable
internal fun TerminalWindowShown(states: StateFlow<SessionState>, onShown: () -> Unit) {
  LaunchedEffect(states) {
    states
      .map { it.terminalsReady }
      .distinctUntilChanged()
      .collect { ready ->
        if (ready) onShown()
      }
  }
}

/**
 * What the Terminal window does as a whole while it shows, whatever its cells: its [splits] follow
 * the open tabs, the focus goes to the cell that is to have it, a window with no tab opens one, and
 * it hides with its last one.
 */
@Composable
fun TerminalWindowEffects(
  state: SessionState,
  session: ClientSession,
  splits: TerminalSplits,
  onHide: () -> Unit,
) {
  val tabs = state.terminalWindowTabs
  LaunchedEffect(tabs.map { it.id }) { splits.settle(tabs) }
  val ordered = splits.cells.flatMap { it.ids }
  LaunchedEffect(ordered) { session.orderTerminals(ordered) }
  LaunchedEffect(splits.focusRequests) {
    if (splits.focusRequests > 0 && !session.isComingToFront) splits.active.focus.requestFocus()
  }
  TerminalWindowShown(session.state, session::terminalToolWindowShown)
  HideWithLastTab(tabs.isNotEmpty(), state.terminalsReady, onHide)
}

/**
 * The content of one [cell] of the Terminal tool window (spec 2.2): its selected terminal. The tabs
 * are in the cell's header ([TerminalHeaderTabs]). [focus] tells the keyboard bar which terminal
 * has the keyboard.
 */
@Composable
fun TerminalToolWindow(
  state: SessionState,
  session: ClientSession,
  focus: TerminalFocus,
  splits: TerminalSplits,
  cell: TerminalCell,
  modifier: Modifier = Modifier,
) {
  val tabs = cell.tabs(state.terminalWindowTabs)
  TerminalTabSelection(tabs, cell.tabsState, session::selectTerminal)
  val selected = cell.tabsState.selected(tabs) ?: return
  val id = selected.id
  splits.view(id).invoke {
    // The view moves to other cells, so its actions ask for the tab's cell when they run.
    TerminalTabContent(
      selected,
      state,
      session,
      focus,
      modifier,
      closeTab = { session.closeTerminals(listOf(it)) },
      newTab = { session.openTerminal(origin = TerminalTabOrigin(id, TerminalTabPlace.BESIDE)) },
      showTabList = {
        val own = splits.cellOf(id)
        (own != null && own.ids.size > 1).also { if (it) own?.tabsState?.listOpen = true }
      },
      openInEditor = { session.moveTerminalToEditor(it) },
      splitAction = { actionId ->
        splits.perform(actionId, id) { session.openTerminal(origin = it) }
      },
      takesFocus = cell === splits.active,
    )
  }
}

/**
 * One terminal [tab] with its keys and actions: the Terminal window's selected tab, or a terminal
 * in the editor. There [newTab], [showTabList] and [openInEditor] are null: their actions need the
 * tool window (`TerminalNewTabAction.update`), so their keys go on. [splitAction] is off there too.
 * [takesFocus]: the terminal takes the keyboard focus when it comes on screen; a split window's
 * other cells don't.
 */
@Composable
internal fun TerminalTabContent(
  tab: TerminalTabState,
  state: SessionState,
  session: ClientSession,
  focus: TerminalFocus,
  modifier: Modifier,
  closeTab: (String) -> Unit,
  newTab: (() -> Unit)? = null,
  showTabList: (() -> Boolean)? = null,
  openInEditor: ((String) -> Unit)? = null,
  splitAction: (String) -> Boolean = { false },
  takesFocus: Boolean = true,
  place: TerminalPlace? = null,
) {
  val scheme = state.scheme ?: return
  val ready by rememberUpdatedState(state.terminalsReady)
  // Clipped to its own area: nothing of the terminal may draw over the header above it.
  Box(modifier.fillMaxSize().clipToBounds()) {
    // One view per tab, so a tab keeps its own scroll, selection and focus.
    key(tab.id) {
      val input =
        remember(session, tab.id) {
          TerminalKeyInput(
            sendText = { text -> session.terminalText(tab.id, text) },
            sendKey = { keyCode, modifiers -> session.terminalKey(tab.id, keyCode, modifiers) },
          )
        }
      val actions =
        remember(session, tab.id) {
          TerminalActions(
            resize = { columns, rows -> session.resizeTerminal(tab.id, columns, rows) },
            paste = { text -> session.pasteToTerminal(tab.id, text) },
            clearBuffer = { session.clearTerminalBuffer(tab.id) },
            followLink = { link -> session.followTerminalLink(tab.id, link) },
            hoverLine = { line -> session.hoverTerminalLine(tab.id, line) },
            mouseReport = { event, column, row, reporting ->
              session.terminalMouseReport(tab.id, event, column, row, reporting)
            },
            linkMenu = { link, result -> session.terminalLinkMenu(tab.id, link, result) },
            openFile = session::open,
            newTab = newTab?.let { open -> { if (ready) open() } },
            showTabList = showTabList ?: { false },
            closeTab = { closeTab(tab.id) },
            openInEditor = openInEditor?.let { move -> { move(tab.id) } },
            splitAction = { ready && splitAction(it) },
          )
        }
      Column {
        TerminalPortsBar(
          tab.ports,
          scheme,
          session::forwardTerminalPort,
          session::stopTerminalPort,
        )
        TerminalView(
          tab,
          scheme,
          input,
          actions,
          focus,
          Modifier.weight(1f),
          takesFocus && !session.isComingToFront,
          place ?: remember { TerminalPlace() },
        )
      }
    }
  }
}

/**
 * The Terminal's own items at the top of its ⋮ menu: `Terminal.ToolWindowActions`, which
 * `TerminalToolWindowTabsManagerImpl` installs as the gear actions. Settings opens Settings at the
 * Terminal page ([openSettings]), as `TerminalSettingsAction`. shortcut: Terminal Engine ▸ is left
 * out; Ideate has one engine, so it has nothing to switch (#492).
 */
internal fun terminalGearMenu(openSettings: () -> Unit): List<MenuEntry> =
  listOf(
    MenuItem(
      IdeateBundle.message("terminal.menu.settings"),
      iconPath = "expui/general/settings.svg",
      onClick = openSettings,
    ),
    MenuSeparator,
  )

/**
 * A terminal tab's right-click menu: IntelliJ's `ToolWindowContentUi.initContentActionGroup`, with
 * the terminal's `ToolWindowTabContextMenu` items (Rename Session, Open as Editor Tab) first.
 * [tabId] is the tab clicked; Select Next and Previous move from [selectedId], wrapping
 * (`NextTab`). [rename] opens Rename Session on the tab; null greys it out (a classic tab).
 * [showList] opens Show List of Tabs, which is only in the menu with two tabs or more;
 * [openInEditor] moves the tab to the editor. [splitAction] runs a split item's action
 * ([TerminalSplits.perform]); Split and Move needs two tabs or more, Unsplit [canUnsplit].
 */
internal fun terminalTabMenu(
  tabIds: List<String>,
  tabId: String,
  selectedId: String?,
  windowGroup: List<MenuEntry>,
  close: (List<String>) -> Unit,
  rename: ((String) -> Unit)? = null,
  showList: () -> Unit = {},
  openInEditor: (String) -> Unit = {},
  canUnsplit: Boolean = false,
  splitAction: (String) -> Unit = {},
  select: (String) -> Unit,
): List<MenuEntry> {
  fun split(actionId: String, label: String, iconPath: String? = null) =
    MenuItem(
      label,
      ActionMenus.shortcutText(actionId),
      iconPath = iconPath,
      onClick = { splitAction(actionId) },
    )
  val tabs =
    HeaderTabList(
      tabIds,
      tabIds.indexOf(selectedId ?: tabId),
      tabIds.map { true },
      onClose = { closed, selected ->
        close(closed.map(tabIds::get))
        selected?.let { select(tabIds[it]) }
      },
    ) {
      select(tabIds[it])
    }
  return listOfNotNull(
    MenuItem(
      IdeateBundle.message("terminal.tab.menu.rename"),
      enabled = rename != null,
      onClick = { rename?.invoke(tabId) },
    ),
    MenuItem(
      IdeateBundle.message("terminal.tab.menu.open.in.editor"),
      ActionMenus.shortcutText("MoveToolWindowTabToEditorAction"),
      iconPath = "expui/general/openNewTab.svg",
      onClick = { openInEditor(tabId) },
    ),
    MenuSeparator,
    *closeTabItems(tabs, tabIds.indexOf(tabId)).toTypedArray(),
    MenuSeparator,
    split(
      "TW.SplitRight",
      IdeateBundle.message("terminal.tab.menu.split.right"),
      SPLIT_ICON,
    ),
    split("TW.SplitAndMoveRight", IdeateBundle.message("terminal.tab.menu.split.move.right"))
      .takeIf { tabIds.size > 1 },
    split(
      "TW.SplitDown",
      IdeateBundle.message("terminal.tab.menu.split.down"),
      "expui/general/splitHorizontally.svg",
    ),
    split("TW.SplitAndMoveDown", IdeateBundle.message("terminal.tab.menu.split.move.down")).takeIf {
      tabIds.size > 1
    },
    split("TW.Unsplit", IdeateBundle.message("terminal.tab.menu.unsplit")).takeIf { canUnsplit },
    MenuSeparator,
    *selectTabItems(tabIds.size, tabs.selected, tabs.onSelect, showList).toTypedArray(),
    MenuSeparator,
  ) + windowGroup
}

/**
 * The menu of a terminal's editor tab (`EditorTabPopupMenu` for a `ToolWindowEditorTabFile`):
 * Rename Session (null [rename] greys it out, a classic tab) and Return to Tool Window, then the
 * editor tabs' [closeGroup] and [splitGroup]. The items for a file (its paths, Select In, Open In)
 * aren't there.
 */
internal fun terminalEditorTabMenu(
  closeGroup: List<MenuEntry>,
  splitGroup: List<MenuEntry>,
  rename: (() -> Unit)?,
  pin: MenuItem,
  configure: MenuItem,
  returnToToolWindow: () -> Unit,
): List<MenuEntry> {
  return listOf(
    MenuItem(
      IdeateBundle.message("terminal.tab.menu.rename"),
      enabled = rename != null,
      onClick = { rename?.invoke() },
    ),
    MenuItem(
      IdeateBundle.message("terminal.tab.menu.return.to.tool.window"),
      iconPath = "expui/general/openInToolWindow.svg",
      onClick = returnToToolWindow,
    ),
    MenuSeparator,
  ) +
    closeGroup +
    (if (splitGroup.isEmpty()) splitGroup else listOf(MenuSeparator) + splitGroup) +
    listOf(
      MenuSeparator,
      pin,
      configure,
    )
}
