package io.github.safeuq.ideate.client.android

import android.view.View
import android.view.WindowManager.LayoutParams
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.LocalPopupKeepsKeyboard
import io.github.safeuq.ideate.client.ui.component.LayerPopup
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PopupKeepsKeyboardTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1063
   *
   * Android leaves the soft keyboard as it is when Search Everywhere's window takes the focus.
   */
  @Test
  fun aPopupWithATextFieldLeavesTheKeyboardAsItIs() {
    var popup: View? = null
    val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    activity.setContent {
      CompositionLocalProvider(LocalPopupKeepsKeyboard provides { PopupKeepsKeyboard() }) {
        LayerPopup(PopupPlacement(IntOffset.Zero, 0), {}, docks = true) {
          popup = LocalView.current.rootView
          Box(Modifier.height(48.dp))
        }
      }
    }
    idleUntil { popup != null }
    val parameters = checkNotNull(popup).layoutParams as LayoutParams
    assertEquals(
      LayoutParams.SOFT_INPUT_STATE_UNCHANGED,
      parameters.softInputMode and LayoutParams.SOFT_INPUT_MASK_STATE,
    )
  }
}
