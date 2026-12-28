# Merge window

Research and plan for issue 690, 2026-12-24 (IST). No code yet. Issue 689 will open the window for edits the backend hadn't confirmed.

## What the backend sends today

Traced on the desktop at main ccd3cd01, with a scratch backend and a scratch Git repository.

| What the user does | What the backend opens | What Ideate shows |
|---|---|---|
| Git > Resolve Conflicts > Resolve Manually | a dialog, 1000 × 700, "Merge Revisions for …" | the whole window |
| Unshelve onto a line that has changed | a dialog, 1000 × 700, "Patch Conflict for …": Local version, Result, Patched version | the whole window |
| the command line `merge left right base output`, sent to the running backend | a frame of its own (`WindowWrapper.Mode.FRAME`) | nothing (issue 697) |
| a double click on a file with a conflict in the Commit window | a diff tab with three sides | the toolbar and an empty space (issue 696) |

The dialogs are painted by the backend. The protocol has no model for a merge: `DiffComponentConverter` knows only the one-side, two-side and unified viewers.

What was tried in the two dialogs:

| | Git conflict | Unshelve |
|---|---|---|
| accept arrow in the gutter | works; the very first click right after the window opened did nothing, reason not known | works |
| typing in Result, Undo | works | not tried |
| scrolling, all three together | works with the wheel | not tried |
| Apply Changes | not tried | works, with the question about the conflict that is left; the file had the accepted line |
| Save and Close | closes the window; the file was not looked at | – |

Not tried: Accept Left, Accept Right, Abort, the toolbar's buttons, anything by touch.

Faults seen: a dialog loses most of its picture when a second one opens over it (issue 694). At 390 dp the window is shown at 0.75 and cut at the right, and the code lets a finger move the dialog but not scroll the texts (issue 698).

## Can the backend open the window for texts Ideate has?

No good way was found.

| Way | Why not |
|---|---|
| `merge` on the command line (`MergeApplication`) | needs a shell on the host and files there, and opens a frame, which doesn't arrive |
| the action `Merge3Files` (`MergeFilesAction`) | registered as internal, needs three selected files, and asks for no dialog either (`DiffUtil.getWindowMode`: a frame unless a modal dialog is open) |
| a made-up shelf entry, then Unshelve | writes into the user's project and shelf, and shows the Unshelve dialog first |

## Proposal

1. Merges the backend opens stay as they are, painted by the backend. Their faults are the issues above.
2. For issue 689 Ideate gets a merge window of its own, with IntelliJ's comparison code.

### Parts

| IntelliJ | Ideate |
|---|---|
| `ByLineRt.merge`, `MergeRangeUtil.getLineMergeType`, `MergeResolveUtil.tryGreedyResolve` | the same classes, from `intellij.platform.util.diff.jar` (562 KB) in the client's lib folder. Not in the build yet, not tried on Android. Issue 689 needs it too: who builds first adds it |
| `MergeModelBase`, `MergeConflictModel`, `TextMergeChange` | new `session/MergeModel.kt`, without UI: the changes with their line ranges, which side is resolved, and the result's text. IntelliJ's classes need its `Document` and `UndoManager`, so the logic is copied, not the class |
| `TextMergeViewer`, `MergeThreesideViewer` | new `ui/MergeWindow.kt`, three `EditorView`s |
| `SyncScrollSupport.ThreesideSyncScrollSupport` | `SyncScroll` of `DiffPanes.kt`, once per pair of sides |
| divider and gutters | `DiffDivider` and `DiffGutter` |
| `ThreesideMergeHighlighters`: accept arrow, Ignore, magic wand | the gutter icons issue 650 brings to `DiffGutter`, so 650 comes first |
| `MergeWindow`: `DialogSizes.extraLarge` | Ideate's dialog |

### Behaviour, as in IntelliJ

