# Several selected rows in a tree (issue 842)

Plan of 2026-12-25, 09:51 IST. No code yet. Rules marked (read) come from IntelliJ's open sources; those marked
(measure) are still to be checked in JetBrains Client.

## What there is

| | Today | Needed |
|---|---|---|
| `ProjectTree.selected: Int?` | the only selected row | stays: the row the keys start from (IntelliJ's lead) |
| The menu's context, `ProjectViewTimestampModel(paneId, selectedNodeIds)` | a list with one id, `[5]` | the same list with all, `[5, 7, 8]` |
| `RdProjectViewAsyncPane.selection` | one id | stays one id, the lead; the protocol has no room for more |

So the backend can already be told, and the actions need nothing from the client.

## Which trees

| Step | Tree | Why |
|---|---|---|
| 1 | Project (`ProjectPane`) | the actions on several files are here |
| 2 | Commit's changes list | `ChangesViewClient` sends its selection as a list already |
| 3 | Packages, Scopes; Structure; Problems; Debug's variables | each has its own way to tell the backend: one issue each |
| Never | Settings, Keymap, choosing a folder, popups | one row in IntelliJ too (`SINGLE_TREE_SELECTION`) (read) |

`ProjectTreeView` gets the parameter `onSelectRows: ((Set<Int>, lead: TreeNode) -> Unit)? = null`. Without it a tree
keeps one row, so steps 2 and 3 change nothing by accident.

## State

`ProjectTree` gets two fields; `SessionState` gets none (issue 810).

| Field | Example | Meaning |
|---|---|---|
| `selected` | 8 | the lead: ↑ ↓ go on from here, Enter and F4 open it |
| `alsoSelected: Set<Int>` | {5, 7} | the other selected rows |
| `anchor: Int?` | 5 | where Shift's range starts; null: the lead |

`selectedRows` = lead and `alsoSelected`, only rows that are in the tree and in sight, in display order. It is the
only way to read several selected rows for an action.

**In sight** means: every folder above the row is open. A row that is scrolled out of the window counts too, so ⌘A
and an action never depend on the scroll position.

One selected row behaves as before this change: the backend gets the same single id, whatever the state of the folders
above it.

## Clicks and keys

With the rows `a b c d e` and `b` selected:

| Input | Selected after | Source |
|---|---|---|
| Click on `d` | d | |
| Shift+click on `d` | b c d, anchor b | `BasicTreeUI` (measure) |
| ⌘+click on `d` (Ctrl+click on Windows and Linux) | b d; again: b | `BasicTreeUI` (measure) |
| ⇧↓, ⇧↑ | b c; then ⇧↑: b | `TreeAction`, `ExtendSelection` (read) |
| ⇧Home, ⇧End, ⇧Page Up, ⇧Page Down | from the anchor to there | `TreeAction` (read) |
| ↓ without Shift | the row after the lead only | `TreeAction` (read) |
| ⇧↓ on the last row | nothing; it doesn't go round | `isCycleScrollingAllowed` (read) |
| ⌘A, no search open | all rows in sight | (measure) |
| ⌘A in an open Speed Search | all matches; a second time only the anchor | `TreeSpeedSearch.MySelectAllAction` (read) |
| Escape | as today | |

A click on a chevron or a check box doesn't change the selection. A click with ⌘ or Shift doesn't open a file or a
folder, also with the single click options on. Alt+double click (right split) and ⇧Enter stay as they are.

## The menu

| Right click on | Selection | The backend gets |
|---|---|---|
| A selected row | stays (`Tree.MyMouseListener.mousePressed`) (read) | all ids |
| Another row | that row only (read) | its id |

"Open in Right Split", which Ideate adds itself, opens every selected file or shows only for one row (measure). The main
menu, the shortcuts and Project's + get the same list.

## Never on a row the user doesn't see as selected

| What happens | The selection |
|---|---|
| A row comes back with a new id (sort order, rename) | `removedRows` already holds path and name of the open and selected rows; the other selected rows go in too, and the new row takes the place of the old |
| Between the two | the row is not in the tree, so `selectedRows` leaves it out |
| A selected row is deleted | it leaves the selection for good after 2 s, so a file made later with the same name isn't selected |
| A folder closes over selected rows | they leave the selection, the folder takes their place (`JTree.setExpandedState`) (measure) |
| The backend selects a row (Select Opened File, a new file) | that row only |
| An action waits for its answer | it uses the ids sent with it; the dialog of Delete names the files |

A menu keeps the ids of the moment it opened. When an item is chosen, Ideate leaves out the ids that are gone from
the tree by then; if none is left, it does nothing. The same check runs before a shortcut's action is sent. Test: a menu
on `A.java` and `B.java`; `B.java` disappears; Delete is sent with `A.java` only. If `A.java` goes too, nothing is
sent.

## Copy, Cut, Paste and dragging

| Action | Rows in IntelliJ | In Ideate |
|---|---|---|
| Copy | all selected (`CopyPasteDelegator`, `getSelectedElements`) (read) | all: the backend gets all ids |
| Cut | all selected; off when one of them can't be moved (`MoveHandler.canMove`) (read) | all, as Copy |
| Paste | off with several rows: its target is the single selected one (`selectionDataContext`, `PASTE_TARGET_PSI_ELEMENT`) (read) | all ids are sent, the backend turns Paste off (measure) |
| Dragging rows | all selected (`FrontendProjectViewDragSource.startDragging`) (read) | Project has no dragging yet; not part of 842 |

## Touch

A tap selects one row, as now, and a long press opens the menu. IntelliJ has no answer for several rows by finger.
Proposal, not decided (it would be D102): the menu of a long press gets **Select Several**, only after a finger's press. While it is on, a tap
adds or removes a row; Back or a tap on the last selected row ends it. Rows and spacing stay as they are. Until
that is decided, several rows need a mouse or a keyboard, which work on Android too.

## Order of work, each a push of its own

1. State, `selectedRows`, new ids and closed folders, with tests in `ProjectTreeHeaderTest`'s style. Nothing to see.
2. Clicks, keys and drawing in Project; all ids in the menu, the main menu and the shortcuts. Live: Delete on two files in a
   scratch project, and Delete after a change of the sort order.
3. ⌘A in Speed Search.
4. Touch, after the decision.
5. The Commit list; issues for the trees of step 3 above.

## To measure first (JetBrains Client, about 15 minutes)

The rows marked (measure), the colour of several selected rows with and without the focus, whether neighbours' round
corners join, Copy, Cut and Paste with two files and with a file and a folder, dragging two rows, and which items the menu greys out for two files, a file and a folder, and a folder with a file inside it.

## Addendum, 2026-12-25, 10:16 IST: step 1 is built

- `ClientSession.selectRows(nodeIds, lead)` selects several rows; nothing in the window calls it before step 2.
- The check for rows that are gone sits where every action is sent (`ActionMenus.sendNow`), so menus, shortcuts and the
  main menu share it.
- One selected row, one difference: when it was deleted, its old id isn't sent any more. Otherwise the check would also
  stop actions that need no row, such as Build Project with Project active.
- Closing a folder over one selected row leaves that row selected out of sight, as before. IntelliJ moves the selection
  to the folder. To decide with step 2, after measuring.
- `anchor` comes with step 2, its first user.

## Addendum, 2026-12-27, 16:37 IST: steps 2 and 3 are built

Measured in JetBrains Client 263.7307.200:

| Input | What happens |
|---|---|
| Shift+click | neighbouring rows are one band, round corners only at its two ends, the same colour as one row |
| ⌘+click on a row further away | a second band with its own round corners |
| Right click on a selected row | the selection stays |
| ⌘A, no search open | all rows (`Tree-selectAll`, the shortcut of `$SelectAll`) |
| Closing a folder over two selected files | only the folder is selected |
| Menu on three files | Rename… is greyed out; Cut, Copy, Paste, Delete…, Compare Files, Open in Right Split, Local History and Git are there; no Open in Terminal |
| Menu on a folder and two files | the same without Compare Files |
| Open in Right Split on two files | both are tabs of one window, the last in front |

Dragging two rows could not be measured: made-up mouse events start no drag there.

How it is built:

- `ProjectTree.clicked` follows `BasicTreeUI.selectPathForEvent`; `anchor` is where Shift's range starts.
- Closing a folder over several selected rows moves the selection to the folder. One selected row stays selected out of
  sight, as before this change.
- Enter, F4, ⇧Enter and Open in Right Split go through `ClientSession.openNodes`. It places all the tabs first, in the
  order of the rows, and then asks for the files, because the files arrive in any order.
- The other trees keep one row: they don't pass `onSelectRows`.
- "Select Several" for touch is not built.

Seen live in Ideate on the Mac with a scratch project: the bands, the menu on two files, Open in Right Split, Enter on
two files, ⇧↓, ⌘A with and without Speed Search, and Delete on two files, which removed just those two. The selection
stayed on its files when a new file appeared above them. Not checked live: Delete after a change of the sort order, and
Android with a mouse or a keyboard.

## Addendum 2026-12-27 16:55 IST: the Commit window's list (issue 935)

The list takes the same clicks and keys as the Project tree, through `ProjectTreeView.onSelectRows`.
Read from the sources of 263.7307.200:

| What | IntelliJ | Ideate |
|---|---|---|
| Selection sent with an action | `ChangesViewSelection.create`: every selected row and the files under it, once; `exactlySelected` per file; `leadSelection` is the lead row's file, or null for a group | `changesViewSelection` |
| Diff preview, 2+ files selected | `ChangesViewDiffableSelectionHelper`: previous, next and the counter stay among the selected files; the file it shows is kept while it is selected; the preview's Next File doesn't change the selection | `diffableSelection`, `SelectPath` |
| Space | `ChangesTree.MyToggleSelectionAction`: ticks the files of all selected rows; unticks them when all are ticked; without a selection it takes all files | `ChangesViewClient.toggleIncluded` |
| Click on a check box | `installCheckBoxClickHandler`: selects this row only, then ticks it | `onCheck` selects the row first |
| Right click on a selected row | the selection stays | as in the Project tree |
| F4 | `EditSource` opens all selected files | `ClientSession.openFiles` |

The rows are kept by their keys (`list-1:/p/Main.java`), not by the tree's numbers, which change
with every refresh. A file that goes, e.g. by Rollback, leaves the selection; a group that closes takes
the place of its selected files.

### 2026-12-27 17:22 IST: live round on the Mac

Seen in a scratch Java project: ⇧↓ and ⌘-click, Space on several files, the menu on a selection, Rollback of two of
four files, which reverted just these, a click with an open Commit diff, and F4 on two files.

- ⌘D on two files opens Compare Files, not their changes: `CompareTwoFiles` comes before `Diff.ShowDiff` on that key.
  This is from IntelliJ's sources, not looked at in JetBrains Client. Show Diff in the toolbar shows the changes.
- F4 on two files showed one tab at first. `openFiles` now gives the files their tabs in row order before it opens them,
  as the Project tree does (`placeTabs`).
- With a Unified diff of One.java in front, F4 on One.java and Three.java left One.java without a tab: the backend sent
  its text control but no `RdResetDocumentChange`, so the client had no text. A tab without its text after 300 ms now asks
  for it with `getEditorStates` (`takeStateIfMissed`). Whether F4 on that one file alone had the same fault was not checked.

Not checked live: Next File in a diff with several files selected, and Android with a mouse or a keyboard.

### 2026-12-27 17:51 IST: a file in front is deleted in Project (issue 937)

- When the backend takes a tab away, the client chose the next tab but didn't tell the backend, so the breadcrumbs stayed
  on the deleted file, and caret position and encoding were empty. `ClientSession.dropTab` now selects the next tab on
  both sides, for files, pictures and diffs, as `closeNow` does when the user closes a tab.
- Seen live on the Mac: with another tab open the status bar shows that tab at once; without one it shows only the
  project. The keys stay in the Project tree. After the delete no row is selected there; JetBrains Client was not
  looked at for this.
- The answer of `getEditorStates` for a tab without text (issue 935) is ignored when the text came by itself meanwhile:
  the answer can be older than what is on screen. A diff's side still takes it, for a caret move it missed.
- Pictures and diffs closed by the backend are covered by tests only.

## Addendum, 2026-12-27 18:32 IST: the other trees, and the row after a delete (issue 936)

Looked at in JetBrains Client 263.7307.200 with a scratch project, or read in the sources where it says so.

| Tree | JetBrains Client | How known | Ideate |
|---|---|---|---|
| Project | several rows, its actions get them | live | has it (issue 842) |
| Commit | several rows, its actions get them | sources | has it |
| Packages | one row: Shift with a press on a second class selected only that one | live | one row |
| Scopes | one row, the same class as Packages (`BeJTree` sends `BeTreeSelection.Single`) | decompiled, not looked at live | one row |
| Structure | several rows can be selected | live | one row: the client sends no context for a Structure row (`docs/action-protocol.md`), so no action could get them |
| Problems, File | several rows; the menu then has Show Quick-Fixes, Copy Problem Description and Jump to Source | live | **new**: several rows, and Copy Problem Description takes all of them |
| Problems, Project Errors | the same panel class | sources, not looked at live | one row: our list has no menu, so nothing would use them |
| Debugger's variables | several rows, for Remove Watch, Copy Value, Add to Watches and Pause Watch | sources, not looked at live | one row |

**Copy Problem Description** (`copyProblemDescription` in `NodeAction.kt`): one problem gives its description,
several give one line each, with a line break after the last one too. The file's own row and groups are left out.
The other two entries take one row. IntelliJ takes the row that was selected first, Ideate the topmost one.

**The row after a delete.** With `One` deleted in `second`, JetBrains Client selects the folder `second`, not a
neighbour (live). `RestoreSelectionListener` does it: if no selected row is left, the nearest folder of the old one
that is still in sight is selected, else the first row. It waits for the next turn of the event queue, because rows
that move are removed before they are inserted. In Ideate no row was selected. It now selects the same one
(`ProjectTree.withSelectionRestored`), 300 ms after the row went, as a row that moves comes back in a message of its
own. If it comes back later than that, up to 2 s, it is selected again.

**Escape while a file is dragged** could not be looked at in JetBrains Client: the inspector's mouse events don't
start a system drag. Known from the sources only: IntelliJ's own drag code (`ide/dnd`) doesn't handle the key.

### 2026-12-27 19:11 IST: seen live on the Mac

- Problems: Shift with a click selected all three problems of a file. A right click on one of them kept the selection,
  and the menu had the three entries. Copy Problem Description itself was not chosen, as it replaces the clipboard;
  a test covers it.
- Project: `Four` and `Three` deleted together, then their folder `second` was selected.
- The debugger's variables are issue 952.

## Addendum, 2026-12-28 01:20 IST: the debugger's variables (issue 952)

The variables and the result in the Evaluate dialog now have several selected rows, by Shift, ⌘ (Ctrl) and ⌘A as in
the other trees. A finger still selects one. What each action does with them is from IntelliJ's sources
(`platform/xdebugger-impl/ui`, `java/debugger/shared`):

| Action | With several rows |
|---|---|
| Remove Watch (`XWatchesViewImpl.removeWatches`) | removes all watches among them; the one now at the topmost one's place is selected, else the last |
| Pause Watches, Resume Watches (`XPauseWatchAction`) | Resume only if all of them are paused, else Pause those that aren't yet; one that is being evaluated is left alone |
| Edit…, Move Up, Move Down | only with exactly one watch among them |
| Copy Value (`AbstractXFetchValueAction`) | one line for each row, as it shows: `a = 6`, `total = 3`; a row inside another one is indented by a space for each level; Paste adds the watches among them |
| Add to Watches, ⌘D, a drag on the variables | all of them; the drag's picture says "3 elements" |
| View as (`ViewAsGroup`) | the renderers that all the Java values have, for all of them; Create Renderer only with one |
| Set Value…, Copy Name, Evaluate Expression…, Jump to Source, Jump to Type Source (`XDebuggerTreeSplitActionBase`) | the first one |

- "First", and the order in Copy Value, is the order on screen, as in Problems (issue 936). IntelliJ's is the order in
  which the rows were selected, which differs after ⌘ with a click (D117 in [deviations.md](../deviations.md)).
- With `a` and `b` selected, ⌘D gives `a, a, b, b` where the second `a` is the copy, but the last two are the copy
  of `b` and then `b`: `XCopyWatchAction` counts all places before it adds the first copy.
- At the next pause all rows that were selected are selected again, each when its value is there
  (`XDebuggerTreeRestorer`).
- A row that is closed is selected in place of the selected ones in it (`JTree.setExpandedState`).
- The popups of a value in the editor keep one row: they have no menu, and their links take one value.

**Checked live on the desktop (01:42 IST)**, with a small Java class at a breakpoint: selecting by Shift and by ⌘ with a
click, a right click on a selected row, the labels of the menu, Add to Watches, ⌘D, ⌫, Pause and Resume Watches, View as
Hex, the drag ("2 elements") and the selection after a step. This showed two faults, both fixed here:

- Add to Watches on `alpha`, `beta`, `gamma` gave `gamma`, `alpha`, `beta`: each row asked the backend by itself, and
  the answers came in any order. The rows now ask one after another. IntelliJ asks for each row by itself too
  (`DebuggerUIUtil.addToWatches`), so its order is by chance: in JetBrains Client `alpha`, then `gamma` gave `gamma`,
  `alpha`. Ideate always keeps the order on screen.
- Paused watches weren't selected again after a step: no value comes for them, and the selection came back with the
  value. A paused row now gets it when it is added (`WatchNodeImpl.showPausedPresentation` also shows it at once).

Not checked live: Copy Value and Copy Name (they would replace what is in the clipboard; tests only), and Android.

**Compared with JetBrains Client (263.7307.200, 01:45 IST)**, with two watches selected; Ideate does the same in each:

- After Step Over both are still selected, also when both are paused.
- A right click on one of them keeps both. The menu says New Watch…, Remove Watch, Remove All Watches, Pause Watches;
  Edit… is there only for one watch.

## Addendum 2026-12-28 14:21 IST: several rows with a finger (issue 1023, D102)

The user approved it and chose the name **Select Multiple**. It replaces "Select Several" above. Project only.

A long press on `a` opens the menu; Select Multiple is its last row, below a divider. A right click's menu doesn't have
it. After it the menu is closed, `a` is still selected and the mode is on:

| Input while it is on | What happens |
|---|---|
| Tap on `c` | `a c`; a tap on `c` again: `a`. No file opens, and no preview |
| Tap on a folder | selects it or takes it out; it doesn't open or close, also with the single click option on |
| Tap on a folder's arrow | opens or closes it, the mode stays on. A folder that closes over selected rows takes their place, as with the mouse |
| Long press on a selected row | the menu for all selected rows |
| Long press on another row | adds it, then the menu for all: a finger never drops what was selected |
| Closing the menu without choosing | the mode stays on |
| Swipe | scrolls, selects nothing |

The menu has no Select Multiple while the mode is on; it would do nothing.

What ends it: Back, before it closes anything else; the last selected row taken out, or gone; any row of the menu; a
mouse press on a row (a right click then follows the mouse's own rule); a key the tree acts on; a row selected by
somebody else, e.g. Select Opened File; the tree out of sight. After Back the rows stay selected and the next tap selects
one row.

How it is built: `TreePicking` in the view, nothing in `SessionState`. `picksRows` turns it on for a tree. Its Back
handler is composed only while the mode is on, so it comes last and therefore first. The soft keyboard is closed when the
mode starts, because Android gives Back to an open keyboard before the app. A phone keeps the page with the tree composed
beside the editor, so the mode looks at whether the tree is on screen.

The arrow takes a finger's tap up to 48 dp wide, as before this change (Compose's smallest touch target), so a tap on a
folder's icon opens the folder in the mode too; a tap on its name or beside it selects it.

Tests: `TreePickingTest`. Not checked: a device, the running app, and the soft keyboard and the Back swipe there.

## Addendum (2026-12-29, 05:51 IST): no action without a marked row (issue 1137)

This replaces the notes above that a single selected row stays selected out of sight.

Measured in Ideate before the fix, in a scratch project, with every dialog cancelled:

| Situation | Keys | What came |
|---|---|---|
| Project focused, no row marked | Delete | the question to delete the project's folder with all its files |
| the same | Rename, Move | their dialogs, for the project's folder |
| the same | Safe Delete | disabled |
| a file selected, then its folder closed | Delete | the question to delete that file's class, though no row was marked |
| the same, then Structure focused with no row selected | F6 | "Move class …" for Project's hidden row |

Why: without a row Ideate sent the Project window with an empty selection, and the backend then took
its own selection, the project's folder. The last case came through the main menu: macOS runs a menu
item's shortcut itself when the window refuses it, and the menu only knew the editor and Project.

JetBrains Client 263.7307.200 marks the project's folder when the project opens. Its
`ThinClientProjectViewPaneBinding` follows the pane's `selection` in both directions, and Swing's
`JTree.setExpandedState` gives the selection of a hidden row to the folder that closed.

Now:

- The first row is selected from the start, unless the backend has one selected already.
- A row the backend selects later is selected here too, as soon as it has arrived.
- The backend also hears that no row is selected.
- A folder that closes takes the place of the selected rows in it, also of a single one.
- Without a selected row the context is the project alone, without the Project window.
- After another tool window had the focus, the main menu's context is the project alone.

Open: the main menu and Find Action should take the context of the tool window that had the focus
last. That is to be measured in JetBrains Client first.

## Addendum (2026-12-29, 06:53 IST): the main menu and Find Action follow the focus (issue 1140)

IntelliJ's rule: `ActionMenu.getDataContext` asks the component focused last, and Find Action
(`GotoActionAction`) the one that had the focus before its popup.

Measured in JetBrains Client 263.7307.200, every dialog cancelled:

| Focus before | Move (F6) | Find Action |
|---|---|---|
| Editor, caret in the method `tax` | Move Static Members | Move Members first, and the caret's and line's actions |
| Structure, the row `tax(int)` | Move Static Members | no Move, nothing of the file or the editor |
| Project, the folder `src` | Move, for the folder | Move Package or Directory first |
| Problems, a row | nothing | Move File to Another Module, Optimize Imports |
| Terminal | not tried | general actions only |
| Commit, `Three.java` marked, `One.java` in the editor | not tried | Rollback asks about `Three.java` only |

After a dialog closes the row is still the one asked about; Shift+Esc gives the editor back. Run
was not measured.

Built:

- `ClientSession.focusedContext` is the context of the main menu, of its actions, of Find Action's
  list and of a found action: the editor's, Project's rows, Commit's selection, else the project
  alone.
- A found action goes to the open editor only if the editor had the focus last, or if it is one of
  Ideate's own (`MainMenuClientItems.isClientAction`). Cut would have taken the editor's text for a
  row marked in Project. Ideate's caret actions (Page Down and the like) are found as active only
  if the editor had the focus last.
- Cut, Copy and Paste of the main menu are those of what had the focus last (`ClipboardOwner`):
  text fields, consoles, the terminal; a backend dialog gets the platform's shortcut. Otherwise the
  editor's, or the backend's when a tool window had the focus. An embedded editor, such as the
  commit message, gets its keys back for the edit (`ModifierLocalWithKeys`): with the menu open the
  session sends edits to the open file.

Open: for a row of Problems JetBrains Client also offers the file's actions; Ideate asks about the
project alone (issue 1141). Cut, Copy or Paste found with Find Action go to the backend, not to a
field or the terminal.
