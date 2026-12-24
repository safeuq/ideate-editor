package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ProblemHoverPanelTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/590
   *
   * With two problems at one place the line between their texts stretched the popup to the width of
   * the screen. It is as wide as its longest text, the same as with that problem alone.
   */
  @Test
  fun twoProblemsAreAsWideAsTheLongerText() {
    val longer = "Cannot resolve symbol 'total'"
    fun width(vararg texts: String): Dp {
      var width = 0.dp
      showUi(
        1000,
        300,
        {
          Box(Modifier.testTag("problems")) {
            ProblemHoverPanel(texts.map(::AnnotatedString), null, {}, {}, {})
          }
        },
      ) {
        val bounds = onNodeWithTag("problems").getUnclippedBoundsInRoot()
        width = bounds.right - bounds.left
      }
      return width
    }
    assertEquals(width(longer), width(longer, "Not a statement"))
  }
}
