package io.github.safeuq.ideate.client.ui.terminal

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The terminal's cell widths for the column spacing setting (row 169): a column is `glyphWidth ×
 * columnSpacing` wide, the extra is what IntelliJ centres a glyph in (`ComplexTextFragment.java`:
 * 78-110).
 */
class CellMetricsWidthsTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/196
   *
   * Spreads the cell by the column spacing.
   */
  @Test
  fun spreadsTheCellByTheColumnSpacing() {
    // No spacing: the cell is the glyph, there is no extra.
    val (cell, extra) = cellMetricsWidths(7f, 1f)
    assertEquals(7f, cell)
    assertEquals(0f, extra)
    // 1.2 over a 10 px glyph: a 12 px column, 2 px of extra.
    val (wide, wideExtra) = cellMetricsWidths(10f, 1.2f)
    assertEquals(12f, wide, 1e-3f)
    assertEquals(2f, wideExtra, 1e-3f)
  }
}
