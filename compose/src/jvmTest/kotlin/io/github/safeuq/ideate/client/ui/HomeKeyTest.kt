package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** Home's column, IntelliJ's moveCaretToLineStart (EditorActionUtil.java:440-488). */
class HomeKeyTest {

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

  @Test
  fun tabsCountAsSpaces() {
    assertEquals(1, homeColumn(::linesText, 1, 0, smartHome = true))
  }

  @Test
  fun smartHomeOffGoesToZero() {
    assertEquals(0, homeColumn(::linesText, 0, 7, smartHome = false))
  }

  @Test
  fun blankLineTakesTheLineAboveClampedToItsLength() {
    // The column found on "  x" above (2) is clamped to the blank line's length: no virtual space.
    assertEquals(0, homeColumn({ n -> if (n == 0) "  x" else "" }, 1, 0, smartHome = true))
    // A spaces-only line is not blank: 2 from the line above fits, so it is not clamped.
    assertEquals(2, homeColumn({ n -> if (n == 0) "  x" else "      " }, 1, 0, smartHome = true))
    // Off the first non-space of a spaces-only line there is none, so column 0.
    assertEquals(0, homeColumn({ n -> if (n == 0) "  x" else "      " }, 1, 6, smartHome = true))
  }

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

  @Test
  fun tabsCountAsTrailingWhitespace() {
    assertEquals(4, endOffset("\tfoo\t ", 6, 0, caret = 0))
    assertEquals(6, endOffset("\tfoo\t ", 6, 0, caret = 4))
  }

  @Test
  fun allSpacesLineGoesToItsEndBecauseTheCaretIsThere() {
    // Walking back over "   " reaches the line start, newOffset 0; the caret is at 0, so
    // newOffset == caret and the first branch sends the caret to the row's end 3, not to 0.
    assertEquals(3, endOffset("   ", 3, 0, caret = 0))
    // With the caret past 0 the walk stands: newOffset 0 is neither the row's end nor the caret.
    assertEquals(0, endOffset("   ", 3, 0, caret = 3))
  }

  @Test
  fun ignoreTrailingWhitespaceFalseGoesToEnd() {
    assertEquals(6, endOffset("foo   ", 6, 0, caret = 0, ignoreTrailingWhitespace = false))
  }

  @Test
  fun secondLineWalksBackOnlyWithinItsOwnLine() {
    // "ab\ncd  ": the second line starts at 3, ends at 7; the walk stops at 'd', column 5.
    assertEquals(5, endOffset("ab\ncd  ", 7, 3, caret = 3))
  }

  @Test
  fun arrowsStepWithoutASelection() {
    assertEquals(6, leftRightTarget(5, 5, 5, right = true))
    assertEquals(4, leftRightTarget(5, 5, 5, right = false))
  }

  @Test
  fun arrowsGoToTheSelectionsEdge() {
    // Caret at an endpoint counts as inside (MoveCaretLeftOrRightHandler.java:42, IDEADEV-36957).
    assertEquals(8, leftRightTarget(8, 2, 8, right = true))
    assertEquals(2, leftRightTarget(8, 2, 8, right = false))
    // Anchor 8, caret 2: the handler compares start and end regardless of direction.
    assertEquals(8, leftRightTarget(2, 8, 2, right = true))
    assertEquals(2, leftRightTarget(2, 8, 2, right = false))
    // Caret outside the selection steps one character (cannot happen in Ideate; the rule says so).
    assertEquals(1, leftRightTarget(0, 2, 8, right = true))
    assertEquals(-1, leftRightTarget(0, 2, 8, right = false))
  }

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
}
