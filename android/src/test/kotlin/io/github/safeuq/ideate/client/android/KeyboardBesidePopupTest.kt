package io.github.safeuq.ideate.client.android

import android.os.SystemClock
import android.view.MotionEvent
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
import io.github.safeuq.ideate.client.ui.LocalKeyboardIsNotOutside
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class KeyboardBesidePopupTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/931
   *
   * A key of the soft keyboard doesn't close the usages; a press on the code does.
   */
  @Test
  fun aKeyOfTheSoftKeyboardIsNoPressOutside() {
    var dismissed = 0
    var popup: View? = null
    val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    activity.setContent {
      CompositionLocalProvider(LocalKeyboardIsNotOutside provides { KeyboardIsNotOutside() }) {
        AppPopup(PopupPlacement(IntOffset.Zero, 0), { dismissed++ }, focusable = false) {
          popup = LocalView.current.rootView
          Box(Modifier.size(100.dp))
        }
      }
    }
    idleUntil { popup != null }
    fun pressOutside(x: Float, y: Float) {
      val now = SystemClock.uptimeMillis()
      val press = MotionEvent.obtain(now, now, MotionEvent.ACTION_OUTSIDE, x, y, 0)
      checkNotNull(popup).dispatchTouchEvent(press)
      press.recycle()
    }
    // Android tells nothing of the place of a press in another app's window.
    pressOutside(0f, 0f)
    assertEquals(0, dismissed)
    pressOutside(150f, 300f)
    assertEquals(1, dismissed)
  }
}
