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
}
