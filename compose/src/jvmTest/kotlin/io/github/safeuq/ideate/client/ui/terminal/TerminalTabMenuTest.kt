package io.github.safeuq.ideate.client.ui.terminal

import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.MenuSeparator
import kotlin.test.Test
import kotlin.test.assertEquals

/** A terminal tab's right-click menu, as `ToolWindowContentUi.initContentActionGroup`. */
class TerminalTabMenuTest {
  private val ids = listOf("a", "b", "c")
  private val closed = mutableListOf<List<String>>()
  private val selected = mutableListOf<String>()

  private fun menu(tabId: String = "b", selectedId: String? = "c") =
    terminalTabMenu(ids, tabId, selectedId, { closed += it }) { selected += it }

  private fun List<MenuEntry>.click(label: String) =
    filterIsInstance<MenuItem>().single { it.label == label }.onClick()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The items in JetBrains Client's order; the ones not built yet are greyed out.
   */
  @Test
  fun theItemsAreJetBrainsClients() {
    val shown =
      menu().map {
        if (it == MenuSeparator) "-"
        else (it as MenuItem).let { item -> item.label + if (item.enabled) "" else " (off)" }
      }
    assertEquals(
      listOf(
        "Rename Session (off)",
        "Open as Editor Tab (off)",
        "-",
        "Close Tab",
        "Close All Tabs",
        "Close Other Tabs",
        "-",
        "Split Right (off)",
        "Split and Move Right (off)",
        "Split Down (off)",
        "Split and Move Down (off)",
        "-",
        "Select Next Tab",
        "Select Previous Tab",
        "Show List of Tabs (off)",
      ),
      shown,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Close Tab closes the tab clicked, Close Other Tabs the rest, Close All Tabs every one.
   */
  @Test
  fun closeItemsCloseTheRightTabs() {
    menu().click("Close Tab")
    menu().click("Close Other Tabs")
    menu().click("Close All Tabs")
    assertEquals(listOf(listOf("b"), listOf("a", "c"), ids), closed)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Select Next and Previous move from the selected tab and wrap at the ends.
   */
  @Test
  fun nextAndPreviousWrap() {
    menu(selectedId = "c").click("Select Next Tab")
    menu(selectedId = "a").click("Select Previous Tab")
    menu(selectedId = "a").click("Select Next Tab")
    assertEquals(listOf("a", "c", "b"), selected)
  }
}
