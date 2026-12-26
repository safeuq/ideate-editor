package io.github.safeuq.ideate.client.connect

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.LostEdit
import io.github.safeuq.ideate.client.session.sha256
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KeptEditsDialogTest {
  private var copied: String? = null
  private var closed = 0
  private var discarded = 0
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
   * Text that is only kept as it was typed is named with its place. Copy leaves it there, and only
   * Discard deletes it.
   */
  @Test
  fun typedTextIsShownCopiedAndDiscarded() {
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
          KeptEditsDialog(emptyList(), edits, { closed++ }, { discarded++ })
        }
      },
    ) {
      onNodeWithText("Main.java:7").assertExists()
      onNodeWithText("int count = 0;").assertExists()
      onNodeWithText("notes.md:3 (too long, only the beginning is kept)").assertExists()
      onNodeWithText("Copy").performClick()
      assertEquals(copiedText(edits), copied)
      onNodeWithText("Close").performClick()
      assertEquals(1 to 0, closed to discarded)
      onNodeWithText("Discard").performClick()
      assertEquals(1 to 1, closed to discarded)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * Text that was confirmed but never saved isn't among the typed text: the message says so, and
   * Copy File has it.
   */
  @Test
  fun unsavedTextIsNamedAndCopied() {
    val typed = listOf(LostEdit("Main.java", 2, "typed"))
    val saved = KeptEdit("a", "/w/Main.java", "b", "b typed", sha256("b"), "/w", typed)
    val unsaved = saved.copy(savedHash = sha256("old"))
    var shown by mutableStateOf(saved)
    showUi(
      1000,
      700,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalClipboardManager provides clipboard,
        ) {
          KeptEditsDialog(listOf(shown), emptyList(), {}, {})
        }
      },
    ) {
      onNodeWithText("Copy File").assertDoesNotExist()
      shown = unsaved
      waitForIdle()
      onNodeWithText("Main.java may also have had", substring = true).assertExists()
      onNodeWithText("Copy File").performClick()
      assertEquals("b typed", copied)
      onNodeWithText("Discard deletes them too", substring = true).assertExists()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/530
   *
   * A long text scrolls in its box: on a phone held sideways, 800 × 360, all buttons are in the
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
          KeptEditsDialog(emptyList(), edits, {}, {})
        }
      },
    ) {
      for (button in listOf("Close", "Discard", "Copy")) {
        val bounds = onNodeWithText(button).getBoundsInRoot()
        assertTrue(bounds.bottom <= 350.dp, "$button ends at ${bounds.bottom}")
        assertTrue(bounds.bottom - bounds.top > 10.dp, "$button is ${bounds.bottom - bounds.top}")
      }
      assertTrue(onNodeWithText("Unconfirmed Changes").getBoundsInRoot().top >= 0.dp)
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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   *
   * On a phone Copy File is in the list of Copy's button; Discard and Close stay buttons.
   */
  @Test
  fun aPhoneHasCopyFileInCopysList() {
    val typed = listOf(LostEdit("Main.java", 2, "typed"))
    val unsaved = KeptEdit("a", "/w/Main.java", "b", "b typed", sha256("old"), "/w", typed)
    showUi(
      360,
      700,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalClipboardManager provides clipboard,
        ) {
          KeptEditsDialog(listOf(unsaved), emptyList(), {}, {})
        }
      },
    ) {
      val tops = listOf("Close", "Discard", "Copy").map { boundsOfText(it).top }
      assertEquals(1, tops.toSet().size, "$tops")
      onNodeWithText("Copy File").assertDoesNotExist()
      onNodeWithContentDescription("Show drop-down menu").performClick()
      onNodeWithText("Copy File").performClick()
      assertEquals("b typed", copied)
    }
  }
}
