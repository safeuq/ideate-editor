package io.github.safeuq.ideate.client.ui.dialog

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.component.CheckboxRow
import io.github.safeuq.ideate.client.ui.component.buttonWidth
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.h4
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText

/** The icon at the left of a [MessageDialog], as IntelliJ's `Messages.get…Icon()`. */
enum class MessageKind(val iconPath: String) {
  INFORMATION("expui/general/informationDialog.svg"),
  QUESTION("expui/general/questionDialog.svg"),
  WARNING("expui/general/warningDialog.svg"),
  ERROR("expui/general/errorDialog.svg"),
}

/**
 * IntelliJ's standard message dialog (`Messages.showYesNoDialog`, `showOkCancelDialog`, …), as the
 * New UI draws it (`AlertDialog` in platform/platform-impl/…/ui/messages/AlertMessagesManager.kt):
 * no title bar, the 32 px [kind] icon at the left, the bold [title] (`JBFont.h4`) above the
 * [message], the buttons at the bottom right. [actions] go in IntelliJ's order, the first being the
 * default; [DialogWrapper]'s south panel orders them for the platform. Escape calls [onCancel],
 * like the dialog's close; a click outside does nothing (AlertDialog is a modal DialogWrapper).
 * [focused] is `Messages`' `focusedOptionIndex`: that button starts with the focus ring.
 *
 * Example: the SSH host key question, `title = "Connecting To Remote Host"`, `kind = QUESTION`,
 * actions OK and Cancel, Cancel focused; shown as `[Cancel] [OK]` on a Mac, `[OK] [Cancel]`
 * elsewhere, as Gateway shows it.
 */
@Composable
fun MessageDialog(
  title: String,
  message: String,
  kind: MessageKind,
  actions: List<DialogAction>,
  onCancel: () -> Unit,
  focused: DialogAction? = null,
  /**
   * The "Don't ask again" box (`Messages`' `DoNotAskOption`) and whether it is ticked; null: none.
   * [onDoNotAsk] gets each change.
   */
  doNotAsk: Boolean? = null,
  onDoNotAsk: (Boolean) -> Unit = {},
) {
  require(actions.isNotEmpty()) { "A message dialog needs at least one button" }
  val fonts = LocalClientFonts.current
  val icons = LocalIcons.current
  val width = alertDialogWidth(message, buttonsWidth(actions))
  DialogWindow(actions, onCancel, focusFrame = focused == null) {
    Row(
      Modifier.width(width)
        // AlertDialog.background = popup-bg; its PopupBorder in popup-border.
        .dialogFrame(Islands.popupBackground, Islands.popupBorder)
        .padding(20.dp), // createContentPaneBorder: 20 all round
      horizontalArrangement = Arrangement.spacedBy(12.dp), // the icon panel's hgap
    ) {
      // The icon at its own size: expui/general/informationDialog.svg and the others are 28 × 28.
      icons.painter(kind.iconPath)?.let { Image(it, null, Modifier.size(28.dp)) }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(title, style = fonts.h4())
        BasicText(message, style = fonts.uiWrappedText())
        // 12 between the message and the check box: 8 from the column plus 4.
        if (doNotAsk != null)
          CheckboxRow(
            IdeateBundle.message("dialog.do.not.ask"),
            doNotAsk,
            Modifier.padding(top = 4.dp),
            onCheckedChange = onDoNotAsk,
          )
        // 22 between the message (or the check box) and the buttons: 8 from the column plus 14.
        DialogButtons(actions, Modifier.padding(top = 14.dp), focused)
      }
    }
  }
}

/**
 * `AlertDialog.calculateInitialSize`: 370 wide, 440 for a message over 130 characters or buttons
 * over 278; buttons over 348 set the text column's width (at most 450) and the dialog grows around
 * it, e.g. 534 for Cancel, Close and Keep Running, Close and Stop.
 */
internal fun alertDialogWidth(message: String, buttonsWidth: Dp): Dp =
  when {
    // The 20 padding each side, the 32 icon and its 12 gap.
    buttonsWidth > 348.dp -> minOf(buttonsWidth, 450.dp) + 84.dp
    buttonsWidth <= 278.dp && message.length <= 130 -> 370.dp
    else -> 440.dp
  }

/** The width of [DialogButtons]' row for [actions]: each button's width, 12 apart. */
@Composable
private fun buttonsWidth(actions: List<DialogAction>): Dp {
  val measurer = rememberTextMeasurer()
  val style = LocalClientFonts.current.label()
  return with(LocalDensity.current) {
    actions.fold((-12).dp) { total, action ->
      total + 12.dp + buttonWidth(measurer.measure(action.label, style).size.width.toDp())
    }
  }
}
