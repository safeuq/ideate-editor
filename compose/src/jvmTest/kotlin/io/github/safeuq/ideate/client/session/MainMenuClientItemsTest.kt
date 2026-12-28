package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.session.MainMenuClientItems.Kind
import io.github.safeuq.ideate.client.session.MainMenuClientItems.Row
import io.github.safeuq.ideate.client.session.terminal.terminalEditorPath
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.MenuSeparator
import io.github.safeuq.ideate.client.ui.SubMenu
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonPrimitive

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
    assertEquals(
      listOf(MainMenuClientItems.SWITCH_IDE_SCALE, ClientSession.CONFIGURE_EDITOR_TABS),
      on(SessionState()),
    )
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
   * Bug: https://github.com/safeuq/ideate-editor/issues/1098
   *
   * Line Breakpoint has a check mark while a caret's line in the shown file has a breakpoint.
   */
  @Test
  fun `Line Breakpoint is checked on a line with a breakpoint`() {
    fun isChecked(caret: Int, path: String = "/A.java"): Boolean? {
      val file = EditorFile("/A.java", "a\nb\nc", emptyList(), emptyList(), caret = caret)
      val breakpoint =
        LineBreakpoint(JsonPrimitive("b"), path, 1, enabled = true, temporary = false)
      val state =
        SessionState(
          editors = listOf(file),
          selectedEditor = file.path,
          breakpoints = BreakpointsState(breakpoints = mapOf("b" to breakpoint)),
        )
      val row = MainMenuClientItems.ROWS.single { it.actionId == "ToggleLineBreakpoint" }
      return row.on?.isChecked?.invoke(state)
    }
    assertEquals(listOf<Boolean?>(false, true, true, false), listOf(1, 2, 3, 4).map(::isChecked))
    assertEquals(false, isChecked(2, "/B.java"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1102
   *
   * The switches of Active Editor are checked as the settings say, until the user turns one in the
   * shown editor. Find Action shows the same state as a switch.
   */
  @Test
  fun `the switches of Active Editor follow the shown editor`() {
    fun state(switches: Map<EditorSwitch, Boolean>): SessionState {
      val file = EditorFile("/A.java", "a", emptyList(), emptyList(), switches = switches)
      return SessionState(editors = listOf(file), selectedEditor = file.path)
    }
    fun checked(state: SessionState) =
      EditorSwitch.entries.map { switch ->
        MainMenuClientItems.ROWS.single { it.actionId == switch.actionId }
          .on
          ?.isChecked
          ?.invoke(state)
      }
    assertEquals(listOf<Boolean?>(false, true, true, true), checked(state(emptyMap())))
    val turned = state(mapOf(EditorSwitch.WHITESPACES to true, EditorSwitch.LINE_NUMBERS to false))
    assertEquals(listOf<Boolean?>(true, false, true, true), checked(turned))

    val search = ActionSearch()
    search.clientActionsShown(FRONTEND_ONLY_CLIENT_ACTIONS)
    val selected = EditorSwitch.entries.associate { it.actionId to it.isOn(turned) }
    val rows =
      search
        .results("show line numbers", false, search.clientPresentations(selected = selected))
        .rows
    assertEquals(false, rows.single { it.actionId == EditorSwitch.LINE_NUMBERS.actionId }.toggle)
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
   * Bug: https://github.com/safeuq/ideate-editor/issues/1045
   *
   * Folding in the editor's context menu has the rows the backend leaves out, in the order and with
   * the lines of `FoldingGroup`, and a chosen one runs.
   */
  @Test
  fun `Folding in the context menu has the rows of the client`() {
    val sent =
      SubMenu(
        "Folding",
        listOf(
          SubMenu("Expand to Level", emptyList(), enabled = false),
          SubMenu("Expand All to Level", emptyList(), enabled = false),
          MenuSeparator,
          MenuItem("Expand Doc Comments"),
          MenuItem("Collapse Doc Comments"),
          MenuSeparator,
          MenuItem("Fold Selection / Remove Region"),
          MenuItem("Fold Code Block"),
        ),
        id = MainMenuClientItems.FOLDING_GROUP,
      )
    val ran = mutableListOf<String>()
    val folding = MainMenuClientItems.withFoldingRows(sent) { ran += it }
    assertEquals(
      listOf("Expand", "Expand Recursively", "Expand All", "-") +
        listOf("Collapse", "Collapse Recursively", "Collapse All", "-") +
        listOf("Expand to Level", "Expand All to Level", "-") +
        listOf("Expand Doc Comments", "Collapse Doc Comments", "-", "Toggle Folding", "-") +
        listOf("Fold Selection / Remove Region", "Fold Code Block"),
      labels(folding.entries),
    )
    fun choose(entries: List<MenuEntry>, label: String) {
      val item = entries.filterIsInstance<MenuItem>().single { it.label == label }
      assertTrue(item.enabled, label)
      item.onClick()
    }
    val allLevels = folding.entries.filterIsInstance<SubMenu>().last()
    assertTrue(allLevels.enabled)
    choose(folding.entries, "Expand All")
    choose(folding.entries, "Toggle Folding")
    choose(allLevels.entries, "2")
    assertEquals(
      listOf("ExpandAllRegions", "ExpandCollapseToggleAction", "ExpandAllToLevel2"),
      ran,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1045
   *
   * Code | Folding has the same lines, and no more of them when the rows go in a second time.
   */
  @Test
  fun `Folding in the main menu has the lines of the client`() {
    val sent =
      SubMenu(
        "Folding",
        listOf(SubMenu("Expand to Level", emptyList()), MenuItem("Expand Doc Comments")),
        id = MainMenuClientItems.FOLDING_GROUP,
      )
    FakeBackend().use { fakeBackend ->
      val session = fakeBackend.session("/work/alpha")
      val once = session.withClientRows(listOf(SubMenu("Code", listOf(sent))))
      fun folding(menus: List<SubMenu>) =
        labels(
          menus
            .single { it.label == "Code" }
            .entries
            .filterIsInstance<SubMenu>()
            .single { it.label == "Folding" }
            .entries,
        )
      val shown = folding(once)
      for (label in listOf("Collapse", "Expand to Level", "Toggle Folding")) assertEquals(
        "-",
        shown[shown.indexOf(label) - 1],
        label,
      )
      assertEquals(shown, folding(session.withClientRows(once)))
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
    val splits = SplitActions.entries - SplitActions.MOVE_OPPOSITE - SplitActions.OPEN_OPPOSITE
    val own = EditorTabActions.entries.map { it.label }
    assertEquals(
      own.take(4) +
        "Show Hidden Tabs" +
        own.drop(4).dropLast(1) +
        splits.map { it.label } +
        "Configure Editor Tabs…",
      labels(tabs.entries),
    )
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/854 */
  @Test
  fun `Window goes before Help when the VCS menu is called Git`() {
    val bar = listOf("Tools", "Git", "Help").map { SubMenu(it, emptyList()) }
    val merged = MainMenuClientItems.merge(bar).map { it.label }
    assertEquals(listOf("Git", "Window", "Help"), merged.takeLast(3))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/785
   *
   * Lines part the groups of Editor Tabs; a hidden row leaves none behind. A read-only file's tab
   * can be closed with the others of its kind.
   */
  @Test
  fun `Editor Tabs has its lines and follows the files`() {
    val files =
      listOf("/a", "/b", "/c").map {
        EditorFile(it, "", emptyList(), emptyList(), readOnly = it == "/a")
      }
    val state = SessionState(editors = files, selectedEditor = "/b").settled()
    fun shown(state: SessionState): List<String> {
      val rows =
        MainMenuClientItems.ROWS.filterNot {
          it.on?.isHiddenWhenOff == true && !it.on.test(state)
        }
      val merged =
        MainMenuClientItems.merge(menus, rows) { row ->
          row.actionId?.let { MenuItem(MainMenuClientItems.label(row, state), id = it) }
        }
      val window = merged.first { it.label == "Window" }
      return labels(
        MainMenuClientItems.withLines(window.entries.single() as SubMenu, state).entries,
      )
    }
    val entries = shown(state)
    assertEquals(3, entries.count { it == "-" })
    assertEquals("Close Tab", entries[entries.indexOf("-") + 1])
    assertEquals(listOf("-", "Configure Editor Tabs…"), entries.takeLast(2))
    assertFalse("Reopen Closed Tab" in entries || "Show Hidden Tabs" in entries)
    fun closed(action: EditorTabActions) = action.tabsToClose(state).map { it.path }
    assertEquals(listOf("/a"), closed(EditorTabActions.CLOSE_READ_ONLY))
    assertEquals(listOf("/a"), closed(EditorTabActions.CLOSE_LEFT))
    assertEquals(listOf("/c"), closed(EditorTabActions.CLOSE_RIGHT))
    assertEquals(listOf("/a", "/c"), closed(EditorTabActions.CLOSE_OTHERS))
    val split = state.copy(splitters = state.splitters.split(0, "/b", stacked = false))
    assertTrue("Close All Tabs In Group" in shown(split))
    val hidden =
      shown(state.copy(toolWindowsState = ToolWindowsState(windowsWithHiddenTabs = setOf(0))))
    assertTrue("Show Hidden Tabs" in hidden)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/851
   *
   * Only Close Tab and Close All Tabs close a pinned tab. The row for the pin has a check mark.
   */
  @Test
  fun `Pinned tabs stay open`() {
    val files =
      listOf("/a", "/b", "/c", "/d").map {
        EditorFile(it, "", emptyList(), emptyList(), readOnly = it != "/c")
      }
    val open = SessionState(editors = files, selectedEditor = "/c").settled()
    fun SessionState.with(pinned: String) = copy(splitters = splitters.withPin(0, pinned, true))
    val state = open.with("/a")
    fun closed(action: EditorTabActions, state: SessionState) =
      action.tabsToClose(state).joinToString("") { it.path }
    assertEquals("/b/d", closed(EditorTabActions.CLOSE_OTHERS, state))
    assertEquals("/a/b/c/d", closed(EditorTabActions.CLOSE_ALL, state))
    assertEquals("/b/c/d", closed(EditorTabActions.CLOSE_UNPINNED, state))
    assertEquals("/b", closed(EditorTabActions.CLOSE_LEFT, state))
    assertEquals("/d", closed(EditorTabActions.CLOSE_RIGHT, state))
    assertEquals("/b/d", closed(EditorTabActions.CLOSE_READ_ONLY, state))
    val all = files.fold(open) { pinned, file -> pinned.with(file.path) }
    assertFalse(EditorTabActions.CLOSE_UNPINNED.isOn(all) || EditorTabActions.CLOSE_LEFT.isOn(all))
    assertTrue(EditorTabActions.CLOSE_OTHERS.isOn(all))
    val row = MainMenuClientItems.ROWS.first { it.actionId == EditorTabActions.PIN.id }
    fun shown(state: SessionState) =
      MainMenuClientItems.label(row, state) to row.on?.isChecked?.invoke(state)
    assertEquals("Pin Tab" to false, shown(state))
    assertEquals("Unpin Tab" to true, shown(all))
    assertFalse(EditorTabActions.PIN.isOn(SessionState()))
  }
}
