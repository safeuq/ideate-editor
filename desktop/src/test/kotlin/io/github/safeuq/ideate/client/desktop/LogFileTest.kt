package io.github.safeuq.ideate.client.desktop

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LogFileTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/224
   *
   * Join link split across writes is masked.
   */
  @Test
  fun joinLinkSplitAcrossWritesIsMasked() {
    val folder = Files.createTempDirectory("log").toFile()
    val file = folder.resolve("ideate.log")
    LogFile(file).use { log ->
      log.write("connect tcp://127.0.0.1:5999#jt=ab".toByteArray())
      log.write("c&fp=def now\n".toByteArray())
    }
    assertEquals("connect tcp://127.0.0.1:5999#<token> now\n", file.readText())
    folder.deleteRecursively()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/224
   *
   * Editor ids are kept.
   */
  @Test
  fun editorIdsAreKept() {
    assertEquals("Holding (have text-editor#29)", LogFile.mask("Holding (have text-editor#29)"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/224
   *
   * Rolls and keeps twelve.
   */
  @Test
  fun rollsAndKeepsTwelve() {
    val folder = Files.createTempDirectory("log").toFile()
    val file = folder.resolve("ideate.log")
    LogFile(file, sizeLimit = 10).use { log ->
      log.write("0123456789\n".toByteArray())
      assertTrue(folder.resolve("ideate.1.log").exists())
      repeat(14) { log.write("line $it longer\n".toByteArray()) }
    }
    assertTrue(folder.resolve("ideate.12.log").exists())
    assertFalse(folder.resolve("ideate.13.log").exists())
    assertEquals(12, folder.list()!!.count { it.matches(Regex("ideate\\.\\d+\\.log")) })
    folder.deleteRecursively()
  }
}
