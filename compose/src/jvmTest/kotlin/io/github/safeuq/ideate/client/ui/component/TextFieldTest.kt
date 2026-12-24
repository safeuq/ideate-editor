package io.github.safeuq.ideate.client.ui.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TextFieldTest {
  private var value by mutableStateOf("")
  private val typed = mutableListOf<String>()

  private fun ComposeUiTest.field() = onNode(hasSetTextAction())

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/800
   *
   * Search Everywhere's query comes back through the session's state. On the tablet the field was
   * drawn before that, went back to the older text, and "abc:" ended as ":".
   */
  @Test
  fun `letters typed before the owner's value is back stay`() = runComposeUiTest {
    setContent { TextField(value, { typed += it }) }
    for (letter in listOf("a", "b", "c")) field().performTextInput(letter)
    assertEquals(listOf("a", "ab", "abc"), typed)
    value = "a"
    field().assertTextEquals("abc")
    value = "abc"
    field().assertTextEquals("abc")
    // A text set from outside, also one that was typed before.
    value = "ab"
    field().assertTextEquals("ab")
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/800 */
  @Test
  fun `a letter deleted before the owner's value is back is told to the owner`() =
    runComposeUiTest {
      setContent { TextField(value, { typed += it }) }
      field().performTextInput("a")
      field().performKeyInput { pressKey(Key.Backspace) }
      assertEquals(listOf("a", ""), typed)
    }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/800 */
  @Test
  fun `a text the owner doesn't take goes away`() = runComposeUiTest {
    setContent { TextField(value, {}) }
    field().performTextInput("a")
    mainClock.advanceTimeBy(1100)
    field().assertTextEquals("")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/800
   *
   * Another text than the typed ones is taken at once, also while typed ones aren't back yet, with
   * the caret behind it: a cleared field, an entry of the history, a corrected text.
   */
  @Test
  fun `a text the owner sets is taken at once`() = runComposeUiTest {
    mainClock.autoAdvance = false
    setContent { TextField(value, { typed += it }) }
    fun shows(text: String) {
      mainClock.advanceTimeByFrame()
      field().assertTextEquals(text)
    }
    mainClock.advanceTimeByFrame()
    field().performTextInput("ab")
    value = "history"
    shows("history")
    field().performTextInput("x")
    shows("historyx")
    assertEquals("historyx", typed.last())
    value = "historyx"
    shows("historyx")
    value = ""
    shows("")
    field().performTextInput("a")
    shows("a")
  }
}
