package io.github.safeuq.ideate.client.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.ProjectTreeView
import io.github.safeuq.ideate.client.ui.SlidePager
import kotlin.test.Test

/** Lists go on following their rows after the window's size changed the layout. */
@OptIn(ExperimentalTestApi::class)
class MeasureReadsTest {
  private var width by mutableStateOf(900.dp)
  private var rows by mutableStateOf(listOf("first"))
  private var tree by mutableStateOf(ProjectTree(mapOf(1 to node(1, null, "src"))))

  private fun node(id: Int, parentId: Int?, name: String) =
    TreeNode(
      id,
      parentId,
      listOf(TextFragment(name, 0, null)),
      emptyList(),
      hasChildren = parentId == null,
      isDirectory = parentId == null,
      path = "/$name",
      sortKey = id,
    )

  /** [content] beside an editor in a wide window, alone in a narrow one. */
  @Composable
  private fun Screen(content: @Composable () -> Unit) =
    BoxWithConstraints(Modifier.width(width).fillMaxHeight()) {
      if (maxWidth < 600.dp) content()
      else
        Row {
          Box(Modifier.width(300.dp)) { content() }
          BasicText("editor")
        }
    }

  @Composable private fun Rows() = LazyColumn { items(rows) { BasicText(it) } }

  private fun ComposeUiTest.addRow(name: String) {
    rows += name
    waitForIdle()
  }

  private fun ComposeUiTest.checkRowsFollowTheSize() {
    waitForIdle()
    for ((index, newWidth) in listOf(400.dp, 900.dp, 400.dp).withIndex()) {
      width = newWidth
      waitForIdle()
      addRow("row $index")
      onNodeWithText("row $index").assertExists()
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/781 */
  @Test
  fun aListInAWindowShowsNewRowsAfterTheLayoutChanged() =
    showUi(900, 600, { ZoomedWindow { Screen { Rows() } } }) { checkRowsFollowTheSize() }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/781
   *
   * A popup or dialog, e.g. Settings, is measured apart from its window.
   */
  @Test
  fun aListInALayerShowsNewRowsAfterTheLayoutChanged() =
    showUi(900, 600, { ZoomedWindow { Popup { ZoomedLayer { Screen { Rows() } } } } }) {
      checkRowsFollowTheSize()
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/781
   *
   * The Project tree in a phone's pages: a folder opened after the tablet was turned stayed empty.
   */
  @Test
  fun aFolderShowsItsFilesAfterATurn() =
    showUi(900, 600, { ZoomedWindow { Screen { Page { Tree() } } } }) {
      for ((turn, newWidth) in listOf(400.dp, 900.dp, 400.dp).withIndex()) {
        width = newWidth
        waitForIdle()
        tree = tree.copy(expanded = setOf(1))
        waitForIdle()
        tree = tree.copy(nodes = tree.nodes + (2 to node(2, 1, "Main.java")))
        waitForIdle()
        onNodeWithText("Main.java").assertExists("turn $turn")
        tree = tree.copy(expanded = emptySet())
        waitForIdle()
        onNodeWithText("Main.java").assertDoesNotExist()
      }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/781
   *
   * When this fails, Compose no longer needs [KeepMeasureReads], and it can go.
   */
  @Test
  fun composeStillForgetsWhatItReadWhenTheLayoutChanges() =
    showUi(900, 600, { Screen { Rows() } }) {
      width = 400.dp
      waitForIdle()
      addRow("second")
      onNodeWithText("second").assertDoesNotExist()
    }

  @Composable
  private fun Page(content: @Composable () -> Unit) =
    SlidePager(
      current = "page",
      neighbour = { null },
      order = { 0 },
      onShow = {},
      canSlide = { _, _ -> false },
      modifier = Modifier.fillMaxSize(),
      slides = width < 600.dp,
    ) { _, _ ->
      content()
    }

  @Composable
  private fun Tree() =
    ProjectTreeView(tree, onToggle = {}, onSelect = {}, onOpen = {}, Modifier.fillMaxSize())
}
