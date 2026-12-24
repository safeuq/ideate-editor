package io.github.safeuq.ideate.client.android

import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent as AndroidKeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.key.SoftKeyboardInterceptionModifierNode
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputModifierNode
import androidx.compose.ui.platform.establishTextInputSession
import androidx.compose.ui.unit.IntSize
import io.github.safeuq.ideate.client.ui.EditorTextTarget
import io.github.safeuq.ideate.client.ui.KeyboardText
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Opens the soft keyboard while the editor has focus and connects it to [target] (docs/edit-
 * protocol.md, "Pasting from the Android soft keyboard"). The editor asks for multi-line text
 * without suggestions, so keyboards show their clipboard bar and paste button; what they commit
 * goes through [KeyboardText] (one `type()` per character, longer text pasted). Keys the keyboard
 * sends as key events (Enter, Delete, arrows) still reach the editor's key handler.
 */
fun editorTextInput(target: EditorTextTarget): Modifier =
  Modifier.then(EditorTextInputElement(target))

/** Also true for a floating keyboard that takes no room from the window. */
internal fun View.isSoftKeyboardOpen() =
  rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true

private const val MOVED_WAIT_MS = 200L

/** Longer than Gboard needs for a letter on a tablet (up to 0.3 s, issue 795). */
private const val LETTER_WAIT_MS = 1000L

/** Long enough for a slow device to show a composed letter: a restart then would drop the next. */
private const val REFUSED_WAIT_MS = 1000L

private class EditorTextInputElement(private val target: EditorTextTarget) :
  ModifierNodeElement<EditorTextInputNode>() {
  override fun create() = EditorTextInputNode(target)

  override fun update(node: EditorTextInputNode) {
    node.target = target
  }

  // A new target every recomposition is fine: update() hands it to the same node.
  override fun hashCode() = 0

  override fun equals(other: Any?) = other is EditorTextInputElement
}

private class EditorTextInputNode(var target: EditorTextTarget) :
  Modifier.Node(),
  FocusEventModifierNode,
  PlatformTextInputModifierNode,
  PointerInputModifierNode,
  SoftKeyboardInterceptionModifierNode,
  KeyInputModifierNode,
  CompositionLocalConsumerModifierNode {
  private var session: Job? = null
  private var pressedAt: Offset? = null
  private var connection: EditorInputConnection? = null

  /** The caret left the word the keyboard still composes (a tap, a key, Undo): it starts anew. */
  private suspend fun restartWhenMoved() {
    snapshotFlow { target.textBeforeCaret(KeyboardText.RESUME_LOOK_BACK) }
      .collectLatest {
        delay(MOVED_WAIT_MS) // a typed letter shows in the text a moment after the keyboard's call
        connection?.takeIf { it.isMoved }?.restartInput()
      }
  }

  override fun onFocusEvent(focusState: FocusState) {
    if (focusState.isFocused == (session != null)) return
    session?.cancel()
    session = null
    connection = null
    if (focusState.isFocused) startSession()
  }

  /**
   * A tap on the focused editor brings the keyboard back after Back hid it: focus doesn't change
   * then, so [onFocusEvent] doesn't run (user report). A new input session shows the keyboard.
   */
  override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
    if (pass != PointerEventPass.Main || session == null) return
    val change = pointerEvent.changes.firstOrNull() ?: return
    when (pointerEvent.type) {
      PointerEventType.Press -> {
        pressedAt = change.position
        connection?.forgetLetters()
      }
      PointerEventType.Release -> {
        val start = pressedAt ?: return
        pressedAt = null
        val tapped =
          (change.position - start).getDistance() < currentValueOf(LocalViewConfiguration).touchSlop
        if (tapped && !currentValueOf(LocalView).isSoftKeyboardOpen()) {
          session?.cancel()
          startSession()
        }
      }
    }
  }

  override fun onPreInterceptKeyBeforeSoftKeyboard(event: KeyEvent) = false

  /**
   * A hardware shortcut goes to the window's views without the keyboard app, which gets every key
   * first and may keep it: Gboard takes Ctrl+Z for its own undo and writes its older idea of the
   * text into the file (issue 783). Asked on the way up, after the gesture keys saw it.
   */
  override fun onInterceptKeyBeforeSoftKeyboard(event: KeyEvent): Boolean {
    val key = event.nativeKeyEvent
    if (!isShortcut(key.keyCode, key.metaState, key.unicodeChar)) {
      // Not Ctrl+Space, which types nothing.
      val types = key.unicodeChar > 0 && !key.isCtrlPressed
      if (types && key.action == AndroidKeyEvent.ACTION_DOWN) connection?.letterPressed()
      return false
    }
    // The whole window, so that a key no view takes still reaches the activity.
    currentValueOf(LocalView).rootView.dispatchKeyEvent(key)
    return true
  }

  /** A letter the keyboard app didn't keep: it reaches the views as a key. */
  override fun onPreKeyEvent(event: KeyEvent): Boolean {
    val key = event.nativeKeyEvent
    if (key.action == AndroidKeyEvent.ACTION_DOWN && key.unicodeChar > 0) {
      connection?.lettersArrived(1)
    }
    return false
  }

  override fun onKeyEvent(event: KeyEvent) = false

  override fun onCancelPointerInput() {
    pressedAt = null
  }

  private fun startSession() {
    session = coroutineScope.launch {
      launch { restartWhenMoved() }
      establishTextInputSession {
        val inputView = view
        startInputMethod(
          object : PlatformTextInputMethodRequest {
            override fun createInputConnection(outAttributes: EditorInfo): InputConnection {
              outAttributes.inputType =
                InputType.TYPE_CLASS_TEXT or
                  InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                  InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
              outAttributes.imeOptions =
                EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI
              return EditorInputConnection(inputView) { target }.also { connection = it }
            }
          },
        )
      }
    }
  }
}

