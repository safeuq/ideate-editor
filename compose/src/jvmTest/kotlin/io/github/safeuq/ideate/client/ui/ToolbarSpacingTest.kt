package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

class ToolbarSpacingTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1071
   *
   * A tool window's buttons were 22 dp apart. IntelliJ has 26: a button of 22 and an
   * `ActionButtonBorder` of 2 on each side along the toolbar, across it 1.
   */
  @Test
  fun buttonsAre26Apart() {
    val entries = listOf("One", "Two").map { MenuItem(it, iconPath = "icon.svg", onClick = {}) }
    for (vertical in listOf(false, true)) {
      showUi(
        200,
        200,
        {
          CompositionLocalProvider(LocalIcons provides IconProvider { ColorPainter(Color.Red) }) {
            ToolWindowToolbar(entries, vertical = vertical)
          }
        },
      ) {
        val one = onNodeWithContentDescription("One").getUnclippedBoundsInRoot()
        val two = onNodeWithContentDescription("Two").getUnclippedBoundsInRoot()
        assertEquals(26.dp, if (vertical) two.top - one.top else two.left - one.left)
        assertEquals(22.dp, one.right - one.left)
      }
    }
  }
}
