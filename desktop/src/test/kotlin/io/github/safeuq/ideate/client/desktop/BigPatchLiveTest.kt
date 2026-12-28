package io.github.safeuq.ideate.client.desktop

import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.session.ClientSession
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * A patch that changes every line, against a live backend. Skipped unless `DRIVER_LINK` and
 * `DRIVER_FILE` (a Java file on the backend whose fields read `int field1 = 1;`) are set.
 */
class BigPatchLiveTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/525
   *
   * Reformat Code on the whole file, then Undo: the text is right after both, and the time each
   * takes is printed.
   */
  @Test
  fun reformatCodeOnABigFile() {
    val link = System.getenv("DRIVER_LINK")
    val path = System.getenv("DRIVER_FILE")
    assumeTrue(link != null && path != null, "DRIVER_LINK or DRIVER_FILE is not set")
    val session = ClientSession(JoinLink.parse(requireNotNull(link)), initialFile = null)
    fun text() =
      session.state.value.let { state ->
        state.editors.firstOrNull { it.path == state.selectedEditor }?.text.orEmpty()
      }
    fun poll(seconds: Long = 180, condition: () -> Boolean): Long {
      val start = System.nanoTime()
      while (!condition()) {
        check(System.nanoTime() - start < seconds * 1_000_000_000) { "timed out" }
        Thread.sleep(10)
      }
      return (System.nanoTime() - start) / 1_000_000
    }
    session.start()
    try {
      poll { session.logLines.value.any { line -> line.endsWith(") added") } }
      session.open(requireNotNull(path))
      val before = File(path).readText()
      poll { text() == before }
      // Highlights arrive after the text; the cost grows with them.
      Thread.sleep(15_000)
      val state = session.state.value
      val file = state.editors.first { it.path == state.selectedEditor }
      println("[525] ${before.lines().size} lines, ${file.highlights.size} highlights")
      val formatted = before.replace("  =  ", " = ")
      session.runEditorAction(listOf("ReformatCode"))
      println("[525] Reformat Code shown after ${poll { text() == formatted }} ms")
      session.undo()
      println("[525] Undo shown after ${poll { text() == before }} ms")
      assertEquals(before, text())
      assertTrue(session.logLines.value.none { "Out of step" in it })
    } finally {
      File(System.getenv("DRIVER_OUT") ?: "build/driver")
        .apply { mkdirs() }
        .resolve("bigPatch-log.txt")
        .writeText(session.logLines.value.joinToString("\n"))
      session.stop()
    }
  }
}
