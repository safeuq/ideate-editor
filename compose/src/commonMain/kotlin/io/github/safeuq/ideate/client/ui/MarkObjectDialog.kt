package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.component.TextField
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.DialogStyle
import io.github.safeuq.ideate.client.ui.dialog.DialogWrapper
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label

/**
 * `ValueMarkerPresentationDialogBase`: asks for the label of an object, [name] at first, and shows
 * how it will look. [answer] gets null when the dialog is cancelled.
 *
 * shortcut: without the button for the colour; add it with the colour chooser, issue 1004.
 */
@Composable
internal fun MarkObjectDialog(name: String, answer: (String?) -> Unit) {
  var label by remember { mutableStateOf(name.trim()) }
  val focus = remember { FocusRequester() }
  val style = LocalClientFonts.current.label()
  // JBColor.RED
  val red = Color(if (LafManager.currentTheme.isDark) 0xFFFF6464 else 0xFFFF0000)
  DialogWrapper(
    IdeateBundle.message("debug.mark.dialog.title"),
    listOf(
      DialogAction(IdeateBundle.message("dialog.ok")) { answer(label.trim()) },
      DialogAction(IdeateBundle.message("dialog.cancel"), isCancel = true) { answer(null) },
    ),
    onCancel = { answer(null) },
    width = 490.dp,
    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    style = DialogStyle.NO_STYLE,
  ) {
    LaunchedEffect(Unit) { focus.requestFocus() }
    @Composable
    fun Line(title: String, content: @Composable (Modifier) -> Unit) =
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BasicText(title, Modifier.widthIn(min = 60.dp), style = style)
        content(Modifier.weight(1f))
      }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
      Line(IdeateBundle.message("debug.mark.dialog.label")) {
        TextField(
          label,
          { text -> label = text },
          it.focusRequester(focus),
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
          keyboardActions = KeyboardActions(onDone = { answer(label.trim()) }),
        )
      }
      Line(IdeateBundle.message("debug.mark.dialog.preview")) {
        BasicText(
          label.trim(),
          it.border(1.dp, Islands.borders).padding(horizontal = 4.dp, vertical = 3.dp),
          style = style.copy(color = red, fontWeight = FontWeight.SemiBold),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
