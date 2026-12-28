# Plan: the welcome footer's Theme ▾ and Keymap ▾ (row 51)

Row 51 in intellij-backend-android `docs/pending.md`. The user's words (2026-11-30): "Build for theme & keymap. Follow exactly what JB client does, including the same files. No need of client's own plugins though". On the theme list, the user chose "All 8, with both layouts": every theme the client lists, with IntelliJ's non-Islands layout for the five themes that use it. On the layout, the user added: "The pills in non-island theme: remember we added a specific logic for run's divider? We can do the same when there no space inbetween".

Sources: IntelliJ 263.7307.200 in `/Users/safeuq/Files/Libraries/intellij-community-263.7307.200` (tag `idea/263.7307.200`), below shortened to `IC/`. JetBrains Client 263.7307.200 was checked live on 2026-11-30 (scratch backend on port 5994, cmux-cua screenshots, System Events for the popups).

## 1. What JetBrains Client does

### The footer

`IC/platform/non-modal-welcome-screen/src/com/intellij/platform/ide/nonModalWelcomeScreen/rightTab/WelcomeScreenRightTabImpl.kt`:

| Piece | Code | What it does |
|---|---|---|
| Tab layout | `component.layout` (an `AbstractLayoutManager`) | Child 0 (the feature grid) is centred in the height above the footer: `topY = (height - footerHeight - 16 - contentHeight) / 2`, at least 0. Child 1 (the footer) sits 16 above the tab's bottom: `bottomY = max(height - footerHeight - 16, contentBottom + 16)`. Both are centred horizontally. |
| `createFooter()` | `ActionManager.createActionToolbar("WelcomeScreenRightTabFooter", DefaultActionGroup(actions), true)`, `NOWRAP_STRATEGY`, not opaque, in a `VerticalLayout(UIUtil.DEFAULT_VGAP, CENTER)` | One horizontal toolbar row. |
| `createFooterModels()` | Plugins (`ButtonInfoPanelModel`), then `ComboBoxInfoPanelModel(ThemeModel.getIcon(), "welcome.screen.right.tab.theme.switch.prefix", ThemeModel())`, then `ComboBoxInfoPanelModel(AllIcons.General.Keyboard, "welcome.screen.right.tab.keymap.switch.prefix", KeymapModel())` | **Ideate leaves Plugins out** (user: no client plugins). |
| `ComboBoxInfoPanelAction` | an `ExpandableComboAction`; `createCustomComponent` adds `JBUI.Borders.emptyRight(16)` to every item except the last | So Theme has 16 after it and Keymap none. |
| `update()` | text = `itemPrefix + current item's name`; icon = `ThemeModel.getIcon()` for Theme | "Theme: Islands Dark", "Keymap: macOS copy". |
| `createPopup()` | `BaseListPopupStep(null, model.itemNames())`, `isSpeedSearchEnabled = true`, `defaultOptionIndex = currentItemIndex()`, `onChosen` → `doFinalStep { model.setByIndex(index, name) }` when the index changed | A list popup with speed search, the current item selected, shown with `showUnderneathOf(combo)` (`ExpandableComboAction`), so above the combo when there is no room below (always, at the tab's bottom). |

Prefix texts (`NonModalWelcomeScreenBundle`): `Theme: ` and `Keymap: `, each with the trailing space.

Icons: Theme is `expui/meetNewUi/lightTheme.svg` when the theme is bright (`JBColor.isBright()`, i.e. not dark) and `expui/meetNewUi/darkTheme.svg` otherwise. Keymap is `expui/general/keyboard.svg`. Chevron: `AllIcons.General.ChevronDown` (`expui/general/chevronDown.svg`), 2 after the text (`BEFORE_CHEVRON_GAP`).

The combo is `ToolbarComboButton` (`IC/platform/platform-impl/src/com/intellij/openapi/wm/impl/ToolbarComboButton.kt`, `.../ide/ui/laf/darcula/ui/ToolbarComboButtonUI.kt`). It is the same component as Ideate's `ToolbarDropdown` in `ui/MainToolbar.kt`:
- margin `MainToolbar.Dropdown.margin()` = insets 5, 10, 5, 6 (`Islands.toolbarDropdownStart` 10, `toolbarDropdownEnd` 6);
- `iconTextGap` 6;
- hover fill `MainToolbar.Dropdown` hover background, arc `MainToolbar.Dropdown.arc` 12 (radius 6);
- height = 5 + max(icon 16, text line, chevron 16) + 5. The footer has no `preferredHeightSupplier`, unlike the main toolbar.

Measured live: the hovered Keymap box is about 29 pt high and 193 pt wide for "Keymap: macOS copy".

### Theme ▾ list

`ThemeModel` (`WelcomeScreenRightTabComboBoxModel.kt`):
- `items`: `ThemeListProvider.getShownThemes()` flattened.
- `currentItem`: get → `LafManager.lookAndFeelReference`; set → when it differs, `QuickChangeLookAndFeel.switchLafAndUpdateUI(laf, newLaf, true)` then `LafManager.checkRestart()`.

`ThemeListProviderImpl.getShownThemes()` (`IC/platform/platform-impl/src/com/intellij/ide/ui/laf/ThemeListProviderImpl.kt`), New UI on, gives in this order. Live, the client showed exactly these 8, then a custom group from theme plugins that the scratch backend had synced, which Ideate leaves out:

| # | Name | Theme id | File (`intellij.platform.ide.impl.jar`) | Dark | Editor scheme | Islands layout (`"Islands": 1`) |
|---|---|---|---|---|---|---|
| 1 | Islands Dark | `Islands Dark` | `themes/islands/ManyIslandsDark.theme.json` | yes | Islands Dark | yes |
| 2 | Islands Light | `Islands Light` | `themes/islands/ManyIslandsLight.theme.json` | no | Light | yes |
| 3 | Islands Darcula | `Islands Darcula` | `themes/islands/ManyIslandsDarcula.theme.json` | yes | Darcula | yes |
| 4 | High Contrast | `JetBrainsHighContrastTheme` | `themes/islands/HighContrast.theme.json` | yes | High contrast | no |
| 5 | Dark | `ExperimentalDark` | `themes/expUI/expUI_dark.theme.json` | yes | Dark | no |
| 6 | Light | `ExperimentalLight` | `themes/expUI/expUI_light.theme.json` | no | Light | no |
| 7 | Light with Light Header | `ExperimentalLightWithLightHeader` | `themes/expUI/expUI_light_with_light_header.theme.json` | no | Light | no |
| 8 | Darcula | `Darcula` | `themes/darcula.theme.json` | yes | (none: IntelliJ's default dark scheme, Darcula) | no |

Whether the Islands layout is on: `IslandsUICustomization.isManyIslandEnabled` (`IC/platform/platform-impl/src/com/intellij/openapi/application/impl/islands/IslandsUICustomization.kt`) is `JBUI.getInt("Islands", 0) == 1` for these themes.

Live popup (Islands Dark): rows 22 pt high, popup 175 pt wide, first row 8 pt below the popup's top.

### LafManager: saving and Sync with OS

`IC/platform/platform-impl/src/com/intellij/ide/ui/laf/LafManagerImpl.kt`, state `LafManager` in `laf.xml`:

```xml
<application>
  <component name="LafManager" autodetect="true">
    <laf themeId="Islands Darcula" />
    <preferred-light-laf themeId="Islands Light" />
    <preferred-dark-laf themeId="Islands Dark" />
  </component>
</application>
```

- `autodetect` ("Sync with OS") is written only when true. `preferred-light-laf` and `preferred-dark-laf` are written only when they differ from the defaults (`defaultLightLaf` Islands Light, `defaultDarkLaf` Islands Dark). `laf` is the current theme.
- No saved state (`noStateLoaded`): the current theme is `loadDefaultTheme()` = Islands Dark, and `autodetect = false`.
- `syncTheme(systemIsDark)` runs only with `autodetect`. It switches to the preferred dark or light theme when the OS mode changes or the current theme's darkness differs. **Picking a theme in the welcome combo does not turn autodetect off.** The theme switches, and the next OS change switches it back to the preferred theme.

Ideate today has `SyncThemeWithOs()` (`ui/theme/UiTheme.kt`): always following the OS, as if `autodetect` were true with the default pair.

### Keymap ▾ list

`KeymapModel`:
- `items`: `KeymapManagerImpl.getKeymaps(KeymapSchemeManager.FILTER).sortedWith(keymapComparator)`. `FILTER` hides `$default` on a Mac.
- `currentItem`: `activeKeymap`.
- names: `Mac OS X 10.5+` → "IntelliJ (macOS)", `$default` → "IntelliJ (Windows)", others → `toString()` (the keymap's presentable name).

Saved in `keymap.xml` (`KeymapManagerImpl`, state `KeymapManager`, per OS): `<active_keymap name="…"/>`, written only when it differs from `DefaultKeymap.defaultKeymapName`.

Live on a Mac, in this order: IntelliJ (macOS), macOS copy (the user's own keymap, a child of macOS), Eclipse, Eclipse (macOS), Emacs, IntelliJ IDEA Classic, macOS System Shortcuts, NetBeans, Sublime Text, Sublime Text (macOS), Visual Studio, Visual Studio (macOS).

Bundled keymap files in the client:
- `intellij.platform.ide.impl.jar` `bundledKeymap`: `$default`, `Default for GNOME`, `Default for KDE`, `Default for XWin`, `Emacs`, `Mac OS X 10.5+`, `Mac OS X`, `macOS System Shortcuts`, `Sublime Text (Mac OS X)`, `Sublime Text`.
- `keymap-eclipse`: `Eclipse (Mac OS X)`, `Eclipse`.
- `keymap-netbeans`: `NetBeans 6.5`.
- `keymap-visualStudio`: `Visual Studio OSX`, `Visual Studio`.

## 2. Phases

Each phase is pushed on its own, with its Before/After and a pending.md update. The non-Islands themes are listed only once phase B can draw them.

| Phase | What | Status |
|---|---|---|
| A | Footer row; Theme ▾ with the three Islands themes; LafManager state, saving and Sync with OS as IntelliJ | planned below, ready to build |
| B | Non-Islands layout; the five other themes join Theme ▾ | research to do (IslandsUICustomization's overrides, live screenshots of each theme) |
| C | Keymap ▾; keymaps loaded from the client's XML files; every shortcut Ideate shows or handles taken from the active keymap | research to do |

## 3. Phase A: build

Standing rules:
- Work in the worktree given in the brief.
- No abbreviated names.
- `./gradlew --offline -q spotlessApply :compose:jvmTest` before committing.
- KDoc names the IntelliJ class each piece mirrors.
- Reuse existing code: `ToolbarDropdown`, `PopupListView`, `StoredText`, `IconJar`. No new popup code.
- Ask the coordinator (SendMessage `main`) rather than guess.

### A1. Theme colour tables

Dumps from JetBrains Client 263.7307.200 are in `tools/ui-colors/tables/*.tsv`, one per theme, made 2026-11-30 by switching the theme inside one scratch client with `QuickChangeLookAndFeel.switchLafAndUpdateUI` and dumping as `UiColorsDump` does. The fresh Islands Dark and Light dumps match the shipped tables except for 3 keys that only the new dumps have.
- Generate `ui/theme/IslandsDarculaUiColors.kt` (`val ISLANDS_DARCULA`) with `java tools/ui-colors/GenerateUiColors.java tools/ui-colors/tables/islands-darcula.tsv compose/src/commonMain/kotlin/io/github/safeuq/ideate/client/ui/theme/IslandsDarculaUiColors.kt 263.7307.200 ISLANDS_DARCULA`.
- Regenerate `IslandsDarkUiColors.kt` and `IslandsLightUiColors.kt` from `islands-dark.tsv` and `islands-light.tsv`, so all three come from the same dump.
- Keep the five other tables in `tools/ui-colors/tables/` for phase B. Don't generate them yet.
- Add `ThemeDumpAll.java` (in the brief) to `tools/ui-colors/` and a short section to `docs/lux-protocol.md` (dated addendum, append-only) saying how the tables were made.

### A2. Icon palette for Islands Darcula

`IconJar.ICON_PALETTES` (`ui/IconJar.kt`) gets `ISLANDS_DARCULA.id`. Build it from `IC/platform/platform-impl/resources/themes/islands/ManyIslandsDarcula.theme.json` `icons.ColorPalette` merged over its parent's (`parentTheme` `ExperimentalDark`, `expUI_dark.theme.json`), as `UITheme` loading merges a parent's palette under the child's. Split the result into `colors` (`#RRGGBB` keys) and `checkbox` (`Checkbox.*` keys), as the existing two entries are. Add a test in `IconJarTest` (or the existing icon test file) that the palette exists for all three themes.

### A3. LafManager (`ui/theme/UiTheme.kt`)

Mirror `LafManagerImpl`'s state, with the same names:
- `LafManager.themes`: the Theme ▾ order, from a new `ThemeListProvider.getShownThemes()` in a new file `ui/theme/ThemeListProvider.kt`. For phase A: Islands Dark, Islands Light, Islands Darcula. KDoc lists the full order from §1 and says phase B adds the rest.
- `var autodetect: Boolean`, `preferredLightThemeId: String?`, `preferredDarkThemeId: String?`; `defaultDarkTheme` Islands Dark, `defaultLightTheme` Islands Light (already there).
- `findTheme(id)`.
- `loadState(xml: String?)` and `getState(): String`: the `laf.xml` component XML above, element and attribute names exactly as `LafManagerImpl` (`laf`, `preferred-light-laf`, `preferred-dark-laf`, `themeId`, `autodetect`). Read it with a small regex or `kotlinx` XML-free parsing; no new dependency.
- Missing or unreadable state: `noStateLoaded()` → Islands Dark, `autodetect = false`. Unknown theme id → Islands Dark.
- `syncTheme(systemIsDark)`: as `LafManagerImpl.syncTheme`, only with `autodetect`.
- Saving: `LafManager.storage: StoredText?`, set once at startup. Each change writes `getState()`.

`SyncThemeWithOs()` becomes the OS listener: it calls `LafManager.syncTheme(isSystemInDarkTheme())` when the reading changes. Keep its comment about windows behind others.

Storage, named `laf.xml` as IntelliJ's file:
- desktop: `~/.ideate/laf.xml` through `Main.kt`'s `FileText`;
- Android: `MainActivity.preferenceText("ideate", "laf.xml")` or the existing preferences file the activity uses.

Find where the desktop and Android apps create their `StoredText`s and do the same, before the first composition.

Note for the report: Ideate today follows the OS. With IntelliJ's rules, a first start without `laf.xml` gives Islands Dark with Sync with OS off. Write that as written, and the coordinator will tell the user.

### A4. Combo models (new file `ui/WelcomeScreenRightTabComboBoxModel.kt`)

Mirror IntelliJ's file:
- `internal abstract class WelcomeScreenRightTabComboBoxModel<T>` with `items`, `currentItem`, `toName`, `itemNames()`, `currentItemIndex()`, `setByIndex(index, itemName)`.
- `ThemeModel`: items `LafManager.themes`; get `LafManager.currentTheme`; set → `QuickChangeLookAndFeel.switchLafAndUpdateUI` as a plain function in `UiTheme.kt` that calls `LafManager.setCurrentLookAndFeel` and saves; `toName` = `name`. `companion object { fun getIcon() }` gives the light or dark meetNewUi icon path.
- `KeymapModel` is phase C. Leave it out.

### A5. Footer and layout (`ui/WelcomeFeatureGrid.kt` → `ui/WelcomeScreenRightTabImpl.kt`)

Rename the file with `git mv`, so the grid and the footer sit in one file as in IntelliJ. Keep `FeatureGrid` and `DisclosureButton` as they are.
- New `WelcomeScreenRightTab(models, onFeatureClick)` composable: IntelliJ's layout. It is a custom `Layout` with two children, the grid and the footer, placed by the two formulas in §1 (16 dp offset).
- `Footer`: a `Row` of `ComboBoxInfoPanelAction`s with 16 dp after every item but the last.
- `ComboBoxInfoPanelAction(prefix, iconPath, model)`: Ideate's `ToolbarDropdown` from `MainToolbar.kt` (make it `internal`). Inside it: the icon 16, a 6 gap, `prefix + name`, a 2 gap, `expui/general/chevronDown.svg` 16. The text is `LocalClientFonts.current.label(Islands.text)`, as the main toolbar's dropdowns. Height: no fixed toolbar height; 5 dp above and below the content, per the margins in §1. The hover fill shows while hovered or while its popup is open (`MyPopupModel.isSelected`).
- Popup: a local `PopupList` (`session/BackendPopups.kt`) with `listPopup = true`, `searchEnabled = true`, `selected = currentItemIndex()`, one `PopupRow` per item name. Show it through the same `PopupListView` the backend's list popups use. Make `PopupListView` and `listKey` take an `onChoose: (PopupRow) -> Unit` in place of `session.popupSelect`, with the backend path passing `{ session.popupSelect(list, it) }`. Anchor it above the combo when there is no room below, as `DropDownPosition` does in `ToolWindows.kt`; reuse that class.
- Choosing a row: `model.setByIndex(index, name)` when the index changed, then close.

`ClientScreen.kt`, empty-editor branch: when `state.welcomeProject`, show `WelcomeScreenRightTab(IDEA_FEATURE_BUTTONS, …)` filling the editor area, in place of the centred `FeatureGrid`. The non-welcome text stays as it is. Rebase on intellij-fable's row 44 edit of `EditorIsland` before touching the file.

### A6. Tests (`compose/src/jvmTest`)

- `LafManagerTest`:
  - `laf.xml` round trip (autodetect, preferred ids, current);
  - no state → Islands Dark, autodetect off;
  - an unknown id → Islands Dark;
  - `syncTheme` does nothing without autodetect, and switches to the preferred theme with it;
  - `getState()` leaves out defaults as `LafManagerImpl.getState` does.
- `WelcomeScreenRightTabComboBoxModelTest`: `ThemeModel.itemNames()` = the three names in order; `setByIndex` with a wrong name changes nothing; `getIcon()` per theme.
- `IconJar` palette test from A2.
- Existing `WelcomeFeatureGridTest`: rename to `WelcomeScreenRightTabImplTest` with the file.

### A7. Docs and report

- `docs/tool-windows.md`: dated addendum "Welcome footer: Theme ▾ (row 51, phase A)" with §1's footer table and the live measurements.
- In the report, give: the files changed, the test counts, and a Before shot (parent build) and an After shot of the welcome project's editor area. The After also shows the open Theme popup and the light theme after picking Islands Light.

## 4. Phase B: research to do (coordinator)

- Every `IslandsUICustomization` override (`configureToolWindowPane`, `configureMainFrame`, `configureEditorsSplitters`, the tab painters, `getProjectTabContentInsets`, …): what changes with Islands off.
- Live screenshots of JetBrains Client in Dark, Light, Light with Light Header, Darcula and High Contrast (scratch client with `ThemeDumpAll`'s switch, and a scratch backend for a project).
- Splitters with no gap between panels: `SplitPane`'s `gap`/`gapColor` (commit `0df4599`, the Build split's 1 px `Borders.color` line, `OnePixelSplitter`). The touch pill already widens the line while a finger drags, so it needs no new logic (user, 2026-11-30).
- `Islands.*` keys that read `checkNotNull` from the theme table: which ones the non-Islands tables lack, and IntelliJ's fallback for each.
- Icon palettes for the five themes, and High Contrast's own icon handling.

## 5. Phase C: research to do (coordinator)

- `KeymapImpl` parent chains and the XML format (`IC/platform/platform-impl/src/com/intellij/openapi/keymap/impl/KeymapImpl.kt`); `DefaultKeymap` hiding per OS; `keymapComparator.compareByName`; presentable names.
- Every place Ideate shows or handles a shortcut: `ActionMenus.shortcut` (`MAC_KEYMAPS`, `DEFAULT_KEYMAP`), `EditorView` (`onKey`, the navigation shortcuts), `ClientScreen` window keys, `ContextMenu`, `TerminalKeyBar`/`TerminalView`, `SearchEverywherePopup`, `DialogWrapper`. How JetBrains Client routes a key: `IdeKeyEventDispatcher` → the active keymap's action ids → a frontend action or the backend.
- Whether the backend's `keymapShortcutsList` carries every keymap Ideate lists, or Ideate needs the client's keymap XML files bundled as it bundles icons.

## Addendum (2026-11-30): phase A step A8, send the theme to the backend

Found live: after picking Islands Light, Ideate's own UI turned light but the backend-painted Lux panes ("Projects and Files") stayed dark until a restart. JetBrains Client tells the backend its theme; Ideate did not.

What the client does (`com.jetbrains.thinclient.unattendedHost.UnattendedHostSession` in `remdev-plugin/lib/modules/intellij.platform.frontend.split.jar`): on connect and on every `LafManagerListener.lookAndFeelChanged` it calls `RemoteControlSession.setHostTheme(RemoteControlUiTheme(...))` on `protocol.codeWithMeUnattendedHostControlModel.session`.

| Field | Client sends (Islands Light example) | Ideate sends |
|---|---|---|
| `themeId` | `"Islands Light"` | `LafManager.currentTheme.id` |
| `themeJson` | bytes of `/themes/islands/ManyIslandsLight.theme.json` (`UiThemeProviderListManager.getThemeJson(id)`, the raw file) | the same file's bytes, bundled in Ideate |
| `editorColorScheme` | the client's scheme (`RemoteControlEditorColorScheme`) | `null` (nullable in the model; Ideate paints the editor itself) |
| `name` | `"Islands Light"` | `currentTheme.name` |
| `uiFontName`, `uiFontSize` | the client's UI font | `null`, `null` |

What the backend does with it (`UnattendedHostRemoteControlHandler.setHostTheme` in `remdev-plugin/lib/modules/intellij.platform.remoteController.backend.jar`): sets the UI font, then only for a `RemoteControlUiTheme` finds its own theme by `themeId`, loads `UITheme.loadFromJsonWithParent(themeJson, themeId, classLoader)`, and calls `QuickChangeLookAndFeel.switchLafAndUpdateUI`, which repaints every panel, so Lux sends fresh batches. A `RemoteControlLafTheme` changes only the font.

Theme id to file (from `<themeProvider>` in `intellij.platform.ide.impl.jar`):

| Theme id | File |
|---|---|
| Islands Dark | `themes/islands/ManyIslandsDark.theme.json` |
| Islands Light | `themes/islands/ManyIslandsLight.theme.json` |
| Islands Darcula | `themes/islands/ManyIslandsDarcula.theme.json` |

Build:
1. Copy the three files unchanged from the client's `lib/intellij.platform.resources.jar` into Ideate's bundled resources under the same `themes/islands/` names, next to how Ideate already bundles the client's icons. Add `val themeJsonPath: String` to `UiTheme` with the paths above.
2. In `session/LuxDialogs.kt`, inside the existing `codeWithMeUnattendedHostControlModel.session.viewNotNull(lifetime) { _, session -> ... }` (where `graphicsDevices` is set), send `session.setHostTheme.fire(RemoteControlUiTheme(...))` once, then again on every change of `LafManager.currentTheme` for that session's lifetime (`snapshotFlow { LafManager.currentTheme }`), skipping the first value only if it was already sent. Check the call's real shape (`setHostTheme` may be a signal or a call) in `intellij.platform.split.protocol.jar`.
3. `ui/lux/LuxPainter.kt` `resolveLuxColor`: `is DualColor -> resolveLuxColor(if (LafManager.currentTheme.isDark) color.darkColor else color.lightColor)`, as `JBColor` picks by the current theme. Update the KDoc line that says it always gives the dark color.
4. Test: a `LuxPainterTest` case that a `DualColor` resolves to its light color under Islands Light and its dark color under Islands Dark (restore `currentTheme` after).
5. Live check: scratch backend, open Ideate on Islands Dark, pick Islands Light: the "Projects and Files" pane must turn light without a restart, and its icons must match the client's.

## Addendum (2026-11-30, 01:30 IST): Ideate follows the system on first start

The user's decision on the first-start default: "Let Ideate follow system". This is a deliberate difference from IntelliJ.

| | No `laf.xml` | Effect |
|---|---|---|
| IntelliJ / JetBrains Client | `noStateLoaded`: Islands Dark, `autodetect = false` | stays Islands Dark whatever the system mode |
| Ideate | `noStateLoaded`: Islands Dark, `autodetect = true` | `syncTheme` picks Islands Dark on a dark system, Islands Light on a light one |

Everything else is as in the client. Picking a theme in the footer's Theme ▾ only switches it (`QuickChangeLookAndFeel.switchLafAndUpdateUI`), as the client's `ThemeModel` does. It does not change the preferred light or dark theme. So with Sync with OS on, a theme picked by hand lasts until the system mode changes or Ideate starts again. The client behaves the same once Sync with OS is on. Once `laf.xml` exists, it is read as IntelliJ reads it: no `autodetect="true"` attribute means Sync with OS is off.

## Addendum (2026-11-30, 01:45 IST): phase B research, first pass

### What decides the layout

`IslandsUICustomization.isManyIslandEnabled` (IntelliJ `platform/platform-impl/src/com/intellij/openapi/application/impl/islands/IslandsUICustomization.kt`) is true when the theme sets `"Islands": 1`. Only Islands Dark, Islands Light and Islands Darcula do. A custom theme with no key is also Islands when the advanced setting `ide.ui.theme.custom.islands` is on, but Ideate ships no custom themes.

What each override does when Islands is off:

| Override | Islands on | Islands off (the 5 themes) |
|---|---|---|
| `configureToolWindowPane` | border `Islands.emptyGap` (4) left and right when a stripe is hidden | no border: panels touch the window edge |
| `createCustomDivider` (`ManyIslandDivider`) | `DividerWidth` 0, nothing painted | `OnePixelDivider`: a 1 px line in `OnePixelDivider.background` |
| `configureMainFrame`, `registerWindowBackgroundComponent` | window background components painted `MainWindow.background` | left as they are |
| `toolWindowTabPainter` | Islands pill (`IslandsTabPainter`) | `JBTabPainter.TOOL_WINDOW`: selected tab underlined |
| `editorTabPainterAdapter`, `commonTabPainterAdapter`, `debuggerTabPainterAdapter` | `IslandsTabPainterAdapter(…, true)` | same adapter with `false`: default underline painting |
| `paintTab`, `paintTabBorder` | Islands painting | `false`: the caller paints |
| `getCustomMainBackgroundColor`, gradient, `transformGraphics` | main background and project gradient | none |
| `isMainMenuBottomBorder`, `isProjectCustomDecorationGradientPaint` | false | true |
| `getProjectTabContentInsets`, `createProjectTab`, `paintProjectTab` | Islands project tabs | default |
| `onStatusBarVisibilityChanged` | Islands bottom inset | nothing |

### Live screenshots (JetBrains Client 263.7307.200, same scratch backend and demo project)

Files in the session scratchpad, `be33/`: `jbcB-islands-dark.png`, `jbcB-dark.png`, `jbcB-light.png`, `jbcB-light-header.png`, `jbcB-darcula.png`, `jbcB-high-contrast.png`. Window 1400 × 1000 pt, captured at 1568 px wide, so 1 pt lines are blended across two pixels.

What changes from Islands Dark to Dark:

| Place | Islands Dark | Dark |
|---|---|---|
| Between Project, editor and Terminal | 4 pt gaps in the window colour, rounded panels | panels touch; one 1 pt line between them |
| Tool window stripes to panels | gap | panel starts right after the stripe; 1 pt line |
| Main toolbar to panels | gap | 1 pt line under the toolbar |
| Terminal's selected tab | filled pill with a border | no fill; a coloured underline (`ToolWindow.HeaderTab.underlineColor` in Light, `TabbedPane.underlineColor` otherwise) |
| High Contrast's selected tab | — | a 1 pt cyan (`#1AEBFF`) border around the tab |
| Corners | rounded islands | square |

Light and Light with Light Header differ only in the main toolbar (dark `#27282E` against light `#F7F8FA`). Darcula draws the Project tree about 10 pt further left.

### Colours Ideate reads that the theme tables lack

From Ideate's `Islands.color("…")` keys (72) against `tools/ui-colors/tables/*.tsv`:

| Theme | Missing |
|---|---|
| Islands Dark | `ActionButton.iconTextForeground`, `DialogWrapper.southPanelDivider`, `Popup.separatorColor`, `Popup.separatorForeground` |
| Islands Light | `ActionButton.iconTextForeground`, `DialogWrapper.southPanelDivider` |
| High Contrast | `ActionButton.iconTextForeground`, `DialogWrapper.southPanelDivider`, `Popup.separatorColor` |
| Light, Light with Light Header | the Islands Light ones plus `EditorTabs.inactiveUnderlinedTabBackground`, `EditorTabs.inactiveUnderlinedTabBorderColor`, `EditorTabs.underlinedBorderColor`, `EditorTabs.underTabsBorderColor`, `Label.successForeground`, `MainWindow.background`, `ToolWindow.Header.borderColor` |
| Dark | the Light list minus `EditorTabs.underTabsBorderColor`, plus `Popup.separatorColor`, `Popup.separatorForeground`, `StatusBar.Widget.hoverBackground`, `ToolWindow.background`, `Tree.hoverBackground` |
| Darcula | 23: the Dark list plus `Borders.color`, `EditorTabs.hoverBackground`, `Label.errorForeground`, `SearchMatch.startBackground`, `Slider.buttonColor`, `StatusBar.Widget.hoverForeground`, `TitlePane.background`, `ToolBar.separatorColor`, `ToolTip.shortcutForeground` |

Where Ideate already has a fallback, it is fine; every strict `Islands.color(key)` on one of these keys needs IntelliJ's own fallback for it (the `JBColor.namedColor(key, default)` at the place IntelliJ reads it).

### Still to research

1. For each missing key above: where IntelliJ reads it and its default.
2. `JBTabPainter.TOOL_WINDOW` and the default editor tab painting: underline height and colours, tab insets.
3. Icon palettes for the five themes (`IconJar`), and High Contrast's icons.
4. The 1 pt lines: Ideate's `SplitPane` `gap`/`gapColor` (0df4599) with `OnePixelDivider.background`; stripe and toolbar lines.

## Addendum (2026-11-30, 02:05 IST): phase B research, second pass

### Correction to the missing-colours table above

The first table checked only named keys. Ideate's `UiTheme.color` also matches the theme's `"*"` wildcard entries by key suffix, as `JBColor.namedColor` does (for example Dark's `*.underlineColor = #3574F0`). With the wildcard counted, these keys that Ideate reads are still missing:

| Theme | Missing (wildcard counted) |
|---|---|
| Islands Dark, Islands Light, High Contrast | `ActionButton.iconTextForeground`, `DialogWrapper.southPanelDivider` |
| Dark | those two, plus `EditorTabs.inactiveUnderlinedTabBackground`, `EditorTabs.inactiveUnderlinedTabBorderColor`, `EditorTabs.underlinedBorderColor`, `Label.successForeground` |
| Light, Light with Light Header | the Dark list plus `EditorTabs.underTabsBorderColor` |
| Darcula (no wildcard entries at all) | 20: the Light list plus `Borders.color`, `EditorTabs.hoverBackground`, `Label.errorForeground`, `Popup.separatorColor`, `Popup.separatorForeground`, `SearchMatch.startBackground`, `Slider.buttonColor`, `StatusBar.Widget.hoverBackground`, `StatusBar.Widget.hoverForeground`, `ToolBar.separatorColor`, `ToolTip.shortcutForeground`, `ToolWindow.Header.borderColor`, `Tree.hoverBackground` |

### IntelliJ's default for each missing key

Read from `JBColor.namedColor(key, default)` at the place IntelliJ reads the key (`/Users/safeuq/Files/Libraries/intellij-community-263.7307.200/platform`). `JBColor(light, dark)` picks by the theme's darkness.

| Key | Default |
|---|---|
| `ActionButton.iconTextForeground` | `UIUtil.getContextHelpForeground()` |
| `DialogWrapper.southPanelDivider` | `JBColor.border()`, i.e. `Borders.color` |
| `Borders.color` | `JBColor(Gray._192, Gray._50)`: `#C0C0C0` / `#323232` |
| `EditorTabs.inactiveUnderlinedTabBackground` | none (null) |
| `EditorTabs.inactiveUnderlinedTabBorderColor` | `#7F99C3` at alpha `0x80`, both modes |
| `EditorTabs.underlinedBorderColor` | `#7F99C3`, both modes |
| `EditorTabs.underTabsBorderColor` | `JBUI.CurrentTheme.EditorTabs.borderColor()` |
| `EditorTabs.hoverBackground` | `DefaultTabs.hoverBackground()` |
| `Label.successForeground` | `#368746` / `#50A661` |
| `Label.errorForeground` | `JBColor(#C7222D, RED)` |
| `Popup.separatorColor` | `JBColor(Color.gray.brighter(), Gray.x51)`: `#B6B6B6` / `#515151` |
| `Popup.separatorForeground` | `Color.gray` (`#808080`) |
| `SearchMatch.startBackground` | `SearchMatch.startColor`, else `#FFEAA2` at alpha `0xB3` |
| `Slider.buttonColor` | `#FFFFFF` / `#9B9E9E` |
| `StatusBar.Widget.hoverBackground` | `ActionButton.hoverBackground` |
| `StatusBar.Widget.hoverForeground` | `Label.foreground` |
| `ToolBar.separatorColor` | `CustomFrameDecorations.separatorForeground()` |
| `ToolTip.shortcutForeground` | `#787878` / `#999999` |
| `ToolWindow.Header.borderColor` | `DefaultTabs.borderColor()`, i.e. `DefaultTabs.borderColor` else `Borders.color` |
| `Tree.hoverBackground` | `DEFAULT_RENDERER_HOVER_BACKGROUND` |
| `MainWindow.background`, `ToolWindow.background` | `JBColor.PanelBackground` (`Panel.background`) |
| `TitlePane.background` | `paneBackground()` |

### Tool window header tabs without Islands

`TabContentLayout` and `SingleContentLayout` paint a header tab with `InternalUICustomization.toolWindowTabPainter`. With Islands off, that falls to `JBTabPainter.TOOL_WINDOW` = `JBDefaultTabPainter(ToolWindowTabTheme())`:

- A tab that isn't selected gets a fill only when hovered: `ToolWindow.HeaderTab.hoverBackground` (default `DefaultTabs.hoverBackground`), or `…hoverInactiveBackground` when its tool window isn't active.
- The selected tab is filled with `ToolWindow.HeaderTab.underlinedTabBackground` (none in all five themes), then underlined: a bar `underlineHeight` tall across the tab's bottom edge, with corners `ToolWindow.HeaderTab.underlineArc` (default 4).
- Underline colour: `ToolWindow.HeaderTab.underlineColor` when active, `ToolWindow.HeaderTab.inactiveUnderlineColor` when not. The defaults are `DefaultTabs.underlineColor` (`#4083C9` / `#4A88C7`) and `DefaultTabs.inactiveUnderlineColor` (`#9CA7B8` / `#747A80`).
- `underlineHeight`: `ToolWindow.HeaderTab.underlineHeight`, else `DefaultTabs.underlineHeight` (3).

| Theme | Active underline | Inactive underline | Where from |
|---|---|---|---|
| Dark | `#3574F0` | `#5A5D63` | wildcard |
| Light, Light with Light Header | `#3574F0` | `#A8ADBD` | named and wildcard |
| Darcula | `#4A88C7` | `#747A80` | code defaults |
| High Contrast | `#1AEBFF` | `#AA6E28` | named |

High Contrast also draws a 1 pt box around the selected tab in the screenshot; where that comes from is still open.

### Still open after this pass

1. The editor tab painting without Islands (`IslandsTabPainterAdapter(false, false, false)` and `JBEditorTabPainter`).
2. Where High Contrast's box around the selected tab comes from.
3. Icon palettes for the five themes.
4. The 1 pt lines between panels, stripes and the toolbar: Ideate's `SplitPane` `gap`/`gapColor` with `OnePixelDivider.background`.

## Addendum (2026-11-30, 02:25 IST): phase B research, third pass

### Editor tabs without Islands

`IslandsTabPainterAdapter(isDefault = false, debugger = false, isEnabled = false)` hands painting to `EditorTabPainterAdapter`, which uses `JBEditorTabPainter` with `EditorTabTheme`: the same underline painting as `JBDefaultTabPainter` above, with these values.

| Value | Key, then default |
|---|---|
| Strip background | `EditorTabs.background`, else `DefaultTabs.background` (`#ECECEC` / `#3C3F41`) |
| Selected tab fill | editor scheme `TAB_SELECTED` background, else `EditorTabs.underlinedTabBackground` |
| Underline colour | editor scheme `TAB_UNDERLINE`, else `EditorTabs.underlineColor`, else `DefaultTabs.underlineColor` |
| Inactive underline | editor scheme `TAB_UNDERLINE_INACTIVE`, else `EditorTabs.inactiveUnderlineColor`, else `DefaultTabs.inactiveUnderlineColor` |
| Underline height | `EditorTabs.underlineHeight`, else `DefaultTabs.underlineHeight` (3); Dark and Light set 4 in their theme.json |
| Underline corners | `EditorTabs.underlineArc` (0) |
| Line under the tabs | `EditorTabs.underTabsBorderColor`, else `EditorTabs.borderColor`, else `DefaultTabs.borderColor` |
| Tab insets (new UI) | `EditorTabs.tabInsets` (-7, 8) |

From the theme tables:

| Theme | Strip | Selected fill | Hover |
|---|---|---|---|
| Dark | `#1E1F22` | `#1E1F22` | `#001E1F22` (none) |
| Light, Light with Light Header | `#FFFFFF` | `#FFFFFF` | `#00FFFFFF` (none) |
| Darcula | `#3C3F41` | `#4E5254` | default |
| High Contrast | `#000000` | `#2121A6` | `#17FFFFFF` |

### High Contrast

`themes/islands/HighContrast.theme.json` names Islands Dark as its parent but has no `"Islands": 1`, and the screenshot has no islands.

Its underlines are `#1AEBFF` both active and inactive, 5 pt tall (`underlineHeight: 5`), and its editor tab `underlinedBorderColor` is `#5959FF`.

The 1 pt cyan box around the focused Terminal tab in the screenshot is most likely the focus ring (`toggle-focus-border` / `Component.focusColor` = `#1AEBFF`), drawn because the tab held keyboard focus. Check it live before building.

### Icon colours

The theme.json `icons.ColorPalette` maps colours inside the SVGs:

| Theme | Palette |
|---|---|
| Islands Dark | `#CED0D6` → `icon-default-stroke` (`gray-120`) |
| Islands Light | 9 checkbox colours |
| Dark (`expUI_dark`), Darcula | none: icons as drawn (stroke `#CED0D6`) |
| Light (`expUI_light`) | the same 9 checkbox keys, as palette names (`Gray14`, `Blue4`, …) |
| Light with Light Header | none of its own; inherits Light's |
| High Contrast | 25: `Actions.*`, `Objects.*` (bright colours, e.g. `Actions.Red` `#FF3633`) and checkbox entries, plus `#CED0D6` → `#FFFFFF` |

`IconJar` needs a palette entry per theme: none for Dark and Darcula, Light's checkbox entries for Light and Light with Light Header, and the 25 High Contrast entries.

### Phase B research left

- The 1 pt lines (between panels, beside the stripes, under the toolbar): Ideate's `SplitPane` `gap`/`gapColor` (0df4599) with `OnePixelDivider.background`. Borders on the stripes and toolbar come from `ToolWindowPane` / `MainFrame` borders (to read).
- Check the High Contrast focus box live.

## Addendum (2026-11-30, 02:40 IST): phase B research, the 1 pt lines

Where IntelliJ draws them with Islands off:

- **Beside the stripes:** `ToolWindowLeftToolbar.createBorder` = `customLineRight`, and `ToolWindowRightToolbar` = `customLineLeft`, in `ToolWindow.Stripe.borderColor`, else `JBColor.border()`.
- **Under the toolbar:** `ToolWindowToolbar`'s top wrapper has `customLineTop(MainToolbar.borderColor)`, else `JBColor.border()`. `ToolbarFrameHeader`'s own bottom line is only for `ShowMode.MENU`.
- **Between panels:** the splitter line.

Measured on the screenshots: each line is a 1 pt line blended across two pixels, because the shots are scaled. Every one matches `Borders.color` (`JBColor.border()`, default `#C0C0C0` / `#323232`), not `OnePixelDivider.background`:

| Theme | Line seen | `Borders.color` | `OnePixelDivider.background` | Stripe / toolbar keys |
|---|---|---|---|---|
| Dark | ≈ `#1F2023` | `#1E1F22` | `#393B40` | `#1E1F22` |
| Light, Light with Light Header | ≈ `#ECEDF0` | `#EBECF0` | `#EBECF0` | `#EBECF0` |
| Darcula | `#323333` | none, default `#323232` | `#3C3F41` | none, default `#323232` |
| High Contrast | ≈ `#BBBBBB` between panels, a grey line beside the stripe | `#C4C4C4` | `#000000` | transparent `#00000000` |

For Ideate:
- draw all three kinds of line 1 dp in `Borders.color`, with IntelliJ's default when the theme lacks it;
- for the gaps between panels, use `SplitPane`'s `gap = 1.dp`, `gapColor = Borders.color` (as 0df4599 does for the Build split).

Still open, to check live before building: High Contrast's line beside the stripe is visible although `ToolWindow.Stripe.borderColor` is transparent, so it comes from some other border. Open it in the client's UI inspector.

## Addendum (2026-11-30, 02:55 IST): phase B build steps

Read the four phase B research addenda above first. Every step names its file; nothing outside them changes. Build on `origin/main`, in one branch.

### B1. Five more themes

- **Colour files:** generate `ui/theme/DarkUiColors.kt`, `LightUiColors.kt`, `LightWithLightHeaderUiColors.kt`, `DarculaUiColors.kt` and `HighContrastUiColors.kt`. Use `tools/ui-colors/GenerateUiColors.java` on `tools/ui-colors/tables/{dark,light,light-with-light-header,darcula,high-contrast}.tsv`, exactly as `IslandsDarculaUiColors.kt` was made. Do not edit the generated files by hand.
- **Theme constants:** add them in `ui/theme/UiTheme.kt` next to `ISLANDS_DARCULA`:

  | Constant | id | name | isDark | editorSchemeId |
  |---|---|---|---|---|
  | `HIGH_CONTRAST` | `JetBrainsHighContrastTheme` | High Contrast | true | `High contrast` |
  | `DARK` | `ExperimentalDark` | Dark | true | `Dark` |
  | `LIGHT` | `ExperimentalLight` | Light | false | `Light` |
  | `LIGHT_WITH_LIGHT_HEADER` | `ExperimentalLightWithLightHeader` | Light with Light Header | false | `Light` |
  | `DARCULA` | `Darcula` | Darcula | true | `Darcula` |

- **`UiTheme.isIslands: Boolean`:** a new constructor parameter, true only for the three Islands themes. It is IntelliJ's `"Islands": 1`.
- **`ThemeListProvider.getShownThemes()`:** list all 8 in the client's order: Islands Dark, Islands Light, Islands Darcula, High Contrast, Dark, Light, Light with Light Header, Darcula.
- **Theme files:** in `THEME_JSON_PATHS` (in `UiTheme.kt`), add the client's `<themeProvider>` paths. Copy each file unchanged from the client's `lib/intellij.platform.resources.jar` into `compose/src/commonMain/resources/`, under the same path.

  | Theme id | File |
  |---|---|
  | `JetBrainsHighContrastTheme` | `themes/islands/HighContrast.theme.json` |
  | `ExperimentalDark` | `themes/expUI/expUI_dark.theme.json` |
  | `ExperimentalLight` | `themes/expUI/expUI_light.theme.json` |
  | `ExperimentalLightWithLightHeader` | `themes/expUI/expUI_light_with_light_header.theme.json` |
  | `Darcula` | `themes/darcula.theme.json` |

- **Tests:** in `LafManagerTest`, every listed theme's JSON loads (the existing test covers the new ones once they are listed), and `findTheme` finds all 8 ids.

### B2. Missing colours get IntelliJ's defaults (`ui/theme/Islands.kt`)

For every key in the "Correction" table of the second-pass addendum, the getter that reads it uses `color(key) { default }` or `color(key, light, dark)`, with the default from the "IntelliJ's default for each missing key" table.
- Where the default is another key, read that key through its own getter. For example, `DialogWrapper.southPanelDivider` falls back to the `Borders.color` getter, and `Borders.color` falls back to `#C0C0C0` / `#323232`.
- Do not change any value an Islands theme already resolves.

Test: a new `IslandsTest` that, for each of the 8 themes, reads every public colour getter in `Islands` without an exception. Set `LafManager.currentTheme` for each and restore Islands Dark after.

### B3. Layout without Islands (`ui/theme/Islands.kt`, `ui/component/SplitPane.kt`, `ui/ClientScreen.kt`)

| Getter | Islands | Not Islands |
|---|---|---|
| `islandGap` | as now | 0.dp |
| `islandRadius` | as now | 0.dp |
| new `panelLine` | 0.dp | 1.dp |
| new `panelLineColor` | — | `Borders.color` (with B2's default) |

- `SplitPane`: when `Islands.panelLine > 0`, its gap is `panelLine` and is painted in `panelLineColor`, the way the Build split does it (0df4599, `gap`/`gapColor`). The touch handle needs no change (user, 2026-11-30).
- `ClientScreen`: the stripes and the main toolbar get a 1 dp line in `panelLineColor` on the side that faces the panels: right of the left stripe, left of the right stripe, under the toolbar. Draw it only when not Islands.
- Everything that already reads `islandGap` or `islandRadius` follows by itself; do not add other branches.

### B4. Tool window header tabs (`ui/HeaderTabs.kt`)

Not Islands: no pill. Follow `JBDefaultTabPainter` with `ToolWindowTabTheme`:
- a tab that isn't selected gets `ToolWindow.HeaderTab.hoverBackground` only while hovered (`…hoverInactiveBackground` when its tool window isn't active);
- the selected tab gets an underline across its bottom edge, `ToolWindow.HeaderTab.underlineHeight` tall (else 3), corners `ToolWindow.HeaderTab.underlineArc` (else 4), in `underlineColor` when active and `inactiveUnderlineColor` when not.

The fallbacks and per-theme values are in the second-pass addendum. Islands keeps today's pill.

### B5. Editor tabs (`ui/ClientScreen.kt`, the tab strip at the `RoundedCornerShape(Islands.tabRadius)` pill)

Not Islands: follow `EditorTabTheme` from the third-pass addendum:
- strip background `EditorTabs.background`;
- the selected tab filled with `EditorTabs.underlinedTabBackground` and underlined `EditorTabs.underlineHeight` tall (Dark and Light: 4) in `EditorTabs.underlineColor` (inactive: `inactiveUnderlineColor`), corners 0;
- a line under the strip in `EditorTabs.underTabsBorderColor` (else `EditorTabs.borderColor`, else `Borders.color`).

### B6. Icon palettes (`ui/IconJar.kt`, `ICON_PALETTES`)

| Theme | `colors` | `checkbox` |
|---|---|---|
| Dark, Darcula | none | none |
| Light, Light with Light Header | none | the 9 `Checkbox.*` entries of `expUI_light.theme.json`, resolved through its named palette (`Gray14`, `Blue4`, …) as `UiThemePaletteScopeManager` does |
| High Contrast | `#CED0D6` → `#FFFFFF`, plus the `Actions.*` and `Objects.*` entries | its `Checkbox.*` entries |

Read the exact values from the files bundled in B1.

### B7. Editor scheme names (`session/EditorScheme.kt`, `PARENTS`)

Check that `EditorScheme.resolve` finds the backend scheme for each new `editorSchemeId` (`Dark`, `Light`, `High contrast`, `Darcula`), and add the parent chain IntelliJ uses for each. Look up the bundled schemes' `parent_scheme`.

### B8. Docs and checks

- Add an addendum to `docs/tool-windows.md` covering the non-Islands layout.
- Run `:compose:jvmTest`, `spotlessApply` and `:android:compileDebugKotlin`.
- Before shot: main build, Islands Dark. After shots: the welcome footer popup with 8 themes, then Dark, Light, Darcula and High Contrast with the Project tool window and the Terminal open.

## Addendum (2026-11-30, 21:40 IST): phase C research, keymaps

Sources: IntelliJ community 263.7307.200 (`platform/platform-impl/src/com/intellij/openapi/keymap/impl/`), and bytecode of JetBrains Client 263.7307.200 and of the IntelliJ IDEA 2026.3 backend (javap). The class and jar names are given with each finding.

### What the client lists in Keymap ▾

- `KeymapModel.items` = `KeymapManagerImpl.getKeymaps(KeymapSchemeManager.FILTER).sortedWith(keymapComparator)`.
  - `getKeymaps` drops every keymap whose presentable name starts with `$`.
  - `FILTER` drops `$default` on a Mac only.
- Which bundled keymaps load at all is decided per system by `DefaultKeymap` (`keymap.current.os.only`, true by default):

| System | Hidden | Default keymap (`defaultKeymapName`) |
|---|---|---|
| macOS | `Default for XWin`, `Default for GNOME`, `Default for KDE` | `Mac OS X 10.5+` |
| Windows | the same three Linux keymaps, and every macOS keymap (`Mac OS X`, `Mac OS X 10.5+`, `macOS System Shortcuts`, `Eclipse (Mac OS X)`, `Sublime Text (Mac OS X)`, `Visual Studio OSX`, …) | `$default` |
| Linux, and Android, where `SystemInfo.isMac` and `isWindows` are false | every macOS keymap | `Default for GNOME` on GNOME, `Default for KDE` on KDE, otherwise `Default for XWin` |

- Names shown in the popup (`KeymapModel.toName`): `Mac OS X 10.5+` → "IntelliJ (macOS)", `$default` → "IntelliJ (Windows)", and any other keymap → its presentable name (`DefaultKeymap.getKeymapPresentableName`).
- Order (`keymapComparator`): a keymap the user made sits right after its parent; the rest are sorted by name.
- Of the live Mac list in section 2, "macOS copy" and "IntelliJ IDEA Classic" are not part of the client's own files. "macOS copy" is the user's keymap: `macOS copy.xml` in `~/Library/Application Support/JetBrains/IntelliJIdea2026.3/keymaps/`, and `options/mac/keymap.xml` there holds `<active_keymap name="macOS copy" />`. "IntelliJ IDEA Classic" comes from the user's setup, not from the client distribution: no jar in the client has it. Ideate has no keymap editor, so it has no user keymaps and lists only the bundled files below.

### The client's keymap files

These are the files to bundle, following the user's rule "including the same files":

| Jar in the client | Files |
|---|---|
| `lib/intellij.platform.resources.jar` | `keymaps/$default.xml`, `Default for GNOME.xml`, `Default for KDE.xml`, `Default for XWin.xml`, `Emacs.xml`, `Mac OS X.xml`, `Mac OS X 10.5+.xml`, `macOS System Shortcuts.xml`, `Sublime Text.xml`, `Sublime Text (Mac OS X).xml` |
| `plugins/keymap-eclipse/lib/keymap-eclipse.jar` | `keymaps/Eclipse.xml`, `Eclipse (Mac OS X).xml` |
| `plugins/keymap-netbeans/lib/keymap-netbeans.jar` | `keymaps/NetBeans 6.5.xml` |
| `plugins/keymap-visualStudio/lib/keymap-visualStudio.jar` | `keymaps/Visual Studio.xml`, `Visual Studio OSX.xml` |

Each file has the form `<keymap version="1" name="…" parent="…">` followed by `<action id="…"><keyboard-shortcut first-keystroke="…" second-keystroke="…"/><mouse-shortcut …/></action>` entries. A child file lists only the actions it changes from its parent. Example: `Mac OS X 10.5+` has the parent `Mac OS X`, whose parent is `$default`.

### Saving the choice

`KeymapManagerImpl` keeps the choice in `keymap.xml`, stored once per system (`RoamingType.PER_OS`, so `options/mac/keymap.xml` on a Mac). It holds `<application><component name="KeymapManager"><active_keymap name="…"/></component></application>`. The element is written only when the keymap differs from `defaultKeymapName`, and a missing or blank value means the default keymap. Ideate keeps `laf.xml` in `~/.ideate/` (phase A), so `keymap.xml` goes there too.

### What the client sends the backend (`UnattendedHostSession`, `remdev-plugin/lib/modules/intellij.platform.frontend.split.jar`)

- When the session view opens, `viewSession$updateHostKeymap` sends the active keymap. It sends it again on every `KeymapManagerListener.TOPIC` event, in the same block that sends the theme (`setHostTheme`) and the editor colour scheme (`updateHostEditorColorScheme`).
- Signal: `RemoteControlSession.setHostKeymap` (an `ISignal<RemoteControlKeymap>`) on `codeWithMeUnattendedHostControlModel.session`.
- `convertKeymapToModel(keymap)` builds `RemoteControlKeymap(name, xmlText: ByteArray, parentName: String?, parentKeymap: RemoteControlKeymap?)`:
  - `xmlText` is `JDOMUtil.write(keymap.copy().writeScheme())` in UTF-8. For `$default` it is empty (`""`).
  - The parent is converted the same way, recursively, so the whole chain goes along. Example: `Mac OS X 10.5+` → `Mac OS X` → `$default`.
- Ideate already has the same session for `setHostTheme` (`session/LuxDialogs.kt`, `sendHostTheme`).

### What the backend does with it (`UnattendedHostRemoteControlHandler`, `remdev-plugin/lib/modules/intellij.platform.remoteController.backend.jar`)

- It advises `setHostKeymap` once per session. On each value it calls `convertKeymapsFromProtocol`, then `KeymapManagerEx.setActiveKeymap(result)`, then `scheduleSaveSettings`.
- `convertKeymapsFromProtocol(model)`:
  1. If the backend already has a keymap with that name, it uses its own and ignores the XML.
  2. Otherwise it converts the parent first, falling back to `DefaultKeymap.defaultKeymapName` and failing with "Can't get default keymap" if neither exists.
  3. It then builds a `RemoteKeymapImpl(name, xmlText, parent)` and adds it to the scheme manager. When the backend and the client do not share a config folder, that keymap is removed again when the session ends.
- When the session ends, the backend sets back the keymap it had before (`createControlModelOnProtocol$lambda$12`).
- So for every keymap that the backend also has (the Mac IntelliJ backend has `keymap-eclipse`, `keymap-netbeans` and `keymap-visualStudio`), the name alone decides. The XML matters only for a keymap the backend lacks. Whether the phone backend still has the three keymap plugins after our install script is not checked yet.

### Shortcuts the backend sends for each action (`BackendActionConverter.createKeymapShortcutsList`, `remdev-plugin/lib/modules/intellij.platform.backend.split.jar`)

- For every keymap in `KeymapManagerEx.getAllKeymaps()`, it takes `keymap.getShortcuts(actionId)`, drops blacklisted shortcuts (`isBlackListed`), and converts the rest (`toProtocol`).
- A keymap with no shortcuts left for that action is left out. `getShortcuts` already includes what the keymap inherits from its parents.
- So `ActionModel.keymapShortcutsList` already carries every keymap the backend has, under the backend's keymap names. A keymap added by `setHostKeymap` is included only for actions converted after it was added. A missing entry for the active keymap means "no shortcut in that keymap", provided the backend has that keymap.

### What Ideate does today

- Menus show the first keyboard shortcut of `MAC_KEYMAPS` (`"macOS"`, `"Mac OS X 10.5+"`) on a Mac, otherwise of `$default` (`session/ActionMenus.kt` `shortcut`, lines 341–370). The active keymap is not considered.
- Keys are handled by fixed code, not through a keymap:
  - `EditorView.navigationAction`: ⌘B / Ctrl+B, ⌥⌘B / Ctrl+Alt+B, ⌘[ ⌘] / Ctrl+Alt+← →;
  - `ClientScreen` window keys;
  - `LuxDialogView`, `BackendPopupView`, `TerminalView`.
- Counting `isMetaPressed`/`isCtrlPressed` gives 16 uses in `EditorView`, 6 in `TerminalView`, 4 in `LuxDialogView`, 3 in `ClientScreen` and 3 in `BackendPopupView`.
- JetBrains Client sends every key through `IdeKeyEventDispatcher`, which looks the key up in the active keymap to find action ids. Ideate has nothing like that.

### What phase C needs, and the open question

Settled by the findings:
- C1: Keymap ▾ in the footer after Theme ▾, listing the keymaps above per system, with the client's names and order, its prefix "Keymap: " and the `expui/general/keyboard.svg` icon.
- C2: `~/.ideate/keymap.xml` in IntelliJ's form.
- C3: bundle the 16 keymap XML files.
- C4: send `setHostKeymap` with the XML chain when the session binds and on every change.
- C5: menus show the active keymap's shortcut from `keymapShortcutsList`.

Open, for the user to decide: whether picking a keymap should also change which keys do what in Ideate. Following the client exactly means dispatching each key through the active keymap's shortcuts to action ids, as `IdeKeyEventDispatcher` does, and replacing the fixed key code in the five views above. That is much larger than C1–C5, and should be a step or row of its own.

## Addendum (2026-11-30, 22:00 IST): phase C, the user's decision and build steps C1–C5

The user's decision on the open question above (2026-11-30): yes. The chosen keymap also decides which keys do what in Ideate, as in the client. That part is step C6. It needs its own research (`IdeKeyEventDispatcher`, and which actions the client runs itself and which it sends to the backend), and it touches files that intellij-android-ui is changing for row 73, so it comes after C1–C5. Steps C1–C5 below do not touch EditorView, ClientScreen, TerminalView, LuxDialogView, BackendPopupView or SearchEverywherePopup.

### Correction to the phase C research addendum above

"IntelliJ IDEA Classic" is not from the user's setup. It is the presentable name of the client's own `Mac OS X.xml` keymap (`DefaultKeymap.getKeymapPresentableName`). Only "macOS copy" comes from the user's config folder. So the client's 16 files give every entry of the live Mac list except "macOS copy".

Standing rules for every step:
- No abbreviated names.
- `final`-style `val` everywhere.
- Fail fast with a message naming what is missing.
- Each class says in its KDoc which IntelliJ class it copies.
- Run `spotlessApply`, `:compose:jvmTest` and `:android:compileDebugKotlin` before every commit.

### C1. The 16 keymap files (resources)

- Copy the 16 files listed in "The client's keymap files" above, byte for byte, from JetBrains Client 263.7307.200 into `compose/src/commonMain/resources/keymaps/`, keeping their names (`$default.xml`, `Mac OS X 10.5+.xml`, …). The client's jars are under `~/Library/Caches/JetBrains/JetBrainsClientDist/JetBrainsClient-263.7307.200-aarch64.sit-89c5c2813f.ide.d/IntelliJ IDEA.app/Contents/`: `lib/intellij.platform.resources.jar` and `plugins/keymap-{eclipse,netbeans,visualStudio}/lib/*.jar`.
- Add a line to `docs/plans/welcome-theme-keymap.md` naming where they came from.

### C2. `ui/keymap/Keymap.kt`: the keymaps and the manager

- `class Keymap(val name: String, val parentName: String?, val resourcePath: String)`, IntelliJ's `KeymapImpl` with only what C1–C5 need.
  - `presentableName`: `DefaultKeymap.getKeymapPresentableName` (`DefaultKeymap.kt` line 124), every branch: `Mac OS X 10.5+` → "macOS", `$default` → "Windows", `Default for GNOME` → "GNOME", `Default for KDE` → "KDE", `Default for XWin` → "XWin", `Mac OS X` → "IntelliJ IDEA Classic" on a Mac and "IntelliJ IDEA Classic (macOS)" elsewhere, `NetBeans 6.5` → "NetBeans". Any other name loses a ` (Mac OS X)` or ` OSX` ending and gets ` (macOS)` instead: `Eclipse (Mac OS X)` → "Eclipse (macOS)", `Visual Studio OSX` → "Visual Studio (macOS)".
  - `fun xmlText(): ByteArray` reads the resource, like `UiTheme.themeJson()`. `$default` gives an empty array, as the client sends it.
- `object KeymapManager`, IntelliJ's `KeymapManagerImpl` plus `DefaultKeymap`:
  - `val allKeymaps: List<Keymap>`: the 16 files with the per-system hiding of `DefaultKeymap.isBundledKeymapHidden`, using `IS_MAC`. On Windows and Linux, including Android, there is no Mac. Ideate has no Windows-only case, because Android and Linux behave the same here. `parentName` comes from each file's root `parent="…"` attribute, read once with a regex. Never read a file whose parent is hidden.
  - `val defaultKeymapName`: `Mac OS X 10.5+` on a Mac, otherwise `Default for XWin`. Android is a generic Unix, neither GNOME nor KDE. On Linux desktop, use `XDG_CURRENT_DESKTOP` to pick GNOME or KDE, as `UnixDesktopEnv` does; read `UnixDesktopEnv.kt` and copy its test.
  - `var activeKeymap: Keymap by mutableStateOf(...)` with `fun setActiveKeymap(keymap)`. It saves through `storage` and calls the listeners, exactly as `LafManager.setCurrentLookAndFeel` does.
  - `fun addListener(listener: (Keymap) -> Unit): () -> Unit`, the same as `LafManager.addListener`.
  - `var storage: StoredText?`, `fun loadState(xml: String?)` and `fun getState(): String` for `keymap.xml`:
    - The form is `<application>\n  <component name="KeymapManager">\n    <active_keymap name="…" />\n  </component>\n</application>\n`.
    - `active_keymap` is written only when the keymap is not `defaultKeymapName`.
    - A name Ideate does not have, or a missing or blank one, loads `defaultKeymapName`, as `getActiveKeymapName` does.
  - `fun popupKeymaps(): List<Keymap>`: `KeymapModel.items`. Drop names starting with `$`, and drop `$default` on a Mac (`FILTER`). Sort with `keymapComparator` (for bundled keymaps only, that is by `presentableName`, case-insensitive as `compareByName`; read `KeymapManagerImpl.kt` lines 234–260 and copy it exactly).
- Startup (`desktop/.../Main.kt` next to `laf.xml`, and `android/.../MainActivity.kt` next to its `laf.xml` block): `KeymapManager.storage = FileText(dataFolder.resolve("keymap.xml"))` (Android: `preferenceText("ideate", "keymap.xml")`), then `loadState(storage.read())`.
- Tests in `compose/src/jvmTest/.../ui/keymap/KeymapManagerTest.kt`:
  - the Mac list equals the client's live list without the user's own entries: IntelliJ (macOS), Eclipse, Eclipse (macOS), Emacs, IntelliJ IDEA Classic, macOS System Shortcuts, NetBeans, Sublime Text, Sublime Text (macOS), Visual Studio, Visual Studio (macOS), in the client's order;
  - `getState` and `loadState` round-trip;
  - the default keymap writes no element;
  - an unknown name loads the default;
  - the parent chain of `Mac OS X 10.5+` is `Mac OS X` and then `$default`.

### C3. Keymap ▾ in the footer (`ui/WelcomeScreenRightTabComboBoxModel.kt`, `ui/WelcomeScreenRightTabImpl.kt`)

- `class KeymapModel : WelcomeScreenRightTabComboBoxModel<Keymap>()`:
  - `items = KeymapManager.popupKeymaps()`;
  - `currentItem` get and set through `KeymapManager.activeKeymap` and `setActiveKeymap`;
  - `toName`: `Mac OS X 10.5+` → "IntelliJ (macOS)", `$default` → "IntelliJ (Windows)", otherwise `presentableName`.
- `Footer()`: add a second item, `ComboBoxInfoPanelAction("Keymap: ", "expui/general/keyboard.svg", keymapModel, itemModifier)`, after Theme. The existing loop already gives Theme its 16 dp end gap and gives the last item none. Check that `expui/general/keyboard.svg` is in the icon jar Ideate reads (`IconJar`); if it isn't, stop and report.
- Update the KDoc on `Footer`, which currently says "Keymap ▾ comes with phase C".

### C4. Send the keymap to the backend (`session/LuxDialogs.kt`, beside `sendHostTheme`)

- `private fun sendHostKeymap(session: RemoteControlSession, keymap: Keymap)`:
  - log `"Host keymap: ${keymap.name}"`;
  - `session.setHostKeymap.fire(toModel(keymap))`, where `toModel` builds `RemoteControlKeymap(keymap.name, keymap.xmlText(), keymap.parentName, parent?.let(::toModel))` recursively along the parent chain, as `convertKeymapToModel` does.
- In `bind()`, inside the same `session.viewNotNull` block, right after the theme: send the active keymap, and add `KeymapManager.addListener { keymap -> onRd { sendHostKeymap(session, keymap) } }` to `sessionLifetime.onTermination`, as the theme does.
- Test in `jvmTest`: `toModel(Mac OS X 10.5+)` has parent `Mac OS X`, whose parent is `$default` with empty bytes and no parent.

### C5. Menus show the active keymap's shortcut (`session/ActionMenus.kt` `firstShortcut`)

- Pick the entry whose `keymapName == KeymapManager.activeKeymap.name`. Drop `MAC_KEYMAPS` and `DEFAULT_KEYMAP` if nothing else uses them; use `git grep` to check.
- No fallback to another keymap. A missing entry means that keymap has no shortcut for the action, as in IntelliJ.
- Menus that are already open are rebuilt from snapshot state, so a keymap change shows the next time a menu opens. Do not add more than that.
- Update `ActionMenusTest`, or add a test, for one action with `$default` and `Mac OS X 10.5+` entries under each active keymap.

### C-docs and checks

- Add an addendum to this plan saying what was built and where it differs.
- Live check, against the JetBrains Client on the same scratch backend:
  - the Keymap ▾ popup's list and order;
  - picking Emacs logs "Host keymap: Emacs";
  - the right-click menu then shows Emacs shortcuts (Copy's first Emacs shortcut is `control INSERT`, so ⌃Insert on a Mac, where macOS shows ⌘C);
  - restarting Ideate keeps Emacs (`~/.ideate/keymap.xml`).
- Before/After: the footer before (Theme ▾ alone), then after with Keymap ▾, its popup, and a menu in Emacs.

## Addendum (2026-11-30, 23:00 IST): phase C, what was built

### C1

- The keymap files in `compose/src/commonMain/resources/keymaps/` are copied byte for byte (`unzip`, no changes) from JetBrains Client 263.7307.200: `lib/intellij.platform.resources.jar` and `plugins/keymap-{eclipse,netbeans,visualStudio}/lib/*.jar` under `~/Library/Caches/JetBrains/JetBrainsClientDist/JetBrainsClient-263.7307.200-aarch64.sit-89c5c2813f.ide.d/IntelliJ IDEA.app/Contents/`.
- There are 15 files, not 16: the table in the research addendum lists 10 + 2 + 1 + 2, and the jars hold exactly those.

### C2–C5, and where the build differs from the plan

- C2: `compose/.../ui/keymap/Keymap.kt` holds `Keymap`, `KeymapManager` and `UnixDesktop` (IntelliJ's `UnixDesktopEnv`, only GNOME and KDE matter; the `XDG_CURRENT_DESKTOP` names are tried longest first, then `GDMSESSION`, then `KDE_FULL_SESSION`). `keymap.xml` is read at startup in `desktop/.../Main.kt` (`~/.ideate/keymap.xml`) and `android/.../MainActivity.kt` (preference `keymap.xml`). Tests: `KeymapManagerTest`.
- The plan was wrong about the parent chain. `Mac OS X 10.5+.xml` says `parent="$default"`, the same as `Mac OS X.xml`; it does not extend `Mac OS X`. So the chain sent for "macOS" is `Mac OS X 10.5+` → `$default`. The tests check a three-step chain instead: `Eclipse (Mac OS X)` → `Mac OS X 10.5+` → `$default` on a Mac, `Default for GNOME` → `Default for XWin` → `$default` elsewhere.
- `keymapComparator` (`compareByName`) puts the default keymap first, then sorts by presentable name with `NaturalComparator`. Ideate sorts case-insensitively; no bundled name has digits, so the result is the same.
- `presentableName` is a function taking `isMac` (default: this system), as are `allKeymaps`, `popupKeymaps` and `defaultKeymapName`, so the tests can check the Mac and non-Mac lists on any machine.
- C3: `KeymapModel` in `ui/WelcomeScreenRightTabComboBoxModel.kt`, and Keymap ▾ after Theme ▾ in `Footer()`. `expui/general/keyboard.svg` (and `keyboard_dark.svg`) is in the client's `intellij.platform.icons.jar`; the icon test now checks it.
- C4: `sendHostKeymap` in `session/LuxDialogs.kt`, sent on bind and on every change; `toModel` is a top-level `internal` function there so `HostKeymapTest` can check it. It fails fast when a keymap names a parent Ideate does not have.
- C5: `ActionMenus.firstShortcut` takes the entry named after the active keymap, with no fallback. `MAC_KEYMAPS` and `DEFAULT_KEYMAP` were used nowhere else and are removed. A Mac's `$default` is loaded (only left out of the popup), so the test checks `$default` on every system and `Mac OS X 10.5+` on a Mac only.
- Not checked live yet: the popup's list and order, "Host keymap: Emacs" in the log, Emacs shortcuts in a menu, and Emacs kept after a restart.

### Live check (2026-11-30, 21:50–21:56 IST, runtime session)

The check ran against a scratch IntelliJ 2026.3 backend, with Ideate from this branch driven through its agent MCP.

| Check | Result |
|---|---|
| First start, no `keymap.xml` | the log says "Host keymap: Mac OS X 10.5+"; the Project tree's right-click menu shows ⌘X, ⌘C, ⌘V, ⌥⌘L, ⇧⌘F9 |
| `keymap.xml` set to Emacs, restart | the log says "Host keymap: Emacs"; the same menu shows Cut ⇧⌦, Copy ⌥C, Paste ⌃Y, Reload from Disk ⌥U, and Reformat Code has no shortcut. These are the backend's Emacs entries; the backend drops `control INSERT` for Copy (`isBlackListed`) |
| Welcome footer | "Theme: Islands Dark ▾" then "Keymap: Emacs ▾" |
| Keymap ▾ popup | IntelliJ (macOS), Eclipse, Eclipse (macOS), Emacs, IntelliJ IDEA Classic, macOS System Shortcuts, NetBeans, Sublime Text, Sublime Text (macOS), Visual Studio, Visual Studio (macOS), with Emacs selected. This is the client's live list without the user's own "macOS copy" |
| Picking IntelliJ (macOS) in the popup | the log says "Host keymap: Mac OS X 10.5+" at once; `keymap.xml` is left with an empty `KeymapManager` component, as IntelliJ writes it for the default keymap |

## Addendum (2026-11-30, 22:10 IST): step C6 research, keys follow the keymap

User decision (row 51 g): the chosen keymap decides which keys do what, as in JetBrains Client.

### How JetBrains Client registers backend actions and their shortcuts

Source: `com.jetbrains.rdclient.actions.cwm.FrontendActionsRegistrationHost` in the client's `lib/intellij.rd.client.jar` (javap).

- `bindModel` advises `AsyncActionsModel.registerActions`, an `ISignal<List<ActionRegistrationModel>>`. The backend fires it with every action and group it has, each with its presentation and `keymapShortcutsList`. In the recorded session that came to 5.8 MB of log text (`docs/split-protocol.md`, "The heaviest rd messages"). Ideate does not listen to this signal today.
- Every backend action becomes a client action. If the client already has an action with that id, `shallKeepFrontendAction` decides whether the client keeps its own, comparing `ActionRemoteBehaviorSpecification` with the model's `remoteBehaviour`. Otherwise `createDelegatingActionOrActionHandler` makes one that sends the call to the backend.
- `registerKeymapShortcuts(actionId, keymapShortcutsList)`:
  1. For each entry, in reverse order, if the client has a keymap with that name, it calls `registerShortcuts(keymap, actionId, shortcuts)`. That returns at once when the client's keymap already has any shortcut for the action, and otherwise adds the backend's shortcuts. So the client's own keymap files win, and the backend only fills in actions they don't cover, mostly plugin actions whose shortcuts come from the plugins' `plugin.xml`.
  2. Then, for every client keymap, `removeUpperLetterShortcuts(keymap, actionId)` drops each single-stroke shortcut that is Shift plus a letter or common symbol (`com.jetbrains.rd.actions.ShortcutsKt.isUpperLetter`, `lib/intellij.rd.platform.jar`).

### How a key becomes an action in the client (`IdeKeyEventDispatcher`, `platform/platform-impl/src/com/intellij/openapi/keymap/impl/IdeKeyEventDispatcher.kt`)

- **States.** INIT, then WAIT_FOR_SECOND_KEYSTROKE after the first stroke of a two-stroke shortcut, such as Emacs `control X` then `control F`, then back to INIT.
- **Order of lookup** (`updateCurrentContext`):
  1. "Local" shortcuts first: actions registered on the focused component and its parents. In Ideate these are the lookup, usages, list and dialog keys each view handles itself today.
  2. Then the active keymap's action ids for the stroke (`keymap.getActionIdList(shortcut)`), in the keymap's order.
  3. If the user still holds the modifiers of the first stroke, the second stroke is also tried without them, so `control X`, `control F` matches an Emacs shortcut written as `control X`, `F`.
- **Running.** `processAction` updates the candidates and performs the first one that is enabled in the focused context. If none is enabled, the key goes on to the component as typing.
- **Typing guard.** In an editable text component, a letter or digit with no modifiers is never looked up as a shortcut. When a speed search is showing, plain letters, digits, Space and Backspace go to it.
- **Double Shift.** It is a keymap entry too: `$default.xml` has `<action id="SearchEverywhere"><keyboard-gesture-shortcut keystroke="shift SHIFT" modifier="dblClick"/>`, which `KeyboardGestureProcessor` handles.

### The terminal (`TerminalEventDispatcher`, `plugins/terminal/frontend/src/com/intellij/terminal/frontend/view/impl/TerminalEventDispatcher.kt`)

With "Override IDE shortcuts" on, which is the default, every key goes to the shell except the shortcuts of an allowed list (`isAllowedActionShortcut`, looked up in the active keymap):
- `ALLOWED_ACTION_IDS`: the tool window activators, Hide/Next/Previous window, Find in Path, GotoAction/File/Class/Symbol, RecentFiles, Switcher, the tool window tab actions, and the terminal's own actions: Terminal.CopySelectedText, Terminal.Paste, Terminal.ClearBuffer, Terminal.Find, Terminal.NewTab, Terminal.CloseTab, Terminal.LineUp/LineDown/PageUp/PageDown, Terminal.Escape, Terminal.SwitchFocusToEditor and the others in that list.
- Platform changes (`getAllowedActionIds`): on a Mac it adds CheckinProject; elsewhere it removes NextTab and PreviousTab, because the shell uses Alt+← and Alt+→.
- On Windows and Linux, Ctrl+E is not RecentFiles in the terminal.

So Ideate's fixed ⌘C/⌘V or Ctrl+Shift+C/V terminal code becomes the shortcuts of Terminal.CopySelectedText and Terminal.Paste in the active keymap.

### Backend-drawn dialogs and popups

Keys in `LuxDialogView` and `BackendPopupView` are sent to the backend as key events. The backend runs its own dispatcher with its own active keymap, which `setHostKeymap` (C4) now keeps the same as Ideate's. These two views need no change for C6.

### Ideate's key code today (origin/main 226c504)

| Where | What it does by fixed keys |
|---|---|
| `ui/ClientScreen.kt` root `onPreviewKeyEvent` | double Shift → Search Everywhere; Alt+\ → main menu (not on a Mac); ⌘O, ⇧⌘O, ⌥⌘O / Ctrl+N, Ctrl+Shift+N, Ctrl+Alt+Shift+N → Go to Class, File, Symbol |
| `ui/EditorView.kt` `onKey` | usages and lookup popups' Up/Down/Enter/Tab/Escape (local); ⌘C/Ctrl+C copy; `navigationAction` (⌘B, ⌥⌘B, ⌘[ ⌘]); Ctrl+Space completion; Enter, Backspace, Delete; ⌘V, ⌘X; ⌘Z, ⇧⌘Z; arrows, ⌘←/→, Home (smart), End, with Shift to select; ⌘A; otherwise typing |
| `ui/terminal/TerminalView.kt` `onKey` | ⌘C/V/A/K or Ctrl+Shift+C/V/A/K → copy, paste, select all, clear; everything else to the shell |
| `ui/SearchEverywherePopup.kt` | Tab and Shift+Tab → next and previous tab (SearchEverywhere.NextTab/PrevTab), plus list keys (local) |
| `ui/ProjectTreeView.kt` | tree keys (local: arrows, Enter) |
| `ui/dialog/DialogWrapper.kt` | Enter and Escape (local, IntelliJ's dialog keys) |
| `ui/lux/LuxDialogView.kt`, `ui/popup/BackendPopupView.kt` | sent to the backend (no change) |

`ActionMenus.runAction(actionId, place, timestamps, inputEvent, done, disabled)` already does what the dispatcher needs for a backend action: it asks the backend's `update` for the context, runs the action only when it is enabled, and calls `disabled()` otherwise.

## Addendum (2026-11-30, 22:10 IST): step C6 build steps

Standing rules: the same as C1–C5. Every class names in its KDoc the IntelliJ class it copies.

### C6a. The shortcut table (`ui/keymap/KeymapShortcuts.kt`)

IntelliJ's `KeymapImpl.getShortcuts` and `getActionIdList`, for the active keymap.

- **Parse.** `<action id>` → list of `<keyboard-shortcut first-keystroke="…" second-keystroke="…"/>`, and `<keyboard-gesture-shortcut keystroke="shift SHIFT" modifier="dblClick"/>`. Skip `mouse-shortcut`.
- **Key strokes.** A key stroke string is AWT's `KeyStroke.getKeyStroke` form: `meta shift O`, `control alt LEFT`, `alt BACK_SPACE`. Write `KeyStrokeText.parse(text): KeyStrokeModel?` that maps the modifier words (`shift`, `control`/`ctrl`, `meta`, `alt`, `altGraph`) to the `InputEvent.*_DOWN_MASK` bits and the key name to its `KeyEvent.VK_*` code. Use the names of every key that appears in the 15 files; a test reads all 15 and must parse every stroke.
- **Parent chain.** If the keymap lists an action, its shortcuts are exactly those; otherwise use the parent's, recursively (`KeymapImpl.getOwnOrBoundShortcuts`, read it). An `<action id="X"/>` with no children removes X's shortcuts.
- **Backend fill-in.** Listen to `AsyncActionsModel.registerActions` in the session (next to where `ActionMenus` is set up) and keep the latest `actionId → keymapShortcutsList` map. For an action that the chain gives no shortcuts, take the backend entry for the active keymap's name. Then drop single-stroke Shift+letter or Shift+common-symbol shortcuts from every action (`isUpperLetter`).
- **API.** `object KeymapShortcuts` with:
  - `fun shortcutsOf(actionId): List<KeyboardShortcutModel>` (the menus use this);
  - `fun actionIdsFor(first: KeyStrokeModel, second: KeyStrokeModel? = null): List<String>` in keymap file order, then the backend's ids;
  - `fun hasSecondStroke(first): Boolean`;
  - `fun gestureActionIds(): Map<String, List<String>>` for `shift SHIFT` and the other `dblClick` gestures.
- Rebuild when `KeymapManager.activeKeymap` changes, and when the backend's registrations arrive.

### C6b. Key event to key stroke (`ui/keymap/KeyEventStrokes.kt`)

- `fun keyStrokeOf(event: KeyEvent): KeyStrokeModel?` maps Compose `Key` constants to `KeyEvent.VK_*` codes with one `when`, in common code (letters, digits, F1–F12, arrows, Home, End, Page Up/Down, Enter, Tab, Escape, Backspace, Delete, Insert, Space, punctuation). Modifiers come from `isShiftPressed`, `isCtrlPressed`, `isAltPressed` and `isMetaPressed`.
- The modifier keys alone give null.
- A test covers ⌘O, Ctrl+Shift+N, Alt+Backspace and F12.

### C6c. The dispatcher (`ui/keymap/KeymapDispatcher.kt`)

IntelliJ's `IdeKeyEventDispatcher` with INIT and WAIT_FOR_SECOND_KEYSTROKE.

- `fun dispatch(event: KeyEvent, context: KeyContext): Boolean`.
- `interface KeyContext { fun perform(actionId: String): Boolean; val editableText: Boolean; fun runOnBackend(actionId: String, disabled: () -> Unit) }`.
  - `perform` runs an action the view handles itself and returns false for an id it doesn't know.
  - `runOnBackend` calls `ActionMenus.runAction` with the view's place and timestamps.
- **Order.**
  1. With `editableText` and no modifiers, a letter or digit returns false at once (typing).
  2. Find the ids for the stroke. If any has a second stroke and none is single-stroke, wait for the second stroke, show "Waiting for second stroke" in the status bar text, and return true.
  3. Try each id with `context.perform`.
  4. If none ran, send the first id the backend registered to `runOnBackend`; on `disabled()`, try the next one. This is a ponytail point: IntelliJ updates all candidates first and runs the first enabled one, while Ideate goes through the list one by one, because each update is a backend round trip.
  5. Return whether any id matched, so a matched key never types.
- Double Shift and the other `dblClick` gestures come from `gestureActionIds()`. Move `onDoubleShiftKey`'s timing into the dispatcher unchanged.

### C6d. Editor (`ui/EditorView.kt`)

- Keep the usages and lookup blocks first: they are local shortcuts.
- Then call the dispatcher, with a `KeyContext` whose `perform` maps action ids to the existing functions:
  - `EditorLeft`, `EditorRight`, `EditorUp`, `EditorDown` and their `WithSelection` forms;
  - `EditorLineStart`, `EditorLineEnd` (+ `WithSelection`); `EditorTextStart`, `EditorTextEnd` if the keymap has them;
  - `EditorEnter`, `EditorBackSpace`, `EditorDelete`;
  - `$Copy`, `$Cut`, `$Paste`, `EditorPasteSimple`, `$Undo`, `$Redo`, `$SelectAll`;
  - `CodeCompletion`.
- `GotoDeclaration`, `GotoImplementation`, `Back` and `Forward` go to the backend through `runOnBackend`, as `navigationAction` does today. Delete `navigationAction`.
- The console (read-only) accepts only `$Copy`, `$SelectAll` and the moves.
- Typing stays where it is: `typeCharacter` when the dispatcher returns false.
- Smart Home stays inside `EditorLineStart`.

### C6e. Window keys (`ui/ClientScreen.kt`)

- Replace the fixed ⌘O and Alt+\ code with a root `KeyContext`:
  - `GotoClass`, `GotoFile` and `GotoSymbol` open Search Everywhere on that tab;
  - `SearchEverywhere` (the gesture) opens it as today;
  - `MainMenuButton.ShowMenu` opens the main menu, with the existing `mainMenuButton` check.
- Any other id goes to `runOnBackend` with the root's place.

### C6f. Terminal (`ui/terminal/TerminalView.kt`)

- Before sending a key to the shell, check whether the stroke starts a shortcut of an allowed id (C6 research list, with the Mac and non-Mac changes) in the active keymap.
  - `Terminal.CopySelectedText` → `copy`, `Terminal.Paste` → `paste`, `Terminal.ClearBuffer` → `actions.clearBuffer`; `$SelectAll` stays as today's ⌘A.
  - Any other allowed id goes up to the root dispatcher.
- Everything else goes to the shell as today.
- The context menu's shortcut texts come from `KeymapShortcuts.shortcutsOf`.

### C6g. Search Everywhere (`ui/SearchEverywherePopup.kt`)

- Tab and Shift+Tab become `SearchEverywhere.NextTab` and `SearchEverywhere.PrevTab` from the keymap.
- The list keys stay local.
- Tell intellij-android-ui before editing this file.

### C6h. Menus (`session/ActionMenus.kt`)

- `firstShortcut` reads `KeymapShortcuts.shortcutsOf(actionId)` instead of the backend's entry, so a menu shows the client's own keymap file. Example: Emacs Copy's first shortcut is `control INSERT`, which the backend drops.
- Also the editor and terminal context menus' fixed shortcut texts.

### C6 checks

- Unit tests for C6a–C6c:
  - every stroke in the 15 files parses;
  - Emacs `control X`, `control F` waits and then finds OpenFile;
  - macOS ⌘O is GotoClass;
  - a letter in an editable text types.
- Live, in Emacs and in macOS:
  - ⌥⇧, (Emacs `EditorTextStart`), arrows, ⌃Y paste and ⌘O in macOS;
  - the terminal keeps Ctrl+C as the interrupt on the Mac, and ⌘C copies.
- On Android with a hardware keyboard if one is at hand; otherwise say it was not checked.

### Correction to the C6 checks above

The Emacs shortcut `control X`, `control F` is `GotoFile`, not OpenFile (`Emacs.xml`: `<action id="GotoFile"><keyboard-shortcut first-keystroke="control X" second-keystroke="control F"/>`). The test and the live check use GotoFile, which in Ideate opens Search Everywhere on the Files tab.

## Addendum (2026-11-30): step C6, what was built

One commit per step: C6a `3d47eb2`, C6b `e34d0ec`, C6c `c906e88`, C6h `94baefa`, C6d `b1839b2`, C6e `74e3abb`, C6f `6f45b02`, C6g `8628002`. `:compose:jvmTest` passes (353 tests).

### What was built

- C6a: `ui/keymap/KeymapShortcuts.kt` holds `KeyStrokeText` (`KeyStrokeAdapter.getKeyStroke`) and `object KeymapShortcuts` with `shortcutsOf`, `actionIdsFor`, `hasSecondStroke`, `gestureActionIds`, plus `backendRegistered` and `isBackendAction`. `ClientSession` advises `asyncActionsModel.registerActions` just before `ActionMenus` is made and keeps only `actionId → keymapShortcutsList`. The table is built again when the active keymap's name or the backend map changes; it reads `KeymapManager.activeKeymap` when asked, so no listener is needed (`loadState` sets the keymap without calling listeners). Tests: `KeymapShortcutsTest`.
- C6b: `ui/keymap/KeyEventStrokes.kt`, `keyStrokeOf(event)` and a `keyStrokeOf(key, shift, control, alt, meta)` the test can call without building a Compose `KeyEvent`. Tests: `KeyEventStrokesTest`.
- C6c: `ui/keymap/KeymapDispatcher.kt`, `interface KeyContext` and `object KeymapDispatcher` (`dispatch`, `performOwn`, `isWaiting`, `doubleShiftActionIds`, `waitingText`). Tests: `KeymapDispatcherTest` (Emacs `control X`, `control F` → GotoFile, the two-second timeout, ⌘O / Ctrl+N → GotoClass, a letter in editable text types).
- C6h: `ActionMenus.firstShortcut` reads `KeymapShortcuts.shortcutsOf`; new `ActionMenus.shortcutText(actionId)`. The editor's own menu and the terminal menu take their shortcut texts from it.
- C6d: `EditorView.onKey` keeps the usages and lookup blocks, then calls the dispatcher; `performEditorAction` maps the ids. `navigationAction` is deleted. `EditorActions.runAction` now takes a `disabled` callback; `ClientSession.runEditorAction(actionId, disabled = {})`.
- C6e: the root's `rootKeys` context in `ClientScreen`; `ClientSession.runWindowAction`.
- C6f: `TerminalView.onKey` with IntelliJ's allowed list (`TERMINAL_ALLOWED_ACTION_IDS`, Mac and non-Mac changes, the Ctrl+E rule).
- C6g: Tab and Shift+Tab in Search Everywhere are `SearchEverywhere.NextTab` and `PrevTab` from the keymap.

### Where the build differs from the plan

1. **Mac OS X keymaps swap Ctrl and ⌘ in what they inherit.** The plan said "otherwise use the parent's". `DefaultKeymap.kt` makes every keymap whose name starts with "Mac OS X" a `MacOSDefaultKeymap`, whose `convertShortcut` swaps Ctrl and Meta in the parent's shortcuts (`mapModifiers`). So `$default`'s Reformat Code `control alt L` is `meta alt L` in "Mac OS X 10.5+" (the live check of C5 saw ⌥⌘L). `KeymapShortcuts` does the same; a test checks it.
2. **Keymap files are read case-insensitively and with spaces around `=`.** `KeyStrokeAdapter` lower-cases names (the files have `shift f2`, `Enter`, `left`), and `$default.xml` has `<action id ="…">` and `<action  id="…">`. The test reads every stroke in the 15 files and also compares each with AWT's `KeyStroke.getKeyStroke`.
3. **No Terminal.* action is in the keymap files.** Their shortcuts are in the terminal plugin's `plugin.xml` (`Terminal.CopySelectedText`: `control C` and `control INSERT` for `$default`, plus `control shift C` for XWin; `Terminal.ClearBuffer`: `meta K` for the Mac keymaps only). So the terminal's copy, paste and clear keys come only from the backend's `registerActions`; until those arrive the terminal has none. Ctrl+Shift+K no longer clears the buffer on Linux, because no keymap gives Clear Buffer a shortcut there.
4. **Copy in the terminal is off without a selection**, as `TerminalCopyTextAction` is, so where the keymap makes Ctrl+C Copy (`$default`, XWin) Ctrl+C still reaches the shell when nothing is selected.
5. **The root takes only its own actions before the focused view, and the rest after it.** Compose's `onPreviewKeyEvent` runs at the root before the editor, so a root that sent every id to the backend would take the editor's keys. The root's preview handler calls `performOwn` (Go to Class, File, Symbol, Search Everywhere, the main menu; nothing sent to the backend and no waiting started), as it took ⌘O before. A new `onKeyEvent` on the root runs the whole dispatcher for keys no view took and for the root's own keys when it has the focus; this is the "goes up to the root dispatcher" of C6f. That is one line outside the root `onPreviewKeyEvent` handler, plus the `rootKeys` context, the double Shift lambda (the `DoubleShift` instance moved into the dispatcher) and one `LaunchedEffect` that shows `waitingText` as the screen's notice. The backend actions the root runs get the project's context only (`runWindowAction`), not the editor's, so an editor action is disabled there as in IntelliJ with the focus elsewhere.
6. **One dispatcher for the window** (`object KeymapDispatcher`), so the root can finish a two-stroke shortcut the editor started: Emacs `control X` waits in the editor, and the root's preview handler runs GotoFile on `control F`.
7. **The root's Go to ids are taken even when Search Everywhere can't open** (no project yet, or it is already open), so the editor never sends GotoClass to the backend.
8. **The terminal eats ⌘ keys it doesn't use** instead of letting them up, as IntelliJ's terminal sends every key not on the allowed list to the shell; otherwise ⌘W and similar would now reach the root dispatcher and the backend.
9. **A wrong second stroke is eaten and the wait goes on**, as `inSecondStrokeInProgressState` does, until the two-second timeout, checked when the next key comes (no timer).
10. **"Waiting for second stroke" shows as the screen's notice** (3 s), since Ideate has no status bar text.
11. **Smaller changes in the editor.** ⌘← (`EditorLineStart`) is now the smart Home too, as in IntelliJ. A read-only file's edit keys are taken and do nothing. Keys the keymap gives a backend action Ideate doesn't run itself (Tab → `EditorTab`, Escape → `EditorEscape`, ⌥← → `EditorPreviousWord`, ⌘D → `EditorDuplicate`, …) now go to the backend through `runEditorAction`; before, they did nothing or moved one character. The console now takes the moves and `$SelectAll` too.
12. **`ActionMenusTest`** now expects Emacs Copy's first shortcut to be Ctrl+Insert (`Emacs.xml`), not none.
13. **Only double Shift is detected** of the keymaps' `dblClick` gestures (ponytail in the dispatcher); double Ctrl and `meta 1` are not.

### Not done

- intellij-android-ui was not told before `SearchEverywherePopup.kt` was edited (C6g); the coordinator does that.
- Not checked live: everything in the C6 checks (Emacs and macOS keys, ⌃Y paste, ⌥⇧, `EditorTextStart`, the terminal's Ctrl+C and ⌘C, the backend actions the editor now sends, Android with a hardware keyboard).

## Addendum (2026-11-30, 22:50 IST): step C6 live check, two fixes, the backend's saved keymap

### Live check (desktop, demo backend on 5994, driven through the agent MCP)

| Keymap | Key | Result |
|---|---|---|
| Mac OS X 10.5+ | ⌘← / typing / Tab / ⌘Z / ⌘O / SE Tab | smart Home, types, backend `EditorTab`, undo, SE Classes, SE Files |
| Emacs | ⌥⇧, | caret to 1:1 (`EditorTextStart`) |
| Emacs | Ctrl+X then Ctrl+F | "Waiting for second stroke", then SE Files (`GotoFile`) |
| Emacs | Ctrl+/ | undo |
| Emacs | Ctrl+C on `sleep 30` in the terminal | interrupts (after fix 1) |
| Mac OS X 10.5+ | Ctrl+C on `sleep 30` | interrupts |
| Mac OS X 10.5+ | select "mac-copy", ⌘C | clipboard holds `mac-copy` (after fix 2) |
| Mac OS X 10.5+ | ⌘V | pastes at the prompt |
| Mac OS X 10.5+ | ⌘K | `clearBuffer` runs: scrollback cleared, screen kept, as on main |

### Fixes (commit "C6: terminal plugin shortcuts in the named keymaps; Ctrl+letter from the key")

1. **Ctrl+letter in the terminal comes from the key, not the character.** The agent MCP's `press` sends `KeyEvent.CHAR_UNDEFINED`, so `controlCharacter('￿')` was null and Ctrl+C did nothing. `TerminalView.onKey` now maps `Key.A..Key.Z` (with Ctrl, without Alt) to control characters 1..26 before reading the character. This also covers a real keyboard that already reports `\u0003`.
2. **Item 3 of "Where the build differs from the plan" was wrong: the backend never registers the terminal's own actions.** A debug line showed `isBackendAction("Terminal.CopySelectedText") == false` and no shortcut for it, so ⌘C in the terminal did nothing. In JetBrains Client these shortcuts come from the client's own terminal plugin (`plugins/terminal/resources/META-INF/plugin.xml` and `frontend/resources/intellij.terminal.frontend.xml`), whose `<keyboard-shortcut keymap="…">` lines IntelliJ adds to the named keymap; children inherit them. `KeymapShortcuts.PLUGIN_SHORTCUTS` now holds those lines for the three actions Ideate's terminal runs itself and merges them when the named keymap file is read:

   | Keymap | Terminal.CopySelectedText | Terminal.Paste | Terminal.ClearBuffer |
   |---|---|---|---|
   | `$default` | `control C`, `control INSERT` | `control V`, `shift INSERT` | none |
   | `Default for XWin` | `control shift C`, `control C`, `control INSERT` | `control shift V`, `control V`, `shift INSERT` | none |
   | `Mac OS X`, `Mac OS X 10.5+` | inherited and swapped: `meta C`, `meta INSERT` | `meta V`, `shift INSERT` | `meta K` |
   | `Emacs` | inherited: `control C` (no selection → the shell gets it) | inherited: `control V` | none |

   Test: `KeymapShortcutsTest` "the terminal plugin's own shortcuts go into the named keymaps and are inherited". The backend-fill test now uses `Terminal.SmartCommandExecution.Run` as its example. 354 tests pass.

### Not fixed, noted in pending

- **Alt+F12 (`ActivateTerminalToolWindow`) does nothing.** The root sends it to the backend (`runWindowAction`), which activates its own tool window; Ideate's terminal panel is its own and doesn't follow. Same for the other `Activate…ToolWindow` ids. Opening tool windows by key never existed before C6.

### fable's risk check (1): does the keymap Ideate sends stay on the backend?

Backend `be33` with its own config folder; on a Mac the setting is `config/options/mac/keymap.xml` (per-OS storage), and the default keymap (`Mac OS X 10.5+`) writes no file.

| Run | What happened | `options/mac/keymap.xml` after |
|---|---|---|
| 1 | Ideate connects with Emacs (22:38), backend stopped with `remote-dev-server.sh stop` while connected | `<active_keymap name="Emacs" />` (written 22:38, kept after stop) |
| 2 | file removed, backend started, Ideate connects with Emacs (22:45), Ideate quits (22:46), wait 60 s, backend stopped | no file: the keymap went back to the default when the client left |

So `UnattendedHostRemoteControlHandler` puts the old keymap back when the session ends, but a backend stopped while a client is connected keeps the client's keymap for its next start. This is the backend's own code, so JetBrains Client does the same. Noted in pending; nothing to change in Ideate.

### Android, Mac keyboards, and the 15 files

- **Android uses `Default for XWin`** as its first keymap (decided in C2, `Keymap.defaultKeymapName`): `SystemInfo` on Android is neither Mac nor GNOME/KDE, the same branch IntelliJ takes on any other Unix.
- **Open question for the user:** a phone with a Mac keyboard (⌘ keys) still starts on XWin, and the Keymap ▾ list hides the macOS keymaps there (`isBundledKeymapHidden`), so a Mac keyboard user can't pick one. Noted in pending as a question.
- **Checksums** (SHA-256, first 16 hex digits) of the 15 files in `compose/src/commonMain/resources/keymaps/`, copied unchanged from IntelliJ 263.7307.200:

| File | SHA-256 (first 16) |
|---|---|
| `$default.xml` | `e19ba094debcfcad` |
| `Default for GNOME.xml` | `bbb3c598d9e44df1` |
| `Default for KDE.xml` | `d8e5ca7739be74d3` |
| `Default for XWin.xml` | `4b7863f55ce7d46d` |
| `Eclipse (Mac OS X).xml` | `8e96fcabf392eed4` |
| `Eclipse.xml` | `71018c91fb179663` |
| `Emacs.xml` | `195f1dfbb4626b6d` |
| `Mac OS X 10.5+.xml` | `c15f4ddcacbf5835` |
| `Mac OS X.xml` | `f98fdcba5763d0da` |
| `macOS System Shortcuts.xml` | `8ad566fe91bc6835` |
| `NetBeans 6.5.xml` | `f526663f377f0fe5` |
| `Sublime Text (Mac OS X).xml` | `28d9732d85e814bc` |
| `Sublime Text.xml` | `6f09720a39ba3318` |
| `Visual Studio OSX.xml` | `3713841c0c727c4f` |
| `Visual Studio.xml` | `d3f15d76a506ebe2` |

## Addendum (2026-12-01, 01:05 IST): row 51 (i), the tool window keys

### What JetBrains Client does

`ActivateToolWindowAction` (platform-impl `com/intellij/ide/actions/ActivateToolWindowAction.kt`) is `ActionRemoteBehaviorSpecification.Frontend`, so in split mode JetBrains Client runs it itself, on its own tool windows. The backend never gets the action. There is one action per tool window, and `Manager.getActionIdForToolWindow` builds its id as `"Activate" + id.replace(" ", "") + "ToolWindow"`:

| Window id | Action id | `$default` | `Mac OS X 10.5+` |
|---|---|---|---|
| `Project` | `ActivateProjectToolWindow` | alt 1 | meta 1 |
| `Problems View` | `ActivateProblemsViewToolWindow` | alt 6 | meta 6 |
| `Terminal` | `ActivateTerminalToolWindow` | alt F12 | alt F12 |

`actionPerformed` handles two cases:
- **Focus in the editor, or in another window:** the action runs `activateToolWindow(id, autoFocusContents = true)`. The window opens, shows, and the focus moves into its content.
- **Focus already in this window** (`id == activeToolWindowId`): the action runs `hideToolWindow(id, moveFocus = true)`. The window hides and the focus goes back to the editor.

### What Ideate does now (`ClientScreen.kt`)

- **Who takes the key:** `rootKeys.perform` gives the action id to `ToolWindowKeys.activate`. That looks the id up among the bar's windows, using `activateToolWindowActionId`, IntelliJ's rule above. The root sees every key first (`performOwn` in `onPreviewKeyEvent`), so the keys work from the editor, the terminal and the trees. That matches IntelliJ, and the terminal's `TERMINAL_ALLOWED_ACTION_IDS` lets these ids through as well. An id that is not one of Ideate's windows still goes to the backend, as before.
- **Which window is active:** each window's `onFocusChanged` sets `activeWindow`, Ideate's version of `activeToolWindowId`.
- **Not active:** if the window isn't on screen, `barClick` opens and shows it, using the same rule as its stripe button. Then the window's content takes the focus. The `FocusRequester` sits on the content box and not on the whole panel; on the panel, the first focusable thing inside, a header button, took the focus. The request runs in a `LaunchedEffect` once the window has been composed.
- **Active:** `closeWindow`, then the focus goes to the editor's text area. The `FocusRequester` is on `EditorView`, not on the island, whose tabs come first. This also runs in a `LaunchedEffect`, after the next composition: closing the bottom area composes the editor anew, and a focus given before that was dropped (seen live: `editorTook=true`, then focus false). If the editor is off screen (a phone held upright on a side page), the root takes the focus so the keys keep working.

### Live check (desktop, macOS keymap, own backend `be33` on port 5994, driven through the agent MCP)

| Step | Result |
|---|---|
| Editor focused, ⌥F12 | Terminal opens at the bottom; `type "echo term51i"` lands in the shell |
| ⌥F12 again | Terminal hides; `type "ed51i"` lands in the editor at the caret (8:6) |
| Editor focused, Project open, ⌘1 | Project takes the focus; ↓ selects the first row, `demo` |
| ⌘1 again | Project hides; the caret shows in the editor |
| ⌘6 | Problems opens in place of the Terminal, as in IntelliJ: same place, one window per place |

Found along the way: the agent MCP's `press` of a letter types nothing, because it sends `CHAR_UNDEFINED`. Use `type` for text.

Test: `KeymapShortcutsTest` "the tool window keys reach Ideate's windows by IntelliJ's action ids".

### fable's question on `KeymapDispatcher.dispatch` (checked by reading, not live)

`dispatch` returns true as soon as the keymap names an action for the stroke, even when the backend then answers that the action is disabled. IntelliJ's `IdeKeyEventDispatcher` lets the key through in that case.

In Ideate this matters only at the window root (`onKeyEvent` in `ClientScreen`). That handler runs last, after the focused view. A tree or list handles Enter, Delete and the arrows in its own key handler, which runs first, so the root never sees those keys.

A key that does reach the root and is taken there would otherwise go:
- in Compose, nowhere;
- on desktop, to AWT, which then gives the system menu bar's accelerators a chance;
- on Android, to the Activity.

The menu bar runs the same action ids, so nothing is lost there. Not changed; noted in pending row 51 as (l), so it is checked live on Android with a hardware keyboard.

## Addendum 2026-12-02 02:27 IST: row 51 (c), why the client's theme popup rows were 22 pt

- The footer's Theme ▾ popup is a plain list popup (`WelcomeScreenRightTabImpl` `createPopup`: `JBPopupFactory.createListPopup(BaseListPopupStep)`).
  In the New UI its rows are `JBUI.CurrentTheme.List.rowHeight()` (`PopupListElementRenderer`, `PopupUtil.configListRendererFixedHeight`), the key
  `List.rowHeight`. Islands Dark sets `"List": {"rowHeight": 24, "rowHeight.compact": 22}` (`themes/islands/ManyIslandsDark.theme.json`,
  `intellij.platform.resources.jar`); `LafManagerImpl` uses the `.compact` values only when `UISettings.uiDensity` is `COMPACT`
  (the default is `DEFAULT`, `UISettingsState`).
- The scratch JetBrains Client (and the scratch backend) start with an empty config folder, so on first run they **import settings from the
  user's own IntelliJ**: the client log says `Importing configs: oldConfigDir=[~/Library/Application Support/JetBrains/IntelliJIdea2026.3]`
  (read only; the user's folder is not written). Both scratch configs then hold `<option name="UI_DENSITY" value="COMPACT" />` in
  `options/ui.lnf.xml`: the user's IntelliJ runs in compact mode. That is where the live 22 pt came from.
- So with IntelliJ's default density the rows are 24, as Ideate draws them; 22 is the user's compact mode. Ideate has no UI density setting.
  The size is left at 24, and the choice is parked in pending row 51 (c) for the user: keep IntelliJ's default 24, or follow compact mode.
- Measuring the popup live again tonight did not work: the client's windows were readable through accessibility, but the popup closes
  when the agent tool hands focus back after its click.
- Side note for test runs: any scratch backend or client started on an empty config imports the user's IntelliJ settings the same way.

## Addendum 2026-12-02 03:09 IST: a key whose actions are disabled goes on (row 51 l)

`IdeKeyEventDispatcher.processAction` keeps a key only when an action ran (`return chosen != null`), after
`Utils.runUpdateSessionForInputEvent` has waited for every candidate's `update` on the UI thread
(`runWithPotemkinOverlayProgress`). Ideate's `KeymapDispatcher.run` now does the same: it waits for the backend's
answer, which comes on the rd thread, for up to `BACKEND_ANSWER_MS` (500); when every candidate is disabled,
`dispatch` returns false and the key goes on to the focused field, the window root's own dispatch, and then the
system. No answer in time keeps the key, as before. `KeyContext.runOnBackend` and `ActionMenus.runAction` now
report enabled as well as disabled (ideate-editor 55154fc; test `a key whose backend action is disabled is not
taken`, which fails without the change).

- **Desktop menu bar:** the macOS bar's items run the same ids (`ActionMenus` builds each with
  `onItem(child.actionId, presentation)`), and an accelerator fires only for an item the last refresh showed
  enabled. So a key let through at most asks the backend for the same id again.
- **Android, checked** (emulator with `hw.keyboard=yes`, Escape sent as a hardware key with `input keyevent 111`,
  editor focused on Main.java): the backend answered `EditorEscape` and `Vcs.Commit.CloseDialog` disabled, and 4 ms
  later the system ran `closeSystemDialogs`, its own handling of an Escape no app took. The same build with
  55154fc reverted got the same two answers and no `closeSystemDialogs`: the key was swallowed.

## Addendum 2026-12-02 06:06 IST: shortcuts in a tool window's context (row 146)

A shortcut pressed in the Commit window's changes list (Ideate's own tree, not a backend canvas) went to the window root, which asked the backend in the project's context only. ⌘D then found every candidate disabled (`Compare.SameVersion is disabled`). Two changes:

| Before | After |
|---|---|
| Root keys: `ActionTimestampSetModel(ProjectTimestampModel(project))` always | `ClientSession.toolWindowContext(project, activeToolWindow, …)`: the Commit list sends `TOOL_WINDOW_ID "Commit"` plus `CHANGES_VIEW_SELECTION` (as its right-click menu does); the Project tree sends its selected row and the Project window (as the main menu does). Any other window: the project's, as before. |
| Backend candidates asked in keymap order: `CompareTwoFiles`, `Diff.ShowDiff`, `Compare.SameVersion` | `KeymapDispatcher.promote` applies IntelliJ's `VcsActionPromoter` pairs: `Compare.SameVersion` before `CompareTwoFiles`, etc. Without it ⌘D opened "Select File to Compare". |

ClientScreen's `activeWindow` (the window holding the focus) is copied into `ClientSession.activeToolWindow` with a `SideEffect`. Checked live on desktop: Main.java selected in the Commit list, ⌘D opens the Diff tab (HEAD vs Local). Tests: ToolWindowContextTest (3), KeymapDispatcherTest.vcsPairsAreAskedInPromotedOrder.

Other panels: Structure, Problems, the backend trees (Gradle, Packages) and Build keep the project's context; their right-click menus use the editor's (Structure) or none of their own, so nothing differs yet. ponytail: the other promoters (diff, editor, terminal) are not copied; add one when a key picks the wrong action.

## Addendum 2026-12-04 05:53 IST: High Contrast against JetBrains Client, row 51 (e) and (f) (runtime)

**For the fix, by ui after row 161 (fable's decision): all three differences, with the client as the reference.** No
code here. Ideate c55ba40; JetBrains Client 263.7307.200. High Contrast was set only in scratch `laf.xml` files (the
scratch client's config, removed again after each run, and Ideate's scratch `-PideateData`). The client and Ideate ran
one after the other on fresh scratch backends, because a join link takes only one client. The client's colours were
read with client-inspector's new `ui_color` tool (UIManager, the theme's resolved value). Pixels are at screen
scale 2.

### Cause: High Contrast is an Islands theme in the client

`HighContrast.theme.json` has `"parentTheme": "Islands Dark"` and no `"Islands"` key of its own. It inherits
`"Islands": 1` from `ManyIslandsDark.theme.json`, and overrides only `Island.arc` 0, `Island.arc.compact` 0,
`Island.ToolWindow.insets` "1,0,0,0", `Island.Editor.insets` "0,0,0,0" and `Islands.emptyGap` 0. The result is
square islands that touch, with `Island.borderColor` #C4C4C4 (read live) as the lines between them. Ideate's
`UiTheme.isIslands` (`compose/…/ui/theme/UiTheme.kt:42`, `ISLANDS_KEY` at line 94) looks only at the theme's own
JSON, so High Contrast gets the whole non-Islands layout of phase B. Every `isIslands` branch is therefore suspect
for High Contrast:

| Place | What it switches | High Contrast in the client |
|---|---|---|
| `ui/theme/UiTheme.kt:42`, `:94` | `isIslands` from the theme's own JSON only | should follow `parentTheme` (Islands Dark has `"Islands": 1`) |
| `ui/theme/Islands.kt:252` `islandRadius` | 10 dp (compact 8) or 0 | `Island.arc` 0: square, 0 either way |
| `ui/theme/Islands.kt:256` `islandGap` | 6 dp (compact 4) or 0 | `Islands.emptyGap` 0; the islands touch; how `Island.borderWidth` (6, inherited) applies with `ToolWindow.insets` 1,0,0,0 is not read yet |
| `ui/theme/Islands.kt:264` `panelLine` | 1 dp line between panels or 0 | a 1 device-pixel #C4C4C4 line (the island border), not a 1 dp (2 px) line |
| `ui/theme/Islands.kt:421` `isDarkHeader` | light themes without Islands | no effect: High Contrast is dark |
| `ui/ClientScreen.kt:315` | main toolbar fill and gradient | not compared |
| `ui/ClientScreen.kt:1721`, `:1725`, `:1749` | editor tab strip: Islands pill or underlined tab | Islands rounded tab, see the table below |
| `ui/HeaderTabs.kt:59`, `:61`, `:65`, `:68`, `:124` | tool window header tabs (Terminal's tab) | not compared; Ideate draws the underline style |

### Table

| Item | JetBrains Client | Ideate | Client source |
|---|---|---|---|
| Line beside the left stripe | 1 px #C4C4C4 at x = 76 px (stripe 38 pt) | 2 px #C4C4C4 at x = 80–81 px (stripe 40 dp) | `Island.borderColor` #FFC4C4C4 (`Borders.color` the same) |
| Selected stripe button, its tool window open, not focused (PUSHED) | 2 px rounded box, #0F848F on every edge, no fill | nothing | `SquareStripeButtonLook.paintBorder` → `ActionButton.pressedBorderColor`, read live as #FF1AEBFF. **Inactive window only:** the client window reported `active: false` in every run, and its stripe icons were dimmed the same way (#8F8F8F against Ideate's #CED0D6); #0F848F is about 56 % of #1AEBFF. The source paints no alpha here, so it is most likely the client's dimming of an inactive frame; not seen with an active window |
| Selected stripe button, its tool window focused (SELECTED) | **not shown live**: with the window inactive, `run_action ActivateProjectToolWindow` changed nothing | nothing, the same as not focused | `getBackgroundColor`: `ToolWindow.Button.selectedBackground` #FF3333FF fill, no border (`paintBorder` returns for a focused button); foreground `ToolWindow.Button.selectedForeground` #FFFFFFFF |
| Selected editor tab, editor not focused | rounded box, 2 px #1AEBFF border, #000000 inside | #2121A6 fill with an 8 px #1AEBFF underline (non-Islands style), whatever has the focus | `EditorTabs.inactiveUnderlinedTabBorderColor` #FF1AEBFF, `inactiveUnderlinedTabBackground` #FF000000 |
| Selected editor tab, editor focused | **not shown live** (inactive window) | identical to the not-focused case, checked live with the editor focused and then the Project tree focused | `EditorTabs.underlinedBorderColor` #FF5959FF border, `underlinedTabBackground` #FF2121A6 fill (Islands Dark's rounded tab) |

Other values read live: `ActionButton.pressedBackground` #FF000000, `ActionButton.hoverBorderColor` #FF1AEBFF,
`EditorTabs.underlineColor` and `inactiveUnderlineColor` #FF1AEBFF, `ToolWindow.Stripe.borderColor` #00000000.

**Why the focused cells are not live:** client-inspector cannot make the client's window active. The only way found is
taking the foreground from the user's own apps (for example `java.awt.Desktop.requestForeground` in the client), and
that needs the user's OK. Until then those cells come from the source.

**(f), Islands Light's checkbox palette, needs no change.** IntelliJ applies it: the parent chain ends at
ExperimentalLight, so `UiThemePaletteScopeManager` puts each `Checkbox.*` key in `UiThemePaletteCheckBoxScope`, and
`NewThemeCheckboxPatcher` recolours the New UI checkbox and radio SVGs by element id. Ideate's `IconJar` ISLANDS_LIGHT
does the same, with the same values as Light. Checked in the 263.7307.200 sources only.

## Addendum (2026-12-07, 13:37 IST): double Shift runs on ModifierGestureDispatcher

`KeymapDispatcher.doubleShiftActionIds(event, beforeSoftKeyboard)` now feeds IntelliJ's ported state machine
(`ModifierGestureDispatcher(VK_SHIFT, -1)`, bcf773a) instead of Ideate's own `DoubleShift`, which is deleted. Ideate's
Android rule stays in front of it: once an event has come before the soft keyboard, later deliveries are ignored.
As IntelliJ's `MyAnActionListener` does, any keymap action that runs (`run`, and `performOwn` when a root action ran)
resets a half-done double Shift. Tests: `keymap/DoubleShiftTest` (3).

Live check on the desktop app, through the agent MCP: Shift Shift opened Search Everywhere; Shift, Shift+End, Shift
did not; Shift, 1 s, Shift did not. The agent sent modifier keys with `KEY_LOCATION_UNKNOWN`, which Compose maps to
neither `Key.ShiftLeft` nor `Key.ShiftRight`, so no agent-driven double Shift had ever fired; compose-control now sends
them with `KEY_LOCATION_LEFT`, as a keyboard does. Not checked on Android yet.

## Addendum (2026-12-07, 14:12 IST): every keymap double-click gesture

`KeymapDispatcher.gestureActionIds` (was `doubleShiftActionIds`) now keeps one `ModifierGestureDispatcher` per
`dblClick` gesture of the active keymap, read through `doubleClickShortcutOf` (IntelliJ's `toDoubleClickShortcut`,
ModifierKeyDoubleClickHandler.kt lines 694-716). `$default.xml` gives two: `shift SHIFT` → SearchEverywhere and
`ctrl control` → RunAnything; the Mac keymaps' `meta 1` (TestGestureAction) is not a modifier key and is skipped, as
in IntelliJ. A keymap reload keeps the dispatcher of an unchanged gesture (`retainKeymapShortcuts`). Tests:
`keymap/ModifierGesturesTest` (6), written before the code (first test-first task for intellij-qwen).

Live check on the desktop app: Shift Shift still opens Search Everywhere; Ctrl Ctrl finds RunAnything but nothing
shows, since Ideate has no Run Anything of its own and the id is offered only to the root view's actions. Running
it on the backend is not done.

## Addendum (2026-12-07, 14:24 IST): gestures run backend actions

A completed double-click gesture now runs its actions through `KeymapDispatcher.run`, the same path a keymap key
takes: the focused view's handler first, else the backend's action, waiting for its `update` answer. `ClientScreen`'s
`onGestureKey` (was `onDoubleShiftKey`) calls the new `KeymapDispatcher.runGesture`, so Ctrl Ctrl reaches the
backend's RunAnything instead of stopping at the root view; `run`'s slow-wait log names the source, "Key 17/128" or
"Gesture". Tests: `keymap/KeymapGestureRunTest` (4), written before the code.

Live check (2026-12-07, 14:28 IST, intellij-head): Ctrl Ctrl opened the backend's Run Anything popup ("RunAnything
ran" in the status bar); Shift Shift still opened Search Everywhere. The Run Anything popup's text is drawn much
smaller than Ideate's own text: not looked into yet.

## Addendum (2026-12-07, 14:41 IST): multi-caret double-click gestures

Besides the keymap's, `KeymapDispatcher` now registers IntelliJ's six built-in gestures
(ModifierKeyDoubleClickHandler.kt `init`, lines 78-87): double press the multi-caret modifier (`getMultiCaretActionModifier`,
line 616: Alt on macOS, Ctrl elsewhere), keep it held, then Up, Down, Left, Right, Home or End, each running
EditorCloneCaretAbove/Below, EditorLeft/RightWithSelection or EditorLineStart/EndWithSelection on the backend. `DoubleClickShortcut`
gained IntelliJ's `actionKeyCode` field; the ids come from the dispatchers whose `run` was called, not from dispatch returning true, so
the action key's release is consumed but not re-run, and a held arrow repeats. As IntelliJ's `runningAction` guard does (lines 92-95),
the dispatcher reset in `run` is skipped while such a gesture's own action performs. Tests: `keymap/MultiCaretGestureTest` (4).

Review note (2026-12-07, 14:50 IST, intellij-head): `runningAction` is set for every gesture's own action, as
IntelliJ's `Dispatcher.run` does (lines 540-546), not only for gestures with an action key. Not checked live: the
agent's `press` sends a press and a release together, so it cannot hold Alt (Ctrl) while pressing an arrow; the
four MultiCaretGestureTest cases cover the sequence.

## Addendum (2026-12-07, 14:48 IST): the second-stroke status text

While a two-stroke shortcut waits for its second stroke, the status bar now says what IntelliJ's
`IdeKeyEventDispatcher.getSecondStrokeMessage` (lines 576-597) says: `Prefix key pressed: `, then each action's presentation
text and its second stroke as text, `Go to File (Ctrl+F)`, joined by `, `, in keymap order — not always "Waiting for second
stroke". `KeymapShortcuts.secondStrokesAfter` lists the pairs and `backendTexts` holds the presentation texts from `registerActions`;
IntelliJ always has a text, Ideate knows only what the backend registered, so an action's id stands in when it sent none. Tests:
`keymap/SecondStrokeMessageTest` (4).

Review note (2026-12-07, 14:52 IST, intellij-head): accepted as is. Not checked live (it needs the Emacs keymap in the scratch app); SecondStrokeMessageTest runs on the real Emacs keymap file.

## Addendum (2026-12-07, 15:20 IST): the second-stroke timeout (task 35)

`KeymapDispatcher.expireWait(now)` now ends a first-stroke wait whose two seconds ran out, reusing `waitingFirstStroke`'s check, as IntelliJ's `init` coroutine does (`IdeKeyEventDispatcher.kt` lines 160-170): it resets the dispatcher and `ClientScreen` clears its notice two seconds after the first stroke, without waiting for another key, and only if the notice still shows that wait's text. A new first stroke restarts the effect, as `collectLatest` restarts IntelliJ's.

## Addendum (2026-12-07, 16:51 IST): Run Anything text size (row 197)

Why the double-Ctrl Run Anything popup's text draws at roughly half of Ideate's own text while Search
Everywhere looks normal. Reading only; no code changed.

What the Run Anything popup's text sizes are, if it is the BeControl tree (DefaultPopupContent) drawn by
`BackendPopupView` — every site, with its size:

| Place | Rendered at | Size |
| --- | --- | --- |
| Popup title | `BackendPopupView.kt:190-195`, `uiWrappedText(color = Islands.textSecondary)` | 13 sp |
| Each `BeLabel` ("Run Anything", the hint, the empty-state lines) | `BackendPopupView.kt:200`, `BasicText(item.text, style = uiWrappedText())` | 13 sp |
| The search field and its placeholder | `BackendPopupView.kt:221-228` → `component/TextField.kt:99,150`, `fonts.label(...)` | 13 sp |
| The field's problem text | `BackendPopupView.kt:230-238`, `uiWrappedText()` | 13 sp |

`uiWrappedText` and `label` both take `Islands.UI_FONT_SIZE = 13` (`Typography.kt:45,54-67`,
`Islands.kt:788`); the only smaller style in the file, the `12.sp` "small" at `BackendPopupView.kt:436`,
is list-row details and is not reached by this popup (it has no list).

Finding: no site in that path yields about half of 13 sp — every `BeControl` kind's text renders at
13 sp, so the BeControl styles cannot explain the popup. The one place in the same popup that paints
text at a size the backend picks is the Lux item: a `BeneluxView` flattens to `PopupLux`
(`BackendPopups.kt:420-424`), drawn by `LuxSurface` (`BackendPopupView.kt:201,491-515`) with
`LuxPainter`, which draws text at the backend's font size (`LuxPainter.kt:241`, `size.sp`) on a canvas
scaled by `density.density / luxScreenScale` (`LuxPainter.kt:131-133`). A uniform shrink of the whole
popup's content — title, the "Project" chip, the field, the hint — matches a Lux panel, and
`flatten` logs nothing for a `BeneluxView`, so the log's `Backend popup ''`
(`BackendPopups.kt:365`) and the missing "not shown inside" line fit it too.

Proposed change (not made): first pin down whether the Run Anything popup's items include a `PopupLux`
(one log line at `BackendPopups.kt`'s `place`/`flatten`, or a debug dump of `popup.items`). If they do,
the fix is in the Lux scaling, not the popup styles: make the net scale come out at `density` — either
scale text by `luxScreenScale` when the backend's transform lacks the screen scale, or report the
screen scale the backend actually draws at (`Main.kt:96` reads the AWT `defaultTransform` scale).

Unsettled: the code proves the BeControl path renders everything at 13 sp, so the evidence points at
the Lux path, but nothing in the repo pins down which items the Run Anything popup carries; a live
check (not allowed here) would settle it.

## Addendum (2026-12-07, 16:56 IST): popup item kinds in the log (row 197)

`BackendPopups` now logs the item kinds a shown backend popup carries, in order, under its
`Backend popup '<title>'` line — `Backend popup 1 items: [PopupLabel, PopupTextField]` — so a live
Run Anything shows whether its text is Ideate's controls or one painted `PopupLux` (the row 197
question). No test: no existing jvmTest builds a `BackendPopups` or drives a popup over the fake
backend, and the brief forbids a new harness for a log line.

## Addendum (2026-12-07, 19:42 IST): Run Anything text size fixed (row 197)

Cause: the popup was too narrow, not the Lux text code. `BackendPopups` held every popup that isn't
a list popup to New ▸ File's 300 (`Modifier.widthIn(max = Look.width)`). Run Anything is one
`PopupLux` of 670 × 80, so `LuxSurface`'s canvas got about 290 and `drawImage(bitmap, dstSize =
size)` stretched the 1340-px bitmap into it: glyphs and positions alike were pressed sideways by
about 0.44, heights unchanged.

Live log (one run, temporary println in `LuxPainter.drawText`, not committed): the backend's text
box and Ideate's measured width agree, so `LuxPainter`'s sideways shrink never fires:

| Text | Font | Box (backend) | Measured (Ideate) |
| --- | --- | --- | --- |
| Run Anything | Inter Bold 12 | 79.6 | 78.1 |
| Run command or configuration | Inter 11 | 159.8 | 159.8 |
| Type "?" to see all commands | Inter 11 | 153.8 | 153.1 |
| Project | Inter 13 | 43.5 | 43.3 |

Change: `sizesToContent` (`BackendPopupView.kt`) also sizes a popup with a `PopupLux` to its content
(`width(IntrinsicSize.Max)`), as list popups already were. Test: `PopupWidthTest` (fails on the old
rule).

| | Before | After |
| --- | --- | --- |
| Popup content width (canvas) | ≈ 290 | 670 (= the panel's width) |
| "Run Anything" drawn width | ≈ 33 | ≈ 78 (its measured width) |

Seen live in Ideate only (Islands Dark, normal density, Retina); JetBrains Client was not opened.
A window narrower than the panel still squeezes it; not handled.

## Addendum (2026-12-24, 14:20 IST): the backend's own theme and keymap (issue 663)

The backend notes its theme and keymap when a client connects and puts them back when the connection ends (`UnattendedHostRemoteControlHandler`). Measured with a backend set to Darcula and one Save All while Ideate was connected:

| How the connection ends | Theme saved by the backend afterwards |
|---|---|
| Close and Keep Running | Darcula (looked after 5 s) |
| Close and Stop | Darcula |
| Backend stopped with SIGTERM while Ideate is connected | Islands Light, Ideate's |
| Ideate killed, backend stopped 15 s later | Islands Light, Ideate's |

In the SIGTERM case the chosen keymap (Sublime Text) was gone as well. The editor scheme and the font were kept in all four cases, because Ideate sends neither.

We keep sending both, so this is a known limit after an abrupt end, the same as with JetBrains Client:

- Theme: without it, panels the backend paints stay in its own theme, e.g. dark in a light Ideate. Sending ours under the backend's own theme id isn't possible: the backend doesn't tell its id.
- Keymap: without it, the backend writes its own shortcuts. With the backend on `$default` and Ideate on macOS, the tooltip of the diff's pencil said "Jump to Source F4"; with our keymap sent it says "Jump to Source ⌘↓". Sending ours under the name of the backend's own keymap isn't possible: `convertKeymapsFromProtocol` takes the backend's keymap when it knows the name, and ignores the shortcuts sent.

Ideate's own Stop buttons are on the connect page, which shows after `ConnectController.leave` has begun to end the app's only connection. It ends on a thread of its own; Stop doesn't wait for it.

## Addendum (2026-12-24, 14:20 IST): tooltips the backend paints (issue 672)

A tooltip arrives as a popup with a `PopupLux`, `isFocused` false, `modality` MODAL and `cancelOnClickOutside` true. Its `Exited` for the panel closes it. Compose sends that when the popup layer covers the panel, and also once when a layer appears between the pointer and the panel. So `PopupLayer` stands beside the screen in the same parent (`sharePointerInputWithSiblings` reaches only siblings), and it is there with no popup too.

## Addendum (2026-12-28, 09:53 IST): Stop right after leaving a project (issue 685)

The last paragraph of the addendum on issue 663 left open whether a Stop that arrives before our connection has ended loses the backend's theme and keymap. It doesn't. Measured on a Mac, with a backend set to Darcula and the keymap `Default for XWin`, one Save All while Ideate was connected, and a terminal program that ignores the hang-up, so that our connection stays open for up to 6 s after leaving:

| Moment | Theme and keymap in the backend's files |
|---|---|
| after Save All | neither: Ideate's (Islands Dark, macOS) are the defaults, which aren't written |
| Close and Keep Running, then `remote-dev-server.sh stop` about 1 s later | still neither |
| 4 s after that | Darcula and `Default for XWin` again |

IntelliJ's stop tells the client, waits up to 4 s for it, and then ends the connection itself, before it saves. All our Stop buttons use this command: This device and SSH directly, Termux through `intellij-backend stop`. So Stop needs no wait of its own. Only a plain SIGTERM loses them, as the table for 663 says; `intellij-backend stop` sends one only when the backend is still there after its time limit.

## Addendum (2026-12-28, 10:24 IST): quitting the app right after leaving a project (issue 1005)

Leaving a project ends the connection on a thread of its own, after its terminals' programs have ended. That takes under a second with idle shells, and up to 6 s with a program that ignores the hang-up. The app didn't wait for it when it quit from the connections window, so the backend was never told. Measured on a Mac with the setup of issue 685, and the app quit about 1 s after Close and Keep Running:

| | Before | Now |
|---|---|---|
| `controllerConnected` in the backend's status | still true 30 s later; in another run, with the app killed, still true after 5 min | false within seconds |
| Theme and keymap in the backend's files | still Ideate's 30 s later | Darcula and `Default for XWin` again after half a second |
| The app is gone after | 2.5 s | 1.5 s |

By the code, the next open on This device or over SSH would then ask "Take over?" although no other device is connected. That question wasn't seen in a run.

Now `ConnectController.quit` ends the connection that was left last at once (`BackendConnection.closeNow`), without waiting for the shells, and waits for that a second at most. A program that ignores the hang-up can go on running on the backend's machine then, as it could before.

## Addendum 2026-12-29 01:47 IST: High Contrast's insets, measured (issue 252)

JetBrains Client 263.7307.200, High Contrast, from the component tree:

| What | Measured |
|---|---|
| `Island.ToolWindow.insets` 1,0,0,0 | the header of Project starts 1 below the island's top edge; left, right and bottom 0 |
| `Island.Editor.insets` 0,0,0,0 | the editor fills its island |
| Dividers between the islands | 0 wide |
| The #C4C4C4 line | 1 device pixel, drawn over the content |

Ideate gives that line a device pixel of its own between the panels (`Islands.panelLineWidth`), so its content differs by at most
one device pixel at an edge. Left as it is. Ideate's side is read from the code, not measured.
