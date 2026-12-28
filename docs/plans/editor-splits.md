# Editor splits (issue 737)

Written 2026-12-24, 22:30 IST. Sources: intellij-community 263.7307.200 and the decompiled
`frontend.split.jar` / backend split classes. Nothing is built yet.

Split Right, Split Down, Open in Right Split (⇧Enter), moving a tab to the other side, Unsplit, the divider, and the
focus between the parts.

## 1. Who owns the splits

**The client.** JetBrains Client runs IntelliJ's own classes for this, in `com.intellij.openapi.fileEditor.impl`:

| Class | What it holds |
|---|---|
| `FileEditorManagerImpl` | opens and closes files; decides which window a file opens in |
| `EditorsSplitters` | the tree of windows, `currentWindow` (follows the focus), saving and reading the tree |
| `EditorWindow` | one part: its tabs, its selected tab; `split`, `unsplit`, `closeFile`, `siblings` |
| `FrontendFileEditorHost` | joins those with the backend's list of open editors |

No window, split or divider goes over the protocol. What goes over it is one entry per open editor, a **composite**
(`RdFileEditorCompositeId(fileId, clientId, index, projectId)`). Example with Main.java in both halves and One.java in
the right one:

| Window | Tab | Composite |
|---|---|---|
| left | Main.java | `(Main.java, index = 1)` |
| right | Main.java | `(Main.java, index = 4)` |
| right | One.java | `(One.java, index = 2)` |

| Message | Direction | With splits |
|---|---|---|
| `requestComposite(fileId, url)` | client → backend | asked once **per window**. `GuestFileEditorManager.doOpenInEdt` reuses a composite only with `reuseOpen`, which this call doesn't set, so a second request for Main.java gives index 4 beside index 1 |
| `selectionChanged(old, new)` | both | one selected editor for the whole client: the selected tab of the current window |
| `composite.visible` | client → backend | true for the selected tab of **every** window, so two or more are true |
| removing the entry from `backendDeferredComposites` | client → backend | closes that one editor, not the file's other one |
| `OpenWithFocusRequest.openMode` | backend → client | `NEW_WINDOW` or `RIGHT_SPLIT`: the only word about splits on the wire. The backend uses it when *its* code opens something in a right split |

So the backend needs nothing new. All split actions are `ActionRemoteBehaviorSpecification.Frontend`.

## 2. IntelliJ's rules

- **Split** (`EditorWindow.split`): the window becomes a splitter, half and half; the old window is first, the new one
  second. The new one has only the selected file, with the same caret and scroll place, pinned if it was pinned. The new
  window has the focus. The divider stays between 0.1 and 0.9.
- **Split and Move**: the tab closes on this side first. Needs two tabs; hidden in the menu otherwise.
- **Opening a file** goes to the current window. If it isn't open there but in another window, that window becomes the
  current one (`getOrCreateCurrentWindow`, `getWindowToOpen`). The advanced setting "Open files in the inactive
  splitter" is off by default and Ideate doesn't have it.
- **Open in Right Split** (`openInRightSplit`): into the window on the right if there is one
  (`findRightSplitWindow`), else into a new right split.
- **Closing the last tab** of a window removes the window; its neighbour takes the room and the focus.
- **Unsplit** (`unsplit`): the tabs of the windows beside it come over, except files already open here; the selected tab
  stays. **Unsplit All** repeats that, and is in the tab's menu only with more than two windows.
- **Next/Previous Splitter**: the windows in tree order, round and round. ⌥Tab and ⌥⇧Tab on macOS.
- **Move to Opposite Group / Open in Opposite Group**: only with exactly one neighbour.
- **Saving**: `FileEditorManager` in the workspace file, `<splitter split-orientation split-proportion>` with
  `<split-first>` and `<split-second>` around the `<leaf>`s.

The tab's menu (`EditorTabPopupMenu`): Split Right, Split and Move Right, Split Down, Split and Move Down, Move to
Opposite Group, Open in Opposite Group, Change Splitter Orientation, Unsplit, Unsplit All. Those that are off are hidden.
Ideate's menu has the first four greyed out and in another order; it takes this order.

Keys: Open in Right Split ⇧Enter and Alt+double click; Next/Previous Splitter ⌥Tab/⌥⇧Tab (macOS). The others have none.
The Window > Editor Tabs submenu has the same actions, plus Stretch Editor to Top/Left/Bottom/Right (50 px a step) and
Maximize Editor / Normalize Splits.

## 3. What of ours assumes one editor area

**Stays as it is.** `SessionState.selectedEditor` keeps its meaning, "the file selected in the current window", as
`FileEditorManager.getSelectedEditor()` does. Its 78 readers then need no change: actions, menus, Select In, Structure,
Problems, status bar, breadcrumbs, completion, undo, the merge window's put-back (it works on a document, not a tab).
`SessionState.editors` stays the list of open files, each once.

**Changes:**

