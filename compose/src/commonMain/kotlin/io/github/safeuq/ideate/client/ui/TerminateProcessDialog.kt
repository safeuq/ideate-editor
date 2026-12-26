package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.terminal.TerminateQuestion
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind

/**
 * `TerminateRemoteProcessDialog.show` without its Disconnect button, as the terminal calls it:
 * Terminate, the default, and Cancel, and a "Don't ask again" box. On a Mac Cancel has the focus,
 * so Enter cancels (`AlertDialog.getPreferredFocusedComponent`: the button that isn't the default).
 * [onAnswer] gets whether to terminate and whether the box is ticked. [onDisconnect]: a run's or
 * debug session's question also has Disconnect, which leaves the program running.
 */
@Composable
internal fun TerminateProcessDialog(
  question: TerminateQuestion,
  onDisconnect: ((doNotAsk: Boolean) -> Unit)? = null,
  onAnswer: (terminate: Boolean, doNotAsk: Boolean) -> Unit,
) {
  var doNotAsk by remember { mutableStateOf(false) }
  val terminate =
    DialogAction(IdeateBundle.message("process.terminate")) { onAnswer(true, doNotAsk) }
  val cancel =
    DialogAction(IdeateBundle.message("dialog.cancel"), isCancel = true) {
      onAnswer(false, doNotAsk)
    }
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
      listOfNotNull(
        terminate,
        onDisconnect?.let { disconnect ->
          // Both end the session here.
          DialogAction(IdeateBundle.message("process.disconnect"), variantOf = terminate) {
            disconnect(doNotAsk)
          }
        },
        cancel,
      ),
    onCancel = { onAnswer(false, doNotAsk) },
    focused = if (IS_MAC) cancel else terminate,
    doNotAsk = doNotAsk,
    onDoNotAsk = { doNotAsk = it },
  )
}
