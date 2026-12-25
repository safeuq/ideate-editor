# Several cursors in the editor (issue 585)

Written 2026-12-23, 17:36 IST. Plan only, no code yet. "Read" means from the class files of JetBrains Client 263.7307.200 or the IntelliJ sources of the same build; what a running client sends is in the addendum at the end (step 0).

## What the protocol carries (read)

`RdCaretState(primaryCaretId, carets, documentVersion)` already holds a list. Ideate sends one caret with `RdCaretId(isClient = true, number = 1)` and reads only `carets.first()`.

| Question | Answer | Where |
|---|---|---|
| Order of the list | by position in the text, not by age | `UtilKt.createModelCarets` → `CaretModelImpl.getAllCarets` (sorted copy) |
| Which one is the primary | the one `primaryCaretId` names: the newest | `createModelCaretState` |
| Ids | a number from one count per editor, never used again, and the side that made the caret: `(isClient = true, 1)`, then `(false, 2)` for one the backend added (traced) | `PatchEngineEditorSynchronizer.createNextId` |
| Age | the id's number; a received list is applied sorted by it | `UtilKt.applyStateTo` |
| `RdEditorVersion.hash` | covers only the **first** caret of the list, with its id's number | `EditorVersionsKt.computeHash` |
| Several changes in one key press | one command, one caret snapshot before and one after | `beforeAllCaretsAction` / `afterAllCaretsAction` |

Example: carets at 10 (id 1) and 50 (id 2) → list `[id 1 @10, id 2 @50]`, primary `id 2`, hash `(127·31 + 1)·31 + 10`. With the new caret above, at 5: list `[id 2 @5, id 1 @10]`, primary `id 2`, hash `(127·31 + 2)·31 + 5`. `VersionHashes.caret` already takes the number; Ideate always passes 1.

## IntelliJ's rules (read)

- **Merging**: after every action two carets that overlap (same place, or touching selections) become one; a caret inside the other's selection goes, otherwise the earlier one; the kept selection spans both; the primary stays the primary, or passes to the kept one (`mergeOverlappingCaretsAndSelections`).
- **Typing, deleting, moving**: once per caret, from the top of the text down unless the handler asks for the reverse (`runForEachCaret`).
- **Esc**: only the oldest caret stays, its selection goes, the view scrolls to it (`EscapeAction.retainOldestCaret`).
- **Clone Caret Above/Below**: new carets from those furthest out in that direction; the opposite direction right after takes them away again (`CloneCaretActionHandler`, levels kept while the action repeats).
- **Next / previous / all occurrences**: run on the client (`ActionRemoteBehaviorSpecification.Frontend`). With nothing selected, the first press selects the word and searches whole words from then on; always case-sensitive (`SelectOccurrencesActionHandler`).
- At most 1000 carets (`editor.max.caret.count`).
- **Copy** joins the selections of all carets with a line break, an empty one included. When no caret has a selection each one copies its line, and the text always ends with a line break. The places of the parts travel along inside IntelliJ only (`CaretStateTransferableData`).
- **Paste** splits the text again, one part for each caret (`EditorCopyPasteHelperImpl.pasteTransferable`, `ClipboardTextPerCaretSplitter`), and puts the parts in from the top down.

## Who changes what (agreed with the soft wraps work, issue 602)

- 602 owns offset ↔ visual position: `VisualLines` (`visualRowOf`, `columnOf`, `offsetAt`), and later the row a caret at a wrap is on.
- 585 owns the list of carets and calls those functions once per caret.
- The caret type leaves room for 602's flag for the side of a wrap; the protocol has it as `DocOffsetAndVirtualModel.logicalLeansForward`.
- Nothing in `EditorLine` or `offsetAt(position)` before issue 601 (inline hints) is on main: it replaces the same lines.

## Steps, each pushed on its own

