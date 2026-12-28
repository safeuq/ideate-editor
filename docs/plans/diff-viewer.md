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

## Addendum (2026-12-01, 05:13 IST): step 2, the change colours

**Where the ranges come from.** The backend sends them as highlighters in each side's document
markup, through the same `highlightersAdded` path as syntax colours
(`BeDiffMarkHighlighterModelCreator`, in `intellij.platform.vcs.backend.split.jar`). JetBrains
Client's `DiffMarkModelHandler` turns them back into IntelliJ highlighters and paints them as
`DiffDrawUtil` does. The classes are all in the vcs protocol jar, which step 1 already bundled:

| Model | Extra fields | What IntelliJ draws |
|---|---|---|
| `DiffSideBySideChangeMarkHighlighterModel` | `changeId`, `type`, `isExcluded`, `isSkipped`, `isEmptyRange`, `isEOF` | one changed block on one side: the background of whole lines (`HighlighterTargetArea.LINES_IN_RANGE`), or a 1 px line when the block is empty on this side |
| `DiffInnerMarkHighlighterModel` | `type` | a changed word inside a block: the background of that exact text range |
| `DiffLineMarkHighlighterModel` | `type`, `editorMode`, `gutterMode`, `isEmptyRange`, `isEOF` | the same as a block, for other viewers; not seen in side by side, left for later |
| `DiffUnifiedChangeMarkHighlighterModel` | `changeId`, `isEmptyRange`, `isEOF` | Unified viewer only (row 96) |

`type` is a `DiffMarkerType`: `INSERTED`, `DELETED` or `MODIFIED`.

**Colours (`DiffDrawUtil.LineHighlighterBuilder.done`, `TextDiffTypeFactory.TextDiffTypeImpl`).**
The key is `DIFF_INSERTED`, `DIFF_DELETED` or `DIFF_MODIFIED` for the three types.

- **Full colour:** the key's background (`getColor`), read from the scheme the backend sent,
  e.g. `scheme.style(listOf(listOf("DIFF_MODIFIED"))).background`.
- **Ignored colour:** the key's foreground if the scheme sets one, else the full colour mixed with
  the editor background, 40 % colour and 60 % background (`ColorUtil.mix(fg, bg, 0.6)`).
- **A block uses the ignored colour when the change has inner marks.** This is `DiffDrawUtil` line
  317: `ignored = innerFragments != null`. A block without inner marks uses the full colour. The
  model carries no flag for this, so Ideate decides it from whether any inner mark lies inside the
  block's range (best guess; JetBrains Client's painter has the inner fragments at hand).
- **Inner marks** use the full colour on their text.
- **An empty block** (`isEmptyRange`, e.g. the left side of an insertion) has no background: a 1 dp
  line in the full colour at the bottom of the line before it, or at the top of line 0.
- `isExcluded` and `isSkipped` (partial commits) are drawn like other blocks for now.
- Scrollbar marks, gutter marks and the divider between the panes wait for step 3.

**Pane titles (fable, 05:10).** Show Diff from the Git log shows the revision and the path above
each side in JetBrains Client. Step 1 found no `BeDiffFilePathLabel` there. Step 2 logs the control
classes (and any text) under each `BeDiffContentPanel.title`, and draws that text.

**Read-only panes stay read-only (fable, 05:10).** A diff side has an entry in `embeddedKeys`, the
same map the commit box uses. A pane is a `ConsoleEditor`, which never calls
`ClientSession.focusEmbedded`, so a tap in it cannot route the editor's keys to the side. Whether a
side may become editable later is its own decision, not part of this row.

## Addendum (2026-12-01, 05:35 IST): step 2 built and checked live

- **The marks need a markup model and a visible control.** Step 1 gave a diff text control no
  markup, so 0 marks came. Setting `MarkupTextControlExtension.markup` was not enough on its own:
  marks came only once the control was also reported visible (`visibleChangedFromFrontend(true)`
  and a whole-document `visibleRange`), as for a file editor. Focus is not reported: the pane is
  read-only. Then each side got its marks (3 for Show Diff on Main.java).
- **Kept apart from the file's tab.** A side's markup is kept under the source `diff:<side key>`.
  The file's own tab leaves all `diff:` highlights out. A side over an open file tab draws the tab's
  highlights plus only its own marks (`SessionState.diffMarks`); a side without a tab draws
  everything from its own markup (`DiffMarks.ofSide`).
- **Pane titles** sit under a `BeStyleControl` in `BeDiffContentPanel.title`. Compare with Same
  Repository Version gives a `BeRichText` with the revision (`ef9ae2723facf4ee…`) and "Local".
  Show Diff from the Git log gives `[BeStyleControl, BeGrid, BeRichText, BeHtmlViewer]` with an
  empty `BeRichText`; its text is most likely in the `BeHtmlViewer`, not read yet (step 3).
- **Not seen live:** the 1 dp line of an empty block (the test change only modified a line). It is
  covered by `DiffMarksTest` and the code in `EditorView.bucketByLine`.

## Addendum (2026-12-01, 05:38 IST): step 3, line numbers, divider, synced scrolling, titles

