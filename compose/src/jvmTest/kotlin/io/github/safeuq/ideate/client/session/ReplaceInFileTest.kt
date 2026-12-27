package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdApplyPatchRequest
import com.jetbrains.rd.ide.model.RdCallEditorActionRequest
import com.jetbrains.rd.ide.model.RdCmdItem
import com.jetbrains.rd.ide.model.RdDocumentChange
import com.jetbrains.rd.ide.model.RdFailureResponse
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdPatchCmdFinish
import com.jetbrains.rd.ide.model.RdRequest
import com.jetbrains.rd.ide.model.RdResponses
import com.jetbrains.rd.ide.model.RdSuccessResponse
import com.jetbrains.rd.ide.model.SuccessfulRequestComposite
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.fileEditorsModel
import com.jetbrains.rd.ide.model.requestResponseModel
import io.github.safeuq.ideate.client.kernel.FindInFilesQuery
import io.github.safeuq.ideate.client.kernel.FindInFilesRow
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.solutionFor
import io.github.safeuq.ideate.client.ui.FileReplacement
import io.github.safeuq.ideate.client.ui.ReplaceAll
import io.github.safeuq.ideate.client.ui.TextChange as TextReplacement
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** [ClientSession.replaceInFile] for a file that isn't open. */
class ReplaceInFileTest {
  private val fakeBackend = FakeBackend()
  private val path = "/home/demo/Main.java"
  @Volatile private var isAskedFor = false

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/609
   *
   * With rows of many files chosen each file took the user to its tab. The tab opens behind the one
   * they are in, and all the file's chosen matches are replaced there.
   */
  @Test
  fun theTabOpensInTheBackground() {
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/home/demo").projectId
      composite = protocol.answerFileOpen(project, path, 7, 1)
      protocol.solutionFor(project).fileEditorsModel.requestComposite.set { _ ->
        protocol.addComposite(composite.fileId, composite)
        isAskedFor = true
        SuccessfulRequestComposite(composite)
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { it.openDocument(composite.projectId, "/home/demo/notes.md", "") }
    fakeBackend.settle()
    val shown = checkNotNull(session.state.value.selectedEditor)
    val fileId = virtualFileIdJson(composite.fileId as RdFileIdNew)
    fun row(line: Int, offset: Int) =
      FindInFilesRow(emptyList(), line, offset, 3, fileId, "Main.java", "Main.java", null)
    runBlocking {
      val answer =
        async(Dispatchers.Default) {
          session.replaceInFile(
            listOf(row(0, 0), row(1, 8)),
            FindInFilesQuery("one", replacement = "three"),
          )
        }
      val deadline = System.nanoTime() + 10_000_000_000
      while (!isAskedFor && System.nanoTime() < deadline) Thread.sleep(10)
      fakeBackend.backend { protocol ->
        protocol.openDocument(
          composite.projectId,
          path,
          "one one\none",
          fileId = composite.fileId,
          withCaret = true,
        )
        protocol.setCompositeEditor(composite, 1)
      }
      fakeBackend.settle()
      val editor = session.state.value.editors.single { it.path == path }
      assertEquals("three one\nthree", editor.text)
      assertEquals(shown, session.state.value.selectedEditor)
      assertTrue(answer.isActive, "it waits for the backend's answer")
      answer.cancel()
    }
  }

  private val outside = "/home/library/Main.java"
  private val outsideText = "one one\none"
  private lateinit var composite: RdFileEditorCompositeId
  private val sent = CopyOnWriteArrayList<RdRequest>()

  /**
   * A session with the file at [openPath] in its tab. The backend takes every edit, but not its own
   * Delete when [refusesDelete], as after Cancel in "Non-Project Files Protection".
   */
  private fun open(
    openPath: String,
    refusesDelete: Boolean = false,
    text: String = outsideText,
  ): ClientSession {
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/home/demo").projectId
      composite = protocol.answerFileOpen(project, openPath, 7, 1)
      val requests = protocol.documentsOperationModel.requestResponseModel
      requests.requestsWithTime.advise(protocol.lifetime) { asked ->
        for (holder in asked.requests) {
          sent += holder.request
          val answer =
            when (val request = holder.request) {
              is RdCallEditorActionRequest ->
                if (refusesDelete) RdFailureResponse("refused", holder.requestId)
                else RdSuccessResponse(request.speculativePatch, holder.requestId)
              is RdApplyPatchRequest -> RdSuccessResponse(request.patch, holder.requestId)
              else -> RdSuccessResponse(null, holder.requestId)
            }
          requests.responsesWithTime.fire(RdResponses(listOf(answer), 0))
        }
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.addComposite(composite.fileId, composite)
      protocol.openDocument(
        composite.projectId,
        openPath,
        text,
        fileId = composite.fileId,
        withCaret = true,
      )
      protocol.setCompositeEditor(composite, 1)
    }
    fakeBackend.settle()
    return session
  }

  private val ClientSession.shownText
    get() = state.value.editors.single().text

  /**
   * Replaces both chosen matches of the file at [replacedPath] as [query] says, without
   * [bothMatches] only the first, and gives what became of it with the file's text.
   */
  private fun replaceAt(
    replacedPath: String,
    refusesDelete: Boolean = false,
    query: FindInFilesQuery = FindInFilesQuery("one", replacement = "three"),
    bothMatches: Boolean = true,
    length: Int = 3,
  ): Pair<FileReplacement, String> {
    val session = open(replacedPath, refusesDelete)
    val fileId = virtualFileIdJson(composite.fileId as RdFileIdNew)
    val rows =
      listOf(0 to 0, 1 to 8).take(if (bothMatches) 2 else 1).map { (line, offset) ->
        FindInFilesRow(emptyList(), line, offset, length, fileId, "Main.java", "Main.java", null)
      }
    val done = runBlocking {
      withTimeout(10_000) { session.replaceInFile(rows, query) }
    }
    fakeBackend.settle()
    return done to session.shownText
  }

  /** The undo groups of the commands that change text; Delete gives its own at the end. */
  private fun undoGroups() =
    sent
      .mapNotNull {
        when (it) {
          is RdApplyPatchRequest -> it.patch
          is RdCallEditorActionRequest -> it.speculativePatch
          else -> null
        }
      }
      .filter { patch -> patch.changes.any { it is RdDocumentChange } }
      .map { patch ->
        patch.changes
          .filterIsInstance<RdCmdItem>()
          .map { it.descriptor }
          .filterIsInstance<RdPatchCmdFinish>()
          .single()
          .groupId
      }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/980
   *
   * Replace wrote into a file outside the project without IntelliJ's question. The backend asks for
   * an action, so one character goes with its Delete; on Cancel the text stays as it was.
   */
  @Test
  fun aFileOutsideTheProjectStaysAsItWasOnCancel() {
    assertEquals(FileReplacement.Refused to outsideText, replaceAt(outside, refusesDelete = true))
    assertEquals(1, undoGroups().size, "nothing is sent after the refused Delete")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/980
   *
   * On OK all the file's chosen matches are replaced, and one Undo takes them back: the Delete and
   * the change after it have the same group.
   */
  @Test
  fun aFileOutsideTheProjectIsReplacedOnOk() {
    val (done, text) = replaceAt(outside)
    assertIs<FileReplacement.Changes>(done)
    assertEquals("three one\nthree", text)
    assertEquals(1, sent.filterIsInstance<RdCallEditorActionRequest>().size)
    val groups = undoGroups()
    assertEquals(2, groups.size)
    assertNotNull(groups.first())
    assertEquals(1, groups.distinct().size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/980
   *
   * An empty replacement takes the match away, in one undo step too.
   */
  @Test
  fun aMatchOutsideTheProjectIsReplacedWithNothing() {
    val (done, text) =
      replaceAt(outside, query = FindInFilesQuery("one", replacement = ""), bothMatches = false)
    assertIs<FileReplacement.Changes>(done)
    assertEquals(" one\none", text)
    assertEquals(1, undoGroups().distinct().size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/980
   *
   * The same with a second match in the file.
   */
  @Test
  fun bothMatchesOutsideTheProjectAreReplacedWithNothing() {
    val (done, text) = replaceAt(outside, query = FindInFilesQuery("one", replacement = ""))
    assertIs<FileReplacement.Changes>(done)
    assertEquals(" one\n", text)
    assertEquals(1, undoGroups().distinct().size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/980
   *
   * A match of no length, as `^` finds, deletes nothing: a Delete there would take the letter
   * behind it.
   */
  @Test
  fun aMatchOfNoLengthOutsideTheProjectDeletesNothing() {
    val query = FindInFilesQuery("^", regex = true, replacement = "x")
    val (done, text) = replaceAt(outside, query = query, bothMatches = false, length = 0)
    assertEquals(FileReplacement.Moved to outsideText, done to text)
    assertEquals(emptyList(), undoGroups())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/980
   *
   * A file of the project is changed at once, as one command and with no action that could ask.
   */
  @Test
  fun aFileOfTheProjectIsOneChange() {
    val (done, text) = replaceAt(path)
    assertIs<FileReplacement.Changes>(done)
    assertEquals("three one\nthree", text)
    assertEquals(emptyList(), sent.filterIsInstance<RdCallEditorActionRequest>())
    assertEquals(1, undoGroups().size)
  }

  /** The find bar's Replace All of the [matches], each with [replacement]. */
  private fun ClientSession.replaceMatches(replacement: String, vararg matches: IntRange) {
    replaceAll(ReplaceAll(shownText, matches.map { it to replacement }, null))
    fakeBackend.settle()
  }

  /** How often the backend could ask. */
  private fun questions() = sent.filterIsInstance<RdCallEditorActionRequest>().size

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/982
   *
   * The find bar's Replace All asks once for the whole run, and Cancel leaves every match.
   */
  @Test
  fun replaceAllOutsideTheProjectChangesNothingOnCancel() {
    val session = open(outside, refusesDelete = true)
    session.replaceMatches("three", 0..2, 4..6, 8..10)
    assertEquals(outsideText, session.shownText)
    assertEquals(1, undoGroups().size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/982
   *
   * On OK it is one undo step, and the file's next Replace All goes without another question.
   */
  @Test
  fun replaceAllOutsideTheProjectAsksOnce() {
    val session = open(outside)
    session.replaceMatches("three", 0..2, 4..6, 8..10)
    assertEquals("three three\nthree", session.shownText)
    assertEquals(1, undoGroups().distinct().size)
    session.replaceMatches("two", 0..4)
    assertEquals("two three\nthree", session.shownText)
    assertEquals(1, questions())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/982
   *
   * A replacement that only adds letters has nothing to delete: the letter next to them goes and
   * comes back, at the text's start the one behind.
   */
  @Test
  fun lettersAddedOutsideTheProjectAskAsWell() {
    val session = open(outside)
    session.replaceMatches("none", 0..2)
    assertEquals("none one\none", session.shownText)
    assertEquals(1, questions())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/982
   *
   * The same behind the text's start.
   */
  @Test
  fun lettersAddedLaterOutsideTheProjectAskAsWell() {
    val session = open(outside)
    session.replaceMatches("ones", 4..6)
    assertEquals("one ones\none", session.shownText)
    assertEquals(1, questions())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/982
   *
   * The find bar's Replace of one match asks too; Cancel leaves it.
   */
  @Test
  fun replaceOutsideTheProjectChangesNothingOnCancel() {
    val session = open(outside, refusesDelete = true)
    session.replaceText(TextReplacement(4, "one", "three"), 9, session.state.value.editors.single())
    fakeBackend.settle()
    assertEquals(outsideText, session.shownText)
    assertEquals(1, questions())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/982
   *
   * Cut asks as well, here for the caret's line; Cancel gives the caret back too.
   */
  @Test
  fun cutOutsideTheProjectChangesNothingOnCancel() {
    val session = open(outside, refusesDelete = true)
    session.moveCaret(5)
    session.cut()
    fakeBackend.settle()
    assertEquals(outsideText, session.shownText)
    val shown = session.state.value.editors.single()
    assertEquals(listOf(5, 5, 5), listOf(shown.caret, shown.selectionStart, shown.selectionEnd))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/982
   *
   * On OK the caret's line is gone, as inside the project.
   */
  @Test
  fun cutOutsideTheProjectTakesTheLineOnOk() {
    val session = open(outside)
    session.moveCaret(5)
    session.cut()
    fakeBackend.settle()
    assertEquals("one", session.shownText)
    assertEquals(1, questions())
  }

  /** What the backend's Delete took, one text for each question. */
  private fun deletedToAsk() =
    sent.filterIsInstance<RdCallEditorActionRequest>().map { request ->
      checkNotNull(request.speculativePatch)
        .changes
        .filterIsInstance<RdDocumentChange>()
        .single()
        .oldText
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/982
   *
   * An emoji is two characters of the text: the Delete that asks takes both.
   */
  @Test
  fun anEmojiOutsideTheProjectGoesWhole() {
    val session = open(outside, text = "😀 one")
    session.replaceMatches("x", 0..1)
    assertEquals("x one", session.shownText)
    assertEquals(listOf("😀"), deletedToAsk())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/982
   *
   * Only the second of the emoji's two characters differs, but half an emoji can't be deleted.
   */
  @Test
  fun anEmojiReplacedByOneWithTheSameStartGoesWhole() {
    val session = open(outside, text = "😀 one")
    session.replaceMatches("😁", 0..1)
    assertEquals("😁 one", session.shownText)
    assertEquals(listOf("😀"), deletedToAsk())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/982
   *
   * The emoji next to an added letter goes whole and comes back.
   */
  @Test
  fun aLetterAddedBehindAnEmojiKeepsIt() {
    val session = open(outside, text = "😀 one")
    session.replaceMatches("😀y", 0..1)
    assertEquals("😀y one", session.shownText)
    assertEquals(listOf("😀"), deletedToAsk())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/982
   *
   * A match that starts with a line break.
   */
  @Test
  fun aLineBreakOutsideTheProjectIsReplaced() {
    val session = open(outside)
    session.replaceMatches(" t", 7..8)
    assertEquals("one one tne", session.shownText)
    assertEquals(listOf("\n"), deletedToAsk())
    assertEquals(1, undoGroups().distinct().size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/982
   *
   * The selection that was searched stays around the new text, as in a file of the project.
   */
  @Test
  fun replaceAllOutsideTheProjectKeepsTheSearchedSelection() {
    val session = open(outside)
    session.replaceAll(ReplaceAll(outsideText, listOf(4..6 to "three"), 0 to 7))
    fakeBackend.settle()
    val shown = session.state.value.editors.single()
    assertEquals("one three\none", shown.text)
    assertEquals(0 to 9, shown.selectionStart to shown.selectionEnd)
  }
}
