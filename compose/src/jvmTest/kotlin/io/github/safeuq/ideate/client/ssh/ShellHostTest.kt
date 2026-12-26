package io.github.safeuq.ideate.client.ssh

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * ShellHost's real scripts, run with this computer's `/bin/sh` in a made-up home folder: a
 * RemoteDev folder with one registered IDE (a fake `remote-dev-server.sh`) and status files.
 */
class ShellHostTest {
  private val home = Files.createTempDirectory("shell-host").toFile()

  @AfterTest fun cleanUp() = home.deleteRecursively().let {}

  /** Runs [command] as `SshSession.execInLoginShell` would, with [home] as `$HOME`. */
  private fun run(command: String): ExecResult {
    val process =
      ProcessBuilder("/bin/sh", "-c", command)
        .apply {
          environment()["HOME"] = home.path
          environment().remove("XDG_CACHE_HOME")
        }
        .start()
    val stdout = process.inputStream.bufferedReader().readText()
    val stderr = process.errorStream.bufferedReader().readText()
    return ExecResult(process.waitFor(), stdout, stderr)
  }

  private val host = ShellHost(::run, systemApplications = home.resolve("SystemApplications").path)

  /** An IDE install whose `remote-dev-server.sh` answers `status` and records `run`. */
  private fun installIde(): File {
    val ide = home.resolve("intellij/idea-IU-263.7307.200").apply { mkdirs() }
    ide
      .resolve("product-info.json")
      .writeText(
        """{"name":"IntelliJ IDEA","version":"2026.3","buildNumber":"263.7307.200","productCode":"IU"}""",
      )
    ide.resolve("bin").mkdirs()
    ide.resolve("bin/remote-dev-server.sh").apply {
      writeText(
        """
        #!/bin/sh
        case "${'$'}1" in
          status) echo "starting…"; echo "STATUS:"; echo "${'$'}#" > "${'$'}HOME/status-arguments"; printf '{"appPid": '; cat "${'$'}HOME/pid" 2>/dev/null || printf 42; printf ', "unattendedMode": true, "backendUnresponsive": false, "idePath": "%s", "joinLink": "tcp://127.0.0.1:5990#jt=x", "projects": []}\n' "${'$'}(cd "${'$'}(dirname "${'$'}0")/.." && pwd -P)" ;;
          run)
            case "${'$'}2" in
              */in-use) echo "The command 'remoteDevHost' requires Remote Development backend"; exit 1 ;;
              */crash) echo "Starting…"; echo "Unrecognized VM option" >&2; exit 1 ;;
              */slow) sleep 3 ;;
              *) echo "run ${'$'}2" > "${'$'}HOME/launched" ;;
            esac ;;
          stop) echo "${'$'}#" > "${'$'}HOME/stop-arguments" ;;
        esac
        """
          .trimIndent(),
      )
      setExecutable(true)
    }
    return ide.canonicalFile
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/360
   *
   * Without a project the launcher gets no path at all: an empty one would be opened as a folder.
   */
  @Test
  fun withoutAProjectTheLauncherGetsNoPath() {
    val ide = installIde()
    val link = File(host.remoteDevDir()).resolve("userProvidedDist/_intellij")
    link.parentFile.mkdirs()
    Files.createSymbolicLink(link.toPath(), ide.toPath())
    assertEquals(true, host.status(ide.path, null)?.isReady)
    assertEquals("1", home.resolve("status-arguments").readText().trim())
    host.stop(ide.path, null)
    assertEquals("1", home.resolve("stop-arguments").readText().trim())

    val logs = host.launch(ide.path, null)
    val launched = home.resolve("launched")
    waitFor { launched.exists() && launched.readText().isNotEmpty() }
    assertEquals("run", launched.readText().trim())
    assertTrue(logs.endsWith("-IU/no-project/log"))
    waitFor { host.launchFailure(logs) != null }
    assertEquals(0, host.launchFailure(logs)?.exitCode)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/360
   *
   * A backend counts only when the launcher's status names the process: one with other settings
   * looks the same in the list of processes.
   */
  @Test
  fun aRunningBackendIsTheOneTheLauncherConfirms() {
    val ide = installIde()
    assertEquals(emptyList(), host.runningBackends(listOf(ide.path)))
    assertFalse(home.resolve("status-arguments").exists(), "asked without a process")

    // `sh run` with a `read` in it: a process that is called as IntelliJ's launcher is.
    val server = ide.resolve("bin/remote-dev-server")
    Files.createSymbolicLink(server.toPath(), File("/bin/sh").toPath())
    home.resolve("run").writeText("read line\n")
    val process = ProcessBuilder(server.path, "run").directory(home).start()
    try {
      assertEquals(emptyList(), host.runningBackends(listOf(ide.path)))
      home.resolve("pid").writeText("${process.pid()}")
      assertEquals(
        listOf(RunningBackend(ide.path, process.pid())),
        host.runningBackends(listOf("/other/ide", ide.path)),
      )
    } finally {
      process.destroy()
    }
  }

  private fun waitFor(condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + 5_000
    while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(20)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/369
   *
   * The remote dev folder is Library/Caches/JetBrains/RemoteDev on a Mac,
   * .cache/JetBrains/RemoteDev elsewhere.
   */
  @Test
  fun readsTheRemoteDevFolder() {
    val remoteDev = File(host.remoteDevDir())
    val expected =
      if (host.os().os == HostOs.Os.MAC) home.resolve("Library/Caches/JetBrains/RemoteDev")
      else home.resolve(".cache/JetBrains/RemoteDev")
    assertEquals(expected.path, remoteDev.path)

    val ide = installIde()
    val link = remoteDev.resolve("userProvidedDist/_intellij").apply { parentFile.mkdirs() }
    Files.createSymbolicLink(link.toPath(), ide.toPath())
    // Not an IDE (no bin/remote-dev-server.sh): skipped.
    remoteDev.resolve("dist/broken").mkdirs()
    assertEquals(
      listOf(InstalledIde(ide.path, link.path, "IU", "263.7307.200", "2026.3", "IntelliJ IDEA")),
      host.installedIdes(),
    )

    val ownPid = ProcessHandle.current().pid()
    remoteDev.resolve("recent").mkdirs()
    remoteDev.resolve("active").mkdirs()
    remoteDev
      .resolve("recent/999999_-1431083394")
      .writeText(statusFile(999999, "/work/xtool", 2000))
    remoteDev.resolve("recent/999998").writeText(statusFile(999998, null, 0))
    remoteDev.resolve("active/$ownPid").writeText(statusFile(ownPid, "/work/smoke", 1000))
    assertEquals(
      listOf(
        RecentProject("/work/xtool", ide.path, 2000, running = false),
        RecentProject("/work/smoke", ide.path, 1000, running = true),
      ),
      host.recentProjects(),
    )

    // The SSH page's refresh: both in one script, the same answers.
    assertEquals(HostProjects(host.recentProjects(), host.installedIdes()), host.projectsAndIdes())

    host.removeRecent("/work/xtool", "IU")
    assertEquals(listOf("/work/smoke"), host.recentProjects().map { it.projectPath })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/369
   *
   * Status and launch go through the installed IDE's own script.
   */
  @Test
  fun statusAndLaunchUseTheIdesScript() {
    val ide = installIde()
    val link =
      File(host.remoteDevDir()).resolve("userProvidedDist/_intellij").apply { parentFile.mkdirs() }
    Files.createSymbolicLink(link.toPath(), ide.toPath())

    val status = host.status(ide.path, "/work/smoke")
    assertEquals(42, status?.appPid)
    assertTrue(status?.isReady == true)

    host.launch(ide.path, "/work/smoke")
    val launched = home.resolve("launched")
    repeat(50) { if (!launched.isFile) Thread.sleep(100) }
    assertEquals("run /work/smoke\n", launched.readText())
    assertTrue(File(HostData.logsDir(host.remoteDevDir(), "IU", "/work/smoke")).isDirectory)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/49
   *
   * A launch that ends early is reported with its exit line and stderr, not waited out.
   */
  @Test
  fun aLaunchThatEndsEarlyIsReported() {
    val ide = installIde()
    val link =
      File(host.remoteDevDir()).resolve("userProvidedDist/_intellij").apply { parentFile.mkdirs() }
    Files.createSymbolicLink(link.toPath(), ide.toPath())

    fun failureOf(project: String): LaunchFailure? {
      val logs = host.launch(ide.path, project)
      // Until the exit line is in: the in-use message comes a moment before it.
      repeat(100) {
        host
          .launchFailure(logs)
          ?.takeIf { it.exitCode != null }
          ?.let {
            return it
          } ?: Thread.sleep(100)
      }
      return null
    }
    // The desktop IDE is open with the same settings: it takes `run`, and the launcher exits 1
    // (IntelliJ 2026.3 on macOS, 2026-11-18).
    val inUse = failureOf("/work/in-use")
    assertEquals(true, inUse?.settingsInUse)
    assertEquals(1, inUse?.exitCode)
    val crash = failureOf("/work/crash")
    assertEquals(LaunchFailure(1, false, "Starting…\nUnrecognized VM option"), crash)
    // Launching again appends to the same logs: only the newest launch counts.
    assertEquals(crash, failureOf("/work/crash"))

    // Still running: no failure, and launch returned without waiting for the backend.
    val started = System.nanoTime()
    val slow = host.launch(ide.path, "/work/slow")
    assertTrue(System.nanoTime() - started < 2_000_000_000L, "launch waited for the backend")
    Thread.sleep(300)
    assertEquals(null, host.launchFailure(slow))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/49
   *
   * Only the newest launch in an appended log counts; lines before its start line are the last
   * launch's.
   */
  @Test
  fun launchFailureReadsOnlyTheNewestLaunch() {
    val start = HostData.LAUNCH_START
    val exit = HostData.LAUNCH_EXIT
    val split = HostData.STDERR_START
    // An earlier launch's end before the newest start line: still starting.
    assertEquals(
      null,
      HostData.launchFailure("$start\nold\n$exit 1\n$start\nbanner\n$split\n$start\n"),
    )
    // The start line was beyond the read end of a long log: every line is this launch's.
    assertEquals(
      LaunchFailure(143, false, "line 199"),
      HostData.launchFailure("line 199\n$exit 143\n$split\n"),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/389
   *
   * The probe picks a remote-dev worker that passes its check.
   */
  @Test
  fun theProbePicksAWorkerThatPassesItsCheck() {
    val workers = File(host.remoteDevDir()).resolve("remote-dev-worker").apply { mkdirs() }
    assertTrue(RemoteHosts.forCommands(::run) is ShellHost)
    // Like Gateway's: HELLO_STDOUT and the test error on stdout, exit 1.
    val worker =
      workers.resolve("remote-dev-worker_0123abcd").apply {
        writeText(
          "#!/bin/sh\necho HELLO_STDOUT\necho HELLO_STDERR >&2\n" +
            "echo '{\"type\":\"error\",\"errorCode\":\"CommandError\",\"data\":\"ERROR_TEST Nothing to worry about\"}'\nexit 1\n",
        )
      }
    assertTrue(RemoteHosts.forCommands(::run) is ShellHost, "not executable yet")
    worker.setExecutable(true)
    val picked = RemoteHosts.forCommands(::run)
    assertTrue(picked is WorkerHost, "$picked")
    assertEquals(host.os(), picked.os())
    assertEquals(host.remoteDevDir(), picked.remoteDevDir())
  }

  /**
   * A macOS app at [app] (`<x>.app`) with product-info.json, and `remote-dev-server.sh` if
   * [backend].
   */
  private fun macApp(app: File, backend: Boolean = true): File {
    val contents = app.resolve("Contents").apply { resolve("Resources").mkdirs() }
    contents
      .resolve("Resources/product-info.json")
      .writeText("""{"buildNumber":"263.1.1","productCode":"GO","version":"2026.3"}""")
    if (backend)
      contents.resolve("bin/remote-dev-server.sh").apply { parentFile.mkdirs() }.writeText("")
    return contents.canonicalFile
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/146
   *
   * Finds mac apps only on mac.
   */
  @Test
  fun findsMacAppsOnlyOnMac() {
    if (host.os().os != HostOs.Os.MAC) return
    // A Toolbox install in a custom folder, named by its channel file; also in ~/Applications
    // through a link, so the same app twice: listed once.
    val toolbox = macApp(home.resolve("Custom/GoLand.app"))
    home
      .resolve("Library/Application Support/JetBrains/Toolbox/channels")
      .apply { mkdirs() }
      .resolve("GO-1.json")
      .writeText(
        """{"channel": {"installationDirectory" : "${home.resolve("Custom/GoLand.app").path}"}}""",
      )
    home.resolve("Applications").mkdirs()
    Files.createSymbolicLink(
      home.resolve("Applications/GoLand.app").toPath(),
      home.resolve("Custom/GoLand.app").toPath(),
    )
    val applications = macApp(home.resolve("Applications/Other IDE.app"))
    // No remote-dev-server.sh (Gateway, Android Studio): dropped.
    macApp(home.resolve("SystemApplications/Gateway.app"), backend = false)
    assertEquals(
      listOf(toolbox.path, applications.path),
      host.installedIdes().map { it.idePath },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/146
   *
   * Lists the IDE's recent projects.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/644
   *
   * With `leavesOutGoneFolders = false` the script doesn't ask for the folders, so a gone one is
   * listed too.
   */
  @Test
  fun listsTheIdesRecentProjects() {
    val ide = installIde()
    val link =
      File(host.remoteDevDir()).resolve("userProvidedDist/_intellij").apply { parentFile.mkdirs() }
    Files.createSymbolicLink(link.toPath(), ide.toPath())
    home.resolve("work/xtool").mkdirs()
    val config =
      if (host.os().os == HostOs.Os.MAC) home.resolve("Library/Application Support/JetBrains")
      else home.resolve(".config/JetBrains")
    config
      .resolve("IntelliJIdea2026.3/options")
      .apply { mkdirs() }
      .resolve("recentProjects.xml")
      .writeText(
        """
        <application><component name="RecentProjectsManager"><option name="additionalInfo"><map>
          <entry key="${'$'}USER_HOME${'$'}/work/xtool">
            <value><RecentProjectMetaInfo><option name="activationTimestamp" value="1000" /><option name="productionCode" value="IU" /></RecentProjectMetaInfo></value>
          </entry>
          <entry key="${'$'}USER_HOME${'$'}/work/gone">
            <value><RecentProjectMetaInfo><option name="activationTimestamp" value="2000" /><option name="productionCode" value="IU" /></RecentProjectMetaInfo></value>
          </entry>
        </map></option></component></application>
        """
          .trimIndent(),
      )
    val expected = listOf(RecentProject(home.resolve("work/xtool").path, ide.path, 1000, false))
    assertEquals(expected, host.projectsAndIdes().recent)
    assertEquals(expected, host.recentProjects())

    val withoutCheck = RemoteHosts.forCommands(::run, leavesOutGoneFolders = false)
    val gone = RecentProject(home.resolve("work/gone").path, ide.path, 2000, false)
    assertEquals(
      (listOf(gone) + expected).toSet(),
      withoutCheck.projectsAndIdes().recent.toSet(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/716
   *
   * A project folder that doesn't answer (a dead network drive) doesn't hold up the list. It is
   * listed, and asked only once.
   */
  @Test
  fun aFolderThatDoesNotAnswerDoesNotHoldUpTheList() {
    val ide = installIde()
    val link =
      File(host.remoteDevDir()).resolve("userProvidedDist/_intellij").apply { parentFile.mkdirs() }
    Files.createSymbolicLink(link.toPath(), ide.toPath())
    val names = listOf("dead", "gone", "with space", "xtool")
    listOf("with space", "xtool").forEach { home.resolve("work/$it").mkdirs() }
    val config =
      if (host.os().os == HostOs.Os.MAC) home.resolve("Library/Application Support/JetBrains")
      else home.resolve(".config/JetBrains")
    config
      .resolve("IntelliJIdea2026.3/options")
      .apply { mkdirs() }
      .resolve("recentProjects.xml")
      .writeText(
        names.joinToString(
          "\n",
          "<application><component name=\"RecentProjectsManager\"><option name=\"additionalInfo\"><map>\n",
          "\n</map></option></component></application>",
        ) {
          """<entry key="${'$'}USER_HOME${'$'}/work/$it">
            <value><RecentProjectMetaInfo><option name="activationTimestamp" value="1000" /><option name="productionCode" value="IU" /></RecentProjectMetaInfo></value>
            </entry>"""
        },
      )
    // Stands in for `[ -d … ]` on the dead drive: notes the question and doesn't answer.
    val check = "[ -d \"${'$'}path\" ]"
    val hangs =
      "case \"${'$'}path\" in */dead) echo asked >> \"${'$'}HOME/asked\"; sleep 20 ;; *) $check ;; esac"
    val slow =
      ShellHost(
        { command ->
          if ("recentProjects.xml" in command) assertTrue(check in command)
          run(command.replace(check, hangs))
        },
        systemApplications = home.resolve("SystemApplications").path,
      )
    repeat(2) {
      val start = System.nanoTime()
      val listed = slow.projectsAndIdes().recent.map { it.projectPath.substringAfterLast('/') }
      assertEquals(setOf("dead", "with space", "xtool"), listed.toSet())
      assertTrue(System.nanoTime() - start < 10_000_000_000, "the list doesn't wait for the folder")
    }
    assertEquals("asked\n", home.resolve("asked").readText())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/146
   *
   * Stop runs the launchers stop.
   */
  @Test
  fun stopRunsTheLaunchersStop() {
    val ide = installIde()
    ide
      .resolve("bin/remote-dev-server.sh")
      .writeText("#!/bin/sh\necho \"$1 $2\" > \"\$HOME/stopped\"\n")
    host.stop(ide.path, "/work/smoke")
    assertEquals("stop /work/smoke\n", home.resolve("stopped").readText())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/369
   *
   * A host lists the folders under a path by name, each with whether it is a project.
   */
  @Test
  fun listsFolders() {
    home.resolve("projects/xtool/.idea").mkdirs()
    home.resolve("projects/empty").mkdirs()
    assertEquals(
      listOf(RemoteFolder("empty", false, false, false), RemoteFolder("xtool", true, false, true)),
      host.listFolders(home.resolve("projects").path),
    )
  }

  private fun statusFile(pid: Long, project: String?, date: Long) =
    """{"appPid": $pid, "unattendedMode": true, "backendUnresponsive": false, "idePath": "${installIdePath()}", "appVersion": "IU-263.7307.200", "projects": [""" +
      (project?.let { """{"projectPath": "$it", "dateLastOpened": $date}""" } ?: "") +
      "]}"

  private fun installIdePath() = home.resolve("intellij/idea-IU-263.7307.200").canonicalPath

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/150
   *
   * Failed command shows plain words.
   */
  @Test
  fun failedCommandShowsPlainWords() {
    val failure =
      assertFailsWith<RemoteHostException> {
        ShellHost.checked(
          ExecResult(3, "", "Problems found loading plugins"),
          "remote-dev-server.sh status",
          "Couldn't check for a running IDE Backend.",
        )
      }
    assertEquals("Couldn't check for a running IDE Backend.", failure.message)
    assertFalse(failure.message!!.contains("exit"))
    assertFalse(failure.message!!.contains("remote-dev-server.sh"))
  }
}
