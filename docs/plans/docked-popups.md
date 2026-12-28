# Popups docked to the bottom on small screens (issue 858)

Goal: on a phone held upright, popups sit flush against the left, right and bottom edges of the window.
Each kind of popup is accepted or rejected by the user on its own; a rejected one stays as it is.
Status (2026-12-25): design final, every kind decided by the user; building not started.

## Decided by the user (2026-12-25)

- Search Everywhere, Find in Files, completion, Quick Documentation, values while
  debugging, balloons that point at a place, and dialogs dock.
- While docked documentation is open, the whole line it belongs to is highlighted in the editor, because
  the popup's place no longer shows it. The colour is the scheme's background of
  `IDENTIFIER_UNDER_CARET_ATTRIBUTES` (Islands Dark `#373b39`, light `#edebfc`); a blue would look like a
  changed line of a diff (`DIFF_MODIFIED`) or the debugger's line (`EXECUTIONPOINT_ATTRIBUTES`).
- Docked: square corners, no side borders, only the line along the upper edge.
- A docked popup never hides the caret.
- Every docked list is inverted: the closest match, or the first entry, is at the bottom. This holds for
  completion, the search results, usages and quick fixes. A list inside a dialog is not a docked list and
  keeps its order.
- Docked Search Everywhere also turns its parts round, from top to bottom: results, search field, tabs,
  status bar. It is only as high as its results, with no empty room above them.
- Find in Files and Replace in Files (`FindInFilesPopup`), docked, from top to bottom: title with the count
  and the file mask, results (first match lowest), search field, scope, buttons. The preview, which shows
  only without the keyboard, goes between the title and the results.
- Values while debugging (`InlineValuePopup`, `FullValuePopup`) highlight their line like documentation. The
  tree keeps its order, parents above their children. The tip that shows only while the pointer rests on a
  name (`QuickValueTips`) stays at its place, like the tooltips.
- Balloons (`BreakpointEditorBalloon`, `ChangeMarkerPopup`, `TerminalRenameBalloon`, the shortcut field of
  the Keymap page) lose their tip when docked. The breakpoint's line, or the changed lines, are highlighted
  instead; the other two have no line in an editor and dock without a highlight.
- Small screen: the window is narrower than 600 dp and taller than wide.
- Small hints (parameter info, tooltips, the loading spinner) stay at their place.
- What was rejected is kept at the end of this file.

## Step 1: the shared part (one push, nothing changes for the user yet)

- `component/PopupPlacement.kt`: `AppPopup` gets a parameter `docks`, off by default, so each kind is
  switched on or off by one line. `WindowLayerPopupHost` does the docking; the desktop's popup windows
  ignore it. Popups can read whether they are docked, for the inverted order.
- It docks only when the window is narrower than `PHONE_SMALLEST_SIDE` (600 dp) and taller than wide.
  The keyboard's height does not count, so opening it does not undock a popup.
- Docked: the window's width; the lower edge on the on-screen keyboard or the window's edge; the last row
  above the gesture bar; never higher than the lower edge of the main toolbar, longer content scrolls.
- `popupContainer` and `dialogFrame` draw the square shape when docked. Row heights, fonts and icons keep
  IntelliJ's sizes, with no added padding for touch.
- Measure first on a phone: does an Android popup window get the keyboard's height? The placement depends
  on it.

## Step 2: the caret

- `EditorView.kt`: when a docked popup belongs to the caret, the editor scrolls just enough to show the
  caret's line above the popup, also when the list grows or the keyboard opens.

## Step 3: one kind at a time, in this order

1. Completion (`LookupPopup`), Search Everywhere (`SearchEverywherePopup`), then Find in Files.
   Docked lists use `reverseLayout`, and are only as high as their rows, up to the limit in step 1.
   The first entry stays selected at the start. Up and Down follow what is seen: Up goes to the next, less
   close match. `SearchEverywherePopup` also places its parts in the other order.
   Docked, it needs no fixed height: its search field is at the lower end and doesn't move when the number
   of results changes. Undocked it keeps its height as today.
2. Quick Documentation, usages, problem and quick fix popups, the values while debugging, then the
   balloons, each with its line highlighted
