package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.session.EditSession.TextEdit
import kotlin.test.Test
import kotlin.test.assertEquals

class LostEditsOfTest {
  /** The edits as the editor makes them, and what they leave of [before]. */
  private fun lost(before: String, vararg changes: Triple<Int, Int, String>): List<LostEdit> {
    var text = before
    val edits = changes.map { (offset, removed, inserted) ->
      text = text.replaceRange(offset, offset + removed, inserted)
      TextEdit(offset, removed, inserted.length)
    }
    return lostEditsOf("Main.java", text, edits)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/530
   *
   * Letters typed one after another are one text, less what Backspace took back.
   */
  @Test
  fun lettersTypedInARowAreOneText() {
    assertEquals(
      listOf(LostEdit("Main.java", 2, "foo")),
      lost(
        "one\ntwo\n",
        Triple(4, 0, "f"),
        Triple(5, 0, "o"),
        Triple(6, 0, "x"),
        Triple(6, 1, ""),
        Triple(6, 0, "o"),
      ),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/530
   *
   * Two places of a file are two texts, each with its line in the text as it is now.
   */
  @Test
  fun eachPlaceHasItsLine() {
    assertEquals(
      listOf(LostEdit("Main.java", 1, "a\nb"), LostEdit("Main.java", 3, "end")),
      lost("one\ntwo", Triple(7, 0, "end"), Triple(0, 0, "a\nb")),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/530
   *
   * An edit inside a typed text changes that text; one that only removes names the file.
   */
  @Test
  fun removedTextIsNotKept() {
    assertEquals(
      listOf(LostEdit("Main.java", 1, "abXef")),
      lost("", Triple(0, 0, "abcdef"), Triple(2, 2, "X")),
    )
    assertEquals(listOf(LostEdit("Main.java")), lost("one two", Triple(3, 4, "")))
    assertEquals(
      listOf(LostEdit("Main.java")),
      lost("one", Triple(3, 0, "x"), Triple(2, 2, "")),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/530
   *
   * A large paste is cut, not through an emoji, and says so.
   */
  @Test
  fun aLargePasteIsShortened() {
    val most = LostEdit.MAX_KEPT_CHARACTERS
    val (kept, second) =
      lost("\n", Triple(0, 0, "a".repeat(most - 1) + "\uD83D\uDE00 rest"), Triple(most + 7, 0, "b"))
    assertEquals("a".repeat(most - 1), kept.text)
    assertEquals(true, kept.shortened)
    assertEquals(LostEdit("Main.java", 2, "b"), second)
    assertEquals(false, lost("", Triple(0, 0, "a".repeat(most))).single().shortened)
  }
}
