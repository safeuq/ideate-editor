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

## Addendum (2026-12-01, 01:17 IST): built

Parts 1 and 3, checked live against a Mac backend with a git project (one commit with
`src/demo/Main.java`, then Main.java changed and untracked files added).

Part 1, the changes list:

- The three APIs answer as the table above says. The JSON uses kotlinx's `type` with the full
  class name, nested classes with a dot. First value of each flow (shortened):
  - `getChangeLists`: `[{"name":"Changes","comment":"","id":"c6da655e-…","isDefault":true,
    "changes":[{"type":"com.intellij.platform.vcs.impl.shared.rpc.ChangelistChangeDto",
    "beforeRevision":{"revisionString":"2ecff64…","filePath":{"virtualFileId":{"serializedValue":
    "RErg…"},"path":"/…/vcs-demo/src/demo/Main.java","isDirectory":false}},
    "afterRevision":{"revisionString":"","filePath":{…}},"fileStatusId":"MODIFIED"}]}]`. The
    local after revision has an empty `revisionString`.
  - `getUnversionedFiles`: `[{"virtualFileId":{"serializedValue":"RErg…"},
    "path":"/…/vcs-demo/.idea/.gitignore","isDirectory":false}, …]` (8 files: the 3 added
    ones and the backend's own `.idea` files).
  - `getBackendChangesViewEvents`: `{"type":"com.intellij.platform.vcs.impl.shared.rpc.
    BackendChangesViewEvent.InclusionChanged","inclusionState":[]}` at once, nothing checked.
- Ticking Main.java sends `ChangesViewInclusionModelApi.add` with
  `[{"type":"….InclusionDto.Change","changeId":{"type":"….ChangeListChangeId",
  "changeListId":"c6da655e-…","filePath":"/…/Main.java"}}]`; the backend accepts it: the Commit
  panel shows "1 modified" next to Amend and Commit becomes the default button.
- Rows: `Changes  1 file` (open), `Main.java  src/demo` in the modified blue,
  `Unversioned Files  8 files` (closed), check boxes on all three. The folder is relative to
  the Project tree's root node's path.

Part 3, the stray tab:

- The commit message box's text control has kind `Unknown` and an in-memory document
  (`RdFileIdInMem`); a file opened in the editor (Main.java) has kind `EditorTab`. So the plan's
  "Unknown keeps the tab" would have kept the stray tab: only `EditorTab` makes a tab now.
- An edit session alone was not the only way in: `publishDocument` made a tab for any document
  with text. Documents whose control is not a tab are now kept out of it (`untabbedDocuments`),
  like other projects' documents.
- After: no `document-…` tab, and the status bar no longer shows `Dummy.txt`.
- The message box itself is a local `BeEditorImpl` in the Lux panel, which Ideate does not draw
  (`Lux panel 1: no drawing for local control BeEditorImpl`), before and after this change. A
  click focuses it (blue border, Commit becomes the default button), but typed text does not
  show. Drawing it is separate work.

## Addendum (2026-12-01, 01:22 IST): fable's review of 13c24be

- Bad JSON from a kernel flow: before, a `requireNotNull` in `parseChangeLists`, `changeOf` or
  `onEvent` threw inside the flow's collector. `SearchKernel.inKernel` caught it and logged
  `Changes: java.lang.IllegalArgumentException: No id in {…}` without the flow's name, and that
  flow stopped collecting for good (the session itself went on). Now `ChangesViewClient.guarded`
  catches it per value and logs `ChangesView getChangeLists: No id in {…}`; the bad value is
  skipped and the flow keeps collecting.
- The grey of the folder and file count is no longer a hard-coded `0xFF73767C` in the session
  layer: `TextFragment.secondary = true`, and the tree draws it in `Islands.textSecondary`.
- "Sideways with no `IdeateToolWindowLayout`" is covered by
  `SavedLayoutTest.aBottomWindowRestoredNarrowStaysOpen`: it restores in `ScreenLayout.COMPACT`
  from a layout saved by `savedLayout(…)`, which never sets `ideate`, so the file has no
  `IdeateToolWindowLayout` component.
- Text controls other than Console and EditorTab get no tab (the JetBrains Client rule). The log
  line `Text control for document …: kind …` is how to notice a kind that should have had one:
  check it first for the diff viewer (row 69), decompiled files and scratch files.

## Addendum (2026-12-01, 01:34 IST): row 83, the commit message box (plan)

What JetBrains Client shows: an editor box with the grey hint "Commit Message" (client-b3.png); typing
goes into it and Commit uses it. In Ideate the box is a frame with nothing in it, and typed text
doesn't show.

What the backend sends (seen with row 63):

| Piece | Value |
|---|---|
| Lux panel local control | `BeEditorImpl(editorId: TextControlId)`, plus `settings: IProperty<BeEditorSettings>`, `scrollPaneCustomization`, `contextMenuGroupId`, `transferAllKeyEvents`, `keyEvent: ISignal<BeKeyEvent>` (javap, intellij.rd.ide.model.generated.jar, client 263.7307.200) |
| Its text control | in `documentsModel.documents[documentId].textControls`, kind `Unknown`, an in-memory document (`RdFileIdInMem`); since row 63 it gets no tab and no edit session (`untabbedDocuments`) |

The `editorId` of the `BeEditorImpl` is the `TextControlId` key of that text control: the two meet there.

Plan:

1. `LuxPanelHost.kindsOf`: `BeEditorImpl` → new `PanelEditor(editorId: TextControlId, bounds)`.
2. `ClientSession`: a non-tab text control that a `PanelEditor` names gets an edit session but no
   tab. Keep it out of `state.editors` (tabs) and publish it in a new
   `SessionState.embeddedEditors: Map<String, EditorFile>`, keyed by a stable string of the text
   control id (e.g. the kernel editor id when it is a `KernelAwareTextControlId`, else
   `controlId.toString()`).
   - Open question, to settle first: `EditorIdentity.of` needs a file id and a project id
     (`RdDocumentIdWithFileId`, `KernelAwareTextControlId.projectId`) to build the
     `RdFileEditorId` the edit requests carry. Log the classes of `documentId` and `controlId`
     for the commit message box and check whether `RdFileIdInMem` works there. If the requests
     need a file editor id that an in-memory document doesn't have, find what JetBrains Client
     sends for it (its `FrontendTextControlHost` / request executor) and write it here before
     building on.
3. UI: `LuxDialogView` draws an `EditorView` at the `PanelEditor` bounds, with a new
   `EditorKind.EMBEDDED`: no gutter, no line numbers, no breadcrumbs, the editor's own background,
   caret and typing as the main editor. When the text is empty, the hint from
   `BeEditorSettings` (if it carries one; else "Commit Message", as JetBrains Client shows) in
   the grey hint colour.
4. Focus: a tap focuses this editor; keys go to its edit session. The Lux panel must not also take
   the keys (`acceptsText` / `event`).

Checks: type "Fix the greeting", the box shows it; tick Main.java; Commit enables and, when pressed,
commits (`git log` in vcs-demo shows the message). Then Amend's text.

## Addendum (2026-12-01, 01:52 IST): row 83 findings

The open question of step 2, settled before building.

What the backend sends for the commit message box (logged live, backend 263.7307.200 on vcs-demo):

| Piece | Value |
|---|---|
| `documentId` | `RdDocumentIdWithFileId(fileId = RdFileIdInMem(descriptor = "08e9bdd2-5703-4b4d-b5a9-9921ebdac3f6"))` |
| `controlId` | `KernelAwareTextControlId(kernelEditorId = "1j70qrc21lvfadohcusr", documentId = the same, tabIndex = 1, kind = Unknown, clientId = "…-1796070018022", projectId = RdProjectId("23888a6f-…:3Mq9…"))` |

So the file id (an in-memory one) and the project id are both there. Only the file editor id is missing:
there is no composite for this editor.

What JetBrains Client sends when there is no file editor (`RdCmdModelSupport`, intellij.rd.platform.jar,
javap; `RdCmdModelSupport.toModel(FileEditor?)`):

| Focused file editor | `RdFileEditorIdStrict` sent |
|---|---|
| none (`null`), e.g. the focus is in the commit message box | `RdFileEditorIdStrict(id = null, false)` |
| `UnknownFileEditor` | `RdFileEditorIdStrict(null, true)` |
| a file editor with no id | `RdFileEditorIdStrict(null, true)` |
| Main.java's text editor | `RdFileEditorIdStrict(RdFileEditorId(composite, "text-editor", 1), false)` |

The rd model allows these nulls (no `checkNotNullParameter` for them in the generated constructors):
`RdFileEditorIdStrict.id`, `RdPatchCmdStart` / `RdPatchCmdFinish` project and group id, `RdUndoMeta.undoProjectId`.
A document group id is `RdDocGroupId(fileId)` from `FileDocumentManager.getFile(document)`, so the in-memory
file id works there too. Typing itself (`RdTypeKeyRequest(char, editorId, patch)`) needs only the text control id.

So no new request type is needed. Built:
- `EditorIdentity.fileEditorId` is nullable and `fileId` is its own field. For a text control whose kind is not
  `EditorTab`, `EditorIdentity.of` gives `fileEditorId = null`, `fileId` from the document id. Undo meta then
  carries `RdFileEditorIdStrict(null, false)`, and the action timestamps leave out `FileEditorTimestampModel`.
- `BeIdeaEditorSettings` (the only `BeEditorSettings`) has no hint field, so the box's hint is always
  "Commit Message".

Live result (port 5999, vcs-demo): typed "Fix the greeting", the backend took every key (no out-of-step or
not-applied log lines), and Commit with Main.java ticked made commit `Fix the greeting`.

Still open: once the box has had the focus, the status bar's breadcrumbs show `Dummy.txt` (the backend now
treats the in-memory editor as selected; the same name as Part 3). Not handled in row 83.