3. Dialogs: Ideate's own (`DialogWindow`), then the backend's (`LuxDialogView`). Settings already
   fills a phone's window and doesn't change. The backend's lists and menus (`BackendPopupView`) don't dock,
   except the ones placed at the caret (Alt+Enter's list, `caretPopup` in `EditorView.kt`)
4. Last, after everything accepted: a new proposal for each rejected kind, or it stays as it is

## The user's check comes before each push

- Pictures from a real phone, before and docked, dark and light, with the keyboard open where it applies.
- Only accepted kinds are pushed. A docked variant that doesn't look good is rejected: the popup stays
  undocked, is added to "Rejected" below with the reason, and moves to the end of the order.

## Tests

- Place with and without the keyboard, long lists, and a caret on the lowest visible line.
- Every docked list: the closest match lowest and selected, Up and Down, a short list, a long list that
  opens at its lower end, and the usual order again when undocked.
- Docked Search Everywhere: the order of its parts; few results and no results leave no gap, and the search
  field stays at its place.
- The highlighted line: there while the popup is docked and open, gone when it closes, not there undocked;
  on the word's line when the popup belongs to a word away from the caret.
- Turning the phone while a popup is open: it goes back to its usual place, and docks again upright.
- Unchanged: context menus, lists and panels from buttons, Recent Files and its like, sideways
  phones, windows of 600 dp and wider, the desktop.
- Live on a real phone; a narrow window on a tablet covers only part of it.
- The deviation from JetBrains Client gets the entry D100 in `docs/deviations.md` with step 3.1.

## Every popup, by pattern (checked in the code on 2026-12-25)

| Pattern | Popups | Docks |
|---|---|---|
| Search with results | Search Everywhere | yes |
| | Find in Files, Replace in Files | yes |
| List at the caret | completion, usages, Alt+Enter's list | yes |
| Text for a word | Quick Documentation, problems | yes, line highlighted |
| Dialog | questions, breakpoints, Evaluate, the backend's dialogs | yes |
| Values | value tree, full value | yes, line highlighted |
| Panel from a button | connection, running tasks | no |
| Balloon with a tip | breakpoint, changed line, renaming a terminal tab, shortcut field | yes, line highlighted where there is one |
| Small hint | parameter info, tooltips, error stripe, quick values | no |
| Window in the middle | Recent Files, Recent Locations, File Structure, schemes | no |
| List from a button | run configurations, project, menus, combo boxes, tab lists, breadcrumbs, search history | no |
| Context menu | long press, right click, submenus | no |

Not popups, so not part of this: the find bar in the editor and the terminal, and notifications.

## Rejected by the user

These stay as they are today. The entries are kept, so that a later proposal starts from them.

1. Context menus (long press, right click) and their submenus (2026-12-25): they open in the middle of a
   phone's window (D7). Rejected: docked to the bottom.
2. Every popup on a sideways phone (2026-12-25): it opens where it opens today. Rejected: docked at full
   width.
3. Lists from buttons: run configurations, project, + and ⋮ menus, combo boxes (2026-12-25, "for now"):
   they hang from their button. Rejected: docked to the bottom.
4. Recent Files (2026-12-25, "for now"): it stays in the middle of the window. Rejected: docked to the
   bottom. Recent Locations, File Structure and the quick list of schemes are treated the same.
5. Panels that open from a button: connection details, running tasks (2026-12-25): they stay at their
   button. Rejected: docked to the bottom.

## Addendum (2026-12-25, 12:02 IST): the keyboard measured, and step 1 built

Measured on a Samsung tablet (Android 14, 2000 x 1200 px, held sideways, Ideate filling the screen) with a
test screen that opened one popup after another, with and without the keyboard, the focus and
`clippingEnabled`:

| | In the main window | In the popup's window |
|---|---|---|
| Keyboard (`WindowInsets.ime`) | there, also while a popup has the focus and its field uses the keyboard | always 0 |
| Navigation bar, status bar | 72 px, 36 px | always 0 |

- An ordinary popup gets 2000 x 1092 px as its `windowSize`: the bars are left out, so it can't reach the
  window's lower edge. With `clippingEnabled = false` it gets all 2000 x 1200 and lands where it is placed.
- So `dockPlace` in `PopupPlacement.kt` runs in the main window. It takes the window's size and the insets
  from there, and the popup isn't clipped.
- A popup that takes the focus and has no text field closes the keyboard. For Quick Documentation and the
  values while debugging the highlighted line has to be brought into view after that, not before.

Not measured: a keyboard fixed to the lower edge. The tablet has Gboard's floating keyboard, whose inset is
only the navigation bar's 72 px. The place above a fixed keyboard is covered by `DockedPopupTest` and still
has to be seen on a real phone, with the pictures for the user.

Step 1 as built:

- `AppPopup(docks = true)`; `LocalDock` is set in a docked popup and null in any other, also in one that a
  docked popup opens (`ZoomedLayer` resets it).
- The content keeps its state when the phone is turned: it is the same `Popup` with another place.
- `popupContainer` and `dialogFrame` leave the navigation bar's height free under the last row
  (`Dock.bottomBar`), and nothing over the keyboard.
- No popup sets `docks` yet.
- Known limit: `dockPlace` has to run in the main window. A popup opened from another popup or a dialog, such
  as the Keymap page's shortcut field, needs the main window's insets handed down to it (step 3.2).

## Addendum (2026-12-25, 12:11 IST): the caret (step 2) and completion (step 3.1) built

On the branch only, until the user has accepted pictures from a real phone.

- `CaretPopupContent` in `EditorView.kt` goes around the content of a popup that belongs to the caret. Docked,
  it tells the editor where the popup starts (`EditorCaretMemory.dockedPopupTop`). What is covered doesn't count
  as view, so the rule that keeps the caret in view scrolls its line above the popup, and nothing more: a caret
  that is above it already scrolls nothing. Usages and Alt+Enter's list use the same.
- The editor has no empty room after a file's last line. It gets as much as the popup covers while that is open
  (the list's `contentPadding`), and goes back when it closes.
- Completion keeps IntelliJ's limit of 11 rows docked as well. Up to the toolbar, as the plan says for lists,
  a long one would cover the caret's line. With little height it gets shorter still, down to one line of the
  editor.
- A group ("Commands") is above the other entries with its header above its own entries, and the line between
  them and the others.
- The tip under the list ("Press ⌃. to …") stays under it, between the closest match and the keyboard.
- Up and Down change places in the editor, not in `Completion.kt`, which doesn't know how the list shows.

## Addendum (2026-12-25, 12:20 IST): a completion entry's name keeps its width

Pictures of the real list at 412 dp showed an entry without its name: `toar` has the type text
"Stores elements of java.util.Collection into array", and that took the whole row. It is now as in
`LookupCellRenderer`: the name takes its width first, then the type text (cut with an ellipsis), and
the tail gets what is left. This holds for the list at the caret too; there it only shows when a row
is wider than the list may be.

## Addendum (2026-12-25, 12:30 IST): nothing of the bars shows over a low list

A docked list of one or two entries is lower than the bars between the text and the window's lower
edge: the breadcrumbs, the tool window bar, the keyboard's Undo and Redo, and the status bar. It cut
through them, and the upper parts of their icons showed over the list.

- `WindowLayerPopupHost` counts the popups that are docked now (`openDocks`), so every kind that
  docks has this, not only completion.
- Each of those bars has `Modifier.blankUnderDock` (both in `ui/component/PopupPlacement.kt`). While
  a popup is docked, the bar is only the editor's background and takes no taps. The bar in
  `ClientScreen` also covers the lower line of the editor's frame, 1 dp over it. The text seems to
  end at the popup's line. Nothing is laid out again, so nothing moves while the list gets longer or
  shorter.
- With two editors one over the other, the upper one's breadcrumbs are blank too while its list is
  docked, although the lower editor is between them and the list.
- Test: `PhoneScreenTest.nothingOfTheBarsShowsOverALowDockedList`, the whole screen with a list 36 dp
  high, without and with the keyboard.

## Addendum (2026-12-25, 12:38 IST): only a bar that the dock cuts is blank

With one entry, the breadcrumbs lay wholly over the list and were blank too, which left about 33 dp
of empty background under the text. Now a bar is blank only when the upper edge of a docked popup is
over the bar's lower edge.

- `dockTops` in `PopupPlacement.kt` replaces the count `openDocks`: the upper edge of each docked
  popup. `blankUnderDock` compares it with its own lower edge while it draws, and at a press.
- One entry: the breadcrumbs stay and work, and only the bar under them is blank. Two entries: the
  breadcrumbs are cut, so they are blank.
- With two editors one over the other, the upper one's breadcrumbs now stay, unless the list is so
  high that it reaches them.
- Tests: `PhoneScreenTest.nothingOfTheBarsShowsOverALowDockedList` has both heights, without and
  with the keyboard; `DockedPopupTest.onlyABarThePopupCutsIsBlank` has a bar high over the popup.

## Addendum (2026-12-25, 12:40 IST): Search Everywhere (step 3.1) built

On the branch only, until the user has accepted pictures from a real phone.

- `LayerPopup` has `docks` as well. On a phone it goes through the same code as `AppPopup`; on the
  desktop, where popups are windows of their own, nothing docks, also in a narrow window.
- Docked, the popup has the same parts laid out from the bottom up (`BottomUp` in
  `SearchEverywherePopup.kt`): tabs, line, search field, line, results. The search field therefore
  keeps its place whatever the number of results. The Actions tab's line about the selected action
  stays lowest.
- The results use `reverseLayout` and are only as high as their rows, up to the main toolbar or
  IntelliJ's 600 dp. "Nothing found." is over the search field.
- Up and Down follow what is seen. This happens in the popup; `SearchEverywhere.key` doesn't know
  how the list shows.
- Turning the phone keeps the search and its focus.
- Test: `SearchEverywhereDockedTest`.

## Addendum (2026-12-25, 12:56 IST): Find in Files and Replace in Files dock

- Order from top to bottom: title with the count and the file mask, the preview (only when it has
  room, so not with the keyboard open), the results with the first match lowest, the search field
  (and the replacement), the scope with its folder or module row, the buttons. The scope row isn't
  in the preview artifact; it came with issue 826.
- `FindInFilesPopup` puts the parts between the title and the buttons in a `Column` with
  `BottomUp`, which is now shared with Search Everywhere (`ui/component/PopupPlacement.kt`). The
  order in the code, and with it the order of Tab, stays the same. The results use
  `reverseLayout`; `selectsRows` turns the pointer's y round for that.
- ↑ in a field goes to the row above, the next match, and ↓ back.
- The list is only as high as its rows, up to the main toolbar, so the field and the buttons keep
  their place while results come. With no text there is no list and only one line under the title.
- Measured at 412 x 915 with a keyboard of 336 dp: 16 rows in Find in Files, 15 with the folder row,
  13 in Replace in Files, whose buttons take two lines.
- Search Everywhere: a closer match that came later was out of view, docked and not docked, because
  a `LazyColumn` with item keys holds on to the row at its edge. The keys are gone, so the list
  keeps its place as a `JList` does (`aCloserMatchThatComesLaterIsInView`).
- Tests: `FindInFilesDockedTest`; at 700 dp and on a sideways phone the popup is as before.

## Addendum (2026-12-25, 13:10 IST): two corrections, Quick Documentation, and where the work stands

All of this is on the local branch only, except the late closer match of Search Everywhere, which is
on main by itself (issue 904, `SearchEverywherePopupTest`).

**Corrections in Find in Files and Replace in Files**

- The two lines of buttons of Replace in Files had no gap. They now have 5 dp between them, as over
  and under them. With one line, as at 700 dp, nothing changes.
- Without the keyboard the popup's upper line cut 4 dp into the editor tabs. When its edge would be
  inside a row of tabs, the results are that much lower, so it ends at the tabs' lower edge
  (`uncutByDock` on the row, `uncutDockTop`; the height without the list is measured, so the
  list's own height can't change the answer). Other docked popups don't use this yet.

**Quick Documentation (step 3.2, the first kind with a highlighted line)**

- It docks through `EditorView`'s `caretPopup`, only when `isCaretPopupText` is set: Alt+Enter's
  list and Select In come through the same parameter and stay at the caret for now.
- `CaretPopupContent` got `lines`, kept in `EditorCaretMemory.dockedPopupLines` while it is docked
  and open. A row on one of these lines gets the background of
  `IDENTIFIER_UNDER_CARET_ATTRIBUTES` instead of the caret row's, also over a breakpoint's colour;
  the line where the debugger stands keeps its own.
- The popup takes the focus, which closes the keyboard. The editor therefore follows the caret's line
  also without the focus while a docked popup covers a part of it, so the line is in view before and
  after the keyboard goes.
- Tests: `EditorDockedLookupTest.theDocumentationsLineIsHighlightedAboveIt` and
  `elsewhereTheDocumentationIsAtTheCaret` (700 dp, sideways, and upright again).
- Seen at 412 x 915, light and dark, with and without the simulated keyboard. Not seen: a text longer
  than the popup, a real phone, a real keyboard that closes.

**Next, only after the user says so**

1. Usages: full width, `reverseLayout`, turned arrow keys; the line is highlighted when a click asked
   for it (`current.place`), not at the caret.
2. Alt+Enter's list (`CaretBackendPopups`) and the popup for a problem or a word under the pointer.
   `HintCloser` closes the latter on any scroll, so bringing its line into view would close it.
3. `InlineValuePopup` and `FullValuePopup`, then the balloons, then the dialogs (steps 3.2, 3.3).
4. Pictures from a real phone of every kind before anything goes to main.

## Addendum (2026-12-26, 20:06 IST): seen on a phone

A phone with Android 15, 393 dp wide, with its own keyboard (Gboard), in light and dark: completion,
Search Everywhere, Find in Files, Replace in Files and Quick Documentation. The theme and the
orientation were switched by a temporary build, not by turning the phone. Sideways, Find in Files and
Quick Documentation stay where they were before.

**Two faults found and corrected**

- Quick Documentation highlighted its line but did not bring it into view when the line had been
  scrolled away or was cut by the editor's lower edge: a caret that was out of view was left there.
  A docked popup of the caret now always brings its line into view
  (`EditorDockedLookupTest.aLineThatWasCutOrOutOfViewIsAboveTheDocumentation`, with the keyboard
  open and closed).
- With a hardware keyboard a row of the completion list could take the focus and was drawn darker, as
  a second selected row. The rows take no focus now (`theRowsTakeNoFocus`).

**Not part of docking, own issues**

- 914: the editor's caret goes on blinking behind a popup that has the focus.
- 915: sideways, the caret's line can be out of view after the keyboard closes.
- 656: dark strips beside a note over the text when the backend has a dark editor scheme.

**Not seen**: a documentation text longer than the popup.

## Addendum (2026-12-26, 21:42 IST): Quick Documentation keeps the keyboard open

The user asked for it on 2026-12-26. It replaces "The popup takes the focus, which closes the keyboard"
above for Quick Documentation. The values while debugging are not decided.

- The popup is not focusable when the soft keyboard is open as it opens (`CaretPopup` in
  `EditorView.kt`), because Android closes the keyboard when a window without a text field takes the
  focus. With the keyboard closed it takes the focus as before.
- It closes with Escape, Back, typing or a moved caret. The typed letter goes into the code.
- A menu takes the focus too, so View > Quick Documentation starts with the keyboard closed. It comes
  back with the focus. `EditorCaretMemory.isKeyboardOpen` therefore stays true when the keyboard goes
  while the window has no focus, and turns false only when the user closes it.
- Tests: `EditorDockedLookupTest.theDocumentationLeavesTheKeyboardOpen`,
  `aMenuThatClosedTheKeyboardMakesNoDifference`, `withoutAKeyboardTheDocumentationTakesTheFocus`.
- Seen on the same phone, dark and light, from the shortcut and from the View menu. Back first closes
  the keyboard, the second Back closes the documentation. The popup's own menu closes the keyboard
  while it is open; both are there again afterwards.

**Not seen**: a documentation text longer than the popup.

## Addendum (2026-12-27, 15:18 IST): four small corrections

- **Completion with few entries:** the rows under the editor (breadcrumbs, tool window bar, Undo and
  Redo, status bar) have no height while a docked popup of the editor's caret is open, so the code goes
  on down to the popup. This replaces "the bar is only the editor's background" and "One entry: the
  breadcrumbs stay" above for these popups. `blankUnderDock(givesWay = true)` and `RowsGiveWay` in
  `PopupPlacement.kt`. No line moves when the popup opens or closes, also at the end of a file: the
  list's lower padding (`roomUnderText` in `EditorView.kt`) is read while the list is laid out.
- With two editors one over the other the rows are blank as before. More height would move the line
  between the editors.
- Search Everywhere and Find in Files don't belong to the caret: nothing in the editor changes.
- **Search Everywhere:** docked, its results have no limit of 600 dp, so many results reach the main
  toolbar. Under 600 dp the check box is "Non-project" (issue 903), also in a narrow desktop window.
- **Find in Files:** under 600 dp the title shows only "24 matches", without the files.
- Tests: `EditorDockedLookupTest.theCodeGoesOnDownToALowList`, `aBarUnderTwoEditorsKeepsItsHeight`;
  `SearchEverywhereDockedTest.dockedManyResultsReachTheToolbarOnAHighPhone`,
  `aNarrowWindowHasAShortCheckBox`; `FindInFilesDockedTest.aNarrowWindowCountsOnlyTheMatches`.

## Addendum (2026-12-27, 16:06 IST): usages and Alt+Enter's list

Built as planned; what the plan left open:

- **Usages** (`EditorUsagesPopup`, `UsagesPopupView`): the header stays on top and the scope at the
  bottom, the rows between them are upside down. When a click asked for them (`current.place`), the
  clicked line is brought above the list and highlighted; at the caret nothing is highlighted.
- **Alt+Enter's list** (`CaretBackendPopups`, `PopupListView`): the first fix is lowest, and a
  group's caption is above its group. It scrolls when there is less room, with the selected row in
  view. Select In stays at the caret.
- **The keyboard stays open**, as with Quick Documentation, so the editor keeps the focus. While the
  list is open, a `ListKeys` is the target of the soft keyboard and of the keys (docs/edit-protocol.md,
  issue 931): `PopupListKeys` filters Alt+Enter's list as in the undocked one, `UsagesKeys` searches in
  the usages without hiding rows. Up and Down go the way they show there too
  (`TreeSpeedSearch.isInverted`).

## Addendum (2026-12-27, 19:38 IST): problems and the debugger's values

- **The problem popup** (`ProblemHoverPanel`) opens only with a mouse. Its line is above it and
  highlighted. "More actions" goes whole to the next line when both links don't fit side by side.
- **Scrolling:** the jump that brings the line above the dock leaves the popup open
  (`isScrollingForDock` and `scrolledForDock` in `EditorCaretMemory`); any other move of the text
  closes it, as `EditorMouseHoverPopupManager.MyVisibleAreaListener` does. It compares the place, not
  the height, so the keyboard closes nothing. This holds for all popups of the word under the pointer.
  Popups opened by a key or a menu stay as they are.
- **The mouse on its way to the popup** leaves it open (`EditorHover.isMovingToDock`, with
  `MouseMovementTracker`), also when the popup opens under a resting mouse.
- **Values** (`InlineValuePopup`, `FullValuePopup`) take the focus, so the soft keyboard closes and
  comes back with the focus. They dock at the window's lower edge at once, not over the keyboard first
  (`DocksWhereKeyboardCloses` in `PopupPlacement.kt`); the keyboard that Set Value opens moves them up.
  The parents stay above their children. `LocalValuePopupContent` is how the editor highlights the
  line; from the Debug window there is no line.
- **A docked popup in a docked popup** ("View" over the tree) uses the outer one's place
  (`LocalDockPlace`), as an Android popup gets no insets.
- Tests: `EditorDockedLookupTest.aProblemsLineIsHighlightedAboveItsText`,
  `theUsersScrollClosesADockedProblem`, `theKeyboardLeavesADockedProblemOpen`,
  `aLongProblemLeavesItsLine`, `aWideWindowShowsAProblemAtItsText`, `aValuesLineIsHighlightedAboveIt`,
  `aValueDocksOnceWhileTheKeyboardCloses`, `aWideWindowShowsAValueUnderIt`.
- Seen on the phone emulator, dark and light, with a virtual mouse and a paused program.

**Not seen**: the problem popup with the keyboard open.

**Quick Documentation asked for in the docked completion list** (decision of the session that leads
this work, the user may still change it): one dock at a time. The documentation covers the list, which
stays open underneath. Back or Escape closes the documentation and shows the list with the same row
selected; a second one closes the list. The heading names the selected row, the highlighted line stays
the line you type in. Typing goes into the code: the documentation closes and the list filters; if that
is more than today's behaviour gives, it is an issue of its own. In wide windows the documentation is
beside the list (issue 947).

## Addendum (2026-12-27, 20:08 IST): balloons and dialogs

- **Balloons** (`BreakpointEditorBalloon`, `ChangeMarkerPopup`, `TerminalRenameBalloon`, the shortcut
  field of the Keymap page) are as wide as the window and have no tip. The breakpoint's line and the
  changed lines are above them and highlighted; the other two have no line. A long one scrolls; the old
  text of a change scrolls under its buttons.
- **Dialogs** have a window of their own that covers the screen, so `LocalDialog` tells it whether the
  dialog `docks`, and `DialogPlace` in `PopupPlacement.kt` puts it at the lower edge or in the middle.
  Settings and the merge window don't dock: they fill a phone's screen already.
- **Correction of the known limit of 2026-12-25, 12:02:** `dockPlace` works in a dialog on Android,
  whose window covers the screen and is told the insets (`KeyboardAwareDialog`). The limit holds for a
  popup opened from another popup.
- **The backend's dialogs** dock too. The whole window's width counts, without the 8 dp at each side, for
  the scale and for the moved buttons of issue 908. A dialog narrower than the window keeps the width
  the backend asks for and stands in the middle of a frame as wide as the window. Example: Rename is
  358 dp wide on a phone of 393, so 17 dp stay free at each side. A width of ours would be sent to the
  backend, which could keep it as the dialog's size. Whether a dialog turns the phone sideways is
  decided as before; docking depends only on the window.
- The backend's popups inside or without a dialog (`LuxPopup`) stay where they are.
- Tests: `DockedDialogTest`; `EditorDockedLookupTest.aBreakpointsLineIsHighlightedAboveItsBalloon`,
  `aHighBreakpointBalloonScrolls`, `theChangedLinesAreHighlightedAboveTheirOldText`,
  `aLongOldTextScrollsUnderItsButtons` and the wide window's; `TerminalRenameBalloonTest`,
  `KeymapPageTest`.

Seen on an emulator (Pixel 3a, 393 dp), not on a real phone: the next addendum.

## Addendum (2026-12-27, 22:26 IST): balloons and dialogs on the emulator

Pixel 3a emulator, 393 dp wide, dark and light, with the soft keyboard. No real phone was used.

- All balloons and dialogs dock. Back closes each of them; a phone turned sideways undocks and
  centres them. Settings is unchanged.
- A dialog of the backend that is narrower than the window keeps its own width, centred in a frame
  that fills the window (Rename, Go to Line).
- The breakpoint popup's gaps, e.g. between Condition and "Done", are IntelliJ's: the hidden rows of
  its form keep their gaps (docs/plans/gutter-icons.md).
- Quick Documentation over the completion list: Back closes the documentation, then the list.

**A value opened over the soft keyboard (issue 958).** The keyboard closes, and its area is plain
until the editor is laid out again. Android gives the popup the keyboard's height until it has
closed; the popup took that keyboard for its own and told the main window to keep the area free, in
one logged run for about 5 s. While `Dock.keyboardCloses` is set the popup doesn't do that any more.
What is left, from the moment the keyboard's window goes to the last layout frame, system traces of
six openings each on a busy Mac: main 0.28 s, docked 0.47 s (medians). Docking lays out more. The
times first measured from screen recordings (up to 2 s) were too long: the recorder slows the
emulator down.

## Addendum (2026-12-28, 11:20 IST): what belongs to a line is right below it

The user looked at the pictures and decided. This replaces what the addenda above say about these
popups:

- **Alt+Enter's list doesn't dock.** It is at the caret, in its own order, as on every other screen.
  `PopupListKeys`, `TreeSpeedSearch.isInverted` and `BackendPopupView`'s docked list are gone.
- **Usages, a problem's text, the breakpoint balloon and the old text of changed lines** are right below
  their line: as wide as the window, square, a line along the upper and the lower edge, no line
  highlighted. For usages it is the clicked line or the caret's; for changed lines the last one, or the
  clicked one with that out of view.
- **Only a popup at the lower edge is upside down** (`isDockedAtBottom`). One that is only as wide as
  the window keeps its order.
- Docked as before, with their highlight: Quick Documentation, the debugger's values, completion,
  dialogs, and balloons that belong to no line.

How it works: such a popup passes a `LinePlacement` as its position (`belowRow` in `EditorView.kt`) and
`docks = true`. `DockPlace.below` makes its place on a small screen; everywhere else the normal position
in it (`elsewhere`) counts. So a popup is changed from one kind to the other by its position alone.

| Room | Place |
| --- | --- |
| Enough below the line | right below it; a longer list of usages ends at the editor's lower edge and scrolls inside |
| Less than the popup needs, or than 180 dp (title, five rows, scope) | the editor scrolls the line up (`EditorCaretMemory.linePopup`); the breakpoint balloon always gets its whole height, so its field and Done are in view |
| The whole editor is too low for that, e.g. the lower one of two | above the line |
| A problem | never scrolls the code, as the mouse only rests there; see below |

Where it ends (`LinePlacement.bottom`): at the editor's lower edge as long as it fits there with the
line scrolled up, so the path and the Undo and Redo buttons stay whole. One too high for that goes on
right to the keyboard, or to the status bar (`Modifier.endsLinePopups`), and never ends inside a row
between the two. Example: Set value over the keyboard leaves both rows whole; a completion list with 11
entries covers both. A problem doesn't scroll the code: one that doesn't fit between its line and
the editor's lower edge goes above the line. Only if it fits on neither side it takes the side with more
room, and may go down to the keyboard or status bar there.

With this, `isScrollingForDock`, `scrolledForDock` and `isMovingToDock` are gone: a problem's text is
beside its line, so the mouse has no way to go over other lines.

Tests in `EditorDockedLookupTest`: `theFixesAreAtTheCaret`, `theUsagesAreRightBelowTheCaretsLine`,
`manyUsagesEndOverTheKeyboard`, `aLowEditorHasTheUsagesAboveTheLine`,
`theUsagesAreRightBelowTheClickedLine`, `aProblemsTextIsRightBelowItsLine`,
`theKeyboardLeavesAProblemOpen`, `aLongProblemLeavesItsLine`, `aBreakpointsBalloonIsRightBelowItsLine`,
`theOldTextIsRightBelowTheChangedLines`, `theRowsUnderTheEditorStayWhole`,
`aHighPopupGoesToTheKeyboard`, `theStatusBarStaysInView`, `aLongValueLeavesTheStatusBar`; the upside-down order: `theListIsUpsideDown` and the
others of completion, `SearchEverywhereDockedTest`, `FindInFilesDockedTest`.

## Addendum (2026-12-28, 12:05 IST): completion, documentation and values are below their line too

The user decided this for three more kinds, and accepted all pictures ("Everything looks good. Apply
suggestions"). It replaces the last point of the list in the addendum above:

- **The completion list, Quick Documentation and the debugger's values** (with Set Value and the whole
  text) are right below their line, as usages are. Nothing highlights a line any more.
- Docked at the lower edge are only Search Everywhere, Find and Replace in Files, dialogs, and balloons
  that belong to no line (a terminal tab's name, Find Shortcut).

| Popup | Its line | With too little room below |
| --- | --- | --- |
| Completion | the caret's | the code scrolls until all rows fit (11 at the most); in an editor too low for five rows the list is on the side with more room, and scrolls |
| Quick Documentation | the caret's, brought into view first | the code scrolls until the text fits, or the line is the editor's first one; a longer text scrolls |
| Values | the value's | as usages; an open keyboard closes, as the tree takes the keys |

- **The completion list changes its height with every letter** (`LinePlacement.isSteady`). Its side of
  the line depends on the room alone, not on its height. The line stays where the highest list put it,
  or at the end of a file it would go down as the list gets lower.
- **Documentation over the list** has the same place and is at least as high as the list
  (`EditorCaretMemory.lookupHeight`), which would show under a short text. Back or Escape closes the
  documentation first; the list and its selected row are as before.
- A value in the Debug tool window or in Evaluate has no line, so its whole text docks as before.
- `LocalValuePopupPlace` is how the editor gives a value its place.

Gone with this: the highlighted line (`dockedPopupLines`), the upside-down completion list, and the rows
under the editor that gave way to a docked list (`RowsGiveWay`, `givesWay`).

Tests in `EditorDockedLookupTest`: `theListIsRightBelowTheCaretsLine`, `theLineStaysWhileTheListChanges`,
`aLowEditorKeepsTheListAboveTheLine`, `aLongListLeavesTheCaretsLine`, `theListKeepsItsOrder`,
`theDocumentationIsRightBelowItsLine`, `aLineThatWasCutOrOutOfViewIsAboveTheDocumentation`,
`theDocumentationLeavesTheKeyboardOpen`, `theDocumentationOverTheListClosesFirst`,
`aValueIsRightBelowItsLine`, `aLowValuesLineIsScrolledUp`, `aValueStaysWhileTheKeyboardCloses`.

## Addendum 2026-12-28 14:13 IST: too little room in a window where nothing docks (issues 961, 1020)

**The completion list (issue 961).** Docking solved this for small upright screens only. In a wide, short window, e.g. on a
tablet with the soft keyboard open, the list kept its 11 rows and was moved over the caret's line. `LookupPlace` now does what
`LookupUi.calculatePosition` does:

- Under the line if the list fits there, or if there is less room above. Otherwise above, and there it stays until it closes.
- As high as the room on that side at most (`cropRectangleToFitTheScreen`). The rows scroll, the line under them stays.

Example, a line from 200 to 220 and a list 280 high:

| Window | Under the line | Above | The list |
|---|---|---|---|
| 500 high | 280 | 200 | from 220 to 500 |
| 400 high, the keyboard opened | 180 | 200 | from 0 to 200, scrolls |

The room is known only when the popup is placed. `LookupInRoom` measures the list again with it and doesn't draw the one frame
before.

**A value's whole text (issue 1020).** On the desktop it gets lower where the screen has too little room (`RoomLimit`, issue
570). Docking put its place inside a `LinePlacement`, which had no limit, so it could cover the value again. `LinePlacement` now
passes the limit on.

Tests: `aListWithTooLittleRoomLeavesTheCaretsLine`, `theListIsOnTheSideWithMoreRoom` (`EditorLookupTest`),
`theRoomCountsInTheEditorToo` (`FullValuePopupTest`). Not checked: a device with a real soft keyboard, and both on the desktop in
the running app.

## Addendum 2026-12-28 19:18 IST: a row the list missed in a test (issue 920)

`FindInFilesDockedTest` sometimes found "3 matches" in the title and two rows in the list. The cause was the test's setup:

- `LazyColumn` keeps its number of rows in a `derivedStateOf`. That counts first and then notes which state the count belongs
  to. A row that another thread adds in between is noted, but not counted, until the list changes again.
- `showUi` gave effects no dispatcher. The search's effect went on in the background thread that brought the match, while the
  test's thread laid out the list.

| A row added by another thread at that moment | In the list | Shown |
|---|---|---|
| right after | 4 | 3 |
| after one more row | 5 | 5 |

`showUi` now gives effects a `StandardTestDispatcher`, which comes back to the test's thread (`EffectThreadTest`).

In the app, effects come back to the UI thread by themselves. Read in the code: of its 13 `LazyColumn`s only Find in Files' counts
a list that changes in place, and all four places that change it run on the UI thread. **A list like that must only be changed
there**; what arrives on another thread goes through a channel, as Find's matches do.

## Addendum 2026-12-29 00:59 IST: the soft keyboard around popups (issues 1063, 1065)

Found on the Redmi with the docked popups. A plain Android text field was the yardstick.

| Issue | Seen | Cause | Now |
|---|---|---|---|
| 1063 | the open keyboard closes and opens again when Search Everywhere or Find in Files opens | a new window with the focus says nothing about the keyboard, so Android closes it; then the search field opens it | the popup's window says "leave the keyboard as it is" (`SOFT_INPUT_STATE_UNCHANGED`, `PopupKeepsKeyboard`). Only these popups, whose field has the focus from the start |
| 1065 | a keyboard the user closed opens again after the long-press menu | the end of a long press counted as a tap | a press as long as a long press is no tap, as in `TextView` (`mDiscardNextActionUp`) |
| 1065 | the same after a tool window is closed | the editor got the focus back, and a new input connection opens the keyboard | `focusEditor` in `ClientScreen` goes through `SoftKeyboard.giveFocus`, which closes it again if it was closed before |

A Ctrl shortcut sent with adb makes Gboard open by itself, so the keyboard can only be judged by touch.

## Addendum 2026-12-29 00:59 IST: a popup waits for its line to scroll (issue 1064)

A list that needs the code to scroll stood where its line was going to be, so for about 0.2 s (on the Redmi) it covered the line being typed. Now a popup below its line isn't drawn while it would cover that line (`LinePlacement.coversLine`), 500 ms at most. With room below the line, and in a wide window, it is drawn as soon as it has its size.

## Addendum 2026-12-29 00:59 IST: typing in the preview of the docked Find in Files (issue 1070)

A tap in the preview opened the soft keyboard; then there was no room for the preview, so the view with the focus went away and the keyboard closed again. While the preview has the focus it stays now, in place of the results. The search field, or closing the keyboard, brings the results back. Only docked; see the addendum to D100 in [deviations.md](../deviations.md).

## Addendum 2026-12-29 02:38 IST: the list waits for the editor's window too (issue 1064)

A popup and the editor are two windows on Android, and they don't show the same frame: in a recording on the Redmi the list was still over the typed line for about 45 ms after the code had its new place. So a popup that had to wait for the code waits 3 frames more (`FRAMES_BEHIND`). The 500 ms at most include them, and a popup with room below its line doesn't wait.

## Addendum 2026-12-29 02:38 IST: a popup of a line in a docked popup (issue 1092)

The completion list in Find's preview stood above its line, by as much as the docked popup's window is below the top of the screen (about 99 dp on the Redmi), and it stayed there when that window moved. On Android `positionInWindow` in a popup counts from the popup's own window, while the list is placed in the main window. The popup's window now tells what is in it how far down it is (`LocalWindowTop`), and the editor adds that (`EditorPress.topInMainWindow`). On the desktop a popup is a layer of the main window, so the distance is 0.

## Addendum 2026-12-29 03:10 IST: the keyboard still goes away for a moment when a docked popup opens (issue 1063)

Seen on the Redmi (Android 15): with the keyboard open, Search Everywhere opens and stays at its place, but the keyboard is gone at once and slides in again about 0.3 s later. Before de8cd70d7 the popup also went down to the screen's edge and came back, about 1.5 s in all.

Cause: Android gives the keyboard to the window with the focus, and a window that hasn't asked for a keyboard yet takes it away. `SOFT_INPUT_STATE_UNCHANGED` doesn't change that.

Tried and dropped: asking for the keyboard (`WindowInsetsController.show(ime())`) in the popup's window before it gets the focus. The keyboard went away in the same way. The issue stays open.