fable's review of step 2 (b-compare shot) asks for line numbers on both sides, the divider shapes,
scrolling checked sideways and together, and the tab titles. Previous/next change moves to a step 4
with the diff toolbar (`goPrev`/`goNext` and the backend's toolbar actions).

- **Line numbers.** Each side is a read-only editor with IntelliJ's gutter and line numbers, not
  a console editor (which has no gutter). Ideate gets a new `EditorKind.DIFF_SIDE`: the main
  editor's gutter and line numbers, no typing, the caret and selection held locally as in
  `ConsoleEditor`.
- **Divider.** IntelliJ's `DiffSplitter` divider is `diff.divider.width` = 24 px wide
  (registry.properties). `DiffDividerDrawUtil` fills one shape per changed range in the type's full
  colour (`DefaultPainter.getFillColor` = `getColor`, no border). Each shape is
  `DiffDrawUtil.drawCurveTrapezium`: the area between two cubic curves, from the left side's top
  and bottom y of the range to the right side's, with control points at 30 % and 70 % of the width
  (`CTRL_PROXIMITY_X = 0.3`), plus a 1 px curve through the middle so a steep shape never
  vanishes. The ranges are `BeSideBySideDiffViewer.mapping` → `SideBySideDiffMapping.changes`, a
  list of `DiffRange(start1, end1, start2, end2)` in lines (left, then right; end exclusive). A
  range's type is `INSERTED` when start1 == end1, `DELETED` when start2 == end2, else `MODIFIED`.
  For example `DiffRange(4, 5, 4, 5)` is a modified line 5, and `DiffRange(7, 7, 7, 9)` two lines
  inserted after line 7.
- **Synced scrolling** (`SyncScrollSupport.TwosideSyncScrollSupport.syncVerticalScroll`). The side
  the user scrolls leads. Its line at one third of the view's height is moved to the other side
  with `BaseSyncScrollable.transferLine`, and the other side scrolls so that line sits at the same
  height:

  ```
  transferLine(line, range):
    line == start1 → start2;  line == end1 → end2
    line > end1    → line - end1 + end2
    else           → min(start2 + (line - start1), end2)
  ```

  The range used is the change at or before the line, or an identity range when there is none.
- **Sideways scrolling.** Each side scrolls sideways on its own and is clipped at its edge.
- **Titles.** Show Diff from the Git log has its pane titles in a `BeHtmlViewer`
  (`com.jetbrains.ide.model.uiautomation`, `text: IProperty<String>`, HTML). Its text with the tags
  removed is the title. The tab's title follows `DiffBeFileEditorModel.tabTitle`, then
  `tabPresentation`, each time either changes. The step 3 run logs both values so the Compare tab's
  title can be checked against JetBrains Client.

## Addendum (2026-12-01, 05:57 IST): step 3 built and checked live

- **Done:**
  - line numbers on both sides (`EditorKind.DIFF_SIDE`, read-only);
  - the divider shapes from `DiffTab.changes` (`DiffGeometry.curveTrapezium`), for example an
    insertion of 40 lines drawn as a wedge from the left's line 3/4 boundary to right lines 4–43;
  - synced vertical scrolling (`SyncScroll`; the side last touched leads);
  - each side clipped at its own edge;
  - the Git log diff's right title from `BeHtmlViewer` ("ef9ae272").
- **Titles seen:**

  | Tab | tabTitle | tabPresentation.title | Left pane | Right pane |
  |---|---|---|---|---|
  | Show Diff from the Commit window | "Diff" | null | none | "Current version" |
  | Show Diff from the Git log | "Repository Diff" | null, then "Repository Diff" | none | "ef9ae272" |

  The left titles' controls are `[BeStyleControl, BeGrid, BeRichText, BeGrid,
  BeGridBagLayoutPanel]`. Their text is most likely under the `BeGridBagLayoutPanel`, which the
  walk doesn't enter yet.
- **Not checked live:**
  - sideways scrolling inside one pane needs real input (Shift+wheel or a trackpad);
  - the left side as a follower (its 8 lines fit in the view).
- **Open, for the next step:**
  - the left titles;
  - the Git log diff showed the divider's shape on line 5 but no line colours in the panes (marks
    not sent, or late; not looked into);
  - previous/next change with the diff toolbar.

## Addendum (2026-12-01, 06:18 IST): step 4, colours of an in-memory side, left titles, toolbar

- **Why the Git log diff had no colours.** It was not a document shared between sides: every side
  of every diff got its own in-memory document, in both tab orders.
  - **The order:** a side's markup (marks and syntax colours) arrived before its edit session; for
    example, marks at 06:13:20.121 and the session at .155.
  - **The replay:** `createEditSession` then replayed the early patches, starting with the full
    text inserted at offset 0.
  - **The shift:** each replayed patch ran `shiftHighlights`, which moved every stored highlight
    forward by the text's length.
  - **The drop:** `publishDocument` then dropped them all as out of range. The log showed 25
    highlights stored between 117 and 247 in a 117-character text.
  - **The fix:** no shifting while early patches replay. They built the text those highlights
    already refer to.
  - **Checked live:** the Git log diff alone; Git log then Compare; Compare then Git log; and the
    Commit window's Show Diff after a restart. A file tab opened after a diff goes through the same
    path.
- **Left titles.** `BeGridBagLayoutPanel.items[].content` holds a `BeHtmlViewer` (the revision,
  e.g. "2ecff640") and a `BeDiffFilePathLabel` ("src/demo/Main.java"). The pane shows
  "2ecff640  src/demo/…", cut at its width.
- **Toolbar (logging only, nothing sent).** The diff tab's BeControl tree holds no toolbar and no
  action ids. Outside the panes and titles there are only `BeDynamicControlContainer`,
  `BeContextActionBehavior` (empty `Actions`), `BeGrid`, `BeSpacer`, `BeStyleControl` and one
  `BeneluxView` (Lux id 4). The previous/next buttons are most likely in that Lux panel, which the
  backend draws; that is to check before planning the toolbar.
- **Checked:**
  - Sideways scrolling in one pane works: a horizontal scroll moved only that side, clipped at its
    edge, with its gutter fixed.
  - The left side as follower can't be set up with this project: the left is always the 8-line
    HEAD revision. It needs a commit with a long file.

## Addendum (2026-12-01, 06:20 IST): the replay finding is wider than diffs; the diff toolbar

- **Not only diffs (fable).** The 3aacb28 fix is in `ClientSession.createEditSession`, which every
  edit session goes through. Any file tab whose markup arrived before its edit session lost its
  first highlights the same way: the replayed full-text insert moved them past the end of the
  text. This may explain earlier sightings of a file with no highlighting until the first key was
  typed.
- **The toolbar, step 5.** The diff tab's tree holds one `BeneluxView` (Lux id 4) and no
  `BeIdeToolbar`. Tool windows already draw a `BeneluxView` through `LuxPanelHost`
  (`BackendToolWindowViews.find`, `is BeneluxView`). So the plan is to draw the diff tab's
  `BeneluxView` the same way, above the panes. If it is the backend-drawn diff toolbar
  (`DiffRequestProcessor`'s toolbar: previous/next difference, the viewer settings, …), every
  button then works through the existing Lux input path, with no code per button. First check what
  panel 4 holds: its `layoutSource`, preferred size and first drawing.

## Addendum (2026-12-01, 06:31 IST): step 5, the diff toolbar, built and checked live

- **The panel is the diff toolbar.** The tab's one `BeneluxView` (Lux id 5 in this run; the id
  changes per run) has `layoutSource` Frontend and a preferred size of 295 × 42. Its first
  batches are 9 to 12 draw operations (fill-shape, image, one text). It holds: previous and next
  difference, edit, "1 file" with an arrow, "2 differences", side by side or one side, and the
  settings gear.
- **Built:** `ClientSession.openDiff` makes a `LuxPanelHost` for it, as tool windows do. Its
  surface is drawn with `LuxPaneView` in a 30 dp strip above the panes (`EditorIsland`), with
  `resizeDiffToolbar`, `repaintDiffToolbar` and `diffToolbarEvent` keyed by the tab's path.
- **Checked live** on a two-change diff (Commit window's Show Diff):
  - one press on next difference made the backend repaint the strip, with next greyed out and
    previous enabled;
  - the gear opened its popup (Synchronize Scrolling, Ignore, Highlighting, Appearance, Help)
    through the existing backend list popup path, and Escape closed it.
- **Open:**
  - The 8-line file can't show a scroll or caret jump on next difference. The panes draw no caret,
    so the backend's move has nothing to show yet; it needs a longer file and the caret's place
    from the backend.
  - The panel asks for 42 px but is drawn at 30 dp, which looked right. JetBrains Client's height
    for it is not checked.

## Addendum (2026-12-01, 06:40 IST): row 96, the Unified viewer

The diff toolbar (step 5) lets the user switch a diff to Unified in one click, and Ideate shows
only the notice "Unified diff isn't supported in Ideate yet". What the protocol has (vcs protocol
jar, javap):

| Model | Fields |
|---|---|
| `BeUnifiedDiffViewer` | `content`, `editorId: TextControlId` (one text control for both sides' lines), `group`, `metadata`, `rightDocumentId`, `foldingSettings`, `state: IProperty<UnifiedDiffState>` |
| `UnifiedDiffState` | `revision`, `unifiedDocumentVersion`, `masterSide: DiffSide`, `leftSegments`, `rightSegments` (lists of `DiffRange`) |
| `DiffUnifiedChangeMarkHighlighterModel` | `changeId`, `isEmptyRange`, `isEOF` (no type) |
| `DiffLineMarkHighlighterModel` | `type`, `editorMode`, `gutterMode`, `isEmptyRange`, `isEOF` |

**Plan (best guess, checked by logging in the same run):**
- **One pane.** The unified document is the `kind Diff` text control whose id is `editorId`,
  claimed through `DiffPairing` / `claimDiffControl` like a side-by-side side, and drawn with
  `DiffSideEditor` across the tab's width.
- **Colours.** `DiffLineMarkHighlighterModel` blocks are drawn as step 2 draws a side-by-side
  block: `DIFF_*` by `type`, whole lines, with `editorMode` IGNORED giving the ignored colour
  and NONE no background. Inner marks as before. `DiffUnifiedChangeMarkHighlighterModel` is
  logged; it is drawn only if it carries a `textAttributesKey`.
- **Line numbers.** IntelliJ's unified gutter shows two columns, the left and right line numbers,
  from the segments. Step 1 of this row shows the editor's own line numbers. The two columns come
  after the log shows what the segments hold.

## Addendum (2026-12-01, 06:52 IST): row 96 built and checked live

- **Built:** a `BeUnifiedDiffViewer` is now one pane (`DiffSide` keyed by its `editorId`), drawn
  across the tab with its line colours. `DiffLineMarkHighlighterModel` blocks are coloured by
  `editorMode.backgroundType`: NONE gives no background, IGNORED the ignored colour, DEFAULT the
  full colour (`DiffMarks.blockColor`). `DiffPaintMode` is a class, not an enum: `backgroundType`
  plus `borderType` (NONE, LINE, DOTTED).
- **What came** (Git log diff of "Fix the greeting", one changed line):
  - **Unified side's markup:** SyntaxHighlighterModel 27, DiffInnerMarkHighlighterModel 2,
    CustomStyleHighlighterModel 2, DiffLineMarkHighlighterModel 2, DiffUnifiedChangeMarkHighlighterModel 1.
  - **Each side-by-side side's markup:** the same kinds, plus one DiffLineMarkHighlighterModel and
    one DiffSideBySideChangeMarkHighlighterModel. The side-by-side view looked the same with both
    drawn.
  - **`DiffUnifiedChangeMarkHighlighterModel`:** no `textAttributesKey`, so it is not drawn (most
    likely gutter and actions only).
  - **`UnifiedDiffState`:** `masterSide` RIGHT. The segments map unified lines to side lines
    (`start1-end1/start2-end2`): left `0-4/0-4, 4-5/4-5, 6-9/5-8`, right `0-4/0-4, 5-6/4-5, 6-9/5-8`.
    Unified line 5 is left only and line 6 right only. That is what the two-column gutter needs.
- **Checked live:** a diff tab opened in Unified mode shows one pane, with line 5 in the deleted
  colour and line 6 in the inserted colour, plus the inner mark on ", world".
- **Open:**
  - **Switching side by side ↔ unified in an open tab leaves it blank, both ways.** The backend
    sends new `kind Diff` text controls and markup, but nothing in the tab's BeControl tree changes
    (`BeDynamicControlContainer.content`, `BeGrid.items` and `visible` were all watched). No new
    composite comes either. Reopening the tab draws the new mode. The next step is to trace how
    JetBrains Client's diff editor swaps viewers.
  - **Stray `document-NNNN` tabs** appear after closing and reopening diff tabs or switching
    viewers: a side document seems to fall back to a file tab.
  - **The two-column gutter** (left and right line numbers) from the segments.

## Addendum (2026-12-01, 06:53 IST): row 96, the viewer switch and the stray tabs

- **Lead for the blank tab after a viewer switch.** `DiffBeFileEditorModel` adds only `tabTitle`
  to `BeFileEditorModel`, and `DiffViewersModel` has no fields of its own. JetBrains Client's
  `DiffViewerFrontendFileEditorModelHandler` only advises properties. But
  `FileEditorCompositeModel` has `dynamicallyAddedEditors: IMutableViewableList<FileEditorIdAndModel>`,
  which Ideate never watches (`openDiff` reads `composite.editors` once). The next run checks
  whether a switch adds a new `DiffBeFileEditorModel` there, or removes and adds one. If so,
  `openDiff` follows the newest diff editor of the composite: its id in `diffEditorIds`, its
  content read and watched as now.
- **Stray `document-NNNN` tabs** (rows 63 and 89 came back by another path). The run logs each text
  control's kind, its document and the order things arrive in, then closes that path with a unit
  test where the logic is pure.

## Addendum (2026-12-01, 07:24 IST): row 96, results for the viewer switch and the stray tabs

- **Stray `document-NNNN` tabs: cause and fix.** A new diff side's document gets its full text
  (`RdResetDocumentChange`) before its `kind Diff` text control arrives. That happens on a viewer
  switch and on a reopened diff tab. At that point the document is neither untabbed nor embedded,
  so the reset branch of `backendPatches` published it, and `publishDocument` made a plain tab
  named `document-NNNN`. The log showed `kinds [] untabbed false`.
  - **The fix:** `publishDocument` makes a new file tab only when the document has an EditorTab
    control (`opensFileTab`, unit-tested).
  - **Normal file opens still work:** their text waits in `earlyPatches`, and
    `createEditSession` replays it once the EditorTab control exists, which publishes the tab.
  - **Checked live:** two reopens and two switches made no stray tab.
- **The blank tab after a switch: the lead was wrong.** Nothing arrives in the diff composite's
  `dynamicallyAddedEditors`, and none of its properties change. Neither do
  `fileEditorsModel.composites`, `backendDeferredComposites` or `selectionChanged`.
  - **What does arrive:** new `kind Diff` text controls (one for Unified, with an
    `RdAbstractDocumentId` document; two for side by side, with `RdFileIdInMem` documents).
  - **What stays the same:** the tab's `DiffBeFileEditorModel`. Its `content` is a plain
    `BeControl`.
  - **Next:** where the new viewer reaches the client is not known yet. The next step is to watch
    what JetBrains Client receives on a switch (rd protocol trace), not to guess.
  - Diff sides still load their text and marks after 2a8a6b0 (the file editor id change).

## Addendum (2026-12-01, 07:33 IST): what JetBrains Client receives on a viewer switch (row 96 item 1)

One traced run of the real JetBrains Client 263.7307.200, against its own backend on port 5999 with vcs-demo. It ran with its own config, system, log and plugins folders, and the rd trace was on (`protocol.SEND,protocol.RECV`). In the Git log I opened Show Diff on "Fix the greeting", Main.java, and switched side by side → Unified once at 07:30:53.

**The tab's tree.** It sits under `fileEditorsModel.backendDeferredComposites[RdFileEditorCompositeId(index=1…)].model.editors[0]`, a `DiffBeFileEditorModel` from `BackendDiffFileEditorProvider`:

```
content: BeDynamicControlContainer            (outer, unchanged on the switch)
  └ BeContextActionBehavior
      └ BeGrid  items:
          [0] BeneluxView luxId 2              (toolbar, unchanged)
          [1] BeGrid items:
                [0] BeDynamicControlContainer  (inner, unchanged)
                      content: BeGrid  items:  ← the switch sets a NEW LIST here
                        [0] BeGridElement(BeContextActionBehavior(BeSideBySideDiffViewer …))   before
                        [0] BeGridElement(BeContextActionBehavior(BeUnifiedDiffViewer …))      after