/**
 * True for a key with Ctrl, Alt or Meta that types nothing. The keyboard app keeps getting AltGr
 * and dead keys ([character] is what the key types, 0 for nothing), the modifiers themselves, and
 * Space, with which keyboards change their language (Ctrl+Space in Gboard).
 */
internal fun isShortcut(keyCode: Int, metaState: Int, character: Int): Boolean =
  when {
    AndroidKeyEvent.isModifierKey(keyCode) || keyCode == AndroidKeyEvent.KEYCODE_SPACE -> false
    metaState and AndroidKeyEvent.META_ALT_RIGHT_ON != 0 -> false
    metaState and (AndroidKeyEvent.META_CTRL_ON or AndroidKeyEvent.META_META_ON) != 0 -> true
    else -> metaState and AndroidKeyEvent.META_ALT_ON != 0 && character == 0
  }

/**
 * The keyboard's calls, mapped onto the editor. `fullEditor = false`: the base class keeps no copy
 * of the text; the text around the caret comes from the editor's document.
 *
 * The keyboard isn't told where the caret is, so a place it names ([setSelection],
 * [setComposingRegion]) is one from its own, maybe old, copy of the text. From then on this
 * connection writes nothing, and [restartInput] gives the keyboard a new one with the text as it is
 * now.
 */
