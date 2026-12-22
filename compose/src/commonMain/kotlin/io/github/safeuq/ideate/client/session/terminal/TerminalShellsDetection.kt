package io.github.safeuq.ideate.client.session.terminal

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * JetBrains Client's `DetectedShellInfo`: a shell on the backend's machine, e.g. `bash` at
 * `/opt/homebrew/bin/bash` with the [options] its start adds, `[--login, -i]`.
 */
internal data class DetectedShellInfo(val name: String, val path: String, val options: List<String>)

/**
 * `TerminalNewPredefinedSessionAction.OpenShellAction`: a row of New Predefined Session ▾, e.g.
 * `zsh`, and the [shellCommand] its tab starts, e.g. `[/bin/zsh, --login, -i]`.
 */
internal data class OpenShellAction(val presentableName: String, val shellCommand: List<String>)

/** JetBrains Client's `TerminalShellsDetectionUtil`, for a POSIX backend. */
internal object TerminalShellsDetectionUtil {
  private val UNIX_BINARIES_DIRECTORIES =
    listOf("/bin", "/usr/bin", "/usr/local/bin", "/opt/homebrew/bin")
  private val UNIX_SHELL_NAMES = listOf("bash", "zsh", "fish", "pwsh")

  /**
   * `detectUnixShells`: each of the 16 folder and name pairs that is a file on [machine] (links
   * followed), folder first. The stats run in parallel, as JetBrains Client's do, because one after
   * another is slow over a remote connection.
   */
  suspend fun detectUnixShells(machine: IjentMachine): List<DetectedShellInfo> = coroutineScope {
    UNIX_BINARIES_DIRECTORIES.flatMap { folder -> UNIX_SHELL_NAMES.map { it to "$folder/$it" } }
      .map { (name, path) ->
        async(Dispatchers.IO) {
          if (machine.isRegularFile(path)) createShellInfo(name, path, machine) else null
        }
      }
      .awaitAll()
      .filterNotNull()
  }

  /** `createShellInfo`: the options are those `convertShellPathToCommand` adds to the path. */
  private fun createShellInfo(name: String, path: String, machine: IjentMachine) =
    DetectedShellInfo(
      name,
      path,
      LocalTerminalStartCommandBuilder.convertShellPathToCommand(path, machine).drop(1).distinct(),
    )
}

/**
 * `TerminalNewPredefinedSessionAction.createOpenShellActions`: the shells grouped by name in the
 * order found; a name found once is its row's text, e.g. `zsh`, and one found more than once shows
 * each path, e.g. `bash (/bin/bash)` and `bash (/opt/homebrew/bin/bash)`.
 */
internal fun createOpenShellActions(shells: List<DetectedShellInfo>): List<OpenShellAction> =
  shells.groupBy(DetectedShellInfo::name).values.flatMap { infos ->
    infos.map { info ->
      OpenShellAction(
        if (infos.size > 1) "${info.name} (${info.path})" else info.name,
        listOf(info.path) + info.options,
      )
    }
  }
