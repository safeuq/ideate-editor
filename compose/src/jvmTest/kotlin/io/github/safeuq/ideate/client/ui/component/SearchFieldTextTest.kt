package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

/** Where the text of a [SearchTextField] stands. */
@OptIn(ExperimentalTestApi::class)
class SearchFieldTextTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/342
   *
   * The text of the Settings' search field stood 1 lower than in JetBrains Client, where it is 18
   * below the outline: Swing rounds the room above it down.
   */
  @Test
  fun theTextStandsOneAboveTheMiddle() {
    showUi(
      300,
      60,
      { SearchTextField("", {}, Modifier.padding(10.dp).testTag("field"), placeholder = "Search") },
    ) {
      val field = onNodeWithTag("field").getUnclippedBoundsInRoot()
      val text = onNode(hasText("Search"), useUnmergedTree = true).getUnclippedBoundsInRoot()
      val middle = field.top + field.height / 2 - 1.dp
      assertEquals(middle.value, (text.top + text.height / 2).value, 0.5f)
    }
  }
}