0. **Trace the client** (scratch client and backend, two carets in a scratch file): type one letter, Enter, Backspace, type over two selections, copy and paste with two carets, Clone Caret Below, Esc, then Undo and Redo after typing with three carets (one Undo should take back all three places and put the carets where they were). Also note whether completion and parameter info open while there is more than one caret. Write the patches down here and keep them as a replay test. This checks the table above, and above all the order and offsets of the changes in one command.
1. **The list in the session**, no visible change. `EditSession`: `data class EditorCaret(id: Long, offset: Int, selectionStart: Int, selectionEnd: Int)`, `carets` sorted by position, `primaryId`. `caret`, `selectionStart` and `selectionEnd` stay as the primary's, so their readers don't change. Touched: `Snapshot`, `restore`, `caretState`, `caretHash` (first of the list), `applyItem` (all carets, with their ids), `sameEdit` (all carets), `actionTimestamps` (one `CaretTimestampModel` each). Tests: `VersionHashes` for a second caret, and a backend state with two carets kept and sent back unchanged. With one caret every sent patch stays the same (existing replay tests).
2. **Typing, Enter, Backspace, Delete, delete to word**: `edit` takes a list of (offset, removed, inserted), one per caret, and builds one command. Local actions that have no version for several carets yet (Duplicate Line, Delete Line, Start New Line, Split Line, completion) go to the backend while there is more than one, as they do today where folds are in the way.
3. **Moving**: Left, Right, Up, Down, Home, End, word, page, each with selection. The targets in EditorView.kt and HomeKey.kt become functions from one caret to one caret (with its own preferred column), run for each caret, then merged. A plain click leaves one caret.
4. **Drawing** (after 601): carets and selections as lists in `EditorLine`; the caret row's band only on the primary caret's row, as in IntelliJ (seen in step 0); scrolling follows the primary.
5. **Adding and removing**: Clone Caret Above/Below, Add Selection for Next Occurrence, Unselect Occurrence, Select All Occurrences, Add or Remove Caret with the mouse (⌥⇧ click), Esc. The keymap already names them, so they become reachable here and not before.
6. **Clipboard**: Copy, Cut and Paste by the rules above. Text from elsewhere is split at its line breaks. A text of one part goes to every caret; with more parts, caret 1 gets part 1, caret 2 part 2, and so on, and carets without a part get nothing. Example: "a\nb" at three carets gives `a`, `b` and nothing.
7. **Find bar**: "Select All Occurrences" (⌃⌘G) in its ⋮ menu turns on.

## Rules for every step

- **No text at a place nobody can see.** From step 1 on the backend can leave two carets in the session, but typing (step 2), moving (3) and drawing (4) come later. Until a step is in, the user's own typing, moving or click first reduces the list to the one caret they see, the primary. Tested in step 1.
- **All or nothing.** In a read-only file, or where one of the places is inside a collapsed fold that the action can't change, either every caret's place changes or none does.
- **One key press is one command**, also for Undo and for the popups that follow (completion, parameter info): with more than one caret Ideate does what step 0 shows for the client.

## Not in this issue

- Column selection mode and the three rectangle actions of the mouse: issue 610, after step 5. `EditorAddOrRemoveCaret` (⌥⇧ click), the fourth action in the comment on issue 585, is in step 5.
- A way to add a cursor by touch alone. The actions work there from Search Everywhere and from a hardware keyboard.
- The soft keyboard's composing text (suggestions, swipe) stays at the primary caret; a finished letter goes to all carets. To check on a device in step 2.

## Risks

- A wrong order or offset inside one command makes the document hash differ, and the session then takes the backend's state again (a visible jump). That is why step 0 comes first.
- 1000 carets redraw on each blink: draw them in one pass per row, and measure with 1000 in step 4.

## Addendum (2026-12-23, 17:51 IST): step 0, what JetBrains Client sends

Traced on 263.7307.200 with a scratch client and backend (`protocol.SEND`), in this file, one caret at the end of each of the lines `int one = 1;`, `int two = 2;` and `int three = 3;`. `c1@32` is the caret with `isClient = true`, number 1, at offset 32; `f2` has `isClient = false`; `[24..27]` is a selection. Each change's offset counts in the text the changes before it left.

