package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import io.github.safeuq.ideate.client.testing.boundsOfTag
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class EditorFloatingToolbarSizeTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/443
   *
   * The Load Maven Changes box keeps JetBrains Client's measured sizes (intellij-inspector,
   * 2026-12-16): box 66 × 34, buttons 22 square at 9 and 35 from its left, 6 from its top.
   */
  @Test
  fun theBoxHasTheClientsSizes() =
    showUi(
      300,
      100,
      {
        EditorFloatingToolbars(
          listOf(
            FloatingToolbar(
              path = "pom.xml",
              autoHide = false,
              items =
                listOf(
                  MenuItem("Sync Changes", iconPath = "expui/actions/buildLoadChanges.svg"),
                  MenuItem("Hide This Notification", iconPath = "expui/general/close.svg"),
                ),
            ),
          ),
          pointerMoves = 0,
          escapes = 0,
          modifier = Modifier.testTag("toolbars"),
        )
      },
    ) {
      mainClock.advanceTimeBy(1_000)
      val box = boundsOfTag("toolbars")
      assertEquals(66.dp to 34.dp, box.width to box.height)
      val sync = onNodeWithContentDescription("Sync Changes").getBoundsInRoot()
      val hide = onNodeWithContentDescription("Hide This Notification").getBoundsInRoot()
      assertEquals(22.dp to 22.dp, sync.width to sync.height)
      assertEquals(listOf(9.dp, 35.dp), listOf(sync.left, hide.left).map { it - box.left })
      assertEquals(6.dp, sync.top - box.top)
    }
}
