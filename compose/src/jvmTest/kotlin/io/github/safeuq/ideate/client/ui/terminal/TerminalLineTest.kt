package io.github.safeuq.ideate.client.ui.terminal

import io.github.safeuq.ideate.client.session.EditorFont
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The terminal's line height and baseline, as JetBrains Client's terminal editor has them (row
 * 166).
 */
class TerminalLineTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/329
   *
   * Matches the clients terminal.
   */
  @Test
  fun matchesTheClientsTerminal() {
    // Size 12 at density 2: 17 and 13 units (measured in the client), not Compose's ceil(31.68) =
    // 32.
    assertEquals(34f to 26f, terminalLine(EditorFont(12f, 1f), 2f))
    // Size 13: ascent 14 + descent 4 = 18, baseline 14.
    assertEquals(36f to 28f, terminalLine(EditorFont(13f, 1f), 2f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/329
   *
   * Rows are the whole height over the line height.
   */
  @Test
  fun rowsAreTheWholeHeightOverTheLineHeight() {
    // JetBrains Client's terminal: 283 units high at density 2 = 566 px, 34 px lines: `stty size`
    // 16.
    assertEquals(16, terminalRows(566f, 34f))
  }
}
