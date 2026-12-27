# Recent Files, Switcher and Recent Locations

Issue 676. State of 2026-12-24, 19:10 IST. "Recent Locations" (⇧⌘E), issue 724, is at the end.

Both are one popup in IntelliJ, `Switcher.SwitcherPanel` (module `intellij.platform.recentFiles.frontend`), and one here:

| File | What it has | IntelliJ's class |
|---|---|---|
| `kernel/RecentFilesApi.kt` | the backend's calls | `FileSwitcherApi` |
| `session/RecentFiles.kt` | the three lists, kept up to date | `FrontendRecentFilesModel` |
| `session/SwitcherPopupState.kt` | the popup's size after resizing | `WindowStateService`, key `SwitcherDM` |
| `ui/SwitcherModel.kt` | selection, search, letters of the tool windows | `SwitcherPanel`, `SwitcherSpeedSearch` |
| `ui/SwitcherHost.kt` | keys, opening, closing | `SwitcherKeyReleaseListener` and the Switcher actions |
| `ui/SwitcherPopup.kt` | the looks | `SwitcherListItem`, `SwitcherRendering.kt` |

## The backend's calls

`com.intellij.platform.recentFiles.shared.FileSwitcherApi`:

- `getRecentFileEvents(kind, projectId)`: a flow of `ItemsAdded`, `ItemsUpdated(putOnTop)`, `ItemsRemoved`, `AllItemsRemoved`.
- `updateRecentFilesBackendState(request)`: `FetchFiles` (the whole list, at most 30), `FetchMetadata`, `HideFiles`,
  `ScheduleRehighlighting`.

The kinds are `RECENTLY_OPENED`, `RECENTLY_EDITED` and `RECENTLY_OPENED_UNPINNED`. The client puts the shown file on top itself.
After a reconnect the whole list comes in the backend's own order, so the shown file is moved to the top then.

## Behaviour

| | Recent Files (⌘E, Ctrl+E) | Switcher (⌃Tab, Ctrl+Tab) |
|---|---|---|
| Stays open without a held key | always | only if opened without Ctrl, Alt or Meta held, e.g. from a menu |
| Files | opened, or edited with the box ticked | `RECENTLY_OPENED_UNPINNED` while a key is held, else opened |
| Selected at the start | row 2 if row 1 is the shown file, else row 1 | the same |
| Same key again | flips "Show edited only" | next row, with Shift the one before |
| Letters | search in both lists | a tool window's letter opens it |

- Recently Changed Files opens Recent Files with the box ticked.
- Past the end of a list the selection goes to the other list. Left and Right change the list.
- The search looks anywhere in "name path". The other list is taken only when the focused one has no match. Without a match
  Enter opens Go to File with the text.
- Delete or Backspace closes the selected file or tool window; in a search Backspace takes a letter away.
- Ctrl released before the files have arrived, and nothing moved: the popup only closes.
- A tool window's letter: the digit of its Activate shortcut, else the first free capital of its title, else the first free one of 0-9A-Z.
  The windows are sorted by it, then by title.

## Sizes

Measured in JetBrains Client 263.7307.200, dark:

| Part | Size |
|---|---|
| Popup | 500 x 539 with 18 tool windows |
| Title | 42 with its line, 20 before the text, 15 after |
| Rows | 24, the list 5 above and below, the text 10 from the sides, the icon 16 |
| Tool windows | 175 with the line, 187 in the Switcher |
| Path | 31, 12 from the sides, font 11.93, cut at its start with "..." |

The 12 + 4 for a letter in the Switcher is worked out from 187 - 175 and wasn't measured on its own.
On an upright phone (393 dp) both lists stay side by side and 22 characters of a file name are visible.

## Not built

- ⇧Enter (`OpenInRightSplit`) opens the file in the right split, ⇧F4 (`EditSourceInNewWindow`) in a window of its own (desktop, issue 738). The split icon of a row is missing too.

## Seen live

macOS: ⌘E, the box, search, Enter without a match, Delete, ⇧Enter's notice, a tool window by click; ⌃Tab once, again and
released, also released before the popup had the focus. Android 15 phone: Ctrl+E, Ctrl+Tab, View | Recently Changed Files. The
keys there were sent with `adb shell input keycombination`; Ctrl+Tab reached Ideate. A real keyboard, and a Samsung tablet,
weren't tried.

## Addendum (2026-12-24, 19:34 IST): Samsung tablet

SM-P619: Ctrl+Tab switched to the previous file and Ctrl+E opened the popup, so neither Android nor One UI takes the keys. Sent
with adb again; a real keyboard is still open.

## Addendum (2026-12-25): Recent Locations

⇧⌘E, View | Recent Locations, Search Everywhere and the last row of Recent Files' tool windows open a list of the places
the caret was at, each with its file's name, the time and up to five lines of code.

| File | What it has | IntelliJ's class |
|---|---|---|
| `session/RecentPlaces.kt` | the places and the lines shown | `IdeDocumentHistoryImpl`, `RecentLocationsDataModel` |
| `ui/RecentLocationsHost.kt` | keys, search, selection | `RecentLocationsAction` |
| `ui/RecentLocationsPopup.kt` | the looks | `RecentLocationsAction.showPopup`, `RecentLocationsRenderer` |
| `session/SwitcherPopupState.kt` | the size after resizing, key `recent.locations.popup` | `WindowStateService` |

The backend has no call for them: IntelliJ's client keeps them itself, and so does Ideate, per project and only in memory.

**What is a place.** The caret's old place when it goes to another line by a click, a jump from Structure or Problems, or
another tab, and the caret's place after a change of the text ("Show edited only"). Arrow keys and scrolling leave none.
Example: a click from line 6 into line 40 leaves line 6; one from line 6 into line 8 of the same screen does too, but the
next place less than 4 lines away takes its row. At most 150 are kept and 25 shown, newest first, one per line.

