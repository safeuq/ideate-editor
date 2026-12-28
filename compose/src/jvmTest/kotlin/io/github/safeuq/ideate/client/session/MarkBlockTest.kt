package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.DiffMarkerType
import io.github.safeuq.ideate.client.ui.HighlightsByLine
import io.github.safeuq.ideate.client.ui.onExecutionLine
import java.lang.management.ManagementFactory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** What the blocks of [DocumentMarks] answer, against one plain list of the same marks. */
class MarkBlockTest {
  private val scheme = scheme(0xFFFFFFFF)

  private fun scheme(background: Long) =
    EditorScheme(
      "Test",
      listOf(
        mapOf(
          "TEXT" to TextStyle(foreground = 0xFF080808, background = background),
          "WARNING_ATTRIBUTES" to TextStyle(errorStripeColor = 0xFFEBC700),
        ),
      ),
      listOf(emptyMap()),
      emptyMap(),
    )

  private fun mark(id: Long, start: Int, end: Int, layer: Int = 0) =
    ClientSession.RawHighlight(
      id,
      start,
      end,
      layer,
      emptyList(),
      emptyList(),
      null,
      false,
      "Test",
    )

  /** One of each sort the session or the screen looks for. */
  private fun markOfKind(kind: Int, mark: ClientSession.RawHighlight, block: Boolean) =
    when (kind) {
      0 -> mark.copy(end = mark.start, hint = InlineHint("e:", InlineHint.Kind.PLAIN))
      1 -> mark.copy(codeVision = CodeVisionEntry("usages", "2 usages"))
      2 ->
        mark.copy(
          info =
            HighlightInfo(
              "WARNING",
              300,
              "text ${mark.id}",
              "tip ${mark.id % 7}",
              null,
              null,
              false,
              false,
            ),
        )
      3 -> mark.copy(keyChains = listOf(listOf("JAVA_DOC", "DEFAULT_DOC_COMMENT")))
      4 -> mark.copy(keyChains = listOf(listOf("DEFAULT_STRING")))
      5 -> mark.copy(keyChains = listOf(listOf("STICKY_LINE_MARKER")))
      6 -> mark.copy(gutterIcon = GutterIcon(mark.start, listOf("a.svg")))
      7 -> mark.copy(changeType = 1)
      8 -> mark.copy(fold = FoldRegion(mark.id, mark.start, mark.end, "...", true))
      9 -> mark.copy(diffMark = DiffMark(DiffMarkerType.MODIFIED, block))
      10 -> mark.copy(link = true)
      else -> mark
    }

  private val order = compareBy<ClientSession.RawHighlight>({ it.layer }, { it.start })

