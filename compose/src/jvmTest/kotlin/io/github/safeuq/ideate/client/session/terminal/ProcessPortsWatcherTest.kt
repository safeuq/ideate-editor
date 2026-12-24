package io.github.safeuq.ideate.client.session.terminal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** [ProcessPortsWatcher], with the output of the real commands as the backend's machine. */
class ProcessPortsWatcherTest {
  private val processes = "  PID  PPID\n  100     1\n  200   100\n  300   200\n  400     1\n"

  /**
   * On a Mac only the ports of the programs below the shell count, not another shell's.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/493
   */
  @Test
  fun findsPortsOnAMac() = runBlocking {
    val commands = mutableListOf<List<String>>()
    val watcher =
      ProcessPortsWatcher(
        shellPid = 100,
        isMac = true,
        output = { command ->
          commands += command
          if (command.first() == "ps") processes
          else
            "COMMAND PID USER FD TYPE DEVICE SIZE/OFF NODE NAME\n" +
              "Python 300 me 3u IPv4 0xd1 0t0 TCP 127.0.0.1:8000 (LISTEN)\n" +
              "java 200 me 4u IPv4 0xd2 0t0 TCP *:9000 (LISTEN)\n" +
              "java 200 me 5u IPv4 0xd3 0t0 TCP 127.0.0.1:9000->127.0.0.1:5123 (ESTABLISHED)\n"
        },
        onPorts = {},
        log = {},
      )
    assertEquals(setOf(8000, 9000), watcher.scanPortsOnce())
    assertEquals(listOf("lsof", "-Pan", "-p", "200,300", "-i"), commands.last())
  }

  /**
   * On Linux a listening port counts when its socket belongs to a program below the shell.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/493
   */
  @Test
  fun findsPortsOnLinux() = runBlocking {
    val end = "00000000:00000000 00:00000000 00000000  1000        0"
    val watcher =
      ProcessPortsWatcher(
        shellPid = 100,
        isMac = false,
        output = { command ->
          when (command.first()) {
            "ps" -> processes
            "ls" -> "lrwx------ 1 me me 64 Dec 25 03:00 3 -> socket:[12345]\n"
            else ->
              "  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid\n" +
                "   0: 0100007F:1F90 00000000:0000 0A $end 12345 1 0000 100 0 0 10 0\n" +
                "   1: 0100007F:1F91 00000000:0000 0A $end 777 1 0000 100 0 0 10 0\n" +
                "   2: 0100007F:1F92 0100007F:0050 01 $end 12345 1 0000 100 0 0 10 0\n"
          }
        },
        onPorts = {},
        log = {},
      )
    assertEquals(setOf(8080), watcher.scanPortsOnce())
  }

  /**
   * Android doesn't let Termux read `/proc/net/tcp`. No port shows, one line is logged, and the
   * watcher ends instead of asking again. An empty answer, e.g. of a cut connection, doesn't end
   * it.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/493
   */
  @Test
  fun stopsWhenTheMachineHidesItsPorts() = runBlocking {
    val lines = mutableListOf<String>()
    val shown = mutableListOf<Set<Int>>()
    val answers = ArrayDeque(listOf("", "refused\n"))
    val watcher =
      ProcessPortsWatcher(
        shellPid = 100,
        isMac = false,
        output = { command ->
          when (command.first()) {
            "ps" -> processes
            "ls" -> "lrwx------ 1 me me 64 Dec 25 03:00 3 -> socket:[12345]\n"
            else -> answers.removeFirst()
          }
        },
        onPorts = { shown += it },
        log = { lines += it },
      )
    withTimeout(10_000) { watcher.watch() }
    assertEquals(emptyList(), answers)
    assertEquals(emptyList(), shown)
    assertEquals(1, lines.size, "$lines")
  }

  /**
   * A shell with nothing running starts no second command, and a failed look isn't the end.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/493
   */
  @Test
  fun looksAgainAfterAFailure() = runBlocking {
    assertEquals(emptySet(), childPids(400, processes))
    var looks = 0
    val found = CompletableDeferred<Set<Int>>()
    val watcher =
      ProcessPortsWatcher(
        shellPid = 100,
        isMac = true,
        output = { command ->
          if (command.first() == "ps") processes.also { if (looks++ == 0) error("no answer") }
          else "Python 300 me 3u IPv4 0xd1 0t0 TCP 127.0.0.1:8000 (LISTEN)\n"
        },
        onPorts = { found.complete(it) },
        log = {},
      )
    val job = launch { watcher.watch() }
    assertEquals(setOf(8000), withTimeout(10_000) { found.await() })
    job.cancel()
  }
}
