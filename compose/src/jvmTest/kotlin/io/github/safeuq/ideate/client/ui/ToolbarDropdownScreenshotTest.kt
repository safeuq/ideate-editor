package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import io.github.safeuq.ideate.client.testing.assertScreenshot
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test

class ToolbarDropdownScreenshotTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/33
   *
   * A toolbar dropdown under the pointer has IntelliJ's box: the toolbar button's height,
   * MainToolbar.Dropdown's padding and the hover fill.
   */
  @Test
  fun aHoveredDropdownHasIntelliJsBox() =
    showUi(200, 40, { ToolbarDropdown(Modifier, onClick = {}) { BasicText("alpha") } }) {
      onNodeWithText("alpha").performMouseInput { moveTo(center) }
      assertScreenshot("toolbar-dropdown-hovered", maxDifferent = 0.0)
    }
}
