package io.github.safeuq.ideate.client.android

import android.view.KeyEvent
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import io.github.safeuq.ideate.client.ui.EditorTextTarget
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

/** A letter still in the keyboard app when the user goes to another tab. */
@RunWith(RobolectricTestRunner::class)
class KeyboardOverTabsTest {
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
   * Bug: https://github.com/safeuq/ideate-editor/issues/918
   *
   * Both tabs are drawn by the same view, so the keyboard kept its connection and the letter went
   * into the other file. Two text fields of Android have a connection each.
   */
  @Test
  fun aLateLetterStaysOutOfTheOtherTabsFile() {
    val first = Letters("First.java")
    val second = Letters("Second.java")
    var isSecondOpen by mutableStateOf(false)
    var isSecondShown = false
    var focused = false
    val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    activity.setContent {
      val requester = remember { FocusRequester() }
      val isOpen = isSecondOpen
      SideEffect { isSecondShown = isOpen }
      Box(
        Modifier.fillMaxSize()
          .focusRequester(requester)
          .onFocusChanged { focused = it.isFocused }
          .then(editorTextInput(if (isOpen) second else first))
          .focusable(),
      )
      LaunchedEffect(Unit) { requester.requestFocus() }
    }
    idleUntil { focused }
    val content = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup
    val view = content.getChildAt(0)
    fun connect() = checkNotNull(view.onCreateInputConnection(EditorInfo()))
    val ofFirst = connect()
    ofFirst.commitText("h", 1)
    // A hardware key: without a change of tab this letter would still be taken (issue 918).
    view.dispatchKeyEventPreIme(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_X))
    isSecondOpen = true
    idleUntil { isSecondShown }
    ofFirst.commitText("x", 1)
    ofFirst.commitText("z", 1)
    assertEquals("h" to "", first.typed to second.typed)
    connect().commitText("y", 1)
    assertEquals("h" to "y", first.typed to second.typed)
  }
}
