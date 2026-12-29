# Status bar

IntelliJ's new UI status bar at the bottom of the IDE screen: the breadcrumbs on the left, the info text or
the newest background task in the middle, the backend's widgets on the right, and the Processes popup. Found in
IntelliJ 263.7307.200's sources and the JetBrains Client jars (decompiled), then checked against the Mac test
backend (2026-11-20). Code: `session/StatusBarWidgets.kt`, `session/Breadcrumbs.kt`, `session/BackgroundTasks.kt`,
`ui/StatusBar.kt`.

## 1. Widgets: `solution.statusBarModel.id2Widgets`

A map of widgets by id. JetBrains Client's `FrontendStatusBarModelListener` adds each to its status bar with
`statusBar.addWidget(widget, model.anchor)`. With `App.java` open on the Mac backend:

| Id | Kind | Shows | Anchor |
|---|---|---|---|
| `Position` | `PredefinedWidgetModel` + `TextWidgetPresentationModel` | `1:1`, tooltip "Go to Line" | `ANY` |
| `LineSeparator` | `CustomWidgetModel`, content `BeTextPanel` | `LF` | `after Position` |
| `Encoding` | `CustomWidgetModel`, `BeTextPanel` | `UTF-8` | `after LineSeparator` |
| `CodeStyleStatusBarWidget` | `CustomWidgetModel`, `BeGrid` of `BeLabel` + `BeTextPanel` | `2 spaces` | `after InsertOverwrite` |
| `ReadOnlyAttribute` | `PredefinedWidgetModel` + `IconWidgetPresentationModel` | `expui/general/unlocked.svg`, tooltip "Make file read-only" | `after InsertOverwrite` |
| `FatalError` | `CustomWidgetModel`, `BeButton` | IDE errors, only when there are some | `after Notifications` |

Also sent, empty here: `GridAggregator`, `GridPosition`, `webDeployment.default.server.widget`,
`LanguageServiceStatusBarWidget`, `InsertOverwrite`, `JSONSchemaSelector`, `largeFileEncodingWidget`. A widget
with no text and no icon is hidden, as IntelliJ hides its empty component.

`InsertOverwrite` ("Column", tooltip "Column selection mode") is Ideate's own while the editor is in column
selection mode, first in the row (`withColumnWidget`).

**Order.** Anchors are IntelliJ's `LoadingOrder` words: `first`, `last`, `before X`, `after X`, `ANY`, joined
with commas. Ideate orders the widgets it has by them; an anchor naming a widget that isn't there
(`after PowerSaveMode`) is ignored, and arrival order breaks ties (`orderByAnchors`, `StatusBarTest`).

**Clicks**, as the client sends them:

| Widget | Sent |
|---|---|
| text or icon (`WidgetPresentationModel.click`) | `MouseEventModel(id = 500 (MOUSE_CLICKED), modifiers = 0, x, y, clickCount = 1, button = 1, ComponentRect(-1,-1,-1,-1) twice, componentId = null)` |
| several values (`MultipleTextValuesWidgetPresentationModel.showPopup`) | the widget's bounds as `RectangleModel` |
| custom (`CustomWidgetModel.click`) | the widget's bounds as `RectangleModel` |

The backend answers with its own UI: Position opens the "Go to Line:Column" dialog (Lux), the others their
backend popups.

## 2. Breadcrumbs: `solution.navigationBarModel`

JetBrains Client's `ThinClientNavBarModelExtension` calls `getNavBarElements(ActionTimestampSetModel)` with
`ActionTimestampModelProvider.createTimestampModelSet("", dataContext)`: the focused editor's context.
With only the project as context the answer is empty. Ideate sends the project plus
`EditSession.actionTimestamps()` (editor, caret, selection). The answer goes from the caret out; Ideate shows
it from the project in:

```
getNavBarElements → [App (expui/nodes/class.svg), demo, java, main, src, app, gradle-smoke (expui/nodes/folder.svg)]
bar               → gradle-smoke › app › src › main › java › demo › App
```

`NavBarElementModel`: `nodeId`, `text`, `icon`, `hasContainingFile`, `canNavigate`, `path`, `presentableUrl`.
Ideate asks again when the backend fires `updateNavBar`, when the selected editor changes, and 300 ms after the
caret rests. A tap on a crumb lists its children (`getChildren(nodeId)`). A chosen item inside a file
(`hasContainingFile`) opens (`navigate(NavBarNavigateArgs(nodeId, requestFocus = true))`); a folder lists its
own children in the same place.

Look (`platform/navbar/frontend/src/ui`): status bar font, a `chevronRight` before every crumb but the first,
2/4 dp around icon and text (`StatusBar.Breadcrumbs.itemBackgroundInsets`), 4 dp icon-text gap.

## 3. Background tasks: Fleet RPC `TaskInfoApi`

