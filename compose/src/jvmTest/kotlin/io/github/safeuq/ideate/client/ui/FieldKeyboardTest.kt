package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.ImeOptions
import androidx.compose.ui.text.input.KeyboardType
import io.github.safeuq.ideate.client.connect.JoinLinkField
import io.github.safeuq.ideate.client.repoRoot
import io.github.safeuq.ideate.client.ui.component.SearchTextField
import io.github.safeuq.ideate.client.ui.component.TextField
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.awaitCancellation

/** What the fields ask of the soft keyboard, as a plain Android field does. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class FieldKeyboardTest {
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
    for ((name, field) in fields) assertFalse(keyboardOptionsOf(name, field).autoCorrect, name)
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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1147
   *
   * The keyboard took a password for an ordinary text.
   */
  @Test
  fun passwordFieldsAreOnesForTheKeyboard() {
    val tagged = Modifier.testTag("field")
    val fields =
      mapOf<String, @Composable () -> Unit>(
        "password field" to { TextField("", {}, tagged, secret = true) },
        "password field with an own Enter key" to
          {
            TextField(
              "",
              {},
              tagged,
              secret = true,
              keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )
          },
        "join link" to { Box(tagged) { JoinLinkField("") {} } },
      )
    for ((name, field) in fields) {
      val options = keyboardOptionsOf(name, field)
      assertEquals(KeyboardType.Password, options.keyboardType, name)
      assertFalse(options.autoCorrect, name)
    }
    assertEquals(
      KeyboardType.Text,
      keyboardOptionsOf("text field") { TextField("", {}, tagged) }.keyboardType,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1147
   *
   * Also the fields that hide their text without [TextField]'s `secret`, and those still to come.
   */
  @Test
  fun everyHiddenTextIsAPasswordForTheKeyboard() {
    val missing =
      repoRoot()
        .resolve("compose/src/commonMain")
        .walkTopDown()
        .filter { it.extension == "kt" }
        .filter { file ->
          val source = file.readText()
          Regex("""visualTransformation =|\bPasswordVisualTransformation\(""")
            .containsMatchIn(source) && "KeyboardType.Password" !in source
        }
        .map { it.name }
        .toList()
    assertEquals(emptyList(), missing)
  }

  /** What [field] asks of the keyboard once it has the focus. */
  private fun keyboardOptionsOf(name: String, field: @Composable () -> Unit): ImeOptions {
    var keyboard: PlatformTextInputMethodRequest? = null
    runComposeUiTest {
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
      if (name != "speed search") onNode(hasSetTextAction()).requestFocus()
      waitForIdle()
    }
    return checkNotNull(keyboard) { "$name has no keyboard" }.imeOptions
  }
}
