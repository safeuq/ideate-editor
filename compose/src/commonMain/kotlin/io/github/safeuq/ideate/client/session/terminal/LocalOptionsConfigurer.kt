package io.github.safeuq.ideate.client.session.terminal

import com.intellij.platform.ijent.impl.proto.CloseFileRequest
import com.intellij.platform.ijent.impl.proto.FileAsPath
import com.intellij.platform.ijent.impl.proto.FileCreationPolicy
import com.intellij.platform.ijent.impl.proto.FileType
import com.intellij.platform.ijent.impl.proto.GetEnvVariablesRequest
import com.intellij.platform.ijent.impl.proto.GetEnvVariablesResponse
import com.intellij.platform.ijent.impl.proto.IjentGrpcGrpc
import com.intellij.platform.ijent.impl.proto.Nothing as ProtoNothing
import com.intellij.platform.ijent.impl.proto.OpenFileErrorType
import com.intellij.platform.ijent.impl.proto.OpenFileRequest
import com.intellij.platform.ijent.impl.proto.Path
import com.intellij.platform.ijent.impl.proto.StatRequest
import com.intellij.platform.ijent.impl.proto.StatResult
import com.intellij.platform.ijent.impl.proto.SymlinkPolicy
import io.grpc.ManagedChannel
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The backend's terminal options, `TerminalProjectOptionsDto`: the starting folder and the shell
 * path the user set (null: not set) and the user's env, e.g. `{startingDirectory: null, shellPath:
 * "/bin/zsh", envs: {JAVA_HOME: "/opt/jdk"}, isPassParentEnvs: true}`. JetBrains Client keeps them
 * in its own `TerminalProjectOptionsProvider` and copies the backend's once
 * (`TerminalProjectOptionsMigration`); Ideate has no terminal settings, so it reads them at each
 * start (docs/plans/ijent.md, step 5).
 */
internal data class TerminalProjectOptions(
  val startingDirectory: String? = null,
  val shellPath: String? = null,
  val envs: Map<String, String> = emptyMap(),
  val isPassParentEnvs: Boolean = true,
) {
  companion object {
    /**
     * From the `TerminalProjectOptionsDto` JSON; `envData` null means no envs, pass the parent's.
     */
    fun of(dto: JsonElement): TerminalProjectOptions {
      val fields = dto.jsonObject
      val envData = fields["envData"]?.takeUnless { it is JsonNull }?.jsonObject
      return TerminalProjectOptions(
        startingDirectory = fields["startingDirectory"]?.jsonPrimitive?.contentOrNull,
        shellPath = fields["shellPath"]?.jsonPrimitive?.contentOrNull,
        envs =
          envData?.get("envs")?.jsonObject?.mapValues { (_, value) -> value.jsonPrimitive.content }
            ?: emptyMap(),
        isPassParentEnvs = envData?.get("isPassParentEnvs")?.jsonPrimitive?.booleanOrNull ?: true,
      )
    }
  }
}

/**
 * The backend's machine as the terminal's start sees it: IJent's [channel] and its OS family from
 * the deploy, e.g. `darwin` or `linux` (JetBrains Client's `EelDescriptor` and `EelPlatform`).
 */
internal class IjentMachine(
  val channel: ManagedChannel,
  val osFamily: String,
  /** IJent's own process and the backend's, on that machine. */
  val ijentPid: Long = 0,
  val backendPid: Long = 0,
) {
  val shells = RunningShells()

  private fun stub() =
    IjentGrpcGrpc.newBlockingStub(channel).withDeadlineAfter(30, TimeUnit.SECONDS)

  val isMac: Boolean
    get() = osFamily == "darwin"

  /**
   * `EelFileInfo.Type` of [path], or null when it can't be read. A symlink counts as what it leads
   * to, else ([followsLink] false) as a link.
   */
  fun fileType(path: String, followsLink: Boolean = true): FileType? {
    val request =
      StatRequest.newBuilder()
        .setPath(
          FileAsPath.newBuilder()
            .setPath(Path.newBuilder().setPath(path))
            .setSymlinkPolicy(
              if (followsLink) SymlinkPolicy.RESOLVE_AND_FOLLOW else SymlinkPolicy.DO_NOT_RESOLVE,
            ),
        )
        .build()
    val result = stub().stat(request)
    return if (result.resultCase == StatResult.ResultCase.FILE_INFO) result.fileInfo.type else null
  }

  fun isDirectory(path: String) = fileType(path) == FileType.DIRECTORY

  fun isRegularFile(path: String) = fileType(path) == FileType.REGULAR

  /**
   * Makes an empty file at [path] in one step, and only where nothing is yet, not even a link
   * (`FileWriterCreationMode.ONLY_CREATE`). [withFolders]: the missing ones above it too. Null once
   * it is there, else what is in the way.
   */
  fun createFile(path: String, withFolders: Boolean): OpenFileErrorType.ErrorTypeCase? {
    val opened =
      stub()
        .openFile(
          OpenFileRequest.newBuilder()
            .setPath(Path.newBuilder().setPath(path))
            .setWrite(true)
            .setCreationPolicy(FileCreationPolicy.ONLY_CREATE)
            .setCreateParents(withFolders)
            .build(),
        )
    if (!opened.hasOpenedFileId()) return opened.errorType.errorTypeCase
    stub().closeFile(CloseFileRequest.newBuilder().setOpenedFileId(opened.openedFileId).build())
    return null
  }

  /** `EelUserInfo.home`, e.g. `/Users/me`. */
  fun userHome(): String = stub().getUserHome(ProtoNothing.getDefaultInstance()).path

  /**
   * `fetchMinimalEnvironmentVariables`: IJent's minimal env (`GetEnvVariables` in `minimal` mode),
   * e.g. `{PATH: "/usr/bin:/bin", SHELL: "/bin/zsh"}`. Each entry is `KEY=VALUE`, split at the
   * first `=`; one without `=` is skipped, as `GrpcIjentExecApiDelegate` does.
   */
  fun minimalEnvironmentVariables(log: (String) -> Unit): Map<String, String> {
    val response =
      stub()
        .getEnvVariables(
          GetEnvVariablesRequest.newBuilder()
            .setMinimal(com.google.protobuf.Empty.getDefaultInstance())
            .build(),
        )
    // Soft path, as JetBrains Client's: a shell with an empty parent env beats no shell.
    if (response.resultCase != GetEnvVariablesResponse.ResultCase.SUCCESS) {
      log("IJent: no minimal environment, the shell starts without one: ${response.error}")
      return emptyMap()
    }
    return response.success.variablesList
      .mapNotNull { line ->
        val text = line.toStringUtf8()
        val equals = text.indexOf('=')
        if (equals <= 0) null else text.substring(0, equals) to text.substring(equals + 1)
      }
      .toMap()
  }
}

/**
 * JetBrains Client's `LocalOptionsConfigurer.configureStartupOptions` for a shell on the backend's
 * machine: the folder, the command and the env (docs/plans/ijent.md, step 5).
 */
internal object LocalOptionsConfigurer {
  /**
   * [base]'s folder if it is a folder there (or a file's folder), else the default; [base]'s
   * command (empty: none), else the shell path's; the env as `getTerminalEnvironment`. E.g. for no
   * base folder or command, no options set, zsh on a Mac: `[/bin/zsh, --login, -i]` in
   * [projectBasePath] with the minimal env plus `TERM`, `COLORTERM`, `TERMINAL_EMULATOR`,
   * `TERM_SESSION_ID` and `LC_CTYPE`.
   */
  fun configureStartupOptions(
    base: ShellStartupOptions,
    machine: IjentMachine,
    options: TerminalProjectOptions,
    projectBasePath: String?,
    log: (String) -> Unit,
  ): ShellStartupOptions {
    val requested = findValidWorkingDirectory(base.workingDirectory, machine)
    val isRequestedWorkingDirectoryInvalid = base.workingDirectory != null && requested == null
    val workingDirectory = requested ?: defaultStartingDirectory(machine, options, projectBasePath)
    val command =
      fixShellCommand(base.shellCommand.ifEmpty { null }, isRequestedWorkingDirectoryInvalid)
        ?: LocalTerminalStartCommandBuilder.convertShellPathToCommand(
          options.shellPath ?: findDefaultShellPath(machine, log),
          machine,
        )
    return base.copy(
      shellCommand = command,
      workingDirectory = workingDirectory,
      envVariables = terminalEnvironment(base.envVariables, machine, options, log),
    )
  }

  /**
   * `getDefaultStartingDirectory`: the saved starting folder when it is a folder there, else the
   * project's folder on the backend (`getRemoteProjectBaseNioPath`), else the user's home. Ideate
   * has no `TerminalWorkingDirectoryCustomizer`s, which come first in JetBrains Client.
   */
  private fun defaultStartingDirectory(
    machine: IjentMachine,
    options: TerminalProjectOptions,
    projectBasePath: String?,
  ): String =
    options.startingDirectory?.takeIf { machine.isDirectory(it) }
      ?: projectBasePath
      ?: machine.userHome()

  /** An absolute folder there, or a file's folder; else null. */
  private fun findValidWorkingDirectory(path: String?, machine: IjentMachine): String? {
    if (path == null || !path.startsWith("/")) return null
    if (machine.isDirectory(path)) return path
    val parent = path.substringBeforeLast('/', "").ifEmpty { "/" }
    return parent.takeIf { path != "/" && machine.isDirectory(it) }
  }

  /**
   * A stored command with a Unix path is dropped when its folder is gone, as for tabs stored for
   * another machine (JetBrains Client's DevContainer case).
   */
  private fun fixShellCommand(command: List<String>?, isRequestedWorkingDirectoryInvalid: Boolean) =
    if (isRequestedWorkingDirectoryInvalid && command?.firstOrNull()?.isUnixPath() == true) null
    else command

  private fun String.isUnixPath() = startsWith("/") && !startsWith("//")

  /**
   * `TerminalProjectOptionsProvider.findDefaultShellPath`: the first regular file of the minimal
   * env's `SHELL`, `/bin/zsh` on a Mac and `/bin/bash`, else `/bin/sh`.
   */
  private fun findDefaultShellPath(machine: IjentMachine, log: (String) -> Unit): String =
    listOfNotNull(
        machine.minimalEnvironmentVariables(log)["SHELL"],
        "/bin/zsh".takeIf { machine.isMac },
        "/bin/bash",
      )
      .distinct()
      .firstOrNull { machine.isRegularFile(it) } ?: "/bin/sh"

  /**
   * `getTerminalEnvironment`: the minimal env with `EnvironmentRestorer.restoreOverriddenVars`
   * (when the user's options pass the parent's), [baseEnvs], the terminal's own variables, the
   * Mac's `LC_CTYPE`, then the user's env. shortcut: `LC_CTYPE` is always `UTF-8`, the default of
   * IntelliJ's `terminal.character.encoding` advanced setting, which Ideate has no page for; read
   * it when Ideate gets one.
   */
  private fun terminalEnvironment(
    baseEnvs: Map<String, String>,
    machine: IjentMachine,
    options: TerminalProjectOptions,
    log: (String) -> Unit,
  ): Map<String, String> {
    val envs = LinkedHashMap<String, String>()
    if (options.isPassParentEnvs) {
      envs += machine.minimalEnvironmentVariables(log)
      restoreOverriddenVars(envs)
    } else {
      log("Terminal: no parent environment passed")
    }
    envs += baseEnvs
    envs["TERM"] = "xterm-256color"
    envs["COLORTERM"] = "truecolor"
    envs["TERMINAL_EMULATOR"] = "JetBrains-JediTerm"
    envs["TERM_SESSION_ID"] = UUID.randomUUID().toString()
    if (machine.isMac) envs["LC_CTYPE"] = "UTF-8"
    envs += options.envs
    return envs
  }

  /**
   * `EnvironmentRestorer.restoreOverriddenVars`: each `INTELLIJ_ORIGINAL_ENV_<NAME>` goes, and puts
   * its value back as `<NAME>` (an empty value removes `<NAME>`): the backend's launcher overrides
   * some variables and keeps the user's values this way.
   */
  internal fun restoreOverriddenVars(envs: MutableMap<String, String>) {
    for ((name, value) in envs.filterKeys { it.startsWith(RESERVED_ORIGINAL_VARIABLE_PREFIX) }) {
      val originalName = name.removePrefix(RESERVED_ORIGINAL_VARIABLE_PREFIX)
      if (originalName.isEmpty()) continue
      envs.remove(name)
      if (value.isNotEmpty()) envs[originalName] = value else envs.remove(originalName)
    }
  }

  private const val RESERVED_ORIGINAL_VARIABLE_PREFIX = "INTELLIJ_ORIGINAL_ENV_"
}

/** JetBrains Client's `LocalTerminalStartCommandBuilder`. */
internal object LocalTerminalStartCommandBuilder {
  private val LOGIN_CLI_OPTIONS = listOf("--login", "-l")

  /**
   * A shell path as a command, with `--login` and `-i` for bash, zsh and fish unless it has one of
   * them already: `/bin/zsh` → `[/bin/zsh, --login, -i]`, `/bin/bash -l` → `[/bin/bash, -l]`,
   * `/bin/sh` → `[/bin/sh]`. `--login` because a shell on another machine needs a login shell
   * (`isLoginShellNeeded`). A path that is a file there stays one element; anything else is split
   * as `ParametersListUtil.parse` does. JetBrains Client looks for that file on its own disk (a
   * TODO in its code); Ideate asks the backend's machine, where the shell runs (D19): on a phone,
   * `/opt/my shell/zsh` would be split into `[/opt/my, shell/zsh]`.
   */
  fun convertShellPathToCommand(shellPath: String, machine: IjentMachine): List<String> {
    val command =
      if (shellPath.startsWith("/") && machine.isRegularFile(shellPath)) listOf(shellPath)
      else parse(shellPath)
    val shellName = command.firstOrNull()?.substringAfterLast('/') ?: return command
    if (command.any { it in LOGIN_CLI_OPTIONS } || "-i" in command) return command
    return if (shellName in listOf("bash", "zsh", "fish")) command + listOf("--login", "-i")
    else command
  }

  /**
   * `ParametersListUtil.parse(text, keepQuotes = false, supportSingleQuotes = true)`: splits at
   * spaces outside quotes; `\` escapes the next character outside single quotes.
   */
  internal fun parse(text: String): List<String> {
    val parameters = mutableListOf<String>()
    val current = StringBuilder()
    var started = false
    var quote: Char? = null
    var index = 0
    while (index < text.length) {
      val char = text[index]
      when {
        char == '\\' && quote != '\'' && index + 1 < text.length -> {
          current.append(text[++index])
          started = true
        }
        quote != null && char == quote -> quote = null
        quote == null && (char == '"' || char == '\'') -> {
          quote = char
          started = true
        }
        quote == null && char.isWhitespace() -> {
          if (started) parameters += current.toString()
          current.clear()
          started = false
        }
        else -> {
          current.append(char)
          started = true
        }
      }
      index++
    }
    if (started) parameters += current.toString()
    return parameters
  }
}
