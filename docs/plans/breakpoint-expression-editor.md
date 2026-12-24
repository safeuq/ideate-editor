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

## Addendum 2026-12-16 12:25 IST: trace and measurements

Traced on an own backend (IntelliJ IDEA 263.7307.200, scratch config, port 6023) with JetBrains Client 263.7307.200 (own idea.config/system/log/plugins paths, `idea.log.trace.categories=protocol.SEND,protocol.RECV`). Test project `src/Main.java`, a logpoint on line 5 (`suspend="NONE" log-message="true"`, seeded in workspace.xml). The Log box was read with intellij-inspector. One character was set into the box's document with the inspector's `type` tool. The balloon could not be opened because, with the client window inactive, the inspector could not move the caret. Its fields were read in the Breakpoints dialog (`ViewBreakpoints`) instead. That dialog uses the same `XBreakpointPropertiesPanel` with the same two `XDebuggerExpressionComboBox` fields.

### 1. createDocument, as sent

```
XBreakpointApi.createDocument {
  "frontendDocumentId": {"uid": "8rginu2qkk8kps6rb0cu"},
  "breakpointId": {"uid": 3},
  "expression": {"expression": "", "language": {"id": "JAVA"}, "customInfo": null, "mode": "EXPRESSION"},
  "sourcePosition": {"line": 4, "offset": 122, "fileId": {"serializedValue": "RErg…AAA=="}, "textRangeDto": null},
  "evaluationMode": "CODE_FRAGMENT"
}
→ {"backendDocumentId": {"uid": "j24789l9uer928k47mds"}, "expressionFlow": "3l5he0flm9r07ct8cvn7"}
```

Differences from the plan:

| Item | Plan | Trace |
|---|---|---|
| `evaluationMode` | `"EXPRESSION"` | depends on the field. Log box: `"CODE_FRAGMENT"`. Dialog log field: `"CODE_FRAGMENT"`. Condition: `"EXPRESSION"` |
| `expression.mode` | not given | the field's current expression. An empty log box sends `"EXPRESSION"` first and `"CODE_FRAGMENT"` once it has text; the condition sends `"EXPRESSION"` |
| `sourcePosition` | null allowed | the box sends the breakpoint's line with `offset` at the line's first non-space (122 = line start 116 + 6 spaces) and the same `fileId` as `toggleLineBreakpoint` (Ideate already has it: `session/Breakpoints.kt`). The dialog sends `null` for some of its calls |
| Calls per field | one | several. The box called `createDocument` 3 times when it was shown (frontend ids `u4g1…`, `80rv…`, `8rgi…`). The dialog called it 9 times for its 2 fields. Only the last document of each field got an editor; the earlier ones got no text control and were not removed during the trace |

### 2. The backend's documents entry

Before the `createDocument` reply, the backend sends `VfsModel.updates` with `RdFileSnapshot(id = RdFileIdInMem(descriptor = "86039eb0-…"), name = "fragment.java", path = "/fragment.java", protocol = "mock")`. It then adds to `DocumentsOperationModel.documents`:

```
key   = RdDocumentIdWithFileId(fileId = RdFileIdInMem(descriptor = "86039eb0-ccdf-453a-a315-34a670ca759a"))
value = PatchEngineDocumentModel(
  textControls = [],
  extensions = [FrontendDocumentIdDocumentExtension(frontendDocumentId = "8rginu2qkk8kps6rb0cu"),
                MarkupDocumentExtension(markups = []), UndoParametersDocumentExtension(isUndoDisabled = false)],
  creationSide = Backend, isWriteThreadOnly = true, uniqueId = "unique-id-backend-N")
```

Next comes a `backendPatches` `RdResetDocumentChange(text = "", newVersion 0, changeReason = INIT)`. This is the same kind of in-memory document as the commit message box (`RdFileIdInMem`).

### 3. The text control the client adds

The client adds the text control (`FrontendTextControlHost` logs "Removing keepalive … going from 0 to 1 text controls"). It is added only for the field's last document:

```
SEND documents[RdFileIdInMem 86039eb0-…].textControls Add
key   = KernelAwareTextControlId(kernelEditorId = "7r0b93hlher0ih7b0d8i", documentId = <the same>, tabIndex = 1,
          kind = Unknown, clientId = "<the client's own id>", projectId = RdProjectId("<project id>"))
value = PatchEngineTextControlModel(focusOnCreation = null, creationSide = Frontend,
          initialState = caret 0 (RdCaretId isClient = true, number 1), visibleRange 0..0, …)
```

The backend accepts it with no other call, which answers the first open question. After that, the backend sends the field's markup (`extensions[1].markups`) and the text control's `extensions[0].markup` daemon state, as it does for a file editor.

