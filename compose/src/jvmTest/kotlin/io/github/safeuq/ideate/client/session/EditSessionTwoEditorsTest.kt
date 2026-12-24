package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.DocOffsetAndVirtualModel
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdCaret
import com.jetbrains.rd.ide.model.RdCaretId
import com.jetbrains.rd.ide.model.RdCaretState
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
import com.jetbrains.rd.ide.model.RdUndoRedoRequest
import com.jetbrains.rd.ide.model.TextControlLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * One file open in two parts of the window: one document, two editors. The backend's side is
 * modelled as traced (docs/plans/editor-splits.md): its answer to a letter has a snapshot of both
 * editors' carets before and after the change, so both editors' versions go up by two.
 */
class EditSessionTwoEditorsTest {
  private val documentId = RdDocumentIdWithFileId(RdFileIdOld("file", "Main.java"))
  private val projectId = RdProjectId("project")
  private val left = control(1)
  private val right = control(2)
  private val sent = mutableListOf<RdRequest>()
  private val outOfStep = mutableListOf<String>()
  private val edits = mutableListOf<EditSession.TextEdit>()
  private val session =
    EditSession(
      identity(left),
      CommandChain(),
      { request ->
        sent += request
        sent.size.toLong()
      },
      changed = { edits += it },
      outOfStep = { outOfStep += it },
    )

  private var text = "one two"
  private var document = RdDocumentVersion(0, VersionHashes.reset(text))
  private val carets = mutableMapOf(left to 0, right to 0)
  private val versions = carets.keys.associateWith { 0 }.toMutableMap()

  private fun control(index: Int) =
    KernelAwareTextControlId(
      "editor$index",
      documentId,
      index,
      TextControlLocation.EditorTab,
      "client",
      projectId,
    )

  private fun composite(index: Int) =
    RdFileEditorCompositeId(documentId.fileId, "client", index, projectId)

  private fun identity(control: KernelAwareTextControlId, known: Boolean = true) =
    EditorIdentity(
      documentId,
      control,
      EditorIdentity.textEditorId(composite(control.tabIndex)),
      projectId,
      fileEditorKnown = known,
    )

  private fun open(known: Boolean = true) {
    session.backendPatch(
      RdPatch(
        listOf(RdResetDocumentChange(text, documentId, document, RdDocumentVersion(-1, 0), "")),
        emptyList(),
        emptyList(),
        listOf(RdPatchDocumentVersion(document, "", documentId)),
      ),
    )
    session.backendPatch(caretOf(left))
    session.addEditor(identity(right, known))
    // Only the caret comes with the second editor, not the text.
    session.backendPatch(caretOf(right))
    edits.clear()
  }

  private fun caretOf(editor: KernelAwareTextControlId) =
    RdPatch(listOf(snapshot(editor)), emptyList(), emptyList(), listOf(version(editor)))

  private fun snapshot(editor: KernelAwareTextControlId): RdCaretStateSnapshot {
    val position = DocOffsetAndVirtualModel(carets.getValue(editor), 0, false)
    val id = RdCaretId(true, 1)
    return RdCaretStateSnapshot(
      true,
      RdCaretState(id, listOf(RdCaret(id, position, RdSelection(position, position))), document),
      editor,
    )
  }

  private fun version(editor: KernelAwareTextControlId): RdPatchEditorVersion {
    val at = carets.getValue(editor)
    return RdPatchEditorVersion(
      RdEditorVersion(versions.getValue(editor), document.hash, VersionHashes.caret(1, at, at, at)),
      editor,
    )
  }

  /** The backend inserts [inserted] at [editor]'s caret, which ends [forward] behind it. */
  private fun typed(
    editor: KernelAwareTextControlId,
    inserted: String,
    forward: Int = inserted.length,
  ): RdPatch {
    val offset = carets.getValue(editor)
    val order = listOf(editor) + (carets.keys - editor)
    val expected = order.map(::version) + RdPatchDocumentVersion(document, "", documentId)
    val snapshotsBefore = order.map(::snapshot)
    val from = document
    document =
      RdDocumentVersion(
        from.value + 1,
        VersionHashes.change(from.hash, offset, offset, text.length, "", inserted),
      )
    val change =
      RdDocumentChange(
        offset,
        offset,
        inserted,
        "",
        RdTextModificationKind.NotSpecified,
        text.length,
        null,
        false,
        documentId,
        document,
        from,
        "",
      )
    text = text.replaceRange(offset, offset, inserted)
    for (other in order) {
      val caret = carets.getValue(other)
      carets[other] =
        if (other == editor) offset + forward
        else if (caret > offset) caret + inserted.length else caret
      versions[other] = versions.getValue(other) + 2
    }
    return RdPatch(
      snapshotsBefore + change + order.map(::snapshot),
      emptyList(),
      expected,
      order.map(::version) + RdPatchDocumentVersion(document, "", documentId),
    )
  }

  private val marker = RdPatch(emptyList(), emptyList(), emptyList(), emptyList())

  /** Moves [editor]'s caret on both sides. */
  private fun moveCaret(editor: KernelAwareTextControlId, offset: Int) {
    session.select(editor)
    if (offset == carets[editor]) return
    session.moveCaret(offset)
    carets[editor] = offset
    versions[editor] = versions.getValue(editor) + 1
    session.response(sent.size.toLong(), marker.copyVersions(version(editor)))
  }

