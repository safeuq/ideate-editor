package io.github.safeuq.ideate.client.android

import android.content.res.Configuration
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent as AndroidKeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.TextAttribute
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.TextRange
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

/** A keyboard with letters is attached and not folded away. */
internal fun Configuration.hasHardwareKeyboard() =
  keyboard == Configuration.KEYBOARD_QWERTY &&
    hardKeyboardHidden != Configuration.HARDKEYBOARDHIDDEN_YES

/**
 * In a popup: it stays open when a press outside it is in another app's window, such as the soft
 * keyboard's. Android gives such a press no place on the screen.
 */
@Composable
internal fun KeyboardIsNotOutside() {
  val window = LocalView.current.parent as? View ?: return
  DisposableEffect(window) {
    window.setOnTouchListener { _, event ->
      event.actionMasked == MotionEvent.ACTION_OUTSIDE && event.rawX == 0f && event.rawY == 0f
    }
    onDispose { window.setOnTouchListener(null) }
  }
}

/** In a popup: Android doesn't animate its window when it moves. */
@Composable
internal fun PopupMovesAtOnce() {
  val window = LocalView.current.parent as? View ?: return
  DisposableEffect(window) {
    // Compose changes and passes on this one object at each move.
    val parameters = window.layoutParams as WindowManager.LayoutParams
    parameters.setCanPlayMoveAnimation(false)
    onDispose { parameters.setCanPlayMoveAnimation(true) }
  }
}

/**
 * In a popup with a text field that has the focus from the start: an open soft keyboard stays.
 * Android closes it for a new window with the focus, and the field would open it again.
 */
@Composable
internal fun PopupKeepsKeyboard() {
  val view = LocalView.current
  val window = view.parent as? View ?: return
  DisposableEffect(window) {
    val parameters = window.layoutParams as WindowManager.LayoutParams
    parameters.softInputMode =
      parameters.softInputMode and
        WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE.inv() or
        WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED
    // Now, before the window gets the focus. Compose passes the same object on later.
    view.context.getSystemService(WindowManager::class.java).updateViewLayout(window, parameters)
    onDispose {}
  }
}

private const val MOVED_WAIT_MS = 200L

/** Longer than Gboard needs from naming a word to its suggestion (2 ms on a tablet, issue 912). */
private const val SUGGESTION_WAIT_MS = 200L

/** Longer than Gboard needs from emptying a selection to its letter (0.03 to 0.1 s, issue 896). */
private const val REPLACE_WAIT_MS = 200L

/** Long enough for a slow device to show a composed letter: a restart then would drop the next. */
private const val REFUSED_WAIT_MS = 1000L

private class EditorTextInputElement(private val target: EditorTextTarget) :
  ModifierNodeElement<EditorTextInputNode>() {
  override fun create() = EditorTextInputNode(target)

  override fun update(node: EditorTextInputNode) {
    // A list opened over the editor or closed: the keyboard's word is in the other text.
    val isOther = node.target.javaClass != target.javaClass
    val isOtherFile = node.target.file != target.file
    node.target = target
    if (isOtherFile) node.fileChanged() else if (isOther) node.restartInput()
  }

  // A new target every recomposition is fine: update() hands it to the same node.
  override fun hashCode() = System.identityHashCode(target)

  override fun equals(other: Any?) = other is EditorTextInputElement && other.target === target
}