```

**The switch, in order:**

| Time (IST) | Received |
|---|---|
| 07:30:55.122 | old viewer's `…items.$[0].content.content.mapping = <null>` |
| 07:30:55.300 | `…content.content.$.items` (the inner container's BeGrid) set to a new list holding a `BeUnifiedDiffViewer`, all child controls bound fresh |
| same window | `textControls` Remove ×2, Add ×1 (the new `kind Diff` control); `DocumentsOperationModel.documents` Remove ×2, Add ×2; `hostReleasedEditor` ×2, `hostReleasedDocument` ×2; markup `highlightersAdded` 22, `highlightersRemoved` 21; Lux `components[2].graphics.drawOperations` ×5 (toolbar redraw) |

Nothing arrives on `composites`, `dynamicallyAddedEditors`, the composite's properties, the editor model or either BeDynamicControlContainer's `content`.

**Why Ideate goes blank.** `openDiff` re-reads the tree when a BeDynamicControlContainer's `content` changes or a side-by-side `mapping` changes. It doesn't watch a BeGrid's `items`, so it never sees the new viewer. On the switch, the old mapping goes to null (which refreshes into a tree that still holds the old, emptied viewer) and the old text controls are released.

**Fix:** in `watch`, also advise `items.change` of every BeGrid in the tree. On a new list, watch each new element's content and call `refresh()`.

**Not seen:** the trace ended about 1 s after the switch back (Unified → side by side) and holds no `BeSideBySideDiffViewer` yet. I expect the same `items` replacement, and the fix's live check covers both directions.

## Addendum (2026-12-01, 07:39 IST): viewer switch fixed (row 96 item 1)

`openDiff`'s `watch` now also advises `items.change` on every BeGrid in the tree (`DiffViewerTree.grids`). On a new list it watches each element's content and calls `refresh()`. `change` fires only on new values, so the current items aren't watched twice.

Live, on 5999 with vcs-demo and "Fix the greeting" Main.java:

| Time (IST) | Panes line |
|---|---|
| 07:38:46 | one pane `2ecff640 src/demo/Main.java ef9ae272` (opened in Unified) |
| 07:38:53 | two panes `2ecff640 src/demo/Main.java`, `ef9ae272` (after switching to side by side) |
| 07:39:03 | one pane again, with a new kernel id (after switching to Unified) |

Both directions draw the diff with colours. The colours come a few seconds after the click, once the new text controls and markup arrive; the first shot after a click was blank or uncoloured. The Unified pane still has one line-number column; the two-column gutter is row 96's remaining item.

## Addendum (2026-12-01, 07:43 IST): plan for the two-column Unified gutter (row 96 item 2)

**What IntelliJ does.**
- `UnifiedDiffViewer` (diff-impl, line ~508) sets two line-number converters on the one editor's gutter: `setLineNumberConverter(DiffLineNumberConverter(…, convertor1), DiffLineNumberConverter(…, convertor2))`.
- `EditorGutterComponentImpl.paintLineNumbers` draws the left file's numbers right-aligned in the primary column. It draws the right file's numbers in a second column after a gap: `offset + width2 + GAP_BETWEEN_AREAS`.
- Each column is as wide as its largest number (`getMaxLineNumberString`).
- A line that doesn't exist on a side shows no number there.

**Where the numbers come from.**
- `BeUnifiedDiffViewer.state` (`UnifiedDiffState`) carries `leftSegments` and `rightSegments`. Each is `LineNumberConvertor.getRanges()`: `(start1, end1)` are unified-editor lines and `(start2, end2)` are that side's file lines, 0-based, end exclusive.
- The strict conversion (`LineNumberConvertor.convertRaw`, not approximate) for unified line `u`:
  - take the last segment with `start1 <= u`;
  - if `u < end1` and `end1 - start1 == end2 - start2`, the number is `start2 + (u - start1) + 1`;
  - otherwise the line has no number on that side.
- JetBrains Client instead receives `customLineNumbers = BOTH` on the text control's `rdGutterModel.textAnnotationsModel` (seen once in the switch trace). It then asks `getCustomLineNumbers(DocumentPositionInfo(docVersion, range))` for `LinesNumbersModel(primaryMaxLine, additionalMaxLine, lineList: LineNumbersStateModel(primaryLineNumber, additionalLineNumber, startOffset, endOffset))`.
- We use the segments we already receive: no backend call, and the same numbers for whole-file diffs. The call is the way to go if numbers must follow folding or partial contents later.

Example, vcs-demo "Fix the greeting" (`println("Hello")` → `println("Hello, world")`), unified lines 0–7:

| Unified line | Text | Left number | Right number |
|---|---|---|---|
| 3 | `public static void main…` | 4 | 4 |
| 4 | `System.out.println("Hello");` (deleted) | 5 | – |
| 5 | `System.out.println("Hello, world");` (inserted) | – | 5 |
| 6 | `}` | 6 | 6 |

**Names:**
- **SessionState.kt:**
  - `@Serializable data class UnifiedLineNumbers(val left: List<DiffChange>, val right: List<DiffChange>)`. It reuses DiffChange's `start1/end1/start2/end2` shape.
  - Its functions `left(line: Int): Int?` and `right(line: Int): Int?` both use one private `numberOf(segments, line)` with the rule above, and return 1-based numbers or null.
  - `maxLeft` and `maxRight` give the column widths.
  - `DiffTab.unifiedLineNumbers: UnifiedLineNumbers? = null`.
- **DiffViewerTree.read:** for a `BeUnifiedDiffViewer`, fill `unifiedLineNumbers` from `viewer.state.valueOrNull`.
- **ClientSession.openDiff `watch`:** the unified `state` advise also calls `refresh()`.
- **DiffPanes → EditorView:** a new last parameter `unifiedLineNumbers: UnifiedLineNumbers? = null`.
  - `EditorMetrics` gets `additionalLineNumbersRight: Float?`.
  - With the parameter, the primary column is measured from `maxLeft`. The second column's right edge is `lineNumbersRight + Islands.gutterGap + width(maxRight)`, and the icon area starts after it.
  - Each line draws its left number at `lineNumbersRight` and its right number at `additionalLineNumbersRight`, right-aligned, skipping nulls. The colours stay as they are.
- **Test:** `UnifiedLineNumbersTest`, with the segments logged live for vcs-demo, checked against the table above.

## Addendum (2026-12-01, 07:50 IST): two-column Unified gutter done (row 96 item 2)

Built as planned. Live segments for vcs-demo: `masterSide RIGHT`, left `[0-4/0-4, 4-5/4-5, 6-9/5-8]`, right `[0-4/0-4, 5-6/4-5, 6-9/5-8]`. They give exactly the table above (`UnifiedLineNumbersTest`). In the app, the Unified pane shows `1 1 … 4 4`, then `5` in the left column only on the deleted line and `5` in the right column only on the inserted line, then `6 6 … 8 8`. Side-by-side panes keep one column. One change from the plan: `DiffChange` became `@Serializable`, since `UnifiedLineNumbers` holds lists of it.

## Addendum (2026-12-01, 08:01 IST): row 69 long-file checks

These were checked live on vcs-demo's "Change Long" commit (Long.java has 200 methods; `value18` returns 100, `value90`–`value94` are deleted, and two methods are added after `value170`: 3 differences).

| Check | Result |
|---|---|
| Next difference (↓) scrolls both panes to the change | **Fails.** The backend moves its caret (left document offset 2696, the deleted block), but neither pane scrolls. The edit session also logs "Out of step with the backend" and takes the backend's state. After one press ↓ is disabled. |
| Each pane follows the other when scrolled | Passes both ways. The panes line up across the deleted block (left 112 / right 107, the same method). |
| Toolbar strip at 30 against 42 dp | 42 is right, and it is now 42 (the backend asks for preferred 296 × 42). At 30 the viewer buttons' box was cut at the bottom; at 42 it shows whole, with about 6 dp above and below. |
| One-pane switch | Passes. Unified with colours and two number columns, and back again. The gear popup holds Synchronize Scrolling, Ignore…, Highlighting…, Appearance and Help; none of them switches viewers. |

Also seen: the deleted lines' gutter numbers (93–97) are drawn very dim.

## Addendum (2026-12-01, 08:11 IST): next difference scrolls (row 69 check 1)

**Cause, two parts:**
1. `DiffSideEditor` (ui/DiffPanes.kt) built its own `EditorFile` with a local caret that started at 0 and `caretToShow` always 0. So `EditorView`'s centring effect never ran on a diff side.
2. A caret move applied in `EditSession.recovered()` (taking the backend's state after an out-of-step) wasn't counted in `backendCaretMoves`.

**Fix:** `DiffSideEditor` takes the session's `caret` and `caretToShow`, resetting its local selection whenever `caretToShow` changes. `recovered()` counts a caret that actually moved. Test: `EditRetryTest.aCaretMovedWhileTakingTheBackendsStateIsCounted`.

**Live, on "Change Long":**

| Press | Lands on (centred in both panes) | ↑ / ↓ |
|---|---|---|
| ↓ | the deleted block, left 93–97 / right 93 | ↓ on |
| ↓ | `extraA`/`extraB` after `value170` | ↓ off |
| ↑ | the deleted block | ↓ on |
| ↑ | line 21 (`value18` returns 100) | ↑ off |

**Why the first ↓ skips line 21.** IntelliJ puts the caret on the first change when a diff opens. The backend did that (its caret model version is 1 on both sides), but no caret patch reached Ideate, so the pane shows line 1 while the backend's caret is on change 1.
- Press 1 then gives an out-of-step on each side (ours 0, backend's 1), which recovery fixes. Later presses apply cleanly.
- Showing change 1 on open needs that patch, or a client-side scroll to the first change. Pending row 106.

## Addendum 2026-12-01 09:14 IST: row 106, a new diff opens at its first change

**Cause:** the diff viewer puts each side's caret on the first change as it opens, in a patch with only an `RdCaretStateChange` (caret version 0 → 1). That patch comes before the side's edit session exists. `ClientSession` kept early patches only for documents named by a text change (`RdDocumentChangeBase`), so the caret-only patch was dropped. Each side then started at caret 0 with caret version 0, while the backend's was 1. The first next difference was sent with the wrong version and jumped to change 2, with one out-of-step per side.

**Fix:** `patchDocuments(patch)` names a patch's documents by its text changes, and also by its caret and selection changes (`RdSelectionChangeBase.editorId`, a `KernelAwareTextControlId` with a `documentId`). Early patches are kept for all of them and replayed into the new session as before. Test: `PatchDocumentsTest`.

Live on be33, with the demo repository's "Change Long" commit (Long.java, 3 changes at lines 21, 31 and 39), opened from the Git log:

| | Before (ui's log on 5999) | After |
|---|---|---|
| Patches kept for each side | reset only | reset + caret snapshot, then `RdCaretStateChange` (2 replayed) |
| Side state after replay | caret 0, versions 0/0 | caret 382 (line 21), versions 1/0 |
| View on open | line 1 | line 21 in the middle |
| First next difference | `expects [1, 0, 1, 0]`, ours 0/0, out of step, lands on change 2 | `expects [1, 0, 1, 0]`, ours 1/0, caret 582/588 (line 31), no out-of-step |

A local-changes diff (Show Diff from the Commit window) takes another path: its left side's text comes from `getEditorStates` (`takeStateIfMissed`), and that answer already carries the caret on change 1 with caret version 1.

## Addendum 2026-12-24 11:30 IST: issue 636, one preview for the changes list

Measured in JetBrains Client (263.7307.200) with three changed files and another file's tab in front:

| Gesture in the changes list | JetBrains Client | Ideate before | Ideate now |
|---|---|---|---|
| Single click | the file in front stays | the same | the same |
| Double click | the one "Commit" tab comes to the front with the clicked file | a "Diff" tab per file; an open one stayed behind | as JetBrains Client |
| Enter | not measured (the inspector can't press keys); the source uses the same handler (`handleEnterOrDoubleClick`) | opened the file | the "Commit" tab |
| Show Diff, toolbar and row menu | the "Commit" tab | a "Diff" tab per file | the "Commit" tab |

**What was wrong**

- Ideate ran the backend's `Diff.ShowDiff`. The backend finds the list's preview only when the client reports what is selected (`RpcChangesViewProxy.hasContentToDiff`), and Ideate never did.
- A diff editor's open request (`openWithFocus`) was not followed, because `openDiff` returned before it. An open preview stayed behind.

**Now**

- `ChangesViewClient` sends `ChangesViewDiffApi.notifySelectionUpdated` with the selected change, its neighbours, its index and the count (`ChangesViewDiffableSelectionHelper`), so the preview shows "2/3 files" and its previous and next file arrows work. They move the list's selection too.
- `ClientSession.changesShowDiff` calls `performDiffAction`; `withDiffPreview` points the menus' Show Diff at it (`ShowEditorDiffPreviewActionProvider`).
- `followOpenRequest` runs for diff editors as well.

⌘D in the list still runs `Compare.SameVersion`, in a "Diff" tab of its own (see `welcome-theme-keymap.md`).

## Addendum 2026-12-24 11:45 IST: issue 634, Expand All and Collapse All fold the unchanged parts

JetBrains Client (263.7307.200) makes a diff's folds itself; the backend's markup has none. `SideBySideHighlightingTracker.MyFoldingModel` and `UnifiedHighlightingTracker.MyFoldingModel` extend the platform's `FoldingModelSupport` and build the folds from the changed ranges. Ideate does the same in `ui/DiffFolds.kt`.

**What the backend sends**

| Model | Value | Use |
|---|---|---|
| `BeSideBySideDiffViewer.foldingSettings`, `BeUnifiedDiffViewer.foldingSettings` | `DiffFoldingSettings(contextRange = 4, isExpandByDefault = true)` | lines left at a change (-1: no folds); the toolbar's "Collapse Unchanged Fragments" sends `isExpandByDefault = false` |
| `VcsModel.getFoldingDescription(editorId, lineNumber)` | `("ChangedC > method2()", anchorLine)` | the label, asked for the fold's first and last line |

**The folds.** Between two changes there are up to three, inside each other, that leave 4, 8 and 16 lines of context. For a change of line 22 (0-based 21) at the file's start: lines 0–16, 0–12 and 0–4. Every side has its own lines, and all sides fold together. A side with under two lines has none. In a Unified pane the changes are the lines only one file has.

| | JetBrains Client | Ideate |
|---|---|---|
| ⌘⇧- and ⌘⇧+ in a pane | all folds, both sides | the same |
| Click on a separator, or on its gutter | that fold opens on both sides; the next one inside it stays closed | the same |
| Separator | wave of 16 × 6 over gutter and text, no line number; `DIFF_SEPARATOR_WAVE` (#555555 dark) | the same |
| Mouse over it | hand, wave 2 thick on both sides | the same |
| Label | hint box 5 after the text's start; none in Unified | the same |
| Divider | one line joins the two separators (`drawConnectorLine`) | the same |

Scrolling in step and the divider count rows now, not lines (`DiffFolds.rowOfLine`, `lineOfRow`).

Not done: `FoldingModelSupport` keeps the folds' states by their lines when an edit adds or removes a change; here they start again from the toolbar's setting.

## Addendum 2026-12-24 11:54 IST: issue 638, the focus goes into the diff

A double click, Enter or Show Diff in the changes list opens the preview with the focus in it (`openPreview(requestFocus = true)`); the backend sends `OpenWithFocusRequest(requestFocus = true)`. Ideate followed the request, but no diff pane had the screen's `editorFocus` (the log said "FocusRequester is not initialized"), so the keys stayed outside.

- The side with the focus is the right one at first, then the one that had it last, also for the next file (`FocusTrackerSupport.Twoside`, `PREFERRED_FOCUS_SIDE`).
- The sides' texts come after the tab. `ClientScreen` asks again once they show (`shownSides`), as it does for a file opened anew.
- A finger's tap still moves no focus, as in every editor of Ideate.

## Addendum 2026-12-24 12:04 IST: issues 637, 645 and 646, one file in several places

A document has one edit session. The current version of a file can be on screen in the changes list's preview, in a "Diff" tab (⌘D) and in its own tab at the same time.

| On screen | Who has the session | What the others show |
|---|---|---|
| two diffs of `ChangedB.java` | the first diff's side | the same text, each with its own change marks (637) |
| the first diff closes | the second diff's side takes over | |
| the file's own tab opens as well | the tab | both sides show the tab's text with their own marks (645) |
| the tab closes | one of the sides again | |

- `ClientSession.sideClaims` holds the usage previews and the diff sides of a file; `publishDocument` gives the text to all of them.
- 645: a side knew its file as `document-92654` until the path came, and did not follow to `/…/ChangedB.java`, so it was empty next to the file's tab. `publishPreviews` tells the sides too.
- 646: going straight from one diff tab to another left the toolbar empty. Its panel had the same place and size as the one before, so the backend never heard a size for it. `LuxPaneView` sends the size for every new panel.

Only the side with the session follows the backend's caret, so the toolbar's next difference scrolls nothing in the second of two diffs of one file.

## Addendum 2026-12-24 12:18 IST: issue 648, the Unified viewer's text

The Unified viewer's one pane shows a document the backend builds from both sides. It has no file.

| Pane | `documentId` | Edit session before |
|---|---|---|
| a side of the side-by-side viewer | `RdDocumentIdWithFileId(fileId = …)` | yes |
| the Unified viewer's pane | `RdAbstractDocumentId` | none: "unknown editor id type" |

Without a session Ideate never asked for a text that had come before the pane (⌘D showed an empty diff), and got no later edits. `EditorIdentity.fileId` is now null for such a document, and what goes to the backend with a file id (`RdDocGroupId`, the file's timestamps) is left out.

The limit noted under 637 (next difference in the second of two diffs of one file) is issue 651.

## Addendum 2026-12-24 13:00 IST: issues 635, 643, 647 and 651, the look of the panes and the way between changes

Measured in JetBrains Client (Islands Dark, the changes list's preview, in dp), and what Ideate has now:

| Part | JetBrains Client | Ideate |
|---|---|---|
| title row | 37 high, insets 6, 6, 7, 6; lock 24 × 21, the text 8 from the top | the same |
| title texts | revision in the text colour, two spaces, the path in grey | the same |
| left pane | error stripe 18 wide at the far left, text, gutter at the divider | the same (`DiffGutter`) |
| left gutter | 62 wide with the check box's column, else 60; border line 2 to 3 from its left; numbers end 8 before the divider | the same without the check boxes |
| right gutter | numbers end at 22, border line 2 to 3 from its right | the same |
| divider | 24 | 24 |
| gutter of a change that isn't included | the paler colour with 1 dp lines in the full colour inside top and bottom | the same, also in the divider |
| no lines on one side | a 2 dp line, centred on the row's edge | the same |
| caret's line | no row colour, only the number is brighter | the same |
| tab icon | the diff arrows (`DiffFileType`) | the same |

- 643: the folds' states and the scroll position belong to the open tab (`DiffPlace` in `EditorPlaces`). After an edit, `DiffFolds.carried` gives the new folds the old ones' states (`FoldingModelSupport.ExpandSuggester`).
- 647: F7 and Shift+F7 run here (`DiffGeometry.nextDifference`, from `PrevNextDifferenceIterableBase`), from the caret of the side with the focus. Both sides' carets go to the change, as the backend moves them for the toolbar's arrows.
- 651: the backend moves the carets of each diff's own text controls. A side without the file's edit session now follows them, too (`SessionState.diffCarets`).
- The toolbar's arrows start at the caret of `BeSideBySideDiffViewer.activeSide`. JetBrains Client sets it when a side gets the focus (`SideBySideHighlightingTracker.MyActiveEditorSideListener`), and so does Ideate now. The caret goes to the backend, too.

Limit: a side without the edit session doesn't tell the backend its caret, so after F7 in the second of two diffs of one file the toolbar goes on from its own last place.

Looked at in Islands Dark and Islands Light on the desktop. Not there yet: the check boxes and the revert arrows (issues 649 and 650), the status icon over the error stripe.

## Addendum 2026-12-24 13:20 IST: issues 655 and 656, the toolbar's focus and its edges in a light theme

Compared with JetBrains Client in Islands Light, the same file in both:

| Part | JetBrains Client | Ideate before | Ideate now |
|---|---|---|---|
| around the diff toolbar's rounded panel | #ffffff | #191a1c | #ffffff |
| inside the commit message box's border (#d1d3d9) | #ffffff | #191a1c | #ffffff |
| F7 after a click on the toolbar | the focus stays in the pane (read in its code, not tried) | nothing | goes to the next change |

- 656: the backend paints those edges with its own editor scheme. `RemoteControlUiTheme.editorColorScheme` was null, so a backend with a dark scheme kept it under a light theme. Ideate now sends the theme's scheme with its parents' entries (`EditorScheme.toModel`, from `UnattendedHostSession.convertEditorColorSchemeToModel`). The backend's schemes come after the first theme went out, so the scheme follows with `setHostEditorColorScheme`, once for each change. The backend keeps it as "_@client_Light".
- 655: `LuxEventSynchronizer.mousePressed` asks for the focus on every press, and Swing gives it only to a panel with `LxPanel.focusableOnFrontend`. Ideate gave it to every panel. A Settings page is focusable, and typing in its fields works as before.

The rest of the diff in Islands Light looks like the client's by eye, except the old revision's field names (issue 659).

## Addendum 2026-12-24 13:31 IST: issue 656 again, no editor scheme for the backend

Commit 6fd6b50c sent the theme's editor scheme to the backend, and it is taken out again.

| Saved on the backend, `colors.scheme.xml` | Before | After connecting with Islands Light, Save All and a stop |
|---|---|---|
| with the scheme sent (6fd6b50c) | High contrast | _@client_Light |
| without it | High contrast | High contrast |

`EditorColorsManagerImpl.getState` saves the current scheme's name, and `addNewTempEditorColorScheme` makes the client's scheme the current one. After a restart no scheme has that name, so `loadState` falls back to the default and the user's choice is gone. The dark edges in a light theme are back until there is a way that changes nothing on the backend.

## Addendum 2026-12-24 15:04 IST: issues 665 to 668, the diff by touch

| Touch | Before | Now |
|---|---|---|
| a sideways swipe in a side with a long line | the page beside the editor came in | the side scrolls, and the other side with it (`SyncScrollSupport.TwosideSyncScrollSupport`) |
| a tap on the arrow of a toolbar too narrow for its buttons | nothing to see | the hidden buttons' popup, and its buttons work |
| F7 on a hardware keyboard right after a diff was opened by touch | nothing until a tap in a side | goes to the next change |
| a tap in a side | the soft keyboard | no keyboard, as the sides are read-only here |

- 666: `ActionToolbarImpl.showAutoPopup` opens the popup when the mouse moves over the arrow. A tap sent a move, which opened it, and then the press, which closed it. A finger's tap now ends with one more move before it leaves. The popup is a panel the backend paints (`PopupLux`). Ideate only drew it; it now passes the pointer on and tells the backend the panel's place, so a button's tooltip stands under the button.
- A popup the backend placed itself no longer goes under the popup before it.
- When a side becomes editable (issue 649), the last two rows need another look.

Looked at on a tablet: all four rows, both sides scrolled from either side, a tap and a swipe beside the popup and beside a menu. A long press on a button in the popup also presses it, as in every panel the backend paints. Left for issue 686: the popup shows only some of the hidden buttons, and it stays open when the mouse leaves it.

## Addendum 2026-12-24 15:10 IST: issue 669, boxes around parts painted again

At density 1.5 a thin line of the old colour stayed around a button or label the backend painted again. The clip of such a part can start on half a pixel, and Ideate cut that pixel in half. AWT puts a rectangular clip on whole pixels (`SunGraphics2D.validateCompClip`, `Region.clipRound`), and `LuxPainter` now does the same. Tested on a bitmap; not looked at on the tablet again yet.

## Addendum 2026-12-24 15:57 IST: issue 650, the icons in the gutters; plan for typing (issues 649 and 609)

### What the backend sends

| Part | How it arrives | A click |
|---|---|---|
| the arrow of a change, `expui/diff/arrowRight.svg` on the left side, the revert arrow in Unified (`SimpleDiffChangeUi.createIconRenderer`) | `GutterMarkHighlighterModel` in that side's markup, with a left click action | `editor:LINE_MARKERS_AREA:gi=<id>:kd=LEFT_CLICK`, as for a tab's icons |
| a change's tick box, `gutterCheckBox` (`LocalTrackerDiffUtil.createCheckboxToggle`) | the same, on the right side | the same |
| the title's tick box (`LocalTrackerDiffUtil.ExcludeAllCheckboxPanel`) | a `BeButton` in the pane's title: empty, ticked or partly ticked by its icon | the button's own click signal |

The ids change with every new comparison, so a click always uses the newest marks.

- `DiffMarks.iconsBySide` sorts the icons by side. The right side's and Unified's are drawn by `EditorView` as in a tab, the left side's by `DiffGutter`, mirrored.
- The title's tick box stands over the icons' column (`doLayout`: the column's left edge + 2, 2 above the bottom of its panel). Its height is worked out from the code, not measured in JetBrains Client.
- A file that is open in a tab: the tab's session has the text, and its caret isn't the side's. With that caret in the request the backend answered "Task finished in Cancelled state" and nothing ran, when the diff was opened first and the tab after it. The request now names the side's editor and no caret (`EditSession.actionTimestampsOf`).
- After an arrow the change goes away and the next change's arrow can stand at the same place. A second click within the double click time runs nothing (D64).

| Tried on the desktop | Result |
|---|---|
| tick a change, tick the title | "2 differences, 1 included", then all; the title's box follows |
| double click on an arrow | one change copied; the next arrow stood at the same place and didn't run |
| open the file, Undo once | the change is back |
| the tab opened after the diff, and before it | the tick box works in both |
| Unified | a tick box works, the title's box is in line; the revert arrow was not clicked |

Not looked at: by touch, a light theme, the tooltips on the left side, sizes beside JetBrains Client. The Commit window's tree doesn't show these ticks (issue 704).

### Plan for typing in the diff (issue 649) and in Find's preview (609)

Approved by intellij-head, 2026-12-24. Each step is its own push, with a test and a look at both directions: from the diff to the tab and from the tab to the diff.

1. The arrows and tick boxes: this commit.
2. Typing in the "Current version" side. The caret change is agreed with the session that has the editor's carets first. Several carets, wrapped rows and hints work as in a tab. To check: Local History, the VCS state, Save, a file that changes on disk meanwhile. A file that turns read-only while someone types refuses the letter as a tab does, and no text is lost silently. No keyboard in a side (668) and the focus after a tap (667) need another look then.
3. Typing in Find's preview.

Unified stays read-only for now; IntelliJ allows typing there on the local side. That gets an issue and an entry in `docs/deviations.md` with step 2. Also left out: Ctrl for "append", ticking single lines of a change, moving a change to another changelist.

## Addendum 2026-12-24 21:27 IST: issue 696, the three sides of a conflict

A double click on a file with a conflict in the Commit window opens a diff tab with three sides. The protocol has no model for three sides (`DiffComponentConverter` knows the one-side, two-side and unified viewers), so the backend paints the viewer: the tab's content holds two `BeneluxView`s, first the toolbar, then the viewer. Until the viewer is there, a `BeScrollablePanel` stands in its place. Ideate took only the first view and left the rest empty.

| Part | In Ideate |
|---|---|
| `luxViews` in `DiffViewerTree.kt` | all painted views of the content, in order |
| `DiffTab.paintedViewer` | the second one; null for the viewers Ideate draws itself |
| `DiffPanel` in `ClientScreen.kt` | shows it below the toolbar, with the same view as other painted panels |

Looked at live on the desktop, scratch project, side by side, dark theme: all three texts with the conflict line marked, a click opens a fold and sets the caret, Up moves it, the wheel scrolls all three, a smaller and a larger window, and Jump to Source from line 19 of the middle text, which opened the file at the same field.

Not tried: typing, by touch, a phone's width, a light theme.

## Addendum 2026-12-24 21:51 IST: issues 675 and 686, popups the backend paints; 656 stays as it is

**675, two frames.** A tooltip or a popup that holds only a panel of the backend had Ideate's 10 round it, and the panel's own frame inside. In JetBrains Client the panel fills the popup (`PopupBorder` has no insets there), and now it does here (`BackendPopup.onlyPanel`).

**686, the hidden buttons of a narrow toolbar.** The popup showed only two buttons. What the backend sends when the pointer reaches the arrow at the toolbar's end:

| Order | Message | Size |
|---|---|---|
| 1 | the panel's `preferredSize` | 70 x 34 |
| 2 | the popup's `resize`, `BeControlSizePredefined` (fit to content) | the preferred size |
| 3 | the popup's `resize`, `BeControlSizeCustom`, from `ActionToolbarImpl.adjustContainerWindowSize` | 434 x 34 |

Ideate didn't read `resize`. It now does what `PopupViewControl.loadPopup` does: a custom size is taken as it is and stays when the preferred size changes; any other gives the panel its preferred size again. Only popups that hold nothing but a panel follow it. A tooltip gets messages 1 and 2 only.

The popup stays open when the pointer leaves it, in JetBrains Client too.

**656, dark edges in a light theme.** Nothing changes for now: sending the editor scheme as JetBrains Client does can lose the user's own scheme on the backend. The choices are in the issue.

## Addendum 2026-12-25 02:29 IST: issue 649, typing in the diff (step 2)

Side by side, the side whose file can be changed takes typing. The backend says which side that is: `isReadonly` of its text control is false.

**One session, several editors.** A side is one more editor of its document. It joins the file's `EditSession` when its control comes and has carets of its own there (`EditSession.inEditor`). So a letter typed in the side is in the tab at once and the other way round, and neither moves the other's caret. The tab can close while the side stays.

| | In a side |
|---|---|
| Keys | go to the side whose text was clicked last (`ClientSession.focusedEmbedded`); `DiffPanes` has a tab's actions |
| Keyboard of a phone | opens after a tap on the side's text, not when the diff opens (issues 667, 668) |
| Undo, Redo | file with a tab: `RdUndoRedoRequest`. Without one: the backend's `$Undo` and `$Redo`, as `UndoRedoActionCustomization` does |
| Path | a file without a tab has none here, so Ideate asks the backend for it. Text that isn't confirmed when the connection drops is kept under the path |
| "no usages" rows | not shown (`CodeVisionHost.isEditorApplicable`) |

Looked at live on the desktop, scratch project, dark theme:

| Done in the side | Seen |
|---|---|
| Letters, Enter, completion with Tab, two carets, undo, redo, Save | as in a tab; the file on disk is right |
| Connection cut for a moment while typing | the letters are there once |
| Backend restarted before it confirmed the letters, file without a tab | the "Patch Conflict" window; after Accept Right they are in the file once |
| File changed on disk meanwhile | the new text shows after about 10 s, the caret stays, the differences are counted anew |
| File turned read-only, known to the backend | the letter is refused, with the hint and the "Clear Read-Only Status" dialog, as in a tab |

**Known limits**

- A file made read-only on disk takes letters until the backend notices, in a tab too. Saved in that time from a side, the backend logged "Cannot save" and the letter was gone from the side. The same key order wasn't tried in a tab.
- After Redo in a file without a tab the caret stands before the text that came back. The backend sends it there.
- Parameter Info, the bulb, links and hover work only in a tab.
- After a letter the changes' colours are off by the letter until the backend sends the new differences.
- Unified can only be read (D88, issue 796).

Not tried: Local History after typing in a side.

**Issue 797.** The strip between the texts painted a change just above the first visible line into the title row. It is now limited to the texts' height, as in `DiffDividerDrawUtil.getDividerGraphics`.

## Addendum 2026-12-25 03:00 IST: which side opens the soft keyboard (issue 649)

Seen on a tablet: a tap on the old revision opened the keyboard, though nothing can be typed there. The backend's text control has `isReadonly = false` for both sides, and the old revision's document has a file id as well. What tells them apart is the lock before the side's title: `DiffUtil.createTitle` adds it when `DiffUtil.isEditable` says no. So a side with the lock (`DiffSide.isLocked`) opens no keyboard. Letters from a hardware keyboard still go to the backend, which refuses them, as before.

03:15 IST: a tap on the current version's line numbers opened it too. A finger anywhere in the gutter now leaves the focus where it is, as D41 says; before, that held only for the main editor's numbers and icons.

## Addendum 2026-12-25 04:32 IST: issues 657, 659 and 818, the status icon and the old revision's colours

Measured in JetBrains Client, Islands Dark, a Java file compared with its last commit:

| Part | JetBrains Client | Ideate before |
|---|---|---|
| Status icon | 16 × 16 in a box of 16 × 18 (`EditorMarkupModelImpl.statusIconSize`), at the pane's outer edge: right in the right side, left in the left side | none |
| Marks strip | begins 18 below the pane's top (`JBScrollPane.Layout`), the marks scaled to the rest | began at the top |
| Main editor's marks strip | begins about 26 below, under the counter | began at the top |
| Right side (current version) | warning icon, unused fields grey and waved; the same with and without a tab of the file | no icon |
| Left side (old revision) | pause icon, field names in their colour, no warnings | no icon, field names in the plain colour |

- The icon (`InspectionsIcon`) is the most severe problem's, else the analysis state's (`TrafficLightRenderer.getStatus`). The mouse over it opens the counter's popup, a click shows or hides Problems. A diff has no counter: `TrafficLightRenderer.createUIController` gives an editor of the kind `DIFF` no toolbar.
- 659: the analysis of a file without a tab puts its colours into the document's markup, not the editor's. A side takes both now (`DiffMarks.ofSide`).
- The three sides of a conflict stay without an icon: IntelliJ has the full counter there (`MERGE_EDITOR_FLAG`).
- The Unified viewer stays without one until it is measured.

Looked at on the desktop in Islands Dark and Islands Light: both icons, the popup over each ("123 warnings", "Code analysis has been suspended"), the click that opens Problems, the old revision's colours, the marks under the icons and under the main editor's counter. Not looked at: Android, the Unified viewer, a click on a mark.

## Addendum 2026-12-25 04:35 IST: typing in Unified (issue 796)

The plan as it was before building; what was built follows below. Read in `UnifiedDiffViewer.java`, `GuardedBlocksImpl.java` and the split plugin's `UnifiedStateSync` and `RemoteUnifiedDiffViewer` (263.7307.200).

**How IntelliJ does it.** The one editor holds a made-up text: every line of the local file (the "master" side), and the deleted lines of the old revision between them.

| Edit in the made-up text | IntelliJ |
|---|---|
| in a line of the local file, unchanged or added | the same edit goes into the file at the matching line and column (`MyOnesideDocumentListener`) |
| in a deleted line, also at its very start or end | nothing happens, no message (`createGuardedBlock`, greedy at both ends; `MyReadonlyFragmentModificationHandler` does nothing) |
| a selection that touches a deleted line anywhere | the whole edit is refused, nothing is cut to size (`getRangeGuard`) |
| Backspace at the start of the line below a deleted one | refused: the line break it would take touches the deleted line |
| at the very end of the text | refused (an empty guarded block there, for the made-up last line break) |
| Undo | the file's own undo (`UndoManager.ORIGINAL_DOCUMENT`) |

Example, "10" changed to "100":

    int a = 1;      file line 1, takes letters
    int b = 10;     deleted, takes none
    int b = 100;    file line 2, takes letters

Select from "a" to "100" and press Delete: nothing happens. Select only inside "100": it goes.

After each edit the lines are only shifted by the edit's line count, typing goes on, and a new comparison follows. That one replaces the whole made-up text (`myDocument.setText`). When the file changes elsewhere, e.g. in its tab or by Undo, typing is stopped until the new comparison.

**What this means for Ideate**

- The backend sends the edit on to the file, so Ideate types into the made-up document only.
- The guards are checked only inside user actions (`startGuardedBlockChecking` in the typing, action, paste and completion handlers). Whether they are checked for an edit that a client sends is to be measured. Ideate must refuse such an edit itself either way, as an edit let through can't be matched to a file line.
- The split code has no mention of guarded blocks, so the client probably isn't told of them. The deleted lines follow from `UnifiedDiffState`: a line with a number in the old revision and none in the file.
- That state is null from an edit until the new comparison. Ideate keeps the last ranges and shifts them with its own edits, as IntelliJ does.

**Risk.** The new comparison replaces the whole text while letters may still be unconfirmed. They must come back once, at the right place, and the caret must stay.

**Steps**

1. Measure, nothing built: what does the backend say for `isReadonly` in Unified; what does JetBrains Client do on a deleted line, with a selection across, and with fast typing over a new comparison (scratch project, own config paths).
2. A function that turns the two line mappings into guarded ranges and answers whether an edit touches one, with the table above as its test.
3. `EditSession` refuses through it, for every caret; `sideArrived` lets Unified be typed in.
4. Fast typing over the new comparison, with a test that replays the replaced text between two letters. Then a cut connection: the made-up document has no path, so the letters must be kept for the file or the loss be said.
5. Live on the desktop and by touch; D88 goes.

If step 1 or 4 shows that letters get lost, it stops there and Unified stays read-only.

**Head's additions.** Step 1 also: Enter at the end of a file line above a deleted one, a paste of several lines, Undo right after a new comparison, and several carets. Every way text changes goes through the one check: typing, Delete, Backspace, paste, cut, dragged text, overwrite mode, several carets, the soft keyboard's composed text. After a refused edit the soft keyboard gets the text again (issue 783). If the shifted ranges and the new line numbers differ, the backend's count; an unconfirmed letter that would land in a deleted line goes to the file's place by line and column. Agree with the owners of issue 660 and 737 before step 3.

**Several carets, from the source (to be seen in step 1).** The guard throws at the first caret it meets in a deleted line, and `DefaultTypedHandler` catches that around the loop over all carets. So the carets before it keep their letter and the ones after it get none: neither "all refused" nor "only that one".

**Also asks the guard first:** completion (`CodeCompletionHandlerBase`: no list in a deleted line), Cyclic Expand Word, and dropped text (`EditorImpl`, `EditorTransferHandler`).

**Step 1, measured with JetBrains Client 263 (2026-12-25, 03:33 to 03:35 IST).** Scratch project, `ChangedA.java` in Unified, one deleted line. The file on disk was compared after each edit. Enter, Backspace and Delete were run as actions; "inserted" means text put in at the caret past the guard check.

| Edit | Result |
|---|---|
| Enter in the deleted line, column 0 | nothing, no message |
| Enter at column 0 of the line below it | works: the deleted line's guard ends before its line break |
| Backspace at column 0 of the line below it | nothing |
| Delete at the end of the line above it | nothing |
| Enter at the end of the line above it | works; the new line is shown below the deleted one and the caret goes there |
| a, b, "c / d / e", f inserted one straight after the other | all there, in order, caret after the f |
| "P / Q / R" inserted at the end of the line above, then S and T at once | file has `P`, `Q`, `RST`; the caret moved from line 12 to line 14 with the new comparison |
| X inserted inside a deleted line | the client takes it, the backend drops it: warning "UnifiedDiffViewer Debug Info" in its log, the deleted line as before, the file unchanged |
| Delete with a selection from a file line into a deleted one | nothing, the selection stays |
| Backspace with five carets, two of them in deleted lines | the three carets in file lines delete their letter, the two others do nothing, also those that come before a file line's caret |
| Enter straight after that | one line split only: the new comparison leaves one caret |

What follows:

- The document isn't read-only for the client, so `isReadonly` doesn't tell deleted lines apart. Ideate has to refuse there itself: the backend loses a letter that gets through, though it doesn't harm the file.
- Text inserted quickly over a new comparison wasn't lost, so the plan goes on to step 2.
- Backspace asks for each caret on its own. For typing the source says something else (it stops at the first caret in a deleted line).

Not measured: typed letters with several carets (the inspector can't press keys); Undo right after a new comparison (the inspector's Undo did nothing in this editor, twice, without a message). Both are to be looked at in step 4 or 5. For a moment after an edit both titles showed a lock and some of the file's line numbers were old.

### What was built

| Part | How |
|---|---|
| Which lines take no edit | `GuardedBlocks`, from `UnifiedDiffState`'s segments of the edited side |
| Refusing | `EditSession` asks it for every edit and every caret; a refused edit changes nothing and says nothing |
| A new comparison | It replaces the whole text. Letters on their way are repeated on the new text; those of a deleted line are dropped |
| The new text comes about 2 ms before its lines | What is typed in between shows at once and is sent when the lines are here, or after 200 ms without them. Sent earlier, a letter at several carets was refused by the backend at all of them |
| Undo | The letters of one word are one group (`RdStringGroupId`): the document has no file to name the group by |
| Connection lost | `BeUnifiedDiffViewer.rightDocumentId` names the file. The text without the deleted lines and the made-up last line break is the file's text, so unconfirmed letters are kept and put back as those of a tab |
| Connection lost between the text and its lines | No place in the file is sure: the letters are shown, not put back |

Seen on the desktop with 0.15 s delay each way:

| Done | Seen |
|---|---|
| a to z typed over several comparisons, Enter in the middle of typing | complete, in order |
| Three carets, one in the deleted line, eight letters | complete in both file lines, all three carets stay |
| Backspace and Delete against a deleted line | nothing |
| Undo, Redo | one word goes and comes back; after a comparison only the letters since it |
| Save | the file is the shown text without the deleted lines |
| Connection cut, seven letters, Ideate started anew | the "Patch Conflict" window for the file, the letters in its line 12; after Accept Right they are on disk |
| Connection cut, nine letters, connection back | the letters are there once, typing goes on |

**Known limits**

- After Redo the backend sends the caret, as in a file without a tab.
- Replace All with a match in a deleted line is refused whole. IntelliJ wasn't measured there.
- Not tried: the file changed by someone else while the connection was cut.

### By touch, 2026-12-25 04:56 IST

Seen on a Samsung tablet with Gboard's floating keyboard, Ideate in a window 413 dp wide:

| Done | Seen |
|---|---|
| A tap on a line of the file | the soft keyboard opens, its letters arrive |
| A tap on a deleted line | the keyboard goes away; the caret goes there, as in IntelliJ. The tap decides, not the caret, so typing never closes the keyboard by itself |
| An arrow key into the deleted line with the keyboard open, `fgh` | the text takes nothing; about a second later the keyboard starts anew. Back in the file's line a space is only a space |

The last case showed a fault every editor had: docs/edit-protocol.md, "Gboard corrects a word it typed letter by letter".

**Addendum (2026-12-25, 08:45 IST): the file changed by another program during a cut.** Live on the desktop, Unified, `ChangedA.java`. The connection was cut, ` // mine` typed at the end of a line, and two lines were added near the top of the file on disk. Then the connection came back.

