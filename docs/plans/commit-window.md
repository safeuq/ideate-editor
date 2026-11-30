# Commit window (pending row 63)

Started 2026-12-01, 00:58 IST. Row 63 has three parts; part 2 (the empty tab pill next to "Commit") moved to row 66.

What JetBrains Client shows for vcs-demo with one changed file (fable's screenshot, row 72's
`client-b3.png`):

```
Commit
[refresh] [rollback] [update] [shelve] [show diff] | [expand all] [collapse all]
v [ ] Changes  1 file
      [ ] Main.java  src/demo          <- name in the "modified" blue, folder in grey
> [ ] Unversioned Files  6 files
------------------------------------------------------------
[ ] Amend  last commit v
+--------------------------------------------+
| Commit Message                             |
+--------------------------------------------+
[Commit] [Commit and Push...]            [gear]
```

## Part 1: the changes list is blank

The Commit tool window's content is a Lux panel. Its upper half is a local control the client draws
itself: `BeSplitComponentControl` with `placeId = "ChangesView"` (IntelliJ
`ChangesViewSplitComponentBinding`, `platform/vcs-impl/shared/.../ChangesViewId.kt`). Ideate's
`LuxPanelHost.kindsOf` draws only `placeId == "BuildTree"` and logs the rest: `Lux panel 3: no
drawing for local control BeSplitComponentControl`.

JetBrains Client's side: `ChangesViewSplitComponentProvider.createComponent` →
`FrontendCommitChangesViewWithToolbarPanel`, fed by three fleet RPC APIs (all keyed by the kernel
`ProjectId`, JSON `{"id": <kernelProjectId>}` as `SearchKernel.projectId()` builds it):

| API (`com.intellij.platform.vcs.impl.shared.rpc.`) | Call | Gives |
|---|---|---|
| `ChangeListsApi` | `getChangeLists(projectId): Flow<List<ChangeListDto>>` | each list: `name`, `id`, `isDefault`, `changes` |
| `ChangeListsApi` | `getUnversionedFiles(projectId): Flow<List<FilePathDto>>` | `path`, `isDirectory` |
| `ChangesViewApi` | `getBackendChangesViewEvents(projectId): Flow<BackendChangesViewEvent>` | `InclusionChanged(inclusionState)`, `RefreshRequested(withDelay, refreshCounter)`, `SelectPath` |
| `ChangesViewApi` | `notifyRefreshPerformed(projectId, refreshCounter)` | answer to each `RefreshRequested` |
| `ChangesViewInclusionModelApi` | `add` / `remove(projectId, items: List<InclusionDto>)`, `notifyInclusionUpdateApplied(projectId)` | checkbox changes, and the answer to `InclusionChanged` |

Data, as kotlinx.serialization JSON (sealed classes carry a `type` with the class name):

- `ChangeDto` is `ChangelistChangeDto` (Git) or `PlainChangeDto`: `beforeRevision`,
  `afterRevision` (`ContentRevisionDto(revisionString, filePath: FilePathDto)`, either may be null),
  `fileStatusId` (e.g. `MODIFIED`, `ADDED`, `DELETED`).
- `FilePathDto(virtualFileId, path, isDirectory)`, path system-independent, e.g.
  `/Users/me/vcs-demo/src/demo/Main.java`.
- `InclusionDto` is `Change(changeId)` or `File(path: FilePathDto)`. `ChangeId` for Git is
  `ChangeListChangeId(changeListId, filePath)`; for others `NonChangeListChangeId(filePath,
  beforeRevision, afterRevision)`. The file path is the after revision's, else the before's.

Plan:

1. `LuxPanelHost.kindsOf`: `placeId == "ChangesView"` → new `PanelChangesView(bounds)` (a
   `PanelLocal`).
2. New `session/changes/ChangesViewClient.kt`, built like `buildtree/BuildTreeClient.kt` with the
   API stubs in `kernel/SearchKernel.kt` next to `BuildTreeApi`:
   - collects `getChangeLists` and `getUnversionedFiles` while a `PanelChangesView` is shown;
   - collects `getBackendChangesViewEvents`: `InclusionChanged` → the checked set, then
     `notifyInclusionUpdateApplied`; `RefreshRequested` → `notifyRefreshPerformed(counter)`;
     `SelectPath` → ignored (logged);
   - `setIncluded(items, included)` → `ChangesViewInclusionModelApi.add` / `remove`.
   - Publishes a `ChangesView` state (lists, unversioned files, included ids) in `SessionState`.
3. UI: in the Lux panel, at the local's bounds, a tree drawn with Ideate's existing tree row
   (as the Build tree does): one group per change list with changes (JetBrains Client shows the
   default list as "Changes"), then "Unversioned Files" (collapsed), each with
   `<name>  N file(s)`; a file row is checkbox, file icon, name in the file status colour
   (`FileStatus` colours from the theme: `FileColor`/`VersionControl.FileStatus.Modified` etc., as
   the Project tree already colours files), folder relative to the project root in grey. No
   grouping by folder (IntelliJ's default for this view is none, as the screenshot shows).
   Checkbox on a group sets all its rows.
4. Not now (written as pending rows): the toolbar row (refresh, rollback, …), double click → diff
   (row 69), the context menu, change list grouping options.

## Part 3: a stray editor tab `document--1338294968` and `Dummy.txt` in the status bar

The commit message box is an editor the backend creates inside the Lux panel (`BeEditorImpl`).
Its text control reaches `ClientSession` `documents.view` → `textControls.view`, and every control
that isn't `TextControlLocation.Console` gets `createEditSession`, which makes an editor tab.
JetBrains Client opens editor tabs only for `EditorTab` controls. Plan: log `controlId.kind` for
each control; make a tab only for `EditorTab` (an `Unknown` keeps today's behaviour until seen);
the others get no tab. The status bar's file follows the current tab, so `Dummy.txt` goes with it.
Check live which kind the commit message box has and write it here.
