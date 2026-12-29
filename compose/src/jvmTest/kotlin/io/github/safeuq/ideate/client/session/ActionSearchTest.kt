package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.SearchableOption
import com.jetbrains.rd.ide.model.ActionBehaviourSpecificationModel
import com.jetbrains.rd.ide.model.ActionModel
import com.jetbrains.rd.ide.model.ActionReferenceModel
import com.jetbrains.rd.ide.model.GroupModel
import com.jetbrains.rd.ide.model.NameBooleanValue
import com.jetbrains.rd.ide.model.OwnerAccessRequirementsModel
import com.jetbrains.rd.ide.model.PresentationModel
import com.jetbrains.rd.ide.model.ToggleActionModel
import io.github.safeuq.ideate.client.ui.keymap.AbbreviationManager
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The Actions tab's matching and order, as JetBrains Client's ActionAsyncProvider. */
class ActionSearchTest {
  @AfterTest fun forgetAbbreviations() = AbbreviationManager.loadState(null)

  private fun presentation(
    text: String,
    enabled: Boolean = true,
    description: String? = null,
    selected: Boolean? = null,
  ) =
    PresentationModel(
      if (enabled) 0x3 else 0x2,
      text,
      null,
      description,
      listOfNotNull(selected?.let { NameBooleanValue(it, "selected") }),
      false,
    )

  private fun action(id: String, presentation: PresentationModel) =
    ActionModel(
      presentation,
      emptyList(),
      OwnerAccessRequirementsModel(),
      ActionBehaviourSpecificationModel.BackendOnly,
      false,
      false,
      false,
      id,
    )

  private fun toggle(id: String, presentation: PresentationModel) =
    ToggleActionModel(
      presentation,
      emptyList(),
      OwnerAccessRequirementsModel(),
      ActionBehaviourSpecificationModel.BackendOnly,
      false,
      false,
      false,
      id,
    )

  private val search =
    ActionSearch().apply {
      backendRegistered(
        listOf(
          action("ReformatCode", presentation("_Reformat Code")),
          action("ShowReformatFileDialog", presentation("Reformat File...")),
          action("Format", presentation("Format")),
          action("ReformatWithPrettierAction", presentation("Reformat with Prettier")),
          action("RenameElement", presentation("Rena_me...")),
          action("Vcs.Push", presentation("Push...", enabled = false)),
          action("Unrelated", presentation("Close Project", description = "Close the project")),
          toggle("EditorToggleUseSoftWraps", presentation("Soft-Wrap", selected = true)),
        ),
      )
    }

