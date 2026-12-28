package io.github.safeuq.ideate.client.android

import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import io.github.safeuq.ideate.client.ui.EditorTextTarget
import io.github.safeuq.ideate.client.ui.ShownText
import java.time.Duration
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowInputMethodManager

/**
 * The calls Gboard makes on an Android `EditText`, seen in a log on a tablet, and what the same
 * calls do in Ideate's editor.
 */
@RunWith(RobolectricTestRunner::class)
class KeyboardCaretTest {
  private var text by mutableStateOf("")
  private var selected by mutableStateOf(TextRange.Zero)
  private val keys = mutableListOf<String>()

  /** False with several carets and in a read-only file. */
  private var knowsText = true

  private val reported = mutableListOf<Pair<TextRange, TextRange?>>()

  private val target =
    object : EditorTextTarget {
      private fun replaceSelection(added: String) {
        text = text.replaceRange(selected.min, selected.max, added)
        selected = TextRange(selected.min + added.length)
      }

      override fun type(character: Char) {
        keys += "type $character"
        replaceSelection("$character")
      }

      override fun enter() = type('\n')

      override fun backspace() {
        keys += "backspace"
        if (selected.collapsed) selected = TextRange(maxOf(0, selected.min - 1), selected.min)
        replaceSelection("")
      }

      override fun delete() = Unit

      override fun paste(text: String) = replaceSelection(text)

      override fun pasteClipboard() = Unit

      override fun copy() = Unit

      override fun cut() = Unit

      override fun selectAll() = Unit

      override fun textBeforeCaret(count: Int) = text.take(selected.min).takeLast(count)

      override fun textAfterCaret(count: Int) = text.drop(selected.max).take(count)

      override fun selectedText() = text.substring(selected.min, selected.max)

      override fun selection() = selected

      override fun shownText() = ShownText(text, selected).takeIf { knowsText }

      override fun replaceWord(shown: String, word: TextRange, replacement: String) {
        text = text.replaceRange(word.min, word.max, replacement)
        selected = TextRange(word.min + replacement.length)
      }
    }

  private val connection by lazy { newConnection() }

  private lateinit var order: KeyOrder

