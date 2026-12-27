package io.github.safeuq.ideate.client.android

import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.EditorTextTarget
import java.time.Duration
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/956
 *
 * `abcdef`, Left, `X` on a busy tablet: the keyboard app gave the Left back before the `f`, so the
 * text became `abcdeXf`. The calls here are the ones Android and Gboard make.
 */
@RunWith(RobolectricTestRunner::class)
class KeyOrderTest {
  /** Text and keys in the order they reached the editor; keys of the other field end with `!`. */
  private val done = mutableListOf<String>()
  private val focus = List(2) { FocusRequester() }
  private var focused = -1
  private var time = 0L
  private lateinit var view: View
  private lateinit var keyboard: InputConnection

  private val target =
    object : EditorTextTarget {
      override fun type(character: Char) {
        done += "$character"
      }

      override fun enter() = Unit

      override fun backspace() = Unit

      override fun delete() = Unit

      override fun paste(text: String) {
        done += text
      }

      override fun pasteClipboard() = Unit

      override fun copy() = Unit

      override fun cut() = Unit

      override fun undo() = Unit

      override fun redo() = Unit

      override fun selectAll() = Unit

      override fun textBeforeCaret(count: Int) = ""

      override fun textAfterCaret(count: Int) = ""

      override fun selectedText() = ""
    }

  private fun showTwoFields() {
    val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    activity.setContent {
      Column {
        for (index in 0..1) Spacer(
          Modifier.fillMaxWidth()
            .height(50.dp)
            .onKeyEvent { event ->
              val key = event.nativeKeyEvent
              if (key.action == KeyEvent.ACTION_DOWN) {
                done += nameOf(key) + if (index == 1) "!" else ""
                // Find opens a field a moment later.
                if (key.keyCode == KeyEvent.KEYCODE_F && key.isCtrlPressed) view.post(::focusOther)
              }
              true
            }
            .focusRequester(focus[index])
            .onFocusChanged { if (it.isFocused) focused = index }
            .then(if (index == 0) editorTextInput(target) else Modifier)
            .focusable(),
        )
      }
    }
    val content = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
    view = (content as ViewGroup).getChildAt(0)
  }

  /** Each case starts in the first field with a new keyboard connection. */
  private fun start() {
    idle()
    focusOther()
    idleUntil { focused == 1 }
    focus[0].requestFocus()
    idleUntil { focused == 0 }
    var connection: InputConnection? = null
    idleUntil { view.onCreateInputConnection(EditorInfo()).also { connection = it } != null }
    keyboard = checkNotNull(connection)
    done.clear()
    time = SystemClock.uptimeMillis()
  }

  private fun nameOf(key: KeyEvent) =
    when (key.keyCode) {
      LEFT -> "Left"
      KeyEvent.KEYCODE_DPAD_DOWN -> "Down"
      KeyEvent.KEYCODE_ENTER -> "Enter"
      else -> {
        val letter = 'a' + (key.keyCode - KeyEvent.KEYCODE_A)
        if (key.isCtrlPressed) "Ctrl+${letter.uppercase()}" else "key $letter"
      }
    }

  private fun focusOther() {
    focus[1].requestFocus()
  }

