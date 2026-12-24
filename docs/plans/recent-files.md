# Recent Files and Switcher

Issue 676. State of 2026-12-24, 19:10 IST. "Recent Locations" (⇧⌘E) is issue 724.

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

- "Recent Locations", its key and its row at the end of the tool windows: issue 724. The key shows the notice.
- ⇧Enter (`OpenInRightSplit`) and ⇧F4 (`EditSourceInNewWindow`) in the popup show the notice, issue 678. The split icon of a row is missing too.

## Seen live

macOS: ⌘E, the box, search, Enter without a match, Delete, ⇧Enter's notice, a tool window by click; ⌃Tab once, again and
released, also released before the popup had the focus. Android 15 phone: Ctrl+E, Ctrl+Tab, View | Recently Changed Files. The
keys there were sent with `adb shell input keycombination`; Ctrl+Tab reached Ideate. A real keyboard, and a Samsung tablet,
weren't tried.

## Addendum (2026-12-24, 19:34 IST): Samsung tablet

SM-P619: Ctrl+Tab switched to the previous file and Ctrl+E opened the popup, so neither Android nor One UI takes the keys. Sent
with adb again; a real keyboard is still open.
