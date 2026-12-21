package io.github.safeuq.ideate.client.session.terminal

import com.google.protobuf.ByteString
import com.intellij.platform.ijent.impl.proto.CloseFileRequest
import com.intellij.platform.ijent.impl.proto.CloseFileResponse
import com.intellij.platform.ijent.impl.proto.CreateTemporaryEntryRequest
import com.intellij.platform.ijent.impl.proto.CreateTemporaryEntryResponse
import com.intellij.platform.ijent.impl.proto.EnvVariables
import com.intellij.platform.ijent.impl.proto.FileInfo
import com.intellij.platform.ijent.impl.proto.FileType
import com.intellij.platform.ijent.impl.proto.GetEnvVariablesRequest
import com.intellij.platform.ijent.impl.proto.GetEnvVariablesResponse
import com.intellij.platform.ijent.impl.proto.IjentGrpcGrpc
import com.intellij.platform.ijent.impl.proto.Nothing as ProtoNothing
import com.intellij.platform.ijent.impl.proto.OpenFileRequest
import com.intellij.platform.ijent.impl.proto.OpenFileResponse
import com.intellij.platform.ijent.impl.proto.Path
import com.intellij.platform.ijent.impl.proto.StatRequest
import com.intellij.platform.ijent.impl.proto.StatResult
import com.intellij.platform.ijent.impl.proto.WriteRequest
import com.intellij.platform.ijent.impl.proto.WriteResponse
import com.jediterm.core.util.TermSize
import io.grpc.InsecureChannelCredentials
import io.grpc.InsecureServerCredentials
import io.grpc.ManagedChannel
import io.grpc.Server
import io.grpc.okhttp.OkHttpChannelBuilder
import io.grpc.okhttp.OkHttpServerBuilder
import io.grpc.stub.StreamObserver
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * The shell's start options as JetBrains Client's `ReworkedLocalTerminalRunner` builds them
 * (docs/plans/ijent.md, step 5), against a local gRPC server answering IJent's file and env calls
 * for a Mac backend whose user's shell is zsh.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/492
 */
class ReworkedLocalTerminalRunnerTest {
  private val ijent = FakeIjentMachine()
  private val server: Server =
    OkHttpServerBuilder.forPort(0, InsecureServerCredentials.create())
      .addService(ijent)
      .build()
      .start()
  private val channel: ManagedChannel =
    OkHttpChannelBuilder.forAddress("127.0.0.1", server.port, InsecureChannelCredentials.create())
      .build()
  private val machine = IjentMachine(channel, "darwin")
  private val logLines = CopyOnWriteArrayList<String>()
  private val customizeRequests = CopyOnWriteArrayList<JsonObject>()
  private var projectOptions: JsonElement? = null

  /** The backend's customization as seen in JetBrains Client's start: it adds `SSH_AUTH_SOCK`. */
  private val backend =
    TerminalStartupBackend(
      projectOptions = { projectOptions },
      customizeExecOptions = { request ->
        customizeRequests += request
        JsonObject(
          mapOf(
            "shellCommand" to request.getValue("shellCommand"),
            "envVariables" to
              JsonObject(
                request.getValue("envVariables").jsonObject +
                  ("SSH_AUTH_SOCK" to JsonPrimitive("/private/tmp/ssh-agent.sock")),
              ),
          ),
        )
      },
      projectBasePath = { "/Users/me/project" },
    )
  private val newTab = ShellStartupOptions(emptyList(), null, emptyMap(), TermSize(120, 30))

  @AfterTest
  fun stop() {
    channel.shutdownNow()
    server.shutdownNow()
  }

