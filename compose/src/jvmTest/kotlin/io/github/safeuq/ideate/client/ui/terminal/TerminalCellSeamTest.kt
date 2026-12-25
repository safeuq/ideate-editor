package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.terminal.TerminalCursor
import io.github.safeuq.ideate.client.session.terminal.TerminalCursorShape
import io.github.safeuq.ideate.client.session.terminal.TerminalKeyInput
import io.github.safeuq.ideate.client.session.terminal.TerminalPaint
import io.github.safeuq.ideate.client.session.terminal.TerminalRun
import io.github.safeuq.ideate.client.session.terminal.TerminalScreen
import io.github.safeuq.ideate.client.session.terminal.TerminalScreenLine
import io.github.safeuq.ideate.client.session.terminal.TerminalTabState
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

class TerminalCellSeamTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/789
   *
   * Cells of one background colour beside and under each other make one even area, also when a
   * cell's edge falls between two pixels.
   */
  @Test
  fun cellsOfOneColourHaveNoSeams() {
    val green = TerminalPaint.Rgb(0xFF00FF00)
    val line = TerminalScreenLine(List(8) { TerminalRun(it, 1, " ", background = green) }, false)
    val cursor = TerminalCursor(9, 0, false, TerminalCursorShape.BLOCK, false)
    val tab =
      TerminalTabState(
        "SessionId#1",
        "Local",
        TerminalScreen(listOf(line, line, line), 10, 3, cursor, false),
      )
    val scheme =
      EditorScheme(
        "Test",
        listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
        emptyList(),
        emptyMap(),
      )
    showUi(
      200,
      100,
      content = {
        TerminalView(
          tab,
          scheme,
          TerminalKeyInput({}, { _, _ -> }),
          TerminalActions({ _, _ -> }, {}, {}, {}, {}, {}),
          TerminalFocus(),
        )
      },
    ) {
      val pixels = onRoot().captureToImage().toPixelMap()
      val cells = buildList {
        for (x in 0 until pixels.width) for (y in 0 until pixels.height) {
          if (pixels[x, y] == Color.Green) add(x to y)
        }
      }
      val columns = cells.minOf { it.first }..cells.maxOf { it.first }
      val rows = cells.minOf { it.second }..cells.maxOf { it.second }
      assertEquals(columns.count() * rows.count(), cells.size, "green pixels in $columns x $rows")
    }
  }
}