### 4. Typing, the expression flow and saving

Setting `i` sent an ordinary `requestsWithTime` `RdApplyPatchRequest` (an `RdPatchCmdStart`, a caret snapshot, then the change), as in a file editor. The `expressionFlow` stream then sent `{"expression":"i","language":{"id":"JAVA"},"customInfo":null,"mode":"CODE_FRAGMENT"}`. The client saved with `XBreakpointApi.setLogExpressionObject {"breakpointId":{"uid":3},"requestId":2,"logExpression":<that flow value>}`. The backend then marked `i` as an error in both fields (red underline in the dialog screenshot). That is the backend's analysis of the fragment, not a client problem.

### 5. Closing

When the dialog closed, each field sent `textControls` Remove ("Editor released"), then `documents` Remove for its `RdFileIdInMem` key ("Closing", then `FrontendDocumentHost` "Unbinding document"). The backend answered each with `hostReleasedEditor(KernelAwareTextControlId …)`. There was no RPC call for the close. The earlier documents with no editor were not removed while the trace ran.

### 6. Completion: not traced

`CodeCompletion` run through the inspector on the field did nothing, because the client window was not active and the inspector cannot give it focus. No `RpcCompletionService` call was seen with `7r0b93hlher0ih7b0d8i`. This stays open. Check it in Ideate once step 3 is built, by sending a completion request with the field's `kernelEditorId`.

### Measured (default density, Islands Dark, editor font JetBrains Mono 13)

| Field | Outer box | Editor | Font, line | Other |
|---|---|---|---|---|
| Log box | see docs/plans/logpoint-inline-box.md (panel 903 × 62, box 500 × 48) | 470 × 22 at 12, 8 (`XDebuggerExpressionEditor`) | JetBrains Mono 13, line 22 (line spacing 1.2) | text ink 2 in |
| Condition / Evaluate and log (`XDebuggerExpressionComboBox`) | `ComboBox` 591 × 34, `DarculaComboBoxBorder` insets 3; arrow button 31 × 34 at the right | `XDebuggerEditorBase$3` 542 × 18 at 12, 8: the editor 520 × 18 plus the expand icon 22 | JetBrains Mono 13, **line 18** (ascent 14, descent 4), not 22 | in the dialog the field starts 28 in under its check box (`JBEmptyBorder(0, 28, 0, 0)`) |

The completion popup's position was not measured, because completion could not be triggered.

### What changes in the build steps

- Step 1: `createDocument` takes the field's `evaluationMode` and the current expression with its `mode`. For the Log box that is `CODE_FRAGMENT` and the breakpoint's position with the first non-space offset. The test checks that JSON.
- Ideate calls `createDocument` once per field. The client's extra calls come from `XDebuggerEditorBase` remaking the document when the mode changes. They are not needed for the protocol, and their documents are left unused.
- Step 6 is two map removes (text control, then document), with no RPC.
- The balloon fields' editor is 18 high (combo-box editor), not 22 like the Log box.

## Addendum 2026-12-16 12:27 IST: why the client makes more than one document

Read from community sources (`XDebuggerEditorBase`, `XDebuggerExpressionEditor`) and from `javap -c` of `intellij.debugger.logpoints.frontend.jar` (263.7307.200).

The mode change is not the reason. The empty box's document is made with `expression.mode = "EXPRESSION"`. Once there is text, the change to `CODE_FRAGMENT` comes in `expressionFlow` on the **same** document (`8rgi…` above). No new `createDocument` is sent for it.

The reason is that every `setExpression` makes a new document. `XDebuggerExpressionEditor.doSetText` calls `createDocumentAsync`. That method shows a local dummy document, then makes the real one in a `ReadAction.nonBlocking`. On the client, that is `FrontendXDebuggerEditorsProvider.createDocument`, which sends `createDocument` with a fresh frontend id. The three calls for the Log box:

| Call | Frontend id | `expression.mode` | Where it comes from |
|---|---|---|---|
| 1 | `80rv…` | `CODE_FRAGMENT` | `XDebuggerExpressionEditor`'s constructor: `setExpression(changeMode(text, getMode()))`, and the box's editor mode is `CODE_FRAGMENT` (multi-line) |
| 2 | `u4g1…` | `EXPRESSION` | `XLogpointExpressionEditor`'s constructor calls `setExpression` again with the breakpoint's own expression (`getLogExpressionObjectInt`, mode `EXPRESSION`) |
| 3 | `8rgi…` | `EXPRESSION` | most likely call 2 run again. Its arguments are the same as call 2's. A `nonBlocking` read action is cancelled by any write action and then re-run (the source says so: "if a user typed something while createDocument, this read action will be canceled and re-run"), and each run binds a new frontend id. `coalesceBy(this)` drops the earlier result but cannot recall an RPC already sent. Not proven call by call |