| Step | Result |
|---|---|
| Connected again | the typed text is in the file's text on the backend, and the comparison shows it as a difference. The backend had not looked at the disk yet |
| Save | the backend's dialog "File Cache Conflict" with Keep Memory Changes, Show Difference and Load File System Changes. The file on disk stays as the other program wrote it until one is chosen |
| Load File System Changes | the two lines are there, ` // mine` is gone as chosen, the line numbers are right |
| Typing afterwards | works, at the right line |

After loading, the title the backend sends has one more button, drawn as a lock before the revision. The file still takes text. Whether JetBrains Client shows the same lock was not compared. Keep Memory Changes and Show Difference were not tried.

**Addendum (2026-12-25, 09:35 IST): Replace All around deleted lines (issue 824, deviation D101).** This replaces the point "Replace All with a match in a deleted line is refused whole" above. JetBrains Client was measured with its own backend, Unified, `ChangedA.java`; the deleted line `int field11 = 11;` lies between the matches.

| Replace All | JetBrains Client | Ideate before | Ideate now |
|---|---|---|---|
| `0;` by `0L;`: matches above and below the deleted line, none in it | all five are replaced, and the deleted line is in the file afterwards (seen in the next comparison and on disk) | nothing changes, but "5 occurrences replaced" is shown | the five are replaced, the line stays deleted |
| the only matches are in deleted lines | nothing changed after 6 seconds | nothing changes, but a count is shown | nothing changes, no count |
| matches in both kinds of lines | not measured | nothing changes, but a count is shown | only those in the file's lines are replaced and counted |

