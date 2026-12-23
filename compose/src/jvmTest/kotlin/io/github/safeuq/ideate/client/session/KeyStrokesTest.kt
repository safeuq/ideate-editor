package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.KeyStrokeModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Key codes and modifier masks as the backend sends them for IntelliJ's keymaps. */
class KeyStrokesTest {
  private fun stroke(keyCode: Int, modifiers: Int) =
    KeyStrokeModel('\uFFFF', keyCode, modifiers, false)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/2
   *
   * The backend's context menus show shortcuts: Shift+Cmd+C reads ⇧⌘C on a Mac, AWT's names off it.
   */
  @Test
  fun copyAbsolutePathIsShiftCommandC() {
    // VK_C with SHIFT_DOWN_MASK | META_DOWN_MASK.
    assertEquals("⇧⌘C", KeyStrokes.text(stroke(0x43, 0x40 or 0x100), mac = true))
    // Off a Mac the names and order are AWT's: KeymapTextContext.getModifiersText calls
    // KeyEvent.getKeyModifiersText, whose strings list Meta before Shift.
    assertEquals("Meta+Shift+C", KeyStrokes.text(stroke(0x43, 0x40 or 0x100), mac = false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/2
   *
   * macOS shortcut symbols come in Control, Option, Shift, Command order, not AWT's.
   */
  @Test
  fun macOrderIsControlOptionShiftCommand() {
    // Optimize Imports on macOS: ⌃⌥O, with the old CTRL_MASK | ALT_MASK bits.
    assertEquals("⌃⌥O", KeyStrokes.text(stroke(0x4F, 0x2 or 0x8), mac = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/2
   *
   * Function keys read "Ctrl+Shift+F9" off a Mac and named keys their symbols on one.
   */
  @Test
  fun functionAndNamedKeys() {
    assertEquals("Ctrl+Shift+F9", KeyStrokes.text(stroke(0x78, 0x80 or 0x40), mac = false))
    assertEquals("⌦", KeyStrokes.text(stroke(0x7F, 0), mac = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Expand All's first shortcut, ⌘ with the number pad's plus, read "add" on the Keymap page.
   */
  @Test
  fun numberPadKeys() {
    fun texts(mac: Boolean) =
      listOf(0x60, 0x69, 0x6A, 0x6B, 0x6D, 0x6F, 0x0208, 0x0209).map {
        KeyStrokes.text(stroke(it, 0), mac)
      }
    // MacKeymapUtil.getKeyText's, and java.awt.event.KeyEvent.getKeyText's off a Mac.
    assertEquals(listOf("⌨0", "⌨9", "⌨ *", "+", "-", "⌨/", "⌨", "+"), texts(mac = true))
    assertEquals(
      listOf(
        "NumPad-0",
        "NumPad-9",
        "NumPad *",
        "NumPad +",
        "NumPad -",
        "NumPad /",
        "Number Sign",
        "Plus",
      ),
      texts(mac = false),
    )
    assertEquals("⌘+", KeyStrokes.text(stroke(0x6B, 0x100), mac = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/2
   *
   * A key code IntelliJ has no name for shows no text rather than a crash or a placeholder.
   */
  @Test
  fun unknownKeyGivesNoText() {
    assertNull(KeyStrokes.text(stroke(0xFFFF, 0), mac = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/375
   *
   * Mac enter is return symbol.
   */
  @Test
  fun macEnterIsReturnSymbol() {
    // MacKeymapUtil.java:85 returns RETURN, "\u23CE" (MacKeymapUtil.java:32).
    assertEquals("⏎", KeyStrokes.text(stroke(0x0A, 0), mac = true))
    // Off a Mac the default falls through to AWT: awt.properties default "Enter".
    assertEquals("Enter", KeyStrokes.text(stroke(0x0A, 0), mac = false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/375
   *
   * Mac punctuation is typed as on the keyboard.
   */
  @Test
  fun macPunctuationIsTypedAsOnTheKeyboard() {
    // The macOS toolkit (LWCToolkit's awtosx.properties) writes these as typed; on other
    // platforms the awt.properties default names them ("Comma", "Quote").
    assertEquals(",", KeyStrokes.text(stroke(0x2C, 0), mac = true))
    assertEquals("'", KeyStrokes.text(stroke(0xDE, 0), mac = true))
    assertEquals("Comma", KeyStrokes.text(stroke(0x2C, 0), mac = false))
    assertEquals("Quote", KeyStrokes.text(stroke(0xDE, 0), mac = false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/375
   *
   * Mac key symbols.
   */
  @Test
  fun macKeySymbols() {
    // MacKeymapUtil.java:71, get(ESCAPE, …), ESCAPE at :22.
    assertEquals("⎋", KeyStrokes.text(stroke(0x1B, 0), mac = true))
    // MacKeymapUtil.java:70, get(BACKSPACE, …), BACKSPACE at :33.
    assertEquals("⌫", KeyStrokes.text(stroke(0x08, 0), mac = true))
    // MacKeymapUtil.java:75, get(DELETE, …), DELETE at :34.
    assertEquals("⌦", KeyStrokes.text(stroke(0x7F, 0), mac = true))
    // MacKeymapUtil.java:80, get(UP, …), UP at :39.
    assertEquals("↑", KeyStrokes.text(stroke(0x26, 0), mac = true))
    // MacKeymapUtil.java:76, get(HOME, …), HOME at :35.
    assertEquals("↖", KeyStrokes.text(stroke(0x24, 0), mac = true))
    // MacKeymapUtil.java:78, get(PAGE_UP, …), PAGE_UP at :37.
    assertEquals("⇞", KeyStrokes.text(stroke(0x21, 0), mac = true))
    // Off a Mac the awt.properties defaults.
    assertEquals("Escape", KeyStrokes.text(stroke(0x1B, 0), mac = false))
    assertEquals("Backspace", KeyStrokes.text(stroke(0x08, 0), mac = false))
    assertEquals("Delete", KeyStrokes.text(stroke(0x7F, 0), mac = false))
    assertEquals("Up", KeyStrokes.text(stroke(0x26, 0), mac = false))
    assertEquals("Home", KeyStrokes.text(stroke(0x24, 0), mac = false))
    assertEquals("Page Up", KeyStrokes.text(stroke(0x21, 0), mac = false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/375
   *
   * Named key combinations.
   */
  @Test
  fun namedKeyCombinations() {
    // ⌥ (OPTION, MacKeymapUtil.java:28, :53) then Space as the word (MacKeymapUtil.java:74).
    assertEquals("⌥Space", KeyStrokes.text(stroke(0x20, 0x200), mac = true))
    // "Alt" then "Space", AWT defaults via KeymapTextContext.java:219.
    assertEquals("Alt+Space", KeyStrokes.text(stroke(0x20, 0x200), mac = false))
    // ⌘ (COMMAND, MacKeymapUtil.java:30, :57) with the old META_MASK bit.
    assertEquals("⌘O", KeyStrokes.text(stroke(0x4F, 0x4), mac = true))
    // "Meta", AWT default via KeymapTextContext.java:219.
    assertEquals("Meta+O", KeyStrokes.text(stroke(0x4F, 0x4), mac = false))
    // Ctrl then Shift on the Mac (MacKeymapUtil.java:52, :54), same off it (AWT order).
    assertEquals("⌃⇧C", KeyStrokes.text(stroke(0x43, 0x80 or 0x40), mac = true))
    assertEquals("Ctrl+Shift+C", KeyStrokes.text(stroke(0x43, 0x80 or 0x40), mac = false))
    // F5 falls through both defaults (KeymapTextContext.java:183-184, MacKeymapUtil.java:104)
    // to AWT, awt.properties default "F5".
    assertEquals("F5", KeyStrokes.text(stroke(0x74, 0), mac = true))
    assertEquals("F5", KeyStrokes.text(stroke(0x74, 0), mac = false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/375
   *
   * AWT's VK_OPEN_BRACKET 0x5B, VK_BACK_SLASH 0x5C, VK_CLOSE_BRACKET 0x5D (not Windows' 0xDB-0xDD).
   */
  @Test
  fun bracketsAndBackslash() {
    // KeymapTextContext.java:177, :180, :181.
    assertEquals("Ctrl+[", KeyStrokes.text(stroke(0x5B, 0x80), mac = false))
    assertEquals("\\", KeyStrokes.text(stroke(0x5C, 0), mac = false))
    assertEquals("⌘]", KeyStrokes.text(stroke(0x5D, 0x100), mac = true))
  }
}
