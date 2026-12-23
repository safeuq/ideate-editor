package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TrustedDomainsPageTest {
  private var domains by mutableStateOf(listOf("a.example", "b.example", "c.example"))

  private fun show(check: ComposeUiTest.() -> Unit) =
    showUi(
      700,
      500,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          TrustedDomainsPage(domains) { domains = it }
        }
      },
      check,
    )

  private fun ComposeUiTest.enter(text: String) {
    onNode(hasSetTextAction()).performTextReplacement(text)
    onNodeWithText("OK").performClick()
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/504
   *
   * Add puts the new domain, in lower case, at the end; one that is there already isn't doubled.
   */
  @Test
  fun addsADomain() = show {
    onNodeWithContentDescription("Add").performClick()
    enter(" Added.Example ")
    val added = listOf("a.example", "b.example", "c.example", "added.example")
    assertEquals(added, domains)
    onNodeWithContentDescription("Add").performClick()
    enter("a.example")
    assertEquals(added, domains)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/504
   *
   * Remove takes the selected domain away and selects the one that takes its place, so Delete can
   * go on from there; without a selection it does nothing.
   */
  @Test
  fun removesTheSelectedDomain() = show {
    onNodeWithContentDescription("Remove").performClick()
    assertEquals(3, domains.size)
    onNodeWithText("b.example").performClick()
    onNodeWithContentDescription("Remove").performClick()
    waitForIdle()
    assertEquals(listOf("a.example", "c.example"), domains)
    onNode(isFocused()).performKeyInput { pressKey(Key.Delete) }
    waitForIdle()
    assertEquals(listOf("a.example"), domains)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/504
   *
   * Enter edits the selected domain in its place.
   */
  @Test
  fun editsTheSelectedDomain() = show {
    onNodeWithText("a.example").performClick()
    onNode(isFocused()).performKeyInput {
      pressKey(Key.DirectionDown)
      pressKey(Key.Enter)
    }
    waitForIdle()
    enter("new.example")
    assertEquals(listOf("a.example", "new.example", "c.example"), domains)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/504
   *
   * The dialog is as wide as its message on one line needs, as in JetBrains Client.
   */
  @Test
  fun theDialogsMessageIsOneLine() = show {
    onNodeWithContentDescription("Add").performClick()
    waitForIdle()
    val message =
      onNodeWithText("No confirmation needed for opening a link to this domain")
        .getUnclippedBoundsInRoot()
    assertTrue(message.bottom - message.top < 25.dp, "$message")
  }
}
