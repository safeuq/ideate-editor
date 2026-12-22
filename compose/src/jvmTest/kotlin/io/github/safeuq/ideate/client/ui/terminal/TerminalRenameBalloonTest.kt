package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Rename Session's balloon (`RenamePopup`): "Session name:" over a field holding the tab's title.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/492
 */
@OptIn(ExperimentalTestApi::class)
class TerminalRenameBalloonTest {
  private val renamed = mutableListOf<String>()
  private var closes = 0

  private fun balloon(check: androidx.compose.ui.test.ComposeUiTest.() -> Unit) =
    showUi(
      300,
      200,
      {
        var open by remember { mutableStateOf(true) }
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          if (open)
            TerminalRenameBalloon(
              "Remote",
              onRename = { renamed += it },
              onClose = {
                closes++
                open = false
              },
            )
        }
      },
      check,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Enter with a name renames the tab and closes the balloon.
   */
  @Test
  fun enterWithANameRenames() = balloon {
    onNodeWithText("Session name:").assertExists()
    val field = onNode(hasSetTextAction())
    field.performTextClearance()
    field.performTextInput("Build")
    field.performKeyInput { pressKey(Key.Enter) }
    waitForIdle()
    assertEquals(listOf("Build"), renamed)
    assertEquals(1, closes)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Enter on an empty field keeps the balloon open with nothing renamed (the error outline); Escape
   * closes it without a rename.
   */
  @Test
  fun anEmptyNameDoesNotCloseAndEscapeCancels() = balloon {
    val field = onNode(hasSetTextAction())
    field.performTextClearance()
    field.performKeyInput { pressKey(Key.Enter) }
    waitForIdle()
    assertEquals(0, closes)
    field.performKeyInput { pressKey(Key.Escape) }
    waitForIdle()
    assertEquals(emptyList(), renamed)
    assertEquals(1, closes)
  }
}
