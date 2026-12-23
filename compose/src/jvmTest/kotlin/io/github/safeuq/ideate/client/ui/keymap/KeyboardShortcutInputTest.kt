package io.github.safeuq.ideate.client.ui.keymap

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class KeyboardShortcutInputTest {
  private fun press(keyCode: Int, modifiers: Int, time: Long) =
    GestureKeyEvent(keyCode, KeyEventId.KEY_PRESSED, modifiers, time)

  private fun release(keyCode: Int, modifiers: Int, time: Long) =
    GestureKeyEvent(keyCode, KeyEventId.KEY_RELEASED, modifiers, time)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * Two presses of a modifier are a shortcut when each step comes within 300 ms, as
   * `ModifierDoubleClickShortcutDetector` has it; another key in between starts over.
   */
  @Test
  fun `a modifier pressed twice is recorded`() {
    fun result(vararg events: GestureKeyEvent): KeymapShortcut.Gesture? {
      val detector = ModifierDoubleClickShortcutDetector()
      return events.map(detector::detect).last()
    }
    val shift = SHIFT_DOWN_MASK
    assertEquals(
      KeymapShortcut.Gesture("shift shift", "dblClick"),
      result(
        press(VK_SHIFT, shift, 0),
        release(VK_SHIFT, 0, 100),
        press(VK_SHIFT, shift, 200),
        release(VK_SHIFT, 0, 300),
      ),
    )
    assertNull(
      result(
        press(VK_SHIFT, shift, 0),
        release(VK_SHIFT, 0, 100),
        press(VK_SHIFT, shift, 401),
        release(VK_SHIFT, 0, 500),
      ),
    )
    assertNull(
      result(
        press(VK_SHIFT, shift, 0),
        release(VK_SHIFT, 0, 50),
        press(0x41, 0, 60),
        press(VK_SHIFT, shift, 100),
        release(VK_SHIFT, 0, 150),
      ),
    )
    assertEquals(
      KeymapShortcut.Gesture("shift alt shift", "dblClick"),
      result(
        press(VK_SHIFT, shift or ALT_DOWN_MASK, 0),
        release(VK_SHIFT, ALT_DOWN_MASK, 50),
        press(VK_SHIFT, shift or ALT_DOWN_MASK, 100),
        release(VK_SHIFT, ALT_DOWN_MASK, 150),
      ),
    )
  }
}
