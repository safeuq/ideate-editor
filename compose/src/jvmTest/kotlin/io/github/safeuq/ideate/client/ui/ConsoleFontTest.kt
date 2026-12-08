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
  @Test
  fun aConsoleTakesTheConsoleFont() {
    editorFont = EditorFont(size = 12f, lineSpacing = 1.2f)
    consoleFont = EditorFont(size = 15f, lineSpacing = 1.4f)
    assertEquals(EditorFont(size = 15f, lineSpacing = 1.4f), fontFor(isConsole = true))
    assertEquals(EditorFont(size = 12f, lineSpacing = 1.2f), fontFor(isConsole = false))
    editorFont = EditorFont()
    consoleFont = EditorFont()
  }
}
