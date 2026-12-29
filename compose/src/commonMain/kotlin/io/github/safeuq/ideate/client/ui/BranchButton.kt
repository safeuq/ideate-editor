package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.GitMenus
import io.github.safeuq.ideate.client.session.GitState
import io.github.safeuq.ideate.client.session.GitWidgetLook
import io.github.safeuq.ideate.client.ui.component.htmlText
import io.github.safeuq.ideate.client.ui.theme.Islands

/**
 * The branch button after the project widget (`GitToolbarWidgetAction`): the branch, whether there
 * is something to pull or to push, and the popup of the branches under it.
 */
@Composable
internal fun BranchButton(
  git: GitState,
  look: GitWidgetLook,
  menus: GitMenus,
  text: TextStyle,
  /** The toolbar's own may be the dark ones in a light theme. */
  popupIcons: IconProvider,
  control: Modifier,
) {
  var isOpen by remember { mutableStateOf(false) }
  val memory = remember { BranchesPopupMemory() }
  val icons = LocalIcons.current
  val tooltip = remember(look.tooltip) { look.tooltip?.let(::htmlText) }
  Box(Modifier.compressible(rememberTextMeasurer(), look.text, text, leaves = true)) {
    ToolbarDropdown(
      control,
      onClick = { isOpen = look.opens != GitWidgetLook.Opens.BRANCHES || git.repository != null },
      tooltip = tooltip,
    ) { hover ->
      val icon = look.iconPath?.let(icons::painter)
      icon?.let {
        Image(it, null, Modifier.padding(end = 6.dp).size(Islands.toolbarIcon))
      }
      // The button's own tooltip names the branch.
      CompressibleText(look.text, text, hover, hasIcon = icon != null, hasTooltip = false)
      if (look.incoming) CommitsArrow("icons/new/changesUpdate@12x12.svg")
      if (look.outgoing) CommitsArrow("icons/new/changesPush@12x12.svg")
      icons.painter("expui/general/chevronDown.svg")?.let {
        Image(it, null, Modifier.padding(start = 2.dp).size(16.dp))
      }
    }
    if (isOpen)
      CompositionLocalProvider(LocalIcons provides popupIcons) {
        if (look.opens == GitWidgetLook.Opens.BRANCHES)
          BranchesPopup(git, menus, memory, remember { DropDownPosition(beside = false) }) {
            isOpen = false
          }
        else SetUpMenu(look.opens, menus) { isOpen = false }
      }
  }
}

@Composable
private fun CommitsArrow(icon: String) {
  LocalIcons.current.painter(icon)?.let { Image(it, null, Modifier.size(12.dp)) }
}

/** `GitToolbarWidgetAction.getPopupForNoRepository`: what makes a repository. */
@Composable
private fun SetUpMenu(opens: GitWidgetLook.Opens, menus: GitMenus, close: () -> Unit) {
  var entries by remember { mutableStateOf<List<MenuEntry>?>(null) }
  LaunchedEffect(opens) { entries = answer { menus.setUp(opens, it) } }
  val shown = entries
  if (shown == null) LoadingSpinnerPopup(anchor = null, close)
  else DropDownMenu(shown, beside = false, onDismiss = close)
}