| Action | Request | Carets before | Changes, in this order | Carets after |
|---|---|---|---|---|
| Clone Caret Below | `RdCallActionRequest`, so **the backend adds the caret** | `c1@32` | none | `c1@32 f2@49` |
| Backspace | `RdCallEditorActionRequest` | `c1@32 f2@49 f3@66` | 31 `-";"`, 47 `-";"`, 63 `-" "` | `c1@31 f2@47 f3@63` |
| Enter | the same | `c1@31 f2@48 f3@65` | 31 `+"\n    "`, 36 `+8 spaces`, 61 …, 66 …, 91 …, 97 … | `c1@44 f2@74 f3@104` |
| Delete with selections | the same | `c1@28[28..30] f2@45[45..47] f3@58[58..64]` | 28 `-"= "`, 43 `-"= "`, 54 `-"three "` | `c1@28 f2@43 f3@54` |
| Enter over two selections | the same | `c1@26[24..27] c5@116[114..117]` | all of caret 1's (24 `-"one"`, 24 `+"\n    "`, …), then all of caret 5's (115 `-"one"`, …) | `c1@29 c5@132` |
| Duplicate Line | the same | `c1@28 c5@114` | **from the bottom up**: 120, then 33 | `c1@41 c5@164` |
| Delete Line | the same | `c1@33 c5@120` | from the bottom up: 120, then 33, with a caret snapshot around each | `c1@33 c5@103` |
| Left | the same | `c1@30[30..31] f2@47[47..48] f3@64[64..66]` | none | `c1@30 f2@47 f3@64` |
| Text Start | the same | `c1@33 c5@120` | none; first the carets merge into the primary | `c5@0` |
| Esc | the same | `c1@28 f2@45 f3@58` | none; two `RdCaretStateChange`s, the newest goes first | `c1@28` |
| Add Selection for Next Occurrence, first press | `RdApplyPatchRequest` | `c1@26` | none | `c1@26[24..27]` |
| the same, second press | two `RdApplyPatchRequest`s: the caret, then its selection | `c1@26[24..27]` | none | `c1@26[24..27] c4@116[114..117]` |
| Unselect Occurrence | `RdApplyPatchRequest` | both | none | `c1@26[24..27]`, primary 1 |
| Select All Occurrences | as the second press, a new number | `c1@26[24..27]` | none | `c1@26[24..27] c5@116[114..117]` |

- **One key press is one command** with one pair of caret items; `caretModelVersion` goes up by 2, as with one caret. Esc also adds 2: one for each `RdCaretStateChange`.
- **Undo is one step.** One `RdUndoRedoRequest` took back all three places each time, with the stack sizes of one command. The carets came back near their old places, not always exactly on them: after undoing Backspace they stood at 31, 48 and 65, before it at 32, 49 and 66. The backend's answer says where, so Ideate shows the same.
- **The caret in an added occurrence** has the same place inside its selection as the first one (2 letters in), not the selection's end.
- **The primary caret's row** is the only one with the caret row's background.
- **Numbers go on over both sides:** after the backend's 2 and 3 the client's next caret was 4.
- The guards for steps 1 to 4 matter today: ⌥⌥↓ (Clone Caret Below) already runs on the backend, so Ideate had a second caret there that it didn't show, and typed letters went in at both.

Not traced: a typed letter, because the scratch client gets no key presses, and Copy and Paste, which would use the Mac's own clipboard. From the sources (`TypedHandler`): a letter goes through all carets from the top down, each one's selection first, and only the primary caret opens completion and parameter info. Step 2 checks the letter against a real backend, whose answer would differ from Ideate's own result if the order were wrong.

## Addendum (2026-12-23, 18:18 IST): steps 1 and 2

- **Step 1** (issue 613): the session keeps every caret the backend sends. Before the user types, moves the caret or runs an action on the backend, it tells the backend that only the primary caret is left (`EditSession.keepPrimaryCaret`).
- **Step 2**: a letter, Enter, Backspace, Delete and Delete to Word run at every caret, in one command, from the top down; carets that meet become one (`mergedCarets`, after `CaretModelImpl.mergeOverlappingCaretsAndSelections`). It is off (`EditSession.caretsShown`) until step 4 draws the carets and takes the switch away.
- **The letter, checked against the backend** with the switch on: three carets made with Clone Caret Below, ` // ab` typed, then Backspace, Enter and `q`. After each save the file on disk had the text Ideate showed, at all three places, and the status bar said "3 carets". One Undo took back `q` at all three.

## Addendum (2026-12-23, 18:39 IST): step 3, moving

