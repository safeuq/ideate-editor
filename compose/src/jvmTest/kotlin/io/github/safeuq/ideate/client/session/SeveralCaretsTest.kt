package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.DocOffsetAndVirtualModel
import com.jetbrains.rd.ide.model.EditorTimestampModel
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdApplyPatchRequest
import com.jetbrains.rd.ide.model.RdCaret
import com.jetbrains.rd.ide.model.RdCaretId
import com.jetbrains.rd.ide.model.RdCaretState
import com.jetbrains.rd.ide.model.RdCaretStateChange
import com.jetbrains.rd.ide.model.RdCaretStateSnapshot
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
import com.jetbrains.rd.ide.model.RdTypeKeyRequest
import com.jetbrains.rd.ide.model.TextControlLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Two carets from the backend in "one two three": number 1 at 3, and number 2, added there by Clone
 * Caret Above and so the primary, at 0 with "on" selected.
 */
class SeveralCaretsTest {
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
  private val outOfStep = mutableListOf<String>()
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
      { request ->
        sent += request
        sent.size.toLong()
      },
      changed = {},
      outOfStep = { outOfStep += it },
    )
  private val document = RdDocumentVersion(0, VersionHashes.reset(TEXT))
  private val older = EditorCaret(RdCaretId(true, 1), 3)
  private val newer = EditorCaret(RdCaretId(false, 2), 0, 0, 2)
  /** `EditorVersionsKt.computeHash`: number 2, the first in the text, with its selection 0..2. */
  private val initial = 127L * 31 + 2
  private val version =
    RdEditorVersion(0, document.hash, initial * 31 + (initial * 31) * (initial * 31 + 2))

  init {
    session.backendPatch(
      RdPatch(
        listOf(RdResetDocumentChange(TEXT, documentId, document, RdDocumentVersion(-1, 0), "")),
        emptyList(),
        emptyList(),
        listOf(RdPatchDocumentVersion(document, "", documentId)),
      ),
    )
    session.backendPatch(
      RdPatch(
        listOf(RdCaretStateSnapshot(false, state(newer, older), control)),
        emptyList(),
        emptyList(),
        listOf(RdPatchEditorVersion(version, control)),
      ),
    )
  }

  private fun state(vararg carets: EditorCaret) =
    RdCaretState(
      newer.id,
      carets.map {
        RdCaret(
          it.id,
          at(it.offset),
          RdSelection(at(it.selectionStart), at(it.selectionEnd)),
        )
      },
      document,
    )

  private fun at(offset: Int) = DocOffsetAndVirtualModel(offset, 0, false)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — the session kept only the first caret
   * the backend sent, and always as number 1, so its version didn't match the backend's.
   */
  @Test
  fun theBackendsCaretsAreKept() {
    assertEquals(emptyList(), outOfStep)
    assertEquals(listOf(newer, older), session.carets)
    assertEquals(
      listOf(0, 0, 2),
      listOf(session.caret, session.selectionStart, session.selectionEnd),
    )
    val editor = session.actionTimestamps().models.filterIsInstance<EditorTimestampModel>().single()
    assertEquals(listOf(0, 3), editor.carets.map { it.offset.offset })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — a letter typed while the backend has
   * a second caret, which Ideate doesn't show, must not go in there too.
   */
  @Test
  fun typingFirstLeavesOnlyThePrimaryCaret() {
    session.type('x')
    val patch = assertIs<RdApplyPatchRequest>(sent[0]).patch
    val change = patch.changes.filterIsInstance<RdCaretStateChange>().single()
    assertEquals(state(newer, older), change.oldState)
    assertEquals(state(newer), change.newState)
    assertIs<RdTypeKeyRequest>(sent[1])
    assertEquals("xe two three", session.text)
    assertEquals(listOf(EditorCaret(newer.id, 1)), session.carets)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — the same for a click or an arrow key,
   * also when the primary caret is there already.
   */
  @Test
  fun aMoveLeavesOnlyThePrimaryCaret() {
    session.moveCaret(0, 2)
    assertEquals(1, session.carets.size)
    session.moveCaret(5)
    assertEquals(listOf(EditorCaret(newer.id, 5)), session.carets)
    assertEquals(emptyList(), outOfStep)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — when the backend refuses the edit,
   * the carets are the backend's again.
   */
  @Test
  fun aRefusedChangeBringsTheCaretsBack() {
    session.moveCaret(0, 2)
    assertEquals(1, sent.size)
    session.failure(1)
    assertEquals(listOf(newer, older), session.carets)
  }

  private companion object {
    const val TEXT = "one two three"
  }
}
