package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.DocOffsetAndVirtualModel
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdApplyPatchRequest
import com.jetbrains.rd.ide.model.RdCallEditorActionRequest
import com.jetbrains.rd.ide.model.RdCaret
import com.jetbrains.rd.ide.model.RdCaretId
import com.jetbrains.rd.ide.model.RdCaretState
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

/** One change of a text: [removedLength] characters at [offset] became [inserted]. */
internal data class OwnEdit(val offset: Int, val removedLength: Int, val inserted: String)

/**
 * Editing a text the backend doesn't know, e.g. a merge's result: an [EditSession] as a tab has
 * one, so the carets, word jumps and Paste are the same. Every request it sends has the result it
 * expects with it, and that is the answer it gets.
 *
 * There is no Undo here: the owner of the text has it, and [show]s the text that comes of it.
 */
internal class OwnTextEditor(
  text: String,
  /** The user's edits of one action, each in the text the one before left. */
  private val edited: (List<OwnEdit>) -> Unit,
  /** After every change of the text or the carets. */
  private val changed: () -> Unit = {},
) {
  private val unanswered = ArrayDeque<Pair<Long, RdPatch>>()
  private var lastRequest = 0L
  private var isShowing = true

  val session: EditSession =
    EditSession(
      EditorIdentity(
        DOCUMENT,
        CONTROL,
        EditorIdentity.textEditorId(RdFileEditorCompositeId(DOCUMENT.fileId, CLIENT, 1, PROJECT)),
        PROJECT,
      ),
      CommandChain(),
      send = { request -> (++lastRequest).also { unanswered += it to expectedBy(request) } },
      changed = { edits ->
        if (!isShowing && edits.isNotEmpty()) edited(edits.map(::ownEdit))
        changed()
      },
      outOfStep = { error("An own text's editor is out of step: $it") },
    )

  init {
    session.backendPatch(opening(text))
    isShowing = false
  }

  /** What the user does in the editor. */
  fun act(action: EditSession.() -> Unit) {
    session.action()
    answer()
  }

  /**
   * The owner changed the text to [text]. The caret goes behind what is new, or with [keepsCaret]
   * only moves with the text around it (`CaretImpl.updateCaretPosition`).
   */
  fun show(text: String, keepsCaret: Boolean = false) {
    val before = session.text
    if (text == before) return
    val change = TextChange.between(before, text)
    val inserted = text.substring(change.start, change.start + change.insertedLength)
    val caret = session.caret
    val caretAfter =
      when {
        !keepsCaret -> change.start + change.insertedLength
        caret <= change.start -> caret
        caret >= change.start + change.removedLength ->
          caret + change.insertedLength - change.removedLength
        else -> minOf(caret, change.start + change.insertedLength)
      }
    isShowing = true
    try {
      act {
        replace(
          change.start,
          before.substring(change.start, change.start + change.removedLength),
          inserted,
          caretAfter,
          wholeTextReplaced = false,
        )
      }
    } finally {
      isShowing = false
    }
    check(session.text == text) { "The editor's text isn't the one to show" }
  }

  /** An action's edits go from the first in the text to the last, so a later one moves none. */
  private fun ownEdit(edit: EditSession.TextEdit) =
    OwnEdit(
      edit.offset,
      edit.removedLength,
      session.text.substring(edit.offset, edit.offset + edit.insertedLength),
    )

  private fun answer() {
    while (true) {
      val (request, patch) = unanswered.removeFirstOrNull() ?: return
      session.response(request, patch)
    }
  }

  private fun expectedBy(request: RdRequest): RdPatch =
    when (request) {
      is RdTypeKeyRequest -> request.speculativePatch
      is RdCallEditorActionRequest -> request.speculativePatch
      is RdApplyPatchRequest -> request.patch
      else -> null
    } ?: error("An own text's editor can't answer ${request::class.simpleName}")

  private companion object {
    const val CLIENT = "own"
    val PROJECT = RdProjectId("own")
    val DOCUMENT = RdDocumentIdWithFileId(RdFileIdOld("own", "own"))
    val CONTROL =
      KernelAwareTextControlId("own", DOCUMENT, 1, TextControlLocation.EditorTab, CLIENT, PROJECT)

    /** The patch that opens a file, with the caret at the start. */
    fun opening(text: String): RdPatch {
      val version = RdDocumentVersion(0, VersionHashes.reset(text))
      val caret = RdCaretId(true, 1)
      val start = DocOffsetAndVirtualModel(0, 0, false)
      val carets =
        RdCaretState(caret, listOf(RdCaret(caret, start, RdSelection(start, start))), version)
      return RdPatch(
        listOf(
          RdResetDocumentChange(text, DOCUMENT, version, RdDocumentVersion(-1, 0), ""),
          RdCaretStateSnapshot(false, carets, CONTROL),
        ),
        emptyList(),
        emptyList(),
        listOf(
          RdPatchDocumentVersion(version, "", DOCUMENT),
          RdPatchEditorVersion(
            RdEditorVersion(0, version.hash, VersionHashes.caret(1, 0, 0, 0)),
            CONTROL,
          ),
        ),
      )
    }
  }
}
