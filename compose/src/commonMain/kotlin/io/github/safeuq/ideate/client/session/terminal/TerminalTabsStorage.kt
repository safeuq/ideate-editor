package io.github.safeuq.ideate.client.session.terminal

import io.github.safeuq.ideate.client.session.TerminalSessionPersistedTab
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * JetBrains Client's `TerminalTabsStorage` (plugins/terminal/src/.../settings/impl): the project's
 * stored terminal tabs, in the workspace file JetBrains Client shares ([read], [write]). As its
 * `loadState`, the first read takes the backend's tabs instead when [migration] moves them.
 */
internal class TerminalTabsStorage(
  private val read: () -> List<TerminalSessionPersistedTab>,
  private val write: (List<TerminalSessionPersistedTab>) -> Unit,
  private val migration: TerminalTabsStorageMigration,
) {
  private var state: List<TerminalSessionPersistedTab>? = null

  @Synchronized fun getStoredTabs(): List<TerminalSessionPersistedTab> = state ?: loadState()

  /**
   * Writes [tabs] when they differ from the stored ones. D20: at once, where JetBrains Client
   * writes the state with the project's next save.
   */
  @Synchronized
  fun updateStoredTabs(tabs: List<TerminalSessionPersistedTab>) {
    if (tabs == state) return
    state = tabs
    write(tabs)
  }

  private fun loadState(): List<TerminalSessionPersistedTab> {
    // D20: JetBrains Client writes the moved tabs with the project's next save; Ideate at once.
    val tabs = migration.getBackendTabsOnce()?.also(write) ?: read()
    state = tabs
    return tabs
  }
}

/**
 * JetBrains Client's `TerminalTabsStorageMigration`: once per project, the tabs an older backend
 * stored ([backendTabs], `TerminalTabsStorageRemoteApi.getStoredTabs`) replace the stored ones. The
 * attempt is marked in the project's `PropertiesComponent` ([attempted], [markAttempted]) under
 * [MIGRATION_ATTEMPTED_KEY] whatever its end: no connection, a failure, or no answer within 2 s.
 */
internal class TerminalTabsStorageMigration(
  private val attempted: () -> Boolean,
  private val markAttempted: () -> Unit,
  /** Whether the backend's kernel is connected (`LiteRemoteApiProviderService.isConnected`). */
  private val isConnected: () -> Boolean,
  /** The backend's stored tabs as JSON. */
  private val backendTabs: suspend () -> JsonElement,
  /** The backend's `HostIdeInfo.rdMachineId`; null before the backend sent it. */
  private val rdMachineId: () -> String?,
  private val log: (String) -> Unit,
) {
  fun getBackendTabsOnce(): List<TerminalSessionPersistedTab>? {
    if (attempted()) return null
    // JetBrains Client also skips a project it has just created (`isNewProject`); Ideate creates
    // none.
    if (!isConnected()) {
      markAttempted()
      log("Terminal tabs storage migration skipped: no connection to the backend")
      return null
    }
    return try {
      // D21: blocks the calling thread, which is never the UI thread
      // (`TerminalSessions.toolWindowShown`).
      val dtos = runBlocking { withTimeoutOrNull(MIGRATION_TIMEOUT) { backendTabs() } }
      if (dtos != null) {
        // The count only: the tabs' env can hold secrets.
        log("Terminal tabs storage migration completed, migrated tabs: ${dtos.jsonArray.size}")
        dtos.jsonArray.map { migrateTab(it.jsonObject) }
      } else {
        log("Terminal tabs storage migration failed: backend call timed out")
        null
      }
    } catch (failure: Exception) {
      log("Terminal tabs storage migration failed: $failure")
      null
    } finally {
      markAttempted()
    }
  }

  /** A `TerminalSessionPersistedTabDto`, its folder made the client's path to it. */
  private fun migrateTab(dto: JsonObject): TerminalSessionPersistedTab {
    fun text(name: String) = dto[name]?.jsonPrimitive?.contentOrNull
    return TerminalSessionPersistedTab(
      name = text("name"),
      isUserDefinedName = text("isUserDefinedName") == "true",
      shellCommand = (dto["shellCommand"] as? JsonArray)?.map { it.jsonPrimitive.content },
      workingDirectory =
        text("workingDirectory")?.let { localPath ->
          val machineId = rdMachineId()
          if (machineId == null) log("Failed to migrate working directory: no machine id")
          machineId?.let { rdEelPath(it, localPath) }
        },
      envVariables =
        (dto["envVariables"] as? JsonObject)?.mapValues { it.value.jsonPrimitive.content },
      processType = text("processType"),
    )
  }

  companion object {
    const val MIGRATION_ATTEMPTED_KEY = "terminal.tabs.storage.migrated.from.backend.2026.2"
    private val MIGRATION_TIMEOUT = 2.seconds
  }
}

/**
 * [path] on the backend's machine as JetBrains Client names it on the client
 * (`RdEelConsts.internalName`, `rootPathString`): `/$tcp.ij/rd-<rdMachineId>-posix` and the path,
 * e.g. `/$tcp.ij/rd-23888a6f-a97e-4246-b9a9-20a835ed6667-posix/home/me/app`. shortcut: posix
 * backends only, add the Windows form when Ideate connects to a Windows backend.
 */
internal fun rdEelPath(rdMachineId: String, path: String) = rdEelRoot(rdMachineId) + path

/**
 * The path on the backend's machine that [path] ([rdEelPath]'s form) names; null when it names
 * another machine or isn't such a path, as JetBrains Client takes only its backend's machine
 * (`RdEelMachineResolver.isExpectedMachineId`).
 */
internal fun rdEelLocalPath(rdMachineId: String, path: String): String? =
  path.removePrefix(rdEelRoot(rdMachineId)).takeIf { it != path && it.startsWith("/") }

private fun rdEelRoot(rdMachineId: String) = "/\$tcp.ij/rd-$rdMachineId-posix"
