package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.DocOffsetAndVirtualModel
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdApplyPatchRequest
import com.jetbrains.rd.ide.model.RdCallEditorActionRequest
import com.jetbrains.rd.ide.model.RdCaret
import com.jetbrains.rd.ide.model.RdCaretId
import com.jetbrains.rd.ide.model.RdCaretState
import com.jetbrains.rd.ide.model.RdCaretStateChange
import com.jetbrains.rd.ide.model.RdCaretStateSnapshot
import com.jetbrains.rd.ide.model.RdDocumentChange
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RdEditorVersion
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdPatch
import com.jetbrains.rd.ide.model.RdPatchDocumentVersion
import com.jetbrains.rd.ide.model.RdPatchEditorVersion
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdRequest
import com.jetbrains.rd.ide.model.RdResetDocumentChange
import com.jetbrains.rd.ide.model.RdSelection
import com.jetbrains.rd.ide.model.RdTextModificationKind
import com.jetbrains.rd.ide.model.RdTypeKeyRequest
import com.jetbrains.rd.ide.model.TextControlLocation
import com.jetbrains.rd.ide.model.fleetRpcModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.ui.TextChange as TextReplacement
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * The edit session against a small model of the backend that builds its answers the way the backend
 * does (docs/edit-protocol-backend.md 4 and 7): a caret snapshot before and after each document
 * change, one editor version step per caret item.
 */
