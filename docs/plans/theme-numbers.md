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
