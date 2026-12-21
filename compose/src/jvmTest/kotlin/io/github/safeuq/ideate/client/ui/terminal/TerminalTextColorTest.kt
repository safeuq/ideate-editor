package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import kotlin.test.assertTrue

class TerminalTextColorTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/82
   *
   * `drawText(measurer, text, topLeft, style)` reuses the measurer's cached layout of the same
   * text, which keeps the color it was first measured in, so a letter drawn again in a new color
   * kept its old one (a letter last drawn under the cursor stayed in the background color). Here
   * "b" is drawn red, then green.
   */
  @Test
  fun aLetterDrawnAgainTakesItsNewColor() {
    fun tab(argb: Long) =
      TerminalTabState(
        "SessionId#1",
        "Local",
        TerminalScreen(
          listOf(
            TerminalScreenLine(listOf(TerminalRun(0, 1, "b", TerminalPaint.Rgb(argb))), false),
          ),
          10,
          1,
          TerminalCursor(5, 0, false, TerminalCursorShape.BLOCK, false),
          false,
        ),
      )
    var shown by mutableStateOf(tab(0xFFFF0000))
    val scheme =
      EditorScheme(
        "Test",
        listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
        emptyList(),
        emptyMap(),
      )
    showUi(
      200,
      60,
      content = {
        TerminalView(
          shown,
          scheme,
          TerminalKeyInput({}, { _, _ -> }),
          TerminalActions({ _, _ -> }, {}, {}, {}, {}, {}),
          TerminalFocus(),
        )
      },
    ) {
      // Frame 1 measures "b" in red.
      assertTrue(colored(onRoot().captureToImage().toPixelMap()).first > 0, "frame 1 has no red")
      shown = tab(0xFF00FF00)
      waitForIdle()
      val (red, green) = colored(onRoot().captureToImage().toPixelMap())
      assertTrue(green > 0 && red == 0, "frame 2's b: $red red pixels, $green green pixels")
    }
  }

  /** Strongly red and strongly green pixels: (red, green). */
  private fun colored(pixels: androidx.compose.ui.graphics.PixelMap): Pair<Int, Int> {
    var red = 0
    var green = 0
    for (x in 0 until pixels.width) for (y in 0 until pixels.height) {
      val pixel = pixels[x, y]
      if (pixel.red > 0.5f && pixel.green < 0.2f) red++
      if (pixel.green > 0.5f && pixel.red < 0.2f) green++
    }
    return red to green
  }
}
