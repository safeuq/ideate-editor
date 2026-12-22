package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.SettingsOpen
import io.github.safeuq.ideate.client.session.terminal.OpenShellAction
import io.github.safeuq.ideate.client.session.terminal.TerminalKeyInput
import io.github.safeuq.ideate.client.session.terminal.TerminalTabState
import io.github.safeuq.ideate.client.ui.ContextMenuArea
import io.github.safeuq.ideate.client.ui.DropDownPosition
import io.github.safeuq.ideate.client.ui.HeaderTab
import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.MenuSeparator
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlinx.coroutines.launch

/**
 * Which terminal tab shows. It lives above the window so the tabs in the header and the terminal in
 * the content agree.
 */
class TerminalTabsState {
  var selectedId by mutableStateOf<String?>(null)

  /** Show List of Tabs is open, under the selected tab; the tab menu and the shortcut open it. */
  var listOpen by mutableStateOf(false)
  internal var knownIds = emptySet<String>()

  /** The selected tab; the newest one when none is (or the selected one closed). */
  fun selected(tabs: List<TerminalTabState>) =
    tabs.firstOrNull { it.id == selectedId } ?: tabs.lastOrNull()
}

/**
 * The tabs of the Terminal window as IntelliJ's new UI puts them: in the tool window's header,
 * after the title: a tab per shell with its close button, then New Tab (+). Closing the last tab
 * hides the window, as IntelliJ does ([onHide]). A tab's right-click menu ends with [windowGroup],
 * the window's own items, as `ToolWindowContentUi.showContextMenu` adds them. After + comes New
 * Predefined Session ▾, the shells on the backend's machine.
 */
