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

## Addendum (2026-11-30, 21:31 IST): decision and build plan — connect All, Actions and Text

The user chose option b: connect them. Research for it (IntelliJ 263.7307.200, `platform/searchEverywhere`):

### Provider ids

`shared/src/SeProviderIdUtils.kt`:

| Tab | IntelliJ factory | Provider ids sent to `getItems` | `isAllTab` |
|---|---|---|---|
| Classes / Files / Symbols (as now) | `SeClassesTabFactory` … | `ClassSearchEverywhereContributor` … | false |
| Actions | `tabs/actions/SeActionsTabFactory.kt:26` | `ActionSearchEverywhereContributor` (`ACTIONS_ID`) | false |
| Text | `tabs/text/SeTextTabFactory.kt:29` | `TextSearchContributor.ID` (`TEXT_ID`; read the exact string from `TextSearchContributor`, expected `"TextSearchContributor"`) | false |
| All | `tabs/all/SeAllTabFactory.kt` | `com.intellij.WildcardProviderId` (`WILDCARD_ID`), resolved as below | true |

### How the All tab picks its providers

`frontend/src/resultsProcessing/SeTabDelegate.kt:412-451`: the frontend asks the backend `SeRemoteApi.getAvailableProviderIds(projectId, session, dataContextId)` (`shared/src/impl/SeRemoteApi.kt:88`), which returns `SeSortedProviderIds(essential, adapted, adaptedWithPresentation, nonEssentialNonAdapted)` (`shared/src/providers/SeSortedProviderIds.kt:17`). For the All tab the remote providers are `essential ∪ nonEssentialNonAdapted ∪ adaptedWithPresentationOrFetchable(…).allTab`. JetBrains Client adds its own frontend-only providers; Ideate has none, so Ideate's All tab is the backend's set:

```
allTabProviders = essential + nonEssentialNonAdapted + adaptedWithPresentation.allTab
getItems(projectId, session, allTabProviders, isAllTab = true, params, dataContextId, requestedCount)
```

`itemSelected(…, isAllTab = true)` for a row chosen on the All tab. Rows of every provider go into the one list, ordered by `SeComposedWeight` as now (`insertByWeight`). Ask `getAvailableProviderIds` once per popup session and keep the answer.

### Row presentations

`SearchRow` today needs `presentableText` (`SeTargetItemPresentation`), so action and text rows are dropped by `searchRow()`. The two new shapes (`shared/src/presentations/`):

| Presentation (`presentation.type` ends with) | Fields | IntelliJ renderer |
|---|---|---|
| `SeRunnableActionItemPresentation` | `commonData.text`, `commonData.location` (e.g. "Main Menu \| File"), `commonData._switcherState` (on/off switch or null), `shortcut` (e.g. "⇧⌘S"), `iconId`, `isEnabled`, `toolTip` | `tabs/actions/SeActionItemPresentationRenderer.kt`: icon, name; shortcut after the name, smaller and bold, in the group colour (`NamedColorUtil.getInactiveTextColor`, selection foreground when selected); on the right either an on/off switch (`switcherState`) or the location in the inactive text colour; disabled actions greyed |
| `SeOptionActionItemPresentation` | `commonData.text`, `commonData.location`, `value`, `isBooleanOption` | same renderer: name, then `value` greyed (`GRAYED_ATTRIBUTES`), or the switch for a boolean option |
| `SeTextSearchItemPresentation` | `text`, `textChunks` (`SerializableTextChunk`: `text`, `foregroundColorId`, `fontType`, `effectType`, `effectColor`), `fileString` (e.g. "Main.java 12"), background colour id | `tabs/text/SeTextSearchItemPresentationRenderer.kt`: a `UsagePresentation` row: the line's chunks with their colours and bold/italic, the match boxed (`EffectType.BOXED`), `fileString` on the right in grey |

### Build steps

