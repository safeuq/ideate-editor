# Editor tabs in a window of their own (issue 738)

Open Tab in New Window (⇧F4) shows a file in a second window of the system that has only editors and
a status bar. Steps 1 to 4 are built: it works on the desktop, and the windows come back after a
restart. Android has none (D96).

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

### Closing

| What the user does | JetBrains Client |
|---|---|
| X of an editor window | closes at once, without a question |
| ⌘Q in an editor window | one question for the whole app: "Stop the IDE Backend or Keep It Running" |
| X of the main window | the same question |
| Cancel in it | every window stays |
| a task runs in the client itself | its own question comes first [S: `confirmExitIfNeeded`] |

No window closes before the answer (`CloseProjectWindowHelper` → `canExit` →
`askUserAboutClosing`). Ideate does the same.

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

A second `<state>` with the screens in its key (`dock-window-1/0.33.1728.1084@…`) wins in JetBrains
Client as long as it is visible, so Ideate removes it when it writes the first one.

Ideate reads and writes the same entries (`JetBrainsWorkspace.readDocks`, `saveDocks`), so a window
left in one of the two apps comes back in the other:

- **Written when the session ends** (`ClientSession.stop`): on Quit, the main window's X and leaving
  the project. A killed app leaves the windows of its last clean end, as JetBrains Client does. A
  lost connection writes them too, because the session that takes over reads them from the file.
- **Read with the tabs** (`reopenEditors`). The windows are there at once, the texts follow. They wait
  until the main window is on screen (`EditorDockWindow`); shown before it, they would be behind it.
- **Places**: `ClientSession.dockPlaces` can be asked where each window is. They also bring a
  project's windows back to their places when its tab was hidden for a while. A place on a screen
  that is gone gives the place of a new window, beside the main one (`PlacedWindow.show`).
- **Left alone**: a window without an id, with other content than editors, or without a tab Ideate can
  show. It isn't opened, and saving keeps its entry. Android opens none and changes none
  (`OpenEditors.opensWindows`).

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

The one window the user works in isn't stored anywhere else: `EditorsSplitters.activeDock` is the
dock `currentId` is in, null for the main window. A window that gets the focus or a press makes its
last used editor window the current one (`currentIn`). From that follow:

- **Keys and actions**: `SharedByFrames.windowActions` passes each action to the window `activeDock`
  names. The menu bar on macOS is the same in every window and goes the same way.
- **Dialogs and popups** (`PopupOwners`): drawn by the window that was the active one when they
  opened, until they close. When a dock closes, its dialogs go to the main window, because the
  backend waits for the answer; its popups are cancelled, at the backend too.
- **Focus**: only the active window asks for it. A dialog of the backend, a tool window's shortcut or
  Go to Declaration bring the window they need to the front (`LocalBringToFront`).
- **Status bar**: a dock's has only `FILE_STATUS_WIDGETS`. The backend sends them for one file at a
  time, so a window without the focus goes on showing its last ones (`withOwnFile`).
- **Closing**: the X closes the dock's tabs one by one as their own X does. The text belongs to the
  document's edit session, not to the window, so unconfirmed letters are still sent.

On Android `OpenEditors.opensWindows` is false, and so is `ClientSession.canOpenInNewWindow`: the
action is off, and a file the backend wants in a new window opens as a tab.

### Dragging between the windows

`EditorTabDrag` is the one of issue 764 (`docs/plans/editor-splits.md`), one for each window. All of
them stand in `SharedByFrames.tabDrags`, the main window's under null.

**Finding the window under the mouse.** While a button is held, only the window of the press gets
the mouse, also outside its edges, so that window's drag asks the others. Each one keeps
`toScreen` and `fromScreen` from its root's `localToScreen`, in points of the screen without the
IDE's zoom. Example: the main window's content starts at (164, 75) on the screen and a dock's at
(0, 141). The pointer at (-100, 200) in the main window is at (64, 275) on the screen and at
(64, 134) in the dock. The order is `DockManagerImpl.findContainerFor`'s: the window the drag began
in, then the main one, then the docks. What lies in front isn't asked, there either, so where two
windows overlap the first in this order takes the tab.

