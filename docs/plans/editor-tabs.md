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

## Addendum 2026-12-28 12:51 IST: pinned tabs in their own row (issue 853), measured before building

`SHOW_PINNED_TABS_IN_A_SEPARATE_ROW` is **off** by default in IntelliJ, so it is off in Ideate too. The second row
takes 41 dp of the editor's height, on a phone as well, and only for a user who switched the option on and has both
pinned and other tabs open.

Measured in JetBrains Client (Islands Dark, normal density, editor area 858 wide; dp from the area's top left corner):

| Case | Pinned row | Other tabs | Editor from |
|---|---|---|---|
| Option off | | y 1, 41 high | y 42 |
| Option on, no pinned tab | | y 1, 41 high | y 42 |
| Option on, 2 pinned and 2 others | y 1, 41 high | y 42, 41 high | y 83 |

A line over the full width is below each row. Neighbouring tabs overlap by 1. The ⋮ button stays in the upper row
(x 826, y 9, 26×25); the arrow for hidden tabs is in the lower one (x 826, y 50, 26×25). Both rows end at x 819.

The pinned row never scrolls, it is squeezed. The other row scrolls and keeps its normal sizes.

| Pinned row | Left / right of the tab | Inside, before the icon / after the name | Width |
|---|---|---|---|
| Fits | 8 / 8 | 4 / 2 | the tab's own, e.g. Keys520.java 143 |
| 5 tabs, a little too long | 10 / 5 (last tab 11 / 6) | 0 / 0 | the tab's own less insets, e.g. 136; no name cut |
| 8 tabs, much too long | 4 / 4 | 0 / 0 | all longer ones 107 or 108, the name fades out; A.txt keeps its 73 |

The pin stays whole (16 wide) in every case.

The option needs `editor.keep.pinned.tabs.on.left`, which is on by default.

**Dragging and pinning**, measured the same day. All of it agrees with the sources (`ScrollableMultiRowLayout`,
`CompressibleTabsRow`, `MultiRowLayout`, `DockableEditorTabbedContainer`):

| Case | Seen in JetBrains Client |
|---|---|
| Pin or unpin while the code is scrolled | the scroll offset stays (1672), the code on the screen moves by the row's 41 |
| Lower tab over the blank part of the upper row | the gap is behind the last pinned tab; pinned by the drop only |
| Pinned tab over the first lower tab | the gap is in the upper row, the tab stays pinned |
| Pinned tab over the second lower tab | the gap is between the two; unpinned by the drop only |
| Pinned tab behind the last lower tab | no gap; the drop splits the editor at the top, the pin stays |
| The only pinned tab dragged out | its row goes at once, the code moves up, the drag goes on |

Each split decides for itself whether it has two rows. A tab leaves two rows once it is a tenth of their height away
from where it was pressed; the rule for a tab cut off at the row's end is only for a single row.

**Built** (issue 853): the option `separatesPinned` with its checkbox, first in the Appearance group, sent to the
backend without a project like the preview tab's; the two rows and the squeezing in `EditorTabRows.kt`; the rows' height
from `Islands.tabRowsHeight` for the strip, the press on it, dragging and the places for a split. Tabs, gap and dragged
tab are in one layout, because a tab that changes its parent would lose the pointer.

Found on the way: a tab dropped in front of a pinned one landed behind it, because it was opened before it was pinned.
It is pinned first now.

**Different from IntelliJ, and older than this change**: its tab shapes have 7 dp between them, Ideate's have none.

**Not measured**: several rows, the squeezed single row, compact mode. In compact mode the insets shrink by the same
shares, down to the same 4 dp.

**Checked in the running app** (desktop, own backend, 13:20 IST), all as in the client: the option through the page; one
split with two rows next to one with a single row; pinning through the tab's menu; a tab from another split dropped on
the blank part of the upper row (pinned) and from there on the second lower tab (unpinned); the drop behind a single
row's last tab splits the editor.

**Not checked by hand**: touch, a device, Windows and Linux, compact mode, a pinned tab in an extra window. Phone width
(412 dp) only in pictures made by a test. As with every option of the page Ideate keeps the choice itself (D118); the
backend is told, but its settings file didn't show it.

Several rows, squeezing a single row and the tabs' placement stay later steps.

## 2026-12-28, 15:24 IST: tabs squeezed into one row (issue 1019)

"Squeeze tabs" of the Editor Tabs page, first of the options left out above. IntelliJ keeps it as
`HIDE_TABS_IF_NEED` (`UISettingsState.hideTabsIfNeeded`), the other way round: true scrolls (default), false squeezes.

**Measured in JetBrains Client** (Islands Dark, normal density, editor area 858 wide, neighbouring tabs overlap by 1):

| Case | Seen |
|---|---|
| 7 tabs, a little too long | only the insets get smaller, no name is cut; the close button's room (16) stays although it isn't shown. `Second.java` 122, `Rect.txt` 95 |
| 9 tabs | each 91 or 92, insets 4 and 4; `Rect.txt` keeps its own least width, 92 |
| 10 tabs | each 82 or 83, `G.java` keeps its 83 |
| A cut tab, neither selected nor under the mouse | no room for the close button: the name gets 75 of 83, and one that fits then isn't cut |
| The same tab selected or under the mouse | the button is back, 16 wide at 62 of 82; the name gets 58 and fades out before it |
| A pinned tab in the same row | always keeps its pin, the name is cut before it; squeezed like the others |
| Half an editor, 429 wide, 8 tabs | each 39 wide: the icon and a bit of the name; beside a button or a pin the icon itself is cut off |
| Between two tabs' shapes | 7 always, so a cut name doesn't touch the next icon |
| All tabs cut | no lines between them in the Islands themes |
| Always | nothing scrolls, no arrow for hidden tabs |

**From the sources only**: with pinned tabs in their own row both rows are squeezed (`CompressibleMultiRowLayout`);
under 39 the icon loses what the tab lacks, its half at most (`TabLabel`).

**Built**: `EditorTabsOptions.squeezes`, sent to the backend like the pinned row's option; `EditorTabRows` squeezes the
other row too, with those 7 between the tabs as soon as they are squeezed, also in the pinned tabs' own row (rows that
fit keep having none); `EditorTabContent` gives the button's room to a cut name; the two choices on the page, under "One row, and
if tabs don't fit:". That line is only a label until "Multiple rows" is there to choose instead.

