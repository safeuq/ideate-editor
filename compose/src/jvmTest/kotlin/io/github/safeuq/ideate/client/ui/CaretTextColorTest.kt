package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** The colour of the character over a block caret (EditorCaretPainter.paintCaretText). */
class CaretTextColorTest {

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/391
   *
   * White on dark black on light.
   */
  @Test
  fun whiteOnDarkBlackOnLight() {
    // A dark caret colour: the character over it is white.
    assertEquals(0xFFFFFFFF, caretTextColor(0xFF000000))
    // A light caret colour: black.
    assertEquals(0xFF000000, caretTextColor(0xFFFFFFFF))
    // Darcula's caret (CED0D6) is light: black.
    assertEquals(0xFF000000, caretTextColor(0xFFCED0D6))
    // Darcula's background (1E1F22) is dark: white.
    assertEquals(0xFFFFFFFF, caretTextColor(0xFF1E1F22))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/392
   *
   * Block caret widths.
   */
  @Test
  fun blockCaretWidths() {
    fun block(caretColumn: Int, lineLength: Int, columnX: (Int) -> Float) =
      blockCaret(caretColumn, lineLength, columnX, charWidth = 8f, caretTop = 2f, caretHeight = 17f)
    // Column 3 of a 10-long line: left 3 * 8 + 40 = 64, width to the next column 8, character
    // redrawn.
    assertEquals(
      BlockCaret(64f, 2f, 8f, 17f, true),
      block(3, 10, { it * 8f + 40f }),
    )
    // Column 10 of a 10-long line is the end: width one plain space (charWidth 8), no
    // character under the block.
    assertEquals(BlockCaret(120f, 2f, 8f, 17f, false), block(10, 10, { it * 8f + 40f }))
    // A wide character at column 1: the next column starts 16 px further, so the block is
    // 16 wide (width from the columns, never from charWidth).
    assertEquals(
      BlockCaret(8f, 2f, 16f, 17f, true),
      block(1, 3, { listOf(0f, 8f, 24f, 32f)[it] }),
    )
  }
}
