package io.github.safeuq.ideate.client.session

import com.intellij.diff.util.Side
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Editing a merge's result, which the backend doesn't know (docs/plans/merge-window.md).
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/690
 */
class OwnTextEditorTest {
  private val model =
    MergeModel(left = "one\nleft two\nthree", base = "one\ntwo\nthree", right = "one\ntwo\nthree")
  private val edits = mutableListOf<List<OwnEdit>>()
  private val editor =
    OwnTextEditor(
      model.state.value.text,
      edited = {
        edits += it
        model.edit(it)
      },
    )

  private fun assertText(expected: String) {
    assertEquals(expected, editor.session.text)
    assertEquals(expected, model.state.value.text)
  }

  @Test
  fun typingAndDeletingWorkAsInATab() {
    editor.act { moveCaret(3) }
    "!?".forEach { editor.act { type(it) } }
    assertText("one!?\ntwo\nthree")
    editor.act { backspace() }
    editor.act { enter() }
    editor.act { paste("a\nb") }
    assertText("one!\na\nb\ntwo\nthree")
    editor.act { moveCaret(4, anchor = 0) }
    editor.act { delete() }
    assertText("\na\nb\ntwo\nthree")
    editor.act { deleteToWord("EditorDeleteToWordEnd", toStart = false, camelWords = false) }
    assertEquals(0, editor.session.caret)
  }

  @Test
  fun anActionAtSeveralCaretsIsOneStepOfTheMerge() {
    editor.act { selectRanges(listOf(0..0, 4..4, 8..8)) }
    editor.act { type('X') }
    assertText("Xne\nXwo\nXhree")
    assertEquals(3, edits.single().size)
    assertEquals(1 to 2, model.state.value.changes.single().let { it.start to it.end })
    model.undo()
    editor.show(model.state.value.text)
    assertText("one\ntwo\nthree")
  }

  @Test
  fun aTextTheMergeChangedShowsAndIsNoEditOfTheUser() {
    editor.act { moveCaret(0) }
    model.accept(0, Side.LEFT)
    editor.show(model.state.value.text)
    assertText("one\nleft two\nthree")
    assertEquals(emptyList(), edits)
    // Behind what is new, as a paste leaves it.
    assertEquals("one\nleft ".length, editor.session.caret)
    editor.act { type('!') }
    assertText("one\nleft !two\nthree")
    // Nothing waits for an answer.
    assertEquals(null, editor.session.unconfirmed("path", savedHash = null, project = null))
  }

  /**
   * An arrow's click in the gutter leaves the caret where it is, so the Result doesn't scroll to
   * the end of what came in (`CaretImpl.updateCaretPosition`).
   */
  @Test
  fun aSideThatIsTakenLeavesTheCaretWhereItIs() {
    fun caretAfter(caret: Int, text: String): Int {
      val own = OwnTextEditor("one\ntwo\nthree", edited = {})
      own.act { moveCaret(caret) }
      own.show(text, keepsCaret = true)
      return own.session.caret
    }
    assertEquals(2, caretAfter(2, "one\nleft two\nthree"))
    // At the place where the text comes in, and behind it.
    assertEquals(4, caretAfter(4, "one\nleft two\nthree"))
    assertEquals(13, caretAfter(8, "one\nleft two\nthree"))
    // In the text that goes: no further than the end of the new one.
    assertEquals(5, caretAfter(6, "one\nX\nthree"))
    assertEquals(6, caretAfter(6, "one\nleft\nthree"))
  }

  @Test
  fun anEmptyText() {
    val empty = OwnTextEditor("", edited = {})
    empty.act { type('a') }
    empty.show("")
    empty.act { enter() }
    assertEquals("\n", empty.session.text)
  }
}
