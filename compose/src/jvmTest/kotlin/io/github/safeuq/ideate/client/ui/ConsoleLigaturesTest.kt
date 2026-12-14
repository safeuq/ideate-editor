package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.Ligatures
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Row 169's leftover: a console editor draws with the console's flag, every other editor with the
 * editor's.
 */
class ConsoleLigaturesTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/196
   *
   * A console takes the console flag.
   */
  @Test
  fun aConsoleTakesTheConsoleFlag() {
    val settings = Ligatures(editor = false, terminal = false, console = true)
    assertEquals(true, usesLigatures(settings, isConsole = true))
    assertEquals(false, usesLigatures(settings, isConsole = false))
    val other = Ligatures(editor = true, terminal = false, console = false)
    assertEquals(false, usesLigatures(other, isConsole = true))
    assertEquals(true, usesLigatures(other, isConsole = false))
  }
}
