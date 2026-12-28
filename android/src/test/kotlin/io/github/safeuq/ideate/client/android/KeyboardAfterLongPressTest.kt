package io.github.safeuq.ideate.client.android

import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.InterceptPlatformTextInput
import io.github.safeuq.ideate.client.ui.EditorTextTarget
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper

@OptIn(ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
class KeyboardAfterLongPressTest {
  private class Letters(override val file: String) : EditorTextTarget {
    var typed = ""

    override fun type(character: Char) {
      typed += character
    }

    override fun enter() = Unit

    override fun backspace() = Unit

    override fun delete() = Unit

    override fun paste(text: String) = Unit

    override fun pasteClipboard() = Unit

    override fun copy() = Unit

    override fun cut() = Unit

    override fun selectAll() = Unit

    override fun textBeforeCaret(count: Int) = ""

    override fun textAfterCaret(count: Int) = ""

    override fun selectedText() = ""
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1065
   *
   * Each new input session opens the soft keyboard: a tap starts one, a long press, which opens the
   * context menu, doesn't.
   */
  @Test
  fun onlyATapOpensTheKeyboard() {
    val target = Letters("Main.java")
    var sessions = 0
    val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    activity.setContent {
      val requester = remember { FocusRequester() }
      InterceptPlatformTextInput(
        { request, next ->
          sessions++
          next.startInputMethod(request)
        },
      ) {
        Box(
          Modifier.fillMaxSize()
            .focusRequester(requester)
            .then(editorTextInput(target))
            .focusable(),
        )
      }
      LaunchedEffect(Unit) { requester.requestFocus() }
    }
    idleUntil { sessions == 1 }
    val content = activity.findViewById<ViewGroup>(android.R.id.content)
    fun press(milliseconds: Long) {
      val start = SystemClock.uptimeMillis()
      for ((action, time) in
        listOf(MotionEvent.ACTION_DOWN to start, MotionEvent.ACTION_UP to start + milliseconds)) {
        val event = MotionEvent.obtain(start, time, action, 50f, 50f, 0)
        content.dispatchTouchEvent(event)
        event.recycle()
      }
    }
    press(1000)
    ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS)
    assertEquals(1, sessions, "after a long press")
    press(50)
    idleUntil { sessions > 1 }
    assertEquals(2, sessions)
  }
}