- The result starts as the base text (`setInitialOutputContent`), and every change waits for an arrow. "Apply non-conflicting changes" takes the others at once.
- Accept replaces the base lines. When one side of a conflict was taken, the other side's arrow appends.
- One click is one step for Undo, and Undo brings the arrow back, too.
- Accept Left and Accept Right take one whole text. Apply Changes asks when conflicts are left. Abort asks before it closes.
- Typing in Result moves the ranges of the changes under it (`processDocumentChange`).

### Differences to IntelliJ, for a decision

- **The result is Ideate's own text until Apply.** IntelliJ changes the file's document while the user merges. Here a connection that drops in the middle must lose nothing, so the file gets one edit at Apply, which one Undo takes back. If the file changed again meanwhile, the merge starts again with the new text and says so. Needs a D entry.
- **A phone.** Three columns need about 800 dp (60 for each gutter and 200 for each text; to be measured). Below that the three texts are stacked at full width: left, Result, right, about 9 lines each on a phone, scrolled together, with the previous and next change buttons. While the keyboard is open only Result shows. It uses the same three panes and arrows. Needs a D entry.
  - Not chosen: one column with the conflicts one by one, as it needs a second way to show and accept a change. One text at a time with tabs, as the user can't compare.

### Which text is on which side

Issue 690 says left is the restored text and right the file as it is now. IntelliJ's Unshelve, seen today, has it the other way: left is Local version, right is Patched version. `ApplyPatchUtil.applyContent` has the order of the issue only with `reverse`. Proposal: as Unshelve shows it, so left is the file as it is now and right the restored text.

### Steps, each its own push

1. The jar and `MergeModel` with tests: changes on one side, a conflict, accept then append, ignore, typing inside and above a change, Undo, texts without a line break at the end. Run once on Android.
2. The window, wide layout, accept and ignore arrows, Apply and Abort; issue 689's `showConflict` opens it. After issue 650.
3. The toolbar: previous and next, apply non-conflicting, the magic wand, reset.
4. The stacked layout, checked on a phone.

Left out: Show Details, the comparison settings, import changes and AI resolve, and syntax colours that follow typing in Result, as the backend doesn't know this text.

## Addendum 2026-12-24 15:57 IST: decisions

| Question | Decision | By |
|---|---|---|
| A window of Ideate's own | yes, for issue 689 only; the backend's merges stay painted. It takes any three texts, so issue 697's frame could use it later | intellij-head |
| The result is Ideate's own until Apply | yes, with a D entry. Apply compares again: if the file changed since the window opened, it is not overwritten but shown as a new round. Closing without Apply keeps the kept text | intellij-head |
| A narrow window | the three texts stacked at full width: Local version, Result, Patched version, about 9 lines each, scrolled together, previous and next change below. While the keyboard is open only Result shows. Same panes and arrows as the wide window. With a D entry | the user, 2026-12-24 |
| When it is narrow | by the window's width, not the device, so also for a narrow window on a tablet. The exact width goes into the layout table | intellij-head |
| Which text is where | left Local version, right Patched version, as Unshelve | intellij-head |

## Addendum 2026-12-24 17:07 IST: step 1, the model

