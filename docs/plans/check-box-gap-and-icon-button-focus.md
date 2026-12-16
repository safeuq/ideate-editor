# Check box label gap (449) and IconButton focus and press (456)

Both are shared components, so they were measured first and every screen that uses them was checked.
Measured on 2026-12-16 with intellij-inspector in a scratch JetBrains Client 263.7307.200, Islands Dark,
**default (normal) density**. The scratch config has no density setting saved, and the 25 high check
boxes and 34 high text fields are normal-density sizes.

## 449: check box label gap

| Item | JetBrains Client | Ideate before | Ideate now |
|---|---|---|---|
| Plain `JBCheckBox` with text (Settings, Appearance, "Smooth scrolling") | 131 × 25; box ink x 4–20, y 4–20; label ink from 28.5 | 24 icon (box 4–20), gap 4, label at 28 | same (unchanged) |
| Breakpoint balloon's Enabled / Suspend | a text-less `JBCheckBox` 28 × 24 (box ink 4–20) in a `BeControlsAccessibleJPanel`, the label a separate `BorderLayoutPanel` at x 33 (ink 34) | label at 28 | label at 33 (`labelGap` 9) |

- The 5 px in the issue is not in the shared row. It comes from the balloon's own layout, where the label is a separate component. So `ToggleRow` keeps the 4 gap, and `CheckboxRow` takes a `labelGap`, which the balloon sets to 9 for Enabled and Suspend.
- Other users of `CheckboxRow` and `RadioButtonRow` (SshPage, SearchEverywherePopup, the balloon's logging rows) keep the plain 4 gap. The balloon's logging rows and Condition check box were not shown in the client, so they are not measured.
- Test: `BreakpointEditorTest.enabledAndSuspendLabelsStart33FromTheirCheckBoxes` (it read 28 before the fix).

## 456: IconButton focus and press

| State | JetBrains Client | Ideate before | Ideate now |
|---|---|---|---|
| Toolbar button, focused | `ActionButton.getPopState`: focus owner is SELECTED, which `ActionButtonLook.getStateBackground` fills with `ActionButton.hoverBackground`; no ring | 2 dp `Component.focusColor` border | hover fill, no ring |
| Toolbar button, pressed | `ActionButton.pressedBackground` | same | same |
| Text field extension button (`TextFieldWithPopupHandlerUI.IconButton`, Settings, Terminal, "Start directory"; issue 456 table) focused | 1 px `Component.focusColor` #3871E1 rounded rect inside the 20 × 20 button | 2 dp border | 1 dp ring (`inField = true`) |
| Extension button, pressed | no fill, only the hover fill | `ActionButton.pressedBackground` | hover fill only |

- Users of `focusable = true`: the join link's eye (`JoinLinkField`, now `inField`), FolderChooser's Home, Refresh and Show hidden, and the connect page's row buttons (`RowIconButton`). The last two are toolbar style.
- Tests: `IconButtonFocusTest` (3 tests, all failed before the fix).
- Live check (10:39 IST), Ideate desktop with no backend, an empty data folder, and a field left empty: TAB into the join link eye shows a thin 1 px blue ring. TAB from Recent Projects' search onto "+" shows the hover fill and no ring. Only TAB was pressed on that page (it lists running backends), never Enter or Space.

## Density of today's other tables

The tables written today for 321 (gutter-icons.md: balloon, hover ghost), 302 (join-link-mask.md: the extension button) and 443 (editor-floating-toolbar.md: the Maven box) used the same scratch config, so they are at the default (normal) density too.
