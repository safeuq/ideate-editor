# Group Tabs in the tool window ⋮ menu (#482)

Plan written 2026-12-16, 17:52 IST. Not built yet.

## What IntelliJ does

| Piece | IntelliJ 263.7307.200 source | Value |
|---|---|---|
| Menu item | `ToolWindowImpl.ToggleContentUiTypeAction` (inner class, `ToolWindowImpl.kt:932`), template from action id `ToggleContentUiTypeMode` | text `Group Tabs` (`ActionsBundle`), a check item |
| When it shows | `update`: `hadSeveralContents = hadSeveralContents \|\| contentCount > 1`; visible only once that is true. It stays visible after the window drops back to one tab | Structure (one content) never shows it; Run with `Main` and `Slow` does |
| Checked | `windowInfo.contentUiType === COMBO` | default `TABBED` |
| Toggle | `toolWindowManager.setContentUiType(id, COMBO or TABBED)` | client side only: JetBrains Client has its own `ToolWindowImpl` per window, so nothing goes to the backend |
| Saved | `WindowInfoImpl.contentUiType`, attribute `content_ui` on `window_info` in the workspace layout | written only when not `TABBED`: `content_ui="combo"` |
| Place in the gear menu | `GearActionGroup.getChildren`: window's own actions → separator → Speed Search → separator → Close All → the toggle-toolbar group (`Show Toolbar`, then `Group Tabs`, unless the window is `Preview`) → View Mode → Move To → Resize → separator → Remove from Sidebar | |

## How COMBO looks (header)

`ComboContentLayout.layout`: the title label, then one `ContentComboLabel` holding the selected tab's name and the `General.LinkDropTriangle` icon after it (new UI), then the tab toolbar. A press on the label calls `ToolWindowContentUi.toggleContentPopup`, a list popup of every tab's name; picking one selects it.

| Size | Source | Value (new UI) |
|---|---|---|
| Label left inset | `JBUI.CurrentTheme.ToolWindow.headerTabLeftRightInsets().left` | 12 |
| Label right inset | `ContentLabel.ICONS_GAP` | 3 |
| Icon | `AllIcons.General.LinkDropTriangle` | 16×16, after the text with the label's icon-text gap |
| Gap after the title when both show | `ComboContentLayout.layout` | 3 |

Still to measure in JetBrains Client before building (the inspector could not open a two-tab window in the 17:46 run: `open_file` needs the backend plugin and tree-row clicks do not match `ThinClientProjectViewTree` rows): Run with two runs, Group Tabs on, `component_tree under "Run Tool Window"` for the `ContentComboLabel` bounds, text baseline and icon gap, and the popup's row height and width.

## Ideate today

- The ⋮ menu is built in `ClientScreen.kt` (`options =` at about line 904): backend gear actions (`HeaderActions.GEAR`) + separator, `viewModeMenu`, `moveToMenu`, `resizeMenu`. No Group Tabs.
- Tabs come from `BackendToolWindowView.tabs` / `selectedTab` (`session/BackendToolWindowViews.kt`) and draw as `BackendHeaderTabs` (`ui/HeaderTabs.kt:180`), one `HeaderTab` each.
- The layout is read and written in `session/JetBrainsWorkspace.kt` (`SavedLayout`, `window_info` at lines 286 and 384), same place as `show_stripe_button`.

## Build steps (next time)