  private fun DocumentMarks.ids(length: Int) = inOrder(length) { true }.map { it.id }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/928
   *
   * Every part of the screen went through all marks of a file at each letter. Each question they
   * ask the blocks instead has to give what a plain list gives: after 5,000 edits and changes, with
   * marks that arrive between two letters, and in enough blocks that they split and run empty.
   */
  @Test
  fun everyQuestionGivesWhatAPlainListGives() {
    val random = Random(9282)
    val marks = DocumentMarks()
    marks.scheme = scheme
    val names = listOf("document", "document", "document", "editor#1")
    val plain = LinkedHashMap<Pair<String, Long>, ClientSession.RawHighlight>()
    var text = "0123456789012345678\n".repeat(300)
    var earlier: Pair<List<Highlight>, List<Highlight>>? = null
    repeat(5_000) { step ->
      when (random.nextInt(10)) {
        // As the analysis sends them, many at once.
        in 0..2 ->
          repeat(random.nextInt(8)) {
            val name = names.random(random)
            val id = random.nextLong(2_500)
            val start = random.nextInt(text.length + 1)
            val reach = if (random.nextInt(20) == 0) text.length else 25
            val end = minOf(start + random.nextInt(reach + 1), text.length)
            val sort = random.nextInt(14)
            val mark =
              markOfKind(sort, mark(id, start, end, random.nextInt(4)), random.nextBoolean())
            marks.markup(name)[id] = mark
            plain[name to id] = mark
          }
        3 ->
          repeat(random.nextInt(8)) {
            val key = names.random(random) to random.nextLong(2_500)
            assertEquals(plain.remove(key), marks.markup(key.first).remove(key.second))
          }
        else -> {
          val offset = random.nextInt(text.length + 1)
          val removed =
            if (text.length < 4_000 || random.nextInt(4) > 0) 0
            else minOf(random.nextInt(60), text.length - offset)
          val inserted =
            if (text.length > 9_000) "" else listOf("a", "b\n", "  ", "").random(random)
          text = text.replaceRange(offset, offset + removed, inserted)
          val edit =
            EditSession.TextEdit(offset, removed, inserted.length, blank = inserted.isBlank())
          marks.move(listOf(edit))
          plain.entries.forEach { it.setValue(it.value.shifted(listOf(edit))) }
        }
      }
      if (step % 25 != 0) return@repeat
      val raw = plain.values.sortedWith(order)
      val shown = marks.shown(text.length) { true }
      assertEquals(raw, shown.all(), "all at step $step")
      for (kind in RawKind.entries) {
        assertEquals(raw.filter(kind.has), shown.ofKind(kind), "$kind at step $step")
        assertEquals(raw.filterNot(kind.has), shown.without(kind).all(), "no $kind at step $step")
      }
      val drawn = DiffMarks.toHighlights(raw, scheme)
      val over = listOf(Highlight(-1, 5, 50, 0, TextStyle(errorStripeColor = 1)))
      val asked = shown.highlights(scheme).with(over)
      val all = drawn + over
      for (kind in MarkKind.entries) assertEquals(
        all.filter(kind.has),
        asked.ofKind(kind),
        "$kind at step $step",
      )
      repeat(5) {
        val from = random.nextInt(text.length + 1)
        val to = minOf(from + random.nextInt(60), text.length)
        val expected = all.filter { it.start <= to && it.end >= from }
        assertEquals(expected, asked.touching(from, to), "$from..$to at step $step")
        assertEquals(ProblemsView.problemsAt(all, from), ProblemsView.problemsAt(asked, from))
      }
      // Issue 985: the scopes for sticky lines, as a list and at some rows.
      val scopes =
        raw
          .filter(RawKind.STICKY_LINE.has)
          .map { StickyRange(it.start, it.end) }
          .distinct()
          .sortedBy { it.start }
      val sticky = shown.stickyRanges()
      val top = random.nextInt(text.length + 1)
      assertEquals(
        scopes.filter { it.start <= top + 60 && it.end >= top }.toSet(),
        sticky.stickyTouching(top, top + 60).toSet(),
        "sticky at $top, step $step",
      )
      assertEquals(scopes.toSet(), sticky.toSet(), "sticky at step $step")
      assertEquals(scopes.map { it.start }, sticky.map { it.start }, "sticky at step $step")
      assertEquals(
        ProblemsView.statusItems(all, emptyList()),
        ProblemsView.statusItems(asked, emptyList()),
      )
      assertEquals(
        ProblemsView.highlightingProblems(text, all),
        ProblemsView.highlightingProblems(text, asked),
      )
      checkLines(all, asked, DocumentLines.of(text), random, step)
      assertEquals(all, asked.toList(), "as a list at step $step")
      // A state that is shown stays as it is, whatever comes after it.
      earlier?.let { (then, its) -> assertEquals(then, its.toList(), "changed before step $step") }
      earlier = all to asked
    }
    assertTrue(plain.size > 4 * MarkBlock.SIZE, "only ${plain.size} marks")
  }

