package io.github.safeuq.ideate.client.ui.terminal

import io.github.safeuq.ideate.client.session.terminal.TerminalRun
import io.github.safeuq.ideate.client.session.terminal.TerminalScreen
import io.github.safeuq.ideate.client.session.terminal.TerminalScreenLine
import io.github.safeuq.ideate.client.session.terminal.terminalLogicalLines
import io.github.safeuq.ideate.client.ui.FindOptions
import io.github.safeuq.ideate.client.ui.FindResult
import io.github.safeuq.ideate.client.ui.findAll
import kotlin.test.Test
import kotlin.test.assertEquals

/** The terminal's Find, as IntelliJ's `TerminalSearchSession`. */
class TerminalSearchSessionTest {
  private val rows = listOf("make", "error: one", "ok", "Error: two", "done")
  private val screen =
    TerminalScreen.EMPTY.copy(
      lines = rows.map { TerminalScreenLine(listOf(TerminalRun(0, it.length, it)), false) },
      columns = 20,
      rows = rows.size,
    )
  private val lines = terminalLogicalLines(screen)

  private fun matches(options: FindOptions) =
    terminalMatches(
      screen,
      lines,
      (findAll(terminalSearchText(lines), options) as FindResult.Matches).ranges,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Each match becomes its row and columns; Match Case leaves out "Error".
   */
  @Test
  fun matchesAreRowsAndColumns() {
    assertEquals(
      listOf(TerminalMatch(1, 0, 5), TerminalMatch(3, 0, 5)),
      matches(FindOptions("error")),
    )
    assertEquals(listOf(TerminalMatch(1, 0, 5)), matches(FindOptions("error", matchCase = true)))
    assertEquals(
      listOf(TerminalMatch(1, 7, 10), TerminalMatch(4, 1, 4)),
      matches(FindOptions("o.e", regex = true)),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The first match shown is `firstOccurrenceAtOrAfterCaret`'s: the first starting three lines
   * below the view's top, but the last match when that is the very first one or none is that low.
   */
  @Test
  fun firstMatchIsIntelliJs() {
    val found = listOf(TerminalMatch(1, 0, 5), TerminalMatch(5, 0, 5), TerminalMatch(9, 0, 5))
    // Top row 1: the first at row 4 or lower is the second match.
    assertEquals(1, firstTerminalMatch(found, topRow = 1))
    // Top row 0: the first at row 3 or lower is again the second.
    assertEquals(1, firstTerminalMatch(found, topRow = 0))
    // Top row -3 (the very first match qualifies): the last one.
    assertEquals(2, firstTerminalMatch(found, topRow = -3))
    // Top row 7: none at row 10 or lower, so the last one.
    assertEquals(2, firstTerminalMatch(found, topRow = 7))
    assertEquals(-1, firstTerminalMatch(emptyList(), topRow = 0))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A match out of view is scrolled to the middle (`ScrollType.CENTER`); one in view stays put.
   */
  @Test
  fun aMatchOutOfViewIsCentred() {
    // 20 px lines, a 200 px view at top 400, 1000 px of scroll.
    assertEquals(400f, terminalTopToShow(top = 400f, lineTop = 500f, 20f, 200f, 1000f))
    assertEquals(10f, terminalTopToShow(top = 400f, lineTop = 100f, 20f, 200f, 1000f))
    assertEquals(0f, terminalTopToShow(top = 400f, lineTop = 40f, 20f, 200f, 1000f))
    assertEquals(1000f, terminalTopToShow(top = 0f, lineTop = 1180f, 20f, 200f, 1000f))
  }
}
