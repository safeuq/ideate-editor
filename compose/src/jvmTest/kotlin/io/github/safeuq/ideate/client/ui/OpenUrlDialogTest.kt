package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class OpenUrlDialogTest {
  private fun answers(check: ComposeUiTest.() -> Unit): List<String> {
    val answers = mutableListOf<String>()
    showUi(
      800,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          OpenUrlDialog("https://example.com/a", { answers += "open" }, { answers += "close" })
        }
      },
    ) {
      check()
      waitForIdle()
    }
    return answers
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/494
   *
   * A URL the backend sends opens only after Open, and the question names it.
   */
  @Test
  fun aBackendUrlWaitsForOpen() {
    val question = "Remote host wants to open the following URL: https://example.com/a"
    assertEquals(emptyList(), answers { onNodeWithText(question).assertExists() })
    assertEquals(listOf("open"), answers { onNodeWithText("Open").performClick() })
    assertEquals(listOf("close"), answers { onNodeWithText("Cancel").performClick() })
  }
}
