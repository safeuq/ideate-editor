package io.github.safeuq.ideate.client.session.terminal

import com.jediterm.core.util.TermSize
import com.jediterm.terminal.ProcessTtyConnector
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
  /** Starts a helper process on the backend's machine (no PTY): `kill -HUP` on close. */
  private val startHelper: (List<String>) -> IjentChildPtyProcessAdapter,
  private val log: (String) -> Unit,
) : ProcessTtyConnector(process, Charsets.UTF_8) {
  private val closingActivitiesStarted = AtomicBoolean()

  override fun resize(termSize: TermSize) {
    if (isConnected) process.setWindowSize(termSize.columns, termSize.rows)
  }

  override fun getName() = "Local"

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
