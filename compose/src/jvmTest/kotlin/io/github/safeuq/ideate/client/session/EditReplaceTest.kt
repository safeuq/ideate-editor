package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.DocOffsetAndVirtualModel
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdApplyPatchRequest
import com.jetbrains.rd.ide.model.RdCaret
import com.jetbrains.rd.ide.model.RdCaretId
import com.jetbrains.rd.ide.model.RdCaretState
import com.jetbrains.rd.ide.model.RdCaretStateSnapshot
import com.jetbrains.rd.ide.model.RdCmdItem
import com.jetbrains.rd.ide.model.RdDocumentChange
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RdEditorVersion
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdPatch
import com.jetbrains.rd.ide.model.RdPatchCmdFinish
import com.jetbrains.rd.ide.model.RdPatchCmdStart
import com.jetbrains.rd.ide.model.RdPatchDocumentVersion
import com.jetbrains.rd.ide.model.RdPatchEditorVersion
import com.jetbrains.rd.ide.model.RdPatchItemVersion
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdRequest
import com.jetbrains.rd.ide.model.RdResetDocumentChange
import com.jetbrains.rd.ide.model.RdSelection
import com.jetbrains.rd.ide.model.TextControlLocation
import io.github.safeuq.ideate.client.ui.ReplaceAll
import io.github.safeuq.ideate.client.ui.TextChange as TextReplacement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The find bar's Replace as JetBrains Client sends it (docs/feature-parity-plan.md, addendum "what
 * Replace sends"): a frontend command with no name, recorded and sent as one RdApplyPatchRequest
 * holding one document change, not split into a delete and an insert.
 */
class EditReplaceTest {
  private val documentId = RdDocumentIdWithFileId(RdFileIdOld("file", "Main.java"))
  private val projectId = RdProjectId("project")
  private val control =
    KernelAwareTextControlId(
      "editor",
      documentId,
      1,
      TextControlLocation.EditorTab,
      "client",
      projectId,
    )
  private val sent = mutableListOf<RdRequest>()
  private val session =
    EditSession(
      EditorIdentity(
        documentId,
        control,
        EditorIdentity.textEditorId(
          RdFileEditorCompositeId(documentId.fileId, "client", 1, projectId),
        ),
        projectId,
      ),
      CommandChain(),
      { request -> (sent.size + 1L).also { sent += request } },
      changed = {},
      outOfStep = { outOfStep += it },
      isWritable = { writable },
      mayAsk = { mayAsk },
      refused = { refusals++ },
      editLost = { lostEdits++ },
    )
  private var writable = true
  private var mayAsk = false
  private var refusals = 0
  private var lostEdits = 0
  private val outOfStep = mutableListOf<String>()

  /** The answer to the empty command after an edit. */
  private val noChange = RdPatch(emptyList(), emptyList(), emptyList(), emptyList())

