# Enable Preview Tab (issue 835)

Written 2026-12-28, 04:25 IST. IntelliJ's part is read from the public sources of 263.7307.200; nothing measured live yet.

## What IntelliJ does

The switch is `UISettings.openInPreviewTabIfPossible` (`OPEN_IN_PREVIEW_TAB_IF_POSSIBLE` in `ui.lnf.xml`), off by
default. It stands in Project's ⋮ > Behavior and in Settings > Editor Tabs.

| # | Rule | Where |
|---|---|---|
| 1 | A file opened without the focus while Project, Problems or Bookmarks has it is a preview. One click on A.java in Project: preview. Enter or a double click: normal tab | `EditorWindow.shouldReservePreview`, `OPEN_IN_PREVIEW_TAB` |
| 2 | With the switch on, one click opens the file even if Open Files with Single Click is off | `MyAutoscrollToSourceHandler` |
| 3 | A new preview goes where the last one is; the first one goes right of the selected tab | `EditorWindow.addComposite` |
| 4 | Every newly opened file closes the window's preview, also when it comes as a normal tab. Choosing an open tab doesn't | `EditorWindow.doTrimSize` |
| 5 | A file that is open as a normal tab stays normal | `addComposite` |
| 6 | A preview becomes normal when its file is modified, by a double click on the tab, Keep Tab Open, Pin Tab, or when the file is opened again with the focus | `fileUpdateChannel`, `doProcessDoubleClick`, `KeepTabOpenAction`, `setFilePinned` |
| 7 | The title is italic, the colour stays; the tooltip starts with *Preview Tab* | `applyTabColor`, `getFileTooltipText` |
| 8 | Split and drag give a normal tab in the new window; the tab a split leaves behind stays a preview | `EditorWindow.split`, `DockableEditorTabbedContainer` |
| 9 | Back and Forward open a preview as a preview | `IdeDocumentHistoryImpl` |
| 10 | A tab saved as preview comes back as one if the switch is on and it isn't pinned | `FileEditorManagerImpl` |
| 11 | Go to Declaration and the files the debugger stops in come as previews too | `EditSourceUtil`, `ExecutionPositionNavigator` |

The backend's open request (`OpenWithFocusRequest`) has no preview flag. Whether JetBrains Client does 11 has to be
measured there first.

## Decided

- The switch lives in Ideate's own settings (D118). Until the user changes it in Ideate, the value in `ui.lnf.xml` counts.
  Ideate doesn't write files of another program.
- The backend gets the value at the start, as from JetBrains Client, if there is a place for it.
- With the switch off nothing changes.
- On touch one tap is the single click and a double tap on the tab keeps it. The soft keyboard stays closed for a preview.

## Steps

(a) Project, the look, keeping a tab, splits, restoring. `EditorWindow` (`EditorsSplitters.kt`) gets one `preview` path beside
`pinned`; `WorkspaceTab.preview` is there already.

(b) Problems, Bookmarks, Go to Declaration, the debugger: after measuring in JetBrains Client, only what the client does.

Tests for (a): switch off; a preview is replaced in its place; typing keeps it at once, also while the backend hasn't
confirmed the letters; two windows each keep their own; pin, double click and Keep Tab Open; split; restore with the
switch on and off.

## Addendum (2026-12-28, 05:37 IST): (a) built and checked live

Checked on the desktop against 263.7307.200, a project in two halves:

| Step | Result |
|---|---|
| Option off, one click on Rect.txt | only selects the row |
| Option on, one click | the file opens in italics right of the selected tab, Project keeps the focus |
| One click on the next file | takes the place of the preview; the other half keeps its own |
| Double click on the row or the tab, Keep Tab Open in the tab's menu, Pin Tab, one typed letter | a normal tab; a pinned one goes to the front |
| One click on `module-info.class` under External Libraries | a preview too |
| Restart with a preview in each half and a library file as a normal tab in both | all tabs, their order and both previews are back |
| Restart with a library file as the preview beside a pinned tab | both are back |
| Option off, restart | the saved preview is a normal tab (rule 10) |

The restarts showed three faults, each fixed with a test:

- A kept tab stayed `preview="true"` in the workspace file and came back as a preview.
- The first text of a restored file counted as an edit and made the preview a normal tab.
- A restored library file first comes as `document-<id>` and gets its path later. It counted as a newly opened file and
  closed the preview (rule 4). Now a tab counts as new once it has its path. It also stood at the wrong place after
  that; it goes to its saved one now.

