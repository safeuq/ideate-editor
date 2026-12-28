package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class MarkObjectDialogTest {
  private fun answer(check: ComposeUiTest.() -> Unit): List<String?> {
    val answers = mutableListOf<String?>()
    showUi(
      800,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          MarkObjectDialog("list", answers::add)
        }
      },
    ) {
      waitForIdle()
      check()
      waitForIdle()
    }
    return answers
  }

  /**
   * An object couldn't be marked. The dialog suggests the value's name, its field has the focus and
   * the preview follows it; Enter and OK give the label, Cancel and Escape none.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun theDialogAsksForTheLabel() {
    val typed = answer {
      // The field and the preview.
      assertEquals(2, onAllNodesWithText("list").fetchSemanticsNodes().size)
      onNode(isFocused()).performTextReplacement(" first ")
      waitForIdle()
      onNodeWithText("first").assertExists()
      onNode(isFocused()).performKeyInput { pressKey(Key.Enter) }
    }
    assertEquals(listOf<String?>("first"), typed)
    assertEquals(listOf<String?>("list"), answer { onNodeWithText("OK").performClick() })
    assertEquals(listOf<String?>(null), answer { onNodeWithText("Cancel").performClick() })
    assertEquals(
      listOf<String?>(null),
      answer { onNode(isFocused()).performKeyInput { pressKey(Key.Escape) } },
    )
  }
}
