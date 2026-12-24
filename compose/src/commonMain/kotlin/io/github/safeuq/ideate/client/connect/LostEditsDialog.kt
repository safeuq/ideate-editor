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
import io.github.safeuq.ideate.client.session.PutBack
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.editor
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText

/**
 * "Changes Lost": the typed text the backend never confirmed, to read and copy (docs/deviations.md
 * D28). Only OK closes it. The dialog can open while the user types: the text has the focus, where
 * Enter does nothing, and neither does Escape.
 *
 * [edits] can only be read, until OK. Those of [toDecide] are kept with their files' texts, also
 * after OK, each with why it didn't go back into the file, null when it wasn't tried; [onRestore]
 * tries again, if that can help: at once, or once [restoredLaterIn] is open, e.g. `…/demo`.
 */
@Composable
internal fun LostEditsDialog(
  edits: List<LostEdit>,
  onRead: () -> Unit,
  toDecide: Map<KeptEdit, PutBack?> = emptyMap(),
  onRestore: (() -> Unit)? = null,
  restoredLaterIn: String? = null,
) {
  val all = edits + toDecide.keys.flatMap { it.edits }
  val typed = all.any { it.text.isNotEmpty() }
  val unsaved = remember(toDecide.keys) { toDecide.keys.filter { it.mayHaveUnsavedText() } }
  val untilOk = IdeateBundle.message("connect.lost.edits.until.ok").takeIf { toDecide.isNotEmpty() }
  MessageDialog(
    title = IdeateBundle.message("connect.lost.edits.title"),
    message =
      if (toDecide.isNotEmpty()) IdeateBundle.message("connect.lost.edits.kept")
      else if (typed) IdeateBundle.message("connect.lost.edits.text")
      else IdeateBundle.message("connect.lost.edits"),
    kind = MessageKind.WARNING,
    actions =
      listOfNotNull(
        DialogAction(IdeateBundle.message("dialog.ok"), onClick = onRead),
        onRestore?.let {
          DialogAction(IdeateBundle.message("connect.lost.edits.restore"), onClick = it)
        },
        copyAction(IdeateBundle.message("editor.menu.copy")) { copiedText(all) }.takeIf { typed },
        copyFileAction(unsaved),
      ),
    onCancel = {},
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      EditsText(
        edits.map { it to untilOk } +
          toDecide.flatMap { (kept, outcome) -> kept.edits.map { it to outcome?.reason() } },
        Modifier.weight(1f, fill = false),
      )
      if (unsaved.isNotEmpty())
        Note(IdeateBundle.message("connect.kept.edits.unsaved", filesOf(unsaved)))
      if (onRestore != null && restoredLaterIn != null)
        Note(IdeateBundle.message("connect.lost.edits.restore.later", restoredLaterIn))
    }
  }
}

/** [edits] wait for the next connection to their projects: to read, copy or discard before. */
@Composable
internal fun KeptEditsDialog(edits: List<KeptEdit>, onClose: () -> Unit, onDiscard: () -> Unit) {
  val texts = edits.flatMap { it.edits }
  val unsaved = remember(edits) { edits.filter { it.mayHaveUnsavedText() } }
  MessageDialog(
    title = IdeateBundle.message("connect.kept.edits.title"),
    message = IdeateBundle.message("connect.kept.edits.text", projectsOf(edits)),
    kind = MessageKind.INFORMATION,
    actions =
      listOfNotNull(
        DialogAction(IdeateBundle.message("dialog.close"), onClick = onClose),
        DialogAction(IdeateBundle.message("connect.kept.edits.discard"), onClick = onDiscard),
        copyAction(IdeateBundle.message("editor.menu.copy")) { copiedText(texts) },
        copyFileAction(unsaved),
      ),
    onCancel = onClose,
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      EditsText(texts.map { it to null }, Modifier.weight(1f, fill = false))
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
private fun copyAction(label: String, text: () -> String): DialogAction {
  val clipboard = LocalClipboardManager.current
  return DialogAction(label) { clipboard.setText(AnnotatedString(text())) }
}

/** The whole text of the files with text that Copy doesn't have; null without one. */
@Composable
private fun copyFileAction(unsaved: List<KeptEdit>): DialogAction? =
  copyAction(IdeateBundle.message("connect.kept.edits.copy.file")) {
      unsaved.singleOrNull()?.result
        ?: unsaved.joinToString("\n\n") { "${it.path}\n${it.result}".trimEnd() }
    }
    .takeIf { unsaved.isNotEmpty() }

/** Each text under its file and line, with the reason it isn't in the file, if there is one. */
@Composable
private fun EditsText(edits: List<Pair<LostEdit, String?>>, modifier: Modifier = Modifier) {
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
      for ((edit, reason) in edits) {
        BasicText(
          if (reason == null) edit.place() else "${edit.place()}: $reason",
          style = fonts.uiWrappedText(color = Islands.contextHelpForeground),
        )
        if (edit.text.isNotEmpty())
          BasicText(edit.text, Modifier.padding(bottom = 6.dp), style = fonts.editor())
      }
    }
  }
  LaunchedEffect(Unit) { focus.requestFocus() }
}

private fun PutBack.reason(): String? =
  when (this) {
    is PutBack.Conflict -> IdeateBundle.message("connect.lost.edits.conflict")
    PutBack.ReadOnly -> IdeateBundle.message("connect.lost.edits.read.only")
    PutBack.Missing -> IdeateBundle.message("connect.lost.edits.missing")
    PutBack.Refused -> IdeateBundle.message("connect.lost.edits.refused")
    PutBack.Already,
    is PutBack.Done -> null
  }

/** E.g. `Main.java, notes.md`. */
internal fun filesOf(edits: Collection<KeptEdit>): String =
  edits.map { it.path.substringAfterLast('/') }.distinct().joinToString(", ")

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
