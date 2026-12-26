package io.github.safeuq.ideate.client.session

import java.lang.management.ManagementFactory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Long lines broken into rows; every character and both signs are 1 px wide. */
class SoftWrapsTest {
  private fun lines(
    text: String,
    width: Float,
    folds: List<FoldRegion> = emptyList(),
    hints: Map<Int, Float> = emptyMap(),
    customIndent: Int? = 0,
  ): VisualLines {
    val starts = listOf(0) + text.indices.filter { text[it] == '\n' }.map { it + 1 }
    return SoftWraps(text, width, 1f, 1f, customIndent, hints).rows(starts.toIntArray(), folds)
  }

  private fun VisualLines.texts(text: String) = rows.map { it.text(text) }

  /**
   * A break after the blank nearest to the edge, else at a sign, else in the word. The next rows
   * start at the line's own indent and one sign further.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/602
   */
  @Test
  fun aLongLineIsBrokenByIntelliJsRules() {
    val call = "    call(first, second);\nshort"
    val rows = lines(call, 20f)
    assertEquals(listOf("    call(first, ", "second);", "short"), rows.texts(call))
    assertEquals(listOf(null, SoftWrap(16, 5f), null), rows.rows.map { it.wrap })
    assertEquals(listOf(true, false, false), rows.rows.map { it.endsWithWrap })
    assertEquals(3f, lines("  a bbbbbb", 8f).rows[1].wrap?.indent)
    assertEquals(5f, lines("  a bbbbbb", 8f, customIndent = 2).rows[1].wrap?.indent)
    assertEquals(1f, lines("  a bbbbbb", 8f, customIndent = null).rows[1].wrap?.indent)

    val dots = "a".repeat(5) + "." + "b".repeat(20)
    assertEquals("a".repeat(5), lines(dots, 20f).texts(dots).first())
    val word = "a".repeat(30)
    assertEquals(listOf(19, 11), lines(word, 20f).texts(word).map { it.length })
    assertEquals(listOf(word), lines(word, 30f).texts(word))
  }

  /**
   * The rows JetBrains Client 263.7307 shows for the same text: view 362 px less the scroll bar's
   * 14, characters 7.8 px, signs 7 px (docs/plans/soft-wraps.md).
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/602
   */
  @Test
  fun theRowsAreThoseOfJetBrainsClient() {
    val sentence =
      "Soft wraps break a long line of text into several rows on the screen, without changing " +
        "the file (see docs/plans), so nothing has to be scrolled sideways. "
    fun rows(text: String) =
      SoftWraps(text, 348f, 7.8f, 7f).rows(intArrayOf(0), emptyList()).texts(text)
    assertEquals(
      listOf(
        "Soft wraps break a long line of text into ",
        "several rows on the screen, without ",
        "changing the file (see docs/plans), so ",
        "nothing has to be scrolled sideways. Soft ",
        "wraps break a long line of text into ",
      ),
      rows(sentence.repeat(3)).take(5),
    )
    assertEquals(
      listOf(
        "  - an indented item: Soft wraps break a ",
        "long line of text into several rows on ",
        "the screen, without changing the file ",
        "(see docs/plans), so nothing has to be ",
        "scrolled sideways. ",
      ),
      rows("  - an indented item: $sentence"),
    )
    assertEquals(listOf(43, 42, 42, 42, 42, 42, 42, 5), rows("x".repeat(300)).map { it.length })
  }

  /**
   * A fold goes to the next row as a whole, a hint with the character behind it.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/602
   */
  @Test
  fun foldsAndHintsAreNotBroken() {
    val text = "aaaa bbbbbbbb {\n  body\n} cc"
    val fold = FoldRegion(1, 14, 24, "{...}", expanded = false)
    val folded = lines(text, 16f, listOf(fold))
    assertEquals(listOf("aaaa bbbbbbbb ", "{...} cc"), folded.texts(text))
    assertEquals(listOf(0, 0), folded.rows.map { it.firstLine })
    assertEquals(1, folded.visualRowOf(26))

    val hinted = "aaaa bb cc"
    assertEquals(listOf(hinted), lines(hinted, 10f).texts(hinted))
    assertEquals(
      listOf("aaaa bb ", "cc"),
      lines(hinted, 10f, hints = mapOf(8 to 4f)).texts(hinted),
    )
  }

