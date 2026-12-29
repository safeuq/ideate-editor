# Tool windows and the Project view's panes

Which tool windows the bar shows, and the Project tool window's view selector (Project, Packages, Project Files, …). Checked 2026-11-17 against a Mac backend (IntelliJ IDEA 263.7307.200, the `smoke` project) with the JetBrains Client 263.7307.200 jars decompiled.

## 1. The tool windows the backend has

`solution.toolWindowModel` (an extension of `Solution`, `ToolWindowModel_GeneratedKt`) has:

| Field | What |
|---|---|
| `availableToolWindows: RdMap<String, BeIdeaToolWindow>` | every tool window the backend registered, by id |
| `active: RdProperty<RdActiveToolWindow?>` | the active tool window (null on the Mac backend) |
| `activeClients` | which tool window each other client has open (Code With Me) |

Each `BeIdeaToolWindow` has `toolWindow: BeToolWindow` (title, icon, `position`, `sideTool`, content as BeControls), `available`, `isShowStripeButton`, `isVisibleOnLargeStripe`, header and gear actions. Example values from the Mac backend:

| id | title | icon | position | available |
|---|---|---|---|---|
| `Commit` | Commit | `expui/toolwindows/commit.svg` | LEFT | false (no version control) |
| `Structure` | Structure | `expui/toolwindows/structure.svg` | LEFT, `sideTool` | not sent |
| `Version Control` | Version Control | `expui/toolwindows/vcs.svg` | BOTTOM | true |
| `Problems View` | Problems | `expui/toolwindows/problems.svg` | BOTTOM | not sent |
| `Pull Requests` | Pull Requests | `org/jetbrains/plugins/github/expui/pullRequests.svg` (plugin) | LEFT | not sent |
| `Database` | Database | `icons/expui/dbms.svg` (plugin) | RIGHT | true |
| `Learn` | Learn | `expui/toolwindows/learn.svg` | LEFT | true, `isShowStripeButton` false |

Not in the map: Project, Run, Debug, Terminal, Services, Notifications. JetBrains Client registers those itself (frontend modules), so Ideate adds Project on its own.

`isShowStripeButton` is true for almost all of them (the backend runs headless with the old layout logic); `isVisibleOnLargeStripe` was never sent on the Mac backend.

Plugin icons come with their SVG: `ImageIconModel.imageSources.sources` lists `path` and `body` for `pullRequests.svg`, `pullRequests_dark.svg`, … Ideate keeps the `_dark` one (`IconJar.remember`), since the client's icons jar has only the platform's icons.

## 2. Where the order comes from

The backend doesn't send a layout. `ToolWindowInfoModel` (anchor, order, visible, weight) exists in the model, but only `RdToolWindowUtilsKt` converts it, and nothing sends it. JetBrains Client's `FrontendToolWindowHost.bindModel` registers each `availableToolWindows` entry with its own `ToolWindowManager` (anchor from `BeToolWindow.position`), and that manager places them by the new UI's default layout (`DefaultToolWindowLayoutBuilderImpl.addPlatformDefaultsV2`) and the user's changes, kept on the client side. `window.layouts.xml` is on the settings sync's block list (`FileBasedSettingsSyncBlacklistKt`), so it isn't copied either way.

The backend keeps its own layout in its workspace file (`config/workspace/<project id>.xml`, component `ToolWindowManager`, `layoutV2`). On the Mac backend it is exactly the V2 default:

```
left:   Project (order 0, visible), Commit (1), Structure (2, side_tool)
bottom: Version Control (0), Problems (1), Problems View (2), Terminal (3), Services (4)
right:  Notifications (0), AIAssistant (1), Database (2), Gradle (3), Maven (4)
```

Ideate does what JetBrains Client does with no saved changes (`toolWindowButtons` in `ToolWindows.kt`):

- a window gets a button when it is available (`available` not false) and is in that default layout, or `isVisibleOnLargeStripe` is true; buttons follow the layout's order;
- each window goes in one of six places from its side (`BeToolWindow.position`) and IntelliJ's split flag (`BeToolWindow.sideTool`): left top/bottom, bottom left/right, right top/bottom; Structure is split, so it sits under Project, as in IntelliJ (since 2026-11-18; before, Ideate kept it on the right). How each screen shape shows the places: [`mobile-layout.md`](mobile-layout.md);
- every other available window is under ⋯ ("More tool windows", `MoreSquareStripeButton`), by name.

### Stripe button tooltips (2026-11-23)

A mouse over a stripe button shows IntelliJ's `HelpTooltip` (`HelpTooltip.kt`, platform-api) with the window's name, as `SquareStripeButton.updateToolTipText` sets it up: no delay (`setInitialDelay(0)`, `setHideDelay(0)`), 5 dp from the button on the side facing the islands (`Alignment.RIGHT` on the left bar, `LEFT` on the right bar; above on the horizontal bar, `Alignment.TOP`). It hides when the mouse leaves or presses the button. Look: `HelpTooltip.smallTextBorderInsets` 8/12/9/12 dp, corner radius 4 (`ToolTip.borderCornerRadius`), background and border `feedback-bg` = gray-40 (`ToolTip.background`, `ToolTip.borderColor` in `ManyIslandsDark.theme.json`), text `text-default` in the 13 sp UI font. The code is `HelpTooltip` in `ui/component/HelpTooltip.kt`, ready for other buttons.

- **Shortcut:** IntelliJ adds the activate shortcut (`ActivateToolWindowAction`, e.g. `⌘1`) in `ToolTip.shortcutForeground`. `BackendToolWindow` carries no shortcuts, so the title is alone; `HelpTooltip` already takes a `shortcut` for when the backend sends keymap data.
- **Not done:** the shadow IntelliJ draws, tooltip descriptions and links, and a long press on touch (a tap shows nothing).

Mac backend result: left top Project, ⋯; left bottom Structure; bottom left Version Control, Problems; right top Database. Under ⋯: Bookmarks, Coverage, Database Changes, Database Output, Endpoints, Learn, Profiler, Pull Requests. Commit, AI Chat and Gradle are unavailable there.

Ideate doesn't keep the user's own layout (moving a window to another side); add it when Ideate can move windows.

## 3. The Project view's panes

`solution.projectViewModel` (`ProjectViewModel`) has `panes: RdList<RdProjectViewPaneBase>`, `currentPane: RdProperty<String>` and `activate`. Each pane has `id`, `name`, `weight`, `icon`, `popupActionGroup`. On the Mac backend:

| id | class | name | weight | sub ids |
|---|---|---|---|---|
| `ProjectPane` | `RdProjectViewAsyncPane` | Project | 0 | |
| `PackagesPane` | `RdProjectViewBePane` | Packages | 1 | |
| `Scope` | `RdProjectViewBePane` | Scopes | 4 | Project Files, Production, Tests, Markdown, Open Files, Scratches and Consoles |

A sub id is a string such as `Scope 'Project Files'; set:Project Files; class com.intellij.psi.search.scope.ProjectFilesScope`, with a `name` and `icon` (`RdPaneSubId`).

The selector lists the panes by weight, with a pane's sub ids in its place, as IntelliJ's new UI combo does: Project, Packages, Project Files, Production, Tests, Markdown, Open Files, Scratches and Consoles. Choosing one sets `currentPane` (and fires `setSubId` with the sub id first). The backend keeps a pane's expanded rows across reconnects.

`ProjectPane` is the tree Ideate already draws from `RdProjectViewItem`s. The other two send their tree as BeControls: `control` = BeDynamicControlContainer → BeContextActionBehavior → BeBehaviorControl → `BeTreeGrid`. Each row (`BeTreeGridLine`) is BeGrid [BeRichText]: the text in styled parts, e.g. `smoke` (bold) and ` /private/tmp/…/smoke` in a `NamedColor`. No icons are sent. A collapsed row's children are one placeholder row (a BeSpacer) until Ideate sets `isExpanded` true; then the backend sends the real children. `isSelected` selects a row; `BeTreeGrid.enter` opens the selected row's file. The backend opens the editor itself.

