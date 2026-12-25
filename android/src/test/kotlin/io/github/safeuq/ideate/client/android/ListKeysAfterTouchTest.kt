package io.github.safeuq.ideate.client.android

import android.os.Looper
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.test.platform.app.InstrumentationRegistry
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class ListKeysAfterTouchTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/855
   *
   * A list that a finger opened takes the keys of a hardware keyboard.
   */
  @Test
  fun aListOpenedByTouchTakesTheKeys() {
    InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
    val list = PopupList(listOf(PopupRow(null, "100%"), PopupRow(null, "110%")), listPopup = true)
    var inputMode: InputMode? = null
    val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    activity.setContent {
      inputMode = LocalInputModeManager.current.inputMode
      ClientListPopupView(list, onChoose = {}, onCancel = {})
    }
    idleUntil { inputMode != null }
    assertEquals(InputMode.Touch, inputMode)
    // The focus comes a moment later; the key itself would end the touch mode.
    idleUntil { activity.window.decorView.findFocus() != null }
    for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
      activity.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_DPAD_DOWN))
      shadowOf(Looper.getMainLooper()).idle()
    }
    assertEquals(1, list.selected)
  }
}
