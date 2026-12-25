package io.github.safeuq.ideate.client.session.terminal

import com.jetbrains.rd.util.lifetime.LifetimeDefinition
import io.github.safeuq.ideate.client.session.TerminalSessionPersistedTab
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonArray

/**
 * The stored terminal tabs: the first show of the Terminal window brings them back as pending tabs
 * that start when first selected, and the tabs are saved from then on, as JetBrains Client's
 * `TerminalToolWindowTabsManagerImpl.restoreTabs` and `TerminalTabsPersistence` do
 * (docs/plans/ijent.md, step 7).
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/492
 */
class TerminalTabsRestoreTest {
  private val lifetime = LifetimeDefinition()
  private val logLines = LinkedBlockingQueue<String>()
  private val tabs = AtomicReference<List<TerminalTabState>>(emptyList())
  private val queued = LinkedBlockingQueue<() -> Unit>()
  private val outcome = CompletableFuture<IjentMachine?>()
  private val writes = LinkedBlockingQueue<List<TerminalSessionPersistedTab>>()
  private val machineId = "23888a6f-a97e-4246-b9a9-20a835ed6667"
  private val remote =
    TerminalSessionPersistedTab(
      "Remote",
      workingDirectory = "/\$tcp.ij/rd-$machineId-posix/home/me/app",
      envVariables = emptyMap(),
      processType = "SHELL",
    )
  private val build =
    TerminalSessionPersistedTab(
      "Build",
      isUserDefinedName = true,
      envVariables = emptyMap(),
      processType = "SHELL",
    )

  /** Sessions whose storage reads [read]; the move was attempted already. */
  private fun sessions(read: () -> List<TerminalSessionPersistedTab>) =
    TerminalSessions(
      QueueingScheduler(queued),
      { edit -> tabs.updateAndGet(edit) },
      { line -> logLines += line },
      measured = null,
      ijentMachine = { outcome },
      tabsStorage =
        TerminalTabsStorage(
          read,
          { stored -> writes += stored },
          TerminalTabsStorageMigration(
            attempted = { true },
            markAttempted = {},
            isConnected = { true },
            backendTabs = { JsonArray(emptyList()) },
            rdMachineId = { machineId },
            log = {},
          ),
        ),
      rdMachineId = { machineId },
    )

