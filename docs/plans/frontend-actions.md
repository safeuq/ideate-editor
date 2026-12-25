# Actions JetBrains Client runs itself, and what Ideate has of them

State of 2026-12-24, 15:56 IST. The keymap "Mac OS X 10.5+" has 182 actions with a shortcut that a backend 263.7307.200 doesn't
register, because JetBrains Client runs them on the frontend. Ideate's code names 66 of them. These are the other 116,
so that they can be taken by use. How they were counted: search-everywhere-actions.md, addendum for issue 670.

"Part in Ideate" says whether the thing the action works on exists (a tool window, the diff viewer). Read from the
code; only ⌘E, ⌘L, ⌘F12 and F1 were pressed live.

| Group | Part in Ideate | Actions with their macOS shortcut | Note |
|---|---|---|---|
| Files and places, `#676` | yes | `RecentFiles` ⌘E, `RecentLocations` ⇧⌘E, `Switcher` ⌃Tab or ⌃⇧Tab, `SwitcherIterateItems` ⌘E, `SwitcherRecentEditedChangedToggleCheckBox` ⌘E | The popups are missing; tabs and recent files are there. |
| Documentation, `#677` | no | `QuickJavaDoc` F1 or ⌃J or mouse | The backend can send it, `startQuickDocSession`. |
| Editor tabs and splits, `#678` | yes | `NextEditorTab` ⌃⇧→, `PreviousEditorTab` ⌃⇧←, `OpenInRightSplit` ⇧Enter or mouse, `EditSourceInNewWindow` ⇧F4 | The first two switch between the views of one file (Text, Preview), not between files. Splits are there; a separate editor window isn't. |
| Tool windows, `#678` | yes | `HideActiveWindow` ⇧Esc, `HideAllWindows` ⇧⌘F12, `JumpToLastWindow` F12, `MaximizeToolWindow` ⇧⌘', `ResizeToolWindowLeft` ⌃⌥←, `ResizeToolWindowRight` ⌃⌥→, `ResizeToolWindowUp` ⌃⌥↑, `ResizeToolWindowDown` ⌃⌥↓, `RestoreDefaultLayout` ⇧F12, `FocusEditor` Esc | The buttons and sizes are there, reached by mouse or finger. |
| Tool windows, work already | yes | `ActivateProjectToolWindow` ⌘1, `ActivateBookmarksToolWindow` ⌘2, `ActivateFindToolWindow` ⌘3, `ActivateRunToolWindow` ⌘4, `ActivateDebugToolWindow` ⌘5, `ActivateProblemsViewToolWindow` ⌘6, `ActivateStructureToolWindow` ⌘7, `ActivateVersionControlToolWindow` ⌘9, `ActivateCommitToolWindow` ⌘0, `ActivateTerminalToolWindow` ⌥F12, `ActivateServicesToolWindow` ⌘8, `ActivateUnitTestsToolWindow` ⌥⌘8, `ActivateNuGetToolWindow` ⌥⌘7 | Found by the prefix `Activate…ToolWindow`; the last three only if the backend offers the window. |
| Folding, `#678` | yes | `ExpandRegionRecursively` ⌥⌘Num+ or ⌥⌘=, `CollapseRegionRecursively` ⌥⌘Num- or ⌥⌘-, `ExpandToLevel1` ⌘Num* 1 or ⌘Num* Num1, `ExpandToLevel2` ⌘Num* 2 or ⌘Num* Num2, `ExpandToLevel3` ⌘Num* 3 or ⌘Num* Num3, `ExpandToLevel4` ⌘Num* 4 or ⌘Num* Num4, `ExpandToLevel5` ⌘Num* 5 or ⌘Num* Num5, `ExpandAllToLevel1` ⌥⌘Num* 1 or ⌥⌘Num* Num1, `ExpandAllToLevel2` ⌥⌘Num* 2 or ⌥⌘Num* Num2, `ExpandAllToLevel3` ⌥⌘Num* 3 or ⌥⌘Num* Num3, `ExpandAllToLevel4` ⌥⌘Num* 4 or ⌥⌘Num* Num4, `ExpandAllToLevel5` ⌥⌘Num* 5 or ⌥⌘Num* Num5 | Expand and Collapse All work; the levels and the recursive ones are missing. |
| Editor, `#678` | yes | `EditorAddCaretPerSelectedLine` ⌥⇧G, `EditorToggleInsertState` Insert, `BraceOrQuoteOut` Tab, `EditorShowGutterIconTooltip` ⌥⇧6 T, `NextParameter` Tab, `PrevParameter` ⇧Tab, `$SelectAll` ⌘A | The editor is there, each of these isn't. |
| Zoom and looks, `#678` | no | `ZoomInIdeAction` ⌃⌥=, `ZoomOutIdeAction` ⌃⌥-, `ResetIdeScaleAction` ⌃⌥0, `EditorIncreaseFontSizeGlobal` ⌃⇧., `EditorDecreaseFontSizeGlobal` ⌃⇧,, `QuickChangeScheme` ⌃` | Neither a zoom for the whole window nor the quick theme switch. |
| Navigation, `#678` | partly | `ShowNavBar` ⌘↑ or ⌥Home, `SelectIn` ⌥F1, `ShowFilePath` ⌥⌘F12, `SwitchHeaderSource` F10 | The navigation bar is there as breadcrumbs; the Select In and path popups aren't. |
| Debugger, `#678` | yes | `ForceStepOver` ⌥⇧F8, `QuickEvaluateExpression` ⌥⌘F8 or mouse, `ToggleTemporaryLineBreakpoint` ⌥⇧⌘F8, `XDebugger.JumpToTypeSource` ⇧F4 | Debug window, evaluate and breakpoints are there. |
| Find bar and Search Everywhere | yes | `ShowSearchHistory` ⌥↓, `ToggleFindInSelection` ⌃⌥E, `SearchEverywhere.NavigateToNextGroup` PgDn or ⌘↓, `SearchEverywhere.NavigateToPrevGroup` PgUp or ⌘↑, `SearchEverywhere.CompleteCommand` Tab, `SearchEverywhere.SelectItem` Enter | The popup's own Enter works without the action; the others weren't pressed. |
| Trees and lists | yes | `ExpandTreeNode` Num+, `CollapseTreeNode` Num-, `FullyExpandTreeNode` Num*, `List-selectFirstRow` ⌥↑, `List-selectLastRow` ⌥↓, `List-selectFirstRowExtendSelection` ⌥⇧↑, `List-selectLastRowExtendSelection` ⌥⇧↓ | Ideate's trees and lists have their own keys; these weren't pressed. |
| Background tasks | yes | `StopBackgroundProcesses` ⇧⌘F2 | The list of tasks is there. |
| Diff viewer | partly | `Diff.FocusOppositePane` ⌃⇧Tab, `Diff.ApplyLeftSide` ⌃⌘→, `Diff.ApplyRightSide` ⌃⌘←, `Diff.ShowSettingsPopup` ⇧⌘D | The viewer is there; no way to apply a side and no settings popup by key. |
| App and window | partly | `Exit` ⌘Q, `MinimizeCurrentWindow` ⌘M, `ZoomCurrentWindow` ⌃⌘=, `ToggleFullScreen` ⌃⌘F, `NextWindow` ⌘`, `PreviousWindow` ⇧⌘`, `NextProjectWindow` ⌥⌘`, `PreviousProjectWindow` ⌥⇧⌘` | macOS has its own Quit, Minimize and Full Screen; each window shows one project. |
| Directory diff | no | `DirDiffMenu.SynchronizeDiff` Enter, `DirDiffMenu.SynchronizeDiff.All` ⌘Enter |  |
| Consoles for code | no | `Console.Open` ⇧⌘F10, `Console.Execute` Enter, `Console.Execute.Multiline` ⌘Enter, `Console.History.Browse` ⌥⌘E |  |
| Usage groupings and filters | no | `UsageGrouping.Module` ⌃M, `UsageGrouping.Directory` ⌃P, `UsageGrouping.UsageType` ⌃T, `UsageGrouping.FlattenModules` ⌃O, `UsageGrouping.DirectoryStructure` ⌃D, `UsageFiltering.ReadAccess` ⌃R, `UsageFiltering.WriteAccess` ⌃W, `UsageFiltering.Imports` ⌃I | Find Usages shows the backend's grouping. |
| Services | no | `ServiceView.ShowServices` ⇧⌘T, `ServiceView.GroupByContributor` ⌃T |  |
| Small helpers and tests | no | `ContextHelp` ⇧⌘F1, `ForceRefresh` ⌥⇧⌘R, `TestGestureAction` (gesture), `UiInspector` mouse, `CloseGotItTooltip` Esc, `ExpandExpandableComponent` ⇧Enter or ⌘Num+ or ⌘=, `CollapseExpandableComponent` ⇧Enter or ⌘Num- or ⌘-, `SaveAs` ⇧⌘S | Not worth a key of their own for now. |

