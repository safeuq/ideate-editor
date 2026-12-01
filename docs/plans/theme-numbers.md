# Theme numbers (pending row 75)

## Addendum (2026-12-01, 09:06 IST): plan

**The problem.** Ideate's theme tables (`tools/ui-colors/tables/*.tsv` → `*UiColors.kt`) hold only colours, so every size is a constant. Example: `HeaderTabs.kt` `TABBED_PANE_TAB_HEIGHT = 32.dp`, while the default Islands theme sets `TabbedPane.tabHeight` 40.

**The numbers the themes set.** ManyIslandsDark.theme.json (parent ExperimentalDark → Darcula) sets 128 number keys. The ones Ideate draws today:

| Key | Islands Dark | expUI Dark | Ideate today |
|---|---|---|---|
| `TabbedPane.tabHeight` | 40 | 40 | 32 (HeaderTabs.kt) |
| `List.rowHeight` / `.compact` | 24 / 22 | 24 | 24 (Menu.kt, BackendPopupView.kt, UsagesPopup.kt) |
| `Tree.rowHeight` / `.compact` | 24 / 22 | 24 | 24 |
| `Tree.border` | 4,12,4,12 | 4,12,4,12 | – |
| `List.border` | 4,0,4,0 | 4,0,4,0 | – |
| `EditorTabs.underlineHeight` / `underlineArc` | 4 / 4 | 4 / 4 | – |
| `Popup.Advertiser.borderInsets` / `fontSizeOffset` | 8,12,8,12 / −1 | (none) / −1 | – (row 91's footer) |
| `SearchEverywhere.Advertiser.borderInsets` | 8,12,8,12 | – | – |
| `Button.arc`, `Component.arc` | 8, 8 | 8, 8 | 8 |
| `Button.minimumSize` | 72,28 | 72,28 | – |
| `Island.arc`, `Island.borderWidth` | 20, 6 | – | Islands.kt constants |
| `StripeToolbar.Button.size` | 37,40 | – | – |
| `TitlePane.Button.preferredSize` | 40,40 | 40,40 | – |

The rest (project gradients, alphas, opacities) are colour-related or for parts Ideate doesn't draw.

**Plan, smallest first:**
1. **Dump the numbers with the colours.**
   - Extend `ThemeDumpAll.dump` (and `UiColorsDump`) to also write one line per String key whose UIManager value is a number or size:
     - `Integer`, `Float` or `Double` → `key<TAB>=40`;
     - `Insets` (unscaled: `JBInsets.getUnscaled()` when it is a JBInsets) → `key<TAB>=8,12,8,12`;
     - `Dimension` (`JBDimension` unscaled) → `key<TAB>=72,28`.
   - The `=` marks a number line, so `UiColorTable.parse` can tell it from `AARRGGBB` colours.
   - Re-run once in a scratch JetBrains Client for the eight themes, as on 2026-11-30 (docs/lux-protocol.md). This needs a client with its own config folders, under the JetBrains Client conditions.
2. **Read them.** `UiColorTable.parse` keeps the `=` lines in a second map. `UiTheme` gets `int(key): Int?`, `float(key)`, `insets(key): IntArray?` and `size(key)`. `Islands` gets `number(key, default)` helpers, with IntelliJ's own default where the theme has none (the JBUI.CurrentTheme value, named in KDoc).
3. **Use them, one key at a time, with a live shot each:**
   - first `TabbedPane.tabHeight` (HeaderTabs.kt, the row 73 finding);
   - then `Popup.Advertiser.*` for row 91's footer;
   - then the row heights (`List.rowHeight`, `Tree.rowHeight`), replacing the 24.dp constants.
   - Compact mode (`.compact` keys) waits until Ideate has a compact setting.
4. **Leave alone:** IntelliJ sizes that aren't in any theme (gutter widths, `EditorGutterLayout`). They stay as named constants.

**Open:** step 1 needs one JetBrains Client run. Until then, step 3's values can come from the JSON table above, marked `ponytail:` with this row.

## Addendum (2026-12-01, 09:33 IST): numbers dumped and read (steps 1–2)

`ThemeDumpAll` and `UiColorsDump` now write `key<TAB>=value` lines after the colours:
- `Integer`/`Float`/`Double` → `=40`;
- `Insets` → `=top,left,bottom,right`, from `JBInsets.getUnscaled()`;
- `Dimension` → `=width,height`. `JBDimension` has no unscaled getter, so it is divided by `JBUIScale.scale(1f)` and rounded.

They were re-run on 2026-12-01 in one scratch JetBrains Client with its own config folders (renamed agent class `ThemeDumpAll2`), with the same theme ids and files as the 2026-11-30 run. The tables only gained lines; no colour line changed.

| Theme | number lines | `TabbedPane.tabHeight` | `Popup.Advertiser.borderInsets` | `List.rowHeight` |
|---|---|---|---|---|
| islands-dark | 299 | 40 | 8,12,8,12 | 24 |
| islands-light | 299 | 40 | 8,12,8,12 | 24 |
| high-contrast | 310 | 40 | 8,12,8,12 | 24 |
| islands-darcula | 291 | 40 | – | 24 |
| dark, light, light-with-light-header | 232 | 40 | – | 24 |
| darcula | 208 | 32 | – | 20 |

**Reading them:**
- `UiColorTable.parse` keeps `=` lines in a third map.
- `UiTheme.int`, `float`, `insets` (top, left, bottom, right) and `size` (width, height) read them.
- Tests: `ThemeNumbersTest`. `IslandsTest`'s every-key check skips `=` lines.

## Addendum (2026-12-01, 09:34 IST): first key, TabbedPane.tabHeight (step 3)

- `HeaderTabs.kt` `TABBED_PANE_TAB_HEIGHT` is now `Islands.int("TabbedPane.tabHeight", 32)`, where 32 is `JBUI.CurrentTheme.TabbedPane.TAB_HEIGHT`'s default. `Islands.int(key, default)` is new.
- Search Everywhere's header row had its own fixed 32 dp (`Looks.headerHeight`), which would have cut the taller tabs. It now uses the same height.
- Backend tool window tabs use `Islands.headerHeight` and don't change.
- Live in Islands Dark: Search Everywhere's tab row went from 32 to 40 dp (the search field moved down 8 dp).
- Darcula keeps 32.

## Addendum (2026-12-01, 09:55 IST): footer insets and list row heights (step 3, keys 2–3)

- **Search Everywhere footer** (`ActionFooter`):
  - padding from `Popup.Advertiser.borderInsets` (default 6, 20, 6, 20, JBUI's new-UI `insets(6, 20)`);
  - font offset from `Popup.Advertiser.fontSizeOffset` (default −2);
  - `Islands.insets(key, default)` is new.
- **List rows read `List.rowHeight`** (default 24):
  - backend list popups (`PopupListElementRenderer` → `JBUI.CurrentTheme.List.rowHeight()`);
  - Usages (`ShowUsagesTable.getRowHeight`, whose new-UI insets are 0);
  - Search Everywhere results and the completion list in normal density (compact stays 22, `.compact` keys not read yet).
- **Left alone:** popup menu rows (Menu.kt, 24). IntelliJ's `IdeaMenuUI.patchPreferredSize` gives `List.rowHeight` + `PopupMenu.Selection.outerInsets`, which would be 26 and would move every menu; it is to be checked against JetBrains Client before changing.

| Theme | list rows | footer insets | footer font offset |
|---|---|---|---|
| Islands Dark | 24 (unchanged) | 8, 12, 8, 12 (unchanged) | −1 (unchanged) |
| Darcula | 20 | default 6, 20, 6, 20 | default −2 |
| Dark | 24 | default 6, 20, 6, 20 | −1 |

Live in Islands Dark: the project widget popup and the Actions footer look the same before and after (the footer shots are byte-identical). Darcula and Dark weren't seen live: switching the theme would write the user's ~/.ideate/laf.xml (row 111).

## Addendum 2026-12-01 10:05 IST: popup menu row height, not measured (runtime, for row 75)

Asked: the row height of a Swing popup menu (editor context menu) in JetBrains Client, Islands Dark, from
accessibility bounds; IdeaMenuUI with `PopupMenu.Selection.outerInsets` would give 26, Ideate draws 24.

Tried on a fresh be33 (5994) with JetBrains Client 263.7307.200 on its own config, system, log and plugins folders
(its log showed `idea.config.path` under the scratchpad; nothing new in the user's IntelliJIdea2026.3 folder):
- cmux-cua `get_window_state` on the project frame walked only the macOS menu bar (the client uses the native screen
  menu bar, so the main menus are NSMenus, not IdeaMenuUI); the frame's Swing tree was not in it.
- System Events listed no windows for `jetbrains_client`, even with the process set frontmost.
- The frame's screenshot came back blank (capture is off for this app, as before).
So no row could be opened or measured, and nothing is written as a number here. Ideate's 24 stays until someone
measures it.

What would measure it: fable's `dump-menus.applescript` once System Events sees the client's windows again (it did
on 2026-11-26), or a debug log in the client (`-Didea.log.debug.categories`) is not enough; the bounds are needed.
Stopped there to keep within the night's usage.

## Addendum (2026-12-01, 10:14 IST): Darcula and Dark checked live

These ran with row 111's scratch data folder, with `laf.xml` (`<laf themeId="Darcula"/>` / `"ExperimentalDark"`) written only into the worktree's `desktop/build/agent-data`.

| Theme | What | Expected | Measured |
|---|---|---|---|
| Darcula | project widget `ListPopup` rows | 20 dp | 20 dp ✔ |
| Darcula | Search Everywhere result rows | 20 dp | **22 dp** ✘ |
| Dark | Actions footer padding, left / right / bottom / top | 20 / 20 / 6 / 6 | 20 / 20 / 6 / about 6 ✔ |
| Dark | Actions footer font | 1 sp below the list | smaller (29 px box against 31) ✔ |

**Open:** Search Everywhere's rows stay 22 dp in Darcula, although `Looks.rowHeight` reads `List.rowHeight` (20) outside compact density. Either the density is COMPACT in that run (22 is the compact value), or the row's content sets a 22 dp minimum. Next step: log `Islands.density` and the row's measured content height in Darcula.

## Addendum (2026-12-02, 02:22 IST): compact keys (row 75)

**Cause.** This answers the "Open" item above. JetBrains Client reads one key for both Search Everywhere and ListPopup rows: `SEResultsListFactory` → `PopupUtil.configListRendererFixedHeight` → `JBUI.CurrentTheme.List.rowHeight()` = `UIManager.getInt("List.rowHeight")` (default 24). In compact density, `LafManagerImpl.kt` (about line 1482, IntelliJ 263.7307.200) copies every `<key>.compact` `UIManager` value onto `<key>`. Darcula has `List.rowHeight` = 20 and `List.rowHeight.compact` = 22 (tools/ui-colors/tables/darcula.tsv:803-804). So JetBrains Client shows 22 for both in compact, and 20 for both in normal. Ideate never applied `.compact` keys. Instead, `SearchEverywherePopup.kt` (`Looks.rowHeight`) and `LookupPopup.kt` (`Lookups.rowHeight`) hard-coded 22 dp in compact, while `BackendPopupView` read the plain key and got 20.

**How a run picks its density.** `Main.kt` sets `Islands.density = DesktopResources.uiDensity()` once at startup. `uiDensity()` picks the first of these that applies:

1. `IDEATE_UI_DENSITY` (`normal` or `compact`).
2. The newest `IntelliJIdeaNNNN.N` folder in the JetBrains settings folder (`~/Library/Application Support/JetBrains` on macOS). It reads that folder's `options/ui.lnf.xml`. If the file is missing, the density is NORMAL.
3. COMPACT, when there is no such folder.

Step 2 uses `user.home`, not `-Dideate.jetbrains.config`. So an agent run without `IDEATE_UI_DENSITY` reads the user's own IntelliJ density setting. Row 111's scratch config folder does not cover this. The user's own app follows the same steps: it gets the density saved in their newest IntelliJ IDEA. The row 75 runs set `IDEATE_UI_DENSITY` every time.

**Fix.** `UiTheme.int`, `float`, `insets` and `size` now go through one private `number(key)` function. In COMPACT it reads `"$key.compact"` first, then `key`, which is what `LafManagerImpl` does. The generated `*UiColors.kt` tables already hold the `.compact` lines because `UiColorTable.parse` keeps every `=` line. I removed both hard-coded 22s, so the rows are `Islands.int("List.rowHeight", 24).dp`. The completion footer's right inset and vertical padding (`8/12`, `2/6`) now read `CompletionPopup.Advertiser.borderInsets` (Islands Dark 6,12,6,12; compact 2,12,2,8; Darcula has only the compact key, so normal falls back to 6,12,6,12).

**Audit.** Islands Dark has 76 `.compact` keys. Only five base keys are read through `Islands.int`/`insets` in the code. No reader read a key and also applied its own compact value. The `Islands.byDensity(…)` sites (tool window header, tree row, main toolbar, buttons, text fields, islands arc and gap) don't read theme keys, so they stay as they are.

| Key | Reader | Before → after, compact |
|---|---|---|
| `List.rowHeight` | `BackendPopupView` `Look.rowHeight` | Darcula 20 → 22; Islands Dark 24 → 22 |
| `List.rowHeight` | `UsagesPopup` row height | Darcula 20 → 22; Islands Dark 24 → 22 |
| `List.rowHeight` | `SearchEverywherePopup` `Looks.rowHeight` | 22 (hard-coded) → 22 (key) |
| `List.rowHeight` | `LookupPopup` `Lookups.rowHeight` | 22 (hard-coded) → 22 (key) |
| `TabbedPane.tabHeight` | `HeaderTabs` (Search Everywhere tab strip) | Darcula 32 → 36; Islands Dark 40 → 36 |
| `Popup.Advertiser.borderInsets` | `SearchEverywherePopup` footer | Islands Dark 8,12,8,12 → 4,20,5,20; Darcula default 6,20,6,20 → 4,20,5,20 |
| `Popup.Advertiser.fontSizeOffset` | `SearchEverywherePopup` footer | no `.compact` key, so no change |
| `CompletionPopup.Advertiser.borderInsets` | `LookupPopup` footer | 8 / 2 (hard-coded) → 8 / 2 (key) |

**Test.** `ThemeNumbersTest.compactDensityReadsTheCompactKeyFirst`: Darcula `List.rowHeight` is 20 in NORMAL and 22 in COMPACT; `TabbedPane.tabHeight` is 36 in COMPACT; `Popup.Advertiser.borderInsets` is 4,20,5,20 in COMPACT. The test fails without the fix with `expected: <22> but was: <20>`. The older tests in that class now pin NORMAL, and every test restores `Islands.density` when it finishes.

**Measured (Darcula, vcs-demo, own backend on 5999), row pitch in dp:**

| Density | Search Everywhere | ListPopup (project widget) |
|---|---|---|
| compact, before | 22 | 20 |
| compact, after | 22 | 22 |
| normal, after | 20 | 20 |

**Still open:** the popup menu row height in JetBrains Client. It was not measured here.

## Addendum (2026-12-02, 02:26 IST): the density follows ideate.jetbrains.config (row 119)

`DesktopResources.uiDensity()` used to read `options/ui.lnf.xml` from the newest `IntelliJIdea<version>`
folder under `user.home` even when `-Dideate.jetbrains.config` was set, so a test run read the user's own
IntelliJ settings. Now the order is:

| Run | Density from |
|---|---|
| `IDEATE_UI_DENSITY=compact` | the variable (still wins) |
| `-Dideate.jetbrains.config=/tmp/x` | `/tmp/x/options/ui.lnf.xml`; normal without that file (IntelliJ's default) |
| neither | the newest `IntelliJIdea<version>` folder, as before; compact with no folder at all |

The override folder is the same one `jetBrainsWorkspace()` uses. `UiDensitySourceTest` (desktop:test):
a scratch folder saying COMPACT and a user root saying NORMAL give COMPACT; with the override line taken
out it failed (1 of 2). Tests: jvmTest 468/464/4/0, desktop:test 46/31/15/0.

## Addendum 2026-12-02 02:30 IST: scratch IntelliJ configs copy the user's settings (runtime session, row 51 (c))

- A scratch backend or JetBrains Client started with an **empty** `idea.config.path` imports settings on its first run from the user's
  own IntelliJ: the client log says `Importing configs: oldConfigDir=[~/Library/Application Support/JetBrains/IntelliJIdea2026.3]`
  (it only reads that folder). The user's IntelliJ is in compact density, so the scratch configs get
  `<option name="UI_DENSITY" value="COMPACT" />` in `options/ui.lnf.xml`, and **every size measured on such a client is the
  compact size** (Islands Dark `List.rowHeight.compact` 22 instead of 24, and the other `.compact` keys). Before comparing a
  measured number with Ideate, check that file, or run Ideate with `IDEATE_UI_DENSITY=compact` to match.
- Row 51 (c) checked with this: Ideate's Theme ▾ and Keymap ▾ popups (`ClientListPopupView` → `PopupListView`, row height
  `Islands.int("List.rowHeight", 24)`, which takes `.compact` first in compact density) on the welcome screen, Islands Dark:
  `IDEATE_UI_DENSITY=compact` popup 192 high = 8 rows × 22 + 16; `IDEATE_UI_DENSITY=normal` 208 = 8 × 24 + 16. The client's
  22 pt was compact mode; nothing to change.