`session/MergeModel.kt` holds the merge without a window. IntelliJ keeps the result's document, the changes' lines and Undo in three places. Here each step makes a new `MergeState` (the result's lines and the changes), and Undo goes back to the state before.

| Action | Example: base `f`, left `left f`, right `right f` |
|---|---|
| `accept(right)`, then `accept(left)` | `right f`, then `right f` and `left f` below it |
| `accept(left, only = true)`, IntelliJ's Ctrl-click | `left f`, and the right side's arrow is gone |
| `ignore(left)`, then `accept(right)` | `f`, then `right f` |
| `resolve`, the magic wand | nothing: both changed the same word. With `10, 2` and `1, 20` out of `1, 2` it gives `10, 20` |

- `edit` takes what the user types in Result. Letters typed one behind the other are one step for Undo; several Backspaces are one step each, where IntelliJ joins them.
- Texts too large to compare (`DiffTooBigException`) are one conflict over the whole text. IntelliJ shows an error instead.
- One fault of IntelliJ is not copied: when a change at the start of the text deletes its lines, `updateRangeOnModification` puts the change one line too low. Read from the code, not tried in IntelliJ.
- The jar `intellij.platform.util.diff.jar` is in the build. A test runs a merge and the magic wand with the APK's classes (Robolectric); not tried on a device.

Nothing opens it yet; the window is step 2.

## Addendum 2026-12-24 17:34 IST: layout, measured in JetBrains Client

A Git conflict in a scratch repository, Git's "Resolve Manually", client 263.7307.200, Light, window 1000 × 729 with the 29 high title bar. The client gets the window as one painted panel (`LuxFrontendPanel`), so all values are read from the picture's pixels at scale 2, in units from the window's top left. Nothing was accepted or applied.

| Part | Value |
|---|---|
| the three texts | equal thirds with 24 between them: 0–317, 341–659, 683–1000. 24 is also `DIVIDER_WIDTH` of `DiffPanes.kt` |
| Local version (left) | mirrored as the left side of a diff: scroll bar 0–14, text from 18, the gutter's border line at 240, gutter 241–317 (76 wide) |
| Result (middle) | gutter 341–384 (43 wide), border line at 384, text from 385, scroll bar at the right, thumb 649–656 |
| Patched version (right) | gutter 683–759 (76 wide), border line at 759, text from 760, thumb 990–997 |
| toolbar | y 31–71, x 7–993, rounded, 1 wide outline |
| titles | y 71–100, then a line 1 high that goes through the dividers. Lock at 8.5 and text at 22 in the left text, "Result" at 347, lock at 691.5 in the right one |
| lines | 22 high |
| button row | from y 679, 50 high; the first button starts at 15, buttons are 12 apart |

| Order | Value |
|---|---|
| icons, left gutter | Ignore, Accept, then the line number |
| icons, right gutter | line number, Accept, Ignore |
| buttons | Accept Left and Accept Right at the left; Save and Close and Apply Changes at the right. A merge without Git's data has Cancel instead of Save and Close (`MergeUtil.getResolveActionTitle`) |
| toolbar | previous, next, two buttons for comparing and folding, "Apply non-conflicting changes:" Left, All, Right, magic wand, reset; at the right "No changes, 1 conflict" and the settings |

| Colour of a conflict, Light | Value |
|---|---|
| gutters and divider | `#FFD5CC` |
| the line in the texts | `#FFEEEB` |
| the words that differ | `#FFD5CC` |

From the code, not seen:

- The magic wand is in the middle gutter, only for a conflict that can be settled (`createResolveOperation`).
- After one side of a conflict was taken, the other side's arrow points down (`getArrowDownIcon`).
- A change that is done keeps only a dotted border in the texts, gutters and dividers (`ResolvablePainter`).
- The window is 80 % of the screen (`DiffUtil.getDefaultDiffWindowSize`).

### The width for the stacked layout

The gutters take 76, 43 and 76, the scroll bars and gaps about 18 each, the dividers 48. That is about 300 of the width, so three texts of 200 need 900. A line of 200 shows about 25 characters. The plan's 800 leaves about 165 for each. The exact value is still to be decided.

### How long the comparison takes

`MergeModel` plus the line tables and the result's editor on the Mac, not on a device. Each case ran twice.

| Texts of 1.05 to 1.15 million characters | Comparing |
|---|---|
| 50 changes | 68 and 88 ms |
| every line differs | 240 and 365 ms |
| three texts with nothing in common | 1,431 and 1,514 ms |

A letter typed into the result took about 2 ms without painting.

## Addendum 2026-12-24 18:43 IST: step 2, the window in the wide layout

`ui/MergeWindow.kt` shows the three texts, `ui/MergeWork.kt` holds the merge and its rounds, `session/OwnTextEditor.kt` is an editor over a text the backend doesn't know. `ConnectController.showConflict` opens the window for issue 689. Deviation D71.

**The width for the stacked layout is 900 dp** (intellij-head, 2026-12-24): a window narrower than that gets the three texts stacked. That is step 4; until then a narrow window has the wide layout.

| What the user does | What happens to the kept text |
|---|---|
| Accept Left, or the file's side at every place and Apply Changes | deleted at once, as the file has all the user wants. Nothing is sent |
| any other Apply Changes | the result is kept in its place, and deleted when the file on disk has it (`ClientSession.awaitSaved`, issue 722) |
| the connection drops or the backend ends before that | the result goes back at the next connection, as every kept edit does (D68). Example: the file has `a c`, typed was `a b`, applied `a b c`: `a b c` comes back, `a b` doesn't |
| the file changed before Apply Changes | nothing is overwritten; a new round has the file's new text on the left and the result on the right |
| Cancel, Escape, a lost connection | stays; the next connection opens the window again |

Found while building:

| Finding | Now |
|---|---|
| On a Mac a Ctrl-click is a right click for Compose, so an arrow's Ctrl-click didn't arrive | the gutter runs the icon for it too |
| the caret went to the end of a text that was taken and scrolled Result sideways | the caret moves only with the text around it (`CaretImpl.updateCaretPosition`) |
| the right text moved 16 to the left when the last arrow went | the icons' column of a diff's side gets wider, never narrower (`EditorGutterComponentImpl.calcLineMarkerAreaWidth`) |
| over a join link the message "Changes Lost" stayed open under the window | an edit that is being merged isn't asked about |

Checked live on the desktop with a scratch backend and a real conflict: accept, Ctrl-click, the question about changes that are left, a file changed on disk before Apply Changes, the new round, Apply Changes, and Cancel. A connection that drops after Apply Changes, and a backend that ends before it saved, are only tested (`PutEditsBackTest`), not tried live. Nothing was tried on a device.

Not built then: the dotted border of a done change in the texts (issue 720) and syntax colours (issue 721); both are in the addendum of 2026-12-25.

## Addendum 2026-12-24 19:20 IST: step 3, the toolbar

`ui/MergeToolbar.kt`. Measured in the picture of the layout addendum, in units from the window's left edge.

| Part | Value |
|---|---|
| the bar | 7–993, 40 high, 2 below the title bar, a 1 wide outline (`#E9EAEE` on `#F7F8F9`) |
| buttons without a text | 22 wide, 4 apart: previous 16–38, next 42–64, magic wand 456–478, reset 482–504 |
| separators | 1 wide, 20 high, 5 from the buttons beside them |
| "Apply non-conflicting changes:" | from 134, 5 behind the separator, medium font; the first button's icon 7 behind it |
| Left, All, Right | icon 16, text 2 behind it, 12 from a text to the next icon, medium font |
| "No changes, 1 conflict" | label font, at the right |

| Button | What it does |
|---|---|
| Previous and Next Difference | from the result's caret to the next change that isn't done (`PrevNextDifferenceIterableBase`); also with the keymap's keys in each of the three texts |
| Left, All, Right | take the changes of that side that are no conflict, then go to the first one that is left (`applyNonConflictedChanges`) |
| magic wand | the same, and the conflicts that can be settled (`applyResolvableConflictedChanges`) |
| reset | asks, then every change that is done gets the common text back and waits again (`resetChanges`). What was typed elsewhere stays. A conflict of which only one side was taken isn't done, so it stays, as in IntelliJ |

Left out: the comparison, folding and settings buttons.

## Addendum 2026-12-24 19:08 IST: step 4, the stacked layout

Deviation D72. `MergePanes` has the same three texts, icons and scrolling in both layouts.

| Part | Value |
|---|---|
| when | the window is narrower than 900 dp, on any device |
| order | Local version, Result, Patched version, each at full width and a third of the height, a line between them |
| dividers | none |
| toolbar | Left, All, Right, magic wand and reset, without the "Apply non-conflicting changes:" label |
| below the texts | a row of 40 with the previous and next difference at the left and the status at the right |
| buttons | Accept Left and Accept Right, then Cancel and Apply Changes; on a phone the second pair is in a second row |
| height | the whole window's, so that each text has about 8 lines in a window of 390 by 840 |
| from one layout to the other | the texts start at the result's caret again |
| while the soft keyboard is open | only Result, in the room above the keyboard |

Seen in the app on the Mac, at 390 by 840, 1000 by 840 and 1400 by 1000: both layouts, an arrow, the status, and the texts next to the same lines after going from one width to the other. Not seen: a phone and the soft keyboard. The check of a connection that drops after Apply Changes is still to come.

## Addendum 2026-12-24 20:02 IST: a connection that drops after Apply Changes

Tried in the app on the Mac with a scratch backend behind a small proxy that delays, holds or cuts the connection. ChangedC.java had been changed on both sides in line 23, and a word was typed in Result before Apply Changes.

| What happened after Apply Changes | Seen |
|---|---|
| nothing got through any more, Ideate quit, both started again | the merged text was still kept, not the older one; Restore put it into the file once |
| the backend couldn't save (file read-only, its file watcher paused so that it didn't notice), then `kill -9`, both started again | "ChangedC.java:23: the file is read-only", the merged text stayed kept; after the restart Restore put it into the file once |
| the connection was cut before the edit was sent, reconnect in the same Ideate | the edit was sent then: once in the file, nothing kept any more, the window closed |
| the edit reached the backend, its answer didn't; only Ideate started again | the backend had saved it. Ideate asked all the same, as it does for every join link; Restore changed nothing in the file, and nothing was kept any more |
| the edit reached the backend, its answer didn't, reconnect in the same Ideate | once in the file, nothing kept any more, the window closed |

