package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.testing.assertScreenshot
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test

class TreeBandScreenshotTest {
  private fun node(id: Int, parentId: Int?, name: String, folder: Boolean) =
    TreeNode(
      id,
      parentId,
      listOf(TextFragment(name, 0, null)),
      emptyList(),
      folder,
      folder,
      "/$name",
      id,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/19
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/125
   *
   * Scrolled 40 px sideways, the selected row's band moves with the content: the panel's left edge
   * cuts it square (19), and its right end moves left by the scroll too (125).
   */
  @Test
  fun theSelectionBandScrollsWithTheRow() {
    val scroll = SidewaysScroll()
    showUi(
      200,
      60,
      {
        ProjectTreeView(
          ProjectTree(
            mapOf(
              1 to node(1, null, "project", folder = true),
              2 to node(2, 1, "AVeryLongFileNameThatIsWiderThanThePanel.kt", folder = false),
            ),
            expanded = setOf(1),
            selected = 2,
          ),
          onToggle = {},
          onSelect = {},
          onOpen = {},
          modifier = Modifier.fillMaxSize(),
          scroll = remember { scroll },
        )
      },
    ) {
      runOnIdle { scroll.x = 40f }
      waitForIdle()
      // The square corner (19) is about a dozen pixels, so none may differ.
      assertScreenshot("tree-band-scrolled", maxDifferent = 0.0)
    }
  }
}