From the source one expects a refusal: `FindUtil.doReplace` sets the whole text at once, `DocumentImpl` cuts that to one change from the first match to the last, and `GuardedBlocksImpl.getRangeGuard` refuses a range with a deleted line in it. The client did the change anyway; why wasn't looked for. Whether one Undo takes it back there wasn't measured either: Undo did nothing, but the window had no focus.

Ideate sends each match as its own change in one command, so the lines between them aren't touched and one Undo takes back all (`EditSession.replaceAll`). A file without a comparison still gets the one change of the whole text, as before.

Live on the desktop with the same file: "5 occurrences replaced", after Save the file on disk differs in these five lines only, a second Replace All (only deleted lines match then) changed nothing, and one Undo took back all five. Matches in both kinds of lines at once were only checked by the test.

## Addendum 2026-12-26 22:14 IST: the strip between the gutters keeps its shapes while typing (issue 919)

The backend takes a two-side viewer's `mapping` away on every edit and sends a new one when it has compared the texts again. Ideate
read a missing mapping as "no changes", so the strip was empty for that time and looked black in a dark theme. Recorded on the tablet
with a letter every 200 ms:

| | Color in the strip while typing |
|---|---|
| Before | `(55, 85, 111)`, then `(26, 25, 28)` from the first letter until after the last one, about 1.7 s |
| Now | `(55, 85, 111)` all the time |

