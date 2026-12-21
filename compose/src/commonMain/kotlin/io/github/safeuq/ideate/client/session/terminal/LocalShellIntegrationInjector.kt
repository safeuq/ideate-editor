package io.github.safeuq.ideate.client.session.terminal

import com.google.protobuf.ByteString
import com.intellij.platform.ijent.impl.proto.CloseFileRequest
import com.intellij.platform.ijent.impl.proto.CreateTemporaryEntryRequest
import com.intellij.platform.ijent.impl.proto.CreateTemporaryEntryResponse
import com.intellij.platform.ijent.impl.proto.FileCreationPolicy
import com.intellij.platform.ijent.impl.proto.IjentGrpcGrpc
import com.intellij.platform.ijent.impl.proto.OpenFileRequest
import com.intellij.platform.ijent.impl.proto.Path
import com.intellij.platform.ijent.impl.proto.WriteRequest
import com.intellij.platform.ijent.impl.proto.WriteResponse
import io.grpc.ManagedChannel
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.TimeUnit

/**
 * JetBrains Client's `LocalShellIntegrationInjector.injectShellIntegration` for a shell on the
 * backend's machine (docs/plans/ijent.md, step 5): uploads the shell's integration scripts and
 * points the shell at them. E.g. for zsh, `[/bin/zsh, --login, -i]` keeps its command and gets
 * `ZDOTDIR=/var/folders/…/T/6uel9N/zdotdir`, `JETBRAINS_INTELLIJ_ZSH_DIR=/var/folders/…/T/6uel9N`
 * and the command-block variables (`INTELLIJ_TERMINAL_COMMAND_BLOCKS_REWORKED=1` and the
 * Fig/CodeWhisperer/Amazon Q ones); for bash, `[/bin/bash, --login, -i]` becomes `[/bin/bash,
 * --rcfile, <dir>/bash-integration.bash, -i]` with `LOGIN_SHELL=1`.
 *
 * The scripts are commonMain resources under `shell-integrations/`, copied from intellij-community
 * 263.7307.200 `plugins/terminal/resources/shell-integrations` (the same files JetBrains Client
 * 263.7307.200 ships); `shell-integrations/index.txt` lists them, because a classpath can't list a
 * folder.
 */
internal object LocalShellIntegrationInjector {
  private const val SHELL_INTEGRATIONS_DIR_NAME = "shell-integrations"
  private val LOGIN_CLI_OPTIONS = listOf("--login", "-l")

  /**
   * The uploaded folder per IJent channel and source folder (e.g. `zsh`), as
   * `TransferredContentHolder`.
   */
  private val transferred =
    Collections.synchronizedMap(WeakHashMap<ManagedChannel, MutableMap<String, String>>())