Later replacements go through `XLogpointEditor.setExpression`, called from `XLogpointPrompt.refreshFromBreakpoint` when the breakpoint changes. It replaces the text only when the field has no unsaved edits (current text == `lastSavedText`) and the new text differs. Each replacement is one more `setExpression`, so one more document.

Ideate's rule, the same behaviour without the duplicates:

- One `createDocument` when a field is shown. Send the field's `evaluationMode` and the breakpoint's current expression with its own `mode`.
- One new `createDocument` when the field's text is replaced from the breakpoint, under the same two conditions as `XLogpointEditor.setExpression`. When that happens, release the old document (text control Remove, then document Remove).
- Typing never makes a new document, and neither does the `EXPRESSION` → `CODE_FRAGMENT` change; that arrives in `expressionFlow`.
- Calls 1 and 3 have no visible effect, so they are not copied. No D entry (head, 2026-12-16 12:27 IST).

## Addendum 2026-12-16 12:37 IST: the client's own text control, and its client id

Steps 2 and 3 (session/ExpressionEditors.kt). The backend answers `createDocument` with a new
`documents` entry whose extensions include `FrontendDocumentIdDocumentExtension`. The id in it
is the plain UID Ideate sent, e.g. `frontendDocumentId = "u4g1ftfb5noajs7i12es"`. The document has
no text control. JetBrains Client then adds its own, traced as:

| Field | Traced value |
|---|---|
| `kernelEditorId` | fresh UID, e.g. `7r0b93hlher0ih7b0d8i` |
| `documentId` | `RdDocumentIdWithFileId(RdFileIdInMem("86039eb0-…"))` |
| `tabIndex` | 1 |
| `kind` | `Unknown` |
| `clientId` | `F4A90C11…0AE9-1797403784407` |
| `projectId` | the project's `RdProjectId` |
| `creationSide` | `Frontend` |
| `extensions` | one, the markup extension (`extensions[0].markup`) |
| `initialState` | caret `RdCaretId(isClient = true, 1)` at offset 0, no selection, `documentVersion -1/0` |
| `deferFrontendBound` | false |

**Where the client id comes from.** It is not sent by the backend. It is the
`UNIQUE_IDENTIFIER` of the client certificate, which the client makes itself:
`<authority fingerprint>-<millis>`, as `ClientCertificate.create` does. The backend takes the
accepted certificate's id as the connection's `ClientId`. The traced value has exactly that
shape. Ideate keeps it on the connection: `BackendConnection.clientId`, set by `open` from the
certificate (tests pass `"c"` to `openOn`). `ExpressionEditors` reads it through
`requireNotNull`, which fails with "No client id: the backend hasn't accepted this client's
certificate yet". It is not taken from an editor tab's control, because the Log box can be open
with no file tab.

**What Ideate does.** `ExpressionEditors.expect(frontendDocumentId, onShown)` runs before the call.
`ClientSession`'s documents view calls `documentAdded` for every new document. For an expected
id, it adds the control above, built with `PatchEngineTextControlModel`'s public five-parameter
constructor through reflection, the same way `BackendScenes.textControlModel` does. The session's
existing untabbed path (the commit message box's) then gives the document an edit session and an
`embeddedEditors` entry under `embeddedEditorKey(control)` (`kernel:<id>`), with no tab.
A document with another id, or with no extension, is left alone.

## Addendum 2026-12-16 14:22 IST: where an empty field's language comes from (deviation D16)

The client: `XDebuggerEditorBase.setExpression` gives an expression with no language, in order:

1. the context's language;
2. `LanguageUtil.getFileLanguage(sourcePosition.file)`, which is the traced `{"id":"JAVA"}`;
3. the editors provider's file type language.

The backend: `createBackendDocument` (BackendXDebugSessionApi.kt) passes `expression.xExpression()` (whose
`getLanguage()` is `dto.language?.language()`, so it may be null) to the breakpoint type's
`editorsProvider.createDocument` with the source position. A null language is allowed: the provider
picks it from the context element at that position. `expressionFlow` uses the same
`originalExpression.language`.

Ideate does not know a file's language. Mapping file extensions (78f3988f's `languageOf`) threw for a
Groovy, Scala or XML logpoint. So an empty field now sends the language of the breakpoint's other
expression, or `null` if it has none:

| Field | Language sent |
|---|---|
| Log box, empty, condition `{"id":"Groovy"}` | `{"id":"Groovy"}` |
| Log box, empty, no condition | `null` (the client sends `{"id":"JAVA"}`) |
| Any field with text | that expression's own language, unchanged |

