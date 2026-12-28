package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextRange
import io.github.safeuq.ideate.client.session.isInWord
import io.github.safeuq.ideate.client.session.isWholeWord
import io.github.safeuq.ideate.client.session.wordAround

/**
 * What the editor offers a platform's text input (Android's soft keyboard): the same edits as its
 * keys and menu, and the text around the caret for the keyboard to read. [EditorView] implements
 * it; the platform's input connection calls it.
 */
interface EditorTextTarget {
  /**
   * The file in the view, which stays the same view for every tab: what the keyboard still has for
   * one file isn't for the next one (issue 918). Null where each text has a view of its own.
   */
  val file: String?
    get() = null

  /** Whether a tap at [position] brings a closed soft keyboard back. */
  fun opensKeyboardAt(position: Offset) = true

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

  /**
   * A suggestion picked on the keyboard: [replacement] for [word], if the text is still [shown]
   * then ([EditSession.replaceWord]).
   */
  fun replaceWord(shown: String, word: TextRange, replacement: String) = Unit

  /**
   * The text and its one caret, both of the same moment. Null for a shell, a dialog, a read-only
   * file and several carets: there the keyboard replaces no word.
   */
  fun shownText(): ShownText? = null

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

/** The same [text] object as before means that nothing edited it. */
class ShownText(val text: String, val selection: TextRange)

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

  private class Report(val time: Long, val shown: ShownText)

  /** What the keyboard was told lately; the last one also when it is older. */
  private val reports = ArrayDeque<Report>()

  /** The keyboard was told of the caret at [time], in milliseconds. */
  fun told(time: Long) {
    while (reports.isNotEmpty() && time - reports.first().time > REPORT_WAIT_MS) reports
      .removeFirst()
    target().shownText()?.let { reports += Report(time, it) } ?: reports.clear()
  }

  /**
   * The word from [start] to [end] that the keyboard names to put a suggestion there (issue 912),
   * or null when it can't be known that the keyboard means the text as it is: a place in an older
   * text put letters into the wrong one (issue 896). So the text is the one of the last report, the
   * range is the whole word up to the caret, and no letter is on its way. The keyboard may not have
   * read the last reports yet: those with the caret at the same place had the same word there. A
   * word that is only marked ([isMark]) may also go on behind the caret.
   */
  fun namedWord(start: Int, end: Int, time: Long, isMark: Boolean = false): NamedWord? {
    val shown = toldText() ?: return null
    val caret = shown.selection.min
    val isAtCaret = end == caret || isMark && caret in start..end
    if (!isAtCaret || !isWholeWord(shown.text, start, end)) return null
    val isSame =
      wasTold(shown, start, end, time) &&
        reportsAt(caret, time).all {
          isWholeWord(it.text, start, end)
        }
    return NamedWord(shown, TextRange(start, end)).takeIf { isSame }
  }

  /**
   * The part of the word at the caret, from [start] to [end], that the keyboard names together with
   * its new text [replacement] (issue 912); null as for [namedWord]. Gboard names only what
   * differs, also behind the caret: `win|tr b` becomes `winter b` with "ter " for "tr ".
   *
   * It takes the space behind the word if [replacement] ends with one. A range that leaves it there
   * is refused, though a plain field would then have two spaces: it can be from an older text.
   */
  fun namedPart(start: Int, end: Int, replacement: String, time: Long): NamedWord? {
    val shown = toldText() ?: return null
    val text = shown.text
    val caret = shown.selection.min
    val word = wordAround(text, caret)
    val wordEnd = word.last + 1
    val takesSpace = replacement.endsWith(' ') && text.getOrNull(wordEnd) == ' '
    val isPart = start in word.first..caret && end == wordEnd + (if (takesSpace) 1 else 0)
    if (!isPart || text.getOrNull(start)?.isLowSurrogate() == true) return null
    return NamedWord(shown, TextRange(start, end)).takeIf { wasTold(shown, word.first, end, time) }
  }

  /** The text as it is, if the keyboard was told of it and of its one caret. */
  private fun toldText(): ShownText? {
    val shown = target().shownText() ?: return null
    val last = reports.lastOrNull()?.shown ?: return null
    val isReported = shown.text === last.text && shown.selection == last.selection
    val isPlain = shown.selection.collapsed && composing.isEmpty() && !isMoved
    return shown.takeIf { isReported && isPlain }
  }

  /** What the keyboard may have read last, with the caret at [caret]. */
  private fun reportsAt(caret: Int, time: Long) =
    reports
      .filter { time - it.time <= REPORT_WAIT_MS && it.shown.selection.max == caret }
      .map { it.shown }

  /** Whether the keyboard, whichever report it read, saw the same letters there. */
  private fun wasTold(shown: ShownText, start: Int, end: Int, time: Long) =
    reportsAt(shown.selection.min, time).all {
      it.text.regionMatches(start, shown.text, start, end - start)
    }

  /** False when the text or the caret is another one by now, or [text] is no suggestion. */
  fun replace(named: NamedWord, text: String, composes: Boolean): Boolean {
    val shown = target().shownText()
    val isSame = shown?.text === named.shown.text && shown.selection == named.shown.selection
    if (!isSame || text.isEmpty() || '\n' in text || '\r' in text) return false
    forgetWord()
    target().replaceWord(named.shown.text, named.range, text)
    if (composes) composing = text else typedWord = text
    return true
  }

  /**
   * Whether [text] is the word at the caret with letters more or fewer at its end, so that
   * [setComposing] types or deletes just those. [marked] is the word the keyboard marked, null when
   * its place is in doubt: then letters may only be added.
   */
  fun continuesWord(marked: NamedWord?, text: String): Boolean {
    if (target().textAfterCaret(1).firstOrNull()?.isInWord() == true) return false
    val before = target().textBeforeCaret(RESUME_LOOK_BACK)
    val word = marked?.let { it.shown.text.substring(it.range.min, it.range.max) }
    val resumed = composing.ifEmpty { word ?: wordBefore() }
    if (resumed.isEmpty() || !before.endsWith(resumed)) return false
    // An empty text for a longer word is no Backspace but Gboard's undo (issue 783).
    val isShorter = resumed.startsWith(text) && (text.isNotEmpty() || resumed.length == 1)
    val continues = text.startsWith(resumed) || word != null && isShorter
    if (continues) composing = resumed
    return continues
  }

  /** A word the keyboard named, with the text it was in. */
  class NamedWord internal constructor(val shown: ShownText, val range: TextRange)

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
    val word = wordBefore()
    return if (word.isNotEmpty() && text.startsWith(word)) word else ""
  }

  private fun wordBefore() =
    target().textBeforeCaret(RESUME_LOOK_BACK).takeLastWhile { it.isLetterOrDigit() || it == '_' }

  companion object {
    /** Longer words aren't resumed; the keyboard's own look back is shorter. */
    const val RESUME_LOOK_BACK = 64

    /** Longer than Gboard needs to read a report on a tablet (up to 0.3 s, issue 795). */
    private const val REPORT_WAIT_MS = 1000L
  }

  private fun typeOne(character: Char) {
    if (character == '\n') target().enter() else target().type(character)
  }
}
