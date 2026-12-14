package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.ui.IconProvider
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.ProjectTreeView
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Issue 359: a Structure row could be collapsed with the chevron but not expanded again. The row's
 * gesture detectors are keyed on the node id, so they kept the handlers of the first composition,
 * and StructureView's handler toggled the collapsed set it had then (empty), collapsing the row a
 * second time. The handlers a row calls must be the current ones.
 */
@OptIn(ExperimentalTestApi::class)
class TreeRowCurrentHandlersTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/359
   *
   * A second chevron click expands the row again.
   */
  @Test
  fun aSecondChevronClickExpandsTheRowAgain() =
    runDesktopComposeUiTest(width = 300, height = 200) {
      var collapsed by mutableStateOf(emptySet<Int>())
      setContent {
        CompositionLocalProvider(LocalIcons provides IconProvider { ColorPainter(Color.Gray) }) {
          // As StructureView: the handler toggles the set passed in at composition.
          Host(collapsed) { collapsed = it }
        }
      }
      onNodeWithContentDescription("Collapse").performClick()
      waitForIdle()
      assertEquals(setOf(1), collapsed)
      onNodeWithContentDescription("Expand").performClick()
      waitForIdle()
      assertEquals(emptySet(), collapsed)
    }

  @Composable
  private fun Host(collapsed: Set<Int>, onCollapsedChange: (Set<Int>) -> Unit) {
    fun node(id: Int, parent: Int?, children: Boolean) =
      TreeNode(
        id = id,
        parentId = parent,
        fragments = listOf(TextFragment("node$id", 0, null)),
        iconPaths = emptyList(),
        hasChildren = children,
        isDirectory = children,
        path = null,
        sortKey = id,
      )
    val nodes = mapOf(1 to node(1, null, true), 2 to node(2, 1, false))
    ProjectTreeView(
      tree = ProjectTree(nodes, nodes.keys - collapsed, null),
      onToggle = { node ->
        onCollapsedChange(if (node.id in collapsed) collapsed - node.id else collapsed + node.id)
      },
      onSelect = {},
      onOpen = {},
      modifier = Modifier.size(300.dp, 200.dp),
      opensParents = true,
    )
  }
}