`com.intellij.platform.ide.progress.rpc.TaskInfoApi` (platform/progress/shared/src/rpc). `activeTasks()` streams
events; `cancelTask`, `pauseTask` and `resumeTask` take `taskId`. Recorded from the Mac backend:

```
{"type":"…rpc.TaskInfoEvent.TaskAdded","taskId":1,"projectId":{"id":"jiebkhombgkqbk38rv03"},"title":"Scanning files…",
 "cancellation":{"type":"…NonCancellableTaskCancellation"},"suspension":{"type":"…TaskSuspension.NonSuspendable"},
 "status":{"type":"…TaskStatus.Running","source":"SYSTEM"},"visibleInStatusBar":false,"ownerKind":"PROJECT"}
{"type":"…rpc.TaskInfoEvent.ProgressChanged","taskId":1,"state":{"type":"…StepState","fraction":0.99,
 "text":"Scanning files…","details":"Scanning dependencies"}}
{"type":"…rpc.TaskInfoEvent.TaskRemoved","taskId":1}
```

The bar follows IntelliJ's `InfoAndProgressPanel` in its default counter mode (registry
`progresses.show.counter.icon.instead.of.show.link` = true); `inlineProgress` in StatusBar.kt and
`InlineProgressTest` (ideate-editor, 2026-11-20):

- Which task (`setInlineProgressByWeight`): the tasks with `visibleInStatusBar` first, in the order they
  started, then the first one not paused. The backend sends no `statusBarIndicatorWeight`, so the start
  order decides. A chosen task without `visibleInStatusBar` isn't drawn; only the count shows.
- The task (`ProgressComponent`, compact): its text, or its title when it has none; the 104 dp bar in a
  wrapper with 8 before and 4 after; a 2 gap; then pause or resume, and × when it can be cancelled, each with
  2 after. The icons are the new UI's (`PlatformIconMappings.json`: `process/progressPauseSmall` →
  `expui/progress/pause.svg`, a thin ‖ in a faint circle; `process/stopSmall` → `expui/progress/stop.svg`).
  The old `process/progressPauseSmall.svg` is two thick bars.
- The counter (`CounterLabel`): "+2" after the task, "3" without it, nothing for a single task. It always
  takes 4 plus the width of the widest "+0" to "+9", so the bar doesn't move as the count changes.
- Around it: `InlineProgressPanel`'s widget insets, 8 at each side, and `InfoAndProgressPanelImpl`'s wrapper,
  40 before and 4 after. With one task and no widgets, IntelliJ's bar therefore leaves the counter's empty
  width plus 12 after the pause button.
- While the Processes popup is open the task hides and "Hide processes (N)" shows in its place.
- Not drawn: the spinner (`AsyncProcessIcon`) beside a count without a task, and the hover fill.

A tap opens the Processes popup
(`ProcessPopup`): 300 to 500 dp wide over the bar at the right, a row per task with title, full-width bar and
button, and text and details below. A Gradle sync ("Importing 'gradle-smoke' Gradle Project") showed in both.

## 4. Look and layout

`IdeStatusBarImpl` (new UI): 10 dp at the bar's sides, no top border in Islands Dark
(`StatusBar.topBorderWidth` 0). Widgets: 6 dp above and below, 8 dp at the sides
(`StatusBar.Widget.widgetInsets`), text-muted `#9FA2A8`, text-default `#D1D3D9` on hover with
toolbar-bg-hovered `#FFFFFF17` inset 3, 4, 1, 4 (`hoverInsets`). Bars: track control-bg-small `#40434A`,
fill control-brand-bg `#3871E1`. Sizes are the same for mouse and touch.

A phone held upright (decided 2026-11-20) gets one row that scrolls sideways: the task's short bar with its
count (no text), Position, then the other widgets. The breadcrumbs are the editor island's footer there
(user request, 2026-11-20): the same crumbs in a 28 dp row under the editor, 4 in from its edge, their end in
view, with a 1 dp line above them as IntelliJ's new UI draws over bottom breadcrumbs (`BreadcrumbsXmlWrapper`:
`insetsTop(1)` in the scheme's `BREADCRUMBS_BORDER_COLOR`, which falls back to `INDENT_GUIDE`); `EditorBreadcrumbs`.
The line is drawn as the gutter's line is (`EditorLine`: a 1 dp stroke centred half a dp in), so on the S24+
(2.625) both are two full pixels and a part one; a 1 dp box was three full pixels (user report, 2026-11-20).
The editor island has the same line under its tab row on every screen (`JBEditorTabsBorder`, new UI:
`EditorTabs.underTabsBorderColor` = `editor-border` = `#26282C` in Islands Dark), faint against the editor. IntelliJ can place its editor breadcrumbs below the editor too (Settings › Editor ›
General › Breadcrumbs › Bottom), but those are another component (`BreadcrumbsPanel`): only the code
structure, in the editor's colours. Ideate keeps the status bar's crumbs, the path down to the member. It
shows a notice or failure as info text, not the last log line, which the desktop keeps as a debugging aid.