  /**
   * Any text at any width: the rows are the text, none is wider than the view unless it holds one
   * character, a pair is never split, and every offset finds its row and column again.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/602
   */
  @Test
  fun everyOffsetIsFoundOnItsRow() {
    val random = Random(602)
    val alphabet = listOf("a", "b", "Z", "_", " ", "  ", "\t", ".", ",", "(", ")", "\n", "😀", "中")
    repeat(300) { round ->
      val text = (0 until 120).joinToString("") { alphabet.random(random) }
      val width = random.nextInt(0, 30) + 0.5f
      val visual = lines(text, width)
      val rows = visual.rows
      assertEquals(
        text.replace("\n", ""),
        rows.joinToString("") { it.text(text) },
        "round $round",
      )
      rows.forEachIndexed { index, row ->
        val shown = row.text(text)
        val wide = (row.wrap?.indent ?: 0f) + shown.length
        assertTrue(wide <= width || shown.codePointCount(0, shown.length) <= 1, "$round: '$shown'")
        assertTrue(shown.isEmpty() || !shown.first().isLowSurrogate(), "$round: '$shown'")
        for (offset in row.start..row.end) {
          val atWrap = offset == row.end && row.endsWithWrap
          assertEquals(index, visual.visualRowOf(offset, beforeWrap = atWrap))
          if (atWrap) assertEquals(index + 1, visual.visualRowOf(offset))
          assertEquals(offset, row.offsetAt(row.columnOf(offset)))
        }
      }
    }
  }

  /**
   * A letter typed into a large file makes the rows of its line, not those of all 30,000. Rows made
   * anew took several MB for each letter, and collecting them took most of a tablet's time.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/911
   */
  @Test
  fun aLetterInALargeFileTakesLittleMemory() {
    val lines = 30_000
    val line = "amber river stone cloud forest window\n"
    val before = line.repeat(lines - 1) + "end"
    val after = before + "x"
    val starts = IntArray(lines) { it * line.length }
    val previous = SoftWraps(before, 20f, 1f, 1f).also { it.rows(starts, emptyList()) }
    val change = TextChange(before, before.length, 0, 1)
    val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
    val allocatedBefore = threads.currentThreadAllocatedBytes
    val visual =
      SoftWraps(after, 20f, 1f, 1f, previous = previous, change = change).rows(starts, emptyList())
    assertEquals("endx", visual.text(visual.rowCount - 1, after))
    val allocated = threads.currentThreadAllocatedBytes - allocatedBefore
    assertTrue(allocated < 1_500_000, "$allocated bytes for one letter")
  }

  /**
   * After any edit, with folds and hints that come, go and change, the rows are those of the new
   * text wrapped afresh.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/602
   */
  @Test
  fun anEditGivesTheRowsOfAFreshWrap() {
    val random = Random(6022)
    fun words(count: Int) =
      (0 until count).joinToString("") { listOf("ab ", "c", ", ", "\n", "(d)").random(random) }
    // Long enough for the blocks the texts are compared in.
    var text = words(6000)
    var hints = emptyMap<Int, Float>()
    var folds = emptyList<FoldRegion>()
    var previous: SoftWraps? = null
    val wide = lazyOf(1.7f)
    repeat(500) { round ->
      val start = random.nextInt(text.length + 1)
      val end = minOf(text.length, start + random.nextInt(8))
      // The first wide character comes and the last one goes within the run.
      val typed = words(random.nextInt(4)) + if (round in 100..200) "中" else ""
      if (round == 300) text = text.replace("中", "")
      val moved = typed.length - (end - start)
      text = text.replaceRange(start, end, typed)
      fun move(offset: Int) = if (offset <= start) offset else maxOf(start, offset + moved)
      hints = hints.entries.associate { move(it.key) to it.value }
      if (round % 3 == 0) hints = hints + (random.nextInt(text.length + 1) to 1f + round % 4)
      if (hints.size > 20) hints = hints - hints.keys.random(random)
      folds =
        if (round % 5 == 0 && text.length > 10) {
          val from = random.nextInt(text.length - 10)
          listOf(FoldRegion(1, from, from + 2 + random.nextInt(8), "...", expanded = false))
        } else {
          folds
            .map { it.copy(start = move(it.start), end = move(it.end)) }
            .filter { it.end > it.start }
        }
      val starts =
        (listOf(0) + text.indices.filter { text[it] == '\n' }.map { it + 1 }).toIntArray()
      val wraps = SoftWraps(text, 14f, 1f, 1f, 0, hints, previous, wide)
      assertEquals(
        SoftWraps(text, 14f, 1f, 1f, 0, hints, null, wide).rows(starts, folds).rows,
        wraps.rows(starts, folds).rows,
        "round $round",
      )
      previous = wraps
    }
  }

