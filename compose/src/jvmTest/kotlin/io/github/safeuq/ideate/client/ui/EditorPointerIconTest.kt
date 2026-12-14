package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.input.pointer.PointerIcon
import kotlin.test.Test
import kotlin.test.assertEquals

class EditorPointerIconTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/75
   *
   * The editor shows the I-beam over the text, the arrow over the gutter and a hand over a link.
   */
  @Test
  fun eachAreaHasIntelliJsPointer() {
    assertEquals(PointerIcon.Text, editorPointerIcon(hand = false, overGutter = false))
    assertEquals(PointerIcon.Default, editorPointerIcon(hand = false, overGutter = true))
    assertEquals(PointerIcon.Hand, editorPointerIcon(hand = true, overGutter = false))
  }
}