Not checked: touch (no device was free), whether a single frame flickers when a preview is replaced, Window | Editor Tabs >
Keep Tab Open, and what JetBrains Client itself sends at the start. A file that never gets a path doesn't close the
preview. Packages and the scope panes keep the single click option only. The tabs have no tooltips yet, so *Preview Tab*
(rule 7) is missing.

## Addendum (2026-12-28, 06:01 IST): the tooltip, Keep Tab Open, and what else opens a preview

The tooltip of a preview says *Preview Tab* and the path now (rule 7), see [editor-tabs.md](editor-tabs.md). Keep Tab Open
run through Find Action makes the preview a normal tab.

Measured in JetBrains Client with the option on, for part (b) of issue 835:

| How the file is opened | Tab |
|---|---|
| One click in Project, the window has the focus | preview |
| One click in Project, the window is in the background | normal |
| The debugger stops in a file that isn't open | preview (`ExecutionPositionNavigator`) |
| Go to Declaration | normal |

The client sends its value of the option to the backend at the start, and changes go both ways
(`ProjectViewPaneRemoteSettingsProvider`, `InitialFromFrontend`). Problems and Bookmarks have the same rule as Project in
the sources; not tried in the client.

## Addendum 2026-12-28 08:11 IST: a closed tab came back (issue 998)

`PreviewTabTest` failed about one run in four alone (12 of 50) and in most runs on a busy machine
(39 of 50). There were two causes.

1. **The test's wait ended too early.** A click on a file queues three steps one after the other on
   the rd thread before the client asks the backend for the file, and sends nothing until then.
   `FakeBackend.settle` only watched for messages, for two rounds, so it could end in between, and
   the backend then filled a tab the client hadn't asked for yet. It now also goes on while either
   scheduler has more queued.
2. **A fault in the app.** The tab goes at once when it is closed, but the file's document stays
   until the backend has answered. Anything that published it in that time, e.g. colours collected by
   `publishMarkupLater`, made the tab again. With previews: click B, then C before B has come. B's
   tab comes too late and is closed, comes back as a normal tab, and as a new tab it closes C, the
   preview in front. The same could happen to any tab the user closes. `ClientSession.closedFiles`
   now keeps such files without a tab until their document goes or a new editor of them comes.

Proof: 50 runs alone and 50 with ten at a time, no failure. Not checked live: the time between the
close and the backend's answer is too short to hit by hand.

## Addendum 2026-12-28 08:22 IST: part (b), the debugger

A file that isn't open and that the debugger stops in comes as a preview now, as in JetBrains Client.
A step within the file and a file that is open as a normal tab change nothing.

The rest of (b) needs no change:

| | Why |
|---|---|
| Go to Declaration | a normal tab in the client too |
| Problems | Ideate opens a file from there only with a double click or Enter, which gives a normal tab |
| Bookmarks | the backend draws the window and opens the file itself; its request says nothing of a preview |
| The option's value for the backend | sent at the start and at each change since part (a) |

Checked live at 08:33 in the desktop app: with `Second.java` closed, the breakpoint opened it with its name in
italics and the line marked. A step into `println` selected `PrintStream.java`, which was open already, in its normal
tab. Not checked: touch, and how the change of files looks while stepping fast.

## Addendum (2026-12-28, 12:00 IST): the backend doesn't take the option

The table above says the option is sent to the backend. It is, but with the project's id, and the backend ignores it that way.
Read inside a running backend after joining, with the option on in Ideate: `false` with the project's id, `true` without one.
`UISettings` belongs to the application, so its changes travel without a project. Nothing is wrong on screen, as Ideate decides
by itself which tab is a preview. Not fixed yet: `#1011`. Not checked: a change made after the project has opened.

## Addendum (2026-12-28, 12:15 IST): the backend takes the option now (issue 1011)

`UISettings` goes without a project id now. Read inside a running backend: `true` after joining with the option on, `false`
after switching it off while connected, `true` after switching it on again.

Nothing on screen changes by it. Tried in the desktop app after each change of the option:

| | Option on | Option off |
|---|---|---|
| One click in Project | a preview, in the place of the one before | only selects the row |
| Typing in the preview | keeps the tab | |
| Double click in Project | a normal tab | a normal tab |
| Go to Declaration to a file that isn't open | a normal tab, and the preview closes (rule 4) | a normal tab |
| The debugger stops in a file that isn't open | a preview, in the place of the one before | a normal tab |

No tab came twice, and no other tab closed. Not checked: touch, and two clients on one backend.
