package io.github.safeuq.ideate.client.ui.keymap

import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class KeyEventStrokesTest {
  private fun assertStroke(
    text: String,
    key: Key,
    shift: Boolean = false,
    control: Boolean = false,
    alt: Boolean = false,
    meta: Boolean = false,
  ) {
    val stroke = checkNotNull(keyStrokeOf(key, shift, control, alt, meta)) { "No stroke for $key" }
    assertEquals(KeyStrokeText.parse(text)?.keyCode, stroke.keyCode, text)
    assertEquals(KeyStrokeText.parse(text)?.modifiers, stroke.modifiers, text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * Keys become the strokes the keymaps name.
   */
  @Test
  fun `keys become the strokes the keymaps name`() {
    assertStroke("meta O", Key.O, meta = true)
    assertStroke("control shift N", Key.N, shift = true, control = true)
    assertStroke("alt BACK_SPACE", Key.Backspace, alt = true)
    assertStroke("F12", Key.F12)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * A modifier key alone is no stroke.
   */
  @Test
  fun `a modifier key alone is no stroke`() {
    assertNull(keyStrokeOf(Key.ShiftLeft, shift = true, control = false, alt = false, meta = false))
    assertNull(keyStrokeOf(Key.MetaLeft, shift = false, control = false, alt = false, meta = true))
  }
}