IntelliJ keeps the changes during an edit and only moves their lines (`SimpleDiffModel.handleBeforeDocumentChange`,
`DiffUtil.updateRangeOnModification`). Ideate does the same now: `DiffChange.movedBy` moves them on every edit that adds or removes
lines, and a missing mapping leaves them as they are. The folds and the synced scrolling read the same list, so they keep it too.

- An empty mapping still means that both texts are the same.
- Edits at several carets move the changes as one edit, from the first caret to the last. The next comparison puts that right.
- Not checked: whether the merge window has the same fault.

## Addendum 2026-12-28 12:20 IST: two texts of the client in a diff tab (issue 863, deviation D126)

The debugger's menu entry Compare Value with Clipboard needs a diff of two texts that only the client has. It uses the tab, the panes
and the marks described above; only where the content comes from is new.

| Part | Where |
|---|---|
| The comparison and the marks: by line, then by word inside each change (`ComparisonManagerImpl.compareLinesInner`, `SimpleDiffChange`) | `session/TextDiff.kt` |
| The one way in, for two titles and two texts | `ClientSession.showTextDiff` |
| The menu entry, below Copy Value, for the values Copy Value can copy | `ui/ValueActions.kt` |

- The tab's path is `diff:texts:<number>`, e.g. `diff:texts:1`. A backend's diff has `diff:<number>:…`.
- The value is the text Copy Value copies: the whole one, or the backend's words when it can't be had. Example: "Collection was
  garbage collected" stands on the right, not an empty side.
