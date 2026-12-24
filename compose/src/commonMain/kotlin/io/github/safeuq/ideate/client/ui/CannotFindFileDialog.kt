package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind

/**
 * `UrlFilter.FileUrlHyperlinkInfo.navigate`'s error for a terminal `file:` link whose file the
 * backend doesn't have: `Messages.showErrorDialog` with "Cannot Open File" and "Cannot find file
 * [url]", the URL cut to 150 characters in the middle (`StringUtil.trimMiddle`).
 */
@Composable
internal fun CannotFindFileDialog(url: String, onClose: () -> Unit) {
  ErrorDialog(
    IdeateBundle.message("message.cannot.find.file.0", trimMiddle(url, 150)),
    onClose,
    IdeateBundle.message("title.cannot.open.file"),
  )
}

/** `Messages.showErrorDialog`; without a [title] it is IntelliJ's own, "Error". */
@Composable
internal fun ErrorDialog(
  message: String,
  onClose: () -> Unit,
  title: String = IdeateBundle.message("title.error"),
) {
  val ok = DialogAction(IdeateBundle.message("dialog.ok"), onClick = onClose)
  MessageDialog(
    title = title,
    message = message,
    kind = MessageKind.ERROR,
    actions = listOf(ok),
    onCancel = onClose,
    focused = ok,
  )
}

/** `StringUtil.trimMiddle`: [text] cut to [maxLength] with "…" in place of its middle. */
internal fun trimMiddle(text: String, maxLength: Int): String {
  if (text.length <= maxLength) return text
  val suffixLength = maxLength / 2
  return text.take(maxLength - suffixLength - 1) + "…" + text.takeLast(suffixLength)
}