  private fun newConnection(): EditorInputConnection {
    // In a window, or its delayed calls never run.
    val view = newActivity().let { activity -> View(activity).also(activity::setContentView) }
    order = KeyOrder { view }
    return EditorInputConnection(view, { caret, word -> reported += caret to word }, order) {
      target
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/918
   *
   * The keyboard named a place that can't be right, so its input started over. The letters pressed
   * before that were still on their way and got lost.
   */
  @Test
  fun aLetterOnItsWayOutlivesANewStart() {
    fun startOver(vararg pressed: Char) {
      show("say hello", TextRange(9))
      connection.toldCaret()
      pressed.forEach(connection::letterPressed)
      // Not a whole word.
      connection.setSelection(6, 9)
    }
    startOver('a', 'b')
    connection.commitText("llo there", 1)
    assertEquals("say hello", text, "a correction for the old copy")
    connection.commitText("a", 1)
    connection.commitText("b", 1)
    assertEquals("say helloab", text)
    connection.commitText("b", 1)
    assertEquals("say helloab", text, "each letter once")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/918
   *
   * After a tap, in this field or another, a letter from before it has no place any more.
   */
  @Test
  fun aLetterOnItsWayStaysOutAfterATap() {
    for (leave in listOf(KeyOrder::tapped, KeyOrder::focusLost)) {
      val connection = newConnection()
      show("say hello", TextRange(9))
      connection.letterPressed('a')
      connection.setSelection(6, 9)
      leave(order)
      selected = TextRange(0)
      connection.commitText("a", 1)
      assertEquals("say hello", text, leave.name)
    }
  }

  private fun show(text: String, selection: TextRange) {
    this.text = text
    selected = selection
  }

  /** What Gboard does before it writes over a selection. */
  private fun InputConnection.emptySelection() {
    beginBatchEdit()
    setSelection(selected.max, selected.max)
    deleteSurroundingText(selected.length, 0)
    finishComposingText()
    endBatchEdit()
  }

  private fun pass(milliseconds: Long) =
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/896
   *
   * The keyboard was never told of a caret move. Its next place was one of the text before, and the
   * letters it wrote there got lost.
   */
  @Test
  @Config(shadows = [ToldCaret::class])
  fun theKeyboardIsToldWhereTheCaretIs() {
    show("say hello", TextRange(4, 9))
    var focused = false
    val activity = newActivity()
    activity.setContent {
      val requester = remember { FocusRequester() }
      Box(
        Modifier.fillMaxSize()
          .focusRequester(requester)
          .onFocusChanged { focused = it.isFocused }
          .then(editorTextInput(target))
          .focusable(),
      )
      LaunchedEffect(Unit) { requester.requestFocus() }
    }
    idleUntil { focused }
    val view = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
    val attributes = EditorInfo()
    (view as ViewGroup).getChildAt(0).onCreateInputConnection(attributes)
    assertEquals(4 to 9, attributes.initialSelStart to attributes.initialSelEnd)
    ToldCaret.last = null
    // A tap, an arrow key or Undo: nothing the keyboard did.
    selected = TextRange(2)
    idleUntil { ToldCaret.last != null }
    assertEquals(listOf(2, 2, -1, -1), ToldCaret.last)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/896
   *
   * The word the keyboard composes belongs to the report, and nothing is said while the text
   * doesn't show the last letter yet: the keyboard would take its word for lost.
   */
  @Test
  fun theComposedWordIsReportedWithTheCaret() {
    show("say ", TextRange(4))
    connection.setComposingText("he", 1)
    connection.reportCaret()
    show("say h", TextRange(5))
    connection.reportCaret()
    show("say he", TextRange(6))
    connection.beginBatchEdit()
    connection.reportCaret()
    connection.endBatchEdit()
    connection.finishComposingText()
    connection.reportCaret()
    // The caret left the word: the keyboard hears it, and isn't started anew.
    connection.setComposingText("he", 1)
    selected = TextRange(0)
    connection.leaveWord()
    assertEquals(
      listOf(
        TextRange(6) to TextRange(4, 6),
        TextRange(6) to null,
        TextRange(0) to null,
      ),
      reported,
    )
    connection.commitText("x", 1)
    assertEquals("xsay he", text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/896
   *
   * Gboard deletes the selection and then writes. IntelliJ types over it, so that one Undo brings
   * it back, a quote goes around it, and every caret keeps its place.
   */
  @Test
  fun aLetterGoesOverTheSelection() {
    show("say hello", TextRange(4, 9))
    connection.emptySelection()
    connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_H))
    assertEquals(null, connection.getSelectedText(0))
    connection.commitText("b", 1)
    pass(300)
    assertEquals(listOf("type b"), keys)
    assertEquals("say b", text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/896
   *
   * No letter follows: the selection goes as with Backspace, but not after the user moved the
   * caret. A move to the end of the selection alone deletes nothing and starts the input over.
   */
  @Test
  fun anEmptiedSelectionWithoutALetterIsDeleted() {
    show("say hello", TextRange(4, 9))
    connection.emptySelection()
    pass(300)
    assertEquals("say ", text)
    show("say hello", TextRange(4, 9))
    connection.emptySelection()
    selected = TextRange(0)
    pass(300)
    assertEquals("say hello", text)
    show("say hello", TextRange(4, 9))
    connection.beginBatchEdit()
    connection.setSelection(9, 9)
    connection.endBatchEdit()
    connection.commitText("x", 1)
    assertEquals("say hello" to TextRange(4, 9), text to selected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/896
   *
   * `run1` was typed and `ru` showed: the keyboard named a place of the text it was told of, there
   * was another letter by then, and going there wrote into the middle of the word. The input starts
   * over instead, and nothing is moved, replaced or deleted.
   */
  @Test
  fun aPlaceFromTheKeyboardStartsTheInputOver() {
    val calls =
      listOf<InputConnection.() -> Unit>(
        { setSelection(2, 3) },
        { setComposingRegion(0, 2) },
        {
          beginBatchEdit()
          setSelection(1, 1)
          deleteSurroundingText(1, 0)
          endBatchEdit()
        },
      )
    calls.forEach { call ->
      show("ru", TextRange(2))
      val keyboard = newConnection()
      keyboard.call()
      show("run1", TextRange(4))
      keyboard.commitText("x", 1)
      keyboard.deleteSurroundingText(1, 0)
      pass(300)
      assertEquals("run1" to TextRange(4), text to selected)
    }
    assertEquals(emptyList(), keys)
    // The next connection starts with the text as it is.
    newConnection().commitText("0", 1)
    assertEquals("run10", text)
  }

  /** The keyboard was told of [text] with the caret at its `|`. */
  private fun InputConnection.showAndTell(text: String) {
    show(text.replace("|", ""), TextRange(text.indexOf('|')))
    (this as EditorInputConnection).reportCaret()
  }

  /** The keyboard has read the report. */
  private fun InputConnection.showLongAgo(text: String) {
    showAndTell(text)
    pass(1100)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/912
   *
   * A tapped suggestion names the word before the caret and hands over the new one. The input
   * started over instead, and the suggestion was lost.
   */
  @Test
  fun aSuggestionReplacesTheWordBeforeTheCaret() {
    listOf("say aekk|" to "say sell |", "say aekk| b" to "say sell| b", "aekk|()" to "sell |()")
      .forEach { (before, after) ->
        val suggestion = after.substringBefore('|').removePrefix("say ")
        val start = before.indexOf("aekk")
        val calls =
          listOf<InputConnection.() -> Unit>(
            { setSelection(start, start + 4) },
            { setComposingRegion(start, start + 4) },
          )
        calls.forEach { nameWord ->
          val keyboard = newConnection()
          keyboard.showAndTell(before)
          keyboard.beginBatchEdit()
          keyboard.nameWord()
          keyboard.commitText(suggestion, 1)
          keyboard.endBatchEdit()
          assertEquals(after, text.replaceRange(selected.min, selected.min, "|"))
          // The same connection goes on.
          keyboard.reportCaret()
          keyboard.commitText("x", 1)
          assertEquals(after.replace("|", "x"), text)
        }
      }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/912
   *
   * Whatever leaves a doubt about the place changes nothing, and the input starts over: a wrong
   * place is worse than a lost suggestion. Each case names the range from 4 to 8.
   */
  @Test
  fun aSuggestionForAnotherTextChangesNothing() {
    val cases =
      mapOf<String, EditorInputConnection.() -> Unit>(
        "inside a word" to { showLongAgo("say aekk|foo") },
        "the end of a word" to { showLongAgo("sayaaekk|") },
        "repeated letters" to { showLongAgo("aaaaaaaa|") },
        "two words" to { showLongAgo("say a kk|") },
        "the caret is further on" to { showAndTell("say aekkk|") },
        "the caret is before it" to { showAndTell("say aek|k") },
        "never told" to { show("say aekk", TextRange(8)) },
        "the text is another one since the report" to
          {
            showAndTell("say aekk|")
            text = "say aekk "
          },
        // Of the two the keyboard may have read only the first: its word was another one.
        "the report is sent and may not be read yet" to
          {
            showAndTell("say abcd|")
            showAndTell("say abc|")
            showAndTell("say aekk|")
          },
        "a letter is on its way from the keys" to
          {
            showAndTell("say aekk|")
            letterPressed('s')
          },
        "a letter isn't in the text yet" to
          {
            showAndTell("say aek|")
            commitText("k", 1)
            showAndTell("say aek|")
            commitText("k", 1)
            show("say aekk", TextRange(8))
            commitText("k", 1)
            showAndTell("say aekk|")
          },
      )
    cases.forEach { (case, prepare) ->
      val keyboard = newConnection()
      keyboard.prepare()
      val before = text to selected
      keyboard.setSelection(4, 8)
      keyboard.commitText("sell ", 1)
      pass(300)
      assertEquals(before, text to selected, case)
    }
    // A second later the keyboard has read the last report.
    val keyboard = newConnection()
    keyboard.showAndTell("say abcd|")
    keyboard.showLongAgo("say aekk|")
    keyboard.setSelection(4, 8)
    keyboard.commitText("sell ", 1)
    assertEquals("say sell ", text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/912
   *
   * Only the very next text replaces the word. The empty text is what Gboard's own undo sent (issue
   * 783): it would delete the word.
   */
  @Test
  fun aNamedWordIsDroppedByEverythingElse() {
    val cases =
      mapOf<String, EditorInputConnection.() -> Unit>(
        "Gboard's undo" to { commitText("", 1) },
        "Gboard's undo while composing" to { setComposingText("", 1) },
        "a key" to { letterPressed('s') },
        "a key from the keyboard" to
          {
            sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT))
          },
        "a deletion" to { deleteSurroundingText(1, 0) },
        "a button" to { performContextMenuAction(android.R.id.copy) },
        "a tap" to { dropNamed() },
        "the caret moves" to { selected = TextRange(2) },
        "the backend edits" to { text = "say aekk " },
        "too late" to { pass(300) },
        "lines, a clip" to { commitText("a\nb", 1) },
      )
    cases.forEach { (case, call) ->
      val keyboard = newConnection()
      keyboard.showAndTell("say aekk|")
      keyboard.setSelection(4, 8)
      keyboard.call()
      val before = text to selected
      keyboard.commitText("sell ", 1)
      pass(300)
      assertEquals(before, text to selected, case)
      assertEquals("say aekk", text.trimEnd(), case)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/912
   *
   * The calls Gboard makes on a plain `EditText` when the suggestion "winter" is tapped, measured
   * on a tablet: only the part of the word that differs, also behind the caret, with the space
   * after it. Nothing happened here, because the range had to be a whole word before the caret.
   */
  @Test
  fun aSuggestionReplacesAPartOfTheWord() {
    val cases =
      listOf(
        Suggested("yellow wintr| orange", 11, 13, "er ", "yellow winter |orange"),
        Suggested("yellow win|tr orange", 10, 13, "ter ", "yellow winter |orange"),
        Suggested("yellow wintr|, orange", 11, 12, "er", "yellow winter|, orange"),
        Suggested("yellow win|tr, orange", 10, 12, "ter", "yellow winter|, orange"),
        Suggested("yellow wintr|", 11, 12, "er ", "yellow winter |"),
        Suggested("yellow win|tr", 10, 12, "ter ", "yellow winter |"),
        Suggested("yellow wol|dn't orange", 9, 15, "uldn't ", "yellow wouldn't |orange"),
        Suggested("yellow wol|dn’t orange", 9, 15, "uldn’t ", "yellow wouldn’t |orange"),
        Suggested("win|tr orange", 3, 6, "ter ", "winter |orange"),
        Suggested("a\nwin|tr\nb", 5, 7, "ter ", "a\nwinter |\nb"),
        // The word stays and the caret goes behind the space.
        Suggested("yellow winter| orange", 13, 14, " ", "yellow winter |orange"),
      )
    cases.forEach {
      val keyboard = newConnection()
      keyboard.showLongAgo(it.shown)
      keyboard.replaceText(it.start, it.end, it.text, 1, null)
      assertEquals(it.wanted, shown(), it.shown)
      keyboard.commitText("x", 1)
      assertEquals(it.wanted.replace("|", "x|"), shown(), "goes on after ${it.shown}")
    }
  }

  private class Suggested(
    val shown: String,
    val start: Int,
    val end: Int,
    val text: String,
    val wanted: String,
  )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/912
   *
   * A range that may be one in an older text changes nothing.
   */
  @Test
  fun aPartOfAnotherTextIsNotReplaced() {
    val cases =
      listOf(
        Suggested("yellow wintr| orange", 11, 14, "er ", "goes into the next word"),
        Suggested("yellow wintr| orange", 11, 12, "er ", "leaves the space, so it was the end"),
        Suggested("yellow wintr| orange", 11, 13, "er", "takes the space for nothing"),
        Suggested("yellow wintr|, orange", 11, 13, "er ", "no space there"),
        Suggested("yellow wintr|\norange", 11, 13, "er ", "a line break there"),
        Suggested("yellow wintr|, orange", 11, 11, "er", "before the caret, a letter was typed"),
        Suggested("yellow wint|r, orange", 10, 11, "ter", "ends inside the word"),
        Suggested("yellow wi|ntr orange", 10, 13, "ter ", "starts behind the caret"),
        Suggested("yellow wintr| orange", 5, 13, "w winter ", "starts in the word before"),
        Suggested("say 😀wintr| b", 5, 12, "winter ", "starts with half an emoji"),
        Suggested("say wintr|😀 b", 8, 9, "er", "ends before an emoji of the word"),
        Suggested("say winte|\u0301r b", 8, 9, "er", "ends before the accent"),
        Suggested("yellow wintr| orange", 11, 13, "", "no text"),
        Suggested("yellow wintr| orange", 11, 13, "a\nb ", "lines"),
      )
    fun unchanged(case: Suggested, prepare: EditorInputConnection.() -> Unit) {
      val keyboard = newConnection()
      keyboard.prepare()
      val before = text to selected
      keyboard.replaceText(case.start, case.end, case.text, 1, null)
      pass(300)
      assertEquals(before, text to selected, case.wanted)
    }
    cases.forEach { unchanged(it) { showLongAgo(it.shown) } }
    val right = "yellow wintr| orange"
    fun doubt(name: String) = Suggested(right, 11, 13, "er ", name)
    unchanged(doubt("a letter is on its way")) {
      showLongAgo(right)
      letterPressed('s')
    }
    unchanged(doubt("the caret moved since the report")) {
      showLongAgo(right)
      selected = TextRange(9)
    }
    unchanged(doubt("the text changed since the report")) {
      showLongAgo(right)
      text = "yellow wintr oranges"
    }
    unchanged(doubt("the report may not be read yet")) {
      showAndTell("yellow wirds| orange")
      showAndTell(right)
    }
    unchanged(doubt("a selection")) {
      show("yellow wintr orange", TextRange(11, 12))
      toldCaret()
    }
    knowsText = false
    unchanged(doubt("several carets, or read-only")) { showLongAgo(right) }
  }

  /** The text with `|` at the caret. */
  private fun shown() = text.replaceRange(selected.min, selected.max, "|")

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/932
   *
   * Gboard marks the word at the caret in every new connection. The input started over for it, got
   * the same mark, and so on: no letter arrived inside a word. The calls are those a plain
   * `EditText` gets, with the caret inside, in front of and at the end of a word.
   */
  @Test
  fun aMarkedWordTakesLetters() {
    val inside: InputConnection.() -> Unit = {
      finishComposingText()
      commitText("a", 1)
      commitText("s", 1)
    }
    val inFront: InputConnection.() -> Unit = {
      finishComposingText()
      setComposingText("a", 1)
      setComposingText("as", 1)
    }
    val atTheEnd: InputConnection.() -> Unit = {
      setComposingText("gardena", 1)
      setComposingText("gardenas", 1)
    }
    val backspace: InputConnection.() -> Unit = { setComposingText("garde", 1) }
    val cases =
      listOf(
        Triple("say gar|den b", inside, "say garas|den b"),
        Triple("say |garden b", inFront, "say as|garden b"),
        Triple("say garden| b", atTheEnd, "say gardenas| b"),
        Triple("say garden| b", backspace, "say garde| b"),
      )
    for (knows in listOf(true, false)) {
      knowsText = knows
      cases
        .filter { knows || it.second !== backspace }
        .forEach { (before, type, after) ->
          val keyboard = newConnection()
          keyboard.showLongAgo(before)
          // Again and again, as after each arrow key.
          repeat(3) { keyboard.setComposingRegion(4, 10) }
          pass(1100)
          keyboard.type()
          assertEquals(after, shown(), "knows the text: $knows")
        }
    }
    // Letters are typed one by one, as without a mark.
    assertEquals(listOf("type a", "type s"), keys.takeLast(2))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/932
   *
   * The mark stays until the keyboard ends it. A suggestion tapped later takes the marked word's
   * place, also with the caret inside it, and nothing changes when the text is another one by then.
   */
  @Test
  fun aSuggestionTakesTheMarkedWordsPlace() {
    listOf("say gar|den b", "say garden| b", "say |garden b").forEach { before ->
      fun marked() =
        newConnection().also {
          it.showLongAgo(before)
          it.setComposingRegion(4, 10)
          pass(1100)
        }
      marked().commitText("gardens", 1)
      assertEquals("say gardens| b", shown())
      marked().let {
        it.commitText("", 1)
        it.commitText("x", 1)
      }
      assertEquals(before, shown())
      marked().let {
        show("oh say garden b", TextRange(13))
        it.commitText("gardens", 1)
      }
      assertEquals("oh say garden| b", shown())
      marked().let {
        it.letterPressed('s')
        it.commitText("gardens", 1)
      }
      assertEquals(before, shown())
    }
  }

  private fun newActivity() = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
}

/** Keeps what Android is told about the caret; Robolectric's own shadow drops it. */
@Implements(InputMethodManager::class)
class ToldCaret : ShadowInputMethodManager() {
  @Implementation
  fun updateSelection(view: View?, start: Int, end: Int, composingStart: Int, composingEnd: Int) {
    last = listOf(start, end, composingStart, composingEnd)
  }

  companion object {
    var last: List<Int>? = null
  }
}
