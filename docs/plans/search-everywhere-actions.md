# Search Everywhere: the Actions tab and the All tab's action rows (pending row 74)

Written 2026-12-01, 01:55 IST, by the runtime session (assigned by intellij-fable). This is a plan only; nothing has been built. Read together with `search-everywhere-tabs.md`, which covers the tabs, the provider ids and the "not available" message on the Actions tab today.

## 1. What JetBrains Client does

| Piece | Where (IntelliJ 263.7307.200 sources in `/Users/safeuq/Files/Libraries/intellij-community-263.7307.200`) | What it does |
|---|---|---|
| Provider | `platform/searchEverywhere/frontend/src/providers/actions/SeActionsProviderFactory.kt` (the only `SeFrontendOnlyItemsProviderFactory`, `intellij.platform.searchEverywhere.frontend.xml:62`) | Runs on the client and wraps the client's own `ActionSearchEverywhereContributor` as `SeActionsAdaptedProvider` (id `SeProviderIdUtils.ACTIONS_ID`). The backend's copy is adapted with no presentation, so Ideate gets empty rows (row 74). |
| Search | `platform/lang-impl/src/com/intellij/ide/util/gotoByName/ActionAsyncProvider.kt` `filterElements` → `runFilterJobs` | Runs five jobs and merges them: abbreviations, matched actions and stubs (`processMatchedActionsAndStubs`), top hits (`processTopHits`), intentions (`processIntentions`), and settings options (`processOptions`). |
| Match | `GotoActionModel.actionMatches(pattern, matcher, action)`, `GotoActionModel.java:523` | Tried in order: `NAME` (the matcher on the template text, after `applyTextOverride(ACTION_SEARCH)`); `SYNONYM` (`getSynonyms()`); `DESCRIPTION` (a `WordPrefixMatcher` on the description, when it differs from the text); `GROUP` (`"<group> <text>"` or `"<text> <group>"`, for every group name the action has; a `ToggleAction` counts as `NAME`); then the `GotoActionAliasMatcher` extensions. |
| Matchers | `ActionSearchUtil.kt:49` `buildMatcher`, `ActionAsyncProvider.kt:599` `buildWeightMatcher` | If the pattern has a space, `WordPrefixMatcher(pattern)`; otherwise `NameUtil.buildMatcher("*" + pattern, IGNORE_CASE)`. The weight matcher is `NameUtil.buildMatcher("*" + pattern).withMatchingMode(IGNORE_CASE).preferringStartMatches()`. |
| Weight | `ActionSearchUtil.calcElementWeight` | The weight matcher's degree on the text with non-letters trimmed from both ends. If that is 0, it tries the action's original (not localized) text. A space in the pattern adds `BONUS_FOR_SPACE_IN_PATTERN`. |
| Order | `GotoActionModel.MatchedValue.compareWeights`, `GotoActionModel.java:331` | By, in this order: matching degree (`getRank`: 3 = equal ignoring a trailing "...", 2 = starts with, 1 = contains, +1 for an action that is not a group); type weight (an available action 0, a boolean option 1, an unavailable action 2, another option 3); the actions' own weights; shorter text first. |
| Group names | `GotoActionModel.buildGroupMappings`, `GotoActionModel.java:161` | Every action is mapped to the groups that hold it, walking `MainMenu` and then `Other.KeymapGroup`. The row's grey location text is `value.getGroupName()`, for example `Refactor` or `Main Menu`. |
| Disabled actions | `SeActionsFilter(includeDisabled, isAutoTogglePossible)` | Disabled actions are left out unless "Include disabled actions" is on. With `isAutoTogglePossible`, the box turns itself on when nothing enabled matches. |
| Row | `SeActionPresentationProvider.get` | The text (HTML removed), the location (group name), the icon (if `showIconsInMenus`), the shortcut (`KeymapUtil.getPreferredShortcutText` of the active keymap), an on/off switch for a `ToggleAction` (`Toggleable.isSelected`), `isEnabled` (dimmed when false), and the description as tooltip. |
| Run | `SeActionsAdaptedProvider.itemSelected` → `contributor.processSelectedItem` | Closes the popup, then runs the action (`GotoActionAction.openOptionOrPerformAction`) in the place `ActionPlaces.ACTION_SEARCH` (`"GoToAction"`). |

## 2. What Ideate already has

| Need | In Ideate today |
|---|---|
| Every backend action's id, template text, description, icon and shortcuts | `protocol.asyncActionsModel.registerActions`: `ActionBaseModel(presentation: PresentationModel(flags, text, icon, description, clientProperties), keymapShortcutsList, …, actionId)`. `KeymapShortcuts.backendRegistered` already reads it, but keeps only the shortcuts. |
| Live enabled, visible and selected state per action | `asyncActionsModel.update` (`AsyncActionUpdateRequest(actionId, timestamps, place, uiKind, factoryId)` → `PresentationModel`), as `ActionMenus` uses it (`ActionMenus.kt:140, 200`; `SELECTED` client property, line 526). |
| Group children, for the group mapping | `asyncActionsModel.getChildren` / `expandGroup`, as `ActionMenus` walks the main menu. |
| Running an action | `ClientSession.runWindowAction(actionId, disabled)`. |
| Shortcut text in the active keymap | `KeymapShortcuts.shortcutsOf(actionId)` and `ActionMenus.firstShortcut` (row 51 C5). |
| Tabs, rows and the "not available" message | `SearchEverywhere.kt` (`SearchTab.ACTIONS`, provider `ActionSearchEverywhereContributor`) and `SearchEverywherePopup.kt` (ui's file). |
| A name matcher | None. Ideate has no `MinusculeMatcher`. |

## 3. What is not reachable from Ideate (left out, and why)

- **Settings options** (`processOptions`, `processTopHits`): these come from `SearchableOptionsRegistrar` and `OptionsTopHitProvider` on the client's own settings. Ideate has no settings model.
- **Intentions** (`processIntentions`): these need the editor's PSI on the client.
- **Abbreviations**: a client setting (`AbbreviationManager`) with none set by default.
- **Synonyms**: `getSynonyms()` is not in `ActionBaseModel`.
- **The client's own actions**, such as JetBrains Client's Frontend settings: Ideate has none of those.

The Actions tab will therefore show the backend's actions only. That is the bulk of what JetBrains Client lists for an ordinary query such as "reformat".

## 4. Choices for fable (each with a recommendation)

| # | Question | Options | Recommended |
|---|---|---|---|
| 1 | Matcher | **(a)** Bundle IntelliJ's own `intellij.platform.util.text.matching.jar` (46 classes: `NameUtil`, `MinusculeMatcherImpl`, `WordPrefixMatcher`, …) plus the `intellij.platform.util` classes it calls (`StringUtil`, `Strings`, `containers`). **(b)** Port `MinusculeMatcherImpl` and `WordPrefixMatcher` to Kotlin in `compose/commonMain`, about 700 lines. | **(a)** if those jars load on Android: the same matcher as the client, no port to keep in step. Step 1 checks this; fall back to (b) only if they don't. |
| 2 | Enabled state | **(a)** `asyncActionsModel.update` for the first 50 matches of each query, at most 8 at once (the client limits its own updates as well, `ActionAsyncProvider.kt:259`). **(b)** Template state only (every action enabled). | **(a)**: the client hides disabled actions by default, so it needs the real state. |
| 3 | Group names (the grey location text and `GROUP` matches) | **(a)** Walk `MainMenu` and `Other.KeymapGroup` once per session with `getChildren`, as `buildGroupMappings` does. **(b)** No group names. | **(a)**, cached per session and built on the first Actions query. |
| 4 | Where the code lives | A new `session/ActionSearch.kt`: the index of `ActionBaseModel`s, matching, order, group mapping and updates. `SearchEverywhere.kt` routes `SearchTab.ACTIONS`, and the All tab's action rows, to it in place of the backend provider. Rows go to `SearchEverywherePopup.kt` as a new row kind. | As listed. `SearchEverywherePopup.kt` is ui's file: I'll tell ui before touching it, and keep the change to one row composable plus the "Include disabled actions" checkbox. |

## 5. Build steps (after fable says yes)

1. **Matcher check.** Add `intellij.platform.util.text.matching.jar` and the util jar it needs to `compose`'s dependencies, the way the protocol jars are added (root `build.gradle.kts` line 35). Run `:android:compileDebugKotlin` and a JVM test calling `NameUtil.buildMatcher("*refo", IGNORE_CASE).matches("Reformat Code")`. If Android can't load them, port (b) instead.
2. **`session/ActionSearch.kt`.**
   - `class ActionSearch` keeps `Map<String, ActionBaseModel>` from `registerActions`, the same signal `KeymapShortcuts` reads.
   - `suspend fun search(pattern, includeDisabled): List<ActionRow>` runs `actionMatches` (NAME, DESCRIPTION, GROUP), `calcElementWeight`, `getRank`, the type weight and `compareWeights`, all copied with their IntelliJ names in KDoc.
   - `ActionRow(actionId, text, location, iconPath, shortcut, toggle: Boolean?, enabled)`.
3. **Updates.** For the first 50 matches, `update` with place `"GoToAction"`. Read the enabled and visible flags from `PresentationModel.flags` and the switch from the `selected` client property (the reading `ActionMenus` already does). Drop the invisible ones, and the disabled ones unless `includeDisabled`. Turn on `includeDisabled` automatically when nothing is left (`isAutoTogglePossible`).
4. **Group mapping.** Walk `MainMenu` and `Other.KeymapGroup` with `getChildren`, keeping each action's parent group names. The location shown is the closest group's text, as `getGroupName`.
5. **`SearchEverywhere.kt`.** `SearchTab.ACTIONS` uses `ActionSearch` and drops the "not available" message. The All tab adds the action rows after the backend's own rows in the client's provider order (the order check is item E of `search-everywhere-tabs.md`).
6. **`SearchEverywherePopup.kt`** (tell ui first). An action row shows the icon, the text, the grey location, the shortcut on the right, a switch for a toggle, and dims when disabled. Add the "Include disabled actions" checkbox in the tab's header. Enter or a click closes the popup, then `runWindowAction(actionId)`.
7. **Tests.** Matching and order on a fixed list: "refo" puts Reformat Code first; "code reformat" matches by `GROUP`; disabled rows are left out; an exact name comes before a prefix match.
8. **Live check** against JetBrains Client on my own backend: the same three queries, "reformat", "git push" and "show line", in both clients, comparing the first 10 rows (text, location, shortcut, enabled).

## 6. Open, to be checked live in step 8

- Whether JetBrains Client's location text for a main-menu action is the closest group (for example `Code`) or the whole path.
- What the All tab shows first when both files and actions match.

## Addendum (2026-12-01, 02:15 IST): fable's choices and step 1 (the matcher) built

**Choices.** fable said yes to all four (a)s in section 4 (matcher (a), updates (a), group names (a), the code layout as listed). They are fable's best-guess choices under the night rules and can be overruled by the user.

**The matcher Ideate already had.** `Completion.kt` `matchedIndices` is a camel-hump prefix match for the completion popup. It is not enough here:
- It can't match inside a name: "format" against "Reformat Code".
- It has no word mode for a pattern with a space.
- It gives no matching degree, which `compareWeights` orders by.

Moving completion onto IntelliJ's matcher, so there is only one, is a separate pending row (fable).

**What step 1 adds** (root `build.gradle.kts` `protocolJars`): `intellij.platform.util.text.matching.jar`, `util-8.jar` and `util_rt.jar` from the JetBrains Client install.
- **Compose** compiles against all three.
- **Desktop** loads them whole, as it loads the other protocol jars.
- **Android:** the whole `util-8.jar` (16.6 MB) broke `assembleDebug` with duplicate classes, because it carries its own slf4j and more. `android/build.gradle.kts` `PrepareProtocolJars.sliceClosure` now keeps only the classes of `util-8.jar` and `util_rt.jar` that the matching jar reaches. It walks every class reference with ASM's `ClassRemapper` (`asm-commons` 9.9 added to the buildscript). The build fails, naming the class, when a reached `com/intellij/` class is in no jar, or when more than 400 classes are reached. For IntelliJ 263.7307.200 it keeps 126 classes. Names outside `com/intellij/` (the JDK, fastutil, annotations) are not followed.

**Checks:**

| Check | Result |
|---|---|
| `:android:assembleDebug` | passes; log `[util-8.jar, util_rt.jar]: kept 126 classes reached from intellij.platform.util.text.matching.jar`; APK 66.89 MB → 67.17 MB (+277 KB) |
| JVM: `NameUtil.buildMatcher("*refo").withMatchingMode(IGNORE_CASE).preferringStartMatches()` on "Reformat Code" | matches, degree 11001 |
| ART: the same calls in a probe dexed with D8 (`--min-api 34`) from the sliced jars and run with `dalvikvm` on the Pixel_3a_API_34 emulator | `refo matches=true degree=11001`, `format matches=true`, `WordPrefixMatcher("code ref") matches=true` |
| `:compose:jvmTest`, `:desktop:compileKotlin`, spotless | pass |

## Addendum 2026-12-01 02:40 IST: one util slice for every module

fable's review of fe49865: desktop had the whole util-8.jar (16.6 MB, with its own slf4j and Kotlin stdlib) on the class path. The slice moved from android's `PrepareProtocolJars` to a root task `sliceUtilJars` (root `build.gradle.kts`, writes `build/util-slice/util-8.jar` 162 KB and `util_rt.jar` 48 KB); the root's `protocolJarFiles` hands the sliced files to compose, desktop and android. It keeps 126 classes of util-8.jar and util_rt.jar; the matching jar's own 46 come on top (172 in all). Result: `:desktop:packageDmg` builds `Ideate-0.1.0.dmg`, and `Ideate.app/Contents/app/util-8.jar` is the 162 KB slice with no `org/slf4j` or `kotlin/` classes, so a second slf4j binding can't happen. Not run live: the check is on the packaged jar's contents.

Correction (2026-12-01 02:49 IST): the addendum above is dated 02:40 IST, but it was written at about 01:50 IST (`date` read 01:51 IST right after the push). Times from here on are taken from `date`.

## Addendum 2026-12-01 02:49 IST: step 2, `session/ActionSearch.kt`

- `ActionSearch` keeps the backend's actions by id from `registerActions` (`ClientSession.actionSearch`, advised next to `KeymapShortcuts`). Nothing calls `search` yet; step 5 routes the Actions tab to it.
- `search(pattern, includeDisabled, presentations, groupNames, shortcutOf, iconPath)` returns `ActionRow`s best first. `presentations` (step 3) and `groupNames` (step 4) are empty for now, so the registered presentation is used and GROUP never matches.
- Copied from IntelliJ, each named in its KDoc: `buildMatcher`, `buildWeightMatcher`, `actionMatches` (NAME, DESCRIPTION, GROUP; the backend sends no synonyms), `calcElementWeight` (the "retry on the English text" step is left out: the backend sends only the shown text), `MatchMode` in IntelliJ's order, and `compareWeights` (weight, then available before unavailable, then mode, text, length, group names).
- `getRank` is not used: `MatchedValue` takes `calcElementWeight`'s degree when there is one, and Ideate always has the text.
- Groups (`GroupBaseModel`) are searched like other actions, as IntelliJ does for a searchable `ActionGroup`; the backend doesn't send `isSearchable`, so a group IntelliJ marks not searchable would show here. To compare in step 8.
- Tests (`ActionSearchTest`, 7): "refo" gives Reformat Code, Reformat File..., Reformat with Prettier in that order and nothing else; "format" puts Format first; "refactor rename" matches Rename... by GROUP only with the group name; "the project" matches a description; a disabled action is left out unless asked for; a row has no mnemonic mark and a toggle shows its state; a blank pattern finds nothing.
- Not live-checked: no UI calls it yet.

## Addendum 2026-12-01 02:51 IST: step 3, the backend's live state

- `ClientSession.searchActions(pattern, includeDisabled, answer)`: takes the first 50 matches by the registered presentation (`ActionSearch.candidates`), asks the backend's `update` for each in the place `GoToAction` (`ACTION_SEARCH_PLACE`), then matches and orders those 50 again with the answers (`ActionSearch.results`). Nothing calls it yet; step 5 does.
- The context is the selected editor's (else the project's), as `actionContext()` gives the run widget. This is a guess: JetBrains Client uses the data context of the moment Search Everywhere opened, which is usually the editor. To compare in step 8.
- `ActionMenus.updateAll` keeps at most 8 `update` requests out at once (`UPDATES_AT_ONCE`) and answers when all are settled. A failed update, or one that answers null, leaves the action out of the rows.
- Rows: an action the backend made invisible is left out; disabled ones are left out unless "Include disabled actions" is on. When nothing enabled is left, `results` turns that on by itself and says so (`ActionResults.autoIncluded`), as `SeActionsFilter.isAutoTogglePossible`.
- fable's note on 40e4a74: `compareWeights` drops only a trailing "...", not the single "…" character. IntelliJ does the same (`StringUtil.trimEnd(text, "...")`), so Ideate keeps it. Step 8 should still look at an action whose text ends in "…".
- Tests (`ActionSearchTest`, now 10): the backend's state replaces the registered one and invisible actions go; with nothing enabled, disabled ones are included by themselves; only the first matches are asked about. `updateAll` has no unit test, because the test model isn't bound to a protocol. It is checked live in step 5.