## A shortcut without its action

`KeymapDispatcher` says "Select Next Tab in Multi-Editor File isn't in Ideate yet" in the status bar for 5 seconds, in the place where
it says that the backend gave no answer. A second press renews it. Only the actions of `MissingActions.kt` do this,
the ones a user would miss: many keys above still do their work without the action (Enter, Tab, ⌘A, Esc), and a
notice there would be wrong. An action leaves the list in the commit that brings it; `MissingActionsTest` fails when
one on the list is named elsewhere in the code. The Actions tab doesn't list these actions.

## Addendum (2026-12-24, 16:57 IST): two cases without the notice

- ⌘E said nothing: the backend's `RecentFilesFallback` has the same shortcut and is disabled for this client. The notice
  now also comes when every backend action of the key was disabled.
- While a background task ran, the status bar showed the task instead. The notice now goes first for its few seconds.

Seen live in a window 480 wide: "Recent Files isn't in Ideate yet" at the left of the status bar.

## Addendum (2026-12-24, 17:40 IST): Quick Documentation is built

F1 (and ⌃J) opens the page at the caret, also from View | Quick Documentation and Search Everywhere:
`docs/plans/quick-documentation.md`. Its tool window, the page on mouse move and the font size are issue 714.

## Addendum (2026-12-24, 19:10 IST): Recent Files and Switcher are built

