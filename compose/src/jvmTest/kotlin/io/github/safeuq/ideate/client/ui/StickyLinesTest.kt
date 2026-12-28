package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DocumentLines
import io.github.safeuq.ideate.client.session.DocumentMarks
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.LineWraps
import io.github.safeuq.ideate.client.session.SoftWrap
import io.github.safeuq.ideate.client.session.StickyRange
import io.github.safeuq.ideate.client.session.VisualLines
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class StickyLinesTest {
  private val lineHeight = 20f
  private val editorHeight = 800f // 40 lines
  private val mapper = EditorCoordinateMapper(lineHeight = 20, visibleLineCount = 1000)

  // Lines (0-based): class 2..100, method 4..30, an if 10..20, a short if 40..42, method 50..99.
  private val classScope = StickyScope(2, 100, 41)
  private val method = StickyScope(4, 30, 80)
  private val ifBlock = StickyScope(10, 20, 200)
  private val shortIf = StickyScope(40, 42, 700)
  private val secondMethod = StickyScope(50, 99, 900)
  private val scopes = listOf(method, ifBlock, classScope, shortIf, secondMethod)

  private fun pinnedAt(firstVisibleLine: Int, offset: Float = 0f) =
    stickyPanel(scopes, firstVisibleLine * lineHeight + offset, mapper, editorHeight)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/418
   *
   * Nothing is pinned while the scope starts on screen.
   */
  @Test
  fun nothingIsPinnedWhileTheScopeStartsOnScreen() {
    assertEquals(StickyPanel.EMPTY, pinnedAt(0))
    assertEquals(StickyPanel.EMPTY, pinnedAt(2))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/418
   *
   * Pins the enclosing scopes outer first.
   */
  @Test
  fun pinsTheEnclosingScopesOuterFirst() {
    val panel = pinnedAt(12)
    assertEquals(listOf(classScope, method, ifBlock), panel.lines.map { it.scope })
    assertEquals(listOf(0f, 20f, 40f), panel.lines.map { it.y })
    assertEquals(60f, panel.height)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/418
   *
   * A scope ending under the panel is pushed up.
   */
  @Test
  fun aScopeEndingUnderThePanelIsPushedUp() {
    // Scrolled to line 17 + 10 px: the panel's third row ends at 350 + 60 = 410 px, 10 px into
    // line 20, where the if ends, so the if's pinned line moves up by those 10 px.
    val panel = pinnedAt(17, offset = 10f)
    assertEquals(listOf(classScope, method, ifBlock), panel.lines.map { it.scope })
    assertEquals(30f, panel.lines.last().y)
    assertEquals(50f, panel.height)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/418
   *
   * Short scopes are not pinned.
   */
  @Test
  fun shortScopesAreNotPinned() {
    assertEquals(listOf(classScope), pinnedAt(41).lines.map { it.scope })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/418
   *
   * Keeps the longest scope of the same start line.
   */
  @Test
  fun keepsTheLongestScopeOfTheSameStartLine() {
    val panel =
      stickyPanel(
        listOf(StickyScope(2, 10, 0), StickyScope(2, 60, 0)),
        20 * lineHeight,
        mapper,
        editorHeight,
      )
    assertEquals(listOf(StickyScope(2, 60, 0)), panel.lines.map { it.scope })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/418
   *
   * Stops at the limit.
   */
  @Test
  fun stopsAtTheLimit() {
    val nested = (0 until 8).map { StickyScope(it, 100 - it, it) }
    assertEquals(5, stickyPanel(nested, 30 * lineHeight, mapper, editorHeight).lines.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/418
   *
   * A short editor pins nothing.
   */
  @Test
  fun aShortEditorPinsNothing() {
    assertEquals(StickyPanel.EMPTY, stickyPanel(scopes, 12 * lineHeight, mapper, 60f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/985
   *
   * The panel went through all scopes of the file at each step of a scroll and at each letter. Of
   * 5,000 methods in a class it now gets the class and those at its rows.
   */
  @Test
  fun onlyTheScopesAtTheTopRowsAreLookedAt() {
    val text = "class A {\n" + "  m {\n1\n2\n3\n4\n5\n  }\n".repeat(5_000) + "}\n"
    val lines = DocumentLines.of(text)
    val visual = VisualLines(lines.starts, text.length, emptyList())
    val method = "  m {\n1\n2\n3\n4\n5\n  }\n".length
    val marks = DocumentMarks()
    val ranges =
      listOf(StickyRange(6, text.length - 2)) +
        List(5_000) { StickyRange(12 + it * method, 9 + (it + 1) * method) }
    ranges.forEachIndexed { id, range -> marks.markup("document")[id.toLong()] = sticky(id, range) }
    val shown = marks.shown(text.length) { true }.stickyRanges()
    val mapper = EditorCoordinateMapper(20, visual.rowCount)
    assertEquals(
      listOf(0, 17_501, 17_508),
      stickyScopesAt(shown, 17_504 * 20, mapper, visual, 5).map { it.primaryLine },
    )
  }

  private fun sticky(id: Int, range: StickyRange) =
    ClientSession.RawHighlight(
      id.toLong(),
      range.start,
      range.end,
      0,
      listOf(listOf(ClientSession.STICKY_LINE_MARKER)),
      emptyList(),
      null,
      false,
      "Test",
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/985
   *
   * What is pinned out of the scopes at the top rows is what is pinned out of all: at every place,
   * with folded regions, wrapped lines and a box between two lines.
   */
  @Test
  fun theScopesAtTheTopRowsGiveTheSamePanel() {
    val random = Random(985)
    repeat(300) { round ->
      val text = (0 until 120).joinToString("\n") { "x".repeat(random.nextInt(30)) }
      val lines = DocumentLines.of(text)
      fun range(): Pair<Int, Int> {
        val start = random.nextInt(text.length)
        return start to minOf(text.length, start + 1 + random.nextInt(random.nextInt(1, 900)))
      }
      val folds =
        List(random.nextInt(6)) { range() }
          .mapIndexed { id, (start, end) -> FoldRegion(id.toLong(), start, end, "...", false) }
      val wrap = LineWraps { _, start, end, folded ->
        if (folded != null) emptyList() else (10 until end - start step 10).map { SoftWrap(it, 0f) }
      }
        .takeIf { round % 2 == 0 }
      val visual = VisualLines(lines.starts, text.length, folds, wrap)
      val ranges = List(40) { range() }.map { (start, end) -> StickyRange(start, end) }
      val mapper = EditorCoordinateMapper(20, visual.rowCount, mapOf(random.nextInt(60) to 50))
      val all = ranges.map {
        StickyScope(visual.visualRowOf(it.start), visual.visualRowOf(it.end), it.start)
      }
      for (scrollY in 0..visual.rowCount * 20 + 100 step 7) {
        val near = stickyScopesAt(ranges, scrollY, mapper, visual, 5)
        assertEquals(
          stickyPanel(all, scrollY.toFloat(), mapper, editorHeight),
          stickyPanel(near, scrollY.toFloat(), mapper, editorHeight),
          "round $round at $scrollY",
        )
      }
    }
  }
}