private class EditorTextInputNode(var target: EditorTextTarget) :
  Modifier.Node(),
  FocusEventModifierNode,
  PlatformTextInputModifierNode,
  PointerInputModifierNode,
  SoftKeyboardInterceptionModifierNode,
  KeyInputModifierNode,
  CompositionLocalConsumerModifierNode {
  /** Another target changes nothing that is laid out or drawn. */
  override val shouldAutoInvalidate = false

  private var session: Job? = null
  private var pressedAt: Offset? = null
  private var pressedTime = 0L
  private var connection: EditorInputConnection? = null
  private val order = KeyOrder { currentValueOf(LocalView) }

  fun restartInput() {
    connection?.restartInput()
  }

  /**
   * Another tab in the same view (issue 918). As when the focus goes from one `EditText` to
   * another: letters still on their way are for the file before and go nowhere.
   */
  fun fileChanged() {
    order.focusLost()
    restartInput()
  }

  /** As `TextView` and Compose's text field: the keyboard hears of every caret move (issue 896). */
  private suspend fun reportCaret() {
    snapshotFlow { target.selection().takeIf { connection?.isInBatch != true } }
      .collect { connection?.reportCaret() }
  }

  /**
   * The caret left the word the keyboard still works on (a tap, a key, Undo): a keyboard that can't
   * be told where the caret is starts anew.
   */
  private suspend fun restartWhenMoved() {
    snapshotFlow { target.textBeforeCaret(KeyboardText.RESUME_LOOK_BACK) }
      .collectLatest {
        delay(MOVED_WAIT_MS) // a typed letter shows in the text a moment after the keyboard's call
        connection?.takeIf { it.isMoved }?.leaveWord()
      }
  }

  override fun onFocusEvent(focusState: FocusState) {
    if (focusState.isFocused == (session != null)) return
    session?.cancel()
    session = null
    connection = null
    order.focusLost()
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
        pressedTime = change.uptimeMillis
        order.tapped()
        connection?.dropNamed()
      }
      PointerEventType.Release -> {
        val start = pressedAt ?: return
        pressedAt = null
        val configuration = currentValueOf(LocalViewConfiguration)
        // Not after a long press: TextView drops that release too (`mDiscardNextActionUp`).
        val tapped =
          change.uptimeMillis - pressedTime < configuration.longPressTimeoutMillis &&
            (change.position - start).getDistance() < configuration.touchSlop
        if (
          tapped &&
            target.opensKeyboardAt(change.position) &&
            !currentValueOf(LocalView).isSoftKeyboardOpen()
        ) {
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
      if (!typesLetter(key)) order.keySent(key)
      // Not Ctrl+Space, which types nothing.
      val types = key.unicodeChar > 0 && !key.isCtrlPressed
      if (types && key.action == AndroidKeyEvent.ACTION_DOWN)
        connection?.letterPressed(key.unicodeChar.toChar())
      return false
    }
    if (order.waitsWhenPressed(key)) return true
    // The whole window, so that a key no view takes still reaches the activity.
    currentValueOf(LocalView).rootView.dispatchKeyEvent(key)
    return true
  }

  /** A key the keyboard app didn't keep: it reaches the views. */
  override fun onPreKeyEvent(event: KeyEvent): Boolean {
    val key = event.nativeKeyEvent
    if (order.waitsWhenBack(key)) return true
    if (key.action == AndroidKeyEvent.ACTION_DOWN) {
      connection?.dropNamed()
      order.letterIsBack(key)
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
      launch { reportCaret() }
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
              target.selection()?.let {
                outAttributes.initialSelStart = it.min
                outAttributes.initialSelEnd = it.max
              }
              // What the old connection still had doesn't come any more.
              order.forgetLetters()
              return EditorInputConnection(inputView, order = order) { target }
                .also {
                  connection = it
                  it.toldCaret()
                }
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
 * An editor tells the keyboard where its caret is ([reportCaret]), as Android's own `EditText`. A
 * shell and a dialog don't know their text. A place the keyboard names ([setSelection]) is one from
 * its own, maybe old, copy of the text, also after a report: going there put letters into the wrong
 * place (issue 896). From then on this connection writes nothing but the letters already pressed
 * (issue 918), and [restartInput] gives the keyboard a new one. The one exception is the word
 * before the caret, named to put a suggestion there ([KeyboardText.namedWord]): the next text
 * replaces it.
 *
 * A word the keyboard only marks ([setComposingRegion]) is remembered, as in an `EditText`. Gboard
 * marks the word at the caret in every new connection, so starting over for a mark never ended, and
 * no letter arrived inside a word (issue 932).
 */
internal class EditorInputConnection(
  private val view: View,
  private val updateSelection: (TextRange, composing: TextRange?) -> Unit =
    { selection, composing ->
      view.context
        .getSystemService(InputMethodManager::class.java)
        ?.updateSelection(
          view,
          selection.min,
          selection.max,
          composing?.min ?: -1,
          composing?.max ?: -1,
        )
    },
  private val order: KeyOrder = KeyOrder { view },
  private val target: () -> EditorTextTarget,
) : BaseInputConnection(view, false) {
  private val keyboardText = KeyboardText(target)
  private var isOld = false

  /** Between the keyboard's beginBatchEdit and endBatchEdit it hears of no caret move. */
  private var batches by mutableIntStateOf(0)
  val isInBatch
    get() = batches > 0

  /**
   * Gboard writes over a selection in three steps: the caret to its end, the selection's length
   * deleted before it, then the letter. IntelliJ types over the selection: one Undo, at every
   * caret, and a quote goes around it. So the selection stays until the letter comes.
   */
  private var emptied: TextRange? = null
  private var isEmptied = false
  private val deleteEmptied = Runnable { finishEmptied() }

  /** The word a suggestion is to replace; only the very next text does. */
  private var named: KeyboardText.NamedWord? = null
  private val restartWithoutSuggestion = Runnable { dropNamed() }

  /** A range named inside a batch, where its text comes at once ([replaceText]). */
  private var part: TextRange? = null

  /** [word] is null when it is in doubt which word the keyboard means. */
  private class Mark(val word: KeyboardText.NamedWord?)

  /** Until the keyboard ends it, the next text goes in the marked word's place. */
  private var marked: Mark? = null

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

  /** Also for Enter and Tab: they change the text, but come back as keys. */
  fun letterPressed(character: Char) {
    dropNamed()
    if (marked != null) marked = Mark(null)
    if (!character.isISOControl()) order.letterPressed(character)
  }

  /**
   * A Backspace for a letter Gboard still has: it takes the letter back itself and sends the key on
   * as well, before the letters left. The key would delete what was in the file (issue 795).
   */
  override fun sendKeyEvent(event: AndroidKeyEvent): Boolean {
    if (event.action == AndroidKeyEvent.ACTION_DOWN) {
      dropNamed()
      finishEmptied()
      if (event.keyCode == AndroidKeyEvent.KEYCODE_DEL && order.isLetterWaiting) {
        order.letterTakenBack()
        return true
      }
      order.letterIsBack(event)
    }
    return super.sendKeyEvent(event)
  }

  fun restartInput() {
    if (isOld) return
    isOld = true
    // Posted: not from inside one of the keyboard's calls.
    view.post {
      view.context.getSystemService(InputMethodManager::class.java)?.restartInput(view)
    }
  }

  fun reportCaret() {
    if (isOld || isInBatch) return
    val selection = target().selection() ?: return
    val word = keyboardText.composingWord
    val composing =
      when {
        word.isEmpty() -> null
        // A composed letter the text doesn't show yet: its caret comes with it.
        target().textBeforeCaret(word.length) != word -> return
        else -> TextRange(selection.min - word.length, selection.min)
      }
    updateSelection(selection, composing)
    toldCaret()
  }

  fun toldCaret() = keyboardText.told(SystemClock.uptimeMillis())

  /** The caret left the keyboard's word. */
  fun leaveWord() {
    if (target().selection() == null) return restartInput()
    keyboardText.forgetWord()
    reportCaret()
  }

  override fun beginBatchEdit(): Boolean {
    batches++
    return true
  }

  override fun endBatchEdit(): Boolean {
    if (batches > 0) batches--
    if (!isInBatch) namePart()
    if (!isInBatch && !isEmptied) finishEmptied()
    return isInBatch
  }

  override fun closeConnection() {
    batches = 0
    named = null
    part = null
    finishEmptied()
    super.closeConnection()
  }

  override fun setSelection(start: Int, end: Int): Boolean {
    dropNamed()
    finishEmptied()
    if (isOld) return true
    val selection = target().selection()
    if (isInBatch && selection?.collapsed == false && start == end && end == selection.max)
      emptied = selection
    else if (isInBatch && !order.isLetterWaiting) part = TextRange(start, end)
    else nameWord(start, end)
    return true
  }

  /**
   * Compose doesn't pass this call on, so Android makes the same calls out of it. Should it do so
   * one day: the base class would write into a text of its own.
   */
  override fun replaceText(
    start: Int,
    end: Int,
    text: CharSequence,
    newCursorPosition: Int,
    textAttribute: TextAttribute?,
  ): Boolean {
    beginBatchEdit()
    finishComposingText()
    setSelection(start, end)
    commitText(text, newCursorPosition)
    endBatchEdit()
    return true
  }

  /** No text came with the range. */
  private fun namePart() {
    val range = part ?: return
    part = null
    nameWord(range.start, range.end)
  }

  private fun replacePart(text: String): Boolean {
    val range = part ?: return false
    part = null
    val word = keyboardText.namedPart(range.start, range.end, text, SystemClock.uptimeMillis())
    if (word != null && keyboardText.replace(word, text, composes = false)) checkForRefusal()
    else restartInput()
    return true
  }

  /** Keeps the word for its suggestion, or starts the input over. */
  private fun nameWord(start: Int, end: Int) {
    named = wordAt(start, end)
    if (named == null) restartInput()
    else view.postDelayed(restartWithoutSuggestion, SUGGESTION_WAIT_MS)
  }

  private fun wordAt(start: Int, end: Int, isMark: Boolean = false): KeyboardText.NamedWord? {
    if (order.isLetterWaiting) return null
    return keyboardText.namedWord(start, end, SystemClock.uptimeMillis(), isMark)
  }

  /** Something else came than the suggestion: the keyboard takes a word for selected that isn't. */
  fun dropNamed() {
    namePart()
    if (takeNamed() != null) restartInput()
  }

  private fun takeNamed(): KeyboardText.NamedWord? {
    view.removeCallbacks(restartWithoutSuggestion)
    return named.also { named = null }
  }

  /** Whether [text] was for a named word. An empty one is no suggestion (Gboard's undo, 783). */
  private fun replaceNamed(text: String, composes: Boolean): Boolean {
    val mark = marked
    marked = null
    val word = takeNamed() ?: mark?.word
    if (word == null && mark == null) return false
    // Gboard goes on with the marked word: a letter more, or one less for Backspace.
    if (mark != null && composes && keyboardText.continuesWord(word, text)) return false
    if (word != null && keyboardText.replace(word, text, composes)) checkForRefusal()
    else restartInput()
    return true
  }

  /** What the keyboard asked for, when it wasn't the first part of writing over the selection. */
  private fun finishEmptied() {
    val selection = emptied ?: return
    emptied = null
    view.removeCallbacks(deleteEmptied)
    // Not after a tap or a key that moved the caret meanwhile.
    if (!isEmptied) restartInput() else if (target().selection() == selection) target().backspace()
    isEmptied = false
  }

  /** The letter that is typed over the selection came. */
  private fun forgetEmptied() {
    emptied = null
    isEmptied = false
    view.removeCallbacks(deleteEmptied)
  }

  override fun setComposingRegion(start: Int, end: Int): Boolean {
    dropNamed()
    finishEmptied()
    marked = if (isOld || start == end) null else Mark(wordAt(start, end, isMark = true))
    return true
  }

  override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
    // A letter on its way when the input started over. Anything else is for the keyboard's old
    // copy.
    if (isOld && !order.isNext(text)) return false
    return order.arriving(text) { if (isOld) commitLate(text) else commit(text) }
  }

  private fun commitLate(letters: CharSequence): Boolean {
    letters.forEach(target()::type)
    return true
  }

  private fun commit(text: CharSequence): Boolean {
    if (replacePart(text.toString())) return true
    if (replaceNamed(text.toString(), composes = false)) return true
    if (text.isEmpty()) finishEmptied() else forgetEmptied()
    keyboardText.commit(text.toString())
    checkForRefusal()
    return true
  }

  override fun setComposingText(text: CharSequence, newCursorPosition: Int): Boolean =
    try {
      compose(text)
    } finally {
      // A language that composes changes the word once for several keys, or not at all.
      order.forgetLetters()
    }

  private fun compose(text: CharSequence): Boolean {
    namePart()
    if (isOld) return false
    if (replaceNamed(text.toString(), composes = true)) return true
    if (text.isEmpty()) finishEmptied() else forgetEmptied()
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
    dropNamed()
    marked = null
    keyboardText.finishComposing()
    return true
  }

  override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
    dropNamed()
    if (isOld) return false
    if (emptied?.length == beforeLength && afterLength == 0 && !isEmptied) {
      isEmptied = true
      view.postDelayed(deleteEmptied, REPLACE_WAIT_MS)
      return true
    }
    finishEmptied()
    keyboardText.deleteBefore(beforeLength)
    checkForRefusal()
    repeat(afterLength) { target().delete() }
    return true
  }

  /**
   * The keyboard's Paste, Copy, Cut, Select all, Undo and Redo buttons (Gboard's Text Editing
   * panel).
   */
  override fun performContextMenuAction(id: Int): Boolean {
    dropNamed()
    return when (id) {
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
  }

  override fun getTextBeforeCursor(length: Int, flags: Int): CharSequence =
    target().textBeforeCaret(length)

  override fun getTextAfterCursor(length: Int, flags: Int): CharSequence =
    target().textAfterCaret(length)

  override fun getSelectedText(flags: Int): CharSequence? =
    target().selectedText().takeUnless { it.isEmpty() || emptied != null }
}
