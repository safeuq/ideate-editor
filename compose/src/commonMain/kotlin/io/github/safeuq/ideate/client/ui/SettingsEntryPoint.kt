package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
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
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.text
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager

/**
 * IntelliJ's `SettingsEntryPointAction`: the gear, last in the main toolbar. A click opens [menu]
 * under it.
 */
@Composable
internal fun SettingsEntryPoint(
  menu: () -> List<MenuEntry>,
  modifier: Modifier,
  control: Modifier,
) {
  var open by remember { mutableStateOf(false) }
  // Each toolbar button is 40 wide, 30 of it the button (measured in JetBrains Client).
  Box(modifier.padding(start = 10.dp)) {
    IconButton(
      "expui/general/settings.svg",
      IdeateBundle.message("settings.entry.point.tooltip"),
      onClick = { open = !open },
      modifier = control,
      size = Islands.toolbarButton,
      iconSize = Islands.toolbarIcon,
    )
    if (open) DropDownMenu(menu(), beside = false) { open = false }
  }
}

/**
 * The rows of `SettingsEntryPointGroup` Ideate can run: Run Anything, Project Structure (when it is
 * in the backend's [mainMenu]), Settings, Theme and Keymap.
 */
internal fun settingsEntryPointMenu(
  mainMenu: List<MenuEntry>,
  choose: (actionId: String) -> Unit,
): List<MenuEntry> {
  fun row(text: String, id: String, shortcut: String? = ActionMenus.shortcutText(id)) =
    MenuItem(text, shortcut) { choose(id) }
  val structure =
    mainMenu
      .filterIsInstance<SubMenu>()
      .flatMap { it.entries }
      .firstOrNull { it is MenuItem && it.id == ClientSession.SHOW_PROJECT_STRUCTURE }
  return listOf(
    // RunAnythingAction.computeModifierShortcutText: also a double press, ⌃⌃.
    row(
      IdeateBundle.message("action.run.anything") + "…",
      "RunAnything",
      KeymapShortcuts.allShortcuts(KeymapManager.activeKeymap)["RunAnything"]?.firstOrNull()
        ?.text(),
    ),
    MenuSeparator,
  ) +
    listOfNotNull(structure) +
    listOf(
      row(IdeateBundle.message("menu.file.settings"), ClientSession.SHOW_SETTINGS),
      MenuSeparator,
      row(IdeateBundle.message("quick.switch.theme") + "…", QuickSwitchScheme.THEME)
        .copy(enabled = !LafManager.autodetect),
      row(IdeateBundle.message("quick.switch.keymap") + "…", QuickSwitchScheme.KEYMAP),
    )
}
