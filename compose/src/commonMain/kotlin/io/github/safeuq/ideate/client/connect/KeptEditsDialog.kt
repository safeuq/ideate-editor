package io.github.safeuq.ideate.client.connect

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
 * "Unconfirmed Changes": typed text the backend never confirmed, to read, copy or discard. [edits]
 * are kept with their files' texts and go back into them at the next connection to their projects,
 * or the user is asked. Of [typed] only that is kept (docs/deviations.md D28).
 */
@Composable
internal fun KeptEditsDialog(
  edits: List<KeptEdit>,
  typed: List<LostEdit>,
  onClose: () -> Unit,
  onDiscard: () -> Unit,
) {
  val texts = typed + edits.flatMap { it.edits }
  val unsaved = remember(edits) { edits.filter { it.mayHaveUnsavedText() } }
  val onlyTyped = IdeateBundle.message("connect.kept.edits.typed", typed.filesOfTyped())
  val copy = copyAction(IdeateBundle.message("editor.menu.copy")) { copiedText(texts) }
  MessageDialog(
    title = IdeateBundle.message("connect.kept.edits.title"),
    message =
      if (edits.isEmpty()) onlyTyped
      else IdeateBundle.message("connect.kept.edits.text", projectsOf(edits)),
    kind = MessageKind.INFORMATION,
    actions =
      listOfNotNull(
        DialogAction(IdeateBundle.message("dialog.close"), onClick = onClose),
        DialogAction(IdeateBundle.message("connect.kept.edits.discard"), onClick = onDiscard),
        copy,
        copyFileAction(unsaved, copy),
      ),
    onCancel = onClose,
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      EditsText(texts, Modifier.weight(1f, fill = false))
      if (edits.isNotEmpty() && typed.isNotEmpty()) Note(onlyTyped)
      if (unsaved.isNotEmpty())
        Note(
          IdeateBundle.message("connect.kept.edits.unsaved", filesOf(unsaved)) +
            " " +
            IdeateBundle.message("connect.kept.edits.unsaved.discard"),
        )
    }
  }
}

@Composable
private fun Note(text: String) =
  BasicText(
    text,
    style = LocalClientFonts.current.uiWrappedText(color = Islands.contextHelpForeground),
  )

@Composable
private fun copyAction(
  label: String,
  variantOf: DialogAction? = null,
  text: () -> String,
): DialogAction {
  val clipboard = LocalClipboardManager.current
  return DialogAction(label, variantOf = variantOf) { clipboard.setText(AnnotatedString(text())) }
}

/** The whole text of the files with text that Copy doesn't have; null without one. */
@Composable
private fun copyFileAction(unsaved: List<KeptEdit>, copy: DialogAction): DialogAction? =
  copyAction(IdeateBundle.message("connect.kept.edits.copy.file"), copy) {
      unsaved.singleOrNull()?.result
        ?: unsaved.joinToString("\n\n") { "${it.path}\n${it.result}".trimEnd() }
    }
    .takeIf { unsaved.isNotEmpty() }

/** Each text under its file and line. */
@Composable
private fun EditsText(edits: List<LostEdit>, modifier: Modifier = Modifier) {
  val fonts = LocalClientFonts.current
  val focus = remember { FocusRequester() }
  SelectionContainer(
    modifier.focusRequester(focus).onKeyEvent {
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

/** E.g. `Main.java, notes.md`. */
internal fun filesOf(edits: Collection<KeptEdit>): String =
  edits.map { it.path.substringAfterLast('/') }.distinct().joinToString(", ")

/** E.g. `Main.java, notes.md`. */
internal fun List<LostEdit>.filesOfTyped(): String = map { it.file }.distinct().joinToString(", ")

/** E.g. `…/demo`. */
internal fun projectsOf(edits: Collection<KeptEdit>): String =
  edits.map { "…/" + it.project.substringAfterLast('/') }.distinct().joinToString(", ")

/** E.g. `Main.java:7`, as IntelliJ writes a file's line. */
private fun LostEdit.place(): String {
  val place = if (line == null) file else "$file:$line"
  return if (shortened) IdeateBundle.message("connect.lost.edits.shortened", place) else place
}

/** One place's text as it was typed, ready to paste; several with their files and lines. */
internal fun copiedText(edits: List<LostEdit>): String =
  edits.singleOrNull()?.text ?: edits.joinToString("\n\n") { "${it.place()}\n${it.text}".trimEnd() }
