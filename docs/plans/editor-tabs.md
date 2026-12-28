# Editor tabs: names, tooltip and the Editor Tabs page (issues 991, 992, 853)

IntelliJ 263.7307.200, measured in JetBrains Client. The names and the tooltip are built; the page is the next step.

## Names of files with the same name (issue 991)

`UniqueVFilePathBuilderImpl` with `UniqueNameBuilder`; in Ideate `uniqueTabNames` (session/UniqueNameBuilder.kt).

1. Counted over the open files of all editor windows, not only the tab's own.
2. A name that only one open file has stays plain. Close one of two and the other is plain again.
3. The folder is as much of the path below the project as tells the files apart. Parts that all of them share further down
   are one `…`.
4. A tab with a title of its own (terminal, diff) keeps it and isn't counted.
5. The name with the folder shows in the tab, on a dragged tab and in the list of hidden tabs. Copy File Name and the rename
   balloon keep the plain name.
6. Recent Files needs nothing: the backend sends its folder.
7. IntelliJ shows the plain names while it indexes; Ideate shows the folder then too (deviation D122).

| Open files, below the project | Tabs |
|---|---|
| `same/a/Notes.txt`, `same/b/Notes.txt` | `a/Notes.txt`, `b/Notes.txt` |
| `One.java`, `other/One.java` | `One.java`, `other/One.java` |

The port gave the same names as IntelliJ's class for 400 random sets of paths.

## Tooltip (issue 992)

`FileEditorManagerImpl.getFileTooltipText`, shown as a Swing tooltip through `HelpTooltip`; in Ideate `fileTooltipText`
and `HelpTooltip` with `TooltipAlignment.CURSOR`.

| What | JetBrains Client |
|---|---|
| Text | the file's path, the home folder as `~`: `~/demo/src/Main.java` |
| Text of a preview | *Preview Tab* in italics, a space, the path |
| Box | 34 high, 12 beside the text, 8 above, 9 below; Inter 13. A 493 wide text gives 517 |
| Place | left edge at the point where the mouse came in, 17 below it on macOS, 20 elsewhere |
| No room at the right | moved left until it fits |
| It would cover the mouse | above it, 5 away |
| Comes after | 500 ms (`ide.tooltip.initialReshowDelay`); moving inside the tab doesn't start it again |
| Goes | when the mouse leaves or presses, or after 10 s |

A finger shows none, and nothing takes its place. A tab that isn't a file has none.

## The Editor Tabs page (issue 853), measured

Editor > General > Editor Tabs, a panel 737 wide with insets 5, 16, 10, 16. x and y are from its top left.

| Part | x | y | Size | Default |
|---|---|---|---|---|
| Separator Appearance | 16 | 11 | 705×17 | |
| Tab placement, label and list | 40, 138 | 46, 37 | list 97×34 | Top |
| Show tabs in, label | 40 | 88 | | |
| One row, and if tabs don't fit | 60 | 109 | | on |
| Scroll the tabs panel / Squeeze tabs | 84 | 138, 167 | | scroll |
| Multiple rows | 60 | 196 | | |
| Show pinned tabs in a separate row | 36 | 233 | 25 high | off |
| Show file icon | 36 | 262 | 25 high | on |
| Show file extension | 36 | 291 | 25 high | on |
| Show directory for non-unique file names | 36 | 320 | 25 high | on |
| Mark modified | 36 | 349 | 25 high | off |
| Show full path on mouse hover | 36 | 378 | 25 high | on |
| Close button position, label and list | 40, 178 | 425, 416 | list 92×34 | Right |
| Separator Tab Order | 16 | 479 | 705×17 | |
| Sort tabs alphabetically | 36 | 504 | 25 high | off |
| Open new tabs at the end | 36 | 533 | 25 high | off |
| Separator Opening Policy | 16 | 586 | 705×17 | |
| Enable preview tab | 36 | 611 | 25 high | off |
| Its comment, two lines, Inter 12, muted | 64 | 638 | 560×30 | |
| Separator Closing Policy | 16 | 702 | 705×17 | |
| Tab limit, label and field | 40, 99 | 736, 728 | field 50×34 | 30 |
| When tabs exceed the limit: Close unchanged / Close unused | 60 | 792, 821 | | unused |
| When the current tab is closed, activate: left / right / most recently opened | 60 | 883, 912, 941 | | left |

## Not checked