  private fun RdPatch.copyVersions(version: RdPatchEditorVersion) =
    RdPatch(
      listOf(snapshot(version.id as KernelAwareTextControlId)),
      features,
      emptyList(),
      listOf(version),
    )

  private fun caretIn(editor: KernelAwareTextControlId): Int {
    val selected = session.editorId
    session.select(editor)
    return session.caret.also { session.select(selected) }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * Each editor has its own caret; a letter in one moves the other's caret with the text.
   */
  @Test
  fun aLetterInOneEditorMovesTheCaretOfTheOther() {
    open()
    moveCaret(left, 4)
    moveCaret(right, 1)
    session.type('x')
    assertEquals("oxne two", session.text)
    assertEquals(5, caretIn(left))
    assertEquals(2, caretIn(right))
    assertEquals(right, (sent[2] as RdTypeKeyRequest).editorId)
    // The answer names both editors and is the guess: nothing is undone and typed again.
    edits.clear()
    session.response(3, typed(right, "x"))
    session.response(4, marker)
    assertEquals(emptyList(), edits)
    // Both versions are the backend's now: its next change passes the checks.
    session.backendPatch(typed(left, "!"))
    assertEquals("oxne !two", session.text)
    assertEquals(emptyList(), outOfStep)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * Right after a split both carets are at the same place. The other one stays before the letters,
   * and goes along only with a space after a space.
   */
  @Test
  fun lettersAtTheCaretOfTheOtherEditorLeaveItThere() {
    open()
    moveCaret(left, 3)
    moveCaret(right, 3)
    session.type('x')
    assertEquals(3, caretIn(left))
    edits.clear()
    session.response(3, typed(right, "x"))
    session.response(4, marker)
    assertEquals(emptyList(), edits)
    assertEquals(3, caretIn(left))
    assertEquals(emptyList(), outOfStep)

    moveCaret(left, 5)
    moveCaret(right, 5)
    session.type(' ')
    assertEquals("onex  two", session.text)
    assertEquals(6, caretIn(left))

    // A selection typed over: the other caret at its end stays before the letter.
    session.moveCaret(4, anchor = 6)
    session.type('y')
    assertEquals("onexytwo", session.text)
    assertEquals(4, caretIn(left))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * Going to the other editor waits for nothing, and a letter typed before that is typed again at
   * its own caret when the backend's answer to an earlier one differs.
   */
  @Test
  fun lettersStillUnansweredStayWithTheEditorTheyWereTypedIn() {
    open()
    moveCaret(right, 0)
    moveCaret(left, 7)
    session.select(right)
    session.type('(')
    session.type('a')
    session.select(left)
    session.type('b')
    assertEquals("(aone twob", session.text)
    // The backend closed the parenthesis.
    session.response(2, typed(right, "()", forward = 1))
    assertEquals("(a)one twob", session.text)
    assertEquals(left, session.editorId)
    assertEquals(11, session.caret)
    assertEquals(2, caretIn(right))
    session.response(3, marker)
    session.response(4, typed(right, "a"))
    session.response(5, marker)
    session.response(6, typed(left, "b"))
    session.response(7, marker)
    assertEquals(text, session.text)
    assertEquals(emptyList(), outOfStep)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * One of two editors closes: the other goes on, with the text and its own caret.
   */
  @Test
  fun closingOneEditorLeavesTheOther() {
    open()
    moveCaret(left, 3)
    moveCaret(right, 5)
    session.type('x')
    val answer = typed(right, "x")
    assertTrue(session.removeEditor(right))
    assertEquals(left, session.editorId)
    session.response(3, answer)
    session.response(4, marker)
    session.type('y')
    assertEquals("oney txwo", session.text)
    assertFalse(session.removeEditor(left), "the last editor closes with the session")
    assertEquals(emptyList(), outOfStep)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * A letter typed before the backend named the second file editor runs there, although the user
   * went back to the first one.
   */
  @Test
  fun heldLettersRunInTheirOwnEditor() {
    open(known = false)
    moveCaret(left, 7)
    session.select(right)
    session.type('x')
    session.select(left)
    assertEquals("one two", session.text)
    session.fileEditorArrived(EditorIdentity.textEditorId(composite(2)))
    assertEquals("xone two", session.text)
    assertEquals(left, session.editorId)
    assertEquals(right, (sent[1] as RdTypeKeyRequest).editorId)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * Undo names the editor the user is in, not the one the file was opened with.
   */
  @Test
  fun undoRunsInTheEditorTheUserIsIn() {
    open()
    moveCaret(right, 0)
    moveCaret(left, 7)
    session.select(right)
    session.type('x')
    session.response(2, typed(right, "x"))
    session.response(3, marker)
    assertEquals(8, caretIn(left))
    session.undo()
    val request = sent.filterIsInstance<RdUndoRedoRequest>().single()
    assertEquals(composite(2), checkNotNull(request.fileEditorId?.id).compositeId)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/736
   *
   * Overwrite mode belongs to one editor. A letter typed in it is still one when a change of the
   * backend comes under it after the mode was turned off.
   */
  @Test
  fun overwriteModeIsTheEditorsOwn() {
    open()
    moveCaret(left, 4)
    moveCaret(right, 1)
    session.toggleInsertMode()
    session.type('x')
    assertEquals("oxe two", session.text)
    session.toggleInsertMode()
    session.backendPatch(typed(left, "!"))
    assertEquals("oxe !two", session.text)
    session.toggleInsertMode()
    session.select(left)
    assertTrue(session.insertMode)
    session.select(right)
    assertFalse(session.insertMode)
  }
}
