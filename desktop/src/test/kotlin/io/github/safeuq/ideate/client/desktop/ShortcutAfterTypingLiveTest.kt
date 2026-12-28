package io.github.safeuq.ideate.client.desktop

import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.session.ClientSession
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * A shortcut pressed right after typing, against a live backend. Skipped unless `DRIVER_LINK` and
 * `DRIVER_FILE` (a Java file on the backend) are set; the log goes to `DRIVER_OUT`.
 */
class ShortcutAfterTypingLiveTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/520 and
   * https://github.com/safeuq/ideate-editor/issues/526
   *
   * A character, then Reformat Code 0, 20, 40 and 100 ms later, then a character at once: it runs
   * every time, and once, and no character is lost.
   */
  @Test
  fun aShortcutRunsRightAfterTyping() {
    val link = System.getenv("DRIVER_LINK")
    val path = System.getenv("DRIVER_FILE")
    assumeTrue(link != null && path != null, "DRIVER_LINK or DRIVER_FILE is not set")
    val session = ClientSession(JoinLink.parse(requireNotNull(link)), initialFile = null)
    val lost = mutableListOf<String>()
    fun poll(condition: () -> Boolean) {
      val end = System.nanoTime() + 50_000_000_000
      while (!condition()) {
        check(System.nanoTime() < end) { "timed out" }
        Thread.sleep(50)
      }
    }
    session.start()
    try {
      poll { session.logLines.value.any { line -> line.endsWith(") added") } }
      session.open(requireNotNull(path))
      poll {
        val state = session.state.value
        state.editors.any { it.path == state.selectedEditor }
      }
      session.moveCaret(File(path).readText().indexOf("// ") + 3)
      repeat(ROUNDS) { round ->
        for (delay in listOf(0L, 20L, 40L, 100L)) {
          session.type('a')
          Thread.sleep(delay)
          val start = System.nanoTime()
          val answer = CompletableFuture<Boolean>()
          session.runEditorAction(listOf("ReformatCode")) { answer.complete(it) }
          val ran = answer.get(20, TimeUnit.SECONDS)
          session.type('b')
          val waited = (System.nanoTime() - start) / 1_000_000
          println("[520] round $round, $delay ms after typing: ran $ran after $waited ms")
          Thread.sleep(300)
          val end = System.nanoTime() + 20_000_000_000
          while (runs(session) == 0 && System.nanoTime() < end) Thread.sleep(50)
          val runs = runs(session)
          if (!ran || runs != 1) lost += "round $round, $delay ms: enabled $ran, ran $runs times"
        }
      }
      val typed = "// " + "ab".repeat(ROUNDS * 4) + "\n"
      val state = session.state.value
      if (typed !in state.editors.single { it.path == state.selectedEditor }.text)
        lost += "characters"
    } finally {
      File(System.getenv("DRIVER_OUT") ?: "build/driver")
        .apply { mkdirs() }
        .resolve("shortcutAfterTyping-log.txt")
        .writeText(session.logLines.value.joinToString("\n"))
      session.stop()
    }
    assertEquals(emptyList(), lost)
  }

  /** How often the backend answered the action, since the last press. */
  private fun runs(session: ClientSession) =
    session.logLines.value
      .takeLastWhile { line -> "ReformatCode at offset" !in line }
      .count { line -> line.endsWith(" ReformatCode answered") }

  private companion object {
    const val ROUNDS = 8
  }
}
