# The backend's own tool windows in Ideate (pending row 47)

Started 2026-12-01 08:02 IST. Row 47 (user request): "Every Lux-based tool window that is easy to add: list them, then add the easy ones."

Checked live on be33 (IntelliJ IDEA 263.7307.200, the `demo` project). Each window was opened from Ideate's stripe or its ⋯ menu. A temporary log line in `BackendToolWindows.bind` printed what each `BeIdeaToolWindow` sends; it was removed afterwards.

## 1. What the backend registers, and what Ideate shows

| id | available | Shown in Ideate | Content draws | Header actions the backend sends |
|---|---|---|---|---|
| Bookmarks | true | ⋯ menu | yes (tree, "demo") | `titleActions` 1, `additionalGearActions` 8 |
| Build | true | Ideate's own Build/Run | yes (row 9 of tool-windows.md) | none |
| Commit | true | stripe | Ideate's own Commit window | `additionalGearActions` 4 |
| Coverage | true | ⋯ menu | blank (no coverage data; see 2) | none |
| Database | true | right stripe | yes (Create Data Source list, its own toolbar) | `headerToolbar` (sent after the window opens) |
| Database.Output | true | ⋯ menu ("Database Output") | blank (no consoles yet) | none |
| Endpoints | true | ⋯ menu | yes (filters, HTTP Client tabs) | none |
| Learn | true | ⋯ menu | yes (lesson list) | none |
| Problems View | true | Ideate's own Problems | yes | none |
| Profiler | true | ⋯ menu | yes (process table, "No recent snapshots") | `additionalGearActions` 3 |
| Structure | true | stripe | Ideate's own Structure | none |
| Version Control | true | stripe | yes | none |
| Database Changes | was in ⋯, then false | not listed any more | not opened | none |
| AIAssistant, Backup and Sync History, File Transfer, Gradle, Merge Requests, Pull Requests, TypeScript | false | not listed (as JetBrains Client) | – | none |

So no available window is missing: every one has a button or a ⋯ entry, and its Lux content draws. What Ideate leaves out is each window's **header actions**. None of `headerToolbar`, `headerToolbarWest`, `titleActions` or `additionalGearActions` is read anywhere in Ideate (only a comment in ClientScreen.kt mentions `headerToolbar`).

## 2. Blank windows

- **Coverage** with no data: IntelliJ shows the tool window's own empty text, an "Import coverage report…" link (`CoverageToolWindowFactory`, `toolWindowEx.emptyText`). `BeToolWindow` has no empty text: its fields are title, content, canCloseContents, position, sideTool, orientation, projectId, icon and state. `BeEmptyText` exists only for controls. So the backend can't send it, and JetBrains Client most likely shows the same blank window (not checked against it). Not easy; left.
- **Database Output** stays empty until a query console has run, in IntelliJ too.

## 3. The header actions (the easy part)

Each action is a `BeBackendIdeAction` (a `BeIdeAction`, so a `BeControl`), with:
- `presentation: ActionRegistrationModel`: the same action models `session/ActionMenus.kt` already turns into `MenuItem`s for the main menu and the Gradle toolbar;
- `forceShowText`;
- `customTooltip`.

Where IntelliJ draws them:

| Field | Place in the tool window header | Seen on be33 |
|---|---|---|
| `additionalGearActions` | the ⋮ (Options) menu, above the standard items | Bookmarks 8, Commit 4, Profiler 3 |
| `titleActions` | icon buttons right after the title | Bookmarks 1 |
| `headerToolbar` | icon buttons at the header's right, before ⋮ and — | Database |
| `headerToolbarWest` | icon buttons left of the tabs | none |

Plan, one push each:
1. **Gear actions:** read `additionalGearActions` into `BackendToolWindow` as `MenuEntry`s, built through ActionMenus' existing builder. Show them first in the header's ⋮ menu for backend windows. Run them as ActionMenus runs a toolbar action, with the window's content `dataId` as context (as the Gradle toolbar does). Check: Bookmarks' and Profiler's ⋮ list the items, and one harmless item runs.
2. **Title actions and the header toolbar:** the same entries as icon buttons, after the title (`titleActions`) and at the header's right (`headerToolbar`). Check: Bookmarks' title button and Database's header buttons.

Open question for step 1: how JetBrains Client runs a `BeBackendIdeAction` (`BackendIdeActionViewControlKt` in intellij.rd.ui.jar). That is read before coding, and the answer goes here as an addendum.

## Addendum 2026-12-01 08:11 IST: step 1 built, the gear actions in the header's ⋮ menu

How JetBrains Client does it (intellij.rd.ui.jar, `BackendIdeActionViewControlKt.toAnAction`): it turns `BeBackendIdeAction.presentation` into an `AnAction` with `ActionsKt.fromModel`, the same proxy for a backend action that its menus use. If that fails, it shows an "action unavailable" stand-in. So nothing new on the wire; the actions run as any backend action does.

