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
