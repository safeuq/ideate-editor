# Several cursors in the editor (issue 585)

Written 2026-12-23, 17:36 IST. Plan only, no code yet. "Read" means from the class files of JetBrains Client 263.7307.200 or the IntelliJ sources of the same build; nothing here was traced from a running client yet (step 0).

## What the protocol carries (read)

`RdCaretState(primaryCaretId, carets, documentVersion)` already holds a list. Ideate sends one caret with `RdCaretId(isClient = true, number = 1)` and reads only `carets.first()`.

| Question | Answer | Where |
|---|---|---|
| Order of the list | by position in the text, not by age | `UtilKt.createModelCarets` → `CaretModelImpl.getAllCarets` (sorted copy) |
| Which one is the primary | the one `primaryCaretId` names: the newest | `createModelCaretState` |
| Ids | `RdCaretId(true, 1)`, `(true, 2)`, …, one counter per editor, never used again | `PatchEngineEditorSynchronizer.createNextId` |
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
4. **Drawing** (after 601): carets and selections as lists in `EditorLine`; the caret row's band for every caret's row as in IntelliJ, to be measured first; scrolling follows the primary.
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
