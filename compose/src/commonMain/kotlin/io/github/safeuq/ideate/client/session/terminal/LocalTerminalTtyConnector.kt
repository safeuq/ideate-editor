package io.github.safeuq.ideate.client.session.terminal

import com.jediterm.core.util.TermSize
import com.jediterm.terminal.ProcessTtyConnector
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeout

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

  /** The shell's process on the backend's machine. */
  val shellPid: Long
    get() = process.remotePid

  /**
   * What [command] prints on the backend's machine. A helper that hasn't ended after
   * [PS_COMMAND_TIMEOUT_SECONDS] is ended, and this throws.
   */
  suspend fun helperOutput(command: List<String>): String =
    try {
      withTimeout(PS_COMMAND_TIMEOUT_SECONDS * 1_000) {
        runInterruptible(Dispatchers.IO) {
          val helper = startHelper(command)
          try {
            helper.inputStream.bufferedReader().readText()
          } catch (failure: IOException) {
            // The timeout interrupts this thread, and gRPC sends nothing from an interrupted one.
            Thread.interrupted()
            runCatching { helper.destroyForcibly() }
            throw failure
          }
        }
      }
    } catch (timeout: TimeoutCancellationException) {
      throw IOException("No answer from ${command.first()}", timeout)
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

/**
 * The shells one connection runs through IJent, each from its start to its exit. IJent keeps a
 * shell when its client goes, so they are ended before the connection is.
 */
internal class RunningShells {
  private val connectors = ConcurrentHashMap.newKeySet<LocalTerminalTtyConnector>()

  /** The connection is about to end: a shell's exit no longer closes its tab, which is restored. */
  @Volatile
  var isEnding = false
    private set

  fun add(connector: LocalTerminalTtyConnector, exitCode: CompletableFuture<Int>) {
    connectors += connector
    exitCode.whenComplete { _, _ -> connectors -= connector }
  }

  /**
   * Closes every shell and waits for the exits, at most [END_WAIT_NANOS]. JetBrains Client's exit
   * waits for `closeSafely` too, which is `NonCancellable` in the application's scope.
   *
   * shortcut: a shell whose start IJent hasn't answered yet isn't waited for. Count starts too if
   * one is seen to stay.
   */
  fun end() {
    isEnding = true
    val deadline = System.nanoTime() + END_WAIT_NANOS
    while (connectors.isNotEmpty() && System.nanoTime() < deadline) {
      connectors.forEach { it.close() }
      Thread.sleep(20)
    }
  }

  companion object {
    /** The 5 s [LocalTerminalTtyConnector.close] gives a hang-up, and time for `KillProcess`. */
    const val END_WAIT_NANOS = 6_000_000_000L
  }
}

private const val PS_COMMAND_TIMEOUT_SECONDS = 10L
