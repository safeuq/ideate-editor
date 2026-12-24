package io.github.safeuq.ideate.client.connect

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class PrivateTextTest {
  private val folder = Files.createTempDirectory("private-text").toFile()
  private val file = File(folder, "lost-edits.json")

  @AfterTest
  fun remove() {
    folder.listFiles().orEmpty().forEach { it.delete() }
    folder.delete()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/530
   *
   * Only the user's account reads the text; the first write and the next leave one file, an empty
   * one none.
   */
  @Test
  fun onlyTheUserReadsItAndNothingIsLeftOver() {
    val text = PrivateText(file)
    // A process that ended while it wrote.
    File(folder, "lost-edits.json.new").writeText("half")
    for (written in listOf("first", "second")) {
      text.write(written)
      assertEquals(written, PrivateText(file).read())
      assertEquals(listOf(file), folder.listFiles()?.toList())
      assertEquals(
        "rw-------",
        PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath())),
      )
    }
    text.write("")
    assertEquals(null, text.read())
    assertEquals(emptyList(), folder.listFiles()?.toList())
  }
}