⌘E and ⌃Tab open one popup, also from View | Recent Files and View | Recently Changed Files:
`docs/plans/recent-files.md`. `SwitcherIterateItems` and `SwitcherRecentEditedChangedToggleCheckBox` work in it.
`RecentLocations` stays on the list and shows the notice: issue 724.

## Addendum (2026-12-24, 19:46 IST): the tool window keys are built

`ToolWindowActions.kt` names them, `runToolWindowAction` in ClientScreen.kt runs them, each after its IntelliJ class:

| Action | What it does | Off when |
|---|---|---|
| `HideActiveWindow` | hides the window with the focus, or the last one used, also from the editor | that window is hidden |
| `HideAllWindows` | hides all; pressed again with none open, the same ones come back with their places and sizes | nothing was hidden |
| `JumpToLastWindow` | opens or focuses the last one used | the terminal has the focus: F12 goes to the shell |
| `MaximizeToolWindow` | full size and back | no tool window has the focus |
| `ResizeToolWindow…` | one step of Resize ▸ Stretch to …; Left and Right for side windows, Up and Down for bottom ones | no tool window has the focus |
| `FocusEditor` Esc | gives the editor the focus when no view took the key | the editor has it |

The Resize menu now shows these shortcuts. The first three are in Search Everywhere. A window that its key opened, such as
⌘1 for a hidden Project, didn't take the focus; it does now.

Different from IntelliJ: what `HideAllWindows` hid is forgotten when the project closes (IntelliJ keeps it in the workspace
file), and the resize keys don't fall back to the last used window when nothing has the focus. `RestoreDefaultLayout` ⇧F12
stays on the list: it needs named layouts, which have their own issue.

## Addendum (2026-12-24, 19:59 IST): folding levels and a caret per selected line are built

`performEditorAction` in EditorView.kt runs them; the rules are in Folding.kt and CaretActions.kt:

