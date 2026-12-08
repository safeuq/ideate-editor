package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** The colour of the character over a block caret (EditorCaretPainter.paintCaretText). */
class CaretTextColorTest {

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
}
