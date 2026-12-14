package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.DocOffsetAndVirtualModel
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdCaret
import com.jetbrains.rd.ide.model.RdCaretId
import com.jetbrains.rd.ide.model.RdCaretState
import com.jetbrains.rd.ide.model.RdCaretStateSnapshot
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdPatch
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdResetDocumentChange
import com.jetbrains.rd.ide.model.RdSelection
import com.jetbrains.rd.ide.model.TextControlLocation
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pending row 106: a new diff's side gets its caret on the first change in a patch with no text
 * change, before the side's edit session exists. That patch must be kept for the side's document,
 * so the session starts with the backend's caret and caret version (1, not 0).
 */
class PatchDocumentsTest {
  private val left = RdDocumentIdWithFileId(RdFileIdOld("file", "Long.java (before)"))
  private val right = RdDocumentIdWithFileId(RdFileIdOld("file", "Long.java"))
  private val projectId = RdProjectId("project")

  private fun caretOn(document: RdDocumentIdWithFileId, offset: Int): RdCaretStateSnapshot {
    val control =
      KernelAwareTextControlId("diff", document, 0, TextControlLocation.EditorTab, "c", projectId)
    val position = DocOffsetAndVirtualModel(offset, 0, false)
    val caretId = RdCaretId(true, 1)
    return RdCaretStateSnapshot(
      false,
      RdCaretState(
        caretId,
        listOf(RdCaret(caretId, position, RdSelection(position, position))),
        RdDocumentVersion(0, 0),
      ),
      control,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/285
   *
   * A caret only patch concerns its controls document.
   */
  @Test
  fun aCaretOnlyPatchConcernsItsControlsDocument() {
    val patch =
      RdPatch(
        listOf(caretOn(left, 412), caretOn(right, 418)),
        emptyList(),
        emptyList(),
        emptyList(),
      )
    assertEquals(setOf(left, right), patchDocuments(patch))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/285
   *
   * A document is named once and in order.
   */
  @Test
  fun aDocumentIsNamedOnceAndInOrder() {
    val reset =
      RdResetDocumentChange("x", right, RdDocumentVersion(0, 1), RdDocumentVersion(-1, 0), "")
    val patch =
      RdPatch(
        listOf(reset, caretOn(right, 0), caretOn(left, 0)),
        emptyList(),
        emptyList(),
        emptyList(),
      )
    assertEquals(listOf(right, left), patchDocuments(patch).toList())
  }
}
