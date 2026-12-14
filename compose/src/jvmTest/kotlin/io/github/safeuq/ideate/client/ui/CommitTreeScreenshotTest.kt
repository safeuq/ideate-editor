package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.testing.assertScreenshot
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test

class CommitTreeScreenshotTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/282
   *
   * The Commit window's rows: a 24 dp check box at the renderer's left, the icon 28 dp after it,
   * and a default changelist's name in bold.
   */
  @Test
  fun commitRowsHaveTheClientsCheckBoxes() =
    showUi(
      240,
      60,
      {
        ProjectTreeView(
          ProjectTree(
            mapOf(
              1 to
                TreeNode(
                  1,
                  null,
                  listOf(TextFragment("Changes", 1, null)),
                  emptyList(),
                  true,
                  true,
                  null,
                  1,
                  checked = true,
                ),
              2 to
                TreeNode(
                  2,
                  1,
                  listOf(TextFragment("Main.kt", 0, null)),
                  listOf("fileTypes/text.svg"),
                  false,
                  false,
                  "/Main.kt",
                  2,
                  checked = false,
                ),
            ),
            expanded = setOf(1),
          ),
          onToggle = {},
          onSelect = {},
          onOpen = {},
          modifier = Modifier.fillMaxSize(),
        )
      },
    ) {
      assertScreenshot("commit-tree-check-boxes", maxDifferent = 0.0)
    }
}
