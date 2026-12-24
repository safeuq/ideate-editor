package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runDesktopComposeUiTest
import io.github.safeuq.ideate.client.session.SplitTree
import io.github.safeuq.ideate.client.session.terminal.TerminalScreen
import io.github.safeuq.ideate.client.session.terminal.TerminalTabOrigin
import io.github.safeuq.ideate.client.session.terminal.TerminalTabPlace
import io.github.safeuq.ideate.client.session.terminal.TerminalTabState
import io.github.safeuq.ideate.client.ui.component.SplitTreeView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Terminal window's splits, as `InternalDecoratorImpl` splits and unsplits its cells. */
class TerminalSplitsTest {
  private val splits = TerminalSplits()
  private var tabs = emptyList<TerminalTabState>()

  private fun open(id: String, origin: TerminalTabOrigin? = null, restored: Boolean = false) {
    tabs =
      tabs + TerminalTabState(id, id, TerminalScreen.EMPTY, restored = restored, origin = origin)
    splits.settle(tabs)
  }

  private fun close(id: String) {
    tabs = tabs.filterNot { it.id == id }
    splits.settle(tabs)
  }

  private fun splitRight(id: String, new: String) =
    open(new, TerminalTabOrigin(id, TerminalTabPlace.RIGHT))

  private fun splitDown(id: String, new: String) =
    open(new, TerminalTabOrigin(id, TerminalTabPlace.DOWN))

