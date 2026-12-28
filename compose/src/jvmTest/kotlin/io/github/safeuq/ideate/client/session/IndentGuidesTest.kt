package io.github.safeuq.ideate.client.session

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Expected values follow IntelliJ's `IndentGuides.buildDescriptors` on the same text. */
class IndentGuidesTest {
  private val noComments: (Int) -> Boolean = { false }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/374
   *
   * Method body gets one guide at the method's indent.
   */
  @Test
  fun methodBodyGetsOneGuideAtTheMethodsIndent() {
    // The smoke project's Main.java: class at 0, method at 2, body at 4.
    val text =
      """
      |package demo;
      |
      |public class Main {
      |  public static void main(final String[] arguments) {
      |    final String unused = "never read";
      |    String greeting = "just a simple greeting";
      |    System.out.println(greeting);
      |    System.out.println(greeting.length());
      |  }
      |}
      |"""
        .trimMargin()
    // Level 0 (the class body) gets no guide; the method body is lines 4..7, drawn up to line 8.
    assertEquals(listOf(IndentGuide(2, 3, 8)), IndentGuides.compute(text, noComments))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/374
   *
   * Blank lines inside a block keep its guide.
   */
  @Test
  fun blankLinesInsideABlockKeepItsGuide() {
    val text = "a {\n  b {\n    c\n\n    d\n  }\n}\n"
    // The blank line 3 takes min(top 4, bottom 4) and does not end the block of line 1.
    assertEquals(listOf(IndentGuide(2, 1, 5)), IndentGuides.compute(text, noComments))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/374
   *
   * Blank run before a closing brace stays in the block.
   */
  @Test
  fun blankRunBeforeAClosingBraceStaysInTheBlock() {
    // Line 3 is blank and followed by "  }": IntelliJ gives it the block's indent (topIndent).
    val text = "a {\n  b {\n    c\n\n  }\n}\n"
    assertEquals(listOf(IndentGuide(2, 1, 4)), IndentGuides.compute(text, noComments))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/374
   *
   * Comment lines count as blank.
   */
  @Test
  fun commentLinesCountAsBlank() {
    val text = "a {\n  b {\n    c\n// note\n    d\n  }\n}\n"
    val commentStart = text.indexOf("//")
    val guides =
      IndentGuides.compute(text, isComment = { it in commentStart until commentStart + 7 })
    // Without comment handling the comment at column 0 would close the block at line 3.
    assertEquals(listOf(IndentGuide(2, 1, 5)), guides)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/374
   *
   * Tabs advance to the next tab stop.
   */
  @Test
  fun tabsAdvanceToTheNextTabStop() {
    val text = "a {\n\tb {\n\t\tc\n\t}\n}\n"
    assertEquals(listOf(IndentGuide(4, 1, 3)), IndentGuides.compute(text, noComments, tabSize = 4))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/985
   *
   * Each letter in a large file worked out all guides anew. One behind the indent keeps the list,
   * and so do highlights that arrive without a change of the text.
   */
  @Test
  fun aLetterInALineKeepsTheGuides() {
    val text = "a {\n  b {\n    c // d\n  }\n}\n"
    val comment = text.indexOf("//")
    val before = IndentGuides.after(null, text, listOf(comment..comment + 3), null)
    assertEquals(listOf(IndentGuide(2, 1, 3)), before.guides)
    // `cx // d`
    val typed = text.replaceRange(comment - 1, comment - 1, "x")
    val change = TextChange(text, comment - 1, 0, 1)
    val comments = listOf(comment + 1..comment + 4)
    val after = IndentGuides.after(before, typed, comments, change)
    assertSame(before.guides, after.guides)
    assertSame(before.guides, IndentGuides.after(after, typed, comments.toList(), change).guides)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/985
   *
   * Guides that are kept have to be those that would be computed: after 20,000 random edits of
   * indents, braces, lines and comments, several of them in one change, or with a change that isn't
   * known.
   */
  @Test
  fun keptGuidesAreTheComputedOnes() {
    val random = Random(985)
    var text = "a {\n  b {\n    c\n\n  }\n  /* d\n e */\n}\n".repeat(5)
    var made: IndentGuides.Made? = null
    var kept = 0
    val pieces = listOf("x", "x", "x", "x", " ", "\t", "}", "\n", "/*", "*/", "\n    y {", "")
    fun commentsOf(text: String) =
      Regex("""/\*[\s\S]*?(\*/|$)|//.*""").findAll(text).map { it.range }.toList()
    repeat(20_000) { step ->
      var change: TextChange? = null
      val before = text
      repeat(random.nextInt(3)) {
        val offset = random.nextInt(text.length + 1)
        val removed =
          if (text.length < 200 || random.nextInt(3) > 0) 0
          else minOf(random.nextInt(if (text.length > 600) 40 else 4), text.length - offset)
        val inserted = pieces.random(random)
        text = text.replaceRange(offset, offset + removed, inserted)
        change =
          change?.then(offset, removed, inserted.length)
            ?: TextChange(before, offset, removed, inserted.length)
      }
      // The comments' marks come a moment after the text as well.
      val comments = commentsOf(text)
      val known = change.takeIf { random.nextInt(10) > 0 }
      val next = IndentGuides.after(made, text, comments, known)
      val computed = IndentGuides.compute(text, { at -> comments.any { at in it } })
      assertEquals(computed, next.guides, "step $step")
      if (made != null && next.guides === made?.guides) kept++
      made = next
    }
    assertTrue(kept > 4_000, "kept only $kept times")
  }
}
