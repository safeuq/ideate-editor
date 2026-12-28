# JetBrains Client 263.7307.200: edit protocol (text, caret, undo) over rd

Legend: **[Seen]** = read in decompiled client code or verified against `capture-3-typing.log`. **[Inferred]** = not visible in client code or trace (mostly backend behaviour).
Code read: `intellij.rd.client.jar` (`com.jetbrains.rdclient.*`), `intellij.rd.platform.jar` (`com.jetbrains.rd.ide.*`, `com.jetbrains.rd.platform.undo.RdCmdModelSupport`), `intellij.libraries.rd.core.jar` (`IncrementalHashKt`), `intellij.rd.ide.model.generated.jar` (field lists). Decompiled sources are not in the repo.
All hash numbers below were recomputed in Python and match the trace exactly.

> **2026-11-18:** the full code of both sides is now read: [`edit-protocol-client.md`](edit-protocol-client.md) (JetBrains Client, `FrontendAsyncRequestExecutorNew`) and [`edit-protocol-backend.md`](edit-protocol-backend.md) (backend). They correct sections 5 to 9 in 36 places (each listed in their section 8). The main ones: only `RdApplyPatchRequest` (caret moves) is checked against `expectedItemVersions`; typed keys and editor actions run at the backend's own caret, and editor actions check their timestamps instead. A request with an older retry timestamp is dropped without an answer. `RdFailureResponse` does not start a recovery. A retry has a limit of one resend. The initial editor version is `(-1, 0, -1)`, and request ids start at 0. What Ideate does with all this is in section 12.

## 0. Summary of the model

* Everything goes over one signal: `DocumentsOperationModel.requestResponseModel.requestsWithTime` (client to backend) / `responsesWithTime` (backend to client). Backend-originated changes use `backendPatches`. [Seen]
* The frontend edits **locally first**. Listeners record the change into an `RdPatch` (`PatchBuilder`). The patch is sent inside a request. The backend answers with its own patch for the same request. The client compares the two (`speculativelyEquals`). If equal, it does nothing more to the text. If different, it rolls back its pending local requests, applies the backend patch and replays the rest (rebase). [Seen: `SpeculativeQueueProcessor`, `RdPatchUtilsKt.speculativelyEquals`]
* Three request types carry edits: `RdTypeKeyRequest` (typed char), `RdCallEditorActionRequest` (Enter, Backspace, arrows, ...), `RdApplyPatchRequest` (anything done locally: caret moves, mouse selection, "empty command" markers). Undo/redo is `RdUndoRedoRequest` and has no local patch.

## 1. Envelope (Seen: `FrontendAsyncRequestExecutorNew.createRequestWrapper$lambda$0$send`, `submitRequest`)

```
requestsWithTime.fire(RdRequests(
  requests  = [ RdRequestHolder(requestId, request, retryTimestamp = RdRetryTimestamp(timestamp=0, generation=0), data=<null>) ],
  timestamp = <epoch time in nanoseconds, microsecond resolution>   // TelemetryDataUtilKt.getCurrentTime(), e.g. 1794751587204748000
))
```