Ideate:
- `BackendToolWindowViews` keeps each window's `additionalGearActions` (their `presentation`s). While the window shows, it asks for their state through `loadGear`, and the result goes into `BackendToolWindowView.gear`. It asks again when the gear list changes, when the tab's view data is found, and 0.5 s after an item ran (as the toolbar does).
- `ActionMenus.listed(actions, place, timestamps)` gets their presentations (`updateAll`), then builds the menu through `expand` with a stand-in answer (group `ideate.listedActions`). Toggles, separators, submenus and running come from the existing menu code.
- Place: `ToolwindowPopup` (`ActionPlaces.TOOLWINDOW_POPUP`).
- Context: the project, `BeToolWindowIdTimestampModel(window id)`, and the content's `dataId`. That `dataId` comes from the Lux panel's `BeneluxView` when there is one, else from the outermost control of the shown tab that has a `dataId`.
- `ToolWindowPanel(options = …)`: a ⋮ button (`expui/general/moreVertical.svg`) between the header's buttons and Hide. It opens the items as a drop-down menu.

Why the content's `dataId` is needed:

| Context sent | Bookmarks' items shown |
|---|---|
| project + window id | 2 ("Ask Before Rewriting Mnemonic", "Ask Before Deleting Multiple Bookmarks"); the other 6 came back with flags `0x888` (not visible) |
| + the tree's `dataId` | 5: Group Line Bookmarks by File ✓, Ask Before Rewriting Mnemonic ✓, Ask Before Deleting Multiple Bookmarks ✓, a separator, Enable Preview Tab, Navigate with Single Click. "Always Select Opened Element" stays hidden; that is the backend's own answer |

Checked live on be33:
- The ⋮ shows on Commit, Bookmarks and Profiler, the three windows that send gear actions.
- Bookmarks' menu is as listed above.
- "Navigate with Single Click" ran ("BookmarksView.AutoscrollToSource ran"), and the menu then showed it checked. A second click turned it off again, so the setting was left as it was.

Left out: IntelliJ's own items in that menu (View Mode, Move To, Resize, Remove from Sidebar), and the ⋮ for windows without gear actions. Next is step 2: the title actions and the header toolbar.

## Addendum 2026-12-01 09:05 IST: step 2 built, the title buttons and the header toolbar

The three lists now go through one path. `HeaderActions` (GEAR, TITLE, TOOLBAR) names the list and IntelliJ's place for it:

| Kind | Field | Place | Where Ideate draws it |
|---|---|---|---|
| GEAR | `additionalGearActions` | `ToolwindowPopup` | the ⋮ menu (step 1) |
| TITLE | `titleActions` | `ToolwindowTitle` | icon buttons right after the title |
| TOOLBAR | `headerToolbar` | `ToolwindowTitle` | icon buttons before ⋮ and Hide |

`BackendToolWindowViews.refreshHeader` asks for every list a window has, with the same context as step 1 (project, window id, the view's `dataId`). `BackendToolWindowView.header` holds the built entries by kind. `ToolWindowPanel`'s new `titleButtons` and `toolbarButtons` draw them with `HeaderEntryButtons`:
- an item with an icon is a button; it is faded when disabled, and on the pressed fill when it is a toggle that is on;
- a group with an icon opens its items below it;
- items without an icon, and separators, are left out.

Checked live on be33:
- Bookmarks' title shows its two buttons (a new list, and edit).
- Database's header shows its locate button. A click on it logged "Running DatabaseView.ScrollFromEditor" and then "DatabaseView.ScrollFromEditor ran", and the header was asked for again afterwards.

Row 47 is done as planned. Left: IntelliJ's own ⋮ items (View Mode, Move To, Resize, Remove from Sidebar), and Coverage's empty text, which is not in the protocol.

## Addendum 2026-12-01 09:50 IST: row 47 leftovers, step 1: Move To (runtime took the leftovers from ui)

- IntelliJ's ⋮ menu (`ToolWindowImpl.GearActionGroup`): the window's own gear actions, a separator, then for every
  window Speed Search, Close All, the toolbar toggles, View Mode ▸, Move To ▸, Resize ▸, a separator, Remove from
  Sidebar. Ideate now adds Move To after the window's own actions (with a separator when there are any), so every
  tool window has the ⋮, also one without gear actions.
- Move To (`ToolWindowMoveAction.Group`, New UI without top places): Left Top, Left Bottom, Bottom Left,
  Bottom Right, Right Bottom, Right Top, each with its `expui/actions/moveTo….svg` icon; the window's own place is
  greyed out (`update` disables an applied anchor). `moveToMenu` in ToolWindows.kt.
- A choice (`ClientScreen.moveWindow`): the window's place goes into the screen's layout (`buttonsLayout.places`), so
  its button moves to that bar; an open window opens at its new place in place of the window open there (IntelliJ
  shows one window per place).
- Saved as JetBrains Client stores `setSideToolAndAnchor`: `JetBrainsWorkspace.saveLayout` now writes `anchor` and
  `side_tool` also for a window the file already lists (before, only for a window it added). Test
  `SavedLayoutTest.aMovedWindowIsSavedAtItsNewPlace`.
- Live on be33: Bookmarks ⋮ ▸ Move To ▸ Right Bottom: its button went to the right bar, the window opened at the
  right bottom in place of Coverage, and the file got `anchor="right" side_tool="true"`. Moved back with Left
  Bottom: `anchor` removed, `side_tool="true"` kept.
- Left out: a closed window the file doesn't list keeps its move only until the app restarts (the writer adds only
  open or sized windows, as before). Next: Resize, then View Mode.