  /** The lists by line, against all lines filled in one pass as it was before. */
  private fun checkLines(
    all: List<Highlight>,
    asked: List<Highlight>,
    lines: DocumentLines,
    random: Random,
    step: Int,
  ) {
    val byLine = HashMap<Int, MutableList<Highlight>>()
    for (highlight in all) {
      if (highlight.end <= highlight.start && !highlight.wholeLines) continue
      val last = if (highlight.wholeLines) highlight.end else highlight.end - 1
      for (line in lines.lineOf(highlight.start)..lines.lineOf(last)) byLine
        .getOrPut(line) { mutableListOf() }
        .add(highlight)
    }
    val executionLine = random.nextInt(lines.count)
    val answers = HighlightsByLine(asked, lines, executionLine, HashMap())
    for (line in 0 until lines.count) {
      val expected = byLine[line].orEmpty()
      assertEquals(
        if (line == executionLine) onExecutionLine(expected) else expected,
        answers[line],
        "line $line at step $step",
      )
    }
    val first = random.nextInt(lines.count)
    val rows = first..minOf(first + 4, lines.count - 1)
    if (executionLine !in rows)
      assertEquals(
        rows.flatMap { byLine[it].orEmpty() }.toSet(),
        answers.of(rows).toSet(),
        "lines $rows at step $step",
      )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/928
   *
   * A letter far from a block only counts up its shift. At a block's first and last mark, and in a
   * text that is deleted over two blocks, each mark has to move by the rule for one mark.
   */
  @Test
  fun editsAtTheEdgesOfABlock() {
    // Two blocks: 0..255 with marks at 0, 10, …, 2550 and 256..511 from 2560 on.
    val count = 2 * MarkBlock.SIZE
    val edge = MarkBlock.SIZE * 10
    val sorted = (0 until count).map { mark(it.toLong(), it * 10, it * 10 + 5) }
    val places =
      listOf(0, 1, edge - 10, edge - 6, edge - 5, edge - 4, edge - 1, edge, edge + 1, count * 10)
    for (offset in places) for (removed in listOf(0, 1, 5, 30)) for (inserted in listOf(0, 1, 7)) {
      if (offset + removed > count * 10) continue
      val marks = DocumentMarks()
      sorted.forEach { marks.markup("document")[it.id] = it }
      marks.inOrder(count * 10) { true }
      val edits = listOf(EditSession.TextEdit(offset, removed, inserted))
      marks.move(edits)
      assertEquals(
        sorted.map { it.shifted(edits) },
        marks.inOrder(count * 10 + inserted) { true },
        "$removed for $inserted at $offset",
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/928
   *
   * A class body's mark starts in the first block and ends behind the last: it is found in every
   * line between, and grows with a letter there.
   */
  @Test
  fun aMarkLongerThanItsBlock() {
    val marks = DocumentMarks()
    val document = marks.markup("document")
    marks.scheme = scheme
    document[-1] = mark(-1, 3, 9_000)
    for (id in 0L until 900L) document[id] = mark(id, id.toInt() * 10 + 4, id.toInt() * 10 + 5)
    fun at(offset: Int) =
      marks.shown(9_100) { true }.highlights(scheme).touching(offset, offset).map { it.id }
    assertEquals(listOf(-1L), at(8_507))
    marks.move(listOf(EditSession.TextEdit(8_507, 0, 1)))
    assertEquals(9_001, document[-1]?.end)
    assertEquals(3, document[-1]?.start)
    assertEquals(listOf(-1L), at(9_001))
    assertEquals(emptyList(), at(9_002))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/928
   *
   * Marks arrive while letters are typed, between blocks that have already moved, and one that is
   * changed or removed then is found at its new place.
   */
  @Test
  fun marksThatArriveBetweenLetters() {
    val marks = DocumentMarks()
    val document = marks.markup("document")
    for (id in 0L until 600L) document[id] = mark(id, id.toInt() * 10, id.toInt() * 10 + 5)
    val letter = listOf(EditSession.TextEdit(3, 0, 1))
    marks.move(letter)
    document[1_000] = mark(1_000, 4_006, 4_008)
    marks.move(letter)
    document[500] = mark(500, 5_002, 5_009)
    assertEquals(mark(450, 4_502, 4_507), document.remove(450))
    marks.move(letter)
    val ids = marks.ids(7_000)
    assertEquals(listOf(400L, 1_000L, 401L), ids.subList(400, 403))
    assertEquals(600, ids.size)
    assertEquals(mark(1_000, 4_008, 4_010), document[1_000])
    assertEquals(mark(500, 5_003, 5_010), document[500])
    assertEquals(mark(599, 5_993, 5_998), document[599])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/928
   *
   * Typed and taken back, every mark is where it was, and a state drawn before is equal to the one
   * after it, so nothing is drawn again.
   */
  @Test
  fun undoPutsEveryMarkBack() {
    val marks = DocumentMarks()
    marks.scheme = scheme
    for (id in 0L until 900L) marks.markup("document")[id] =
      mark(id, id.toInt() * 10, id.toInt() * 10 + 5)
    fun shown() = marks.shown(9_100) { true }.highlights(scheme)
    val before = shown()
    val asList = before.toList()
    marks.move(listOf(EditSession.TextEdit(4_003, 0, 6)))
    val typed = shown()
    assertNotEquals(before, typed)
    marks.move(listOf(EditSession.TextEdit(4_003, 6, 0)))
    assertEquals(asList, shown().toList())
    assertEquals(before, shown())
    assertEquals(asList, before.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/928
   *
   * Another colour scheme draws the marks anew.
   */
  @Test
  fun anotherSchemeDrawsAgain() {
    val marks = DocumentMarks()
    marks.markup("document")[1] =
      mark(1, 0, 5)
        .copy(lightStyle = TextStyle(foreground = 1), darkStyle = TextStyle(foreground = 2))
    fun colour(of: EditorScheme): Long? {
      marks.scheme = of
      return marks.shown(10) { true }.highlights(of).single().style.foreground
    }
    assertEquals(1, colour(scheme))
    assertEquals(2, colour(scheme(0xFF1E1F22)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/928
   *
   * One letter in 100,000 marks moved each of them. Now only the blocks around it are made anew:
   * the drawn marks of all others stay the same objects.
   */
  @Test
  fun aLetterTouchesOnlyTheBlocksAroundIt() {
    val marks = DocumentMarks()
    marks.scheme = scheme
    val document = marks.markup("document")
    for (id in 0L until 100_000L) document[id] =
      mark(id, id.toInt() * 10, id.toInt() * 10 + 5, layer = (id % 4).toInt())
    val before = marks.shown(2_000_000) { true }
    marks.move(listOf(EditSession.TextEdit(500_003, 0, 1)))
    val after = marks.shown(2_000_000) { true }
    val same = after.blocks().toSet().intersect(before.blocks().toSet()).size
    assertEquals(before.blocks().size, after.blocks().size)
    assertTrue(after.blocks().size - same <= 4, "${after.blocks().size - same} blocks made anew")
  }

  /**
   * The counter went through all 20,000 warnings again with every letter, 9 ms on a tablet. Now it
   * counts those of the block the letter is in, and a warning that comes or goes still counts.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/1084
   */
  @Test
  fun aLetterDoesNotCountAllProblemsAgain() {
    val marks = DocumentMarks()
    marks.scheme = scheme
    val document = marks.markup("document")
    fun warning(id: Long) = markOfKind(2, mark(id, id.toInt() * 10, id.toInt() * 10 + 5), false)
    for (id in 0L until 20_000L) document[id] = warning(id)
    fun shown() = marks.shown(300_000) { true }.highlights(scheme)
    fun count(highlights: List<Highlight>) =
      ProblemsView.statusItems(highlights, emptyList()).single().count
    assertEquals(20_000, count(shown()))
    marks.move(listOf(EditSession.TextEdit(100_003, 0, 1)))
    val typed = shown()
    val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
    val before = threads.currentThreadAllocatedBytes
    assertEquals(20_000, count(typed))
    val allocated = threads.currentThreadAllocatedBytes - before
    assertTrue(allocated < 200_000, "$allocated bytes for one letter")
    document.remove(7L)
    assertEquals(19_999, count(shown()))
    document[20_001] = warning(20_001)
    document[20_002] = warning(20_002)
    assertEquals(20_001, count(shown()))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/911
   *
   * The screen compares the scopes for sticky lines after each letter: a moved scope makes them
   * another list, new blocks with the same scopes don't, and no list is made to find that out.
   */
  @Test
  fun comparingTheStickyScopesMakesNoList() {
    fun marks() =
      DocumentMarks().also { marks ->
        for (id in 0L until 20_000L) {
          marks.markup("document")[id] =
            markOfKind(5, mark(id, id.toInt() * 10, id.toInt() * 10 + 5), false)
        }
      }
    val marks = marks()
    fun shown() = marks.shown(300_000) { true }.stickyRanges()
    val before = shown()
    val again = marks().shown(300_000) { true }.stickyRanges()
    val unchanged = shown()
    // Behind the first scopes of the first block, so that nothing differs at once.
    marks.move(listOf(EditSession.TextEdit(1_003, 0, 1)))
    val typed = shown()
    val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
    val start = threads.currentThreadAllocatedBytes
    val isSame = listOf(before == unchanged, before == again, before == typed)
    val allocated = threads.currentThreadAllocatedBytes - start
    assertEquals(listOf(true, true, false), isSame)
    assertTrue(allocated < 200_000, "$allocated bytes to compare them")
  }
}
