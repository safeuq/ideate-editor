# Plan: dialogs with a title bar and dividers (pending row 55)

Written 2026-11-26, 18:30 IST. Nothing in this plan is built yet.

## The request

The user sent a tablet screenshot of "Connect to SSH" and wrote:

> This window & 'Choose IDE and project' should be proper dialogs instead of popups: Title bar,
> divider, content, divider, action buttons. We should use existing dialog model if available, or
> create a new model copying the structure from IntelliJ sources.

So the order of parts, top to bottom, is:

```
┌──────────────────────────────────────────────┐
│ Connect to SSH                             × │  title bar
├──────────────────────────────────────────────┤  divider
│ Username:                                    │
│ [                                          ] │  content (center panel)
│ …                                            │
│ error text, when there is one                │
├──────────────────────────────────────────────┤  divider
│      [Check Connection and Continue] [Cancel]│  action buttons (south panel)
└──────────────────────────────────────────────┘
```

## The existing dialog model

There is one already, so no new model is needed. Both windows are drawn by the same function:

| What | Where |
|---|---|
| `DialogWrapper(title, actions, onCancel, modifier, width, maxHeight, error, contentPadding, scrollable, content)` | `compose/src/commonMain/kotlin/io/github/safeuq/ideate/client/ui/dialog/DialogWrapper.kt`, line 63 |
| `DialogAction(label, enabled, onClick)` | same file, line 46 |
| `DialogWindow` (Escape cancels, Enter runs the first action) | same file, line 125 |
| `DialogButtons` (12 dp apart, default button last on a Mac) | same file, line 161 |
| `Modifier.dialogFrame()` and `DialogLook` (width 475, corner 10, outline `#393B40`, `titleHeight` 32, `sideInset` 14, `southTop` 12, `bottomInset` 11) | same file, lines 186 and 195 |

Everything that calls it:

| Caller | Title |
|---|---|
| `connect/SshPage.kt` line 256 | Connect to SSH |
| `connect/SshPage.kt` line 377 | Choose IDE and Project |
| `connect/SshPage.kt` line 419 | Authentication |
| `connect/FolderChooser.kt` line 142 | the folder chooser (`contentPadding` 0, `scrollable` false) |
| `desktop/…/desktop/ComponentGallery.kt` line 152, `SampleDialog` | the gallery's sample "Connect to SSH" |

Two more places draw a dialog without calling `DialogWrapper`:

- `ui/lux/LuxDialogView.kt`, `LuxDialogWindow` (line 162): a dialog the backend sends. It has its
  own copy of the title row (lines 184 to 192), the same 32 dp left-aligned semibold text.
- `ui/dialog/MessageDialog.kt`: IntelliJ's alert (icon, title, message, buttons). It has no title
  bar on purpose, as IntelliJ's alert has none.

What `DialogWrapper` draws today, and why it reads as a popup: the title is a 32 dp row of
semibold text on the same background as the content, with no line under it, and the buttons sit
12 dp under the content with no line above them.

## How IntelliJ does it

Sources: `/Users/safeuq/Files/Libraries/intellij-community-263.7307.200`. Paths below are inside it.

### Two styles of dialog

`platform/platform-api/src/com/intellij/openapi/ui/DialogWrapper.java` has
`enum DialogStyle {NO_STYLE, COMPACT}` (line 183) and `getStyle()` (line 759, default `NO_STYLE`).

| | `NO_STYLE` (most dialogs) | `COMPACT` |
|---|---|---|
| Used by | Rename, most forms | Settings (`SettingsDialog`), Run/Debug Configurations (`EditConfigurationsDialog`), the new project wizard (`AbstractWizard`), Clone (`VcsCloneDialog`) |
| Content pane border (`createContentPaneBorder`, line 637) | empty, 8 top, 12 left, 8 bottom, 12 right | none; on Windows a 1 px line at the top in `JBUI.CurrentTheme.CustomFrameDecorations.separatorForeground()` |
| South panel border (`createSouthPanel`, lines 841 to 848) | empty, 8 on top | a 1 px line on top, then empty 8 top and bottom, 12 left and right |
| South panel line colour | none | `DialogWrapper.southPanelDivider` if the theme has it, else `OnePixelDivider.BACKGROUND` |
| South panel background (`SouthPanel.getBackground`, line 2427) | the dialog's | `DialogWrapper.southPanelBackground` if the theme has it, else the dialog's |
| Gap between buttons | `BASE_BUTTON_GAP` 12 | 12 |

"Title bar, divider, content, divider, action buttons" is the `COMPACT` style as Windows draws
it. That is what this plan copies. Example to compare against: IntelliJ's Settings dialog.

The pane is built in `DialogWrapper.init` (lines 1484 to 1538): `myRoot` with `createTitlePane()`
at the north (null by default), `centerSection` in the middle holding `createNorthPanel()` and
`createCenterPanel()`, and `southSection` at the south holding the error text
(`myErrorText`, centre) with `createSouthPanel()` under it. So the error text is above the south
panel's line, not below it.

### The title bar

On macOS the system draws it: about 28 pt high, the title centred and bold, the three round
buttons at the left. IntelliJ draws nothing there.

On Windows, and on Linux without the system's title bar, IntelliJ draws its own:
`platform/platform-impl/src/com/intellij/openapi/wm/impl/customFrameDecorations/header/DialogHeader.kt`,
put above the content by `CustomFrameDialogContent` (`BorderLayout`, header at `NORTH`), chosen in
`DialogWrapperPeerImpl.setContentPane` (line 1384).

