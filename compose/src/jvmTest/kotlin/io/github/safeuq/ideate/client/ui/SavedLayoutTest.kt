package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.JetBrainsWorkspace
import io.github.safeuq.ideate.client.session.SavedLayout
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The screen's [savedLayout] as [JetBrainsWorkspace.saveLayout] writes it and reads it back. */
class SavedLayoutTest {
  private val projectId = "23888a6f-a97e-4246-b9a9-20a835ed6667:3MptQEsYzELrAACqloXr9RVId40"
  private val commit = ToolWindow("Commit", "Commit", null, Place.LEFT_TOP)

  private fun buttons(vararg windows: ToolWindow) =
    ToolWindowButtons(windows.groupBy { it.place }, emptyList())

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/171 Bug:
   * https://github.com/safeuq/ideate-editor/issues/172
   *
   * A window opened then closed is saved closed.
   */
  @Test
  fun aWindowOpenedThenClosedIsSavedClosed() {
    val workspace = JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile())
    val windows = ToolWindowState()
    // Commit is listed by the backend only now, after the save effect started.
    val listed = buttons(ToolWindow.PROJECT, commit)
    windows.open(commit)
    workspace.saveLayout(projectId, savedLayout(windows, PaneWeights(), listed))
    assertTrue("Commit" in workspace.readLayout(projectId)!!.visible)
    windows.close(commit)
    workspace.saveLayout(projectId, savedLayout(windows, PaneWeights(), listed))
    assertFalse("Commit" in workspace.readLayout(projectId)!!.visible)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/266
   *
   * Row 47, Move To: a window the file already lists gets its new side and half written.
   */
  @Test
  fun aMovedWindowIsSavedAtItsNewPlace() {
    val workspace = JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile())
    val windows = ToolWindowState()
    windows.open(commit)
    workspace.saveLayout(projectId, savedLayout(windows, PaneWeights(), buttons(commit)))
    windows.close(commit)
    val moved = ToolWindow("Commit", "Commit", null, Place.RIGHT_BOTTOM)
    windows.open(moved)
    workspace.saveLayout(projectId, savedLayout(windows, PaneWeights(), buttons(moved)))
    assertEquals(Place.RIGHT_BOTTOM, workspace.readLayout(projectId)!!.places["Commit"])
    windows.close(moved)
    windows.open(commit)
    workspace.saveLayout(projectId, savedLayout(windows, PaneWeights(), buttons(commit)))
    assertEquals(Place.LEFT_TOP, workspace.readLayout(projectId)!!.places["Commit"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/483
   *
   * Remove from Sidebar is kept in the file (`show_stripe_button="false"`), also for a window the
   * file didn't list, and goes again once the window was shown.
   */
  @Test
  fun aRemovedButtonIsSavedUntilTheWindowIsShownAgain() {
    val workspace = JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile())
    val removed = (null as SavedLayout?).removedFromSidebar(commit)
    val closed = ToolWindowState()
    fun save(windows: ToolWindowState, layout: SavedLayout) =
      workspace.saveLayout(
        projectId,
        savedLayout(
          windows,
          PaneWeights(),
          ToolWindowButtons(emptyMap(), listOf(commit)),
          hiddenButtons = layout.hiddenButtons,
        ),
      )
    save(closed, removed)
    assertEquals(setOf("Commit"), workspace.readLayout(projectId)!!.hiddenButtons)

    save(ToolWindowState().apply { open(commit) }, removed.shown(commit))
    assertEquals(emptySet(), workspace.readLayout(projectId)!!.hiddenButtons)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/171
   *
   * A saved window the backend never listed is saved closed.
   */
  @Test
  fun aSavedWindowTheBackendNeverListedIsSavedClosed() {
    val workspace = JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile())
    workspace.saveLayout(
      projectId,
      SavedLayout(
        visible = setOf("Commit"),
        unifiedWeights = mapOf("left" to 0.3f),
        sideWeights = emptyMap(),
        places = mapOf("Commit" to Place.LEFT_TOP),
      ),
    )
    val windows = ToolWindowState().apply { close(ToolWindow.PROJECT) }
    workspace.saveLayout(
      projectId,
      savedLayout(
        windows,
        PaneWeights(),
        buttons(ToolWindow.PROJECT),
        neverListed = mapOf("Commit" to Place.LEFT_TOP),
      ),
    )
    assertEquals(emptySet(), workspace.readLayout(projectId)!!.visible)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/172
   *
   * Compact open keeps the other places open.
   */
  @Test
  fun compactOpenKeepsTheOtherPlacesOpen() {
    val windows = ToolWindowState()
    windows.open(ToolWindow.STRUCTURE)
    windows.open(ToolWindow.PROBLEMS)
    assertEquals(
      setOf(ToolWindow.PROJECT, ToolWindow.STRUCTURE, ToolWindow.PROBLEMS),
      windows.open.values.toSet(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/172
   *
   * Open but off screen is shown not closed.
   */
  @Test
  fun openButOffScreenIsShownNotClosed() {
    val windows = ToolWindowState()
    windows.open(ToolWindow.STRUCTURE)
    // COMPACT on the left side, Structure used last: Project is open but off screen.
    val shown = windows.compactWindow(Side.LEFT, listOf(ToolWindow.STRUCTURE.id))
    assertEquals(ToolWindow.STRUCTURE, shown)
    assertEquals(
      BarAction.SHOW,
      barAction(windows.isOpen(ToolWindow.PROJECT), ToolWindow.PROJECT == shown),
    )
    assertEquals(BarAction.CLOSE, barAction(windows.isOpen(ToolWindow.STRUCTURE), true))
    assertEquals(BarAction.OPEN, barAction(windows.isOpen(ToolWindow.PROBLEMS), false))
    // Nothing in recent: the top half's window; closing it shows the other.
    assertEquals(ToolWindow.PROJECT, windows.compactWindow(Side.LEFT, emptyList()))
    windows.close(ToolWindow.PROJECT)
    assertEquals(ToolWindow.STRUCTURE, windows.compactWindow(Side.LEFT, emptyList()))
    // No compact page saved: the left side, which still has Structure open.
    assertEquals(ToolWindow.STRUCTURE, windows.compactWindow(null, emptyList()))
    // The first open id in recent picks the side.
    windows.open(ToolWindow.PROBLEMS)
    assertEquals(
      ToolWindow.PROBLEMS,
      windows.compactWindow(null, listOf("Missing", ToolWindow.PROBLEMS.id)),
    )
    // Nothing open on the left and nothing in recent: the editor alone.
    windows.close(ToolWindow.STRUCTURE)
    assertEquals(null, windows.compactWindow(null, emptyList()))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/172
   *
   * Item 5: Problems saved open, restored upright or sideways, saved again wide: still open.
   */
  @Test
  fun aBottomWindowRestoredNarrowStaysOpen() {
    for (layout in listOf(ScreenLayout.PORTRAIT, ScreenLayout.COMPACT)) {
      val workspace = JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile())
      val listed = buttons(ToolWindow.PROJECT, ToolWindow.PROBLEMS)
      val wide = ToolWindowState().apply { open(ToolWindow.PROBLEMS) }
      workspace.saveLayout(projectId, savedLayout(wide, PaneWeights(), listed))
      val saved = workspace.readLayout(projectId)!!
      val restored = ToolWindowState()
      restored.restore(
        listOf(ToolWindow.PROJECT, ToolWindow.PROBLEMS)
          .filter { it.id in saved.visible }
          .associate { it.place.name to it.id },
        listed,
      )
      // A narrow save, then wide again.
      workspace.saveLayout(
        projectId,
        savedLayout(restored, PaneWeights(), listed).copy(unifiedWeights = emptyMap()),
      )
      restored.open(ToolWindow.PROJECT)
      workspace.saveLayout(projectId, savedLayout(restored, PaneWeights(), listed))
      assertTrue(ToolWindow.PROBLEMS.id in workspace.readLayout(projectId)!!.visible, "$layout")
    }
  }
}
