package io.github.safeuq.ideate.client.session.terminal

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * IntelliJ's `ProcessPortsWatcherImpl` (platform/execution-impl,
 * com.intellij.execution.portsWatcher) with `PortListeningOptions.INCLUDE_CHILDREN`: looks for the
 * TCP ports the programs started from the shell [shellPid] listen on, and gives them to [onPorts]
 * when they change, e.g. `[8080]` after `python3 -m http.server 8080`. The shell's own ports don't
 * count.
 *
 * [output] runs a command on the backend's machine and answers its standard output. IntelliJ reads
 * Linux's `/proc` through its file API; Ideate has none over IJent, so `ls` and `cat` do it.
 */
internal class ProcessPortsWatcher(
  private val shellPid: Long,
  private val isMac: Boolean,
  private val output: suspend (List<String>) -> String,
  private val onPorts: (Set<Int>) -> Unit,
  private val log: (String) -> Unit,
) {
  private val resets = Channel<Unit>(Channel.CONFLATED)

  private var caretLine = -1L

  /**
   * The backend's machine doesn't tell its ports, so [watch] ends instead of asking again.
   * Deviation D93 (docs/deviations.md).
   */
  private var hidden = false

  /**
   * The caret is on [line] now, counted from the first line ever printed. On another line than
   * before, the next look comes soon again (`resetWatcherOnCursorLineChange`). From one thread.
   */
  fun caretAt(line: Long) {
    if (line == caretLine) return
    caretLine = line
    resets.trySend(Unit)
  }

  /** Looks for ports until the caller's coroutine is cancelled, or the machine refuses. */
  suspend fun watch() {
    var step = 0
    var current = emptySet<Int>()
    while (!hidden) {
      val reset = withTimeoutOrNull(BACKOFF_MS[step]) { resets.receive() } != null
      step = if (reset) 0 else (step + 1).coerceAtMost(BACKOFF_MS.lastIndex)
      val ports =
        try {
          scanPortsOnce()
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (failure: Exception) {
          log("Failed to scan the terminal's ports: $failure")
          emptySet()
        }
      if (ports != current) {
        current = ports
        onPorts(ports)
      }
      delay(1_000)
    }
  }

  internal suspend fun scanPortsOnce(): Set<Int> {
    val pids = childPids(shellPid, output(listOf("ps", "-eo", "pid,ppid")))
    if (pids.isEmpty()) return emptySet()
    // One lsof for all processes; IntelliJ starts one for each.
    if (isMac) return macPorts(output(listOf("lsof", "-Pan", "-p", pids.joinToString(","), "-i")))
    val sockets = linuxSockets(output(listOf("ls", "-l") + pids.map { "/proc/$it/fd" }))
    if (sockets.isEmpty()) return emptySet()
    val table = output(listOf("sh", "-c", READ_PORTS))
    // Android doesn't let apps read it (Termux). An empty answer can also be a cut connection.
    if (REFUSED in table) {
      hidden = true
      log("The terminal's ports aren't shown: /proc/net/tcp can't be read")
    }
    return linuxPorts(table, sockets)
  }

  private companion object {
    const val REFUSED = "refused"
    const val READ_PORTS = "cat /proc/net/tcp || echo $REFUSED; cat /proc/net/tcp6"

    /** `exponentialBackoffCounters`. */
    val BACKOFF_MS = longArrayOf(0, 0, 2000, 2000, 4000, 7000, 14000, 30000, 60000)
  }
}

private val SPACES = Regex("\\s+")

/** The processes below [parent], at any depth, in the output of `ps -eo pid,ppid`. */
internal fun childPids(parent: Long, processes: String): Set<Long> {
  val children =
    processes
      .lineSequence()
      .mapNotNull { line ->
        val (pid, ppid) =
          line.trim().split(SPACES).takeIf { it.size == 2 } ?: return@mapNotNull null
        (ppid.toLongOrNull() ?: return@mapNotNull null) to
          (pid.toLongOrNull() ?: return@mapNotNull null)
      }
      .groupBy({ it.first }, { it.second })
  val found = LinkedHashSet<Long>()
  val waiting = ArrayDeque(listOf(parent))
  while (waiting.isNotEmpty()) {
    for (pid in children[waiting.removeFirst()].orEmpty()) if (found.add(pid)) waiting += pid
  }
  return found - parent
}

// e.g. `Python 48684 me 3u IPv4 0xd1e5 0t0 TCP 127.0.0.1:8000 (LISTEN)`
private val MAC_LISTENING = Regex("TCP\\s+(?:\\d{1,3}(?:\\.\\d{1,3}){3}|\\*):(\\d+) \\(LISTEN\\)")

/** The ports in the output of `lsof -Pan -i` (`MAC_TCP_LISTENING_PORTS_REGEX`). */
internal fun macPorts(openFiles: String): Set<Int> =
  MAC_LISTENING.findAll(openFiles)
    .mapNotNull { it.groupValues[1].toIntOrNull()?.takeIf { port -> port in 1..65535 } }
    .toSet()

private val SOCKET = Regex("socket:\\[(\\d+)]")

/** The socket numbers in `ls -l /proc/<pid>/fd`, e.g. 12345 of `3 -> socket:[12345]`. */
internal fun linuxSockets(links: String): Set<String> =
  SOCKET.findAll(links).map { it.groupValues[1] }.toSet()

/**
 * The listening ports of [sockets] in `/proc/net/tcp` and `tcp6`, e.g. 8080 of ` 0: 0100007F:1F90
 * 00000000:0000 0A 00000000:00000000 00:00000000 00000000 1000 0 12345 1 …`: the second column is
 * the address, the fourth the state (0A listens), the tenth the socket.
 */
internal fun linuxPorts(table: String, sockets: Set<String>): Set<Int> =
  table
    .lineSequence()
    .mapNotNull { line ->
      val columns = line.trim().split(SPACES)
      if (columns.size < 10 || columns[3] != "0A" || columns[9] !in sockets) null
      else columns[1].substringAfterLast(':').toIntOrNull(16)
    }
    .toSet()