  private fun idle(milliseconds: Long = 0) =
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds))

  private fun event(code: Int, meta: Int = 0): KeyEvent {
    time += 10
    return KeyEvent(time, time, KeyEvent.ACTION_DOWN, code, 0, meta)
  }

  /** The keyboard app gets the letters and keeps them for now. */
  private fun press(letters: String) {
    for (letter in letters) view.dispatchKeyEventPreIme(event(KeyEvent.KEYCODE_A + (letter - 'a')))
  }

  /** The keyboard app gets the key and gives it back at once. */
  private fun press(code: Int) {
    val key = event(code)
    if (!view.dispatchKeyEventPreIme(key)) view.rootView.dispatchKeyEvent(key)
  }

  private fun shortcut(code: Int) {
    view.dispatchKeyEventPreIme(event(code, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON))
  }

  private fun handOver(vararg texts: String) {
    for (text in texts) keyboard.commitText(text, 1)
  }

  private fun assertDone(vararg expected: String) {
    assertEquals(expected.toList(), done)
    done.clear()
  }

  /** On one screen: Compose hands out no second keyboard connection after Robolectric's reset. */
  @Test
  fun keysAndLettersKeepTheirOrder() {
    showTwoFields()
    val cases =
      listOf(
        ::anArrowWaitsForTheLettersPressedBeforeIt,
        ::withoutALetterOnItsWayNothingWaits,
        ::aShortcutAndEnterWaitToo,
        ::aKeyHeldDownLosesNoRepeat,
        ::aLetterTheKeyboardAppKeepsForGoodIsWaitedForOnce,
        ::aComposedWordAndALetterThatComesBackAreLettersToo,
        ::aTapComesAfterTheKeysBeforeIt,
        ::inAnotherFieldOnlyAShortcutStillRuns,
        ::keysAfterAShortcutGoToTheFieldItOpens,
      )
    for (case in cases) {
      start()
      try {
        case()
      } catch (failure: Throwable) {
        throw AssertionError(case.name, failure)
      }
    }
  }

  private fun anArrowWaitsForTheLettersPressedBeforeIt() {
    press("ef")
    press(LEFT)
    press("x")
    assertDone()
    handOver("e")
    assertDone("e")
    handOver("f", "x")
    assertDone("f", "Left", "x")
  }

  private fun withoutALetterOnItsWayNothingWaits() {
    press(LEFT)
    assertDone("Left")
    shortcut(KeyEvent.KEYCODE_D)
    assertDone("Ctrl+D")
    press("f")
    handOver("f")
    press(LEFT)
    shortcut(KeyEvent.KEYCODE_D)
    assertDone("f", "Left", "Ctrl+D")
  }

  private fun aShortcutAndEnterWaitToo() {
    press("abc")
    shortcut(KeyEvent.KEYCODE_V)
    press("d")
    press(KeyEvent.KEYCODE_ENTER)
    assertDone()
    handOver("a", "b", "c", "d")
    assertDone("a", "b", "c", "Ctrl+V", "d", "Enter")
  }

  private fun aKeyHeldDownLosesNoRepeat() {
    press("f")
    repeat(5) { press(LEFT) }
    handOver("f")
    assertDone("f", *Array(5) { "Left" })
  }

  private fun aLetterTheKeyboardAppKeepsForGoodIsWaitedForOnce() {
    press("kf")
    press(LEFT)
    handOver("f")
    assertDone("f", "Left")

    press("k")
    press(LEFT)
    press("x")
    handOver("x")
    assertDone("Left", "x")

    press("k")
    press(LEFT)
    idle(499)
    assertDone()
    idle(1)
    assertDone("Left")
    press(LEFT)
    assertDone("Left")
  }

  private fun aComposedWordAndALetterThatComesBackAreLettersToo() {
    press("ab")
    press(LEFT)
    keyboard.setComposingText("ab", 1)
    assertEquals("Left", done.last())
    keyboard.finishComposingText()
    done.clear()

    press("f")
    press(LEFT)
    view.rootView.dispatchKeyEvent(event(KeyEvent.KEYCODE_F))
    idle()
    assertDone("key f", "Left")
  }

  private fun aTapComesAfterTheKeysBeforeIt() {
    press("f")
    press(LEFT)
    val now = SystemClock.uptimeMillis()
    view.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 9f, 9f, 0))
    assertDone("Left")
  }

  private fun inAnotherFieldOnlyAShortcutStillRuns() {
    press("f")
    press(LEFT)
    shortcut(KeyEvent.KEYCODE_S)
    focusOther()
    idle(1000)
    assertDone("Ctrl+S!")
  }

  private fun keysAfterAShortcutGoToTheFieldItOpens() {
    press("f")
    shortcut(KeyEvent.KEYCODE_F)
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    handOver("f")
    idle(1000)
    assertDone("f", "Ctrl+F", "Down!")
  }

  private companion object {
    const val LEFT = KeyEvent.KEYCODE_DPAD_LEFT
  }
}
