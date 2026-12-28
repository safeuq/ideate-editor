# The saved screen stays small (issue 1120)

Written 2026-12-29 03:51 IST. Built the same night; only the times on the tablet are still missing.

## What happens

When the screen goes off or another app comes to the front, Android calls `EditorActivity.onStop`. There `ConnectController.saveScreen` writes what the screen shows, so that Ideate can show it again if Android ends the app. It writes one JSON text, on the main thread, with every open file: text, colours, problems, guides, icons, folds.

On the tablet with a file of 20,000 lines among about 20 tabs, Android reported "Ideate isn't responding" after 10 s. The main thread was in `SavedSession.encode`, waiting for a memory clean-up; 211 of at most 256 MB were in use.

## Numbers

Measured on the Mac, with one coloured range per word. The time on a tablet is still to be measured.

| Open files | Saved text | Memory needed to make it | Time on the Mac |
|---|---|---|---|
| one of 22 lines | 4 KB | 15 KB | under 1 ms |
| one of 3,009 lines | 0.9 MB | 3 MB | 2 ms |
| ten of 3,009 lines | 9.3 MB | 66 MB | 21 ms |
| one of 20,002 lines | 17.6 MB | 118 MB | 41 ms |

Of the 17.6 MB, the file's own text is 1.2 MB. The rest is nearly all colours.

## What typed text depends on, and this plan leaves alone

- Text the backend hasn't confirmed is saved elsewhere: `storeUnconfirmedEdits` looks each second while the connection lives and writes it for every file to `lost-edits.json` and `unconfirmed/` (`KeptEdits`). The saved screen is never used for it.
- `onStop` starts that loop again first, but its work gets its turn only after `saveScreen` has returned. So today a slow `saveScreen` delays it, and if Android ends the app in those seconds, what was typed in the last one or two seconds and not yet confirmed is not on disk. A short `saveScreen` closes that gap; the order and the code of the loop stay as they are.

## The change

1. **Only files on the screen are saved with their text**: the selected tab of each editor window. The other tabs are saved with their path and title only and come back empty. (Not as `SessionState.awaited`: with one editor window those tabs would lose their order.)
2. **Of a file on the screen, only what stands near the caret or in view**: colours, icons, guides and blame within 300 lines of the caret and of the first row on the screen. The text, the folds and the texts above lines ("2 usages") stay whole, because they decide where a line stands.

   The saved screen now opens where the user was reading. Until now it opened at the caret, or at the top of the file when the caret had never been put anywhere by the backend. The editor tells the session its first row (`ViewPlace`) together with the caret's distance from the top. That distance was turned back into rows as if every row had the same height, so with texts above lines in between it ended too early, also for a reopened tab. The editor's own table of heights is used now.
3. **A limit**, with a test, so that it can't grow back: all files on screen together may need 4 million characters, their marks counted with 200 each. The current window's file comes first; one that no longer fits is saved like a tab behind, and a log line names the sizes only. With 1 to 3 a file of 20,000 lines stays under 2.5 MB instead of 17.6.
4. **A file of its own**: `saved-screen.json` through `PrivateText`, outside the backup, as for `lost-edits.json`. Today the text is an entry of the `connection` preferences. Android keeps those in memory for as long as the app lives, and writes all of them again for every small change, such as the connection history.
5. **An older saved screen**: the entry in the preferences is removed at the start. After the update, a user whose app was ended in the background sees the connections page once instead of the last screen. A `saved-screen.json` that can't be read is treated as nothing saved, as today.

Writing as a stream isn't needed at this size: the text is at most a few MB.

## What the user notices

Nothing while Ideate is still running: the saved screen is read only after Android ended the app. After that, the last screen stands under "Trying to reconnect" and takes no touches, so the other tabs can't be opened today either. Once connected, a tab that wasn't in front is empty until the backend has sent its file; today it shows the old text, read-only, for that moment.

## Tests

- Ten files of 3,000 lines and one of 20,000: the saved text stays under 2.5 MB. Fails today with 9.3 and 17.6 MB.
- The other tabs are there after the round trip, in their order and with their pins, and are empty. Split windows keep one file each.
- The colours around the caret are the same after the round trip. A caret at the first and at the last line.
- A file over the limit: its tab comes back, nothing crashes.
- An old entry in the preferences is removed; unreadable text is nothing saved.
- Unconfirmed edits in a tab that isn't in front are still stored on `onStop` (there already: `StoredLostEditsTest`).
- With texts above lines between the caret and the view, the saved screen opens at the row that was on top.
- On the tablet: the screen goes off with the 20,002-line file open, five times, without a report; the time in `onStop` before and after.

## What the tablet showed

Tablet with a heap limit of 256 MB, about 20 tabs. The time from Android's stop request until `onStop` was done, before the change:

| Open | Time in `onStop` | Result |
|---|---|---|
| a file of 20,002 lines (2 times) | 3.8 s, 4.0 s | survived |
| the same, once | 28.7 s | "not responding", ended by Android |
| that file and one of 3,009 lines as tabs (9 times) | 7 to 24 s | `OutOfMemoryError` for one block of 93.7 MB, all 9 times |

With the change, the same two files as tabs and no crash in 11 times:

| In front | Time in `onStop` |
|---|---|
| the file of 20,002 lines | 1.5 s, 1.1 s, then three times 0.7 s |
| the file of 3,009 lines | 0.12 to 0.42 s |

A word typed while the backend didn't answer, Home at once, Ideate ended with `am kill`: at the next start the word was on the screen and was offered for the file, 3 of 3 times.

One more fault came to light: text typed just before the screen goes off was only stored a second later. It is written first now (`ConnectController.saveScreen`).