class EditRetryTest {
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
  private val sent = mutableListOf<Pair<Long, RdRequest>>()
  private val outOfStep = mutableListOf<String>()
  /** What the session told [ClientSession] about the text. */
  private val edits = mutableListOf<EditSession.TextEdit>()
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
      { request -> (sent.size + 1L).also { sent += it to request } },
      changed = { edits += it },
      outOfStep = { outOfStep += it },
      mayAsk = { mayAsk },
    )
  private var mayAsk = false

  /** The backend's copy of the editor. */
  private var text = ""
  private var document = RdDocumentVersion(0, VersionHashes.reset(""))
  private var editor = RdEditorVersion(0, document.hash, VersionHashes.caret(1, 0, 0, 0))

  init {
    // Opening the file: the text, then the caret.
    session.backendPatch(
      RdPatch(
        listOf(RdResetDocumentChange("", documentId, document, RdDocumentVersion(-1, 0), "")),
        emptyList(),
        emptyList(),
        listOf(RdPatchDocumentVersion(document, "", documentId)),
      ),
    )
    session.backendPatch(
      RdPatch(
        listOf(RdCaretStateSnapshot(false, caretState(0, document), control)),
        emptyList(),
        emptyList(),
        listOf(RdPatchEditorVersion(editor, control)),
      ),
    )
  }

  private fun caretState(offset: Int, version: RdDocumentVersion): RdCaretState {
    val id = RdCaretId(true, 1)
    fun position(at: Int) = DocOffsetAndVirtualModel(at, 0, false)
    return RdCaretState(
      id,
      listOf(RdCaret(id, position(offset), RdSelection(position(offset), position(offset)))),
      version,
    )
  }

  /** The backend inserts [inserted] at [offset] and leaves the caret at [caretAfter]. */
  private fun insert(
    offset: Int,
    inserted: String,
    caretBefore: Int,
    caretAfter: Int,
    kind: RdTextModificationKind = RdTextModificationKind.NotSpecified,
  ) = change(offset, "", inserted, caretBefore, caretAfter, kind)

  /** The backend puts [inserted] in the place of [removed] at [offset]. */
  private fun change(
    offset: Int,
    removed: String,
    inserted: String,
    caretBefore: Int,
    caretAfter: Int,
    kind: RdTextModificationKind = RdTextModificationKind.NotSpecified,
  ): RdPatch {
    val documentBefore = document
    val editorBefore = editor
    val documentAfter =
      RdDocumentVersion(
        document.value + 1,
        VersionHashes.change(document.hash, offset, offset, text.length, removed, inserted),
      )
    val change =
      RdDocumentChange(
        offset,
        offset,
        inserted,
        removed,
        kind,
        text.length,
        null,
        false,
        documentId,
        documentAfter,
        documentBefore,
        "",
      )
    text = text.replaceRange(offset, offset + removed.length, inserted)
    document = documentAfter
    editor =
      RdEditorVersion(
        editorBefore.caretModelVersion + 2,
        documentAfter.hash,
        VersionHashes.caret(1, caretAfter, caretAfter, caretAfter),
      )
    return RdPatch(
      listOf(
        RdCaretStateSnapshot(true, caretState(caretBefore, documentBefore), control),
        change,
        RdCaretStateSnapshot(true, caretState(caretAfter, documentAfter), control),
      ),
      emptyList(),
      listOf(
        RdPatchEditorVersion(editorBefore, control),
        RdPatchDocumentVersion(documentBefore, "", documentId),
      ),
      listOf(
        RdPatchEditorVersion(editor, control),
        RdPatchDocumentVersion(documentAfter, "", documentId),
      ),
    )
  }

  /** The backend's answer to a transparent marker: no change. */
  private val marker = RdPatch(emptyList(), emptyList(), emptyList(), emptyList())

  private fun typed(id: Long) = (sent.first { it.first == id }.second as RdTypeKeyRequest).char

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/59
   *
   * Only the caret moves the backend makes by itself count, so navigating to a symbol centres the
   * caret's line; the snapshot of the opened file is not a move.
   */
  @Test
  fun onlyCaretMovesTheBackendMakesByItselfAreCounted() {
    // The caret snapshot that comes with the opened file is not a move.
    assertEquals(0, session.backendCaretMoves)
    // Navigation: the backend moves the caret, e.g. to a symbol chosen in Search Everywhere.
    session.backendPatch(
      RdPatch(
        listOf(RdCaretStateChange(caretState(0, document), caretState(0, document), control)),
        emptyList(),
        emptyList(),
        listOf(RdPatchEditorVersion(editor, control)),
      ),
    )
    assertEquals(1, session.backendCaretMoves)
    // The caret in an answer to typing is not.
    session.type('a')
    session.response(1, insert(0, "a", 0, 1))
    assertEquals(1, session.backendCaretMoves)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/48
   *
   * An answer like the guess only confirms it: it does not take our versions back while later edits
   * are pending, which is what made the first refused edit after a reconnect.
   */
  @Test
  fun answersLikeTheGuessOnlyConfirmIt() {
    session.type('a')
    session.response(1, insert(0, "a", 0, 1))
    session.response(2, marker)
    assertEquals("a", session.text)
    assertTrue(outOfStep.isEmpty())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/923
   *
   * A click made before the last letters are answered keeps its place when the backend adds a line
   * above and everything runs again.
   */
  @Test
  fun aClickKeepsItsPlaceWhenTheActionsRunAgain() {
    session.backendPatch(insert(0, "one\ntwo", 0, 0))
    val drawn = drawn()
    session.type('a')
    session.moveCaret(5, 5, drawn)
    session.type('X')
    assertEquals("aone\ntXwo", session.text)
    session.backendPatch(insert(0, "top\n", 0, 4))
    assertEquals("top\naone\ntXwo", session.text)
    assertTrue(outOfStep.isEmpty())
  }

  private fun drawn() =
    EditorFile(
      "Main.java",
      session.text,
      emptyList(),
      emptyList(),
      version = session.backendDocumentVersion,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/796
   *
   * In a Unified diff the backend answers a letter with the change of the file too. That is no
   * other answer: taking it for one undid and repeated every letter still on its way.
   */
  @Test
  fun aChangeOfAnotherDocumentIsNoDifferentAnswer() {
    session.type('a')
    session.type('b')
    val answer = insert(0, "a", 0, 1)
    val other = RdDocumentIdWithFileId(RdFileIdOld("file", "Other.java"))
    val inFile =
      answer.changes.filterIsInstance<RdDocumentChange>().single().let {
        RdDocumentChange(
          40,
          40,
          it.newText,
          it.oldText,
          it.modificationKind,
          90,
          null,
          false,
          other,
          RdDocumentVersion(8, 8),
          RdDocumentVersion(7, 7),
          "",
        )
      }
    edits.clear()
    session.response(
      1,
      RdPatch(
        listOf(inFile) + answer.changes,
        emptyList(),
        answer.expectedItemVersions,
        answer.updatedItemVersions,
      ),
    )
    assertEquals("ab", session.text)
    assertEquals(emptyList(), edits)
    assertTrue(outOfStep.isEmpty())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/47
   *
   * An answer unlike the guess rebases: the pending edits are undone, it is applied with its
   * versions checked, and the pending actions run again on the new text.
   */
  @Test
  fun aDifferentAnswerIsTakenAndLaterTypingRunsAgainOnIt() {
    session.type('(')
    session.type('a')
    // The backend closed the parenthesis.
    session.response(1, insert(0, "()", 0, 1))
    assertEquals("(a)", session.text)
    assertEquals(2, session.caret)
    session.response(2, marker)
    session.response(3, insert(1, "a", 1, 2))
    session.response(4, marker)
    assertEquals("(a)", session.text)
    assertTrue(outOfStep.isEmpty())
  }

  /** [answer] with the caret put once more where it is, as the backend's paste does. */
  private fun withOneMoreCaretStep(answer: RdPatch, caret: Int): RdPatch {
    editor = RdEditorVersion(editor.caretModelVersion + 1, editor.documentHash, editor.hash)
    return RdPatch(
      answer.changes +
        RdCaretStateChange(caretState(caret, document), caretState(caret, document), control),
      answer.features,
      answer.expectedItemVersions,
      answer.updatedItemVersions.map {
        if (it is RdPatchEditorVersion) RdPatchEditorVersion(editor, control) else it
      },
    )
  }

  private fun expectedCaretVersion() =
    (sent.last().second as RdApplyPatchRequest)
      .patch
      .expectedItemVersions
      .filterIsInstance<RdPatchEditorVersion>()
      .single()
      .version

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/944
   *
   * The backend's paste and Delete Line can move the caret one time more than the guess. The caret
   * move after it goes out with the backend's count, else it is refused and the next letter lands
   * at the old place.
   */
  @Test
  fun aCaretMoveAfterAPasteFitsTheBackendsCount() {
    session.paste("pq")
    session.response(1, withOneMoreCaretStep(insert(0, "pq", 0, 2), 2))
    session.response(2, marker)
    session.moveCaret(1)
    assertEquals(editor, expectedCaretVersion())
    session.type('X')
    assertEquals("pXq", session.text)
    assertTrue(outOfStep.isEmpty())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/944
   *
   * The same with letters already typed when the paste's answer comes: they stay, once.
   */
  @Test
  fun lettersTypedBeforeThePastesAnswerStay() {
    session.paste("pq")
    session.type('a')
    session.type('b')
    session.response(1, withOneMoreCaretStep(insert(0, "pq", 0, 2), 2))
    session.response(2, marker)
    session.response(3, insert(2, "a", 2, 3))
    session.response(4, marker)
    session.response(5, insert(3, "b", 3, 4))
    session.response(6, marker)
    session.moveCaret(3)
    assertEquals(editor, expectedCaretVersion())
    assertEquals("pqab", session.text)
    assertTrue(outOfStep.isEmpty())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/48
   *
   * Edits typed after an answer build on the versions after that answer, never on older ones.
   */
  @Test
  fun anEarlierAnswerDoesntTakeOurVersionsBack() {
    session.type('x')
    session.type('y')
    session.response(1, insert(0, "x", 0, 1))
    session.response(2, marker)
    // Typed after that answer: must build on the versions after 'y', not after 'x'.
    session.type('(')
    session.response(3, insert(1, "y", 1, 2))
    session.response(4, marker)
    // The backend closed the parenthesis: applied with checks against our versions after 'y'.
    session.response(5, insert(2, "()", 2, 3))
    assertEquals("xy()", session.text)
    assertTrue(outOfStep.isEmpty())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/47
   *
   * Typing goes on while answers are pending; it never waits for the backend.
   */
  @Test
  fun typingGoesOnWhileAnswersArePending() {
    session.type('(')
    session.response(1, insert(0, "()", 0, 1))
    session.type('b')
    assertEquals("(b)", session.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/42
   *
   * An RdRetryResponse re-sends the refused request and every later one, once.
   */
  @Test
  fun aRetrySendsEveryPendingRequestAgain() {
    session.type('a')
    session.type('b')
    val first = sent.toList()
    session.retry(1)
    assertEquals(first.map { it.second }, sent.drop(first.size).map { it.second })
    assertEquals("ab", session.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/47
   *
   * A second retry of the same request undoes that edit and sends the rest again, as JetBrains
   * Client does.
   */
  @Test
  fun aSecondRetryDropsThatEditAndSendsTheRestAgain() {
    session.type('a')
    session.type('b')
    session.retry(1)
    sent.clear()
    session.retry(5)
    assertEquals("b", session.text)
    // The marker after 'a', then 'b' typed again at 0 with its marker.
    assertEquals(3, sent.size)
    assertEquals('b', typed(sent[1].first))
  }

  /** The id the Enter was last sent with. */
  private fun lastEnter() = sent.last { it.second is RdCallEditorActionRequest }.first

  /**
   * Row 99 (docs/plans/typing-out-of-step.md): the backend can't find the version the Enter's caret
   * timestamp names, on the first send and on the resend.
   */
  private fun typeEnterTheBackendCantPlace(message: String) {
    session.type('a')
    session.enter()
    session.type('b')
    session.response(1, insert(0, "a", 0, 1))
    session.response(2, marker)
    // Sent before those answers came: a stale retry, which only resends.
    session.retry(lastEnter(), message)
    // The Enter is now the head and nothing came since: first retry, then the second.
    session.retry(lastEnter(), message)
    session.retry(lastEnter(), message)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/278
   *
   * An Enter the backend can't place twice takes the backend's state instead of dropping the
   * newline.
   */
  @Test
  fun anEnterTheBackendCantPlaceTwiceTakesTheBackendsState() {
    typeEnterTheBackendCantPlace("The offset was changed beyond recovering")
    assertEquals(1, outOfStep.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/368
   *
   * Does not fail without the fix for issue 278; kept as a behaviour check.
   *
   * Any other second retry still drops the edit.
   */
  @Test
  fun otherSecondRetriesStillDropTheEdit() {
    typeEnterTheBackendCantPlace("Caret position was changed")
    assertTrue(outOfStep.isEmpty())
    assertEquals("ab", session.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/47
   *
   * A failure drops only that edit; the ones after it stay pending and are sent again.
   */
  @Test
  fun aRefusedEditIsUndoneAndTheRestKept() {
    session.type('a')
    session.type('b')
    session.failure(1)
    assertEquals("b", session.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/47
   *
   * A version mismatch in an answer calls for the backend's editor state rather than guessing on.
   */
  @Test
  fun versionsThatDontMatchTheBackendsCallForItsState() {
    session.type('a')
    document = RdDocumentVersion(0, 42)
    // An answer unlike the guess is applied with checks (one like it only gives its versions).
    session.response(1, insert(0, "ab", 0, 1))
    assertEquals(1, outOfStep.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/43
   *
   * While the refused-edit recovery takes the backend's state (dropAllRequests, getEditorStates),
   * typing waits instead of building on versions the backend no longer has.
   */
  @Test
  fun whileTakingTheBackendsStateTypingWaits() {
    session.type('a')
    session.dropPending()
    assertEquals("", session.text)
    session.type('x')
    assertEquals("", session.text)
    session.recovered(null)
    session.type('c')
    assertEquals("c", session.text)
  }

  /** The backend's state as `getEditorStates` gives it: [text] with the caret at [caret]. */
  private fun editorState(text: String, caret: Int): RdPatch {
    val reset = RdDocumentVersion(1, VersionHashes.reset(text))
    return RdPatch(
      listOf(
        RdResetDocumentChange(text, documentId, reset, document, ""),
        RdCaretStateSnapshot(false, caretState(caret, reset), control),
      ),
      emptyList(),
      emptyList(),
      emptyList(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/827
   *
   * A new preview asks for the backend's state; an edit made before it comes goes on top of it.
   * When the backend refuses that edit, the state stays: with the versions from before it, every
   * later edit would be refused too.
   */
  @Test
  fun theBackendsStateGoesUnderAPendingEdit() {
    session.type('a')
    session.recovered(editorState("xy", 2))
    assertEquals("xya", session.text)
    session.failure(1)
    assertEquals("xy", session.text)
    assertEquals(listOf(1, 1), listOf(session.documentVersionValue, session.caretModelVersion))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/211
   *
   * A caret moved while taking the backends state is counted.
   */
  @Test
  fun aCaretMovedWhileTakingTheBackendsStateIsCounted() {
    // A diff side's next difference came out of step; the backend's state has its caret at 2.
    session.dropPending()
    session.recovered(editorState("abc", 2))
    assertEquals(2, session.caret)
    assertEquals(1, session.backendCaretMoves)
    // The same caret again (another editor's recovery) is no move.
    session.dropPending()
    session.recovered(editorState("abc", 2))
    assertEquals(1, session.backendCaretMoves)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/521
   *
   * The side the backend cut an insertion from reaches the highlights.
   */
  @Test
  fun theSideAnInsertionWasCutFromIsPassedOn() {
    edits.clear()
    session.backendPatch(insert(0, "  ", 0, 2, RdTextModificationKind.RightSide))
    assertEquals(
      listOf(EditSession.TextEdit(0, 0, 2, RdTextModificationKind.RightSide, blank = true)),
      edits,
    )
    assertEquals(emptyList(), outOfStep)
  }

  /**
   * [act] on "mno" with the caret after the "m": the backend takes it ([answer]), and before it
   * answers the marker it inserts "x" at the start itself and asks for the pending requests again.
   * The text here stays the backend's, and only the marker goes again.
   */
  private fun assertRunsOnce(act: () -> Unit, answer: () -> RdPatch) {
    session.backendPatch(insert(0, "mno", 0, 1))
    act()
    session.response(1, answer())
    val caret = session.caret
    session.backendPatch(insert(0, "x", caret, caret + 1))
    val textAfter = session.text
    val sentBefore = sent.size
    session.resendPending()
    assertEquals(
      listOf<Any>(RdApplyPatchRequest::class),
      sent.drop(sentBefore).map { it.second::class },
    )
    assertEquals(text, textAfter)
    session.response(sent.last().first, marker)
    assertEquals(text, session.text)
    assertEquals(emptyList(), outOfStep)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/614
   *
   * A typed key the backend took doesn't run again under a change of the backend's own.
   */
  @Test fun aTakenKeyRunsOnce() = assertRunsOnce({ session.type('a') }) { insert(1, "a", 1, 2) }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/614
   *
   * The same when the answer wasn't the guess: the backend closed the bracket.
   */
  @Test
  fun aTakenKeyWithAnotherAnswerRunsOnce() =
    assertRunsOnce({ session.type('(') }) { insert(1, "()", 1, 2) }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/614
   *
   * A taken Backspace doesn't delete a second character.
   */
  @Test
  fun aTakenBackspaceRunsOnce() =
    assertRunsOnce({ session.backspace() }) { change(0, "m", "", 1, 0) }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/614
   *
   * A taken Delete doesn't delete a second character.
   */
  @Test
  fun aTakenDeleteRunsOnce() = assertRunsOnce({ session.delete() }) { change(1, "n", "", 1, 1) }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/614
   *
   * A taken Enter doesn't add a second line.
   */
  @Test fun aTakenEnterRunsOnce() = assertRunsOnce({ session.enter() }) { insert(1, "\n", 1, 2) }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/614
   *
   * A taken paste isn't pasted twice.
   */
  @Test
  fun aTakenPasteRunsOnce() = assertRunsOnce({ session.paste("pq") }) { insert(1, "pq", 1, 3) }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/614
   *
   * The keys typed after the taken one still run again on the new text, and their answers come in
   * the order they were sent.
   */
  @Test
  fun keysAfterATakenOneKeepTheirOrder() {
    session.type('a')
    session.type('b')
    session.response(1, insert(0, "a", 0, 1))
    session.backendPatch(insert(0, "x", 1, 2))
    assertEquals("xab", session.text)
    assertEquals(4, sent.size)
    session.response(2, marker)
    session.response(3, insert(2, "b", 2, 3))
    session.response(4, marker)
    assertEquals("xab", session.text)
    assertEquals(emptyList(), outOfStep)
  }

  /** The backend moves the caret, without a change of the text. */
  private fun caretMove(from: Int, to: Int): RdPatch {
    val before = editor
    editor =
      RdEditorVersion(
        before.caretModelVersion + 1,
        document.hash,
        VersionHashes.caret(1, to, to, to),
      )
    return RdPatch(
      listOf(RdCaretStateChange(caretState(from, document), caretState(to, document), control)),
      emptyList(),
      listOf(RdPatchEditorVersion(before, control)),
      listOf(RdPatchEditorVersion(editor, control)),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/600
   *
   * A refused Undo changes no text, but the backend already moved its caret to the change: the
   * caret here follows.
   */
  @Test
  fun aRefusedUndoMovesTheCaretLikeTheBackend() {
    session.type('a')
    session.response(1, insert(0, "a", 0, 1))
    session.response(2, marker)
    session.moveCaret(0)
    session.response(3, caretMove(1, 0))
    assertEquals(0, session.caret)
    session.undo()
    session.response(4, caretMove(0, 1))
    assertEquals(1, session.caret)
    assertEquals("a", session.text)
    // The versions fit too: the next key is checked against them.
    session.type('(')
    session.response(5, insert(1, "()", 1, 2))
    assertEquals("a()", session.text)
    assertEquals(emptyList(), outOfStep)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/902
   *
   * The backend changes the text behind the caret and sends no caret with it. Its caret state still
   * names the text's version before that, so the next move here goes as a whole state; a change
   * would name an old state the backend doesn't have. The move after it is a change again.
   */
  @Test
  fun aMoveAfterAChangeBehindTheCaretIsSentAsAWholeState() {
    val opened = document
    document = RdDocumentVersion(1, VersionHashes.change(opened.hash, 0, 0, 0, "", "abc"))
    session.backendPatch(
      RdPatch(
        listOf(
          RdDocumentChange(
            0,
            0,
            "abc",
            "",
            RdTextModificationKind.NotSpecified,
            0,
            null,
            false,
            documentId,
            document,
            opened,
            "",
          ),
        ),
        emptyList(),
        listOf(RdPatchDocumentVersion(opened, "", documentId)),
        listOf(RdPatchDocumentVersion(document, "", documentId)),
      ),
    )
    session.moveCaret(1)
    val whole = sentPatch(1).changes.filterIsInstance<RdCaretStateSnapshot>().single()
    assertTrue(whole.documentChangeWrapping)
    assertEquals(caretState(1, document), whole.state)
    session.moveCaret(2)
    val change = sentPatch(2).changes.filterIsInstance<RdCaretStateChange>().single()
    assertEquals(caretState(1, document), change.oldState)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/902
   *
   * The caret moves while a letter is unanswered, and the backend refuses the letter twice. The
   * move is sent again and names the state the backend has, without the letter.
   */
  @Test
  fun aMoveSentAgainNamesTheBackendsState() {
    session.backendPatch(insert(0, "xyz", 0, 0))
    session.type('a')
    session.moveCaret(3)
    session.retry(1)
    val again = sent.indexOfLast { it.second is RdTypeKeyRequest } + 1L
    sent.clear()
    session.retry(again)
    assertEquals("xyz", session.text)
    val move =
      sent.map { it.second }.filterIsInstance<RdApplyPatchRequest>().flatMap { it.patch.changes }
    val change = move.filterIsInstance<RdCaretStateChange>().single()
    assertEquals(caretState(0, document), change.oldState)
    assertEquals(caretState(3, document), change.newState)
  }

  private val before = "1\n2\n3\n4\n5\n6\n"
  private val typed = "1\n2\n3b\n4\n5\n6e\n"
  private val outcomes = mutableListOf<PutBack>()

  /** Opens a file with [before], and puts the edits that made [typed] back. */
  private fun putBack() {
    session.backendPatch(insert(0, before, 0, 6))
    session.putBack(before, typed, sha256(before)) { outcomes += it }
  }

  private fun sentPatch(id: Long) =
    (sent.first { it.first == id }.second as RdApplyPatchRequest).patch

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * Two places are two changes of one command: one Undo, and nothing between them is touched. The
   * caret stays at its text.
   */
  @Test
  fun editsArePutBackInOneCommand() {
    putBack()
    assertEquals(typed, session.text)
    assertEquals(7, session.caret)
    assertEquals(
      listOf("e", "b"),
      sentPatch(1).changes.filterIsInstance<RdDocumentChange>().map { it.newText },
    )
    assertEquals(emptyList(), outcomes)
    session.response(1, sentPatch(1))
    session.type('x')
    session.response(2, marker)
    assertEquals(emptyList(), outcomes)
    session.failure(3)
    session.response(4, marker)
    assertEquals(listOf<PutBack>(PutBack.Done(5)), outcomes)
    assertTrue(outOfStep.isEmpty())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * Another client was faster: the edits are compared with the new text, not put in at their old
   * places. In the same line, nothing goes in and the caller hears of the conflict.
   */
  @Test
  fun editsArePutBackIntoTheTextAnotherClientLeft() {
    putBack()
    session.backendPatch(change(0, "1", "one", 6, 8))
    assertEquals("one\n2\n3b\n4\n5\n6e\n", session.text)
    session.backendPatch(change(6, "3", "three", 8, 12))
    assertEquals("one\n2\nthree\n4\n5\n6\n", session.text)
    session.retry(1)
    session.response(3, marker)
    session.response(4, marker)
    assertEquals(session.text, (outcomes.single() as PutBack.Conflict).now)
    assertTrue(outOfStep.isEmpty())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * The backend refused the edit: the caller hears what is missing, so the kept copy stays.
   */
  @Test
  fun aRefusedEditIsStillMissing() {
    putBack()
    session.failure(1)
    session.response(2, marker)
    assertEquals(before, session.text)
    assertEquals(listOf<PutBack>(PutBack.Refused), outcomes)
  }

  /** How many requests [answerBackspaces] has answered. */
  private var answered = 0

  /** The backend answers what came since the last time; Backspace takes the text's last letter. */
  private fun answerBackspaces() {
    while (answered < sent.size) {
      val (id, request) = sent[answered++]
      val end = text.length
      session.response(
        id,
        if (request is RdCallEditorActionRequest)
          change(end - 1, text.takeLast(1), "", end, end - 1)
        else marker,
      )
    }
  }

  /** The commands the backend got from the completion of [completing]. */
  private val commands = CopyOnWriteArrayList<JsonObject>()

  /** The entries the completion of [completing] shows. */
  private var shown: List<String>? = null

  /** The backend's answers to the completion of [completing]. */
  private lateinit var respond: (JsonObject) -> Unit

  /**
   * Runs [steps] with a completion for [session], whose text is `return weight`. After each one the
   * backend has its commands.
   */
  private fun completing(vararg steps: (Completion) -> Unit) =
    FakeBackend().use { fake ->
      fake.backend { protocol ->
        protocol.fleetRpcModel.outgoing.advise(protocol.lifetime) { message ->
          val envelope = Json.parseToJsonElement(message.message).jsonObject
          val payload = Json.parseToJsonElement(envelope.string("payload")).jsonObject
          if (payload.string("type") == "stream_data") commands += payload["data"]!!.jsonObject
        }
      }
      lateinit var completion: Completion
      val connection = fake.connection
      var fleet: FleetRpc? = null
      fake.client {
        connection.attach(connection.lifetime, onLost = {}) { fleet = connection.fleet(it) }
      }
      fake.client {
        session.backendPatch(insert(0, "return weight", 0, 13))
        completion =
          Completion(
            fleet!!,
            { respond = it },
            connection.completionCommands,
            "project",
            { null },
            { lookup -> shown = lookup?.items?.map { it.id } },
            {},
          )
      }
      steps.forEach { step ->
        fake.client { step(completion) }
        fake.settle()
      }
    }

  private fun Completion.press() {
    if (!backspace(session)) session.backspace()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/930
   *
   * Backspaces quicker than the backend's answers, past the start of the word: the list that waited
   * for the first answer opened then and offered everything, and Enter wrote its first entry.
   */
  @Test
  fun quickBackspacesPastTheWordOpenNoList() =
    completing(
      { completion ->
        completion.complete("Main.java", session)
        assertTrue(completion.isOpen)
        repeat(6) { completion.press() }
        answerBackspaces()
        assertEquals("return ", session.text)
        assertEquals(false, completion.isOpen)
      },
    )

  /** Bug: https://github.com/safeuq/ideate-editor/issues/930 */
  @Test
  fun quickBackspacesInTheWordOpenTheListAgain() =
    completing(
      { completion ->
        completion.complete("Main.java", session)
        repeat(5) { completion.press() }
        assertEquals(false, completion.isOpen)
        answerBackspaces()
        assertEquals("return w", session.text)
        assertTrue(completion.isOpen)
      },
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/930
   *
   * What closes a list, e.g. a click or a semicolon, also ends the wait for one.
   */
  @Test
  fun aListThatWaitsForAnAnswerCanBeClosed() =
    completing(
      { completion ->
        for (close in
          listOf<() -> Unit>(
            { completion.cancel() },
            { completion.typed(session, ';') },
          )) {
          completion.complete("Main.java", session)
          completion.press()
          close()
          answerBackspaces()
          assertEquals(false, completion.isOpen)
        }
        assertEquals("return weig", session.text)
      },
    )

  /** The completion's first request, the one it starts itself. */
  private val firstRequest
    get() = commands.first { "request" in it }["request"]!!.jsonObject.id("id")

  /** The requests whose lookup [type], e.g. `Cancel`, was sent for. */
  private fun lookupEvents(type: String) =
    commands
      .mapNotNull { it["event"]?.jsonObject }
      .filter { it.string("type").endsWith(".$type") }
      .map { it.id("requestId") }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/934
   *
   * The backend starts a request again when a write action ends it, e.g. for the next letter. Its
   * lookup stays with the first request until it hears of an entry of the second one, and ignores a
   * Cancel for another request: it stayed open, and no list came by itself any more.
   */
  @Test
  fun aListWhoseRequestStartsAgainIsClosedInTheBackend() {
    completing(
      { it.complete("Main.java", session) },
      {
        newItem("old", firstRequest)
        restartedAs("second", firstRequest)
        assertEquals(listOf("old"), shown)
      },
      { it.cancel() },
    )
    assertTrue(firstRequest in lookupEvents("Cancel"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/934
   *
   * The entries of the new request take the place of the old ones, which the backend no longer
   * knows: choosing one wrote nothing.
   */
  @Test
  fun theEntriesOfTheRequestThatStartedAgainReplaceTheOldOnes() {
    completing(
      { it.complete("Main.java", session) },
      {
        newItem("old", firstRequest)
        restartedAs("second", firstRequest)
        newItem("new", "second")
        assertEquals(listOf("new"), shown)
      },
      { it.key(LookupKey.ACCEPT) },
    )
    assertEquals(listOf(firstRequest, "second"), lookupEvents("LookupStateChanged"))
    assertEquals(listOf("second"), lookupEvents("ItemSelected"))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/934 */
  @Test
  fun aRequestThatStartedAgainWithoutEntriesClosesTheList() {
    completing(
      { it.complete("Main.java", session) },
      {
        newItem("old", firstRequest)
        restartedAs("second", firstRequest)
        response("CompletionItemsFinished", "second")
        assertEquals(null, shown)
      },
    )
    assertTrue(firstRequest in lookupEvents("Cancel"))
  }

  private fun JsonObject.id(key: String) = this[key]!!.jsonObject.string("id")

  private fun uid(value: String) = buildJsonObject { put("id", value) }

  private fun response(type: String, request: String, fields: JsonObjectBuilder.() -> Unit = {}) {
    respond(
      buildJsonObject {
        put("sessionId", uid(commands.first().id("sessionId")))
        putJsonObject("event") {
          put("type", "$PROTOCOL.RpcCompletionResponseEvent.$type")
          put("requestId", uid(request))
          fields()
        }
      },
    )
  }

  private fun newItem(id: String, request: String) =
    response("NewItems", request) {
      putJsonArray("newItems") {
        addJsonObject {
          put("id", uid(id))
          put("lookupString", "weight")
          putJsonObject("presentation") {}
        }
      }
      putJsonObject("completionArrangement") {}
    }

  private fun restartedAs(request: String, before: String) =
    response("CompletionFinished", before) {
      putJsonObject("reason") {
        put("type", "RpcCompletionFinishReason.RestartingAfterWriteAction")
        putJsonObject("request") { put("id", uid(request)) }
      }
    }

  private companion object {
    const val PROTOCOL = "com.intellij.platform.completion.common.protocol"
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/982
   *
   * The match lies in a folded region: IntelliJ widens the selection to all of the region, so the
   * backend's Delete takes more than the one character. The rest is made from what really went.
   */
  @Test
  fun aFoldedRegionThatWentWithTheFirstCharacterComesBack() {
    session.backendPatch(insert(0, "one { two } two", 0, 0))
    mayAsk = true
    var isAllowed: Boolean? = null
    val later = listOf(TextReplacement(12, "two", "four"))
    session.replace(6, "two", "three", 0, false, later) { isAllowed = it }
    val moved = assertIs<RdApplyPatchRequest>(sent.first().second).patch
    session.response(1, moved)
    editor = moved.updatedItemVersions.filterIsInstance<RdPatchEditorVersion>().last().version
    session.response(2, change(4, "{ two }", "", 6, 4))
    var answered = 2L
    while (isAllowed == null && answered < sent.size) {
      answered++
      val request = sent.first { it.first == answered }.second
      session.response(answered, (request as? RdApplyPatchRequest)?.patch ?: marker)
    }
    assertEquals("one { three } four", session.text)
    assertEquals(true, isAllowed)
    assertEquals(emptyList(), outOfStep)
  }
}
