package io.github.safeuq.ideate.client.session.terminal

import io.github.safeuq.ideate.client.session.TerminalSessionPersistedTab
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.awaitCancellation
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * The one-time move of the backend's stored tabs (`TerminalTabsStorageMigration`) and the paths
 * stored folders use.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/492
 */
class TerminalTabsStorageTest {
  private val machineId = "23888a6f-a97e-4246-b9a9-20a835ed6667"
  private var attempted = false
  private val calls = AtomicInteger()
  private val logLines = mutableListOf<String>()

  private fun migration(connected: Boolean = true, answer: suspend () -> JsonElement) =
    TerminalTabsStorageMigration(
      attempted = { attempted },
      markAttempted = { attempted = true },
      isConnected = { connected },
      backendTabs = {
        calls.incrementAndGet()
        answer()
      },
      rdMachineId = { machineId },
      log = { logLines += it },
    )

  private val backendAnswer =
    Json.parseToJsonElement(
      """
      |[{"name":"Local","isUserDefinedName":false,"shellCommand":null,
      |"workingDirectory":"/home/me/app","envVariables":{"A":"1"},"processType":"SHELL"}]
      """
        .trimMargin(),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The backend's tabs replace the stored ones, their folders made this machine's client paths, and
   * the storage writes them; the move is marked.
   */
  @Test
  fun theBackendsTabsAreMovedOnce() {
    val written = mutableListOf<List<TerminalSessionPersistedTab>>()
    val storage =
      TerminalTabsStorage(
        { listOf(TerminalSessionPersistedTab("Old")) },
        { written += it },
        migration { backendAnswer },
      )
    val moved =
      listOf(
        TerminalSessionPersistedTab(
          "Local",
          workingDirectory = "/\$tcp.ij/rd-$machineId-posix/home/me/app",
          envVariables = mapOf("A" to "1"),
          processType = "SHELL",
        ),
      )
    assertEquals(moved, storage.getStoredTabs())
    assertEquals(listOf(moved), written)
    assertEquals(true, attempted)
    assertNull(migration { backendAnswer }.getBackendTabsOnce())
    assertEquals(1, calls.get())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Without a connection, after a failure, or with no answer in 2 s, nothing moves and the move is
   * still marked, so it isn't tried again.
   */
  @Test
  fun eachWayTheMoveFailsMarksIt() {
    assertNull(migration(connected = false) { backendAnswer }.getBackendTabsOnce())
    assertEquals(true, attempted)
    assertEquals(0, calls.get())
    attempted = false
    assertNull(migration { error("no such API") }.getBackendTabsOnce())
    assertEquals(true, attempted)
    attempted = false
    assertNull(migration { awaitCancellation() }.getBackendTabsOnce())
    assertEquals(true, attempted)
    assertEquals("Terminal tabs storage migration failed: backend call timed out", logLines.last())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A stored folder is used only on its own machine, as JetBrains Client's
   * `RdEelMachineResolver.isExpectedMachineId`.
   */
  @Test
  fun aStoredFolderIsUsedOnlyOnItsMachine() {
    val path = rdEelPath(machineId, "/home/me/app")
    assertEquals("/\$tcp.ij/rd-$machineId-posix/home/me/app", path)
    assertEquals("/home/me/app", rdEelLocalPath(machineId, path))
    assertNull(rdEelLocalPath("0e1f2a3b-0000-0000-0000-000000000000", path))
    assertNull(rdEelLocalPath(machineId, "/home/me/app"))
  }
}
