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
