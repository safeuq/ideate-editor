package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.text.TextRange

/**
 * What the editor offers a platform's text input (Android's soft keyboard): the same edits as its
 * keys and menu, and the text around the caret for the keyboard to read. [EditorView] implements
 * it; the platform's input connection calls it.
 */
interface EditorTextTarget {
  /** One typed character, as a key press types it (`EditorActions.type`). */
  fun type(character: Char)

  fun enter()

  fun backspace()

  fun delete()

  /** [text] inserted through the backend's paste: a clip from the keyboard's clipboard bar. */
  fun paste(text: String)

  /** A word or other text of one line that the keyboard hands over at once; not a paste. */
  fun insert(text: String) = paste(text)

  /**
   * The keyboard corrects the word [typed], which it wrote itself: [deleted] characters go, [text]
   * comes. An editor does it only where that word still is ([EditSession.correct]); a shell or a
   * dialog doesn't know its text. [typed] is empty in the second of two calls for one correction.
   */
  fun correct(typed: String, deleted: Int, text: String) {
    repeat(deleted) { backspace() }
    if (text.length == 1) type(text[0]) else if (text.isNotEmpty()) insert(text)
  }

  /** The system clipboard through the backend's paste: the keyboard's Paste button. */
  fun pasteClipboard()

  fun copy()

  fun cut()

  /** The whole document selected, caret at its end. */
  fun selectAll()

  /** The keyboard's Undo and Redo: the backend's, as ⌘Z / Ctrl+Z. */
  fun undo() = Unit

  fun redo() = Unit

  /**
   * Up to [count] characters before the caret, for the keyboard's capitalisation and Backspace.
   * With a selection those before its start, as Android's `getTextBeforeCursor`.
   */
  fun textBeforeCaret(count: Int): String

  /** With a selection those after its end. */
  fun textAfterCaret(count: Int): String

  /**
   * The primary caret's selection, or its place; null for a shell or a dialog, whose text isn't
   * known.
   */
  fun selection(): TextRange? = null

  /** The selected text, empty when nothing is selected. */
  fun selectedText(): String
}

/**
 * Turns what a soft keyboard sends (`InputConnection.commitText`, `setComposingText`,
 * `finishComposingText`) into the editor's edits, keeping one `type()` per character so the typing
 * protocol stays the same (docs/edit-protocol.md, "Pasting from the Android soft keyboard").
 * - A single committed character is typed; `\n` is Enter.
 * - Longer committed text of one line is inserted ([EditorTextTarget.insert]): a swiped word, a
 *   picked suggestion, an emoji. The backend's paste would replace what the user copied by it.
 * - Text with a line break is a clip from the keyboard's clipboard bar, and pasted.
 * - Composing text (a word the keyboard may still change) is typed as it grows; when the keyboard
 *   changes it, the characters after the common start are deleted with Backspace. New characters go
 *   the ways above. Examples: composing `hel` then `help` types `p`; `help` then `hello` (a picked
 *   suggestion) deletes `p` and inserts `lo`. Gboard inserts a clip from its clipboard bar as
 *   `setComposingText(word + clip)`, then `finishComposingText()`.
 * - A keyboard resumes the word before the caret without saying so. Gboard, back in the editor
 *   after `abc` was typed, sends `setComposingText("abcd")` for `d`, treating `abc` as composing
 *   already. So when nothing is composing, the word before the caret counts as composing if the new
 *   text starts with it. Seen on Gboard, Android 14 emulator, 2026-11-17.
 */
class KeyboardText(private val target: () -> EditorTextTarget) {
  private var composing = ""

  /**
   * The letters of the last word, also when fast ones came as one text. Gboard may still correct
   * them at the next space: "fgh" by three deletions and "ggh ", wherever the caret is then.
   */
  private var typedWord = ""

  /**
   * The keyboard's last call deleted letters of [typedWord]: a longer text now is their new form.
   */
  private var isCorrecting = false

  /**
   * The text before the caret isn't the word the keyboard works on any more: the caret moved, or
   * the text refused the letters. A shell's text is never known.
   */
  val isMoved: Boolean
    get() {
      val word = composing.ifEmpty { typedWord }
      if (word.isEmpty()) return false
      val before = target().textBeforeCaret(RESUME_LOOK_BACK)
      return before.isNotEmpty() && !before.endsWith(word.takeLast(RESUME_LOOK_BACK))
    }

  fun commit(text: String) {
    if (composing.isNotEmpty()) {
      replaceComposing(text)
      composing = ""
      return
    }
    typedWord = if (text.all(Char::isLetterOrDigit)) typedWord + text else ""
    val corrects = isCorrecting && text.length > 1 && text.none { it == '\n' || it == '\r' }
    isCorrecting = false
    if (corrects) target().correct("", 0, text) else add(text)
  }

  /** The keyboard deletes [count] characters before the caret. */
  fun deleteBefore(count: Int) {
    isCorrecting = typedWord.isNotEmpty()
    if (isCorrecting) target().correct(typedWord, count, "")
    else repeat(count) { target().backspace() }
    typedWord = typedWord.dropLast(count)
  }

  /** The word the keyboard may still change; empty when it composes none. */
  val composingWord
    get() = composing

  /** The keyboard hears that the caret left its word, so it won't change that one any more. */
  fun forgetWord() {
    composing = ""
    typedWord = ""
    isCorrecting = false
  }

  fun setComposing(text: String) {
    if (composing.isEmpty()) composing = resumedWord(text)
    typedWord = ""
    isCorrecting = false
    replaceComposing(text)
    composing = text
  }

  fun finishComposing() {
    composing = ""
  }

  private fun replaceComposing(replacement: String) {
    val kept = composing.commonPrefixWith(replacement).length
    val added = replacement.substring(kept)
    val isClip = '\n' in added || '\r' in added
    if (kept < composing.length)
      target().correct(composing, composing.length - kept, if (isClip) "" else added)
    if (kept == composing.length || isClip) add(added)
  }

  private fun add(text: String) =
    when {
      text.isEmpty() -> Unit
      text.length == 1 -> typeOne(text[0])
      '\n' in text || '\r' in text -> target().paste(text)
      else -> target().insert(text)
    }

  /** The letters and digits just before the caret, if [text] continues them; else empty. */
  private fun resumedWord(text: String): String {
    val word =
      target().textBeforeCaret(RESUME_LOOK_BACK).takeLastWhile { it.isLetterOrDigit() || it == '_' }
    return if (word.isNotEmpty() && text.startsWith(word)) word else ""
  }

  companion object {
    /** Longer words aren't resumed; the keyboard's own look back is shorter. */
    const val RESUME_LOOK_BACK = 64
  }

  private fun typeOne(character: Char) {
    if (character == '\n') target().enter() else target().type(character)
  }
}
