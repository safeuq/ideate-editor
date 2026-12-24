package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.testing.MemoryText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Row 157 step B: the Settings window's search filter, first page and stored file. */
class SettingsWindowRulesTest {
  private fun node(id: String, name: String = id, vararg children: SettingsNode) =
    SettingsNode(
      id,
      name,
      0,
      isGroup = children.isNotEmpty(),
      hasPage = children.isEmpty(),
      children.toList(),
    )

  private val tree =
    listOf(
      node(
        "appearance",
        "Appearance & Behavior",
        node("preferences.general", "System Settings"),
        node("preferences.lookFeel", "Appearance"),
      ),
      node(
        "editor",
        "Editor",
        node("preferences.editor", "General", node("editor.preferences.folding", "Code Folding")),
        node("editor.preferences.import", "Auto Import"),
      ),
      node("preferences.pluginManager", "Plugins"),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * The filter keeps matches and their parents only.
   */
  @Test
  fun theFilterKeepsMatchesAndTheirParentsOnly() {
    val shown = SettingsTree.filter(tree, "FOLD")
    assertEquals(listOf("editor"), shown.map { it.id })
    assertEquals(listOf("preferences.editor"), shown.single().children.map { it.id })
    assertEquals(
      listOf("editor.preferences.folding"),
      shown.single().children.single().children.map { it.id },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/597
   *
   * A page with the text in an option stays, one with it in its name keeps its children. The page
   * selected is the shown one when it fits, else one with the name, else one with an option.
   */
  @Test
  fun theFilterFindsOptionsOnPages() {
    val folding = setOf("editor.preferences.folding")
    val shown = SettingsTree.filter(tree, "imports", folding)
    assertEquals(folding.toList(), shown.single().children.single().children.map { it.id })
    assertEquals(tree.filter { it.id == "editor" }, SettingsTree.filter(tree, "editor"))
    fun page(query: String, current: String?) = SettingsTree.pageFor(tree, query, folding, current)
    assertEquals("editor.preferences.folding", page("imports", "preferences.pluginManager"))
    assertEquals("editor.preferences.import", page("import", "preferences.pluginManager"))
    assertEquals("editor.preferences.folding", page("import", "editor.preferences.folding"))
    assertEquals("preferences.pluginManager", page(" ", "preferences.pluginManager"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/671
   *
   * Up and Down go from row to row as the tree shows them: into open nodes only.
   */
  @Test
  fun theNextRowFollowsTheShownTree() {
    fun next(current: String?, step: Int, expanded: Set<String>?) =
      SettingsTree.neighbor(tree, expanded, current, step)
    assertEquals("editor", next("appearance", 1, emptySet()))
    assertEquals("preferences.general", next("appearance", 1, setOf("appearance")))
    assertEquals("editor.preferences.import", next("preferences.pluginManager", -1, null))
    assertEquals("appearance", next("not shown", 1, null))
    assertEquals(null, next("appearance", -1, null))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * A blank filter keeps everything and a name match keeps the row.
   */
  @Test
  fun aBlankFilterKeepsEverythingAndANameMatchKeepsTheRow() {
    assertEquals(tree, SettingsTree.filter(tree, "  "))
    assertEquals(
      listOf("preferences.pluginManager"),
      SettingsTree.filter(tree, "plug").map { it.id },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * The first page is the stored one then look feel then the first entry.
   */
  @Test
  fun theFirstPageIsTheStoredOneThenLookFeelThenTheFirstEntry() {
    assertEquals(
      "editor.preferences.import",
      SettingsTree.firstPage(tree, "editor.preferences.import")?.id,
    )
    // Not stored: preferences.lookFeel. Stored but no longer in the tree: the first entry, as
    // SettingsEditor looks for lookFeel only when nothing is stored.
    assertEquals("preferences.lookFeel", SettingsTree.firstPage(tree, null)?.id)
    assertEquals("appearance", SettingsTree.firstPage(tree, "gone")?.id)
    val withoutLookFeel = tree.drop(1)
    assertEquals("editor", SettingsTree.firstPage(withoutLookFeel, null)?.id)
    assertNull(SettingsTree.firstPage(emptyList(), null))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * The path runs from the root.
   */
  @Test
  fun thePathRunsFromTheRoot() {
    assertEquals(
      listOf("Editor", "General", "Code Folding"),
      SettingsTree.path(tree, "editor.preferences.folding").map { it.displayName },
    )
  }

  @AfterTest
  fun forgetStorage() {
    SettingsDialogState.storage = null
    SettingsDialogState.loadState(null)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * The stored file uses IntelliJ's keys.
   */
  @Test
  fun theStoredFileUsesIntelliJsKeys() {
    val stored = MemoryText()
    SettingsDialogState.storage = stored
    SettingsDialogState.loadState(null)
    assertNull(SettingsDialogState.selectedConfigurable)
    assertEquals(0.2f, SettingsDialogState.splitterProportion)
    SettingsDialogState.selectedConfigurable("preferences.general")
    SettingsDialogState.splitterProportion(0.25f)
    assertEquals(
      """{"settings.editor.selected.configurable":"preferences.general","settings.editor.splitter.proportion":0.25}""",
      stored.text,
    )
    SettingsDialogState.loadState(null)
    SettingsDialogState.loadState(stored.text)
    assertEquals("preferences.general", SettingsDialogState.selectedConfigurable)
    assertEquals(0.25f, SettingsDialogState.splitterProportion)
  }
}