Apply Changes asks the backend three times before it sends the edit (the file twice, its text once). A cut in that time is the case "before the edit was sent".

## Addendum 2026-12-24 20:03 IST: the window on a phone

Seen on the Redmi (narrow, debug build of 1e7b35e2): the stacked layout with the soft keyboard closed, the three texts at the same lines and scrolling together, an arrow by touch, and only Result while the keyboard is open.

One fault: the keyboard opened by itself with the window, as Result has the focus then, so only Result was to be seen. Now it waits for a tap in Result. Keys of a hardware keyboard go into Result from the start, as before. This change is tested, but not yet seen on a phone.

## Addendum 2026-12-24 20:27 IST: the window in every case (issue 727)

Decided by the user: kept text that can't go back by itself is always shown in this window. The message "Changes Lost" is gone (D28, D68, D71).

| The file | Left side | What Apply Changes does first |
|---|---|---|
| changed in the same place | the file's text | nothing |
| gone | empty, "Local version (deleted)" | makes the empty file |
| read-only | the file's text | asks IntelliJ to make it writable |
| over a join link | the file's text, with a line that this may be another computer | nothing |

- The empty file is made through IJent with `ONLY_CREATE`, so nothing that is there is overwritten, and missing folders only inside the project. The text then goes in as any other edit, once the backend knows the file.
- If the connection drops in between, the text goes into the empty file at the next connection to an SSH host or This device, as the user has already pressed Apply Changes. Over a join link the window opens again.
- What didn't work is a line in the window, which stays open. It closes at the first read that finds the text on disk; the kept copy goes with the second one, 10 s later.
- For a file that is gone, Keep Deleted takes the place of Accept Left and asks first, as it is the only button there that deletes the text.