## 4. Editors the backend opens itself

Such an editor arrives like any other (`backendDeferredComposites`, then its document), but Ideate never asked for its path. `FileEditorCompositeModel.fileId` (an `RdFileIdNew`, e.g. backendId 938) gives it: `vfsModel.findFile` with `RdFindFileParams(id = fileId, path = null)` answers an `RdFileSnapshot` whose `properties.path` is the file's path. Until that answer the tab is named `document-938`. `vfsModel.startSyncing` with the id doesn't add the file to `vfsModel.files`.

## 5. Library files from the Project tree (2026-11-19)

A Project tree row under External Libraries carries the path of a file inside the JDK image or a jar,
e.g. `/Users/…/.sdkman/candidates/java/21.0.6-tem!/java.base/java/util/ArrayList.class`. `vfsModel.findFile`
with that path answers null (Ideate showed "Backend has no file …"): a path alone is looked up on disk.

Ideate now asks the Project pane to open such a row, as JetBrains Client's double-click does:
`RdProjectViewAsyncPane.navigate(RdProjectViewNavigation(ids = [nodeId], requestFocus = true,
openInRightSplit = false))`. The backend opens the editor itself (`GuestFileEditorManager` logs "Opening
remote editor for file=ArrayList.class … selectAsCurrent=true"), and Ideate follows it as in section 4.
Files on disk (no `!/` in the path) still open through `findFile` and `requestComposite`. Checked on the Mac
backend: `ArrayList.class` opened from External Libraries ▸ < 21 > ▸ java.base.

## 6. Header buttons (2026-11-19)

The backend sends no header buttons for Project or Structure. A probe of `BeIdeaToolWindow` on the Mac backend
saw Structure's `headerToolbar = []` and `headerToolbarWest = []`, and Project's were never set. JetBrains
Client draws these buttons itself, so Ideate does too (`headerActions` in `ClientScreen.kt`,
`HeaderAction`/`ToolWindowPanel` in `ToolWindows.kt`):

| Window | Button | Icon | What Ideate does |
|---|---|---|---|
| Project (Project view only) | Select Opened File | `expui/general/locate.svg` | `RdProjectViewAsyncPane.expandByPath(<selected editor's path>)`. The answer is the file's row id. Ideate opens the rows above it and selects it. JetBrains Client does the same for a file it has no `RdFileId` for (`ThinClientProjectViewPaneBinding.select`, else `expandById`). |
| Project | Expand Selected | `expui/general/expandAll.svg` | `expand` for the selected row and every folder under it. A row that arrives under one of them opens too. The backend can answer `expand` before it sends the rows (seen for `.idea` ▸ `codeStyles`), so the answer can't be used as the signal. |
| Project | Collapse All | `expui/general/collapseAll.svg` | Closes every row in Ideate. The backend keeps what it loaded. |
| Structure | Expand All / Collapse All | same icons | Done in Ideate only. Collapse All leaves the root open, so the file's top level stays in view. |
| both | Hide | `expui/general/hide.svg` | The same as tapping the window's stripe button while it shows. On a phone held upright, closing the last window on a side page goes back to the editor. |

Not drawn yet: Project's ⋮ Options menu (flatten packages, show members, and so on; the backend sends none of
these actions), and Structure's sorters, filters and Logical/Physical tabs. For those, see
[structure-protocol.md](structure-protocol.md), "Logical and Physical".

Checked on the Mac backend, 16:22–16:24 IST: Select Opened File opened `src ▸ demo` and selected `Main`.
Expand Selected on `smoke` opened `.idea ▸ codeStyles`, `src ▸ demo`, and so on. Both Collapse All buttons,
Expand All and Hide work.

## 7. "Projects and Files": the welcome project's pane (2026-11-19)

A backend started without a project opens IntelliJ's welcome project, `~/IdeaProjects/IdeaHome`, when a client
joins. JetBrains Client then shows "Projects and Files" in the Project window: Open, New ▾, Clone Repository, a
project search field and the recent projects.

What the backend sends (probe on the Mac backend, port 5994, 17:55–17:59 IST):

| Pane id | Name | Class | Weight |
|---|---|---|---|
| `NonModalWelcomeScreenProjectPane` | Projects and Files | `RdProjectViewBePane` | −10 |
| `ProjectPane` | Project | `RdProjectViewAsyncPane` | 0 |
| `PackagesPane` | Packages | `RdProjectViewBePane` | 1 |
| `Scope` | Scopes | `RdProjectViewBePane` | 4 |

- `currentPane` starts null. Ideate sets it to `ProjectPane` itself (`createProjectView`), so it never shows
  this pane by default. JetBrains Client shows it.
