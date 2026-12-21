package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runDesktopComposeUiTest
import io.github.safeuq.ideate.client.session.CaretBlinking
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.terminal.TerminalCursor
import io.github.safeuq.ideate.client.session.terminal.TerminalCursorShape
import io.github.safeuq.ideate.client.session.terminal.TerminalKeyInput
import io.github.safeuq.ideate.client.session.terminal.TerminalScreen
import io.github.safeuq.ideate.client.session.terminal.TerminalScreenLine
import io.github.safeuq.ideate.client.session.terminal.TerminalTabState
import io.github.safeuq.ideate.client.ui.theme.caretBlinking
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TerminalBlinkTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The cursor blinks at the editor's "Caret blinking (ms)", as Reworked's `TerminalCursorPainter`
   * uses `caretBlinkPeriod`: at 1000 ms it is still drawn 600 ms in and gone 1100 ms in.
   */
  @Test
  fun theCursorBlinksAtTheEditorsPeriod() {
    val saved = caretBlinking
    caretBlinking = CaretBlinking(blinking = true, periodMillis = 1000)
    try {
      runDesktopComposeUiTest(200, 60) {
        mainClock.autoAdvance = false
        setContent {
          TerminalView(
            TerminalTabState(
              "SessionId#1",
              "Local",
              TerminalScreen(
                listOf(TerminalScreenLine(emptyList(), false)),
                10,
                1,
                TerminalCursor(0, 0, true, TerminalCursorShape.BLOCK, true),
                false,
              ),
            ),
            EditorScheme(
              "Test",
              listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
              emptyList(),
              emptyMap(),
            ),
            TerminalKeyInput({}, { _, _ -> }),
            TerminalActions({ _, _ -> }, {}, {}, {}, {}, {}),
            TerminalFocus(),
          )
        }
        mainClock.advanceTimeBy(100)
        assertTrue(white() > 0, "no cursor at the start")
        mainClock.advanceTimeBy(500)
        assertTrue(white() > 0, "the cursor went off before the editor's 1000 ms")
        mainClock.advanceTimeBy(500)
        assertTrue(white() == 0, "the cursor is still on after 1000 ms")
      }
    } finally {
      caretBlinking = saved
    }
  }

  private fun androidx.compose.ui.test.ComposeUiTest.white(): Int {
    val pixels = onRoot().captureToImage().toPixelMap()
    var count = 0
    for (x in 0 until pixels.width) for (y in 0 until pixels.height) {
      val pixel = pixels[x, y]
      if (pixel.red > 0.9f && pixel.green > 0.9f && pixel.blue > 0.9f) count++
    }
    return count
  }
}
