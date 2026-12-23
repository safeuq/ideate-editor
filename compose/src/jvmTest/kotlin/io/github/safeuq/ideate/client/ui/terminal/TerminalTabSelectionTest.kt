package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runDesktopComposeUiTest
import io.github.safeuq.ideate.client.session.terminal.TerminalScreen
import io.github.safeuq.ideate.client.session.terminal.TerminalTabState
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Which terminal tab is selected, and so which restored tab starts ([TerminalTabSelection]).
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/492
 */
@OptIn(ExperimentalTestApi::class)
class TerminalTabSelectionTest {
  private fun tab(id: String, restored: Boolean = false) =
    TerminalTabState(id, id, TerminalScreen.EMPTY, restored = restored)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The restored tabs replace the waiting one: the first of them is selected, and only it starts.
   * Live, the second one started too, through the one frame that showed the last tab.
   */
  @Test
  fun onlyTheFirstRestoredTabStarts() = runDesktopComposeUiTest {
    val tabsState = TerminalTabsState()
    val selected = mutableListOf<String>()
    var tabs by mutableStateOf(listOf(tab("waiting")))
    setContent { TerminalTabSelection(tabs, tabsState) { selected += it } }
    waitForIdle()
    tabs = listOf(tab("first", restored = true), tab("second", restored = true))
    waitForIdle()
    // `select` is a no-op for a started tab, so repeats don't matter; which tabs do.
    assertEquals(listOf("waiting", "first"), selected.distinct())
    assertEquals("first", tabsState.selectedId)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Closing the selected tab selects the one shown instead, which then starts.
   */
  @Test
  fun closingTheSelectedTabSelectsTheShownOne() = runDesktopComposeUiTest {
    val tabsState = TerminalTabsState()
    val selected = mutableListOf<String>()
    var tabs by
      mutableStateOf(listOf(tab("first", restored = true), tab("second", restored = true)))
    setContent { TerminalTabSelection(tabs, tabsState) { selected += it } }
    waitForIdle()
    tabs = listOf(tab("second", restored = true))
    waitForIdle()
    assertEquals(listOf("first", "second"), selected.distinct())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * `ContentManagerImpl.doRemoveContent`: when the selected tab goes, the one selected before it is
   * next; with no such tab its left neighbour, and for the first tab the next one. Ideate took the
   * last tab.
   */
  @Test
  fun aGoneTabSelectsTheOneBeforeIt() = runDesktopComposeUiTest {
    val tabsState = TerminalTabsState()
    var tabs by mutableStateOf(listOf("a", "b", "c", "d").map { tab(it, restored = true) })
    setContent { TerminalTabSelection(tabs, tabsState) {} }
    waitForIdle()
    assertEquals("a", tabsState.selectedId)
    tabs = tabs.drop(1)
    waitForIdle()
    assertEquals("b", tabsState.selectedId)
    tabsState.selectedId = "d"
    waitForIdle()
    tabs = tabs.dropLast(1)
    waitForIdle()
    assertEquals("b", tabsState.selectedId)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A tab back from the editor is selected (`restoreContentToToolWindow`).
   */
  @Test
  fun aReturnedTabIsSelected() = runDesktopComposeUiTest {
    val tabsState = TerminalTabsState()
    var tabs by mutableStateOf(listOf(tab("a"), tab("b")))
    setContent { TerminalTabSelection(tabs, tabsState) {} }
    waitForIdle()
    tabs = listOf(tab("b"))
    waitForIdle()
    tabs = listOf(tab("b"), tab("a"))
    waitForIdle()
    assertEquals("a", tabsState.selectedId)
  }
}
