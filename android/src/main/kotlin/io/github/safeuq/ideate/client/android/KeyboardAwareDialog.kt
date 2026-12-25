package io.github.safeuq.ideate.client.android

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.safeuq.ideate.client.ui.LocalDialog
import io.github.safeuq.ideate.client.ui.theme.ZoomedLayer

/**
 * [LocalDialog] on Android: a dialog in what the system bars and the soft keyboard leave free. By
 * default a dialog's window is moved over the keyboard but keeps its height, so its buttons are
 * covered, and it isn't told the keyboard's height. `decorFitsSystemWindows = false` makes the
 * window cover the screen and report it ([appInsets]). Example: Settings, 807 dp high on a phone,
 * has about 480 with the keyboard open, and its buttons stay above it.
 *
 * As the window covers the screen, a tap beside the content is one inside the window: it is handled
 * here instead.
 */
@Composable
internal fun KeyboardAwareDialog(
  onDismiss: () -> Unit,
  properties: DialogProperties,
  content: @Composable () -> Unit,
) {
  Dialog(
    onDismiss,
    DialogProperties(
      dismissOnBackPress = properties.dismissOnBackPress,
      dismissOnClickOutside = false,
      usePlatformDefaultWidth = properties.usePlatformDefaultWidth,
      decorFitsSystemWindows = false,
    ),
  ) {
    var contentBounds by remember { mutableStateOf(Rect.Zero) }
    val dismiss by rememberUpdatedState(onDismiss)
    Box(
      Modifier.fillMaxSize()
        .pointerInput(properties.dismissOnClickOutside) {
          if (!properties.dismissOnClickOutside) return@pointerInput
          // Nothing is consumed: the content under the finger sees every event as before.
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            // Asked now: a press that closes a popup makes the content small again (issue 583).
            val beside = down.position !in contentBounds
            if (waitForUpOrCancellation() != null && beside) dismiss()
          }
        }
        .windowInsetsPadding(appInsets()),
      contentAlignment = Alignment.Center,
    ) {
      Box(Modifier.onGloballyPositioned { contentBounds = it.boundsInRoot() }) {
        ZoomedLayer(content)
      }
    }
  }
}