| Action | What it does | After |
|---|---|---|
| `ExpandRegionRecursively`, `CollapseRegionRecursively` | the region that starts on the caret's line, or the innermost one around the caret that isn't that way yet, with all inside | `BaseFoldingHandler.getFoldRegionsForCaret` |
| `ExpandToLevel1` to `5` | in the caret's region: levels above open, the level itself closes, deeper ones stay | `BaseExpandToLevelAction` |
| `ExpandAllToLevel1` to `5` | the same for the whole file, the outermost regions are level 0 | `BaseExpandToLevelAction` |
| `EditorAddCaretPerSelectedLine` | a caret at the end of each selected line, the selection goes; over 1000 carets: the message, nothing changes | `AddCaretPerSelectedLineAction` |

The keys for the levels start with the number pad's `*`, as in IntelliJ, so a keyboard without a number pad needs other
keys in Settings | Keymap. Find Action doesn't list the editor's own actions yet: issue 735. `EditorToggleInsertState`
stays on the list: typing, Enter, the completion list and the caret's shape all change with it, issue 736.

## Addendum (2026-12-24, 20:04 IST): the font size of all editors, and what splits and tabs need

`EditorIncreaseFontSizeGlobal` and `EditorDecreaseFontSizeGlobal` change the size by 1 between 8 and 40, after
`ChangeEditorFontSizeAction`. All open editors follow at once: files, consoles, diffs and the fields of the debugger. The
size is kept in Ideate's own file, not in `editor-font.xml` (deviation D24). A terminal without a font of its own follows
at the next start, as in IntelliJ. In a console that has its own font (`console-font.xml`), the keys change the other
editors and not the console itself; IntelliJ also changes that one console until it closes.

Correction to "Splits are there" above: only the terminal has splits. These stay on the list, each with its issue:

| Action | Needs | Issue |
|---|---|---|
| `OpenInRightSplit` | a second editor area | 737 |
| `EditSourceInNewWindow` | a second window with editors for one project | 738 |
| `NextEditorTab`, `PreviousEditorTab` | files with several views, such as Text and Preview | 739 |

## Addendum (2026-12-24, 20:16 IST): Force Step Over and Temporary Line Breakpoint

| Action | What it does | After |
|---|---|---|
| `ForceStepOver` | steps over the line and doesn't stop at breakpoints in the methods it calls; needs a paused program | `XDebugSession.stepOver(ignoreBreakpoints = true)` |
| `ToggleTemporaryLineBreakpoint` | on each line with a caret: sets a breakpoint that goes away once it was hit, or removes the one there | `XToggleLineBreakpointActionHandler(true)` |

An Alt-click on a line number now sets a temporary breakpoint too; it set a lasting one. `QuickEvaluateExpression` stays on
the list: Ideate has no tip with a value in the editor yet, issue 743.

## Addendum (2026-12-24, 20:33 IST): Quick Switch Scheme, File Path and the navigation bar

`QuickChangeScheme` opens the numbered list "Switch" in the middle of the window, then the list behind the chosen row
(`QuickChangeSchemesAction`, `QuickSwitchSchemeAction`; QuickSwitchScheme.kt):

| Row | What it does | After |
|---|---|---|
| Theme | the themes of Settings; the selected one shows after half a second, Escape takes it back; grey while the theme follows the system's | `QuickChangeLookAndFeel` |
| Keymap | the keymaps of Settings with an arrow at the current one, and "Configure Keymap…" | `QuickChangeKeymapAction` |

Left out of IntelliJ's list: Editor Color Scheme, Code Style Scheme, View Mode, Layout and Zoom, which Ideate can't switch
yet, and the rows "Get More Themes…" and "Install Keymap…", because Ideate has no plugins.

Places in JetBrains Client 263.7307.200, from the popup's left edge:

| Popup | Number's right edge | Text |
|---|---|---|
| without icons (Switch, Theme) | 32 | 40 |
| with icons (Keymap, Select In) | 52 | 60 |

The client draws these lists itself (`PopupListElementRenderer`). Lists that come from the backend, such as Live
Templates, keep the places measured for them earlier (text at 50 without icons).

