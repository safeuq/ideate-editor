package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ViewTextDialogTest {
  private fun answer(editable: Boolean, check: ComposeUiTest.() -> Unit): List<String?> {
    val answers = mutableListOf<String?>()
    showUi(
      800,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ViewTextDialog("one", editable, null, answers::add)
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
   * The menu of a value had no View Text. Set is there only for a String and works after a change;
   * Escape and Close change nothing.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun onlyAChangedTextCanBeSet() {
    val shown =
      answer(editable = false) {
        onNodeWithText("View Text").assertExists()
        onNodeWithText("one").assertExists()
        onNodeWithText("Set").assertDoesNotExist()
        onNode(isFocused()).performKeyInput { pressKey(Key.Escape) }
      }
    assertEquals(listOf<String?>(null), shown)
    val edited =
      answer(editable = true) {
        onNodeWithText("View/Edit Text").assertExists()
        onNodeWithText("Set").assertIsNotEnabled()
        onNodeWithTag("viewedText").performKeyInput {
          withKeyDown(Key.CtrlLeft) { pressKey(Key.Enter) }
        }
        onNodeWithTag("viewedText").performTextReplacement("one\ntwo")
        waitForIdle()
        onNodeWithText("Set").performClick()
      }
    assertEquals(listOf<String?>("one\ntwo"), edited)
    assertEquals(listOf<String?>(null), answer(true) { onNodeWithText("Close").performClick() })
  }
}