  /** E.g. `[a b | [c / d]]`: `|` side by side, `/` one above the other. */
  private fun shown(node: SplitTree<TerminalCell> = splits.root): String =
    when (node) {
      is SplitTree.Part -> node.part.ids.joinToString(" ")
      is SplitTree.Split ->
        "[${shown(node.first)} ${if (node.stacked) "/" else "|"} ${shown(node.second)}]"
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Split Right and Split Down put the new tab in a cell of its own, half and half, and it is the
   * active one; the other tabs stay. A split of a cell nests there.
   */
  @Test
  fun aSplitPutsTheNewTabInItsOwnCell() {
    open("a")
    open("b")
    splitRight("a", "c")
    assertEquals("[a b | c]", shown())
    assertEquals(0.5f, (splits.root as SplitTree.Split).proportion)
    assertEquals(listOf("c"), splits.active.ids)
    splitDown("c", "d")
    assertEquals("[a b | [c / d]]", shown())
    splitDown("a", "e")
    assertEquals("[[a b / e] | [c / d]]", shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A new tab goes to the cell whose + opened it; one from elsewhere to the active cell.
   */
  @Test
  fun aNewTabGoesToTheCellThatOpenedIt() {
    open("a")
    splitRight("a", "b")
    open("c", TerminalTabOrigin("a", TerminalTabPlace.BESIDE))
    assertEquals("[a c | b]", shown())
    splits.activate(splits.cells.last())
    open("d")
    assertEquals("[a c | b d]", shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Split and Move takes the tab itself. The old cell then selects its first tab (`moveContent`
   * adds them one by one to an empty cell).
   */
  @Test
  fun splitAndMoveTakesTheTabAlong() {
    listOf("a", "b", "c").forEach { open(it) }
    val cell = splits.active
    cell.tabsState.selectedId = "c"
    splits.splitAndMove("c", stacked = false)
    assertEquals("[a b | c]", shown())
    assertEquals("a", cell.tabsState.selectedId)
    assertEquals(listOf("c"), splits.active.ids)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Unsplit merges a cell with its sibling cell, the first one's tabs first, and keeps the
   * selection; an outer split stays. A cell beside a split can't be unsplit (`canUnsplit`).
   */
  @Test
  fun unsplitMergesTheSiblingCellOnly() {
    open("a")
    splitRight("a", "b")
    splitDown("a", "c")
    assertEquals("[[a / c] | b]", shown())
    assertFalse(splits.canUnsplit(splits.cells.last()))
    val below = splits.cells[1]
    below.tabsState.selectedId = "c"
    assertTrue(splits.canUnsplit(below))
    splits.unsplit(below)
    assertEquals("[a c | b]", shown())
    assertEquals("c", splits.active.tabsState.selectedId)
    // The merged tabs aren't new ones, which would be selected.
    assertEquals(listOf("a", "c"), splits.active.tabsState.knownIds)
    splits.unsplit(splits.active)
    assertEquals("a c b", shown())
    assertFalse(splits.canUnsplit(splits.active))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A cell goes with its last tab, its sibling takes its room, also when that is a split (`raise`),
   * and a cell there gets the focus. The last cell stays.
   */
  @Test
  fun aCellGoesWithItsLastTab() {
    open("a")
    splitRight("a", "b")
    splitDown("b", "c")
    close("a")
    assertEquals("[b / c]", shown())
    assertEquals(listOf("b"), splits.active.ids)
    close("c")
    assertEquals("b", shown())
    close("b")
    assertEquals("", shown())
    assertEquals(splits.root, SplitTree.Part(splits.active))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Next and Previous Splitter go through the cells in order and wrap (`getNextPrevCellImpl`).
   */
  @Test
  fun nextAndPreviousSplitterWrap() {
    open("a")
    assertFalse(splits.moveToSplitter(forward = true))
    splitRight("a", "b")
    splitDown("a", "c")
    splits.activate(splits.cells.first())
    val seen =
      List(3) {
        splits.moveToSplitter(forward = true)
        splits.active.ids.single()
      }
    assertEquals(listOf("c", "b", "a"), seen)
    splits.moveToSplitter(forward = false)
    assertEquals(listOf("b"), splits.active.ids)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The title is in the window's top-left cell only, ⋮ and Hide in its top-right cell only
   * (`InternalDecoratorImpl.reshape`: `HIDE_ID_LABEL`, `HIDE_COMMON_TOOLWINDOW_BUTTONS`).
   */
  @Test
  fun theTitleIsTopLeftAndTheButtonsTopRight() {
    open("a")
    assertTrue(splits.isTopLeft(splits.active) && splits.isTopRight(splits.active))
    splitRight("a", "b")
    splitDown("b", "d")
    splitDown("a", "c")
    assertEquals("[[a / c] | [b / d]]", shown())
    assertEquals(listOf("a"), splits.cells.filter(splits::isTopLeft).flatMap { it.ids })
    assertEquals(listOf("b"), splits.cells.filter(splits::isTopRight).flatMap { it.ids })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Restored tabs come before the open ones, and take the waiting tab's place.
   */
  @Test
  fun restoredTabsComeFirst() {
    open("waiting")
    tabs =
      listOf("x", "y").map { TerminalTabState(it, it, TerminalScreen.EMPTY, restored = true) } +
        TerminalTabState("new", "new", TerminalScreen.EMPTY)
    splits.settle(tabs)
    assertEquals("x y new", shown())
    assertNull(splits.cellOf("waiting"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A terminal's view moves with its tab, so its scroll position and selection stay.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun aViewKeepsItsStateWhenItsTabMoves() = runDesktopComposeUiTest {
    var made = 0
    open("a")
    open("b")
    val home = splits.active
    home.tabsState.selectedId = "a"
    setContent {
      SplitTreeView(splits.root, splits::moveDivider, terminalCellGap()) { cell, modifier ->
        val id = cell.tabsState.selectedId ?: cell.ids.first()
        splits.view(id).invoke {
          val number = remember { ++made }
          BasicText("$id$number", modifier)
        }
      }
    }
    onNodeWithText("a1").assertExists()
    runOnIdle { splits.splitAndMove("a", stacked = false) }
    onNodeWithText("a1").assertExists()
    onNodeWithText("b2").assertExists()
    runOnIdle {
      splits.active.tabsState.selectedId = "a"
      splits.unsplit(splits.active)
    }
    onNodeWithText("a1").assertExists()
  }
}
