package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.session.EditSession.TextEdit
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTimedValue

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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/653
   *
   * Any edits leave the runs of characters that were put in, as marking each character shows.
   */
  @Test
  fun thePlacesAreTheRunsOfTypedCharacters() {
    val random = Random(653)
    repeat(2_000) { round ->
      val before = "0123456789\n0123456789"
      val typed = MutableList(before.length) { false }
      var text = before
      val edits =
        List(random.nextInt(1, 12)) {
          val offset = random.nextInt(text.length + 1)
          val removed = random.nextInt(minOf(5, text.length - offset + 1))
          val inserted = "abc".take(random.nextInt(4))
          text = text.replaceRange(offset, offset + removed, inserted)
          repeat(removed) { typed.removeAt(offset) }
          typed.addAll(offset, inserted.map { true })
          TextEdit(offset, removed, inserted.length)
        }
      val runs =
        typed.indices
          .filter { typed[it] && (it == 0 || !typed[it - 1]) }
          .map { start ->
            val end = (start until typed.size).firstOrNull { !typed[it] } ?: typed.size
            val line = 1 + text.take(start).count { it == '\n' }
            LostEdit("Main.java", line, text.substring(start, end))
          }
      assertEquals(
        runs.ifEmpty { listOf(LostEdit("Main.java")) },
        lostEditsOf("Main.java", text, edits),
        "round $round: $edits",
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/653
   *
   * 20 letters at 1000 carets: typing waits for this once a second.
   */
  @Test
  fun manyCaretsDoNotHoldUpTyping() {
    val line = "int value = 1;\n"
    val edits =
      (0 until 20).flatMap { letter ->
        (0 until 1000).map { caret -> TextEdit(caret * (line.length + letter + 1) + letter, 0, 1) }
      }
    val text = ("x".repeat(20) + line).repeat(1000)
    val (places, time) = measureTimedValue { lostEditsOf("Main.java", text, edits) }
    assertEquals(List(1000) { LostEdit("Main.java", it + 1, "x".repeat(20)) }, places)
    assertTrue(time < 500.milliseconds, "$time")
  }
}
