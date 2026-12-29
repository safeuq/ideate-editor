package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.ActionBehaviourSpecificationModel
import com.jetbrains.rd.ide.model.ActionIdAndPresentationModel
import com.jetbrains.rd.ide.model.ActionModel
import com.jetbrains.rd.ide.model.ActionRegistrationModel
import com.jetbrains.rd.ide.model.ActionStubModel
import com.jetbrains.rd.ide.model.ActionTimestampSetModel
import com.jetbrains.rd.ide.model.AsyncActionGroupExpandResponse
import com.jetbrains.rd.ide.model.AsyncActionsModel
import com.jetbrains.rd.ide.model.GroupIdAndChildrenModel
import com.jetbrains.rd.ide.model.GroupModel
import com.jetbrains.rd.ide.model.KeyStrokeModel
import com.jetbrains.rd.ide.model.KeyboardShortcutModel
import com.jetbrains.rd.ide.model.KeymapShortcutsModel
import com.jetbrains.rd.ide.model.NameBooleanValue
import com.jetbrains.rd.ide.model.OwnerAccessRequirementsModel
import com.jetbrains.rd.ide.model.PresentationModel
import com.jetbrains.rd.ide.model.ToggleActionModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.SubMenu
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The main menu's items: toggles' check marks and who runs a chosen item (MenuTree). */
class ActionMenusTest {
  private val visibleAndEnabled = 0x3

  private fun presentation(text: String, selected: Boolean? = null) =
    PresentationModel(
      visibleAndEnabled,
      text,
      null,
      null,
      listOfNotNull(selected?.let { NameBooleanValue(it, "selected") }),
      false,
    )

  private val softWraps =
    ToggleActionModel(
      presentation("Soft-Wrap"),
      emptyList(),
      OwnerAccessRequirementsModel(),
      ActionBehaviourSpecificationModel.BackendOnly,
      false,
      false,
      false,
      "EditorToggleUseSoftWraps",
    )

  private val saveAll =
    ActionModel(
      presentation("Save _All"),
      emptyList(),
      OwnerAccessRequirementsModel(),
      ActionBehaviourSpecificationModel.BackendOnly,
      false,
      false,
      false,
      "SaveAll",
    )

