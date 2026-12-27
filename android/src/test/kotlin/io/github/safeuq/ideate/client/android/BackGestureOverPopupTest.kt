package io.github.safeuq.ideate.client.android

import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.LocalPopupProperties
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BackGestureOverPopupTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/965
   *
   * Android ignored a Back swipe that started over a popup as wide as the phone.
   */
  @Test
  fun aPopupLeavesTheEdgesToTheBackGesture() {
    var popup: View? = null
    val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    activity.setContent {
      CompositionLocalProvider(LocalPopupProperties provides ::withBackGesture) {
        AppPopup(PopupPlacement(IntOffset.Zero, 0), {}) {
          popup = LocalView.current.rootView
          Box(Modifier.size(100.dp))
        }
      }
    }
    idleUntil { popup?.let { it.width > 0 } == true }
    assertEquals(emptyList(), checkNotNull(popup).systemGestureExclusionRects)
  }
}
