package io.github.safeuq.ideate.client.session.terminal

import com.jediterm.core.util.TermSize
import com.jediterm.terminal.ProcessTtyConnector
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * JetBrains Client's `LocalTerminalTtyConnector` over an IJent process (its
 * `PtyProcessTtyConnector` part included): JediTerm reads the shell's output and writes the keys
 * through [ProcessTtyConnector]; a resize goes to `ResizePty` (docs/plans/ijent.md, step 4).
 */
internal class LocalTerminalTtyConnector(
  private val process: IjentChildPtyProcessAdapter,
  /** Starts a helper process on the backend's machine (no PTY): `kill -HUP` on close, `ps`. */
  private val startHelper: (List<String>) -> IjentChildPtyProcessAdapter,
  private val log: (String) -> Unit,
) : ProcessTtyConnector(process, Charsets.UTF_8) {
  private val closingActivitiesStarted = AtomicBoolean()

  override fun resize(termSize: TermSize) {
    if (isConnected) process.setWindowSize(termSize.columns, termSize.rows)
  }

  override fun getName() = "Local"

  /**
   * `TerminalUtil.hasRunningCommands`: whether the shell has child processes, by `ps` on the
   * backend's machine. Blocks for up to [PS_COMMAND_TIMEOUT_SECONDS]. No answer counts as none, as
   * `hasRunningCommandsCatching` has it.
   */
  fun hasRunningCommands(): Boolean =
    try {
      // The start too: with no connection it waits as well.
      val output =
        CompletableFuture.supplyAsync {
            startHelper(listOf("ps", "-e", "-o", "ppid,pid"))
              .inputStream
              .bufferedReader()
              .readText()
          }
          .get(PS_COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
      hasChildProcesses(process.remotePid, output)
    } catch (failure: Exception) {
      log("Cannot determine running commands, assuming none ($process): $failure")
      false
    }

  /**
   * `closeSafely`'s `terminateRemotePosixProcess`, off the caller's thread: `kill -HUP <pid>` run
   * by IJent, 5 s for the shell to exit, then `KillProcess`.
   */
  override fun close() {
    if (!closingActivitiesStarted.compareAndSet(false, true) || !process.isAlive) return
    thread(name = "IJent close ${process.remotePid}", isDaemon = true) {
      try {
        startHelper(listOf("kill", "-HUP", process.remotePid.toString()))
        if (!process.waitFor(5, TimeUnit.SECONDS)) {
          log("$process hasn't been terminated by SIGHUP, performing forceful termination")
          process.destroyForcibly()
        }
      } catch (failure: Exception) {
        log("Failed to send SIGHUP to $process: $failure")
        runCatching { process.destroyForcibly() }
      }
    }
  }
}

private const val PS_COMMAND_TIMEOUT_SECONDS = 10L