1. Test first (`ToolWindowButtonsTest` or a new `GroupTabsTest`, `Bug:` link to #482):
   - the ⋮ entries of a window that has had two tabs contain `Group Tabs`; a window that only ever had one does not;
   - after the toggle, the header shows one combo entry with the selected tab's name, not two tabs;
   - `SavedLayout` round-trips `content_ui="combo"` for that window and writes nothing for `TABBED`.
2. `SavedLayout`: add `combo: Set<String> = emptySet()` (window ids with `content_ui="combo"`); read and write it in `JetBrainsWorkspace.kt` beside `show_stripe_button`.
3. `BackendToolWindowViews`: keep `hadSeveralTabs` per window id (set once `tabs.size > 1`, never cleared), as `hadSeveralContents`.
4. `ClientScreen.kt` options: after the backend gear actions, add a check entry `IdeateBundle.message("toolwindow.group.tabs")` (`Group Tabs`) when `hadSeveralTabs`, checked when the id is in `combo`; toggling updates `buttonsLayout` like `moveWindow` does. Bundle key in `IdeateBundle.properties`, with a literal call for `IdeateBundleTest`.
5. `HeaderTabs.kt`: `BackendHeaderTabs(..., grouped: Boolean)`; when grouped and there are 2 or more tabs, draw one `ComboHeaderTab` (selected name + `expui/general/linkDropTriangle.svg`, insets 12 / 3) that opens `DropDownMenu` with every tab name (the existing menu path, as the views chevron does) and calls `onSelect(index)`.
6. `headerLineShown`: IntelliJ's `tabCount > 1` rule is about TABBED headers; check in JetBrains Client whether the line stays under a COMBO header before changing it.
7. Live Before/After with the Run window (two runs), suites, push.

No deviation expected. KDoc names `ToolWindowImpl.ToggleContentUiTypeAction` and `ComboContentLayout` / `ContentComboLabel`.

## Addendum (2026-12-23 08:45 IST): built

Measured in JetBrains Client 263.7307.200 (Problems, Group Tabs on), and Ideate in the desktop app:

| | JetBrains Client | Ideate |
|---|---|---|
| Label | x 88 in the header, 41 high; Inter 13 bold; left inset 12, 3 before the 16 dp icon | the same (`ComboHeaderTab`) |
| Icon | `LinkDropTriangle`, which `PlatformIconMappings.json` maps to `expui/general/chevronDown.svg` | that file |
| List | under the label, at least as wide; rows 24, 8 above and below; the selected tab highlighted | the same (`TerminalTabList`, now for every window) |
| One tab only | the name, no icon, no list (`isToDrawCombo`) | the same |
| Header line | tabs count only while `TABBED` (`ToolWindowHeader.paintComponent`) | the same, so also under Structure's and Project's tabs |

- Each cell of a split Terminal window has its own drop-down.
- Every window's tabs are one `HeaderTabList` in `ClientScreen.kt`; `HeaderTabs` draws them as tabs or as the drop-down.
  Terminal keeps its + and ▾ after it, and its right-click menu is the selected tab's.
- Project's views are such tabs too. Its drop-down was there already (the title with the chevron, still a menu with
  icons); with Group Tabs off, the views are tabs and there is no title (`HIDE_ID_LABEL`);
  the first label is then at x 4, as measured for a split Terminal's other cells (terminal-parity.md).
- `SavedLayout.grouped`, e.g. `{"Project": false, "Terminal": true}`, is `content_ui="combo"` or no attribute in the
  file. Without an entry: Project and Notifications are grouped, as in `addPlatformDefaultsV2`.
- An entry with `order="-1"` and no `content_ui` counts as no entry. Ideate wrote those before issue 505, and Project
  would open as a row of tabs. The cost: on such a file, switching Project's Group Tabs off is forgotten at the next
  start, until JetBrains Client has saved the file.

Checked in the desktop app: Problems grouped and a tab picked from the list; Project as tabs; Terminal with two tabs
grouped, picked and right-clicked; the attributes in the file; Project and Terminal after a restart;
a grouped Terminal split right (the left cell has the drop-down, the right one with a single tab only its name).
Tabs that do not fit scroll sideways, as Run's already did: at the default width "Project Files" loses about 2 dp at the
hidden buttons' edge. How JetBrains Client shows Project's tabs at that width was not measured. Not checked by hand:
Run, Structure and Android.
Tests: `GroupedHeaderTabsTest`, `ToolWindowButtonsTest.aWindowWithTabsCanGroupThem`,
`JetBrainsWorkspaceTest.groupTabsIsSavedAsContentUi`.

## Addendum (2026-12-23 IST, issue 512): switched off on an old file

On an entry with `order="-1"`, Group Tabs switched off is written as `content_ui="tabs"`, so the limit named above is
gone. `tabs` is `ToolWindowContentUiType.TABBED`'s name: IntelliJ reads it and, as it is the default, leaves it out when
it saves the file. Entries with a real order lose the attribute as before.
Test: `JetBrainsWorkspaceTest.groupTabsStaysOffOnAnOldLayoutFile`.

## Addendum (2026-12-25, 03:11 IST): the menu of a tab (issue 787)

