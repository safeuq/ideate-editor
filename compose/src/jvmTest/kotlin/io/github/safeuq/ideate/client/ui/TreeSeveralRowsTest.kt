package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.withKeyDown
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

/** Several selected rows, by mouse and keyboard, on the rows `a` to `e`. */
class TreeSeveralRowsTest {
  private val names = listOf("a", "b", "c", "d", "e")
  private var tree by
    mutableStateOf(
      ProjectTree(
        names.withIndex().associate { (id, name) ->
          id to
            TreeNode(
              id,
              null,
              listOf(TextFragment(name, 0, null)),
              emptyList(),
              false,
              false,
              "/$name",
              id,
            )
        },
      ),
    )
  private val opened = mutableListOf<String>()
  private val clicked = mutableListOf<String>()
  private val split = mutableListOf<List<String>>()
  private val search = TreeSpeedSearch()

  private val selected
    get() = tree.selectedRows.joinToString("") { names[it] }

  private fun ui(severalRows: Boolean = true, test: ComposeUiTest.() -> Unit) =
    showUi(
      200,
      200,
      {
        ProjectTreeView(
          tree,
          onToggle = {},
          onSelect = { tree = tree.select(it.id) },
          onOpen = { opened += names[it.id] },
          onClick = { clicked += names[it.id] },
          onMenu = {},
          onOpenFiles = { files, inRightSplit ->
            if (inRightSplit) split += files.map { names[it.id] }
            else opened += files.map { names[it.id] }
          },
          speedSearch = search,
          onSelectRows = if (severalRows) ({ tree = it }) else null,
          modifier = Modifier.fillMaxSize(),
        )
      },
    ) {
      test()
    }

  private fun ComposeUiTest.click(row: String, keys: List<Key> = emptyList()) {
    keys.forEach { key -> onRoot().performKeyInput { keyDown(key) } }
    onNodeWithText(row).performMouseInput { click() }
    keys.forEach { key -> onRoot().performKeyInput { keyUp(key) } }
    // Or the next click on the same row is a double click.
    mainClock.advanceTimeBy(1_000)
    waitForIdle()
  }

  private fun ComposeUiTest.shift(key: Key) {
    onNode(isFocused()).performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(key) } }
    waitForIdle()
  }

  private fun ComposeUiTest.press(key: Key) {
    onNode(isFocused()).performKeyInput { pressKey(key) }
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/842
   *
   * Shift+click selects from the anchor to the clicked row, ⌘ (Ctrl) adds or removes one row, and
   * both together add a range. Only a plain click opens something.
   */
  @Test
  fun clicksWithShiftAndTheMenuKeySelectSeveralRows() = ui {
    click("b")
    click("d", listOf(Key.ShiftLeft))
    assertEquals("bcd", selected)
    click("a", listOf(Key.ShiftLeft))
    assertEquals("ab", selected, "the range starts at the anchor")
    click("d", listOf(TOGGLE))
    assertEquals("abd", selected)
    click("a", listOf(TOGGLE))
    assertEquals("bd", selected)
    click("d", listOf(TOGGLE))
    click("e", listOf(TOGGLE, Key.ShiftLeft))
    assertEquals("be", selected, "d, the anchor, is not selected: its range goes")
    click("c")
    assertEquals("c", selected)
    click("c", listOf(TOGGLE))
    assertEquals("", selected)
    assertEquals(listOf("b", "c"), clicked)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/842
   *
   * Shift with an arrow, Home or End moves the end of the range, and stops at the last row. An
   * arrow alone selects one row again.
   */
  @Test
  fun keysWithShiftMoveTheEndOfTheRange() = ui {
    click("c")
    shift(Key.DirectionDown)
    assertEquals("cd", selected)
    shift(Key.DirectionUp)
    shift(Key.DirectionUp)
    assertEquals("bc", selected)
    shift(Key.MoveEnd)
    assertEquals("cde", selected)
    shift(Key.DirectionDown)
    assertEquals("cde", selected, "it doesn't go round")
    shift(Key.MoveHome)
    assertEquals("abc", selected)
    press(Key.DirectionDown)
    assertEquals("b", selected, "from the row the range ended at")
    press(Key.PageDown)
    assertEquals("e", selected)
    shift(Key.PageUp)
    assertEquals("abcde", selected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/842
   *
   * After ⌘ took a row out, the arrow keys go on from that row.
   */
  @Test
  fun theArrowsGoOnFromARowThatWasTakenOut() = ui {
    click("a")
    click("c", listOf(TOGGLE))
    click("c", listOf(TOGGLE))
    assertEquals("a", selected)
    press(Key.DirectionDown)
    assertEquals("d", selected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/842
   *
   * Enter and F4 open all selected files; a double click with ⌘ opens none.
   */
  @Test
  fun enterOpensAllSelectedFiles() = ui {
    click("a")
    click("c", listOf(Key.ShiftLeft))
    press(Key.Enter)
    assertEquals(listOf("a", "b", "c"), opened)
    press(Key.F4)
    assertEquals(listOf("a", "b", "c", "a", "b", "c"), opened)
    onRoot().performKeyInput { keyDown(TOGGLE) }
    onNodeWithText("e").performMouseInput { doubleClick() }
    onRoot().performKeyInput { keyUp(TOGGLE) }
    waitForIdle()
    assertEquals(6, opened.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/842
   *
   * A right click on a selected row keeps the selection, on another row it selects that one.
   */
  @Test
  fun aRightClickKeepsTheSelectionItIsOn() = ui {
    click("a")
    click("c", listOf(Key.ShiftLeft))
    onNodeWithText("b").performMouseInput { rightClick() }
    waitForIdle()
    assertEquals("abc", selected)
    onNodeWithText("e").performMouseInput { rightClick() }
    waitForIdle()
    assertEquals("e", selected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/842
   *
   * A tree without `onSelectRows` keeps one selected row.
   */
  @Test
  fun otherTreesKeepOneRow() =
    ui(severalRows = false) {
      click("a")
      click("c", listOf(Key.ShiftLeft))
      assertEquals("c", selected)
      shift(Key.DirectionDown)
      assertEquals("d", selected)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/842
   *
   * ⌘A selects all rows; with a search open the matches only, and a second time the one match.
   */
  @Test
  fun selectAllTakesAllRowsOrAllMatches() = ui {
    fun selectAll() {
      onNode(isFocused()).performKeyInput { withKeyDown(TOGGLE) { pressKey(Key.A) } }
      waitForIdle()
    }
    click("c")
    selectAll()
    assertEquals("abcde", selected)
    press(Key.DirectionDown)
    assertEquals("d", selected, "the arrows go on from the row before")
    tree =
      ProjectTree(
        tree.nodes.mapValues { (id, node) ->
          node.copy(fragments = listOf(TextFragment(LONG_NAMES[id], 0, null)))
        },
        selected = 0,
      )
    waitForIdle()
    search.search("x")
    waitForIdle()
    selectAll()
    assertEquals("bd", selected)
    selectAll()
    assertEquals("b", selected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/842
   *
   * ⇧Enter opens all selected files in the right split.
   */
  @Test
  fun shiftEnterOpensAllSelectedFilesInTheRightSplit() = ui {
    click("a")
    click("c", listOf(TOGGLE))
    shift(Key.Enter)
    assertEquals(listOf(listOf("a", "c")), split)
  }

  private companion object {
    val LONG_NAMES = listOf("one", "ax", "two", "bx", "three")
    val TOGGLE = if (IS_MAC) Key.MetaLeft else Key.CtrlLeft
  }
}
