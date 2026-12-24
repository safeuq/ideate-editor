# View Breakpoints dialog (issue 538)

Written 2026-12-23 15:39 IST. JetBrains Client's `BreakpointsDialog` (⇧⌘F8, the Debug toolbar's View Breakpoints, the balloon's
More). The client draws it itself (`ViewBreakpointsAction` is `FrontendOnly`), so Ideate has to as well.

## 1. What it is

- Left: a tree with check boxes. Always grouped by the user's groups first, then by type, then by file if chosen (the rules'
  priorities: `XBreakpointCustomGroupingRule`, `XBreakpointGroupingByTypeRule`, `XBreakpointFileGroupingRule`). A file group
  has the file's whole path; only line breakpoints have one.
  The type groups with line breakpoints come first. In a group, default breakpoints ("Any exception") come first, then the newest.
- A row: the breakpoint's icon, `displayText`, and ` (description)` in italics. A disabled one is grey. A group's box is
  on when one of its breakpoints is; a click sets all of them.
- Toolbar: Add (a menu of the types with `isAddBreakpointButtonVisible`, numbered), Remove (off for default
  breakpoints), Group by file.
- Right: the balloon's fields without its links, "Disable until hitting the following breakpoint", and the source around
  the line. An exception has no source.
- Fields are saved when another row is selected and when the dialog closes. Enabled is sent at once.
- Double click shows the source, Enter shows it and closes. Escape and Done close; both save.
- Menu: Move to Group (`<no group>`, the groups, Create New…), Set or Unset as Default on a group, Edit Description.
- It isn't modal, and only one is open.

## 2. Data

| What | Where from |
|---|---|
| Types: title, icons, order, Add button, panels | `getBreakpointTypeList` (`XBreakpointTypeDto`), read already for `interLineTypes` |
| Every breakpoint | `XBreakpointDtoState`; `Breakpoints.fromState` drops those without `lineBreakpointInfo` today |
| `displayText`, `isDefault`, `group`, `userDescription`, `shortText`, `timestamp` | the same state, not read yet |
| Remove | `XBreakpointTypeApi.removeBreakpoint`, in use |
| Add | `addBreakpointThroughLux(projectId, typeId)`: the backend shows its own dialog |
| Group, description, default group | `setGroup`, `setUserDescription`, `setDefaultGroup`, `getDefaultGroup` |
| "Disable until" | `XDependentBreakpointManagerApi` |

## 3. Layout, measured in JetBrains Client (dp)

| Part | Size |
|---|---|
| Dialog | 929 × 613 with the 29 title; content inset 8 above and below, 12 at the sides |
| Splitter | 905 × 526, left part 30% = 269, divider 7, right 629 |
| Toolbar | 24 high, buttons 26 × 24: Add, Remove, Group by file |
| Tree | from 24 down, border 1, insets 4 / 12 / 18 / 12, rows 24, scrolls sideways |
| Details | inset 5, the fields 619 wide |
| Title | y 0, 17 high, bold, `Main.java:5, Line breakpoint` (`shortText`, `generalDescription`) |
| Enabled | row at 22, 30 high, box 25 high at its bottom |
| Suspend, All, Thread | row at 62, 34 high; x 0, 95, 149 |
| Condition | row at 101: box 25, then the field 34 high at x 28 |
| Log, "Breakpoint hit" message, Stack trace | row at 165, 29 high; x 0, 37, 230 |
| Evaluate and log | row at 199: box 25, field 34 at x 28 |
| Remove once hit | at 263, 25 high |
| Disable until | label at 293, 17 high; box at 315, 34 high, x 10; After hit row at 354, x 10, 73, 193 |
| Source | from 389 down, border 1, the line near the middle |
| Buttons | 42 high with 8 above: Help left (28), Done right (78 × 34) |
| Add menu | 280 wide, 5 rows of 24, numbers 1 to 5 |

## 4. Parts

| Part | Content | Test |
|---|---|---|
| 1 | All breakpoints in the state, the tree with groups and boxes, Remove, Group by file, the details without "Disable until" and source, the three ways in | grouping and order as a pure function; saving on a change of selection; an exception breakpoint stays out of the editor |
| 2 | Source, Add, the menu, "Disable until" | the messages sent; the types in the menu |

- `LineBreakpoint` stays for the editor. A new `ProjectBreakpoint` (`SessionState.projectBreakpoints`) holds one of any type, so
  that an exception can't reach the gutter by mistake.
- Reuse: `DialogWrapper`, `SplitPane`, `Checkbox`, `ExpressionRow` and `Breakpoints.changes` of the balloon.
- Expressions, descriptions and group names never go into the log.

## 5. Open

