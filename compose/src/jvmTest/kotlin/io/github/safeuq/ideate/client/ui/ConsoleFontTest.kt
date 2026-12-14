package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.EditorFont
import io.github.safeuq.ideate.client.ui.theme.consoleFont
import io.github.safeuq.ideate.client.ui.theme.editorFont
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Row 169: a console editor draws with the console's font, every other editor with the editor's.
 */
class ConsoleFontTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/196
   *
   * A console takes the console font.
   */
  @Test
  fun aConsoleTakesTheConsoleFont() {
    editorFont = EditorFont(size = 12f, lineSpacing = 1.2f)
    consoleFont = EditorFont(size = 15f, lineSpacing = 1.4f)
    assertEquals(EditorFont(size = 15f, lineSpacing = 1.4f), fontFor(isConsole = true))
    assertEquals(EditorFont(size = 12f, lineSpacing = 1.2f), fontFor(isConsole = false))
    editorFont = EditorFont()
    consoleFont = EditorFont()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/196
   *
   * Row 169: the line number size is the editor's font size minus 1, floored at 1.
   */
  @Test
  fun lineNumberFontSizeFloorsAtOne() {
    assertEquals(11f, lineNumberFontSize(EditorFont(size = 12f)))
    assertEquals(12f, lineNumberFontSize(EditorFont(size = 13f)))
    assertEquals(1f, lineNumberFontSize(EditorFont(size = 1f)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/196
   *
   * Row 169: the delta comes from the advanced setting.
   */
  @Test
  fun lineNumberFontSizeTakesTheDelta() {
    assertEquals(12f, lineNumberFontSize(EditorFont(size = 12f), delta = 0))
  }
}
