package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.RefusedPort
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind

/**
 * Asks before programs on [hostName] may connect to a port of this device, one port after the
 * other, and says which ports were refused without a question until the user closes it. [onShow]:
 * one of them is about to show. The connection's popup must close then: on the desktop it is a
 * window of its own over the question and would keep the keys, so Escape would not mean no.
 */
@Composable
internal fun ReverseForwardingQuestions(
  session: ClientSession,
  hostName: String?,
  onShow: () -> Unit,
) {
  val portForwarding = session.connection.portForwarding
  val questions by portForwarding.questions.collectAsState()
  val refusals by portForwarding.refusals.collectAsState()
  val question = questions.firstOrNull()
  if (question != null || refusals.isNotEmpty()) LaunchedEffect(question) { onShow() }
  if (question != null)
    key(question) { ReverseForwardingDialog(hostName, question.port, question.answer) }
  else if (refusals.isNotEmpty()) RefusedPortsDialog(refusals, portForwarding::closeRefusals)
}

/** One dialog for all [refused] ports; it names the first few. */
@Composable
internal fun RefusedPortsDialog(refused: List<RefusedPort>, onClose: () -> Unit) {
  val lines = refused.take(SHOWN_REFUSALS).map(::refusedText)
  val more = refused.size - lines.size
  MessageDialog(
    title = IdeateBundle.message("dialog.port.forwarding.reverse.forwarding.confirmation.title"),
    message =
      (if (more > 0) lines + IdeateBundle.message("port.forwarding.reverse.refused.more", more)
        else lines)
        .joinToString("\n"),
    kind = MessageKind.WARNING,
    actions = listOf(DialogAction(IdeateBundle.message("dialog.ok"), onClick = onClose)),
    onCancel = onClose,
  )
}

private const val SHOWN_REFUSALS = 5

private fun refusedText(refused: RefusedPort) =
  when (refused.reason) {
    RefusedPort.Reason.NOT_ASKED ->
      IdeateBundle.message("port.forwarding.reverse.refused.not.asked", refused.port.toString())
    RefusedPort.Reason.DENIED_BEFORE ->
      IdeateBundle.message("port.forwarding.reverse.refused.denied.before", refused.port.toString())
    RefusedPort.Reason.NOT_LOOPBACK ->
      IdeateBundle.message("port.forwarding.reverse.refused.not.loopback", refused.port.toString())
  }

/**
 * JetBrains Client's question in `ThinClientPortForwardingManager.bindModel`
 * (`dialog.port.forwarding.reverse.port.confirmation.text`). Its text says what a yes means, and
 * Deny is the default (Deviation D58, docs/deviations.md).
 */
@Composable
internal fun ReverseForwardingDialog(hostName: String?, port: Int, onAnswer: (Boolean) -> Unit) {
  MessageDialog(
    title = IdeateBundle.message("dialog.port.forwarding.reverse.forwarding.confirmation.title"),
    message =
      IdeateBundle.message(
        "dialog.port.forwarding.reverse.port.confirmation.text",
        hostName ?: IdeateBundle.message("port.forwarding.reverse.unknown.host"),
        port.toString(),
      ),
    kind = MessageKind.WARNING,
    actions =
      listOf(
        DialogAction(
          IdeateBundle.message(
            "dialog.port.forwarding.reverse.forwarding.confirmation.deny.button.text",
          ),
        ) {
          onAnswer(false)
        },
        DialogAction(
          IdeateBundle.message(
            "dialog.port.forwarding.reverse.forwarding.confirmation.allow.button.text",
          ),
        ) {
          onAnswer(true)
        },
      ),
    onCancel = { onAnswer(false) },
  )
}
