package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.component.Link

/** IntelliJ's `DropDownLink`: a link with an arrow after it, which opens the menu [entries]. */
@Composable
internal fun DropDownLink(
  text: String,
  entries: List<MenuEntry>,
  isEnabled: Boolean = true,
  keepsIconColumn: Boolean = false,
  /** Says whether the menu is open, for a popup that must stay while it is. */
  onOpen: (Boolean) -> Unit = {},
) {
  var isOpen by remember { mutableStateOf(false) }
  LaunchedEffect(isOpen) { onOpen(isOpen) }
  Box {
    Row(
      horizontalArrangement = Arrangement.spacedBy(1.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Link(text, { isOpen = true }, enabled = isEnabled)
      LocalIcons.current.painter("expui/general/chevronDown.svg")?.let {
        Image(
          it,
          null,
          Modifier.size(16.dp).clickable(
            interactionSource = null,
            indication = null,
            enabled = isEnabled,
          ) {
            isOpen = true
          },
        )
      }
    }
    if (isOpen)
      DropDownMenu(entries, beside = false, keepsIconColumn = keepsIconColumn) { isOpen = false }
  }
}
