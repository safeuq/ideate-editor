package io.github.safeuq.ideate.client.session

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Every key press read the whole file to find its lines and the longest one.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/640
 */
class DocumentLinesTest {
  private fun DocumentLines.all() = (0 until count).map { starts[it] to columns(it, 1.7f) }

  /**
   * After any edit the lines are the ones a new reading finds: a wrong line start would put clicks
   * and carets in the wrong place. Typing and deleting anywhere and at both ends, several carets,
   * undo and a whole new text, with the edit's place known or found by comparing.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/640
   */
  @Test
  fun anEditedTextHasTheLinesOfANewOne() {
    val random = Random(640)
    val pieces = listOf("", "x", "\n", "中文", "a\nb\n\nc", "\n\n", "word ".repeat(20))
    var text = "first\nsecond 中\n\nlast"
    var lines = DocumentLines.of(text)
    repeat(5000) { round ->
      val before = text
      var change: TextChange? = null
      fun edit(start: Int, removed: Int, inserted: String) {
        change =
          change?.then(start, removed, inserted.length)
            ?: TextChange(before, start, removed, inserted.length)
        text = text.replaceRange(start, start + removed, inserted)
      }
      fun removable(start: Int) = random.nextInt(minOf(text.length - start, 40) + 1)
      val kind = random.nextInt(8)
      when (kind) {
        0 -> edit(0, removable(0), pieces.random(random))
        1 -> edit(text.length, 0, pieces.random(random))
        2 -> removable(maxOf(0, text.length - 40)).let { edit(text.length - it, it, "") }
        // Several carets type the same, the last one first.
        3 -> {
          val typed = pieces.random(random)
          List(3) { random.nextInt(text.length + 1) }
            .sortedDescending()
            .forEach {
              edit(it, 0, typed)
            }
        }
        4 ->
          edit(0, text.length, List(random.nextInt(30)) { pieces.random(random) }.joinToString(""))
        else ->
          repeat(1 + random.nextInt(3)) {
            val start = random.nextInt(text.length + 1)
            edit(start, removable(start), pieces.random(random))
          }
      }
      val linesBefore = lines
      lines = DocumentLines.of(text, lines, change.takeIf { round % 3 > 0 })
      val fresh = DocumentLines.of(text)
      assertEquals(fresh.all(), lines.all(), "round $round, kind $kind")
      assertEquals(fresh.all().maxOf { it.second }, lines.longest(1.7f))
      // Undo brings the text before back; nothing says where it changed.
      val undone = DocumentLines.of(before, lines)
      assertEquals(linesBefore.all(), undone.all(), "undo of round $round, kind $kind")
      if (kind == 5) {
        text = before
        lines = undone
      }
    }
  }

  /**
   * Only the edited line is read: a character that differs elsewhere, which no edit told of, is not
   * seen. The next longest line is still found when the longest one gets shorter.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/640
   */
  @Test
  fun onlyTheEditedLineIsRead() {
    val before = "the longest line\nab\nsecond line"
    val lines = DocumentLines.of(before)
    assertEquals(16, lines.longest(2f))
    val edited = DocumentLines.of("line\n中b\nsecond line", lines, TextChange(before, 0, 12, 0))
    assertEquals(listOf(0 to 4, 5 to 2, 8 to 11), edited.all())
    assertEquals(11, edited.longest(2f))
  }

  /**
   * Two texts longer than a block of the comparison, with an edit at each place around its edges.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/640
   */
  @Test
  fun aComparisonFindsTheEdit() {
    val text = (0 until 2500).joinToString("") { "$it," }
    for (start in listOf(0, 1, 4095, 4096, 4097, 8192, text.length - 1, text.length)) {
      val change = TextChange.between(text, text.replaceRange(start, start, "#"))
      assertEquals(
        listOf(start, 0, 1),
        listOf(change.start, change.removedLength, change.insertedLength),
      )
    }
    val same = TextChange.between(text, text)
    assertEquals(listOf(0, 0), listOf(same.removedLength, same.insertedLength))
  }

  /**
   * The width of the longest line counts its tabs, also after an edit of another line.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/799
   */
  @Test
  fun tabsCountForTheLongestLine() {
    val before = "ab\n\t\tcd\nabcdefg"
    val lines = DocumentLines.of(before)
    assertEquals(10, lines.longest(2f, tabSize = 4))
    val edited = DocumentLines.of("a\n\t\tcd\nabcdefg", lines, TextChange(before, 1, 1, 0))
    assertEquals(10, edited.longest(2f, tabSize = 4))
    assertEquals(18, edited.longest(2f, tabSize = 8))
  }

  /**
   * The text after an edit, at both ends and in the middle, is what `replaceRange` makes.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/911
   */
  @Test
  fun anEditOfTheTextIsAsReplaceRange() {
    val text = "ab\ncd"
    for (start in 0..text.length) for (end in start..text.length) for (typed in
      listOf("", "xy")) assertEquals(
      text.replaceRange(start, end, typed),
      text.replaced(start, end, typed),
    )
  }
}
