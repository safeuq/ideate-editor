package io.github.safeuq.ideate.client.session.terminal

import com.jetbrains.rd.util.lifetime.LifetimeDefinition
import io.github.safeuq.ideate.client.session.Crumb
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.StatusWidget
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A terminal tab in the editor (Open as Editor Tab, Return to Tool Window), as JetBrains Client's
 * `ToolWindowEditorTabTransferController` moves it.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/492
 */
class TerminalEditorTabTest {
  private val lifetime = LifetimeDefinition()
  private val state =
    AtomicReference(SessionState(editors = listOf(file("/a"), file("/b")), selectedEditor = "/a"))
  private val sessions =
    TerminalSessions(
      QueueingScheduler(LinkedBlockingQueue()),
      { edit -> state.updateAndGet { it.withTerminals(edit(it.terminals)) } },
      {},
      measured = null,
      ijentMachine = { CompletableFuture() },
    )

  private fun file(path: String) = EditorFile(path, "", emptyList(), emptyList())

  private fun paths() = state.get().editors.map { it.path }

  private fun windowTitles() = state.get().terminalWindowTabs.map { it.title }

  @AfterTest
  fun stop() {
    lifetime.terminate()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The moved tab leaves the window, opens after the selected editor tab with the terminal's title,
   * and is selected.
   */
  @Test
  fun aMovedTabOpensAfterTheSelectedEditorTab() {
    val id = sessions.open(lifetime)
    sessions.open(lifetime)
    sessions.moveToEditor(id)
    assertEquals(listOf("Remote (2)"), windowTitles())
    assertEquals(listOf("/a", terminalEditorPath(id), "/b"), paths())
    assertEquals(terminalEditorPath(id), state.get().selectedEditor)
    assertEquals("Remote", state.get().editors[1].name)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Rename Session renames the editor tab.
   */
  @Test
  fun theEditorTabFollowsTheTitle() {
    val id = sessions.open(lifetime)
    sessions.moveToEditor(id)
    sessions.renameTab(id, "build")
    assertEquals("build", state.get().editors[1].name)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Return to Tool Window: the editor tab goes, its left neighbour is selected, and the tab is the
   * window's last one ("Remote (3)", "Remote (2)" in JetBrains Client after "Remote (2)" returned).
   */
  @Test
  fun aReturnedTabIsTheWindowsLast() {
    val id = sessions.open(lifetime)
    sessions.open(lifetime)
    sessions.moveToEditor(id)
    sessions.moveToToolWindow(id)
    assertEquals(listOf("Remote (2)", "Remote"), windowTitles())
    assertEquals(listOf("/a", "/b"), paths())
    assertEquals("/a", state.get().selectedEditor)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A terminal that ends closes its editor tab (`content.whenDisposed`); another selected editor
   * stays selected.
   */
  @Test
  fun aClosedTerminalClosesItsEditorTab() {
    val id = sessions.open(lifetime)
    sessions.moveToEditor(id)
    state.updateAndGet { it.copy(selectedEditor = "/b") }
    sessions.close(id)
    assertEquals(listOf("/a", "/b"), paths())
    assertEquals("/b", state.get().selectedEditor)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The window opens a tab when its only one is in the editor, and the name skips that one's
   * (`createDefaultTabName`).
   */
  @Test
  fun theEmptyWindowOpensRemoteTwo() {
    sessions.toolWindowShown(lifetime)
    sessions.moveToEditor(state.get().terminals.single().id)
    sessions.toolWindowShown(lifetime)
    assertEquals(listOf("Remote (2)"), windowTitles())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The status bar shows only the terminal's name while its editor tab is selected; Ideate kept the
   * last file's path, caret and encoding.
   */
  @Test
  fun theStatusBarShowsTheTerminalsName() {
    val file = Crumb(1, "App.java", null, canNavigate = true, inFile = true)
    val position = StatusWidget("Position", "2:10", null, "Go to Line")
    val other = StatusWidget("Other", "other", null, null)
    state.updateAndGet {
      it.copy(breadcrumbs = listOf(file), statusWidgets = listOf(position, other))
    }
    val id = sessions.open(lifetime)
    sessions.moveToEditor(id)
    assertEquals(listOf("Remote"), state.get().shownBreadcrumbs.map { it.text })
    assertEquals(listOf(other), state.get().shownStatusWidgets)
    sessions.moveToToolWindow(id)
    assertEquals(listOf(file), state.get().shownBreadcrumbs)
    assertEquals(listOf(position, other), state.get().shownStatusWidgets)
  }
}
