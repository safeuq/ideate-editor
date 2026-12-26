package io.github.safeuq.ideate.client.ui.dialog

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.component.CheckboxRow
import io.github.safeuq.ideate.client.ui.component.alertButtonWidth
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.h4
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.stringWidth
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
 * no title bar, the 28 px [kind] icon at the left, the bold [title] (`JBFont.h4`) above the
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
  doNotAskText: String = IdeateBundle.message("dialog.do.not.ask"),
  /** Under the message, e.g. a text to read; it takes the focus and with it the first keys. */
  details: (@Composable () -> Unit)? = null,
) {
  require(actions.isNotEmpty()) { "A message dialog needs at least one button" }
  val fonts = LocalClientFonts.current
  val icons = LocalIcons.current
  val width = alertDialogWidth(message, buttonsWidth(actions))
  DialogWindow(actions, onCancel, focusFrame = focused == null && details == null) {
    Column(
      Modifier.width(width)
        // Its PopupBorder in popup-border.
        .dialogFrame(Islands.alertBackground, Islands.popupBorder)
        .padding(20.dp), // createContentPaneBorder: 20 all round
    ) {
      Row(
        Modifier.weight(1f, fill = false),
        horizontalArrangement = Arrangement.spacedBy(12.dp), // the icon panel's hgap
      ) {
        // The icon at its own size: expui/general/informationDialog.svg and the others are 28 × 28.
        icons.painter(kind.iconPath)?.let { Image(it, null, Modifier.size(28.dp)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          BasicText(title, Modifier.widthIn(max = ALERT_TEXT_WIDTH), style = fonts.h4())
          // In a low window the message gives way to the buttons, or the details do.
          BasicText(
            message,
            Modifier.widthIn(max = ALERT_TEXT_WIDTH)
              .then(
                if (details != null) Modifier
                else Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
              ),
            style = fonts.uiWrappedText(),
          )
          if (details != null) Box(Modifier.weight(1f, fill = false)) { details() }
          // 12 between the message and the check box: 8 from the column plus 4. Its 4 inset lies
          // left
          // of the text (checkBoxLeftOffset), so that the box itself lines up with it.
          if (doNotAsk != null)
            CheckboxRow(
              doNotAskText,
              doNotAsk,
              Modifier.padding(top = 4.dp).offset(x = (-4).dp).height(25.dp),
              onCheckedChange = onDoNotAsk,
            )
        }
      }
      // 22 between the message (or the check box) and the buttons. They may reach under the icon.
      DialogButtons(actions, Modifier.padding(top = 22.dp), focused, alert = true)
    }
  }
}

/** `AlertDialog.wrapWithMinWidth`: title and message stay this narrow beside wider buttons. */
private val ALERT_TEXT_WIDTH = 450.dp

/**
 * `AlertDialog.calculateInitialSize`: 370 wide, 440 for a message over 130 characters or buttons
 * over 278; buttons over 348 set the text column's width and the dialog grows around them: the 20
 * left inset, the 28 icon, its 12 gap and the 17 right inset (20 less the button's 3). E.g. 519 for
 * Cancel, Close and Keep Running, Close and Stop (buttons 442), as JetBrains Client measured.
 */
internal fun alertDialogWidth(message: String, buttonsWidth: Dp): Dp =
  when {
    buttonsWidth > 348.dp -> buttonsWidth + 77.dp
    buttonsWidth <= 278.dp && message.length <= 130 -> 370.dp
    else -> 440.dp
  }

/**
 * The client's buttons panel width for [actions] (`myButtonsPanel.preferredSize`): each
 * [alertButtonWidth] with its 3 insets each side, 12 apart. E.g. 86 + 194 + 138 + 24 = 442.
 */
internal fun alertButtonsWidth(textWidths: List<Dp>): Dp =
  textWidths.fold((-12).dp) { total, text -> total + 12.dp + alertButtonWidth(text) + 6.dp }

@Composable
private fun buttonsWidth(actions: List<DialogAction>): Dp {
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val style = LocalClientFonts.current.label()
  return alertButtonsWidth(actions.map { measurer.stringWidth(it.label, style, density).dp })
}
