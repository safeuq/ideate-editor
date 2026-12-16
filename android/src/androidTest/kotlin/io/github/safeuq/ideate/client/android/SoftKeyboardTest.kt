package io.github.safeuq.ideate.client.android

import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.safeuq.ideate.client.ui.EditorTextTarget
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The soft keyboard over a focused editor ([editorTextInput]), on an emulator. The emulator needs
 * `adb shell settings put secure show_ime_with_hard_keyboard 1`, or no soft keyboard shows.
 */
@RunWith(AndroidJUnit4::class)
class SoftKeyboardTest {
  @get:Rule val compose = createComposeRule()

  private lateinit var view: View

  private object NoText : EditorTextTarget {
    override fun type(character: Char) = Unit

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

  private fun keyboardShown() = view.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true

  private fun waitForKeyboard(shown: Boolean, step: String) =
    try {
      compose.waitUntil(5_000) { keyboardShown() == shown }
    } catch (timeout: Throwable) {
      throw AssertionError("keyboard ${if (shown) "not shown" else "still shown"} $step", timeout)
    }

  /** A focused editor whose keyboard is hidden by [keyCode], then tapped. */
  private fun tapBringsKeyboardBackAfter(keyCode: Int) {
    compose.setContent {
      view = LocalView.current
      val focus = remember { FocusRequester() }
      Box(
        Modifier.fillMaxSize()
          .testTag("editor")
          .focusRequester(focus)
          .then(editorTextInput(NoText))
          .focusable(),
      )
      LaunchedEffect(Unit) { focus.requestFocus() }
    }
    waitForKeyboard(shown = true, "when the editor got focus")
    InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(keyCode)
    if (keyCode == KeyEvent.KEYCODE_ESCAPE) {
      // Gboard (Samsung S24+) stays shown on Escape; AOSP's keyboard hides (issue 446).
      val hidden = runCatching { compose.waitUntil(5_000) { !keyboardShown() } }.isSuccess
      val keyboard =
        Settings.Secure.getString(
          view.context.contentResolver,
          Settings.Secure.DEFAULT_INPUT_METHOD,
        )
      assumeTrue(
        "needs a soft keyboard that hides on Escape (AOSP); $keyboard stays shown (issue 446)",
        hidden,
      )
    }
    waitForKeyboard(shown = false, "after ${KeyEvent.keyCodeToString(keyCode)}")
    compose.onNodeWithTag("editor").performClick()
    waitForKeyboard(shown = true, "after tapping the editor")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/45
   *
   * Tapping the editor brings the soft keyboard back after Back hid it.
   */
  @Test fun tapAfterBack() = tapBringsKeyboardBackAfter(KeyEvent.KEYCODE_BACK)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/46
   *
   * Tapping the editor brings the soft keyboard back after the hardware Escape key hid it.
   */
  @Test fun tapAfterEscape() = tapBringsKeyboardBackAfter(KeyEvent.KEYCODE_ESCAPE)
}
