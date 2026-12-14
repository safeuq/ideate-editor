package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdFileIdInMem
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.TextControlLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The Commit window's message box: an editor without a tab, over an in-memory document. */
class EmbeddedEditorTest {
  private val documentId = RdDocumentIdWithFileId(RdFileIdInMem("commit-message"))
  private val projectId = RdProjectId("project")
  private val control =
    KernelAwareTextControlId(
      "pecp68j6afdfimptnf61",
      documentId,
      0,
      TextControlLocation.Unknown,
      "client",
      projectId,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/175
   *
   * Key is the kernel editor id.
   */
  @Test
  fun keyIsTheKernelEditorId() {
    assertEquals("kernel:pecp68j6afdfimptnf61", embeddedEditorKey(control))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/175
   *
   * Identity has no file editor but the in memory file.
   */
  @Test
  fun identityHasNoFileEditorButTheInMemoryFile() {
    val identity = requireNotNull(EditorIdentity.of(documentId, control, null))
    assertNull(identity.fileEditorId)
    assertEquals(documentId.fileId, identity.fileId)
    assertEquals(projectId, identity.projectId)
  }
}