- The pane's `control` is a `BeneluxView`: a BeControl that only names an `LxPanel` the backend paints. It is
  the same kind of Lux panel Ideate already paints inside popups (`BackendPopups`, New ▸ File's "already
  exists" hint). So the buttons and the project list are drawn by the backend, not described as controls.
- Choosing the pane in Ideate today shows an empty panel, because `ProjectViewPanes` looks only for a
  `BeTreeGrid`.

Not looked at yet: where the editor area's New Markdown File, Open File and Open Terminal buttons come from.

### Built (2026-11-20)

Checked on the Mac test backend (port 5994, no project) with the desktop client, 00:17–00:31 IST.

- **The pane.** Ideate shows the backend's default pane when it arrives (`isDefaultPane`), and draws the
  `BeneluxView`'s `LxPanel` in the Project window (`LuxPaneView`). Its layout source is the frontend, so the
  panel takes the tool window's size; taps, the wheel and finger drags go to it as Lux events.
- **A choice in a list popup runs only after the client removes the popup.** New ▾ is a `WizardPopupContent`
  list. A tap fires the row's `signal`, as JetBrains Client's `DefaultLineStep.onChosen` does. The backend
  (`BeWizardPopupContentProvider.executeOrOpenChildPopup`) gets `FINAL_CHOICE`, keeps the action as the
  popup's final runnable and closes the popup: result `CLOSE`. It runs the action only when the popup's entry
  leaves `activePopups` (`BackendBeAbstractPopup`, `adviseRemoveItem`). JetBrains Client removes the entry on
  `CLOSE` (`ThinClientPopupsHost.showBePopup`). Ideate only hid it, so New ▸ Markdown File closed the list and
  created nothing. It now removes the entry too: Markdown File creates `Untitled.md` in the backend's
  `HomeFiles` folder and opens it.
- **Opening a recent project in This Window.** The backend asks "Open Project" (New Window, This Window), adds
  the chosen project to `solutionModel.solutions`, then fires `closeRequested` on the welcome project's
  `Solution`. JetBrains Client answers by removing that solution from the map itself
  (`ThinClientRdProjectViewSession.closeSolution`, log "Remove protocol solution"), then closes its project.
  Ideate ignored `closeRequested`, so it stayed on IdeaHome. It now removes any solution the backend closes,
  and shows the new project once the welcome project is gone; the toolbar takes the new name.

| Step | Before | After |
|---|---|---|
| New ▸ Markdown File | list closes, no file | `Untitled.md` opens |
| smoke in the recent list, This Window | IdeaHome stays; log "smoke added; showing null" | smoke's tree, its saved tab `Other.java`, toolbar "smoke" |

- **Where New ▾'s list goes (2026-11-20, 07:00 IST).** Its popup model's `context` is a
  `BePopupPositionDirectTransferContext`: `luxId = 3` (the welcome panel), `x = 17`, `y = 91`, `position =
  TOP`, the point just under the New button inside the panel. Ideate put every backend popup at the top of the
  window. It now places a popup with this context at the panel's window position (its `LxPanel.position`,
  which `ProjectViews.resizePanel` sets) plus the point, kept inside the window. Popups without it (New ▸
  File's name popup: active window, TOP) stay at the top.

- Parts of the panel not drawn after a reconnect (fixed 2026-11-20). When the pane's size changes,
  `LuxSurface` starts over on a new, empty bitmap (`remember(dialog.id, pixelSize)`), but the backend then
  sends only the parts that changed, so the buttons and the search field stayed blank while the recent
  projects (repainted for other reasons) showed. Now the pane asks for a whole frame
  (`LxPanel.requestRepaint`) as soon as the new bitmap exists, as JetBrains Client's `forceHostToRepaint`
  does. Asking earlier, on every `size` change, painted into the old bitmap and left the panel fully
  blank. Checked on the Mac: two reconnects to a running backend, whole panel drawn both times.

Still open:
- The panel not drawn after a dialog closed (seen once, 2026-11-19) has not been seen again; not retested
  with the fix above.
- The editor area's buttons when nothing is open (New Markdown File, Open File, Open Terminal): JetBrains
  Client draws them (`WelcomeScreenEmptyStateProvider`) and calls `WelcomeScreenFeatureApi.onClick` over
  Fleet RPC; Ideate shows its own hint instead.

## 8. Backend tool windows: Gradle's tree and action toolbar (2026-11-20)

Checked against the Mac test backend (port 5991) on a small Gradle project (`settings.gradle.kts` with an
`app` module and a `hello` task, Gradle 9.6.0 from the local cache), with probes in the desktop client and
the JetBrains Client 263.7307.200 jars decompiled (`intellij.platform.frontend.split.jar`
`com.jetbrains.thinclient.toolWindow.*`, `intellij.rd.ui.jar` `IdeToolbarViewControl`,
`BackendIdeActionViewControlKt`, `intellij.rd.client.jar` `BeContextIdTimestampModelProvider`).

**The client says when a window shows.** `FrontendToolWindowHost` sets `BeToolWindow.state` to
`ActiveAndFocused`, `Active` or `Hidden` as the window opens and closes (a window never shown isn't told
it is hidden). The backend builds the content only after that: IntelliJ's
`AbstractExternalSystemToolWindowFactory.createToolWindowContent` runs then.

**The content is a list of tabs.** `BeToolWindow.content` is a `BeTabbedControl` (`tabs`, `selectedIndex`).
Gradle first adds a tab with only the label "Initializing Gradle projects data…", then removes it and adds
the view once its projects are loaded (`removeAllContents` + `addContent`). A client that connects later gets
only the second. The view's tab:

```
BeStyleControl (dataId 73)
  BeGrid
    BeIdeToolbar (dataId 72; place "Gradle View Toolbar", target "73",
                  group = GroupModel("ExternalSystemView.ActionsToolbar"))
    BeGrid
      BeDynamicControlContainer (71) → BeContextActionBehavior (70) → BeBehaviorControl → BeTreeGrid
```

`BeIdeToolbar` is IntelliJ's `createActionToolbar(place, group, horizontal)` from
`ExternalProjectsViewImpl.initTree`; `target` is the component whose data the actions read
(`setTargetComponent(this)`), the whole Gradle panel. Rows: `BeTreeGridLine` cells are a `BeGrid` with a
`BeRichText` that carries the icon itself (`BeRichText.icon`), e.g. `icons/expui/gradle.svg` on
"gradle-smoke", `expui/build/taskGroup.svg` on "Tasks", `icons/newui/task.svg` on "assemble". The task icon
comes without its SVG: it is in the client's own `intellij.platform.externalSystem.impl.jar`, not the
icons jar. `BeIdeaToolWindow.headerToolbar` was empty for Gradle; `additionalGearActions` had 4 items.

**The toolbar is an ordinary action group.** The client turns `BeIdeToolbar.group` into its proxy AnAction
(`ActionsKt.fromModel`) and runs the usual async update, so Ideate asks as it does for menus:

```
asyncActionsModel.expandGroup(AsyncActionUpdateRequest(
  actionId          = "ExternalSystemView.ActionsToolbar",
  timestampSetModel = ActionTimestampSetModel([
                        ProjectTimestampModel(projectId),
                        BeToolWindowIdTimestampModel("Gradle"),   // BeToolWindowIdTimestampModelProvider
                        BeContextIdTimestampModel(73, null)]),    // the target's dataId
  place             = "Gradle View Toolbar", …))
```

`BeContextIdTimestampModelProvider` sends the `dataId` of the nearest BeControl above the context
component (`ConverterStorage.getComponentId`); for a toolbar that is its target. The backend knows the
tree's selection itself (`BeTreeGridLine.isSelected`). Answer on the Mac backend: Sync All Gradle Projects,
Select Project Data To Import, Download Sources | Link Gradle Project, Unlink Gradle Project (disabled) |
Execute Gradle Task, Toggle Offline Mode | Analyze Dependencies…, Show Diagram… | Expand All, Collapse All |
Build Tool Settings (a popup group: Auto-Sync Settings…, External Settings…). Composite Build
Configuration was invisible (flags `0x880`). Expand All ran and the backend expanded the tree, which
Ideate follows.

**Ideate** (`session/BackendToolWindowViews.kt`, `BeTreeRows.kt`, `ui/ToolWindows.kt`
`ToolWindowToolbar`): any backend tool window on screen gets `state` Active; the selected tab's toolbar
and tree are drawn like IntelliJ's (`ToolBar.horizontalToolbarInsets` 5/7, 22 dp buttons, 7 dp
separators; a group with an icon opens its items below it). The toolbar is asked for again when a row is
selected and 0.5 s after one of its actions ran. The tree code is shared with Packages and Scopes.

Not done: the 4 gear actions (`additionalGearActions`); a toggle's pressed look (Toggle Offline Mode comes
with flags `0x88b`, the others `0x883`; which bit means "selected" isn't checked); the output of a task a
double tap runs goes to the Run tool window, which Ideate doesn't draw yet.

## 9. Run and Build: tabs and the backend-painted panel (2026-11-21)

Checked on the Mac test backend (port 5991) on `smoke` (a plain Java module with `Main`, `Slow` and `Forever`
run configurations) and `gradle-smoke`. The wire facts are in `terminal-and-consoles-spec.md` 7.2 and 8.2
(with their 2026-11-21 phase 2 addenda); this is what Ideate does with them.

- **Window and button.** Run, Debug and Build have bottom stripe buttons after Services (`DEFAULT_LAYOUT` in
  `ui/ToolWindows.kt`), shown while the backend lists the window as available. When a run starts the backend
  registers Run already `ActiveAndFocused`; `BackendToolWindowViews` turns that (and any later non-Hidden
  state Ideate did not set) into `ToolWindowsState.showRequest`, and `ClientScreen` presses the window's button.
  Build sends no state, so it opens with its button.
- **Tabs.** `BackendToolWindowView` has `tabs` (each `BeTab.tabName`), `selectedTab`, `closeable` and `panel`.
  They are chips in the header after the title, like Terminal's (`HeaderTab` in `ui/HeaderTabs.kt`, shared by
  both), for the windows in `RUN_WINDOWS`. A tap sets `BeTabbedControl.selectedIndex`; the backend then
  builds (or rebuilds) that tab's content. The × shows on the selected tab and under the pointer when
  `isCloseable`, and removes the tab from `BeTabbedControl.tabs`; see the spec for the Cancel limit.
- **The panel.** The selected tab's `BeneluxView` becomes a `LuxPanelHost` (`session/LuxPanelHost.kt`, the code
  that was in `ProjectViewPanes`, one per shown panel) and `LuxPaneView` draws it filling the content area
  below the header. `LuxPaneView` takes `onResize`, `onRepaint` and `send` instead of the session's functions,
  so the Project view's "Projects and Files" pane and the tool windows use the same view.