- The clipboard is read on the click only. When it is empty or has no text, IntelliJ shows an empty left side and no message
  (`DiffContentFactoryImpl.createClipboardContent`), and so does Ideate.
- The texts are in no log and no saved state. `SessionState.withoutTextDiffs` leaves the tabs out of the saved tabs, the saved docks,
  Android's saved screen and the hand-over to a new session. The tab stays while the same session comes back after a cut.
- The editor's Compare with Clipboard (issue 870) needs only its menu entry and a call of `showTextDiff`.
- Not measured in JetBrains Client: it would read the clipboard of the person at the computer.

## Addendum 2026-12-26 21:21 IST: issue 656, the editor scheme goes to the backend, and what that can cost

Ideate sends its theme's editor scheme as JetBrains Client does (deviation D112 for the order at connect). While a client is connected the backend's current scheme is a copy named "_@client_Light". At the end of the session `UnattendedHostRemoteControlHandler` puts the user's own scheme back. If the backend saves its settings in between and ends without putting it back, the user's choice is lost.

Measured on a scratch backend with its own settings: own scheme Darcula, Ideate in Islands Light, Save All before each case. "File" is `colors.scheme.xml`.

| Case | File afterwards |
|---|---|
| Close and Keep Running | Darcula after 1 s |
| Close and Stop | Darcula |
| `remote-dev-server.sh stop` while connected, also with a dialog of the backend open | Darcula |
| connection cut for 20 s | _@client_Light, the same session goes on |
| Ideate killed (kill -9) | _@client_Light, watched for 2 minutes |
| Ideate killed, then the same Ideate connects again | Darcula after 1 s |
| Ideate gone, then `remote-dev-server.sh stop` | Darcula |
| **Ideate gone while a dialog of the backend was open, then `remote-dev-server.sh stop`** | **_@client_Light (Rollback Changes; the same with Conflicts on a backend whose own scheme was Light)** |
| **SIGTERM to the backend's JVM** | **_@client_Light** |
| **kill -9 of the backend's JVM** | **_@client_Light** |

