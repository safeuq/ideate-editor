package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What the Editor Tabs page's options do to the tabs (docs/plans/editor-tabs.md).
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/853
 */
class EditorTabsOptionsTest {
  private fun state(vararg paths: String, options: EditorTabsOptions) =
    SessionState(
        editors = paths.map { EditorFile(it, "", emptyList(), emptyList()) },
        selectedEditor = paths.last(),
        splitters = EditorsSplitters(options = options),
      )
      .settled()

  private val SessionState.tabs
    get() = splitters.currentWindow.tabs

  @Test
  fun theUsersChoiceThenTheFileThenTheDefault() {
    assertEquals(EditorTabsOptions(), EditorTabsOptions.of(emptyMap(), emptyMap()))
    val inFile =
      mapOf(
        "HIDE_KNOWN_EXTENSION_IN_TABS" to "true",
        "SHOW_CLOSE_BUTTON" to "true",
        "CLOSE_TAB_BUTTON_ON_THE_RIGHT" to "false",
        "ACTIVATE_RIGHT_EDITOR_ON_CLOSE" to "true",
        "EDITOR_TAB_LIMIT" to "5",
        "SHOW_FILE_ICONS_IN_TABS" to "nonsense",
      )
    val fromFile = EditorTabsOptions.of(emptyMap(), inFile)
    assertEquals(
      EditorTabsOptions(
        showsExtension = false,
        closeButton = CloseButtonPosition.LEFT,
        afterClosing = TabAfterClosing.RIGHT,
        limit = 5,
      ),
      fromFile,
    )
    val chosen = fromFile.copy(limit = 7, closeButton = CloseButtonPosition.NONE)
    val kept = chosen.changedSince(fromFile)
    assertEquals(2, kept.size, "only what was changed")
    assertEquals(chosen, EditorTabsOptions.of(kept, inFile))
    assertEquals(
      TabAfterClosing.LEFT,
      EditorTabsOptions.of(kept, inFile - "ACTIVATE_RIGHT_EDITOR_ON_CLOSE").afterClosing,
      "the rest follows the file",
    )
    val none = EditorTabsOptions.of(emptyMap(), mapOf("SHOW_CLOSE_BUTTON" to "false"))
    assertEquals(CloseButtonPosition.NONE, none.closeButton)
  }

  @Test
  fun sortingKeepsTheUsersOwnOrder() {
    val sorted = EditorTabsOptions(sortsAlphabetically = true)
    val state = state("/p/B10.kt", "/p/c.kt", "/p/B2.kt", options = sorted)
    assertEquals(listOf("/p/B2.kt", "/p/B10.kt", "/p/c.kt"), state.tabs)
    val pinned =
      state.copy(splitters = state.splitters.withPin(state.splitters.currentId, "/p/c.kt", true))
    assertEquals(listOf("/p/c.kt", "/p/B2.kt", "/p/B10.kt"), pinned.settled().tabs)
    val off = state.copy(splitters = state.splitters.copy(options = EditorTabsOptions())).settled()
    assertEquals(listOf("/p/B10.kt", "/p/c.kt", "/p/B2.kt"), off.tabs)
    assertEquals(off.splitters.currentWindow.paths, off.tabs)
  }

  @Test
  fun aNewTabGoesToTheEnd() {
    fun tabs(atTheEnd: Boolean) =
      EditorsSplitters(options = EditorTabsOptions(opensAtTheEnd = atTheEnd))
        .open("one")
        .open("two")
        .open("one")
        .open("three")
        .currentWindow
        .paths
    assertEquals(listOf("one", "three", "two"), tabs(atTheEnd = false))
    assertEquals(listOf("one", "two", "three"), tabs(atTheEnd = true))
  }

  @Test
  fun theTabAfterClosing() {
    fun selected(rule: TabAfterClosing, closed: String, vararg used: String) =
      EditorsSplitters(
          options = EditorTabsOptions(afterClosing = rule),
          lastUsed = used.toList(),
        )
        .open("one")
        .open("two")
        .open("three")
        .open(closed)
        .let { it.closeTab(it.currentId, closed) }
        .currentWindow
        .selected
    assertEquals("one", selected(TabAfterClosing.LEFT, "two"))
    assertEquals("three", selected(TabAfterClosing.RIGHT, "two"))
    assertEquals("two", selected(TabAfterClosing.RIGHT, "three"), "the last one has none")
    assertEquals("three", selected(TabAfterClosing.LAST_USED, "one", "two", "three", "one"))
    assertEquals("one", selected(TabAfterClosing.LAST_USED, "two"), "none is known")
  }

  @Test
  fun titlesWithoutFolderOrExtension() {
    fun titles(options: EditorTabsOptions) =
      state("/p/a/X.kt", "/p/b/X.kt", "/p/.gitignore", options = options)
        .tabTitles()
        .values
        .toList()
    assertEquals(listOf("a/X.kt", "b/X.kt", ".gitignore"), titles(EditorTabsOptions()))
    assertEquals(
      listOf("X", "X", ".gitignore"),
      titles(EditorTabsOptions(showsDirectory = false, showsExtension = false)),
    )
    assertEquals(
      listOf("a/X", "b/X", ".gitignore"),
      titles(EditorTabsOptions(showsExtension = false)),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1019
   *
   * IntelliJ's tabs at the left (2) or right (4) are at the top in Ideate, and the choice of
   * another option doesn't keep "Top" in their place; only the user's own choice does.
   */
  @Test
  fun tabsAtTheLeftStayThatForIntelliJ() {
    for (number in listOf("2", "4")) {
      val inFile = mapOf("EDITOR_TAB_PLACEMENT" to number)
      val shown = EditorTabsOptions.of(emptyMap(), inFile)
      assertEquals(TabPlacement.TOP, shown.placement)
      assertEquals(setOf("HIDE_TABS_IF_NEED"), shown.copy(squeezes = true).changedSince(shown).keys)
      val none = shown.copy(placement = TabPlacement.NONE).changedSince(shown)
      assertEquals(mapOf("EDITOR_TAB_PLACEMENT" to "0"), none)
      assertEquals(TabPlacement.NONE, EditorTabsOptions.of(none, inFile).placement)
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1019 */
  @Test
  fun tabsAtTheBottomAreIntelliJsThree() {
    val inFile = mapOf("EDITOR_TAB_PLACEMENT" to "3")
    val shown = EditorTabsOptions.of(emptyMap(), inFile)
    assertEquals(TabPlacement.BOTTOM, shown.placement)
    assertEquals(inFile, shown.changedSince(EditorTabsOptions()))
  }
}
