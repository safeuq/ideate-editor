package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import io.github.safeuq.ideate.client.ui.keymap.KeyContext
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher

/** ClientScreen's root with its key handling, and the Switcher's content over it. */
@Composable
internal fun ScreenWithSwitcher(host: SwitcherHost) {
  val focus = remember { FocusRequester() }
  val keys =
    object : KeyContext {
      override val editableText = false

      override fun perform(actionId: String) = host.perform(actionId)

      override fun runOnBackend(actionIds: List<String>, answered: (enabled: Boolean) -> Boolean) =
        Unit
    }
  LaunchedEffect(host.model == null) { if (host.model == null) focus.requestFocus() }
  Box(Modifier.fillMaxSize()) {
    Box(
      Modifier.fillMaxSize()
        .onPreviewKeyEvent { event ->
          host.onRootKey(event) || KeymapDispatcher.performOwn(event, keys)
        }
        .focusRequester(focus)
        .focusable(),
    )
    host.model?.let { SwitcherContent(host, it) }
  }
}
