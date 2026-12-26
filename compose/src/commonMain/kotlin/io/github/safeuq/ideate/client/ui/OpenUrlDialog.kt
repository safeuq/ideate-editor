package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.TrustedDomains
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.MessageDialog
import io.github.safeuq.ideate.client.ui.dialog.MessageKind

/**
 * Opens the first of [urls], the pages the backend asked for: at once when its host is one of
 * [TrustedDomains], else after [OpenUrlDialog]. [onAnswered] takes it off the list; [onNotOpened]
 * gets it when nothing on the device opens such a URL.
 */
@Composable
internal fun UrlsToOpen(
  urls: List<String>,
  onAnswered: () -> Unit,
  onNotOpened: (String) -> Unit,
) {
  val url = urls.firstOrNull() ?: return
  val uriHandler = LocalUriHandler.current
  fun open() {
    onAnswered()
    runCatching { uriHandler.openUri(url) }.onFailure { onNotOpened(url) }
  }
  // A key for each question, so that a tick for one page never shows in the next one's.
  key(urls) {
    // Decided once: the answer to this question must not open the page a second time.
    if (remember { TrustedDomains.isTrusted(url) }) LaunchedEffect(Unit) { open() }
    else
      OpenUrlDialog(
        url,
        onOpen = { doNotAsk ->
          if (doNotAsk) TrustedDomains.hostOf(url)?.let(TrustedDomains::trust)
          open()
        },
        onClose = onAnswered,
      )
  }
}

/**
 * The question before [url], which the backend asked for, opens in this device's browser, as
 * JetBrains Client's `UnattendedHostSession.doShowUrlConfirmation`. E.g. a click on
 * `https://www.jetbrains.com/` in the Run window. On a Mac Cancel has the focus, so Enter cancels
 * (`AlertDialog.getPreferredFocusedComponent`: the button that isn't the default).
 *
 * "Do not ask for 'www.jetbrains.com'" gives [onOpen] true, and only with Open, as there. A [url]
 * without a host to trust ([TrustedDomains.hostOf]) has no such box.
 */
@Composable
internal fun OpenUrlDialog(url: String, onOpen: (doNotAsk: Boolean) -> Unit, onClose: () -> Unit) {
  val host = remember(url) { TrustedDomains.hostOf(url) }
  var doNotAsk by remember(url) { mutableStateOf(false) }
  val open = DialogAction(IdeateBundle.message("dialog.open")) { onOpen(doNotAsk) }
  val cancel =
    DialogAction(IdeateBundle.message("dialog.cancel"), isCancel = true, onClick = onClose)
  MessageDialog(
    title = IdeateBundle.message("remote.dev.name"),
    message = IdeateBundle.message("dialog.message.remote.host.wants.to.open.following.url", url),
    kind = MessageKind.INFORMATION,
    actions = listOf(open, cancel),
    onCancel = onClose,
    focused = if (IS_MAC) cancel else open,
    doNotAsk = doNotAsk.takeIf { host != null },
    onDoNotAsk = { doNotAsk = it },
    doNotAskText =
      IdeateBundle.message(
        "dialog.message.remote.host.wants.to.open.following.url.do.not.ask",
        host.orEmpty(),
      ),
  )
}