- Left, Right, Up, Down, Home, End, word, page and page edge moves, each with and without selection, are functions from one caret to its new place (`CaretMove`), run for every caret (`moveEach` in EditorView.kt, as `EditorActionHandler.ForEachCaret`). `EditSession.moveCarets` sends them as one command and makes carets that meet one.
- **Page moves**: each caret goes its own page; the view scrolls once.
- **Text Start, Text End, Select All and a click** leave the primary caret, as in step 0's table.
- **The kept column** (`KeptColumns`, `CaretImpl.myDesiredX`) is each caret's own and holds only while the caret stands where the last move left it. Before, one column was kept for the editor and typing didn't reset it, so Down went to the old column (issue 619).
- **Swap Selection Boundaries and Esc** still act on the primary caret only; they come with step 5.
- **Quick presses** (`SentMoves`, issue 620): a move starts from where the last one sent ends, not from the carets drawn, which follow a moment later. Found in the live check: of five quick Downs one was lost, on main too.

## Addendum (2026-12-23, 19:00 IST): step 4, drawing

- `EditorLine` gets the columns of all carets in its row and the carets whose selection reaches into it. The band of the caret's row and the brighter line number stay with the primary caret, and scrolling follows it.
- The switch (`EditSession.caretsShown`) and `leavePrimaryCaret` are gone: typing, deleting and backend actions run at every caret.
- **Edits Ideate has only for one caret** (Duplicate Line, Delete Line, Start New Line, Split Line) go to the backend while there is more than one.
- **A completion item** goes in at every caret (`LookupImpl.insertLookupString`).
- **Folds**: a region opens when any caret goes into it, and a collapse moves every caret it would hide.
- **Add Selection for Next Occurrence, Unselect Occurrence and Select All Occurrences** don't run on the backend: they are the client's own (`ActionRemoteBehaviorSpecification.Frontend`). Tried with ⌃G: nothing changed. Step 5 runs them here.
- **The selection is over the highlight of the word at the caret**, as `HighlighterLayer` orders them (`SELECTION` 6000, `ELEMENT_UNDER_CARET` 5500); it was under it, so a selected word didn't look selected. Search results and matched braces stay over the selection.

## Addendum (2026-12-23, 19:10 IST): step 5, adding and removing

- `CaretActions` (one for each editor's session) has Add Selection for Next Occurrence, Unselect Occurrence, Select All Occurrences, Add or Remove Caret (the keymap's click), Esc, and Swap Selection Boundaries at each caret. Clone Caret Above and Below stay the backend's.
- **One request instead of two** for an added occurrence: the caret and its selection go together. The backend took it.
- **"Not found, try again to search from top"** shows under the caret and goes with a change of the text or scrolling, as in the client.
- **Smaller than the client**: over 1000 carets nothing happens, without the client's message; and Find Next between two presses of Add Selection for Next Occurrence ends the whole-word search.
- **Checked against the backend**: two presses of ⌃G on `one`, a third for the hint, ⌃⇧G, Esc, ⌃⌘G, `uno` typed over both, a third caret with a ⌥⇧ click, `Z` typed. The saved file had the text Ideate showed.

## Addendum (2026-12-23, 19:17 IST): step 6, the clipboard

- **Copy** joins the selections of all carets, an empty one too; without any selection it takes each caret's line once. A copied line now always ends with a line break, also the file's last one (`EditorCopyPasteHelperImpl.getSelectedTextForClipboard`).
- **Cut** deletes what was copied, in one command sent as `RdApplyPatchRequest`. Backspace, which Cut uses at one caret, would also delete a letter at carets without a selection.
- **Paste** always splits at line breaks, also for text copied in Ideate: the protocol's `ClipboardContent` is only text, so the backend can't know the copied parts and splits there too.
- Tested only; not tried in the running app, because that would use the Mac's own clipboard.

## Addendum (2026-12-23, 19:22 IST): step 7, the find bar