  private fun items(selected: Boolean?, onItem: (String) -> Unit = {}): List<MenuItem> {
    val tree =
      MenuTree("MainMenu", ActionTimestampSetModel(emptyList()), { null }, {}) { actionId, _ ->
        onItem(actionId)
      }
    tree.add(
      AsyncActionGroupExpandResponse(
        listOf(
          ActionIdAndPresentationModel(
            "EditorToggleUseSoftWraps",
            presentation("Soft-Wrap", selected),
          ),
        ),
        listOf(GroupIdAndChildrenModel("Group", listOf(softWraps, saveAll))),
        emptyList(),
      ),
    )
    return tree.entries("Group").filterIsInstance<MenuItem>()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/856
   *
   * Helm and Open in Browser were greyed out for a file they have nothing for. IntelliJ leaves such
   * a submenu out (`Presentation.isHideGroupIfEmpty`); one without the flag stays, disabled.
   */
  @Test
  fun aSubmenuThatHidesWhenEmptyIsLeftOut() {
    val tree =
      MenuTree("ProjectViewPopup", ActionTimestampSetModel(emptyList()), { null }, {}) { _, _ -> }
    fun group(id: String, flags: Int) =
      GroupModel(
        false,
        PresentationModel(flags, id, null, null, emptyList(), false),
        emptyList(),
        OwnerAccessRequirementsModel(),
        ActionBehaviourSpecificationModel.BackendOnly,
        false,
        false,
        false,
        id,
      )
    tree.add(
      AsyncActionGroupExpandResponse(
        emptyList(),
        listOf(
          GroupIdAndChildrenModel(
            "Menu",
            listOf(
              group("Helm", 0x8d2),
              group("Bookmarks", 0x892),
              group("Diagrams", 0x8d3),
              group("NotAnswered", 0x8d3),
            ),
          ),
          GroupIdAndChildrenModel("Helm", listOf(group("Lint", 0x880))),
          GroupIdAndChildrenModel("Bookmarks", listOf(group("Edit", 0x880))),
          GroupIdAndChildrenModel("Diagrams", listOf(saveAll)),
        ),
        emptyList(),
      ),
    )
    val menus = tree.entries("Menu").filterIsInstance<SubMenu>()
    assertEquals(
      listOf("Bookmarks" to false, "Diagrams" to true, "NotAnswered" to false),
      menus.map { it.label to it.enabled },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/856
   *
   * Find Usages stayed grey in context menus after the Find window that shows its result worked.
   */
  @Test
  fun findUsagesIsOn() {
    val tree =
      MenuTree("ProjectViewPopup", ActionTimestampSetModel(emptyList()), { null }, {}) { _, _ -> }
    val findUsages =
      ActionModel(
        PresentationModel(0xa83, "Find Usages", null, null, emptyList(), false),
        emptyList(),
        OwnerAccessRequirementsModel(),
        ActionBehaviourSpecificationModel.BackendOnly,
        false,
        false,
        false,
        "FindUsages",
      )
    tree.add(
      AsyncActionGroupExpandResponse(
        emptyList(),
        listOf(GroupIdAndChildrenModel("Menu", listOf(findUsages))),
        emptyList(),
      ),
    )
    val item = tree.entries("Menu").filterIsInstance<MenuItem>().single()
    assertEquals(true, item.enabled)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/870
   *
   * Items stayed grey in menus after Ideate could show their result. They are on when the backend
   * sends them enabled, and grey when it sends them disabled.
   */
  @Test
  fun itemsWhoseResultIsShownFollowTheBackend() {
    val shown =
      listOf(
        "RecentChanges",
        "LocalHistory.ShowHistory",
        "LocalHistory.ShowSelectionHistory",
        "LocalHistory.ShowProjectHistory",
        "CompareTwoFiles",
        "CompareFileWithEditor",
        "TypeHierarchy",
        "MethodHierarchy",
        "CallHierarchy",
        "BytecodeViewer",
        // Issue 1046.
        "ShowUmlDiagram",
      )
    assertEquals(shown.map { it to true }, enabledItems("Menu", shown, flags = 0xa83))
    assertEquals(shown.map { it to false }, enabledItems("Menu", shown, flags = 0xa82))
    val inGroups =
      mapOf(
        "RunContextPopupGroup" to listOf("RunClass"),
        "RunContextGroupMore" to listOf("RunClass"),
        "FoldingGroup" to
          listOf("CollapseBlock", "CollapseSelection", "ExpandDocComments", "CollapseDocComments"),
        "AnalyzeMenu" to
          listOf(
            "ShowPackageDeps",
            "ShowBackwardPackageDeps",
            "ShowModulesDependencies",
            "ShowPackageCycles",
            "SliceForward",
            "SliceBackward",
            "DupLocate",
          ),
      )
    for ((group, ids) in inGroups) {
      assertEquals(ids.map { it to true }, enabledItems(group, ids, flags = 0xa83), group)
      assertEquals(ids.map { it to false }, enabledItems(group, ids, flags = 0xa82), group)
    }
    // The other items stay grey.
    val unshown = listOf("GotoRow", "EditorContextInfo", "PCAnalyzeVulnerableDependencies")
    assertEquals(unshown.map { it to false }, enabledItems("Menu", unshown, flags = 0xa83))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1047
   *
   * The three actions with the popup that holds source are on, in the main menu too.
   */
  @Test
  fun theDefinitionPopupsActionsAreOn() {
    val ids = listOf("QuickImplementations", "QuickTypeDefinition", "ShowSiblings")
    assertEquals(ids.map { it to true }, enabledItems("Menu", ids, flags = 0xa83))
  }

  /** The items [ids] of the submenu [groupId], each with whether it is on. */
  private fun enabledItems(
    groupId: String,
    ids: List<String>,
    flags: Int,
  ): List<Pair<String?, Boolean>> {
    val tree =
      MenuTree("EditorPopup", ActionTimestampSetModel(emptyList()), { null }, {}) { _, _ -> }
    fun presentation(text: String, flags: Int) =
      PresentationModel(flags, text, null, null, emptyList(), false)
    val group =
      GroupModel(
        false,
        presentation(groupId, 0x893),
        emptyList(),
        OwnerAccessRequirementsModel(),
        ActionBehaviourSpecificationModel.BackendOnly,
        false,
        false,
        false,
        groupId,
      )
    val actions = ids.map { id ->
      ActionModel(
        presentation(id, flags),
        emptyList(),
        OwnerAccessRequirementsModel(),
        ActionBehaviourSpecificationModel.BackendOnly,
        false,
        false,
        false,
        id,
      )
    }
    tree.add(
      AsyncActionGroupExpandResponse(
        emptyList(),
        listOf(
          GroupIdAndChildrenModel("Root", listOf(group)),
          GroupIdAndChildrenModel(groupId, actions),
        ),
        emptyList(),
      ),
    )
    val menu = tree.entries("Root").filterIsInstance<SubMenu>().single()
    return menu.entries.filterIsInstance<MenuItem>().map { it.id to it.enabled }
  }

  /**
   * The backend names Cache Recovery only with a stub and sends its rows beside it. One row is
   * shown in an IDE that isn't JetBrains' internal one. Any other stub stays out.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/1155
   */
  @Test
  fun cacheRecoveryShowsTheRowsTheBackendSent() {
    fun menu(repairFlags: Int, chosen: MutableList<String> = mutableListOf()): List<MenuEntry> {
      val tree =
        MenuTree("ProjectViewPopup", ActionTimestampSetModel(emptyList()), { null }, {}) { id, _ ->
          chosen += id
        }
      fun row(id: String) =
        ActionModel(
          presentation(id),
          emptyList(),
          OwnerAccessRequirementsModel(),
          ActionBehaviourSpecificationModel.BackendOnly,
          false,
          false,
          false,
          id,
        )
      fun state(text: String, flags: Int) =
        PresentationModel(flags, text, null, null, emptyList(), false)
      tree.add(
        AsyncActionGroupExpandResponse(
          listOf(
            ActionIdAndPresentationModel("CallSaul", state("Repair IDE on File", repairFlags)),
            ActionIdAndPresentationModel("Reindex", state("Drop Indexes", 0x980)),
          ),
          listOf(
            GroupIdAndChildrenModel(
              "ProjectViewPopupMenu",
              listOf(
                ActionStubModel("", "CacheRecovery"),
                ActionStubModel("", "ExternalToolsGroup"),
                saveAll,
              ),
            ),
            GroupIdAndChildrenModel("CacheRecovery", listOf(row("CallSaul"), row("Reindex"))),
            GroupIdAndChildrenModel("ExternalToolsGroup", listOf(row("CallSaul"))),
          ),
          emptyList(),
        ),
      )
      return tree.entries("ProjectViewPopupMenu")
    }
    fun labels(entries: List<MenuEntry>) = entries.map {
      if (it is SubMenu) it.label else (it as MenuItem).label
    }

    val chosen = mutableListOf<String>()
    val shown = menu(0x983, chosen)
    assertEquals(listOf("Cache Recovery", "Save All"), labels(shown))
    val group = shown.first() as SubMenu
    assertTrue(group.enabled)
    assertEquals(listOf("Repair IDE on File"), labels(group.entries))
    (group.entries.single() as MenuItem).onClick()
    assertEquals(listOf("CallSaul"), chosen)
    assertEquals(listOf("Save All"), labels(menu(0x980)), "no row is visible")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/153
   *
   * A toggle that is on is checked.
   */
  @Test
  fun aToggleThatIsOnIsChecked() {
    assertEquals(listOf(true, null), items(selected = true).map { it.checked })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/153
   *
   * A toggle without its state is unchecked.
   */
  @Test
  fun aToggleWithoutItsStateIsUnchecked() {
    assertEquals(listOf(false, null), items(selected = null).map { it.checked })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/153
   *
   * A chosen item goes to the caller with its id.
   */
  @Test
  fun aChosenItemGoesToTheCallerWithItsId() {
    val chosen = mutableListOf<String>()
    items(selected = false, onItem = chosen::add).forEach { it.onClick() }
    assertEquals(listOf("EditorToggleUseSoftWraps", "SaveAll"), chosen)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/869
   *
   * Download File to Local Machine is grey only where Ideate can't save a file.
   */
  @Test
  fun aFileCanBeDownloadedWhereItCanBeSaved() {
    fun isEnabled(): Boolean {
      val id = "DownloadBackendFileToClient"
      val tree = MenuTree("Menu", ActionTimestampSetModel(emptyList()), { null }, {}) { _, _ -> }
      val download =
        ActionModel(
          presentation("Download File to Local Machine"),
          emptyList(),
          OwnerAccessRequirementsModel(),
          ActionBehaviourSpecificationModel.BackendOnly,
          false,
          false,
          false,
          id,
        )
      tree.add(
        AsyncActionGroupExpandResponse(
          listOf(ActionIdAndPresentationModel(id, download.presentation)),
          listOf(GroupIdAndChildrenModel("Menu", listOf(download))),
          emptyList(),
        ),
      )
      return tree.entries("Menu").filterIsInstance<MenuItem>().single().enabled
    }
    assertFalse(isEnabled())
    DownloadFolders.unfinished = File("unused")
    try {
      assertTrue(isEnabled())
    } finally {
      DownloadFolders.unfinished = null
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/166 Bug:
   * https://github.com/safeuq/ideate-editor/issues/167
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/269
   *
   * A menu the backend sent is published without asking for its group.
   */
  @Test
  fun aMenuTheBackendSentIsPublishedWithoutAskingForItsGroup() {
    // Never bound to a protocol: an expandGroup request would throw.
    val unboundModel =
      AsyncActionsModel::class
        .java
        .getDeclaredConstructor()
        .apply { isAccessible = true }
        .newInstance()
    val requests = mutableListOf<Any>()
    val published = mutableListOf<Pair<Int, List<MenuEntry>>>()
    val registered = mutableListOf<ActionRegistrationModel>()
    val menus =
      ActionMenus(
        Lifetime.Eternal,
        unboundModel,
        { request ->
          requests += request
          0L
        },
        { it() },
        { null },
        { registered += it },
        {},
        publish = { serial, entries -> published += serial to entries },
        applyPatch = {},
      )
    menus.showSent(
      7,
      "Vcs.Log.ContextMenu",
      "Vcs.Log.ContextMenu",
      ActionTimestampSetModel(emptyList()),
      AsyncActionGroupExpandResponse(
        listOf(ActionIdAndPresentationModel(saveAll.actionId, saveAll.presentation)),
        listOf(GroupIdAndChildrenModel("Vcs.Log.ContextMenu", listOf(saveAll))),
        emptyList(),
      ),
    )
    assertEquals(listOf(7), published.map { it.first })
    assertEquals(listOf("Save All"), published.single().second.map { (it as MenuItem).label })
    assertEquals(emptyList(), requests)
    // Its rows' ids are kept alive while the menu is open (issue 615).
    assertEquals<List<ActionRegistrationModel>>(listOf(saveAll), registered)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/252
   *
   * Menus show the active keymap file's shortcut.
   */
  @Test
  fun `menus show the active keymap file's shortcut`() {
    // Copy: Ctrl+C in $default, Meta+C in Mac OS X 10.5+, nothing sent for Emacs; the keymap files
    // decide, and Emacs.xml's first Copy shortcut is Ctrl+Insert.
    fun shortcut(keyCode: Int, modifiers: Int) =
      KeyboardShortcutModel(KeyStrokeModel('\uFFFF', keyCode, modifiers, false), null)
    val copy =
      ActionModel(
        presentation("Copy"),
        listOf(
          KeymapShortcutsModel("\$default", listOf(shortcut(0x43, 0x80))),
          KeymapShortcutsModel("Mac OS X 10.5+", listOf(shortcut(0x43, 0x100))),
        ),
        OwnerAccessRequirementsModel(),
        ActionBehaviourSpecificationModel.BackendOnly,
        false,
        false,
        false,
        "\$Copy",
      )
    try {
      KeymapManager.loadState("""<active_keymap name="Mac OS X 10.5+" />""")
      // Mac OS X 10.5+ is loaded only on a Mac.
      if (KeymapManager.activeKeymap.name == "Mac OS X 10.5+") {
        assertEquals(0x100, ActionMenus.keyStrokeOf(copy)?.modifiers)
      }
      KeymapManager.loadState("""<active_keymap name="${'$'}default" />""")
      assertEquals(0x80, ActionMenus.keyStrokeOf(copy)?.modifiers)
      KeymapManager.loadState("""<active_keymap name="Emacs" />""")
      assertEquals(0x9B, ActionMenus.keyStrokeOf(copy)?.keyCode)
      assertEquals(0x80, ActionMenus.keyStrokeOf(copy)?.modifiers)
    } finally {
      KeymapManager.loadState(null)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1093
   *
   * Run and Debug come as groups that can be chosen like an item, and showed no shortcut.
   */
  @Test
  fun aGroupChosenLikeAnItemShowsItsShortcut() {
    val tree =
      MenuTree("ProjectViewPopup", ActionTimestampSetModel(emptyList()), { null }, {}) { _, _ -> }
    val run =
      GroupModel(
        false,
        PresentationModel(0xcb3, "R_un 'First.main()'", null, null, emptyList(), false),
        emptyList(),
        OwnerAccessRequirementsModel(),
        ActionBehaviourSpecificationModel.BackendOnly,
        false,
        false,
        false,
        "RunClass",
      )
    tree.add(
      AsyncActionGroupExpandResponse(
        emptyList(),
        listOf(GroupIdAndChildrenModel("Menu", listOf(run))),
        emptyList(),
      ),
    )
    try {
      KeymapManager.loadState("""<active_keymap name="${'$'}default" />""")
      val item = tree.entries("Menu").single() as MenuItem
      assertEquals("Run 'First.main()'", item.label)
      assertEquals(ActionMenus.shortcutText("RunClass"), item.shortcut)
      // Ctrl+Shift+F10.
      assertEquals(0x79, item.keyStroke?.keyCode)
      assertEquals(0xC0, item.keyStroke?.modifiers)
    } finally {
      KeymapManager.loadState(null)
    }
  }
}
