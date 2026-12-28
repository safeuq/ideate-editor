package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1123
   *
   * The popup of » doesn't take the focus, so Android gives Back to the window, which left the tool
   * window. Now Back closes the popup, and only the next one is the window's.
   */
  @Test
  fun backClosesTheHiddenButtons() {
    val entries = List(9) { MenuItem("Button $it", iconPath = "icon.svg", onClick = {}) }
    var back: (() -> Unit)? = null
    showUi(
      200,
      200,
      {
        CompositionLocalProvider(
          LocalIcons provides IconProvider { ColorPainter(Color.Red) },
          LocalBackHandler provides
            { enabled, onBack ->
              DisposableEffect(enabled) {
                back = onBack.takeIf { enabled }
                onDispose { back = null }
              }
            },
        ) {
          ToolWindowToolbar(entries, Modifier.width(100.dp))
        }
      },
    ) {
      assertNull(back)
      onNodeWithContentDescription(IdeateBundle.message("toolwindow.show.hidden.actions"))
        .performClick()
      onNode(isPopup()).assertExists()
      runOnIdle { back!!() }
      onNode(isPopup()).assertDoesNotExist()
      assertNull(back)
    }
  }
}
