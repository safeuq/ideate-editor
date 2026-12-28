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
