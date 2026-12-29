package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.EditorCaret
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.SoftWrap
import io.github.safeuq.ideate.client.session.VisualLines
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals

/** Home's column, IntelliJ's moveCaretToLineStart (EditorActionUtil.java:440-488). */
class HomeKeyTest {

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/398
   *
   * Caret inside indent goes to zero.
   */
  @Test
  fun caretInsideIndentGoesToZero() {
    // The case today's rule got wrong: inside the indent, IntelliJ goes to column 0, not to the
    // first non-space (EditorActionUtil.java:481-485).
    assertEquals(4, homeColumn(::linesText, 0, 7, smartHome = true))
    assertEquals(0, homeColumn(::linesText, 0, 4, smartHome = true))
    assertEquals(0, homeColumn(::linesText, 0, 2, smartHome = true))
    // At column 0 the smart indent column (EditorActionUtil.java:478-479, 546-554).
    assertEquals(4, homeColumn(::linesText, 0, 0, smartHome = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/398
   *
   * Tabs count as spaces.
   */
  @Test
  fun tabsCountAsSpaces() {
    assertEquals(1, homeColumn(::linesText, 1, 0, smartHome = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/398
   *
   * Smart home off goes to zero.
   */
  @Test
  fun smartHomeOffGoesToZero() {
    assertEquals(0, homeColumn(::linesText, 0, 7, smartHome = false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/398
   *
   * Blank line takes the line above clamped to its length.
   */
  @Test
  fun blankLineTakesTheLineAboveClampedToItsLength() {
    // The column found on "  x" above (2) is clamped to the blank line's length: no virtual space.
    assertEquals(0, homeColumn({ n -> if (n == 0) "  x" else "" }, 1, 0, smartHome = true))
    // A spaces-only line is not blank: 2 from the line above fits, so it is not clamped.
    assertEquals(2, homeColumn({ n -> if (n == 0) "  x" else "      " }, 1, 0, smartHome = true))
    // Off the first non-space of a spaces-only line there is none, so column 0.
    assertEquals(0, homeColumn({ n -> if (n == 0) "  x" else "      " }, 1, 6, smartHome = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/398
   *
   * First line with no indent.
   */
  @Test
  fun firstLineWithNoIndent() {
    assertEquals(0, homeColumn({ _ -> "" }, 0, 0, smartHome = true))
  }

  private fun linesText(line: Int): String =
    when (line) {
      0 -> "    foo"
      1 -> "\tfoo"
      else -> ""
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/399
   *
   * End stops before trailing whitespace.
   */
  @Test
  fun endStopsBeforeTrailingWhitespace() {
    // "foo   ": "foo" ends at 3, the row at 6.
    assertEquals(3, endOffset("foo   ", 6, 0, caret = 0))
    // At the first non-space the caret goes on to the row's end (:650).
    assertEquals(6, endOffset("foo   ", 6, 0, caret = 3))
    assertEquals(3, endOffset("foo   ", 6, 0, caret = 4))
    // At the row's end newOffset 3 is neither the row's end nor the caret, so it goes back to 3
    // (:650's condition fails on all three).
    assertEquals(3, endOffset("foo   ", 6, 0, caret = 6))
    // No trailing whitespace: newOffset == the row's end, the caret goes to the row's end.
    assertEquals(3, endOffset("foo", 3, 0, caret = 0))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/399
   *
   * Tabs count as trailing whitespace.
   */
  @Test
  fun tabsCountAsTrailingWhitespace() {
    assertEquals(4, endOffset("\tfoo\t ", 6, 0, caret = 0))
    assertEquals(6, endOffset("\tfoo\t ", 6, 0, caret = 4))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/399
   *
   * All spaces line goes to its end because the caret is there.
   */
  @Test
  fun allSpacesLineGoesToItsEndBecauseTheCaretIsThere() {
    // Walking back over "   " reaches the line start, newOffset 0; the caret is at 0, so
    // newOffset == caret and the first branch sends the caret to the row's end 3, not to 0.
    assertEquals(3, endOffset("   ", 3, 0, caret = 0))
    // With the caret past 0 the walk stands: newOffset 0 is neither the row's end nor the caret.
    assertEquals(0, endOffset("   ", 3, 0, caret = 3))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/399
   *
   * Ignore trailing whitespace false goes to end.
   */
  @Test
  fun ignoreTrailingWhitespaceFalseGoesToEnd() {
    assertEquals(6, endOffset("foo   ", 6, 0, caret = 0, ignoreTrailingWhitespace = false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/399
   *
   * Second line walks back only within its own line.
   */
  @Test
  fun secondLineWalksBackOnlyWithinItsOwnLine() {
    // "ab\ncd  ": the second line starts at 3, ends at 7; the walk stops at 'd', column 5.
    assertEquals(5, endOffset("ab\ncd  ", 7, 3, caret = 3))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/400
   *
   * Arrows step without aselection.
   */
  @Test
  fun arrowsStepWithoutASelection() {
    assertEquals(null, leftRightTarget(5, 5, 5, right = true))
    val visual = VisualLines(intArrayOf(0), 9, emptyList())
    assertEquals(CaretMove(6), sideMove(visual, 5, beforeWrap = false, right = true))
    assertEquals(CaretMove(4), sideMove(visual, 5, beforeWrap = false, right = false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/400
   *
   * Arrows go to the selections edge.
   */
  @Test
  fun arrowsGoToTheSelectionsEdge() {
    // Caret at an endpoint counts as inside (MoveCaretLeftOrRightHandler.java:42, IDEADEV-36957).
    assertEquals(8, leftRightTarget(8, 2, 8, right = true))
    assertEquals(2, leftRightTarget(8, 2, 8, right = false))
    // Anchor 8, caret 2: the handler compares start and end regardless of direction.
    assertEquals(8, leftRightTarget(2, 8, 2, right = true))
    assertEquals(2, leftRightTarget(2, 8, 2, right = false))
    // Caret outside the selection steps one character (cannot happen in Ideate; the rule says so).
    assertEquals(null, leftRightTarget(0, 2, 8, right = true))
    assertEquals(null, leftRightTarget(0, 2, 8, right = false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/401
   *
   * Up down start from the selections edge.
   */
  @Test
  fun upDownStartFromTheSelectionsEdge() {
    // MoveCaretUpOrDownHandler.java:25-33: down starts at the selection's end, up at its start.
    assertEquals(5, upDownOrigin(5, 5, 5, down = true))
    assertEquals(5, upDownOrigin(5, 5, 5, down = false))
    assertEquals(8, upDownOrigin(8, 2, 8, down = true))
    assertEquals(2, upDownOrigin(8, 2, 8, down = false))
    // Anchor 8, caret 2: the edge does not depend on the selection's direction.
    assertEquals(8, upDownOrigin(2, 8, 2, down = true))
    assertEquals(2, upDownOrigin(2, 8, 2, down = false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/602
   *
   * A soft wrap has two sides: End, Up, Down and the side arrows stop before it, at the end of the
   * row, and the next step is at the same offset, at the start of the next row.
   */
  @Test
  fun theCaretStandsOnBothSidesOfASoftWrap() {
    // Rows "  abcd ", "efgh ", "ij"; the wrapped ones are moved right by 2 columns.
    val text = "  abcd efgh ij"
    val visual =
      VisualLines(intArrayOf(0), text.length, emptyList()) { _, _, _, _ ->
        listOf(SoftWrap(7, 2f), SoftWrap(12, 2f))
      }
    fun end(row: Int, caret: Int) = lineEndMove(visual, text, { 0 }, row, caret)
    assertEquals(CaretMove(6), end(0, 3), "before the space")
    assertEquals(CaretMove(7, beforeWrap = true), end(0, 6))
    assertEquals(CaretMove(14), end(0, 7), "from the row's end to the line's")
    assertEquals(CaretMove(11), end(1, 7), "the wrap's other side is in the next row")

    fun side(caret: Int, before: Boolean, right: Boolean) = sideMove(visual, caret, before, right)
    assertEquals(CaretMove(7, beforeWrap = true), side(6, before = false, right = true))
    assertEquals(CaretMove(7), side(7, before = true, right = true))
    assertEquals(CaretMove(8), side(7, before = false, right = true))
    assertEquals(CaretMove(7, beforeWrap = true), side(7, before = false, right = false))
    assertEquals(CaretMove(6), side(7, before = true, right = false))

    fun vertical(caret: Int, before: Boolean, column: Int, upward: Boolean) =
      verticalArrowTarget(
        visual,
        text.length,
        caret,
        caret,
        caret,
        column.toFloat(),
        upward,
        before,
        RowGeometry(
          caretX = { row, column, _ -> column + if (row == 0) 0f else 2f },
          columnAt = { row, x -> x.roundToInt() - if (row == 0) 0 else 2 },
        ),
      )
    assertEquals(CaretMove(9, 4f), vertical(4, false, 4, upward = false), "straight down")
    assertEquals(CaretMove(12, 7f, true), vertical(7, true, 7, upward = false))
    assertEquals(CaretMove(14, 7f), vertical(12, true, 7, upward = false))
    assertEquals(CaretMove(7, 9f, true), vertical(12, true, 9, upward = true))
    assertEquals(CaretMove(7, 2f), vertical(12, false, 2, upward = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/402
   *
   * Vertical arrows move from the edge row and column.
   */
  @Test
  fun verticalArrowsMoveFromTheEdgeRowAndColumn() {
    // "abcdef\nab\nabcdef": line starts 0, 7, 10, text length 16, no folds so 3 rows.
    val text = "abcdef\nab\nabcdef"
    val visual = VisualLines(intArrayOf(0, 7, 10), text.length, emptyList())
    fun target(caret: Int, start: Int, end: Int, preferred: Int, upward: Boolean) =
      verticalArrowTarget(visual, text.length, caret, start, end, preferred.toFloat(), upward).let {
        it.offset to it.keptX?.roundToInt()
      }
    // No selection, caret 4 (row 0, column 4), preferred 4, down: row 1 column 4 clamps to
    // "ab"'s end, offset 9; the column stays 4 (keepColumn = true).
    assertEquals(9 to 4, target(4, 4, 4, 4, upward = false))
    // Selection 1..4 (caret 4), down: origin the end 4, row 0, its column 4 → offsetAt(1, 4) = 9.
    assertEquals(9 to 4, target(4, 1, 4, 4, upward = false))
    // Selection 4..12 (caret 4), down: origin 12 is on the last row, so the target is the text's
    // end 16 and the column becomes offset 16's column (row 2, column 6) — moveTo's
    // keepColumn = false branch (columnOf(visualRowOf(target), target)), not the old 4.
    assertEquals(16 to 6, target(4, 4, 12, 4, upward = false))
    // Selection 12..4 (caret 12), up: origin 4 is on the first row, so the target is 0 and the
    // column becomes offset 0's column (row 0, column 0), as moveTo's keepColumn = false sets.
    assertEquals(0 to 0, target(12, 12, 4, 4, upward = true))
    // Selection 11..15 (row 2), up: origin 11 (row 2, column 1) → row 1 column 1 = offset 8,
    // and the kept column becomes the origin's 1, not the passed 4.
    assertEquals(8 to 1, target(11, 11, 15, 4, upward = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/403
   *
   * Next and previous word stops.
   */
  @Test
  fun nextAndPreviousWordStops() {
    // (text, caret) -> next, previous from the brief's table; every value checked against
    // getNextCaretStopOffset / getPreviousCaretStopOffset (EditorActionUtil.java:190-268).
    fun check(text: String, caret: Int, next: Int, previous: Int) {
      assertEquals(next, nextWordStop(text, caret, camelWords = false), "next in $text at $caret")
      assertEquals(
        previous,
        previousWordStop(text, caret, camelWords = false),
        "previous in $text at $caret",
      )
    }
    check("foo bar\nbaz", 0, 3, 0)
    check("foo bar\nbaz", 3, 7, 0)
    check("foo bar\nbaz", 7, 8, 4)
    check("foo bar\nbaz", 8, 11, 7)
    check("foo bar\nbaz", 11, 11, 8)
    check("foo(bar)", 0, 3, 0)
    check("foo(bar)", 3, 4, 0)
    check("foo(bar)", 4, 7, 3)
    check("foo(bar)", 8, 8, 7)
    check("ab\n  cd", 2, 3, 0)
    check("ab\n  cd", 5, 7, 2)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/404
   *
   * Camel words stops.
   */
  @Test
  fun camelWordsStops() {
    // Rows from the brief's task-71 table; forward scans use isWordEnd, backward isWordStart, so
    // "foo_bar"@0's next 3 is an end hump (hump 'o' before '_' while 'b' after it is the start).
    fun check(text: String, caret: Int, next: Int, previous: Int, camelWords: Boolean) {
      assertEquals(next, nextWordStop(text, caret, camelWords), "next in $text at $caret")
      assertEquals(
        previous,
        previousWordStop(text, caret, camelWords),
        "previous in $text at $caret",
      )
    }
    check("fooBarBaz", 0, 3, 0, camelWords = true)
    check("fooBarBaz", 3, 6, 0, camelWords = true)
    check("fooBarBaz", 9, 9, 6, camelWords = true)
    check("fooBarBaz", 4, 6, 3, camelWords = true)
    check("HTMLParser", 0, 4, 0, camelWords = true)
    check("HTMLParser", 10, 10, 4, camelWords = true)
    check("foo_bar", 0, 3, 0, camelWords = true)
    check("foo_bar", 3, 7, 0, camelWords = true)
    check("foo_bar", 7, 7, 4, camelWords = true)
    check("a\$b1C", 0, 1, 0, camelWords = true)
    check("a\$b1C", 1, 4, 0, camelWords = true)
    check("a\$b1C", 5, 5, 4, camelWords = true)
    check("fooBarBaz", 0, 9, 0, camelWords = false)
    check("fooBarBaz", 9, 9, 0, camelWords = false)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/405
   *
   * Word moves skip folds.
   */
  @Test
  fun wordMovesSkipFolds() {
    // Rows from the brief's task-72 table on "ab cd ef gh" with a region [3, 8): forward jumps
    // follow EditorActionUtil.moveToNextCaretStop (:676-705), backward moveToPreviousCaretStop
    // (:770-794); expanded regions never count.
    val collapsed =
      listOf(FoldRegion(id = 1, start = 3, end = 8, placeholder = "...", expanded = false))
    val expanded =
      listOf(FoldRegion(id = 1, start = 3, end = 8, placeholder = "...", expanded = true))
    fun check(caret: Int, folds: List<FoldRegion>, forward: Boolean, expected: Int) {
      assertEquals(
        expected,
        wordMoveTarget("ab cd ef gh", caret, camelWords = false, folds, forward),
        "$forward at $caret",
      )
    }
    check(0, collapsed, true, 2)
    check(2, collapsed, true, 3)
    check(3, collapsed, true, 8)
    check(8, collapsed, true, 11)
    check(11, collapsed, true, 11)
    check(0, expanded, true, 2)
    check(2, expanded, true, 5)
    check(3, expanded, true, 5)
    check(8, expanded, true, 11)
    check(11, expanded, true, 11)
    check(0, collapsed, false, 0)
    check(3, collapsed, false, 0)
    check(8, collapsed, false, 3)
    check(9, collapsed, false, 8)
    check(11, collapsed, false, 9)
    check(0, expanded, false, 0)
    check(3, expanded, false, 0)
    check(8, expanded, false, 6)
    check(9, expanded, false, 6)
    check(11, expanded, false, 9)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/406
   *
   * Page moves.
   */
  @Test
  fun pageMoves() {
    // Rows from the brief's task-73 table, following EditorActionUtil.moveCaretPageUp (:811-818)
    // and moveCaretPageDown (:820-829): the caret and the first visible row a page each, the
    // caret clamped to the first / last row, the scroll never past rowCount - pageRows.
    fun check(
      caretRow: Int,
      rowCount: Int,
      firstVisibleRow: Int,
      pageRows: Int,
      down: Boolean,
      caretRowOut: Int,
      firstVisibleRowOut: Int,
    ) {
      val move = pageMove(caretRow, rowCount, firstVisibleRow, pageRows, down)
      assertEquals(
        PageMove(caretRowOut, firstVisibleRowOut),
        move,
        "($caretRow, $rowCount, $firstVisibleRow, $pageRows, $down)",
      )
    }
    check(50, 200, 40, 20, false, 30, 20)
    check(5, 200, 0, 20, false, 0, 0)
    check(50, 200, 40, 20, true, 70, 60)
    check(195, 200, 180, 20, true, 199, 180)
    check(170, 200, 165, 20, true, 190, 180)
    check(3, 10, 0, 20, true, 9, 0)
    check(7, 50, 2, 0, true, 7, 2)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/407
   *
   * Page top and bottom rows.
   */
  @Test
  fun pageTopAndBottomRows() {
    // Rows from the brief's task-74 tables; lineHeight is 20 everywhere. pageTopRow follows
    // EditorActionUtil.moveCaretPageTop (:892-904), pageBottomRow moveCaretPageBottom
    // (:907-920).
    fun checkTop(first: Int, offset: Int, height: Int, rowOut: Int) =
      assertEquals(
        rowOut,
        pageTopRow(first * 20 + offset, height, EditorCoordinateMapper(20, visibleLineCount = 100)),
        "top ($first, $offset, $height)",
      )
    fun checkBottom(first: Int, offset: Int, height: Int, rowCount: Int, rowOut: Int) =
      assertEquals(
        rowOut,
        pageBottomRow(first * 20 + offset, height, EditorCoordinateMapper(20, rowCount)),
        "bottom ($first, $offset, $height, $rowCount)",
      )
    checkTop(5, 0, 200, 5)
    checkTop(5, 7, 200, 6)
    checkTop(5, 7, 10, 5)
    checkBottom(5, 0, 200, 100, 14)
    checkBottom(5, 10, 210, 100, 15)
    checkBottom(5, 7, 200, 10, 9)
    checkBottom(0, 0, 10, 100, 0)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/408
   *
   * Center scroll ys.
   */
  @Test
  fun centerScrollYs() {
    // Rows from the brief's task-75 table; lineHeight is 20 and scrollOffset the default 1.
    // centerScrollY follows ScrollToCenterAction.java:32 through ScrollPositionCalculatorImpl
    // (:120-147, :186-188).
    fun check(caretRow: Int, rowCount: Int, viewportHeight: Int, yOut: Int) =
      assertEquals(
        yOut,
        centerScrollY(
          caretRow,
          viewportHeight,
          EditorCoordinateMapper(20, rowCount),
          scrollOffset = 1,
        ),
        "($caretRow, $rowCount, $viewportHeight)",
      )
    check(50, 100, 300, 900)
    check(2, 100, 300, 0)
    check(99, 100, 300, 1700)
    check(50, 100, 30, 995)
    check(50, 100, 10, 1000)
    check(3, 5, 300, 0)
    // The empty lines below the text (issue 1138) count as content.
    val mapper = EditorCoordinateMapper(20, 100, roomBelow = 100)
    assertEquals(1800, centerScrollY(99, 300, mapper, scrollOffset = 1))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/409
   *
   * Swapped carets.
   */
  @Test
  fun swappedCarets() {
    // Rows from the brief's task-76 table; swappedCaret follows
    // SwapSelectionBoundariesAction.Handler: no selection means null, otherwise the other end.
    fun check(caret: Int, selectionStart: Int, selectionEnd: Int, caretOut: Int?) =
      assertEquals(
        caretOut,
        swappedCaret(caret, selectionStart, selectionEnd),
        "($caret, $selectionStart, $selectionEnd)",
      )
    check(3, 3, 9, 9)
    check(9, 3, 9, 3)
    check(9, 9, 3, 3)
    check(5, 5, 5, null)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/410
   *
   * Delete to word ranges.
   */
  @Test
  fun deleteToWordRanges() {
    // Values checked against a simulation of IntelliJ's
    // DeleteToWordBoundaryHandler.java:37-60 and EditorActionUtil :166-281, :340-405.
    val text = "foo bar.baz\n  qux"
    fun check(caret: Int, camelWords: Boolean, toStart: Boolean, start: Int, end: Int) {
      val (startOut, endOut) = deleteToWordRange(text, caret, camelWords, toStart)
      assertEquals(start to end, startOut to endOut, "($caret, $camelWords, $toStart)")
    }
    check(0, false, false, 0, 3)
    check(3, false, false, 3, 4) // only the space: IDEA-211756
    check(4, false, false, 4, 7)
    check(7, false, false, 7, 8) // the "."
    check(11, false, false, 11, 12) // the "\n"
    check(12, false, false, 12, 14) // the two spaces
    check(17, false, false, 17, 17)
    check(3, false, true, 0, 3)
    check(4, false, true, 0, 4)
    check(11, false, true, 8, 11)
    check(12, false, true, 11, 12) // the "\n"
    check(14, false, true, 12, 14)
    check(0, false, true, 0, 0)
    // camel rows on "fooBarBaz".
    fun checkHumps(caret: Int, camelWords: Boolean, toStart: Boolean, start: Int, end: Int) {
      val (startOut, endOut) = deleteToWordRange("fooBarBaz", caret, camelWords, toStart)
      assertEquals(start to end, startOut to endOut, "($caret, $camelWords, $toStart)")
    }
    checkHumps(9, true, true, 6, 9)
    checkHumps(9, false, true, 0, 9)
    checkHumps(0, true, false, 0, 3)
    checkHumps(0, false, false, 0, 9)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/411
   *
   * Duplicated lines.
   */
  @Test
  fun duplicatedLines() {
    // Rows from the brief's task-78 table, hand-checked against DuplicateAction.java:62-81.
    val text = "ab\ncd\nef"
    fun check(caret: Int, expected: DuplicatedLine?) =
      assertEquals(expected, duplicatedLine(text, caret, emptyList()), "caret $caret")
    check(1, DuplicatedLine(3, "ab\n", 4))
    check(3, DuplicatedLine(6, "cd\n", 6))
    check(4, DuplicatedLine(6, "cd\n", 7))
    check(7, DuplicatedLine(8, "\nef", 10))
    check(8, DuplicatedLine(8, "\nef", 11))
    // Edge texts.
    assertEquals(DuplicatedLine(0, "\n", 1), duplicatedLine("", 0, emptyList()), "empty text")
    assertEquals(DuplicatedLine(3, "\n", 4), duplicatedLine("ab\n", 3, emptyList()), "trailing \n")
    // Folds: a collapsed region touching the line means null; expanded or elsewhere is fine.
    val folded = FoldRegion(1, 1, 4, "...", expanded = false)
    val open = FoldRegion(2, 1, 4, "...", expanded = true)
    val earlier = FoldRegion(3, 0, 3, "...", expanded = false)
    val another = FoldRegion(4, 6, 7, "...", expanded = false)
    assertEquals(null, duplicatedLine(text, 1, listOf(folded)), "collapsed on the line")
    assertEquals(DuplicatedLine(3, "ab\n", 4), duplicatedLine(text, 1, listOf(open)), "expanded")
    assertEquals(null, duplicatedLine(text, 4, listOf(earlier)), "ends at the line's start")
    assertEquals(
      DuplicatedLine(3, "ab\n", 4),
      duplicatedLine(text, 1, listOf(another)),
      "another line",
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/412
   *
   * Deleted lines.
   */
  @Test
  fun deletedLines() {
    // Rows from the brief's task-79 table, hand-checked against DeleteLineAction.java:37-100.
    val text = "ab\ncde\nf"
    fun check(
      text: String,
      caret: Int,
      selectionStart: Int = caret,
      selectionEnd: Int = caret,
      folds: List<FoldRegion> = emptyList(),
      expected: DeletedLines?,
    ) = assertEquals(expected, deletedLines(text, caret, selectionStart, selectionEnd, folds))
    check(text, 4, expected = DeletedLines(3, 7, 4))
    check(text, 1, expected = DeletedLines(0, 3, 1))
    check(text, 8, expected = DeletedLines(6, 8, 4)) // last line: the previous \n goes
    check(text, 5, selectionStart = 1, expected = DeletedLines(0, 7, 1)) // column clamped
    check(
      text,
      3,
      selectionStart = 1,
      expected = DeletedLines(0, 3, 0),
    ) // selection ends at a line start
    check("abc", 2, expected = DeletedLines(0, 3, 0))
    check("abcdef\nxy", 5, expected = DeletedLines(0, 7, 2))
    check("", 0, expected = DeletedLines(0, 0, 0))
    // Tabs: before the caret, or in the target line.
    assertEquals(null, deletedLines("\tab\ncd", 2, 2, 2, emptyList()), "tab before the caret")
    assertEquals(null, deletedLines("ab\ncd\n\tx", 4, 4, 4, emptyList()), "tab in the target line")
    // Folds on the row's text, caret 4: the range is [3, 7).
    val notTouching = FoldRegion(1, 1, 2, "...", expanded = false)
    val touching = FoldRegion(2, 2, 4, "...", expanded = false)
    val open = FoldRegion(3, 2, 4, "...", expanded = true)
    check(text, 4, folds = listOf(notTouching), expected = DeletedLines(3, 7, 4))
    check(text, 4, folds = listOf(touching), expected = null)
    check(text, 4, folds = listOf(open), expected = DeletedLines(3, 7, 4))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/413
   *
   * Escape carets.
   */
  @Test
  fun escapeCarets() {
    fun check(caret: Int, selectionStart: Int, selectionEnd: Int, caretOut: Int?) =
      assertEquals(caretOut, escapeCaret(caret, selectionStart, selectionEnd))
    check(5, 2, 5, 5)
    check(2, 2, 5, 2)
    check(4, 4, 4, null)
    check(0, 0, 0, null)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/414
   *
   * Start new line inserts.
   */
  @Test
  fun startNewLineInserts() {
    // Rows from the brief's task-81 table, hand-checked against StartNewLineAction.java:28-38.
    fun check(text: String, caret: Int, expectedOffset: Int, expectedInserted: String) {
      assertEquals(expectedOffset to expectedInserted, startNewLineInsert(text, caret))
    }
    check("ab\n  cd\nef", 5, 7, "\n  ")
    check("ab\n  cd\nef", 1, 2, "\n")
    check("ab\n  cd\nef", 10, 10, "\n")
    check("ab\n  cd\nef", 3, 7, "\n  ") // caret at the line's start
    check("\tx", 0, 2, "\n\t")
    check("", 0, 0, "\n")
    check("   ", 1, 3, "\n   ")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/415
   *
   * Split line inserts.
   */
  @Test
  fun splitLineInserts() {
    // Rows from the brief's task-82 table, hand-checked against SplitLineAction.executeWriteAction.
    fun check(text: String, caret: Int, expected: SplitLine) =
      assertEquals(expected, splitLineInsert(text, caret))
    check("ab cd", 2, SplitLine(2, "\n", true))
    check("  ab", 3, SplitLine(3, "\n  ", true))
    check("  ab", 2, SplitLine(0, "  \n", false))
    check("ab", 0, SplitLine(0, "\n", false))
    check("x\n\tab", 3, SplitLine(2, "\t\n", false))
    check("x\n\tab", 4, SplitLine(4, "\n\t", true))
    check("", 0, SplitLine(0, "\n", false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/460
   *
   * Page Bottom steps up a row when the point one line above the view's bottom falls in the inlays
   * above a row, as `moveCaretPageBottom`'s `lineNumber--`.
   */
  @Test
  fun pageBottomStepsUpOutOfAnInlay() {
    // 20 px lines, a 60 px inlay above line 10: line 9 at 180, line 10 at 260; maxY 0 + 240 - 20
    // = 220 is inside the inlay, which belongs to line 10.
    val mapper =
      EditorCoordinateMapper(20, visibleLineCount = 100, blockInlaysAbove = mapOf(10 to 60))
    assertEquals(10, mapper.yToVisualLine(220))
    assertEquals(9, pageBottomRow(scrollY = 0, viewportHeight = 240, mapper = mapper))
  }

  /**
   * Left and Right stop before and behind each hint at an offset, in a wrapped line too; with Shift
   * they go past the hints with the next character.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/612
   */
  @Test
  fun leftAndRightStopAtBothSidesOfAHint() {
    // Two hints before `b`, and one before the first character of the second row.
    val visual =
      VisualLines(intArrayOf(0), 8, emptyList()) { _, _, _, _ -> listOf(SoftWrap(4, 2f)) }
    val hints = mapOf(1 to 2, 4 to 1)
    val hintsAt = { offset: Int -> hints[offset] ?: 0 }
    fun walk(from: CaretMove, right: Boolean) =
      generateSequence(from) {
          sideMove(visual, it.offset, it.beforeWrap, right, it.hintsPassed ?: 0, hintsAt)
        }
        .take(9)
        .toList()
    val places =
      listOf(
        CaretMove(0),
        CaretMove(1, hintsPassed = 0),
        CaretMove(1, hintsPassed = 1),
        CaretMove(1, hintsPassed = 2),
        CaretMove(2),
        CaretMove(3),
        CaretMove(4, beforeWrap = true, hintsPassed = 0),
        CaretMove(4, hintsPassed = 0),
        CaretMove(4, hintsPassed = 1),
      )
    fun List<CaretMove>.shown() = map { Triple(it.offset, it.beforeWrap, it.hintsPassed ?: 0) }
    assertEquals(places.shown(), walk(CaretMove(0), right = true).shown())
    assertEquals(places.reversed().shown(), walk(places.last(), right = false).shown())

    fun selecting(caret: Int, start: Int, end: Int, right: Boolean) =
      EditorCaret(offset = caret, selectionStart = start, selectionEnd = end).let {
        sideMoveSelecting(visual, it, beforeWrap = false, right, hintsAt)
      }
    assertEquals(CaretMove(2), selecting(1, 1, 1, right = true), "past both hints")
    assertEquals(CaretMove(1, hintsPassed = 0), selecting(0, 0, 0, right = true))
    assertEquals(CaretMove(1, hintsPassed = 2), selecting(2, 2, 2, right = false))
    assertEquals(CaretMove(1, hintsPassed = 0), selecting(2, 0, 2, right = false), "a smaller end")
    assertEquals(CaretMove(1, hintsPassed = 2), selecting(0, 0, 2, right = true), "and start")
  }
}