`ShowFilePath` leaves the list of missing actions without a replacement: IntelliJ switches it off in remote development
on both sides (`ActionRemoteBehaviorSpecification.Disabled`), so JetBrains Client doesn't have it either. The key does
nothing. `ShowNavBar` stays on the list: the breadcrumbs have no keyboard control yet, issue 746.

## Addendum (2026-12-24, 20:58 IST): Select In

`SelectIn` (⌥F1) opens the numbered list "Select In" at the caret; with the caret out of view it opens a third in from the
left, halfway down (`SelectInAction`, `PopupFactoryImpl.guessBestPopupLocation`; SelectIn.kt). Without a text file in the
editor the key does nothing.

| Row | What it does | After |
|---|---|---|
| Project View | selects the file in the view that shows (Project, Packages, a scope); a view without a row for it gives way to Project | `ProjectViewSelectInGroupTarget`, `ThinClientProjectViewSelectInTargetOnBeControl` |
| File Structure | opens the Structure window and gives it the focus | `StructureViewSelectInTarget` |

File Structure selects no row. JetBrains Client 263.7307.200 selects none either: the backend draws that window, and with
the caret in a method of a nested class the tree stayed as it was.

Left out of JetBrains Client's list of seven: Agent Sessions, Reveal in Finder and Terminal, which were grey there for a
Java file; Navigation Bar, issue 746; Web Browser; and the list of views behind Project View's three dots, because the
Project window's own header has that choice. The list opens for the file in the editor only; IntelliJ also takes the file
selected in the Project window when the focus is there.

Seen live: with the scope Tests chosen, which has no row for the file, the backend shows the scope Project Files, selects
the file there and answers "found", but the header still says Tests. The protocol can't tell the client the new scope
(`RdProjectViewBePane.setSubId` only goes to the backend), and JetBrains Client's `ThinClientProjectViewPaneOnBeControl`
reads nothing else, so its header should stay behind too; not checked there.

## Addendum (2026-12-24, 22:24 IST): Reset Font Size in All Editors, and the menu rows (issue 758)

