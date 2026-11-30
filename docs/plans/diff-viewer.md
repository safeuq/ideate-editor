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

## Addendum (2026-12-01, 05:50 IST): the ranges come from the backend; what carries the diff

fable decided: build it as JetBrains Client, side by side and read-only in every layout, in steps.
Only the phone layout (A, B or C above) waits for the user. The inferred link is now closed
from bytecode (`intellij.platform.vcs.frontend.split.jar` and
`intellij.platform.vcs.protocol.split.generated.jar` in plugins/platform-vcs-plugin):

- **What the tab's editor is:** `com.jetbrains.rd.ide.model.diffViewer.DiffRequestChainEditorModel`
  (extends `FileEditorModel`). Its fields:
  - `viewer: IOptProperty<DiffViewerModel>`;
  - `hasPrev`, `hasNext`, `index`;
  - the calls `goPrev` and `goNext`.

  The client's `DiffViewerFrontendFileEditorModelHandler` accepts it and builds the editor.
- **The viewer:** `TwoSideDiffViewerModel(content1, content2)` with `settings: TextDiffSettings` and
  `state: TwoSideState(side, caretOffset)`. Each content is `DiffViewerContentModel(editorId:
  TextControlId, title: String)`. So the two `kind Diff` text controls are paired with the tab by
  `content1.editorId` / `content2.editorId`; no guessing by order. `OneSideDiffViewerModel` and
  `ErrorDiffViewerModel` are the other viewers.
- **Where the ranges come from:** the backend sends them as markup on each side's editor:
  `DiffMarkHighlighterModel` highlighters with a `DiffMarkerType` and
  `DiffPaintMode`, read by `FrontendDiffMarkModelSupport` → `DiffMarkModelHandler` (an
  `IProtocolHighlighterModelHandler`) into `DiffLineModel(type, editorMode, gutterMode, isEmptyRange,
  isEOF)` and `DiffInnerModel(type)` for inner word changes. `FrontendTwoSideDiffViewer` pairs them
  into `ChangedBlock(highlighter1, highlighter2, …)` for the divider. The client computes nothing,
  so step 3 of the first outline (ComparisonManager in Ideate) is dropped.
