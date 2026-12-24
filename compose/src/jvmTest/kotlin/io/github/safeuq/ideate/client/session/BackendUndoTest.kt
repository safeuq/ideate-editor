package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdPatch
import com.jetbrains.rd.ide.model.RdPatchDocumentVersion
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdRequest
import com.jetbrains.rd.ide.model.RdResetDocumentChange
import com.jetbrains.rd.ide.model.RdStackSizeItem
import com.jetbrains.rd.ide.model.RdUndoRedoRequest
import com.jetbrains.rd.ide.model.TextControlLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Row 152: the backend's `$Undo` answer is kept while the undo stacks are unknown, but a change the
 * backend makes itself (Reformat Code, a rollback) can add history without an RdStackSizeItem. The
 * answer is dropped then, and Undo is offered again.
 */
class BackendUndoTest {
  private val documentId = RdDocumentIdWithFileId(RdFileIdOld("file", "Main.java"))
  private val projectId = RdProjectId("project")
  private val control =
    KernelAwareTextControlId("editor", documentId, 3, TextControlLocation.EditorTab, "c", projectId)
  private val composite = RdFileEditorCompositeId(documentId.fileId, "c", 3, projectId)
  private val identity = requireNotNull(EditorIdentity.of(documentId, control, composite))
  private val sent = mutableListOf<RdRequest>()
  private val session =
    EditSession(
      identity,
      CommandChain(),
      {
        sent += it
        sent.size.toLong()
      },
      changed = {},
      outOfStep = {},
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/299
   *
   * A backend document change drops the undo answer.
   */
  @Test
  fun aBackendDocumentChangeDropsTheUndoAnswer() {
    session.backendUndo = false
    val document = RdDocumentVersion(0, VersionHashes.reset("ab"))
    session.backendPatch(
      RdPatch(
        listOf(RdResetDocumentChange("ab", documentId, document, RdDocumentVersion(-1, 0), "")),
        emptyList(),
        emptyList(),
        listOf(RdPatchDocumentVersion(document, "", documentId)),
      ),
    )
    assertNull(session.backendUndo)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/368
   *
   * Does not fail without the fix for issue 299; kept as a behaviour check.
   */
  @Test
  fun aPatchForAnotherDocumentKeepsIt() {
    session.backendUndo = false
    val other = RdDocumentIdWithFileId(RdFileIdOld("file", "Other.java"))
    val document = RdDocumentVersion(0, VersionHashes.reset("cd"))
    session.backendPatch(
      RdPatch(
        listOf(RdResetDocumentChange("cd", other, document, RdDocumentVersion(-1, 0), "")),
        emptyList(),
        emptyList(),
        emptyList(),
      ),
    )
    assertEquals(false, session.backendUndo)
  }

  private fun open(text: String) {
    val document = RdDocumentVersion(0, VersionHashes.reset(text))
    session.backendPatch(
      RdPatch(
        listOf(RdResetDocumentChange(text, documentId, document, RdDocumentVersion(-1, 0), "")),
        emptyList(),
        emptyList(),
        listOf(RdPatchDocumentVersion(document, "", documentId)),
      ),
    )
  }

  private fun sizes(vararg items: RdStackSizeItem) =
    session.backendPatch(RdPatch(items.toList(), emptyList(), emptyList(), emptyList()))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/560
   *
   * Sizes -1 and -1 say "not the sizes you sent", not "nothing left": Undo and Redo stay offered.
   */
  @Test
  fun aSizeMismatchDoesNotGreyUndo() {
    open("ab")
    session.fileEditorArrived(requireNotNull(identity.fileEditorId))
    assertEquals(UndoPath.UNDO_REDO_REQUEST, session.undoPath)
    sizes(RdStackSizeItem(null, -1, -1), RdStackSizeItem(documentId.fileId, 1, 1))
    assertTrue(session.canUndo)
    assertTrue(session.canRedo)
    // From here on the backend undoes by its own action, as in JetBrains Client.
    assertEquals(UndoPath.BACKEND_ACTION, session.undoPath)
    // The backend's `$Undo` update greys it once nothing is left.
    session.backendUndo = false
    assertFalse(session.canUndo)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/560
   *
   * Real sizes still grey both; this passes without the fix.
   */
  @Test
  fun emptyStacksGreyUndoAndRedo() {
    open("ab")
    session.fileEditorArrived(requireNotNull(identity.fileEditorId))
    sizes(RdStackSizeItem(null, 0, 0), RdStackSizeItem(documentId.fileId, 0, 0))
    assertFalse(session.canUndo)
    assertFalse(session.canRedo)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/560
   *
   * A step in one file leaves the global stacks (the first size) alone; with a 1 there the backend
   * logged "undo/redo stacks are out of sync" at each file's first undo.
   */
  @Test
  fun undoExpectsTheGlobalStacksUnchanged() {
    open("ab")
    session.fileEditorArrived(requireNotNull(identity.fileEditorId))
    session.undo()
    val request = sent.single() as RdUndoRedoRequest
    assertEquals(listOf(0, 0), request.undoStackSizes)
    assertEquals(listOf(0, 1), request.redoStackSizes)
  }
}
