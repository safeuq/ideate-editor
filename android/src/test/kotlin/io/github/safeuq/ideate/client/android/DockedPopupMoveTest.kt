package io.github.safeuq.ideate.client.android

import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.LocalPopupMovesAtOnce
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import kotlin.test.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DockedPopupMoveTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/974
   *
   * Android doesn't slide a docked list over the soft keyboard when the list gets higher.
   */
  @Test
  fun aDockedPopupIsAtItsNewPlaceAtOnce() {
    var popup: View? = null
    val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    activity.setContent {
      CompositionLocalProvider(LocalPopupMovesAtOnce provides { PopupMovesAtOnce() }) {
        AppPopup(PopupPlacement(IntOffset.Zero, 0), {}, focusable = false, docks = true) {
          popup = LocalView.current.rootView
          Box(Modifier.height(48.dp))
        }
      }
    }
    fun parameters() = checkNotNull(popup).layoutParams as WindowManager.LayoutParams
    idleUntil { popup != null && parameters().y > 0 }
    assertFalse(parameters().canPlayMoveAnimation())
  }
}
