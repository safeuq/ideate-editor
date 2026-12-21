package io.github.safeuq.ideate.client.session.terminal

import java.util.HexFormat
import java.util.concurrent.CopyOnWriteArrayList

/**
 * JetBrains Client's `TerminalShellIntegrationEventsListener`: the shell integration's events, one
 * method each, all optional.
 */
internal interface TerminalShellIntegrationEventsListener {
  fun initialized(currentDirectory: String?, historyPath: String?) {}

  fun commandStarted(command: String) {}

  fun commandFinished(command: String, exitCode: Int, currentDirectory: String?) {}

  fun promptStarted() {}

  fun promptFinished() {}

  fun aliasesReceived(aliasesRaw: String) {}

  fun completionFinished(result: String) {}
}

/**
 * JetBrains Client's `TerminalShellIntegrationController`: parses the OSC 1341 commands the bundled
 * shell-integration scripts print (`ESC ] 1341 ; command_finished ; exit_code=0 ;
 * current_directory=<hex> BEL`, which JediTerm hands over split at `;`) into
 * [TerminalShellIntegrationEventsListener] calls. Values are hex of UTF-8 bytes.
 */
internal class TerminalShellIntegrationController(private val log: (String) -> Unit) {
  private val listeners = CopyOnWriteArrayList<TerminalShellIntegrationEventsListener>()

  private var currentCommand: String? = null

  /** Whether the shell reported its integration scripts as loaded (the `initialized` event). */
  @Volatile
  var isShellIntegrationEnabled: Boolean = false
    private set

  fun processCustomCommand(args: List<String>) {
    try {
      when (args.getOrNull(0)) {
        "initialized" -> processInitializedEvent(args)
        "command_started" -> processCommandStartedEvent(args)
        "command_finished" -> processCommandFinishedEvent(args)
        "prompt_started" -> listeners.forEach { it.promptStarted() }
        "prompt_finished" -> listeners.forEach { it.promptFinished() }
        "aliases_received" -> processAliasesReceivedEvent(args)
        "completion_finished" -> processCompletionFinishedEvent(args)
        else -> log("Terminal: unknown shell integration event: $args")
      }
    } catch (failure: Exception) {
      log("Terminal: unable to process shell integration event $args: $failure")
    }
  }

  private fun processInitializedEvent(args: List<String>) {
    isShellIntegrationEnabled = true
    val currentDirectory = Param.CURRENT_DIRECTORY.getDecodedValueOrNull(args.getOrNull(1))
    val historyPath = Param.HISTORY_PATH.getDecodedNotEmptyValueOrNull(args.getOrNull(2))
    listeners.forEach { it.initialized(currentDirectory, historyPath) }
  }

  private fun processCommandStartedEvent(args: List<String>) {
    val command = Param.COMMAND.getDecodedValue(args.getOrNull(1))
    currentCommand = command
    listeners.forEach { it.commandStarted(command) }
  }

  private fun processCommandFinishedEvent(args: List<String>) {
    val command = currentCommand ?: return
    currentCommand = null
    val exitCode = Param.EXIT_CODE.getIntValue(args.getOrNull(1))
    val currentDirectory = Param.CURRENT_DIRECTORY.getDecodedValueOrNull(args.getOrNull(2))
    listeners.forEach { it.commandFinished(command, exitCode, currentDirectory) }
  }

  private fun processAliasesReceivedEvent(args: List<String>) {
    val aliasesRaw = Param.RESULT.getDecodedValue(args.getOrNull(1))
    listeners.forEach { it.aliasesReceived(aliasesRaw) }
  }

  private fun processCompletionFinishedEvent(args: List<String>) {
    val result = Param.RESULT.getDecodedValue(args.getOrNull(1))
    listeners.forEach { it.completionFinished(result) }
  }

  fun addListener(listener: TerminalShellIntegrationEventsListener) {
    listeners += listener
  }

  private enum class Param {
    COMMAND,
    EXIT_CODE,
    CURRENT_DIRECTORY,
    RESULT,
    HISTORY_PATH;

    private val paramName = name.lowercase()
    private val paramNameWithSeparator = "$paramName="

    fun getIntValue(nameAndValue: String?): Int =
      getValueOrNull(nameAndValue)?.toIntOrNull() ?: fail()

    fun getDecodedValue(nameAndValue: String?): String =
      getDecodedValueOrNull(nameAndValue) ?: fail()

    fun getDecodedNotEmptyValueOrNull(nameAndValue: String?): String? =
      getDecodedValueOrNull(nameAndValue)?.takeIf { it.isNotEmpty() }

    fun getDecodedValueOrNull(nameAndValue: String?): String? =
      getValueOrNull(nameAndValue)?.let { String(HexFormat.of().parseHex(it), Charsets.UTF_8) }

    private fun getValueOrNull(nameAndValue: String?): String? =
      nameAndValue
        ?.takeIf { it.startsWith(paramNameWithSeparator) }
        ?.substring(paramNameWithSeparator.length)

    private fun fail(): Nothing = throw IllegalStateException("Cannot parse $paramName")
  }
}

/**
 * JetBrains Client's `addWorkingDirectoryListener` (`TerminalWorkingDirectoryTracker.kt`): the
 * shell's folder from the `initialized` and `command_finished` events. JetBrains Client's second
 * source, asking the OS for the process's folder (`ProcessInfoUtil.getCurrentWorkingDirectory`),
 * returns null for an `IjentChildPtyProcessAdapter` ("Use shell integration instead"), so an IJent
 * shell has only this one there too.
 */
internal fun addWorkingDirectoryListener(
  shellIntegrationController: TerminalShellIntegrationController,
  listener: (String) -> Unit,
) {
  shellIntegrationController.addListener(
    object : TerminalShellIntegrationEventsListener {
      override fun initialized(currentDirectory: String?, historyPath: String?) {
        if (currentDirectory != null) listener(currentDirectory)
      }

      override fun commandFinished(command: String, exitCode: Int, currentDirectory: String?) {
        if (currentDirectory != null) listener(currentDirectory)
      }
    },
  )
}
