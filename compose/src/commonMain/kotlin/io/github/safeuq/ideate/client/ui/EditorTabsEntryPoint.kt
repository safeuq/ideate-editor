package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorTabActions
import io.github.safeuq.ideate.client.session.EditorWindow
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.SplitActions
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.TooltipAlignment
import io.github.safeuq.ideate.client.ui.theme.Islands

/**
 * The ⋮ at the end of an editor window's tabs, `JBTabsImpl.entryPointToolbar` with the group
 * `EditorTabsEntryPoint`. Its fill is 22 dp wide and 8 dp from the edge, 9 dp after the tabs
 * (measured in JetBrains Client).
 */
@Composable
internal fun EditorTabsEntryPoint(entries: () -> List<MenuEntry>) {
  var isOpen by remember { mutableStateOf(false) }
  val name = IdeateBundle.message("editor.tabs.entry.point")
  Box(Modifier.padding(start = 9.dp, end = 8.dp)) {
    HelpTooltip(name, TooltipAlignment.BOTTOM) {
      IconButton(
        "expui/general/moreVertical.svg",
        name,
        onClick = { isOpen = true },
        selected = isOpen,
      )
    }
    if (isOpen) DropDownMenu(entries(), beside = false) { isOpen = false }
  }
}

/** `TabActionGroupWrapper`: the line between the ⋮ and the buttons before it. */
@Composable
internal fun EntryPointSeparator() =
  Box(Modifier.padding(start = 3.dp).size(1.dp, 16.dp).background(Islands.toolbarSeparator))

/**
 * The rows of `EditorTabsEntryPoint` (`PlatformActions.xml`) for [window]. Those that are off are
 * hidden, as in the tab's menu. `CloseAllUnmodifiedEditors` needs version control in the client,
 * and didn't show there.
 */
internal fun entryPointMenu(
  state: SessionState,
  window: EditorWindow,
  session: ClientSession,
): List<MenuEntry> {
  fun action(actionId: String, label: String) =
    MenuItem(label, ActionMenus.shortcutText(actionId)) { session.chooseAction(actionId) }
  fun split(action: SplitActions) =
    MenuItem(action.label, ActionMenus.shortcutText(action.id)) {
        session.runSplitAction(action.id, window.id, window.selected)
      }
      .takeIf { window.selected?.let { action.isShownInTabMenu(state, window, it) } == true }
  return ActionMenus.tidy(
    listOfNotNull(
      action(ClientSession.RECENT_FILES, ClientSession.RECENT_FILES_LABEL),
      action(ClientSession.RECENT_LOCATIONS, IdeateBundle.message("recent.locations.title")),
      action("GotoFile", IdeateBundle.message("action.goto.file")),
      MenuSeparator,
      MenuItem(
        if (state.splitters.inSplitter(window.id))
          IdeateBundle.message("editor.tabs.close.all.in.group")
        else IdeateBundle.message("editor.tabs.close.all"),
        ActionMenus.shortcutText(EditorTabActions.CLOSE_ALL.id),
      ) {
        session.closeEditors(window.tabs, window.id)
      },
      MenuItem(
          EditorTabActions.REOPEN.label,
          ActionMenus.shortcutText(EditorTabActions.REOPEN.id),
        ) {
          session.reopenClosedTab(window.id)
        }
        .takeIf { window.closed.isNotEmpty() },
      MenuSeparator,
      split(SplitActions.UNSPLIT),
      split(SplitActions.UNSPLIT_ALL),
      split(SplitActions.CHANGE_ORIENTATION),
      MenuSeparator,
      MenuItem(IdeateBundle.message("editor.tabs.bookmark.open")) {
        session.chooseAction("BookmarkOpenTabs")
      },
      MenuSeparator,
      action(ClientSession.CONFIGURE_EDITOR_TABS, IdeateBundle.message("editor.tabs.configure")),
    ),
  )
}