  init {
    val text = "foo bar"
    val document = RdDocumentVersion(0, VersionHashes.reset(text))
    session.backendPatch(
      RdPatch(
        listOf(RdResetDocumentChange(text, documentId, document, RdDocumentVersion(-1, 0), "")),
        emptyList(),
        emptyList(),
        listOf(RdPatchDocumentVersion(document, "", documentId)),
      ),
    )
    val id = RdCaretId(true, 1)
    val at = DocOffsetAndVirtualModel(0, 0, false)
    session.backendPatch(
      RdPatch(
        listOf(
          RdCaretStateSnapshot(
            false,
            RdCaretState(id, listOf(RdCaret(id, at, RdSelection(at, at))), document),
            control,
          ),
        ),
        emptyList(),
        emptyList(),
        listOf(
          RdPatchEditorVersion(
            RdEditorVersion(0, document.hash, VersionHashes.caret(1, 0, 0, 0)),
            control,
          ),
        ),
      ),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * Replace in Files learns when the backend has answered, here with a refusal: the text is back.
   */
  @Test
  fun aRefusedReplaceIsTold() {
    val texts = mutableListOf<String>()
    session.replace(4, "bar", "baz", 7, false) { texts += session.text }
    assertEquals(emptyList(), texts)
    session.failure(1)
    session.response(2, noChange)
    assertEquals(listOf("foo bar"), texts)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/808
   *
   * Text the soft keyboard hands over at once goes to the backend as a change of the text, not as
   * its paste action, which reads the clipboard.
   */
  @Test
  fun insertedTextIsAPatchAndNoPaste() {
    session.moveCaret(3)
    sent.clear()
    session.insert("(1")
    assertEquals("foo(1 bar", session.text)
    assertTrue(sent.isNotEmpty() && sent.all { it is RdApplyPatchRequest }, "$sent")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/595
   *
   * No edit changes the text of a read-only file or is sent; the caret still moves.
   */
  @Test
  fun aReadOnlyFileTakesNoEdit() {
    session.moveCaret(3)
    val sentBefore = sent.size
    writable = false
    var answered = false
    val edits =
      listOf(
        { session.type('x') },
        { session.enter() },
        { session.paste("x") },
        { session.insert("x(") },
        { session.backspace() },
        { session.delete() },
        { session.duplicateLine() },
        { session.deleteLine() },
        { session.startNewLine() },
        { session.splitLine() },
        { session.replace(4, "bar", "baz", 7, false) { answered = true } },
      )
    edits.forEach { it() }
    assertEquals("foo bar", session.text)
    assertEquals(3, session.caret)
    assertEquals(sentBefore, sent.size)
    assertEquals(edits.size, refusals)
    session.moveCaret(5)
    assertEquals(5, session.caret)
    // Turned writable while it is open.
    writable = true
    session.type('x')
    assertEquals("foo bxar", session.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/609
   *
   * Several matches of a file are one command, from the last to the first, so one Undo takes all
   * back, and a refusal brings the whole text back.
   */
  @Test
  fun severalReplacementsAreOneCommand() {
    session.replace(0, "foo", "food", 4, false, later = listOf(TextReplacement(4, "bar", "bath")))
    assertEquals("food bath", session.text)
    assertEquals(4, session.caret)
    val request = assertIs<RdApplyPatchRequest>(sent.first())
    assertEquals(
      listOf(4 to "bath", 0 to "food"),
      request.patch.changes.filterIsInstance<RdDocumentChange>().map { it.offset to it.newText },
    )
    assertEquals(
      1,
      request.patch.changes.count { (it as? RdCmdItem)?.descriptor is RdPatchCmdStart },
    )
    session.failure(1)
    session.response(2, noChange)
    assertEquals("foo bar", session.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Replace is one unnamed command with one change.
   */
  @Test
  fun replaceIsOneUnnamedCommandWithOneChange() {
    session.replace(
      offset = 4,
      oldText = "bar",
      newText = "baz",
      caretAfter = 7,
      wholeTextReplaced = false,
    )
    assertEquals("foo baz", session.text)
    assertEquals(7, session.caret)
    val request = assertIs<RdApplyPatchRequest>(sent.first())
    val changes = request.patch.changes
    assertEquals(5, changes.size)
    val start = assertIs<RdPatchCmdStart>(assertIs<RdCmdItem>(changes[0]).descriptor)
    assertEquals("#", start.commandName?.name)
    assertFalse(start.isTransparent)
    assertEquals(null, start.groupId)
    assertEquals(0, assertIs<RdCaretStateSnapshot>(changes[1]).state.carets.single().offset.offset)
    val change = assertIs<RdDocumentChange>(changes[2])
    assertEquals(4, change.offset)
    assertEquals("bar", change.oldText)
    assertEquals("baz", change.newText)
    assertEquals(7, change.oldDocumentLength)
    assertEquals(false, change.isWholeTextReplaced)
    assertEquals(7, assertIs<RdCaretStateSnapshot>(changes[3]).state.carets.single().offset.offset)
    val finish = assertIs<RdPatchCmdFinish>(assertIs<RdCmdItem>(changes[4]).descriptor)
    assertEquals("#", finish.commandName?.name)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/598
   *
   * One Undo of a replacement in several files: the answer changes the other open files too.
   */
  @Test
  fun anAnswerChangesTheOtherEditorsItNames() {
    val otherId = RdDocumentIdWithFileId(RdFileIdOld("file", "Other.java"))
    val other =
      EditSession(
        EditorIdentity(
          otherId,
          KernelAwareTextControlId(
            "other",
            otherId,
            1,
            TextControlLocation.EditorTab,
            "client",
            projectId,
          ),
          EditorIdentity.textEditorId(
            RdFileEditorCompositeId(otherId.fileId, "client", 2, projectId),
          ),
          projectId,
        ),
        CommandChain(),
        { 1L },
        changed = {},
        outOfStep = {},
      )
    val document = RdDocumentVersion(0, VersionHashes.reset("undone"))
    val patch =
      RdPatch(
        listOf(RdResetDocumentChange("undone", otherId, document, RdDocumentVersion(-1, 0), "")),
        emptyList(),
        emptyList(),
        listOf(RdPatchDocumentVersion(document, "", otherId)),
      )
    listOf(session, other).answered(session, 1, patch)
    assertEquals("undone", other.text)
    assertEquals("foo bar", session.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Replace all marks the whole text replaced.
   */
  @Test
  fun replaceAllMarksTheWholeTextReplaced() {
    session.replace(
      offset = 0,
      oldText = "foo",
      newText = "x",
      caretAfter = 5,
      wholeTextReplaced = true,
    )
    assertEquals("x bar", session.text)
    assertEquals(5, session.caret)
    val change =
      assertIs<RdDocumentChange>(assertIs<RdApplyPatchRequest>(sent.first()).patch.changes[2])
    assertEquals(true, change.isWholeTextReplaced)
  }

  private fun versions(patch: RdPatchItemVersion?) = (patch as RdPatchDocumentVersion).version

  private fun expected(request: RdRequest) =
    versions(
      assertIs<RdApplyPatchRequest>(request).patch.expectedItemVersions.single {
        it is RdPatchDocumentVersion
      },
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/603
   *
   * The backend answers a replacement with success though its text didn't change. The command after
   * it expects the version after the change; asked for twice, the edit is lost, and the user hears.
   */
  @Test
  fun aReplacementTheBackendDidntTakeIsFound() {
    var answered = false
    session.replace(4, "bar", "baz", 7, false) { answered = true }
    val replacement = assertIs<RdApplyPatchRequest>(sent[0]).patch
    assertEquals(
      versions(replacement.updatedItemVersions.single { it is RdPatchDocumentVersion }),
      expected(sent[1]),
    )
    session.response(1, replacement)
    // Sent before that answer: only sent again. Then the first and the second real refusal.
    session.retry(2, "not matched expected versions")
    session.retry(3, "not matched expected versions")
    assertEquals(0, lostEdits)
    session.retry(4, "not matched expected versions")
    assertEquals(1, lostEdits)
    assertEquals(1, outOfStep.size)
    session.dropPending()
    session.recovered(null)
    assertTrue(answered)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/603
   *
   * The backend refused the replacement openly: the command after it expects the old version, so
   * nothing counts as lost.
   */
  @Test
  fun aReplacementRefusedOpenlyIsntLost() {
    session.replace(4, "bar", "baz", 7, false)
    val before =
      versions(
        assertIs<RdApplyPatchRequest>(sent[0]).patch.expectedItemVersions.single {
          it is RdPatchDocumentVersion
        },
      )
    session.failure(1)
    session.retry(2, "not matched expected versions")
    assertEquals(before, expected(sent.last()))
    session.response(3, noChange)
    assertEquals("foo bar", session.text)
    assertEquals(0, lostEdits)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * The text the backend confirmed last stays the base while more is typed; a save of it is known
   * by its version, a save of another version isn't.
   */
  @Test
  fun theBaseIsTheConfirmedText() {
    val hash = VersionHashes.reset("foo bar")
    assertEquals("foo bar", session.confirmedText(0, hash))
    session.type('x')
    session.type('y')
    val unconfirmed = checkNotNull(session.unconfirmed("/work/Main.java", "saved", "/work"))
    assertEquals("foo bar", unconfirmed.base)
    assertEquals(session.text, unconfirmed.result)
    assertEquals("saved", unconfirmed.savedHash)
    assertEquals("foo bar", session.confirmedText(0, hash))
    assertEquals(null, session.confirmedText(session.documentVersionValue.toLong(), hash))
    assertEquals(null, session.confirmedText(null, null))
  }

  private fun drop(start: Int, end: Int, to: Int, copies: Boolean = false) =
    session.drop(TextDrop(session.text, start, end, to, copies))

  private fun selected() =
    session.carets.single().let { Triple(it.offset, it.selectionStart, it.selectionEnd) }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/767
   *
   * Dragged text goes to its new place in one command, before or behind the old one, and is
   * selected there with the caret at its start; copied, the old text stays.
   */
  @Test
  fun draggedTextMovesInOneCommand() {
    drop(4, 7, 0)
    assertEquals("barfoo ", session.text)
    assertEquals(Triple(0, 0, 3), selected())
    val withChanges =
      sent.filterIsInstance<RdApplyPatchRequest>().filter { request ->
        request.patch.changes.any { it is RdDocumentChange }
      }
    assertEquals(
      listOf(Triple(4, "bar", ""), Triple(0, "", "bar")),
      withChanges.single().patch.changes.filterIsInstance<RdDocumentChange>().map {
        Triple(it.offset, it.oldText, it.newText)
      },
    )
    drop(0, 3, 7)
    assertEquals("foo bar", session.text)
    assertEquals(Triple(4, 4, 7), selected())
    drop(0, 3, 7, copies = true)
    assertEquals("foo barfoo", session.text)
    assertEquals(Triple(7, 7, 10), selected())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/767
   *
   * The dragged text is never lost: a refused move leaves it at its old place, and so do a
   * read-only file, a text that changed meanwhile and a drop on itself.
   */
  @Test
  fun aRefusedDropLeavesTheText() {
    drop(4, 7, 0)
    session.failure(1)
    assertEquals("foo bar", session.text)

    val sentBefore = sent.size
    session.drop(TextDrop("foo bar!", 4, 7, 0, copies = false))
    for (to in 4..7) drop(4, 7, to)
    drop(4, 7, 5, copies = true)
    assertEquals(sentBefore, sent.size)
    writable = false
    drop(4, 7, 0)
    assertEquals(1, refusals)
    assertEquals("foo bar", session.text)
    assertEquals(sentBefore, sent.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/586
   *
   * Replace All in a file is one change of the whole text, and tells the count also when the
   * replacement is the text that was there. A selection that was searched stays around the text.
   */
  @Test
  fun `Replace All tells the count`() {
    val counts = mutableListOf<Int>()
    fun replaceEvery(replacement: String) =
      session.replaceAll(ReplaceAll("foo bar", listOf(4..6 to replacement), 0 to 7)) {
        counts += it
      }
    replaceEvery("bar")
    assertEquals(listOf(1) to "foo bar", counts.toList() to session.text)
    replaceEvery("barn")
    assertEquals(listOf(1, 1) to "foo barn", counts.toList() to session.text)
    assertEquals(0 to 8, session.selectionStart to session.selectionEnd)
    val changes =
      sent
        .filterIsInstance<RdApplyPatchRequest>()
        .flatMap { it.patch.changes }
        .filterIsInstance<RdDocumentChange>()
    assertEquals(listOf(true), changes.map { it.isWholeTextReplaced })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/982
   *
   * A read-only file outside the project is refused here, once, and the caret stays.
   */
  @Test
  fun `Replace All in a read-only file outside the project changes nothing`() {
    writable = false
    mayAsk = true
    session.moveCaret(5)
    val counts = mutableListOf<Int>()
    session.replaceAll(ReplaceAll("foo bar", listOf(0..2 to "x", 4..6 to "y"), null)) {
      counts += it
    }
    var answered = 0
    while (answered < sent.size) {
      val request = sent[answered++]
      session.response(answered.toLong(), assertIs<RdApplyPatchRequest>(request).patch)
    }
    assertEquals("foo bar" to 5, session.text to session.caret)
    assertEquals(1, refusals)
    assertEquals(emptyList(), counts)
  }
}
