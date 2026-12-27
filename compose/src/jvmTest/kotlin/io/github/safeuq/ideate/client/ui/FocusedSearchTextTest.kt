package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.CommitTextCommand
import androidx.compose.ui.text.input.SetComposingRegionCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.awaitCancellation

/** The field of a speed search with the soft keyboard. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class FocusedSearchTextTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/966
   *
   * The field dropped the word the soft keyboard had marked, so Android started its connection anew
   * about 20 times a second, and Back couldn't close the keyboard.
   */
  @Test
  fun theFieldKeepsTheWordTheKeyboardMarks() = runComposeUiTest {
    var text by mutableStateOf("")
    var keyboard: PlatformTextInputMethodRequest? = null
    setContent {
      InterceptPlatformTextInput(
        { request, _ ->
          keyboard = request
          awaitCancellation()
        },
      ) {
        FocusedSearchText(text, TextStyle.Default, { text = it }, {}, {})
      }
    }
    waitForIdle()
    val request = checkNotNull(keyboard) { "The field has no keyboard" }
    request.onEditCommand(listOf(CommitTextCommand("alph", 1)))
    waitForIdle()
    request.onEditCommand(listOf(SetComposingRegionCommand(0, 4)))
    waitForIdle()
    assertEquals("alph", text)
    assertEquals(TextRange(0, 4), request.value().composition)
  }
}
