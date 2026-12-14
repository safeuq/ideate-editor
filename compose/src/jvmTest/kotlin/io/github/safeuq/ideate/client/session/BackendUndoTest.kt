package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdPatch
import com.jetbrains.rd.ide.model.RdPatchDocumentVersion
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdResetDocumentChange
import com.jetbrains.rd.ide.model.TextControlLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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
  private val session =
    EditSession(
      requireNotNull(EditorIdentity.of(documentId, control, composite)),
      CommandChain(),
      { 0L },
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
}