- **Why the model "never came":** Ideate bundles only `intellij.rd.ide.model.generated.jar`. The
  diff types and their serializers live in `intellij.platform.vcs.protocol.split.generated.jar`
  (the `DiffViewersModel` extension's serializers owner). Without them Ideate can't read the
  composite's editor list. That's inferred: no serializer error showed in the run's log; step 1
  confirms it.

### Steps (each pushed and sent to fable)

1. **Bundle and register.**
   - Add `intellij.platform.vcs.protocol.split.generated.jar` to the protocol jars in build.gradle.kts
     (its size is checked in the step; Android too).
   - Register its serializers as the other extensions' are.
   - A composite whose editor is a `DiffRequestChainEditorModel` opens a diff tab titled by
     `tabPresentation`. It has two plain read-only panes, `content1` and `content2`, with their
     titles above them, each fed by the edit session of the text control whose id matches.
   - Those two text controls never touch an EditorTab (row 89's rule).
2. **Colours.** The `DiffMarkHighlighterModel` highlighters → line backgrounds and inner-word fills in
   IntelliJ's diff colours (`DIFF_MODIFIED`, `DIFF_INSERTED`, `DIFF_DELETED`, `DIFF_CONFLICT`, and
   the `…_IGNORED` ones, from the editor scheme), per `DiffPaintMode`.
3. **Divider and scrolling.** The curved divider between the panes from the paired blocks, and
   synced scrolling as IntelliJ's `SyncScrollSupport.TwosideSyncScrollSupport`. Then prev/next
   change and `goPrev`/`goNext` for the chain.

## Addendum (2026-12-01, 04:40 IST): the diff tab is a DiffBeFileEditorModel, seen live

This corrects the addendum headed 05:50 (written 03:26). Once the vcs protocol jar was bundled and `solution.diffViewersModel`
touched, Show Diff's deferred composite got its model:

```
Composite RdFileEditorCompositeId(fileId = RdFileIdInMem("8f4ab86c-…"), index = 2) model: editors [DiffBeFileEditorModel]
```

So the missing model was the serializers, as inferred. But the editor is
`diffViewer.DiffBeFileEditorModel`: a `BeFileEditorModel` with `content: BeControl` and
`tabTitle: IProperty<String>`. It is not `DiffRequestChainEditorModel`, which wasn't seen and
stays unused until it is. `content` is a BeControl tree made of the vcs protocol's diff controls
(`com.jetbrains.rd.ide.model`):

| Control | Fields | Role |
|---|---|---|
| `BeDiffContentPanel` | `title`, `content`, `topBreadcrumbs`, `bottomBreadcrumbs` (BeControls) | one side's frame |
| `BeDiffSplitter` | `firstPanel`, `secondPanel` | the two sides |
| `BeDiffFilePathLabel` | `displayedPath`, `fullPath` | a side's title |
| `BeSideBySideDiffViewer` | `content`; `editorId1` with `group1`, and `editorId2` with `group2`; `metadata`; `mapping: IProperty<SideBySideDiffMapping>`; `synchronizedScrolling`; `activeSide`; `foldingSettings` | the two-pane viewer |
| `BeOneSideDiffViewer` | `content`, `editorId`, `group`, `side: DiffSide` (LEFT or RIGHT) | an added or removed file |
| `BeUnifiedDiffViewer` | `content`, `editorId`, `rightDocumentId`, `state` | Unified mode |

- **The ranges:** they come whole in `SideBySideDiffMapping(revision, leftDocumentVersion,
  rightDocumentVersion, changes: List<DiffRange>, leftLineCount, rightLineCount)`. This comes on
  top of the `DiffMarkHighlighterModel` markup, and step 2 can draw from `mapping.changes`.
- **Pairing:** a side's text control is the `kind Diff` control whose id equals `editorId1` /
  `editorId2`.
- **Step 1, corrected:**
  - Open the diff tab from a composite whose editor is a `DiffBeFileEditorModel`, titled by its `tabTitle`.
  - Walk `content` for the viewer (`BeSideBySideDiffViewer`, or `BeOneSideDiffViewer` with one pane).
  - Title each pane from the `BeDiffFilePathLabel` in its `BeDiffContentPanel.title`, if there is one.

Correction (2026-12-01, 04:41 IST): the first section's "Written 05:20 IST" and the addendum headed "05:50 IST" were not taken from the clock. They were written at 03:23 and 03:26 IST (commits f3a5fb3 and bb91a8c).

## Addendum (2026-12-01, 05:09 IST): step 1 built and checked live

Step 1 works on vcs-demo for Show Diff from the Git log, Compare with Same Repository Version on an
open file and on a closed file (then opening it), closing the diff tab, and the commit box. Three
things the live runs needed beyond the 04:40 addendum:

- **`solution.vcsModel` is touched too.** `VcsModel` registers the serializers of the diff
  BeControls. Without it the viewer arrived as `BeControl_Unknown` at the end of
  `[BeDynamicControlContainer, BeContextActionBehavior, BeGrid, BeneluxView, BeGrid,
  BeDynamicControlContainer, BeGrid, BeContextActionBehavior, BeControl_Unknown]`.
- **The viewer can come later.** It sits in a `BeDynamicControlContainer` whose `content` is set
  after the composite arrives. `ClientSession.openDiff` watches every such container and reads
  the tree again (`DiffViewerTree.read`) when its content comes.
- **An in-memory side can miss its text.** In Compare with Same Repository Version the left side's
  full text came before Ideate kept it (0 early patches). `claimDiffControl` then asks the backend
  for that one editor's state (`getEditorStates`), the same request the "editor tab after a diff"
  path makes; both now call `takeStateIfMissed`.

A side whose file has an open tab shows that tab's text (`DiffSide.filePath`) instead of getting a
second edit session. No `BeDiffFilePathLabel` was found under the panels' titles in these runs, so
the panes have no title row for now. The Unified viewer shows the notice "Unified diff isn't
supported in Ideate yet" (pending row).
