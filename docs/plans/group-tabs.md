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
