# Breakpoint expression editors on backend documents (issue 444)

Plan written by head, 2026-12-16 12:06 IST, from IntelliJ community sources 263.7307.200 and the
JetBrains Client 263.7307.200 jars (javap). Nothing here was traced live yet: the "Trace first"
section lists what the implementer checks before building.

## What it is for

Three fields are plain one-line text fields in Ideate today:

| Field | Ideate code today | Client class |
|---|---|---|
| Breakpoint balloon: Condition | plain text field (issue 321) | `XDebuggerExpressionComboBox` |
| Breakpoint balloon: Evaluate and log | plain text field (issue 321) | `XDebuggerExpressionComboBox` |
| Logpoint "Log:" box | `LogpointBox` (issue 450) | `XDebuggerExpressionEditor` in `XLogpointEditor` |

In JetBrains Client each one is a real code editor on a backend document: completion, highlighting
and error marks for the expression language (Java or Kotlin) come from the backend.

## How JetBrains Client does it

1. `XDebuggerEditorBase.createDocumentAsync` asks the editors provider for a document. On the client
   the provider is `FrontendXDebuggerEditorsProvider`
   (`platform/xdebugger-impl/frontend/.../FrontendXDebuggerEditorsProvider.kt`).
2. `FrontendXDebuggerEditorsProvider.createDocument` makes a local document with the expression's
   text and calls `document.bindToBackend { … }` (`platform/platform-impl/rpc/.../BackendBasedDocument.kt`)
   with `bindEditors = true`.
3. `bindToBackend` makes a fresh `FrontendDocumentId(UID)`, puts the local document in
   `FrontendDocumentIdRegistryService` under it, then calls the RPC
   `XBreakpointApi.createDocument(frontendDocumentId, breakpointId, expression: XExpressionDto,
   sourcePosition: XSourcePositionDto?, evaluationMode)`.
4. Backend, `BackendXBreakpointApi.createDocument` → `createBackendDocument`
   (`BackendXDebugSessionApi.kt:406`): the breakpoint type's editors provider makes the real
   document (with PSI for the expression at the breakpoint's position), `bindToFrontend` sends it
   to the client, and the reply is `XExpressionDocumentDto(backendDocumentId, expressionFlow)`.
   `expressionFlow` is an `RpcFlow<XExpressionDto>`: a new expression each time the document
   changes (after commit).
5. The backend document reaches the client in the normal rd `documents` map. Its model carries the
   extension `FrontendDocumentIdDocumentExtension(frontendDocumentId: String)`.
   `FrontendDocumentHost.getAlreadyCreatedFrontendDocument` sees the extension and takes the local
   document from the registry (`getAndUnregisterDocument`) instead of making a new one.
6. Because `bindEditors = true`, each editor on that document goes through
   `FrontendEditorBinderImpl.bindEditor` → `FrontendTextControlHost.bindEditor` →
   `FrontendDocumentHost.bindDocument` → `registerTextControl(documentId, model, editor)`. That
   adds a client-made text control (`KernelAwareTextControlId` with a fresh kernel editor id, see
   docs/completion-protocol.md section 5) to the document's `textControls`. From there,
   completion, highlighting and markup run the same way as in a file editor.
7. `FrontendXDebuggerEditorsProvider.createExpression` returns the latest value from
   `expressionFlow`, so what the field saves is the backend's expression (language and custom
   info kept), not the raw text.

## What Ideate already has

| Piece | Where |
|---|---|
| `XBreakpointApi` calls with JSON values | `kernel/DebuggerKernel.kt`, `XBreakpointApiDescriptor` (setters only) |
| Replies with live `RpcFlow` fields | `JsonWithFlowsSerializer` (used by `toggleLineBreakpoint`) and `session/FleetRpc.kt` streams |
| Backend in-memory documents with an edit session and no tab | commit message box, docs/plans/commit-window.md (`untabbedDocuments`, `PanelEditor`) |
| Markup and highlighting on a text control | `session/MarkupExtensions.kt` |
| Completion keyed by a text control's `kernelEditorId` | docs/completion-protocol.md |

## What is new

- Ideate has never added a text control of its own to `textControls`. Every text control so far
  came from the backend.
- `createDocument` in `XBreakpointApiDescriptor`: parameters `frontendDocumentId`
  (`{"uid":"<UID>"}`), `breakpointId`, `expression`, `sourcePosition` (null is allowed), and
  `evaluationMode` (`"EXPRESSION"`); the reply is nullable, with `expressionFlow` as a flow field.

## Trace first (before any code)

Run on an own backend with scratch config paths, one JetBrains Client with the rd trace, open the
Log box on a logpoint and type one character. Write down:

1. The `createDocument` call and reply as sent (mask nothing secret is expected here, but keep the
   join-link rule for logs).
2. The `documents` entry the backend adds: its `RdDocumentId` kind and the
   `FrontendDocumentIdDocumentExtension` value.
3. The `textControls` entry the client adds: the full `KernelAwareTextControlId` (kind, location,
   tab index) and which side sets it.
4. What the client sends when the field closes (the document's removal; `onBindingDispose`).
5. Whether completion works in the field over the same `RpcCompletionService` calls as a file
   editor, with the field's `kernelEditorId` as `EditorId`.

## Measure first (intellij-inspector, default UI density)

For each of the three fields: the editor's height and insets, the font and size (the expression
editor uses the editor font, not the UI font), the caret line, and the completion popup's position
relative to the field. Write the table here before building.

## Build steps

1. `createDocument` in `XBreakpointApiDescriptor`, with a test that the call's JSON matches the
   trace.
2. A small registry: `FrontendDocumentId` → the pending field, matched when the backend document
   with that extension arrives (copy `FrontendDocumentIdRegistryService`'s
   register / getAndUnregister). Test: a fake backend document with the extension lands in the
   field, not as a tab.
3. Register the field's text control as `FrontendTextControlHost.registerTextControl` does, and
   give it an edit session with no tab (the commit message box path). Test: typing in the field
   edits the backend document only.
4. Use the field's control for highlighting and completion (existing paths, keyed by the new
   `kernelEditorId`).
5. Save from `expressionFlow`'s latest value, as `createExpression` does; keep the current plain
   save as the fallback when `createDocument` returns null (no editors provider for that type).
6. Close: remove the text control and drop the registry entry when the field closes.

Do the Log box first (one field, already has its save rules), then the balloon's two fields.

## Open questions

- Does the backend accept a client-added text control for a document it bound itself, with no
  extra call? The client source suggests yes (step 6); the trace answers it.
- One edit session per field, or a lighter editor-only model? Follow whatever step 3 of the trace
  shows the client doing.
