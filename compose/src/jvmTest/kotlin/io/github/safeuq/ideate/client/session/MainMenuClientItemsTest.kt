package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.session.MainMenuClientItems.Kind
import io.github.safeuq.ideate.client.session.MainMenuClientItems.Row
import io.github.safeuq.ideate.client.session.terminal.terminalEditorPath
import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.SubMenu
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MainMenuClientItemsTest {
  private fun labels(entries: List<MenuEntry>) = entries.map {
    when (it) {
      is MenuItem -> it.label
      is SubMenu -> it.label
      else -> "-"
    }
  }

  private val menus =
    listOf(
      SubMenu(
        "Edit",
        listOf(
          MenuItem("Delete"),
          SubMenu(
            "Find",
            listOf(MenuItem("Scroll to Results During Typing"), MenuItem("Search Structurally…")),
          ),
        ),
      ),
      SubMenu("VCS", emptyList()),
      SubMenu("Help", emptyList()),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/154
   *
   * A row goes after its anchor, greyed.
   */
  @Test
  fun `a row goes after its anchor, greyed`() {
    val merged =
      MainMenuClientItems.merge(
        menus,
        listOf(Row("Edit", "Find", "Find Next", Kind.ITEM, "Scroll to Results During Typing")),
      )
    val find = merged[0].entries.filterIsInstance<SubMenu>().single()
    assertEquals(
      listOf("Scroll to Results During Typing", "Find Next", "Search Structurally…"),
      labels(find.entries),
    )
    assertFalse((find.entries[1] as MenuItem).enabled)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/154
   *
   * A missing anchor goes after the previous row, else at the end.
   */
  @Test
  fun `a missing anchor goes after the previous row, else at the end`() {
    val merged =
      MainMenuClientItems.merge(
        menus,
        listOf(
          Row("Edit", "", "Missing Anchor", Kind.ITEM, "Not There"),
          Row("Edit", "", "After Previous", Kind.ITEM, "Also Not There"),
          Row("Edit", "", "Empty After", Kind.ITEM, ""),
        ),
      )
    assertEquals(
      listOf("Empty After", "Delete", "Find", "Missing Anchor", "After Previous"),
      labels(merged[0].entries),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/154
   *
   * A label Ideate shows already is skipped.
   */
  @Test
  fun `a label Ideate shows already is skipped`() {
    val merged = MainMenuClientItems.merge(menus, listOf(Row("Edit", "", "Delete", Kind.ITEM, "")))
    assertEquals(listOf("Delete", "Find"), labels(merged[0].entries))
    assertEquals(true, (merged[0].entries[0] as MenuItem).enabled)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/758
   *
   * A row is live exactly when Ideate has its action. When this fails for an action just written,
   * give its row in the table an `On`.
   */
  @Test
  fun `a row is grey only when Ideate has no such action`() {
    val sources =
      File("src/commonMain/kotlin")
        .walk()
        .filter { it.extension == "kt" }
        // They name the ids without running them.
        .filterNot {
          it.name in setOf("MainMenuClientItems.kt", "MissingActions.kt", "TerminalView.kt")
        }
        .map { it.readText() }
        .toList()
    assertTrue(sources.size > 100, "Only ${sources.size} files")
    val items = MainMenuClientItems.ROWS.filter { it.kind == Kind.ITEM }
    fun isHandled(row: Row) =
      row.actionId
        ?.replace("$", "\\$")
        // EditorView makes the ten ids of the levels from one name.
        ?.replace(Regex("(?<=ToLevel)\\d$"), Regex.escapeReplacement("\$it"))
        ?.let { id -> sources.any { "\"$id\"" in it } } == true
    assertEquals(
      emptyList(),
      items.filter { it.on == null && isHandled(it) }.map { it.actionId },
      "Greyed although Ideate has the action",
    )
    assertEquals(
      emptyList(),
      items.filter { it.on != null && !isHandled(it) }.map { it.actionId },
      "Live without a handler",
    )
    assertEquals(
      listOf("DDL Data Source", "Log in to Qodana…"),
      items.filter { it.actionId == null }.map { it.label },
      "Rows without an id, which this test can't check",
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/758
   *
   * The editor's rows are on with a text file, the debugger's while the session is paused.
   */
  @Test
  fun `a live row is on when IntelliJ enables it`() {
    fun on(state: SessionState) =
      MainMenuClientItems.ROWS.filter { it.on?.test?.invoke(state) == true }.map { it.actionId }
    assertEquals(listOf(MainMenuClientItems.SWITCH_IDE_SCALE), on(SessionState()))
    val file = SessionState(selectedEditor = "/a.txt")
    assertTrue("ExpandAllRegions" in on(file) && "GotoLine" in on(file))
    assertFalse("StepInto" in on(file))
    val terminal = SessionState(selectedEditor = terminalEditorPath("1"))
    assertTrue("GotoLine" in on(terminal))
    assertFalse("ExpandAllRegions" in on(terminal))
    assertFalse(MainMenuClientItems.isOn("Find", terminal))
    assertTrue(MainMenuClientItems.isOn("ReformatCode", terminal))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/735
   *
   * Expand to Level, a submenu of the submenu Folding, has its levels, and is no longer greyed.
   */
  @Test
  fun `the levels are in the submenus of Folding`() {
    val level = SubMenu("Expand to Level", emptyList(), enabled = false)
    val all = SubMenu("Expand All to Level", emptyList(), enabled = false)
    val folding = SubMenu("Folding", listOf(level, all))
    val merged = MainMenuClientItems.merge(listOf(SubMenu("Code", listOf(folding))))
    val filled =
      (merged.first().entries.first { labels(listOf(it)) == listOf("Folding") } as SubMenu)
        .entries
        .filterIsInstance<SubMenu>()
    assertEquals(listOf("Expand to Level", "Expand All to Level"), filled.map { it.label })
    for (menu in filled) {
      assertTrue(menu.enabled)
      assertEquals(listOf("1", "2", "3", "4", "5"), labels(menu.entries))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/154
   *
   * The whole Window menu goes after VCS.
   */
  @Test
  fun `the whole Window menu goes after VCS`() {
    val merged = MainMenuClientItems.merge(menus)
    assertEquals(listOf("Edit", "VCS", "Window", "Help"), merged.map { it.label })
    val tabs = merged[2].entries.single() as SubMenu
    assertEquals("Editor Tabs", tabs.label)
    assertTrue(merged[2].enabled && tabs.enabled)
    // Those for the opposite group are in the tab's menu only.
    val inMenu = SplitActions.entries - SplitActions.MOVE_OPPOSITE - SplitActions.OPEN_OPPOSITE
    assertEquals(inMenu.map { it.label }, tabs.entries.map { (it as MenuItem).label })
  }
}
