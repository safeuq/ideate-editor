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

  @Test
  fun aWindowOpenedThenClosedIsSavedClosed() {
    val workspace = JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile())
    val windows = ToolWindowState()
    // Commit is listed by the backend only now, after the save effect started.
    val listed = buttons(ToolWindow.PROJECT, commit)
    windows.open(commit, ScreenLayout.WIDE)
    workspace.saveLayout(projectId, savedLayout(windows, PaneWeights(), listed))
    assertTrue("Commit" in workspace.readLayout(projectId)!!.visible)
    windows.close(commit)
    workspace.saveLayout(projectId, savedLayout(windows, PaneWeights(), listed))
    assertFalse("Commit" in workspace.readLayout(projectId)!!.visible)
  }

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
}
