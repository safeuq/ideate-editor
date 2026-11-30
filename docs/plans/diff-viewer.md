# Diff viewer (pending row 69): findings, and the question that parks it

Written 2026-12-01, 05:20 IST, by ui. This is research only, so no code yet.

## What the backend sends on Show Diff (live, vcs-demo, backend 263.7307.200)

Run (a), Git log → a commit's changed file → Show Diff:

```
Running d@:378:ChangesBrowserBase$MyShowDiffAction:…
deferred composite RdFileEditorCompositeId(fileId = RdFileIdInMem("790cce4f-…"), index = 2)
  isInitializationRequired = true, openRequest(selectAsCurrent = true, requestFocus = true)
  model: never set
Text control RdDocumentIdWithFileId(RdFileIdInMem("22b83abb-…")) kind Diff, kernelEditorId "ipba0onca3gepgpb8qi3", tabIndex 1
Text control RdDocumentIdWithFileId(RdFileIdInMem("ba7db471-…")) kind Diff, kernelEditorId "f6050mkn2rd2r8idel0a"
```

- **The composite's file:** VFS `findFile` on it gives
  `RdFileProperties(name = Diff, path = /Diff, protocol = mock, fileType = DIFF)`.
- **The model:** `DeferredCompositeModel.model` never gets a value. A text file comes with
  `isInitializationRequired = false` and its model at once. There's no `BeFileEditorModel`, no
  BeControl tree, no Lux panel, and nothing in `fileEditorsModel.composites`.
- **The two sides:** the backend sends them as two text controls with `TextControlLocation.Diff`,
  each with its own document (left: the old revision, in memory; right: the other side).
- Ideate drops both today, because they have no tab ("Untabbed text control"). With today's main no tab opens at
  all; the `document-…` tab of the first report came from an older build.
- **Run (c), Project → Git → Compare with Same Repository Version:** the same, but the right side
  is the real Main.java (`RdFileIdNew 642`) with `kind Diff`. Ideate then closed its Main.java tab
  (a separate bug, pending row 89).
- **Commit window double click:** nothing reaches the backend (row 81).

## What JetBrains Client does (bytecode, frontend and backend split jars)

- **Client side:** `FrontendFileEditorHost$MyProtocolListener` sees `isInitializationRequired`, calls
  `ThinClientVirtualFileManager.ensureFilePropertiesLoaded(fileId)`, then
  `FrontendFileEditorHost.openCompositeDeferred(…)`. That calls the client's own
  `FileEditorManagerImpl.openFile(diffFile, …, FileEditorOpenOptions(hint =
  FrontendPreloadedEditorCompositeHint))`. The hint waits on `model` with `adviseOnce` only to bind
  it if it ever comes.
- **Backend side:** `BackendFileEditorHost.bindFrontendOwnedMockedBackendEditor(compositeId,
  editorWithProvider)` gives the backend's editor an id and marks it as owned by the frontend.
- **So the diff editor is the client's own:** JetBrains Client opens the mock `Diff` file in its
  own FileEditorManager, and its diff viewer (`intellij.platform.diff.impl`: `FrontendDiffViewer`
  `TwoSide`, `OneSide`, `Unified`, `FrontendDiffRequest`) draws the two `Diff` text controls side by
  side. It works out the changed ranges locally with `intellij.platform.util.diff`
  (`ComparisonManager`, `LineFragmentSplitter`). The backend sends no diff ranges.
  [inferred from the classes and the traffic; the call chain from `openFile` to `FrontendDiffViewer`
  is not traced yet]

## What Ideate would build

1. **A tab:** a deferred composite whose file is the mock `Diff` file (`fileType DIFF`) opens a
   diff tab, named by the composite's `tabPresentation` if it comes, else "Diff".
2. **The two sides:** the two `kind Diff` text controls that follow, paired with the tab in the
   order they arrive (to be confirmed: what links a text control to its diff composite, perhaps the
   document's file descriptor or the time). Each becomes an edit session without a tab, like the
   commit message box (row 83).
3. **Changed ranges, computed in Ideate:** `ComparisonManagerImpl.compareLines(left, right,
   ComparisonPolicy.DEFAULT, indicator)` from `intellij.platform.util.diff.jar`. That's a pure
   library; check it runs in the sliced util jars on Android (row 74 step 1's slicing).
4. **Drawing:** two `EditorView`s with IntelliJ's diff colours (`DIFF_MODIFIED`, `DIFF_INSERTED`,
   `DIFF_DELETED` from the editor scheme), the divider with its curves between them, and the
   change-arrow gutter. Editing the right side if it's the local file is phase 2.

## The open question (why the row is parked)

How should the diff look on a phone held upright (411 dp wide)? JetBrains Client defaults to side
by side, and it also has a Unified viewer (one column, old lines above new).

| Layout | WIDE (desktop, tablet) | PORTRAIT (phone upright) | COMPACT (phone sideways) |
|---|---|---|---|
| A: as JetBrains Client everywhere | side by side | side by side, about 200 dp a side | side by side |
| B: by width (my suggestion) | side by side | Unified | side by side |
| C: Unified everywhere on phones | side by side | Unified | Unified |

A switch in the diff tab's toolbar (IntelliJ's "Side-by-side viewer / Unified viewer") would let the
user change it in any case, and the choice would be remembered as IntelliJ's `DiffSettings`.

Also open: is a first version that is read only (no applying changes with the arrows, no editing)
acceptable?
