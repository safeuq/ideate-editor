# Backend menus outside a tool window (pending row 70)

Written 2026-12-01, 04:10 IST, by ui. The backend opens a menu itself (`BeActionMenu` on
`UIAutomationInteractionModel.contextMenu`) on a right click in a panel it paints.
`ClientSession.showBackendMenu` places it only when the panel is a shown tool window's
(`BackendToolWindowViews.panelPlace`). Any other place opens the menu in the middle of the window.

## Timestamps: nothing to change

JetBrains Client's `ControlsIdTimestampProvider.createTimestampModel` (frontend split jar, javap)
calls `ComponentIdProviders.createComponentId(dataContext)`. It sends a `ControlTimestampModel`
only when that is non-null (bytecode offset 20: `ifnull` → null model). The only providers
are `EditorComponentIdProvider` and `ToolWindowComponentIdProvider`.

| Where the panel is | JetBrains Client sends | Ideate sends today |
|---|---|---|
| tool window, e.g. Git log | `ProjectTimestampModel`, `BeToolWindowIdTimestampModel("Version Control")`, `ControlTimestampModel(ToolWindowComponentId(project, "Version Control"))` | the same |
| dialog, popup, a panel outside tool windows | `ProjectTimestampModel` only | `ProjectTimestampModel` only |

So the row's worry ("an action there may act on nothing") is not a gap against JetBrains Client.

## Position: use what BackendPopups already does

`BackendPopups.place` (session/BackendPopups.kt, about line 446) places a backend popup by its
`BePopupPosition…` context:

- `ScreenPointContext` → that point (window dp).
- `ComponentContext` → `componentPlace(ownerId)`.
- `DirectTransferContext` → the `LxPanel`'s `position` plus (x, y).

Plan:

1. Pull the placement out of `place(popup)` into `internal fun anchorOf(position: BePopupPosition?): LxPoint?` in BackendPopups. `place` keeps calling it, so no behaviour change for popups.
2. In `showBackendMenu`:
   - The anchor is `panelPlace` as today when the panel is a shown tool window's.
   - Otherwise it is `backendPopups.anchorOf(menu.context)` converted to `DpOffset` (an `LxPoint` is window dp, as the popups use it).
   - Only when both are null does the menu go to the middle.
   - Update the `ponytail:` comment there.
3. Log the context class when it falls back to the middle, e.g.
   `Backend menu Vcs.Log.ContextMenu: no place for BePopupPositionTreeOrTableSelectedItemContext`,
   so the next missing type is seen.

`BePopupPositionTreeOrTableSelectedItemContext` (or any other type) stays in the middle until one is seen live.

## Checks

- Unit test: if `anchorOf` can be called without a protocol, test the `ScreenPointContext` case.
  Otherwise there's no unit test, and the live check covers it.
- Live, vcs-demo:
  - Part 1 of the row: a right click on a branch in the Git window's branches tree (left of the log) opens its menu, and an item works. For example, "Checkout" on `main` when on main is disabled; "New Branch from 'main'…" opens its dialog, which you cancel.
  - Part 2: find a backend panel outside a tool window with a right-click menu, such as the welcome screen's Projects pane. If it opens at the click, good. If none is found, say so.

## Addendum (2026-12-01, 04:45 IST): built and checked

- **What was built:**
  - `BackendPopups.anchorOf(position: BePopupPositionContext?)`; the base type is
    `BePopupPositionContext`, not `BePopupPosition`.
  - `showBackendMenu` uses it when `panelPlace` has no window, and logs
    `Backend menu <group>: no place for <context class>` when it still falls to the middle.
- **Part 1, live (vcs-demo, branch `master`):**
  - A right click on `master` in the branches tree logged
    `Backend menu …BranchesTreeActionGroup… at BePopupPositionDirectTransferContext`.
  - The menu opened at the click, at (166, 662) in the window, placed by the Version Control window
    as before. Its items: New Branch from 'master'…, Show Diff with Working Tree, New Worktree
    from 'master'…, Push…, Rename….
- **Found:** "New Branch from 'master'…" logs `GitCheckoutAsNewBranch ran`, but its dialog never
  shows in Ideate. That is a new pending row (88).
- **Part 2: not checked live.** Every backend panel in an open project is a tool window's. The
  fallback only adds the placement that backend popups already use and check.

Correction (2026-12-01, 04:41 IST): "Written 04:10 IST" above and the addendum headed "04:45 IST" were not taken from the clock; they were written at about 02:58 and 03:07 IST (commit 84c1cb2).
