package io.github.safeuq.ideate.client.connect

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.LostEdit
import io.github.safeuq.ideate.client.session.PutBack
import io.github.safeuq.ideate.client.session.sha256
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LostEditsDialogTest {
  private var copied: String? = null
  private var read = 0
  private val clipboard =
    object : ClipboardManager {
      override fun getText(): AnnotatedString? = null

      override fun setText(annotatedString: AnnotatedString) {
        copied = annotatedString.text
      }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/530
   *
   * The dialog can open while the user types: their Enter and Escape do nothing, Copy leaves the
   * text there, and only OK ends it.
   */
  @Test
  fun onlyOkEndsTheText() {
    val edits =
      listOf(LostEdit("Main.java", 7, "int count = 0;"), LostEdit("notes.md", 3, "- milk", true))
    showUi(
      1000,
      700,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalClipboardManager provides clipboard,
        ) {
          LostEditsDialog(edits, { read++ })
        }
      },
    ) {
      onNodeWithText("Main.java:7").assertExists()
      onNodeWithText("int count = 0;").assertExists()
      onNodeWithText("notes.md:3 (too long, only the beginning is kept)").assertExists()
      // The keys go to whatever has the focus, which SelectionContainer does not tell a test.
      val typing = onNodeWithText("int count = 0;")
      typing.performKeyInput {
        pressKey(Key.Enter)
        pressKey(Key.Escape)
      }
      waitForIdle()
      assertEquals(null, copied)
      assertEquals(0, read)
      typing.performKeyInput {
        pressKey(Key.Tab)
        pressKey(Key.Enter)
      }
      waitForIdle()
      assertEquals(copiedText(edits), copied)
      assertEquals(0, read)
      onNodeWithText("OK").performClick()
      assertEquals(1, read)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * Text that was confirmed but never saved isn't among the typed text: both messages say so, and
   * Copy File has it.
   */
  @Test
  fun unsavedTextIsNamedAndCopied() {
    val typed = listOf(LostEdit("Main.java", 2, "typed"))
    val saved = KeptEdit("a", "/w/Main.java", "b", "b typed", sha256("b"), "/w", typed)
    val unsaved = saved.copy(savedHash = sha256("old"))
    var shown by mutableStateOf(saved)
    var discarding by mutableStateOf(false)
    showUi(
      1000,
      700,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalClipboardManager provides clipboard,
        ) {
          if (discarding) KeptEditsDialog(listOf(shown), {}, {})
          else LostEditsDialog(emptyList(), { read++ }, mapOf(shown to PutBack.Conflict("x")))
        }
      },
    ) {
      onNodeWithText("Copy File").assertDoesNotExist()
      shown = unsaved
      waitForIdle()
      onNodeWithText("Main.java may also have had", substring = true).assertExists()
      onNodeWithText("Copy File").performClick()
      assertEquals("b typed", copied)
      discarding = true
      waitForIdle()
      onNodeWithText("Discard deletes them too", substring = true).assertExists()
      onNodeWithText("Copy File").assertExists()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/530
   *
   * A long text scrolls in its box: on a phone held sideways, 800 × 360, both buttons are in the
   * window.
   */
  @Test
  fun aLongTextLeavesTheButtonsInTheWindow() {
    val edits = listOf(LostEdit("Main.java", 7, "int count = 0;\n".repeat(200)))
    showUi(
      800,
      360,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          LostEditsDialog(edits, {})
        }
      },
    ) {
      for (button in listOf("OK", "Copy")) {
        val bounds = onNodeWithText(button).getBoundsInRoot()
        assertTrue(bounds.bottom <= 350.dp, "$button ends at ${bounds.bottom}")
        assertTrue(bounds.bottom - bounds.top > 10.dp, "$button is ${bounds.bottom - bounds.top}")
      }
      assertTrue(onNodeWithText("Changes Lost").getBoundsInRoot().top >= 0.dp)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/530
   *
   * One text is copied as it was typed; several with their files and lines.
   */
  @Test
  fun oneTextIsCopiedAsItWasTyped() {
    val first = LostEdit("Main.java", 7, "  int count = 0;\n")
    assertEquals("  int count = 0;\n", copiedText(listOf(first)))
    assertEquals(
      "Main.java:7\n  int count = 0;\n\nnotes.md",
      copiedText(listOf(first, LostEdit("notes.md"))),
    )
  }
}