  /**
   * Chinese, Japanese and Korean characters are wider than a column, and a row of them went past
   * the right edge, where nothing can be scrolled to.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/624
   */
  @Test
  fun wideCharactersCountWithTheirOwnWidth() {
    fun rows(text: String) =
      SoftWraps(text, 100f, 8f, 7f, wideWidth = lazyOf(13f))
        .rows(intArrayOf(0), emptyList())
        .texts(text)
        .map { it.length }
    // 91 and the sign's 7 fit into 100. A middle row has a sign on both sides, the last only one.
    assertEquals(listOf(7, 6, 7), rows("中".repeat(20)))
    assertEquals(listOf(7, 6, 7), rows("한".repeat(20)))
    assertEquals(listOf(7), rows("カ".repeat(7)))
    assertEquals(listOf(12), rows("x".repeat(12)))
  }

  /**
   * Consoles and previews have a setting of their own, off by default; the sides of a diff and
   * embedded fields are never wrapped.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/602
   */
  @Test
  fun eachKindOfEditorHasItsOwnSetting() {
    fun wrapped(settings: SoftWrapSettings, toggled: Boolean? = null, longestLine: Int = 10) =
      EditorKind.entries.filter { settings.isWrapped("notes.md", toggled, longestLine, it) }
    assertEquals(listOf(EditorKind.MAIN_EDITOR), wrapped(SoftWrapSettings()))
    assertEquals(
      listOf(EditorKind.CONSOLE, EditorKind.PREVIEW),
      wrapped(SoftWrapSettings(masks = null, consoles = true, previews = true)),
    )
    val all = listOf(EditorKind.MAIN_EDITOR, EditorKind.CONSOLE, EditorKind.PREVIEW)
    assertEquals(all, wrapped(SoftWrapSettings(), toggled = true))
    assertEquals(all, wrapped(SoftWrapSettings(), toggled = false, longestLine = 100_001))
  }

  /**
   * The masks decide until the user switches this editor; a very long line is always wrapped.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/602
   */
  @Test
  fun theFileNameTheUserAndTheLengthDecide() {
    val settings = SoftWrapSettings()
    assertTrue(settings.isWrapped("notes.md", toggled = null, longestLine = 10))
    assertTrue(!settings.isWrapped("Main.java", toggled = null, longestLine = 10))
    assertTrue(!settings.isWrapped("notesXmd", toggled = null, longestLine = 10))
    assertTrue(!settings.isWrapped("notes.md", toggled = false, longestLine = 10))
    assertTrue(settings.isWrapped("Main.java", toggled = true, longestLine = 10))
    assertTrue(settings.isWrapped("min.js", toggled = false, longestLine = 100_001))
    assertTrue(!SoftWrapSettings(masks = null).isWrapped("notes.md", null, 10))
    assertTrue(SoftWrapSettings(masks = "*").isWrapped("Main.java", null, 10))
    assertTrue(SoftWrapSettings(masks = " ;a?.txt").isWrapped("ab.txt", null, 10))
  }

  /**
   * A line's change marker covers all its rows.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/602
   */
  @Test
  fun aLineHasAFirstAndALastRow() {
    val visual = lines("short\n" + "word ".repeat(10) + "\nend", 20f)
    val last = visual.rowCount - 1
    assertTrue(last > 3)
    assertEquals(listOf(0, 1, last), (0..2).map(visual::rowOfLine))
    assertEquals(listOf(0, last - 1, last), (0..2).map(visual::lastRowOfLine))
  }

  /**
   * A tab takes the room up to its stop: three of them and "ab" are 14 wide, not 5.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/799
   */
  @Test
  fun aTabTakesTheRoomUpToItsStop() {
    fun rows(text: String) =
      SoftWraps(text, 13f, 1f, 1f, tabSize = 4).rows(intArrayOf(0), emptyList()).texts(text)
    assertEquals(listOf("\t\ta b"), rows("\t\ta b"))
    assertEquals(2, rows("\t\t\tab").size)
    // Behind three characters a tab is one wide.
    assertEquals(listOf("abc\tabc\tabc\t"), rows("abc\tabc\tabc\t"))
  }
}
