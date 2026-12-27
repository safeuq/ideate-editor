package io.github.safeuq.ideate.client.android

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

@RunWith(RobolectricTestRunner::class)
class KeyboardOverListTest {
  private open class Letters : EditorTextTarget {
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

  private class ListLetters : Letters()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/931
   *
   * A list over the editor takes the keyboard: the word begun in the code isn't changed from the
   * list, the keyboard starts anew and then writes into the list.
   */
  @Test
  fun aListOverTheEditorStartsTheKeyboardAnew() {
    val editor = Letters()
    val list = ListLetters()
    var isListOpen by mutableStateOf(false)
    var isListShown = false
    var focused = false
    val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    activity.setContent {
      val requester = remember { FocusRequester() }
      val isOpen = isListOpen
      SideEffect { isListShown = isOpen }
      Box(
        Modifier.fillMaxSize()
          .focusRequester(requester)
          .onFocusChanged { focused = it.isFocused }
          .then(editorTextInput(if (isOpen) list else editor))
          .focusable(),
      )
      LaunchedEffect(Unit) { requester.requestFocus() }
    }
    idleUntil { focused }
    val content = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup
    fun connect() = checkNotNull(content.getChildAt(0).onCreateInputConnection(EditorInfo()))
    val begun = connect()
    begun.commitText("h", 1)
    isListOpen = true
    idleUntil { isListShown }
    begun.commitText("x", 1)
    assertEquals("h" to "", editor.typed to list.typed)
    connect().commitText("y", 1)
    assertEquals("h" to "y", editor.typed to list.typed)
  }
}
