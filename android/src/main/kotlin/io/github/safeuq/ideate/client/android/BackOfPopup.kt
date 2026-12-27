package io.github.safeuq.ideate.client.android

import android.view.WindowInsets.Type
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView

/**
 * [LocalBackOfPopup][io.github.safeuq.ideate.client.ui.LocalBackOfPopup] on Android: over the
 * callback Compose's `Popup` gives the same window, which closes the popup. At one priority the
 * callback added last is called. It also comes before the soft keyboard's own callback, so Back
 * closes the keyboard here, as it does in the main window.
 */
@Composable
internal fun BackOfPopup(onBack: () -> Unit) {
  val view = LocalView.current
  val latest by rememberUpdatedState(onBack)
  DisposableEffect(view) {
    val dispatcher = view.findOnBackInvokedDispatcher()
    val callback = OnBackInvokedCallback {
      if (view.rootWindowInsets?.isVisible(Type.ime()) == true)
        view.windowInsetsController?.hide(Type.ime())
      else latest()
    }
    dispatcher?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback)
    onDispose { dispatcher?.unregisterOnBackInvokedCallback(callback) }
  }
}