## Addendum 2026-12-01 05:21 IST: row 84, part-ticked group, selection, Select Path

Plan and what was built:
- A group with some of its files ticked shows IntelliJ's part-ticked box (`checkBoxIndeterminateSelected.svg`,
  copied from the expUI dark icons into `IconJar`). `TreeNode.partlyChecked` is set by `changesTree` when
  some, but not all, of the group's files are included. The box uses `triStateToggleable`
  (`ToggleableState.Indeterminate` for that case); a click on a part-ticked group ticks all its files, as
  IntelliJ's `CheckboxTree` does.
- A tap on a row selects it (`ChangesViewClient.select`, `ChangesView.selected`). Enter or F4 on a file row
  opens the file, as JetBrains Client's Jump to Source. Double click does the same until row 81 makes it open
  the diff.
- `BackendChangesViewEvent.SelectPath(ChangesTreePath(filePath, changeId))` selects that file's row and opens
  the group it is in. Covered by `ChangesViewClientTest`; not seen live, since it needs the backend to send it
  (e.g. "Select in Commit").
- `setIncluded` logs `Changes view: include N of M files`.

Finding: the box did not "stop getting clicks". My test clicks missed it. I turned screenshot crops into
window points with `sips --cropOffset 60 40` read as x 60, y 40, but sips takes the Y offset first. Every point
was 10 dp off, so the click landed on the row and selected it. The semantics tree from the compose-hot-reload
MCP (`get_semantic_tree`) gives the box's bounds in pixels (Main.java's box: x 168..200, y 180..212, so dp
92,98). Clicked there, the box ticks and unticks, on the old `toggleable` and on `triStateToggleable`. Nothing
tonight broke clicks in Lux panels; the Project tree's chevron also works when hit.