1. `SearchTab`: `providerId` becomes `providerIds: List<String>`; `ALL` = the wildcard (resolved in `SearchKernel`), `ACTIONS` = `ActionSearchEverywhereContributor`, `TEXT` = the text contributor id. Nothing is unsupported any more; remove the `onUnsupported` branch.
2. `SearchKernel.search(providerIds, isAllTab, …)` and `choose(…, isAllTab)`; `availableProviderIds()` calling `getAvailableProviderIds` through the same Fleet RPC `SearchApi` (check the generated client has it; JetBrains' `SeRemoteApi` does).
3. `SearchRow` becomes a sealed type, or gains a `kind` with the extra fields: target (as now), action (text, location, shortcut, switch state, enabled, icon), text match (chunks, file string). `searchRow()` parses all three; a fourth unknown type is still dropped, logged once.
4. `SearchEverywherePopup.ResultRow` draws each kind as its IntelliJ renderer above, same 24 dp row height as now (no extra padding).
5. Tabs drawn with `HeaderTab(isSelected, isActive = true)` (step 1 of the first plan); Tab / Shift+Tab next / previous with wrap-around.
6. Tests: `searchRow()` on one JSON sample of each presentation (take real samples from the live run's log); the All tab's provider set from a `SeSortedProviderIds` sample; tab wrap-around.
7. Live, on a test backend on port 5998: each tab with a query that has results ("Save" on Actions, a word from a file on Text, "Main" on All), Enter on an action runs it, Enter on a text match opens the file at the line; Before/After screenshots of the tab row hover and of each new row kind beside IntelliJ's.

Open points to settle in the live run: whether `TextSearchContributor` returns rows with `SeFilterState.Empty` or needs its text filter (`SeTextFilter`: scope, case, words, regex); whether the All tab shows group headers in 263 (compare with IntelliJ).

## Addendum (2026-11-30, 21:47 IST): built

### What was built

- `SearchTab` holds `providerIds` (`SeProviderIdUtils`): All = `com.intellij.WildcardProviderId`, Actions = `ActionSearchEverywhereContributor`, Text = `TextSearchContributor`. `isAllTab` is true when the ids hold the wildcard. The "isn't supported in this client yet" branch and `ClientScreen`'s `unsupported` are gone.
- `SearchKernel`: `SearchApi.getAvailableProviderIds` (as `SeRemoteApi`), asked once per popup session and kept; `search(providerIds, isAllTab, filter, …)` and `choose(…, isAllTab, …)` pass `isAllTab` through to `getItems` / `itemSelected`.
- `SortedProviderIds` (as `SeSortedProviderIds`) with `forTab(tab)`, the provider choice of `SeTabDelegate.initializeProviders`:
  - All: `essential + nonEssentialNonAdapted + adaptedWithPresentation.allTab`.
  - Other tabs: the tab's own ids that are essential, nonEssentialNonAdapted or `adaptedWithPresentation.separateTab`. An adapted provider without a presentation is left out, because only a frontend with its own legacy contributor can draw it.
- `SearchRow` is sealed: `TargetRow` (as before), `TextRow` (`SeTextSearchItemPresentation`), `BasicRow` (`SeBasicItemPresentationImpl`). Any other type is dropped and logged once. One raw sample per new type is logged on first sight.
- The popup draws one composable per IntelliJ renderer: `SeTargetItemPresentationRenderer`, `SeTextSearchItemPresentationRenderer` (as `TextSearchListAgnosticRenderer`: TextArea icon, chunks after the first, the bold chunk shown as the match on the selected row, "Main.java 1" on the right), `SeDefaultListItemRenderer` (icon, text chunk, description). Rows stay 24 dp.
- `ColorId` blobs are decoded: a theme key with fallback (e.g. `Component.infoForeground`, 120,120,120) or a fixed colour (e.g. 207,142,109 = `0xFFCF8E6D`, the keyword orange).
- Tabs are `HeaderTab(isActive = true)` with a 32 dp label (pill 24 dp), as `IslandsUICustomization.paintTab` → `IslandsTabPainter` draws `TabbedPaneHeader` tabs. The old blue `SearchEverywhere.Tab.selectedBackground` / `selectedForeground` fill is gone. A click on a tab keeps the focus in the search field.
- Tab / Shift+Tab call `selectNextTab` / `selectPreviousTab`, wrapping as `SeTabsModel` does (Text → All, All → Text).

### Provider ids the test backend returned

| Field | Ids |
|---|---|
| essential | FileSearchEverywhereContributor, RecentFilesSEContributor, ClassSearchEverywhereContributor |
| adapted.allTab / separateTab | ActionSearchEverywhereContributor (tab "Actions", weight 400) |
| adaptedWithPresentation.allTab | CalculatorSEContributor |
| nonEssentialNonAdapted | NonIndexableFilesSEContributor, TextSearchContributor, SymbolSearchEverywhereContributor, TopHitSEContributor-Host, RunConfigurationsSEContributor, FuzzyFileSearch, YAMLKeysSearchEverywhereContributor, UrlSearchEverywhereContributor, DbObjectsSEContributor, Vcs.Git |

### Actions tab

The backend's actions provider is adapted without a presentation: `getItems` on it returns rows of `SeAdaptedItemEmptyPresentation` (no text, only an `itemRef`). JetBrains Client searches actions on its own side (`SeActionsProviderFactory`, a frontend-only factory) and fills adapted rows in with its local legacy contributor (`SeTabVm.checkAndAddMissingPresentationIfPossible`). Ideate has neither, so the Actions tab asks nothing and shows "Searching actions isn't available in Ideate yet" where "Nothing found." goes. No action row renderer was kept. A pending row for a client-side actions provider is the coordinator's to add. Actions still come on the All tab through `TopHitSEContributor-Host` as basic rows, e.g. "Toggle 'Power Save Mode' Widget".

### Text tab filter

The Text tab sends `SeTextFilter(null, null, false, false, false).toState()`:

```
{"type": "com.intellij.platform.searchEverywhere.SeFilterState.Data",
 "map": {"TEXT_FILTER": ["true"], "MATCH_CASE": ["false"], "WORDS": ["false"], "REGEX": ["false"]}}
```

With a null scope `SeTextItemsProvider` keeps the contributor's own scope (the project), and rows came back. The scope chooser (`getSearchScopesInfoForProviders`, the default `selectedScopeId`) and the file mask are not built yet.

### Live checks (test backend, project "demo")

| Check | Result |
|---|---|
| Hover on a tab that isn't selected: the Islands pill | pass |
| Files "Main" → Main.java | pass |
| All "Main" → Main.java (file) and the text match `class Main { void run() {} }`, Main.java 1 | pass |
| Text "Main" / "class" → text match with keyword colours | pass |
| Enter on the text match opens Main.java at 1:7 | pass |
| All "Save" → "Toggle 'Power Save Mode' Widget"; Enter runs it (status bar widget appeared; toggled back) | pass |
| Actions "Save" → the "isn't available" text | pass (by design) |
| Tab ×4 from Files → All (wraps); Shift+Tab from All → Text; Shift+Tab from Files → Classes | pass |
| Click on All, Classes, Files, Actions, Text switches | pass |
| Classes "Main" | "Nothing found." (also no class row on All); `src` is probably not a source root in the demo project, not checked |

### Open points

- The first search of a popup waits for `getAvailableProviderIds`; the first answer after connecting took about 20 s, later ones are quick.
- Classes finds nothing for "Main" in the demo project (see above).
- Not compared side by side with a live IntelliJ 263 screenshot; group headers on the All tab not checked.

## Addendum (2026-11-30, 21:49 IST): review fix

If `getAvailableProviderIds` fails, `SearchKernel.availableProviderIds` now logs it and answers null instead of leaving the popup searching forever, and `SearchEverywhere` then uses `SortedProviderIds.WITHOUT_BACKEND_LIST`: every tab's own provider as essential except Actions, so Classes, Files, Symbols, Text and All still search as before this change. The Actions tab's client-side provider is pending row 74.

## Addendum (2026-11-30, 21:55 IST): fable's review and fix plan

intellij-fable read bf8ed73 against the IntelliJ 263 sources. Its findings, A to J, are below with what each needs.

### A. A new keystroke cancels the pending provider-id call (bug)

`SearchEverywhere.search` cancels `job`, and while `available` is null `job` is the `kernel.availableProviderIds` call itself. So each key restarts the call. Example: typing "Main" quickly makes four calls, three cancelled; the first rows come about 20 s after the last key, not after the first. Since bf8ed73 every tab waits for this call, so Classes, Files and Symbols got slower too.

Fix: `open()` starts `availableProviderIds` once, in its own job (`providerIdsJob`) that `search()` never cancels; `close()` cancels it. While `available` is null, `search()` only remembers the latest tab and query; when the ids arrive, the latest remembered search runs (if its generation is still current). This matches IntelliJ, where `SeTabDelegate` asks `getAvailableProviderIds` once per tab delegate, not once per query.

Test: two queries before the ids arrive → one `availableProviderIds` call, one `search` call, for the second query.

### B. Without Islands, the tabs must look like DarculaTabbedPaneUI's underline tabs

Search Everywhere's tabs are `tabbedPaneHeader()` (`SePopupHeaderPane.kt:83`) → `TabbedPaneHeader` with `HeaderTabbedPaneUI : DarculaTabbedPaneUI` (`ui/dsl/builder/components/TabbedPaneHeader.kt`). `paintTabBackground` (`DarculaTabbedPaneUI.java:383`) first asks `InternalUICustomization.paintTab`; only the Islands customization answers it (the pill Ideate already draws). Otherwise, underline style:

| Tab state | Fill (`paintTabBackground`) | Underline (`paintTabBorder` → `paintUnderline`) |
|---|---|---|
| selected, tab pane focused | `TabbedPane.focusColor` | `TabbedPane.underlineColor` |
| selected (focus is in the search field, the usual case) | tab pane background | `TabbedPane.underlineColor` |
| hovered, not selected | `TabbedPane.hoverColor` | none |
| other | tab pane background | none |

Keys and fallbacks (`JBUI.CurrentTheme.TabbedPane`, `JBUI.java:1743-1758`): `TabbedPane.underlineColor` → `TabbedPane.selectedColor` → 0x4083C9; `TabbedPane.hoverColor` → Gray.xD9; `TabbedPane.focusColor` → 0xDAE4ED; `TabbedPane.tabSelectionHeight` 3 (underline height, full tab width, at the bottom); `TabbedPane.tabSelectionArc` 0; `TabbedPane.tabHeight` 32 (expUI themes: 40, arc 4). Example values: Darcula `underlineColor` #4A88C7, `hoverColor` #2E3133, `focusColor` #3D4B5C. `HeaderTabbedPaneUI.getOffset()` is 0 and the label shifts down 1 px (`getTabLabelShiftY`).

Ideate's `HeaderTab` without Islands draws the tool-window look (`ToolWindow.HeaderTab.*`, JBDefaultTabPainter) instead, which is right for tool-window headers but not here. Fix: a Search Everywhere tab composable (named after IntelliJ: `TabbedPaneHeaderTab`) used by `SearchEverywherePopup`: Islands → the existing `HeaderTab` pill; otherwise the table above, colours read with `Islands.color(key)` and the fallbacks added to its table if a theme lacks them.

### C. The All tab has no action rows (row 74)

In IntelliJ the only frontend-only provider is `SeActionsProviderFactory` (`frontend/src/providers/actions`, registered in `intellij.platform.searchEverywhere.frontend.xml:62`, the one `SeFrontendOnlyItemsProviderFactory`). JetBrains Client runs it on the client for both the Actions tab and the All tab. Ideate has no client-side actions provider, so action rows are missing from both. Pending row 74 covers both tabs.

### D. Leave frontend-only ids out explicitly

`SeTabDelegate.initializeProviders` (`SeTabDelegate.kt:423-445`) removes `frontendOnlyIds` from every backend list. Ideate's `allTab` only drops ActionSearchEverywhereContributor because the backend reports it as `adapted`. Fix: `SortedProviderIds` filters `FRONTEND_ONLY_IDS = setOf("ActionSearchEverywhereContributor")` out of `allTab` and `forTab`, with a comment naming `SeTabDelegate`.

### E. Row order on the All tab — not checked

IntelliJ orders and balances All-tab rows with `SeResultsAccumulator` and `SeResultsCountBalancer`; Ideate shows them in arrival order. Not compared yet.

### F. Proof of the provider-id split

The live check after the A fix logs the `getAvailableProviderIds` JSON ("Search Everywhere: provider ids …"); it is quoted in the next addendum.

### G. The scope filter of Classes, Files and Symbols — not checked

IntelliJ's tabs send a scope filter (project / all places); Ideate sends none on these tabs. Not compared yet.

### J. "Classes Main found nothing"

To rule out A, check Classes "Main" again after the fix, 30 s after opening, in a project whose `src` is a source root.

## Addendum (2026-11-30, 22:06 IST): review fixes built (A, B, D) and checked (F, J)

### What was built

- **A** — `SearchEverywhere.open()` starts `availableProviderIds` once in `providerIdsJob`; only `close()` cancels it. While the ids are on their way `search()` keeps the latest tab and query in `waiting`; the ids' callback runs that one. `search()`, `close()` and the callback hold the same lock, so an older search can't replace a newer one's job. `SearchEverywhere` takes a `SearchBackend` (an interface `SearchKernel` implements) so the test can count calls. Test `queriesBeforeProviderIdsAskOnceAndSearchTheLatest`: "Mai" then "Main" before the ids → one ids call, one search, for "Main".
- **D** — `SortedProviderIds.FRONTEND_ONLY_IDS = setOf("ActionSearchEverywhereContributor")` is taken out of `allTab` and `forTab`.
- **B** — `TabbedPaneHeaderTab` (ui/HeaderTabs.kt), used by `SearchEverywherePopup`: Islands → the `HeaderTab` pill as before; otherwise the selected tab gets a 3 dp `TabbedPane.underlineColor` bar, and a hovered, unselected tab is filled with `TabbedPane.hoverColor`. 12 dp side padding (`TabbedPane.tabInsets` 0,12,0,12), label 1 dp lower. Fallbacks in `Islands`: `TabbedPane.underlineColor` → `TabbedPane.selectedColor` → 0xFF4083C9; `TabbedPane.hoverColor` → 0xFFD9D9D9.

### F. The provider ids the test backend returned (project "demo", port 5998)

```json
{"essential":[{"value":"FileSearchEverywhereContributor"},{"value":"RecentFilesSEContributor"},{"value":"ClassSearchEverywhereContributor"}],
 "adapted":{"allTab":[{"value":"ActionSearchEverywhereContributor"}],"separateTab":[{"providerId":{"value":"ActionSearchEverywhereContributor"},"tabSortWeight":400,"tabName":"Actions"}]},
 "adaptedWithPresentation":{"allTab":[{"value":"CalculatorSEContributor"}],"separateTab":[]},
 "nonEssentialNonAdapted":[{"value":"NonIndexableFilesSEContributor"},{"value":"TextSearchContributor"},{"value":"SymbolSearchEverywhereContributor"},{"value":"TopHitSEContributor-Host"},{"value":"RunConfigurationsSEContributor"},{"value":"FuzzyFileSearch"},{"value":"YAMLKeysSearchEverywhereContributor"},{"value":"UrlSearchEverywhereContributor"},{"value":"DbObjectsSEContributor"},{"value":"Vcs.Git"}],
 "fetchTestItemData":{…SeAdaptedItemEmptyPresentation…}}
```

(line breaks added; `fetchTestItemData` shortened.) Actions is `adapted` only, so it needs the frontend's provider (row 74).

### J and the live check

| Check | Result |
|---|---|
| Classes "Main", 30 s after opening, demo project with `src` as a source root (demo.iml added) | `Main` (demo) shown — the earlier "nothing found" was the missing source root, not A |
| Files, fresh popup, "Mai" then "n" quickly | `Main.java` about 1–2 s after the last key: one ids wait, not one per key |
| Islands Dark tabs | pill unchanged |
| Darcula and ExperimentalLight tabs (selected, hover) | drawn by a temporary `runDesktopComposeUiTest` of `TabbedPaneHeaderTab`, not the live app: in a joined project Ideate's theme picker is only on the welcome screen |

### Open

- The expUI themes set `TabbedPane.tabHeight` 40, which IntelliJ's `TabbedPaneHeader` uses; Ideate draws 32 dp for every theme, as it doesn't read theme numbers yet (pending row 75).
- E and G stay unchecked.

## Addendum (2026-11-30, 22:07 IST): fable's re-read

- A selected tab under the pointer now gets the hover fill and the underline, as `DarculaTabbedPaneUI.paintTabBackground` fills a hovered tab whether or not it is selected (only a focused tab pane's selected tab gets `focusColor`, which Search Everywhere never has).
- `open()` holds the same lock as `search()` and `close()`.
- Row 75 matters for the default theme: the Islands themes are expUI themes with `TabbedPane.tabHeight` 40 (ManyIslandsDark.theme.json:1069), so IntelliJ's Search Everywhere tab row is probably 40 there while Ideate's is 32. Not compared live.

## Addendum (2026-12-25, 03:07 IST): letters lost in a text field (issue 800)

On the tablet `abc:` typed on a hardware keyboard left ":" in Search Everywhere's field. The query goes to the session and
comes back with its state. The shared `TextField` compared its text with that value each time it was drawn, and took the
value when they differed. Drawn before the new state was there, it went back to the older text:

| Typed | Owner's value when drawn | Field before the fix | Field now |
|---|---|---|---|
| a | "" | "" | "a" |
| b | "" | "" (the owner was told "b") | "ab" |

Now `TextField` remembers the texts it has given to its owner. One of those coming back is no change from outside. Any
other text (a cleared field, an entry of the history) is taken at once, with the caret at its end.

If the owner's value still differs one second after the last letter, the field takes the value. That is for an owner that
refuses what was typed, which can't be told from a late one earlier. No field of Ideate does that today.

Shown by `TextFieldTest`, not yet looked at on the tablet.
