package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.terminal.TerminateQuestion
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind

/**
 * `TerminateRemoteProcessDialog.show` without its Disconnect button, as the terminal calls it:
 * Terminate, the default and focused, and Cancel. [onAnswer] gets whether to terminate.
 */
@Composable
internal fun TerminateProcessDialog(question: TerminateQuestion, onAnswer: (Boolean) -> Unit) {
  val terminate = DialogAction(IdeateBundle.message("process.terminate")) { onAnswer(true) }
  val single = question.titles.singleOrNull()
  MessageDialog(
    title =
      if (single != null) IdeateBundle.message("process.running.title", single)
      else IdeateBundle.message("processes.running.title"),
    message =
      if (single != null) IdeateBundle.message("process.terminate.question", single)
      else
        IdeateBundle.message(
          "processes.terminate.question",
          question.titles.joinToString { "'$it'" },
        ),
    kind = MessageKind.WARNING,
    actions =
      listOf(terminate, DialogAction(IdeateBundle.message("dialog.cancel")) { onAnswer(false) }),
    onCancel = { onAnswer(false) },
    focused = terminate,
  )
}
