package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

/** The context menu below a tree's rows: it is about the selected row, as IntelliJ's. */
@OptIn(ExperimentalTestApi::class)
class TreeEmptyAreaMenuTest {
  private val menus = mutableListOf<Int?>()
  private val selections = mutableListOf<Int>()

  private fun tree(rows: Int, selected: Int?, check: ComposeUiTest.() -> Unit) {
    val nodes =
      (0 until rows).associateWith {
        TreeNode(
          it,
          null,
          listOf(TextFragment("row $it", 0, null)),
          emptyList(),
          false,
          false,
          null,
          it,
        )
      }
    val tree = mutableStateOf(ProjectTree(nodes, selected = selected))
    showUi(
      300,
      300,
      {
        ProjectTreeView(
          tree.value,
          {},
          onSelect = {
            selections += it.id
            tree.value = tree.value.copy(selected = it.id)
          },
          {},
          Modifier.size(300.dp),
          onMenu = { menus += it?.id },
          menuEntries = { listOf(MenuItem("Delete")) },
        )
      },
      check,
    )
  }

  private fun ComposeUiTest.menuCount() = onAllNodesWithText("Delete").fetchSemanticsNodes().size

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1135
   *
   * Nothing opened there. The selection stays, and the menu is about it.
   */
  @Test
  fun belowTheRowsItIsAboutTheSelectedRow() =
    tree(rows = 3, selected = 1) {
      onAllNodes(isRoot()).onFirst().performMouseInput { rightClick(Offset(100f, 250f)) }
      waitForIdle()
      assertEquals(listOf<Int?>(1), menus)
      assertEquals(emptyList(), selections)
      assertEquals(1, menuCount())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1135
   *
   * Without a selection it is about no row, not about the last one.
   */
  @Test
  fun withoutASelectionItIsAboutNothing() =
    tree(rows = 3, selected = null) {
      onAllNodes(isRoot()).onFirst().performMouseInput { rightClick(Offset(100f, 250f)) }
      waitForIdle()
      assertEquals(listOf<Int?>(null), menus)
      assertEquals(1, menuCount())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1135
   *
   * A long press does the same; a finger that moves on only scrolls.
   */
  @Test
  fun aLongPressOpensItToo() =
    tree(rows = 3, selected = 1) {
      onAllNodes(isRoot()).onFirst().performTouchInput {
        swipe(Offset(100f, 280f), Offset(100f, 150f), durationMillis = 1500)
      }
      waitForIdle()
      assertEquals(emptyList(), menus)
      onAllNodes(isRoot()).onFirst().performTouchInput { longClick(Offset(100f, 250f)) }
      waitForIdle()
      assertEquals(listOf<Int?>(1), menus)
      assertEquals(1, menuCount())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1135
   *
   * A row keeps its own menu, also the lowest one of a tree that is longer than its window.
   */
  @Test
  fun aRowKeepsItsOwnMenu() =
    tree(rows = 40, selected = 1) {
      onNodeWithText("row 3").performMouseInput { rightClick() }
      waitForIdle()
      assertEquals(listOf<Int?>(3), menus)
      assertEquals(listOf(3), selections)
      assertEquals(1, menuCount())
    }
}