`EditorResetFontSizeGlobal` (no key in IntelliJ's keymaps) removes the size kept for all editors: the line `FONT_SIZE_2D=17.0` in
`ui-choices.properties` goes away, and the size in the JetBrains folder's `editor-font.xml` applies again, or IntelliJ's
default of 13. It doesn't keep the number 13. The row is in the View menu and in Find Action, so it works by touch, too.

Find Action lists the editor's own actions now (issue 735), and the main menu runs them: see the addendum of main-menu.md
with the same date.

## Addendum (2026-12-24, 22:12 IST): Quick Evaluate Expression

`QuickEvaluateExpression` shows the value at the caret while a program is paused, and is off the list. See the addendum of
the same day in [debug-tool-window.md](debug-tool-window.md).

## Addendum (2026-12-25, 00:53 IST): Zoom IDE (issue 740)

`ZoomInIdeAction`, `ZoomOutIdeAction`, `ResetIdeScaleAction` and `SwitchIdeScaleAction` work and are off the list. The Quick
Switch list has the row Zoom now. See [zoom-ide.md](zoom-ide.md).

## Addendum (2026-12-25, 01:17 IST): Jump to Navigation Bar (issue 746)

`ShowNavBar` works and is off the list; Navigate | Jump to Navigation Bar runs it. See the addendum of the same day in
[status-bar.md](../status-bar.md).

## Addendum (2026-12-25, 01:52 IST): `RestoreDefaultLayout` is built

⇧F12 restores the current named layout (issue 731); see the last addendum of
[tool-window-layout.md](tool-window-layout.md).

## Addendum (2026-12-25, 02:07 IST): Toggle Insert/Overwrite (issue 736)

`EditorToggleInsertState` (Insert) works and is off the list. The mode belongs to one editor, as `EditorEx.isInsertMode`: the
same file in the other half of a split keeps its own, and a file opened again starts with insert mode. What it does, with
"abcd" and the caret before the "b":

| Key | Result | IntelliJ |
|---|---|---|
| x | "axcd"; at the end of a line the letter is added and the line break stays | `EditorModificationUtilEx.insertStringAtCaret` |
| x with "bc" selected | "ax": the selection goes, and the character after it too | the same |
| Enter | the caret goes to the next line's start; behind the last line there is a new one | `EnterAction.insertNewLineAtCaret` |
| Backspace, Delete, Tab, paste | as in insert mode | `BackspaceAction`, `TabAction`, `EditorCopyPasteHelperImpl` |

An emoji of one code point or a tab is one character. The caret has the other shape while the mode is on: a block, or a bar
if "Use block caret" is set (`EditorUtil.isBlockLikeCaret`). How the changes are sent: deviation D87.

Not copied: with text after the caret in a line comment, `EnterInLineCommentHandler` puts a second `//` before that text
although the caret then only moves to the next line.

**Android.** The soft keyboard has no Insert key, so the mode comes only from a hardware keyboard or from Find Action, which
also turns it off again. A letter the keyboard sends alone follows the mode. Text it sends at once is pasted and so
inserted: a swiped word, a suggestion or a clip (`KeyboardText`). When it corrects a word, Backspace deletes the end of
the word first; what the letters had replaced doesn't come back.

## Addendum (2026-12-25, 02:58 IST): the editor's own actions in Find Action (issue 735)

Find Action lists what the backend registers and what Ideate adds. Missing were actions `EditorView` runs that are in no
menu. They are in `EDITOR_CLIENT_ACTIONS` (`ActionSearch.kt`) now:

- Page Down and Page Up, Move Caret to Page Bottom and Top, each with and without selection
- Scroll Down and Scroll Up
- Next and Previous Word in Different "CamelHumps" Mode, with selection

They have no location at the right: `GroupMapping` doesn't look at the `EditorActions` group. They are enabled while a text
editor is in front.

The levels 1 to 5 of Expand to Level and Expand All to Level are rows of `MainMenuClientItems`, because IntelliJ has them
in Code | Folding. Find Action takes them from there and shows them as IntelliJ does: the name is the number, the
submenu is at the right. "expand all to level" finds the group first and the five levels below it.

Tried on macOS: "expand all to level", Down and Enter folds as level 1; "page down" and Enter moves the caret a page down.
Not opened: the Folding submenu in the app. A test covers that its two level submenus are filled.

## Addendum (2026-12-25): Recent Locations is built

⇧⌘E opens it, also from View | Recent Locations: `docs/plans/recent-files.md`.

## Addendum (2026-12-25, 04:18 IST): Stretch and Maximize are in Find Action

Measured in JetBrains Client 263.7307.200, Find Action opened with the focus in different places:

| Opened from | Rows |
|---|---|
| Project (left) | Stretch to Left ⌃⌥←, Stretch to Right ⌃⌥→, Maximize Tool Window ⇧⌘' |
| a window at the bottom | Stretch to Top ⌃⌥↑, Stretch to Bottom ⌃⌥↓, Maximize Tool Window |
| the editor | none of them |

Ideate does the same: `resizeActions` (`ToolWindowActions.kt`) says which ones work on the window with the focus, and
ClientScreen hands them to the session. The window keeps its focus while Search Everywhere is open. On a phone held upright
there are none: one window fills the screen.

While a window is maximized the row reads "Restore Tool Window Size", and "maximize" still finds it: like
`GotoActionModel.actionMatches`, the search now looks at an action's fixed name as well as at its text of the moment.

Different from JetBrains Client: the grey location at the right is the nearest group only ("Resize"), not the whole path
("Window | Active Tool Window | Resize"), as for all of Ideate's own actions.

With Include disabled actions ticked, also when a search ticks it by itself, the rows that don't work are there, greyed out.
JetBrains Client should do the same (`ActionWrapper.isAvailable` greys out what isn't enabled and visible); this was read in
its source, not measured.

`NextEditorTab` and `PreviousEditorTab` stay on the list of missing actions: they switch between the editors of one file
(Text and Preview), and Ideate shows only one of them.

## Addendum (2026-12-25, 05:40 IST): `OpenInRightSplit` is built (737)

⇧Enter and Alt+double click work in Project, Find in Files, Recent Files and Search Everywhere, so the
action is no longer in `MissingActions`. Details in [editor-splits.md](editor-splits.md); what is left
is #828.
