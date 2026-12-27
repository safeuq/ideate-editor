package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdDocumentVersion
import io.github.safeuq.ideate.client.ui.TextChange
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/923
 *
 * A place the user points at is one of the text on the screen, which is a moment behind what was
 * typed: it must be the same place in the text now, however the text changed since.
 */
class PlacesInDrawnTextTest {
  /** An editor with [text], its caret at [caret], as the view last drew it. */
  private class Drawn(text: String, caret: Int) {
    private val editor = OwnTextEditor(text, {})
    val session
      get() = editor.session

    init {
      editor.act { moveCaret(caret) }
    }

    val file =
      EditorFile(
        "Drawn.java",
        session.text,
        emptyList(),
        emptyList(),
        version = session.backendDocumentVersion,
      )

    fun act(action: EditSession.() -> Unit) = editor.act(action)

    fun type(letters: String) = letters.forEach { act { type(it) } }

    fun click(offset: Int, anchor: Int = offset, shown: EditorFile = file) = act {
      moveCaret(offset, anchor, shown)
    }

    fun selected() = session.text.substring(session.selectionStart, session.selectionEnd)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/923: a click on a later line. */
  @Test
  fun aClickBelowUndrawnLettersStaysInItsWord() {
    val drawn = Drawn("one\ntwo", caret = 3)
    drawn.type("abc")
    drawn.click(5)
    drawn.type("X")
    assertEquals("oneabc\ntXwo", drawn.session.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/923: a click at the end of the line still
   * being typed is behind its letters. Both were seen in the app as "qrstu yzabcdefvwx" and "ijkl
   * qrstuvwxmnop".
   */
  @Test
  fun aClickAtTheEndOfTheTypedLineIsBehindItsLetters() {
    for ((shownPart, undrawn, next) in
      listOf(
        Triple("qrstu", "vwx", " yzabcdef"),
        Triple("ijkl", "mnop", " qrstuvwx"),
      )) {
      val drawn = Drawn("$shownPart\nlast", caret = shownPart.length)
      drawn.type(undrawn)
      drawn.click(shownPart.length)
      drawn.type(next)
      assertEquals("$shownPart$undrawn$next\nlast", drawn.session.text)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/923: the end of a line is still that line's
   * end when an Enter there isn't drawn yet.
   */
  @Test
  fun aClickAtALinesEndStaysOnTheLineAfterEnter() {
    val drawn = Drawn("one\ntwo", caret = 3)
    drawn.type("ab")
    drawn.act { enter() }
    drawn.type("cd")
    drawn.click(3)
    drawn.type("X")
    assertEquals("oneabX\ncd\ntwo", drawn.session.text)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/923: where the text is deleted. */
  @Test
  fun aClickInDeletedTextIsWhereItWas() {
    val drawn = Drawn("one two three", caret = 7)
    repeat(3) { drawn.act { backspace() } }
    drawn.click(6)
    drawn.type("X")
    assertEquals("one X three", drawn.session.text)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/923: both ends of a selection. */
  @Test
  fun aSelectionKeepsBothEnds() {
    val drawn = Drawn("one\ntwo three", caret = 0)
    drawn.type("abc")
    drawn.click(7, 4)
    assertEquals("two", drawn.selected())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/923: a version the session doesn't know
   * gives no changes to follow, so the place is found from the two texts.
   */
  @Test
  fun aPlaceOfAnUnknownVersionIsFoundInTheText() {
    val drawn = Drawn("one\ntwo", caret = 0)
    drawn.type("abc")
    for (version in listOf(null, RdDocumentVersion(77, 77))) {
      drawn.click(5, shown = drawn.file.copy(version = version))
      assertEquals(8, drawn.session.caret)
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/923: the actions for several carets. */
  @Test
  fun everyActionWithPlacesFollowsTheText() {
    fun carets(action: EditSession.(EditorFile) -> Unit): List<Triple<Int, Int, Int>> {
      val drawn = Drawn("one\ntwo two", caret = 0)
      drawn.type("abc")
      drawn.act { action(drawn.file) }
      return drawn.session.carets
        .map { Triple(it.offset, it.selectionStart, it.selectionEnd) }
        .sortedBy { it.first }
    }
    assertEquals(
      listOf(Triple(3, 3, 3), Triple(8, 8, 8)),
      carets { caretAction("EditorAddOrRemoveCaret", 5, shown = it) },
    )
    assertEquals(
      listOf(Triple(10, 7, 10), Triple(14, 11, 14)),
      carets { selectRanges(listOf(4..6, 8..10), it) },
    )
    assertEquals(
      listOf(Triple(8, 7, 8), Triple(12, 11, 12)),
      carets { placeCarets(listOf(CaretPlace(5, 4), CaretPlace(9, 8)), it) },
    )
    assertEquals(
      listOf(Triple(8, 8, 8)),
      carets { shown -> moveCarets(listOf(EditorCaret(primary.id, 5, 5, 5)), shown) },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/923: Replace takes the match the user saw,
   * and nothing when that has changed.
   */
  @Test
  fun replaceTakesTheMatchThatWasShown() {
    val drawn = Drawn("one\ntwo", caret = 0)
    drawn.type("abc")
    drawn.act { replace(TextChange(4, "two", "2"), 5, drawn.file) }
    assertEquals("abcone\n2", drawn.session.text)
    drawn.act { replace(TextChange(4, "two", "2"), 5, drawn.file) }
    assertEquals("abcone\n2", drawn.session.text)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/923: the line of a breakpoint. */
  @Test
  fun aLineFollowsAnEnterAboveIt() {
    val drawn = Drawn("one\ntwo", caret = 3)
    drawn.act { enter() }
    assertEquals(2, drawn.session.lineNow(1, drawn.file))
    assertEquals(0, drawn.session.lineNow(0, drawn.file))
  }
}