Live result (be33, port 5994): Main.java ticked and unticked; one unversioned file ticked showed the group
part-ticked; a tap on modules.xml selected it and F4 opened it in a tab.

## Addendum 2026-12-01 05:34 IST: row 80, the toolbar above the changes list

What JetBrains Client does (IntelliJ 263 sources, and javap of the vcs backend.split jar):
- `ChangesViewPanel` puts an `ActionToolbar` for the group `ChangesViewToolbar.Shared` above the tree, in the
  place `ActionPlaces.CHANGES_VIEW_TOOLBAR` = `"ChangesViewToolbar"`. The group holds the backend's
  `ChangesViewToolbar` (Refresh, Commit, Rollback, Show Diff, Changelists, Shelve Silently), View Options, a
  separator, then Select File, Expand All and Collapse All.
- The tree's selection reaches backend actions as the custom data key
  `VcsTransferableDataKeys.CHANGES_VIEW_SELECTION` (`ChangesViewSelection`, JSON through
  `ChangesViewSelectionDataContextSerializer`). On the backend, `VcsBackendTransferableKeysRule` turns it into
  `CHANGES`, `CHANGE_LISTS`, `FILE_PATHS`, `VIRTUAL_FILES`, `VIRTUAL_FILE_ARRAY`, `NAVIGATABLE(_ARRAY)` and
  `CHANGE_LEAD_SELECTION`.