After the last two the next start logged "_@client_Light color scheme is missing". After the kill -9 the stop that followed saved "Light", and Darcula was gone for good. The next start after the dialog case wasn't tried. Why the stop doesn't put the scheme back with a dialog open wasn't looked for.

What saved the name while connected: Save All (up to 3 s), Build Project (1 s). What didn't: 37 minutes idle, closing a second project, OK in Settings. Run with a build before it wasn't measured. JetBrains Client itself wasn't run for these cases.

Two clients, the first in Islands Light, the second in Islands Dark with a link of its own, Save All in the first:

| Case | File while the second is connected | After the second's Close and Keep Running, a stop and the next start |
|---|---|---|
| the first killed, then the second joins | _@client_Islands Dark | Darcula, no warning |
| the first still connected: the backend ends its session and lets the second in | _@client_Islands Dark | Darcula, no warning |

The second needs a fresh link: a link's token works for one client only ([second-join.md](second-join.md)).

Looked at on the desktop, each with a backend of the opposite brightness:

| | light, 1000 | light, 413 | dark, 1000 | dark, 413 |
|---|---|---|---|---|
| editor, strip over it | right | right | right | not looked at |
| commit message box | right | right | right | right |
| diff and its toolbar | right | not looked at | right | right |
| Code Style preview | right | not looked at | right | not looked at |
| merge window | only with a light backend | not looked at | right | right |

Changing the theme while connected: the editor, an open two-sided diff, its toolbar and the commit box follow at once. An open three-sided diff, which the backend paints, kept its old colours until it was closed and opened again. By reading only: `EditorFactoryImpl.refreshAllEditors` goes through the editors of one client session.

## Addendum 2026-12-28 14:35 IST: issue 656, schemes the user made or changed

The loss cases once more, now with two scheme files of the user's own on the backend: a copy ("My Colours.icls") and a changed built-in
scheme ("_@user_Darcula.icls"). Save All before each case.

| Backend's own scheme, Ideate's theme | Case | Name in `colors.scheme.xml` afterwards | Both `.icls` files |
|---|---|---|---|
| My Colours, no client | start and stop | My Colours | unchanged |
| My Colours, Islands Light | kill -9 of the backend's JVM, next start, stop | _@client_Light, then Light | unchanged |
| My Colours, Darcula | SIGTERM to the backend's JVM | _@client_Darcula | unchanged |
| My Colours, Darcula | Close and Keep Running, then stop | My Colours | unchanged |
| _@user_Darcula, Darcula | Ideate killed with Rollback Changes open, stop 5 s later, next start | _@user_Darcula | unchanged |

So only the choice of the scheme can get lost, never a scheme itself: it can be chosen again in Settings. The client's copies
("_@client_…") were never written to a file.

The last row went well this time, on 26 December it didn't. What makes the difference wasn't looked for, so it still counts as a case
in which the choice can get lost.

## Addendum 2026-12-28 16:04 IST: issue 917, an open three-sided diff follows a new theme

The three-sided diff kept its old colours because Ideate sent the two messages of a theme change in the wrong order.

| | First | Second | Open three-sided diff, Islands Light to Islands Dark |
|---|---|---|---|
| Ideate before | "Host theme: Islands Dark" | "Host editor scheme: Islands Dark" | dark window, light text and light conflict line |
| Ideate now | "Host editor scheme: Islands Dark" | "Host theme: Islands Dark" | all dark |
| JetBrains Client | | | all dark |

IntelliJ's `LafManagerImpl` sets the scheme first and tells about the new theme afterwards. By reading: the backend applies a scheme
outside the client's session, and `EditorFactoryImpl.refreshAllEditors` repaints only the editors of the current session. The theme is
applied inside the client's session, and it repaints the client's editors with the scheme that is there by then. So the scheme has to
be there first.

At connect the order stays theme, then scheme (deviation D112): the schemes come from the backend only after the connection is up.

Looked at live on the desktop, scratch project, the conflict in Merge.java: Light to Dark and back to Light, no click needed, both
right. After Close and Keep Running the backend's own scheme was "Light" again, as before. Not looked at: Android, a painted dialog with
an editor that is open during the change.

## Addendum 2026-12-28 14:37 IST: a toolbar painted by Ideate for the diff of two client texts (issue 1016)

First step: the previous and the next difference. Measured in JetBrains Client, Islands Dark, the diff of a changed file
with its last commit, in dp:

| Part | Value |
|---|---|
| the panel | 40 high with its outline, 2 below the line under the tabs, nothing below it, 6 from the editor's left and right edge, round corners (`DiffToolbarIslandPanelUI`) |
| its colours | fill `#212326` (`Editor.SearchField.background`), outline `#26282C`, 1 wide (`Editor.SearchField.borderColor`) |
| the buttons | 22 wide, 4 apart, the first one 9 from the panel's left edge, in the middle of the height |
| the icons | 16, `expui/general/up.svg` and `down.svg`; faded when there is no difference that way, e.g. the upper one with the caret in line 1 |
| next to them | a line, Edit Source, Collapse Unchanged Fragments; at the right "3 differences", side by side or unified, the settings |

The merge window's toolbar is the same panel with the same two buttons, so both use one: `DiffToolbarPanel` and
`DifferenceButtons`. The merge window took `Panel.background`, which is the same colour in Islands Light but `#191A1C` in
Islands Dark; it gets the right one with this. Themes other than Islands have a flat panel in IntelliJ
(`DiffToolbarPlainPanelUI`); there the row keeps `Panel.background`, and its shape, as in the merge window so far.

| | |
|---|---|
| where the arrows start | the caret of the side that had the focus last, the right one at first; both sides' carets go to the difference, as with F7 |
| when one is off | as `PrevNextDifferenceIterableBase.canGoNext` and `canGoPrev`: no difference below or above that caret |
| the focus | stays in the text; the soft keyboard is not checked on a device |
| while the program is paused | the arrows work; F7 stays Step Into |

Left out for now: everything else of the last row of the first table, also the number of differences.

## Addendum 2026-12-28 19:41 IST: the toolbar without Islands is a flat row (issue 1027)

Measured in JetBrains Client, themes Dark (the diff of a changed file with its last commit) and Light (the same, and the
merge window), in dp. In the sources it is `DiffToolbarPlainPanelUI`.

| Part | Diff | Merge window (Light) |
|---|---|---|
| the row | 34 high, from edge to edge, directly below the line under the tabs; no outline, no round corners, no line below | the same, directly below the title bar |
| its colour | `Panel.background`: `#2B2D30` in Dark, `#F7F8FA` in Light | `#F7F8FA` |
| the first button | 22 wide, 9 from the edge; the next one 4 further | 10 from the edge |

`DiffToolbarPanel` takes both looks; the Islands themes keep theirs. The sources draw a line below the row only if
`needBottomSeparatorBorder` says so, seen in neither window. **Not measured**: the merge window in Dark.

## Addendum 2026-12-28 20:58 IST: the panel shows between the titles (issue 1038)

Ideate painted the divider in the editor's colour over its full height, so a square of it stood between the two titles. Measured in
JetBrains Client, the diff of a changed file opened from Commit:

| Theme | Between the titles | Beside the texts |
|---|---|---|
| Dark | `#2B2D30`, the panel's colour | `#1E1F22`, the editor's |
| Islands Dark | `#191A1C` | `#191A1C`, the same colour |

The divider now starts where the texts do, as `DiffDividerDrawUtil.getDividerGraphics` cuts it. The merge window's titles aren't beside
its dividers, so nothing changes there.

The sources draw a line along the bottom of the titles in the Islands themes (`DiffSplitter.paintTitleSeparator`,
`DiffContentPanel`). JetBrains Client shows none in Islands Dark, so Ideate has none either.

The titles are 26 high in Dark and 37 in Islands Dark; Ideate had 37 everywhere (issue 1040, below).

Looked at in the running app in Dark: the two-sided diff, and the three-sided diff of a conflict, which the backend paints. Neither
shows a square.

Not measured: the light themes.

## Addendum 2026-12-28 21:08 IST: the height of a diff's titles (issue 1040)

Measured in JetBrains Client, in dp from the title's top. The insets are the theme's `Diff.ContentTitle.insets`
(`DiffUtil.getContentTitleBorderInsets`): 0, 4, 2, 4 without Islands and 6, 6, 6, 6 with (top, left, bottom, right).

| | Dark | Islands Dark |
|---|---|---|
| the title of a two-sided diff | 26 (0 + 24 + 2) | 37 (6 + 24 + 6, and 1 for the line's place) |
| lock, drawn part | 4 to 16 | 10 to 22 |
| text, drawn part | 5 to 15.5 | 11 to 21.5 |
| text beside a tick box, drawn part | 3 to 13.5 | 9 to 19.5 |
| tick box | 5 to 19 | 11 to 25 |
| the titles of a three-sided diff and of the merge window | 19 (0 + 17 + 2), no line | 29 (6 + 17 + 6) and a line 1 high |

So everything in the title moves by the top inset, and by the left one sideways. Ideate had 37 (29 in the merge window) in every
theme, the tick box 3 too low and the text beside it 1.5 too low. `DiffTitle` and `MergeTitle` now read the theme's insets
(`titleInsets`). A conflict's three-sided diff is painted by the backend, so nothing changes there.

The tick box stands over the lines' own tick boxes, 2 from the icons' column, in every theme: `ExcludeAllCheckboxPanel.doLayout` takes the
title's left inset away again. JetBrains Client shows it 27 further left (Dark; 25 in Islands Dark), over the line numbers. It gets the
place from the backend, which probably doesn't know the client's gutter. Ideate follows the source here, as it did before.

Looked at in the running app on the desktop, Dark and Islands Dark: 26 and 37 high, lock, file name and tick box fit, and the box
stands over those of the lines. In a window 393 wide the two sides stay beside each other, with the same height. A path too long for
the title was tried in the test only.

Not checked: the light themes in JetBrains Client, and a phone or tablet.

**Addendum, 28 Dec 2026, 22:23 IST.** The tick box's place over the lines' own tick boxes is deviation D138.
