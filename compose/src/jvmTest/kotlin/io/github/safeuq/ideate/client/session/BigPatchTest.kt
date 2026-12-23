package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdDocumentChange
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdPatch
import com.jetbrains.rd.ide.model.RdPatchItem
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdResetDocumentChange
import com.jetbrains.rd.ide.model.RdTextModificationKind
import com.jetbrains.rd.ide.model.TextControlLocation
import kotlin.test.Test
import kotlin.test.assertEquals

/** A backend patch with many changes (Reformat Code) is reported once, with all of them. */
class BigPatchTest {
  private val documentId = RdDocumentIdWithFileId(RdFileIdOld("file", "Main.java"))
  private val projectId = RdProjectId("project")
  private val control =
    KernelAwareTextControlId("editor", documentId, 3, TextControlLocation.EditorTab, "c", projectId)
  private val composite = RdFileEditorCompositeId(documentId.fileId, "c", 3, projectId)
  private val reports = mutableListOf<Pair<String, List<EditSession.TextEdit>>>()
  private lateinit var session: EditSession

  private fun open(text: String) {
    session =
      EditSession(
        requireNotNull(EditorIdentity.of(documentId, control, composite)),
        CommandChain(),
        { 0L },
        changed = { edits -> reports += session.text to edits },
        outOfStep = {},
      )
    session.backendPatch(
      patch(RdResetDocumentChange(text, documentId, version(0), RdDocumentVersion(-1, 0), "")),
    )
    reports.clear()
  }

  private fun version(value: Int) = RdDocumentVersion(value, value.toLong())

  private fun patch(vararg items: RdPatchItem) =
    RdPatch(items.toList(), emptyList(), emptyList(), emptyList())

  /** Two spaces at [offset] become one, as Reformat Code does it. */
  private fun change(offset: Int, length: Int, number: Int) =
    RdDocumentChange(
      offset,
      offset,
      " ",
      "  ",
      RdTextModificationKind.NotSpecified,
      length,
      null,
      false,
      documentId,
      version(number),
      version(number - 1),
      "",
    )

  private val twoChanges = patch(change(1, 9, 1), change(3, 8, 2))
  private val twoEdits = listOf(EditSession.TextEdit(1, 2, 1), EditSession.TextEdit(3, 2, 1))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/525
   *
   * Each report goes through all highlights, so 1500 of them blocked the session for 6 to 11 s.
   */
  @Test
  fun aPatchIsReportedOnce() {
    open("a  =  1;")
    session.backendPatch(twoChanges)
    assertEquals(listOf("a = 1;" to twoEdits), reports)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/525
   *
   * The backend's state taken after a failed check also reports its changes, or the highlights
   * would stay at their old places.
   */
  @Test
  fun aRecoveredTextIsReportedOnce() {
    open("a  =  1;")
    session.dropPending()
    reports.clear()
    session.recovered(twoChanges)
    assertEquals(listOf("a = 1;" to twoEdits), reports)
  }
}
