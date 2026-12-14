package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.SubMenu
import kotlin.test.Test
import kotlin.test.assertEquals

/** Row 157 step D: File's Settings… and the groups of a `ShowSettingsRequest`. */
class SettingsMenuAndGroupsTest {
  private val file =
    SubMenu(
      "File",
      listOf(
        MenuItem("Open…", id = "OpenFile"),
        MenuItem("Project Structure…", id = "ShowProjectStructureSettings"),
      ),
      id = "FileMenu",
    )

  private fun labels(menu: SubMenu, isMac: Boolean) =
    ClientSession.withSettings(menu, menu.entries, isMac) {}.map { (it as MenuItem).label }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Settings goes right before project structure off the Mac.
   */
  @Test
  fun settingsGoesRightBeforeProjectStructureOffTheMac() =
    assertEquals(listOf("Open…", "Settings…", "Project Structure…"), labels(file, isMac = false))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * The Mac menu has no settings item.
   */
  @Test
  fun theMacMenuHasNoSettingsItem() =
    assertEquals(listOf("Open…", "Project Structure…"), labels(file, isMac = true))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * No project structure no settings.
   */
  @Test
  fun noProjectStructureNoSettings() {
    val menu = file.copy(entries = file.entries.take(1))
    assertEquals(listOf("Open…"), labels(menu, isMac = false))
  }

  private fun page(name: String) = SettingsNode(name, name, 0, isGroup = false, hasPage = true)

  private fun sampleTree() =
    listOf(
      SettingsNode(
        "appearance",
        "Appearance & Behavior",
        0,
        isGroup = true,
        hasPage = false,
        children = listOf(page("System Settings")),
      ),
      SettingsNode(
        "editor",
        "Editor",
        0,
        isGroup = true,
        hasPage = false,
        children = listOf(page("General"), page("Font")),
      ),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Root group is the whole tree.
   */
  @Test
  fun rootGroupIsTheWholeTree() {
    val roots = sampleTree()
    assertEquals(roots, SettingsTree.forGroups(roots, listOf("ROOT GROUP")))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * A named group gives its pages.
   */
  @Test
  fun aNamedGroupGivesItsPages() {
    val roots = sampleTree()
    assertEquals(
      listOf("General", "Font"),
      SettingsTree.forGroups(roots, listOf("Editor")).map { it.displayName },
    )
    assertEquals(emptyList(), SettingsTree.forGroups(roots, listOf("Nothing")))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * ShowSettingsRemoteTopicListener.findGroups keeps nested matches too, root first.
   */
  @Test
  fun aMatchInsideAMatchIsKeptToo() {
    val codeEditing =
      SettingsNode(
        "code.editing",
        "Code Editing",
        0,
        isGroup = true,
        hasPage = false,
        children = listOf(page("Folding")),
      )
    val roots =
      listOf(
        SettingsNode(
          "editor",
          "Editor",
          0,
          isGroup = true,
          hasPage = false,
          children = listOf(page("General"), codeEditing),
        ),
      )
    assertEquals(
      listOf("General", "Code Editing", "Folding"),
      SettingsTree.forGroups(roots, listOf("Editor", "Code Editing")).map { it.displayName },
    )
    assertEquals(
      listOf("Editor", "Folding"),
      SettingsTree.forGroups(roots, listOf("ROOT GROUP", "Code Editing")).map { it.displayName },
    )
  }
}