- The window found (`over`) shows the place and does the drop. The drag in the window of the press
  goes on holding the picture and the Escape key; Escape in either window puts the tab back.
- The picture is a popup window on desktop, so it is seen outside Ideate's windows too.
- No window with editors there: `ClientSession.dropTabOutside` opens one, as large as the editors the
  tab left, its middle at the pointer, moved onto the screen (`createNewDockContainerFor`,
  `placeAround`). That goes for a drop over a tool window too, as in JetBrains Client.
- The last tab dragged out of a dock closes it. A file keeps its unconfirmed letters, a terminal its
  process and scroll place. With the copy key a file stays in its old window as well; a terminal or
  a diff moves (D97).
- Android has no windows of this kind: a tab let go outside every part goes back.

A window's title is the file's place, `~/demo/A.java`, or the name on the tab of a terminal or a diff
(`PlatformFrameTitleBuilder.doGetFileTitle`).

Checked live on 2026-12-25 with a scratch backend on macOS: out over the Project view, into a dock and
back, the last tab, and a terminal with a running command. After a clean end and a restart of app and
backend the terminal's window was back at its place with a new shell. Not checked live: Escape (tested), two
screens, another zoom of the IDE while dragging.

Known limit: with several projects in tabs, the docks of a project show only while its tab does.

A pinned tab stays pinned in the new window: `DockableEditorTabbedContainer.add` takes
`dockableEditor.isPinned` when there is no tab row under the drop. Over a row of tabs the neighbours
decide, as in `EditorsSplitters.drop`.

## Steps

1. Done: `EditorsSplitters.docked`, tested on the trees alone.
2. Done. Desktop: ⇧F4 and the menus, a window per dock. The saved tabs and the saved screen take only
   `root`, so both need a current window there while the focus is in a dock.
3. Done. The focus names the current window; popups, the find bar and shortcuts work in every window.
   Steps 2 and 3 become visible together. Closing a dock never loses text: tests for unconfirmed
   letters, a refused edit, and a connection lost while the focus is there.
4. Done. Desktop: read and write the windows of a restart. A place outside all screens comes back onto a
   visible one. An entry that can't be read stays as it is, and the project opens without it.
5. Android: an activity per dock, when the app is in a window. On a phone or in full screen the
   action is off, and saved windows stay in the file without being opened.
6. Diff and terminal tabs move instead of staying.
7. Done. Dragging a tab from one window to another, and out of every window into a new one. Terminals
   and diffs move this way too, so step 6 is only about ⇧F4 and the menus.

## Addendum, 2026-12-27 18:32 IST: two windows took the focus from each other (issue 910)

A tab dragged into another window sometimes left the old window as the current one. This was a fault in
Ideate, not in the test. The order of events:

1. The press on the tab makes its window A the current one. `KeepEditorFocus` in A sees that and waits one
   frame before it asks for the focus.
2. The drop is handled in that frame, and window B is the current one.
3. A, still drawn as the current window, asks for the focus all the same. `EditorWindowView` told the session
   about every focus it got (`selectWindow`), so A was the current one again. B does the same in turn.

With the test's clock stopped, a drop exactly one frame after the press gave 4239 calls of `selectWindow`;
with 0, 2, 3, 4 or 5 frames in between there were at most 3. A user can meet it when the session is busy for
as long as the drag takes: then the press and the drop are handled right after each other.

Two rules follow, and each has a test in `EditorSplitsTest`:

- A window asks for the focus only if it is still the current one when it takes it.
- A window that is drawn as the current one doesn't tell the session about a focus it gets. A press on it
  still does (`onPressBelow`).

### 2026-12-27 19:11 IST: what depends on that focus, seen live on the Mac

With scripted mouse and keys, each checked with a letter that has to arrive in the right file:

