# Editor floating toolbar (issue 443)

The small rounded box in the editor's top right corner, below the inspection widget and left of
the scrollbar. IntelliJ shows it:

- after a change to a Maven or Gradle build file: the "Load Maven Changes" / "Load Gradle Changes"
  button and a × that hides it (group `ExternalSystem.ProjectRefreshActionGroup`);
- in HTML (and other web) files while the pointer moves over the editor: one button per browser
  (group `OpenInBrowserEditorContextBarGroup`).

Before this change Ideate showed neither.

## What JetBrains Client does (263.7307.200)

### The monolith's parts, which the client runs as they are

Sources: `platform/platform-impl/src/com/intellij/openapi/editor/toolbar/floating/` in
intellij-community-263.7307.200.

- `EditorImpl.recreateEditorFloatingToolbar` adds an `EditorFloatingToolbar` (a `JPanel` with
  `FlowLayout(RIGHT, 20, 20)`, not opaque) to the editor's layered pane. The pane's `doLayout` puts
  it at `(width - panelWidth - verticalScrollBarWidth - 20, 20)`. With the layout's 20 px gaps a
  box's right edge is **40 px left of the scrollbar** and its top is **40 px below the editor's
  top**. Several boxes stand in a row, 20 px apart, in extension order (first leftmost).
- One `EditorFloatingToolbarComponent` per applicable `editorFloatingToolbarProvider`. It is an
  `AbstractFloatingToolbarComponent`, an `ActionToolbarImpl` with:

  | property | value |
  |---|---|
  | place | `ActionPlaces.CONTEXT_TOOLBAR` = `"ContextToolbar"`, horizontal |
  | minimum button size | 22 × 22 |
  | layout | `NOWRAP_STRATEGY`, not opaque |
  | background | `Toolbar.Floating.background` (default `JBColor(0xEDEDED, 0x454A4D)`), `fillRoundRect` arc 6 (radius 3) |
  | background alpha | `FloatingToolbarProvider.backgroundAlpha` = `JBUI.CurrentTheme.FloatingToolbar.DEFAULT_BACKGROUND_ALPHA` = 0.55 |
  | shown | only when `isVisible && hasVisibleActions()` |

- `TransparentComponentAnimator`: fade in 500 ms (`SHOWING_TIME_MS`), stay 1500 ms
  (`RETENTION_TIME_MS`), fade out 1000 ms (`HIDING_TIME_MS`). Only an `autoHideable` box fades out
  by itself, and not while the pointer is over it or it has the focus. An `autoHideable` box is
  shown by any mouse move over the editor (`EditorMouseMotionListener.mouseMoved` →
  `scheduleShow`). Esc in the editor hides every box at once (`hideImmediately`).

### The providers JetBrains Client registers

`intellij.frontend.split.customization.jar` `META-INF/JetBrainsClientPlugin.xml` and
`intellij.platform.frontend.split.jar` `intellij.platform.frontend.split.xml`:

| provider | group | autoHideable | shown when |
|---|---|---|---|
| `DefaultFloatingToolbarProvider` | `EditorContextBarMenu` | yes | pointer moves, group has visible actions |
| `OpenInBrowserFloatingToolbarProvider` | `OpenInBrowserEditorContextBarGroup` | yes | pointer moves, group has visible actions (`OpenInBrowserEditorContextBarGroupAction.update`: a web language file, a browser set to show on hover) |
| `ExternalSystem.ProjectRefreshFloatingProvider` | `ExternalSystem.ProjectRefreshActionGroup` | no | `ExternalSystemProjectNotificationAware` (backend only; never on the client) |
| `FrontendFloatingToolbarProvider` (`com.jetbrains.thinclient.editors.toolbar`, order "after DefaultFloatingToolbarProvider") | `ExternalSystem.ProjectRefreshActionGroup` | no | the backend's `isNotificationVisible` (below) |

(HotSwap, JavaAutoRun, Kubernetes, Kotlin script and Air providers are left for later issues.)

### How the Load Changes box gets its state from the backend

