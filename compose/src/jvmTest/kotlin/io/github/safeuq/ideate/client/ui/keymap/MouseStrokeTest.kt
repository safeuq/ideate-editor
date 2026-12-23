package io.github.safeuq.ideate.client.ui.keymap

import io.github.safeuq.ideate.client.ui.component.text
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MouseStrokeTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/579
   *
   * Keymap files write a mouse shortcut in more than one way; the client compares what they mean.
   */
  @Test
  fun `the same click is equal however it is written`() {
    assertEquals(
      KeymapShortcut.mouse("shift control button1"),
      KeymapShortcut.mouse("ctrl shift button1"),
    )
    assertEquals(
      MouseStroke(1, KeyStrokeText.ALT, 2),
      MouseStroke.parse("alt button1 doubleClick"),
    )
    // Trackpads only; kept as the file has it.
    assertNull(MouseStroke.parse("Force touch"))
    assertEquals("Force touch", KeymapShortcut.mouse("Force touch").keystroke)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/579 */
  @Test
  fun `the wheel has its own text`() {
    val up = MouseStroke(MouseStroke.WHEEL_UP, KeyStrokeText.CONTROL, 1)
    assertEquals("\u2303Wheel up", KeymapShortcut.mouse(up.toText()).text(mac = true))
    assertEquals("Ctrl+Wheel up", KeymapShortcut.mouse(up.toText()).text(mac = false))
  }
}