- **Client-drawn controls.** `LuxPanelHost` follows `panel.localComponents`: a console
  (`BeConsoleViewImpl`, looked through `BeContextActionBehavior` and `BeGrid`) becomes a `PanelConsole` that
  `LuxPaneView` draws with `ConsoleEditor` at the entry's `bounds` (backend pixels = dp, from the panel's top
  left); the Build tree (`BeSplitComponentControl "BuildTree"`) is an empty `PanelBuildTree` until phase 3;
  the port bar draws nothing; anything else is logged once.
- **Icons.** `LuxDialogs.bind` stores the pixels of every Lux component's frames, so a toolbar's icons that
  were first sent in a frame Ideate doesn't draw (the backend's main window) are not "unknown cached images".

Tests: `compose/src/jvmTest/.../session/BackendTabsTest.kt` (the tab name mapping) and
`desktop/src/test/.../RunTabsLiveTest.kt` (live, skipped without `DRIVER_LINK`): `runTabs`, `closeRunningTab`,
`terminateRunningTab` on `smoke`, `buildTab` on `gradle-smoke`.

## Addendum (2026-11-23): Lux tool windows no longer go blank during a swipe

**Cause.** `LuxPaneView` measured its pane with `boundsInWindow()`, which is cut at the window's edge. While a page slid out (phone upright, `SwipePager`), the visible width shrank every frame, e.g. 393 → 371 → 340 dp, and each width went to the backend as the panel's size (`LuxPanelHost.resize` → `panel.size`). Each new size gave `LuxSurface` a new, empty bitmap until the backend had laid the panel out and painted it again, so the Database window (a Lux panel) went blank for the whole slide (screen recording on the Pixel 3a emulator: blank from the 8th frame of the swipe).

**Fix.** The pane is measured whole: `positionInWindow()` plus `coordinates.size`, so a slide only moves the panel (`position`), and its size stays. When the size really changes (the page's rounded corners come back while it moves), `LuxSurface` copies the old pixels into the new bitmap, so the old picture stays until the backend's paint arrives. Checked with the same recording: the Database window stays drawn in every frame of the slide.

## Addendum (2026-11-24, 12:45 IST): `SwipePager` is now `SlidePager`

`SwipePager` (private, in `ui/ClientScreen.kt`) no longer exists. The island pages of a phone held
upright are slid by the generic `SlidePager` in `ui/SlidePager.kt`, which also slides the open
projects on a phone. The behaviour described above is unchanged; its parameters and how each of
the two uses fills them are in `docs/plans/project-tabs.md`, the addendum of 2026-11-24, 12:40 IST.

## Addendum (2026-11-25, 23:35 IST): the Problems window's File tab

The Problems tool window (backend id `Problems View`) now has content: the File tab, drawn by
Ideate from the selected editor's highlighters, as JetBrains Client does (`HighlightingPanel`; the
registry key `problems.view.split.enabled` is `true` by default on client and backend). Code:
`ui/ProblemsToolWindow.kt`, rows from `ProblemsView.highlightingProblems`
(`session/ProblemsView.kt`), drawn with `ProjectTreeView`.

Checked live on a scratch backend (port 5997) with a Java file holding one unresolved type, one
unused variable and one `System.out.println`:

| Row | Example | IntelliJ source |
|---|---|---|
| File | `Main.java  <folder>  3 problems`, file icon from the editor tab | `FileNode.update` |
| Problem | severity icon, `Cannot resolve symbol 'Strin'`, grey ` :6` | `ProblemNode.update` |

- The backend sent `info` for all three: ERROR (400), WARNING (300) and a third below WARNING
  (`'System.out.println()' call can be replaced with a logpoint`), each with its own icon from
  `DefaultRegistryModel.severities`. They list in that order.
- A single click selects only; a double click or Enter moves the caret to the problem's start
  (seen: `Variable 'unused' is never used` → caret 5:18). IntelliJ does the same:
  `ProblemsViewState.autoscrollToSource` is `false` by default.
- The stripe button keeps one icon. IntelliJ has `ToolWindowProblemsEmpty` for "no problems", but
  the new UI maps both to `expui/toolwindows/problems.svg` (`PlatformIconMappings.json`), so there
  is nothing to switch.