## Addendum 2026-12-16 15:21 IST: the Log box on the backend document

The Log box's field is now the breakpoint's backend document, shown as an embedded editor (`EditorKind.EMBEDDED`, as the commit box).

- **Open and close.** `EditorView` opens the document when a box shows (`openLogpointEditor` → `ClientSession.openExpressionEditor(key, LOG, …)`). It closes it when the box goes, as `XLogpointEditor` creates its `XLogpointExpressionEditor` with the box and disposes it with it. A document that arrives after its box went is closed at once.
- **Save.** The box saves with the document's editor key (`saveLogpointExpression(key, text, editorKey)`), so step 5's expressionFlow value is used.
- **No document yet.** Until the document arrives, or when `createDocument` gives none, the plain text field stays.
- **Focus when the document arrives.** A new box (issue 472) takes focus at once, in the plain field. When the document replaces that field, the focus moves into the document's editor. The swap doesn't count as "focus lost since open", so Esc still removes a new logpoint (`shouldRemoveLogpointOnEscape`). The live run caught this: the first version lost the focus at the swap.
- **Keys.** The embedded editor reports its focus through `ClientSession.focusEmbedded`, so typing, keys and caret moves go to the document's edit session.

### Layout (Islands Dark, JetBrains Mono 13, line 22; measured from `LogpointFocusLiveTest` screenshots, px from the box's fill)

| | Client | Ideate before (plain field) | Ideate now |
|---|---|---|---|
| Text start | 12 padding + 2 (`EditorComponent` inset) = 14 | 12 | 14: padding 10 + the embedded editor's own 4 (`LogpointBoxLayout.editorPaddingLeft`) |
| Line top | 8 (padding top) | 8 | 8 (fill top 147, line top 155) |
| Digit tops in the line | as the main editor | as the main editor | 6 below the line top, the same as the main editor's line 3 |
| Box | 500 × 48 | unchanged | unchanged (498 × 46 between the borders) |

### Live check (be472, Main.java)

1. Add a logpoint between lines 3 and 4. Its box opens with the focus in the document's editor (`focusedEmbedded` set).
2. Esc removes it.
3. Add it again and type `1 + 2`. The backend's breakpoint now has `"logExpression":{"expression":"1 + 2",…,"mode":"EXPRESSION"}`.

### Left

- Step 4: highlighting and completion in the field. The digits aren't in the number colour yet.
- The balloon's Condition and "Evaluate and log" fields.
- Seen in the live check: the main editor's bulb shows over the tab row while the Log box has the focus (issue 479).
- Text typed into the plain field in the moment before the document arrives is dropped: the document shows the backend's text. If that turns out to matter, copy the plain field's text into the document when it arrives.

## Addendum 2026-12-16 16:14 IST: the field's colours come from the client's own lexer (step 4)

Traced again on be444 (port 6023) with JetBrains Client 263.7307.200 and the protocol trace (`protocol.SEND,protocol.RECV`). The Log box on `Main.java` line 5, with `1 + 2` set into it through the inspector. In the client, both digits show in the number colour.

What the backend sent for each document:

| Received from the backend | `Main.java` (`RdFileIdNew`) | The Log box document (`RdFileIdInMem abf04592-…`) |
|---|---|---|
| `textControls[…].extensions[0].markup.highlightersAdded` | 2 (the syntax colours) | **none** |
| `markup.isReady`, `daemon.settings` | yes | yes |
| `daemon.highlightingProgressState` | 8 | 18 |
| `extensions[1].markups[…].isReady` | yes | yes |

The backend never sends highlighters for the field's document. JetBrains Client colours the field on its own side:
- `JavaSyntaxHighlighterFactory` → `JavaFileHighlighter` (`plugins/java-plugin/lib/intellij.java.frontback.impl.jar`) maps tokens to keys such as `JAVA_NUMBER`.
- The tokens come from `com.intellij.java.syntax.lexer.JavaLexer` (`plugins/java-plugin/lib/intellij.java.syntax.jar`, 608 KB). It depends only on the platform syntax API (`com.intellij.platform.syntax.*`, `lib/intellij.platform.syntax.jar`, 344 KB, plus `intellij.platform.syntax.util.jar`, 247 KB).

So Ideate's field stays uncoloured because nothing is ever sent, not because a model is missing. Two experiments confirmed this, and neither was kept:
- a visible range of the whole document: still no highlighters;
- not creating the markups and waiting for the backend's: no markups arrive.

Kotlin: the client also has the Kotlin plugin. Its `org.jetbrains.kotlin.lexer.KotlinLexer` is in `Kotlin/lib/intellij.libraries.kotlinc.kotlin.compiler.common.jar` (and `kotlin-compiler.jar`), a much larger dependency than the Java one.

