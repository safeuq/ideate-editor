package io.github.safeuq.ideate.client.session.terminal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * What the start asks the backend for: the project's terminal options
 * (`TerminalProjectOptionsRemoteApi`), the customized command and env
 * (`TerminalExecOptionsCustomizationRemoteApi`) and the project's folder on the backend
 * (`getRemoteProjectBaseNioPath`, e.g. `/Users/me/project`). Both calls block on the caller's
 * thread; null means no project kernel.
 */
internal class TerminalStartupBackend(
  val projectOptions: () -> JsonElement?,
  val customizeExecOptions: (JsonObject) -> JsonElement?,
  val projectBasePath: () -> String?,
)

/**
 * JetBrains Client's `ReworkedLocalTerminalRunner`, a `LocalTerminalDirectRunner` for the gen-two
 * terminal: [configureStartupOptions] is its `configureStartupOptions` (docs/plans/ijent.md, step
 * 5).
 */
internal class ReworkedLocalTerminalRunner(
  private val machine: IjentMachine,
  private val backend: TerminalStartupBackend,
  private val log: (String) -> Unit,
) {
  /**
   * `LocalOptionsConfigurer.configureStartupOptions`, then `LocalShellIntegrationInjector` (the
   * "Shell integration" option is on by default and Ideate has no settings page for it), then
   * `applyExecOptionsCustomizers`. `TerminalPSReadLineUpdateUtil` does nothing on another machine.
   * The project options are read at each start: JetBrains Client copies them once
   * (`TerminalProjectOptionsMigration`) into settings Ideate doesn't have.
   */
  fun configureStartupOptions(base: ShellStartupOptions): ShellStartupOptions {
    val options =
      backend.projectOptions()?.let(TerminalProjectOptions::of) ?: TerminalProjectOptions()
    val configured =
      LocalOptionsConfigurer.configureStartupOptions(
        base,
        machine,
        options,
        backend.projectBasePath(),
        log,
      )
    val injected = LocalShellIntegrationInjector.injectShellIntegration(configured, machine, log)
    return applyExecOptionsCustomizers(injected)
  }

  /**
   * `applyExecOptionsCustomizers`: the backend's `LocalTerminalCustomizer`s and
   * `ShellExecOptionsCustomizer`s (e.g. `SSH_AUTH_SOCK`) replace the command and env. Without a
   * project kernel the options stay, as JetBrains Client skips it when its service isn't there.
   */
  private fun applyExecOptionsCustomizers(options: ShellStartupOptions): ShellStartupOptions {
    val workingDirectory =
      checkNotNull(options.workingDirectory) { "Working directory must not be null, $options" }
    val request =
      JsonObject(
        mapOf(
          "shellCommand" to JsonArray(options.shellCommand.map(::JsonPrimitive)),
          "workingDirectory" to JsonPrimitive(workingDirectory),
          "envVariables" to JsonObject(options.envVariables.mapValues { JsonPrimitive(it.value) }),
          "shellIntegrationAvailable" to JsonPrimitive(options.shellIntegration),
        ),
      )
    val response = backend.customizeExecOptions(request)?.jsonObject
    if (response == null) {
      log("Terminal: no project kernel, the backend's options customization is skipped")
      return options
    }
    return options.copy(
      shellCommand = response.getValue("shellCommand").jsonArray.map { it.jsonPrimitive.content },
      envVariables =
        response.getValue("envVariables").jsonObject.mapValues { it.value.jsonPrimitive.content },
    )
  }
}
