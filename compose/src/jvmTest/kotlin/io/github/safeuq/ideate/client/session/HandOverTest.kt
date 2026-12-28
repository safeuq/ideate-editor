package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.session.terminal.TerminalScreen
import io.github.safeuq.ideate.client.session.terminal.TerminalTabState
import io.github.safeuq.ideate.client.ui.MenuSeparator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HandOverTest {
  private fun editor(path: String, editable: Boolean, text: String = "") =
    EditorFile(path, text, emptyList(), emptyList(), editable = editable)

  private val previous =
    SessionState(
      project = ProjectState(projectName = "demo"),
      breadcrumbs = listOf(Crumb(1, "demo", null, false, true)),
      editors = listOf(editor("/a", true, "old")),
      lookup = null,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/86
   *
   * An empty new session keeps showing the previous panels and read-only editors.
   */
  @Test
  fun emptyNewSessionShowsPreviousPanelsAndReadOnlyEditors() {
    val result = handOver(previous, SessionState(), emptySet())
    assertEquals("demo", result.shown.project.projectName)
    assertEquals(previous.breadcrumbs, result.shown.breadcrumbs)
    assertEquals(listOf(editor("/a", false, "old")), result.shown.editors)
    assertFalse(result.done)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/86
   *
   * A field switches on the first new value and never falls back to the old one.
   */
  @Test
  fun fieldSwitchesOnFirstValueAndNeverFallsBack() {
    val first =
      handOver(previous, SessionState(project = ProjectState(projectName = "new")), emptySet())
    assertEquals("new", first.shown.project.projectName)
    val later =
      handOver(previous, SessionState(project = ProjectState(projectName = null)), first.switched)
    assertNull(later.shown.project.projectName)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/86
   *
   * An editor stays read-only until the new session sends an editable one.
   */
  @Test
  fun editorStaysReadOnlyUntilNewOneIsEditable() {
    val loading =
      handOver(previous, SessionState(editors = listOf(editor("/a", false, "new"))), emptySet())
    assertEquals(editor("/a", false, "old"), loading.shown.editors.single())
    val ready =
      handOver(previous, SessionState(editors = listOf(editor("/a", true, "new"))), emptySet())
    assertEquals(editor("/a", true, "new"), ready.shown.editors.single())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/810
   *
   * The Project window's views stay until the new session has some, but its options and menu rows
   * come from the new session at once: the old one's rows would run on a closed connection.
   */
  @Test
  fun theProjectWindowsOptionsComeFromTheNewSession() {
    val option = ProjectViewOption("ProjectPane", null, "Project", null)
    val old =
      SessionState(
        projectViews =
          ProjectViews(listOf(option), option, projectViewGroups = listOf(MenuSeparator)),
      )
    val new = SessionState(projectViews = ProjectViews(projectRowsDrag = true))
    val shown = handOver(old, new, emptySet()).shown.projectViews
    assertEquals(ProjectViews(listOf(option), option, projectRowsDrag = true), shown)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/810
   *
   * The Debug window's tabs and consoles stay until the new session has some, but the program's
   * line and the Evaluate field come from the new session: the old field's editor is gone.
   */
  @Test
  fun theDebugFieldsOutsideTheTabsComeFromTheNewSession() {
    val tabs = listOf(DebugTab("1", "Main"))
    val console = mapOf(7 to LuxDialog(7, false, false, false, "", 100, 100))
    val old =
      SessionState(
        debug = DebugState(tabs, "1", debugConsoles = console, evaluateEditor = "old"),
      )
    val point = ExecutionPoint("/A.java", 3, true)
    val new = SessionState(debug = DebugState(executionPoint = point))
    assertEquals(
      DebugState(tabs, "1", debugConsoles = console, executionPoint = point),
      handOver(old, new, emptySet()).shown.debug,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/86
   *
   * New editors are appended, and transient things come from the current session.
   */
  @Test
  fun newEditorsAreAppendedAndTransientThingsComeFromCurrent() {
    val current =
      SessionState(
        editors = listOf(editor("/b", true)),
        connectionState = ConnectionState(failure = "boom", connectionLost = "x"),
        lookup = null,
      )
    val result = handOver(previous, current, emptySet())
    assertEquals(listOf("/a", "/b"), result.shown.editors.map { it.path })
    assertEquals("boom", result.shown.connectionState.failure)
    assertEquals("x", result.shown.connectionState.connectionLost)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/86
   *
   * Done only when every field and editor has switched.
   */
  @Test
  fun doneOnlyWhenEveryFieldAndEditorHasSwitched() {
    val allSwitched = handOverFieldNames
    assertTrue(handOver(SessionState(), SessionState(), allSwitched).done)
    assertFalse(handOver(SessionState(), SessionState(), allSwitched - "tree").done)
    assertFalse(handOver(previous, SessionState(), allSwitched).done)
    val editorsReady = SessionState(editors = listOf(editor("/a", true)))
    assertTrue(handOver(previous, editorsReady, allSwitched).done)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * The split stays on the screen while the new session connects, and while it waits for the files'
   * text; both windows keep their tab.
   */
  @Test
  fun aSplitStaysOnTheScreenDuringAReconnect() {
    val windows =
      SplitTree.Split(
        stacked = false,
        SplitTree.Part(EditorWindow(0, listOf("/a"), "/a")),
        SplitTree.Part(EditorWindow(1, listOf("/a"), "/a")),
        0.5f,
      )
    val split = EditorsSplitters.of(windows, currentId = 1).copy(lastUsed = listOf("/a"))
    val old = previous.copy(splitters = split, selectedEditor = "/a")
    val connecting = handOver(old, SessionState(), emptySet())
    assertEquals(split, connecting.shown.splitters)

    val opening = SessionState(splitters = split, awaited = setOf("/a"))
    val waiting = handOver(old, opening, connecting.switched)
    assertEquals(split, waiting.shown.splitters)
    assertEquals(listOf(editor("/a", false, "old")), waiting.shown.editors)
  }

  private fun node(id: Int, parentId: Int?, path: String) =
    TreeNode(id, parentId, emptyList(), emptyList(), true, true, path, id)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/86
   *
   * The Project tree switches only once it shows every old row, folders reopened by path.
   */
  @Test
  fun treeSwitchesOnlyOnceItShowsEveryOldRow() {
    // Old session: /p open, showing /p/src. The new session's ids differ.
    val old = ProjectTree(mapOf(1 to node(1, null, "/p"), 2 to node(2, 1, "/p/src")), setOf(1))
    val withOld = previous.copy(tree = old)
    val rootOnly = ProjectTree(mapOf(7 to node(7, null, "/p")))
    assertEquals(old, handOver(withOld, SessionState(tree = rootOnly), emptySet()).shown.tree)
    val reopened = ProjectTree(rootOnly.nodes + (8 to node(8, 7, "/p/src")), setOf(7))
    assertEquals(reopened, handOver(withOld, SessionState(tree = reopened), emptySet()).shown.tree)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/92
   *
   * A settled handover shows new values for panels the old session never sent and drops gone
   * editors.
   */
  @Test
  fun settledShowsNewValuesForPanelsItNeverSentAndDropsGoneEditors() {
    // The new session has no breadcrumbs and not the file /a any more, and it says it has loaded.
    val current = SessionState(editors = listOf(editor("/b", true)))
    assertEquals(previous.breadcrumbs, handOver(previous, current, emptySet()).shown.breadcrumbs)
    val result = handOver(previous, current, emptySet(), settled = true)
    assertEquals(emptyList(), result.shown.breadcrumbs)
    assertEquals(listOf("/b"), result.shown.editors.map { it.path })
    assertFalse(result.done)
    assertTrue(handOver(previous, current, emptySet(), settled = true, forced = true).done)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/92
   *
   * A settled handover still waits for the project name, until forced.
   */
  @Test
  fun settledStillWaitsForTheProjectNameUntilForced() {
    val current = SessionState()
    assertEquals(
      "demo",
      handOver(previous, current, emptySet(), settled = true).shown.project.projectName,
    )
    assertNull(
      handOver(previous, current, emptySet(), settled = true, forced = true)
        .shown
        .project
        .projectName,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/92
   *
   * A settled handover still waits for an editor that is loading.
   */
  @Test
  fun settledStillWaitsForAnEditorThatIsLoading() {
    val current = SessionState(editors = listOf(editor("/a", false, "new")))
    val result = handOver(previous, current, emptySet(), settled = true)
    assertEquals(editor("/a", false, "old"), result.shown.editors.single())
    assertFalse(result.done)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/92
   *
   * An editor waits for its highlights too.
   */
  @Test
  fun editorWaitsForItsHighlightsToo() {
    val colors = listOf(Highlight(1, 0, 3, 0, TextStyle(foreground = 1)))
    val colored =
      previous.copy(editors = listOf(editor("/a", true, "old").copy(highlights = colors)))
    val plain = SessionState(editors = listOf(editor("/a", true, "new")))
    assertEquals("old", handOver(colored, plain, emptySet()).shown.editors.single().text)
    val withColors =
      SessionState(editors = listOf(editor("/a", true, "new").copy(highlights = colors)))
    assertEquals("new", handOver(colored, withColors, emptySet()).shown.editors.single().text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * After a reconnect the restored terminals show at once, though blank: they start when they are
   * selected. Before, the old session's dead ones stayed instead. A restored terminal in the editor
   * doesn't empty the Terminal window.
   */
  @Test
  fun restoredTerminalsReplaceTheOldOnes() {
    fun tab(id: String, restored: Boolean, inEditor: Boolean = false) =
      TerminalTabState(id, id, TerminalScreen.EMPTY, restored = restored, inEditor = inEditor)
    val old = previous.copy(terminals = listOf(tab("old", restored = false)))
    fun shown(vararg tabs: TerminalTabState) =
      handOver(old, SessionState(terminals = tabs.toList()), emptySet()).shown.terminals.map {
        it.id
      }
    assertEquals(listOf("old"), shown(tab("waiting", restored = false)))
    assertEquals(listOf("old"), shown(tab("editor", restored = true, inEditor = true)))
    assertEquals(listOf("new"), shown(tab("new", restored = true)))
  }
}
