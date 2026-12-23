package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind

/**
 * The question before [url], which the backend asked for, opens in this device's browser, as
 * JetBrains Client's `UnattendedHostSession.doShowUrlConfirmation`. E.g. a click on
 * `https://www.jetbrains.com/` in the Run window. On a Mac Cancel has the focus, so Enter cancels
 * (`AlertDialog.getPreferredFocusedComponent`: the button that isn't the default).
 *
 * shortcut: no "Do not ask for 'www.jetbrains.com'" box; add it with the Trusted Domains settings
 * page, which is where the client lists and removes those domains.
 */
@Composable
internal fun OpenUrlDialog(url: String, onOpen: () -> Unit, onClose: () -> Unit) {
  val open = DialogAction(IdeateBundle.message("dialog.open"), onClick = onOpen)
  val cancel = DialogAction(IdeateBundle.message("dialog.cancel"), onClick = onClose)
  MessageDialog(
    title = IdeateBundle.message("remote.dev.name"),
    message = IdeateBundle.message("dialog.message.remote.host.wants.to.open.following.url", url),
    kind = MessageKind.INFORMATION,
    actions = listOf(open, cancel),
    onCancel = onClose,
    focused = if (IS_MAC) cancel else open,
  )
}