## Addendum 2026-12-01 02:54 IST: step 4, group names; fable's notes on step 3

**Group names.**
- `ActionMenus.childrenOf` walks `MainMenu` and `Other.KeymapGroup` with `AsyncActionsModel.getChildren` (the group's static children), at most 8 requests out at once. It runs once per session, from the first `searchActions` query; queries before its answer go without group names.
- `groupNames` (ActionSearch.kt) copies `GotoActionModel.collectActions` and `GroupMapping.getPathName`:
  - Every path to an action is named by the popup groups on it, joined with " | " (`Code | Folding`).
  - Under `Other.KeymapGroup`, every group is named, the root too (`Other | Version Control`).
  - An action under both roots keeps the main menu's names.
  - "Name (3)" is named "Name".
  - A child given only by id (`ActionReferenceModel`) is looked up among the registered actions.
- The row's location is the first path's name. IntelliJ shows the first path whose groups are all visible in the context (`updateBeforeShow`); Ideate doesn't ask for the groups' state. To compare in step 8.
- The walk needs the backend to answer `getChildren` for `MainMenu`. This is not live-checked yet; step 5 shows it. If JetBrains Client builds `MainMenu` on the frontend, the backend may answer with nothing, and the rows go without locations.
- Test: `group names are the popup groups on the path, the main menu's first` (`ActionSearchTest`, now 11).

**fable's notes on bb6bcf6, for step 5.**
- `searchActions` can't drop an old query. Step 5 gives each query a serial and stops sending a stale query's remaining updates (`updateAll` checks before each request). It ignores a late answer, and waits for the same debounce as the other tabs before the first update.
- Known ceiling: only the first 50 matches by registered state are updated. If those 50 are all disabled while an enabled match sits at place 51, the tab shows the disabled ones (the "include disabled" switch turns on by itself) and not the enabled one.

## Addendum 2026-12-01 03:05 IST: steps 5 and 6 (first part), first live run

**Built.**
- `SearchEverywhere` sends the Actions tab to a new `ActionSearchBackend` (`ClientSession.searchActions`, `runFoundAction`) in place of the backend provider, and the "not available" message is gone. The All tab doesn't show action rows yet.
- Each query carries the popup's `generation` as its serial. `updateAll` stops sending updates for a query once it is no longer current, and a late answer is dropped. Test: `actionsTabSearchesOnTheClientDropsOldAnswersAndRunsAfterClosing`.
- No debounce. fable asked for "the same debounce the other tabs use", but Ideate's other tabs have none. JetBrains Client has none for the query either: `SeTabVm` cancels the older search (`mapLatest`), and its only `delay(300)` is for back pressure. The serial plays that cancelling part.
- Choosing a row closes the popup, then runs the action in `GoToAction` with the selected editor's context (`runFoundAction`).
- Row (`SeActionItemPresentationRenderer` in `SearchEverywherePopup.kt`): icon, text, grey location, shortcut on the right, text dimmed (`Islands.textDisabled`) when disabled. A toggle shows "ON"/"OFF" as text for now; IntelliJ draws an `OnOffButton`.
- `groupWalkStarted` is reset where `actionMenus` is replaced (fable's note on f0ce1c0). When the walk answers, the open Actions query runs again, so its rows get their locations (`SearchEverywhere.refreshActions`).

**Found live, and fixed.** `getChildren` answers `CodeMenu`, `GoToMenu`, `BuildMenu`, `WindowMenu` and `HelpMenu` with an empty list (no error). `childrenOf` now falls back to `expandGroup` for a group whose `getChildren` is empty, and takes each listed group's children under its own id.
- Before the fallback: 154 groups read in 173 ms, 305 actions named, Reformat Code unnamed.
- After: 329 groups read in about 325 ms, 923 actions named, `ReformatCode → [Code]`.
- fable's question (1): that is once per session, and it doesn't hold up the first rows.
- Since `expandGroup` lists only what is visible in the context, those five menus' names follow the context of the first query.

**Live run** (own backend `be33` on 5994, demo project, Ideate from this worktree, driven through the agent MCP):

| Query | Rows (text, location, shortcut) |
|---|---|
| `refo` | Reformat Code, Code, ⌥⌘L; Reformat File..., Code, ⌥⇧⌘L; Build a Repomap for a Project Using All References; Build a Repomap for a Project Using Imports; Introduce Parameter Object..., Refactor \| Extract/Introduce; Replace Method With Method Object..., Refactor \| Extract/Introduce |
| `soft-wrap` | Soft-Wrap, View \| Active Editor, OFF |
| `push` | Push..., Git \| Git, ⇧⌘K; Push Members Down..., Refactor; Prefill Recent Push Targets; Update Force-Pushed Branch; Share Project on GitHub, Git \| Git \| GitHub |

Enter on Reformat Code closed the popup, and the log shows `Running ReformatCode`, then `ReformatCode ran`.

**Open, for step 8 against JetBrains Client:**
- the doubled `Git | Git` location;
- whether the last two `refo` rows (GROUP matches) show there;
- a disabled action (every `push` row was enabled, since the demo project has Git).

**Still to do in step 6:** the "Include disabled actions" check box, an on/off switch drawn in place of the text, and the All tab's action rows.

## Addendum 2026-12-01 03:13 IST: a chosen row goes to Ideate's own handler first (fable's note on 20bead3)

- A chosen row no longer goes straight to the backend. The popup closes and the id goes into `SessionState.chosenAction`. `ClientScreen` takes it in a `LaunchedEffect` and runs `rootKeys.perform` first, as a shortcut does (`KeymapDispatcher.run`). `runFoundAction` runs only when no Ideate handler takes the id. Waiting for the next composition means `rootKeys` sees the popup closed, so "Go to File…" can open it again.
- Live, the tab had no row for Ideate's own actions. In JetBrains Client `Activate…ToolWindow`, `GotoFile`, `GotoClass`, `GotoSymbol` and `SearchEverywhere` are frontend actions, so the backend never registers them. "terminal" showed only Docker's "Create Terminal", and Enter ran it on the backend.
  - `ActionSearch.clientActionsShown` now adds them: one row per tool window Ideate shows (its title and icon, group `View | Tool Windows`), and the four Go to actions (IntelliJ's ActionsBundle texts, group `Navigate`).
  - They are never sent to the backend's `update` and are always enabled.
- Live (be33, 5994):
  - "terminal": `Terminal  View | Tool Windows  ⌥F12` first; Enter opened Terminal in Ideate with the focus, and nothing went to the backend.
  - "go to file": `Go to File…  Navigate  ⇧⌘O`; Enter opened the Files tab.
  - "project": `Project  View | Tool Windows  ⌘1` first; Enter opened the Project window.
- Not covered: actions that Ideate's editor takes itself (`KeyContext.perform` of the editor view). They run on the backend with the editor's context, as before. Frontend-only actions Ideate doesn't have (no handler, and the backend doesn't register them) don't show. Nothing to do there.
- Open for step 8: "project" also lists groups such as "Project View Popup Menu" and "Project View Popup Menu Run Group". IntelliJ leaves out only groups marked `searchable="false"`, and `ProjectViewPopupMenu` isn't marked, so JetBrains Client may list them too.

## Addendum 2026-12-01 03:18 IST: step 6, the row as JetBrains Client draws it, the switch and the check box

- The row now follows `SeActionItemPresentationRenderer`:
  - the icon, then the name, then the shortcut just after the name (smaller, bold, grey), then the group on the right;
  - a toggle reads "group: text" (`getName`), e.g. `View | Active Editor: Soft-Wrap`, with its switch on the right instead of the group;
  - colours as `GotoActionModel.defaultActionForeground`: the selection's foreground when selected; when disabled, grey text (`Component.infoForeground`), with icon and shortcut dimmed (`Label.disabledForeground`).
- The switch copies `OnOffButton`'s `DefaultOnOffButtonUI`: a rounded box in `ToggleButton.onBackground`/`offBackground`, a square knob in `ToggleButton.buttonColor`, and "ON"/"OFF" beside it. Islands' `INTELLIJ_DEFAULTS` gained the five `ToggleButton.*` defaults from `OnOffButton`, for themes that leave them out. "ON", "OFF" and "Include disabled actions" are more texts for row 50.
- "Include disabled actions" (`SeActionsFilterEditor`) is at the end of the tab header, on the Actions tab only. A click searches again; the box ticks itself when nothing enabled matched.
- Live (be33): "stop" lists toggles with ON/OFF switches and groups aligned on the right. With the box ticked, the disabled "Stop ⌘F2  Run" comes first: it is an exact match, and a better match comes before an available one, as in `compareWeights`.
- Left: the All tab's action rows.

## Addendum 2026-12-01 03:21 IST: step 6, the All tab's action rows

- The All tab runs the action search next to its backend search. It shows enabled actions only (the All tab has no check box), at most 15 of them (`ALL_TAB_ACTIONS`), after the backend's rows. A backend row that arrives later goes in among the backend rows, and the action rows stay last.
- 15 is a best guess: the old popup's per-provider limit (`SearchEverywhereUI.MULTIPLE_CONTRIBUTORS_ELEMENTS_LIMIT`). The new code shows no limit for the All tab. "Actions after the backend's rows" also needs checking (`search-everywhere-tabs.md` item E). Both are for step 8.
- `refreshActions` runs the All tab's query again too once the group names arrive, so its action rows get their groups. This asks the backend providers again as well.
- Live (be33), All tab, "main": `main(String[]) of Main`, `Main`, the text match `public static void main(String[] args) {  Main.java 2`, then the actions: Main Menu, Main Toolbar, Add Action to Main Toolbar, Customize Main Toolbar, Remove Actions From Main Toolbar, and Move Caret to Matching Brace ^M (Navigate | Navigate in File).

## Addendum 2026-12-01 03:34 IST: step 8, JetBrains Client next to Ideate

My own JetBrains Client on be33 (port 5994), Help > Find Action, compared with Ideate's Actions tab on the same backend.

| Query | JetBrains Client | Ideate |
|---|---|---|
| refo | Reformat Code, Reformat File… ⌥⇧⌘L (Code), Reset Font Size rows, settings options, the Repomap rows, Introduce Parameter Object… (Refactor \| Extract/Introduce) | Same order and groups, without Reset Font Size (a frontend action) and without the settings options |
| push | `Push… ⇧⌘K` with no group; Push Members Down… (Refactor) | `Push…  Git \| Git` |
| terminal | `Terminal ⌥F12` with no group | `Terminal  View \| Tool Windows ⌥F12` |
| project | New Project… first, Project ⌘1 second; the "Project View Popup Menu" groups are listed; Close Project ⌥⌘W (File) | Project first (the client row Ideate adds); the rest matches |
| refo, box ticked | disabled rows grey, without a group | disabled rows grey, with their group |

Findings:
- **The switch is a blue pill.** The live client (new UI) draws toggles with the new-UI switch, not `OnOffButton`'s ON/OFF box. Ideate's `OnOffSwitch` must change to the pill. "ON" and "OFF" then drop off row 50's list.
- **Groups: show a path only when all its groups are visible.** Push… has a path through `Git` popups that are hidden in this project, so the client shows no group; Ideate shows `Git | Git`. This is `GotoActionModel.ActionWrapper`'s group check in `updateBeforeShow` (the first path whose groups are all visible). Ideate would need `update` answers for the groups too.
- **Frontend actions show without a group.** Terminal (a tool window) has no location in the client. Ideate's client rows should drop `TOOL_WINDOWS_GROUP`. Go to File was not checked in the client (another app's dialog was over the screen).
- **Disabled rows show no group** in the client. Same cause as Push… most likely (the group check), so it goes with that fix.
- **Order for "project":** the client puts New Project… before Project ⌘1; both are name matches, so the tie is on text. Ideate's client row is put in a way that ranks first. Check once client rows have no group.
- **Not in Ideate, left as is:** settings options (the client lists `OptionDescription` rows from the frontend settings), Reset Font Size and other frontend-only actions Ideate has no handler for, the footer with the description and "Assign Shortcut ⌥↩", and the match highlight in the selected row. These are new pending rows.
- The "Project View Popup Menu" groups do show in the client, so the step 5 open item is closed: Ideate is right to list them.

## Addendum 2026-12-01 03:39 IST: step 8 fixes, the pill switch and tool windows without a group

- The toggle's switch is now the new UI's `DarculaOnOffButtonUI` (the `toggleOn.svg`/`toggleOff.svg` shapes on a 32 x 22 canvas): a 26 x 16 pill, a 10 dp dot on the right when on, an 8 dp ring on the left when off. Colours come from the theme's `ColorPalette.toggle-{on,off}[-disabled]-{bg,border,notch}` keys, which all eight themes set (e.g. `toggle-on-bg = #3871E1`). The `ToggleButton.*` defaults and the "ON"/"OFF" texts are gone, so they are not row 50 texts any more.
- A tool window's `Activate…ToolWindow` row has no group now ("Terminal ⌥F12", as in the client). The Go to rows keep `Navigate`: not checked in the client, best guess.
- Live (be33): "stop" shows the pills, on and off; "terminal" shows `Terminal ⌥F12` with no group, then Create Terminal.
- Still open, as pending rows: a group path only when all its groups are visible (Push… shows `Git | Git`, disabled rows show a group); the footer (description, "Assign Shortcut ⌥↩"); the match highlight in the selected row; settings options; frontend-only actions such as Reset Font Size.

## Addendum 2026-12-01 03:46 IST: the All tab in JetBrains Client (fable's question on step 8)

Same backend, JetBrains Client, Navigate > Search Everywhere, All tab:

| Query | JetBrains Client, top to bottom |
|---|---|
| main | Maintenance, Main Menu, Main Toolbar (actions), Main.java (file), Mark File Dirty in VCS (action), main live template, maina live template (Settings options) |
| refo | Reformat Code (Code), Reformat File… ⌥⇧⌘L (Code), Reset Font Size in All Editors (View), Reset Font Size, then options: Reformat code (Settings > Commit), Reformat block (Settings > Smart Keys), Reformat table (Settings > Intentions) |

- The client mixes actions in among the other results by weight: an action that matches better comes before a file. It doesn't put them in a block after the backend's rows.
- Seven rows show in both, above the preview pane. I didn't scroll, so whether more rows load below is not known yet.
- On "main" no class or symbol row (`Main`, `main(String[])`) showed in the first seven, where Ideate shows them first.
- Ideate's All tab (15 enabled actions after the backend's rows) differs. This is pending row 93.

