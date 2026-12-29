package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import io.github.safeuq.ideate.client.repoRoot
import io.github.safeuq.ideate.client.ui.component.SearchTextField
import io.github.safeuq.ideate.client.ui.component.TextField
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.awaitCancellation

/** The soft keyboard leaves what is typed into a field as it is, as in a plain Android field. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class AutoCorrectionTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1145
   *
   * The class search with "WordsEnd" showed "Word send" and found nothing.
   */
  @Test
  fun noFieldAsksForAutoCorrection() {
    val tagged = Modifier.testTag("field")
    val fields =
      mapOf<String, @Composable () -> Unit>(
        "text field" to { TextField("", {}, tagged) },
        "text field with an own Enter key" to
          {
            TextField("", {}, tagged, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done))
          },
        "search field" to { SearchTextField("", {}, tagged) },
        "search field with Go" to { SearchTextField("", {}, tagged, onSubmit = {}) },
        "speed search" to { FocusedSearchText("", TextStyle.Default, {}, {}, {}) },
      )
    for ((name, field) in fields) runComposeUiTest {
      var keyboard: PlatformTextInputMethodRequest? = null
      setContent {
        InterceptPlatformTextInput(
          { request, _ ->
            keyboard = request
            awaitCancellation()
          },
        ) {
          field()
        }
      }
      // The speed search takes the focus by itself.
      if (name != "speed search") onNodeWithTag("field").requestFocus()
      waitForIdle()
      assertFalse(checkNotNull(keyboard) { "$name has no keyboard" }.imeOptions.autoCorrect, name)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1145
   *
   * Also the fields that don't go through [TextField], and those still to come.
   */
  @Test
  fun everyFieldOfItsOwnTurnsItOff() {
    val missing =
      repoRoot()
        .resolve("compose/src/commonMain")
        .walkTopDown()
        .filter { it.extension == "kt" }
        .filter { file ->
          val source = file.readText()
          val fields = Regex("""\bBasicTextField\(""").findAll(source).count()
          fields > Regex("""autoCorrectEnabled = false""").findAll(source).count()
        }
        .map { it.name }
        .toList()
    assertEquals(emptyList(), missing)
  }
}
