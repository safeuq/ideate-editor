# A spinner instead of the "Loading…" menu row (pending row 68)

Written 2026-12-01, 02:40 IST, by ui. Today a menu that waits for the backend opens straight away with
one greyed-out "Loading…" row. IntelliJ opens no menu until the items are there. After a delay it
shows a spinning icon at the click point.

## What IntelliJ does

`Utils.addLoadingIcon(point, place)` in platform-impl
`com/intellij/openapi/actionSystem/impl/Utils.kt` (line 653 in 263.7307.200):

| Case | Icon | Where |
|---|---|---|
| context menu (tree, editor, Lux panel, run selector button) | `AnimatedIcon.Big`, 32 × 32 | centred on the click point |
| submenu opened from a menu row | `AnimatedIcon.Default`, 16 × 16 | 3 icon widths left of the point, centred on the row |
| a menu of the main menu bar, or a gutter icon's menu | none | — |

- **Delay:** the registry key `actionSystem.popup.progress.icon.delay` is 500 ms in
  registry.properties; the 300 ms in the code is only a fallback. So nothing shows for the first
  500 ms, then the spinner, then the menu.
- **When it goes away:** the icon is removed when the menu shows or the request is cancelled.

The new UI draws both icons with `SpinningProgressIcon` (platform/ide-core
`com/intellij/ui/SpinningProgressIcon.kt`), not with the `process/step_*.svg` files:

- **Bars:** 8 rounded bars on a 16-unit grid. The big icon is the same drawing at 32, with every
  number doubled.
- **Bar n:** drawn with opacity `[1.0, 0.93, 0.78, 0.69, 0.62, 0.48, 0.38, 0.3][(n + frame) % 8]`.
- **Frames:** advance every 125 ms (`ProgressIcon.delay`).
- **Colour:** `ProgressIcon.color`, else `#A8ADBD` (light) / `#6F737A` (dark). Islands Dark doesn't
  set the key, so it is `#6F737A`.

The bars on the 16 grid (x, y, width, height, corner radius 1, then a rotation about (x, y)):

```
7,1 2x4 | 2.34961,3.76416 2x4 rot -45 | 1,7 4x2 | 5.17871,9.40991 2x4 rot 45
7,11 2x4 | 9.41016,10.8242 2x4 rot -45 | 11,7 4x2 | 12.2383,2.3501 2x4 rot 45
```

## What Ideate does

1. **New `ui/component/SpinningProgress.kt`:**
   - `@Composable fun SpinningProgress(size: Dp, modifier: Modifier = Modifier)`: a `Canvas` that
     draws the 8 bars above, scaled by `size / 16`, each a `drawRoundRect` inside
     `rotate(degrees, pivot = Offset(x, y))` when it has a rotation.
   - The frame is `(timeMillis / 125) % 8` from `withFrameMillis` in a `LaunchedEffect`, or from a
     simple `produceState` that adds 1 every 125 ms.
   - The colour is a new `Islands.progressIcon` = `color("ProgressIcon.color", 0xFFA8ADBD, 0xFF6F737A)`.
   - KDoc names `SpinningProgressIcon` and `bigSpinningProgressIcon`.
2. **New `@Composable internal fun MenuOrSpinner(anchor: Offset?, centered: Boolean, entries: () -> List<MenuEntry>?, cascade: Boolean, close: () -> Unit)`** in ui/ContextMenu.kt:
   - **While `entries()` is null:**
     - No menu popup.
     - After `MENU_SPINNER_DELAY = 500` ms (a `LaunchedEffect` + `delay`), an `AppPopup` with a
       position provider that puts the 32 dp `SpinningProgress` centred on `anchor`, or on the
       window's centre when `anchor` is null.
     - A tap outside or Escape closes it (`onDismissRequest = close`), which also drops the
       request.
   - **Once `entries()` is non-null:** today's `AppPopup(MenuPosition(...)) { Menu(...) }`.
   - **Where it's used:**
     - `ContextMenuArea`: the spinner goes at `menu.anchor`, the press point, even when the menu
       itself will open in the middle (touch or phone). IntelliJ puts it at the point.
     - `MenuAt`: the spinner goes at the anchor, or at the centre when the anchor is null.
3. **`Menu` (ui/component/Menu.kt):** remove the `current == null` "Loading…" branch. Its callers
   only call it once the entries are there. The `entries` type can stay nullable if narrowing it
   spreads too far; then draw nothing for null. Update the KDoc of `Menu` and `ContextMenuArea`
   (the "null shows Loading…" sentences).
