package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.theme.uiFontSize

/**
 * IntelliJ's check box with its label (`JBCheckBox` under `DarculaCheckBoxUI`; Jewel's
 * `CheckboxRow` in `ui/component/Checkbox.kt`), drawn with the New UI's `checkBox*.svg`.
 *
 * Example: SSH's "Save password", `CheckboxRow("Save password", form.savePassword) { … }`.
 */
@Composable
fun CheckboxRow(
  text: String,
  checked: Boolean,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  /**
   * From the 24 icon to the label, 4 as a plain `JBCheckBox` (Settings | Appearance, label at 28).
   * 9 where the client puts the label beside a text-less check box (the breakpoint balloon's
   * Enabled and Suspend: the 28 wide check box, then the label at 33).
   */
  labelGap: Dp = 4.dp,
  /** `UIUtil.ComponentStyle.SMALL` is `uiFontSize - 2`, e.g. the File Structure popup's boxes. */
  fontSize: Float = uiFontSize,
  onCheckedChange: (Boolean) -> Unit,
) {
  val interaction = remember { MutableInteractionSource() }
  val focused by interaction.collectIsFocusedAsState()
  ToggleRow(
    text,
    toggleIcon("checkBox", checked, enabled, focused),
    enabled = enabled,
    labelGap = labelGap,
    fontSize = fontSize,
    modifier =
      modifier.toggleable(
        value = checked,
        enabled = enabled,
        role = Role.Checkbox,
        interactionSource = interaction,
        indication = null,
        onValueChange = onCheckedChange,
      ),
  )
}
