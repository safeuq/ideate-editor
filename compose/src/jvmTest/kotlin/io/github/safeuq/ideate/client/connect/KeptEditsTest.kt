package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.session.LostEdit
import io.github.safeuq.ideate.client.session.sha256
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Bug: https://github.com/safeuq/ideate-editor/issues/689 */
class KeptEditsTest {
  private val parent = Files.createTempDirectory("kept-edits").toFile()
  private val folder = File(parent, "unconfirmed")

  @AfterTest
  fun remove() {
    folder.listFiles().orEmpty().forEach { it.delete() }
    folder.delete()
    parent.delete()
  }

  private fun edit(result: String, base: String = "a b", path: String = "/work/Main.java") =
    KeptEdit(
      "ssh:me@mac.local",
      path,
      base,
      result,
      sha256("a"),
      "/work",
      listOf(LostEdit(path.substringAfterLast('/'), 1, "typed")),
    )

  private fun names() = folder.listFiles().orEmpty().map { it.name }.toSet()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/727
   *
   * An earlier version wrote more about each edit: its text must not get lost over that.
   */
  @Test
  fun theTextsOfAnEarlierVersionAreRead() {
    KeptEdits(folder).write(listOf(edit("a b")))
    val index = folder.resolve("kept.json")
    index.writeText(index.readText().replaceFirst("{", "{\"restore\":true,"))
    assertEquals(listOf(edit("a b")), KeptEdits(folder).read())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/689 */
  @Test
  fun theNextStartReadsTheTexts() {
    val edits = listOf(edit("a b c"), edit("", path = "/work/notes.md"))
    KeptEdits(folder).write(edits)
    assertEquals(edits, KeptEdits(folder).read())
    for (file in folder.listFiles().orEmpty()) assertEquals(
      "rw-------",
      PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath())),
      file.name,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * While the user types on without a connection only the result is written; confirmed edits leave
   * nothing behind.
   */
  @Test
  fun theBaseIsWrittenOnceAndNothingStays() {
    val kept = KeptEdits(folder)
    kept.write(listOf(edit("a b c")))
    val base = File(folder, sha256("a b")).toPath()
    val earlier = FileTime.fromMillis(1_000_000)
    Files.setLastModifiedTime(base, earlier)
    kept.write(listOf(edit("a b cd")))
    assertEquals(earlier, Files.getLastModifiedTime(base))
    assertEquals(setOf(sha256("a b"), sha256("a b cd"), "kept.json"), names())
    kept.write(emptyList())
    assertEquals(emptySet(), names())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/689 */
  @Test
  fun aTextAboveTheLimitIsLeftOut() {
    val half = "x".repeat(KeptEdits.MAX_FILE_CHARACTERS / 2)
    val kept = KeptEdits(folder)
    val small = edit("a b c")
    val tooLarge = edit(half + "x", half)
    // The caller then keeps what was typed.
    repeat(2) { assertEquals(listOf(tooLarge), kept.write(listOf(tooLarge, small))) }
    assertEquals(listOf(small), KeptEdits(folder).read())
    // Four such files are the most for all.
    val large = (1..5).map { edit(half, half, "/work/$it") }
    assertEquals(large.drop(4), kept.write(large))
    assertEquals(large.take(4), KeptEdits(folder).read())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * A text that isn't what was kept must never get into the user's file, and none into the log.
   */
  @Test
  fun aDamagedTextIsNotUsedNorLogged() {
    KeptEdits(folder).write(listOf(edit("my typed text"), edit("fine", path = "/work/notes.md")))
    File(folder, sha256("my typed text")).writeText("my typed te")
    assertEquals(listOf("/work/notes.md"), KeptEdits(folder).read().map { it.path })

    val index = File(folder, "kept.json")
    index.writeText(index.readText().dropLast(9))
    val log = ByteArrayOutputStream()
    val before = System.out
    System.setOut(PrintStream(log))
    try {
      assertEquals(emptyList(), KeptEdits(folder).read())
    } finally {
      System.setOut(before)
    }
    assertContains(log.toString(), "can't be read")
    assertFalse("/work" in log.toString())
    assertFalse("typed" in edit("my typed text").toString())
  }
}
