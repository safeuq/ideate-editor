package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.withKeyDown
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

class ProjectTreeGesturesTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/201
   *
   * In the Commit window a double click on a file row runs its own action (the backend's Show Diff)
   * instead of opening the file; a folder row still folds.
   */
  @Test
  fun aDoubleClickOnAFileRowRunsItsOwnAction() {
    val doubleClicked = mutableListOf<Int>()
    val opened = mutableListOf<Int>()
    val toggled = mutableListOf<Int>()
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
                ),
            ),
            expanded = setOf(1),
          ),
          onToggle = { toggled += it.id },
          onSelect = {},
          onOpen = { opened += it.id },
          onDoubleClick = { doubleClicked += it.id },
          modifier = Modifier.fillMaxSize(),
        )
      },
    ) {
      onNodeWithText("Main.kt").performMouseInput { doubleClick() }
      waitForIdle()
      onNodeWithText("Changes").performMouseInput { doubleClick() }
      waitForIdle()
      assertEquals(listOf(2), doubleClicked, "double clicked")
      assertEquals(emptyList(), opened, "opened")
      assertEquals(listOf(1), toggled, "folded")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/636
   *
   * Enter on a file row of the Commit window shows its diff, as a double click does; F4 still opens
   * the file.
   */
  @Test
  fun enterOnAFileRowRunsItsOwnAction() {
    val entered = mutableListOf<Int>()
    val opened = mutableListOf<Int>()
    val file =
      TreeNode(
        2,
        null,
        listOf(TextFragment("Main.kt", 0, null)),
        emptyList(),
        false,
        false,
        "/Main.kt",
        2,
      )
    showUi(
      240,
      60,
      {
        ProjectTreeView(
          ProjectTree(mapOf(2 to file), selected = 2),
          onToggle = {},
          onSelect = {},
          onOpen = { opened += it.id },
          onEnter = { entered += it.id },
          modifier = Modifier.fillMaxSize(),
        )
      },
    ) {
      onNodeWithText("Main.kt").performMouseInput { click() }
      waitForIdle()
      onNode(isFocused()).performKeyInput { pressKey(Key.Enter) }
      assertEquals(listOf(2), entered, "Enter")
      assertEquals(emptyList(), opened, "Enter opens no file")
      onNode(isFocused()).performKeyInput { pressKey(Key.F4) }
      assertEquals(listOf(2), opened, "F4")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * ⇧Enter and Alt+double click open a file in the right split; a folder folds as always.
   */
  @Test
  fun aFileOpensInTheRightSplit() {
    val done = mutableListOf<String>()
    fun node(id: Int, name: String, isDirectory: Boolean) =
      TreeNode(
        id,
        null,
        listOf(TextFragment(name, 0, null)),
        emptyList(),
        isDirectory,
        isDirectory,
        "/$name",
        id,
      )
    var tree by
      mutableStateOf(ProjectTree(mapOf(1 to node(1, "src", true), 2 to node(2, "Main.kt", false))))
    showUi(
      240,
      60,
      {
        ProjectTreeView(
          tree,
          onToggle = { done += "toggle ${it.id}" },
          onSelect = { tree = tree.copy(selected = it.id) },
          onOpen = { done += "open ${it.id}" },
          onOpenFiles = { files, _ -> done += "right ${files.single().id}" },
          modifier = Modifier.fillMaxSize(),
        )
      },
    ) {
      onNodeWithText("Main.kt").performMouseInput { click() }
      waitForIdle()
      onNode(isFocused()).performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Enter) } }
      waitForIdle()
      assertEquals(listOf("right 2"), done, "⇧Enter")
      for (name in listOf("Main.kt", "src")) {
        onNode(isFocused()).performKeyInput { keyDown(Key.AltLeft) }
        onNodeWithText(name).performMouseInput { doubleClick() }
        onNode(isFocused()).performKeyInput { keyUp(Key.AltLeft) }
        waitForIdle()
      }
      assertEquals(listOf("right 2", "right 2", "toggle 1"), done, "Alt+double click")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/68
   *
   * A tree row selects on release: a swipe that starts on a row scrolls the tree and selects
   * nothing (in Structure a selection also moves the editor); a tap still selects.
   */
  @Test
  fun aSwipeThatStartsOnARowSelectsNothing() {
    val selected = mutableListOf<Int>()
    val files =
      (1..40).associateWith { id ->
        TreeNode(
          id,
          null,
          listOf(TextFragment("File$id.kt", 0, null)),
          emptyList(),
          false,
          false,
          "/File$id.kt",
          1,
        )
      }
    showUi(
      240,
      120,
      {
        ProjectTreeView(
          ProjectTree(files),
          onToggle = {},
          onSelect = { selected += it.id },
          onOpen = {},
          modifier = Modifier.fillMaxSize(),
        )
      },
    ) {
      onNodeWithText("File1.kt").performTouchInput { click() }
      waitForIdle()
      // 80 px up, past the touch slop, from the middle of the row.
      onNodeWithText("File2.kt").performTouchInput { swipe(center, center - Offset(0f, 80f)) }
      waitForIdle()
      assertEquals(listOf(1), selected, "only the tap selects")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/200
   *
   * A long press on a row of the Commit window's changes list selects the row before it asks for
   * the menu, so the backend's menu is for that row.
   */
  @Test
  fun aLongPressSelectsTheRowBeforeTheMenu() {
    val events = mutableListOf<String>()
    val files =
      (1..2).associateWith { id ->
        TreeNode(
          id,
          null,
          listOf(TextFragment("File$id.kt", 0, null)),
          emptyList(),
          false,
          false,
          "/File$id.kt",
          1,
        )
      }
    showUi(
      240,
      60,
      {
        ProjectTreeView(
          ProjectTree(files, selected = 1),
          onToggle = {},
          onSelect = { events += "select ${it.id}" },
          onOpen = {},
          onMenu = { events += "menu ${it?.id}" },
          menuEntries = { null },
          modifier = Modifier.fillMaxSize(),
        )
      },
    ) {
      onNodeWithText("File2.kt").performTouchInput { longClick() }
      waitForIdle()
      assertEquals(listOf("select 2", "menu 2"), events)
    }
  }

  /**
   * A new watch went above the variables' first row and stayed out of sight: the list keeps the row
   * it had at the top.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun aNewSelectedRowAboveTheOthersIsScrolledTo() {
    fun row(id: Int, sortKey: Int) =
      TreeNode(
        id,
        null,
        listOf(TextFragment("row $id", 0, null)),
        emptyList(),
        hasChildren = false,
        isDirectory = false,
        path = null,
        sortKey = sortKey,
      )
    val variables = (1..9).associateWith { row(it, 1) }
    var tree by mutableStateOf(ProjectTree(variables))
    showUi(
      240,
      120,
      { ProjectTreeView(tree, {}, {}, {}, modifier = Modifier.fillMaxSize()) },
    ) {
      waitForIdle()
      tree = ProjectTree(variables + (10 to row(10, 0)), selected = 10)
      waitForIdle()
      onNodeWithText("row 10").assertIsDisplayed()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/829
   *
   * Open Directories with Single Click (`JTree.toggleClickCount` 1): a click on a folder row folds
   * it; a click on a file row doesn't.
   */
  @Test
  fun aClickFoldsAFolderWhenTheOptionIsOn() {
    fun row(id: Int, parent: Int?, name: String, folder: Boolean) =
      TreeNode(
        id,
        parent,
        listOf(TextFragment(name, 0, null)),
        emptyList(),
        folder,
        folder,
        "/$name",
        id,
      )
    var single by mutableStateOf(false)
    val toggled = mutableListOf<Int>()
    showUi(
      240,
      60,
      {
        ProjectTreeView(
          ProjectTree(
            mapOf(1 to row(1, null, "src", true), 2 to row(2, 1, "Main.kt", false)),
            expanded = setOf(1),
          ),
          onToggle = { toggled += it.id },
          onSelect = {},
          onOpen = {},
          toggleOnClick = single,
          modifier = Modifier.fillMaxSize(),
        )
      },
    ) {
      onNodeWithText("src").performMouseInput { click() }
      waitForIdle()
      assertEquals(emptyList(), toggled, "off")
      single = true
      waitForIdle()
      mainClock.advanceTimeBy(1_000)
      onNodeWithText("src").performMouseInput { click() }
      onNodeWithText("Main.kt").performMouseInput { click() }
      waitForIdle()
      assertEquals(listOf(1), toggled)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/988
   *
   * A click or tap below the last row gives the tree the focus and leaves the selection alone; a
   * finger that moves there doesn't.
   */
  @Test
  fun aClickBelowTheRowsFocusesTheTree() {
    val file =
      TreeNode(1, null, listOf(TextFragment("Main.kt", 0, null)), emptyList(), false, false, "/", 1)
    val selected = mutableListOf<Int>()
    var shown by mutableStateOf(0)
    showUi(
      240,
      120,
      {
        key(shown) {
          ProjectTreeView(
            ProjectTree(mapOf(1 to file)),
            onToggle = {},
            onSelect = { selected += it.id },
            onOpen = {},
            modifier = Modifier.fillMaxSize(),
          )
        }
      },
    ) {
      val belowTheRow = Offset(120f, 100f)
      onAllNodes(isFocused()).assertCountEquals(0)
      onRoot().performTouchInput { swipe(belowTheRow, Offset(120f, 40f)) }
      waitForIdle()
      onAllNodes(isFocused()).assertCountEquals(0)
      onRoot().performMouseInput { click(belowTheRow) }
      waitForIdle()
      onAllNodes(isFocused()).assertCountEquals(1)
      shown = 1
      waitForIdle()
      onAllNodes(isFocused()).assertCountEquals(0)
      onRoot().performTouchInput { click(belowTheRow) }
      waitForIdle()
      onAllNodes(isFocused()).assertCountEquals(1)
      assertEquals(emptyList(), selected)
    }
  }
}