  /**
   * [options] with the integration for its shell (bash, zsh, fish or PowerShell; Ideate is a
   * gen-two terminal, so the blocks variable is `INTELLIJ_TERMINAL_COMMAND_BLOCKS_REWORKED`). A
   * failed upload logs and leaves [options] as they are, as JetBrains Client does.
   */
  fun injectShellIntegration(
    options: ShellStartupOptions,
    machine: IjentMachine,
    log: (String) -> Unit,
  ): ShellStartupOptions {
    val shellExe = options.shellCommand.firstOrNull() ?: return options
    val arguments = options.shellCommand.drop(1).toMutableList()
    val envs = LinkedHashMap(options.envVariables)
    val resultCommand = mutableListOf(shellExe)
    val shellName = shellExe.substringAfterLast('/')
    var integration = false
    var commandBlocks = false
    val rcFile = findRCFile(shellName)
    val remoteRcFilePath = rcFile?.let { transferAndGetRemotePath(it, machine, log) }
    if (remoteRcFilePath != null) {
      when {
        shellName == "bash" -> {
          addBashRcFileArgument(envs, arguments, resultCommand, remoteRcFilePath, machine)
          // remove --login to enable --rcfile sourcing
          if (arguments.removeAll(LOGIN_CLI_OPTIONS)) envs["LOGIN_SHELL"] = "1"
          integration = true
          commandBlocks = true
        }
        shellName == "zsh" -> {
          envs["ZDOTDIR"]
            ?.takeIf { it.isNotEmpty() }
            ?.let { envs["JETBRAINS_INTELLIJ_ORIGINAL_ZDOTDIR"] = it }
          val intellijZDotDir = remoteRcFilePath.substringBeforeLast('/')
          envs["ZDOTDIR"] = intellijZDotDir
          envs["JETBRAINS_INTELLIJ_ZSH_DIR"] = intellijZDotDir.substringBeforeLast('/')
          integration = true
          commandBlocks = true
        }
        shellName == "fish" -> {
          // Fish has no command blocks unless a registry key, off by default, is on.
          resultCommand += "--init-command=source ${posixQuote(remoteRcFilePath)}"
          integration = true
        }
        isPowerShell(shellName) -> {
          resultCommand += arguments
          arguments.clear()
          resultCommand +=
            listOf("-NoExit", "-ExecutionPolicy", "Bypass", "-File", remoteRcFilePath)
          integration = true
          commandBlocks = true
        }
      }
    }
    if (commandBlocks) {
      envs["INTELLIJ_TERMINAL_COMMAND_BLOCKS_REWORKED"] = "1"
      // Fig, CodeWhisperer and Amazon Q start a nested shell without the integration otherwise.
      envs["FIG_TERM"] = "1"
      envs["PROCESS_LAUNCHED_BY_CW"] = "1"
      envs["PROCESS_LAUNCHED_BY_Q"] = "1"
    }
    resultCommand += arguments
    return options.copy(
      shellCommand = resultCommand,
      envVariables = envs,
      shellIntegration = integration,
    )
  }

  private fun findRCFile(shellName: String): String? =
    when {
      shellName == "bash" || shellName == "sh" -> "shell-integrations/bash/bash-integration.bash"
      shellName == "zsh" -> "shell-integrations/zsh/zdotdir/.zshenv"
      shellName == "fish" -> "shell-integrations/fish/fish-integration.fish"
      isPowerShell(shellName) -> "shell-integrations/powershell/powershell-integration.ps1"
      else -> null
    }

  private fun isPowerShell(shellName: String) =
    listOf("powershell", "powershell.exe", "pwsh", "pwsh.exe").any {
      it.equals(shellName, ignoreCase = true)
    }

  /**
   * `transferAndGetRemotePath`: uploads the folder just below `shell-integrations` holding
   * [resource] (e.g. `zsh/` for `shell-integrations/zsh/zdotdir/.zshenv`) into a new IJent
   * temporary folder, once per channel, and answers [resource]'s path there. A cached folder whose
   * file is gone (a temp cleanup) is uploaded again, as `incrementalWalkingTransfer` would.
   */
  private fun transferAndGetRemotePath(
    resource: String,
    machine: IjentMachine,
    log: (String) -> Unit,
  ): String? {
    val baseName = resource.removePrefix("$SHELL_INTEGRATIONS_DIR_NAME/").substringBefore('/')
    val relativePath = resource.removePrefix("$SHELL_INTEGRATIONS_DIR_NAME/$baseName/")
    return try {
      val folders = transferred.getOrPut(machine.channel) { Collections.synchronizedMap(HashMap()) }
      val cached = folders[baseName]?.takeIf { machine.isRegularFile("$it/$relativePath") }
      val remoteBase =
        cached
          ?: run {
            val started = System.nanoTime()
            val folder = upload(baseName, machine.channel)
            val millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
            log("Terminal: shell integration $baseName uploaded in ${millis}ms")
            folders[baseName] = folder
            folder
          }
      "$remoteBase/$relativePath"
    } catch (failure: Exception) {
      log("Terminal: unable to upload shell integration $baseName: $failure")
      null
    }
  }