| Part | Value | Source |
|---|---|---|
| Layout | product icon, then the title label taking the rest of the width, then the window buttons at the right | `DialogHeader.init` |
| Height | 40, or 32 in compact mode | `CustomWindowHeaderUtil.getPreferredWindowHeaderHeightUnscaled`: `HEADER_HEIGHT_NORMAL` 40, `HEADER_HEIGHT_COMPACT` 32 |
| Product icon padding | 12 at the left and 12 at the right | `productIcon.border = JBUI.Borders.empty(0, H, 0, H)`, `CustomHeader.H` = 12 |
| Title label | the default label font (not bold), left-aligned, 5 above and below | `LABEL_BORDER = JBUI.Borders.empty(V, 0)`, `CustomHeader.V` = 5 |
| Title colour | `Panel.foreground` when the window is active, `Label.disabledForeground` when not | `DialogHeader.updateActive` |
| Background | `TitlePane.background`, falling back to the panel background | `CustomHeader.getHeaderBackground` → `JBUI.CurrentTheme.CustomFrameDecorations.titlePaneBackground` |
| Line under the header | none from the header itself (`isBottomNeeded` is false for dialogs); in `COMPACT` the content pane's top line is the divider | `CustomHeader.setCustomFrameTopBorder`, `DialogWrapper.createContentPaneBorder` |

### The colours in the Islands themes

`platform/platform-resources/src/themes/islands/ManyIslandsDark.theme.json` and
`ManyIslandsLight.theme.json`.

| Use | Theme key | Islands Dark resolves to |
|---|---|---|
| Line under the title bar | `Separator.separatorColor` (what `separatorForeground()` reads) | `popup-border` = `layer-1-border` = `gray-40` = `#33353B` |
| Line above the buttons | `DialogWrapper.southPanelDivider` is not in the theme, so `OnePixelDivider.BACKGROUND` = `JBColor.border()` = `Borders.color` | `dialog-border` = `layer-0-border` = `gray-30` = `#26282C` |
| Title bar background | `TitlePane.background` is not in the theme (only `TitlePane.Button.*` is), so the panel background | `dialog-bg` = `layer-0-bg` = `gray-10` = `#191A1C`, the same as the content |
| South panel background | `DialogWrapper.southPanelBackground` is not in the theme | the same as the content |

So in Islands Dark the title bar, the content and the south panel share one background, and the
two lines are what separate them. The two lines have different colours (`#33353B` above,
`#26282C` below); that is IntelliJ's, not a mistake.

### What was not checked live

These values come from reading the sources. Nobody has yet measured a real IntelliJ `COMPACT`
dialog on screen for this plan. Step 6 below does that. Gateway's own "Connect to SSH" is not in
the community sources, so which style Gateway gives it is unknown; the user's request decides it.

## Design

One change in the existing model, no new model, no new parameters on `DialogWrapper`. Every caller
keeps compiling unchanged.

### Decisions for the user (the plan goes ahead with the recommended one)

| # | Question | Recommended | Why |
|---|---|---|---|
| 1 | Title on a Mac: centred as the system draws it, or left as on Windows? | centred and semibold on a Mac; left and regular weight elsewhere (Windows, Linux, Android) | each is what IntelliJ shows on that system |
| 2 | A close (×) button in the title bar? | yes on Windows, Linux and Android, at the right; none on a Mac | Windows has one there; a tablet has no Escape key. On a Mac the system's three round buttons belong to the system, and drawing copies of them is not planned; Cancel and Escape close the dialog |
| 3 | The product icon at the left of the title (Windows only in IntelliJ)? | no | the dialog is drawn inside Ideate's window, which already shows what app it is |
| 4 | Dividers on a Mac too, although IntelliJ's `COMPACT` draws the top one only on Windows? | yes, both lines on every system | the user asked for them |

### New code, all in `ui/dialog/DialogWrapper.kt`