Differences from IntelliJ, still open:
- the file row shows the folder as the backend names it; IntelliJ writes the home folder as `~`
  (Ideate does not know the backend's home folder);
- no "Project Errors" tab, toolbar, context menu or quick fixes yet, and no "Analyzing…" text
  (`docs/plans/problems-view.md`, phases 3 and 4);
- text of two problems at one position is ordered without case, not by IntelliJ's natural compare.

## Addendum (2026-11-25, 23:40 IST): the welcome project's editor buttons

When the welcome project (IntelliJ IDEA Home) is shown and no file is open, the editor area now
shows JetBrains Client's three buttons instead of "Double-tap a file in the Project tool window to
open it". The plan, with the decompiled classes, is `docs/plans/welcome-editor-buttons.md`.

| Button | Feature key | Who runs it | Checked live (scratch backend, 263.7307.200) |
|---|---|---|---|
| New Markdown File | `New.Markdown.File` | backend, `WelcomeScreenFeatureApi.onClick` over Fleet RPC | opens `Untitled.md` in an editor tab |
| Open File | `Open.File` | backend, same call | the backend's "Open File or Project" dialog (424 × 454) |
| Open Terminal | `terminal.toolwindow` | Ideate, as JetBrains Client's `IdeaTerminalFeatureFrontend` | shows the Terminal tool window with a new shell |

- Code: `ui/WelcomeFeatureGrid.kt` (`FeatureButtonModel`, `IDEA_FEATURE_BUTTONS`, `FeatureGrid`,
  `DisclosureButton`), `ClientSession.welcomeFeatureClick` and `showToolWindow`,
  `ProjectState.welcomeProject`.
- Sizes match JetBrains Client's screenshot: buttons 48 tall, 16 apart, corner radius 8, icon 14
  from the left, 12 between icon and text, fill `#12FFFFFF` over the editor (`#28292B` on
  `#191A1D`).
- Pending row 33's "panel not drawn after a dialog closed": after Cancel in the Open File dialog,
  the welcome panel, the editor area and the Terminal were all drawn again. Not reproduced.
- Not done: the row under the buttons (Plugins, Theme ▾, Keymap ▾,
  `createAdditionalComponents`).

## Addendum (2026-11-26, 00:30 IST): the Problems window's Project Errors tab

The Problems window has its second tab, "Project Errors" (`ProblemsTab` in
`ui/ProblemsToolWindow.kt`; the header shows both tabs as chips). Its rows come from Fleet RPC, as in
JetBrains Client (`FrontendProblemsViewProjectErrorsRoot`): `ProjectErrors` in
`session/ProblemsView.kt` subscribes once per project and keeps `SessionState.projectErrors`.

The call, read from the decompiled `intellij.platform.problemView.shared.jar` and
`intellij.platform.problemView.backend.jar` (build 263.7307.200):

| Part | Value |
|---|---|
| Service | `com.intellij.platform.problemsView.shared.ProblemsViewApi` |
| Method | `getProjectErrorsFlow`, argument `projectId` = `{"id": "<kernel project id>"}` |
| Result | a stream; each element is a list of `ProblemEventDto` |
| Event `type` | `com.intellij.analysis.problemsView.toolWindow.splitApi.ProblemEventDto.Appeared` and `.Updated` with `problemDto`; `.Disappeared` with `problemId` |
| `problemDto` `type` | `….splitApi.FileProblemDto` (`id`, `text`, `description`, `icon`, `filePath`, `fileId`, `line`, `column`) or `….splitApi.GenericProblemDto` (`id`, `text`, `description`, `icon`) |

On the backend, `BackendProblemsViewApi.getProjectErrorsFlow` returns the events of
`ProjectErrorsCollector` (`intellij.platform.problemView.collector.jar`), in batches, with the
problems so far replayed first (`FlowWithHistory`); an unknown project id gets an empty stream.

What was checked live, and what was not:

- Checked: the call returns a stream id (`getProjectErrorsFlow -> "usmrljlard1fk2qqhuft"`), the tab
  shows, and with no rows it says "No errors found by the IDE" (`problems.view.project.empty`).
- Not checked: rows from a real backend. The scratch backend sent no event at all, even with a
  syntax error typed into the open Java file (`int x = ;`), so the collector had nothing to send.
  What makes the backend's collector hold a problem (a build, or its file-level problem tracking)
  is still to find. Until then the row code rests on `ProjectErrorsTest`, which feeds it events in
  the shape above.

Rows as built: problems without a file first; then a row per file (name, grey folder, grey
"N problems") with its problems by line and column, each with the backend's icon, the text and a
grey ` :<line + 1>`. A double click opens the file; it does not yet move the caret to the line.

## Addendum (2026-11-25, 23:55 IST): Project Errors rows seen live; what fills them; the tinted icon

The addendum above carries the wrong date: it was written on 2026-11-25, about 23:10 IST.

**What fills the backend's list.** A build. `BuildViewProblemsListenerRegistrar`
(`intellij.platform.problemView.backend`) hooks `BuildViewProblemsService` to every build's
progress, and that service calls `ProblemsCollector.problemAppeared` for each `FileMessageEvent` of
kind `ERROR`. When the next build of the same working folder starts, it removes the earlier build's
problems. Typing an error into a file adds nothing, which is why the earlier check saw no rows.

**Checked live** (scratch backend, a Java module whose `Main.java` uses the unknown type `Strin`,
More Actions → Run 'Main.java', so the backend built and the build failed):

| Where | What showed |
|---|---|
| App log | `Project errors: 1` about 10 seconds after the click |
| Build tool window | `Main.java src/demo 1 error` → `cannot find symbol class Strin :6` |
| Problems → Project Errors | `Main.java <folder> 1 problem` → `cannot find symbol class Strin :6` |
| After an app restart | the same row again, replayed by the backend's history |

**The icon is a tinted one.** `Problem.getIcon()` defaults to `HighlightDisplayLevel.ERROR.icon`: a
white shape (`expui/general/inspections/inspectionsError.svg`, `fill="white"`) that IntelliJ paints
through `ColorizeProxyIcon` in the error stripe's colour. On the wire the `IconId` blob is rd's
polymorphic `IconModel`, here a `ColorizedIconModel`:

| Bytes | Meaning | Recorded value |
|---|---|---|
| 0–7 | `ColorizedIconModel`'s RdId, -702882555496617616 | `70 29 ce 30 0a dc 3e f6` |
| 8–11 | body length | 187 |
| 12–19 | the colour's RdId | `bc 03 85 54 27 0b 02 00` |
| 20–23 | the colour's body length | 16 |
| 24–39 | red, green, blue, alpha as four ints | 214, 77, 91, 255 (`#D64D5B`) |
| 40– | `base`: an `ImageIconModel` (id, length, path, plugin id, size) | the white SVG's path |

Ideate read only the path, so the row's icon was white. Now `iconPath` (`session/Completion.kt`)
returns `colorize/D64D5B/expui/general/inspections/inspectionsError.svg` for such a blob
(`colorizeColor`), and `IconJar.svg` answers a `colorize/RRGGBB/<path>` path with `<path>`'s SVG
with every painted `fill` and `stroke` set to that colour. This also holds for the other users of
`iconPath` (completion, Search Everywhere, the backend's list popups).

Limits: only an outermost `ColorizedIconModel` with a 16 byte colour is read; alpha is ignored. The
icons that arrive as rd `IconModel` objects (`ClientSession.iconPaths`) still drop a
`ColorizedIconModel`'s tint.

Still open in this tab: a double click opens the file but does not move the caret to the line.

## Addendum (2026-11-26, 00:00 IST): a Project Errors row opens its file at the problem

A double click on a problem row now puts the caret on the problem, as IntelliJ's
`OpenFileDescriptor(project, file, line, column)` does; on a file row it only opens the file.

| Piece | Where | What it does |
|---|---|---|
| `ClientSession.open(path, line, column)` | `session/ClientSession.kt` | records the position in `caretsToRestore[path]` and drops any saved scroll, then shows or opens the file; the caret moves in `restoreCaret` once the editor has its document, and the view centres that line (`caretToShow`) |
| `ProblemsView.offsetAt(text, line, column)` | `session/ProblemsView.kt` | line and column (both from 0) to an offset; past the end of a line or of the text it stops at that end |
| `ProjectErrorsPanel` `onOpen` | `ui/ProblemsToolWindow.kt` | a problem row calls `open(path, problem.line, problem.column)` |

Checked live with the build error `cannot find symbol class Strin` (line 5, column 4 from 0, shown
as 6:5):

| Before the double click | After |
|---|---|
| `Main.java` open, caret at 1:14 | caret at 6:5 |
| `Main.java`'s tab closed (its caret was at 1:14) | the tab opens again, caret at 6:5 |

Limit: a column counts characters, so in a tab-indented file the caret can land left of where
IntelliJ puts it (IntelliJ's column counts a tab as its width).

Side finding, not fixed here: with the app started on `problems-demo.iml` and then switched to the
`Main.java` tab, the run widget's More Actions popup said "Nothing here" and Run stayed grey, even
after closing the `.iml` tab. Started on `Main.java` directly, the popup listed Run 'Main.java'.
The cause was not looked into.

### Addendum 2026-11-29: run widget after switching from the `.iml` to `Main.java`

Cause of the side finding above: the selection sent when a file opens can reach the backend before
the backend made the editor, and is then refused. Ideate sends the selection again once the editor
exists, but did not ask the run widget again. IntelliJ's `ExecutorAction` reads
`FileEditorManager.getSelectedFiles()`, so the widget kept its old answer, "Cannot run the current
file: the editor is not in focus".

Fix: `ClientSession` asks the run widget again (`runToolbar?.refresh()`) right after it sends the
selection again. Checked headlessly on a fresh project (`demo.iml` + `src/Main.java`, no run
configurations) against the IntelliJ 2026.3 backend: before the fix, Run stayed grey 8 s after
opening `Main.java`; after it, Run 'Main.java' within 1 s, and on `demo.iml` "The file in the
editor is not runnable".

## Addendum (2026-11-30): Welcome footer: Theme ▾ (row 51, phase A)

The welcome project's empty editor area is now IntelliJ's `WelcomeScreenRightTabImpl`
(`ui/WelcomeScreenRightTabImpl.kt`, renamed from `WelcomeFeatureGrid.kt`): the feature grid, and
under it a footer with Theme ▾. Plan: `docs/plans/welcome-theme-keymap.md`.

| Piece | IntelliJ | Ideate |
|---|---|---|
| Tab layout | `topY = max(0, (height - footerHeight - 16 - contentHeight) / 2)`; `bottomY = max(height - footerHeight - 16, contentBottom + 16)`; both centred | `WelcomeScreenRightTab`, a `Layout` with the same two formulas |
| Footer | `createFooter()`: one `ActionToolbar` row, `NOWRAP_STRATEGY` | `Footer`: a `Row` |
| Models | Plugins, Theme, Keymap | Theme only; Plugins left out (no client plugins), Keymap in phase C |
| Combo | `ComboBoxInfoPanelAction` (`ExpandableComboAction`, `ToolbarComboButton`), `emptyRight(16)` after all but the last | `ComboBoxInfoPanelAction` on `ToolbarDropdown`: margins 5, 10, 5, 6, icon 16, gap 6, `Theme: ` + name, gap 2, chevron 16; filled while hovered or while its popup is open |
| Icon | `ThemeModel.getIcon()`: `meetNewUi/lightTheme.svg` when bright, else `darkTheme.svg` | `ThemeModel.getIcon()` |
| Popup | `BaseListPopupStep`, speed search, current item selected, `showUnderneathOf` | a client `PopupList` (`listPopup`, `searchEnabled`) through `PopupListView` (`ClientListPopupView`), placed by `DropDownPosition` |
| Choice | `setByIndex` → `QuickChangeLookAndFeel.switchLafAndUpdateUI` | the same, saving `laf.xml` through `LafManager` |

Measured live on JetBrains Client 263.7307.200: the hovered Keymap box is about 29 pt high and 193 pt
wide for "Keymap: macOS copy"; the Theme popup in Islands Dark has rows 22 pt high, is 175 pt wide,
and its first row is 8 pt below its top.

`LafManager` (`ui/theme/UiTheme.kt`) now keeps `LafManagerImpl`'s state in `laf.xml` (desktop
`~/.ideate/laf.xml`, Android preferences `ideate`/`laf.xml`). Without that file Ideate starts in
Islands Dark with Sync with OS off, as IntelliJ does; before, Ideate always followed the OS.

## Addendum (2026-11-30): the layout without Islands (row 51, phase B)

Theme ▾ now lists all 8 themes JetBrains Client lists. Only Islands Dark, Islands Light and Islands
Darcula set `"Islands": 1` in their theme JSON. `UiTheme.isIslands` reads that key from the bundled
file, as `IslandsUICustomization.isManyIslandEnabled` does. The other five (High Contrast, Dark,
Light, Light with Light Header, Darcula) draw IntelliJ's layout without islands:

| Piece | Islands | Without Islands (IntelliJ class) | Ideate |
|---|---|---|---|
| Gap between panels | `Islands.islandGap` (6, compact 4) | `OnePixelDivider`, 1 px | `SplitPane` gap 1 dp in `Islands.panelLineColor` (`Borders.color`) |
| Panel corners | `Islands.islandRadius` (10, compact 8) | square | `islandRadius` 0 |
| Beside the stripes, under the toolbar | gap | `customLineRight`/`customLineLeft`/`customLineTop`, measured in `Borders.color` | `PanelLine` in `ClientScreen.kt` |
| Tool window header tabs | `IslandsTabPainter` pill | `JBDefaultTabPainter` + `ToolWindowTabTheme`: hover fill, underline 3 (High Contrast 5), arc 4 | `HeaderTab` underline |
| Editor tabs | pill | `JBEditorTabPainter` + `EditorTabTheme`: strip in `EditorTabs.background`, selected tab filled and underlined 4 (Darcula 3), arc 4 (Darcula 0) | `EditorTabs` in `ClientScreen.kt` |

Colours a non-Islands theme leaves out (for example Darcula's `Borders.color`) take IntelliJ's
`JBColor.namedColor(key, default)` value through `Islands.color`'s table of defaults; the Islands
themes set every one of those keys, so they look the same as before.

The underline heights and arcs are numbers from the theme JSON files, which the colour tables don't
hold, so `Islands.kt` writes them per theme. Two values differ from the plan, which was written
before the theme JSON was read:
- `expUI_dark` and `expUI_light` set `EditorTabs.underlineArc` 4, not 0.
- High Contrast's editor-tab underline is 4, taken from its parent Islands Dark; its 5 is for
  `DefaultTabs` and the tool window header tabs.

## Addendum 2026-11-30: a tab's Lux panel replaced in place (row 62)

The backend can replace a tab's Lux panel without any change in the layout. When the Git window opens, the Log tab first gets Lux panel 1 and then, about 0.2 s later, Lux panel 2 in the same `BeGrid`. Ideate's layout does not change, so the UI does not call `resizePanel` again, and the new panel never got its size: the Log stayed empty until the user switched tabs. `BackendToolWindowViews.Shown.area` now keeps the last `resizePanel` area (an `LxRect(x, y, width, height)` of the tab's content in dp) and gives it to each new panel host. Live check: the Log is drawn the first time the Git window opens.

## Addendum (2026-11-30, 20:45 IST): the backend saves tool window sizes measured in its own frame

Found while looking at a user report (IntelliJ opens a project with a tool window at its smallest width after the project was open in Ideate; pending row 72).

- A backend started from an IntelliJ install on macOS uses IntelliJ's own settings folder (`~/Library/Application Support/JetBrains/IntelliJIdea2026.3`); only its caches are per project (`~/Library/Caches/JetBrains/RemoteDev-IU/<project path>`). Backend and IntelliJ therefore share the layout file `workspace/<project workspace id>.xml` (component `ToolWindowManager`, section 2 above).
- `BackendServerToolWindowManager` (in `intellij.platform.backend.split.jar`) extends `ToolWindowManagerImpl`. When a client sets `BeToolWindow.state`, it calls the inherited `showToolWindow`, `hideToolWindow` and `activateToolWindow` on the backend's own tool window, which lives in a frame that is never on screen.
- `ToolWindowManagerDecorators.movedOrResized` then stores the window's share of that frame: `weight = ToolWindowManagerImpl.getAdjustedRatio(partSize, totalSize, 1)` = `(partSize + 0.5) / totalSize`. The frame's tool window area is 1004 wide.

| Where | Saved value | Meaning |
|---|---|---|
| test backend, Project | `weight="0.17978087"` | 180.5 / 1004: 180 px wide |
| the user's xtool layout file, Commit | `weight="4.98008E-4"` | 0.5 / 1004: 0 px wide, so IntelliJ shows Commit at its smallest width |

Not known: why Commit is 0 px wide in the backend's frame, and what makes the backend save. In a live check (own backend, own settings folder, project `vcs-demo`) neither Ideate nor JetBrains Client made the backend write a layout file: not after 9 minutes, not on `kill`, not when the client closed.

The client sends no sizes: `BeToolWindow` has `state`, `position`, `sideTool` and no weight, so Ideate cannot correct the value over the protocol.

## Addendum (2026-11-30, 20:50 IST): `remote-dev-server.sh stop` saves the layout; JetBrains Client sizes the backend's frame

Second live check for pending row 72 (own backend with its own settings folder, project `vcs-demo`, the same steps in both clients: open Commit and Git, back to Project, close Git).

- What saves: `remote-dev-server.sh stop <project>`, the command Ideate's This device page runs (`ShellHost.stop`). A plain `kill`, a client closing and 9 minutes of waiting saved nothing.
- `ShellHost.launch` runs `remote-dev-server.sh run <project>` with no settings folder of its own, so a backend started from This device writes into IntelliJ's own layout file.

| Client | Project | Commit | Version Control | Total the weights are a share of |
|---|---|---|---|---|
| Ideate (window 1200 wide) | 0.250498 | 0.250498 | 0.33035713 | 1004, the backend frame's default |
| JetBrains Client (window 1400 wide) | 0.17964286 | 0.25035715 | 0.3305 | 1400, the client's window (350.5 / 1400) |

JetBrains Client therefore makes the backend's frame as wide as its own window, and the sizes the backend saves are the ones the user saw. Ideate does not, so the backend lays its tool windows out in a frame the user never sees. How JetBrains Client sends its window size is not found yet. The 0 px Commit width from the user's file did not come back in this short run.

## Addendum (2026-11-30, 21:05 IST): how JetBrains Client sends its window size; a correction

`docs/plans/tool-window-layout.md` now holds all of this research. In short: the client sets `solution.ideFrameSynchronizerModel.frameSize` (`LxSize`) and `frameLocation` (`LxPoint`) from `FrontendIdeFrameSynchronizer`, and the backend's `UnattendedHostFrameSyncProtocolListener` calls `IdeFrameImpl.setSize` and `setLocation` for a `ClientType.CONTROLLER` session.

Correction to the addendum of 20:50 IST above: "the sizes the backend saves are the ones the user saw" is wrong. The backend only gets the frame's size; Commit's saved 350.5 / 1400 is IntelliJ's default 0.25 of that frame, not the width shown in the client.

## Addendum (2026-12-25, 00:16 IST): Documentation

Documentation (`documentation.v2`, `expui/toolwindows/documentation.svg`) is one more window the frontend registers itself, at the right in the lower group. Ideate adds it with `withDocumentation` while the window has a page, and it goes away with its tab. See [`plans/quick-documentation.md`](plans/quick-documentation.md).

## Addendum (2026-12-25, 05:53 IST): Project's ⋮ menu, and Always Select Opened File (issue 829)

Correction to section 6: "the backend sends none of these actions" is true for the header, but JetBrains
Client's ⋮ menu of Project does have them. Measured in JetBrains Client 263.7307.200 (group
`ProjectView.ToolWindow.SecondaryActions`):

| Row | Its rows | In Ideate |
|---|---|---|
| Behavior | Enable Preview Tab, Open Files with Single Click, Open Directories with Single Click, Always Select Opened File | only Always Select Opened File |
| Appearance | Show: Members, Excluded Files ✓, Visibility Icons, Scratches and Consoles ✓, File Details; Flatten Modules, Flatten Packages, Abbreviate Qualified Names (greyed), Compact Middle Packages ✓; File Nesting…; Customize Tree Views… | no |
| Sort By | Name ✓, Type, Modification Time (Newest First), Modification Time (Oldest First); Folders Always on Top ✓ | no |
| Edit Scopes… | | no |
| Speed Search | | no |
| Group Tabs, View Mode, Move to, Resize, Remove from Sidebar | | yes |
| Help | | no, on purpose |

**Always Select Opened File** is the client's work (`ProjectViewImpl.MyAutoScrollFromSourceHandler`): 100 ms
after another editor is chosen, or an editor gets the focus, the client asks the backend to open the tree
down to the file and selects its row, without taking the focus. It does nothing while the tree has the
focus. Switching it on selects the open file at once, and the header's Select Opened File button goes away
while it is on. Ideate does the same with its own `expandByPath` request.

| Seen in JetBrains Client | Result |
|---|---|
| Switched on with `Alphabet.java` open | `src ▸ store` opens, `Alphabet` is selected |
| `Main.java` opened next | `Main` is selected |
| Header with the option on | New File or Directory…, Expand Selected, Collapse All, Options, Hide |

**Where it is kept:** in the backend's IntelliJ. `ProjectViewState` is a synced setting
(`ProjectViewPaneRemoteSettingsProvider`, `InitialFromBackend`):

| Step | On the wire (`SettingsModel`) |
|---|---|
| The client has the project | `projectIsReady[project] = true` |
| The backend answers with every option | `settingsChanges`: key `ProjectViewState.autoscrollFromSource`, component `ProjectViewState`, value `true` as a CBOR text (`64 74 72 75 65`), or no value for IntelliJ's default (off) |
| The user switches it | the client fires `settingsChanges` with the same key: `true`, or no value for off |

The backend doesn't answer a change. It writes the option to the project's `.idea/workspace.xml` when it
saves: with Ideate, on was there after the backend's own exit and came back at the next start; off removed
the line. Ideate keeps no copy (`SyncedSettings`), so without a project the option is off. JetBrains Client
also writes a copy among its own settings, but the backend's value wins at the next connect.

Help is left out on purpose: it opens JetBrains' web help for Project.

## Addendum (2026-12-25, 07:26 IST): the rest of Project's ⋮ menu, and + (issues 829 and 838)

What the table above lists as missing is there now, but for these:

| Missing | Issue |
|---|---|
| Behavior > Enable Preview Tab | 835 |
| Appearance > Customize Tree Views… (an action of the frontend, `CustomizeTreesAction`, so the backend doesn't send it) | 841 |
| Edit Scopes… | 826 |
| Speed Search | 837 |
| The field "Search file type" and the line about the preview in the list of + | 843 |
| Help | left out on purpose |

| Rows | Where they come from |
|---|---|
| Behavior | the client: options of `ProjectViewState`, sent through `SettingsModel` |
| Appearance, Sort By | the backend's groups, with its checks and greyed rows; a click runs the backend's action |
| + (New File or Directory…) | the backend's action `NewElement`; its list opens under the button |

**The backend forgets a choice of Appearance or Sort By when a Behavior row changes.** Its action changes
`ProjectViewState` in memory only, until the next save. At every option that arrives through
`settingsChanges` it reads the whole component again from its store, which doesn't have that change yet:

| Step | Folders Always on Top in the backend |
|---|---|
| Start | on |
| Sort By > Folders Always on Top | off, in memory |
| Behavior > Open Directories with Single Click | on again; the tree stays as it was |

So Ideate, once the backend has answered such an action, reads the row's new check and sends it as an option
too, for example `ProjectViewState.foldersAlwaysOnTop` = `false` or `ProjectViewState.sortKey` =
`"BY_TYPE"` (`projectViewOption`). Then it is in the store. Tried with Type and with Folders Always on Top.
The rules of File Nesting… have a dialog of their own and are not sent this way.

**A row that moves gets a new id.** After a change of the sort order the backend removes the row and adds it
again with another id. The client keeps path and name of a removed row that was open or selected, and the new
row takes over both; otherwise `src` closed at each change.

## Addendum (2026-12-25, 07:35 IST): typing in a tree finds rows (issue 837)

IntelliJ's `TreeSpeedSearch` with `SpeedSearchBase`, in Ideate `TreeSpeedSearch` and a parameter of
`ProjectTreeView`. The client searches alone, only the rows that are shown; collapsed folders stay closed.

| Where | |
|---|---|
| On | Project and its other views, Structure when Ideate draws it, Problems, the Commit list, Debug's variables, Build's steps, Gradle and other trees the backend sends as rows, the Breakpoints dialog |
| Off | Settings, Keymap, choosing a folder, File Structure: they have a search of their own |
| The backend's own | a window the backend paints: seen with Structure for an SVG file, where the keys go to the backend and it draws its field, over the first row. ⋮ has no Speed Search row there |

| Key | Field closed | Field open |
|---|---|---|
| Letter, digit, punctuation mark | opens it with that text | adds it |
| Space | nothing | adds it |
| Find's shortcut (⌘F) | opens it empty | nothing |
| Backspace | the keymap's action (Delete on macOS) | takes the last character away, with ⌘ (Ctrl) the last word; with no text left nothing, and the field stays |
| Escape | goes to the editor | closes the field only |
| ↑ ↓ Home End | the row above, the row below, -, - | the match before, the next one, the first, the last; ↑ and ↓ go round the ends |
| Enter ← → Page Up Page Down | the tree's own work | closes the field, then the same work |
| Delete, F2, F4 and other shortcuts | their action | their action |
| + and - of the number pad | unfold and fold the row | the same |

Example: with `src` selected and `Alphabet.java` and `alpha.iml` below it, `al` selects `Alphabet.java` and
marks `Al` there and `al` in `alpha.iml`. `alx` finds nothing: the text turns red, the selection stays.

**Who has the keyboard** depends on how the field was opened. Typing and ⌘F leave it with the tree. Speed
Search in ⋮ gives it to the field, as in IntelliJ, and that brings a tablet's soft keyboard. A press on a row
then closes the field.

Not there: `FullyExpandTreeNode` (* of the number pad), ⌘A for all matches (Ideate's trees select one row,
issue 842), the search in lists such as Debug's frames.

## Addendum (2026-12-25, 09:36 IST): the field opened from ⋮ closed at once (issue 857)

With the focus in the tree, as after a tap on a row, Speed Search in ⋮ opened the field and closed it again.
The search ends when the focus leaves the tree, and Compose reports to the tree's box:

| Step | `hasFocus` of the tree's box |
|---|---|
| The rows have the focus | true |
| The field asks for it, inside the same box | false, then true |

Now the search ends only if the focus is still away when the box is composed again. A view outside the tree
that takes the focus also keeps it; before, the closing search gave it back to the tree.

On Android a `clickable` can't have the focus after a touch, only a `focusable`. So a popup's list, opened
by a finger, is `focusable` itself; without that a hardware keyboard's Escape and ↓ did nothing (issue 855).

## Addendum (2026-12-25, 10:46 IST): the search field in the list of + (issue 843)

The backend asks for the field with the popup: `BeAbstractPopupSettings.speedSearchAlwaysShown` = true and
`speedSearchEmptyText` = "Search file type" (`NewElementAction.ProjectViewPopupHandler.customize`). Ideate
shows it over every list popup that asks for it. Other lists show the typed text only while there is some.

Measured in JetBrains Client 263.7307.200, dark theme, scale 2, in dp from the popup's top left:

| Part | x | y | Size |
|---|---|---|---|
| Popup, + on the folder `alpha` | 0 | 0 | 231 × 577 |
| The field with its line (`AbstractPopup.customizeSearchFieldLook`) | 0 | 0 | 231 × 38 |
| The text field in it | 20 | 8 | 197 × 17 |
| The line | 12 | 33 | 207 × 1 |
| First row (the list starts at 38 and has 8 above its rows) | 0 | 46 | 231 × 24 |
| "Press F1 to toggle preview" | 0 | 546 | 231 × 31, left out (D104) |

| Opened with | The keyboard goes to | Typing `file` |
|---|---|---|
| mouse or key | the field, as in IntelliJ | into the field |
| a finger | the list, so the soft keyboard stays closed | a hardware keyboard filters; for the soft one tap the field first |

Down, Up, Enter and Escape work on the list in both cases, and the soft keyboard's action key chooses the
selected row. Escape empties the field first and closes the list the second time.

Not measured: what JetBrains Client shows when no row matches. IntelliJ has a text there ("File type not
found"); it isn't among the popup's settings, and Ideate shows no rows.

## Addendum, 2026-12-25 11:42 IST: a tool window's title never changes (issue 889)

Profile, then a plain Run: the Run window's header and its button's tooltip still say "Profile with
'IntelliJ Profiler'". The backend sends a tool window's title once, when it adds the window, and
afterwards only the icon. So the title is the one of the window's first run.

Tried with `BackendToolWindows.bind` following `title.text`: no new title arrived, header and tooltip
stayed the same, so it was left out. `available`, `isVisibleOnLargeStripe` and the icon do change, and
Ideate follows them; `position` and `sideTool` are fixed values in the model.

JetBrains Client gets the same title and very likely shows the old one too. Its screen was not looked
at.

## Addendum (2026-12-25, 11:43 IST): a tab's name in HTML (issue 879)

Data Flow from Here sends its tab's name as `<html><body>field <b><code>side</code></b></body></html>`. IntelliJ's
`ContentTabLabel.setText` gives a name that starts with `<html>` to Swing as HTML. `tabNames`, through which every
backend tab's name comes, now passes it to `swingText`, the converter of menus and popups, and keeps the text:
"field side". A name that only contains `<`, e.g. `List<String>`, isn't touched. Bold and code are left out: the
tabs, their widths and the list of hidden tabs all work with a plain string.
Live on the desktop (263.7307.200), with the greying of Analyze switched off for the try: the tab reads "field fooBar".

## Addendum (2026-12-28 03:13 IST): the search in Debug's frames, and a press on the search text (issues 844, 978)

- The list of frames has the search too: last addendum of [debug-tool-window.md](plans/debug-tool-window.md).
- A press on the search text went through to the window's title under it and opened the view menu. The field takes it now,
  as `SpeedSearchBase.SearchField` does; the tree keeps the keyboard.

## Addendum (2026-12-28, 04:35 IST): a click below a tree's rows (issue 988)

In IntelliJ any press on a tree gives it the focus, also one below the last row or beside a short one
(`BasicTreeUI.mousePressed`); the selection stays. In Ideate only a row did, so a click on the empty part of
Project left the focus where it was. Now `ProjectTreeView` asks for the focus itself, for a click and a tap; a
swipe there still only scrolls. It counts for every tree drawn by `ProjectTreeView` (Project, Structure,
Problems, the debugger's, Settings).

Read from the sources, not compared live: the measuring window stays in the background, where the focus can't be
seen.

## Addendum (2026-12-28, 04:36 IST): Enable Preview Tab in Project's menu (issue 835)

Project's ⋮ > Behavior now starts with Enable Preview Tab, as in IntelliJ. See
[plans/preview-tab.md](plans/preview-tab.md) and D118 in [deviations.md](deviations.md).

## Addendum (2026-12-29, 01:25 IST): every focused stripe icon has one colour (issue 252)

A focused stripe button draws its icon with `toStrokeIcon` (`SquareStripeButtonLook.paintIcon`). Ideate did that only for
`expui/toolwindows/` icons; a plugin's icon kept its own colours. `IconJar.svg` answers `stroke/RRGGBB/<path>` as
`toStrokeIcon` now, and `stripeIconPath` uses it for every SVG:

- With a `_stroke.svg` beside it, that file is drawn, its white in the wanted colour.
- Else the light file: 14 stroke colours (`#6C707E`, `#3574F0`, white, black, …) become the wanted one, 9 backgrounds
  (`#EBECF0`, `#E7EFFD`, …) become clear, any other colour stays. So an icon in colours of its own keeps them.
- The theme's own icon palette isn't used.

A picture (PNG) has no strokes and stays as it is. The run widget and the debugger's Resume icon have `_stroke` files
in one colour and are drawn as before.

The hover on a selected editor tab without the focus, open since 2026-12-04, is there: `headerTabColors` has
`hoverBackground` with the inactive border, as `IslandsTabPainter.getColors`.

**Addendum, 29 Dec 2026, 03:29 IST.** On the desktop the active Terminal button was empty (issue 1114): its icon is in the plugin's jar, and an icon in one
colour was looked up in the icons jar only. `JarIcons` now looks for the plain file in the other jars.

## Addendum (2026-12-29, 07:58 IST): Close All, Hide and Help in ⋮ (issue 1153)

As JetBrains Client 263.7307.200 (`ToolWindowImpl.GearActionGroup` and `createPopupGroup`):

- **Close All** (`TabbedContentAction.CloseAllAction`) stands before Group Tabs in every window with a tab that can be
  closed. It closes those tabs the way Close All Tabs in a tab's menu does, so a running program is asked about in the same
  way. A tab's menu has it too, unless it is the window's only tab. In a split Terminal window it closes the tabs of the
  part that has the focus.
- **Hide** is the last row of Terminal's ⋮. The other windows have it in a tab's menu only.
- **Help** is the last row for Project and Debug, in ⋮ and in a tab's menu, and opens the browser after the usual question.
  Ideate opens the page of the newest IntelliJ IDEA; the client adds its version and keymap to the address.
- A Terminal tab's menu ends at Show List of Tabs: View Mode, Move To, Resize and Remove from Sidebar are only in ⋮
  there (`CLEANED_TOOL_WINDOW_CONTEXT_MENUS`). This corrects the addendum of 2026-12-21, 16:09 in
  [plans/terminal-parity.md](plans/terminal-parity.md).
- When the last tab closes, the backend hides the window. The focus leaves it at the same moment, and Ideate then told the
  backend that the window is Active, which showed it again, empty. A window the backend has hidden, or whose last tab was
  just closed, isn't told Active any more.
- Not checked: Help in a real browser, a phone and a tablet (the phone's width is tested).