Example of what Ideate sends with Main.java selected:

```
{"selectedChangeListsIds": [],
 "selectedPaths": [{"selectionPath": {"filePath": {"virtualFileId": …, "path": "/…/demo/src/Main.java", "isDirectory": false},
                                      "changeId": {"type": "…rpc.ChangeListChangeId", "changeListId": "…", "filePath": "/…/demo/src/Main.java"}},
                    "exactlySelected": true}],
 "leadSelection": {"virtualFileId": …, "path": "/…/demo/src/Main.java", "isDirectory": false}}
```

A selected list sends its id with its files as `exactlySelected: false`. The Unversioned Files row sends its
files the same way. With nothing selected, all three fields are empty.

Built:
- `ClientSession.refreshChangesToolbar` loads the group through `ActionMenus.show`, with `ProjectTimestampModel` and
  `CustomDataTimestampModel` (`TOOL_WINDOW_ID` = `"Commit"` and the selection). The menu entries become
  `SessionState.changesToolbar` and are drawn by `ToolWindowToolbar` above the list, inside the bounds the
  backend gave the changes view. The toolbar loads again when the list opens, when the selection changes and after
  each item runs.
- The backend hides Expand All, Collapse All and Select File here, because it has no tree. Ideate adds Expand All
  and Collapse All on its own tree (`ChangesViewClient.expandAll` / `collapseAll`). Select File is left out.
- `ChangedFile.treePath` keeps the `FilePathDto` JSON exactly as the backend sent it, so the `virtualFileId`
  round-trips.

Live result (be33): with nothing selected, Show Diff and Shelve are disabled; selecting Main.java enables them.
Show Diff opened Main.java's diff tab. Rollback opened the backend's "Rollback Changes" dialog with Main.java ticked,
and Close left the file as it was. Refresh ran. Expand All opened both groups and Collapse All closed them.
Shelve was not run, to keep the demo change.

Left as it is: in a narrow window the row scrolls sideways (`ToolWindowToolbar`); IntelliJ moves the overflow into
a "»" menu. Row 81 (double click → diff) can run the same `Diff.ShowDiff` with this selection.

## Addendum 2026-12-01 05:37 IST: row 82, the changes list's context menu

`CommitChangesViewWithToolbarPanel.initPanel` installs `ChangesViewPopupMenuShared` as the tree's popup. In
JetBrains Client its backend items read the same `CHANGES_VIEW_SELECTION` custom data as the toolbar (row 80).

Built: a right click or long press on a row selects it, then `ClientSession.changesMenu` asks for
`ChangesViewPopupMenuShared` at place `ChangesViewPopup` (`ActionPlaces.CHANGES_VIEW_POPUP`). The context is
`changesContext()`, which the toolbar now shares. The menu shows through the existing `ContextMenuArea` /
`SessionState.contextMenu` path, as the Project tree's does. Long press is `ContextMenuArea`'s own.

Live result (be33, Main.java): the menu listed Commit File…, Rollback…, Move to Another Changelist…, Show Diff,
Show Local Changes as UML, Jump to Source, Copy Path/Reference…, Delete…, Add to VCS, Create Patch…, Copy as Patch,
Shelve Changes…, Refresh, Local History, Git, Run/Debug 'Main.main()' (disabled), More Run/Debug, Helm (disabled)
and Show Affected Tests. Jump to Source (`ChangesView.EditSource`) brought Main.java's tab to the front.