Ideate already compiles against jars from the client install (`protocolJarFiles` and the Fleet jars in `compose/build.gradle.kts`), so the Java lexer jars can come in the same way.

Completion is still untraced: the inspector can't give the client window focus.

## Addendum 2026-12-16 17:43 IST: Java field colours from the client's lexer (option A, built)

- `JavaExpressionColours` runs the client's own `com.intellij.java.syntax.lexer.JavaLexer` (`LanguageLevel.HIGHEST`) over a Java field's text. It maps each token to the key chain from `AbstractBasicJavaFileHighlighter.fillStandardMaps` (for example `INTEGER_LITERAL` → `JAVA_NUMBER`, `DEFAULT_NUMBER`) at layer `HighlighterLayer.SYNTAX` (2000).
- `ClientSession` adds these highlights to an embedded document's highlights when the field's breakpoint is in a `.java` file (`javaExpressionKeys`). Kotlin fields stay plain until #480.
- Not done: the string escape sub-lexer (`JavaStringLiteralLexer`), so `\n` inside a string keeps the string colour.

New client jars in `protocolJars`:

| Jar | Size |
|---|---|
| `plugins/java-plugin/lib/intellij.java.syntax.jar` | 608 KB |
| `lib/intellij.platform.syntax.jar` | 344 KB |
| `lib/intellij.platform.syntax.util.jar` | 247 KB |
| `lib/intellij.platform.syntax.i18n.jar` | 18 KB |
| `lib/intellij.platform.syntax.extensions.jar` | 50 KB |

The lexer also needs util-8 classes (`IntArrayList`, `CharArrayUtilKmp`), so `sliceUtilJars` now takes all of these jars as roots. It keeps 175 util-8/util_rt classes, up from 126.

Android `:android:assembleDebug`, compared with origin/main:

| | origin/main | with the lexer |
|---|---|---|
| APK entries, compressed | 60,026,523 B | 60,702,044 B (+0.68 MB) |
| APK entries, uncompressed | 62,423,751 B | 63,107,773 B (+0.68 MB) |
| dex growth | | `classes17.dex` +437 KB, `classes19.dex` +228 KB |

The APK file in an incremental build can be much larger than its entries, because incremental packaging leaves unused space in the file. Measure the entries with `unzip -v`, not the file size.

Live check (desktop, be472): `1 + 2` in the Log box shows both digits in the number colour.
Android check (emulator-5554, be472 via `adb reverse`): a logpoint between lines 3 and 4, `1 + "a"` typed into its Log box; `1` in the number colour, `"a"` in the string colour; no class or verify errors in logcat.

## Addendum 2026-12-16 17:47 IST: plan for the balloon's Condition and "Evaluate and log" fields (not started)

Where things stand: the Log box uses a backend document with completion (3b4bee62) and Java colours (eae42b39). The balloon (`BreakpointEditorBalloon.kt`, `ExpressionRow`) still uses a plain one-line `TextField`, 385 wide, inside a 40-high row with the field at x 9, y 6.

Steps, in order:
1. **Measure first.** With the inspector on JetBrains Client, open the balloon (`EditBreakpoint` after moving the caret with `EditorDown`, without clicking points) and measure `XDebuggerExpressionComboBox`: its border, insets, height, where the text starts and the caret line top. Put the layout table here before writing code.
2. **Open one document per field.** The session side already supports this: `ClientSession.openExpressionEditor(key, ExpressionField.CONDITION | LOG, onShown)`, `closeExpressionEditor`, `focusEmbedded`, `javaExpressionKeys`. On the UI side:
   - Rename the private `logpointDocument(key, actions)` in `EditorView.kt` to `expressionDocument(key, field, actions)`.
   - Widen `EditorActions.openLogpointEditor` to take the `ExpressionField`. The Log box passes `LOG`.
   - The balloon is called from `EditorView.kt` (~line 3090). Pass it `embeddedEditors`, `embeddedLookup`, `scheme` and the actions, so `ExpressionRow` can show a nested `EditorView(kind = EMBEDDED)` like the Log box does, with `complete`, `lookupKey` and `chooseLookupItem` wired.
3. **Saving.** The balloon saves through `onDone(settings)`. Keep that path, but take `settings.condition` and `settings.logExpression` from the documents' text (`embeddedEditors[key].text`), the way the Log box tracks `changedSinceOpen`.
4. **Keys.** The balloon's `onPreviewKeyEvent` takes Escape and Enter. While a field's lookup is open, Enter must go to the lookup (as in `theFieldsLookupTakesEnter`). So the balloon must not take Enter while `embeddedLookup` is for one of its fields.
5. **Tests**, in `BreakpointEditorBalloonTest` style:
   - the field edits the backend document, and Done saves its text;
   - Enter with the field's lookup open picks the item and doesn't close the balloon.
   Then a live check in `LogpointFocusLiveTest` style, and a Before/After entry.