- A type's own fields (e.g. an exception's "Caught" and "Uncaught") are Swing panels made by the plugin in the client.
  There is no message for them in the debugger API as far as seen. Not looked at in the client: the inspector can't select a row in
  this tree.
- Not modal: Ideate's dialogs all block the window behind them, this one too (D47). #588 is for dialogs that don't.
- Left out: the Help button, and the bold label of the suspend policy that is the default.

## 6. Part 1, checked live on 2026-12-23

`BreakpointsDialog.kt`, `ProjectBreakpoints.kt`. On an own backend (263.7307.200) with a Java program:

- Ways in: ⇧⌘F8, the Debug toolbar, the balloon's More. The menu row has a test only.
- The condition `index > 1` was saved when another row was selected, and the program stopped at `index = 2`.
- The program paused, and the backend asked a question of its own, while the dialog was open: the fields kept what was edited, Done
  saved it, and the Debug window had the frames and variables.
- Group by file, the boxes, the Delete key, Escape.
- Under 640 dp of width the tree goes above the fields.
- A field whose document isn't there (an exception, a file that isn't open, a backend that waits for an answer) is a plain text field.
- "Evaluate and log" underlines `total` as "Not a statement", as the balloon does: #589.

## Addendum 2026-12-23 16:53 IST: part 2, checked live

Same backend and program as in section 6, breakpoints on lines 5 and 7.

- Add: the list shows the backend's 5 types with their numbers. "Java Method Breakpoints" brought the backend's own question above
  the dialog; the new breakpoint `Main.same` was then in the tree and selected. The client's order of the list comes from a hash map,
  so Ideate keeps the backend's order.
- The tree's menu: Move to Group with Create New… (the group `loop`), Set as Default (the group turns bold), Edit Description (shown in
  italics after the name). The log has `setGroup for 1` and `"group":"…"`, never the text.
- "Disable until", line 7 waiting for line 5 with "Leave enabled": the program stopped on line 5 at `index` 2, 3 and 4, then on
  line 7. Waiting for an exception breakpoint that is switched off, it ran past line 7 to its end. Both choices were there again
  after Done and reopening.
- Source: the text with its colours, warnings and underlines, breakpoints and line numbers, as the client's once its analysis has
  run. No run icons, sticky lines or stripe marks. The client also shows inlay hints there; Ideate's preview was not checked for them.
- At 412 dp of width the fields scroll under the tree.
- After Done the editor has the keys again.
- Section 6 names the Debug toolbar as a way in, but part 1 had not proven it. It is now: its button opens the dialog on the
  breakpoint the program is stopped at. The Run menu's row still has a test only: background test windows have no macOS menu bar.
- Open: the source shows only for a file with a tab (#596).

## Addendum 2026-12-24 16:58 IST: the list of "Disable until hitting" (issue 692)

| | JetBrains Client | Ideate before | Ideate now |
|---|---|---|---|
| Order | newest first, by the breakpoint's time stamp (`XMasterBreakpointPanel.getBreakpointItemsExceptMy`) | the backend's order | newest first |
| A breakpoint that is switched off | grey text, unless its row is selected | as the others | grey, in the closed box too |
| The user's description | after the name, in italics | not shown | shown |

Checked live with four line breakpoints and one exception breakpoint, two of them switched off: the order is line 63,
the exception, 59 (grey), 55, then both "Any exception" (grey). The description has a test only.

## Addendum 2026-12-24 20:46 IST: a window of its own on the desktop (issue 588)

| | JetBrains Client 263.7307.200 | Ideate before | Ideate now (desktop) |
|---|---|---|---|
| The editor behind it | usable (`setModal(false)`) | blocked | usable |
| Size at first | 929 × 613 | 929 × 640 at most | 929 × 613 |
| Least size | 461 × 476 | none | 461 × 476 |
| Place and size later | per project, by the dimension key (`WindowStateService`) | always the middle | per project (`WindowBoundsStore.dialog`, key `BreakpointsDialog`) |
| ⇧⌘F8 while it is open | selects the breakpoint, comes to the front (`selectInDialogShowing`) | not possible | the same |
| The project closes | it closes (`projectClosingBeforeSave`) | stayed | it closes |
| A blocking dialog opens | lies above it | lay above it | the window hides until that closes (D75) |

- Its own dialogs (Edit Description) open inside it. The main window's shortcuts work in it, for keys no field takes.
- When the connection is lost for good, the window closes. While Ideate still waits for the connection ("No connection"), it stays,
  as the editor does.
- On Android it blocks as before (D47).
- Checked live on the desktop: typing in the editor beside it, moving, Add with the backend's class chooser and Cancel, Edit
  Description, the shortcut twice, Escape, the same place after a restart of Ideate, and a backend that restarted. The project's
  closing, the size limits and the focus going back have tests only.
- Dialogs with windows of their own in general: issue 751.
