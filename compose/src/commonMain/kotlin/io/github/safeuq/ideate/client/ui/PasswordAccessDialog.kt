package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.PasswordAccessAnswer
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind

/** Asks before the backend may use this device's saved passwords; [onShow] as for the ports. */
@Composable
internal fun PasswordAccessQuestions(session: ClientSession, onShow: () -> Unit) {
  val asked by session.connection.savedPasswords.question.collectAsState()
  val question = asked ?: return
  LaunchedEffect(question) { onShow() }
  key(question) { PasswordAccessDialog(question.answer) }
}

/**
 * JetBrains Client's question "Password Storage Access". Deny is the default (Deviation D106,
 * docs/deviations.md).
 */
@Composable
internal fun PasswordAccessDialog(onAnswer: (PasswordAccessAnswer) -> Unit) {
  val session =
    DialogAction(IdeateBundle.message("button.password.storage.access.session")) {
      onAnswer(PasswordAccessAnswer.SESSION)
    }
  MessageDialog(
    title = IdeateBundle.message("dialog.title.password.storage.access"),
    message = IdeateBundle.message("dialog.message.password.storage.access"),
    kind = MessageKind.QUESTION,
    actions =
      listOf(
        DialogAction(IdeateBundle.message("button.password.storage.access.deny")) {
          onAnswer(PasswordAccessAnswer.DENY)
        },
        session,
        DialogAction(
          IdeateBundle.message("button.password.storage.access.always"),
          variantOf = session,
        ) {
          onAnswer(PasswordAccessAnswer.ALWAYS)
        },
      ),
    onCancel = { onAnswer(PasswordAccessAnswer.DENY) },
  )
}