- **Select All Occurrences** in the ⋮ menu, or its shortcut or ⌥Enter in the bar (`SelectAllAction.getShortcut`): a caret at the end of every match, with the match selected, and the bar closes. Grey without a match.
- The view doesn't scroll to the last match, which is the primary caret; with Scroll to Results During Typing off it shows the next match (`EditorSearchSession.selectAllOccurrences`).
- **Checked against the backend**: `int` found six times, `long` typed over all of them, the saved file was right, and one Undo took back all six with their selections.
- Left for later: issue 610 (column selection and rectangles) and issue 622 (the message over 1000 carets, whole-word search after Find Next).

## Addendum (2026-12-24, 12:27 IST): rectangles with the mouse (issue `#610`, first part)

**The gestures** are the keymap's, `$default`; a Mac swaps Ctrl and ⌘ in them (`MacOSDefaultKeymap`):

| Mouse | Mac | Action | Result |
|---|---|---|---|
| Alt-drag, middle-button drag | ⌥-drag | `EditorCreateRectangularSelectionOnMouseDrag` | a rectangle instead of the carets |
| Ctrl Alt Shift-drag | ⌥⇧⌘-drag | `EditorAddRectangularSelectionOnMouseDrag` | one more rectangle |
| Alt Shift-drag | ⌥⇧-drag | `EditorAddOrRemoveCaret` | one more caret with an ordinary selection |
| Alt Shift middle click | ⌥⇧ middle click | `EditorCreateRectangularSelection` | from the first caret's other selection end to the click |

The keys count at every move (`EditorImpl.processMouseDragged`): ⌥ pressed during a drag makes the selection a rectangle.

**Looked at in JetBrains Client** (own scratch client, drags posted by the inspector):

- Columns 8 to 21 over lines of 40, 12, 40, 2 and 40 characters: four carets. The line of 12 has 8 to 12 selected, the line of 2 has no caret.
- Pressed far behind the end of the line of 2: the rectangle starts at that column, and that line has no caret.
- A tab counts for the columns it is drawn over.
- Wrapped lines (`.md`): the columns are those of the whole line. A drag from row 2 of one paragraph to row 3 of the next selects columns 45 to 95 of both, over the rows' ends. Behind a wrapped row's end it is the next row's start.

**In Ideate**: `blockSelection` is `EditorModificationUtil.calcBlockSelectionState` without column mode, `EditSession.placeCarets` is `CaretModelImpl.setCaretsAndSelections` (carets that exist are used first, the last place becomes the primary, only the first 1000 are kept).

**Time per typed letter** in `EditSession`: 2 to 3 ms at 300 carets, about 12 ms at 1000. In the app 20 letters typed at once at 1000 carets were on the screen, and with the backend, within about 4 seconds.

**Column Selection Mode, traced for the second part**: every line gets a caret. In a line that ends before the rectangle, JetBrains Client sends the caret as the line's end with the missing columns in `virtualDelta` (line of 2, column 20: offset 97, `virtualDelta` 18) and its selection as empty at the line's end, `virtualDelta` 0. The backend leaves both as they are. The selection behind the line's end is only painted by the client. The status bar shows "Column".

Not done yet: Column Selection Mode, painting behind a line's end, pasting lines over a rectangle, the message above 1000 carets (`#622`).

## Addendum (2026-12-24, 13:21 IST): Column Selection Mode (issue `#610`, second part)

**The rule behind it all**: the mode turns virtual space on (`EditorSettingsState.myIsVirtualSpace`), so a caret can stand behind a line's end. Everything below follows from that.

| Action | In the mode |
|---|---|
| Click | the caret goes to the clicked column, also behind the line's end |
| Drag, ⇧-click | a rectangle, with a caret on every line, also on lines that end before it |
| → at a line's end, ← behind it | one column on, one column back |
| ↑ ↓ | keep the column, however short the line |
| ⇧↑ ⇧↓, ⇧Page Up and Down | one caret more above or below, or one less when the direction changes (`CloneCaretActionHandler`) |
| A letter, Paste | spaces fill the line up to the caret first |
| Backspace behind the line's end | only the caret moves |
| Delete at or behind the line's end | nothing with several carets; the only caret brings the next line to where it stands |
| Paste of several lines at one caret | one line below the other |
| Copy | spaces for the part behind the line's end |
| Turned on, with a selection | the selection becomes a rectangle |
| Turned off | one caret; everything between the first and the last selection's outer ends is selected |