Checked: `DesktopDriverTest.statusBar` (1200 × 800 and 411 × 860) against the Mac backend with a small Gradle
project; on the emulator, a tap on a crumb listed its children and a tap on `1:1` opened Go to Line.

## Not done

- IntelliJ's own client-side widgets: the memory indicator ("2222 of 7100M"), notifications.
- `FatalError`'s button is shown as text only if it has some; IDE errors aren't listed yet.
- Breadcrumbs' right-click menu and keyboard navigation.

## Addendum (2026-12-24, 15:51 IST): issue 677, Go to Line by shortcut

`GotoLine` (⌘L, Ctrl+G) isn't among the actions the backend registers, but its dialog is the one a click on the
`Position` widget opens. So the shortcut, Navigate | Line:Column… and the Actions tab send that click
(`ClientSession.goToLine`). Seen on macOS and on the Redmi: `462:23` jumps there.

## Addendum (2026-12-25, 01:17 IST): issue 746, Jump to Navigation Bar and the breadcrumbs' keys

`ShowNavBar` (⌘↑ or ⌥Home on macOS, Alt+Home elsewhere) selects the last crumb but one and opens its list, as
`NavBarVmImpl.selectTail` does. In `demo › src › Main.java` that is `src`, with `Main.java` selected in the list. The
action is Ideate's own work: the backend has none.

| Key | Without a list | With the list open |
|---|---|---|
| ← → | the crumb before or after, round the ends | the same, and its list opens |
| Home, End | the first, the last crumb | the same; while something is typed they move in the search |
| ↓ ↑, Enter | opens the crumb's list | moves in the list; Enter chooses |
| Escape | the editor gets the keyboard | closes the list, the crumb stays selected |

- **Choosing.** A file, class or member opens in the editor. A folder becomes the last crumb and its list opens; folders with
  only one child are skipped through (`NavBarVmImpl.autoExpand`). Example: `com` in `src` gives
  `project › src › com › example › deep` with the list of `deep`. Before, a folder's list replaced the list and the bar
  stayed as it was.
- **Order.** Folders first, then by name (`naturalCompare`). The backend's own order isn't that: it sent `Beta` before
  `Alpha`. JetBrains Client sorts the answer again, in `NavBarItem.children`.
- **Place.** Always over the bar (`NewNavBarPanel.getItemPopupLocation`), also when a short list fits under it.

Sizes, dp, from IntelliJ's sources 263.7307.200, not measured: JetBrains Client doesn't open this list while its window is in
the background.

| Part | Value |
|---|---|
| list | 5 round the rows, 20 rows at most |
| row | 21 high; icon 3 from the selection's edge, 4 between icon and text |
| popup | its bottom at the crumb's top; left 5 before the chevron, for the first crumb at the crumb |

Checked with a Mac backend: a list of two rows is 102 × 52, one row 31 high. Left out: the right-click menu, and other keys
than these if the keymap changes them. Not checked: a click outside the list, because the test app never has the focus.

## Addendum (2026-12-25, 05:30 IST): issue 819, a diff tab

A selected diff leaves only the project in the bar, as in JetBrains Client: `project`, not
`project › src › Main › main` of the tab selected before (`SessionState.shownBreadcrumbs`). The backend has no path for a
diff, and an empty answer keeps the old crumbs. The File tab of Problems counts a diff as no file
(`HighlightingPanel.findSelectedFile`) and says "Open file in editor to see problems".

## Addendum 2026-12-28 22:44 IST: no log line in the status bar (issue 1058)

The wide status bar no longer shows Ideate's newest log line, e.g. "22:10:16.187 User focus: Problems View": the place is
empty until there is a notice, a failure or a task, as in JetBrains Client. The lines still go to the log file.
Test: `StatusBarNoticeTest.aLogLineChangesNothingOnTheScreen`.

## Addendum (2026-12-29, 08:51 IST): issue 1156, Navigation Bar in the editor's menu

The editor's context menu has Navigation Bar as the first row of Go To ▸, as in JetBrains Client. There it is the client's
own action (`ShowNavBarAction`, platform/navbar/frontend); the backend doesn't send it, so Ideate adds the row
(`ClientSession.editorMenu`). It does what the shortcut of issue 746 does. On an upright phone it goes to the bar below the
editor.

Without a visible bar JetBrains Client shows a floating one. Ideate has none, so an editor in its own window, which has no
bar, doesn't get the row.

Looked at in the running app on a Mac, 900 and 411 dp wide: the list opens in both. Not checked: a phone, a tablet.
Tests: `NavigationBarKeysTest.theEditorsMenuOpensTheBar`, `theEditorsMenuOpensTheBarOnAPhone`,
`EditorSplitsSessionTest.onlyTheMainWindowsEditorMenuHasTheNavigationBar`.