| What | Today | Then |
|---|---|---|
| `ClientSession.compositeIds` (path → composite) | one per path | one per window and path |
| `ClientSession.newestComposites` | the newest composite of a file names a new text control | the composite whose index is the text control's `tabIndex`; the newest only if none matches |
| `ClientSession.showEditor` | `visible` for one composite | `visible` for each window's selected one |
| `ClientSession.closeNow`, `closeEditors` | by path | by window and path; the file's text goes when its last tab goes |
| `ClientSession.openFile` | one tab list, `tabOrder` | the window the rules in 2 give, and that window's tabs |
| `followOpenRequest` | ignores `openMode` | `RIGHT_SPLIT` → `openInRightSplit` |
| `EditSession` | one document with one editor's carets | one document with one caret model per editor (see 4) |
| `tabControls`, folds, soft wraps, restored caret and scroll place, the editor's own markup | by document or path | by editor: IntelliJ has them in the `Editor`. The document's markup (errors, colours) stays by document |
| `EditorPlaces` (scroll places) | by path | by window and path |
| `EditorView`'s find bars | in the view, by path | nothing to do: each window has its own view |
| `EditorArea` in ClientScreen.kt | one column: tabs, line, strips, editor | the same column once per window |
| the strip "waiting for the network" and issue 752's strips | in that column | come along with it, once per window, as in IntelliJ (they belong to the composite) |
| `editorFocus`, the last focused part | one `FocusRequester` | one per window; "the editor" is the current window |
| `TabRowScroll` (the phone's page swipe asks it) | one | one per window |
| Recent Files, Switcher | tab order | unchanged; ⇧Enter and Alt+double click added |
| Saved tabs (`JetBrainsWorkspace`) | the first `<leaf>` only | the whole tree |
| `SavedScreen`, `HandOver` | editors and the selected one | also the tree, so the split is there at once after a reconnect or a restart |
| Diff tabs, terminal tabs | in the tab list | the same, in any window. A terminal and a diff can't be in two windows at once, so Split Right is off for them and Split and Move works |

There is no preview tab in Ideate yet, so nothing to change there. When it comes, it is one per window.

`JetBrainsWorkspace` today: a project split in an installed JetBrains Client shows only its first half in Ideate, and
the other half stays in the file untouched. That ends with push 3.

## 4. One file in two windows

This is the main work, since Split Right always starts with it.

In IntelliJ there is one `Document` and two `Editor`s; each has its own caret, selection, folds and scroll place. Ours has
`EditSession`, which is both the document and the one editor's carets.

**Way 1, chosen: `EditSession` stays one per document and gets one `CaretModel` per editor.** `carets`, `primaryCaret`,
`editorVersion`, `columnMode` and `lineColumns` move into the class `CaretModel(identity)`; the session knows the one that
has the focus and types there. A change of the text moves the carets of all of them (`EditorCaret.movedBy`, which is
there). `Snapshot` keeps all of them, so taking a pending edit back restores both. `concerns`, `versionsMatch`,
`applyItem` and `takeVersions` look the caret model up by `editorId` instead of comparing with the one.

**Way 2, not chosen:** what diff sides do now (`sideClaims`): one view has the edit session, the others only show its text,
and the session goes over to the view that gets the focus. It needs no change in `EditSession`, but each change of window
would have to ask the backend for the editor's state (`getEditorStates`) and hold typing until it answers. On a phone's
network that is felt at every switch, and a side without the session tells the backend nothing about its caret.

A diff side of a file with a tab could later use way 1 too. Not part of this issue.

**To settle first, with a trace on the scratch backend and before any window is drawn** (push 1's first step):

1. Do two composites of one file make the backend cancel all action updates? Our notes say so (`OpenFileTwiceTest`,
   debug-tool-window.md), but JetBrains Client has two composites for every Split Right. In one of the two
   cases we saw, a composite was recorded wrongly on our side (typing-out-of-step.md, row 112); the other (issue 508) was
   avoided, not explained. I expect the cause to be ours, e.g. the action's data naming an editor that isn't the
   selected one.
2. Does the second composite bring its own text control on the same document id? Expected: yes.
3. When text is typed in one editor, does the backend's patch also have the other editor's caret, and does that editor's
   version go one step on? This decides what our own patch must say about it.

If 1 turns out to be the backend's doing after all, work stops there and the trace goes to intellij-head.

**Answers** (two traces, 2026-12-24, scratch backend; `EditorTab#1` and `EditorTab#2` are the two editors of Main.java):

1. No. With both composites there, the updates of Go to Declaration and Reformat Code came back enabled for both editors.
   The cancelled updates of issue 508 came from us: the second text control replaced the edit session. The backend sends a
   document's text once, so the new session had no text and no versions, and every update sent with its data was cancelled.
2. Yes: `EditorTab#2` on the same document id. Only its caret comes (`RdCaretStateSnapshot`, version −1 → 0), no text.
3. Yes, by two. The answer to a letter typed in `EditorTab#2` is
   `[command, caret, caret, text, caret, caret, command]`; it expects `#2 0, document 2, #1 4` and gives
   `#2 2, #1 6, document 3`. So `EditSession.edit` raises the other editors' versions by two as well.
   Our own patch names only the editor typed in, and the backend took it every time. What JetBrains Client puts into its
   patch wasn't looked at.

**The first letter in the second editor** came back at once and without a cancelled update or a lost step. The trouble in the
first trace came from the trace: it asked for `getEditorStates` by itself, which raised the document's version without
telling the session.

**Backspace in the second editor** did nothing at first: a letter is a request of its own (`RdTypeKeyRequest`), but Backspace
is an action, and the backend runs actions only in the editor of the selected composite.

| What the backend was told about `EditorTab#2` | Letter | Backspace |
|---|---|---|
| nothing (hidden) | comes back | empty answer, text unchanged |
| text control visible (`visibleChangedFromFrontend`) | comes back | empty answer |
| text control focused too (`focusChangedFromFrontend`) | comes back | empty answer |
| its composite selected (`fileEditorsModel.selectionChanged`) and visible | comes back | works; Enter too |

After going back to `EditorTab#1` without a new `selectionChanged`, letter and Backspace worked there: both editors were
known as visible then. We don't rely on this.

**So every change of the current editor sends `selectionChanged`**, also when the file stays the same. `showEditor` did so only
for another tab. `ClientSession.selectOtherComposite` does it now when a second composite comes for the shown tab, and when
the second one ends. Push 2 sends it for every change of window.

**Time of one keystroke** with one editor, a 100 kB file, the median of each of five rounds in µs: before 14.38, 6.04, 5.83, 5.38,
5.25; with the caret models 13.96, 6.29, 6.04, 5.54, 5.33. The same within noise.

## 5. The parts to build it from

- **`session/EditorsSplitters.kt`** (new, KDoc names IntelliJ's class): `EditorWindow(id, paths, selected)`,
  `EditorSplitter(stacked, first, second, proportion)`, `EditorsSplitters(root, currentWindow)` with `split`,
  `closeFile`, `unsplit`, `unsplitAll`, `openInRightSplit`, `siblings`, `orderedWindows`, `nextWindow`,
  `changeOrientation`. Unchangeable values in `SessionState.splitters`, since the session changes them on its own thread
  and `SavedScreen` writes them out. No Compose in it, so the rules in 2 are tested without a screen.
- **The tree itself** exists for the terminal (`TerminalSplits`: `parentOf`, `replace`, `cellsOf`, next and previous). It
  is made of Compose state and lives in the view. I take the three tree functions out of it into one small generic
  `SplitTree`, used by both, rather than writing them a second time.
- **The divider** is `SplitPane`, as in the terminal, with `gap` 1 and the colour `EditorPane.splitBorder`.
- **`EditorArea`** becomes `EditorsSplittersView` (walks the tree) and `EditorWindowView` (today's column). This also takes
  registers out of ClientScreen (issue 754). Each window's view is movable content, so a tab keeps its scroll place and
  selection when the tree changes, as the terminal's do.

## 6. Layout

Measured with the inspector in JetBrains Client 263, Islands Dark, window 1400 × 1000, Main.java split right, then the
left half split down. All sizes in dp.

| Part | Measured |
|---|---|
| The island | one island around all windows. `EditorsSplitters` has 2 on each side, as with one window; the parts have no island, gap or round corners of their own |
| Room inside | 892 × 390 |
| Split Right | left 0–446, divider 446–447, right 447–892 (445 wide) |
| Split Down in the left half | upper 0–195, divider 195–196, lower 196–390 (194 high). The divider goes only through its own half |
| Divider (`OnePixelDivider`) | 1, `EditorPane.splitBorder` = `#26282C`, the same value as `Borders.color`. Full height, also between the tab rows |
| Tab row of each part | the same as today: 42 high, first tab at x 3, y 1, 41 high; its own ⋮ (26 wide, 6 from the part's right edge) |
| Strips ("Module JDK is not defined") | in each part, 39 high |
| Inspections widget, scroll bar, sticky lines | in each part |
| New part | only the split file's tab. The caret's line (10 of 10) is in view in the lower one, and stays in view in the upper one, which got lower |
| Tab of the part with the focus | `EditorTabs.underlinedTabBackground` `#233558`, border `EditorTabs.underlinedBorderColor` `#2E4D89` |
| Selected tab of the other parts | `EditorTabs.inactiveUnderlinedTabBackground` `#26282C`, border `#40434A`; Ideate has this look for an editor without the focus |

The scratch client's window was in the background, so while split all its tabs had the second look. The first look was
seen after Unsplit All, which also showed the order: this window's tab first, then One.java and Remote.

The tab's menu while split (right click on One.java, not the selected tab), from the split part on: Split Right, Split
and Move Right, Split Down, Split and Move Down, Move to Opposite Group, Open in Opposite Group, Change Splitter
Orientation, Unsplit; then a line, Pin Tab, Open Tab in New Window ⇧F4, Configure Editor Tabs…. No Unsplit All with two
parts. Only Split Right and Split Down have an icon.

## 7. Phone and tablet

IntelliJ has no phone, so this is ours. By the window's width, not the device, as everywhere in Ideate.

| Window | Example | What shows |
|---|---|---|
| 600 dp and wider | tablet upright (800), phone sideways, desktop | as on the desktop, both kinds of split |
| narrower than 600 dp | phone upright (393) | left and right parts are drawn one above the other, as issue 271 asks for tool windows. The tree itself doesn't change: turned sideways, they are side by side again |
| the soft keyboard is open and less than 300 dp are left for the editors | phone, either way | only the current window; the others come back with the keyboard gone |

- Split Right, Split Down and the rest are in the tab's menu (long press), the same on every device. On an upright phone
  "Split Right" keeps its name.
- A finger drags the divider as in every other `SplitPane`.
- A tap in a part makes it the current one.
- The page swipe of an upright phone (editor ↔ tool window) starts as before outside the tab rows, now of any part.

Like the other phone layouts, these are additions and need no D entry.

## 8. Pushes

Each is useful alone. In each: tests first, a live check, then land.sh.

| | What | What the user has then |
|---|---|---|
| 1 | The trace of 4. `CaretModel` inside `EditSession`; composites, folds, soft wraps and markup by editor. No new screen | nothing new to see. A test types in one editor of a file and finds the other's caret moved |
| 2 | `EditorsSplitters`, the view, Split Right, Split Down, Split and Move, Unsplit, Unsplit All, Next/Previous Splitter, the divider, closing the last tab; the tab's menu and Window > Editor Tabs; phone layout | splits, until Ideate is closed |
| 3 | Saving and reading the tree (workspace file, `SavedScreen`, `HandOver`), the focused part after a reconnect | splits that stay, shared with JetBrains Client |
| 4 | Open in Right Split with ⇧Enter and Alt+double click in Project, Find, Recent Files, Switcher and Search Everywhere; `openMode` from the backend; Move to / Open in Opposite Group; Change Splitter Orientation | the issue is done |

Until push 3 a split project is saved as one list of tabs, each file once, so no tab is lost.

Left out, each with its own issue (section 10): Stretch Editor, Maximize Editor / Normalize Splits, the advanced settings
(`editor.normalize.splits`, open in the inactive splitter), dragging a tab to a window's edge to split, a tab in a
window of its own (`NEW_WINDOW`, issue-sized by itself).

## 9. Tests

- `EditorsSplittersTest`: every rule in 2, without a screen.
- `EditSessionTwoEditorsTest`: typing in one moves the other's caret; an answer that differs takes both back; undo; a
  backend caret move for the editor without the focus.
- `EditorSplitsSessionTest` with `FakeBackend`: a second `requestComposite` for the second window, `visible` for both,
  one `selectionChanged` per change of window, closing one keeps the other, two composites and actions still answered.
- `JetBrainsWorkspaceTest`: a real client's split file read, saved again and compared; a nested split; a file with a
  tree Ideate can't read stays untouched.
- `EditorSplitsScreenshotTest`: side by side, stacked, nested, upright phone, light and dark.
- Live: two halves on one file against the scratch backend, typing in both in turn, a reconnect in between, the same
  project in JetBrains Client afterwards. Then the tablet upright and the Redmi.

## 10. Decided (2026-12-24, 22:33 IST, intellij-head)

1. One file in two windows: way 1, a caret model per editor inside `EditSession`. Typing never waits when the window
   changes.
2. The phone layout of section 7. The current window stays the one being typed in when the keyboard opens and closes, and
   the other windows have the same scroll places as before when they come back.
3. Left out, one issue each: Stretch Editor (761), Maximize Editor and Normalize Splits (762), the advanced settings
   (763), dragging a tab to an edge (764), a tab in its own window (765).

Added:

- **Push 1**, before it lands: the existing typing and replay tests, and the time of one keystroke with one editor,
  measured before and after (the same within noise). Text typed without a connection in a file open in two windows comes
  back once, not twice. The kept copy (`KeptEdits`) and the merge window (issues 690, 727) see one document.
- **Push 2** has a test for a workspace file that JetBrains Client saved with a split: Ideate drops nothing of its other
  half and writes no file into it twice. This matters until push 3 reads the whole tree.
- A file that disappears, is renamed, or is closed by the backend: it goes out of every window, or gets its new name in
  every window. A window that is empty afterwards is removed, as in IntelliJ.
- Issue 752 (strips) lands before push 2 and changes `EditorArea`; push 2 starts from it. Issue 739 (Text and Preview)
  builds on `EditorWindowView`; its chosen view belongs to the window and path.

## Addendum (2026-12-24, 23:48 IST): what JetBrains Client sends when the current editor changes

Read in the open sources and, for the client's own part, in `FrontendFileEditorHost` (decompiled, 263.7307.200).

| Step | Class | What it does |
|---|---|---|
| 1 | `EditorsSplitters.currentCompositeFlow` | the current window's selected composite; changes with the window and with the tab |
| 2 | `FileEditorManagerImpl`, `selectionFlow` | compares the old and the new `FileEditorWithProvider`; the same one fires nothing |
| 3 | `fireSelectionChanged` | `FileEditorManagerListener.selectionChanged(old, new)` |
| 4 | `FrontendFileEditorHost.MyFileEditorManagerListener` | `fileEditorsModel.selectionChanged.fire(Frontend, old id, new id)` |

Main.java in both windows has two composites, so two editors: going from the left one (`index = 1`) to the right one
(`index = 4`) fires `(Frontend, Main.java#1, Main.java#4)`. Ours does the same. `visible` is set apart from this, from
each composite's own showing on the screen, so both of them are visible.

One difference, there before the splits: when the last tab closes, the client sends `new = null` and Ideate sends nothing.

## Addendum (2026-12-25, 00:34 IST): push 2, what was built

| Part | Where |
|---|---|
| The windows and their rules | `EditorsSplitters`, kept in step with the open files by `SessionState.settled()` |
| What a window's view keeps (scroll places, tab row, focus) | `EditorWindowState`, `EditorWindowStates.settle` |
| The view of one window, with one place for a tab's editor | `EditorWindowView` in `ClientScreen.kt` |
| The actions, when they are on and when they are hidden | `SplitActions`, `ClientSession.runSplitAction` |

- **Scroll place.** `Main.java` at line 40, then Split Right: both halves start at line 40, and each scrolls alone from
  there. With Split and Move the place goes along. The caret's line is brought into view in a new half.
- **Focus.** Every split action gives the focus to the editor of the current window
  (`EditorWindow.setAsCurrentWindow(requestFocus = true)`), also when it was in Project before. After a finger's tap it
  doesn't, since the focus would open the soft keyboard.
- **A file closed by the backend.** `[One.java | Two.java]` and Two.java is deleted: the right window stays and shows
  One.java, as IntelliJ does. A window goes only when the user closes its last tab. This replaces the last sentence on
  that in section 10.
- **A diff alone in its half.** A file opened from it goes to the half beside it, so the diff stays in sight
  (`FileEditorManagerImpl.getOrCreateCurrentWindow`).
- **A workspace file with a split.** Reading takes the first `<leaf>`. Saving rewrites only that one, and a file that
  only another `<leaf>` has isn't written into it as well.
- **Menus.** Window > Editor Tabs has the eight split rows. Those of `SplitAction` are hidden when they are off, those
  of `SplitterAction` are greyed. The tab's menu shows only those that are on. The group's other rows have an issue of
  their own.
- **Clicks on a tab (issue 778).** The middle button and Shift+click close it, Alt+Shift+click closes the others
  (`EditorTabbedContainer.TabMouseListener`).

## Addendum (2026-12-25, 00:45 IST): push 2, the live check

Desktop, `Main.java` in two windows on a scratch backend. Two faults showed only there, both fixed
with a test that failed before:

- The strip "Module JDK is not defined" was one panel for both windows: the right one had a gap,
  and after moving the divider a piece of the left one's. The backend paints one panel for each
  composite, so `SessionState.windowStrips` holds them by window and `stripsIn` picks one.
- Going back to a window (⌥Tab or a press) put the keyboard in the file's "Log:" box, so Backspace
  did nothing in the text. `addedLogpointBox` was null while a window wasn't current, so the old
  box looked new afterwards. It is always given now, with `isCurrentWindow`.

Seen working: Split Right from the tab menu, typing in both halves, ⌥Tab, Backspace, Enter, undo,
the divider, another tab in one half, the split tab's menu, Unsplit with the keyboard in the text.
Found on the way: ⌘W does nothing in the editor, though the tab menu shows it (issue 785).
Still to see on the tablet: the soft keyboard, and a window narrower than 600 dp.

## Addendum (2026-12-25, 01:06 IST): ⌘W, and the current half over the soft keyboard (786, 790)

- ⌘W (`CloseContent`; Ctrl+F4 in the default keymap) had no handler in Ideate: the key went to the backend, which has
  no editor window of ours to close. `closeContent` in `ClientScreen` does what `CloseAction` does with the
  `CloseTarget` of what has the focus: the selected tab of the current editor window; in a tool window its selected
  tab, or the window hides when that tab can't be closed. The terminal keeps its own `Terminal.CloseTab`.
- `aPhoneShowsOnlyTheCurrentWindowOverTheKeyboard` holds the 300 dp rule: which half shows, that it keeps the
  keyboard, and that the other half comes back scrolled as it was. Writing it showed 790 (docs/mobile-layout.md).
- The picture `editor-splits-three` had the time of a log line in it and failed now and then; its status bar now has a
  fixed text.
- After a closed tab the focus goes to the window's next tab, or to the editor after the last one. Without that it was
  nowhere, and the next ⌘W closed a tab in the editor. Seen live in Git: Console closes, then Git hides, then the
  editor's tab closes.
- A window opened by its key takes the focus as soon as it has something to focus, for up to a second. Git, whose
  content the backend paints, had nothing yet the first time, and the focus stayed in the editor.

## Addendum (2026-12-25, 02:23 IST): the focus in another layout, and after a click on a tab (792, 793)

**792.** The narrow, middle and wide layouts of `ClientScreen` are three trees. Compose takes the
focus from a view that leaves a tree, also when the same view comes back in the next one, so typing
stopped when the window got wider or narrower. IntelliJ has one layout and keeps the focus.
`KeepFocusInNewLayout` (ui/ToolWindows.kt) notes what has the focus in the composition that makes
the new tree, and asks for it again there: a tool window, the find bar's field or the editor's text.
Android's soft keyboard stays closed when it was closed before (`SoftKeyboard.giveFocus`). A dialog
isn't part of the three trees; its field keeps the focus by itself.

A tool window's own request reaches only its first view, so the letters for the commit message went
to the window's toolbar. `WindowFields` (ui/ToolWindows.kt) knows the text fields of the open tool
windows by name (`rememberFieldFocus`), and the one that had the focus gets it after its window. The
name is the document's key, but Debug's Evaluate field gets a new document in each layout and is
named "evaluate". A field for a watch or a new value closes when it loses the focus, as in IntelliJ.

Seen live on the Mac, wide to narrow and back: the editor, a split's right half, the find bar, Find in
Files and the commit message. In a test window in the background a save also removes the space at the
caret: the backend is told that the window isn't focused, and IntelliJ does the same then (issue 448).

The find bar's state moved from `EditorView` to `EditorPlace`, beside the scroll place: an open bar,
its text and its options now outlive a new layout as well.

**793.** A mouse click on an editor tab gave the focus to the tab. Now the tab takes none, and
`ClientSession.selectEditor(…, requestFocus = true)` gives it to the tab's editor, as
`JBTabsImpl.select(info, requestFocus = true)` does. A finger's tap doesn't ask for it, since that
would open the soft keyboard (a diff opens none, so there it does).

With the find bar open, a request for the editor's focus went to the bar's field, the first view in
the editor that can take it. `EditorView` has a `textFocus` for the text itself.

## Addendum (2026-12-25, 03:03 IST): push 3, splits that stay

**The workspace file.** `JetBrainsWorkspace` reads and saves the whole tree, not only its first
`<leaf>`: `<splitter split-orientation split-proportion>` with `<split-first>` and
`<split-second>`, as `EditorsSplitters.writeExternal` does. JetBrains Client uses the same file. In
IntelliJ "vertical" means one above the other, our `stacked`. Two attributes are ours, and only
written when they are needed:

| Attribute | Where | Example | When |
|---|---|---|---|
| `ideate-current` | `<leaf>` | `true` | in a split, on the current part (IntelliJ saves none) |
| `ideate-preview` | `<entry>` | `EDITOR PREVIEW false` | a preview layout IntelliJ's own state can't say |

A Markdown tab is saved as `split-provider[text-editor;markdown-preview-editor]` with its
`split_layout` (`SHOW_PREVIEW`), the editor IntelliJ has for it.

**Opening the project.** The parts are on the screen at once, as in
`EditorsSplitters.UiBuilder.process`; `SessionState.awaited` names the files whose text is still on
its way. A file that is gone leaves its parts, and a part without files goes. A file open in two
parts opens once, then `requestWindowEditor` asks for the editor of each other part, and
`putWindowCarets` puts that part's caret and scroll place back.

**A new session and a killed app.** `HandOver` carries the splitters and preview layouts, and
`SavedScreen` keeps them, so the parts stay on the screen until the backend answers.

**Known limit.** A file whose editor Ideate can't show leaves an empty part until it is closed
(comment at `SessionState.awaited`).

**Seen live on the Mac** (scratch backend): Two.java in both halves with carets at 2:18 and 5:14, the
divider dragged to 0.347. After a restart of app and backend both halves, both carets, the divider
and the current half were back. Typing in each half shows in the other. A Markdown file opened in the
right half with "preview only": the same after a cut connection of six seconds, and after another
restart. ⌘W in the Run window closes its tab, and the halves stay (786).

**Not checked live:** the saved file opened in JetBrains Client, a new session while the app stays
open (`HandOverTest` covers it), a phone or tablet, ⌘W in Debug.

## Addendum (2026-12-25, 04:05 IST): the saved file in JetBrains Client, and back (811, 812)

One file, opened in turn by a scratch JetBrains Client and by Ideate: four parts, two of them nested,
Two.java in more than one part, a terminal in the editor, Notes.md in preview only.

**Ideate's file in JetBrains Client.** Parts, nesting, proportions and tabs are right, and
`ideate-current` does no harm. Two things looked different, and neither comes from Ideate:

| Seen | Why |
|---|---|
| Notes.md shows text and preview | JetBrains Client uses the layout chosen last (`lastUsed`), not the tab's `split_layout`; the same with its own file |
| The terminal is selected instead of Main.java | JetBrains Client had stored an old `file-id` for Main.java, which Ideate keeps; with the right id Main.java is selected |

**JetBrains Client's file in Ideate.** All four parts come back as they were.

**What Ideate dropped (811).** A terminal's `<file>` was written anew, so `excluded-from-tab-limit`,
`managing-fs`, `isUserDefinedName`, the colour and icon in `<tab>` and the icon at the end of its
address were gone, and JetBrains Client showed the tab without an icon. Another tool window's tab was
removed. Now `terminalFile` changes the stored `<file>`; `save` keeps each tab it can't show at its
place, and the unknown attributes and elements of `<leaf>`, `<splitter>`, `<split-first>`,
`<split-second>`, `TerminalSessionPersistedTab` and `TerminalTabsStorage`. Saving JetBrains Client's
own file now changes only `ideFingerprint` (IntelliJ works it out again), `ideate-current` and the
carets.

**A file that can't be read (812).** The exception reached the session. `parse` now does what
`FileBasedStorage.processReadException` does: the project opens as if nothing was saved, and `write`
leaves the file as it is (`blockSaving`). An empty file is written anew. The same goes for
`.idea/workspace.xml` with the project's id. Seen live with a file cut off in the middle: the project
opened, and the file was the same afterwards, byte for byte. IntelliJ also shows a notification;
Ideate only writes a line to its log.

**Known limit.** A half that has only tabs Ideate can't show isn't kept as a half: its tabs go to the
part before it (comment in `JetBrainsWorkspace.save`).

JetBrains Client saves its tabs only on Exit, and asks twice: whether to keep the backend running, and
then to share the experience.

## Addendum (2026-12-25, 04:51 IST): a floating keyboard, no open file, and the kept file in JetBrains Client (815, 816)

**815.** `SoftKeyboard.isOpen` asked how much room the keyboard takes at the bottom. Gboard floats over
a free window and takes none (0 px), so an open keyboard counted as closed, and `giveFocus` closed it
when the width changed. Android now asks `WindowInsets.isVisible(ime())` (`LocalSoftKeyboardOpen`).
Seen on the tablet in a free window, 1800 px to 620 px wide and back: open stays open, closed stays
closed, in the editor and in a diff's right side.

**816.** With no open file the backend answers the breadcrumbs with nothing, which keeps the old ones
(issue 206), so the closed file's path stayed. JetBrains Client shows only the project then
(measured), and so does `shownBreadcrumbs` now.

**The file saved since 811, opened in JetBrains Client:** four parts at their places and sizes, the
terminal's tab with its icon, Notes.md in preview only.

## Addendum (2026-12-25, 05:40 IST): Open in Right Split, the opposite group, and a half that isn't drawn (737, push 4)

**Open in Right Split** (`OpenInRightSplitAction`, ⇧Enter and Alt+double click) is in the Project
pane, Find in Files, Recent Files with the Switcher, and Search Everywhere. The file opens in the
window right of (or below) the current one, or in a new one there (`EditorsSplitters.openInRightSplit`).
In Recent Files one Alt+click is enough, and the selected row and the one under the mouse have
IntelliJ's icon (`JBListWithOpenInRightSplit`).

**Search Everywhere** passes the pressed modifier to the backend, which asks for the file with
`openMode` `RIGHT_SPLIT`. What it sends depends on the file (seen live):

| File | The request comes on | Ideate |
|---|---|---|
| not open | a new composite | only the right window has the tab |
| open | the composite it has | the tab stays, the right window asks for an editor of its own (`requestComposite`) |

**Tab menu:** Move to Opposite Group, Open in Opposite Group (both only with exactly one window beside
it in the same split) and Change Splitter Orientation, which is also in Window | Editor Tabs.

**A half Ideate can't draw is kept.** The known limit of the addendum of 04:05 is gone:
`JetBrainsWorkspace.save` puts a `<leaf>` without any tab Ideate can show back at its place. Seen
live: a part with a file of the client's own machine (`file://…/Local.txt`) isn't drawn; after Change
Splitter Orientation in Ideate, JetBrains Client opened the file with all four parts, Local.txt in its
own.

**The last second.** Tabs, carets, scroll places and splits are written one second after a change. They
are now also written at once when the session stops or Android sends the app to the background
(`ClientSession.saveEditorsNow`).

**Seen live on the Mac** (scratch backend): all of the above except the lines below.

**Not checked live:** closing within the second (`aChangeJustBeforeTheEndIsSaved` covers it), ⇧Enter in
the Project pane, Alt+double click in Find, Window | Editor Tabs, ⌘W in Debug, a phone or tablet.

**Open:** the View menu, the Project pane's context menu and the other Project panes (#828).

## Addendum (2026-12-25, 05:39 IST): what follows the chosen half (issue 822)

With `Greeter.java` on the left and `Main.java` on the right, a click on the left tab left the
Structure window on `Main`. The backend's `StructureViewWrapperImpl` looks for a new file only when
`ActivityTracker`'s count has moved. A tab that comes to the front is highlighted, which counts; the
other half's file is on screen already, so nothing did. Ideate now sends the "window gained the focus"
event once more after the new selection, while the area is split and Ideate has the focus (deviation
D95). `IdeEventQueue` counts it.

Seen on macOS with a 263.7307.200 backend, `Alphabet.java` left and `Main.java` right, a click on each
tab:

| What | Result |
|---|---|
| Structure | follows both ways |
| Breadcrumbs, line and column, Problems' File tab | follow both ways, as before |
| Project, "Always Select Opened File" | Ideate's Project menu doesn't have it |
| Disk refresh, activation, highlighting | none is started by the switch (debug log) |
| Rename in place | still running after the switch and back |
| Completion list | hidden while the other half is chosen, there again after going back |
| Ideate not in front | no event |

Not measured: whether JetBrains Client's Structure window follows here, and whether its breadcrumbs keep
the old name after a file is renamed, as Ideate's do. It changes the half only when its window has the
focus, and the test windows stay in the background.

## Addendum (2026-12-25, 06:14 IST): dragging a tab (issue 764)

Measured in JetBrains Client 263.7307.200 on macOS (Islands Dark). The rules without a measurement are
from the sources named.

| Case | JetBrains Client |
|---|---|
| Start | 7 from the press, primary button, not on the × (`MouseDragHelper`) |
| Along the row | the tab follows the pointer inside the row; a neighbour changes places once the tab has moved its width ÷ 1.3 (`DragHelper.processDrag`) |
| Out of the row | a tenth of the row's height up or down, or past the row's ends; then it stays out until the release (`SingleRowLayoutStrategy.isDragOut`) |
| While out | the tab leaves its row; a picture with icon and name, without ×, 101 × 39 for `Main.java`, centred on the pointer |
| Over an edge | a fifth of the part on each side (`TabsUtil.getDropSideFor`): the half below the row is filled with `DragAndDrop.areaBackground`; the release splits there |
| Over the middle | everything below the row is filled; the tab goes after the selected one |
| Over a tab of a row | a rounded gap opens in front of it, nothing else is filled; the row counts 15 above and below as well |
| Over the blank part of a row | the upper edge |
| The only tab over its own part | the whole part is filled, its blank row twice; the release changes nothing |
| The only tab elsewhere | its blank row stays filled; the emptied part goes on the release |
| ⌘ held (Ctrl elsewhere) | the file stays in its old part too; Ctrl on a Mac is a normal move |
| A terminal | the same, its session goes on; with ⌘ it is in both parts and the old one goes blank (D97) |
| Its own editor meanwhile | the neighbour's file is shown (D98) |
| Escape | the tab is back |

Not measured: along the row, Escape, and a release outside the editor area.

**Parts.** `EditorTabDrag` holds the drag and the places, `ClientSession.dropTab` →
`EditorsSplitters.drop` does the drop. The gesture (`followDrag`) and the finger's rule are the ones of
the tool windows' buttons (D37). A release outside every part opens a
window of its own on desktop (#738, `docs/plans/editor-windows.md`) and puts the tab back on Android;
so far that goes for one over the Terminal tool window too, which JetBrains Client takes (#833).

**A terminal's scroll place.** `EditorPlaces.ofTerminal` keeps a terminal tab's `TerminalPlace`, and
`EditorWindowStates.settle` takes it along to the tab's new part, as it does a file's. The first live
run showed why: a terminal held at its lines 37 to 50 jumped to its last line after the drop. The place
also outlives a change to another tab and back. The selection and the find bar don't move along.

**Checked live** against a real backend. On the Mac: to an edge, along the row, onto another part's row,
a copy with ⌘, a terminal with a running command (rows 77 to 103 in view before and after). On the
tablet (Android 14, Galaxy Tab S6 Lite) by finger: the long press's menu closes as the finger moves on;
the picture hangs above the finger; the edge splits; the row is reordered; a release outside every part
and the app going to the background put the tab back. With the soft keyboard open the menu hides it, as
every menu does, and it is back when the drag starts. The editor's height changes with it, so
`EditorWindowState.bounds` is state: a resting finger's filled half would keep its old size otherwise.
The second finger is covered by tests only.

## Addendum (2026-12-25, 07:37 IST): Maximize Editor, Normalize Splits, Stretch (issues 762, 761)

| Action | IntelliJ | Ideate |
|---|---|---|
| Maximize Editor | `MaximizeEditorInSplitAction`: every divider around the editor goes to 0.9 (editor in the first half) or 0.1, those inside its neighbours stay | `EditorsSplitters.maximizedOrEven` |
| Normalize Splits | The same action when no divider can go further: all dividers of the window to 0.5 | the same, `isMaximized` |
| The move | 350 ms, `Easing.EASE` (bezier .25, .1, .25, 1) | `ClientSession.animateSplits`; dragging a divider ends it |
| Stretch Editor to Top, Left, Bottom, Right | `StretchSplitAction`: the nearest divider of that direction moves 50 px at once, unless the part that shrinks is 60 px or less | `EditorsSplitters.stretched`, sizes from `ClientSession.splitLengths`, which each window of the system sets for its own editors |
| Places | Window > Editor Tabs, Find Action; no shortcut; not in the tab's menu | the same |

"Left" and "Right" name the way the divider goes, not the part that grows: Stretch Editor to Left in the
left part makes it smaller, as in IntelliJ. Example: a 1000 px wide split at 0.5 goes to 0.45. The menu
row's text is "Maximize Editor/Normalize Splits" while it is off, and the one of the two it does while it
is on. On a phone, which draws side-by-side parts one above the other, Left and Right move that divider.

Measured in JetBrains Client (Window > Editor Tabs opened with `Main.java`, which has a divider only at
its right): "Split and Move Down", "Stretch Editor to Left", "Stretch Editor to Right", "Change Splitter
Orientation", "Maximize Editor", "Unsplit". Top and Bottom are off there; the popup leaves out what is off, the menu bar greys
it (`StretchSplitAction.update` sets only `isEnabled`), and Ideate greys it too. Checked in Ideate on the
Mac with four parts: Maximize took all three dividers to 0.1/0.9, Stretch Editor to Right moved one by
50 dp, Normalize Splits put all three at 0.5, and the workspace file held 0.5 for each afterwards.

## Addendum (2026-12-25, 08:50 IST): Window > Editor Tabs, the tab rows (issue 785)

The order and the lines are those of IntelliJ's `EditorTabsGroup` (`PlatformActions.xml`). All of these
actions run in the client; `EditorTabActions` has their rules.

| Row | IntelliJ | On when |
|---|---|---|
| Select Next / Previous Tab | `NextTabAction`, `PreviousTabAction`: round and round, the focus goes along | the part has more than one tab; with the focus in a tool window, that window has |
| Show Hidden Tabs | `TabListAction` | tabs don't fit in the row; else the row is left out |
| Close Tab | `CloseAction` | a tab is open; a focused tool window closes its own tab |
| Close Other Tabs | `CloseAllEditorsButActiveAction` | more than one tab |
| Close All Tabs | `CloseAllEditorsAction` | a tab is open |
| Close All but Pinned | `CloseAllUnpinnedEditorsAction` | a tab is open; Ideate has no pinned tabs yet (#851) |
| Close Tabs to the Left / Right | `CloseAllToTheLeftAction`, `CloseAllToTheRightAction` | there are some |
| Close All Read-Only | `CloseAllReadonlyEditorsAction` | a file in question can't be written |
| Reopen Closed Tab | `ReopenClosedTabAction` | a tab was closed in this part, or, from outside the editor, any recent file; else left out |
| Pin Tab, Keep Tab Open, Configure Editor Tabs… | | grey: #851, #835, #853 |

"All" is `CloseEditorsActionBase.getFilesToClose`: with the focus in the editor the tabs of that part, and
in a split the text says so ("Close All Tabs In Group"); from anywhere else the tabs of every part.
Example: One and Two at the left, Two at the right. With the caret at the right, "Close All Tabs In
Group" closes one tab; from the Project window, "Close All Tabs" closes three.

A closed tab is kept with its place in the part (`EditorWindow.closed`), the last ten of each part.
A reopened file goes back between the same tabs. Read-only pictures aren't counted: Ideate asks the
backend about writing only for files with text.

**The focus.** The key to the next tab in a tool window switches its content, and the focus went away
with the old one, so the same key pressed again went to the editor. The window now asks for it again, and
the Problems pages without rows take it as IntelliJ's empty tree does, by a click too.

Checked live on the Mac against a real backend: both keys in the editor and in Problems, the menu in a
split (its texts, grey rows and lines are those of JetBrains Client), Show Hidden Tabs, Close Tabs to the
Left, Reopen Closed Tab. Not tried live: read-only files, Debug, Terminal.

## Addendum (2026-12-25, 08:58 IST): Open in Right Split in the menus (issue 828)

`OpenInRightSplitAction` runs only in the client, so the backend's menus don't have it and Ideate adds it.

| Place | IntelliJ | Ideate |
|---|---|---|
| Project pane's menu | first in `SplitRevealGroup` | `ActionMenus.show(clientItems = …)` puts the item first in the backend's group of that id |
| View menu, Find Action | after Jump to Source | a row of `MainMenuClientItems`, `On.PROJECT_FILE` |

Both show the icon and ⇧⏎, and leave the item out without a selected file, e.g. for the folder `src`.
The file opens in the right half and gets the focus.

Measured in JetBrains Client: the Project pane has the item in both places. In the Packages pane the View
menu for class `Three` has Jump to Source and Show Source but not this item, and running the action there
does nothing. Ideate therefore adds nothing for Packages and Scopes. The lower end of the Packages pane's
own menu was cut off and not seen.

Checked in Ideate on the Mac: `Notes.md` through the Project menu and `project.iml` through Find Action
opened in the half to the right; `src` has no item. The View menu itself, in the macOS menu bar, was not
opened live; tests cover it.

## Addendum (2026-12-25, 09:12 IST): the two advanced settings for splits (issue 763)

Both are settings of the client's side in IntelliJ, so they aren't asked of the backend. Ideate reads
them from `options/advancedSettings.xml`, like the size of the line numbers. The file has only
values that differ from the default:

| Setting | Default | Entry when changed |
|---|---|---|
| "Equalize proportions in nested splits" | off | `<entry key="editor.normalize.splits" value="true" />` |
| "When navigating to a file, prefer selecting existing tab in inactive split pane" | on | `<entry key="editor.open.inactive.splitter" value="false" />` |

- **Equal parts** (`EditorWindow.normalizeProportionsIfNeed`, here `EditorsSplitters.equalizedAround`):
  after a split, an unsplit and the close of a part, the dividers around the window are set from the
  inside to the first divider of the other direction. Three parts in a row: 1/3 and 1/2 instead of
  1/2 and 1/2. Nothing happens when the outermost divider goes, as in `removeFromSplitter`.
- **Open in the current part** (`FileEditorManagerImpl`, `forceUseActiveSplitter`): with the setting
  off, a file that is open in the other half gets a tab in this one too, with an editor of its own.
  `ClientSession.showEditor` is where every way to an open file ends, so it does it there.
- **Read once**, when the project has loaded. IntelliJ uses a change at once; in Ideate it needs a new
  connection, as the other settings read from this file do.
- **Found with it**: a file open in two parts has two editors on the backend, and Go to File names
  one of them. Ideate knew the path only for the one used last and did nothing for the other, also
  with the default settings. It now looks through the editors of all parts.

## Addendum (2026-12-25, 10:01 IST): the tab limit (issue 847)

**Settings > Editor > General > Editor Tabs > Tab limit** (`EDITOR_TAB_LIMIT` in `ui.lnf.xml`, 30 without
it) counts for each editor window, as in `EditorWindow.trimToSize`. The client's own value is used.

| When | What closes |
|---|---|
| A file gets a new tab, also by a split, a drop or a dock | `getTabClosingOrder`: files not in Recent Files, then the one not used for the longest time, the selected tab last |
| A project is reopened with more saved tabs | the first ones, as in `UiBuilder.process`; a tab pinned in JetBrains Client stays |

Example with a limit of 3: `picture.png`, `notes.md` and `circle.svg` are open and `circle.svg` was used
least recently. Opening `swap-two.txt` closes `circle.svg`.

Never closed: the file that just opened, terminals (they don't count either), and a file with letters the
backend hasn't confirmed; it can go when the next tab opens.

`SettledState` tells of each new tab, because every way to open one ends there.

Not done: "Close non-modified files first" (off by default), pins set while Ideate runs (it has none), and
the limit of 1 in Distraction Free Mode. A lower limit counts from the next new tab or start.

Checked live on the Mac with a limit of 3: 14 saved tabs came back as the last 3; four files opened one after
the other each closed the oldest tab; text typed into a file that was then closed was there when it was
opened again, and ⌘S saved it.

Compared with JetBrains Client, also with a limit of 3:

| Step | JetBrains Client |
|---|---|
| `latin.txt`, `swap-one.txt`, `swap-two.txt` opened, back to `latin.txt`, then `tick.sh` opened | `swap-one.txt` closes |
| `swap-two.txt` changed and not saved, later the one used least recently | closes; the letters are there when it is opened again |
| `swap-one.txt` pinned and used least recently | stays; `latin.txt`, the next one, closes |

Reopening a project with more saved tabs than the limit was compared with IntelliJ's sources only.

## Addendum (2026-12-25, 10:27 IST): pinned tabs (issue 851)

Pin Tab works in the tab's menu and in Window | Editor Tabs. A pin belongs to a tab in one part
(`EditorComposite.isPinned`), so it is in `EditorWindow.pinned`: a file open in two parts can be pinned in
one of them. The backend hears nothing of it.

| What | How IntelliJ does it, and Ideate |
|---|---|
| Order | `JBTabsImpl.groupPinnedFirst`: a pinned tab changes places with the first unpinned one. Pin `c` in `a b c`: `c b a`. Unpin it: still `c b a`. |
| The pin | In the place of the close button, also on a tab that is neither selected nor under the pointer. A click unpins, it doesn't close (`CloseTab`). |
| Stay open | Close Other Tabs, Close All but Pinned, to the Left, to the Right, Read-Only, Alt+Shift+click. |
| The tab limit (addendum above) | A pinned tab counts and stays open, also one pinned in Ideate. |
| Close anyway | Close Tab, Close All Tabs, a middle click. |
| Close All but Pinned in the tab's menu | Only with pinned and unpinned tabs in the part (`CloseAllUnpinnedEditorsAction`). |
| The pin goes along | Split, Split and Move, Unsplit, a new file name, Reopen Closed Tab. Not with Move to Opposite Group. |
| Drag | Dropped before a pinned tab: pinned. A pinned tab dropped behind an unpinned one: unpinned. |
| Saved | `<file pinned="true">` in the project's workspace file, as JetBrains Client keeps it. |

Seen in Ideate on the Mac: the menu, the order, the pin, the click on it and the saved file. Dragging and
Window | Editor Tabs are covered by tests only.

Left out: the advanced setting `editor.keep.pinned.tabs.on.left` (Ideate has its default, on), "Show pinned
tabs in a separate row", and Keep Tab Open (`#835`).

## Addendum (2026-12-25, 11:01 IST): pinned tabs after a restart and dragged (issue 851)

Seen in Ideate on the Mac: `alpha.iml` pinned in `Alphabet.java`, `alpha.iml` moved to the front, and after a
restart of Ideate and the backend it was still first and pinned. Dragged behind `Alphabet.java` it lost its
pin, on screen and in the workspace file.

## Addendum (2026-12-27, 16:04 IST): a finger's tap gives the text the focus too (issue 900)

This replaces the rule for fingers in the addenda on 792 and 793. With the keys in Project, a tap on a tab
showed the file but left the keys in Project, so `Ctrl+Z` from a real keyboard undid nothing. The focus was
held back because it opens the soft keyboard. `SoftKeyboard.giveFocus` can give it and keep a closed
keyboard closed, so every request for the editor's focus now goes through it (`KeepEditorFocus`):

| The keys were in | Soft keyboard before | After a tap on a tab |
|---|---|---|
| Project or the terminal | closed | the text has the focus, the keyboard stays closed |
| the terminal | open | the text has the focus, the keyboard stays open |

The same holds for a file opened from a tool window by a double tap or Enter, a request from the backend,
and a split. Still as before: a file picked by finger in the Switcher, Recent Files or File Structure.

Seen on a tablet and a phone emulator, each time with a letter typed right after the tap. On a phone held
upright, leaving the terminal's page closes the soft keyboard before a tab can be tapped.

## Addendum (2026-12-27, 22:10 IST): letters typed right after a drop (issue 951)

A tab dropped into a new split lost a letter typed in the next frame. In IntelliJ none is lost: AWT keeps
the keys typed after a focus request until the focus has arrived
(`DefaultKeyboardFocusManager.enqueueKeyEvents`). Compose has no such queue, so the time without a focus must
not last until the next key. Measured frame by frame, with a letter before each frame:

| Frame after the drop | Before | Now |
|---|---|---|
| 1 | the old editor is gone; the new one is asked, but isn't laid out yet and refuses | it takes the focus once it is laid out, in the same frame (`EditorWindowState.placed`) |
| 2 | the letter typed here is lost; the root, then the editor get the focus | the letter arrives |

This covers a new editor window. An editor that is replaced inside a window that keeps its place still
gets the focus a frame later, as before.

## Addendum (2026-12-28, 03:01 IST): a restored tab was there twice (issue 977); the scroll place after a reconnect (issue 830)

With a file open in both halves, a restarted backend sends its editor before the answer that names the file.
The tab is `document-<id>` until then, and goes to the current half. The name then turned this placeholder
into a second tab of the same file. `EditorsSplitters.rename` now drops the placeholder when the file has a
tab already. With one window nothing was seen: its tabs are the list of open files.

Issue 830 (the first click on a half's tab after a reconnect scrolled it to the caret) no longer happens.
Tried on macOS with the left half scrolled to line 15 and its caret at 1:1:

| What happened to the connection | After the click on the left half's tab |
|---|---|
| cut for 25 s, the same session goes on | still at line 15, caret 1:1 |
| the backend was restarted, joined with its new link | still at line 15, caret 1:1 |
| cut, and Ideate got a new session by itself (forced in a trial build) | still at line 15, caret 1:1 |

## Addendum (2026-12-28, 04:36 IST): Keep Tab Open (issue 835)

Keep Tab Open is there now, in the tab's menu for a preview tab and in Window | Editor Tabs. See
[preview-tab.md](preview-tab.md).

## Addendum (2026-12-28, 07:30 IST): a terminal's tab over the Terminal tool window (issue 833)

The Terminal window takes a terminal back from the editor now (`TerminalDockContainer`). This replaces the
last sentence on a release outside every part in the addendum on dragging a tab.

| Let go over the Terminal window | What happens |
|---|---|
| a terminal's tab, one cell | the window is filled with `DragAndDrop.areaBackground`; the tab goes behind the others and is selected |
| a terminal's tab, a split window | the cell under the pointer is filled and takes it; between two cells it is the nearer one |
| a terminal's tab from an editor window of its own | the same; if it was the last tab there, that window closes |
| a file's tab | nothing is filled; as for every release outside (a window of its own on desktop, back on Android) |
| Escape during the drag | the tab is back |

The shell goes on. Tried on macOS with a loop that prints a numbered line each second: moved to the editor
and dragged back, no line was missing.

`EditorTabDrag.terminalCells` holds the cells' places while the Terminal window shows; `terminalDrop` is the
one under the pointer. With the window hidden there is no place to drop.

Not compared with JetBrains Client yet: what exactly the colour covers, and ⌘ (here it moves the tab, it
doesn't copy it). A terminal's tab can't be dragged from the Terminal window into the editor; Open as Editor
Tab does that.

## Addendum (2026-12-28, 08:20 IST): the colours over the Terminal tool window (issue 833)

This corrects the addendum of 07:30. A terminal's editor tab is taken by `ToolWindowEditorTabDockContainer`
(the registry key `toolwindow.open.tab.in.editor` is on), not by `TerminalDockContainer`, and the colours
are the tool window's own:

| During the drag of a terminal's tab | Colour | Example |
|---|---|---|
| it has left its tab row, the pointer is not over the Terminal window | `ToolWindow.DragAndDrop.hintBackground` over the whole window with its header | #1c222e over #191a1c in Islands Dark, as measured in JetBrains Client |
| the pointer is over the Terminal window | the first colour goes; the cell that would take the tab gets `ToolWindow.DragAndDrop.areaBackground` | one cell: the whole window |

⌘ moves the tab in IntelliJ too (`moveContentToToolWindow` closes the editor tab), as here. So nothing here
deviates. One small difference stays: in a split window the line between two cells has no colour here.

Seen on macOS in Islands Light with one cell: both colours, and the tab back in the window after a release
with ⌘ held. A split window only by tests.

## Addendum (2026-12-28, 20:51 IST): selected text dragged to another editor (issue 849)

What IntelliJ does, read in the sources, not compared live (`EditorTransferHandler`, `EditorImpl.handleDrop`,
`EditorImpl.runMouseDraggedCommand`):

| | IntelliJ | Ideate |
|---|---|---|
| Move or copy | moves; copies with ⌘ or ⌥ on macOS, Ctrl elsewhere | the same |
| Afterwards | the target has the focus, the dropped text is selected there, caret at its start | the same |
| Read-only source | always copies | the same |
| Read-only target | takes nothing | a side of a diff or a preview takes nothing; a file that is read-only on disk gets the usual question, and the source keeps its text until the answer |
| Commands | "Paste", then "Move Selection", both in the group `DND_COMMAND_GROUP` | the same, in one group |
| Order | deletes whatever became of the insertion | deletes after the insertion is confirmed (D135) |

The two halves of a drop between files:

1. `EditSession.dropIn` sends the insertion, then the marker that asks the backend for the document's version.
2. Both are answered and the text is still in: `EditSession.dropOut` sends the deletion to the other file.
   It looks for the dragged text where typing has moved it to. Example: `bar` is dragged and the user types an `e` in it
   before the answer: `bear` stays.

The two halves of one split file have one text, so there it is one change as within an editor (D82).

An ordinary paste in Ideate already goes to the backend as its action `EditorPaste`, and could be waited for in the same
way. It takes the text from the backend's clipboard, though, so a drop would replace what the user copied. Not built.

Only editors in the same window of the system take such a drop, and only the mouse drags.

Undo is one step over both files. The backend joins commands only while each one names the same group
(`CommandMerger.shouldFlush`), so the selection that Ideate sends between the two halves names it too; without that it
was one step for each file. IntelliJ on its own asks before it takes back a change in several files
(`UndoableGroup.shouldAskConfirmation`); a backend for remote development doesn't, so no question comes in Ideate.

Seen live on the Mac on 2026-12-28 with IntelliJ 263, One.java and Two.java side by side:

| Done | Result |
|---|---|
| Moved, then ⌘Z in Two.java | both files as before, no question |
| ⌘⇧Z in Two.java, then ⌘Z in One.java | both halves again, then both files as before |
| Moved, Two.java's tab closed, ⌘Z in One.java | both files as before, also Two.java when it is opened again |
| Moved, ` // more` typed in Two.java, ⌘Z in One.java | only One.java has its text back, Two.java keeps text and comment; ⌘Z twice in Two.java takes back the comment, then the insertion |
| Moved to Two.java and straight back | two steps: one ⌘Z takes back only the second drag |
| Copied with ⌘, then ⌘Z | One.java never changed, the copy is gone after one ⌘Z |
| Moved within One.java, then ⌘Z | one step, as before |

Not seen live: a refused insertion or deletion (tests only), and Undo after a refused deletion. The backend has got the
same commands then as for a copy.