A right click on a tab opens a menu (`ToolWindowContentUi.showContextMenu`, `initContentActionGroup`). Measured in JetBrains
Client 263.7307.200, a dash is a separator:

| Window | Rows |
|---|---|
| Problems, three tabs, none can be closed | Close All (grey), Close Others (grey) - Pin Tab - Next, Previous, Show List of Tabs - Speed Search - Group Tabs, View Mode, Move to, Resize - Remove from Sidebar - Hide |
| Find, one tab that can be closed | Close Tab, Close All, Close Others (grey) - Pin Tab - Next (grey), Previous (grey) - the window's own ⋮ rows - View Mode, Move to, Resize - Remove from Sidebar - Hide |

The rules, from the sources. Example: tabs A, B, C, D, of which B can't be closed; C is clicked and D is selected.

| Row | Shown | Live | Does | Example |
|---|---|---|---|---|
| Close Tab (`TabbedContentAction.CloseAction`) | the tab can be closed | always | closes the clicked tab | C goes |
| Close All Tabs (`ToolWindowCloseAllTabsAction`) | always | a tab can be closed | closes the ones that can be | A, C, D go |
| Close Other Tabs (`ToolWindowCloseOtherTabsAction`) | always | another tab can be closed | the same without the clicked one, then selects it | A, D go, C is selected |
| Select Next and Previous Tab (`TabNavigationActionBase`) | always | two tabs or more | from the selected tab, and round at the ends | A or C |
| Show List of Tabs (`ShowContentAction`) | two tabs or more | always | the list under the selected tab | |
| Split rows | only the Terminal (`canSplitTabs`) | | | |

In Ideate:
- `headerTabMenu` (`HeaderTabs.kt`) makes the rows for every window's `HeaderTabList`. The ⋮ menu's rows follow. The
  Terminal's own menu uses the same rows (`closeTabItems`, `selectTabItems`), so its Next and Previous are grey with one
  tab now, and Close Other Tabs selects the clicked one.
- With Group Tabs on, the menu is on the drop-down, for the selected tab.
- `BackendToolWindowViews.closeTabs` closes the tabs, for ✕ and ⌘W too. The selected tab stays when others go; when it
  goes itself, the one before it is selected (`ContentManagerImpl.doRemoveContent`). Before, closing A while D was
  selected went to B. IntelliJ first takes the tab that was selected last; Ideate keeps no such history.
- By touch, a long press on the tab opens the menu.
- Pin Tab is left out (docs/deviations.md, D90; issue 802).
- Project's title has no such menu while its views are one drop-down.

Documentation's and Run's menus weren't measured. Tests: `HeaderTabMenuTest`, `TerminalTabMenuTest`,
`BackendToolWindowTest`.

## Addendum (2026-12-25, 04:22 IST): Pin Tab (issue 802)

Pin Tab was left out because no way to tell the backend was known. There is one: `BeTab.isPinned`. Measured in JetBrains
Client 263.7307.200 with its messages traced:

| Step | What happens |
|---|---|
| Pin Tab on Find's tab | one property goes to the backend: `isPinned` = true on that tab |
| the next search | opens a second tab, the pinned one stays (`UsageViewContentManagerImpl.addContent`) |
| the next search, tab not pinned | takes the tab's place |
| the pinned tab | a pin in place of the ✕, and the row "✓ Unpin Tab" |

From the sources, not measured: Close Tab, Close All, Close Others and ⌘W ask only `isCloseable`, so a pinned tab closes like
any other. A click on the pin takes the pin away (`ContentTabLabel.CloseContentTabAction`).

In Ideate: `BackendToolWindowViews.pinTab` sets the property, `BackendToolWindowView.pinned` is what the model says,
`pinTabItems` (`HeaderTabs.kt`) makes the row, and `TabCloseButton` draws the pin. Tests: `HeaderTabMenuTest`,
`BackendToolWindowTest.aTabsPinIsTheBackends`.

The windows whose tabs Ideate keeps itself (Problems, Structure, Documentation, Debug) have no such row
(docs/deviations.md, D92; Debug: issue 817).

## 2026-12-28 03:39 IST: Debug has the row (issue 817)

Debug's tabs have "Pin Tab" since issue 817; Ideate keeps the pin itself (`DebugTab.pinned`). What a pin does to the next run
is in docs/plans/debug-tool-window.md. Problems, Structure and Documentation stay without the row (D92).
