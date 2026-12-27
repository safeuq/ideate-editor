package io.github.safeuq.ideate.client.android

import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.inspector.WindowInspector

/** The late letters were in 0.4 s after they were pressed, on a very busy device (issue 956). */
private const val KEY_WAIT_MS = 500L

/** Longer than Gboard needs for a letter on a tablet (up to 0.3 s, issue 795). */
private const val LETTER_WAIT_MS = 1000L

private const val REMEMBERED_KEYS = 64

/**
 * Keeps the keys of a hardware keyboard in the order they were pressed (issue 956). The keyboard
 * app gets every key first. It hands a letter over as text, in a call of its own, but an arrow or
 * Enter comes back as a key, and on a busy device before the letter: `abcdef`, Left, `X` became
 * `abcdXf`. Shortcuts don't go to the keyboard app at all (deviation D111). A plain text field
 * keeps the order, so such a key waits here until the letters pressed before it are in the text.
 *
 * All calls on the main thread.
 */
internal class KeyOrder(private val view: () -> View) {
  private class Letter(val number: Int, val character: Char)

  /** [after]: the number of the last letter pressed before [key], which it waits for [until]. */
  private class Waiting(val key: KeyEvent, val after: Int, val until: Long)

  private var pressed = 0
  private var pressedAt = 0L

  /** The keyboard app has these and hasn't handed them over yet. */
  private val letters = ArrayDeque<Letter>()

  /** How many letters were pressed before a key the keyboard app got, by the key's time. */
  private val sent = ArrayDeque<Pair<Long, Int>>()
  private val waiting = ArrayDeque<Waiting>()
  private var isRunning = false

  /** The view that had the focus when a key began to wait. */
  private var window: View? = null

  /** Set while the keys after a shortcut wait for what it opens. */
  private var isPausing = false
  private val goOn = Runnable {
    isPausing = false
    runWaiting()
  }

  /** The keyboard app kept a letter for good: the next key doesn't wait for it again. */
  private val giveUp = Runnable { forgetLetters() }

  val isLetterWaiting
    get() = letters.isNotEmpty() && SystemClock.uptimeMillis() - pressedAt < LETTER_WAIT_MS

  /** Whether [text] is the letters pressed first of those on their way, and nothing else. */
  fun isNext(text: CharSequence) =
    text.isNotEmpty() &&
      isLetterWaiting &&
      letters.take(text.length).map { it.character } == text.toList()

  fun letterPressed(character: Char) {
    val now = SystemClock.uptimeMillis()
    // An older one won't come any more (a language that composes, for example).
    if (now - pressedAt >= LETTER_WAIT_MS) forgetLetters()
    pressedAt = now
    letters += Letter(++pressed, character)
  }

  /** The keyboard app gets [key], which is no letter. */
  fun keySent(key: KeyEvent) {
    sent += key.eventTime to pressed
    if (sent.size > REMEMBERED_KEYS) sent.removeFirst()
  }

  /** Whether [key], back from the keyboard app, waits. It comes again when it is its turn. */
  fun waitsWhenBack(key: KeyEvent): Boolean {
    // Backspace: the keyboard app takes a letter back itself (issue 795).
    if (typesLetter(key) || key.keyCode == KeyEvent.KEYCODE_DEL) return false
    if (KeyEvent.isModifierKey(key.keyCode) || key.isSystem) return false
    val after = sent.lastOrNull { it.first == key.eventTime }?.second
    if (after == null && waiting.isEmpty()) return false
    return waits(key, after ?: pressed)
  }

  /** Whether the shortcut [key], pressed now, waits. */
  fun waitsWhenPressed(key: KeyEvent) = waits(key, pressed)

  private fun waits(key: KeyEvent, after: Int): Boolean {
    if (isRunning || (waiting.isEmpty() && isIn(after))) return false
    val until = pressedAt + KEY_WAIT_MS
    if (waiting.isEmpty()) {
      if (until <= SystemClock.uptimeMillis()) {
        forgetLetters()
        return false
      }
      window = view()
    }
    waiting += Waiting(key, after, until)
    if (waiting.size == 1) giveUpAt(until)
    return true
  }

