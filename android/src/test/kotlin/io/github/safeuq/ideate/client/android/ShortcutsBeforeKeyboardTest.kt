package io.github.safeuq.ideate.client.android

import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onKeyEvent
import io.github.safeuq.ideate.client.ui.EditorTextTarget
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class ShortcutsBeforeKeyboardTest {
  private val written = mutableListOf<String>()
  private var before = ""

  private val target =
    object : EditorTextTarget {
      override fun type(character: Char) {
        written += "$character"
      }

      override fun enter() = Unit

      override fun backspace() {
        written += "<"
      }

      override fun delete() = Unit

      override fun paste(text: String) {
        written += text
      }

      override fun pasteClipboard() = Unit

      override fun copy() = Unit

      override fun cut() = Unit

      override fun selectAll() = Unit

      override fun textBeforeCaret(count: Int) = before

      override fun textAfterCaret(count: Int) = ""

      override fun selectedText() = ""
    }

  private fun key(code: Int, meta: Int, action: Int = KeyEvent.ACTION_DOWN) =
    KeyEvent(0, 0, action, code, 0, meta)

  private fun idle() = shadowOf(Looper.getMainLooper()).idle()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/783
   *
   * Gboard kept Ctrl+Z and wrote old text into the file. Android asks the views before the keyboard
   * app (`dispatchKeyEventPreIme`): true there means the keyboard app never sees the key.
   */
  @Test
  fun aShortcutReachesTheEditorWithoutTheKeyboardApp() {
    val seen = mutableListOf<Int>()
    var focused = false
    val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    activity.setContent {
      val requester = remember { FocusRequester() }
      Box(
        Modifier.fillMaxSize()
          .onKeyEvent { seen.add(it.nativeKeyEvent.keyCode) }
          .focusRequester(requester)
          .onFocusChanged { focused = it.isFocused }
          .then(editorTextInput(target))
          .focusable(),
      )
      LaunchedEffect(Unit) { requester.requestFocus() }
    }
    idleUntil { focused }
    val view = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
    fun beforeKeyboard(code: Int, meta: Int) =
      (view as ViewGroup).getChildAt(0).dispatchKeyEventPreIme(key(code, meta))

    assertTrue(beforeKeyboard(KeyEvent.KEYCODE_Z, CTRL))
    assertEquals(listOf(KeyEvent.KEYCODE_Z), seen)
    assertFalse(beforeKeyboard(KeyEvent.KEYCODE_Z, 0))
    assertFalse(beforeKeyboard(KeyEvent.KEYCODE_SPACE, CTRL))
    assertEquals(listOf(KeyEvent.KEYCODE_Z), seen)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/783 */
  @Test
  fun keysThatTypeStayWithTheKeyboardApp() {
    val altGr = KeyEvent.META_ALT_ON or KeyEvent.META_ALT_RIGHT_ON
    assertTrue(isShortcut(KeyEvent.KEYCODE_S, KeyEvent.META_META_ON, 0))
    assertTrue(isShortcut(KeyEvent.KEYCODE_F7, KeyEvent.META_ALT_ON, 0))
    // AltGr+E, a dead key and a letter typed with Alt, Ctrl itself, Shift+Z.
    assertFalse(isShortcut(KeyEvent.KEYCODE_E, altGr, '\u20ac'.code))
    assertFalse(isShortcut(KeyEvent.KEYCODE_E, altGr, 0))
    assertFalse(isShortcut(KeyEvent.KEYCODE_E, KeyEvent.META_ALT_ON, 0x80000000.toInt() or 0xb4))
    assertFalse(isShortcut(KeyEvent.KEYCODE_CTRL_LEFT, CTRL, 0))
    assertFalse(isShortcut(KeyEvent.KEYCODE_Z, KeyEvent.META_SHIFT_ON, 'Z'.code))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/783
   *
   * The calls Gboard made for its own undo on the tablet: nothing of them is written.
   */
  @Test
  fun theKeyboardsOwnUndoWritesNothing() {
    val connection = EditorInputConnection(View(newActivity())) { target }
    connection.commitText("n", 1)
    connection.commitText("a", 1)
    connection.finishComposingText()
    connection.setSelection(247, 247)
    connection.commitText("ri", 1)
    connection.setComposingText("Supplier", 1)
    connection.deleteSurroundingText(2, 0)
    assertEquals(listOf("n", "a"), written)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/783
   *
   * The caret went elsewhere while a word was composed: changing the word would delete letters
   * there.
   */
  @Test
  fun aWordLeftBehindIsNoticed() {
    val connection = EditorInputConnection(View(newActivity())) { target }
    connection.setComposingText("hel", 1)
    before = "say hel"
    assertFalse(connection.isMoved)
    before = "import java"
    assertTrue(connection.isMoved)
    // A shell can't be read.
    before = ""
    assertFalse(connection.isMoved)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/784 */
  @Test
  fun anEscapeNobodyTakesLeavesTheFocus() {
    var focused = false
    val activity = newActivity()
    activity.setContent {
      val requester = remember { FocusRequester() }
      Box(Modifier.backKeyToActivity().focusable()) {
        Box(
          Modifier.fillMaxSize()
            .focusRequester(requester)
            .onFocusChanged { focused = it.isFocused }
            .focusable(),
        )
      }
      LaunchedEffect(Unit) { requester.requestFocus() }
    }
    idleUntil { focused }
    for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
      activity.dispatchKeyEvent(key(KeyEvent.KEYCODE_ESCAPE, 0, action))
    }
    idle()
    assertTrue(focused)
  }

  private fun newActivity() = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()

  private companion object {
    const val CTRL = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
  }
}
