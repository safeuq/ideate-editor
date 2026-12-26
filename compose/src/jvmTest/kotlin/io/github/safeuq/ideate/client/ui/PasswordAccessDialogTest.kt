package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import io.github.safeuq.ideate.client.session.PasswordAccessAnswer
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The question before the backend may use this device's saved passwords. */
@OptIn(ExperimentalTestApi::class)
class PasswordAccessDialogTest {
  private fun answer(act: ComposeUiTest.() -> Unit): PasswordAccessAnswer {
    val answers = mutableListOf<PasswordAccessAnswer>()
    showUi(
      800,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          PasswordAccessDialog { answers += it }
        }
      },
    ) {
      waitForIdle()
      act()
      waitForIdle()
    }
    return answers.single()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/906
   *
   * Each button gives its own answer; Enter and Escape say no.
   */
  @Test
  fun onlyAButtonMeansYes() {
    val buttons =
      mapOf(
        "Always Allow for This Backend" to PasswordAccessAnswer.ALWAYS,
        "Allow for This Session" to PasswordAccessAnswer.SESSION,
        "Deny" to PasswordAccessAnswer.DENY,
      )
    for ((text, expected) in buttons) assertEquals(
      expected,
      answer { onNodeWithText(text).performClick() },
    )
    for (pressed in listOf(Key.Enter, Key.Escape)) assertEquals(
      PasswordAccessAnswer.DENY,
      answer { onNode(isFocused()).performKeyInput { pressKey(pressed) } },
      "$pressed",
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/906
   *
   * The buttons need more than 450 dp; the message still wraps at 450, as `AlertDialog` does.
   */
  @Test
  fun theMessageIsAtMost450Wide() {
    showUi(
      800,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) { PasswordAccessDialog {} }
      },
    ) {
      val message = onNodeWithText("The remote IDE backend", substring = true)
      assertTrue(message.getBoundsInRoot().width <= 450.dp, "${message.getBoundsInRoot()}")
    }
  }
}
