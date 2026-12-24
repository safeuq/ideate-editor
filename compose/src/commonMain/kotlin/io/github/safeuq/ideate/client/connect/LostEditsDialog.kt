package io.github.safeuq.ideate.client.connect

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.LostEdit
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.editor
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText

/**
 * "Changes Lost": the typed text the backend never confirmed, to read and copy (docs/deviations.md
 * D28). Only OK, which deletes the text, closes it. The dialog can open while the user types: the
 * text has the focus, where Enter does nothing, and neither does Escape.
 */
@Composable
internal fun LostEditsDialog(edits: List<LostEdit>, onRead: () -> Unit) {
  val clipboard = LocalClipboardManager.current
  val fonts = LocalClientFonts.current
  val copy =
    DialogAction(IdeateBundle.message("editor.menu.copy")) {
      clipboard.setText(AnnotatedString(copiedText(edits)))
    }
  val typed = edits.any { it.text.isNotEmpty() }
  MessageDialog(
    title = IdeateBundle.message("connect.lost.edits.title"),
    message =
      if (typed) IdeateBundle.message("connect.lost.edits.text")
      else IdeateBundle.message("connect.lost.edits"),
    kind = MessageKind.WARNING,
    actions =
      listOfNotNull(
        DialogAction(IdeateBundle.message("dialog.ok"), onClick = onRead),
        copy.takeIf { typed },
      ),
    onCancel = {},
  ) {
    val focus = remember { FocusRequester() }
    SelectionContainer(
      Modifier.focusRequester(focus).onKeyEvent {
        it.key == Key.Enter || it.key == Key.NumPadEnter
      },
    ) {
      Column(
        Modifier.fillMaxWidth()
          .heightIn(max = 200.dp)
          .border(1.dp, Islands.controlBorder)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 8.dp, vertical = 6.dp),
      ) {
        for (edit in edits) {
          BasicText(
            edit.place(),
            style = fonts.uiWrappedText(color = Islands.contextHelpForeground),
          )
          if (edit.text.isNotEmpty())
            BasicText(edit.text, Modifier.padding(bottom = 6.dp), style = fonts.editor())
        }
      }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
  }
}

/** E.g. `Main.java:7`, as IntelliJ writes a file's line. */
private fun LostEdit.place(): String {
  val place = if (line == null) file else "$file:$line"
  return if (shortened) IdeateBundle.message("connect.lost.edits.shortened", place) else place
}

/** One place's text as it was typed, ready to paste; several with their files and lines. */
internal fun copiedText(edits: List<LostEdit>): String =
  edits.singleOrNull()?.text ?: edits.joinToString("\n\n") { "${it.place()}\n${it.text}".trimEnd() }