## Addendum 2026-12-24 21:27 IST: issues 696 and 697, two rows of the first table

The backend did send the merge window it opens as a frame; Ideate dropped it (docs/lux-protocol.md, "the backend's frames"). Now it is shown. Looked at live on the desktop with `merge left right base output`, sent to a scratch backend: the window came whole, an accept arrow took its change, Accept Left asked its question over the window, and then the file on disk was the left text and the command ended.

The diff tab with three sides is shown too (docs/plans/diff-viewer.md, issue 696).

The link in the strip over a file with a conflict opens such a frame by IntelliJ's code. It couldn't be tried: Ideate doesn't show the strips over an editor (issue 752).

## Addendum 2026-12-25, 00:16 IST: Ideate's own merge window on a tablet

Looked at in a window about 413 dp wide, by touch (issue 690):

- The three texts are stacked: Local version, Result, Patched version. The buttons take two rows.
- A tap in Result opens the keyboard and hides the other two; a typed letter lands at the caret. Back closes the keyboard and the three are there again.
- A swipe scrolls Result and Patched version together, and the keyboard stays closed.
- Cancel asks first. After Discard Changes and Cancel Merge the text comes back at the next connection, as decided in D71.

## Addendum 2026-12-25: the dotted border and syntax colours

- **A done change (issue 720)** has a dotted line above and below it, in its colour, through the gutter, the text and the divider (`DiffDrawUtil.PaintMode.RESOLVED`): dots of 2 with 2 free, 2 thick. A side without lines has one line of 3. In code: `Highlight.dottedBorder`, painted by `drawDottedBlock` (`DiffGutter.kt`), in the divider by `DiffDivider`. Changes left out of a commit keep their plain line in the gutter.
- **Syntax colours (issue 721)** are made here by `syntaxColours`, as the backend colours no text of a merge: Java and Kotlin, by the file's name. Result's follow what is typed. Other languages stay plain.

