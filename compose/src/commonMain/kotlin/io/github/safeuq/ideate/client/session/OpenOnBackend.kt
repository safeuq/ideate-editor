package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.session.terminal.IjentChildPtyProcessAdapter
import io.github.safeuq.ideate.client.session.terminal.IjentMachine
import io.github.safeuq.ideate.client.ssh.ExecResult
import io.github.safeuq.ideate.client.ssh.HostData
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Asks the running backend [backendPid] to open [projectPath], as Gateway does over SSH: its
 * launcher's `run` hands the project to the backend that is already there and exits with 0. The
 * launcher is in the IDE that IJent (process [ijentPid]) was started from, e.g.
 * `/opt/idea/lib/ijent/ijent-aarch64-unknown-linux-musl-release` gives
 * `/opt/idea/bin/remote-dev-server.sh`. A launcher with other settings would start a second
 * backend, so `status` must name this one first. [run] gets an argument list, so no shell reads the
 * path. Throws when any step fails.
 */
internal fun openOnBackend(
  projectPath: String,
  ijentPid: Long,
  backendPid: Long,
  isMac: Boolean,
  isDirectory: (String) -> Boolean,
  run: (List<String>) -> ExecResult,
) {
  check(isDirectory(projectPath)) { "No folder $projectPath" }
  val executable =
    run(
        if (isMac) listOf("/bin/ps", "-o", "comm=", "-p", "$ijentPid")
        else listOf("readlink", "/proc/$ijentPid/exe"),
      )
      .stdout
      .trim()
  check(IJENT_FOLDER in executable) { "IJent runs from $executable, not from an IDE" }
  val launcher = executable.substringBeforeLast(IJENT_FOLDER) + "/bin/remote-dev-server.sh"
  val status =
    HostData.statusCommandOutput(run(listOf(launcher, "status", projectPath)).stdout)
      ?.let(HostData::status)
  check(status?.appPid == backendPid) {
    "$launcher finds backend ${status?.appPid}, connected to $backendPid"
  }
  val launched = run(listOf(launcher, "run", projectPath))
  check(launched.exitCode == 0) {
    "$launcher run ended with ${launched.exitCode}: ${launched.stdout.trim().takeLast(500)}"
  }
}

/** Runs [command] on the backend's machine with stderr on stdout; stopped after 3 minutes. */
internal fun IjentMachine.execute(command: List<String>): ExecResult {
  val process =
    IjentChildPtyProcessAdapter.start(
      channel,
      command,
      workingDirectory = null,
      environment = emptyMap(),
      ptySize = null,
    )
  val output = CompletableFuture.supplyAsync { process.inputStream.readBytes().decodeToString() }
  if (!process.waitFor(LAUNCH_MINUTES, TimeUnit.MINUTES)) {
    process.destroy()
    error("$command didn't end in $LAUNCH_MINUTES minutes")
  }
  return ExecResult(process.exitValue(), output.get(10, TimeUnit.SECONDS), "")
}

private const val IJENT_FOLDER = "/lib/ijent/"

/** As the SSH page waits for a backend. */
private const val LAUNCH_MINUTES = 3L