@Composable
fun TerminalHeaderTabs(
  state: SessionState,
  session: ClientSession,
  tabsState: TerminalTabsState,
  isActive: Boolean,
  /** The header buttons' alpha: + fades with them, as IntelliJ's `tabToolbar` does. */
  buttonsAlpha: Float,
  windowGroup: List<MenuEntry>,
  onHide: () -> Unit,
) {
  val tabs = state.terminals
  val selected = tabsState.selected(tabs)
  val fonts = LocalClientFonts.current
  // The tab whose Rename Session balloon is open.
  var renaming by remember { mutableStateOf<String?>(null) }
  // New Predefined Session ▾'s rows once found; null while its list is closed.
  var shells by remember { mutableStateOf<List<OpenShellAction>?>(null) }
  val scope = rememberCoroutineScope()
  Row(verticalAlignment = Alignment.CenterVertically) {
    Row(
      Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState()),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // Closing every tab hides the window, as IntelliJ does.
      fun close(ids: List<String>) {
        ids.forEach(session::closeTerminal)
        if (tabs.all { it.id in ids }) onHide()
      }
      val ids = tabs.map { it.id }
      for (tab in tabs) {
        val rename = { _: String -> renaming = tab.id }.takeIf { session.canRenameTerminal(tab.id) }
        ContextMenuArea(
          entries = {
            terminalTabMenu(
              ids,
              tab.id,
              selected?.id,
              windowGroup,
              ::close,
              rename,
              showList = { tabsState.listOpen = true },
            ) {
              tabsState.selectedId = it
            }
          },
        ) {
          Box {
            HeaderTab(
              tab.title,
              isSelected = tab.id == selected?.id,
              isActive = isActive,
              onSelect = { tabsState.selectedId = tab.id },
              onClose = { close(listOf(tab.id)) },
              onDoubleClick = rename?.let { { it(tab.id) } },
            )
            if (renaming == tab.id) {
              val close = { renaming = null }
              AppPopup(AboveAnchorCentre, onDismissRequest = close) {
                TerminalRenameBalloon(
                  tab.title,
                  onRename = { session.renameTerminal(tab.id, it) },
                  onClose = close,
                )
              }
            }
            // `TabContentLayout.showContentPopup`: `showUnderneathOf` the selected tab.
            if (tabsState.listOpen && tab.id == selected?.id) {
              val close = { tabsState.listOpen = false }
              AppPopup(DropDownPosition(beside = false), onDismissRequest = close) {
                TerminalTabList(
                  tabs.map { it.title },
                  tabs.indexOf(tab),
                  onSelect = { tabsState.selectedId = tabs[it].id },
                  onClose = close,
                )
              }
            }
          }
        }
      }
    }
    IconButton(
      "expui/general/add.svg",
      IdeateBundle.message("terminal.new.tab"),
      onClick = { if (state.terminalsReady) session.openTerminal() },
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
            onOpen = { session.openTerminal(it.shellCommand, it.presentableName) },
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
 * calls [onSelect] with its tab's index, then [onClose]. Terminal tabs have no icon.
 */
@Composable
internal fun TerminalTabList(
  titles: List<String>,
  selected: Int,
  onSelect: (Int) -> Unit,
  onClose: () -> Unit,
) {
  val list =
    remember(titles) {
      PopupList(titles.map { PopupRow(null, it) }, listPopup = true, searchEnabled = true).also {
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
    tabsState.knownIds = ids.toSet()
  }
  LaunchedEffect(tabsState.selectedId) { tabsState.selectedId?.let(onSelected) }
}

/**
 * The Terminal tool window's content (spec 2.2): the selected terminal. The tabs are in the header
 * ([TerminalHeaderTabs]). A window with no tab opens one. [focus] tells the keyboard bar which
 * terminal has the keyboard.
 */
@Composable
fun TerminalToolWindow(
  state: SessionState,
  session: ClientSession,
  focus: TerminalFocus,
  tabsState: TerminalTabsState,
  onHide: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val tabs = state.terminals
  TerminalTabSelection(tabs, tabsState, session::selectTerminal)
  // The bar button is there before the project is bound; once it is, each show restores the
  // stored tabs the first time and opens a tab when there is none (`onToolWindowShown`).
  LaunchedEffect(state.terminalsReady) {
    if (state.terminalsReady) session.terminalToolWindowShown()
  }

  val selected = tabsState.selected(tabs)
  // Clipped to its own area: nothing of the terminal may draw over the header above it.
  Box(modifier.fillMaxSize().clipToBounds()) {
    val scheme = state.scheme
    if (selected != null && scheme != null)
      // One view per tab, so a tab keeps its own scroll, selection and focus.
      key(selected.id) {
        val input =
          remember(session, selected.id) {
            TerminalKeyInput(
              sendText = { text -> session.terminalText(selected.id, text) },
              sendKey = { keyCode, modifiers ->
                session.terminalKey(selected.id, keyCode, modifiers)
              },
            )
          }
        val tabCount by rememberUpdatedState(tabs.size)
        val actions =
          remember(session, selected.id) {
            TerminalActions(
              resize = { columns, rows -> session.resizeTerminal(selected.id, columns, rows) },
              paste = { text -> session.pasteToTerminal(selected.id, text) },
              clearBuffer = { session.clearTerminalBuffer(selected.id) },
              followLink = { link -> session.followTerminalLink(selected.id, link) },
              hoverLine = { line -> session.hoverTerminalLine(selected.id, line) },
              mouseReport = { event, column, row, reporting ->
                session.terminalMouseReport(selected.id, event, column, row, reporting)
              },
              linkMenu = { link, result -> session.terminalLinkMenu(selected.id, link, result) },
              openFile = session::open,
              newTab = { if (state.terminalsReady) session.openTerminal() },
              showTabList = { (tabCount > 1).also { if (it) tabsState.listOpen = true } },
              // As the header's ✕: closing the last tab hides the window.
              closeTab = {
                session.closeTerminal(selected.id)
                if (tabs.size == 1) onHide()
              },
            )
          }
        TerminalView(selected, scheme, input, actions, focus, Modifier.fillMaxSize())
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
 * [showList] opens Show List of Tabs, which is only in the menu with two tabs or more. shortcut:
 * Open as Editor Tab and the splits are greyed out until their rows in terminal-parity.md are
 * built.
 */
internal fun terminalTabMenu(
  tabIds: List<String>,
  tabId: String,
  selectedId: String?,
  windowGroup: List<MenuEntry>,
  close: (List<String>) -> Unit,
  rename: ((String) -> Unit)? = null,
  showList: () -> Unit = {},
  select: (String) -> Unit,
): List<MenuEntry> {
  fun later(label: String) = MenuItem(label, enabled = false)
  fun step(forward: Boolean) {
    val from = tabIds.indexOf(selectedId ?: tabId).coerceAtLeast(0)
    select(tabIds[(from + if (forward) 1 else -1).mod(tabIds.size)])
  }
  return listOfNotNull(
    MenuItem(
      IdeateBundle.message("terminal.tab.menu.rename"),
      enabled = rename != null,
      onClick = { rename?.invoke(tabId) },
    ),
    later(IdeateBundle.message("terminal.tab.menu.open.in.editor")),
    MenuSeparator,
    MenuItem(
      IdeateBundle.message("terminal.menu.close.tab"),
      ActionMenus.shortcutText("CloseActiveTab"),
      onClick = { close(listOf(tabId)) },
    ),
    MenuItem(
      IdeateBundle.message("terminal.tab.menu.close.all"),
      ActionMenus.shortcutText("TW.CloseAllTabs"),
      onClick = { close(tabIds) },
    ),
    MenuItem(
      IdeateBundle.message("editor.tabs.close.others"),
      ActionMenus.shortcutText("TW.CloseOtherTabs"),
      enabled = tabIds.size > 1,
      onClick = { close(tabIds - tabId) },
    ),
    MenuSeparator,
    later(IdeateBundle.message("terminal.tab.menu.split.right")),
    later(IdeateBundle.message("terminal.tab.menu.split.move.right")),
    later(IdeateBundle.message("terminal.tab.menu.split.down")),
    later(IdeateBundle.message("terminal.tab.menu.split.move.down")),
    MenuSeparator,
    MenuItem(
      IdeateBundle.message("terminal.tab.menu.next"),
      ActionMenus.shortcutText("NextTab"),
      onClick = { step(true) },
    ),
    MenuItem(
      IdeateBundle.message("terminal.tab.menu.previous"),
      ActionMenus.shortcutText("PreviousTab"),
      onClick = { step(false) },
    ),
    MenuItem(
        IdeateBundle.message("terminal.tab.menu.list"),
        ActionMenus.shortcutText("ShowContent"),
        onClick = showList,
      )
      .takeIf { tabIds.size > 1 },
    MenuSeparator,
  ) + windowGroup
}
