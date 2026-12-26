package io.github.safeuq.ideate.client.ui.dialog

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.component.TextField
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.stringWidth

/**
 * IntelliJ's `Messages.InputDialog`: [message] over a field, 360 wide or as wide as the message on
 * one line needs, e.g. 393 for Trusted Domains' in JetBrains Client. [onEntered] gets the text
 * without spaces around it. OK needs a text, which the client asks for only with an
 * `InputValidator` (docs/deviations.md D44); with [emptyAllowed] it doesn't, e.g. to clear a
 * description. Measured in docs/plans/keymap-editor.md: Swing's 34 high field is 28 drawn and 3 of
 * insets each side.
 *
 * [problem] says what is wrong with the text so far, in place of the button; [refused] what is
 * wrong once the button is pressed, until the text changes (`InputValidator.checkInput` and
 * `canClose`).
 */
@Composable
internal fun InputDialog(
  title: String,
  message: String,
  onCancel: () -> Unit,
  initial: String = "",
  emptyAllowed: Boolean = false,
  okText: String = IdeateBundle.message("dialog.ok"),
  problem: (String) -> String? = { null },
  refused: (String) -> String? = { null },
  onEntered: (String) -> Unit,
) {
  var text by remember { mutableStateOf(initial) }
  val focus = remember { FocusRequester() }
  val entered = text.trim()
  val typed = problem(entered)
  val valid = typed == null && (emptyAllowed || entered.isNotEmpty())
  var pressed by remember(entered) { mutableStateOf<String?>(null) }
  fun enter() {
    pressed = refused(entered)
    if (pressed == null) onEntered(entered)
  }
  val messageWidth =
    rememberTextMeasurer()
      .stringWidth(message, LocalClientFonts.current.label(), LocalDensity.current)
      .dp
  DialogWrapper(
    title,
    listOf(
      DialogAction(okText, enabled = valid, onClick = ::enter),
      DialogAction(IdeateBundle.message("dialog.cancel"), isCancel = true, onClick = onCancel),
    ),
    onCancel,
    width = max(360.dp, messageWidth + 44.dp),
    contentPadding = PaddingValues(0.dp),
    style = DialogStyle.NO_STYLE,
  ) {
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column {
      BasicText(
        message,
        // Swing's label is 17 high.
        Modifier.padding(start = 12.dp, top = 8.dp, end = 32.dp, bottom = 5.dp)
          .heightIn(min = 17.dp),
        style = LocalClientFonts.current.label(),
      )
      TextField(
        text,
        { text = it },
        Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 3.dp).focusRequester(focus),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (valid) enter() }),
      )
      (typed ?: pressed)?.let {
        BasicText(
          it,
          Modifier.padding(horizontal = 18.dp, vertical = 3.dp),
          style = LocalClientFonts.current.label().copy(color = Islands.textError),
        )
      }
    }
  }
}