Coordinate first: `EditorView.kt` is shared with intellij-android-ui (their 479 touches the bulb placement code).

## Addendum 2026-12-16 17:48 IST: step 1 of the balloon plan is mostly measured already

The measurements table from af46f678 (row "Condition / Evaluate and log") already covers step 1:
- `ComboBox` 591 × 34, with `DarculaComboBoxBorder` insets 3 and a 31 × 34 arrow button on the right.
- `XDebuggerEditorBase$3` 542 × 18 at 12, 8, made of the editor (520 × 18) and the expand icon (22).
- JetBrains Mono 13, line height 18 (not 22).

Those numbers come from the dialog, which is 591 wide. The balloon's field is 385 wide (`ExpressionRow`), so scale the width only. Still to measure with the inspector before building: the balloon's combo insets, the arrow icon's look, and the history popup.

## Addendum 2026-12-23 07:47 IST: the balloon's fields on backend documents (built)

Condition and "Evaluate and log" now each edit their breakpoint's backend document, through the same path as the Log box.

- **One path.** `EditorView`'s `expressionDocument(key, field, actions)` opens a field's document while the field shows and closes it when it goes. `ExpressionEditor` draws it, for the Log box and the balloon alike. "Evaluate and log" opens its document only once the logging rows show.
- **Look.** `fieldFrame` (from `TextField`) gives the editor the text field's background, border and focus ring. The text starts where the plain field's does (9 in). The editor's line is 22 high, not the client's 18; it is centred in the field, so the text is on the same line as before.
- **Enter and Escape.** They stay with the field while its completion popup shows (`BreakpointEditor`'s doneAction is disabled with an active lookup).
- **Focus on opening** (`XLightBreakpointPropertiesPanel`'s focus listener): the condition; the log expression when the breakpoint doesn't suspend or its condition is off. The document keeps the focus when it replaces the plain field.
- **Saving.** The session takes the documents' own text on close, so the last keys count. An unchanged field sends nothing. A changed one sends `expressionFlow`'s value when it has caught up with the text, else an expression made of the text with that value's language.

Live check (`BreakpointBalloonLiveTest`, own backend): in both fields, `1 + 2 > tot` plus completion offers `total`, Enter takes it, the next Enter saves. The backend's breakpoint then has `{"expression":"1 + 2 > total","language":null,…}` (null as in D16) with mode `EXPRESSION` for the condition and `CODE_FRAGMENT` for the log expression. A backend asks its user before a second client identity joins, so each live run needs a fresh backend.

Left: the combo's history arrow and expand icon, and the balloon's own combo insets measured in JetBrains Client.

## Addendum 2026-12-23 08:29 IST: Kotlin fields are coloured (#480)

`KotlinExpressionColours` colours a `.kt`/`.kts` breakpoint's fields with JetBrains Client's own Kotlin lexer and `KotlinHighlighter`'s key table, as `JavaExpressionColours` does for Java.

- **Which classes.** `KotlinLexer` can't be used as it is: its `KtTokens` refers to the Kotlin PSI, so one lexer loads 389 classes (measured with `-verbose:class`), and what it can reach is 3,000 classes, 13 MB. The generated scanner `_JetLexer` needs far less: itself, `_JetLexer$State`, `KotlinLexerException`, 96 `KtTokens` fields, `IElementType`, `TokenType.BAD_CHARACTER`, `FlexLexer` and `Stack`.
- **What we ship.** `kotlinLexerJar` takes those 3 classes (27 KB, a 14 KB jar) out of the 29 MB `intellij.libraries.kotlinc.kotlin.compiler.common.jar`. The rest are small stand-ins in Ideate under the same names (`org/jetbrains/kotlin/lexer/KotlinTokens.kt`, `com/intellij/…`).
- **When the client's version changes.** Each `KtTokens` field must have the type `_JetLexer` expects (`DOC_COMMENT` is an `IElementType`, not a `KtToken`); a wrong or missing one throws `NoSuchFieldError` only when that token is read. `KotlinExpressionColoursTest` lexes the keywords and signs for this reason.
- **Left out.** `KotlinHighlightingLexer`'s two sub-lexers: KDoc tags, and escapes inside a character literal.
- **Not checked live.** The test project has only Java.

## Addendum 2026-12-23 08:53 IST: the history arrow and the expand icon (#503)

Measured on JetBrains Client 263.7307.200, inside the balloon's 400 × 242 content:

| Part | Bounds |
|---|---|
| Combo wrapper | 400 × 40; the combo starts at x 6 (3 left, 3 inset) |
| Combo | 391 × 34, `DarculaComboBoxBorder` insets 3, so its frame is 385 × 28 |
| Editor and expand icon | 342 × 18 at 12, 8: editor 320, icon area 22 (16 × 16 with 3 on either side) |
| Arrow | 31 × 34 at x 360, a line on its left |
| Colours | field and arrow #191A1C, border #40434A, arrow icon #9A9DA1 |

Built:

- **Arrow.** Lists the field's recent expressions below the combo and as wide as it. It shows at most 10 rows and scrolls the rest. A click puts the expression into the document. With no history nothing opens.
- **History.** Both fields are saved on every close of the balloon (`saveTextInHistory`). Ideate keeps its own list, see D26.
- **Expand** (the icon or Shift+Enter, `XDebuggerEditorBase.expand`). The same document in a 100 high editor over the field. Enter is a line break. Alt+Down and Alt+Up go to the older and the newer expression. Escape and Shift+Enter collapse it, Ctrl+Enter also closes the balloon.
- **Line breaks.** The one-line field shows each line break and the blanks after it as a plain ⏎ (`foldNewLines`).
- **Log.** Saving a breakpoint logs which property changed, no longer the expression.

Known limits: the client's list and its expanded editor were not measured (its history was empty), so the list's rows are in the UI font, and the expanded editor's icon and history line follow the sources only. The expanded editor has no soft wraps, because Ideate's editors have none.

Live check: `BreakpointBalloonLiveTest` picks an expression from the list, expands the field, adds a line, collapses it and saves. The backend's breakpoint then has both lines.

Also fixed here: with both fields shown, the document that arrived second took the keys from the field that had them (its first focus event says "no focus"), so a new logpoint's Log field sometimes took no typing. Same in Lux panels' editors (`reportsFocus`). The breakpoint log lines leave the expressions out (`withoutExpressions`).

## Addendum 2026-12-23 17:08 IST: the history list and the expanded editor, measured (#514), and the log field's mode (#589)

Measured on JetBrains Client 263.7307.200 in the Breakpoints dialog, whose combo is 591 × 34 (the balloon's is 391 × 34, the same class):

| Part | Value |
|---|---|
| List | 589 wide, starts at the combo's left; directly under it |
| Rows | 24 high, UI font (Inter 13), text 8 from the left, plain colour (no syntax colours) |
| Selection | none when it opens (`fillComboBox` sets the selected item to null) |
| Most rows | 10 (`setMaximumRowCount`; from the sources, the history had 2) |
| Expanded editor | at the combo's top left, as wide as the combo (591), 102 high with a border of 1 |
| Its text | editor font 13, lines of 22, starts at x 3; long lines wrap, with an arrow at both ends |
| Its collapse icon | not there: the sources add one, but it goes with the first, temporary document |
| History line | 46 high, insets 8, 12, font 11.9, wraps after "the" |
| Error | the combo's outline is red while its expression has an error |

Changed in Ideate: the list opens with nothing selected, the expanded editor is as wide as its own field (it was always the balloon's
385), and an error makes the field's outline red. The rows have the right height and font, but the list has 8 of space around them that
the client's doesn't (#606). Ideate keeps the collapse icon (D49) and has no soft wraps (#602).

Checked live on 2026-12-23: all of the above, and Delete to Word Start, which did nothing in these fields before (#604). Sometimes the
backend doesn't analyse a field's text, and then there is no outline either (#605).

`evaluationMode`: the table above has `CODE_FRAGMENT` for the dialog's log field. The sources say `EXPRESSION`
(`XDebuggerExpressionComboBox`'s constructor), the logpoint box was on screen in that trace, so the call was most likely the box's. The mode
is saved with the expression, and the backend's file for it comes from that saved mode, so `total` saved as `CODE_FRAGMENT` is
"Not a statement". `ExpressionField.LOGPOINT` is the box, `LOG` the field.

## Addendum 2026-12-24 14:49 IST: why a new expression was not analysed (issue 605)

`total + nope` typed into an empty "Evaluate and log" or "Condition" never turned red. Two causes, both checked live by switching the fix off:

1. **The text control had no header extension.** JetBrains Client gives its own text controls two extensions, one from each `FrontendEditorExtensionsProvider`: `PermanentHeaderComponentTextControlExtension` and `MarkupTextControlExtension`. Ideate sent only the second. `BackendEditorHost.attachEditorListeners` then threw in `BackendEditorSynchronizer.applyHeaderToModel` ("Document doesn't have an extension of type class ...PermanentHeaderComponentTextControlExtension", in the backend's log only), before it sets `TextControlModel.backendReadyForEvents`.
2. **An empty completion stayed open.** `n` opens the list, `qxw` leaves nothing in it; Ideate hid the list but did not end the session. The backend pauses its analysis while a lookup is open ("Highlighting is paused temporarily", `LookupImpl`). Now `autopopupIsMeaningless` ends it, as `CompletionProgressIndicator.hideAutopopupIfMeaningless`. This was so in every editor.

Also as the client now: `visibleChangedFromFrontend` and `focusChangedFromFrontend` are signals and keep no value, so they are sent only once `backendReadyForEvents` is true (`EditorSynchronizerBase.EventSignalBucket`).

Not a bug: while the list is open with entries, a word can be red in part (`no` of `nope`, which also matches `UnsupportedOperationException`). The rest follows when the list closes. IntelliJ pauses the same way.

## Addendum 2026-12-24 15:10 IST: the space around a combo box's list (issue 606)

The rule is `ComboBoxPopup.isRendererWithInsets`: a combo box whose renderer is an `ExperimentalUI.NewUIComboBoxRenderer` (Kotlin UI DSL rows, `GroupedComboBoxRenderer`, `DarculaComboBoxRenderer`) has the 8 above and below of a list popup, and its selection is inset by 8. Any other renderer gets neither.

| Combo box | Renderer | Insets in IntelliJ | Ideate |
|---|---|---|---|
| Recent expressions (`XDebuggerExpressionComboBox`) | `EditorComboBoxRenderer` | none | `plainInset = 2.dp` |
| Disable until hitting (`BreakpointChooser`) | `ItemWrapperListRenderer` | none | `plainInset = 0.dp` |
| Threads in the Debug window (`XFramesView`) | `SimpleListCellRenderer` | none | `plainInset = 0.dp` |
| Keymap (`SchemesCombo`) | the UI DSL's `listCellRenderer` | 8 | unchanged |

Measured on JetBrains Client 263.7307.200, "Disable until hitting" in the Breakpoints dialog, 5 rows:

| Part | Client |
|---|---|
| List | 609 × 120 = 5 rows of 24, nothing above, below or beside them |
| Selection | from edge to edge, square corners |
| Icon | its middle at 14 |
| Text | at 32 beside an icon, at 16 in "<None>" |

The 2 above and below the recent expressions were measured before (issue 606). The threads' list was not measured: its insets follow from the renderer.

## Addendum 2026-12-24 15:26 IST: a file without a tab (issue 596)

JetBrains Client opens no tab for it. `DetailViewImpl.navigateInPreviewEditor` takes `FileDocumentManager.getDocument(file)`, and `ThinClientVirtualFileManager` reads the text with `VfsModel.findFile` and `getContent(fileId)`. Find in Files' preview did the same in Ideate, so both now use `ClientSession.readFile`. The Breakpoints dialog shows the source with it, and `openExpressionEditor` gets the file id and text that `XBreakpointApi.createDocument` needs.

- **A file the backend can't read:** `BackendVirtualFileSystemHost` only logs it and answers no bytes. No bytes for a file with a length counts as unreadable: both previews say "This file can't be shown", and the expression fields stay plain.
- **Unsaved changes:** `getContent` gives the saved text. JetBrains Client then binds the preview's document (`FrontendTextControlHost.bindEditor`, `ThinClientEditorBindingPolicy`), which brings the backend's unsaved text. Ideate doesn't, so in such a file the shown line can be off until it is saved.
- **Limits:** 2,500,000 bytes, 10 s, UTF-8, colours for Java and Kotlin, as in Find in Files.
- **Checked on the desktop, 15:30 IST:** `Main.java` without a tab. The dialog showed its line 7, "Evaluate and log" offered the local variable `total`, and `tot` got red as an error. An unreadable file was only checked with a test.

## Addendum 2026-12-24 19:32 IST: unsaved changes in a file without a tab (issue 700)

The previews and the expression fields use `ClientSession.readShownFile` now, which has the backend's unsaved text.

- **How:** the client adds the file's document to `DocumentsOperationModel.documents`, as `FrontendDocumentHost.bindDocument` does: creation side Frontend, extensions `MarkupDocumentExtension` and `UndoParametersDocumentExtension(false)`. The backend finds the live document (`BackendDocumentHost.synchronizeDocument`) and sends its text at once (`sendInitialTextChange`). Read from the bytecode. No text control is needed, so no editor opens there.
- **How long:** until the text is here. JetBrains Client keeps the document as long as the preview, so it also shows later changes; Ideate doesn't. Only when the file is being opened meanwhile does the document stay, because the backend uses it for the tab.
- **A file without a document:** the backend takes the document away again, and the saved text shows.
- `readFile` still reads the saved text: the check whether a file is saved needs that.
