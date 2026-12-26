package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.ExitAnswer
import io.github.safeuq.ideate.client.session.ExitQuestion
import io.github.safeuq.ideate.client.session.STOP_OR_KEEP_RUNNING
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind

/**
 * The backend's question before leaving the last project, e.g. "Stop the IDE Backend or Keep It
 * Running", as `UnattendedHostClientApplicationListener.showDialogOrNot` asks it: a message dialog
 * with buttons primary, secondary, third and Cancel, the primary the default and focused, and a
 * "Don't ask again" box (docs/plans/close-project.md).
 */
@Composable
internal fun ExitQuestionDialog(question: ExitQuestion, session: ClientSession) {
  ExitQuestionDialog(question) { answer, doNotAsk -> session.answerExit(answer, doNotAsk) }
}

@Composable
internal fun ExitQuestionDialog(
  question: ExitQuestion,
  onAnswer: (ExitAnswer, doNotAsk: Boolean) -> Unit,
) {
  var doNotAsk by remember { mutableStateOf(false) }
  fun action(label: String, answer: ExitAnswer, variantOf: DialogAction? = null) =
    DialogAction(label, variantOf = variantOf, isCancel = answer == ExitAnswer.CANCEL) {
      onAnswer(answer, doNotAsk)
    }
  val primary = action(question.primary, ExitAnswer.PRIMARY)
  val others =
    listOfNotNull(
      question.secondary?.let {
        // Both close the window. What another question's second answer means isn't known.
        action(it, ExitAnswer.SECONDARY, primary.takeIf { question.key == STOP_OR_KEEP_RUNNING })
      },
      question.third?.let { action(it, ExitAnswer.THIRD) },
      action(IdeateBundle.message("dialog.cancel"), ExitAnswer.CANCEL),
    )
  MessageDialog(
    title = question.title,
    message = question.text,
    kind = MessageKind.INFORMATION,
    // AlertDialog lays the buttons out reversed on a Mac: Cancel, secondary, primary (measured).
    // DialogButtons puts the first action last there, so the rest go in reversed.
    actions = listOf(primary) + if (IS_MAC) others.reversed() else others,
    onCancel = { onAnswer(ExitAnswer.CANCEL, false) },
    focused = primary,
    doNotAsk = doNotAsk,
    onDoNotAsk = { doNotAsk = it },
  )
}
