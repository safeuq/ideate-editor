package io.github.safeuq.ideate.client.desktop

import com.jetbrains.SystemShortcuts.Shortcut
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals

class MacSystemShortcutsTest {
  /** By proxy: JetBrains Runtime gives null for an id the interface calls not null. */
  private fun given(id: String?, keyCode: Int, keyChar: Char, modifiers: Int): Shortcut =
    Proxy.newProxyInstance(
      Shortcut::class.java.classLoader,
      arrayOf(Shortcut::class.java),
    ) { _, method, _ ->
      when (method.name) {
        "getId" -> id
        "getKeyCode" -> keyCode
        "getKeyChar" -> keyChar
        "getModifiers" -> modifiers
        "getDescription" -> id?.let { "The $it" }
        else -> error("Unexpected call of ${method.name}")
      }
    } as Shortcut

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/535
   *
   * JetBrains Runtime gives a key by its code or by its letter. Keys without a modifier, unknown
   * ones and ⌘` (Ideate's own window switching) are left out, and the two for tabs come on top.
   */
  @Test
  fun `the Mac's shortcuts as key strokes`() {
    val none = KeyEvent.CHAR_UNDEFINED
    val read =
      MacSystemShortcuts.shortcutsOf(
        listOf(
          given("space right", KeyEvent.VK_RIGHT, none, InputEvent.CTRL_DOWN_MASK),
          given("by letter", 0, 'd', InputEvent.META_DOWN_MASK or InputEvent.ALT_DOWN_MASK),
          given("plain F11", KeyEvent.VK_F11, none, 0),
          given("no key", KeyEvent.VK_UNDEFINED, none, InputEvent.META_DOWN_MASK),
          given("FocusNextApplicationWindow", 0, '`', InputEvent.META_DOWN_MASK),
          // What JetBrains Runtime gives for ⌘Space: Spotlight, and the next input source.
          given("spotlight", KeyEvent.VK_SPACE, ' ', InputEvent.META_DOWN_MASK),
          given(null, KeyEvent.VK_META, ' ', InputEvent.META_DOWN_MASK),
          given("own tab", KeyEvent.VK_OPEN_BRACKET, none, META_SHIFT),
        ),
      )
    assertEquals(
      listOf(
        "ctrl right" to "The space right",
        "meta alt d" to "The by letter",
        "meta space" to "The spotlight",
        "shift meta open_bracket" to "The own tab",
        "shift meta close_bracket" to "Select Previous Tab Window",
      ),
      read.map { KeyStrokeText.toText(it.stroke) to it.name },
    )
  }

  private companion object {
    const val META_SHIFT = InputEvent.META_DOWN_MASK or InputEvent.SHIFT_DOWN_MASK
  }
}
