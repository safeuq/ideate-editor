package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.ui.DropDownPosition
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.withLargerText

/**
 * A settings page's combo box that isn't editable (`ComboBox` under `DarculaComboBoxUI`): [width]
 * and 28 high as drawn, with 3 of insets on each side. [rows] and [selected] are read when its list
 * opens.
 */
@Composable
internal fun ComboBox(
  text: String,
  width: Dp,
  rows: () -> List<PopupRow>,
  selected: () -> Int,
  onChoose: (Int) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  fontWeight: FontWeight? = null,
  listWidth: Dp? = null,
  maximumRows: Int = Int.MAX_VALUE,
  /** The chosen row as its renderer draws it, in place of [text]. */
  content: (@Composable RowScope.() -> Unit)? = null,
  /** `plainInset` of [ClientListPopupView]. */
  plainInset: Dp? = null,
  /** Escape in the open list, after the list closed. */
  onEscape: () -> Unit = {},
) {
  val interaction = remember { MutableInteractionSource() }
  val focused by interaction.collectIsFocusedAsState()
  var open by remember { mutableStateOf(false) }
  Box(Modifier.padding(3.dp)) {
    Row(
      Modifier.size(width, 28.dp.withLargerText())
        .fieldFrame(focused = open || focused, enabled = enabled)
        .padding(1.dp)
        .then(
          if (enabled)
            Modifier.background(
              Islands.color("ComboBox.nonEditableBackground"),
              RoundedCornerShape(3.dp),
            )
          else Modifier,
        )
        .then(modifier)
        // BasicComboBoxUI's selectNext: Down opens a closed list.
        .onKeyEvent { event ->
          val opens =
            enabled && event.key == Key.DirectionDown && event.type == KeyEventType.KeyDown
          if (opens) open = true
          opens
        }
        .clickable(interaction, indication = null, enabled = enabled, role = Role.DropdownList) {
          open = true
        }
        .padding(start = 8.dp, end = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (content != null) content()
      else
        BasicText(
          text,
          Modifier.weight(1f),
          style =
            LocalClientFonts.current
              .label(if (enabled) Islands.text else Islands.textDisabled)
              .copy(fontWeight = fontWeight),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      LocalIcons.current.painter("expui/general/chevronDown.svg")?.let {
        Image(it, null, Modifier.size(16.dp))
      }
    }
    if (open) {
      val list = remember { PopupList(rows(), listPopup = true).also { it.selected = selected() } }
      AppPopup(DropDownPosition(beside = false), onDismissRequest = { open = false }) {
        ClientListPopupView(
          list,
          onChoose = { row ->
            onChoose(list.rows.indexOf(row))
            open = false
          },
          onCancel = {
            open = false
            onEscape()
          },
          plainInset = plainInset,
          minimumWidth = width,
          width = listWidth,
          maximumRows = maximumRows,
        )
      }
    }
  }
}