## Addendum 2026-12-01 05:40 IST: row 81, a double click on a file row shows its diff

JetBrains Client's double click (`CommitChangesViewWithToolbarPanel`'s input handler, IntelliJ's default "Show diff
on double click") sends the selection with `ChangesViewDiffApi.notifySelectionUpdated`, then asks
`ChangesViewDiffApi.performDiffAction`. Ideate does not bind that API. Instead, a double click selects the row and
`ClientSession.changesShowDiff` runs the backend's `Diff.ShowDiff` at the toolbar's place with the row 80
selection context. That is the same thing the toolbar's Show Diff does, and that was already checked live. Enter and
F4 still open the file. A double click on a group row still opens or closes it (`ProjectTreeView`'s new
`onDoubleClick` applies only to rows without children).

Live result (be33): a double click on Main.java ran `Diff.ShowDiff` and opened its diff tab, with row 69's change
colours.

Testing note: the agent MCP's `click` with `count: 2` sends both presses at the same instant, and Compose's
`detectTapGestures` ignores a second down less than 40 ms after the first release (`doubleTapMinTimeMillis`). Two
`click` calls about 150 ms apart make a double click.

## Addendum 2026-12-01 06:38 IST: the changes tree's offsets against JetBrains Client (pending row 100)

Compared with JetBrains Client's Commit tree (fable's row72/client-b3.png; its scale worked out from the 16 dp box as
about 1.11 px per dp) and ui's d69b shot. Three differences, all fixed in `ProjectTreeView` / `changesTree`:

| What | JetBrains Client (dp) | Ideate before | Ideate now (from semantics bounds) |
|---|---|---|---|
| Check box | IntelliJ's 24 dp `laf/checkBox.svg` (a 16 box, 4 from each edge), `ChangesTreeCellRenderer` puts it WEST of the text | the same icon drawn at 16 dp: a box of about 11 | drawn at 24 dp: box 16 |
| Box right edge → group name ("Changes") | 7.9 | about 26: an empty 16 dp icon slot | 8 (no icon, no slot, as `ColoredTreeCellRenderer`) |
| Box right edge → file icon | about 8 | 6 | 8 |
| File row's box under the group's | 19.1 | 19 | 19 |
| Chevron centre → box | 15.8 | 15 | 15 |
| Default change list name | bold (`ChangesBrowserChangeListNode.render`, `REGULAR_BOLD` when `isDefault`) | regular | bold (Inter SemiBold, as the rest of Ideate's bold UI text) |

The rule "no icon, no icon slot" is in the shared row code, so it also holds for any other tree row without an icon.
"Unversioned Files" is not bold, as in the client. Full jvmTest: 436 total / 432 passed / 4 skipped / 0 failed.

## Addendum (2026-12-01, 06:33 IST): row 87, breadcrumbs and caret row in the commit message box

- **Breadcrumbs showing `Dummy.txt`: Ideate's own doing.** `ClientSession.refreshBreadcrumbs` builds
  the nav bar context from `selectedEditSession()`, which returns the commit box's session while
  `focusedEmbedded` is set. So the backend is asked for the box's in-memory file. JetBrains Client
  keeps the file's breadcrumbs (e.g. demo > src > demo > Main) while the box has focus. Two rules
  from IntelliJ's nav bar:
  - `NavBarVmImpl` (platform/navbar/frontend/src/vm/impl/NavBarVmImpl.kt:50) takes new items only
    when the list is not empty, so an empty answer keeps the bar as it was.
  - The status bar's bar follows the editor of the selected file tab, not a text field.

  The fix: breadcrumbs always use the selected file tab's session (`mutableState.value.selectedEditor`),
  never the embedded box. `selectedEditSession()` stays as it is for actions, which do need the box's
  context. An empty answer keeps the previous crumbs.
- **Caret row.** `EditorTextField` turns the caret row off (`editor.getSettings().setCaretRowShown(false)`,
  EditorTextField.java:711 and :764), so the commit box (`EditorKind.EMBEDDED`) draws no
  `CARET_ROW_COLOR` band and no caret-row line number colour.
## Addendum 2026-12-01 06:48 IST: the other trees after row 100's shared row change

Checked live on be33 with the row code before and after 2892929 (semantics bounds, px at 2x): Project tree (folder,
file and root rows), Structure tree (file, class and method rows) and the Build tree (build, file and message rows)
did not move; every one of their rows has an icon, and for such a row the code gives the same x as before. One row
kind moved, as intended: the Problems File tab's group row with Group by Inspection ("unused", "UnnecessaryModifier")
has no icon, so its text now starts in the icon column (232 px, where the sibling "Cannot resolve symbol 'gre'" row
has its icon) instead of after an empty icon slot (270 px). IntelliJ's `ProblemsViewGroupNode.update` only adds text,
so `ColoredTreeCellRenderer` leaves no slot there either.

## Addendum (2026-12-01, 09:22 IST): plan for toolbar overflow (row 97)

**What IntelliJ does.**
- **Layout:** `AutoLayoutStrategy.doCalculateBounds` (editor-ui-api, toolbarLayout) places buttons left to right while each fits.
  - Every button but the last must also leave room for the expand icon `AllIcons.Ide.Link` (`ide/link.svg`, 12 × 12, a double chevron »).
  - From the first button that doesn't fit, it and all later ones are hidden.
- **The » area:** `ActionToolbarImpl.calculateAutoPopupRect` makes the strip from the last shown button's edge to the toolbar's end. `paintComponent` draws `ide/link.svg` at that strip's right end, centred vertically, 1 px in.
- **Click anywhere in that strip** (`showAutoPopup`):
  - horizontal: a popup holding a `PopupToolbar` of the WHOLE group, laid out in one row (`NOWRAP_STRATEGY`), at the toolbar's own screen position (right-aligned for a right-anchored tool window). Not focusable; closes on a click outside or when one of its actions runs.
  - vertical: only the hidden buttons, placed so the popup's bottom meets the toolbar's bottom.

Example, a Commit toolbar of 8 buttons (24 dp each) in a 150 dp wide window with 7 dp side padding: 136 dp fit. Buttons 1–5 take 120 dp, button 6 would end at 144 > 136 − 12, so buttons 6–8 are hidden and » sits in the 16 dp left over.

**Names:** in ui/ToolWindows.kt `ToolWindowToolbar`:
- Replace `horizontalScroll` / `verticalScroll` with a `Layout` that measures each entry, places the ones that fit by the rule above, and reports the first hidden index (`firstHiddenIndex`, a state).
- When something is hidden, an `ExpandStrip` fills the rest: a clickable box with `ide/link.svg` (through `LocalIcons.current.painter`) at its end.
- A click opens an `AppPopup` (the existing popup component), not focusable, holding a `ToolWindowToolbar` of all entries (horizontal) or of the hidden ones (vertical), with no overflow inside it.
- A click on one of its buttons runs the entry and closes the popup.
- **Test:** `ToolbarOverflowTest` on a pure `fitCount(widths: List<Int>, available: Int, expandWidth: Int): Int`. It checks the example above (8 × 24 in 136, expand 12 → 5), all fitting (no expand reserved for the last one) and nothing fitting.

## Addendum (2026-12-01, 09:26 IST): toolbar overflow built (row 97)

Built as planned in `ToolWindowToolbar`. It uses `fitCount` (test `ToolbarOverflowTest`), a `Layout` in place of the scrolls, the » strip with `ide/link.svg`, and a non-focusable `AppPopup` whose toolbar has `overflow = false`; running an entry closes it.

Live:
- Commit at about 150 dp shows 5 buttons and »; the popup shows all 7 buttons and the separator in one row. Expand All from the popup ran and closed it.
- Wide, there is no ».
- The short vertical Problems toolbar shows two buttons and »; its popup holds the 3 hidden buttons, with the bottoms lined up.

Left out: right-aligning the popup for a right-anchored tool window (`showAutoPopup` does). It is marked `ponytail:` if not already, and comes when a right-side tool window has an overflowing toolbar.

## Addendum (2026-12-24, 11:30 IST): Enter and Show Diff in the changes list (issue 636)

Double click, Enter and Show Diff on a file show the list's one "Commit" diff preview, by `ChangesViewDiffApi.performDiffAction` instead of the backend's `Diff.ShowDiff`. F4 still opens the file. Details are in `diff-viewer.md`.

## Addendum (2026-12-24, 16:20 IST): order and icons of the changes list (issues 639, 641)

**Order.** The backend sends change lists and files in no order; `TreeModelBuilder` sorts them in the client. Files:
`ChangesComparator` (flattened), by name with `FileNameComparator`, then by path with
`HierarchicalFilePathComparator.NATURAL`. Lists: the default one first, the others by name. `parseChangeLists` and
`parseUnversioned` do the same, so the diff preview's "1/3 files" and Compare Next File follow the order on screen.

| | Example |
|---|---|
| Sent by the backend | `data.xml`, `Changed10.java`, `ChangedC.java`, `ChangedA.java`, `ChangedB.java` |
| Shown | `Changed10.java`, `ChangedA.java`, `ChangedB.java`, `ChangedC.java`, `data.xml` |

**Icons.** `ChangesBrowserNodeRenderer.setIcon` → `VcsUtil.getIcon` → `ProtocolVirtualFileIconProvider`, which asks
the backend (`VfsModel.getFileIcon`, flags 0) when a row is painted. Ideate asks the same when a file's row comes on
screen (`ClientSession.fetchFileIcon`), once per file, with `RdFileIdOld("file", path)`. The icon can come after the
row, so the rows are built again when it does (`changesListTree`).

**Left:** a deleted file has no icon on the backend. JetBrains Client then takes the one of the file type by the
file's name (`FileTypeManager.getFileTypeByFileName`), from its own plugins. Ideate has no list of file types and
shows the text icon.

## Addendum 2026-12-24 16:21 IST: ticks made in the diff (issue 704)

A tick made in the diff neither showed in the changes list nor counted for Commit, which answered "Select files to commit". Two calls of JetBrains Client were missing:

| Call | Who makes it in JetBrains Client | What it does |
|------|------|------|
| `ChangesViewApi.synchronizeInclusion(projectId)` | `CommitChangesViewWithToolbarPanel.refreshView`, at the end of every refresh | Gives the backend's `PartialCommitInclusionModel` its change lists. Without them it finds no file for a tick and drops it. |
| `PartialChangesApi.partialChanges(projectId)` | `PartialChangesHolder` | Streams `RangesUpdated` (a file's changes, each with its change list and `Included`, `Excluded` or `Partial`) and `TrackerRemoved`. |

Ideate calls the first after each load of the lists and before it answers `RefreshRequested`. From the second a row gets its tick (`ChangesViewDelegatingInclusionModel.getInclusionState`) and its text (`PartialCommitChangeNodeDecorator`):

| Changes of the file ticked | Check box | Text after the folder |
|------|------|------|
| 0 of 2 | empty | none |
| 1 of 2 | half | `1 of 2 changes`, grey italic |
| 2 of 2 | ticked | none |
| the only one of this list, one more in another list | ticked | `1 of 2 changes` (the second number counts all lists, as in IntelliJ) |

**A file in two change lists.** A row was known by its path, so with `ChangedB.java` in `Changes` and in `Later` a tick on one row ticked both, and an action on the selected row got the first list's part. A row is now known by `ChangedFile.key`, e.g. `<list id>:/p/src/ChangedB.java`; an unversioned file's key is its path.

Checked live in a scratch repository, each time with `git show`:

| Ticked | Committed |
|------|------|
| one of two changes of B in the diff only, and C in the list | that change and all of C |
| one change of A in Unified, with Amend | the last commit plus that change |
| B's part in `Later`, not the one in `Changes` | only Later's part |
| a first tick in the diff, Commit clicked right after it | nothing, "Select files to commit" |
| B unticked in the list, Commit clicked right after it | nothing, "Select files to commit" |

The last two are one try each on a backend on the same machine. A tick in the list goes over the kernel's connection and the click on Commit over the other one, so nothing keeps their order on a slow connection: with the list's tick held back by 2 s, a file unticked just before Commit was committed (issue 709, open). JetBrains Client sends the tick by the same call.

## Addendum 2026-12-24 16:45 IST: Commit waits for the ticks (issue 709, D67)

Two connections, no order between them:

| Input | Goes over | Its answer |
|------|------|------|
| tick in the changes list | the kernel's (`ChangesViewInclusionModelApi.add` or `remove`) | the call returns after the model changed; `InclusionChanged` brings the new state |
| tick in a diff's gutter | the other one, as an action | the answer to the action's run |
| box over a diff's side | the other one, as a click | none; the box changes its icon |
| Commit, Commit and Push, Amend | the other one, as a click at a point of the painted panel | - |

A tick is open until its answer. Commit waits while one is open, or while the ticks shown are not those of the last `InclusionChanged` (`ChangesViewClient.hold`).

- **What waits:** a press or key in the panel that has the changes list, with the rest of that click, and the actions in `TICK_ACTIONS`. Those are the actions in IntelliJ's sources that read the commit workflow or the inclusion model. Rollback is one of them: `RollbackAction` takes the ticks instead of the selection where IntelliJ prefers check boxes. Typing in the message and all other actions go on; otherwise Enter would fall behind the letters.
- **What doesn't:** Move to Another Changelist, Show Diff and Create Patch from Changes take the selected row, which is sent with the action.
- **The click's place:** the line about the wait takes its room from the list's rows, so nothing the backend painted moves. If the panel, its size or the place of its list or message box differs when the wait ends, the click is dropped.
- **Two quick clicks on the box over a side:** the box is locked until its first answer.

Checked live in a scratch repository with `git show`; the tick in the list was held back in a test build:

| Tried | Result |
|------|------|
| before this change: 2 s, a file unticked, Commit | the unticked file was committed |
| 2 s, a file unticked, Commit | the line shows, then only the other file is committed |
| 8 s, a file ticked, Commit twice | after 5 s "Nothing was committed", the tick is off; at 8 s it comes on, nothing is committed |
| one of two changes unticked in the diff, Commit at once | only the other change |
| the box over the side ticked, Commit at once | nothing; the backend refused. By the sources its commit panel learns of a tick only after the client has confirmed `InclusionChanged` (`notifyInclusionUpdateApplied`), so a click before that is refused |
| Rollback on `ChangedB.java` in the list `Later`, with another part of it in `Changes` | the dialog lists only `Later`; only its line was undone |

Not checked live: a connection that is really lost, a panel that changes during the wait, a click by finger, Shelve and Move on a split file (by test only).

## Addendum 2026-12-24 16:52 IST: two more live checks (issues 704, 709)

| Tried | Result |
|------|------|
| a tick held back by 4 s, Commit, the connection cut while it waits, back after 15 s | after 5 s the click is dropped; after the reconnect the late tick shows and nothing is committed |
| Shelve on `ChangedB.java` in the list `Later`, with another part of it in `Changes` | the dialog and the shelf's patch have only `Later`'s line; Unshelve brings it back, the other part stays as it was |

## Addendum (2026-12-24, 18:59 IST): the icon of a deleted file (issue 711)

The backend has no icon for a deleted file, and Ideate has no list of file types. The row now shows the icon that the backend
sent for another file with the same extension (`fileTypeIcons`):

| Deleted file | Icon | From |
|---|---|---|
| `gone.xml` | `expui/fileTypes/xml.svg` | e.g. `pom.xml` in the Project tree |
| `Gone.java` | `expui/fileTypes/java.svg` | fixed: an existing Java file's icon is a class or an interface, not the file type |
| `gone.zig`, no other such file seen | `expui/fileTypes/text.svg` | nothing to take it from |

A file that exists shows the same icon until its own one arrives. JetBrains Client knows more: it asks its plugins
(`FileTypeManager.getFileTypeByFileName`), which also know names without an extension, e.g. `Dockerfile`.
