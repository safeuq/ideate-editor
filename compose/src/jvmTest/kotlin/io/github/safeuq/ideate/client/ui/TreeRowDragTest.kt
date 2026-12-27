package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

/** Dragging the rows `r0`, `r1`, … of a tree that is 200 wide and 120 high; rows are 24 high. */
class TreeRowDragTest {
  private var tree by mutableStateOf(ProjectTree())
  private val dropped = mutableListOf<String>()
  private val clicked = mutableListOf<String>()

  private fun ui(rows: Int, test: ComposeUiTest.() -> Unit) {
    tree =
      ProjectTree(
        (0 until rows).associateWith { id ->
          TreeNode(
            id,
            null,
            listOf(TextFragment("r$id", 0, null), TextFragment(" beside", 0, null)),
            emptyList(),
            false,
            false,
            "/r$id",
            id,
          )
        },
      )
    val drops =
      TreeRowDrops(
        onRow = { nodes, target, copy ->
          dropped +=
            nodes.joinToString("+") { "r${it.id}" } +
              (if (copy) " copied" else " moved") +
              " to r${target.id}"
        },
        outside = { nodes, position ->
          dropped += nodes.joinToString("+") { "r${it.id}" } + " outside, x ${position.x.toInt()}"
        },
        onFiles = { _, _ -> error("No files here") },
      )
    showUi(
      200,
      120,
      {
        ProjectTreeView(
          tree,
          onToggle = {},
          onSelect = { tree = tree.select(it.id) },
          onOpen = {},
          onClick = { clicked += "r${it.id}" },
          onSelectRows = { tree = it },
          rowDrops = drops,
          modifier = Modifier.fillMaxSize(),
        )
      },
    ) {
      test()
    }
  }

  /** The middle of the row at [index] of those in sight. */
  private fun row(index: Int) = Offset(60f, 5f + 24f * index + 12f)

  /** The window's, not that of the picture's popup. */
  private fun ComposeUiTest.root() = onAllNodes(isRoot()).onFirst()

  private fun ComposeUiTest.drag(from: Offset, to: Offset) {
    root().performMouseInput {
      moveTo(from)
      press()
      moveTo(from + Offset(10f, 0f))
      moveTo(to)
    }
    waitForIdle()
  }

  private fun ComposeUiTest.release() {
    root().performMouseInput { release() }
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/866
   *
   * A row that isn't selected yet is selected and dragged alone, a selected one with all others.
   * The picture is the first row's name without the text beside it. The drop isn't a click.
   */
  @Test
  fun selectedRowsAreDroppedOnARow() =
    ui(4) {
      drag(row(1), row(3))
      assertEquals(listOf(1), tree.selectedRows)
      onNodeWithText("r1").assertExists()
      release()
      onAllNodesWithText("r1").fetchSemanticsNodes().let { assertEquals(0, it.size) }
      tree = tree.copy(selected = 0, alsoSelected = setOf(1))
      waitForIdle()
      drag(row(1), row(2))
      release()
      assertEquals(listOf("r1 moved to r3", "r0+r1 moved to r2"), dropped)
      assertEquals(emptyList(), clicked)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/866
   *
   * With ⌥ on a Mac, else Ctrl, held at the drop the rows are copied.
   */
  @Test
  fun theCopyKeyCopies() =
    ui(4) {
      drag(row(0), row(2))
      val copyKey = if (IS_MAC) Key.AltLeft else Key.CtrlLeft
      root().performKeyInput { keyDown(copyKey) }
      release()
      root().performKeyInput { keyUp(copyKey) }
      assertEquals(listOf("r0 copied to r2"), dropped)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/866
   *
   * Nothing happens on the dragged row itself, below the last row, and after Escape.
   */
  @Test
  fun someDropsDoNothing() =
    ui(3) {
      drag(row(1), row(1) + Offset(30f, 0f))
      release()
      drag(row(1), Offset(60f, 100f))
      release()
      drag(row(1), row(0))
      onNode(isFocused()).performKeyInput { pressKey(Key.Escape) }
      release()
      assertEquals(emptyList(), dropped)
      root().performMouseInput { click(row(2)) }
      waitForIdle()
      assertEquals(listOf("r2"), clicked, "the next click is one again")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/866
   *
   * Let go outside the tree, e.g. over the editor, the place is told.
   */
  @Test
  fun aDropOutsideTellsThePlace() =
    ui(3) {
      drag(row(1), Offset(260f, 40f))
      release()
      assertEquals(listOf("r1 outside, x 260"), dropped)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/866
   *
   * Near the lower edge the tree scrolls, also when the dragged row goes out of sight.
   */
  @Test
  fun theTreeScrollsNearItsEdge() =
    ui(30) {
      mainClock.autoAdvance = false
      drag(row(0), Offset(60f, 117f))
      mainClock.advanceTimeBy(2_000)
      release()
      assertEquals(listOf("r0 moved to r29"), dropped)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/866
   *
   * `SmoothAutoScroller.getDelta`.
   */
  @Test
  fun theSpeedGrowsTowardsTheEdge() {
    val near = listOf(26f, 20f, 10f, 0f).map { edgeScroll(5, it, 200f) }
    assertEquals(listOf(0, -1, -9, -25), near)
    val far = listOf(174f, 180f, 190f, 200f).map { edgeScroll(5, it, 200f) }
    assertEquals(listOf(0, 1, 9, 25), far)
  }
}
