package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.CreationSide
import com.jetbrains.rd.ide.model.DocOffsetAndVirtualModel
import com.jetbrains.rd.ide.model.FrontendDocumentIdDocumentExtension
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.MarkupTextControlExtension
import com.jetbrains.rd.ide.model.PatchEngineDocumentModel
import com.jetbrains.rd.ide.model.PatchEngineTextControlModel
import com.jetbrains.rd.ide.model.PermanentHeaderComponentTextControlExtension
import com.jetbrains.rd.ide.model.RdCaret
import com.jetbrains.rd.ide.model.RdCaretId
import com.jetbrains.rd.ide.model.RdCaretState
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdSelection
import com.jetbrains.rd.ide.model.TextControlExtension
import com.jetbrains.rd.ide.model.TextControlInitialState
import com.jetbrains.rd.ide.model.TextControlLocation
import com.jetbrains.rd.util.reactive.IMutableViewableMap
import kotlinx.coroutines.Job
import kotlinx.serialization.json.JsonObject

/**
 * The breakpoint expression editors' backend documents (issue 444,
 * docs/plans/breakpoint-expression-editor.md), as JetBrains Client makes them:
 * `FrontendXDebuggerEditorsProvider` calls `XBreakpointApi.createDocument` with a fresh
 * `FrontendDocumentId` (ExpressionDocuments.createDocumentArgs); the backend adds an in-memory
 * document carrying `FrontendDocumentIdDocumentExtension` with that id; `FrontendTextControlHost`
 * then adds the editor's own text control to it. Ideate adds the same control here. The session's
 * untabbed path (the commit message box's) then gives the document an edit session and an
 * `embeddedEditors` entry under the control's [embeddedEditorKey], and no tab.
 *
 * [clientId] is this client's id as the backend knows it (BackendConnection.clientId). Called on
 * the rd thread only.
 */
class ExpressionEditors(private val clientId: () -> String) {
  private val waiting = mutableMapOf<String, (String) -> Unit>()

  /** The shown editors by key, each with what closes it. */
  private val opened = mutableMapOf<String, () -> Unit>()

  /** The shown editors' frontend document ids, by key. */
  private val frontendIds = mutableMapOf<String, String>()

  /** The latest `expressionFlow` value of each document, by frontend document id. */
  private val expressions = mutableMapOf<String, JsonObject>()

  /** What follows each document's `expressionFlow`, by frontend document id. */
  private val follows = mutableMapOf<String, Job>()

  private fun isOpen(frontendDocumentId: String) =
    frontendDocumentId in waiting || frontendDocumentId in frontendIds.values

  /**
   * [job] follows the `expressionFlow` of [frontendDocumentId]'s reply; cancelled at once when the
   * editor was closed or forgotten before the reply came.
   */
  fun following(frontendDocumentId: String, job: Job) {
    if (isOpen(frontendDocumentId)) follows[frontendDocumentId] = job else job.cancel()
  }

  /** A new `expressionFlow` value: the expression the backend makes of the document's text. */
  fun expressionChanged(frontendDocumentId: String, expression: JsonObject) {
    if (isOpen(frontendDocumentId)) expressions[frontendDocumentId] = expression
  }

  /** The latest expression of the editor shown under [key], for the save; null before any. */
  fun expression(key: String): JsonObject? = frontendIds[key]?.let(expressions::get)

  private fun drop(frontendDocumentId: String) {
    follows.remove(frontendDocumentId)?.cancel()
    expressions.remove(frontendDocumentId)
  }

  /**
   * Before createDocument with [frontendDocumentId]: when the backend's document comes, [onShown]
   * gets the editor's `embeddedEditors` key.
   */
  fun expect(frontendDocumentId: String, onShown: (key: String) -> Unit) {
    waiting[frontendDocumentId] = onShown
  }

  /** createDocument answered null (no editors provider for the breakpoint type): no document. */
  fun forget(frontendDocumentId: String) {
    waiting.remove(frontendDocumentId)
    drop(frontendDocumentId)
  }

  /**
   * Closes the editor shown under [key], as JetBrains Client does when it releases the editor:
   * removes its text control, then the document. There is no RPC; the backend then releases its
   * side (`hostReleasedEditor`).
   */
  fun close(key: String) {
    frontendIds.remove(key)?.let(::drop)
    opened.remove(key)?.invoke()
  }

  /**
   * A document the backend added. If it is one [expect]ed, adds this client's text control to it:
   * `KernelAwareTextControlId(fresh kernel editor id, document, tabIndex 1, Unknown, clientId,
   * project)`, as traced.
   */
  internal fun documentAdded(
    documents: IMutableViewableMap<RdDocumentId, PatchEngineDocumentModel>,
    documentId: RdDocumentId,
    document: PatchEngineDocumentModel,
    projectId: RdProjectId?,
  ) {
    val frontendDocumentId =
      document.extensions
        .filterIsInstance<FrontendDocumentIdDocumentExtension>()
        .firstOrNull()
        ?.frontendDocumentId ?: return
    val onShown = waiting.remove(frontendDocumentId) ?: return
    val control =
      KernelAwareTextControlId(
        FleetRpc.newUid(),
        documentId,
        1,
        TextControlLocation.Unknown,
        clientId(),
        requireNotNull(projectId) { "Expression document $documentId came before the project id" },
      )
    document.textControls[control] = clientTextControl()
    val key = embeddedEditorKey(control)
    frontendIds[key] = frontendDocumentId
    opened[key] = {
      document.textControls.remove(control)
      documents.remove(documentId)
    }
    onShown(key)
  }
}

/**
 * A text control made on the client, as `FrontendTextControlHost` makes it: creationSide Frontend,
 * the client's caret 1 at offset 0 of no version yet, and the extensions of the client's two
 * `FrontendEditorExtensionsProvider`s: the markup the backend's highlighting comes through, and the
 * header. Without the header the backend's `BackendEditorSynchronizer.applyHeaderToModel` throws,
 * its editor is never ready (`backendReadyForEvents`) and never analysed.
 *
 * The generated class shows Kotlin only a private constructor; its public five-parameter one
 * (focusOnCreation: Boolean?, creationSide, extensions, initialState, deferFrontendBound: Boolean)
 * is in the bytecode only, so it is reached through Java reflection, as the test scenes do
 * (BackendScenes.textControlModel).
 */
internal fun clientTextControl(): PatchEngineTextControlModel {
  val start = DocOffsetAndVirtualModel(0, 0, false)
  val caretId = RdCaretId(true, 1)
  return PatchEngineTextControlModel::class
    .java
    .getConstructor(
      Boolean::class.javaObjectType,
      CreationSide::class.java,
      Array<TextControlExtension>::class.java,
      TextControlInitialState::class.java,
      Boolean::class.javaPrimitiveType,
    )
    .newInstance(
      null,
      CreationSide.Frontend,
      arrayOf(PermanentHeaderComponentTextControlExtension(), MarkupTextControlExtension()),
      TextControlInitialState(
        RdCaretState(
          caretId,
          listOf(RdCaret(caretId, start, RdSelection(start, start))),
          RdDocumentVersion(-1, 0),
        ),
      ),
      false,
    ) as PatchEngineTextControlModel
}