1. In `DialogLook`:
   - change `titleHeight` to `if (IS_MAC) 32.dp else Islands.byDensity(40.dp, 32.dp)` (a `get()`
     property; 32 on a Mac is the value already measured there, 40 and 32 are
     `HEADER_HEIGHT_NORMAL` and `HEADER_HEIGHT_COMPACT`);
   - add `val titleInset = 12.dp` (`CustomHeader.H`);
   - add `val southPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)` (the `COMPACT`
     south panel's `JBUI.Borders.empty(8, 12)`);
   - add `val contentVertical = 12.dp` (the space above and below the content, between the two
     lines; this number is ours, IntelliJ's `COMPACT` dialogs leave it to each dialog);
   - remove `southTop` and `bottomInset`, which the south panel no longer uses.
2. A new composable, used by `DialogWrapper` and by `LuxDialogWindow`:

   ```kotlin
   /** IntelliJ's `DialogHeader`: the title, the close button where the system has one, and the line under it. */
   @Composable
   internal fun DialogTitleBar(title: String, onClose: () -> Unit)
   ```

   It draws a `Column`: first a `Box` of `fillMaxWidth().height(DialogLook.titleHeight)` with
   background `Islands.titlePaneBackground`; inside it the title `BasicText` (one line,
   `TextOverflow.Ellipsis`) and, when not `IS_MAC`, the close button; then the divider.
   - Mac: title at `Alignment.Center`, `fonts.label()` with `FontWeight.SemiBold`, no button.
   - Elsewhere: title at `Alignment.CenterStart` with `padding(start = DialogLook.titleInset)`,
     `fonts.label()` unchanged; the close button at `Alignment.CenterEnd` is the existing
     `IconButton("expui/general/closeSmall.svg", "Close", onClose, hoveredIconPath =
     "expui/general/closeSmallHovered.svg")` from `ui/component/IconButton.kt`, with
     `padding(end = 8.dp)`. The title gets `padding(end = 40.dp)` so long text stops before it.
   - Divider: `Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.separator))`.
3. In `DialogWrapper` (lines 77 to 114), the `Column` becomes, in order:
   1. `DialogTitleBar(title, onCancel)`, replacing the title `Box` of lines 78 to 90;
   2. the content `Column`, with `.padding(top = DialogLook.contentVertical)` added before
      `.padding(contentPadding)`; when `error == null` also `padding(bottom =
      DialogLook.contentVertical)`. A caller that passes `contentPadding = PaddingValues(0.dp)`
      (the folder chooser) gets neither, so its tree still reaches the lines: apply the vertical
      padding only when `contentPadding` is not zero at the start side. Simplest form: a private
      `val padded = contentPadding.calculateStartPadding(LayoutDirection.Ltr) > 0.dp`;
   3. the error text, as now, with `padding(top = 8.dp, bottom = DialogLook.contentVertical)`;
   4. the south divider:
      `Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.southPanelDivider))`;
   5. `DialogButtons(actions, Modifier.padding(DialogLook.southPadding))`.
4. `dialogFrame()` stays as it is (background, corner 10, outline `#393B40`). The title bar's
   background equals the frame's in both Islands themes, so no clipping to the rounded corner is
   needed. If a theme ever sets `TitlePane.background`, add `.clip(DialogLook.shape)` to the outer
   `Column`.

### New colours, in `ui/theme/Islands.kt`

Next to `popupBorder` (line 154), using the private `color(key, fallback)` of line 52:

```kotlin
// Separator.separatorColor = popup-border: the line under a dialog's title bar
// (JBUI.CurrentTheme.CustomFrameDecorations.separatorForeground).
val separator
  get() = color("Separator.separatorColor") { popupBorder }

// DialogWrapper.southPanelDivider, else OnePixelDivider.BACKGROUND = Borders.color = dialog-border.
val southPanelDivider
  get() = color("DialogWrapper.southPanelDivider") { color("Borders.color") }

// TitlePane.background, else the panel's (CustomFrameDecorations.titlePaneBackground).
val titlePaneBackground
  get() = color("TitlePane.background") { islandBackground }
```

### The backend's dialogs, `ui/lux/LuxDialogView.kt`

In `LuxDialogWindow`, replace the title `Box` (lines 185 to 192) with
`DialogTitleBar(dialog.title) { closeWindow(::send) }`, keeping the condition
`!dialog.popup && !dialog.undecorated` around it. Nothing else changes there: the backend draws
that dialog's content and its buttons, including its own south line when the dialog is `COMPACT`,
so Ideate must not add a south divider to it.

### Not changed

- `MessageDialog.kt`: IntelliJ's alert has no title bar and no dividers.
- `DialogWindow`, `DialogButtons`, `DialogAction`: unchanged.
- `SshPage.kt`, `FolderChooser.kt`, `ComponentGallery.kt`: no edits; they get the new look
  through `DialogWrapper`.
- No `DialogStyle` parameter: every Ideate dialog gets the one look. Add the enum with IntelliJ's
  names (`NO_STYLE`, `COMPACT`) only if a dialog ever needs the plain form.

## Steps

One implementer can do all of it in one commit. The files to edit: `ui/dialog/DialogWrapper.kt`,
`ui/theme/Islands.kt`, `ui/lux/LuxDialogView.kt`, and the docs named in step 7.

1. `Islands.kt`: add `separator`, `southPanelDivider`, `titlePaneBackground` as above.
2. `DialogWrapper.kt`: change `DialogLook`, add `DialogTitleBar`, rebuild the `Column` as above.
3. `LuxDialogView.kt`: use `DialogTitleBar`.
4. Build and run the existing tests:
   `JAVA_HOME=~/.sdkman/candidates/java/25.0.5.0+8-tem ./gradlew :compose:jvmTest :desktop:compileKotlin`.
   There is no new unit test: the change has no logic to test beyond the system check, and
   `DialogFitTest` (the backend dialog's width) must still pass.
5. Before and After pictures from the component gallery, which draws `SampleDialog` (with an error
   text): `CLIENT_GALLERY=<file.png> ./gradlew :desktop:run`, once on `origin/main` and once on the
   change. Both go on the Before/After page (https://claude.ai/artifact/3pFKPSVPBhWN4BSsn7eycG).
6. Live checks, in the running app (`-PagentMcpPort=5979`, tell the other sessions first):

   | Check | Expected |
   |---|---|
   | Connect page → SSH → New Connection: "Connect to SSH" | title bar, line, form, line, buttons; Escape and Cancel close it; Enter runs Check Connection and Continue |
   | "Choose IDE and Project" and "Authentication" (need a host that answers; the test host in `docs/ssh-connections.md`) | the same parts; the error text shows above the south line |
   | The folder chooser (Browse in "Choose IDE and Project") | the tree reaches both lines with no doubled line: if the tree's own border and the south line sit together, remove the tree's bottom border in `FolderChooser.kt` |
   | A backend dialog, for example Rename (Shift+F6 in an editor) | the new title bar with the line; the backend's content unchanged; the width still as `DialogFitTest` says |
   | Compact density (the setting that `Islands.density` follows) on Linux or Android | title bar 32 dp; 40 dp in the normal density |
   | Android (emulator, or the S24 after asking intellij-android) | the × closes the dialog; the title bar is 40 dp; the dialog still fits a 393 dp wide phone |
   | Against the real thing | open IntelliJ's Settings (a `COMPACT` dialog) in a JetBrains Client on a test backend and read the south panel's and buttons' positions through accessibility (`cmux-cua` `get_window_state`): the gap from the line to the buttons must be 8, from the buttons to the dialog's bottom 8, at the sides 12. Correct `DialogLook.southPadding` if the real numbers differ, and write what was measured into the docs |

7. Docs, in the same commit, as dated addenda (never edit existing text):
   - `docs/ui-components.md`: the new `DialogTitleBar`, the three colours and their keys, the
     `COMPACT` values and where each comes from, and what was measured in step 6;
   - `docs/intellij-look.md`: the dialog's parts and sizes;
   - this plan: an addendum saying what was built and what differed from the plan;
   - intellij-backend-android `docs/pending.md`: row 55 to the Done table.

## Standing rules for whoever builds this

- Work in a temporary detached worktree from `origin/main`; rebase; push to `main`. Never commit
  in the shared checkout; never use `git stash`, `git reset --hard` or `git clean`.
- Commit author "Safeuq Mohamed <mohamedsafeuq@gmail.com>", no Claude mention, no Co-Authored-By.
  `gh auth switch --user safeuq` before pushing, `gh auth switch --user safeuq-xflowpay` after.
- Tell the other sessions which files you will edit before starting, and before driving the
  screen. Only one app can hold port 5979.
- Never touch backend ports 5993 or 5996 or the user's own IntelliJ. Stop every backend, client
  and emulator you started.
- No extra padding for touch: the title bar is 40 dp (32 compact) on Android too.
- No abbreviated identifiers.

## Not in this plan

- Dragging a dialog by its title bar. A Compose `Dialog` is drawn inside Ideate's window (a
  separate system window on Android) and stays centred.
- The three round window buttons on a Mac.
- The inactive title colour (`Label.disabledForeground`): a dialog here is modal, so it is the
  active one whenever it is visible.
- The product icon in the title bar.
- `MessageDialog`.

## Addendum (2026-11-30, 11:40 IST): a real IntelliJ dialog on macOS, and three corrections

Checked live: IntelliJ's Settings dialog (a `COMPACT` dialog) in JetBrains Client 263.7307.200 on
macOS, Islands Dark, compact mode on, window screenshot through `cmux-cua`.

What it shows:

- The title ("Settings – problems-demo") is **left**, directly after the three round window
  buttons, in the regular label weight. It is not centred.
- The title bar has the **same background as the content and no line under it**. The title runs
  straight into the search field and the breadcrumb row.
- There is a 1 px line above the south panel (Cancel, Apply, OK), across the dialog's full width.
- The buttons sit about 12 pt from the right edge and about 8 pt above the bottom edge, as the
  sources say (`JBUI.Borders.empty(8, 12)`). Read off the screenshot by eye, not measured.

Corrections to the plan above:

1. "On macOS … the title centred and bold": wrong for this build. The title is left and regular.
   So decision 1's recommended option ("centred and semibold on a Mac") does not copy IntelliJ.
   Following IntelliJ, the title is left on every system. The user picked option A before this was
   known; ask again.
2. Decision 4 said the system's title bar on a Mac already looks separate from the content. It does
   not: it is merged with the content. The top line is therefore a real departure from IntelliJ on
   a Mac (and on Linux), made because the user asked for a divider there.
3. Decision 2: on Windows the close button is the system's too (`WindowsDialogButtons` adds only a
   maximize button; the close button is the native one). So no system gives Ideate's in-window
   dialog a close button, and the choice is "a × Ideate draws itself, on every system" or "none on
   any system", not a per-system one.

New finding, not in the plan above: `DialogWindow` uses Compose's `Dialog` with its default
`dismissOnClickOutside = true`, so a click outside "Connect to SSH" cancels it and what was typed
is lost. IntelliJ's modal dialogs do not close on a click outside. That is popup behaviour and part
of what makes these windows feel like popups; `DialogProperties(dismissOnClickOutside = false)`
for `DialogWrapper` (not for `MessageDialog`'s callers that rely on it, to be checked) fixes it.

## Addendum (2026-11-30, 12:30 IST): the user's final decisions

These replace the "Decisions for the user" table and the parts of "Design" that depend on it.

| # | Decision | What it changes in "Design" |
|---|---|---|
| 1 | The title is **left on every system**, regular label weight | `DialogTitleBar`: no `IS_MAC` branch; the title at `Alignment.CenterStart` with `padding(start = DialogLook.titleInset)` (12 dp), `fonts.label()` unchanged. On a Mac too, so today's semibold goes |
| 2 | **No close button on any system** | `DialogTitleBar(title: String)` takes no `onClose`; no `IconButton`, no `padding(end = 40.dp)` on the title. `LuxDialogWindow` calls `DialogTitleBar(dialog.title)` |
| 3 | No product icon | as planned |
| 4 | **Both dividers on every system** | as planned: `Islands.separator` under the title bar, `Islands.southPanelDivider` above the buttons |
| 5 | **A click outside does not close the dialog** | `DialogWindow` gets a parameter `dismissOnClickOutside: Boolean`; `DialogWrapper` passes `false`, `MessageDialog` keeps today's behaviour (`true`) unless IntelliJ's alert differs, which the builder checks in `AlertMessagesManager`. Passed on as `DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = …)`. Escape, Cancel and Android's Back still cancel (`onDismissRequest`) |

`DialogLook.titleHeight` stays as planned: 32 dp on a Mac, 40 dp (32 compact) elsewhere. With no
close button, `DialogTitleBar` has no use for `ui/component/IconButton.kt`.

Live checks to add to step 6: a click outside "Connect to SSH" leaves it open with the typed text
intact; Escape still closes it; on Android, Back still closes it.

## Addendum (2026-11-30): what was built

Built as the plan and the two addenda above say, in `ui/dialog/DialogWrapper.kt`,
`ui/dialog/MessageDialog.kt`, `ui/theme/Islands.kt` and `ui/lux/LuxDialogView.kt`. Not committed by
the builder; the user reviews and pushes.

What differed from the plan:

- `MessageDialog` does not close on a click outside either, not as the addendum expected. `AlertDialog` in
  `AlertMessagesManager.kt` is a modal `DialogWrapper` (`IdeModalityType.IDE`) with no handling for
  a click outside, so IntelliJ's alert stays open, as its other dialogs do. With both callers wanting
  `false`, `DialogWindow` has no parameter for it: it always sets
  `DialogProperties(dismissOnClickOutside = false)`.
- The title bar's fill is drawn with `DialogLook.shape` with square bottom corners. A plain
  rectangle painted over the frame's rounded top corners, outside the outline, although the colour
  is the same as the frame's.
- The error text gets `padding(top = 8.dp, bottom = DialogLook.contentVertical)` also when the
  center panel has no inset (the folder chooser); only the center panel's own vertical padding
  depends on the inset.
- `LuxDialogWindow` no longer reads `LocalClientFonts`; its unused imports went with the old title
  row.

Checks: `./gradlew :compose:jvmTest :desktop:compileKotlin` passed (`DialogFitTest` included).
Before/After pictures of the gallery's `SampleDialog` and of "Connect to SSH", and an After picture
of "Choose IDE and Project", were rendered headlessly at density 2 from hand-built state. A
temporary headless test (deleted afterwards) showed a click outside "Connect to SSH" keeps it open
with the typed text, and Escape closes it; it failed on `origin/main`. The live checks of step 6
(compact density, Android, a backend dialog, Rename) were not run.

## Addendum (2026-11-30): the error text is replaced by an error popup (pending row 61)

The red error text between the center panel and the south panel's line, and the content padding
that changed with it, are gone. A dialog's error now opens IntelliJ's error message dialog
(`MessageDialog`, `MessageKind.ERROR`, OK) over the dialog; OK or Escape clears the error through
`DialogWrapper`'s `onErrorClosed`. See docs/ui-components.md, addendum for row 61.

## Addendum 2026-12-01 04:03 IST: step 6 live checks (pending row 60)

Run by the runtime session on origin/main (ed6512e), against a scratch backend on port 5994. Desktop Ideate on macOS, then the Android app on the Pixel 3a emulator (1080 x 2220, 440 dpi, so 393 dp wide).

| Check | Result |
|---|---|
| Backend dialog on desktop: Rename (Shift+F6 twice on a local variable) | Pass. The title "Rename" is left, in the regular label weight (the 12:30 decision); a line under a title bar about 32 dp high; the backend's content unchanged; no south line from Ideate (Rename isn't `COMPACT`, so the backend draws none, as planned). Size 331 x 146 dp |
| "Connect to SSH" (SSH → New Project) | Pass. Title bar, line, form, line, Cancel and "Check Connection and Continue" |
| A click outside "Connect to SSH" | Pass. Two clicks outside left it open, with "testuser" still in Username |
| Escape on "Connect to SSH" | Pass. It closes |
| "Choose IDE and Project" (the "+" on the saved localhost host) | Pass. Same parts |
| Folder chooser (the "…" button) | Pass. The tree's frame reaches the south line, and there is one line, not two |
| Android: Rename (long press on Main in the Project tree → Rename…) | Pass. It fits the 393 dp phone with no panning |
| Android title bar height | 32 dp: 85 px between the frame and the line, plus the 1 dp frame, at 2.75 px per dp. That is the compact value. Android never sets `Islands.density`, so it keeps the default `COMPACT`; the plan's "40 dp on Android" holds only in normal density |
| Android Back | Pass. The first Back hides the keyboard; the second closes the dialog |
| Normal density, 40 dp | Not checked live. A Mac always uses 32 dp, and Android has no density setting. It needs a Linux desktop with `UI_DENSITY` unset; `UiDensityTest` covers the switch |
| Optional: IntelliJ's Settings south panel measured in JetBrains Client | Not done. It needs a JetBrains Client with its own config folders (the new rule, pending row 94), and it's optional |

No code change came out of these checks.

## Addendum (2026-12-04, 02:18 IST): the button row against the client (pending row 170)

Client: JetBrains Client 263.7307.200, "Open File or Project" (`FileChooserDialogImpl`, `NO_STYLE`),
measured at scale 2. IntelliJ puts the button slot 12 from the side and 8 from the bottom
(`DialogWrapper.createSouthPanel`: `COMPACT` is a line plus `empty(8, 12)`; `NO_STYLE` is
`emptyTop(8)` inside the root's `createContentPaneBorder`), and the drawn button is 3 inside its
slot (`DarculaButtonPainter.getBorderInsets`, `JBInsets(3)`), so the drawn button is 15 / 11 from
the window's edges. Ideate's buttons have no inset of their own, so `DialogLook.southPadding` is
now 15 / 11 (was 12 / 8). `DialogWrapper` gets a `style` (`DialogStyle.COMPACT` with the line,
the default; `NO_STYLE` without).

Ideate measured in normal density, Mac, 2x screenshots, in pt.

Folder chooser ("Choose Remote Project", mirrors `FileChooserDialogImpl` → `NO_STYLE`):

| Item | Client | Ideate before | After | Same or difference |
|---|---|---|---|---|
| OK's drawn right edge to the window's right | 15 | 12 | 15 | Same |
| Buttons' bottom to the window's bottom | 11 | 8 | 11 | Same |
| Drawn button size (Cancel, OK) | 72 × 28 | 72 × 28 | 72 × 28 | Same |
| Drawn gap between buttons | 12 | 12 | 12 | Same |
| Line above the buttons | None | Yes | None | Same |
| Help "?" at x 15 | Yes | No | No | Difference, not built |

"Connect to SSH" (Gateway; Gateway's dialog class is not in the community sources, so its
`getStyle()` is unknown: the line is kept):

| Item | Client | Ideate before | After | Same or difference |
|---|---|---|---|---|
| Default button's drawn right edge to the window's right | 15 | 12 | 15 | Same |
| Buttons' bottom to the window's bottom | 11 | 8 | 11 | Same |
| Drawn button height | 28 | 28 | 28 | Same |
| Drawn gap between buttons | 12 | 12 | 12 | Same |
| Line above the buttons | Unknown | Yes | Yes | Unknown, kept |

"Choose IDE and Project" (Gateway; same as above, line kept). Opened from "This device"'s Open
Project, no connection:

| Item | Client | Ideate before | After | Same or difference |
|---|---|---|---|---|
| Default button's drawn right edge to the window's right | 15 | 12 | 15 | Same |
| Buttons' bottom to the window's bottom | 11 | 8 | 11 | Same |
| Drawn button height | 28 | 28 | 28 | Same |
| Drawn gap between buttons | 12 | 12 | 12 | Same |
| Line above the buttons | Unknown | Yes | Yes | Unknown, kept |

"Authentication" (Gateway): not opened, it shows only while connecting to a host. It uses the same
`DialogWrapper` with the default style, so it gets 15 / 11 and keeps its line, as the two above.

## Addendum (2026-12-04, 02:20 IST): the dialog title bar on a Mac is the client's 29 (pending row 170)

`DialogLook.titleHeight` on a Mac is now 28 (was 32): with the 1 line `DialogTitleBar` draws under
it, the bar is 29, the client's `macOSWindow.Title.height` 28 (`UIUtil.getTransparentTitleBarHeight`,
UIUtil.java:223-235) plus the 1-unit line it paints (ToolbarServiceImpl.kt:53-80). Linux and
Windows keep 40 / 32. Settings drops its own 28 and uses the shared value; Lux backend dialogs,
which use the same `DialogTitleBar`, get 29 too. The main window is not touched: its title bar
measured 40 before and after (the line at y 80 px at scale 2).

Title-bar rows for the four dialogs' tables above, Mac, in pt (strip + line):

| Dialog | Client | Ideate before | After | Same or difference |
|---|---|---|---|---|
| Folder chooser | 29 | 33 | 29 | Same |
| "Connect to SSH" | 29 | 33 (measured: strip 32 + line) | 29 (measured: strip 28 + line) | Same |
| "Choose IDE and Project" | 29 | 33 | 29 | Same |
| "Authentication" | 29 | 33 | 29 (not opened, same code) | Same |

## Addendum (2026-12-04, 02:23 IST): row 170, two corrections

- The title height KDoc said the theme key `macOSWindow.Title.height` is 28. By code its default is 29 on Big Sur and later (UIUtil.java:233), and that 29 already includes the 1-unit line the client paints at the bar's last row (ToolbarServiceImpl.kt:53-80). Ideate's `DialogLook.titleHeight` is 28 because `DialogTitleBar` adds its own 1 line; together 29, as measured. The KDoc now says this.
- A dialog kind the title change also moved, not on the list given for review: Lux backend dialogs (`LuxDialogView`) share `DialogTitleBar`, so their Mac title bar went from 33 (32 + line) to 29. That matches the client's Lux "Open File or Project" (root pane top inset 29).

| Item | Client | Ideate before | Ideate after | Same or difference |
|---|---|---|---|---|
| Lux backend dialog title bar (Mac, strip + line) | 29 | 33 | 29 | same |

## Addendum (2026-12-25 10:29 IST): the background of a dialog (issue 864)

Dialogs were filled with `ToolWindow.background`. In Islands Dark that is the panels' colour, but in
Islands Light it is white, and IntelliJ's dialogs are not. The values, from the theme files; the dialog
and its tree were also measured on JetBrains Client in Islands Light (`#F7F8F9`):

| What | Key | Islands Light | Islands Dark |
|---|---|---|---|
| Dialog, title bar, button row | `Panel.background` | `#F7F8F9` | `#191A1C` |
| Tree, list, table in a dialog | `Tree.background`, `List.background`, `Table.background` | `#F7F8F9` | `#191A1C` |
| Text field, combo box | `TextField.background`, `ComboBox.background` | `#FFFFFF` | `#191A1C`, `#26282C` |
| Ordinary button | `Button.startBackground` | `#FFFFFF` | transparent |
| Question (`AlertDialog` in `AlertMessagesManager.kt`) | `AlertDialog.background`, else `Panel.background` | not set, so `#F7F8F9` | `#26282C` |
| Popup, Find in Files and Replace in Files | `Popup.background` | `#FFFFFF` | `#26282C` |
| Line beside the tree in Settings (`OnePixelSplitter`) | `Borders.color` | `#E9EAEE` | `#26282C` |

- `dialogFrame` now takes `Islands.dialogBackground`, `MessageDialog` takes `Islands.alertBackground`,
  and the popups the backend sends (`LuxDialogView`) keep the colour they had.
- Ordinary buttons are filled, as `DarculaButtonUI` does. A small button stays transparent; IntelliJ
  fills it with `ComboBoxButton.background`, or the panel's colour if that is not set.
- The line in Settings was `Island.borderColor`: white in light, and not visible in dark. In dark it
  is now a faint line, as in IntelliJ.
- Seen in the running app in Islands Light: Evaluate, Breakpoints, a question, Settings with Ideate's
  Keymap page and the backend's System Settings page (both the same colour), and Replace in Files. In
  Islands Dark, Evaluate and the question were compared with pictures from before.
- Not seen: the new line in Settings, the other themes, and Android.

## Addendum (2026-12-25 10:58 IST): the outline of a dialog in a light theme (issue 871)

| Theme | Outline before | Outline now | From |
|---|---|---|---|
| dark themes | `#393B40` | `#393B40` | measured on IntelliJ's window in Islands Dark |
| light themes | `#393B40` | `Popup.borderColor`, `#D1D3D9` in Islands Light | theme value, not measured |

- The themes have no key for this line: macOS draws it around the window. `Popup.borderColor` is what
  question dialogs have already, so all dialogs now have the same outline in light.
- It could not be compared with JetBrains Client. The inspector's picture is painted from the
  window's own contents, so a line that macOS draws is not in it.
- Seen in the running app: Settings and Breakpoints in Islands Light; Settings and Evaluate in Islands
  Dark. Evaluate in dark is the same picture as before, except for the blinking caret.
- The line beside the tree in Settings from the addendum above was also seen, in light and dark.

## Addendum (2026-12-26 15:06 IST): buttons that don't fit in one row (issue 908)

### Measured: `JBOptionButton` in IntelliJ 263.7307.200

The Push button of the Push dialog, Islands Dark; "drawn" is without the 3 around every button.

| Part | IntelliJ |
|---|---|
| The whole button | 103 × 28 drawn; a normal button with the same text is 72, so 31 wider |
| Arrow half | 28 wide (`Component.arrowAreaWidth`), the other 3 are at the right of the text half |
| Line between the halves | 1 wide, 4 from the top and the bottom; `Button.Split.default.separatorColor` `#3BFFFFFF` in the default button, else the border's colour |
| Arrow | `General.ChevronDown`, 16 × 16, centred; `Button.Split.default.iconColor` in the default button |
| Fill, border, focus ring | one around both halves (`DarculaButtonPainter`) |
| List | 9 below the drawn button, at its left edge, at least as wide; above it when there is no room below |
| Rows of the list | 24 high, 8 above the first and below the last, text 16 from the left and at least 16 from the right, no icons, a line between two options |
| Mouse | the arrow opens the list, a second click closes it |
| Keys | the whole button is one Tab stop; Down opens the list with the first row selected; Up, Down, Enter; Escape closes only the list |

### What was built

| Window | Exit question | Password question |
|---|---|---|
| wide | Cancel, Close and Keep Running, Close and Stop (as before) | Always Allow for This Backend, Allow for This Session, Deny (as before) |
| 413 and 360 dp | Cancel, Close and Stop ▾ | Allow for This Session ▾, Deny |

- `buttonsThatFit` decides: all buttons; else variants share a button; else as few as needed of the
  others go behind the arrow button, which stands left of Cancel. If even that is too wide, the
  widest buttons get narrower and their text ends in "…".
- Variants are named per dialog: Close and Keep Running of Close and Stop, Always Allow of Allow for
  This Session, Disconnect of Terminate, Copy File of Copy. Remove and Keep in the shortcut question
  are opposites, so they are not. OK, Cancel and Apply in Settings are not either.
- The arrow button is a Tab stop of its own; Enter, Space and Down open its list. Both arrows are
  called "Show drop-down menu" for screen readers.
- A message dialog's buttons may now also stand below the icon, which gives them 40 dp more on a phone.
- Different from IntelliJ: the list opens when the mouse button is released, not when it is pressed.
- Seen in the running app at 360 and 413 dp with the exit question: Down, Enter, Escape, the mouse on
  the arrow twice, and Close and Keep Running from the list. Not seen: Android, and a light theme.
- Still open: the dialogs the backend paints, e.g. Update Project.

## Addendum (2026-12-26 15:48 IST): trial, the bottom row of a dialog the backend paints (issue 908)

Question: can Ideate find the buttons of the bottom row in the drawing operations, cut them out and
place them anew in a narrow window? Yes, for the usual `DialogWrapper` row. It was a trial, nothing
of it is in Ideate.

### How a button is known

| What | Painted as |
|---|---|
| Button | a round rectangle filled with `Button.startBackground`; the default one `Button.default.startBackground`. Its place is that rectangle and 3 on each side |
| Disabled button | no fill, only a border in `Button.disabledBorderColor`; the text comes before it. The default button has no colour of its own then |
| Focus | a ring in `Component.focusColor` or `Button.default.focusColor`; the focused border's colour alone isn't enough |
| Button with an arrow (`JBOptionButton`) | several pieces that touch |
| Two buttons of one group | 6 between their places; any wider gap parts the left-side actions from the others (20 in Update Project, 12 in Run/Debug Configurations) |
| Cancel | by its place, not its text: on a Mac backend the first of the right group, with the default last (`sortActionsOnMac`); elsewhere second, after the default |

When a dialog is laid out narrower, nothing is painted over what stood further right before, so
buttons outside the new size have to be dropped.

### Tried, with a Mac backend

| Dialog | Width | Window | Result |
|---|---|---|---|
| Update Project | 594 | 413, 360 | Reset to the Remote Branch behind the arrow; Cancel and OK in sight; dark and light |
| Run/Debug Configurations | 389 | 290 | Run behind the arrow; Cancel, Apply, OK in sight; dark and light. Fits at 360 and 413 |
| Tag | 665 | 413 | Cancel and Create Tag in sight, nothing hidden; before, both were outside the window. Dark and light |
| Reset Head | 665 | 413 | Cancel and Reset in sight, nothing hidden; only light |
| Project Structure | 803 | 413 | Cancel, Apply, OK in sight, nothing hidden; only light |
| Push Commits | 512 | 290 | not recognised ("Push tags:" and its list reach up to Cancel), looks as before. Fits at 413 |
| Git Remotes, Specify Inspection Scope | 274 | 290 | fit, nothing changes |

In most of them no button has to be hidden: it is enough that the row stays in the window while the
content above it scrolls.

### Clicks and keys

- Worked in Update Project: the check box, Cancel at its new place, the arrow by mouse, Space on the
  arrow, choosing Reset from the list (its question opened), Escape closing only the list.
- The backend's focus can be on a hidden button. The arrow shows the ring then, and Enter, Space and
  Down open the list instead of pressing the button.
- Enter or Space pressed quickly after Tab reached the hidden button before Ideate knew where the
  focus was, and opened the question that drops local commits. So after Tab both keys have to wait
  until the backend has painted the new focus. With that, the same quick keys opened the list.
- Known limits: with several hidden buttons Tab stays on the arrow once for each; a button's
  Alt+letter still reaches it while it is hidden; the list has the dialog's scale (0.75), not the
  size of Ideate's other lists.
- Not tried: a Linux or Windows backend, whose order of buttons is another one, a phone or a
  tablet, scrolling the content by touch, and tooltips.

## Addendum (2026-12-26 20:13 IST): built, the bottom row of a dialog the backend paints (issue 908)

The trial's way is in Ideate now: `dialogRow` (`DialogButtonRow.kt`) finds the buttons,
`DialogButtonRowView.kt` places them, `DialogRowInput.kt` guards the keys. Entry D110.

### Order

It follows what the backend painted, not the system Ideate runs on.

| Backend | Update Project at 413 dp | Run/Debug Configurations at 290 dp |
|---|---|---|
| Mac | `▾  Cancel  OK` | `▾  Cancel  Apply  OK` |
| Linux | `OK  Cancel  ▾` | `OK  Cancel  ▾  Apply` |

Everything fits, or the row isn't recognised: painted as before.

### Keys

- After Tab, the keys that follow wait until the backend has painted the new focus, at most one
  second. Without an answer Enter and Space are dropped, so a hidden button is never pressed blindly.
- A button chosen in the list is pressed only if the same enabled button is still in the dialog. The
  list closes when the hidden buttons change.
- Alt+letter still presses a hidden button. That is what IntelliJ does with a visible one, so it stays.
- The Tab order is the backend's: on a Mac Shift+Tab twice from OK reaches Reset to the Remote
  Branch, on Linux once.
- Known limits: with several hidden buttons Tab stays on the arrow once for each; the list has the
  dialog's scale.

### Checked

- Mac backend: Update Project at 413, 360 and 900 dp, Tag at 413, Run/Debug Configurations at 290.
- Linux backend (IntelliJ 2026.3, arm64): Update Project at 413 (dark) and 360 (dark and light), Tag
  and Reset Head at 360, Run/Debug Configurations at 360 and 290 (light).
- Tag and Reset Head asked for 387 on Linux and 665 on the Mac. The folder in Git Root was much longer
  on the Mac. The fields that run past the edge there are issue 913.
- By touch on a phone (393 dp, Linux backend): the check box, the arrow, Reset from the list, Cancel at
  its new place. The app was kept upright for this with a build made only for the check.
- On a phone at full screen the row normally isn't seen for such a dialog: Ideate turns the screen
  sideways while a dialog is too wide (`LocalLandscapeRequest`), and there all buttons fit. The row is
  for a narrow window, split screen and the desktop.
- Not tried: a Windows backend. Its order is the one of Linux in `DialogWrapper`.

## Addendum (2026-12-27 15:24 IST): on an upright phone the moved row shows at full screen too (issue 929)

A phone no longer turns sideways for a dialog that fits once its buttons are moved, e.g. Update
Project. The rule is in [lux-protocol.md](../lux-protocol.md), the addendum of the same day.

## Addendum (2026-12-28 06:23 IST): a wide dialog follows its caret sideways (issue 913)

The three questions of the issue:

| Question | Answer |
|---|---|
| Does the path in Git Root set the width? | Yes. `/home/tester/t/work/push908` asks for 387, a long path for 665. |
| Why isn't the dialog laid out narrower? | 665 is the backend's own least width, and that wins over the window's (`DialogWidths.widthFor`). |
| Does the content scroll to the caret? | Up and down it did, sideways it didn't. |

So `LuxDialog` now follows the caret of the backend's text field in both directions, with the same 10
backend pixels of room for the field's edge. Example: a window of 413 and a dialog of 665, the caret at
600: before, the window went on showing 0 to 413; now it shows about 198 to 611. With the caret back at
100 it shows from 90.

The dialog keeps its width: laying it out narrower than the backend's least width would cut its
content. Reset Head and Project Structure go the same way through `LuxDialog`.

Seen live on the Mac in a window of 370: Git | New Tag with a long folder in Git Root. A name of 50
letters is typed past the edge, the dialog follows and its end shows; Home brings the caret back.