**Checked in the running app** (desktop, own backend, 15:55 IST): the choice on the page, kept over a restart; a tab
dragged within the squeezed row, up to the pinned tabs, to the other split, and out of an overfull pinned row. The first
try found a fault: a tab dragged out of a row is drawn without a width, and giving up its slack made that negative, which
stopped the layout. An overfull pinned row had it before too. `squeezedWidths` now takes no more than a tab has.

**Not measured**: compact mode, themes without Islands (the sources draw lines between tabs there once all are cut;
Ideate doesn't), tabs narrower than 39, dragging in JetBrains Client's squeezed row. **Not checked**: touch, a device.

## 2026-12-28, 16:21 IST: no tabs, and tabs at the bottom (issue 1019)

`UISettings.editorTabPlacement` (`EDITOR_TAB_PLACEMENT` in ui.lnf.xml): 1 top (default), 2 left, 3 bottom, 4 right,
0 none.

**Measured in JetBrains Client** (Islands Dark, normal density, window 1400 × 1000):

| Placement | Case | Seen |
|---|---|---|
| None | editor | no strip and no line, the text starts at the island's top |
| None | main toolbar | the open file's button in the middle (`FilenameToolbarWidgetAction`): icon, name, chevron like the project's; 141 × 40 for `Second.java`, insets 6, 5, 4, 5, width 108 to 350 |
| None | its popup | right under the button; rows 24 high, 8 above and below, insets 16 and 8; the recently opened files without the current one |
| None | Markdown | the three buttons of the preview float over editor and preview (`LayoutActionsFloatingToolbar`): 92 × 34, 20 from the right and 25 from the top, insets 5 and 7, buttons 26 × 24 |
| None | settings page | everything from "One row, and if tabs don't fit:" to "Close button position" is off; order, opening and closing stay on |
| Bottom | strip | at the bottom, 41 high with the line on its upper edge; its buttons are 25 high and centred; the tabs look the same as at the top |
| Bottom | top of the editor | 1 px in the toolbar border's colour |

"Tab placement:" is the first row of Appearance on the page, its list 91 × 28.

**From the sources only**: the floating buttons show when the mouse moves, start to go after 1400 ms or when a key is
typed (`TextEditorWithPreview.MyMouseListener`). Without tabs a file opens in the current window
(`FileEditorManagerImpl.isFileOpenInWindow`). At the bottom row 0, the pinned tabs' row, is the lowest one
(`MultiRowLayout.getRowY`), every row has a line on its upper edge (`JBEditorTabsBorder`), and the search bar has 6 more
above it (`searchReplaceEmptyTopSpace`).

**Built: none.** `TabPlacement` in `EditorTabsOptions`; `FilenameWidget` in the main toolbar; `FloatingPreviewSwitch`.
All files stay open, with their pins. Left and right in the backend's file show as top here; Ideate doesn't write top in
their place. In a narrow toolbar the names are cut by IntelliJ's rule, then by D114's, so every button stays in the
window: at 393 wide `w`, `Sh`, `C`, at 360 hardly a letter. In a window narrower than about 342 the row is wider than
the window. The button lists files only, as IntelliJ's. Close Tab in the main menu closes the open file, on a phone too.

**Built: bottom** (16:35 IST). `EditorWindowView` puts the strip under the editor, one per split, the line above it; the
pinned tabs' row is the lowest (`EditorTabRows`), and dragging follows (`EditorTabDrag`: rows, places for a split). In
themes with an underline it is at the tab's upper edge (`JBEditorTabPainter.underlineRectangle`). On a phone held
upright: editor, breadcrumbs, tabs, tool window buttons; with the soft keyboard open the tabs are right above the key
bar. Without tabs or with tabs at the bottom the search bar has its 6 at the top (`LocalTabsAreAbove`).

**Not built**: left and right; the 1 px at the editor's top. **Not measured**: compact mode, themes without Islands, the
floating buttons while they show. **Not checked**: a device, touch.

**Checked in the running app** (19:23 IST; desktop, dark, two splits, pinned tabs' row, squeezed tabs). Bottom: the
settings page, switching files, a tab dragged to the other split and into its pinned row, the search bar, a restart.
None: the options that turn gray, the file button's tooltip, list and middle click, the button following the split in
use, the search bar, Close Tab by its shortcut, a restart. Back at the top all tabs and pins are there. **Not checked**
there: Close Tab from the menu itself (a test has it), a narrow window. At that time the button's list also had the
window's terminals and diffs, and names were cut in another way; both are out again, seen only in tests and pictures.

## 2026-12-28, 19:33 IST: several rows, measured only (issue 1019)

`UISettings.scrollTabLayoutInEditor` (`SCROLL_TAB_LAYOUT_IN_EDITOR` in ui.lnf.xml; false is "Multiple rows"), then
`WrapMultiRowLayout`, whatever `HIDE_TABS_IF_NEED` says. **Not built: the user doesn't want it**
(2026-12-28, 19:31 IST, for its look). The page keeps "One row, and if tabs don't fit:" as a label.

**Measured in JetBrains Client** (Islands Dark, normal density, window 1400 × 1000, editor 858 wide):

| Case | Seen |
|---|---|
| Breaking | the tabs keep their order and width; the one that doesn't fit starts the next row; rows aren't filled up |
| Size | every row 41 high with a line under it: the editor starts at 83 with two rows, at 165 with four |
| Buttons | the ⋮ is only in the first row, which is shorter by it; the others have the whole width |
| Selecting | no row moves, no order changes |
| Dragging to another row | the tab leaves its row, the rows break anew without it, its gap takes part in that |
| Pinned tabs' own row | they are alone in the first row with the ⋮, the others break below it |
| A name wider than the row | a row of its own, cut at the window's edge, its × out of reach |
| Such a tab as the first one | an empty row above it |

**From the sources only**: there is no limit to the rows and no scrolling, only the tab limit (30) ends it. At the bottom
the first row is the lowest and further ones go up (`MultiRowLayout.getRowY`). A tab leaves the rows after a tenth of the
height of all of them (`isDragOut`). Over the blank end of a row the place is the next row's first (`getDropIndexFor`).

**The plan was** (its deviation, D133, is withdrawn): the rows take a third of the split's height at most, the pinned
tabs' row included, at least one; beyond that they scroll, with the button for hidden tabs. The selected tab's row stays
among the visible ones when the keyboard opens, and the rows scroll when a tab is dragged near their upper or lower edge.
A name wider than the row is squeezed to it, without an empty row above.

**Not measured**: tabs at the bottom, the settings page with "Multiple rows", compact mode.

## Addendum (2026-12-29, 00:36 IST): the colour of a file's name (issue 1080)

A tab's name has the colour of the file's status in the version control: a changed file is blue, a new one red. Ideate
drew every name in the default colour.

- **Where it comes from:** the solution's `EditorTabsModel.activeTabsColorInfo`, a map from document to `TabsColorInfo`.
  Its `foregroundColor` is a colour key of the editor scheme, e.g. `FILESTATUS_MODIFIED`. The backend sends a new key
  when the status changes, so nothing is asked per tab. JetBrains Client reads the same map
  (`ThinClientEditorTabColorProvider`).
- **How it is drawn** (`EditorsSplitters.applyTabColor`, `IslandsTabPainter`): the selected tab shows the colour as it
  is, also when its window has no focus; an unselected one dims it as it dims the default colour. The list of hidden
  tabs shows it undimmed.
- A key that the scheme has no colour for (`FILESTATUS_NOT_CHANGED`) leaves the default colour.
- **Not built:** the tab's background by scope (`TabsColorInfo.scope`, File Colors), issue 1086.

Looked at in the running app, Islands Dark: a file changed by typing turns blue in its tab and in the Project tree
without a click, and back with undo; a new file is red, an added one green; a committed one is plain again after Reload
All from Disk.

## Addendum (2026-12-29, 00:56 IST): the tab's background by scope (issue 1086)

File Colors gives the files of a scope a background: out of the box yellow for files outside the project and green for
tests. The Project tree had it in Ideate, the tabs not.

- **Where it comes from:** `TabsColorInfo.scope` of the same map, a `RdProjectScope` with the scope's name, a colour's
  name (`Yellow`) and a colour. The name is looked up in the theme first (`FileColor.Yellow`), as for the tree's rows.
- **How it is drawn** (`IslandsTabPainter`, `JBDefaultTabPainter.getCustomBackground`), measured in JetBrains Client with
  a file of the JDK (yellow):

| Theme, tab | Background |
|---|---|
| Islands Dark, selected, with the focus | the usual frame and fill, inside it 3 dp from the edge the scope's colour, `291F1C` |
| Islands Light, selected, no focus | the same, the colour at 0.4: `FFFDF7` for `FFF9EB` |
| Islands Light, not selected | the whole shape at 0.4: `FFFDF7` |
| Islands Light, not selected, under the pointer | the hover colour over it: `EDEBE6` |
| Dark, selected | the whole tab above the underline: `3D3223` |
| Dark, not selected | the same darkened by the theme's `inactiveColoredFileBackground`: `2D2822` |

- In compact mode the inner fill is 2 dp from the edge (from the sources, only looked at there).
- The list of hidden tabs shows the colour behind the whole row.
- Looked at in the running app with two files of the JDK, in Islands Dark, Islands Light and Dark: the colours and edges
  are those of the table. Not looked at live: a test source (green), compact mode, the list of hidden tabs, a phone or
  tablet.

## Addendum (2026-12-29, 08:40 IST): the ⋮ after the tabs (issue 1157)

JetBrains Client has a ⋮ at the end of every editor window's tabs, "Recent Files, Tab Actions, and More"
(`EditorTabsEntryPoint`). Ideate had no such button.

- **Measured in JetBrains Client**, Islands Dark: the button is 26 × 24 with a fill of 22, about 9 dp after the tabs and
  8 dp before the edge, and always visible. It stands after the button for hidden tabs. A thin line separates it from a
  preview's switches (`TabActionGroupWrapper`). With two rows of tabs it is in the first one.
- **Rows:** Recent Files, Recent Locations, Go to File… | Close All Tabs (in a split: Close All Tabs In Group), Reopen
  Closed Tab when there is one | Unsplit, Unsplit All, Change Splitter Orientation in a split | Bookmark Open Tabs… |
  Configure Editor Tabs…. The rows for tabs and splits work on the window the button belongs to.
- **Bookmark Open Tabs…** runs in the backend, which shows its own dialog.
- **Not built:** Close Unmodified Tabs; it didn't show in JetBrains Client in this measurement.
- The button takes 39 dp from the tabs, also at a phone's width.

Looked at in the running app, 900 and 411 dp wide: the button's place in two windows, with a Markdown file's
switches, the menu in a split, Go to File… and the dialog of Bookmark Open Tabs…. Not looked at live: the other rows,
the menu without a split, a phone or tablet.
