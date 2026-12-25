package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.kernel.FindInFilesChunk
import io.github.safeuq.ideate.client.kernel.FindInFilesQuery
import io.github.safeuq.ideate.client.kernel.FindInFilesRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.runBlocking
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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/609
   *
   * Two matches of one line and one below: each is replaced at its own place, and the matches that
   * aren't chosen stay, with their new places.
   */
  @Test
  fun onlyTheChosenMatchesAreReplaced() {
    val text = "one one one\none"
    val rows = listOf(row(0, 0), row(4, 0), row(8, 0), row(12, 1), row(12, 1, file = "b"))
    val query = FindInFilesQuery("one", replacement = "three")
    val chosen = listOf(rows[3], rows[0], rows[1])
    val done = assertIs<FileReplacement.Changes>(replacementsInFile(text, chosen, query))
    assertEquals(listOf(rows[0], rows[1], rows[3]), done.made.map { it.first })
    val after =
      done.made.asReversed().fold(text) { now, (_, made) ->
        val change = requireNotNull(made.change)
        now.replaceRange(change.offset, change.offset + change.oldText.length, change.newText)
      }
    assertEquals("three three one\nthree", after)
    val left =
      done.made.asReversed().fold(rows) { all, (row, made) -> rowsAfterReplace(all, row, made) }
    assertEquals(listOf(row(12, 0), row(12, 1, file = "b")), left)
    assertIs<FileReplacement.Change>(replacementInFile(after, left.first(), query))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/609
   *
   * A file changed since the search: when one of the chosen matches isn't at its place any more,
   * none in the file is replaced.
   */
  @Test
  fun aChangedFileGetsNoneOfTheReplacements() {
    val query = FindInFilesQuery("one", replacement = "six")
    val rows = listOf(row(0, 0), row(4, 1))
    assertIs<FileReplacement.Changes>(replacementsInFile("one\none", rows, query))
    assertEquals(FileReplacement.Moved, replacementsInFile("one\nx one", rows, query))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/609
   *
   * JetBrains Client takes every chosen row away and changes one file. Here each file is changed,
   * and what couldn't be is told with the number that was replaced.
   */
  @Test
  fun eachFileIsReplacedAndTheOthersAreTold(): Unit = runBlocking {
    val rows = (1..40).map { row(0, 0, file = "f$it") }
    val asked = mutableListOf<String>()
    val done = mutableListOf<FindInFilesRow>()
    suspend fun replace(answer: (String) -> FileReplacement?): ReplaceOutcome {
      asked.clear()
      done.clear()
      return replaceInFiles(
        rows,
        { ofFile ->
          val file = ofFile.first().shortenPresentablePath
          asked += file
          answer(file)
            ?: FileReplacement.Changes(
              ofFile.map { it to FileReplacement.Change(null, "one", "one") },
            )
        },
      ) { changes ->
        done += changes.made.map { it.first }
      }
    }
    assertEquals(ReplaceOutcome(), replace { null })
    assertEquals(rows.asReversed(), done)
    val partly = replace {
      when (it) {
        "f3" -> FileReplacement.Moved
        "f5" -> FileReplacement.ReadOnly
        else -> null
      }
    }
    assertEquals(40, asked.size)
    assertEquals(38, done.size)
    assertEquals(
      "38 of 40 occurrences replaced. f3 has changed since the search; nothing was replaced in it",
      partly.problem,
    )
    // The connection is gone: the files before it are changed, and the others aren't waited for.
    val cut = replace { file -> FileReplacement.NoAnswer.takeIf { file == "f38" } }
    assertEquals(listOf("f40", "f39", "f38"), asked)
    assertEquals(
      "2 of 40 occurrences replaced. f38 could not be opened; nothing was replaced in it",
      cut.problem,
    )
    // A wrong replacement text is wrong in every file.
    assertEquals("No group 4", replace { FileReplacement.Malformed("No group 4") }.malformed)
    assertEquals(1, asked.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/609
   *
   * The rows are chosen as in a table: Shift from the anchor, ⌘ or Ctrl one by one. A row that
   * comes in above them doesn't make another one chosen.
   */
  @Test
  fun rowsAreChosenAsInATable() {
    val from = RowSelection(3)
    assertEquals(setOf(3, 4, 5), from.upTo(5).rows)
    assertEquals(setOf(1, 2, 3), from.upTo(5).upTo(1).rows)
    assertEquals(setOf(3, 7), from.toggled(7).rows)
    assertEquals(RowSelection(3, 3, setOf(7)), from.toggled(7).toggled(3))
    assertEquals(RowSelection(8, 8, setOf(3, 8)), from.toggled(7).afterInsert(5))
    assertEquals(setOf(3, 8), from.toggled(7).afterInsert(4).rows)
    assertEquals(setOf(4, 8), from.toggled(7).afterInsert(3).rows)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/827
   *
   * The preview is typed into: the matches behind the change move, and "Replace" finds them. "one"
   * typed over keeps its place; a letter in front of it isn't part of it.
   */
  @Test
  fun theMatchesMoveWithTheTypedText() {
    val before = "one\none one"
    fun typed(after: String, caret: Int): List<Triple<Int, Int, Int>> {
      val rows = listOf(row(0, 0), row(4, 1), row(8, 1), row(4, 1, file = "b"))
      val change = checkNotNull(typedChange(before, after, caret))
      val moved = rowsAfterTyping(rows, JsonPrimitive("a"), change)
      assertEquals(rows.last(), moved.last(), "another file's")
      return moved.dropLast(1).map { Triple(it.navigationOffset, it.length, it.line) }
    }
    assertEquals(
      listOf(Triple(0, 3, 0), Triple(5, 3, 1), Triple(9, 3, 1)),
      typed("one\noone one", 5),
      "in front",
    )
    assertEquals(
      listOf(Triple(0, 3, 0), Triple(5, 3, 2), Triple(9, 3, 2)),
      typed("one\n\none one", 5),
      "a line",
    )
    assertEquals(
      listOf(Triple(0, 3, 0), Triple(4, 4, 1), Triple(9, 3, 1)),
      typed("one\nonxe one", 7),
      "inside",
    )
    assertEquals(
      listOf(Triple(0, 3, 0), Triple(4, 3, 1), Triple(9, 3, 1)),
      typed("one\none  one", 8),
      "behind",
    )
    assertEquals(
      listOf(Triple(1, 3, 0), Triple(5, 3, 1), Triple(9, 3, 1)),
      typed("xone\none one", 12),
      "in another editor",
    )
    assertEquals(null, typedChange(before, before, 3))
    val moved = rowsAfterTyping(listOf(row(4, 1)), JsonPrimitive("a"), TextChange(0, "", "x"))
    assertEquals(
      FileReplacement.Change(TextChange(5, "one", "six"), "one", "six"),
      replacementInFile(
        "xone\none one",
        moved.single(),
        FindInFilesQuery("one", replacement = "six"),
      ),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/827
   *
   * A letter typed while "Replace" ran: the rest of the difference is the replacement, for which
   * the rows were already moved.
   */
  @Test
  fun aLetterTypedDuringAReplaceIsTheOnlyChangeLeft() {
    val preview = PopupPreview().apply { fileId = JsonPrimitive("a") }
    assertEquals(null, preview.typed("one one one", 0))
    val query = FindInFilesQuery("one", replacement = "seven")
    val rows = listOf(row(0, 0), row(4, 0))
    preview.replaced(replacementsInFile("one one one", rows, query) as FileReplacement.Changes)
    assertEquals("seven seven one", preview.followedText)
    val other = listOf(row(0, 0, file = "b"))
    preview.replaced(replacementsInFile("one", other, query) as FileReplacement.Changes)
    assertEquals(TextChange(0, "", "x"), preview.typed("xseven seven one", 1))
  }
}
