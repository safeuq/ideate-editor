package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/15
 *
 * Text and pastes from the Android soft keyboard, composed words turned into editor edits.
 */
class KeyboardTextTest {
  /**
   * Records the edits as a string: a character typed, `⌫` Backspace, `⏎` Enter, `[…]` a paste,
   * `{…}` inserted.
   */
  private class Recorder : EditorTextTarget {
    val edits = StringBuilder()
    var before = ""

    override fun type(character: Char) {
      edits.append(character)
    }

    override fun enter() {
      edits.append('⏎')
    }

    override fun backspace() {
      edits.append('⌫')
    }

    override fun delete() = error("not sent by KeyboardText")

    override fun paste(text: String) {
      edits.append('[').append(text).append(']')
    }

    override fun insert(text: String) {
      edits.append('{').append(text).append('}')
    }

    override fun pasteClipboard() = error("not sent by KeyboardText")

    override fun copy() = error("not sent by KeyboardText")

    override fun cut() = error("not sent by KeyboardText")

    override fun selectAll() = error("not sent by KeyboardText")

    override fun textBeforeCaret(count: Int) = before.takeLast(count)

    override fun textAfterCaret(count: Int) = ""

    override fun selectedText() = ""
  }

  private val recorder = Recorder()
  private val keyboard = KeyboardText { recorder }

  @Test
  fun `one committed character is typed and a newline is Enter`() {
    keyboard.commit("a")
    keyboard.commit("\n")
    assertEquals("a⏎", recorder.edits.toString())
  }

  /**
   * A paste goes through the backend's clipboard, so each swiped word replaced what was copied.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/808
   */
  @Test
  fun `a word handed over at once is no paste but a clip of several lines is`() {
    keyboard.commit("hello")
    keyboard.setComposing("world")
    keyboard.finishComposing()
    keyboard.commit("a();\nb();")
    assertEquals("{hello}{world}[a();\nb();]", recorder.edits.toString())
  }

  @Test
  fun `composing text is typed as it grows and corrected with Backspace`() {
    keyboard.setComposing("h")
    keyboard.setComposing("he")
    keyboard.setComposing("hel")
    keyboard.setComposing("help")
    // The keyboard replaces its guess: only what differs is deleted; more than one new character
    // (a picked suggestion) is inserted.
    keyboard.commit("hello")
    keyboard.commit(" ")
    assertEquals("help⌫{lo} ", recorder.edits.toString())
  }

  @Test
  fun `finishing a composed word keeps it and starts the next one fresh`() {
    keyboard.setComposing("a")
    keyboard.setComposing("ab")
    keyboard.finishComposing()
    keyboard.setComposing("c")
    keyboard.setComposing("")
    assertEquals("abc⌫", recorder.edits.toString())
  }

  @Test
  fun `a word the keyboard resumes is not typed again`() {
    // Back in the editor after `sy` was typed, Gboard sends `syz` for `z`.
    recorder.before = "  sy"
    keyboard.setComposing("syz")
    assertEquals("z", recorder.edits.toString())
  }

  @Test
  fun `a clip Gboard adds to the composing word is inserted`() {
    recorder.before = "aa"
    keyboard.setComposing("aaMain.java")
    keyboard.finishComposing()
    assertEquals("{Main.java}", recorder.edits.toString())
  }

  /**
   * A deleted line of a Unified diff refuses the letters; the keyboard then has to start anew, or
   * it corrects a word that isn't there and deletes the file's own text.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/796
   */
  @Test
  fun `a refused letter is noticed and a typed one is not`() {
    recorder.before = "int field = 11;"
    keyboard.setComposing("h")
    assertTrue(keyboard.isMoved, "the text didn't take the h")
    recorder.before = "int field = 11;h"
    assertFalse(keyboard.isMoved)
  }

  /**
   * Gboard sends "fgh" letter by letter and corrects it at the space with three deletions; after an
   * arrow key those hit the file's own text.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/796
   */
  @Test
  fun `the caret leaving a word typed letter by letter is noticed`() {
    recorder.before = "a = "
    for (letter in "fgh") {
      keyboard.commit(letter.toString())
      recorder.before += letter
      assertFalse(keyboard.isMoved)
    }
    recorder.before = "a = fg"
    assertTrue(keyboard.isMoved, "an arrow key moved the caret")
    keyboard.deleteBefore(1)
    assertFalse(keyboard.isMoved, "the keyboard's own Backspace")
    keyboard.commit(" ")
    recorder.before = "somewhere else"
    assertFalse(keyboard.isMoved, "the word is done")
    assertEquals("fgh⌫ ", recorder.edits.toString())
  }

  /**
   * The editor gets the word with the correction, to look for it where the caret is by then.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/823
   */
  @Test
  fun `a correction names the word it is for`() {
    val corrections = mutableListOf<String>()
    val editor =
      object : EditorTextTarget by recorder {
        override fun correct(typed: String, deleted: Int, text: String) {
          corrections += "$typed-$deleted+$text"
        }
      }
    val keyboard = KeyboardText { editor }
    "fgh".forEach { keyboard.commit("$it") }
    keyboard.deleteBefore(3)
    keyboard.commit("ggh ")
    keyboard.setComposing("help")
    keyboard.setComposing("hello")
    assertEquals(listOf("fgh-3+", "-0+ggh ", "help-1+lo"), corrections)
    keyboard.finishComposing()
    corrections.clear()
    // Letters typed fast come as one text.
    keyboard.commit("fgh")
    keyboard.deleteBefore(3)
    keyboard.commit("ggh ")
    assertEquals(listOf("fgh-3+", "-0+ggh "), corrections)
    corrections.clear()
    keyboard.deleteBefore(1)
    keyboard.commit("word")
    assertEquals(emptyList(), corrections, "a Backspace for the text, and a swiped word")
  }

  @Test
  fun `new composing text that doesn't continue the word before the caret is typed`() {
    recorder.before = "sy "
    keyboard.setComposing("s")
    assertEquals("s", recorder.edits.toString())
  }
}
