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