  private fun ids(
    pattern: String,
    includeDisabled: Boolean = false,
    groups: Map<String, List<String>> = emptyMap(),
  ) = search.search(pattern, includeDisabled, groupNames = groups).map { it.actionId }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/183
   *
   * Refo puts Reformat Code first and keeps only the matches.
   */
  @Test
  fun `refo puts Reformat Code first and keeps only the matches`() {
    assertEquals(
      listOf("ReformatCode", "ShowReformatFileDialog", "ReformatWithPrettierAction"),
      ids("refo"),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/183
   *
   * Actions are ranked by IntelliJ's matcher weights: an exact name first.
   */
  @Test
  fun `an exact name comes before names that only start with it`() {
    assertEquals("Format", ids("format").first())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/183
   *
   * A group name and the action's name together match by GROUP.
   */
  @Test
  fun `a group name and the action's name together match by GROUP`() {
    val groups = mapOf("RenameElement" to listOf("Refactor"))
    assertEquals(emptyList(), ids("refactor rename"))
    assertEquals(listOf("RenameElement"), ids("refactor rename", groups = groups))
    val matched =
      matchActions(
        listOf(action("RenameElement", presentation("Rena_me..."))),
        "refactor rename",
        emptyMap(),
        groups,
      )
    assertEquals(MatchMode.GROUP, matched.single().mode)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/183
   *
   * The description matches by word prefixes.
   */
  @Test
  fun `the description matches by word prefixes`() {
    assertEquals(listOf("Unrelated"), ids("the project"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/183
   *
   * Disabled actions are left out unless asked for, and then come last.
   */
  @Test
  fun `disabled actions are left out unless asked for, and then come last`() {
    assertEquals(emptyList(), ids("push"))
    val rows = search.search("push", includeDisabled = true)
    assertEquals(listOf("Vcs.Push"), rows.map { it.actionId })
    assertEquals(false, rows.single().enabled)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/183
   *
   * A row has no mnemonic mark, and a toggle shows its state.
   */
  @Test
  fun `a row has no mnemonic mark, and a toggle shows its state`() {
    assertEquals("Rename...", search.search("rename", false).single().text)
    val softWrap = search.search("soft", false).single()
    assertEquals(true, softWrap.toggle)
    assertEquals(null, search.search("rename", false).single().toggle)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/183
   *
   * A blank pattern finds nothing.
   */
  @Test
  fun `a blank pattern finds nothing`() {
    assertEquals(emptyList(), ids(" "))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/183
   *
   * The backend's state replaces the registered one, and invisible actions go.
   */
  @Test
  fun `the backend's state replaces the registered one, and invisible actions go`() {
    val presentations =
      mapOf(
        "ReformatCode" to presentation("Reformat Code", enabled = false),
        "ShowReformatFileDialog" to
          PresentationModel(0x0, "Reformat File...", null, null, null, false),
        "ReformatWithPrettierAction" to presentation("Reformat with Prettier"),
      )
    val results = search.results("refo", includeDisabled = false, presentations)
    assertEquals(listOf("ReformatWithPrettierAction"), results.rows.map { it.actionId })
    assertEquals(false, results.autoIncluded)
    val all = search.results("refo", includeDisabled = true, presentations)
    assertEquals(listOf("ReformatWithPrettierAction", "ReformatCode"), all.rows.map { it.actionId })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/191
   *
   * Frontend-only client actions show disabled, and not twice when the backend has the same text.
   */
  @Test
  fun `frontend-only client actions show disabled, and not twice when the backend has the same text`() {
    search.clientActionsShown(FRONTEND_ONLY_CLIENT_ACTIONS)
    val results =
      search.results("compact mo", includeDisabled = false, search.clientPresentations())
    val row = results.rows.first()
    assertEquals("Compact Mode", row.text)
    assertEquals(false, row.enabled)
    assertEquals(true, results.autoIncluded)
    search.backendRegistered(
      listOf(action("BackendCompactMode", presentation("Compact Mode"))),
    )
    assertEquals(
      listOf("BackendCompactMode"),
      ids("compact mode", includeDisabled = true),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/183
   *
   * With nothing enabled, disabled actions are included by themselves.
   */
  @Test
  fun `with nothing enabled, disabled actions are included by themselves`() {
    val presentations = mapOf("Vcs.Push" to presentation("Push...", enabled = false))
    val results = search.results("push", includeDisabled = false, presentations)
    assertEquals(listOf("Vcs.Push"), results.rows.map { it.actionId })
    assertEquals(true, results.includeDisabled)
    assertEquals(true, results.autoIncluded)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/183
   *
   * Only the first matches are asked about.
   */
  @Test
  fun `only the first matches are asked about`() {
    assertEquals(
      listOf("ReformatCode", "ShowReformatFileDialog"),
      search.candidates("refo", limit = 2),
    )
    assertEquals(listOf("Vcs.Push"), search.candidates("push"))
  }

  private fun group(id: String, text: String, popup: Boolean) =
    GroupModel(
      false,
      PresentationModel(if (popup) 0x13 else 0x3, text, null, null, null, false),
      emptyList(),
      OwnerAccessRequirementsModel(),
      ActionBehaviourSpecificationModel.BackendOnly,
      false,
      false,
      false,
      id,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/183
   *
   * Group names are the popup groups on the path, the main menu's first.
   */
  @Test
  fun `group names are the popup groups on the path, the main menu's first`() {
    val mainMenu = group("MainMenu", "Main Menu", popup = false)
    val code = group("CodeMenu", "_Code", popup = true)
    val folding = group("FoldingGroup", "Folding", popup = true)
    val inline = group("CodeFormatGroup", "Format", popup = false)
    val refactor = group("RefactoringMenu", "_Refactor", popup = true)
    val other = group("Other.KeymapGroup", "Other", popup = false)
    val vcs = group("VcsGroups", "Version Control", popup = false)
    val reformat = action("ReformatCode", presentation("Reformat Code"))
    val rename = action("RenameElement", presentation("Rena_me..."))
    val push = action("Vcs.Push", presentation("Push..."))
    val collapse = action("CollapseAllRegions", presentation("Collapse All"))
    val registered =
      listOf(
          mainMenu,
          code,
          folding,
          inline,
          refactor,
          other,
          vcs,
          reformat,
          rename,
          push,
          collapse,
        )
        .associateBy { it.actionId }
    val children =
      mapOf(
        "MainMenu" to listOf(code, refactor),
        "CodeMenu" to listOf(inline, folding),
        "CodeFormatGroup" to listOf(ActionReferenceModel("ReformatCode")),
        "FoldingGroup" to listOf(collapse),
        "RefactoringMenu" to listOf(ActionReferenceModel("RenameElement")),
        "Other.KeymapGroup" to listOf(vcs, ActionReferenceModel("ReformatCode")),
        "VcsGroups" to listOf(push),
      )
    val names = groupNames(children, registered)
    assertEquals(listOf("Code"), names["ReformatCode"])
    assertEquals(listOf("Code | Folding"), names["CollapseAllRegions"])
    assertEquals(listOf("Refactor"), names["RenameElement"])
    assertEquals(listOf("Other | Version Control"), names["Vcs.Push"])

    val search = ActionSearch().apply { backendRegistered(registered.values.toList()) }
    search.groupsRead(children)
    assertEquals(
      listOf("RenameElement"),
      search.search("refactor rename", false).map { it.actionId },
    )
    assertEquals("Refactor", search.search("rename", false).single().location)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/186
   *
   * A row shows the first path whose groups are all visible, else no location.
   */
  @Test
  fun `a row shows the first path whose groups are all visible, else no location`() {
    val mainMenu = group("MainMenu", "Main Menu", popup = false)
    val vcsMenu = group("VcsGroups", "_Git", popup = true)
    val gitMenu = group("Git.MainMenu", "Git", popup = true)
    val other = group("Other.KeymapGroup", "Other", popup = false)
    val push = action("Vcs.Push", presentation("Push..."))
    val registered = listOf(mainMenu, vcsMenu, gitMenu, other, push).associateBy { it.actionId }
    val children =
      mapOf(
        "MainMenu" to listOf(vcsMenu),
        "VcsGroups" to listOf(gitMenu),
        "Git.MainMenu" to listOf(push),
      )
    val search = ActionSearch().apply { backendRegistered(registered.values.toList()) }
    search.groupsRead(children)
    assertEquals(
      setOf("MainMenu", "VcsGroups", "Git.MainMenu"),
      search.pathGroupIds(listOf("Vcs.Push")),
    )
    fun location(groupPresentations: Map<String, PresentationModel>) =
      search
        .results("push", false, mapOf("Vcs.Push" to push.presentation), groupPresentations)
        .rows
        .single()
        .location
    // Registered state: all visible, named by the registered texts.
    assertEquals("Git | Git", location(emptyMap()))
    // The backend hides Git in this project (as JetBrains Client on be33): no location.
    val hidden = PresentationModel(0x0, "Git", null, null, null, false)
    assertEquals(null, location(mapOf("Git.MainMenu" to hidden)))
    // The backend's text wins.
    val renamed = PresentationModel(0x13, "VCS", null, null, null, false)
    assertEquals("VCS | Git", location(mapOf("VcsGroups" to renamed)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * `processRecentActions`: an empty pattern lists the recent actions, the last one run first.
   */
  @Test
  fun `an empty pattern lists the recent actions, the last run first`() {
    ActionHistory.loadState(null)
    try {
      listOf("Format", "RenameElement", "ReformatCode", "Format").forEach(ActionHistory::save)
      assertEquals(listOf("Format", "ReformatCode", "RenameElement"), ids(""))
    } finally {
      ActionHistory.loadState(null)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * `saveRecentAction` keeps at most 25 and then adds or moves nothing; the file reads back.
   */
  @Test
  fun `the action history stops at its limit and reads back`() {
    ActionHistory.loadState(null)
    try {
      (1..ActionHistory.LIMIT + 1).forEach { ActionHistory.save("A$it") }
      ActionHistory.save("A1")
      val kept = (1..ActionHistory.LIMIT).map { "A$it" }
      assertEquals(kept, ActionHistory.ids())
      val state = ActionHistory.getState()
      ActionHistory.loadState(null)
      ActionHistory.loadState(state)
      assertEquals(kept, ActionHistory.ids())
    } finally {
      ActionHistory.loadState(null)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * The keymap's tree (`ActionTreeGroupUtil.createMainGroup`): Editor Actions before the main menu,
   * a main menu group that has a name counts though it is no popup, everything else is under Other.
   * An action nobody registered has no place, so the shortcut dialog doesn't list it.
   */
  @Test
  fun `an action's place in the keymap's tree`() {
    fun shown(text: String) = PresentationModel(0x3, text, null, null, null, false)
    val search = ActionSearch()
    search.backendRegistered(
      listOf(
        group("MainMenu", "", popup = false),
        group("CodeMenu", "_Code", popup = true),
        group("CodeFormatGroup", "", popup = false),
        group("Named", "Move", popup = false),
        group("EditorActions", "Editor Actions", popup = false),
        group("Nested", "", popup = false),
        action("ReformatCode", shown("_Reformat Code")),
        action("MoveLineUp", shown("Move Line Up")),
        action("EditorSelectWord", shown("Extend Selection")),
        action("Elsewhere", shown("Elsewhere")),
      ),
    )
    // Before the groups are read an action still has a place, or its conflicts would not count.
    assertEquals(ActionPlace("Reformat Code", "Other"), search.placeOf("ReformatCode"))
    search.groupsRead(
      mapOf(
        "MainMenu" to listOf(ActionReferenceModel("CodeMenu")),
        "CodeMenu" to
          listOf("CodeFormatGroup", "Named", "EditorSelectWord").map(::ActionReferenceModel),
        "CodeFormatGroup" to listOf(ActionReferenceModel("ReformatCode")),
        "Named" to listOf(ActionReferenceModel("MoveLineUp")),
        EDITOR_ACTIONS to listOf(ActionReferenceModel("Nested")),
        "Nested" to listOf(ActionReferenceModel("EditorSelectWord")),
      ),
    )
    assertEquals(ActionPlace("Reformat Code", "Main Menu | Code"), search.placeOf("ReformatCode"))
    assertEquals(
      ActionPlace("Move Line Up", "Main Menu | Code | Move"),
      search.placeOf("MoveLineUp"),
    )
    assertEquals(
      ActionPlace("Extend Selection", "Editor Actions"),
      search.placeOf("EditorSelectWord"),
    )
    assertEquals(ActionPlace("Elsewhere", "Other"), search.placeOf("Elsewhere"))
    assertEquals(null, search.placeOf("NotRegistered"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * An abbreviation finds its action before those that match by name, also when the name matches
   * too, and once only. A part of the abbreviation finds nothing.
   */
  @Test
  fun `an abbreviation finds its action first`() {
    AbbreviationManager.register("zq", "RenameElement")
    AbbreviationManager.register("reformat", "RenameElement")
    AbbreviationManager.register("rename", "RenameElement")
    assertEquals(listOf("RenameElement"), ids("zq"))
    assertEquals(emptyList(), ids("z"))
    assertEquals("RenameElement", ids("reformat").first())
    assertEquals(4, ids("reformat").size)
    assertEquals(listOf("RenameElement"), ids("rename"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/758
   *
   * The editor's own actions are found, with IntelliJ's id, and disabled while no editor shows.
   */
  @Test
  fun `the editor's own actions are found`() {
    search.clientActionsShown(FRONTEND_ONLY_CLIENT_ACTIONS)
    fun rows(state: SessionState) =
      search
        .results(
          "reset font",
          includeDisabled = false,
          search.clientPresentations { MainMenuClientItems.isOn(it, state) },
        )
        .rows
        .map { it.actionId to it.enabled }
    assertEquals(
      listOf("EditorResetFontSizeGlobal" to true),
      rows(SessionState(selectedEditor = "/a.txt")),
    )
    assertEquals(listOf("EditorResetFontSizeGlobal" to false), rows(SessionState()))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/735
   *
   * The editor actions the backend doesn't register are found too: the ones in no menu by their
   * name, the levels by their submenu's. They need a text editor, and that it had the focus last
   * (issue 1140).
   */
  @Test
  fun `the editor's actions that are in no menu are found`() {
    search.clientActionsShown(FRONTEND_ONLY_CLIENT_ACTIONS)
    fun rows(pattern: String, state: SessionState = SessionState(selectedEditor = "/a.txt")) =
      search
        .results(
          pattern,
          includeDisabled = false,
          search.clientPresentations { MainMenuClientItems.isOn(it, state) },
        )
        .rows
        .map { it.actionId to it.enabled }
    assertEquals(
      listOf("EditorPageDown" to true, "EditorPageDownWithSelection" to true),
      rows("page down"),
    )
    assertEquals(
      listOf("EditorPageDown" to false, "EditorPageDownWithSelection" to false),
      rows("page down", SessionState()),
    )
    val inProject = ToolWindowsState(focusedPane = FocusedPane.PROJECT)
    assertEquals(
      listOf("EditorPageDown" to false, "EditorPageDownWithSelection" to false),
      rows("page down", SessionState(selectedEditor = "/a.txt", toolWindowsState = inProject)),
    )
    assertEquals(
      (1..5).map { "ExpandAllToLevel$it" to true },
      rows("expand all to level").filter { it.first.startsWith("ExpandAllToLevel") },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/735
   *
   * An action of ours that the backend names in the group itself is on the Keymap page once.
   */
  @Test
  fun `the Keymap page's tree has a level once`() {
    val search = ActionSearch()
    search.backendRegistered(
      listOf(
        group("MainMenu", "", popup = false),
        group("ExpandToLevel", "Expand to L_evel", popup = true),
      ),
    )
    search.clientActionsShown(FRONTEND_ONLY_CLIENT_ACTIONS)
    search.groupsRead(
      mapOf(
        "MainMenu" to listOf(ActionReferenceModel("ExpandToLevel")),
        "ExpandToLevel" to (1..5).map { ActionReferenceModel("ExpandToLevel$it") },
      ),
    )
    val menu = search.keymapTree(KeymapManager.activeKeymap)[1].children.single()
    assertEquals(
      (1..5).map { "$it" },
      (menu as KeymapTreeRow.Group).children.map { (it as KeymapTreeRow.Action).name },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/553
   *
   * The Keymap page's tree has none of the rows Ideate can't run, whose id would be their name.
   */
  @Test
  fun `the Keymap page's tree leaves out the frontend-only actions`() {
    val search = ActionSearch()
    search.backendRegistered(
      listOf(
        group("MainMenu", "", popup = false),
        group("FileMenu", "_File", popup = true),
        group("FoldingGroup", "Folding", popup = true),
        action("SaveAll", presentation("_Save All")),
        action("CollapseDocComments", presentation("Collapse Doc Comments")),
      ),
    )
    search.clientActionsShown(
      FRONTEND_ONLY_CLIENT_ACTIONS + ClientAction("Own", "Own Action", null, "File"),
    )
    search.groupsRead(
      mapOf(
        "MainMenu" to listOf(ActionReferenceModel("FileMenu")),
        "FileMenu" to listOf(ActionReferenceModel("SaveAll"), ActionReferenceModel("FoldingGroup")),
        "FoldingGroup" to listOf(ActionReferenceModel("CollapseDocComments")),
      ),
    )
    fun names(rows: List<KeymapTreeRow>): List<String> = rows.flatMap {
      when (it) {
        is KeymapTreeRow.Action -> listOf(it.name)
        is KeymapTreeRow.Group -> names(it.children)
        KeymapTreeRow.Separator -> emptyList()
      }
    }
    val tree = search.keymapTree(KeymapManager.activeKeymap)
    val names = names(tree)
    assertEquals(
      listOf(
        "Save All",
        "Collapse Doc Comments",
        "Collapse All",
        "Collapse",
        "Collapse Recursively",
      ),
      names.take(5),
    )
    assertTrue(names.containsAll(listOf("Close Project", "Own Action", "View Breakpoints…")))
    assertEquals(emptyList(), names.filter { it.startsWith(FRONTEND_ONLY_ID_PREFIX) })
    assertFalse("Compact Mode" in names)
  }

  private fun page(
    id: String,
    name: String,
    vararg children: SettingsNode,
    group: Boolean = false,
  ) = SettingsNode(id, name, 0, group, hasPage = !group, children.toList())

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/242
   *
   * Settings pages are found by name, below an action that matches as well. A group and a second
   * page of the same name have no row. A page found is enough: disabled actions stay out.
   */
  @Test
  fun `Settings pages are among the actions`() {
    val settings =
      listOf(
        page(
          "editor",
          "Format group",
          page("format", "Format"),
          page("other", "Format"),
          page("code", "Code Style", page("java", "Java Format")),
          group = true,
        ),
      )
    val results =
      search.results(
        "format",
        includeDisabled = false,
        presentations = mapOf("Format" to presentation("Format")),
        settings = settings,
      )
    assertEquals(
      listOf("Format", "ideate.settings:format", "ideate.settings:java"),
      results.rows.map { it.actionId },
    )
    assertEquals(listOf(null, "Settings", "Settings"), results.rows.map { it.location })
    assertEquals(
      listOf("ideate.settings:push"),
      search
        .results(
          "push",
          includeDisabled = false,
          presentations = mapOf("Vcs.Push" to presentation("Push...", enabled = false)),
          settings = listOf(page("push", "Push")),
        )
        .rows
        .map { it.actionId },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/597
   *
   * The options on the Settings pages come after the pages' names, each text once, with their page;
   * the page to open is in the row's id.
   */
  @Test
  fun settingsOptionsAreAmongTheRows() {
    val pages = listOf(SettingsNode("inlay.hints", "Inlay Hints", 0, false, true))
    val options =
      SearchableOptions(
        listOf(
          SearchableOption("inlay", null, "Inlay Hints", "inlay.hints", "Inlay Hints"),
          SearchableOption("inlay", null, "Show inlay &lt;Run&gt; popup", "advanced", "Advanced"),
          SearchableOption(
            "inlay",
            "ActionManager",
            "Toggle Inlay",
            "preferences.keymap",
            "Keymap",
          ),
          SearchableOption("inlay", null, "Inlay misuse", "Errors", "Inspections"),
        ),
      )
    val rows = settingsRows(pages, options, "inlay")
    assertEquals(listOf("Inlay Hints", "Show inlay <Run> popup"), rows.map { it.text })
    assertEquals(listOf("Settings", "Settings > Advanced"), rows.map { it.location })
    assertEquals(listOf("inlay.hints", "advanced"), rows.map { settingsPageOf(it.actionId) })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/670
   *
   * IntelliJ's keys for its Search Everywhere actions open the popup on their tab, and Find Action
   * is a row Ideate can run, once.
   */
  @Test
  fun findActionIsIdeatesOwn() {
    val keymap =
      KeymapShortcuts.tableFor(
        KeymapManager.loadBundledKeymap(Keymap.MAC_OS_X_10_5_PLUS_KEYMAP),
        emptyMap(),
      )
    fun tabsOf(key: String) =
      KeymapShortcuts.actionIdsFor(keymap, checkNotNull(KeyStrokeText.parse(key)), null)
        .mapNotNull(::searchTabOf)
    assertEquals(listOf(SearchTab.ACTIONS), tabsOf("shift meta A"))
    assertEquals(listOf(SearchTab.TEXT), tabsOf("shift meta alt E"))
    assertEquals(SearchTab.ALL, searchTabOf("SearchEverywhere"))
    val rows =
      (NAVIGATION_CLIENT_ACTIONS + FRONTEND_ONLY_CLIENT_ACTIONS).filter {
        it.text == "Find Action…"
      }
    assertEquals(listOf("GotoAction" to true), rows.map { it.actionId to it.enabled })
  }
}
