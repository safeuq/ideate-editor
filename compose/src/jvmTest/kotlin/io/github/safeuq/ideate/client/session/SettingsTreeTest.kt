package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.ConfigurableGroupInfo
import com.jetbrains.codeWithMe.model.ConfigurableInfo
import com.jetbrains.rd.ide.model.RdProjectId
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Pending row 157 phase 2, step A: the page tree rules of ThinClientConfigurablesPatcher. */
class SettingsTreeTest {
  private fun page(id: String, parentId: String = "root", name: String = id, weight: Int = 0) =
    ConfigurableInfo(
      id,
      parentId,
      name,
      "",
      emptyList(),
      weight,
      false,
      RdProjectId("project"),
      "Wrapper",
    )

  private fun group(id: String, parentId: String? = "null", name: String = id, weight: Int = 0) =
    ConfigurableGroupInfo(id, parentId ?: "null", weight, name, "")

  private fun build(
    infos: List<ConfigurableInfo>,
    groups: List<ConfigurableGroupInfo> = emptyList(),
    emptyParents: List<EmptyParent> = emptyList(),
  ) = SettingsTree.build(infos, groups, emptySet(), emptyParents)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Each list keeps or leaves out its page.
   */
  @Test
  fun eachListKeepsOrLeavesOutItsPage() {
    val result =
      build(
        listOf(
          page("preferences.keymap"), // client-only
          page("preferences.general"), // host-only
          page("CodeWithMe"), // dropped
          page("editor.preferences.smartKeys"), // client-to-host children
          page("some.plain.page"),
        ),
      )
    assertEquals(
      setOf("preferences.general", "editor.preferences.smartKeys", "some.plain.page"),
      result.roots.map { it.id }.toSet(),
    )
    assertEquals(listOf("preferences.keymap", "CodeWithMe"), result.leftOut)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * The backend's Keymap page is replaced by Ideate's own, between its neighbours by weight.
   */
  @Test
  fun ideatesKeymapPageTakesTheBackendsPlace() {
    val result =
      SettingsTree.build(
        listOf(page("preferences.keymap"), page("a", weight = 70), page("b", weight = 60)),
        emptyList(),
        emptySet(),
        emptyList(),
        SettingsTree.CLIENT_PAGES,
      )
    // Without their groups from the backend, Ideate's other pages are at the root too.
    assertEquals(
      listOf(
        SettingsTree.NOTIFICATIONS,
        "trusted.domains.settings",
        "a",
        "preferences.keymap",
        "b",
        SettingsTree.EDITOR_TABS,
      ),
      result.roots.map { it.id },
    )
    assertEquals(listOf(true, true, false, true, false, true), result.roots.map { it.isClientPage })
    assertEquals(listOf("preferences.keymap"), result.leftOut)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/504
   *
   * Ideate's Trusted Domains page is under the backend's Tools group, by weight.
   */
  @Test
  fun trustedDomainsIsUnderTools() {
    val result =
      SettingsTree.build(
        listOf(page("a", "tools", weight = 120), page("b", "tools", weight = 100)),
        listOf(group("tools")),
        emptySet(),
        emptyList(),
        SettingsTree.CLIENT_PAGES,
      )
    assertEquals(
      listOf("a", "trusted.domains.settings", "b"),
      SettingsTree.find(result.roots, "tools")?.children?.map { it.id },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/853
   *
   * Ideate's Editor Tabs page is under General, which has no page of its own.
   */
  @Test
  fun editorTabsIsUnderGeneral() {
    val result =
      SettingsTree.build(
        listOf(page("a", "preferences.editor"), page(SettingsTree.EDITOR_TABS, "editor")),
        listOf(group("editor")),
        emptySet(),
        SettingsTree.CLIENT_PARENTS_WITHOUT_BODY,
        SettingsTree.CLIENT_PAGES,
      )
    assertEquals(
      setOf("a", SettingsTree.EDITOR_TABS),
      SettingsTree.find(result.roots, "preferences.editor")?.children?.map { it.id }?.toSet(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/673
   *
   * Ideate's Notifications page, the way back from "Don't Show Again", takes the place of the
   * backend's page with the same id.
   */
  @Test
  fun notificationsIsUnderAppearanceOnce() {
    val result =
      SettingsTree.build(
        listOf(page(SettingsTree.NOTIFICATIONS, "appearance", name = "The backend's")),
        listOf(group("appearance")),
        emptySet(),
        emptyList(),
        SettingsTree.CLIENT_PAGES,
      )
    val page = SettingsTree.find(result.roots, SettingsTree.NOTIFICATIONS)
    assertEquals("Notifications" to true, page?.displayName to page?.isClientPage)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Weight descending then natural case insensitive name.
   */
  @Test
  fun weightDescendingThenNaturalCaseInsensitiveName() {
    val result =
      build(
        listOf(
          page("a", name = "Item 10"),
          page("b", name = "item 2"),
          page("c", name = "Zeta", weight = 5),
          page("d", name = "Item 3"),
        ),
      )
    assertEquals(listOf("Zeta", "item 2", "Item 3", "Item 10"), result.roots.map { it.displayName })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Single entry group is replaced and empty group dropped.
   */
  @Test
  fun singleEntryGroupIsReplacedAndEmptyGroupDropped() {
    val result =
      build(
        listOf(page("only", parentId = "single", weight = 0)),
        listOf(group("single", weight = 15), group("empty", weight = 99)),
      )
    assertEquals(
      listOf(SettingsNode("only", "only", 15, isGroup = false, hasPage = true)),
      result.roots,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Left out parent takes its children.
   */
  @Test
  fun leftOutParentTakesItsChildren() {
    val result =
      build(
        listOf(
          page("preferences.editor"),
          page("child", parentId = "preferences.editor"),
          page("grandchild", parentId = "child"),
        ),
      )
    assertEquals(emptyList(), result.roots)
    assertEquals(listOf("preferences.editor", "child", "grandchild"), result.leftOut)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Empty parent keeps its children.
   */
  @Test
  fun emptyParentKeepsItsChildren() {
    val result =
      build(
        listOf(page("preferences.editor"), page("child", parentId = "preferences.editor")),
        emptyParents = listOf(EmptyParent("preferences.editor", "General", 190, "root")),
      )
    assertEquals(listOf("preferences.editor"), result.leftOut)
  }

  private fun realTree(emptyParents: List<EmptyParent>): Pair<SettingsTreeResult, Int> {
    val file = File("../docs/plans/settings-host-pages.tsv")
    check(file.isFile) { "Missing ${file.absolutePath} (the page list from phase 0)" }
    val rows = file.readLines().drop(1).filter { it.isNotBlank() }.map { it.split('\t') }
    val (groupRows, pageRows) = rows.partition { it[0].startsWith("GROUP ") }
    val infos = pageRows.map { row -> page(row[0], row[1], row[2], row[3].toInt()) }
    val groups = groupRows.map { row ->
      group(row[0].removePrefix("GROUP "), row[1], row[2], row[3].toInt())
    }
    assertEquals(271, infos.size)
    assertEquals(9, groups.size)
    return SettingsTree.build(infos, groups, emptySet(), emptyParents) to infos.size
  }

  private fun count(nodes: List<SettingsNode>): Int = nodes.sumOf {
    (if (it.hasPage) 1 else 0) + count(it.children)
  }

  private fun topRows(result: SettingsTreeResult) =
    result.roots.map { "${it.displayName}/${it.isGroup}/${it.children.size}" }

  private val topRowsExpected =
    listOf(
      "Appearance & Behavior/true/7",
      // The brief said 17: that counts Natural Languages twice (group `proofread` and page
      // `proofread`).
      "Editor/true/16",
      "Plugins/false/0",
      "Version Control/false/11",
      "Build, Execution, Deployment/true/11",
      "Languages & Frameworks/true/20",
      "Skills/false/0",
      "Tools/true/21",
      "Backup and Sync/false/0",
      "Advanced Settings/false/0",
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * The user's choice (c): General and Color Scheme stay as nodes without a body.
   */
  @Test
  fun realPageList() {
    val (result, total) = realTree(SettingsTree.CLIENT_PARENTS_WITHOUT_BODY)
    assertEquals(248, count(result.roots))
    assertEquals(23, result.leftOut.size)
    assertEquals(total, count(result.roots) + result.leftOut.size)
    assertEquals(
      topRowsExpected.map { if (it.startsWith("Editor/")) "Editor/true/18" else it },
      topRows(result),
    )
    val editor = result.roots.single { it.displayName == "Editor" }
    val general = editor.children.single { it.id == "preferences.editor" }
    assertEquals(
      SettingsNode("preferences.editor", "General", 190, false, false),
      general.copy(children = emptyList()),
    )
    assertEquals(10, general.children.size)
    val colors = editor.children.single { it.id == "reference.settingsdialog.IDE.editor.colors" }
    assertEquals(3, colors.children.size)
    assertEquals(15, result.roots.single { it.displayName == "Skills" }.weight)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Without the parents (the briefed numbers): their 20 pages go with them.
   */
  @Test
  fun realPageListWithoutEmptyParents() {
    val (result, total) = realTree(emptyList())
    assertEquals(228, count(result.roots))
    assertEquals(43, result.leftOut.size)
    assertEquals(total, count(result.roots) + result.leftOut.size)
    assertEquals(topRowsExpected, topRows(result))
    assertEquals(15, result.roots.single { it.displayName == "Skills" }.weight)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * `proofread` is both a group and a page (Natural Languages): one node, children once.
   */
  @Test
  fun pageWithAGroupsIdIsOneNode() {
    val result =
      build(
        listOf(
          page("proofread", "editor", "Natural Languages"),
          page("spelling", "proofread"),
          page("other", "editor"),
        ),
        listOf(group("editor"), group("proofread", "editor")),
      )
    val editor = result.roots.single()
    assertEquals(
      listOf("Natural Languages/1", "other/0"),
      editor.children.map { "${it.displayName}/${it.children.size}" },
    )
  }
}

class PageCacheTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Seventh page releases the first.
   */
  @Test
  fun seventhPageReleasesTheFirst() {
    val released = mutableListOf<String>()
    val cache = PageCache { released += it }
    (1..7).forEach { cache.shown("p$it") }
    assertEquals(listOf("p1"), released)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Showing again moves it first.
   */
  @Test
  fun showingAgainMovesItFirst() {
    val released = mutableListOf<String>()
    val cache = PageCache { released += it }
    (1..6).forEach { cache.shown("p$it") }
    cache.shown("p1")
    cache.shown("p7")
    assertEquals(listOf("p2"), released)
  }
}