  @AfterTest
  fun stop() {
    lifetime.terminate()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The stored tabs come back with their names and nothing starts; selecting one starts that one
   * alone.
   */
  @Test
  fun theStoredTabsComeBackAndStartWhenFirstSelected() {
    val sessions = sessions { listOf(remote, build) }
    sessions.toolWindowShown(lifetime)
    assertEquals(listOf("Remote", "Build"), tabs.get().map { it.title })
    assertTrue(tabs.get().all { it.restored })
    Thread.sleep(200)
    assertTrue(queued.isEmpty())
    sessions.select(tabs.get()[1].id)
    outcome.complete(null)
    assertNotNull(queued.poll(5, TimeUnit.SECONDS))
    Thread.sleep(200)
    assertTrue(queued.isEmpty())
    assertEquals(listOf("Remote"), tabs.get().map { it.title })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Tabs open before the first show stay after the restored ones, and no new tab opens.
   */
  @Test
  fun theRestoredTabsGoBeforeTheOpenOnes() {
    val sessions = sessions { listOf(build) }
    sessions.open(lifetime)
    sessions.toolWindowShown(lifetime)
    assertEquals(listOf("Build", "Remote"), tabs.get().map { it.title })
    assertEquals(listOf(true, false), tabs.get().map { it.restored })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * D21: while the stored tabs load, the empty window shows a waiting tab; the restored tabs take
   * its place in one change.
   */
  @Test
  fun aWaitingTabShowsWhileTheStoredTabsLoad() {
    val loaded = CountDownLatch(1)
    val sessions = sessions {
      loaded.await()
      listOf(remote, build)
    }
    val restore = thread { sessions.toolWindowShown(lifetime) }
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (tabs.get().isEmpty() && System.nanoTime() < deadline) Thread.sleep(10)
    assertEquals(listOf("Remote"), tabs.get().map { it.title })
    assertEquals(listOf(false), tabs.get().map { it.restored })
    loaded.countDown()
    restore.join(5000)
    assertEquals(listOf(true, true), tabs.get().map { it.restored })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A tab opened while the stored tabs load isn't saved before they are read, so it can't write
   * over them; the first save has both.
   */
  @Test
  fun aTabOpenedDuringTheRestoreKeepsTheStoredTabs() {
    val loaded = CountDownLatch(1)
    val sessions = sessions {
      loaded.await()
      listOf(remote, build)
    }
    val restore = thread { sessions.toolWindowShown(lifetime) }
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (tabs.get().isEmpty() && System.nanoTime() < deadline) Thread.sleep(10)
    sessions.open(lifetime)
    Thread.sleep(500)
    assertTrue(writes.isEmpty())
    loaded.countDown()
    restore.join(5000)
    assertEquals(
      listOf("Remote", "Build", "Remote (2)"),
      writes.poll(5, TimeUnit.SECONDS)?.map { it.name },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * With no stored tabs, the waiting tab is the new tab: it starts, and no second tab opens.
   */
  @Test
  fun withNoStoredTabsTheWaitingTabIsTheNewTab() {
    val sessions = sessions { emptyList() }
    sessions.toolWindowShown(lifetime)
    assertEquals(listOf("Remote"), tabs.get().map { it.title })
    outcome.complete(null)
    assertNotNull(queued.poll(5, TimeUnit.SECONDS))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A tab from New Predefined Session ▾ is named after its row, not "Remote", and stores its
   * command, as JetBrains Client's `createTerminalTab(shellCommand, tabName)` makes it.
   */
  @Test
  fun aPredefinedShellsTabIsNamedAfterItsRowAndStoresItsCommand() {
    val sessions = sessions { emptyList() }
    sessions.toolWindowShown(lifetime)
    writes.poll(5, TimeUnit.SECONDS)
    val command = listOf("/opt/homebrew/bin/bash", "--login", "-i")
    sessions.open(lifetime, command, "bash (/opt/homebrew/bin/bash)")
    assertEquals(listOf("Remote", "bash (/opt/homebrew/bin/bash)"), tabs.get().map { it.title })
    assertEquals(
      TerminalSessionPersistedTab(
        "bash (/opt/homebrew/bin/bash)",
        shellCommand = command,
        envVariables = emptyMap(),
        processType = "SHELL",
      ),
      writes.poll(5, TimeUnit.SECONDS)?.last(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A split starts in its tab's folder (`createContentCopy`); New Tab in the project's.
   */
  @Test
  fun aSplitStartsInItsTabsFolder() {
    val sessions = sessions { listOf(remote) }
    sessions.toolWindowShown(lifetime)
    val id = tabs.get().single().id
    sessions.open(lifetime, origin = TerminalTabOrigin(id, TerminalTabPlace.RIGHT))
    sessions.open(lifetime, origin = TerminalTabOrigin(id, TerminalTabPlace.BESIDE))
    assertEquals(
      listOf(remote.workingDirectory, remote.workingDirectory, null),
      writes.poll(5, TimeUnit.SECONDS)?.map { it.workingDirectory },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/868
   *
   * Open in Terminal's tab starts in the folder it is given, also as the window's first tab.
   */
  @Test
  fun aTabStartsInTheFolderItIsOpenedFor() {
    val sessions = sessions { emptyList() }
    sessions.open(lifetime, workingDirectory = "/home/me/app/src")
    sessions.toolWindowShown(lifetime)
    val stored = assertNotNull(writes.poll(5, TimeUnit.SECONDS)).single()
    assertEquals("/\$tcp.ij/rd-$machineId-posix/home/me/app/src", stored.workingDirectory)
    assertEquals("/home/me/app/src", sessions.newTabOptions(stored).workingDirectory)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Nothing is saved before the first show, so an empty window can't write over the stored tabs;
   * after it, a new tab is saved as JetBrains Client saves it.
   */
  @Test
  fun theTabsAreSavedOnlyAfterTheRestore() {
    val sessions = sessions { emptyList() }
    sessions.open(lifetime)
    Thread.sleep(500)
    assertTrue(writes.isEmpty())
    sessions.toolWindowShown(lifetime)
    assertEquals(
      listOf(
        TerminalSessionPersistedTab("Remote", envVariables = emptyMap(), processType = "SHELL"),
      ),
      writes.poll(5, TimeUnit.SECONDS),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A renamed tab is stored under its new name as a user-defined one, so it comes back with it; a
   * tab that hasn't started yet shows the name too.
   */
  @Test
  fun aRenamedTabIsStoredWithItsName() {
    val sessions = sessions { listOf(remote, build) }
    sessions.toolWindowShown(lifetime)
    sessions.renameTab(tabs.get()[0].id, "Logs")
    assertEquals(
      listOf(remote.copy(name = "Logs", isUserDefinedName = true), build),
      writes.poll(5, TimeUnit.SECONDS),
    )
    assertEquals(listOf("Logs", "Build"), tabs.get().map { it.title })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A closed tab leaves the stored tabs; the others stay as they were stored.
   */
  @Test
  fun aClosedTabLeavesTheStoredTabs() {
    val sessions = sessions { listOf(remote, build) }
    sessions.toolWindowShown(lifetime)
    sessions.close(tabs.get()[0].id)
    assertEquals(listOf(build), writes.poll(5, TimeUnit.SECONDS))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The tabs are stored in the window's order, cell by cell, not in the order they were opened.
   */
  @Test
  fun theTabsAreStoredInTheWindowsOrder() {
    val sessions = sessions { listOf(remote, build) }
    sessions.toolWindowShown(lifetime)
    sessions.order(tabs.get().map { it.id }.reversed())
    assertEquals(listOf(build, remote), writes.poll(5, TimeUnit.SECONDS))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Once the project closes, tabs going don't write over the stored ones.
   */
  @Test
  fun theProjectClosingKeepsTheStoredTabs() {
    val sessions = sessions { listOf(remote, build) }
    sessions.toolWindowShown(lifetime)
    lifetime.terminate()
    sessions.close(tabs.get()[0].id)
    Thread.sleep(500)
    assertTrue(writes.isEmpty())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A tab moved to the editor leaves the Terminal window's stored tabs, so it can't come back in
   * both places.
   */
  @Test
  fun aTabInTheEditorIsNotStoredWithTheWindows() {
    val sessions = sessions { listOf(remote, build) }
    sessions.toolWindowShown(lifetime)
    sessions.moveToEditor(tabs.get()[0].id)
    assertEquals(listOf(build), writes.poll(5, TimeUnit.SECONDS))
  }
}