  private fun configure(base: ShellStartupOptions = newTab) =
    ReworkedLocalTerminalRunner(machine, backend) { logLines += it }.configureStartupOptions(base)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A new tab starts as JetBrains Client 263.7307.200's did on 2026-12-21: `[/bin/zsh, --login,
   * -i]` in the project's folder, with the same env keys, `ZDOTDIR` in the uploaded zsh folder, and
   * `.zshenv` there byte for byte the bundled one.
   */
  @Test
  fun aNewTabStartsAsJetBrainsClientDid() {
    val options = configure()

    assertEquals(listOf("/bin/zsh", "--login", "-i"), options.shellCommand)
    assertEquals("/Users/me/project", options.workingDirectory)
    assertEquals(
      setOf(
        "PATH",
        "JETBRAINS_INTELLIJ_ZSH_DIR",
        "SHELL",
        "ZDOTDIR",
        "INTELLIJ_TERMINAL_COMMAND_BLOCKS_REWORKED",
        "FIG_TERM",
        "TERM",
        "PROCESS_LAUNCHED_BY_Q",
        "TERMINAL_EMULATOR",
        "SSH_AUTH_SOCK",
        "PROCESS_LAUNCHED_BY_CW",
        "TERM_SESSION_ID",
        "COLORTERM",
        "LC_CTYPE",
      ),
      options.envVariables.keys,
    )
    val zshDir = options.envVariables.getValue("JETBRAINS_INTELLIJ_ZSH_DIR")
    assertTrue(zshDir.startsWith(FakeIjentMachine.TEMP), zshDir)
    assertEquals("$zshDir/zdotdir", options.envVariables["ZDOTDIR"])
    assertEquals("xterm-256color", options.envVariables["TERM"])
    assertEquals("UTF-8", options.envVariables["LC_CTYPE"])
    assertEquals("/bin/zsh", options.envVariables["SHELL"])
    assertEquals("/usr/bin:/bin", options.envVariables["PATH"])
    assertEquals(
      bundled("zsh/zdotdir/.zshenv"),
      ijent.files["$zshDir/zdotdir/.zshenv"]?.toString(Charsets.UTF_8),
    )
    assertEquals(
      LocalShellIntegrationInjector.files().count { it.startsWith("zsh/") },
      ijent.files.keys.count { it.startsWith(zshDir) },
    )
    val request = customizeRequests.single()
    assertEquals(JsonPrimitive(true), request["shellIntegrationAvailable"])
    assertEquals(JsonPrimitive("/Users/me/project"), request["workingDirectory"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The zsh folder goes up once per IJent: a second tab uses the same folder.
   */
  @Test
  fun theScriptsUploadOncePerIjent() {
    val first = configure().envVariables.getValue("ZDOTDIR")
    val second = configure().envVariables.getValue("ZDOTDIR")

    assertEquals(first, second)
    assertEquals(1, ijent.temporaryFolders.get())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * bash gets `--rcfile` with the uploaded script instead of `--login`, and `LOGIN_SHELL=1`.
   */
  @Test
  fun bashGetsTheRcfileInsteadOfLogin() {
    projectOptions = Json.parseToJsonElement("""{"shellPath":"/bin/bash","envData":null}""")

    val options = configure()

    val rcFile = options.shellCommand[2]
    assertEquals(listOf("/bin/bash", "--rcfile", rcFile, "-i"), options.shellCommand)
    assertTrue(rcFile.endsWith("/bash-integration.bash"), rcFile)
    assertEquals("1", options.envVariables["LOGIN_SHELL"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * fish sources the uploaded script through `--init-command` and has an integration, but no
   * command blocks (those need a registry key that is off by default).
   */
  @Test
  fun fishGetsAnInitCommandWithoutCommandBlocks() {
    ijent.regularFiles += "/opt/homebrew/bin/fish"
    projectOptions = Json.parseToJsonElement("""{"shellPath":"/opt/homebrew/bin/fish"}""")

    val options = configure()

    val initCommand = options.shellCommand[1]
    assertEquals(
      listOf("/opt/homebrew/bin/fish", initCommand, "--login", "-i"),
      options.shellCommand,
    )
    assertTrue(
      initCommand.matches(Regex("--init-command=source /\\S+/fish-integration\\.fish")),
      initCommand,
    )
    assertEquals(null, options.envVariables["INTELLIJ_TERMINAL_COMMAND_BLOCKS_REWORKED"])
    assertEquals(JsonPrimitive(true), customizeRequests.single()["shellIntegrationAvailable"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * D19: a shell path with a space that is a file on the backend's machine stays one argument.
   * JetBrains Client checks its own disk, where `/opt/my shell/zsh` isn't, and splits it.
   */
  @Test
  fun aSpacedShellPathOnTheBackendStaysOneArgument() {
    ijent.regularFiles += "/opt/my shell/zsh"
    projectOptions = Json.parseToJsonElement("""{"shellPath":"/opt/my shell/zsh"}""")

    assertEquals(listOf("/opt/my shell/zsh", "--login", "-i"), configure().shellCommand)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * D19: a user's `--rcfile ~/x` is expanded with the backend user's home, where bash reads it.
   */
  @Test
  fun aUsersRcfileExpandsWithTheBackendsHome() {
    projectOptions =
      Json.parseToJsonElement("""{"shellPath":"/bin/bash --rcfile ~/.bashrc_extra"}""")

    val options = configure()

    assertEquals(
      "${FakeIjentMachine.HOME}/.bashrc_extra",
      options.envVariables["JEDITERM_USER_RCFILE"],
    )
    assertEquals(listOf("/bin/bash", "--rcfile"), options.shellCommand.take(2))
    assertEquals(listOf("-i"), options.shellCommand.drop(3))
    assertEquals("1", options.envVariables["LOGIN_SHELL"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The project's options: the starting folder when it is one, and the user's env last.
   * `isPassParentEnvs = false` leaves out the minimal env.
   */
  @Test
  fun theProjectsOptionsApply() {
    ijent.directories += "/Users/me/project/sub"
    projectOptions =
      Json.parseToJsonElement(
        """
        |{"startingDirectory":"/Users/me/project/sub","shellPath":null,
        |"envData":{"envs":{"JAVA_HOME":"/opt/jdk","TERM":"dumb"},"isPassParentEnvs":false}}
        """
          .trimMargin(),
      )

    val options = configure()

    assertEquals("/Users/me/project/sub", options.workingDirectory)
    assertEquals("/opt/jdk", options.envVariables["JAVA_HOME"])
    assertEquals("dumb", options.envVariables["TERM"])
    assertEquals(null, options.envVariables["PATH"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * `EnvironmentRestorer`: `INTELLIJ_ORIGINAL_ENV_<NAME>` puts the user's value of `<NAME>` back;
   * an empty one removes `<NAME>`.
   */
  @Test
  fun overriddenVariablesAreRestored() {
    val envs =
      mutableMapOf(
        "PATH" to "/launcher/bin",
        "INTELLIJ_ORIGINAL_ENV_PATH" to "/usr/bin:/bin",
        "JAVA_TOOL_OPTIONS" to "-Xmx1g",
        "INTELLIJ_ORIGINAL_ENV_JAVA_TOOL_OPTIONS" to "",
        "INTELLIJ_ORIGINAL_ENV_" to "kept",
      )

    LocalOptionsConfigurer.restoreOverriddenVars(envs)

    assertEquals(mapOf("PATH" to "/usr/bin:/bin", "INTELLIJ_ORIGINAL_ENV_" to "kept"), envs)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A failed upload logs and starts the shell without the integration, as JetBrains Client does.
   */
  @Test
  fun aFailedUploadStartsTheShellWithoutIntegration() {
    ijent.failTemporaryFolders = true

    val options = configure()

    assertEquals(listOf("/bin/zsh", "--login", "-i"), options.shellCommand)
    assertEquals(null, options.envVariables["ZDOTDIR"])
    assertEquals(null, options.envVariables["INTELLIJ_TERMINAL_COMMAND_BLOCKS_REWORKED"])
    assertEquals(JsonPrimitive(false), customizeRequests.single()["shellIntegrationAvailable"])
    assertTrue(logLines.any { it.startsWith("Terminal: unable to upload shell integration zsh") })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The backend's customization replaces the command and env; without a project kernel the options
   * stay.
   */
  @Test
  fun theBackendsCustomizationReplacesCommandAndEnv() {
    val replaced =
      ReworkedLocalTerminalRunner(
          machine,
          TerminalStartupBackend(
            projectOptions = { null },
            customizeExecOptions = {
              JsonObject(
                mapOf(
                  "shellCommand" to JsonArray(listOf(JsonPrimitive("/bin/sh"))),
                  "envVariables" to JsonObject(mapOf("A" to JsonPrimitive("1"))),
                ),
              )
            },
            projectBasePath = { "/Users/me/project" },
          ),
        ) {}
        .configureStartupOptions(newTab)
    assertEquals(listOf("/bin/sh"), replaced.shellCommand)
    assertEquals(mapOf("A" to "1"), replaced.envVariables)

    val kept =
      ReworkedLocalTerminalRunner(
          machine,
          TerminalStartupBackend({ null }, { null }, { "/Users/me/project" }),
        ) {}
        .configureStartupOptions(newTab)
    assertEquals(listOf("/bin/zsh", "--login", "-i"), kept.shellCommand)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * `ParametersListUtil.parse` and `CommandLineUtil.posixQuote` as JetBrains Client uses them.
   */
  @Test
  fun commandsSplitAndQuoteAsJetBrainsClient() {
    assertEquals(
      listOf("/bin/bash", "--rcfile", "my rc", "it's"),
      LocalTerminalStartCommandBuilder.parse("""/bin/bash  --rcfile "my rc" 'it'\''s'"""),
    )
    assertEquals(
      "/tmp/abc/fish.fish",
      LocalShellIntegrationInjector.posixQuote("/tmp/abc/fish.fish"),
    )
    assertEquals("'/tmp/a b'", LocalShellIntegrationInjector.posixQuote("/tmp/a b"))
  }

  private fun bundled(path: String) =
    javaClass.classLoader.getResource("shell-integrations/$path")!!.readText()
}

/**
 * IJent's file and env calls for a Mac backend: `/bin/zsh`, `/bin/bash`, `/bin/sh` and
 * [regularFiles] are files, `/Users/me/project` and [directories] are folders, the user's home is
 * [HOME], the minimal env is `SHELL=/bin/zsh` and `PATH` as the backend's launcher overrides it.
 * Written files land in [files].
 */
private class FakeIjentMachine : IjentGrpcGrpc.IjentGrpcImplBase() {
  val regularFiles =
    ConcurrentHashMap.newKeySet<String>().apply {
      addAll(listOf("/bin/zsh", "/bin/bash", "/bin/sh"))
    }
  val directories = ConcurrentHashMap.newKeySet<String>().apply { add("/Users/me/project") }
  val files = ConcurrentHashMap<String, ByteArray>()
  val temporaryFolders = AtomicLong()
  @Volatile var failTemporaryFolders = false
  private val opened = ConcurrentHashMap<Long, Pair<String, ByteArrayOutputStream>>()
  private val ids = AtomicLong()

  override fun stat(request: StatRequest, response: StreamObserver<StatResult>) {
    val path = request.path.path.path
    val type =
      when {
        path in regularFiles || files.containsKey(path) -> FileType.REGULAR
        path in directories -> FileType.DIRECTORY
        else -> null
      }
    response.onNext(
      if (type == null) StatResult.getDefaultInstance()
      else StatResult.newBuilder().setFileInfo(FileInfo.newBuilder().setType(type)).build(),
    )
    response.onCompleted()
  }

  override fun getUserHome(request: ProtoNothing, response: StreamObserver<Path>) {
    response.onNext(Path.newBuilder().setPath(HOME).build())
    response.onCompleted()
  }

  override fun getEnvVariables(
    request: GetEnvVariablesRequest,
    response: StreamObserver<GetEnvVariablesResponse>,
  ) {
    check(request.hasMinimal()) { "Only the minimal env: $request" }
    val variables =
      listOf(
          "PATH=/launcher/bin",
          "INTELLIJ_ORIGINAL_ENV_PATH=/usr/bin:/bin",
          "SHELL=/bin/zsh",
          "NO_EQUALS",
        )
        .map(ByteString::copyFromUtf8)
    response.onNext(
      GetEnvVariablesResponse.newBuilder()
        .setSuccess(EnvVariables.newBuilder().addAllVariables(variables))
        .build(),
    )
    response.onCompleted()
  }

  override fun createTemporaryEntry(
    request: CreateTemporaryEntryRequest,
    response: StreamObserver<CreateTemporaryEntryResponse>,
  ) {
    check(request.isDirectory)
    val answer = CreateTemporaryEntryResponse.newBuilder()
    if (failTemporaryFolders) {
      answer.setErrorPermissionDenied(Path.newBuilder().setPath(TEMP))
    } else {
      val folder = "$TEMP/${temporaryFolders.incrementAndGet()}"
      directories += folder
      answer.setSuccessPath(Path.newBuilder().setPath(folder))
    }
    response.onNext(answer.build())
    response.onCompleted()
  }

  override fun openFile(request: OpenFileRequest, response: StreamObserver<OpenFileResponse>) {
    check(request.write && request.createParents)
    val id = ids.incrementAndGet()
    opened[id] = request.path.path to ByteArrayOutputStream()
    response.onNext(OpenFileResponse.newBuilder().setOpenedFileId(id).build())
    response.onCompleted()
  }

  override fun write(request: WriteRequest, response: StreamObserver<WriteResponse>) {
    val (_, bytes) = opened.getValue(request.openedFileId)
    check(request.position == bytes.size().toLong())
    // Takes at most 1,000 bytes per call, so the writer has to loop as with a real IJent.
    val chunk = request.data.substring(0, minOf(1_000, request.data.size()))
    chunk.writeTo(bytes)
    response.onNext(WriteResponse.newBuilder().setBytesWritten(chunk.size()).build())
    response.onCompleted()
  }

  override fun closeFile(request: CloseFileRequest, response: StreamObserver<CloseFileResponse>) {
    val (path, bytes) = opened.remove(request.openedFileId)!!
    files[path] = bytes.toByteArray()
    response.onNext(CloseFileResponse.getDefaultInstance())
    response.onCompleted()
  }

  companion object {
    const val TEMP = "/var/folders/zm/T"
    const val HOME = "/Users/backend"
  }
}