- A click, and a drag over text, in another split makes it the current one. Quick clicks back and forth too.
- The Switcher (⌃Tab) goes to a file in another split.
- A tab dropped into another split, or from the main window into the one ⇧F4 opened, has the keys at once.
- Clicks back and forth between the main window and the one ⇧F4 opened.

One letter was lost: the current tab dropped at the side, so that a new split comes up, and the letter right after
the drop. With 0.3 s in between it arrives. Not from this fix; issue 951.

### 2026-12-27 22:30 IST: the status bar of a window without the focus (issue 890)

The backend sends the status bar's widgets only for the file the user works on. A window that isn't the
current one goes on showing what it last had. Two cases were wrong:

| Case | Shown before | Shown now |
|---|---|---|
| Back after a restart, never clicked; caret at 6:19 | nothing, or the main window's `2:1 LF UTF-8 4 spaces` | `6:19` |
| A click on line 6 and a quick one into the main window | `8:1`, the caret's old place | the caret's place |

`withOwnFile` takes the position from the window's own caret now (`positionWidget`, the text of
`PositionPanel.getPositionText`, with the selection's size and the number of carets). Line separator,
encoding and indent stay away after a restart until the window is used once: the client doesn't know them.

Checked live on 2026-12-27 with a scratch backend on macOS: both cases. The selection's text is only tested;
several carets are neither tested nor seen live.

## Addendum 2026-12-28 14:00 IST: a new window closes the editor's small popups (issues 1013, 1014)

In JetBrains Client the usages popup closes when Search Everywhere opens, and the debugger's hover with a value closes when a dialog
opens. In the platform it is one rule: `AbstractPopup.setCancelOnOtherWindowOpen`, on for the usages popup (`PopupChooserBuilder`) and
the hover (`XDebuggerTooltipPopup`). Ideate has one rule too, `ClosesForNewWindow` in `PopupOwners.kt`: `PopupOwners` already knows
every open dialog and popup, and a new one that takes the keyboard closes the popup that asked for the rule.

| Open | Then | The open one |
|---|---|---|
| usages popup | Go to File | closes |
| value under the mouse, or one the mouse still waits for | a dialog | closes; comes back only after the mouse has moved |
| value opened with a click ("Set Value") | a dialog | stays, it closes by its own rules |
| any of them | a tooltip or another popup the backend paints without a dialog | stays |

- What was open before the popup came up doesn't count.
- The last row is a shortcut: the protocol has no field that tells a painted tooltip from a painted list.
- The backend's own list popups count only when they take the focus (`isFocused` of their settings).
- Not looked at: documentation under the mouse, Parameter Info, the hints at the caret and the popup of a change marker.
- Checked live on 2026-12-28 with a scratch backend on macOS: Go to File closes the usages popup and the value under the mouse, Settings closes
  the value too, and it comes back once the mouse moves. Rename of a parameter happens in the editor without a window, so the value stays.

## Addendum 2026-12-28 19:47 IST: which small popups a new window closes, measured (issue 1029)

Seen in JetBrains Client on macOS with a scratch backend:

| Open in the editor | Go to File opens | Settings opens |
|---|---|---|
| documentation under the mouse | closes | closes |
| hint at the caret ("Cannot find declaration to go to") | closes | closes |
| Parameter Info | stays | stays |
| popup of a change marker | stays | stays |

The usages popup closes when the Switch list (Ctrl and the backquote key) opens.

A shortcut pressed in the editor closed the documentation and the hints in Ideate already. A window opened another way, e.g. from
a menu, left them open; now `ClosesForNewWindow` closes them too, as `EditorMouseHoverPopupManager` and `LocalHintManager` do:

- The documentation and the problems under the mouse, also after a click in the popup, and the ones the mouse still waits for.
- A hint of the backend with `HideByAnyKey`, and "File is read-only". "Not found" of Add Selection for Next Occurrence stays:
  IntelliJ hides it only for a change of the text or scrolling.
- Parameter Info and the change marker's popup needed no change, nor did the Switch list, which is Ideate's own.
- The shortcut above stays: another list the backend paints closes nothing.
- The change is tested, not looked at live.
