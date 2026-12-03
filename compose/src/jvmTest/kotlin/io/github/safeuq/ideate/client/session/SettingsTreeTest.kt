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

  /** The user's choice (c): General and Color Scheme stay as nodes without a body. */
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

  /** Without the parents (the briefed numbers): their 20 pages go with them. */
  @Test
  fun realPageListWithoutEmptyParents() {
    val (result, total) = realTree(emptyList())
    assertEquals(228, count(result.roots))
    assertEquals(43, result.leftOut.size)
    assertEquals(total, count(result.roots) + result.leftOut.size)
    assertEquals(topRowsExpected, topRows(result))
    assertEquals(15, result.roots.single { it.displayName == "Skills" }.weight)
  }

  /** `proofread` is both a group and a page (Natural Languages): one node, children once. */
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
  @Test
  fun seventhPageReleasesTheFirst() {
    val released = mutableListOf<String>()
    val cache = PageCache { released += it }
    (1..7).forEach { cache.shown("p$it") }
    assertEquals(listOf("p1"), released)
  }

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
