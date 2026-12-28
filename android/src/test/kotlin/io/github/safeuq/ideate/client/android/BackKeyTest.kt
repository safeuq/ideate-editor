package io.github.safeuq.ideate.client.android

import android.os.Looper
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowChoreographer

@RunWith(RobolectricTestRunner::class)
class BackKeyTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/702
   *
   * A text field has the focus and the keyboard is closed already: one Back is one step back, not
   * first one that only takes the focus away.
   */
  @Test
  fun oneBackWithAFocusedFieldGoesBack() {
    var backs = 0
    var focused = false
    val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    activity.setContent {
      val requester = remember { FocusRequester() }
      Box(Modifier.backKeyToActivity()) {
        BackHandler { backs++ }
        // As the editor in its window, which can have the focus too.
        Box(Modifier.focusable()) {
          BasicTextField(
            "text",
            {},
            Modifier.focusRequester(requester).onFocusChanged { focused = it.isFocused },
          )
        }
      }
      LaunchedEffect(Unit) { requester.requestFocus() }
    }
    idleUntil { focused }
    for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
      activity.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_BACK))
      shadowOf(Looper.getMainLooper()).idle()
    }
    assertEquals(1, backs)
    assertTrue(focused)
  }
}

/**
 * One `idle()` isn't always enough for Compose to hand out the focus.
 *
 * Frames come every 16 ms, as on a screen. By default Robolectric gives the next one at once, and
 * an open popup asks for one after each: a popup's test took almost three minutes, now a few
 * seconds.
 */
internal fun idleUntil(condition: () -> Boolean) {
  ShadowChoreographer.setPaused(true)
  ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
  val looper = shadowOf(Looper.getMainLooper())
  repeat(200) {
    looper.idleFor(16, TimeUnit.MILLISECONDS)
    if (condition()) return
    Thread.sleep(5)
  }
  fail("not true after a while")
}
