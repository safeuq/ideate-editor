# Search Everywhere tabs (pending row 73)

Research and plan for pending row 73: in Search Everywhere, a click on the All or Actions tab only shows the hover colour and the tab doesn't switch; the Tab key doesn't switch tabs either. Also the user's note (2026-11-30): the tabs' hover highlight doesn't match IntelliJ's.

Sources: Ideate `origin/main` d01d997; IntelliJ community 263.7307.200 (`/Users/safeuq/Files/Libraries/intellij-community-263.7307.200`).

## Findings

### 1. The clicks work; All, Actions and Text are not wired to anything

`compose/src/commonMain/kotlin/io/github/safeuq/ideate/client/session/SearchEverywhere.kt`:

```kotlin
enum class SearchTab(val title: String, val providerId: String?) {
  ALL("All", null),
  CLASSES("Classes", "ClassSearchEverywhereContributor"),
  FILES("Files", "FileSearchEverywhereContributor"),
  SYMBOLS("Symbols", "SymbolSearchEverywhereContributor"),
  ACTIONS("Actions", null),
  TEXT("Text", null),
}
```

`ui/SearchEverywherePopup.kt` (the tab row):

```kotlin
.clickable {
  if (tab.providerId == null) onUnsupported("The ${tab.title} tab")
  else search.tab(tab)
}
```

`ui/ClientScreen.kt:144`: `val unsupported = { what: String -> notice = "$what isn't supported in this client yet" }`.

So a click on All, Actions or Text sets the notice "The All tab isn't supported in this client yet" and leaves the tab as it is. The notice is not a popup: `ClientScreen.kt:137-143` keeps it for 3 seconds (`delay(3000)`, then null), and `ClientScreen.kt:770` shows it as the status bar's info text in place of the last log line. intellij-fable's screenshots after each click still showed the log line ("Menu MainMenu: 114 requests, 203 ms"), so either each screenshot came more than 3 seconds after its click (likely: an agent's next tool call takes a few seconds) or the notice was not set. Either way it is easy to miss while Search Everywhere covers the middle of the window. intellij-fable's row 73 clicks were on exactly those two tabs (All at 281,187 and Actions at 537,187), so the click reached the tab and this branch ran; the `ideate-window` click tool is not at fault. Clicks on Classes, Files and Symbols switch. Whether the notice is visible while the popup is open is still to be checked live.

### 2. The Tab key isn't handled

The search field's `onPreviewKeyEvent` maps only Up, Down, Enter and Escape; Tab falls through (`else -> return@onPreviewKeyEvent false`).

IntelliJ (`platform/searchEverywhere/frontend/src/ui/SePopupContentPane.kt:829-851`) registers next and previous tab on four actions:

| Action | Default key (`keymaps/$default.xml`) | Does |
|---|---|---|
| `SearchEverywhere.NextTab` | Tab | next tab |
| `SearchEverywhere.PrevTab` | Shift+Tab | previous tab |
| `IdeActions.ACTION_NEXT_TAB` / `ACTION_PREVIOUS_TAB` | the keymap's next/previous tab keys | same |
| `IdeActions.ACTION_SWITCHER` | Ctrl+Tab (Shift for previous) | same |

`vm/SePopupVm.kt:394-400`: `selectNextTab()` is `sortedTabVms[(indexOf(it) + 1) % size]`, so it wraps from the last tab to the first; `selectPreviousTab()` wraps the other way.

### 3. The hover is Compose's default, not IntelliJ's

The tab uses a bare `.clickable { … }`, so Compose draws its default indication: a grey overlay on hover and on press. Everywhere else in Ideate (about 20 places, e.g. `HeaderTabs.kt:84`, `MainToolbar.kt:84`, `component/IconButton.kt:85`, `component/Menu.kt:196`) a widget does `.hoverable(interaction)` plus `.clickable(interaction, indication = null)` and paints its own hover colour. The Search Everywhere tab is the one place left on the default.

There is no single hover style to share, in IntelliJ either: each component UI paints its own (`ActionButton` uses `ActionButton.hoverBackground`, lists `List.hoverBackground`, tabs their tab painter). What IntelliJ does share is the tab painter, and that is the fix here:

- `SePopupHeaderPane.kt:83`: the tabs are `tabbedPaneHeader()`, a `TabbedPaneHeader` (`ui/dsl/builder/components/TabbedPaneHeader.kt`) whose UI is `DarculaTabbedPaneUI`.
- `DarculaTabbedPaneUI.paintTabBackground` (`ide/ui/laf/darcula/ui/DarculaTabbedPaneUI.java:383`) first asks `InternalUICustomization.paintTab(g, position, rect, hovered = tabIndex == hoverTab, selected)`.
- In the Islands theme that is `IslandsUICustomization.paintTab` (`openapi/application/impl/islands/IslandsUICustomization.kt:1083`): `toolWindowTabPainter.paintTab(g, position, rect, tabColor = null, active = true, hovered, selected)`, i.e. `IslandsTabPainter.paintTab`, the same painter as a tool window's header tabs (a rounded pill filled and outlined by `getColors(tabColor, active, hovered, selected)`).

Ideate already draws that painter in `ui/HeaderTabs.kt` (`HeaderTab`: "as IntelliJ's Islands UI draws a ContentTabLabel … IslandsTabPainter.paintTab fills a pill"), with colours from `Islands.headerTabColors(isSelected, isActive, hovered)`. So in Islands, Search Everywhere's tabs are `HeaderTab` with `isActive = true`.

Open point: Ideate's selected tab today is filled with `SearchEverywhere.Tab.selectedBackground` (blue) and `SearchEverywhere.Tab.selectedForeground`. Those keys belong to the older Search Everywhere UI. With the Islands painter, the selected tab gets `headerTabColors(selected = true, active = true)` instead. Check against a screenshot of IntelliJ 263's Search Everywhere before changing the selected look; outside Islands (`isManyIslandEnabled` false) `IslandsUICustomization.paintTab` returns true without painting, so the non-Islands themes need their own check.

## Plan

1. **Hover and selection:** draw each Search Everywhere tab with `HeaderTab(isSelected, isActive = true, onSelect)` from `ui/HeaderTabs.kt` instead of the hand-made `Box` + `.clickable`. Its height and insets stay as `Looks.tabHeight` / `Looks.tabPadding` unless the IntelliJ screenshot shows the header tab sizes. Keep `SearchEverywhere.Tab.selected*` only if the screenshot shows the blue fill.
2. **Tab key:** in the search field's `onPreviewKeyEvent`, Tab → next tab, Shift+Tab → previous tab, wrapping as `SeTabsModel.selectNextTab` does. A new `SearchEverywhere.nextTab(forward: Boolean)` next to `tab(tab)`.
3. **Unsupported tabs (decision for the user):** Tab and clicks reach All, Actions and Text too. Either
   - a. keep them as now (no switch), but say so where the eye is: e.g. the tab drawn disabled, or the result list's empty text ("The Actions tab isn't supported in this client yet") instead of a 3-second status bar line; Tab then skips them, or
   - b. wire them up: Actions and Text as single backend contributors like Classes (`providerId` = the backend contributor id, to be found), All as IntelliJ's `SeAllTab` (every contributor's results merged). Larger; a plan of its own.
4. **Checks:** a unit test for the wrap-around of next/previous tab; live: hover and selected look beside IntelliJ's in Islands Dark and one non-Islands theme, Tab / Shift+Tab, a click on each tab.