The tooltip on Windows and Linux (20 dp comes from IntelliJ's theme file),
touch on a device (a test covers that a finger shows no tooltip).

## Addendum (2026-12-28, 06:21 IST): the page in Ideate (issue 853)

The page has all rows of the table except these, which need something Ideate doesn't have yet:

| Left out | Needs |
|---|---|
| Tab placement; Show tabs in (one row, several rows, squeeze); pinned tabs in a separate row | other tab rows |
| Mark modified; When tabs exceed the limit (close unchanged first) | whether a file is saved, see below |

Ideate closes the tab that was unused the longest, as "Close unused" does.

**The unsaved state.** The backend sends no "this file is unsaved". It says when it has saved a document, with the saved version (`com.intellij.save.afterDocumentSaved`, [unconfirmed-edits.md](unconfirmed-edits.md)). From that Ideate could tell it for edits made while it is connected. For a file that was already unsaved when Ideate connected, nothing says so. Read in the code, not tried.

**Rules** (`EditorTabsOptions`, `EditorsSplitters`):

| Option | What it does |
|---|---|
| Sort tabs alphabetically | Only the order that is shown changes (`JBTabsImpl.sortTabsAlphabetically`): by the shown title, numbers by value (`B2` before `B10`), pinned tabs first. The user's own order is kept and comes back when sorting is turned off. |
| A tab dragged while sorting is on | The tab stays where it was put, sorting goes off, and a balloon offers "Enable sorting" and "Always keep sorting enabled" (`DragHelper`). A tab dragged out into a window of its own leaves sorting on. |
| Open new tabs at the end | Else right of the selected tab. The preview keeps its place either way. |
| When the current tab is closed | Left: the first tab has none, so the next one. Right: the last tab has none, so the one before. Most recently opened: the file that was selected last, if it is still open in the window, else the left one. |
| Close button position | Right or left of the name, or none. A pinned tab has its pin in all three; with None it is on the right. |
| Show file extension | Off: `X.kt` is `X`, `.gitignore` stays. |
| Tab limit | 1 to 100. A number outside gets a red border and OK takes the nearest one; text that isn't a number changes nothing. |

"Most recently opened tab" starts empty after a start of Ideate: IntelliJ remembers the files of earlier runs, Ideate only those selected since.

Configure Editor Tabs… in the tab's menu, the terminal tab's menu, the Window menu and Find Action opens the page.

**The close button's place**, measured on JetBrains Client (dp from the tab's shape; each icon is 16 wide):

| Close button | Close icon at | File icon or name at | Free after the name |
|---|---|---|---|
| Left | 4 (compact 4) | 26 (compact 20) | 4 (compact 2) |
| None, no file icon | | 8 | 4 |

None in compact mode (4 and 2) follows from the same insets and was not measured.

**After a drag with sorting on** the other tabs go back to the user's own order at the same moment, so the dragged tab stays next to its neighbour and not at the same place in the row. `JBTabsImpl` keeps its own order in the same way (read in the sources, not tried in JetBrains Client).

**Checked in the running app** (desktop, own backend): every row of the page, except Always keep sorting enabled in the balloon; the page from the tab's menu and from Find Action; a tab limit of 500 is saved as 100.

**Not checked** in the running app: a pinned tab with the button on the left (its pin was scrolled out of view), compact mode, the terminal tab's menu entry, the Window menu, a tab limit that closes tabs, a tab dragged out into a window with sorting on, touch, Windows and Linux.

Open: the selected tab is cut off by about 4 dp when the row scrolls to it (issue 994).

## Addendum (2026-12-28, 07:23 IST): scrolling to the selected tab (issue 994)

The row scrolls until the whole selected tab shows, with the row's 4 dp padding beside it. Of a tab wider than the row the start shows (`ScrollableSingleRowLayout.doScrollToSelectedTab`). The cut came from the tab's place in the row: `positionInParent()` leaves out the parent's own padding, so every place was 4 dp too small. The fault is older than the Editor Tabs page. Dragging a tab reads the same places.

**Checked in the running app** (desktop, own backend, a split editor), also what was still open from issue 853:

| Case | Seen |
|---|---|
| Scrolled row, button right and left | the selected tab with its whole frame |
| Pinned tab, button left | the pin is at the left, where the button would be |
| Compact mode, button left | button at 4, file icon at 20, 2 free after the name, as measured; the selected tab is whole after scrolling |
| Tab limit set to 2 with five tabs in each half | three closed in each half at once; pinned and selected tabs stayed |
| One more file opened at the limit | the tab lowest in Recent Files closed |
| A tab dragged in the scrolled row | follows the mouse exactly and stays where it was dropped |

**Not checked**: a tab wider than the row (test only), touch, Android, Windows and Linux; and from issue 853 the terminal tab's menu entry, the Window menu, a tab dragged out into a window with sorting on.

## Addendum 2026-12-28 08:27 IST: the mouse wheel over the tab row (issue 1002)

IntelliJ hands every wheel turn over a row of tabs on as a sideways one (`JBTabsImpl`'s mouse wheel listener adds
Shift to it), so an upright wheel scrolls the row. Ideate's row does the same now (`wheelScrollsSideways`). The step is
Compose's own, not IntelliJ's: 10 dp for a turn of 1 on a Mac, 64 dp elsewhere. IntelliJ's side is from its sources.
**Not checked**: Windows, Linux, and a mouse on Android.