internal class EditorInputConnection(
  private val view: View,
  private val target: () -> EditorTextTarget,
) : BaseInputConnection(view, false) {
  private val keyboardText = KeyboardText(target)
  private var isOld = false

  /** Letters of a hardware keyboard that the keyboard app got and hasn't handed over yet. */
  private var lettersWaiting = 0
  private var letterPressedAt = 0L

  /**
   * A letter refused in a deleted line of a Unified diff or a read-only file changes no text, so
   * [EditorTextInputNode.restartWhenMoved] doesn't hear of it.
   */
  private val restartWhenRefused = Runnable { if (isMoved) restartInput() }

  private var letterAt = 0L

  /**
   * Not right after a letter, which the text may not show yet; [restartWhenRefused] looks later.
   */
  val isMoved
    get() = SystemClock.uptimeMillis() - letterAt >= MOVED_WAIT_MS && keyboardText.isMoved

  fun letterPressed() {
    val now = SystemClock.uptimeMillis()
    // An older one won't come any more (a language that composes, for example).
    if (now - letterPressedAt >= LETTER_WAIT_MS) forgetLetters()
    lettersWaiting++
    letterPressedAt = now
  }

  /** Counted twice is harmless: a Backspace then deletes, as without the count. */
  fun lettersArrived(count: Int) {
    lettersWaiting = maxOf(0, lettersWaiting - count)
  }

  fun forgetLetters() {
    lettersWaiting = 0
  }

  /**
   * A Backspace for a letter Gboard still has: it takes the letter back itself and sends the key on
   * as well, before the letters left. The key would delete what was in the file (issue 795).
   */
  override fun sendKeyEvent(event: AndroidKeyEvent): Boolean {
    if (event.action == AndroidKeyEvent.ACTION_DOWN) {
      if (event.keyCode == AndroidKeyEvent.KEYCODE_DEL && lettersWaiting > 0) {
        val isWaiting = SystemClock.uptimeMillis() - letterPressedAt < LETTER_WAIT_MS
        lettersArrived(1)
        if (isWaiting) return true
      } else if (event.unicodeChar > 0) lettersArrived(1)
    }
    return super.sendKeyEvent(event)
  }

  fun restartInput() {
    if (isOld) return
    isOld = true
    forgetLetters()
    // Posted: not from inside one of the keyboard's calls.
    view.post {
      view.context.getSystemService(InputMethodManager::class.java)?.restartInput(view)
    }
  }

  override fun setSelection(start: Int, end: Int): Boolean {
    restartInput()
    return true
  }

  override fun setComposingRegion(start: Int, end: Int): Boolean {
    restartInput()
    return true
  }

  override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
    lettersArrived(text.length)
    if (isOld) return false
    keyboardText.commit(text.toString())
    checkForRefusal()
    return true
  }

  override fun setComposingText(text: CharSequence, newCursorPosition: Int): Boolean {
    forgetLetters()
    if (isOld) return false
    keyboardText.setComposing(text.toString())
    checkForRefusal()
    return true
  }

  private fun checkForRefusal() {
    letterAt = SystemClock.uptimeMillis()
    view.removeCallbacks(restartWhenRefused)
    view.postDelayed(restartWhenRefused, REFUSED_WAIT_MS)
  }

  override fun finishComposingText(): Boolean {
    keyboardText.finishComposing()
    return true
  }

  override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
    if (isOld) return false
    keyboardText.deleteBefore(beforeLength)
    checkForRefusal()
    repeat(afterLength) { target().delete() }
    return true
  }

  /**
   * The keyboard's Paste, Copy, Cut, Select all, Undo and Redo buttons (Gboard's Text Editing
   * panel).
   */
  override fun performContextMenuAction(id: Int): Boolean =
    when (id) {
      android.R.id.paste -> {
        target().pasteClipboard()
        true
      }
      android.R.id.copy -> {
        target().copy()
        true
      }
      android.R.id.cut -> {
        target().cut()
        true
      }
      android.R.id.selectAll -> {
        target().selectAll()
        true
      }
      android.R.id.undo -> {
        target().undo()
        true
      }
      android.R.id.redo -> {
        target().redo()
        true
      }
      else -> false
    }

  override fun getTextBeforeCursor(length: Int, flags: Int): CharSequence =
    target().textBeforeCaret(length)

  override fun getTextAfterCursor(length: Int, flags: Int): CharSequence =
    target().textAfterCaret(length)

  override fun getSelectedText(flags: Int): CharSequence? = target().selectedText().ifEmpty { null }
}