## Addendum 2026-12-01 03:54 IST: row 86, completion matches with IntelliJ's own matcher

- `Completion.kt` `matchedIndices` (the filter for items the backend hasn't ranked yet, and the blue letters in the popup) now builds the matcher as `CamelHumpMatcher` does: `NameUtil.buildMatcher("*" + prefix)` (middle matching; `ide.completion.middle.matching` is on by default; a `.` becomes `". "`), with `MatchingMode.FIRST_LETTER` (`CodeInsightSettings.COMPLETION_CASE_SENSITIVE` defaults to `FIRST_LETTER`). The blue letters are the matcher's `match(name)` fragments.
- Best guess: the protocol doesn't say whether an item is case-sensitive (`LookupElement.isCaseSensitive`), so every item also gets `prefixMatchersInternal`'s second try for case-insensitive items: the same pattern with `IGNORE_CASE`. "gre" then paints `Greeting` too. The backend's matched set still decides what shows once it has answered.
- Left out: typo tolerance (`typoTolerant`, off for the normal completion pass) and the leading-`_` first-letter rule.
- Live (be33): "gre" → `greeting` with "gre" blue; "ild" → `builder` with "ild" blue. With the old code, "ild" painted no letters, because the old matcher only matched from the start.
- Seen in passing, not from this change: in the first Ideate run, the completion items showed the Java file icon instead of the variable icon. After a restart they showed "V", and the old code showed "V" too. Pending row 95.

## Addendum 2026-12-01 04:12 IST: row 90, a location only from a path whose groups are all visible

- IntelliJ (`ActionAsyncProvider.wrapActionOrNull` → `GroupMapping.updateBeforeShowSuspend`) updates each group on a matched action's paths in the same context and shows the first path whose groups are all visible, named with the updated texts. When no path is visible, the row has no location. `ActionWrapper.getGroupName` also drops the location of a group action whose text equals it.
- Ideate now keeps the walk's paths as groups (`GroupPath`, `groupPaths`), not just names. `searchActions` asks `update` for the candidates' path groups in the same round as the candidates (`pathGroupIds`), and `ActionSearch.location` picks the first fully visible path. Group names for matching (`MatchMode.GROUP`) still come from the registered texts, as `getAllGroupNames` does.
- Live (be33): "refo" is unchanged (Reformat Code and Reformat File… under Code, Introduce Parameter Object… under Refactor | Extract/Introduce). "push": Push… went from `Git | Git` to `Git`. Its first path, Main Menu > Git > `Vcs.MainMenu` > … > Git > …, is hidden, because `VcsMainMenuActionGroup` hides itself when Git is the single VCS. Its second path, Main Menu > Git > `Git.MainMenu`, is visible.
- Still different: JetBrains Client shows no location for Push…. `Git.MainMenu` (Push's second path) is declared in the git plugin's **backend** module (`intellij.vcs.git.backend.xml`, `add-to-group VcsGroups`). JetBrains Client's `GotoActionModel` walks the frontend's `DefaultActionGroup` children, so a group that only the backend adds is most likely not under the frontend's `VcsGroups`. The protocol gives Ideate no way to tell such groups apart: `remoteBehaviour` is null on every group the walk returns. Left open in pending row 90.

## Addendum 2026-12-01 04:16 IST: row 93, the All tab puts action rows in among the others by weight

- JetBrains Client (`SeResultListModel`, `resultListEventHandlingUtils.kt` `indexToAdd` → `shouldInsertAbove`) puts each arriving row before the first row it beats. The order is the provider priority first (only the pinned providers, such as the calculator and top hits), then an exact match (registry `search.everywhere.exact.match.priority`, off by default), then `SeComposedWeight`. There is no per-provider count limit in `SeTabVm`. `ESSENTIALS_ENOUGH_COUNT = 15` only times the throttling.
- An action row's weight is its match degree alone: `ActionSearchEverywhereContributor` sends `FoundItemDescriptor(element, element.matchingDegree)`, the degree from `calcElementWeight`, as the `matchWeight` component.
- Ideate: `ActionRow.weight` carries that degree, and `ActionItemRow.weight` is `{(0, matchWeight): degree}`. The All tab inserts each enabled action row with `insertByWeight`, as the backend's rows already are. The 15-row cap (`ALL_TAB_ACTIONS`) is gone.
- Live (be33), All tab, "main": main(String[]) of Main, Main, Main Menu, Main Toolbar, Add Action to Main Toolbar, Customize Main Toolbar, Remove Actions From Main Toolbar, the text match `public static void main(String[] args) {`, Move Caret to Matching Brace. The text match now sits among the actions by weight, not after all of them.
- Still different from the client, and not from the merge: the client shows Maintenance (most likely a frontend action Ideate doesn't have), and the file Main.java where Ideate shows the class Main and the symbol main(String[]). The client's first seven rows had no class or symbol row. Which providers the client's All tab asks, and how it removes duplicates (the class and its file), is left in pending row 93.

## Addendum 2026-12-01 04:28 IST: row 95, completion icons on the first run

What was checked, on my own backend (port 5994, own config), typing `gre` on line 5 of `Main.java`:

| Client | First completion after the backend starts | Later completions |
|---|---|---|
| Ideate | `greeting` shows the Java file icon | `greeting` shows the variable icon "V" |
| JetBrains Client (own config, system, log and plugins folders) | `greeting` shows "V" | "V" |

- The first-run `NewItems` blob that Ideate got (kept in `CompletionTest`) holds the icon path `expui/fileTypes/java.svg` and nothing else for that item. So the backend really sent the file icon to Ideate; Ideate's icon cache does not mix paths.
- The items have `hasExpensiveRenderer = false` (none of 79 class items had it either). Handling `ExpensivePresentations` and calling `scheduleExpensiveRendering` changed nothing, so that path is not the cause. The change was not kept.
- Still open: why the backend's first answer to Ideate holds the file icon while JetBrains Client shows "V". A likely cause is an icon the backend works out lazily (a deferred icon), which on the first run is still the file's icon when it is serialised; JetBrains Client may get a later update or ask for it in a way Ideate does not. The sender code is closed source, so this needs a protocol trace of JetBrains Client on a fresh backend. Parked, low priority: it shows once per backend start and corrects itself.
- Protocol gap, noted for later: `scheduleExpensiveRendering(requestId, completionItemId)` and the `ExpensivePresentations` event are not handled. Add them when an item with `hasExpensiveRenderer = true` is seen.

## Addendum 2026-12-01 04:38 IST: emulator typing check for the completion matcher (dc5ce33, ed6512e)

Asked for after the matcher change (rows 18 and 19 are about typing on the phone). Checked on the Pixel 3a emulator (API 34, `Pixel_3a_API_34_runtime`, no window) against my own backend on port 5994 through `adb reverse`. Line 5 of `Main.java` was empty, `S` typed and the popup left to open (3 s), then `tringBuil` sent in one burst with `adb shell input text`, so the popup filters a full class list on every key. Frame times come from `dumpsys gfxinfo`, reset just before the burst.

| Build | Runs | Frames | 50th percentile | 90th percentile | Slow UI thread |
|---|---|---|---|---|---|
| main (with ed6512e) | 6 | 17–27 | 23–65 ms | 48–81 ms | 6–16 |
| 4fd6456 (before dc5ce33) | 3 | 18–22 | 30–48 ms | 48–81 ms | 6–11 |

- The ranges overlap; the run-to-run noise on the emulator is larger than any difference. So the matcher change adds no typing lag I can measure there. Both builds ended with the same popup (`StringBuilder`, blue letters on `StringBuil`).
- Most frames miss the deadline in both builds; that is the emulator's rendering, not this change.
- The autopopup opened on every typed letter at the start of a statement. In `gre Strin`, `Strin` is in a variable-name position, so "No suggestions" there is right (as in IntelliJ).
- Not checked: the real phone (rows 18 and 19 stay with the user).

## Addendum 2026-12-01 04:59 IST: row 92, the action-search part

- **Frontend-only actions:** JetBrains Client lists its frontend actions, such as Reset Font Size, that the backend never registers. Ideate has no handler for them. Ideate now lists the 122 distinct `Kind.ITEM` labels of `MainMenuClientItems` (the main menu items it already shows greyed) as disabled client actions (`FRONTEND_ONLY_CLIENT_ACTIONS`, ids `ideate.frontendOnly:<menu>/<submenu>/<label>`). Their group is the submenu, else the top-level menu.
  - They show with "Include disabled actions", or when nothing enabled matches.
  - A row whose text the backend's actions already have (for example "Close Project", or "Plugins…" against "_Plugins...") is left out, so each action has one row.
  - Choosing one logs "… is not supported in Ideate" and sends nothing to the backend.
  - Checked live: "reset font" showed "Reset Font Size in All Editors" (View, greyed) above the backend's own disabled "Reset Font Size in Terminal", with "Include disabled actions" ticked by itself. Before: only the Terminal row.
  - Still different from JetBrains Client: there these rows are enabled and run. Each needs a handler in Ideate first; a handler makes the row an ordinary client action.
- **Settings options, parked:** JetBrains Client's `OptionDescription` rows come from `SearchableOptionsRegistrar` and `OptionsTopHitProvider` on its own settings: an index read from its own jars, plus its frontend Settings pages. Ideate has neither the index nor a Settings window to open at an option, so this waits for a Settings window in Ideate.

## Addendum 2026-12-01 05:00 IST: row 92, choosing a frontend-only row

Fable's review: choosing a greyed frontend-only row now shows the status bar notice "<label> is not supported in Ideate yet", in the same words and through the same `Notice` the main menu's unsupported items use. The popup closes first, as it does today for a disabled backend row: that one closes and the backend's "disabled" answer is only logged. So the notice is the one difference, and it is what tells the user why nothing ran. The label comes from the row's text, not from the id, because labels can hold "/" ("Data Source from File/Folder").

## Addendum 2026-12-01 05:03 IST: row 91, the match highlight

IntelliJ's rule (`SeActionItemPresentationRenderer.speedSearchRange`, platform/searchEverywhere/frontend): only the selected row gets a highlight, and it covers one range, the first place the whole query appears in the row's name, ignoring case (`StringUtil.indexOfIgnoreCase`). It is painted with speed search's highlight. A query that matched by words or initials ("refo co" for Reformat Code) highlights nothing. Ideate now does the same: `actionNameMatch` in SearchEverywherePopup.kt, painted by the existing `matched` (on `SearchMatch.startBackground`, in black, as the other tabs do). Checked live: "reset font" highlights "Reset Font" in the selected "Reset Font Size in All Editors". Test: `ActionNameMatchTest`. The footer (the description and "Assign Shortcut ⌥↩") stays with ui.

## Addendum (2026-12-01, 08:03 IST): plan for the footer (row 91)

**What IntelliJ shows.** `SePopupContentPane.createExtendedInfoComponent` builds an `ExtendedInfoComponent` (lang-impl, searcheverywhere/footer/ExtendedInfoImpl.kt) under the result list. For the selected Actions row it shows:

| Part | Source | Example ("Reformat Code" selected) |
|---|---|---|
| left text | the action's template description (`createActionExtendedInfo`: `templatePresentation.description`), shortened to 80 characters with "…" (`StringUtil.shortenTextWithEllipsis(text, 80, 0)`), full text as tooltip | "Reformat code" style description, or an empty line |
| right link | `AssignShortcutAction`: "Assign Shortcut" (`LangBundle label.assign.shortcut`), tooltip "Press ⌥↩ to assign a shortcut" | Assign Shortcut |
| right shortcut | the first keyboard shortcut of `ShowIntentionActions`, in `ContextHelp.FOREGROUND` (`Label.infoForeground`) | ⌥↩ |

**Look:**
- Panel: `BorderLayout`, opaque, background `Popup.Advertiser.background`, insets `Popup.Advertiser.borderInsets` (new UI default 6 top/bottom, 20 left/right).
- Text: the label font plus `Popup.Advertiser.fontSizeOffset` (default −2), in `Popup.Advertiser.foreground`.
- With nothing to say, the text is `<html><br></html>`, so the panel always keeps one line's height.

**Assign Shortcut, parked.** In JetBrains Client the link opens the frontend's own keymap dialog (`ActionSearchEverywhereContributor.showAssignShortcutDialog`), which edits the client's keymap. Ideate has no keymap editor, and its shortcuts come from the backend's keymap. A link that does nothing would mislead, so Ideate shows the description only, and the link waits for a keymap editor (new pending row). Showing only the description adds no new UI text for row 50's list: the description comes from the backend.

**Names:**
- **session/ActionSearch.kt:** `ActionRow` gets `description: String? = null`, filled from the action's `presentation.description` (the same value `actionMatches` already reads). Blank → null.
- **ui/SearchEverywherePopup.kt:** an `ActionFooter(description: String?)` row under the result list, shown on the Actions tab only.
  - It is always one line high, with an empty text when the selected row has no description or nothing is selected.
  - Padding 20 dp left/right and 6 dp top/bottom; colours from `Popup.Advertiser.background` and `Popup.Advertiser.foreground`; the font 2 sp smaller than the list's.
  - The text is shortened to 80 characters with "…" as IntelliJ does (a small `shortenWithEllipsis`), on one line.
- **Test:** `ActionFooterTextTest`: an 81-character description becomes 79 characters + "…"; a short one is unchanged; null stays empty.

## Addendum (2026-12-01, 09:07 IST): footer sizes, corrected (row 91)

The earlier addendum's sizes were the code defaults. The Islands themes set their own (ManyIslandsDark.theme.json): `Popup.Advertiser.borderInsets` 8,12,8,12 and `Popup.Advertiser.fontSizeOffset` −1 (expUI Dark also −1). So the footer uses padding 12 dp left/right and 8 dp top/bottom, with the font 1 sp smaller than the list's, until theme numbers are read (row 75, docs/plans/theme-numbers.md). Mark those constants `ponytail:` with row 75.

## Addendum (2026-12-01, 09:21 IST): footer built (row 91)

`ActionRow.description` (blank → null) and `ActionFooter` under the list on the Actions tab are built as planned, with `shortenWithEllipsis` and `ActionFooterTextTest`. Live with `reformat`:
- "Reformat Code" selected: the footer reads "Reformat code".
- "Reformat File..." selected: one empty line, because the backend sends no description for it.
- `xyzzy` ("Nothing found."): one empty line.

Assign Shortcut is left out, as planned: pending row 107.

## Addendum 2026-12-02 02:21 IST: row 93, which providers the client's All tab asks, and the recent-file rule

Read in `SeAllTabFactory`, `SeTabDelegate.getItems` and `initializeProviders`, `SeResultsAccumulator`,
`resultListEventHandlingUtils.kt` (`SeResultList.prioritizedProviders`, `indexToAdd`, `shouldInsertAbove`, `handleEvent`),
`SeEqualityChecker`, `JavaClassAndFileEqualityProvider` and `RecentFilesSEContributor`.

- **Providers:** the client's All tab asks the wildcard, gathered as Ideate's `SortedProviderIds.allTab` already does. The
  backend's providers go in one remote call, whose `SeEqualityChecker` decides duplicates; the client's own providers
  (its actions provider and its top hits) run locally with a second checker. So the backend rows Ideate gets are the
  ones the client gets.
- **Duplicates, seen live** (own backend, "main" with Long.java selected and Main.java open; a temporary log of each
  item): Recent Files sends `Main.java` (match 11001), then Classes sends `Main` (11002) with `uuidsToReplace` naming
  the recent file (`JavaClassAndFileEqualityProvider`: a class and its own file are one result, the higher weight wins).
- **What the client does with that, and Ideate did not:** `SeResultsAccumulator.filterOutRecentFilesToReplaceIfNecessary`
  (advanced setting `search.everywhere.recent.at.top`, on by default) never lets a recent file be replaced: when every
  replaced row it has seen is a recent file the new item is dropped, otherwise only the other rows are replaced. And
  `prioritizedProviders` pins Calculator, Autocompletion, Commands, Recent Files, top hits (client), top hits (host)
  above all other rows, in that order, before weights count. A replacement takes the place of the first replaced row
  still in the list (`handleEvent`), not a place by weight.
- **Built:** `keepingRecentFiles`, `providerPriority`, `insertByWeight(…, priorityOf)` and `replaceOrInsert` in
  `SearchEverywhere.kt`; tests in `SearchEverywhereTest` (the recent-file test fails without the rule). Live: the All
  tab for "main" now starts with `Main.java` (src) and has no separate `Main` class row, as the client's list had
  `Main.java` and no class row. Before: `main(String[])` and the class `Main` first, no `Main.java`.
- **Why the selected file matters:** `RecentFilesSEContributor` leaves out the files selected in editors. With
  Main.java selected, no recent row comes and the backend keeps the class, in both clients.
- **Still different, not fixed:** "Maintenance" and the other frontend-only actions (row 92); the client freezes the
  rows already shown (`frozenCount`), so a recent file that arrives late lands below them (the client showed
  `Main.java` fourth), where Ideate puts it first; `pendingReplacementElementUuids` (a replaced row that arrives after
  its replacement) is not kept. Whether the client's symbol row `main(String[])` was only further down is not known:
  its first seven rows were seen, and its windows can't be read here now.

## Addendum 2026-12-02 02:34 IST: replaced-before-arrival and frozen rows (row 93, item 5)

Both "still different" points above that the sources settle are now built, read from `SeResultList` and
`SePopupContentPane` (263.7307.200); no client run was needed.

- **A row replaced before it arrives:** the client keeps `pendingReplacementElementUuids`: a `uuidsToReplace` entry not
  yet in the list is remembered, and that item is dropped when it comes. Ideate: `pendingReplaced` in `SearchEverywhere`,
  cleared on each new search. Test `aRowReplacedBeforeItArrivesIsNotShown` (fails without the rule).
- **Rows already on screen stay put:** 800 ms after a search starts (`DEFAULT_FREEZING_DELAY_MS`) the client freezes the
  top rows; after each batch the count is `round((scroll + visible height × 1.1) / row height)` (`updateFrozenCount`,
  `DEFAULT_FROZEN_VISIBLE_PART`), and a later item is placed only below them. Ideate: the popup reports
  `rowsToFreeze` from the list state with `List.rowHeight`; `insertByWeight(…, frozen)` searches from that row.
  Test `aLaterRowGoesBelowTheFrozenRows` (fails without the rule).
- **Not copied:** the client's exception that lets an exact match go to the very top past frozen rows (marked
  `ponytail:` in `insertByWeight`). Add it if a late exact match shows up below the fold.

## Addendum 2026-12-02 02:42 IST: a tab's first batch is frozen at once

`SeResultListModel.addFromThrottledEvent` (line 68): on a tab other than All, the first
`ThrottledAccumulatedItems` of a search (`throttlingUtils.kt`: everything that came in 900 ms, or the first 15
items) is shown sorted and then frozen whole (`shouldFreezeImmediately`, "results flicker on every typed symbol
otherwise"); later items come one by one below it. Ideate gets items one at a time, so it freezes the rows it has
when the 15th arrives or when the first item after 900 ms arrives (`batchFrozen`, `freezeBatch` in
`SearchEverywhere`). Test `aTabsFirstBatchIsFrozenAtOnce` (fails without the rule). ponytail: the
essential-providers throttle (`throttleUntilEssentialsArrive`, other delays) is not copied.

## Addendum (2026-12-02, 03:08 IST): row 29 list brought up to date; Text tab toggles

Row 29's open items, in order:

1. **Text tab toggles** (this addendum, done in Ideate).
2. **Text tab header:** the scope chooser and the file type filter (`SeTextFilterEditor.getHeaderActions`: `SeScopeChooserActionProvider`, `JComboboxAction`, plus `PreviewAction`).
3. **Files, Classes and Symbols header:** the scope chooser and the type filter (`SeTargetsFilterEditor`, `SeScopeChooserActionProvider`, `SeTypeVisibilityStateHolder`).
4. **The "more" row:** `SeResultListMoreRow` and `SeResultListModel.removeLoadingItem`.
5. **Recent files for an empty query:** still to check what the client does (`SeTabDelegate`, `RecentFilesSEContributor`; the backend side is `SeRecentFilesProvider.collectItems`, which hands the pattern to `SeRecentFilesGotoItemProvider`).
6. **Double ⇧ on a real keyboard:** needs the user to try it.

The old "groups" item is dropped: the split Search Everywhere has no All-tab group headers. Its list rows are only `SeResultListItemRow` and `SeResultListMoreRow` (frontend/src/ui/SeResultListItem.kt, `sealed interface SeResultListRow`). There is no separator or group-title row.

### Text tab toggles

- **JetBrains Client:** `SeTextFilterEditor.getSearchFieldActions()` returns `caseSensitiveAction`, `wordAction` and `regexpAction`. These are `TextSearchRightActionAction.CaseSensitiveAction`, `WordAction` and `RegexpAction` (lang-impl `com/intellij/find/impl/TextSearchRightActionAction.kt`). Their texts are `FindBundle` `find.popup.case.sensitive` (`Match &case`), `find.whole.words` (`&Words`) and `find.regex` (`Rege&x`). Their icons are `AllIcons.Actions.MatchCase`, `Words` and `Regex`. In the New UI, `PlatformIconMappings.json` maps the plain, hovered and selected icon of each to one file: `expui/inline/matchCase.svg`, `expui/inline/exactWords.svg` and `expui/inline/regex.svg`. The tooltip is `getTooltip()`, which is the text and the first shortcut.
- **Shortcuts:** `SePopupContentPane.registerMnemonicShortcut` registers each action's mnemonic through `KeymapUtil.getShortcutsForMnemonicCode`. That gives Alt+C, Alt+W and Alt+X. On a Mac it gives Ctrl+Alt (⌃⌥) plus, with `ide.mac.alt.mnemonic.without.ctrl`, Alt alone.
- **State:** each toggle sets `filterValue = filterValue.cloneWithCase/Words/Regex(it)`. That sends `SeTextFilter.toState()`, with the keys `TEXT_FILTER`, `MATCH_CASE`, `WORDS` and `REGEX` (plus `SELECTED_SCOPE_ID` and `SELECTED_TYPE`), and the search runs again. The toggle also writes `FindManager.findInProjectModel` (`isCaseSensitive`, `isWholeWordsOnly`, `isRegularExpressions`). `SeTextTab.getTextSearchOptions` reads the model back when the next popup opens, so the toggles stay set between popup openings for the project, and they are shared with Find in Files.
- **Ideate:** `SearchTab.filter(TextOptions)` sends the three flags, for example `{"TEXT_FILTER":["true"],"MATCH_CASE":["true"],"WORDS":["false"],"REGEX":["false"]}`. `SearchEverywhere.textOptions(…)` keeps them for the project session, copies them into `SearchPopup.textOptions` and searches again. `open` starts each popup with the kept toggles. `SearchEverywherePopup.TextToggles` draws three `IconButton`s after the clear icon on the Text tab only, filled when on, with a `HelpTooltip` that shows the name and the shortcut. Alt+C, Alt+W and Alt+X (with or without Ctrl) flip them. Ideate does not share them with a Find in Files dialog, because it has none.

## Addendum (2026-12-02, 03:28 IST): row 29 item 2, Text tab scope and type filters

**Client behaviour.** `SeTextFilterEditor.getHeaderActions()` (frontend/src/tabs/text/SeTextFilterEditor.kt:78) is `scopeFilterAction`, `typesFilterAction`, `PreviewAction()`; Preview is a separate item.
- Scope: `SeScopeChooserActionProvider(scopesInfo)` (frontend/src/tabs/target/SeScopeChooserActionProvider.kt) lists `SearchScopesInfo.scopes` (platform/scopes SearchScopeData.kt), separators as lines, and sets `SeTextFilter.cloneWithScope(scopeId)`. The editor starts from `scopesInfo.selectedScopeId` (SeTextFilterEditor.kt:35) and passes no `onPersistScope`.
- Where the scopes come from: `SeTextTab` gets them with `delegate.getSearchScopesInfos()` (SeTextTab.kt:25), that is `SeRemoteApi.getSearchScopesInfoForProviders(projectId, session, dataContextId, providerIds, isAllTab)` (shared/src/impl/SeRemoteApi.kt:94). The backend builds them in `ScopeChooserActionProviderDelegate`; each id is `generateScopeId` = a random UUID + `_` + the name (SeTargetItemsProvider.kt:855), so ids belong to the session's providers. Example: `7a6fe1f7-…_Project Files`.
- What is kept: the backend keeps the last scope in `TextSearchContributor`'s `SE_TEXT_SELECTED_SCOPE` project key (TextSearchContributor.kt:217-229) and returns it as `selectedScopeId` next time. The type is `FindSettings.fileMask` on the frontend (SeTextFilterEditor.kt:36, `changeType`).
- Types: `JComboboxAction` (lang-impl find/impl/JComboboxAction.kt) is an editable combo box, 125 wide: "All file types" (`se.text.header.action.all.filetypes`) then `FindSettings.recentFileMasks` reversed. `LangFindSettingsImpl` fills those from the backend's `IdeLanguageCustomizationApi.getPrimaryIdeLanguagesExtensions()` (an `@Rpc` API), adding properties/jsp for java and xml/html/css when there is no sql.
- The filter: `SeTextFilter.toState` puts `SELECTED_SCOPE_ID` and `SELECTED_TYPE` only when set (shared/src/providers/SeTextFilter.kt:25-26); `SeTextItemsProvider.collectItems` applies them (shared/src/providers/text/SeTextItemsProvider.kt:90-115).

**RPC used.** Two calls over the same Fleet RPC as the search: `SeRemoteApi.getSearchScopesInfoForProviders` (added to `SearchApi`), and `com.intellij.find.impl.IdeLanguageCustomizationApi.getPrimaryIdeLanguagesExtensions` (new `LanguageCustomizationApi`, asked once and kept). Live: `[java, kt, kts]`, so the list is `*.java, *.kt, *.kts, *.properties, *.jsp, *.xml, *.html, *.css`. The scopes on alpha: All Places, Project Files (selected), Project and Libraries, …, Open Files, Module 'alpha', separators, All Changed Files, data-source scopes.

**Ideate.** `TextOptions` gains `scopeId` and `fileMask`; `SearchTab.filter` sends them as the client does. `SearchEverywhere.open` asks both calls; `SearchPopup` holds `textScopes` and `fileMasks`. The header (`TextHeaderFilters` in SearchEverywherePopup.kt) shows two `ToolbarDropdown`s opening the existing `DropDownMenu`, the selected row ticked. A choice goes through `textOptions()` and searches again.
- Kept: the mask for the project's session, as item 1 keeps the toggles. The scope is not kept on the client, because its id is per session; each opening starts from the backend's `selectedScopeId`, which the backend remembers, as the client does.
- Found live: the scopes call and the first search each made their own search session (`sessionJson()` raced), so the search's providers had other scope ids and the scope did nothing. `sessionJson()` now creates the session under a `Mutex`. No unit test: it needs the Fleet kernel.
- Not done: typing a mask (the client's combo box is editable), and remembering used masks in `recentFileMasks`.

**Test.** `SearchEverywhereTest.textHeaderFiltersGoInTheFilterAndSearchAgain`: scopes and masks come in on open; choosing "o" then "*.xml" searches twice more with `SELECTED_SCOPE_ID ["o"]` and `SELECTED_TYPE ["*.xml"]`; reopening keeps the mask and clears the scope. Without the two `put` lines in `SearchTab.filter` it fails: `expected: <["o"]> but was: <null>`.

**Live (6002, alpha, files `zeb.txt`, `Zeb.java`, `zeb.xml` with "zebrafish", `Zeb.java` open).** All file types + Project Files: 3 rows. `*.xml`: 1 row, zeb.xml. Open Files: 1 row, Zeb.java. Closing and opening again showed "Open Files" (from the backend) and still 1 row.

## Addendum (2026-12-02, 03:46 IST): the Text toggles' mnemonic modifiers (row 128)

Since 5ddaa20 the toggles flipped on any Alt combination without Meta, so Shift+Alt+C did too, and off a
Mac Ctrl+Alt+C as well. Ctrl+Alt is AltGr on Windows, so typing ć (AltGr+C) flipped Match case. Now as
`KeymapUtil.getShortcutsForMnemonicCode` (KeymapUtil.kt 475-492):

| System | Toggles | Doesn't |
|---|---|---|
| macOS | ⌃⌥C, and ⌥C (`ide.mac.alt.mnemonic.without.ctrl`, true by default) | ⇧⌥C, ⌘⌥C |
| Windows, Linux | Alt+C | Ctrl+Alt+C (AltGr+C), Shift+Alt+C |

`isTextToggleMnemonic` holds the rule; `TextToggleMnemonicTest` fails with the old rule (2 of 2).

## Addendum (2026-12-02, 04:02 IST): row 29 item 3, scope and type filters on Files, Classes and Symbols

**What JetBrains Client does** (platform/searchEverywhere, 263.7307.200):

- `SeFilesTab`, `SeClassesTab` and `SeSymbolsTab` each build a `SeTargetsFilterEditor` (frontend/src/tabs/target/SeTargetsFilterEditor.kt) with `delegate.getSearchScopesInfos().firstOrNull()`, `delegate.getTypeVisibilityStates()` and `persistScopeIfAvailable = true` (SeFilesTab.kt 24-31; SeClassesTab.kt and SeSymbolsTab.kt the same).
- Header actions (SeTargetsFilterEditor.kt 79-81): the scope chooser (`SeScopeChooserActionProvider`), the preview toggle, then the type filter: `SearchEverywhereFiltersAction`, a funnel (`AllIcons.General.Filter`, with a badge while something is unticked) that opens an `ElementsChooser` of the types (check box, icon, name) with "All", "None" and "Invert" buttons (ShowFilterAction.java 115-131).
- The editor's first value (SeTargetsFilterEditor.kt 38-52): scope = the scope name kept by `SeScopePersistentStorage` (project `PropertiesComponent` key `SearchEverywhere.PersistedScope.<tabId>`, found again by name, lines 102-121) or the backend's `selectedScopeId`; `isAutoTogglePossible = selected != everywhereScopeId`; hidden types = the names whose `isEnabled` is false. Picking a scope sets `isAutoTogglePossible` false (SeScopeChooserActionProvider.kt 31-35).
- The searches of a tab wait for its filter editor (`initAsync`), so the first search already carries the filter.

**RPCs:** `SeRemoteApi.getSearchScopesInfoForProviders(projectId, session, dataContextId, providerIds, isAllTab = false)` (as item 2) and the new `SeRemoteApi.getTypeVisibilityStatesForProviders(key = "default", projectId, session, dataContextId, providerIds, isAllTab = false)` (shared/src/impl/SeRemoteApi.kt 102-109), which gives `List<SeTypeVisibilityStatePresentation>`, e.g. `[{"name": "Java", "iconId": {…}, "isEnabled": true}, …]`. Files lists file types, Classes and Symbols list languages.

**Keys** (`SeTargetsFilter.toState`, shared/src/providers/target/SeTargetsFilter.kt 20-34):

| key | example |
|---|---|
| `SELECTED_SCOPE_ID` | `["71a463a4-…_All Places"]` |
| `IS_AUTO_TOGGLE_POSSIBLE` | `["true"]` until the user picks a scope |
| `HIDDEN_TYPES.default` | `["Java"]` (`SeTypeFilterKeys.DEFAULT`) |

**What is kept where:**
- Scope: the client keeps the name per tab on the frontend; Ideate keeps it by name per tab in `SearchEverywhere.persistedScopes` for the project's session (not on disk), and looks it up in the next popup's scopes, as scope ids are new per session.
- Hidden types: the backend keeps them (`SeTargetItemsProvider.persistHiddenTypes` on every search, lines 516-527) and sends them back as `isEnabled` next time; Ideate keeps nothing.
- A side effect found on the way: `SeTargetsFilter.from(SeFilterState.Empty)` gives an empty hidden map, and `persistHiddenTypes` then ticks every type again. Ideate sent `Empty` on these tabs (and on All) before, so each search cleared the user's hidden types. Now every target-tab search waits for its scopes and types, and sends the full filter.

**All tab:** the client shows `SeAllFilterEditor` (frontend/src/tabs/all/SeAllTab.kt 93-140): the "Include non-project items" check box and a provider filter. Ideate now shows the check box and sends `SeEverywhereFilterImpl(isAllTab = true, isEverywhere, [])`: `{"ALL_TAB": ["true"], "IS_EVERYWHERE": ["false"], "ENABLED_PROVIDER_IDS": []}`; it is new per popup, as the client's editor is. Not done: the All tab's provider filter (needs `getDisplayNameForProviders` and the client-side disabled providers), the auto toggle to everywhere when nothing is found, Shift+Shift twice, and the funnel's badge.

**Ideate code:** `SearchTab.filter(options, target, everywhere)`, `TargetFilter`, `TypeState`, `TextScopes.everywhereId`, `SearchPopup.scopes/types/targets/everywhere` (replacing `textScopes`), `SearchEverywhere.targetFilter`, `everywhere`, `targetInfo`, `startWaiting`; `SearchBackend.typeStates` and `SearchKernel.typeStates` / `SearchApi.getTypeVisibilityStatesForProviders`; in the popup `ScopeChooser` (shared with the Text tab) and `TargetHeaderFilters`. The type rows show the tick in the menu's one icon column, not the type's icon (the client shows both); "All", "None", "Invert" are rows after the types, and every row keeps the menu open.

**Test:** `SearchEverywhereTest.targetHeaderFiltersGoInTheFilterAndSearchAgain`, for Files, Classes and Symbols: the first search carries `SELECTED_SCOPE_ID ["p0"]`, `IS_AUTO_TOGGLE_POSSIBLE ["true"]`, `HIDDEN_TYPES.default ["XML"]`; a scope pick and a type change make exactly 2 more searches from the baseline, the last with `["a0"]`, `["false"]`, `["Java","XML"]`; a new popup (new scope ids) selects `a1` by name. Without the target filter in `startSearch` it fails (NullPointerException at the `map` of an `Empty` filter). Totals: 503 / 499 passed / 4 skipped / 0 failed.

**Live (port 5999, vcs-demo):** Files, query `n`: notes-a/b/c.txt, Main.java, Long.java; Java unticked: only the three .txt files; ticked again: all five. Classes, `String`: "Project Files" gives "Nothing found."; "All Places" gives `java.lang.String` (temurin-25) and the TypeScript built-ins; closing and opening again keeps "All Places". Symbols: "ECMAScript 6" unticked, then "All" ticked everything again. All tab: the "Include non-project items" check box. Shots in `/private/tmp/claude-501/-Users-safeuq-Files-XFlow-Claude/9a9f1a88-f9f2-49ac-8e20-09842dfad5e9/scratchpad/r29c-shots`.

## Addendum (2026-12-02, 05:03 IST): row 29 filter leftovers, the six items of items 2 and 3

All six done, one commit each (81c9080, e8ee639, d8c94fa, b92d4cf, 7ffa306, 5752250), each with a test that fails without its change.

1. **Funnel badge.** Client: `SearchEverywhereFiltersAction.isActive` (lang-impl searcheverywhere/SearchEverywhereFiltersAction.java:46, `getAllElements().size != getSelectedElements().size`); `ShowFilterAction.update` (platform-impl ide/actions/bigPopup/ShowFilterAction.java:61) sets `BadgeIconSupplier(AllIcons.General.Filter).getLiveIndicatorIcon(isActive())`, which in the New UI is the success badge (BadgeIconSupplier.kt:20-22): `IconBadge.successBackground` (JBUI.java:935, default 0x55A76A / 0x5FAD65), a dot at `BadgeDotProvider` x 16.5/20, y 3.5/20, radius 3.5/20, with a 1.5/20 ring cut out. Ideate: `filterActive` and `Modifier.badge` in SearchEverywherePopup.kt; the colour key got its IntelliJ default in `Islands.INTELLIJ_DEFAULTS`. Test `SearchFiltersTest.funnelBadgeWhileATypeIsUnticked`.
2. **Type icons.** Client: `ElementsChooser` rows (MultiStateElementsChooser.java:628-667): check column, then `getItemIcon` and the name in a `ColoredTableCellRenderer` (icon gap 2, SimpleColoredComponent.java:132). Ideate: `MenuItem.labelIconPath`, drawn by `MenuRow` between the icon column (the tick) and the label, 2 dp gap; `filterEntries` sets it. Test `SearchFiltersTest.typeRowsShowTheTickAndTheTypesIcon`; MenuKeysTest and PopupWindowTest pass.
3. **Auto toggle to everywhere.** Client: SePopupContentPane.kt:419-427, when the results end with none for a typed query on the shown tab, `autoToggle(true)`, sets `lastNotFoundString`, refreshes the header. `SeScopeChooserActionProvider.autoToggle` (tabs/target/SeScopeChooserActionProvider.kt:61-72) switches only when the user hasn't picked a scope in this popup (`isAutoToggleEnabled`), the scope is the project or everywhere one and they differ; the scope is not persisted (`byUser` false); the filter's `IS_AUTO_TOGGLE_POSSIBLE` becomes `isAutoToggleEnabled && !isEverywhere`. It switches back: SeTabVm.kt:193-203 calls `autoToggle(false)` when a new query does not contain the not-found one (or that was one letter). Nothing else is shown; the scope chooser reads "All Places". Ideate: `SearchEverywhere.autoToggle`, `lastNotFound`, `autoToggleOff`, `TextScopes.projectId`. Test `nothingFoundSwitchesToEverywhereAndBack`.
4. **All tab provider filter.** Client: `SeAllFilterEditor.getFilterTypesAction` (tabs/all/SeAllTab.kt:121-140): names from `SeTabDelegate.getProvidersIdToName` (local providers plus `SeRemoteApi.getDisplayNameForProviders`, SeTabDelegate.kt:248, 466-468), without `TOP_HIT_ID`, sorted by name; the unticked ids are kept on the client in `SearchEverywhereConfiguration.filteredOutFileTypeNames` (app service, cache file; SeAllTab.kt:145-147) and go into `SeEverywhereFilterImpl.toState` as `ENABLED_PROVIDER_IDS` (the key holds the disabled ids). `SeTabDelegate.getItems` leaves them out of the search (SeFrontendItemDataProvidersFacade.kt:42), with `fixDisabledProviders` (SeTabDelegate.kt:366-376) adding the client Top Hit when the host one is off. Ideate: `SearchApi.getDisplayNameForProviders` with its `RpcSignature`, `SearchKernel.providerNames` through `answerOrNull`; `providerNames`, `withTopHit`, `SearchEverywhere.disabledProviders`; the client actions provider is listed as "Actions" and its All-tab search skipped when unticked. Kept in the new `SearchSettings` (`search-everywhere.json` in Ideate's data folder, desktop and Android). Live answer is the `[{"value": id}, name, …]` array form. Test `allTabProviderFilterLeavesOutTheUntickedProviders`.
5. **Typing a mask.** Client: `JComboboxAction` (lang-impl find/impl/JComboboxAction.kt:42-133): editable combo, 125 wide; every edit calls `onChanged(getNormalizedText())` (blank or "All file types" is null). Ideate: the dropdown became a `TextField` 125 wide with the placeholder "All file types" and a chevron opening the list; typing keeps the field's focus. `fileMaskOf`. Test `typedFileMaskIsNormalized`. Ideate shows the placeholder instead of the client's real "All file types" text when the field is empty and unfocused; it looks the same.
6. **Remembering masks.** Client: `JComboboxAction.saveMask` runs when the popup goes (SeTextFilterEditor.kt:48-53) → `FindSettings.setFileMask` → `addRecentStringToList` (FindSettingsBase.java:251-253; FindInProjectSettingsBase.java:94-104, at most 300); `LangFindSettingsImpl.noStateLoaded` seeds the list with the language masks only when nothing is saved. The store is the client's own `find.xml`, not the backend's, so Ideate saves it too: `SearchSettings.recentFileMasks` in `search-everywhere.json`, shown newest first, then the language masks. Test `usedFileMasksAreListedFirst`.

**Totals:** `:compose:jvmTest` 513 / 509 passed / 4 skipped / 0 failed; `:desktop:test` 57 / 42 passed / 15 skipped / 0 failed.

**Live (5999, vcs-demo):** Files funnel: type rows with icons; unticking Directory badged the funnel, reticking cleared it. Classes, "String" in Project Files: switched by itself to All Places and listed the TypeScript `String`s (the Classes funnel was already badged by a type hidden before this run; left as found). Text: typing `*.txt` searched again ("Nothing found." for String); the next popup's list began `*.txt`, then `*.java, *.kt, *.kts, …`; set back to All file types. All tab: providers Actions … Top Hit; unticking Files and Recent Files made "notes" find nothing; "All" brought back notes-a/b/c.txt. Shots in `/private/tmp/claude-501/-Users-safeuq-Files-XFlow-Claude/9a9f1a88-f9f2-49ac-8e20-09842dfad5e9/scratchpad/r29d-shots`.

Not done: the All tab's "Include non-project items" also has an `autoToggle` (SeAllTab.kt:113-118); this item covered Files, Classes and Symbols only.

## Addendum (2026-12-02, 05:08 IST): All tab auto toggle

The All tab's "Include non-project items" check box now switches by itself, as `SeAllTab.autoToggle` does (SeAllTab.kt 101-118). It goes through the same code as the Files, Classes and Symbols scopes (d8c94fa): `SearchEverywhere.autoToggle` has an All-tab branch that sets the check box, the `onEnd` check in `startSearch` no longer limits itself to the target tabs, and the switch back on a query outside the not-found family is the existing `lastNotFound` check. A user's click on the check box (`everywhere(on)`) adds the All tab to `autoToggleOff` for that popup, as `setEverywhere` sets `isAutoToggleEnabled` false. Test: `SearchEverywhereTest.nothingFoundOnAllTabTicksIncludeNonProjectItems`.

## Addendum (2026-12-02, 05:13 IST): where the Text tab's toggles are kept (correction)

An earlier note said JetBrains Client keeps Match case, Words and Regex in "the backend's findInProjectModel, shared with Find in Files". That was wrong. In 263.7307.200:

- **The client's own model:** the Text tab's filter editor reads and writes them in the client's own per-project `FindManager.getInstance(project).findInProjectModel` (frontend SeTextFilterEditor.kt 41, 57-105; the first value comes from SeTextTab.kt 41-42). That model lives in memory for the project.
- **Where it starts:** it starts from the client's `FindSettings` (FindManagerBase.java 53-54 → `FindSettingsBase.initModelBySetings`, line 216), which only Find in Files writes. Search Everywhere never writes `FindSettings`.
- **The backend keeps nothing:** its SeTextItemsProvider.kt 102-130 copies the filter into its own model for each search and restores the old model afterwards.
- **No sync:** the split Find in Files API (platform/find FindInFilesApi.kt 34, 48) passes a `FindModel` on each call. Nothing syncs the model between client and backend.

So Ideate keeping the toggles for the project's session (5ddaa20) already matches the client. The only difference is the starting value from `FindSettings`, and Ideate has no Find in Files to write it. Nothing to build.

## Addendum (2026-12-02, 05:37 IST): nothing-found waits for the All tab's action rows

On the All tab the "Include non-project items" box ticked itself on `Conc` although `Conc` had about 10 action rows: the nothing-found check ran at the backend's end, and the client's own action search answered after it. IntelliJ runs the check when the tab's results flow ends (SePopupContentPane 419-427), and on the All tab that flow includes the local actions provider (SeTabVm, `tab.getItems(params)`). `SearchEverywhere` now waits, for a search whose action search runs (All tab, non-blank query, actions on), until both the backend's end and the first action answer for that generation have come, whichever is last, then checks the rows with the action rows in (`nothingFound`). Other tabs check at the backend's end as before. Tests: `lateActionRowsOnAllTabKeepIncludeNonProjectItemsOff`, `nothingFoundByBackendAndActionsTicksOnceWhicheverIsLast`.

The second search seen 6 ms after the toggle's search is not a check box call: the popup calls `everywhere(on)` only from the box's click. The only code path that searches the same query again on its own is `refreshActions()` (ClientSession, once per session when the action group names are read); otherwise it is the next typed letter through `query()`. Neither touches `autoToggleOff`.

## Addendum 2026-12-02 06:37 IST: the header at phone width (row 145)

There is no JetBrains Client on a phone to copy, so this is a choice. At 393 dp the six tabs (All, Classes, Files, Symbols, Actions, Text) are about 520 dp wide. Before, the header actions came after a weighted spacer and were squeezed: the Text tab's scope chooser showed as a 4 px "Pr" and the funnel was off screen.

| Option | What it gives | Taken |
|---|---|---|
| Tabs on the first row, scrolling sideways; header actions fixed at its right end | One row, as IntelliJ's header; the actions are measured first so they keep IntelliJ's sizes; no padding added | yes |
| Header actions on a second row | Every tab visible, but a second 40 dp row on every tab, also where nothing needs it | no |

`SearchHeaderRow` (SearchEverywherePopup.kt) holds it. The tabs take the width the actions leave and scroll sideways, and the selected tab is scrolled into view with `ScrollState.scrollTo` from its placed position. `BringIntoViewRequester` was tried first and did not scroll in the test. At desktop width nothing changes: the tabs fit, and the actions still sit at the row's end. Emulator (Pixel 3a, 393 dp): Files tab shows All…Symbols plus "Project Files ▾" and the funnel at full size; on the Text tab, "Text" is scrolled into view next to "Project Files ▾" and "All file types ▾", and the scope menu opens. Test: desktop SearchHeaderRowTest. Its action sizes fail with the old spacer layout, and its tab position fails without the scroll.

## Addendum 2026-12-16 14:24 IST: the first completion's Java file icon (issue `243`)

A JetBrains Client 263.7307.200 protocol trace (`protocol.SEND,protocol.RECV`) on a fresh backend, with Ctrl+Space after `tot` in `total += i;` of `Main.java`:

| Step | What arrives | Value |
|---|---|---|
| 1 | rd `ShellModel.deferredIconReady` | `DeferredIconCalculationResult(id = 82, icon = RowIconModel[expui/nodes/variable.svg])` |
| 2 (4 ms later) | Fleet RPC `NewItems`, item `total` | `presentation.icon.serializedValue` = a `DeferredIconModel` blob: RdId `3e3d5ddeb1e4f6ad`, length 140, `id` 82 (little-endian long at byte 12), then its base icon `expui/fileTypes/java.svg` |

So the item's icon is a deferred icon whose base icon is the file type's. Ideate read only the first `.svg` path in the blob, the base icon, so it showed the Java file icon; JetBrains Client shows the icon the backend sent under the same id. On later completions the backend has the icon computed, so the blob is no longer deferred, which is why only the first completion after a start showed it.

Fix: `Completion.addItem` reads the id with `deferredIconId` and swaps in the ready icon through `BackendPopups.whenIconReady` (the `readyIcons` map it already keeps for popup rows), now or when `deferredIconReady` arrives later. Test: `CompletionTest.aDeferredIconBlobGivesItsId` with the recorded blob. Not checked live in Ideate yet.

## Addendum (2026-12-16, 15:19 IST): row 90 / #244, the cause confirmed

- JetBrains Client 263.7307.200 ships git's backend module inside `plugins/vcs-git/lib/vcs-git.jar`
  (`META-INF/plugin.xml`, `<module name="intellij.vcs.git.backend" required-if-available="intellij.platform.backend">`),
  and that module declares `<group id="Git.MainMenu" class="git4idea.actions.GitMainMenuActionGroup" searchable="false">`
  with `add-to-group group-id="VcsGroups"`.
- The client does not load it. Its idea.log (scratch client on backend 6010):
  `module intellij.platform.backend.split is excluded: Module 'intellij.platform.backend.split' is not available in 'frontend' product mode`
  and `└ dependent module intellij.vcs.git.backend excluded`.
- So `GotoActionModel.collectActions` in the client never sees `Git.MainMenu`. Push…'s only path there
  is Main Menu > Git > `Vcs.MainMenu` > …, which `VcsMainMenuActionGroup` hides when Git is the
  single VCS, so `GroupMapping` finds no visible path and the row has no location. Ideate walks the
  backend's tree, which has the second path (`Git.MainMenu` is not a popup, so its name is the
  top-level "Git").
- The protocol still marks nothing: a group's module is not sent. Ways to match: (a) a list of group
  ids from modules the client excludes in frontend mode (built from the client's plugin
  descriptors; tied to the client version), or (b) accept the difference with a D entry.
  Decision to head.

## Addendum (2026-12-23, 16:40 IST): issue 242, Settings pages in the Actions tab

What JetBrains Client does (`ActionAsyncProvider.processOptions`): two sources give `OptionDescription` rows.

| Source | What it matches | Example row |
|---|---|---|
| (a) `GotoActionModel.getConfigurablesNames` | the display names of the Settings pages, with `buildMatcher(pattern)` | "Live Templates" … "Settings" |
| (b) `SearchableOptionsRegistrarImpl.findAcceptableDescriptions` | the words of the options on the pages, stemmed | "Show inlay hints for:" … "Settings > Inlay Hints" |

A third one, `processTopHits`, gives switches for boolean options.

Built now: (a), `settingsRows` in `ActionSearch.kt`.

- The names are the page tree the backend already sends for the Settings window (`RemoteSettings.pages()`), so nothing new is asked. Before that tree is there, no pages are listed.
- A name is listed once; a group without a page has no row.
- Weight: `calcElementWeight`, then minus `SETTINGS_PENALTY` (100), not below 0. At the same weight a page comes after the actions. On the All tab the rows go in by weight as the actions do.
- A page that matches counts as something found, so "Include disabled actions" isn't ticked by itself then. The client ticks it only when the list stays empty (`SeActionsTab.autoToggle`, called by `SePopupContentPane` when nothing was found).
- Choosing one closes the popup and opens the Settings window on the page with the typed text in its search field (`GotoActionAction.openOptionOrPerformAction` → `ShowSettingsUtilImpl.showSettingsDialog(project, id, text)`). It isn't saved as a recent action, and it has no Assign Shortcut (`getUnwrappedAction` is null for it).

Not built: (b) and the switches (issue `597`). The client gets the backend's index over rd: ext `RemoteSearchableOptions`, call `requestOptions: Unit → List<SearchableOption(text, path, hit, configurableId, configurableDisplayName)>`, loaded once ahead of time by `ThinClientSearchableOptionsProvider` and added to its own index by `ThinClientSearchableOptionContributor`. The answer is large (about 20 MB as text in the protocol log; the size on the wire isn't measured), which matters on a phone. The Settings window's own search needs the same index.

## Addendum (2026-12-23, 17:00 IST): issue 599, when "Include disabled actions" ticks itself

Seen live while checking 242: the box was ticked before anything was typed and stayed ticked. The Actions tab now follows the client through the same helpers the scopes use (`autoToggle`, `lastNotFound`, `autoToggleOff`): it ticks itself only for a typed text that finds nothing enabled (`SePopupContentPane`), goes off when the next text doesn't contain that one (`SeTabVm.lastNotFoundString`), and is left alone once the user has set it (`SeActionsFilterEditor.setEverywhere`).

## Addendum (2026-12-24, 14:06 IST): issue 597, the options on the Settings pages

Built: source (b) of the 242 addendum, for the Actions tab and the Settings window's search field.

Measured with 263.7307.200 on a small Java project:

| What | Value |
|---|---|
| The answer to `requestOptions` | 23,113,997 bytes, 123,143 records |
| On the wire (the connection is compressed, `split-protocol.md`) | 4.2 MB the first time, 3.6 MB the second |
| Time until it is here | 6.1 to 9.8 s on a backend just started, then 0.2 to 0.3 s |
| Different options / words | 17,285 / 14,399 |
| The biggest groups | Inspections 69,144 records, Keymap 12,681, Intentions 6,734, Plugins 5,192 |

How it works:

- `SearchableOptionsProvider`, one per connection: asks once, with the first search that needs it, and keeps the options and the word lists. After a failure the next search asks again.
- `SearchableOptions`: a typed word finds the words that begin with it, or that have the same stem (`PorterStemmer`); all words must be on the page (Settings search) or in the option (Actions tab). The Actions tab leaves out inspections and the Keymap page's actions, as `ActionAsyncProvider.processOptions` does.
- Actions tab: "Do not wrap one line comments" … "Settings > Java". It opens that page with the typed text in the search field. The tab answers twice while the options are loading; the second answer keeps the selected row, and "Include disabled actions" isn't ticked before it.
- Settings search (`SettingsFilter`): a page stays when its name or an option on it matches; everything under a page whose name matches stays too. 100 ms after the last letter the selection moves, unless the shown page is a hit: to the first page with the text in its name, else to the first with it in an option. The field gets the red border of Ideate's other fields when nothing is found; IntelliJ colors its background (`LightColors.RED`).
- The deliberate differences are D61 in `docs/deviations.md`.

Not built: the switches for boolean options (`processTopHits`), and showing the found option on its page (the spotlight, choosing the right tab of a page such as Java's code style, the filter of the Advanced Settings page).

Addendum (2026-12-25, 06:20 IST, issue 674): the found option is shown on its page now, see
[settings-and-project-structure.md](settings-and-project-structure.md). The switches are not built (D94). The backend's
provider `TopHitSEContributor-Host` was asked with the texts "/ e", "/ o", "/ a" and "/ wrap" and sent 2009 different
on/off options: mostly single inspections, live templates and Emmet abbreviations, 171 internal names such as
`actionSystem.fixLostTyping`, and a small rest of real settings ("Appearance: Caret blinking"). `location` is null in
all of them and the other fields are the same, so nothing tells an option that works in Ideate from one that doesn't.
What JetBrains Client lists there wasn't checked.

## Addendum (2026-12-24, 14:24 IST): Find Action, and the other keys the backend leaves to the client (`#670`, `#671`)

IntelliJ's own Search Everywhere actions are now all in one place, `searchTabOf` (session/SearchEverywhere.kt):

| Action | macOS key | Tab |
|---|---|---|
| `SearchEverywhere` | double ⇧ | All (was Files; the toolbar's magnifier too) |
| `GotoClass` | ⌘O | Classes |
| `GotoFile` | ⇧⌘O | Files |
| `GotoSymbol` | ⌥⌘O | Symbols |
| `GotoAction` | ⇧⌘A | Actions (new) |
| `TextSearchAction` | ⌥⇧⌘E | Text (new) |

Find Action… and Text… are rows of the Actions tab, and Help | Find Action… is enabled.

**The other keys.** The keymap "Mac OS X 10.5+" has 182 actions with a shortcut that a backend 263.7307.200 doesn't register, because JetBrains Client runs them itself. 62 have a name in Ideate's code. Of the other 120, the tool windows' `Activate…ToolWindow` work by their prefix, and many belong to parts Ideate doesn't have (directory diff, consoles, usage groupings). What a user meets is in `#676` (Recent Files, Recent Locations, Switcher), `#677` (Go to Line, File Structure, Quick Documentation) and `#678` (editor tabs, tool windows, zoom, folding levels). ⌘E, ⌘L, ⌘F12 and F1 were pressed live and do nothing; the rest is read from the code.

**The Settings search field** (`SettingsSearch.preprocessEventForTextField`): Escape clears the text first and closes the window only when the field is empty; Up and Down move the tree's selection while the focus stays in the field. This replaces what the addendum above says about the red border: when nothing is found the field gets IntelliJ's background, `SearchField.errorBackground` (`LightColors.RED`), and keeps its normal border.

Checked live on macOS: ⇧⌘A, ⌥⇧⌘E, Down, the background for "zzqqx", and Escape twice. Not checked on a device, nor the Help menu's item and double ⇧.

## Addendum (2026-12-24, 14:29 IST): actions Ideate runs itself, and no connection (issue 539)

`CloseProjectsActionBase` is an `ActionRemoteBehaviorSpecification.Frontend` action: the client runs it. Ideate can run
Close Project and View Breakpoints…, but had them only as greyed "frontend only" rows (made live in the main menu), so the
Actions tab hid them. They now have their real ids (`CloseProject`, `ViewBreakpoints`) and are enabled there and listed on
the Keymap page. Such a row wins over a backend action with the same id.

| Connection | "close pro" before | now |
|---|---|---|
| up | settings pages only | Close Project first |
| down | nothing: the tab waited for the backend's `update` answers | Close Project first |

While the connection is down only the client's actions are searched. After it comes back the backend's rows appear with the
next letter typed. Live on the desktop, with the connection cut through a proxy: Close Project left the project, View
Breakpoints… opened the dialog. The first fix for this issue (5cfd4d48) was tested without the list, so the empty tab wasn't
noticed.
