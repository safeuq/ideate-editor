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