Seen on the Mac, dark and light: a done change with and without lines, its divider, and the colours while typing in Result. Not seen: Android, and a Kotlin file. To open the window without cutting a connection, write a kept edit (`kept.json` and its two texts, `KeptEdits`) into the test app's data folder before it starts.

## Addendum 2026-12-28 20:20 IST: the gutters have the editor's colour (issue 1034)

Measured in JetBrains Client with a git merge, below the last line, from the left text to the right one:

| Theme | The three texts and their gutters | The dialog round them |
|---|---|---|
| Dark | `1E1F22` | `2B2D30` |
| Islands Dark | `191A1C` | `191A1C` |

Ideate's left gutter was `2B2D30` in Dark. `DiffGutter` painted no background, so the panel's showed. Now it paints the editor's (`EditorGutterColor.getEditorGutterBackgroundColor`). The diff with two sides had the same fault, seen by comparing pictures from before and after: only its left gutter changed, `2B2D30` to the editor's colour in Dark and `F7F8FA` to white in Light.

Not checked: the light themes in JetBrains Client, and a phone or tablet. A colour scheme with its own `EDITOR_GUTTER_BACKGROUND` isn't followed: the gutter takes the editor's background.

## Addendum 2026-12-28 21:08 IST: the titles without Islands (issue 1040)

The titles are 19 high without Islands and have no line below; with Islands they are 29 high with a line that goes through the dividers.
Its colour is the colour scheme's `TEARLINE_COLOR` (`DiffUtil.getContentTitleSeparatorColor`), `#555555` in Islands Dark; Ideate had the
theme's separator colour. The measurements are in [diff-viewer.md](diff-viewer.md), in the addendum on the same issue.

Looked at in the running app on the desktop, with a kept edit: Dark has 19 and no line, Islands Dark 29 and the line in `#555555`. In
Dark the three gutters have the editor's colour (issue 1034; the look for that issue had been at a window the backend paints).

Not checked: the stacked titles of a narrow window in the running app, the light themes in JetBrains Client, and a phone or tablet.
