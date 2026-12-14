package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.DocOffsetAndVirtualModel
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdCaret
import com.jetbrains.rd.ide.model.RdCaretId
import com.jetbrains.rd.ide.model.RdCaretState
import com.jetbrains.rd.ide.model.RdCaretStateSnapshot
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RdEditorVersion
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileEditorId
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdPatch
import com.jetbrains.rd.ide.model.RdPatchDocumentVersion
import com.jetbrains.rd.ide.model.RdPatchEditorVersion
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdRequest
import com.jetbrains.rd.ide.model.RdResetDocumentChange
import com.jetbrains.rd.ide.model.RdSelection
import com.jetbrains.rd.ide.model.TextControlLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pending row 101: tabs reopened together, the backend made Main.java's text editor second
 * (`text-editor#2`) though its composite is the third. Every request must name `text-editor#2`,
 * never the guess `#3`, and actions that come before the composite's model wait for it.
 */
class FileEditorIdTest {
  private val documentId = RdDocumentIdWithFileId(RdFileIdOld("file", "Main.java"))
  private val projectId = RdProjectId("project")
  private val control =
    KernelAwareTextControlId("editor", documentId, 3, TextControlLocation.EditorTab, "c", projectId)
  private val composite = RdFileEditorCompositeId(documentId.fileId, "c", 3, projectId)
  private val real = RdFileEditorId(composite, EditorIdentity.TEXT_EDITOR_PROVIDER, 2)
  private val sent = mutableListOf<RdRequest>()
  private val identity = requireNotNull(EditorIdentity.of(documentId, control, composite))
  private val session =
    EditSession(
      identity,
      CommandChain(),
      { request -> sent.size.toLong().also { sent += request } },
      changed = {},
      outOfStep = {},
    )

  init {
    val document = RdDocumentVersion(0, VersionHashes.reset("ab"))
    val position = DocOffsetAndVirtualModel(0, 0, false)
    val caretId = RdCaretId(true, 1)
    session.backendPatch(
      RdPatch(
        listOf(RdResetDocumentChange("ab", documentId, document, RdDocumentVersion(-1, 0), "")),
        emptyList(),
        emptyList(),
        listOf(RdPatchDocumentVersion(document, "", documentId)),
      ),
    )
    session.backendPatch(
      RdPatch(
        listOf(
          RdCaretStateSnapshot(
            false,
            RdCaretState(
              caretId,
              listOf(RdCaret(caretId, position, RdSelection(position, position))),
              document,
            ),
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

  private fun names(request: Any, index: Int) =
    Regex("providerId = \"${EditorIdentity.TEXT_EDITOR_PROVIDER}\" index = $index(?!\\d)")
      .containsMatchIn(request.toString())

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/281
   *
   * Actions wait for the backends id and then use it.
   */
  @Test
  fun actionsWaitForTheBackendsIdAndThenUseIt() {
    assertFalse(identity.fileEditorKnown)
    session.type('x')
    session.moveCaret(1)
    assertEquals(emptyList(), sent, "nothing goes out with the guessed id")

    // Another composite's id is not this editor's.
    session.fileEditorArrived(
      RdFileEditorId(
        RdFileEditorCompositeId(documentId.fileId, "c", 2, projectId),
        EditorIdentity.TEXT_EDITOR_PROVIDER,
        3,
      ),
    )
    assertEquals(emptyList(), sent)

    session.fileEditorArrived(real)
    assertEquals(real, identity.fileEditorId)
    assertTrue(sent.isNotEmpty(), "the held typed key and caret move went out")
    assertTrue(names(sent[0], 2), "typed key: ${sent[0]}")
    assertFalse(sent.any { names(it, 3) })
    assertTrue(names(session.actionTimestamps(), 2))

    val before = sent.size
    session.type('y')
    assertTrue(sent.size > before)
    assertTrue(names(sent[before], 2))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/281
   *
   * A known id is used at once.
   */
  @Test
  fun aKnownIdIsUsedAtOnce() {
    identity.fileEditorArrived(real)
    session.type('x')
    assertTrue(sent.isNotEmpty())
    assertTrue(names(sent[0], 2))
  }
}