- Model: `com.jetbrains.codeWithMe.model.CodeWithMeExternalSystemNotificationModel`
  (`intellij.platform.split.protocol.jar`, already on Ideate's classpath), an ext of `Solution`:
  `solution.codeWithMeExternalSystemNotificationModel` (`getOrCreateExtension(
  "codeWithMeExternalSystemNotificationModel", …)`). Its one field is
  `isNotificationVisible: IOptProperty<Boolean>`.
- `FrontendExternalSystemNotificationAwareHost.Listener.extensionCreated` advises
  `model.isNotificationVisible`, stores it and calls `FrontendFloatingToolbarProvider.update(project)`,
  which calls `scheduleShow()` or `scheduleHide()` on every registered box.
- The buttons are the backend's actions in `ExternalSystem.ProjectRefreshActionGroup`
  (`ExternalSystem.ProjectRefreshAction`, ⇧⌘I, and `ExternalSystem.HideProjectRefreshAction`, ×),
  expanded and run like any backend group in the editor's data context.

## Ideate's plan

Names below are the ones to use.

### Session (`compose/src/commonMain/kotlin/io/github/safeuq/ideate/client/session/`)

- New file `FloatingToolbars.kt`:
  - `internal enum class FloatingToolbarProvider(val groupId: String, val autoHide: Boolean)` with
    `DEFAULT("EditorContextBarMenu", true)`, `OPEN_IN_BROWSER("OpenInBrowserEditorContextBarGroup",
    true)`, `PROJECT_REFRESH("ExternalSystem.ProjectRefreshActionGroup", false)`, in that order
    (the client's extension order; the row is laid out in it).
  - `const val CONTEXT_TOOLBAR_PLACE = "ContextToolbar"`.
- `SessionState.kt`: `val floatingToolbars: List<FloatingToolbar> = emptyList()` and
  `data class FloatingToolbar(val path: String, val autoHide: Boolean, val items: List<MenuItem>)`
  (in `ui/EditorFloatingToolbar.kt`, next to its view).
- `ClientSession.kt`:
  - `private var projectRefreshVisible = false`, set from
    `newSolution.codeWithMeExternalSystemNotificationModel.isNotificationVisible.advise(
    solutionLifetime) { … }` next to the `navigationBarModel` bind; each change calls
    `refreshFloatingToolbars()`.
  - `private fun refreshFloatingToolbars()` (on the rd thread): for the selected file tab's
    `EditSession` (the same one `refreshBreadcrumbs` picks), `actionMenus.expand(provider.groupId,
    CONTEXT_TOOLBAR_PLACE, ActionTimestampSetModel(listOf(ProjectTimestampModel(project)) +
    session.actionTimestamps().models), uiKind = ToolbarKindModel(true))` for `DEFAULT`,
    `OPEN_IN_BROWSER`, and `PROJECT_REFRESH` only while `projectRefreshVisible`. A counter
    `floatingToolbarRequest` drops answers of an older refresh. The answers are kept in
    provider order; a provider whose answer has no `MenuItem` has no box (`hasVisibleActions`).
    Each item's `onClick` is wrapped with `afterEach(…) { refreshFloatingToolbars() }`, so the
    × and Load Changes update the box at once.
  - Called from `showEditor` (with the breadcrumbs) and from `publishDocument` the first time the
    selected editor's session is ready (`floatingToolbarsAskedFor != path`).

### UI (`compose/src/commonMain/kotlin/io/github/safeuq/ideate/client/ui/`)

- New file `EditorFloatingToolbar.kt`, `@Composable fun EditorFloatingToolbars(toolbars:
  List<FloatingToolbar>, pointerMoves: Int, escapes: Int, modifier: Modifier)`:
  - A `Row` with 20 dp between boxes, `padding(top = 40.dp, end = 40.dp)` left of the scrollbar's
    marks strip (`ErrorStripe.THICKNESS`).
  - Each box: `background(Islands.color("Toolbar.Floating.background").copy(alpha = 0.55f),
    RoundedCornerShape(3.dp))`, its items as `IconButton(size = 22.dp)` (enabled from
    `MenuItem.enabled`, content description the label).
  - Fade: `animateFloatAsState` with `tween(500)` in and `tween(1000)` out. Not auto-hiding boxes
    are shown while in the list. Auto-hiding boxes are shown on each `pointerMoves` change and
    hidden 1500 ms after the last one, unless hovered; an `escapes` change hides them at once.
- `ClientScreen.kt`: the editor's `Box` counts pointer events (`PointerEventPass.Initial`,
  nothing consumed: a move, or a press on touch) and Esc key events (`onPreviewKeyEvent`, not
  consumed) and passes the counts in; the toolbars go into `topEndOverlay` next to the
  `InspectionsWidget`, filtered to `selected.path`.

### Tests (test-first)

- `compose/src/jvmTest/.../session/FloatingToolbarTest.kt`, fake backend:
  1. `theLoadChangesBoxFollowsTheBackendsNotification`: with an open file and
     `isNotificationVisible` set true, the `ExternalSystem.ProjectRefreshActionGroup` expand is
     answered with two actions → `state.floatingToolbars` has one not-auto-hiding box with them;
     set false → no box.
  2. `aBrowserGroupWithActionsGivesAnAutoHidingBox`: the `OpenInBrowserEditorContextBarGroup`
     answer with one action → an auto-hiding box; an empty `EditorContextBarMenu` answer → no box.
  3. `aClickRunsTheActionInTheContextToolbarPlace`: the box's item runs its action with place
     `ContextToolbar`.
- Scene helper in `testing/BackendScenes.kt`: `answerToolbarGroups(groups: Map<String,
  List<String>>)`.

## Addendum 2026-12-16 09:24 IST: live check, two fixes, layout table

Live check on a scratch backend (a Maven project with `pom.xml` and `index.html`), Ideate desktop:

- An edit to `pom.xml` shows the Load Maven Changes box (two buttons), and × hides it.
- `index.html` shows the open-in-browser box (Chrome, Firefox, Safari) on a pointer move; it fades out about 2 s
  after the last move, while the pointer is still over the editor.
- Esc hides it at once.

Two bugs the live check found, both fixed with tests in `FloatingToolbarTest`:

1. The box never hid while the pointer was over the editor. Compose repeats a `Move` at the same position
   whenever the layout under the pointer changes, and the box's own fade is such a change. Example from the log:
   `Move Offset(1032.0, 692.0)` four times after one real move. Now only a move to a new position counts
   (`showsFloatingToolbar`, test `onlyAMoveToANewSpotShowsTheBox`).
2. Esc faded the box over 1000 ms. IntelliJ's `hideImmediately` removes it at once; now it is removed with no fade
   until the next move.

A touch press shows the box too (D12 in `docs/deviations.md`); a mouse press does not
(test `aTouchPressShowsTheBoxButAMousePressDoesNot`).

Not done: IntelliJ's `ignoreMouseMotionRectangle` (after Esc, moves inside the box's old area don't show it
again): issue 445.