4. **Main menu button (ui/MainMenuButton.kt):** IntelliJ shows no icon for the menu bar's menus.
   - While `menus` is empty, keep `open` true but draw no `DropDownMenu`.
   - The menu appears when `menus` fills.
   - A second tap on the button still closes it (onOpenChange as today).
5. **Run selector (ui/MainToolbar.kt, about line 249):**
   - While `runConfigurationEntries` is null, draw no `DropDownMenu`.
   - After 500 ms, draw the 32 dp spinner centred on the selector button, through the same
     `MenuOrSpinner`-style popup, or a small shared `LoadingSpinnerPopup(anchor)` that
     `MenuOrSpinner` also uses.
   - Remove the `MenuItem("Loading…")` there.
6. **Submenus from a menu row:** the 16 dp case. Ideate's submenus are already filled when the
   parent menu arrives (`SubMenu.entries` is a list), so there is nothing to wait for. Skipped.
   Add it if a backend submenu ever loads lazily.

Out of scope: StructureView's "Loading…" text (row 79), and SshPage.

## Checks

- **Unit test:** `SpinningProgressTest`, or a test next to the bar table, checks that frame 0 gives
  bar 0 opacity 1.0 and bar 1 opacity 0.93, and frame 1 gives bar 7 opacity 1.0. That is enough;
  pull the opacity rule into a small `internal fun barOpacity(bar: Int, frame: Int)`.
- **Live (own backend on 5999, vcs-demo):**
  - A right click in the Project tree opens the menu with no "Loading…" row at any moment.
  - To see the spinner, make the answer slow: a temporary `delay(1500)` before the entries are set
    in a local build, not committed. A screenshot shows the spinner at the click point, then the
    menu.
  - The burger and the run selector open with no "Loading…" row.

## Addendum (2026-12-16, 09:10 IST): an empty menu shows nothing (issue 320)

Issue 320: a right click in the editor once opened an empty menu window, 180 × 12 pt, that stayed painted over the text after a click away. It wasn't reproduced in 5 tries on 2026-12-02, and it wasn't tried again for this fix. The code shows what makes that window:

| Step | What happens |
|---|---|
| `ActionMenus.expand` | `finishIfDone` publishes `tidy(menu.entries(group))` even when the top group's request failed (`Menu EditorPopupMenu not built: …` in the log) or every row is hidden. The result is `[]`, not `null`. |
| `MenuOrSpinner` | `null` means "still loading" (the spinner). An empty list went on to `AppPopup` + `Menu` with no rows. |
| What shows | the menu's 180 dp minimum width (`Menu.kt`, `minWidth`) and only its top and bottom padding: the 180 × 12 window. |

JetBrains Client never shows such a menu. `ActionPopupMenuImpl.show` (platform-impl, `ActionPopupMenuImpl.java:132`) logs "popup menu fails to show: no menu items" and returns when `getComponentCount() == 0`.

Fix: `MenuOrSpinner` shows no popup for an empty list, and calls `close` once (`LaunchedEffect`), so the request is dropped as a click away would drop it. Every context menu and backend menu goes through it (`ContextMenuArea`, `MenuAt`). Test: `EmptyMenuTest`. `anEmptyMenuShowsNothingAndCloses` fails without the fix (`expected: <0> but was: <1>` popups); `aMenuWithRowsShowsAndStaysOpen` is the control.

## Addendum (2026-12-16, 09:15 IST): issue 320 reproduced live, and checked with the fix

`CLIENT_EDITOR_MENU_GROUP=NoSuchGroup` (the debug setting in `ClientSession.editorMenu`) makes the editor's right click ask for a group the backend doesn't have. The log says `Menu NoSuchGroup: 1 requests`, and the published entries are `[]`. Desktop app, live backend on 6010, `Main.java` open, right click at (900, 250) in the window, windows from the agent MCP's `list_windows`:

| Build | Windows after the right click |
|---|---|
| main (06707b17) | main window, a popup **180 × 12** at the click point (948, 331 on screen), and the 16 × 16 intention bulb |
| with the fix | main window and the 16 × 16 intention bulb only |

On main the empty window closed after a click away in the editor. That run did not show the second half of the issue, a window that stays painted after the click away.
