package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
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
import kotlin.test.assertTrue

class TerminalSelectionTest {
  private val cursor = TerminalCursor(9, 0, false, TerminalCursorShape.BLOCK, false)

  private fun line(text: String, wrapped: Boolean = false) =
    TerminalScreenLine(listOf(TerminalRun(0, text.length, text)), wrapped)

  private fun screenOf(vararg lines: TerminalScreenLine) =
    TerminalScreen(lines.toList(), 10, lines.size, cursor, false)

  private fun TerminalScreen.selected(from: Cell, to: Cell) =
    lines.indices.map { row -> selectedPart(this, from to to, row, 1f).map { it.left..it.right } }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1128
   *
   * As wide as the text, and one cell more where it goes on in the next line, also an empty one.
   */
  @Test
  fun aSelectionIsAsWideAsTheText() =
    assertEquals(
      listOf(listOf(1f..5f), listOf(0f..1f), listOf(0f..3f), emptyList()),
      screenOf(line("abcd      "), line("          "), line("abcdef    "), line("abc       "))
        .selected(Cell(0, 1), Cell(2, 2)),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1128
   *
   * A line that runs past the edge has nothing behind the text of its first row; a selection
   * dragged past a line's text ends with the text.
   */
  @Test
  fun aWrappedLineEndsWithItsText() =
    assertEquals(
      listOf(listOf(0f..10f), listOf(0f..2f)),
      screenOf(line("abcdefghij", wrapped = true), line("kl        "))
        .selected(Cell(0, 0), Cell(1, 8)),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1128
   *
   * Blanks with a background count as text, such as a program's title bar.
   */
  @Test
  fun colouredBlanksAreSelected() {
    val bar =
      TerminalScreenLine(
        listOf(
          TerminalRun(0, 2, "ab"),
          TerminalRun(2, 4, "    ", background = TerminalPaint.Indexed(1)),
          TerminalRun(6, 4, "    "),
        ),
        false,
      )
    assertEquals(listOf(listOf(0f..6f)), screenOf(bar).selected(Cell(0, 0), Cell(0, 9)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1128
   *
   * Dragged over two lines: the longer one's right corners are round, and nothing is selected at
   * the terminal's right edge.
   */
  @Test
  fun aDraggedSelectionHasRoundCorners() {
    showUi(400, 100, content = { terminal(blueWithoutFocus = true) }) {
      onRoot().performMouseInput {
        moveTo(Offset(9f, 10f))
        press()
        moveTo(Offset(60f, 45f))
        moveTo(Offset(300f, 45f))
        release()
      }
      waitForIdle()
      val pixels = onRoot().captureToImage().toPixelMap()
      val widths =
        (0 until pixels.height)
          .map { y -> (0 until pixels.width).count { x -> pixels[x, y] == Color.Blue } }
          .filter { it > 0 }
      assertTrue(widths.max() < 200, "selected up to ${widths.max()} px")
      // The first line's upper corners, then its full width.
      assertTrue(widths.first() < widths.max(), "widths $widths")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1132
   *
   * A drag takes the focus with its press, so its selection is blue; it is grey (green here) once
   * the focus is elsewhere.
   */
  @Test
  fun aSelectionIsGreyWithoutTheFocus() {
    val elsewhere = FocusRequester()
    showUi(
      400,
      110,
      content = {
        Column {
          Box(Modifier.size(10.dp).focusRequester(elsewhere).focusable())
          terminal(blueWithoutFocus = false)
        }
      },
    ) {
      fun colours(): Set<Color> {
        val pixels = onRoot().captureToImage().toPixelMap()
        return (0 until pixels.height)
          .flatMap { y -> (0 until pixels.width).map { pixels[it, y] } }
          .filter { it == Color.Blue || it == Color.Green }
          .toSet()
      }
      runOnIdle { elsewhere.requestFocus() }
      onRoot().performMouseInput {
        moveTo(Offset(9f, 20f))
        press()
        moveTo(Offset(60f, 55f))
        release()
      }
      waitForIdle()
      assertEquals(setOf(Color.Blue), colours())
      runOnIdle { elsewhere.requestFocus() }
      waitForIdle()
      assertEquals(setOf(Color.Green), colours())
    }
  }

  @Composable
  private fun terminal(blueWithoutFocus: Boolean) {
    val tab = remember {
      TerminalTabState(
        "SessionId#1",
        "Local",
        screenOf(line("abcdef    "), line("ab        "), line("          ")),
      )
    }
    val scheme =
      EditorScheme(
        "Test",
        listOf(mapOf("TEXT" to TextStyle(foreground = 0xFF000000, background = 0xFF000000))),
        listOf(
          mapOf(
            "SELECTION_BACKGROUND" to 0xFF0000FF,
            "SELECTION_BACKGROUND_INACTIVE" to if (blueWithoutFocus) 0xFF0000FF else 0xFF00FF00,
          ),
        ),
        emptyMap(),
      )
    TerminalView(
      tab,
      scheme,
      TerminalKeyInput({}, { _, _ -> }),
      TerminalActions({ _, _ -> }, {}, {}, {}, {}, {}),
      TerminalFocus(),
    )
  }
}
