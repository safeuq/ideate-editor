package io.github.safeuq.ideate.client.ui.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

/** The clear icon of a [SearchTextField]. */
@OptIn(ExperimentalTestApi::class)
class ClearButtonFocusTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1001
   *
   * Clearing a field that didn't have the caret puts it there, so the next keys are typed into it.
   */
  @Test
  fun clearingAFieldFocusesIt() {
    var query by mutableStateOf("font")
    showUi(300, 60, { SearchTextField(query, { query = it }, Modifier.testTag("field")) }) {
      onNode(hasSetTextAction()).assertIsNotFocused()
      onNodeWithContentDescription(IdeateBundle.message("search.field.clear")).performClick()
      assertEquals("", query)
      onNode(hasSetTextAction()).assertIsFocused()
    }
  }
}