Layout, JetBrains Client (`AbstractFloatingToolbarComponent`, `EditorFloatingToolbar`) vs Ideate:

| Measure | JetBrains Client | Ideate |
|---|---|---|
| Box with two buttons | 66 × 34 | 66 × 34 (measured 132 × 67 px at 2x) |
| Button | 22 × 22, `ActionButtonBorder(2, 1)` | `IconButton(size = 22.dp)`, padding 2 / 1 |
| Toolbar insets | 5 top/bottom, 7 left/right | 5 / 7 |
| Box top below the editor's top | 40 (FlowLayout gap 20 + 20) | 40 |
| Box right edge left of the scrollbar | 40 | 40 left of `ErrorStripe.THICKNESS` (18) |
| Gap between boxes | 20 | 20 |
| Background | `Toolbar.Floating.background`, alpha 0.55 | same |
| Corner | arc 6 (radius 3) | radius 3 |
| Fade in / retention / fade out | 500 / 1500 / 1000 ms | 500 / 1500 / 1000 ms |

## Addendum 2026-12-16 09:33 IST: measured in JetBrains Client (intellij-inspector)

Measured with the `intellij-inspector` MCP in a scratch JetBrains Client 263.7307.200, Islands Dark. It ran with its
own `idea.*` folders, on a scratch backend (Maven project, `pom.xml` open, after a change to `pom.xml`). The
client had built the Load Maven Changes box (`EditorFloatingToolbar$EditorFloatingToolbarComponent`, name
`Action Toolbar`) but not shown it yet (`visible: false`), so the sizes below are its preferred sizes and its
children's laid-out bounds. The place comes from the `EditorFloatingToolbar` container's layout.
Ideate's values are from `EditorFloatingToolbarSizeTest` (`showUi`, `getBoundsInRoot`) and the code.

| Value | JetBrains Client (measured) | Ideate | Difference |
|---|---|---|---|
| Box, two buttons | preferred 66 × 34 | 66 × 34 | 0 |
| Box insets (`JBEmptyBorder`) | top 5, left 7, bottom 5, right 7 | padding 5 / 7 | 0 |
| Button with its border | `ActionButton` 26 × 24 at (7, 5), `ActionButtonBorder` 2 / 1 | 22 dp button + padding 2 / 1 | 0 |
| Button icon area | 22 × 22 at (9, 6) and (35, 6) | 22 × 22 at (9, 6) and (35, 6) | 0 |
| First button | `ExternalSystem.ProjectRefreshAction`, icon `expui/actions/buildLoadChanges.svg`, name "Sync Changes" | the backend's item, same icon path | 0 |
| Background | `Toolbar.Floating.background` `#FF33353B` | Islands Dark `#FF33353B` | 0 |
| Opacity | `HintRenderer.BACKGROUND_ALPHA` (`Popup.DEFAULT_HINT_OPACITY`) | 0.55 | 0 |
| Corner | `fillRoundRect(…, 6, 6)` (radius 3) | radius 3 | 0 |
| Container | `EditorFloatingToolbar` at y 20, boxes at y 20 inside (FlowLayout gap 20) | 40 below the editor's top | 0 |
| Scroll bar next to it | `EditorImpl$MyScrollBar` 18 wide | `ErrorStripe.THICKNESS` 18 | 0 |
| Box right edge | 970 − 18 − 20 − 20 = 912 in a 970 wide editor: 40 left of the scroll bar | 40 left of the stripe | 0 |