  private fun giveUpAt(time: Long) {
    window?.removeCallbacks(giveUp)
    window?.postDelayed(giveUp, maxOf(0, time - SystemClock.uptimeMillis()))
  }

  private fun isIn(number: Int) = letters.isEmpty() || letters.first().number > number

  /**
   * The keyboard app hands [text] over and [write] puts it into the editor. Keys pressed before it
   * run before, those after it right after.
   */
  fun <T> arriving(text: CharSequence, write: () -> T): T {
    if (text.isNotEmpty() && letters.isNotEmpty()) {
      // Those before it were kept for good. Text unlike all of them is for the oldest.
      val index = letters.indexOfFirst { it.character.equals(text[0], ignoreCase = true) }
      repeat(maxOf(0, index)) { letters.removeFirst() }
      runAllBefore()
      repeat(minOf(text.length, letters.size)) { letters.removeFirst() }
    }
    return try {
      write()
    } finally {
      runWaiting()
    }
  }

  /** A letter the keyboard app didn't keep comes as [key]. A second call for it does nothing. */
  fun letterIsBack(key: KeyEvent) {
    val index = letters.indexOfFirst { it.character.code == key.unicodeChar }
    if (index < 0) return
    repeat(index) { letters.removeFirst() }
    runAllBefore()
    letters.removeFirst()
    // After this key.
    if (waiting.isNotEmpty()) window?.post(::runWaiting)
  }

  /** The keyboard app took back the letter pressed last. */
  fun letterTakenBack() {
    letters.removeLastOrNull()
    runWaiting()
  }

  /** No letter comes any more, so nothing waits for one. */
  fun forgetLetters() {
    letters.clear()
    runWaiting()
  }

  /** A tap: what was pressed before it runs now. */
  fun tapped() {
    letters.clear()
    runAllBefore()
  }

  /**
   * The focus went elsewhere. When a waiting shortcut moved it (Ctrl+F, then Down), the keys behind
   * it are for the new view. Otherwise an arrow or Enter isn't for that view, but a shortcut goes
   * the way of every shortcut.
   */
  fun focusLost() {
    letters.clear()
    if (isRunning || isPausing) return
    val shortcuts = waiting.map { it.key }.filter(::isShortcut)
    waiting.clear()
    window?.removeCallbacks(giveUp)
    // Not in the middle of the focus change.
    if (shortcuts.isNotEmpty()) window?.post { shortcuts.forEach(::run) }
  }

  /** Something that comes now is behind them, so there is no time for a pause. */
  private fun runAllBefore() {
    window?.removeCallbacks(goOn)
    isPausing = false
    while (waiting.isNotEmpty() && isIn(waiting.first().after)) run(waiting.removeFirst().key)
    settle()
  }

  private fun runWaiting() {
    while (!isPausing && waiting.isNotEmpty() && isIn(waiting.first().after)) {
      val key = waiting.removeFirst().key
      run(key)
      val next = waiting.firstOrNull()?.key ?: break
      if (!isShortcut(key)) continue
      // As far apart as they were pressed, so that a field the shortcut opens has the focus.
      isPausing = true
      window?.postDelayed(goOn, (next.eventTime - key.eventTime).coerceIn(0, KEY_WAIT_MS))
    }
    if (!isPausing) settle()
  }

  private fun settle() {
    val next = waiting.firstOrNull()
    if (next != null) giveUpAt(next.until) else window?.removeCallbacks(giveUp)
  }

  private fun run(key: KeyEvent) {
    val wasRunning = isRunning
    isRunning = true
    try {
      // The whole window, so that a key no view takes still reaches the activity. A popup that a
      // shortcut opened is a window of its own.
      val focused = WindowInspector.getGlobalWindowViews().lastOrNull { it.hasWindowFocus() }
      (focused ?: window?.rootView)?.dispatchKeyEvent(key)
    } finally {
      isRunning = wasRunning
    }
  }
}

private fun isShortcut(key: KeyEvent) = isShortcut(key.keyCode, key.metaState, key.unicodeChar)

/** Not Enter and Tab, which come back as keys, and not Ctrl+Space, which types nothing. */
internal fun typesLetter(key: KeyEvent) =
  key.unicodeChar > 0 && !key.unicodeChar.toChar().isISOControl() && !key.isCtrlPressed
