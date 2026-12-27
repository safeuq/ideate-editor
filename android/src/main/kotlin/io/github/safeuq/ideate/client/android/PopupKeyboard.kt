package io.github.safeuq.ideate.client.android

import android.app.Activity
import android.graphics.Insets
import android.view.View
import android.view.WindowInsets.Type
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo

/**
 * Tells [activity]'s window about the soft keyboard while a popup over it has the focus. In desktop
 * mode Android tells only the window with the focus, and a popup is a window of its own; in full
 * screen it tells every window, and nothing changes here.
 */
internal class PopupKeyboard(private val activity: Activity) {
  private val content: View = activity.findViewById(android.R.id.content)
  /** The popup the keyboard is open for. */
  private var owner: Any? = null
  private var height = 0

  /** The keyboard covers [covered] px of the activity's window while [popup] has the focus. */
  fun open(popup: Any, covered: Int) {
    owner = popup
    show(covered)
  }

  fun close(popup: Any) {
    if (owner !== popup) return
    owner = null
    show(0)
  }

  private fun show(covered: Int) {
    if (covered == height) return
    height = covered
    content.setOnApplyWindowInsetsListener(
      if (covered == 0) null
      else
        View.OnApplyWindowInsetsListener { view, insets ->
          view.onApplyWindowInsets(
            if (insets.isVisible(Type.ime())) insets
            else
              android.view.WindowInsets.Builder(insets)
                .setInsets(Type.ime(), Insets.of(0, 0, 0, covered))
                .setVisible(Type.ime(), true)
                .build(),
          )
        },
    )
    content.requestApplyInsets()
  }

  /** To be composed in a popup that takes the focus. */
  @OptIn(ExperimentalLayoutApi::class)
  @Composable
  fun Follow() {
    val popup = remember { Any() }
    val isOpen = WindowInsets.isImeVisible && LocalWindowInfo.current.isWindowFocused
    // Read only to run again at another height of the keyboard: this is what it covers of the
    // popup.
    WindowInsets.ime.getBottom(LocalDensity.current)
    SideEffect {
      if (isOpen) open(popup, coveredByKeyboard()) else close(popup)
    }
    DisposableEffect(Unit) { onDispose { close(popup) } }
  }

  /** px of the activity's window; 0 for a window above the keyboard. */
  private fun coveredByKeyboard() =
    activity.windowManager.currentWindowMetrics.windowInsets.getInsets(Type.ime()).bottom
}