No difference, so no code change. `EditorFloatingToolbarSizeTest.theBoxHasTheClientsSizes` holds the box and button
sizes. Checked: with the box's side padding changed from 7 to 8 it fails.

Also seen in the client: the same container holds the other providers' boxes (Hot Swap "Apply HotSwap", 153 × 35;
"Auto test on", 153 × 34; a 260 × 37 cluster box). Ideate doesn't show those (plan, providers section).

## Addendum 2026-12-16 10:02 IST: real bounds not read, the box would not show

Head asked for the shown box's real bounds once, after an edit to pom.xml in the client's own editor
(scratch JetBrains Client on the Maven scratch backend, port 6020).

| Try | Result |
|---|---|
| `open_file pom.xml`, then `run_action EditorDuplicate` | Document unchanged (11 lines) |
| `click` on "Editor for pom.xml" (caret moved to line 11), then `EditorDuplicate` twice | Document unchanged |
| `component_tree under EditorFloatingToolbar` | All `EditorFloatingToolbarComponent`s `visible: false`, bounds 40 × 34 at (20 + 60n, 20); the Maven one still has preferred 66 × 34 |

Why: the client window never became active (`list_windows` active false), so the editor has no
focus and `EditorDuplicate` does nothing. The inspector's `type` only fills search fields, and it has
no tool to post a mouse move, while the box shows only on `mouseMoved`. The preferred sizes in the
earlier addendum (66 × 34; buttons 26 × 24 at x 7 and 33, so a 22 × 22 icon area at 9 and 35) are
still the measured values, and `EditorFloatingToolbarSizeTest` holds them. Reading the real
bounds needs an inspector tool that types into an editor or posts a mouse move.

## Addendum (2026-12-16, 10:25 IST): the shown box, measured (issue 454 tools)

Scratch JetBrains Client on a Maven scratch backend (copy of the 6020 project), with intellij-inspector's
new `editor_insert` (a `<x.y>1</x.y>` text at the caret of `pom.xml`) and `mouse_move` (a
MOUSE_MOVED over the editor panel). The box showed, and these bounds are the confirmed values:

| Item | JetBrains Client (measured) | Ideate | Difference |
|---|---|---|---|
| Editor panel (`EditorImpl$PanelWithFloatingToolbar`) | 858 × 885, scroll bar 18 wide at x 840 | — | — |
| `EditorFloatingToolbar` | (714, 20) 106 × 74 | — | — |
| Maven box (`EditorFloatingToolbarComponent` "Action Toolbar") | (20, 20) in the container, 66 × 34: panel x 734–800, y 40–74 | 66 × 34 | 0 |
| Box right edge left of the scroll bar | 840 − 800 = 40 | 40 | 0 |
| Box top below the editor's top | 40 | 40 | 0 |
| Buttons | "Sync Maven Changes" (7, 5) and "Hide This Notification" (33, 5), 26 × 24 | same | 0 |

No difference, so no change. The edit was in a scratch copy of the project, never saved, and the copy is deleted.

## Addendum (2026-12-16, 10:39 IST): density

The JetBrains Client measurements written today were made at the default (normal) density. The scratch config has no density setting saved. See check-box-gap-and-icon-button-focus.md.

## Addendum (2026-12-23, 17:32 IST): Esc remembers the box's area (issue 445)

`EditorFloatingToolbarComponent`: Esc on a visible box stores its rectangle (`ignoreMouseMotionRectangle`), and `mouseMoved` doesn't show the box while the pointer is in it. The first move outside clears it. `FloatingToolbarBox` does the same with `ignoredArea`.

It was worse than the issue says: with the pointer over the box, Esc took the box away, the hover ended with it, and the end of the hover alone showed the box again, without any move. Checked live on `page.html` (the open-in-browser box): Esc with the pointer in the box, then a move of 25 dp inside: hidden; a move outside: shown.