  /** Writes every listed file under `shell-integrations/<baseName>/` into a new temp folder. */
  private fun upload(baseName: String, channel: ManagedChannel): String {
    val stub = { IjentGrpcGrpc.newBlockingStub(channel).withDeadlineAfter(30, TimeUnit.SECONDS) }
    val created =
      stub()
        .createTemporaryEntry(
          CreateTemporaryEntryRequest.newBuilder()
            .setIsDirectory(true)
            .setDeleteOnExit(true)
            .build(),
        )
    check(created.resultCase == CreateTemporaryEntryResponse.ResultCase.SUCCESS_PATH) {
      "no temporary folder: $created"
    }
    val folder = created.successPath.path
    for (file in files().filter { it.startsWith("$baseName/") }) {
      val bytes = resource("$SHELL_INTEGRATIONS_DIR_NAME/$file")
      val opened =
        stub()
          .openFile(
            OpenFileRequest.newBuilder()
              .setPath(Path.newBuilder().setPath("$folder/${file.removePrefix("$baseName/")}"))
              .setWrite(true)
              .setTruncate(true)
              .setCreationPolicy(FileCreationPolicy.ALLOW_CREATE)
              .setCreateParents(true)
              .build(),
          )
      check(opened.hasOpenedFileId()) { "can't open $file: ${opened.errorMessage}" }
      try {
        var position = 0
        while (position < bytes.size) {
          val written =
            stub()
              .write(
                WriteRequest.newBuilder()
                  .setOpenedFileId(opened.openedFileId)
                  .setPosition(position.toLong())
                  .setData(ByteString.copyFrom(bytes, position, bytes.size - position))
                  .build(),
              )
          check(written.resultCase == WriteResponse.ResultCase.BYTES_WRITTEN) {
            "can't write $file: $written"
          }
          position += written.bytesWritten
        }
      } finally {
        stub().closeFile(CloseFileRequest.newBuilder().setOpenedFileId(opened.openedFileId).build())
      }
    }
    return folder
  }

  /** The bundled files, relative to `shell-integrations/`, e.g. `zsh/zdotdir/.zshenv`. */
  internal fun files(): List<String> =
    String(resource("$SHELL_INTEGRATIONS_DIR_NAME/index.txt")).lines().filter { it.isNotBlank() }

  private fun resource(path: String): ByteArray =
    checkNotNull(LocalShellIntegrationInjector::class.java.classLoader.getResourceAsStream(path)) {
        "Missing resource $path"
      }
      .use { it.readBytes() }

  /**
   * `--rcfile <ours>`; a user's own `--rcfile X` goes to `JEDITERM_USER_RCFILE` for ours to source.
   */
  private fun addBashRcFileArgument(
    envs: MutableMap<String, String>,
    arguments: MutableList<String>,
    result: MutableList<String>,
    rcFilePath: String,
    machine: IjentMachine,
  ) {
    result += listOf("--rcfile", rcFilePath)
    val index = arguments.indexOf("--rcfile")
    if (index < 0) return
    arguments.removeAt(index)
    if (index < arguments.size) {
      val userRcFile = expandUserHome(arguments.removeAt(index), machine)
      // do not set the same RC file path to avoid sourcing recursion
      if (userRcFile != rcFilePath) envs["JEDITERM_USER_RCFILE"] = userRcFile
    }
  }

  /**
   * `OSAgnosticPathUtil.expandUserHome` with the home of the backend's machine, where the shell
   * reads the file (D19; JetBrains Client uses its own home): `~/x` → `/Users/me/x`.
   */
  private fun expandUserHome(path: String, machine: IjentMachine) =
    when {
      path == "~" -> machine.userHome()
      path.startsWith("~/") -> machine.userHome() + path.substring(1)
      else -> path
    }

  /** `CommandLineUtil.posixQuote`: in single quotes when it has a shell-unsafe character. */
  internal fun posixQuote(text: String) =
    if (text.isEmpty() || text.any { it in SHELL_UNSAFE_CHARACTERS })
      "'" + text.replace("'", "'\"'\"'") + "'"
    else text

  private const val SHELL_UNSAFE_CHARACTERS = "|&;<>()$`\\\"' \t\n*?[#~=%"
}