* `requestId`: one `AtomicLong.incrementAndGet()` per submitted request, **shared by all request kinds** (also `RdNavigationBarRequest`, etc.). Trace: Enter was 13, `RdNavigationBarRequest` 14, 15, next TypeKey 16. [Seen]
* `RdRequests.timestamp`: wall clock epoch nanoseconds when the holder was sent. One holder per `RdRequests` in the trace (sometimes two requests are sent back to back, not in one list). The backend does not use it for matching (client code never reads it back). [Seen send side; use by backend Inferred]
* `retryTimestamp`: global retry timestamp of the speculative queue (`PatchEngineRetryTimestampWithGeneration`). Starts at `(0,0)`. It only changes when the backend answers with `RdRetryResponse(requestId, retryTimestamp, message)`; the client then stores `retryTimestamp` as the new global value, bumps `request.retryCounter`, and re-sends every pending request with the new value. `cancelAndRemoveAllPending` increments `generation`. Every request in the whole trace has `(0,0)`. [Seen code; (0,0) Seen in trace]
* `data`: `List<RdTelemetryData>` (key `traceparent`). Optional. Trace requests have `<null>`; responses carry one `traceparent`. [Seen]
* Response: `RdResponses(responses=[RdSuccessResponse(patch, requestId, data)], timestamp=<backend ns time>)`. `requestId` equals the request's id. Failure variants: `RdFailureResponse(message)`, `RdNoEditorFoundResponse`, `RdRetryResponse`. [Seen]
* Pipelining: the client does not wait for a response before sending the next request (trace: ids 19, 21 sent before 19's response). Responses come back in request order; the client asserts `pendingRequests.peek().id == response.requestId`. [Seen `SpeculativeQueueProcessor.applyAllPendingResponses`]

## 2. Typing a character: `RdTypeKeyRequest` (Seen)

Flow (`FrontendAsyncRawTypedHandler.executeBackendTypedAction`, `LocalTypeKeyRequestFactory.createRequest`, `FrontendTypeKeyRequest.createModel`):
1. Condition for the "backend involved" path: patch engine enabled, not a local-only editor, `ActionCallPolicy.getActionCallStrategy(dataContext,"type%").isBackendInvolved()`, no active patch session, no live template active, and every `FrontendAsyncRawTypedHandlerPolicy` (EP `com.intellij.rdclient.typedHandlerPolicy`) returns `isAvailable`. If any condition fails, the plain local typed handler runs and the change is sent as a normal `RdApplyPatchRequest` (section 6) with no `char`.
2. The local `TypedActionHandler` runs inside an accumulating session. The recorded changes (caret snapshot, doc change, caret snapshot, wrapped in a command) become `speculativePatch`. Local typing assists therefore show up as extra `RdDocumentChange` items in the patch.
3. `RdTypeKeyRequest(char, editorId, speculativePatch)`. No `timestampSetModel`.

Fields: `char` (one UTF-16 char), `editorId: TextControlId` (a `KernelAwareTextControlId`), `speculativePatch: RdPatch`.

Auto-closing quotes/braces: the backend runs the real typing handler. If it inserts more than the client did (`"` becomes `""`), the response patch differs, `speculativelyEquals` gives Different, and the client rebases (rolls back its local `"`, applies the backend's patch). [Seen mechanism; backend producing the extra text Inferred]

### Example: type `x` at offset 120 in a 260-char document (symbolic hashes, see section 5 for the formulas)

Let `H0` = current document hash (version value `V`, say 17), caret id number 1, editor version before = `(caretModelVersion=C, documentHash=H0, hash=E(120))` with `E(120)=122198`, commandId `-N`, previous command id `-P`.

```
RdRequestHolder(requestId=R, retryTimestamp=(0,0),
 request = RdTypeKeyRequest(
  char = 'x',
  editorId = KernelAwareTextControlId(kernelEditorId, documentId, tabIndex=1, kind=EditorTab, clientId, projectId),
  speculativePatch = RdPatch(
   changes = [
    RdCmdItem(RdPatchCmdStart(commandId=-N, commandProjectId=<projectId>, groupId=RdDocGroupId(fileId), commandName=RdCommandName("#"),
              confirmationPolicy=DEFAULT, isTransparent=false, commandMeta=[RdUndoMeta x2]))
    RdCaretStateSnapshot(documentChangeWrapping=true,  editorId, state=RdCaretState(primaryCaretId=RdCaretId(isClient=true,number=1),
        carets=[RdCaret(id=RdCaretId(true,1), offset=DocOffsetAndVirtualModel(120,0,logicalLeansForward=false),
                        selection=RdSelection(start=DocOffsetAndVirtualModel(120,0,false), end=DocOffsetAndVirtualModel(120,0,false)))],
        documentVersion=RdDocumentVersion(V, H0)))
    RdDocumentChange(offset=120, moveOffset=120, newText="x", oldText="", modificationKind=NotSpecified, oldDocumentLength=260,
        text=<null>, isWholeTextReplaced=false, documentId=<docId>, oldVersion=RdDocumentVersion(V,H0),
        newVersion=RdDocumentVersion(V+1,H1), uniqueId="unique-id-backend-1")
    RdCaretStateSnapshot(documentChangeWrapping=false, editorId, state=...caret 121, selection 121..121, documentVersion=RdDocumentVersion(V+1,H1))
    RdCmdItem(RdPatchCmdFinish(commandId=-N, same project/group as start except groupId may differ, commandName=RdCommandName("#Typing"), ...))
   ],
   features = [],
   expectedItemVersions = [ RdCmdItemVersion(RdCmdVersion(hash=-P), id=RdCmdId()),
                            RdPatchEditorVersion(RdEditorVersion(C, H0, 122198), id=editorId),
                            RdPatchDocumentVersion(RdDocumentVersion(V,H0), uniqueId="unique-id-backend-1", id=<docId>) ],
   updatedItemVersions  = [ RdPatchEditorVersion(RdEditorVersion(C+2, H1, 122199), id=editorId),
                            RdPatchDocumentVersion(RdDocumentVersion(V+1,H1), uniqueId="unique-id-backend-1", id=<docId>) ])))
H1 = mix(mix(mix(mix(mix(H0,120),120),260),""),"x")   // section 5
```
Real values from the trace (typing `i` at 215, doc length 265, version 1 to 2): `H0=-6257571537734692227`, `H1=-2740688552363290787`, editor `(3, -6257571537734692227, 122293)` to `(5, -2740688552363290787, 122294)`, command start `-16`, `RdCmdVersion.hash=-14`. [Seen]

Immediately after every `RdTypeKeyRequest` the client sends a second request, `RdApplyPatchRequest`, see section 6 ("transparent command marker"). [Seen]

## 3. Enter, Backspace, Delete, arrows: `RdCallEditorActionRequest` (Seen)

`FrontendCallEditorActionRequest.createModel`: `RdCallEditorActionRequest(actionId = backendActionId(frontendActionId), editorId, speculativePatch, timestampSetModel = filterOutTransientTimestamps(...))`. The action is also executed locally first; the recorded patch is `speculativePatch`.

| Key | actionId (Seen in trace) | patch contents |
|---|---|---|
| Enter | `"EditorEnter"` | cmd start `"#Enter"`, snapshot(wrap=true), `RdDocumentChange(offset=210, moveOffset=210, oldText="", newText="\n    ", oldDocumentLength=260)` (auto-indent is part of newText), snapshot(wrap=false) caret 215, cmd finish `"#Typing"` |
| Backspace | `"EditorBackSpace"` | cmd start `"#Backspace"`, snapshot(wrap=true) caret 231, `RdDocumentChange(offset=230, moveOffset=230, oldText=";", newText="", oldDocumentLength=281)`, snapshot(wrap=false) caret 230, cmd finish `"#Backspace"` with `groupId=RdDelGroupId()` |
| Delete | `"EditorDelete"` [Inferred: standard IntelliJ action id, not in trace] | like Backspace, `oldText` is the char after the caret, `offset` = caret |
| Shift+Right | `"EditorRightWithSelection"` | `RdCaretStateChange(old=new=current state)`, then `RdCaretStateSnapshot(wrap=false, new state)` |
| Down | `"EditorDown"` | same shape (Change(old=new) + Snapshot) |
| Double-click word | `"EditorSelectWordAtCurrentCaret"` plus a separate `RdApplyPatchRequest` | `RdCaretStateChange(old caret 143, new caret 143 selection 140..148)` |

Enter example (all Seen, `requestId=13`):
```
RdCallEditorActionRequest(actionId="EditorEnter", editorId=KernelAwareTextControlId(...),
 speculativePatch=RdPatch(
  changes=[ RdCmdItem(RdPatchCmdStart(commandId=-14, groupId=<null>, commandName=RdCommandName("#Enter"), confirmationPolicy=DEFAULT, isTransparent=false, commandMeta=[RdUndoMeta,RdUndoMeta]))
            RdCaretStateSnapshot(documentChangeWrapping=true,  state=caret 210, sel 210..210, documentVersion=RdDocumentVersion(0,-5446235163934729545))
            RdDocumentChange(offset=210, moveOffset=210, newText="\n    ", oldText="", modificationKind=NotSpecified, oldDocumentLength=260, text=<null>, isWholeTextReplaced=false,
                             documentId=DOC, oldVersion=RdDocumentVersion(0,-5446235163934729545), newVersion=RdDocumentVersion(1,-6257571537734692227), uniqueId="unique-id-backend-1")
            RdCaretStateSnapshot(documentChangeWrapping=false, state=caret 215, sel 215..215, documentVersion=RdDocumentVersion(1,-6257571537734692227))
            RdCmdItem(RdPatchCmdFinish(commandId=-14, commandName=RdCommandName("#Typing"), ...)) ],
  features=[],
  expectedItemVersions=[ RdCmdItemVersion(RdCmdVersion(-12),RdCmdId()),
                         RdPatchEditorVersion(RdEditorVersion(caretModelVersion=1, documentHash=-5446235163934729545, hash=122288), editorId),
                         RdPatchDocumentVersion(RdDocumentVersion(0,-5446235163934729545),"unique-id-backend-1",DOC) ],
  updatedItemVersions=[ RdPatchEditorVersion(RdEditorVersion(3,-6257571537734692227,122293),editorId),
                        RdPatchDocumentVersion(RdDocumentVersion(1,-6257571537734692227),"unique-id-backend-1",DOC) ]),
 timestampSetModel=ActionTimestampSetModel(...))   // section 5.5
```

Backspace example (Seen, `requestId=55`): expected editor `(35, 218028870601022862, 122309)`, doc `(17, 218028870601022862)`; updated editor `(37, 8029041787485730192, 122308)`, doc `(18, 8029041787485730192)`; cmd `-50`, `RdCmdVersion(-48)`.

Typing vs Enter/Backspace: typing uses `RdTypeKeyRequest` because the typed handler is the raw typed handler (`"type%"`). Other editor actions use `RdCallEditorActionRequest` (`FrontendAsyncEditorActionHandler`). Actions the frontend handles purely locally (policy says backend not involved) are only sent as `RdApplyPatchRequest`. [Seen structure; the per-action policy table lives in `ActionCallPolicy`, not read]

## 4. Caret and selection (Seen)

Items inside a patch (class `RdSelectionChangeBase` extends `RdEditorChange(editorId)`):
* `RdCaretStateChange(oldState: RdCaretState, newState: RdCaretState, editorId)`: plain caret/selection move, used when the document version did not change (`SendingMode.CHANGE`). If the document version differs between old and new state it is sent as `RdCaretStateSnapshot(true, newState)` instead.
* `RdCaretStateSnapshot(documentChangeWrapping: Boolean, state: RdCaretState, editorId)`: full state. `documentChangeWrapping=true` marks the snapshot taken just before a document change (sent by `beforeDocumentChangeOrBulkEvent`) and also the "force" snapshots; `false` is the state after an action (`sendCaretStateSnapshot`).
* `RdCaretState(primaryCaretId, carets: List<RdCaret>, documentVersion: RdDocumentVersion)`: the document version the offsets refer to.
* `RdCaret(id: RdCaretId(isClient: Boolean, number: Long), offset: DocOffsetAndVirtualModel, selection: RdSelection(start,end))`. `DocOffsetAndVirtualModel(offset: Int, virtualDelta: Int, logicalLeansForward: Boolean?)`. `selection.start/end` are offsets (start <= end); collapsed caret is start == end == caret offset. Trace: caret id `RdCaretId(isClient=true, number=1)`; `logicalLeansForward` was `true` in the first snapshot of the Enter request and `false` elsewhere.

Where they travel: caret-only moves (mouse click, double-click selection) are sent as `RdApplyPatchRequest`; keyboard caret actions are `RdCallEditorActionRequest`. Consecutive caret-only `RdApplyPatchRequest`s are merged by the client (`FrontendApplyPatchRequest.mergeCaretChanges`, only if both patches hold a single caret change and the same `documentHash`).

### Move caret to offset 50 (document version `V`, hash `H`, editor version before `(C,H,E)`; mouse click) (modeled on `requestId=74`, Seen)
```
RdApplyPatchRequest(RdPatch(
 changes=[ RdCmdItem(RdPatchCmdStart(commandId=-N, commandProjectId=PID, groupId=<null>, commandName=RdCommandName("#"), confirmationPolicy=DEFAULT, isTransparent=false, commandMeta=[...]))
           RdCaretStateChange(oldState=RdCaretState(caret 230..., documentVersion=RdDocumentVersion(V,H)),
                              newState=RdCaretState(primaryCaretId, carets=[RdCaret(RdCaretId(true,1), offset(50,0,false), RdSelection(offset(50,0,false), offset(50,0,false)))], documentVersion=RdDocumentVersion(V,H)),
                              editorId),
           RdCmdItem(RdPatchCmdFinish(commandId=-N, ... same as start)) ],
 features=[],
 expectedItemVersions=[ RdCmdItemVersion(RdCmdVersion(-P),RdCmdId()), RdPatchEditorVersion(RdEditorVersion(C,H,E),editorId), RdPatchDocumentVersion(RdDocumentVersion(V,H),uniqueId,docId) ],
 updatedItemVersions =[ RdPatchEditorVersion(RdEditorVersion(C+1, H, 122128), editorId) ]))     // no document version in updated: the document did not change
```
Real: click 230 to 143: expected editor `(45, 8653263034029471048, 122308)`, updated `(46, 8653263034029471048, 122221)`.

### Select 40..48 (caret at 48, e.g. double-click word or Shift+arrows)
`RdCaretStateChange(old=<state>, new=RdCaretState(carets=[RdCaret(id, offset=DocOffsetAndVirtualModel(48,0,false), selection=RdSelection(start=(40,0,false), end=(48,0,false)))], documentVersion=(V,H)))`. Editor hash after: `14913904946` (formula in 5.3). Real: caret 143, selection 140..148 gave editor `(47, H, 14938339346)`. Shift+Right extended it with `EditorRightWithSelection`: caret 149, selection 140..149, hash `14938461564`. [Seen]

## 5. Versions and hashes

### 5.1 Document version `RdDocumentVersion(value: Int, hash: Long)` (Seen: `DocumentVersionsKt`, `IncrementalHashKt`, `DocumentVersionHolderImpl`)
All arithmetic is signed 64-bit wrap-around. `mix(h, int v) = h*31 + v`. `mix(h, String s) = fold over chars: h = h*31 + (char code)` (UTF-16 units, no +1).
* Initial (before any text): `RdDocumentVersion(-1, 0)`.
* Reset/full text (`RdResetDocumentChange`): `value = old.value+1`, `hash = mix(127, text)`. Example: the 260-char `Main.java` gives `RdDocumentVersion(0, -5446235163934729545)`; `oldVersion` was `(-1, 0)`. [Seen, verified]
* Incremental change: `value = old.value+1`, `hash = mix(mix(mix(mix(mix(old.hash, offset), moveOffset), oldDocumentLength), oldText), newText)`. Verified: Enter `mix(-5446235163934729545, 210, 210, 260, "", "\n    ") = -6257571537734692227`; `i`: `-6257571537734692227 -> -2740688552363290787`; Backspace: `218028870601022862 -> 8029041787485730192`.
* So the hash is a rolling hash of the whole edit history (not of the text). A client must **replay the same chain** from the version the backend sent in `RdResetDocumentChange.newVersion` (value and hash are given there), and use the backend-sent `newVersion` after each backend change instead of recomputing.
* `RdDocumentChange.oldDocumentLength` = document length before the change. `moveOffset` = `offset` for ordinary edits (differs only for moves of the caret-side of a replace). `modificationKind` = `NotSpecified` in all trace samples; `LeftSide`/`RightSide` appear only for insertions into an empty `oldText` and only affect marker positioning (`VersionsExKt.applyDocumentChange`; text result is the same). `uniqueId` = the document's unique id, equal to the backend's `RdResetDocumentChange.uniqueId` for that document (`"unique-id-backend-1"` in capture-3; `-0` in capture-1). [Seen]
* `RdPatchDocumentVersion(version, uniqueId, id = documentId)` is the document item version used in expected/updated lists.

### 5.2 Editor version `RdEditorVersion(caretModelVersion, documentHash, hash)` (Seen: `EditorVersionsKt`, `EditorVersionHolder`)
* After each caret state the client sends **or applies from the backend**: `caretModelVersion += 1`, `documentHash = state.documentVersion.hash`, `hash = computeHash(state)`. The first caret in `carets` only is hashed.
* `computeHash`: `init = mix(127, caretId.number)` (= `3938` for number 1). If `selection.start.offset != selection.end.offset`: `hash = init*31 + ((init*31+start)*(init*31+end))` (wrap-around), else `hash = init*31 + caret.offset.offset`.
  * caret 210: `3938*31+210 = 122288`. caret 215: `122293`. caret 231: `122309`. caret 143: `122221`. [Seen]
  * selection 140..148: `3938*31+ (122218*122226) = 14938339346` [Seen]. selection 40..48: `14913904946`.
* An edit with two snapshots (before/after) therefore adds 2 to `caretModelVersion` (1 to 3 for Enter, 3 to 5 for `i`, 35 to 37 for Backspace). A pure caret move adds 1 (45 to 46). Select-word then Shift+Right (Change + Snapshot) added 2 (48 to 50). Backend-sent caret snapshots also add 1 each, so always track "the version after the last caret item I sent or received for this editor". [Seen]
* Initial editor version: `RdEditorVersion(-1, -1 doc hash of initial -1/0, -1)` (`getInitialEditorVersion`); the first real value comes from the backend's initial `RdCaretStateSnapshot` (+ `sendInitialCaretState`). [Seen constants; the session's first value is Inferred from caretModelVersion=1 in the first Enter]

### 5.3 Command version `RdCmdItemVersion(RdCmdVersion(hash: Long), id = RdCmdId())`
`RdCmdModelSupport.getPatchCmdVersion(commandId)` returns `RdCmdVersion(hash = commandId.asLong())`. The expected value is the **id of the previously finished command** (`-P`), and no updated entry is sent for it. Trace chain: Enter `-14` expects `-12`; next TypeKey `-16` expects `-14`; its transparent marker `-17` expects `-16`; next `-18` expects `-17` ... Backspace `-50` expects `-48`; TypeKey `-56` expects `-54`. [Seen]

### 5.4 `expectedItemVersions` / `updatedItemVersions` (Seen: `PatchBuilder`, `PatchEngineDocumentSynchronizer.sendDocumentChange`, `PatchEngineEditorSynchronizer.sendChange`)
* `PatchBuilder.pushExpected` is `putIfAbsent` per item id, so `expectedItemVersions` holds the **first (before) version** of every item touched by the patch. `pushUpdated` is `put`, so `updatedItemVersions` holds the **last (after) version**. Maps are insertion-ordered; items: command, editor, document (trace order cmd, editor, document in expected; editor, document in updated).
* Document: expected = `RdPatchDocumentVersion(old, uniqueId, docId)`, updated = new. Only pushed when old != new (no doc entry in updated for caret-only patches).
* Editor: expected pushed for every editor change; updated only if the item is not an `RdTransparentEditorChange` and old != new.
* Command items (`RdCmdItem`) are `RdTransparentItem`: they are ignored when the speculative patch is compared with the backend patch.
* Meaning [Inferred from client conflict checks]: the patch applies only if the receiver's current item versions equal `expectedItemVersions`; afterwards they are `updatedItemVersions`. The client uses the same lists in `FrontendRebaseSession.validateAndUpdateVersions`.

### 5.5 `timestampSetModel` (Seen in trace; only `RdCallEditorActionRequest` has it)
`ActionTimestampSetModel(models=[...])` describes the state the action was invoked in; filtered by `filterOutTransientTimestamps`. Enter at 210 (doc version 0):
```
EditorTimestampModel(editorId, carets=[CaretTimestampModel(
    selection=RangeMarkerTimestampModel(range=RdTextRange(210,210), allowInnerModifications=true, document=DocumentTimestampModel(docId, RdDocumentVersion(0,-5446235163934729545))),
    offset=OffsetTimestampModel(offset=210, isStickingToRight=false, document=DocumentTimestampModel(docId, RdDocumentVersion(0,-5446235163934729545))))])
FileEditorTimestampModel(fileEditorId=RdFileEditorId(compositeId=RdFileEditorCompositeId(fileId=RdFileIdNew(backendId,frontendId,managingFsCreationTimestamp), clientId, index=1, projectId), providerId="text-editor", index=1))
ProjectTimestampModel(projectId)
VirtualFileTimestampModel(fileId)
ControlTimestampModel(controlId=EditorComponentId(textControlId=editorId))
VirtualFileArrayTimestampModel(fileIds=[fileId])
```
Backspace: same with caret at 231 (the caret **before** the action) and doc version 17. [Seen]

## 6. `RdApplyPatchRequest` and the "empty command marker" (Seen)

`RdApplyPatchRequest(patch: RdPatch)` is the generic carrier for changes the frontend made locally with no backend action (`FrontendApplyPatchRequest.createModel`), sent by the document/editor synchronizers when an accumulating session closes (`sendOnClose=true`).

After every TypeKey/Backspace/Enter command finishes, the client also sends a **transparent empty command** (seen 10+ times):
```
RdApplyPatchRequest(RdPatch(
 changes=[ RdCmdItem(RdPatchCmdStart (commandId=-17, commandProjectId=<null>, groupId=<null>, commandName=RdCommandName("#"), confirmationPolicy=DEFAULT, isTransparent=true, commandMeta=[...]))
           RdCmdItem(RdPatchCmdFinish(commandId=-17, commandProjectId=<null>, groupId=<null>, commandName=RdCommandName("#"), confirmationPolicy=DEFAULT, isTransparent=true, commandMeta=[...])) ],
 features=[], expectedItemVersions=[RdCmdItemVersion(RdCmdVersion(-16),RdCmdId())], updatedItemVersions=[]))
```
It advances the "last command id" chain (next real command expects `-17`). Not every command gets one (ids -22, -25, -39, ... were never sent: ids are consumed by IDE commands that produced no patch). [Seen; purpose Inferred]

### Command ids and undo metadata
* `commandId`: `CommandId.asLong()`. Frontend-created commands are **negative**, strictly increasing in magnitude per IDE command executed on the frontend (-14, -16, -17, -18, ...); backend-created commands (undo) are positive (`6` in the undo response). Numbering is not contiguous. [Seen values; counter source Inferred]
* `RdPatchCmdStart/Finish(commandId, commandProjectId: RdProjectId?, groupId: RdCmdGroupId?, commandName: RdCommandName?, confirmationPolicy: DEFAULT, isTransparent, commandMeta: List<RdUndoMeta>)` (types in the model are `RdPatchCmdStart`/`RdPatchCmdFinish` inside `RdCmdItem`; `RdPatchCommandDescriptor*`/`RdCommandItem` also exist but the trace uses the `Cmd` ones). Start and Finish carry the same id and project. `commandName` on Start is the command text and on Finish may be updated (`"#Enter"` then `"#Typing"`). `groupId`: `RdDocGroupId(fileId)` for TypeKey (merges typing into one undo step), `RdDelGroupId()` on Backspace's Finish, `<null>` for Enter, caret moves. The group lets consecutive commands merge into one undo step. [Seen; merge effect Inferred]
* `RdUndoMeta(undoProjectId: RdProjectId?, fileEditorId: RdFileEditorIdStrict, undoableActions: List<RdUndoableAction>, isForcedGlobal: Boolean)`. Always two entries in `commandMeta`: first `undoProjectId=<null>`, second `undoProjectId=<projectId>`; both `fileEditorId=RdFileEditorIdStrict(id=RdFileEditorId(compositeId=RdFileEditorCompositeId(fileId=RdFileIdNew(backendId,frontendId,managingFsCreationTimestamp), clientId, index=1, projectId), providerId="text-editor", index=1), isUnknown=false)`, `undoableActions=[]`, `isForcedGlobal=false`. [Seen, identical in all samples]
* Non-transparent commands carry `commandProjectId=<projectId>`; transparent ones `<null>`.

## 7. Undo / redo: `RdUndoRedoRequest` (Seen request/response; field meaning from code + trace)

```
RdUndoRedoRequest(
  fileEditorId   = RdFileEditorIdStrict(id=RdFileEditorId(compositeId=RdFileEditorCompositeId(fileId, clientId, index=1, projectId), providerId="text-editor", index=1), isUnknown=false),
  fileIds        = [ RdFileIdNew(backendId=5055, frontendId=5055, managingFsCreationTimestamp=1794743650059) ],
  undoStackSizes = [0, 3],     // trace: [global stack size, size for fileIds[0]] [pairing order Inferred from RdStackSizeItem list]
  redoStackSizes = [0, 1],
  isUndo         = true,       // false = redo
  undoProjectId  = RdProjectId("...:...")           // from RdAbstractUndoRequest
)
```
Sent with `retryTimestamp=(0,0)`, **no patch and no speculative change**: the client does not apply undo locally in this setup. The sizes are the client's last known undo/redo stack depths (they come from the `RdStackSizeItem`s the backend sent earlier); the backend presumably rejects/retries when they differ. [Seen request; reject rule Inferred]

Response (Seen, `requestId=90`): `RdSuccessResponse(patch=RdPatch(changes=[RdCmdItem(Start commandId=6, groupId=<null>, commandName="::Undo #Typing"), RdCaretStateSnapshot(wrap=true), RdDocumentChange(offset=229, oldText=";", newText="", oldDocumentLength=280, old (22,8653263034029471048) to new (23,8556325626606790667)), RdCaretStateSnapshot..., RdCaretStateSnapshot..., RdDocumentChange(offset=228, oldText="3", newText="", old (23,..) to new (24,6873874937852610823)), RdCaretStateSnapshot, RdCmdItem(Finish commandId=6), RdStackSizeItem(fileId=<null>, undoSize=0, redoSize=0), RdStackSizeItem(fileId=<file>, undoSize=3, redoSize=1)], features=[RdScrollingRequest(info=ScrollingInfo(kind=Relative, docOffset=228), editorId)], expectedItemVersions=[editor (56,8653263034029471048,122308), doc (22,8653263034029471048)], updatedItemVersions=[editor (60,6873874937852610823,122306), doc (24,6873874937852610823)]))`. The client must apply this patch as a backend change (it was not applied locally). Note two edits were undone by one Cmd+Z (the typed `3;` was one undo group). [Seen]

## 8. What the backend answers and what the client does (Seen)

* Response to TypeKey / CallEditorAction / ApplyPatch: `RdSuccessResponse(patch, requestId, data=[traceparent])`. The patch is the backend's re-execution: the same items as the speculative patch, with command names prefixed `"::"` (`"::#"`, `"::#Typing"`), and, for requests that contain a patch, a leading/trailing extra **pair of `::` cmd items** (ApplyPatch responses contain `Start("::")`, `Finish("::")`, then the original `Start`, items, `Finish`). `expectedItemVersions` / `updatedItemVersions` are the same as in the request. `features` may add `RdScrollingRequest(info=ScrollingInfo(kind=Relative, docOffset=<caret>), editorId)` (typing, undo). [Seen]
* Client logic per response (`SpeculativeQueueProcessor.tryProcessWithoutPhysicalRebase`, `SuccessResponseWrapper.compare`): compare non-transparent changes of its speculative patch with the response patch (`speculativelyEquals`, cmd items ignored):
  * Equals: complete the request; keep the local text; apply only `features` (e.g. scroll) and set status COMPLETED.
  * Equivalent (e.g. same net edit split or merged differently, carets with swapped selection direction): virtual rollback, apply backend response virtually, replay.
  * Different (e.g. auto-closed quote, auto-indent difference): physical rebase: roll back all pending requests in reverse, apply backend patch, complete the request, replay the other pending requests (`rebase`). An independent backend patch (`backendPatches`, `BackendOriginatedChange`) that conflicts with a pending request (`RdPatchUtilsKt.isIntersecting`) also triggers a rebase; if it does not conflict it is applied directly.
  * `RdRetryResponse`: set global `retryTimestamp`, resend all pending requests with it (`JustRetry`).
* Applying backend items (`FrontendRdPatchHandlerRegistry`, `PatchEngineDocumentSynchronizer.receiveDocumentChange/applyChange`, `PatchEngineEditorSynchronizer.receiveSelection`): for each `RdDocumentChange` check `oldVersion == current version` and `oldDocumentLength == document.length` (otherwise it throws "expected document length"), replace `[offset, offset+oldText.length)` with `newText` (if `isWholeTextReplaced == true` the text is `prefix + newText + suffix`), set version to `newVersion`. `RdResetDocumentChange(text, ...)`: if the text differs, `document.setText(text)`; then reset version to `newVersion`. Caret items: apply `state` (`RdCaretStateSnapshot.state` or `RdCaretStateChange.newState`), then bump the editor version as in 5.2; the client checks `computeHash(applied) == computeHash(received)` (logs an error on mismatch). `RdCmdItem`, `RdStackSizeItem` update undo bookkeeping only. [Seen]
* Version conflict handling [Inferred, no backend code here]: the backend validates `expectedItemVersions` against its own current versions; on mismatch the client protocol provides `RdRetryResponse` (retry later with a new `RdRetryTimestamp`) and the client then replays after applying whatever the backend sent first. `RdFailureResponse(message)` / `RdNoEditorFoundResponse` end the request (client throws/recovers: `recoverState`).
* Backend side (`BackendAsyncRequestExecutor.executeRequests`, decompiled from `remdev-plugin/lib/modules/intellij.platform.backend.split.jar`, 2026.3) [Seen code]:
  * A request whose `retryTimestamp` is older than the backend's `globalRetryTimestamp` is **dropped silently: no response at all**.
  * `PatchEngineRetryException` → `RdRetryResponse(message, retryTimestamp = globalRetryTimestamp + 1)`; the backend's global value moves on with it. `PatchEngineFailedException` → `RdFailureResponse` (or `RdNoEditorFoundResponse` for a recently removed editor).
  * So after one `RdRetryResponse` every later request sent with the old `(0,0)` goes unanswered. Ideate did exactly that until 2026-11-18: on the phone a held Backspace got `Request 79 not applied`, then no answers, and the editor ignored every key (it waits for pending answers before taking new edits).
* JetBrains Client (`FrontendAsyncRequestExecutorOld.handleRetry`, `intellij.rd.client.jar`): `MAX_RETRY_TRIALS = 1`. The first retry sets the request back to PENDING and it is sent again with the new timestamp; a second one undoes it. `handleFailure` undoes only the refused request. Ideate now does the same: it keeps the last `retryTimestamp`, sends every request with it, re-sends the refused request and every later pending one once, and rolls back on a second retry.
* Recovery when the versions stay apart [Seen code; seen on the phone 2026-11-18]:
  * Seen: after a reconnect, request 33 got `RdRetryResponse("The offset was changed beyond recovering")`. From then on every edit and caret move got `RdRetryResponse("not matched expected versions")`; the backend logged `BackendEditorPatchItemHandler - Not matched versions … actual: RdEditorVersion(caretModelVersion = 32, documentHash = -6554…), expected: RdEditorVersion(caretModelVersion = 30, documentHash = -4111…)`. Re-sending can't fix that, and the backend never sends the state on its own.
  * JetBrains Client (`recoverWithModalDialog` in `intellij.rd.client.jar`, `TrustBackendRecoveringStrategy` in `remdev-plugin/lib/modules/intellij.platform.frontend.split.jar`): it marks every pending request failed ("Version mismatch"), then calls `requestResponseModel.dropAllRequests(Unit)` and `requestResponseModel.getEditorStates(List<TextControlId>) → RdPatch`, and applies that patch.
  * Backend side: `dropAllRequests` sets `globalRetryTimestamp` to `incrementGeneration()` = `(timestamp 0, generation + 1)`. The comparison is generation first, then timestamp, so a client still sending `(5, 0)` after that is ignored. `getEditorStates` (`BackendEditorHostKt`) records `PatchEngineDocumentSynchronizer.sendInitialTextChange` (an `RdResetDocumentChange` with the full text) and `BackendEditorSynchronizer.sendInitialCaretState` for each editor. That is the same patch a newly opened editor gets, and it also resends markup (`recoverMarkupState`).
  * Ideate: on a second retry of the same request, `ClientSession.recoverEditors` drops every editor's pending edits (typing is ignored meanwhile), calls `dropAllRequests`, sets its timestamp to `(0, generation + 1)`, then applies `getEditorStates` to every editor.
* In the capture-3 typing window there were **no** `backendPatches` records; every change came inside `responsesWithTime`. [Seen]

## 9. Minimal client for plain typing (no typing assists, no local speculation required)

Needed messages, in order:
1. Receive `backendPatches` / initial `RdResetDocumentChange` -> remember doc text, `RdDocumentVersion(value, hash)`, `uniqueId`, `documentId`, and the `KernelAwareTextControlId` of the editor; receive initial `RdCaretStateSnapshot` -> caret offset, `RdEditorVersion` (compute from sections 5.2/5.3 starting at the backend's `expectedItemVersions` / `updatedItemVersions`).
2. For each typed char send one `RdRequests([RdRequestHolder(id=++counter, RdTypeKeyRequest(char, editorId, patch), RdRetryTimestamp(0,0), null)], timestamp=nowNanos)` where `patch` = `[RdCmdItem(Start -N "#" groupId=RdDocGroupId(fileId)), RdCaretStateSnapshot(true, caret before), RdDocumentChange(...), RdCaretStateSnapshot(false, caret after), RdCmdItem(Finish -N "#Typing")]` with `expectedItemVersions=[RdCmdItemVersion(-P), editor, doc]`, `updatedItemVersions=[editor(C+2), doc(V+1)]`.
3. Send the transparent `RdApplyPatchRequest` marker (-N-1) after it (optional for the text, but it keeps the `RdCmdVersion` chain the client itself uses; whether the backend demands that chain is Inferred, the real client always follows it).
4. Read `responsesWithTime`. If you applied the edit locally and the response patch matches, nothing more. Otherwise apply the response patch (section 8) to your text and caret, then use its `updatedItemVersions` as the new current versions. Always trust versions in backend patches over your own computed ones.

Plain caret move = one `RdApplyPatchRequest` (section 4). Enter/Backspace = `RdCallEditorActionRequest` with `actionId` `"EditorEnter"` / `"EditorBackSpace"` and `timestampSetModel` (section 5.5); skipping local speculation and sending an empty patch is [Inferred] possible only if the backend does not require the patch (not verified): the client always sends a full speculative patch.

## 10. Not verified (honest gaps)
* Backend code not available: version-mismatch behaviour, whether `char` or `speculativePatch` drives the backend's typing, whether an empty `speculativePatch` is accepted, backend-side id counters.
* `ActionCallPolicy` per-action table (which actions are backend-involved) not read; `FrontendAsyncRawTypedHandlerPolicy` implementations not enumerated.
* `FrontendAsyncRequestExecutorNew` could not be decompiled (Fernflower failure); read through `javap -c`.

## 11. Checked with our client against the Mac backend (2026-11-15)

The client implements sections 2 to 7 (`session/EditSession.kt`, `session/VersionHashes.kt`). Every row below was checked with `CLIENT_EDIT_DEBUG=1` on the 260-character `Main.java`; "same" means the backend's answer matched our local patch, so nothing was rolled back.

| Action | What we sent | Backend's answer |
|---|---|---|
| Click at the end of line 7 | `RdApplyPatchRequest [caretChange(210)]` | same |
| Enter | `RdCallEditorActionRequest("EditorEnter") [change(210, +"\n    ")]`, v0→1 | same (also matches the real client's recording) |
| Type `i` | `RdTypeKeyRequest [change(215, +"i")]` | same |
| Backspace | `RdCallEditorActionRequest("EditorBackSpace") [change(215, -"i")]` | same |
| Type `(` | `change(+"(")` | different: the backend also inserts `)`. We roll back and apply the backend's patch |
| Shift+Left twice, then `x` | `RdTypeKeyRequest [change(208, -");"), change(208, +"x")]`, v0→1→2 | same, once we sent **two** changes (see below) |
| Backspace at column 0 | `change(176, -"\n")` | different: IntelliJ also removes the joined line's indent `"    "`. Rolled back, then followed |
| Cmd+Z, Cmd+Shift+Z | `RdUndoRedoRequest` | the answer carries the undo (3 changes undone as one group) and the redo |

Findings:

* **Typing over a selection is two document changes**: delete the selection, then insert, each with its own version. One change `change(208, -");", +"x")` with v0→1 is answered with `change(208, -");", +"")` v0→1 and `change(208, +"x")` v1→2, which counts as different.
* The starting document and editor versions come from the first backend patch (`reset(260 chars, v0)` and a caret snapshot). After that, trust the backend's `updatedItemVersions` over our own count.
* Smart typing (closing brackets, smart backspace, auto-indent beyond copying the indent) is not done locally. The rollback-and-follow path handles it, so the text is always right; the text and caret change again when the answer arrives.
* Highlighters are not resent when the text around them changes: the backend expects the client to move them the way IntelliJ moves a non-greedy range marker. Text inserted exactly at a highlighter's end stays outside it; text inserted exactly at its start moves it. Growing them instead (the first Android test, 2026-11-15) painted a whole new line in the colour of the `;` before it.
* The document hash depends on the edit history, not only the text; `VersionHashesTest` holds recorded numbers.
* cmux-cua's `type_text` sends select-all and delete before the text in our window, so drive typing tests with one `press_key` per character.

## Paste and the clipboard (2026-11-17)

JetBrains Client keeps the backend's clipboard in step through **`ClipboardModel`**, an extension on the protocol
(`protocol.clipboardModel`, `intellij.rd.ide.model.generated.jar`). Its parts:

| Part | What |
|---|---|
| `content: IProperty<ClipboardContent?>` | `ClipboardContent(text, remoteFiles, internal)`; `internal` = the client's own copy |
| `blockOutgoingCopy: IProperty<Boolean>` | the backend can stop copies leaving it (not used by Ideate) |

What the client does (`FrontendCopyPasteManagerHolder` in `intellij.platform.frontend.split.jar`, decompiled):

| When | Message |
|---|---|
| The user copies in the client | `content.set(ClipboardContent(text, [], internal = true))` |
| The backend copies (e.g. Copy Reference run there) | the backend sets `content`; the client puts the text on the system clipboard |
| Just before a paste action runs on the backend (`beforeActionExecutedOnBackend`; the paste ids from `FrontendCopyPasteUtil`: `$Paste`, `EditorPaste`, `EditorPasteSimple`, `PasteMultiple`, `CompareClipboardWithSelection`) | unless `content` is already the client's own copy, the system clipboard goes into `content` with `internal = false` (`syncClipboard`) |
| The paste | `RdCallEditorActionRequest("EditorPaste", editorId, patch, timestamps)`; the client also runs the paste locally first and sends its result as the patch, like Enter and Backspace |

So the backend pastes the client's text with its own paste handler (reformat on paste, imports, caret), and the
client's local guess is replaced when the answer differs. `ClipboardHandlerRequest(actionId, dataContext)` and
`ClipboardTextConstant` exist in the model but no frontend class in `intellij.platform.frontend.split.jar` uses
them.

Ideate does the same: `ClientSession.paste(text)` sets `content` (line breaks as `\n`), then
`EditSession.paste` sends `EditorPaste` with the plain insertion as its guess (command names `Paste`). A copy in
Ideate sets `content` with `internal = true`. A `content` the backend sets goes to
`SessionState.backendClipboard`, and the editor island copies it to the system clipboard.

Checked 2026-11-17 against the Mac backend (port 5992), `Main.java`, caret at the end of line 8:

| Pasted | Guess | Backend's answer | Result |
|---|---|---|---|
| `\nif (greeting.isEmpty()) {\nSystem.out.println("empty");\n}` (no indentation), from the menu | the text as it is | the same insertion, then `+'    '` at 254 and `+'      '` at 284 (reformat on paste), caret after the block | the guess is rolled back and the answer applied: the block indented inside `main` |
| ⌘Z | | | the whole paste, indentation included, undone in one step |
| `/*pasted*/`, with ⌘V | the text | the same | `same=true`: the guess kept |
| the unindented block again, with Copy / Paste Special ▸ Paste as Plain Text (`EditorPasteSimple`) | the text as it is | the same, not reindented | `same=true`: pasted as it is |

Paste as Plain Text is the same flow with the action `EditorPasteSimple` (`ClientSession.pasteSimple`). Paste
from History (`PasteMultiple`) stays greyed out: the backend shows the history in its own popup, which needs the
actions protocol, not the clipboard model.

### Pasting from the Android soft keyboard

Built 2026-11-17; what was built and what Gboard does is at the end of this section. The design as it was
planned:

The editor's menu and ⌘V/Ctrl+V paste on Android too. The keyboard's own paste (Gboard's clipboard bar, or a
long press in the text field) doesn't reach us, because of how the editor talks to the keyboard today
(`EditorTextInput.kt`):

| Today | What it means |
|---|---|
| `EditorInfo.inputType = TYPE_NULL` | the keyboard treats the editor as a plain key target: no suggestions, no clipboard bar, no composing text |
| `BaseInputConnection(view, fullEditor = false)` | anything the keyboard commits is turned into key events; the editor types each `KeyEvent`'s character (`typeCharacter`) |

What a keyboard paste would need:
- **An input connection that accepts text.** A `BaseInputConnection` subclass with `inputType` =
  `TYPE_CLASS_TEXT | TYPE_TEXT_FLAG_MULTI_LINE`, overriding:
  - `commitText(text, …)`: one character goes to `type()` as now; longer text (a paste, a suggestion picked from
    the bar) goes through the paste path above;
  - `performContextMenuAction(android.R.id.paste)`, which the keyboard's paste button can call;
  - `deleteSurroundingText(before, after)`, the keyboard's Backspace for text it committed;
  - `sendKeyEvent` for Enter and Delete.
- **The text around the caret** for `getTextBeforeCursor`, `getTextAfterCursor` and `getExtractedText`. With
  `TYPE_CLASS_TEXT` the keyboard asks for them, for suggestions and auto-capitalisation; Ideate has the
  document's text, so it can answer.
- **Composing text.** With suggestions on, the keyboard first sends a word as composing text
  (`setComposingText`) and only commits it later. The editor would have to show that underlined word locally
  and send it on commit, or turn suggestions off (`TYPE_TEXT_FLAG_NO_SUGGESTIONS`, or `TYPE_TEXT_VARIATION_VISIBLE_PASSWORD`,
  which many keyboards honour), which also hides the clipboard bar on some keyboards.

What it would change for typing: characters would arrive through `commitText` instead of key events, still one
`type()` per character, so the typing protocol stays the same. Autocorrect, if left on, would arrive as
`deleteSurroundingText` plus `commitText`, so as edits the backend sees as a Backspace and a paste rather than as
typing.

**Built.** The pieces, with their files:

- **`EditorTextTarget`** (`ui/EditorTextTarget.kt`). `EditorView` implements it with the same edits as its
  keys and menu: type, Enter, Backspace, Delete, paste a text, paste the clipboard, copy, cut, and the
  text before and after the caret.
- **`LocalEditorTextInput`.** It is now `(EditorTextTarget) -> Modifier`: Android supplies `editorTextInput`,
  the desktop nothing.
- **The input connection** (`android/…/EditorTextInput.kt`). It asks for
  `TYPE_CLASS_TEXT | TYPE_TEXT_FLAG_MULTI_LINE | TYPE_TEXT_FLAG_NO_SUGGESTIONS`. It overrides
  `commitText`, `setComposingText`, `finishComposingText`, `deleteSurroundingText` (Backspace/Delete
  per character), `performContextMenuAction` (paste, copy, cut), `getTextBeforeCursor`,
  `getTextAfterCursor` and `getSelectedText`. Key events (Enter, Delete, arrows) still go to the
  editor's key handler.
- **Keyboard after Back** (emulator, 2026-11-18): Back hides the keyboard but the editor keeps focus, so a tap
  didn't open it again (only switching panels did; user report). `EditorTextInputNode` now starts a new input
  session on a tap (press and release within the touch slop) while `rootWindowInsets` says the IME is hidden.
- **Enter on the soft keyboard** (emulator, Gboard, 2026-11-18): Gboard sends it as `commitText("\n")`, not as a
  key event, so it reaches `EditorTextTarget.enter()` and not the key handler. With the completion popup open it must
  accept the selected item like a hardware Enter (`LookupKey.ACCEPT`); before, it inserted a line break (user report).
- **`KeyboardText`** (same file as the target, tested in `KeyboardTextTest`). It turns commits and
  composing text into edits:
  - one committed character is typed, `\n` is Enter;
  - longer committed text is pasted;
  - composing text is typed as it grows and corrected with Backspace;
  - more than one character added at once is pasted.

**What Gboard does** (Android 14 emulator, a second AVD `Pixel_3a_API_34_runtime`, 2026-11-17, every
call logged):

- **Composing.** Gboard still composes with `NO_SUGGESTIONS`: `setComposingText("s")`, then `("sy")`. It
  shows word suggestions too. Typing through composing works: one `type()` per character, and
  completion pops up as with key events.
- **Clips.** A clip from the suggestion strip (Gboard offers the last copied text there) does **not**
  arrive as `commitText`. It arrives as `setComposingText(word + clip)` followed by
  `finishComposingText()`. That is why "more than one character added at once is pasted" is needed:
  the clip becomes one paste.
- **Resumed words.** Gboard resumes the word before the caret without saying so: no `setComposingRegion`.
  After the editor lost focus and got it back with `sy` before the caret, typing `z` sent
  `setComposingText("syz")`.
  - The first build typed all of it again (`sysyz`), and a clip after `a` gave `aaMain.java`.
  - `KeyboardText` now takes the letters and digits before the caret as already composing when nothing
    is composing and the new text starts with them. `qwe` + clip gave `qweMain.java`.
- **Backspace.** Gboard's Backspace on a composing word arrives as a shorter `setComposingText` (a
  Backspace edit).

Limits:
- A picked suggestion that changes more than one character is pasted, not typed, so the backend sees it as
  a paste.
- The editor doesn't report its caret to the keyboard (`InputMethodManager.updateSelection`). Gboard reads
  the text before the caret when it needs it.
- Not tried: other keyboards (SwiftKey, Samsung).
- `performContextMenuAction`: Gboard's Text Editing panel (its ⋮ tiles, "Text Editing") has Paste, which
  pasted the clipboard (`Main.java`) through the backend's paste (2026-11-17). Copy and Cut are wired the same
  way. Select all (`android.R.id.selectAll`) selects the whole document, caret at the end (not tried on a
  device).

## 12. Ideate's edit queue (2026-11-18)

`EditSession` follows JetBrains Client's `FrontendAsyncRequestExecutorNew` and `SpeculativeQueueProcessor` (ideate-editor, after the phone report "every edit refused after a reconnect").

| | JetBrains Client | Ideate before | Ideate now |
|---|---|---|---|
| Answer like the guess | complete; record the backend's versions as known, keep the local ones | took the answer's versions as its own, even with later edits pending: **its versions went back a few steps**, and the next caret move or action was refused | the same as JetBrains Client: the answer's versions are taken only when nothing later is pending |
| Answer unlike the guess | rebase: undo pending edits, apply the answer (versions checked before and after), run the pending actions again | undid pending edits, then took the backend's answers for them one by one and **ignored typing** until they were all in | rebase like JetBrains Client. Each pending request remembers its action (key, Backspace, caret move, …) and runs it again on the new text |
| Backend patch while edits are pending | rebase | undo pending edits, apply, follow | rebase |
| Version check | before and after applying any backend patch; a mismatch starts recovery | none | the same; a mismatch calls `ClientSession.recoverEditors` |
| `RdRetryResponse` | resend **every** pending request once with the new timestamp; a second retry of the same request drops it (rollback, replay the rest, resend them) | resent the refused request and later ones | the same as JetBrains Client. Other editors' pending requests go again too, since the backend drops them as well |
| `RdFailureResponse` / `RdNoEditorFoundResponse` | an answer without a patch: that edit is undone, the rest replayed | undid all pending edits | the same as JetBrains Client |
| Recovery | modal progress; fail pending; generation + 1; `dropAllRequests`; `getEditorStates`; apply | (since b886130) on a second retry | on a version mismatch or an answer out of order. Typing is ignored until the state arrives, as in JetBrains Client |
| Undo | undone locally first (`FrontendUndoManager`); stack sizes after the undo | no local change; sizes before the undo (the backend logged "stack size … not match" every time) | no local change (Ideate has no undo history); sizes as expected after the undo: undo stacks − 1, redo stacks + 1 |

Checked on the emulator against the Mac backend (2026-11-18), typing fast with `adb shell input text`:
- `int x = (1+(2*3));`, `foo("ab", [1]);`, `if (x>1) {`, with Enter between: 101 answers, 1 unlike the guess, no retry, no recovery.
- `y=(2);`: `(` came back as `()`, and `2` was replayed inside. `)` came back as a caret step over the closing bracket, and `;` was replayed after it. 51 answers, 2 unlike the guess.
- After each run, reconnecting gave the same text as Ideate showed.

Not done:
- Local undo (JetBrains Client's speculative undo).
- The "equivalent" answer case. JetBrains Client keeps the text and only re-derives versions; Ideate treats it as a different answer and rebases. That takes more work but gives the same text.
- More than one caret.

Tests: `EditRetryTest`. A small model of the backend builds answers with the backend's version rules (a caret snapshot before and after each change, one editor step per caret item).

## 13. Android: shortcuts and the keyboard app (2026-12-25 00:53 IST, issue 783)

Android gives every key of a hardware keyboard to the keyboard app first. Seen on a Samsung tablet with Gboard,
from a log of the `InputConnection` calls (names, places and lengths only):

| Key | What Gboard did |
|---|---|
| Ctrl+Z after typing `na` | kept the key. `setSelection(249, 249)`, `setSelection(247, 249)`, `commitText("")` |
| Ctrl+Z again | kept the key. `setSelection(247, 247)`, `commitText` of two letters from an older caret place: Ideate wrote them at the caret, and the file was damaged |
| Ctrl+Space | kept the key: changes the keyboard's language |
| Ctrl+Shift+Z, Ctrl+P, Ctrl+A, Ctrl+C, Ctrl+B, Ctrl+Home, Alt+Enter | gave the key back, the editor got it |
| AltGr+E | composed the character and wrote it |

Two rules in `EditorTextInput.kt`:
- A key with Ctrl, Alt or Meta that types nothing goes to the window's views before the keyboard app
  (`onInterceptKeyBeforeSoftKeyboard`, Android's `View.onKeyPreIme`). AltGr, dead keys, the modifiers themselves
  and Space stay with the keyboard app.
- Ideate doesn't tell the keyboard where the caret is, so a `setSelection` or `setComposingRegion` names a place in
  the keyboard's own copy of the text. After one, that connection writes nothing more, and `restartInput` makes the
  keyboard ask for the text again. The same restart follows when the caret has left the word being composed (Undo,
  an edit of the backend, another place in the file).

With the fix, on the same tablet: Ctrl+Z undid `na`, the second one changed nothing in the wrong place, and
Ctrl+Shift+Z brought `na` back. The second rule is covered by tests only: Gboard sent no `setSelection` once it no
longer got Ctrl+Z.

Not a fault, but it looks like one: `adb shell input keycombination` releases Ctrl with Ctrl still in the key's
state, and Gboard then sends its own Delete as Ctrl+Delete, which removes a word. Builds before the fix do the same.
One `input keyevent 113` clears it.

An Escape no view took made Compose leave the editor, and its shortcuts were "disabled here" until a tap (issue
784). It now ends at the window's root, beside the Back key's rule (`backKeyToActivity`).

Tests: `ShortcutsBeforeKeyboardTest`.

**Addendum (2026-12-25 03:44 IST, issue 795): Backspace right after the first letters.** Gboard hands a letter of a
hardware keyboard over late, up to about 0.3 s after a tap. A Backspace in that time does two things: Gboard takes
back one of the letters it still has, and it also sends the Backspace on as a key (`sendKeyEvent`), before it writes the
letters left. So `z z Backspace` behind `http:` gave `httpz//` and not `http:z//`: the `:` was deleted.

Rule: `EditorInputConnection` counts the letters the keyboard app got and hasn't written yet. While there are any, a
Backspace from `sendKeyEvent` is dropped and takes one off the count. The count goes to 0 with a tap, a new connection
(the focus), `restartInput`, a composed text, and 1 s after the last letter, so a letter that never comes (a dead key)
can't stop Backspace for longer.

Measured with the rule on the tablet, keys sent in one call right after a tap behind `http:`:

| Keys | Result |
|---|---|
| z z Backspace | one z is left, the `:` stays |
| z z and 3 Backspaces | both z and the `:` are gone, nothing more |
| z z z and 2 Backspaces | one z is left |
| z Backspace | nothing changed |
| z z Enter | both z, then the line break: Gboard writes the letters first |
| z z Left | both z, the caret between them: the same |
| Backspace held after z z | both z gone, one for the press and one for the repeat |
| Alt+E A, Alt+C (US layout) | `á`, `ç` |

With the letters not yet written, the held Backspace is covered by the unit test only.

**Addendum (2026-12-25 04:56 IST, issue 796): Gboard corrects a word it typed letter by letter.** For our editor Gboard sends
each letter with `commitText`, not as composing text, and still corrects the word at the next space, with its own copy
of the text and at the caret, wherever that is by then. Seen on a Samsung tablet, `fgh` typed before `dfghjk`, then the
Right arrow, then a space:

| Gboard sends | Text, `⎸` is the caret |
|---|---|
| `f`, `g`, `h` | `fgh⎸ dfghjk` |
| the Right arrow | `fgh ⎸dfghjk` |
| `deleteSurroundingText(3, 0)`, then `ggh` and a space | `fggh ⎸dfghjk`: the wrong three characters are gone |

So `KeyboardText` keeps these letters too (`typedWord`). When the text before the caret no longer ends with them, the
keyboard starts anew 0.2 s later, as for a composed word (issue 783); when the text refused them (a deleted line of a
Unified diff), after a second. With that the same keys give a space and delete nothing, also after a tap elsewhere. A
space within those 0.2 s still corrects at the wrong place.

**Addendum (2026-12-25 05:48 IST, issue 823): a correction deletes only the keyboard's own word.** Those 0.2 s are normal for
a fast typist. Measured on the tablet with the state before this fix, in `abcde dfghjk mnopq`: `fgh` typed before the
`d`, the Right arrow, a space 0.05 s or 0.1 s later. The file's `d` was deleted (`abcde fggh fghjk mnopq`), and one Undo
didn't bring it back: the first removed only `ggh` and the space, the second gave the deleted letters back.

`KeyboardText` now hands a correction to the editor with the word it is for (`EditorTextTarget.correct`), and
`EditSession.correct` looks for that word before the caret when it is the correction's turn in the queue of edits, so
after every caret move before it. Checking earlier isn't enough: the text on the screen is a frame or more behind.

| Before every caret | What happens |
|---|---|
| the word | corrected, as before |
| something else, or a selection | nothing is deleted; of the new text only what follows the word is typed: the space |

- Gboard hands letters typed fast over as one text (`commitText("fgh")`), so such a text counts as the word too.
- A shell and a backend dialog don't know their text; there a correction is written as it comes.
- A Backspace after a correction comes as a plain key and deletes one character; Gboard doesn't take the correction back.

Seen with Gboard on the tablet: the space 0.02 to 0.3 s after the arrow (11 gaps), and 0.07 s after a tap in the next
line. No letter of the file was deleted; where the word was still before the caret it was corrected.

**Addendum (2026-12-26 19:11 IST, issue 896): the editor reports its caret.** Section 11's limit "The editor doesn't report its
caret to the keyboard" no longer holds.

| | Before | Now |
|---|---|---|
| Caret, selection or composed word changed | not told | `updateSelection` once the change shows; one report per batch |
| `setSelection`, `setComposingRegion` | the input starts over | the same, see below |
| Letter typed over a selection | | the keyboard app deletes the selection and sends the letter a moment later (0.06 s seen); Ideate waits up to 0.2 s for it, so it is one edit and one Undo |

- The composed word that is reported is the one the keyboard app itself has (issue 795). While a letter of it doesn't show
  yet, nothing is reported.
- A shell and the backend's dialogs don't know their text and report nothing, as before.
- Ideate doesn't go to a place the keyboard app names, though a standard field does. The editor shows a letter one or more
  frames after it is typed, so that place can be one in an older text. Going there was tried. Seen on the tablet in a file
  of 30,000 lines: ` run1` was typed, ` ru` showed, the keyboard app selected the character after it, and the next letter
  replaced the `n`.
- Going there only while the editor shows every edit was tried too, and text was in the wrong place again, in 1 of 22 runs.
  Whether the keyboard app has heard of the newest caret by then isn't known; that is a possible cause, not a proven one.
- Numbers and what is left: `docs/plans/android-fast-typing.md`.

**Addendum (2026-12-26 22:54 IST, issue 912): a tapped suggestion replaces the word before the caret.** Since the addendum of issue 896 a
place that the keyboard app names restarts the input. That also blocked tapped suggestions, because Gboard names the word first:

| Step | Gboard sends, with `aekk` before the caret at 246 |
|---|---|
| 1 | `setSelection(242, 246)` |
| 2 | `commitText("sell ")`, 1 to 2 ms later |

Ideate still doesn't go to that place. It keeps the range for the next `commitText` or `setComposingText` only, as "replace this
word before the caret", if all of this is true:

- The range ends exactly at the caret and is one whole word.
- The editor shows every edit, no letter is waiting, and text and caret are those of the last caret report.
- Every report of the last second with the caret at this place had the same word there. That a report was sent doesn't mean that
  the keyboard app has read it, so its range can come from the one before.

Any other call, key, tap or tab change drops the range, and so do 200 ms. The word is compared once more when it is replaced,
after all waiting edits. If anything differs, nothing is replaced and the input restarts, as before. The replacement is an Undo step
of its own.

- Gboard's own undo (issue 783, `setSelection(247, 249)`, then `commitText("")`) can end at the caret too. An empty text replaces
  nothing: the input restarts and the text stays as it is.
- Inside a word nothing is replaced: with `aekk|dow` the range isn't a whole word.
- Directly before a space nothing is replaced either: Gboard names the word and the space after it (`setSelection(237, 242)` with
  the caret at 241), so the range doesn't end at the caret.
- Shortcuts that go to Ideate before the keyboard app are deviation D111 in `docs/deviations.md`.

## 14. Android: words from the keyboard are no paste (2026-12-25 03:49 IST, issue 808)

Until now everything longer than one character went through the backend's paste ("Pasting from the Android soft keyboard"). A swiped word or a picked suggestion comes that way too, so it was written into `ClipboardModel.content` first and replaced what the user had copied there; the backend could also reformat it or add imports.

IntelliJ types what an input method commits, character by character (`EditorImpl.replaceInputMethodText`). Ideate now:

| The keyboard hands over | Example | Ideate |
|---|---|---|
| letters, digits, `_` and spaces | `hello` | types each character (`RdTypeKeyRequest`); completion opens as after typing |
| other text of one line | `foo(`, an emoji | one `RdApplyPatchRequest` in the typing's undo group (`EditSession.insert`): typed, `(` would get a second bracket |
| text with a line break | a clip from the clipboard bar | the backend's paste, as before |

- Undo takes a word back together with the typing around it, as in IntelliJ.
- A suggestion that corrects the word before the caret (`helo`, then `hello ` with the keyboard's space) is one Backspace per letter that differs, then typed letters. Letters and spaces never meet the bracket and quote rules, so what stands behind the caret stays.
- A clip of one line from the clipboard bar can't be told from a suggestion, so it is inserted as it is, without the backend's paste processing (imports). Ctrl+V and the keyboard's Paste button still paste.
- The terminal and dialogs keep their own way; neither used the backend's clipboard.

## Addendum 2026-12-27 09:12 IST: letters that wait are shown together (issue 927)

Each letter is still its own edit: it changes the document and goes to the backend at once, in order,
with its own version and Undo. Only the state the editor draws is made once for all the letters that
wait. The first letter puts "show" at the end of the protocol thread's queue; letters that are in
the queue before it are in the same state. One letter alone is shown as fast as before, and no fixed
time is waited. While letters keep coming, a state is still made after each one before is done.

- Everything else on that thread (a click, a closed tab) first shows what waits.
- An edit or an answer of the backend takes back the letters it doesn't have yet and makes them again.
  That gives one state too, with the backend's edit and all letters, never one without them.
- Breakpoints, the paused program's line and a diff's changes move in the same state as the text.

Example, on a tablet with a Java file of 20,002 lines and about 80,000 highlights, 36 letters 80 ms
apart: before, 15 to 20 s from the last key to the last letter shown, now 2.5 to 4 s. One state of
that file still takes 0.3 to 0.6 s, sometimes more, and moving its highlights 0.07 to 0.08 s for each
letter.

## Addendum (2026-12-27, 16:34 IST): what is typed over the usages popup (issue 931)

The usages popup leaves the editor the focus, so every key still reaches the editor. Until now a letter
or the soft keyboard's Enter over the open list was written into the code. In IntelliJ the popup's table
has the focus and a speed search (`ShowUsagesTable.MySpeedSearch`).

- `UsagesKeys` (ui/ListKeys.kt) stands in front of the editor's keys and of the keyboard's text while
  the list is open. A typed letter goes to `TreeSpeedSearch`: the next row with the text is selected, all
  rows stay, the found part is highlighted. Backspace, Up, Down and Escape belong to the search first;
  Enter opens the usage. A key the list has no use for is dropped, never typed.
- Android: the same view gets another `EditorTextTarget` when the list opens and closes.
  `EditorTextInputElement` compares the target itself (an element that is always equal never gets
  `update()`), and the input starts anew, so that a word begun in the code isn't changed from the list.
- Android: Compose's `Popup` without the focus takes a tap on the soft keyboard for a press outside
  (`ACTION_OUTSIDE`) and closes. Android gives a press in another app's window no place, (0, 0);
  `KeyboardIsNotOutside` ignores only those. A tap on the code closes the list as before.

Checked on an emulator (Android 14, Gboard 12.4.05): `re` goes to `return name`, Backspace clears the
search, Enter opens the usage, the file stays as it was. Shortcuts such as Ctrl+V still go to the editor
while the list is open; in IntelliJ they don't.

## Addendum 2026-12-27 18:42 IST: an answer like the guess with more caret steps (issue 944)

The backend's paste and Delete Line can put the caret once more where it already is. Text and carets are then as we guessed,
but the backend's caret count is one higher. Example: caret version 77 there, 76 here.

We took the answer's versions only when nothing later was pending, and after an action our own marker always is. So we stayed
one behind. Letters were still taken (they aren't checked against the versions), but every caret move was refused twice and
undone: arrow keys, clicks and selections. The next letter landed at the old place. It came right only with an answer unlike
the guess, such as Undo or an Enter that indents.

| Action | Caret steps the backend counted more |
|---|---|
| Paste, Delete Line | 1, not every time |
| letter, Backspace, Delete, Delete to Word Start, Duplicate Line, caret move | 0 |

**Now** such an answer goes through the rebase of section 12: it is applied, and the pending requests run again on its versions.
JetBrains Client does the same without touching the text ([`edit-protocol-client.md`](edit-protocol-client.md) 4.1, "Equivalent").
Ours tells the view the pending edits as undone and made again, in one report. The longest frame after a paste with typing in
a text of 30,000 lines was 48 to 97 ms, before 34 to 69 ms (phone emulator, three runs each).

Not measured: which condition makes the backend take the extra step.

## Addendum 2026-12-27 22:29 IST: Android, a key that overtakes a letter (issue 956)

`abcdef`, Left, Left, `X` with a hardware keyboard gave `abcdXfe`. The keyboard app gets every key first (section 13). It
hands a letter over as text, in a call of its own; an arrow or Enter comes back as a key. On a busy device the key came back
before the letter. A shortcut doesn't go to the keyboard app at all, so it overtook letters too: Duplicate Line copied the
line without its last letters.

Tablet emulator (Android 16), 60 ms between keys, each run with a newly connected keyboard. "Busy": six endless loops beside
the app, the same for both.

| Wrong runs | plain `EditText` | Ideate before |
|---|---|---|
| quiet | 0 of 60 | 0 of 60 |
| busy, after a paste | 0 of 60 | 13 of 60 |
| busy, without a paste | not run | 4 of 30 |
| busy, letters then Ctrl+D | not run | 5 of 30 |

The missing letter was partly in our own queue already, partly still with the keyboard app, up to 0.4 s after it was pressed.

**Now** (`KeyOrder.kt`) such a key waits until the letters pressed before it are in the text. Without a letter on its way
nothing waits.
- A letter counts as in when its text comes, when a later letter's text comes, when a word is composed, or when it comes back
  as a key. A letter the keyboard app keeps for good costs one wait of at most 0.5 s.
- Keys behind a waiting key wait too, and run in their order.
- A tap runs what waits first. When the focus goes elsewhere, a waiting arrow or Enter is dropped, a shortcut still runs.
- After a waiting shortcut the next key keeps the distance it was pressed at, so Down after Ctrl+F reaches the field it opens.

The desktop app gets letters and arrows as keys in one queue, so nothing overtakes there (read in the code, not tried).

With this, on the same busy emulator: 0 of 210 runs wrong (60 with a paste, 60 without, 30 each with Ctrl+D, with a paste
between letters and with Enter). A key waited in 27 of them, 19 ms in the middle and 194 ms at most; the limit was never reached.

Test: `KeyOrderTest`.

## Addendum 2026-12-28 01:32 IST: Android, letters on their way when the input starts over (issue 918)

When the keyboard app names a place that can't be right, Ideate writes nothing more from that connection and `restartInput`
gives the keyboard a new one (section 13). Letters pressed just before were still on their way to the old connection and got
lost: 4 letters in one logged run on a tablet.

**Now** the old connection still writes a text that is exactly the letters pressed first of those that haven't come yet
(`KeyOrder.isNext`). They go to the caret, as any typed letter does. Everything else it sends is for the keyboard's old copy
of the text and stays refused. After a tap, a change of focus or 1 s, or once the new connection is there, no letter counts as
on its way, so none of them is written later or into another field. A Backspace in that time takes such a letter back.

Only a hardware keyboard's letters are known like that. A letter of the soft keyboard is refused as before.

Test: `KeyboardCaretTest`.

## Addendum 2026-12-28 06:07 IST: Android, a suggestion for a part of a word (issue 912)

Gboard puts a suggestion in with one call, `InputConnection.replaceText(start, end, text)`. It names only the part that differs,
also behind the caret, and the space after the word. Compose doesn't pass that call on, so Android makes five calls out of it:
`beginBatchEdit`, `finishComposingText`, `setSelection`, `commitText`, `endBatchEdit`. In a plain `EditText` on a tablet, the suggestion
`winter` for `wintr` (for the word in the last row: `wouldn't`), `|` is the caret:

| Before | Gboard names | After |
|---|---|---|
| `wintr\| orange` | 11 to 13: `"er "` | `winter \|orange` |
| `win\|tr orange` | 10 to 13: `"ter "` | `winter \|orange` |
| `wintr\|, orange` | 11 to 12: `"er"` | `winter\|, orange` |
| `wintr\|` at a line's end | 11 to 12: `"er "` | `winter \|` |
| `wol\|dn't orange` | 9 to 15: `"uldn't "` | `wouldn't \|orange` |
| `\|wintr orange` | nothing, only `commitText("winter ")` | `winter \|wintr orange` |

**Until now** a range had to be one whole word that ends at the caret, so nothing happened in the first two rows.

**Now** a range named inside a batch is looked at together with its text (`KeyboardText.namedPart`). It is replaced if all of this is
true, else nothing is written and the input starts over:

- It starts in the word at the caret, not behind the caret, and ends where that word ends. An apostrophe between two letters is
  in the word.
- If the new text ends with a space and one follows the word, the range takes that space. A plain field would have two spaces when
  it doesn't; here it is refused on purpose, because such a range can be from an older text.
- Text and caret are those of the last report, and every report of the last second with the caret at this place had the same
  letters there.

`EditSession.replaceWord` compares the range and one character on each side again when the edit runs, also when it runs again on
a newer text. It is one Undo step. A range without a text in the same batch goes the way it went before (section 13).

In a file outside the project the edit goes out as a finished patch, so the backend's question comes after it: that belongs to
the general gate, issue 982.

Tests: `KeyboardCaretTest`, `EditRetryTest`, `TypingAtSeveralCaretsTest`.

## Addendum 2026-12-28 06:52 IST: Android, a letter still on its way when another tab opens (issue 918)

All tabs of an editor window are drawn by one view. It kept its connection to the keyboard app when the tab changed, so a letter
pressed for `First.java` that came after `Second.java` was shown went into `Second.java`. Two `EditText` fields have a connection each,
and what comes for the first one after the focus left is dropped.

**Now** the text target names its file (`EditorTextTarget.file`). When that changes, the view does what it does when the focus goes
elsewhere: letters pressed before count as gone, waiting arrows and Enter are dropped, a waiting shortcut still runs, and the keyboard
gets a new connection. The sides of a diff and the terminals have a view each, so nothing changes there.

**Intended:** in the moment between the click on a tab and the first frame with the new file, a letter goes to the newly chosen tab.
IntelliJ handles the click first too, and gives the new editor the letter.

Test: `KeyboardOverTabsTest`.

### Addendum (2026-12-29, 00:59 IST): the clipboard before other actions (issue 1060)

`ClientSession` sends the system clipboard before it runs one of `ActionMenus.PASTE_ACTIONS`, the same eight ids as
`FrontendCopyPasteUtil.PASTE_ACTIONS_IDS`: besides the pastes `CompareClipboardWithSelection`, `ChangesView.ApplyPatchFromClipboard`,
`Unscramble` (Analyze Stack Trace or Thread Dump) and `XDebugger.CompareValueWithClipboard`. The clipboard is read only when one of them
runs, and its text isn't logged. Text that is already in `content` isn't sent again. Compare with Clipboard is no longer greyed.

Tested with a made-up clipboard only (`ClipboardActionsTest`); the actions were not run live, so as not to read the user's clipboard.

### Addendum (2026-12-29, 02:39 IST): Undo right after a Save that strips spaces (issue 1074)

Not changed: JetBrains Client 263.7307.200 does the same with the same backend and project.

The case: a line with only spaces, then `xy` typed at the end of the line above it, Save (the spaces are stripped), Undo.

| | Ideate | JetBrains Client |
|---|---|---|
| First Undo after the Save | only takes back the stripping, `xy` stays | the same |
| Second Undo without a Save between | removes `xy` | the same |
| Undo + Save, three or four times | `xy` stays every time | the same |

So no text is lost, and Undo goes on as soon as it is pressed twice without a Save between. It looks stuck only with a Save after every single Undo. Whether the editor has the focus makes no difference in Ideate; JetBrains Client was measured with its window in the background.
