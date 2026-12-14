package io.github.safeuq.ideate.client.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import io.github.safeuq.ideate.client.ui.IconProvider
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.component.SearchTextField
import kotlin.test.Test

/** Row 26: the field's clear icon empties it and leaves the caret in it, as IntelliJ's does. */
@OptIn(ExperimentalTestApi::class)
class SearchFieldFocusTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Clear keeps the focus in the field.
   */
  @Test
  fun `clear keeps the focus in the field`() =
    runDesktopComposeUiTest(width = 400, height = 100) {
      setContent {
        var query by remember { mutableStateOf("") }
        CompositionLocalProvider(LocalIcons provides IconProvider { ColorPainter(Color.Gray) }) {
          SearchTextField(query, { query = it }, Modifier.testTag("field"))
        }
      }
      onNodeWithTag("field").performClick()
      onNodeWithTag("field").performTextInput("in")
      onNodeWithContentDescription("Clear").performClick()
      waitForIdle()
      onNodeWithTag("field").assertIsFocused()
      onNodeWithTag("field").performTextInput("out")
      onNodeWithTag("field").assertTextEquals("out")
    }
}