**One kind counts here and not in IntelliJ.** When the backend moves the caret (Go to Declaration, a usage, Undo), Ideate
can't see which action did it, so each such move to another line counts. The echo of our own typing or click doesn't.

**Files that close, move or go.** A place moves with the text while its file is open. When the tab closes only the lines
shown are kept. For files without a tab the backend is asked whether they are still there each time the popup opens; the
places of the others go. So a renamed file's places go when its tab closes: the open tab itself keeps the old path (issue
804).

**Keys.** ⇧⌘E again flips "Show edited only". Enter, a double click, or one tap with a finger goes there. Delete and
Backspace take the place off the list; in a search Backspace takes a letter away, and Escape ends the search first. The
search looks in the file's name and the code, and marks every match.

**Sizes**, measured in JetBrains Client 263.7307.200:

| Part | Size or colour (dark) |
|---|---|
| Popup | 700 x 530, at least 600 x 450 |
| Title | 29, `Popup.Header.activeBackground` 26282C |
| List | 4 above and below, the editor's background |
| A place's head | 33, icon 16, bold name one size smaller, time at the right, 8 from the sides |
| Its code | line numbers 4 from the left, 6 below the last line; five lines are 116 |
| Selection | only the code, `RECENT_LOCATIONS_SELECTION` 2B2D30 |
| Between places | 1, `METHOD_SEPARATORS_COLOR` 43454A |

The code has syntax colours only: unused code isn't grey and errors aren't red, as in `calcItemHighlights`.
What differs from IntelliJ on purpose: D89.

**Seen live** on macOS, dark, 2026-12-25: opening, edited only, search, Enter, double click, Delete, a closed file, a deleted
file, the row in Recent Files. Not yet: the light theme, resizing, Android.

## Addendum (2026-12-25, 05:40 IST): Open in Right Split (737)

⇧Enter, Alt+click and the split icon of a row open the file in the right split; the notice for ⇧Enter is
gone. The icon is on the selected row and the one under the mouse, with the tooltip "Open in Right Split
⇧⏎"; its place and size are JetBrains Client's (compared live). ⇧F4 still shows the notice.

## Addendum, 2026-12-27, 22:51 IST: two projects in the wide layout (issue 962)

The wide layout has one screen for all projects, and what its windows share (`SharedByFrames`) kept the session of the
first one. After a switch, a file chosen in Recent Files was asked for in the first project, Recent Locations listed the
first project's places, Select In and Go to File from the Switcher worked there too, and so did the choice of the current
editor window. It now asks for the session on screen each time (`ProjectSwitchTest`: Recent Files and Select In; the
others go the same way and have no test of their own). Not checked in a running app.

## Addendum (2026-12-27, 23:49 IST): search with the soft keyboard, and Back in a popup (issues 949, 955)

Recent Files, Recent Locations and File Structure have a search icon in the title row on Android (deviation D116). The
popup opens without the keyboard; the icon opens the search field. The same code draws all three rows (`PopupTitleRow`).

What Android's popups needed, in `component/PopupPlacement.kt` and `android/…/BackOfPopup.kt`:

- **Back and Escape.** Compose's `Popup` takes both keys before its content and closes. While something in the popup
  handles Back (`LocalBackHandler`), the popup leaves them to it. With none it closes as before.

The Back swipe over a popup and the soft keyboard's marked word (issues 965, 966) are in [`android-app.md`](../android-app.md).

A press beside a popup closes it as soon as the finger goes down; Android does that with every popup window. A Back swipe
that starts beside a narrow list, e.g. Alt+Enter's, therefore closes the list and doesn't clear its search first. The Back
key and Escape clear it.

Checked on an emulator, 393 dp wide: the title rows, short and long searches in the three popups, the Back swipe in Recent
Files (keyboard, search, popup), Back and Escape as keys in Alt+Enter's list. At 1280 x 800 dp: Recent Files with its
search, and the check that issue 962 still lacked: after a switch from `alpha` to `gamma`, Recent Files opened gamma's
`G.java`, Select In selected it in gamma's tree and Recent Locations listed it; back in `alpha`, Recent Files opened
alpha's file. Not checked: a real device, and a keyboard app other than Gboard.

## Addendum 2026-12-28 08:21 IST: the shown file wasn't first after a start (issue 997)

At a start Ideate sends two requests: `FetchMetadata` for the file it shows and `FetchFiles` for
the whole list. The backend answers both on one flow per list (`RecentFileEventsModel`), and
`FetchFiles` in two events. So the answer about one file can come between them:

| Event | The list, with file 2 shown |
|---|---|
| `AllItemsRemoved` | empty |
| `ItemsAdded [2]` | 2 |
| `ItemsAdded [1, 2, 3]` | before: 1, 2, 3; now: 2, 1, 3 |

`RecentFiles.onEvent` put the shown file first only while the list was empty. It now does so for
every list of more than one file, except in Recently Edited. The tab limit goes by this order, so
the file shown at the start was closed too early.

Seen once live, with the wrong order. A start with the events written down had them in the usual
order and was right, so this order of events comes from IntelliJ's sources and is tested, not seen.

## Addendum (2026-12-28, 14:07 IST): the search and Back after docking (issues 949, 955)

Since issue 858 popups dock at the lower edge of a small upright screen. Recent Files, Recent Locations and File Structure
don't: they stay in the middle. Drawn again at 393 dp with today's code, the title rows, a short and a long search look as
before. In a popup that docks, Escape clears the search first and leaves the popup open too (`BackInPopupTest`). Not
checked since then: the Back swipe and the soft keyboard on a device.
