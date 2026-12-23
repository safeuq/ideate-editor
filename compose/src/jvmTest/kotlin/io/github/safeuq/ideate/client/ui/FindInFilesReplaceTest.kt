package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.kernel.FindInFilesChunk
import io.github.safeuq.ideate.client.kernel.FindInFilesQuery
import io.github.safeuq.ideate.client.kernel.FindInFilesRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.serialization.json.JsonPrimitive

class FindInFilesReplaceTest {
  private fun row(offset: Int, line: Int, length: Int = 3, file: String = "a") =
    FindInFilesRow(
      listOf(FindInFilesChunk("one", true), FindInFilesChunk(" two", false)),
      line,
      offset,
      length,
      JsonPrimitive(file),
      "src/$file",
      file,
      null,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * The backend is told to replace, and not to ask again.
   */
  @Test
  fun aReplaceQueryIsSentAsFindModelJson() {
    assertEquals(
      """{"myStringToFind":"a","isMultipleFiles":true,"isProjectScope":true,"isReplaceState":true,""" +
        """"myStringToReplace":"","isPreserveCase":true,"isPromptOnReplace":false}""",
      FindInFilesQuery("a", replacement = "", preserveCase = true).toFindModel().toString(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * Open in Find Window must not replace anything: without this field the backend asks there.
   */
  @Test
  fun theFindWindowGetsAReplacementThatAsks() {
    val model = FindInFilesQuery("a", replacement = "b").toFindModel(inFindWindow = true)
    assertEquals(null, model["isPromptOnReplace"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * The match is replaced where the search found it, with the groups and the case.
   */
  @Test
  fun aMatchIsReplaced() {
    val text = "x\none two"
    assertEquals(
      FileReplacement.Change(TextChange(2, "one", "six"), "one", "six"),
      replacementInFile(text, row(2, 1), FindInFilesQuery("one", replacement = "six")),
    )
    assertEquals(
      FileReplacement.Change(TextChange(2, "", "<"), "one", "<one"),
      replacementInFile(
        text,
        row(2, 1),
        FindInFilesQuery("(o.e)", regex = true, replacement = "<$1"),
      ),
    )
    assertEquals(
      FileReplacement.Change(TextChange(0, "ONE", "SIX"), "ONE", "SIX"),
      replacementInFile(
        "ONE",
        row(0, 0),
        FindInFilesQuery("one", replacement = "six", preserveCase = true),
      ),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * A file changed since the search gets nothing replaced: other text at the place, a file that is
   * shorter now, a word that isn't whole any more, or the same word on another line.
   */
  @Test
  fun aMatchThatMovedIsNotReplaced() {
    val query = FindInFilesQuery("one", wholeWords = true, replacement = "six")
    for (text in listOf("xx\none two", "x", "x\nonetwo", "\n\none two")) assertEquals(
      FileReplacement.Moved,
      replacementInFile(text, row(2, 1), query),
      text,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * With two matches on a line the chosen one is replaced, also after the first one was, and not
   * when only the other one is left.
   */
  @Test
  fun theSecondMatchOfALineIsReplaced() {
    val query = FindInFilesQuery("one", replacement = "three")
    val first = row(0, 0)
    val second = row(4, 0)
    val done = replacementInFile("one one", second, query)
    assertEquals(FileReplacement.Change(TextChange(4, "on", "thre"), "one", "three"), done)
    val replaced = assertIs<FileReplacement.Change>(replacementInFile("one one", first, query))
    val (left) = rowsAfterReplace(listOf(first, second), first, replaced)
    val change = assertIs<FileReplacement.Change>(replacementInFile("three one", left, query))
    assertEquals(6, change.change?.offset)
    assertEquals(FileReplacement.Moved, replacementInFile("one", second, query))
    assertEquals(FileReplacement.Moved, replacementInFile("x one one", second, query))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * A backend that refuses puts the old text back, and that is no replacement. New text that starts
   * with the old one isn't taken for it.
   */
  @Test
  fun aRefusedReplacementIsNoticed() {
    val query = FindInFilesQuery("one", replacement = "one more")
    val made = assertIs<FileReplacement.Change>(replacementInFile("one two", row(0, 0), query))
    assertEquals(true, replacementRefused("one two", row(0, 0), query, made))
    assertEquals(false, replacementRefused("one more two", row(0, 0), query, made))
    assertEquals(false, replacementRefused("", row(0, 0), query, made))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * The caret of an open file stays with its text.
   */
  @Test
  fun theCaretStaysWithItsText() {
    val change = TextChange(4, "one", "three")
    assertEquals(
      listOf(2, 4, 6, 9, 12),
      listOf(2, 4, 6, 7, 10).map { caretAfterChange(it, change) },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * A replacement with a group the pattern hasn't is told, for one match and before Replace All.
   */
  @Test
  fun aWrongReplacementIsTold() {
    val query = FindInFilesQuery("one", regex = true, replacement = "$4")
    assertIs<FileReplacement.Malformed>(replacementInFile("one", row(0, 0), query))
    assertEquals("No group 4", replaceAllProblem(row(0, 0), query))
    assertEquals(null, replaceAllProblem(row(0, 0), query.copy(replacement = "$0")))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * The matches after a replaced one in its file move with it; the ones before it and in other
   * files stay.
   */
  @Test
  fun theOtherMatchesMoveWithAReplacement() {
    val replaced = row(10, 1)
    val rows = listOf(row(2, 0), replaced, row(14, 1), row(30, 4), row(30, 4, file = "b"))
    assertEquals(
      listOf(row(2, 0), row(16, 2), row(32, 5), row(30, 4, file = "b")),
      rowsAfterReplace(rows, replaced, FileReplacement.Change(null, "one", "on\nes")),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * Replace All asks with IntelliJ's words, and a long text is cut in the middle.
   */
  @Test
  fun replaceAllAsksWithIntelliJsWords() {
    val query = FindInFilesQuery("it's", replacement = "{0}")
    assertEquals(
      "Replace 1000+ occurrences of 'it's'\nacross 3 files with '{0}'?",
      replaceAllQuestion(query, "1000+", "3"),
    )
    val long = replaceAllQuestion(query.copy(replacement = "z".repeat(9999)), "2", "2")
    assertEquals(400, long.count { it == 'z' || it == '…' })
  }
}
