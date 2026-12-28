package io.github.safeuq.ideate.client.ui.terminal

import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.MenuSeparator
import io.github.safeuq.ideate.client.ui.SubMenu
import io.github.safeuq.ideate.client.ui.pinTabItem
import kotlin.test.Test
import kotlin.test.assertEquals

/** A terminal tab's right-click menu, as `ToolWindowContentUi.initContentActionGroup`. */
class TerminalTabMenuTest {
  private val ids = listOf("a", "b", "c")
  private val closed = mutableListOf<List<String>>()
  private val selected = mutableListOf<String>()

  private var listsShown = 0

  private fun menu(tabId: String = "b", selectedId: String? = "c", tabIds: List<String> = ids) =
    terminalTabMenu(
      tabIds,
      tabId,
      selectedId,
      windowGroup,
      { closed += it },
      showList = { listsShown++ },
    ) {
      selected += it
    }

  private val windowGroup =
    listOf(SubMenu("View Mode", emptyList()), SubMenu("Move To", emptyList()))

  private fun List<MenuEntry>.click(label: String) =
    filterIsInstance<MenuItem>().single { it.label == label }.onClick()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The items in JetBrains Client's order; the ones not built yet are greyed out. The window's own
   * group (View Mode, Move To, Resize) ends the menu after a separator.
   */
  @Test
  fun theItemsAreJetBrainsClients() {
    val shown =
      menu().map {
        if (it == MenuSeparator) "-"
        else if (it is SubMenu) it.label
        else (it as MenuItem).let { item -> item.label + if (item.enabled) "" else " (off)" }
      }
    assertEquals(
      listOf(
        "Rename Session (off)",
        "Open as Editor Tab",
        "-",
        "Close Tab",
        "Close All Tabs",
        "Close Other Tabs",
        "-",
        "Split Right",
        "Split and Move Right",
        "Split Down",
        "Split and Move Down",
        "-",
        "Select Next Tab",
        "Select Previous Tab",
        "Show List of Tabs",
        "-",
        "View Mode",
        "Move To",
      ),
      shown,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Split and Move is only there with two tabs or more, Unsplit only where it can be done
   * (`isEnabledAndVisible`); each item runs its own action.
   */
  @Test
  fun splitItemsShowWhereTheyWorkAndRunTheirAction() {
    val ran = mutableListOf<String>()
    fun splitItems(tabIds: List<String>, canUnsplit: Boolean) =
      terminalTabMenu(
          tabIds,
          "a",
          "a",
          windowGroup,
          {},
          canUnsplit = canUnsplit,
          splitAction = { ran += it },
        ) {}
        .filterIsInstance<MenuItem>()
        .filter { "plit" in it.label }
    assertEquals(
      listOf("Split Right", "Split Down"),
      splitItems(listOf("a"), canUnsplit = false).map { it.label },
    )
    splitItems(ids, canUnsplit = true).forEach { it.onClick() }
    assertEquals(
      listOf(
        "TW.SplitRight",
        "TW.SplitAndMoveRight",
        "TW.SplitDown",
        "TW.SplitAndMoveDown",
        "TW.Unsplit",
      ),
      ran,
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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Rename Session is live for a tab that can be renamed and opens the rename on the tab clicked.
   */
  @Test
  fun renameSessionRenamesTheTabClicked() {
    val renamed = mutableListOf<String>()
    val entries =
      terminalTabMenu(ids, "b", "c", windowGroup, { closed += it }, { renamed += it }) {
        selected += it
      }
    assertEquals(true, (entries.first() as MenuItem).enabled)
    entries.click("Rename Session")
    assertEquals(listOf("b"), renamed)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Show List of Tabs opens the list; with one tab it isn't in the menu at all
   * (`ShowContentAction.update`: `setEnabledAndVisible(getContentCount() > 1)`).
   */
  @Test
  fun showListOfTabsOpensTheListAndHidesWithOneTab() {
    menu().click("Show List of Tabs")
    assertEquals(1, listsShown)
    val alone = menu(tabId = "a", selectedId = "a", tabIds = listOf("a"))
    assertEquals(
      emptyList(),
      alone.filterIsInstance<MenuItem>().filter { it.label == "Show List of Tabs" },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Open as Editor Tab moves the tab clicked, not the selected one.
   */
  @Test
  fun openAsEditorTabMovesTheTabClicked() {
    val moved = mutableListOf<String>()
    terminalTabMenu(ids, "b", "c", windowGroup, {}, openInEditor = { moved += it }) {}
      .click("Open as Editor Tab")
    assertEquals(listOf("b"), moved)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The editor tab's menu as measured in JetBrains Client: Rename Session and Return to Tool Window
   * first, then the editor tabs' own items without the ones for a file (paths, Select In).
   */
  @Test
  fun theEditorTabsMenuStartsWithTheTerminalsItems() {
    var returned = 0
    val entries =
      terminalEditorTabMenu(
        listOf(MenuItem("Close") {}),
        listOf(MenuItem("Split and Move Right") {}),
        rename = null,
        pin = pinTabItem(false) {},
        configure = MenuItem("Configure Editor Tabs…") {},
      ) {
        returned++
      }
    assertEquals(
      listOf(
        "Rename Session (off)",
        "Return to Tool Window",
        "-",
        "Close",
        "-",
        "Split and Move Right",
        "-",
        "Pin Tab",
        "Configure Editor Tabs…",
      ),
      entries.map {
        if (it == MenuSeparator) "-"
        else (it as MenuItem).let { item -> item.label + if (item.enabled) "" else " (off)" }
      },
    )
    entries.click("Return to Tool Window")
    assertEquals(1, returned)
  }
}
