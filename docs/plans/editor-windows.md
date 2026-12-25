# Editor tabs in a window of their own (issue 738)

Open in New Window (⇧F4) shows a file in a second window of the system that has only editors and a
status bar. Step 1 is built: the windows' trees. Nothing of it is visible yet.

## What JetBrains Client does

Measured in JetBrains Client 263.7307.200 on macOS; [S]: read in the sources only.

| What | Value |
|---|---|
| ⇧F4 on a file | the tab stays in the main window and also opens in a new window |
| ⇧F4 again | one more window, also for the same file |
| size and place | 1200 × 800 dp at the main window's place + (100, 100): main (164, 75) → new (264, 175) |
| title | the file's path with `~` |
| from the top | title bar 29 dp, 2 dp, editors 740 dp, status bar 29 dp |
| status bar | only the file's widgets, e.g. `1:1`; no path |
| not there | main toolbar, navigation bar, tool windows |
| a file opened from outside the window | goes to the main window |
| a file opened from inside, e.g. Go to Declaration | the window with the focus [S: `FileEditorManagerImpl.splitters`] |
| a file opened from a window that shows only a diff | the main window [S: `getOrCreateCurrentWindow`] |
| X | closes the window and its tabs; the main window's tab stays |
| last tab closed | the window closes [S: `DockableEditorTabbedContainer.closeIfEmpty`] |
| terminal, diff | the tab moves instead, as these files forbid splits [S] |
| the main window's X | quits the whole client, the extra windows too, after the question whether to stop the backend |

Classes: `EditSourceInNewWindowAction` → `FileEditorManagerImpl.openFileInNewWindow` →
`DockManagerImpl.createNewDockContainerFor`; `DockableEditorTabbedContainer` has an
`EditorsSplitters` of its own, `DockWindow` is the frame.

## After a restart

| JetBrains Client ended by | Saved | After the restart |
|---|---|---|
| a kill | nothing | no extra window |
| the main window's X | the windows and their places | the window is back: same place, size and tab |

Both are in `config/workspace/<project id>.xml`, where Ideate already keeps the main window's tabs:

- `<component name="DockManager"><window id="1" …><content type="file-editors"><state>`, then the
  same `<leaf>` and `<splitter>` tree as in `FileEditorManager`.
- The place in `WindowStateProjectService`:
  `<state x="264" y="175" width="1200" height="800" key="dock-window-1">`; 1 is the window's id.

Ideate leaves both as they are, whatever it saves there
(`JetBrainsWorkspaceTest.savingKeepsTheExtraWindows`).

## How Ideate holds them

One `EditorsSplitters` for all windows, not one for each as in IntelliJ: the caret, the scroll place
and the composite are kept by the editor window's id, so the ids must come from one counter.

- `root` is the main window's tree, `docked` has a tree for each extra window ("dock"). Example:
  `root = Part(0)`, `docked = {3: Split(3, 4)}`, `windows = {0, 3, 4}`, `currentId = 4`: the focus is
  in the second half of dock 3. A dock's id is its first editor window's.
- What looks at all windows (closing, renaming, what is awaited) uses `windows`. What walks a tree
  (split, unsplit, Next Splitter, the opposite group) uses the tree its window is in.
- A dock is never empty: it goes with its last tab, and the focus goes to the main window.
- `closeFile`: a half left empty shows another file of its own tree; a dock that has none goes.

## Steps

1. Done: `EditorsSplitters.docked`, tested on the trees alone.
2. Desktop: ⇧F4 and the menus, a window per dock. The saved tabs and the saved screen take only
   `root`, so both need a current window there while the focus is in a dock.
3. The focus names the current window; popups, the find bar and shortcuts work in every window.
   Steps 2 and 3 become visible together. Closing a dock never loses text: tests for unconfirmed
   letters, a refused edit, and a connection lost while the focus is there.
4. Desktop: read and write the windows of a restart. A place outside all screens comes back onto a
   visible one. An entry that can't be read stays as it is, and the project opens without it.
5. Android: an activity per dock, when the app is in a window. On a phone or in full screen the
   action is off, and saved windows stay in the file without being opened.
6. Diff and terminal tabs move instead of staying.