**Why Ideate doesn't send the keys (D59)**, traced in JetBrains Client with lines of 40, 12, 40, 2 ("ab") and 40 characters and columns 8 to 21 selected. The first Backspace is right on both sides. With the second one the client moves the caret behind "ab" one column left, and the backend deletes the "b". With Delete the client leaves the carets at the lines' ends alone, and the backend joins the lines: five became three. A typed letter: expected to be the same, not traced.

**In Ideate**: `EditorCaret.past` is what goes out as `virtualDelta`. `anchorPast`, the selection's other end, stays here, as the protocol has no place for it that the client uses. So after Undo a line that ends before the rectangle has its caret back, but not the painted selection. The view gives the session the columns as it draws them (`LineColumns`), because ⇧↓ and Paste need them for lines that aren't on the screen.

**The menu item**: the backend leaves it out of `EditorPopupMenu`, since `ToggleColumnModeAction` is a frontend action. Ideate puts it below Copy / Paste Special, and the Edit menu's greyed row works now.

**Checked against the backend**: those five lines, Backspace twice, Delete, `x`: "ab", five spaces, `x`. The saved file was the same as Ideate's text, also after Undo (the letter first, then the deletions together) and Redo. ⇧↓ twice from line 4 to the empty line 6, `yz`; and the mode off: the same. Copy, Cut and Paste are only tested, because trying them would use the Mac's own clipboard.

**Speed (issue `#653`)**, 20 letters at once in the mode:

| Carets | In Ideate, each letter | The backend's last answer |
|---|---|---|
| 81 | 80 ms for the first three, then about 15 ms | after 5.9 s |
| 321 | about 5 ms, the slowest 78 ms; all in the editor after 0.3 s | after 8.2 s |

The answers take about 0.3 s each, but the screen doesn't wait for them.

**Left to the backend in the mode**: Enter, Tab, Delete to Word Start and End, and other actions that change the text. On an empty line IntelliJ fills with the code style's indent, Ideate with spaces. The status bar's "Column" isn't there.

Addendum, 2026-12-24 13:31 IST: with the hints of issue 612 on main, a hint at a line's end is
a stop of its own in column selection mode too: Right first passes it, then goes on behind the
text; Left comes back the same way.

Addendum, 2026-12-24 13:32 IST (issue 622), read in IntelliJ's sources:

- **Too many carets** (`EditorUtil.checkMaxCarets`, `notifyMaxCarets`): every way to more than 1000
  carets now says "Cannot create more than 1,000 carets", at most once in ten seconds for a file:
  ⌥⇧-click, Add Selection for Next Occurrence, Select All Occurrences and the find bar's (both add
  none then), a rectangle and the pasted lines (the first 1000), and ⇧↑/⇧↓ in column selection mode.
  Ideate shows it as its other notices, the client as a balloon.
- **Find Next between two occurrences** (`SelectOccurrencesActionHandler.SELECT_ACTIONS`): Find Next
  and Find Previous count as such an action, so the next press still looks for whole words. Before,
  Ideate compared text and carets instead of the last action.
- Add Selection for Next Occurrence also sets what Find Next looks for (`setFindNextModel`): the
  selected text with its case, in whole words when the word was selected by the first press. An
  open find bar keeps its own search, and a search in the bar replaces it.

Addendum, 2026-12-24 13:36 IST (issue 660), Delete to Word in column selection mode, read in
`DeleteToWordBoundaryHandler` and `EditorActionUtil.getRangeToWordStart`:

- **A rectangle**: a selection behind a short line's end counts as a selection, so nothing is deleted
  there and the caret goes to the rectangle's left edge. Ideate and the backend took it for none and
  deleted the line's last word, or joined the next line. Such a deletion is now worked out in Ideate (D59).
- **A caret without a selection behind the line's end**: IntelliJ has no rule for it. It deletes the
  line's last word, or takes the next line up, as from the line's end. Ideate does the same.
- Seen live with a rectangle over lines of 40, 12, 40, 2 ("ab") and 40 characters: Delete to Word keeps
  "ab" and five lines. Tab, which the backend runs, puts its spaces at the end of "ab" instead of at the
  caret's column; Enter breaks each line. Neither deletes other text.

Addendum, 2026-12-24 19:21 IST (issue 662), a click with several carets:

- The click went to the backend as two caret changes: first the last caret alone, still with its
  selection, then its new place. `BackgroundHighlighter.highlightSelection` started to look for that
  text at the first one, and doesn't look at the selection again before it adds its marks. So they
  came about half a second after the click and stayed until the next caret change.
- Now it is one caret change (`EditSession.moveCaret`). Seen live before and after, with "added"
  selected at three carets.
- IntelliJ's own click has the same order (`removeSecondaryCarets`, then `setSelection`), so its editor
  may show such marks too. Read in the sources, not tried.
- Actions for one caret only still send the first of the two steps (`keepPrimaryCaret`). There the
  selection stays, so marks for it are right.

Addendum, 2026-12-24 19:32 IST (issue 653), typing at 1000 carets:

- A profile of 20 letters typed at once at 1000 carets in a Java file: 503 of the 654 samples of the
  session's thread were in `lostEditsOf`, which once a second works out the text the backend hasn't
  confirmed (D28). It built and sorted the list of all places anew for each of up to 20,000 edits, and
  typing waited for it. Typing itself had 149 samples, 83 of them in moving the highlights.
- Now an edit only moves the places behind it. The case of the test takes some milliseconds.
- What is left grows with carets times highlights (`shiftHighlights`) and carets times carets
  (`EditSession.edit`). At 81 and 321 carets it can't be noticed, so it stays.

Addendum, 2026-12-25 02:38 IST (issues 660 and 652), read in IntelliJ's sources:

- **Enter** (`EnterAction.insertNewLineAtCaret`) breaks a short line at its end in IntelliJ too, so it
  stays with the backend.
- **Tab** (`TabAction.insertTabAtCaret`): with a caret behind a line's end and no selection, spaces fill
  the line up to the caret, then come those up to the next multiple of the indent. Ideate works it out
  (`EditSession.tabInColumns`, D59). With a selection the line isn't filled in IntelliJ either
  (`insertStringAtCaret`), so the backend's answer is right. The indent is read from the code style
  widget's text ("4 spaces"). For "Tab" the key stays with the backend.
- **An empty line** (`calcStringToFillVirtualSpace`): IntelliJ takes the line's proper indent, which only
  the backend knows. Ideate fills with tabs and then spaces in a file that indents with tabs, otherwise
  with spaces.
- **"Column"** in the status bar (`ColumnSelectionModePanel`): made in Ideate, left of the caret's position
  (`status-bar-widget-order.md`). The class has no click, so a click does nothing.

## Addendum (2026-12-25, 11:28 IST): every move counts before it is drawn (issue 860)

`SentMoves` (#620) keeps the caret moves that aren't drawn yet, so that a second quick key starts where the first one
ends. Only the caret keys were entered in it. A click emptied it instead:

| Input without a frame in between | Before | Now |
|---|---|---|
| click in line 3, Home | Home of the line the caret was in before the click | start of line 3 |
| then the click is drawn, ⇧↓, ⇧End | selects from the place of the click | selects from the start of line 3 |
| ⌘A, ⇧← | one letter from the old caret | all but the last letter |

Now `select` in `EditorView` enters every move of the one caret: clicks, drags, Select All, matches, Escape, sticky
lines. `caretsNow` and `caretNow` give the carets the next move starts from. They are counted in the view and not read
from `EditSession.caret`: that one follows on the rd thread, so right after a click it can still be the old one.

A second fault showed up, at any speed: ↓, then the caret put back to where it was (Back, or the backend), then →
started from the row below, because the move already drawn still counted as on its way. Every file drawn now goes
through `SentMoves.latest`, which drops the moves it shows.

Page Up and Page Down move the caret at once (`CoroutineStart.UNDISPATCHED`), so that a key right behind can't pass them.

Live on the Mac (263.7307.200), without a pause and at hand speed: right, also ↓ twice with the column kept, and →
after Back. No late caret from the backend was seen between two keys. One that comes while moves are still undrawn would
win, as before. Not changed: moves whose carets get their ids in the session (a caret added, a rectangle), and a key right
after a letter or Copy and Cut right after a selecting key (#885).
