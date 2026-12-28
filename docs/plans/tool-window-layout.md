# Tool window layout: what is remembered, and what the backend saves

Two user reports (2026-11-30), pending rows 71 and 72 in safeuq/intellij-backend-android
`docs/pending.md`:

1. "JB client remembers the open toolwindows and its sizes & location on restart. Why does our
   client forget it?" (row 71)
2. "opening a project in IntelliJ after opening it in our client reduces the toolwindow width to
   minimum" (row 72)

This file holds every finding of the research so far and the plan that follows from it. Nothing
here is built yet. Research by the intellij-fable session; IntelliJ and JetBrains Client
263.7307.200.

## Part 1: why Ideate forgets (row 71)

Read from Ideate's code, not checked live.

| What | JetBrains Client | Ideate today | Where in Ideate |
|---|---|---|---|
| Which windows are open | its own `ToolWindowManager` layout, per project (`docs/tool-windows.md` section 2) | not kept: `ToolWindowState.open` starts as `{LEFT_TOP: Project}` on every connection | `ui/ToolWindows.kt` `ToolWindowState` |
| Sizes | one `weight` and `sideWeight` per window (`WindowInfoImpl`) | one per area: `left`, `right`, `bottom`, `leftSplit`, `rightSplit`, `bottomSplit`, `compact` | `ui/PaneWeights.kt` |
| Key the sizes are saved under | the project | the connection, e.g. `link:127.0.0.1:5993` | `session/OpenEditors.kt` `slot(connection)`, `savePanes` |
| A window moved to another side | kept | not kept | none |

The only code that writes the open windows to disk is `ConnectController.saveScreen`
(`SavedScreen.openWindows`, e.g. `{"LEFT_TOP": "Project", "BOTTOM_LEFT": "Version Control"}`). It
writes into `savedSession`, which only Android passes (`MainActivity.kt`,
`preferenceText("connection", "savedSession")`), is read back only by `restoreSaved` when Android
ended the process in the background, and is emptied on leaving a project. The desktop's `Main.kt`
passes no `savedSession`.

Because the sizes are keyed by the connection, another port or address loses them, and two
projects opened on one port share them. The reason given in `OpenEditors.slot` is that the screen
reads the sizes before the backend has named the project.

### Plan for row 71 (not started; waits for the user's word; owner: ui)

Keep the layout per backend project id, next to the tabs, which are already kept that way
(`OpenEditors.Slot.readTabs(projectId)`, id e.g.
`23888a6f-a97e-4246-b9a9-20a835ed6667:3MDuM4gn3BvOPth1xHooNd9f6Q3`).

1. `OpenEditors.Slot`: add `readLayout(projectId): SavedLayout?` and `saveLayout(projectId,
   SavedLayout)`. `SavedLayout` holds `openWindows: Map<String, String>` (place name to window id,
   the shape `ToolWindowState.saved()` already returns) and `panes: Map<String, Float>` (the shape
   `PaneWeights.toMap()` returns).
2. Read it once the backend has named the project (`ClientSession.projectId`), then call
   `ToolWindowState.restore(saved, buttons)` and set the pane weights. Until then show the
   defaults; do not show the connection's old sizes first, or the panes jump.
3. Save on every change of `ToolWindowState.open` and of the weights, with the delay
   `PaneWeights.SAVE_DELAY_MS` (500 ms) the weights already use.
4. Keep reading the old `panes` entry under the connection key when a project has no layout
   saved yet, so nobody's sizes are lost on the update.
5. Per-window weights and moved windows are a second step; decide with the user whether they are
   wanted, since Ideate's layouts differ by screen (`ScreenLayout.WIDE`, `COMPACT`, `PORTRAIT`).

Standing rules: IntelliJ's sizes and defaults stay (`DEFAULT_WEIGHT` 0.33, `DEFAULT_SIDE_WEIGHT`
0.5, `normalizeWeight`); no extra touch padding; a Before/After entry is not needed (no visible
change at first open), but the restore must be checked live on the desktop and on a phone.

## Part 2: what the backend saves, and how it reaches IntelliJ (row 72)

### The chain

| Step | Fact | Source |
|---|---|---|
| 1 | The This device page starts the backend with `<ide>/bin/remote-dev-server.sh run <project>` and no settings folder of its own | Ideate `ssh/ShellHost.kt` `launch` |
| 2 | Such a backend uses IntelliJ's own settings folder, `~/Library/Application Support/JetBrains/IntelliJIdea2026.3`; only its caches are per project, `~/Library/Caches/JetBrains/RemoteDev-IU/<project path>` | the user's machine: no `RemoteDev-IU` folder under Application Support; xtool's layout file is in IntelliJ's folder |
| 3 | The layout is in `workspace/<project workspace id>.xml`, component `ToolWindowManager` (`@State(storages = [Storage(StoragePathMacros.PRODUCT_WORKSPACE_FILE)])`), so backend and IntelliJ read and write the same file | `ToolWindowManagerState.kt` line 39, `ProjectStoreImpl.kt` line 203 |
| 4 | When a client sets `BeToolWindow.state`, the backend's `BackendServerToolWindowManager` (it extends `ToolWindowManagerImpl`) calls the inherited `showToolWindow`, `hideToolWindow`, `activateToolWindow` on its own tool window, in a frame that is never on screen | bytecode, `intellij.platform.backend.split.jar`, `com.jetbrains.rdserver.toolWindow` |
| 5 | `ToolWindowManagerDecorators.movedOrResized` stores the window's share of that frame: `getAdjustedRatio(partSize, totalSize, 1)` = `(partSize + 0.5) / totalSize` | `ToolWindowManagerDecorators.kt` lines 137 to 190, `ToolWindowManagerImpl.kt` line 230 |
| 6 | The file is written by `remote-dev-server.sh stop <project>` (Ideate's `ShellHost.stop`). A plain `kill`, a client closing and 9 minutes of waiting wrote nothing | live, own backend |
| 7 | IntelliJ opens the project and shows each window at the saved weight | the user's report |

The user's file `workspace/2l5xnVw….xml` (xtool, written 2026-11-30 17:40 IST) has
`<window_info id="Commit" … weight="4.98008E-4" />` = 0.5 / 1004: Commit 0 px wide in a 1004 px
wide area.

### Live comparison (own backend on port 5997, own settings folder, project `vcs-demo`)

Same steps in both clients: open Commit and Git, back to Project, close Git, then
`remote-dev-server.sh stop`.

| Client | Project | Commit | Version Control | The weights are a share of |
|---|---|---|---|---|
| Ideate, window 1200 wide | 0.250498 = 251.5 / 1004 | 0.250498 | 0.33035713 | 1004, the backend frame's default |
| JetBrains Client, window 1400 wide | 0.17964286 = 251.5 / 1400 | 0.25035715 = 350.5 / 1400 | 0.3305 | 1400, the client's window width |

Correction to the addendum of 20:50 IST in `docs/tool-windows.md`: the backend does not take the
widths the user sees in JetBrains Client. Commit's 350 px is IntelliJ's default 0.25 of a 1400
frame, while the client showed Commit wider. What JetBrains Client changes is only the size of the
backend's frame.

### How JetBrains Client sends its window size

Read from bytecode; the 1400 in the table above is its effect seen live.

| Side | Class | What it does |
|---|---|---|
| Model | `com.jetbrains.rd.ide.model.IdeFrameSynchronizerModel`, an extension of `Solution` (`solution.ideFrameSynchronizerModel`), in `intellij.platform.split.protocol.jar` (already one of Ideate's protocol jars, root `build.gradle.kts` line 35) | `frameSize: IOptProperty<LxSize>` (`LxSize(width: Int, height: Int)`), `frameLocation: IOptProperty<LxPoint>` (`LxPoint(x: Double, y: Double)`), `transferEvent: ISignal<LxEvent>` |
| Client | `com.jetbrains.thinclient.services.FrontendIdeFrameSynchronizer` (`intellij.platform.frontend.split.jar`) | `syncProject(project)` → `connectIdeFrame(frame, project)`: sets `frameLocation` to `frame.locationOnScreen` and `frameSize` to `frame.size` at once, again on `componentMoved` and `componentResized`, and fires `transferEvent` with an `LxWindowEvent(type, oppositeWindow)` on `windowGainedFocus` and `windowLostFocus`. After a move it also calls `LuxClientService.updatePanelsPosition()` |
| Backend | `com.jetbrains.rdserver.unattendedHost.ui.UnattendedHostFrameSyncProtocolListener` (`intellij.platform.remoteController.backend.jar`, registered as `rd.solutionExtListener`) | only for a session whose `ClientProjectSession.type` is `ClientType.CONTROLLER`: `frameLocation` → `IdeFrameImpl.setLocation`, `frameSize` → `IdeFrameImpl.setSize`, `transferEvent` → the event is dispatched on the backend |

### Not known

- Why Commit was 0 px wide in the user's backend frame. The short live run left harmless values
  with both clients. Row 63 (the Commit window is blank in Ideate) may be related.
- Whether sending `frameSize` from Ideate prevents the 0. It makes the backend's frame the size of
  Ideate's window, which is what JetBrains Client does, but the cause of the 0 is not found.
- What the backend does with a phone-sized frame, e.g. 400 × 800. JetBrains Client never sends one.
- Whether Ideate's session is a `ClientType.CONTROLLER` on every way of connecting (link, SSH,
  This device, phone backend).

### Options for row 72 (owner: fable; nothing chosen yet)

| Option | What changes | Cost and risk |
|---|---|---|
| A. Send the window size, as JetBrains Client | `ClientSession`, after the solution is bound: `solution.ideFrameSynchronizerModel.frameSize.set(LxSize(width, height))` with the window's size in dp, again on every change of size; `frameLocation.set(LxPoint(0.0, 0.0))` once. The screen already knows its size (`ClientScreen`'s `maxWidth`, `maxHeight`) | small. Follows the real client. Does not stop the backend writing into IntelliJ's layout file; not shown to prevent the 0 |
| B. Give a This device backend its own settings folder | `ShellHost.launch` sets `IJ_JAVA_OPTIONS=-Didea.config.path=…` | stops every write into IntelliJ's files, but the backend then has none of the user's plugins, keymap, licence and settings unless they are copied. Not what Gateway does |
| C. Find the cause of the 0 first | reproduce on xtool with the user's steps on a copy of the settings folder | time; needs the user's steps |

Recommended order: C on a copy of the settings folder, then A. B only if the user wants the
backend kept apart from IntelliJ.

Standing rules for whoever builds A: follow JetBrains Client exactly (values, when they are
sent); check live on an own backend with its own settings folder and compare the saved
`workspace/<id>.xml` against a JetBrains Client run of the same steps; never test on the user's
backend or edit the user's layout files; append findings here and in `docs/tool-windows.md` as
dated addenda.

## Addendum (2026-11-30, 22:44 IST): row 71 started — the layout goes into JetBrains Client's own workspace file (user's choice)

The user asked (through intellij-fable) to start row 71. Checked against the code and a real JetBrains Client file before building.

### Facts checked

- Part 1's table holds: `ToolWindowState.open` starts as `{LEFT_TOP: Project}` (`ui/ToolWindows.kt` `ToolWindowState`); `PaneWeights` has one weight per area; `OpenEditors.slot(connection)` keeps the panes under the connection key, the tabs under the project id.
- The tabs are not in Ideate's JSON but in **JetBrains Client's own files** (`session/JetBrainsWorkspace.kt`): `<root>/projects/<sha1 of project id>/.idea/workspace.xml` names the workspace id, and the tabs are the `FileEditorManager` component of `<root>/workspace/<id>.xml`, root e.g. `~/Library/Application Support/JetBrains/IntelliJIdea2026.3`.
- The same file holds JetBrains Client's tool window layout, component `ToolWindowManager`. Example from a JetBrains Client project on this Mac (`workspace/3M6sfp1V….xml`, shortened):

```xml
<component name="ToolWindowManager">
  <layoutV2>
    <window_info content_ui="combo" id="Project" order="0" visible="true" weight="0.20283565" />
    <window_info id="Commit" order="2" weight="0.25" />
    <window_info id="Structure" order="3" side_tool="true" weight="0.25" />
    <window_info active="true" anchor="bottom" id="Run" order="5" visible="true" weight="0.32979703" />
    <window_info anchor="right" id="Notifications" order="0" weight="0.25028935" />
    <unified_weights bottom="0.32979703" left="0.20283565" right="0.25028935" />
  </layoutV2>
  <recentWindows><value>Run</value><value>Project</value></recentWindows>
</component>
```

- IntelliJ sources (263.7307.200, `platform-impl/.../openapi/wm/impl`):
  - `ToolWindowManagerState` writes `layoutV2` in the new UI (`writeLayout(layout, element, isV2 = isNewUi)`, line 69).
  - `WindowInfoImpl` attributes: `id`, `anchor` (left is the default and left out), `visible`, `weight`, `sideWeight` (default 0.5, left out), `side_tool` (the split, second window), `order`, `active`, `content_ui`.
  - `UnifiedToolWindowWeights` (`unified_weights`: `top`, `left`, `bottom`, `right`, default 0.33): with unified sizes on (the default, `!isIndependentToolWindowResizeEnabled()`), `activateToolWindow` sets a window's `weight` to its side's unified weight (`ToolWindowManagerImpl.kt:619`). `ToolWindowManagerDecorators.movedOrResized` writes both the window's `weight` and the side's unified weight.
  - `sideWeight` is each window's own share of its split side: `movedOrResized` stores it for the first and the second window (`direction` 1 or -1); `ToolWindowPane.setSideWeight` turns it into the splitter proportion, `1 - sideWeight` for the `side_tool` window.
- Ideate's places map one to one: `Place.of(anchor, split)`, e.g. `LEFT_BOTTOM` = `anchor` left + `side_tool="true"`; window ids are IntelliJ's ("Project", "Version Control", "Commit").

### Decision (user, 2026-11-30)

The layout goes into that `ToolWindowManager` component, as the tabs went into `FileEditorManager`, so Ideate and an installed JetBrains Client share it per project. **Only the wide layout (`ScreenLayout.WIDE`: desktop, tablet sideways) writes it**, so a phone's sizes never reach JetBrains Client. Part 1 step 1's JSON is replaced by this; the phone-sideways weight `compact` stays in Ideate's JSON.

### Build plan (replaces Part 1 steps 1 to 4)

| What | Where | Detail |
|---|---|---|
| Read and write the layout | `JetBrainsWorkspace.readLayout(projectId): SavedLayout?`, `saveLayout(projectId, SavedLayout)` | `SavedLayout(visible: Set<String>, unifiedWeights: Map<String, Float>, sideWeights: Map<String, Float>)`; e.g. `visible = {"Project", "Run"}`, `unifiedWeights = {"left": 0.2028, "bottom": 0.3298, "right": 0.2503}`, `sideWeights = {"Project": 0.6}`. Read: `window_info` with `visible="true"`, `unified_weights` attributes, `sideWeight` attributes. Write: merge into `layoutV2` (create component and element when missing). For each window Ideate knows: `visible="true"` or the attribute removed; a window not in the file gets `<window_info id anchor side_tool order="-1"…>` (anchor and side_tool from its `Place`; left out when default). Visible windows get `weight` = their side's unified weight; `sideWeight` set on both windows of a split side when both are open (first = `leftSplit`, second = `1 - leftSplit`). `unified_weights` left, right, bottom from `PaneWeights`; `top` kept. Every other element, attribute and window stays as it is. Both `save` and `saveLayout` rewrite the same file: make them `@Synchronized` |
| Pass through | `OpenEditors.Slot`: `readLayout(projectId)`, `saveLayout(projectId, layout)`; `ClientSession.savedLayout()` / `saveLayout(…)` keyed by `projectId` (nothing while it is null) | as `readTabs` / `saveTabs` |
| Restore once | `ClientScreen`: an effect keyed on the project id and the tool window buttons | when the project id is known and `state.toolWindows` is not empty, once per project: `windows.restore(saved places, buttons)` (window ids → their `Place`), and `weights = weights.copy(left, right, bottom, leftSplit, rightSplit, bottomSplit)` from the file. Skipped when `ConnectController.restoredWindows` (Android's process restore) already set the windows. A project with nothing saved keeps the defaults |
| Save on change | `ClientScreen`, `snapshotFlow { windows.saved() to weights }`, `debounce(PaneWeights.SAVE_DELAY_MS)` | only after the restore ran, and only while `layout == ScreenLayout.WIDE`. `compact` keeps going to Ideate's JSON as now (`savePanes`) |
| Older sizes | `OpenEditors.readPanes(connection)` | for a project whose file has no `ToolWindowManager` yet, the connection-keyed panes are used, as today (Part 1 step 4) |

Not in this step (Part 1 step 5, for the user): per-window weights in Ideate, moved windows (an `anchor` in the file other than the window's `Place`), `order`, `active`, `recentWindows`.

Tests: `JetBrainsWorkspaceTest`-style round trip on a temp folder: save → read gives the same; saving into the sample above keeps `content_ui`, `order`, `Notifications`, `recentWindows` and `unified_weights top` untouched; `sideWeight` pair for a split side.

Live check: own backend, project "demo", own JetBrains-root temp folder (never the user's real `IntelliJIdea2026.3` folder for writing; the app's root is chosen by `productRoots`, so the check must point it at a copy or at Ideate's own root): open Commit and Run, drag the left pane, quit, reconnect with a fresh link → the same windows and sizes; the file shows the values.

## Addendum (2026-11-30, 22:57 IST): row 71 built and checked

### What was built

- `JetBrainsWorkspace.readLayout` / `saveLayout` and `SavedLayout(visible, unifiedWeights, sideWeights, places)`. `places` (window id → `Place`) was added so a window new to the file gets its `anchor` and `side_tool`; the restore still uses each button's own `Place`, not the one read. `save` and `saveLayout` are `@Synchronized`.
- A closed window the file doesn't list is not written (JetBrains Client keeps its own default for it). An open one new to the file gets `<window_info id order="-1" [anchor] [side_tool]>`.
- `OpenEditors.Slot.readLayout` / `saveLayout`, `ClientSession.savedLayout()` / `saveLayout()`, and `SessionState.projectId` (set where `ClientSession.projectId` is set, null when the project closes) so the screen knows when to restore.
- `ClientScreen`: the restore runs once per project id, after waiting up to 5 s (`LAYOUT_WAIT_MS`) for every saved open window to be in the tool window list — Commit and Problems View arrive from the backend a moment after the client's own windows, and the first build restored too early and left them closed. If a saved window never arrives (a plugin removed), the others open after 5 s. The save runs `SAVE_DELAY_MS` after the last change, only after the restore and only in `ScreenLayout.WIDE`. Android's process restore (`ConnectController.restoredWindows`) skips the read.
- `desktop/build.gradle.kts`: `hotRunAgent` takes `-PjetbrainsConfig=<folder>` → `-Dideate.jetbrains.config`, so live checks write into a test folder, never the real JetBrains folder.

### Live check (own backend 5998, project "demo", test JetBrains folder)

Run 1: Commit (left) and Problems (bottom) open, the left pane dragged to 0.34; within about 1 s the file had:

```xml
<window_info id="Commit" order="-1" visible="true" weight="0.3397691"/>
<window_info anchor="bottom" id="Problems View" order="-1" visible="true" weight="0.33"/>
<unified_weights bottom="0.33" left="0.3397691" right="0.33"/>
```

Run 2, after a backend restart and a fresh link: Commit and Problems open, left pane at the same width. Nothing under the real `~/Library/Application Support/JetBrains/*/projects` or `*/workspace` changed.

### Finding: the layout and the tabs need a stable backend project id

The project id is `<backend id>:<ProjectId>`, e.g. `23888a6f-a97e-4246-b9a9-20a835ed6667:3MptQEsYzELrAACqloXr9RVId40`; the second part is the `ProjectId` component of the project's own `.idea/workspace.xml`, which the backend writes only when it saves (`remote-dev-server.sh stop`). A backend that was only ever killed never saved it, so every start made a new id (`…:3Mpt9vgt…`, then `…:3MptQEsY…`) and Ideate (like JetBrains Client) found no saved tabs or layout. Same cause as Part 2 step 6. The test backend script now stops with `remote-dev-server.sh stop`.

### Still open

Part 1 step 5 (per-window weights, moved windows, `order`, `active`) is for the user.

## Addendum (2026-11-30, 23:00 IST): fable's review of 6ea730f, fixed

1. **A closed window came back open.** The save effect used the tool window buttons from when it started; a window the backend listed later, opened and closed again, was in neither those buttons nor `windows.open`, so `saveLayout` never reached it and the file kept `visible="true"`. The save now reads the latest buttons (`latestButtons.value`, also in the `snapshotFlow`, so a late list saves too). Test: `SavedLayoutTest.aWindowOpenedThenClosedIsSavedClosed`.
2. **Restore in a narrow layout.** After `windows.restore`, `windows.fit(layout)` runs, so COMPACT keeps one window. On a phone held upright the bottom windows are not restored, so it starts on the editor (the middle page would show an open bottom window instead). Whether a phone should restore more is part of pending row 76.
3. **A saved window that never comes.** Saved open windows still missing after the 5 s wait (`neverListed`, with the place the file gave them) are written closed by the next save, so the next open does not wait for them again. Test: `SavedLayoutTest.aSavedWindowTheBackendNeverListedIsSavedClosed`. The save effect now also waits for `layoutRestoredFor == state.projectId`, so after a project switch nothing of the old screen is saved into the new project's file while its restore waits.
4. The file is read and written on `Dispatchers.IO`.

Checked by the tests only (`:compose:jvmTest`); the live run of 6ea730f is not repeated.

## Addendum (2026-11-30, 23:02 IST): fable's re-read of b6ae87d — late restore, and a live check

- **Late restore.** A saved open window the backend lists only after the 5 s wait (`LAYOUT_WAIT_MS`; a slow backend, a phone backend, a host still indexing) was treated as never coming and written closed by the next save. Now, when an id in `neverListed` shows up in the tool window list later in the same session, it opens at its place (not a bottom window on a phone held upright) and leaves `neverListed`. Only ids still missing when the layout is next saved are written closed. Not checked live (a window later than 5 s can't be made to happen on the test backend) and not covered by a test. How late Commit and Problems arrive on the phone backend is not measured.
- **Live check of b6ae87d plus the late restore** (own backend 5998, project "demo", test JetBrains folder): the saved layout (Commit, Problems View, `left="0.3397691"`) came back on connecting; closing Problems wrote it closed within 2 s (only Commit left with `visible="true"`).
- **For row 76:** a tablet restored upright (bottom windows left out) and then turned wide starts saving, and its first change writes the layout without those bottom windows.

## Addendum (2026-11-30, 23:03 IST): late restore only into an empty place

From fable's read of f93e619: a late window opens only where nothing is open now (in COMPACT only when no window is open), so a window the user opened during the wait is not replaced. Checked by reading and the existing tests only.

## Addendum (2026-11-30, 23:28 IST): row 76 item 1 — per-window sizes, following IntelliJ's setting (user: "Yes, apply proposal")

Explainer page with drawings: https://claude.ai/artifact/BeAMjiv7sGh2cF1FjTZDmP (section 1).

### Facts

- The setting is `UISettings.rememberSizeForEachToolWindowNewUI`, option `REMEMBER_SIZE_FOR_EACH_TOOL_WINDOW_NEW_UI`, default **false** (`UISettingsState.kt:97`), stored in `<root>/options/ui.lnf.xml` (`@State(storages = [Storage("ui.lnf.xml")])`, `UISettings.kt:40`), written only when not the default: `<component name="UISettings"><option name="REMEMBER_SIZE_FOR_EACH_TOOL_WINDOW_NEW_UI" value="true" /></component>`. The user's `IntelliJIdea2026.3/options/ui.lnf.xml` does not have it (off).
- Off (the default): `ToolWindowManagerImpl.activateToolWindow` (line 619) sets the window's `weight` to its side's `unified_weights` value: one width per side, which is what Ideate does since row 71.
- On: the window keeps its own `window_info weight`. `ToolWindowManagerDecorators.movedOrResized` writes both the window's `weight` and the side's unified weight in either mode.

### Build

| What | Where | Detail |
|---|---|---|
| Read the setting | `JetBrainsWorkspace.rememberSizeForEachToolWindow(projectId): Boolean` | `<rootFor(projectId)>/options/ui.lnf.xml`, component `UISettings`, option `REMEMBER_SIZE_FOR_EACH_TOOL_WINDOW_NEW_UI` `value="true"`; missing file or option → false |
| Per-window weights | `SavedLayout.windowWeights: Map<String, Float>` | read from every `window_info weight`; on save, every window in it gets its own `weight` (open or closed, as IntelliJ keeps it); `unified_weights` still written as now |
| The screen | `ClientScreen`, only when the setting is on | per side (left, right, bottom; for a split side the first window, `LEFT_TOP` / `RIGHT_TOP` / `BOTTOM_LEFT`): when the side's window changes, `weights.<side>` becomes that window's saved width (none saved → keep the current one, as IntelliJ's `WindowInfoImpl` default 0.33 is what a new window has anyway); when `weights.<side>` changes with the same window, record it as that window's width. The switch must not record the old width under the new window. Off: nothing changes from today |

Example, setting on: Commit widened to 0.40, then Project clicked → left becomes Project's 0.20; back to Commit → 0.40. File: `<window_info id="Commit" weight="0.4"/> <window_info id="Project" visible="true" weight="0.2"/> <unified_weights left="0.2"/>`.

Items 2 to 5 are not part of this; item 5 (tablet turned) is suggested as a fix and waits for the user's word.

## Addendum (2026-11-30, 23:30 IST): row 76 items 2 and 3 — side and button order from the file (user: "Apply the proposal" on both)

Explainer: https://claude.ai/artifact/BeAMjiv7sGh2cF1FjTZDmP, sections 2 and 3. Only reading: moving a window or rearranging buttons inside Ideate stays a separate feature. The keyboard stays in the editor on connect; `active` is not used.

### Facts

- Ideate builds its bars in `toolWindowButtons(windows)` (`ui/ToolWindows.kt`): each window's `Place` comes from the backend (`Place.of(BeToolWindow.anchor, split)`), the order from `DEFAULT_LAYOUT` (IntelliJ's `addPlatformDefaultsV2` list).
- JetBrains Client's file has per window `anchor` (left left out; `top` goes left in Ideate as now), `side_tool` (the second, split group) and `order` (the button's place among the windows of the same anchor, from 0; `-1` or missing: not placed yet). Example: `<window_info anchor="right" id="Structure" order="2" side_tool="true"/>` → Structure at `RIGHT_BOTTOM`, third on the right bar.

### Build

| What | Where | Detail |
|---|---|---|
| Order in the layout | `SavedLayout.orders: Map<String, Int>` | from `window_info order` when it is 0 or more |
| Bars from the file | `toolWindowButtons(windows, saved: SavedLayout?)` | a window listed in `saved.places` takes that `Place` instead of the backend's; within each place, windows with a saved order come first by that order, the rest after them in `DEFAULT_LAYOUT` order as now. Which windows get a button (`DEFAULT_LAYOUT` or `onStripe`) is unchanged |
| The screen | `ClientScreen` | the buttons are built with the project's saved layout; the restore must use buttons built with it (build them in the restore effect from `state.toolWindows` and the layout just read, not from the buttons of the composition before), so a moved window opens on its saved side |
| Saving | `JetBrainsWorkspace.saveLayout` | unchanged: an existing `window_info` keeps its `anchor`, `side_tool` and `order`; a new one is written with the window's current `Place` and `order="-1"` |

Tests: `toolWindowButtons` with a saved layout moves Structure to `RIGHT_BOTTOM` and orders Commit before Project on the left; without one, the result is as today.

## Addendum (2026-11-30, 23:42 IST): row 76 items 1 to 3 built and checked

### What was built

- `JetBrainsWorkspace.rememberSizeForEachToolWindow(projectId)` reads `options/ui.lnf.xml`. `SavedLayout.windowWeights` (each `window_info weight`, written back for every window that has one, open or closed) and `SavedLayout.orders` (`order` ≥ 0).
- `ClientScreen`, setting on only: `sideWindows(windows)` (per side the first place's window, else the second) and `nextSideWeights(…)` — a side whose window changed takes the new window's saved width (none saved: the width stays) and records nothing; the same window with a new width records it. Setting off: no per-window weights are passed, behaviour as before.
- `toolWindowButtons(windows, saved)`: a window listed in the file takes the file's side (Ideate's own Project and Terminal too); within a place, saved orders first, then `DEFAULT_LAYOUT`. The restore builds its buttons from the layout it just read.
- Tests: `JetBrainsWorkspaceTest` (`eachWindowKeepsItsOwnWeight`, `readsRememberSizeForEachToolWindow`), `NextSideWeightsTest` (3), `ToolWindowButtonsTest.aSavedLayoutMovesAndOrdersTheButtons`.

### Live check (own backend 5998, project "demo", test JetBrains folder)

| Step | Result |
|---|---|
| Setting on: Commit dragged to about 0.40, Project clicked | Project kept the current width (it had no own width yet) |
| Project dragged to about 0.19, Commit clicked | Commit back at about 0.40. File: `Project weight="0.18968028"`, `Commit visible="true" weight="0.40282413"` |
| Fresh connection, `unified_weights left` set to 0.3 by hand first | Commit opened at its own 0.40, not 0.3 |
| Setting off; file edited: Commit `order="0"`, Project `order="1"`, Structure `anchor="right"` | left bar Commit then Project; Structure's button on the right bar, its pane opened on the right; Commit at the side width 0.3 and Project at the same width |

After the last step Commit's own `weight="0.40282413"` stayed in the file untouched while closed. The Structure pane on the right showed "Loading…" in the screenshot; whether it fills on the right side was not checked.

Not covered: a window restored without its own width keeps the side's unified weight; a newly opened window with no own width keeps the current width (IntelliJ would give 0.33).

## Addendum (2026-11-30, 23:46 IST): fable's review of 03f2838

1. **`show_stripe_button`** is now read: `SavedLayout.hiddenButtons` (`show_stripe_button="false"`) puts that window under ⋯; a window with an `order` of 0 or more in the file is on the bar even when it isn't in `DEFAULT_LAYOUT` or the backend's `onStripe`. "Has an order" standing for "added to the bar" is a guess from the sample file (`Pull Requests` there has no order and no button); not checked against a JetBrains Client run. Test: `ToolWindowButtonsTest.aHiddenButtonGoesUnderMoreAndAPlacedOneOnTheBar`.
2. **Which `ui.lnf.xml` JetBrains Client reads** for "Remember size for each tool window" is not proven: Ideate reads `<root>/options/ui.lnf.xml`, the root being the folder that holds `projects/` (on the user's Mac `IntelliJIdea2026.3`, IntelliJ's own settings). The live check used a hand-made test folder. Pending row 77: toggle the setting in a real JetBrains Client on a copied settings folder and see which file changes.
3. **Split side, setting on:** a drag is now recorded for every open window of the side, as `movedOrResized` resizes both decorators (`sideWindows` returns all open windows of a side, the first one deciding the width). Test: `NextSideWeightsTest.aDragOnASplitSideIsRecordedForBothWindows`.
4. **Project switch:** `buttonsLayout` is cleared before the new project's file is read, so its buttons never take the previous project's sides and order.

New pending rows: 77 (point 2), 78 (a newly opened window with no own width keeps the current width; IntelliJ gives 0.33), 79 (Structure moved to the right showed "Loading…").

## Addendum (2026-11-30, 23:47 IST): bar buttons follow IntelliJ's own rule (fable's follow-up on 230f38b)

The "has an order" guess is replaced by the source. `ToolWindowManagerImpl.isButtonNeeded` (line 1213) uses `info?.isShowStripeButton` for a window listed in the layout, and `WindowInfoImpl.isShowStripeButton` defaults to true (line 80); `order` defaults to -1 and only sorts (line 100); an open window always gets a button (line 1650). So: a window listed in `layoutV2` is on the bar unless `show_stripe_button="false"`; an open window is always on the bar; a window not listed follows `DEFAULT_LAYOUT` and the backend's `onStripe` as before. The backend's `available` still filters first. Test: `ToolWindowButtonsTest.aHiddenButtonGoesUnderMoreAndAListedOneOnTheBar` (Learn listed with no order → on the bar). Pending row 77 is now only the `ui.lnf.xml` check.

## Addendum (2026-12-01, 00:35 IST): row 76 item 4 approved, with item 5 folded in

The user approved proposal A in a changed form (artifact "Tool Window Layout Extras", threads on the
`IdeateToolWindowLayout` spec, 2026-11-30). Item 5 needs no separate fix: it came from upright
closing windows it wasn't showing, and this removes that.

### The model

Every layout opens the same windows: the ones `visible` in `layoutV2`. Layouts differ only in how
much of that set is on screen. An open window that isn't on screen stays open.

| Layout | On screen | Example, Project + Structure (left) and Problems (bottom) open |
|---|---|---|
| WIDE | all open windows | all three |
| PORTRAIT | one page: `left`, `right`, `bottom` (both halves of that side), or the editor | `page="left"`: Project above, Structure below; Problems stays open |
| COMPACT | one window of one side next to the editor | `page="left"`: Structure, if it is ahead of Project in `<recentWindows>` |

What each layout writes:

| Value | WIDE | PORTRAIT, COMPACT |
|---|---|---|
| `layoutV2` `visible`, `sideWeight` | yes | yes |
| `layoutV2` `unified_weights`, `weight` | yes | never |
| `<recentWindows>` (in `ToolWindowManager`, after `layoutV2`) | yes | yes |
| `IdeateToolWindowLayout` | never | yes |

The new component, in the same workspace file:

```xml
<component name="IdeateToolWindowLayout">
  <portrait page="left"/>
  <compact width="0.42" page="bottom"/>
</component>
```

- `portrait page`: `left`, `right` or `bottom`; left out for the editor.
- `compact width`: the COMPACT pane's share of the screen (today `PaneWeights.compact`, kept in
  Ideate's JSON as `panes.compact`; that value is used when the component has no `width`).
- `compact page`: the side shown next to the editor; left out for the editor alone. The window shown
  is the side's open window that comes first in `<recentWindows>`; none listed → the `split = false`
  place's window, else the other one.
- A `page` whose side has no open window → the editor.

`<recentWindows>` is JetBrains Client's list (`ToolWindowManagerState.kt:79-85`, written as
`<recentWindows><value>Project</value>…</recentWindows>`), most recently activated first
(`ToolWindowManagerImpl.activateToolWindow`, lines 628-629, moves the id to the front). Ideate moves
an id to the front when the user opens a window, taps its bar button while it is open, or touches
inside its pane.

### Changes, by file

`session/JetBrainsWorkspace.kt`
- New `data class IdeateLayout(val portraitPage: Side? = null, val compactWidth: Float? = null,
  val compactPage: Side? = null)`.
- `SavedLayout` gains `val recent: List<String> = emptyList()` and `val ideate: IdeateLayout? = null`.
- `readLayout`: fill `recent` from `ToolWindowManager` → `recentWindows` → `value` texts in order;
  fill `ideate` from component `IdeateToolWindowLayout` (`portrait`/`page`, `compact`/`width`,
  `compact`/`page`; side names lower case; an unknown name is null). Component missing → `ideate =
  null`.
- `saveLayout`:
  - `unified_weights` and per-window `weight` are written only when present, as today; narrow
    layouts pass empty `unifiedWeights` and `windowWeights`, so nothing of either is written.
  - `recent` non-empty → replace `<recentWindows>`'s children with `<value>` per id, creating the
    element right after `layoutV2` when missing. Empty → leave it as it is.
  - `ideate` non-null → replace component `IdeateToolWindowLayout` with the new values (create it at
    the end of the document's components when missing); an attribute whose value is null is left
    out. `ideate` null → the component is left as it is.

`ui/ToolWindows.kt`, `ToolWindowState`
- `open(window, layout)`: COMPACT no longer removes the other places; same as WIDE.
- `fit(layout)`: delete, and both calls in `ClientScreen`.
- Update the class KDoc: COMPACT shows one window; it doesn't close the others.

`ui/ClientScreen.kt`
- New state next to `page`: `var showBottom by remember { mutableStateOf(false) }` (PORTRAIT, the
  middle page shows the bottom windows instead of the editor), `var compactPage by remember {
  mutableStateOf<Side?>(null) }`, `var recent by remember { mutableStateOf(emptyList<String>()) }`.
  `fun touched(window: ToolWindow) { recent = listOf(window.id) + (recent - window.id) }`.
- `bottomShown` = `layout == PORTRAIT && showBottom && windows.openOn(Side.BOTTOM).isNotEmpty()`.
- Restore effect: delete the `currentLayout != ScreenLayout.PORTRAIT || … Side.BOTTOM` filter and
  `windows.fit(currentLayout)`. After `windows.restore`: `recent = saved.recent`; from
  `saved.ideate`: `portraitPage` LEFT → `page = Page.LEFT`, RIGHT → `Page.RIGHT`, BOTTOM → `page =
  Page.MIDDLE; showBottom = true`, null → `Page.MIDDLE`; `compactPage = saved.ideate?.compactPage`;
  `compactWidth?.let { weights = weights.copy(compact = it) }`.
- Late restore effect: `free` is `window.place !in windows.open` in every layout; delete the
  PORTRAIT bottom check.
- `LaunchedEffect(layout)` after a rotation: delete `windows.fit(layout)` and `page = Page.MIDDLE`;
  instead, when PORTRAIT and the current page's side has no open window (`showBottom` included),
  go to `Page.MIDDLE` with `showBottom = false`.
- `backToEditor()`: `if (page != Page.MIDDLE) page = Page.MIDDLE else showBottom = false` (no
  `closeSide`).
- `onNavigated()`: `page = Page.MIDDLE; showBottom = false` (no `closeSide`).
- `closeWindow`: unchanged; also `showBottom` needs nothing (bottomShown checks for open windows).
- `barClick(window)`:
  - PORTRAIT: open and on screen → `closeWindow`; open, not on screen → show its page (`page =
    target`, bottom: `showBottom = true`) and `touched(window)`; closed → `windows.open`, show its
    page, `touched(window)`.
  - COMPACT: on screen (the `compactWindow` below) → `closeWindow`; open, not on screen →
    `compactPage = window.place.side`, `touched(window)`; closed → `windows.open(window, layout)`,
    `compactPage = side`, `touched(window)`.
  - WIDE: as today (`toggle`), plus `touched(window)` when it opens.
- `compactWindow` (derived, COMPACT): the open windows of `compactPage`'s side, the one first in
  `recent`, else the `split = false` one, else the other; null when `compactPage` is null or the
  side has nothing open. The COMPACT branch (now `Place.entries.firstNotNullOfOrNull {
  windows.open[it] }`) uses it.
- `shown`: COMPACT → `setOfNotNull(compactWindow)`; PORTRAIT → the open windows of the page's side
  (MIDDLE: bottom windows only when `bottomShown`); WIDE → all open.
- The backend's show request (`state.showRequest`) goes through `barClick` as today, so it also
  shows the window's page or `compactPage`.
- Touching inside a pane: in the composable that draws a tool window (`Window(window, …)`), add
  `Modifier.pointerInput(window.id) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false,
  pass = PointerEventPass.Initial); touched(window) } }` (never consumes).
- Save effect: key on `layoutRestoredFor, state.projectId, layout` (not `layout == WIDE`); include
  `recent`, `page`, `showBottom`, `compactPage` in the `snapshotFlow`. Build with `savedLayout(…)`,
  then for WIDE `.copy(recent = recent)`; for PORTRAIT and COMPACT `.copy(unifiedWeights =
  emptyMap(), windowWeights = emptyMap(), recent = recent, ideate = IdeateLayout(portraitPage,
  weights.compact, compactPage))`, where `portraitPage` is LEFT/RIGHT from `page`, BOTTOM when
  `page == MIDDLE && showBottom`, else null. Remove the comment "Only the wide layout writes…" and
  say what each layout writes.

### Tests (jvmTest)

- `JetBrainsWorkspaceTest`: `recentWindows` and `IdeateToolWindowLayout` read; saved with `ideate =
  null` leaves the component untouched; saved with empty `unifiedWeights` leaves `unified_weights`
  and every `weight` untouched; `recent` written after `layoutV2`.
- `SavedLayoutTest` or a new `ToolWindowStateTest`: COMPACT `open` keeps the other places open.
- The item 5 case: restore upright with Problems saved open, turn wide, save → Problems still
  `visible="true"`; the same with COMPACT.

### Live checks (backend on 5998, `-PjetbrainsConfig=scratchpad/r71-jb`)

1. Desktop window wide: open Project, Structure (left bottom), Problems; resize to upright (taller
   than wide); the editor shows; swipe left: Project above Structure. Close Ideate, open again
   upright → left page with both. The file: all three `visible="true"`, `<portrait page="left"/>`.
2. Resize to short sideways (under 600 dp tall): tap Problems' button → Problems beside the editor;
   Project and Structure still open (their buttons stay highlighted as open in the file after save).
3. Back to wide: all three show, widths as before (`unified_weights` unchanged by steps 1 and 2).
4. JetBrains Client keeps the component: not possible here without the user's JetBrains Client;
   leave it to the user and note it in pending.md.

## Addendum (2026-12-01, 00:45 IST): JetBrains Client keeps `IdeateToolWindowLayout` and reads `<recentWindows>` (live)

Checked by the intellij-fable session for row 76 item 4, with a real JetBrains Client 263.7307.200 run on its own settings folder against an own backend (port 5997, project `vcs-demo`). The client's workspace file was first saved by the client itself, then edited by hand, then the client opened the project again and was quit through its menu (Quit, "Close and Keep Running"), which rewrote the file (5065 → 5053 bytes).

Written by hand before the second run:

```xml
<recentWindows>
  <value>Structure</value>
  <value>Commit</value>
  <value>Project</value>
</recentWindows>
…
<component name="IdeateToolWindowLayout">
  <portrait page="left" />
  <compact width="0.42" page="bottom" />
</component>
```

In the file after the client saved:

```xml
<component name="IdeateToolWindowLayout">
  <portrait page="left" />
  <compact width="0.42" page="bottom" />
</component>
…
<recentWindows>
  <value>Project</value>
  <value>Structure</value>
  <value>Commit</value>
</recentWindows>
```

| Question | Result |
|---|---|
| Does JetBrains Client keep a component it does not know? | yes, unchanged. It writes the components in name order, so `IdeateToolWindowLayout` now sits between `IdeDocumentHistory` and `ProjectView`; where Ideate creates it does not matter |
| Is `<recentWindows>` read? | yes: Project, which the client activated on opening, moved to the front, and the hand-written order of the other two (Structure before Commit) was kept. One `<recentWindows>` element in the file |

Not checked: activating a second window in the client (the accessibility click on the Commit button failed), and the Recent Tool Windows popup itself. Also seen: a backend refuses the same client a second time until it is restarted (the second client start ended at once), and `kill` on the client saves nothing; only quitting through the menu does.

## Addendum (2026-12-01, 00:48 IST): row 76 item 4 built

Built as the 00:35 addendum says, with fable's review points:

- One rule for every button (`barAction` in ToolWindows.kt): open and on screen → close; open but off
  screen → show it, never close; closed → open and show. The bar, the ⋯ popup, the pane header's hide
  button, the editor's Problems toggle and the backend's show request (which is how IntelliJ's
  tool window shortcuts reach the client) all go through `barClick`. There is no client-side
  shortcut that toggles a tool window (`rootKeys` handles Goto, Search Everywhere and the main menu).
- `ToolWindowState.compactWindow(side, recent)` picks COMPACT's window. Closing it shows the side's
  other open window, else the editor.
- Removed: `ToolWindowState.fit`, `toggle`, `closeSide`, and `open`'s `layout` parameter.
- Turning the device alone writes nothing (the save effect skips its first value); the page is
  saved with the next change.
- `<portrait page>` keeps its last upright value while the screen is sideways, and the reverse.

Expected, not a bug (fable): the open windows only grow on a phone unless the user closes them,
including ones off screen. When the same window turns wide (a tablet turned, a desktop window made
wide), everything opened while narrow shows at once.

Checked: jvmTest (JetBrainsWorkspaceTest: recentWindows and the component read; a narrow save
leaves `unified_weights` and `weight` alone; `ideate = null` leaves the component; recentWindows
after layoutV2. SavedLayoutTest: COMPACT keeps other windows open; open but off screen is shown, not
closed; item 5 for PORTRAIT and COMPACT). Live on 5998: wide → upright → reconnect opens on the
saved page; short sideways shows Problems beside the editor with Project and Structure still open;
back to wide shows all three at the same widths. JetBrains Client keeps the component: fable's
00:45 addendum.

## Addendum (2026-12-01, 00:58 IST): fable's review of 29cb7d8

Accepted, with two fixes:

1. Phone sideways with no `<compact page>` (first run, or only ever saved wide) showed the editor
   alone. Now: no page → the side of the first id in `recent` that is open, else the left side if
   it has a window open, else the editor.
2. The restore took `<portrait page>` without checking that side still has an open window (e.g.
   JetBrains Client closed Project since). Now the same check as after a rotation: an empty side →
   the editor.

## Addendum (2026-12-01, 01:15 IST): row 72 option A built — Ideate sends its window size as JetBrains Client does

Assigned by fable (night plan). Built in `session/ClientSession.kt` and `ui/ClientScreen.kt`.

### What JetBrains Client sends (bytecode of `FrontendIdeFrameSynchronizer`, `plugins/remdev-plugin/lib/modules/intellij.platform.frontend.split.jar`)

| Model member | Value | When |
|---|---|---|
| `frameLocation` (`LxPoint(x: Double, y: Double)`) | `frame.locationOnScreen.toLx()` | once in `connectIdeFrame`, again on `componentMoved` |
| `frameSize` (`LxSize(width: Int, height: Int)`) | `frame.size.toLx()`: the AWT frame size, in points on a Mac | once in `connectIdeFrame`, again on `componentResized` |
| `transferEvent` (`LxEvent`) | `LxWindowEvent(type, oppositeWindow)`, type `GainedFocus` / `LostFocus`, `oppositeWindow` a nullable `LxWindowRef` (`LuxClientService.wrapWindowToLxRef`) | `windowGainedFocus`, `windowLostFocus` |

### What Ideate sends

| Member | Ideate | Where |
|---|---|---|
| `frameSize` | the window's content size in dp: `LocalWindowInfo.containerSize` divided by the density, rounded, e.g. `LxSize(1200, 800)`. Sent when the project binds and again on every change; the same size twice is sent once | `ClientScreen` → `ClientSession.setFrameSize`; `bindSolution` sends the last size to a new project |
| `frameLocation` | `LxPoint(0.0, 0.0)`, once per project | `bindSolution` |
| `transferEvent` | `LxWindowEvent(GainedFocus or LostFocus, null)` on every change of `LocalWindowInfo.isWindowFocused`, the first value included | `ClientScreen` → `ClientSession.setFrameFocused` |

Differences from JetBrains Client, all guesses written down per the night rules:
- **Height:** JetBrains Client's `frame.size` includes the title bar. Ideate sends its content height, about 28 pt less on a Mac. Widths are the same.
- **Location:** always (0, 0), and not updated on a move. Ideate draws every backend popup itself from the bounds it already sends, so no popup reads the backend frame's place. Checked live: the run widget's popup still opens right under "Current File", and the Commit Lux panel draws in place.
- **Opposite window:** always null, because Ideate has no Lux windows to name.

### Live check (own backend `be33` on port 5994 with its own settings folder, project `demo`, Ideate window 1200 × 800)

Steps:
1. Open Commit from its stripe button.
2. Go back to Project.
3. `remote-dev-server.sh stop <project>` with the same `IJ_JAVA_OPTIONS`.

| `config/workspace/3Mplws….xml` | Before (01:02, old Ideate) | After (01:09, this change) | Share of |
|---|---|---|---|
| Project | 0.250498 = 251.5 / 1004 | 0.20958333 = 251.5 / 1200 | Ideate's width |
| Commit | 0.25 | 0.25041667 = 300.5 / 1200 | Ideate's width |
| Terminal (bottom) | 0.33035713 | 0.30062503 = 240.5 / 800 | Ideate's height |

The saved weights are now shares of Ideate's window and no longer of 1004, as with JetBrains Client (the 1400 row in "Live comparison" above).

Still open, not part of option A:
- The cause of the user's 0 px Commit (option C).
- What a phone-sized frame, for example `LxSize(411, 914)`, does to the backend's layout.
- Whether Ideate's session is a `CONTROLLER` on every way of connecting. This run was a join link.

Seen along the way:
- `visible="true"` on Project was gone after this run. Ideate showed Project at the time of the stop, so the backend's own Project window was probably hidden. Not checked further; this may come from how Ideate sends `BeToolWindow.state`, and is noted in row 72.
- Opening Commit added a `document-…` editor tab. That is row 63, which intellij-android-ui is fixing.

## Addendum (2026-12-01, 01:25 IST): row 72, phone-sized frame (fable's check)

Same backend `be33` with its own settings folder. The Ideate window was resized with the Compose Hot Reload MCP's `resize_window`. Ideate logged the `frameSize` values it sent, for example `LxSize(width=1000, height=700)`. Each run: open Commit, go back to Project, with Terminal open at the bottom, then `remote-dev-server.sh stop`. All files below are the **backend's own** `be33/config/workspace/3Mplws….xml`, not JetBrains Client's file.

| Ideate window (layout) | Project | Commit | Terminal | Shares of |
|---|---|---|---|---|
| 1200 × 800 (WIDE), 01:09 | 0.20958333 = 251.5 / 1200 | 0.25041667 = 300.5 / 1200 | 0.30062503 = 240.5 / 800 | 1200 × 800 |
| 411 × 891 (PORTRAIT, phone upright), 01:18 | 0.4537713 = 186.5 / 411 | 0.24939173 = 102.5 / 411 | 0.2553311 = 227.5 / 891 | 411 × 891 |
| 1000 × 700 (WIDE), 01:20 | 0.18650001 = 186.5 / 1000 | 0.2495 = 249.5 / 1000 | 0.28357142 = 198.5 / 700 | 1000 × 700 |

What the table shows:
- **The backend takes every size it is sent.** No pane came out at 0 px (0.5 / width), so the user's 4.98008E-4 is not reproduced by a phone-sized frame.
- **On a phone the saved shares are large.** Project kept its 186 px in pixels, which is 45% of a 411 frame, so IntelliJ would open Project at 45% of its own window. That is wide but not broken. fable's alternative, sending the size only in the WIDE layout, would keep phone shares out of the file. Not done; it is a choice for fable or the user (row 72).

A write at 01:17 came from neither run: Project 0.15541667 = 186.5 / 1200. The row 56 check had a 1200-wide `:desktop:run` connected then, which I stopped with `kill`, and the backend saved at that moment. Earlier, a client leaving was seen to write nothing (Part 2, step 6). So that finding may not hold every time.

**`visible="true"` on Project:** it is missing from the backend's own file after every run here (01:09 and 01:20), even though Ideate showed Project. Commit and Project share the left top place. Opening Commit hides the backend's own Project, and when Commit is hidden again nothing shows the backend's Project. Ideate draws Project itself and probably sends no `BeToolWindow.state` for it, which was not checked. This file is the backend's, not the JetBrains Client file that row 71 writes.

## Addendum (2026-12-01, 01:30 IST): row 72, the size is sent only in the WIDE layout

This is fable's choice, made as a best guess under the night rules: a phone-sized frame makes the backend save Project at 45% of the width for IntelliJ (see the addendum of 01:25). `ClientScreen` now calls `setFrameSize` only when `screenLayout(width, height)` of the window's dp size is `WIDE`. `PORTRAIT` (phone upright) and `COMPACT` (phone sideways) send nothing. The backend then keeps the last wide size it was sent, or its own default of 1004 if none was ever sent. `ClientSession.setFrameSize` is unchanged.

Live check: the window opened at 1200 × 800, which sends that size, then was resized to 411 × 891. Commit was opened, then Project, then the backend was stopped with `stop`. The backend's own file, written at 01:24:18:

| Window | Saved weight |
|---|---|
| Project | 0.15541667 = 186.5 / 1200 |
| Commit | 0.24958333 = 299.5 / 1200 |
| Terminal | 0.248125 = 198.5 / 800 |

These are shares of 1200 × 800 and not of 411 × 891.

Not covered: an Android phone that never shows a WIDE layout sends no size at all, so its backend keeps 1004, the same as before row 72.

## Addendum (2026-12-01, 01:35 IST): row 85 — JetBrains Client leaves the backend's Project hidden too

The question was whether JetBrains Client tells the backend which of its own windows show, so that the backend's saved `workspace/<id>.xml` keeps `visible="true"` on Project, while Ideate does not.

### Live run

Backend `be33` on port 5994 with its own settings folder, project `demo`. JetBrains Client 263.7307.200 was started with `thinClient '<link>'` and `IJ_JAVA_OPTIONS='-Didea.log.trace.categories=protocol.SEND,protocol.RECV'`, and driven through cmux-cua by pid.

Steps: Commit stripe button → Commit shows. Project stripe button → Project shows again. Then `remote-dev-server.sh stop` while the client is connected.

The backend's own file, written at 01:28:26:

```
<window_info content_ui="combo" id="Project" order="0" weight="0.11464286" />            ← no visible="true"
<window_info id="Commit" order="1" weight="0.24964285" />
<window_info active="true" anchor="bottom" id="Terminal" order="3" visible="true" weight="0.19350001" />
```

That is the same as Ideate: Project is not visible in the backend's file. Its weight, 160.5 / 1400, is a share of the client's 1400-wide window, as row 72 expects.

### What JetBrains Client sent (rd trace, `protocol.SEND`, all of the tool-window lines)

| Time | Property | Value |
|---|---|---|
| 01:28:03 | `toolWindowModel.availableToolWindows.[Commit].toolWindow.state` | `Active`, then `ActiveAndFocused` |
| 01:28:03 | `toolWindowModel.active` | `RdActiveToolWindow(toolWindowId = "Commit", contentName = null)` |
| 01:28:17 | `toolWindowModel.availableToolWindows.[Commit].toolWindow.state` | `Hidden` |
| 01:28:17 | `toolWindowModel.active` | `RdActiveToolWindow(toolWindowId = "Project", contentName = RdContentTabName(name = "Project"))` |

So JetBrains Client sends `BeToolWindow.state` only for the backend's windows (`availableToolWindows`). For a window it draws itself, such as Project, it sends only `toolWindowModel.active` (from `FrontendActiveToolWindowTracker`, via `ActiveToolWindowTracker`). `active` does not make the backend's Project visible. The file above shows that.

### Conclusion

- **`visible`:** nothing to build. Ideate already does what JetBrains Client does, and the backend's file losing Project's `visible` happens with the real client too. So it is not the missing half of row 72. IntelliJ opening the project with other windows than the client showed is the backend's behaviour with both clients.
- **`toolWindowModel.active`:** a small gap. Ideate never sends it, while JetBrains Client sends the active window's id and its selected tab name on every change. The backend uses it for the active tool window of a client (`ToolWindowModel.activeClients` lists one per client). Not built; whether to build it is a question for fable (row 85).

## Addendum (2026-12-01, 01:40 IST): row 85, `toolWindowModel.active` built

fable decided to build it, following JetBrains Client.

**JetBrains Client's rule** (bytecode, `intellij.platform.split.jar` `ActiveToolWindowTracker`):
- On every change of `UserFocusManager.currentFocus`, it sets `active`. If the focus is an `RdToolWindowFocusLocation` and `isVisible(id)` holds, the value is `RdActiveToolWindow(toolWindowId, contentTabName)`. Otherwise it is **null**, which is the case for the focus in the editor.
- `FrontendActiveToolWindowTracker.isVisible` is true except for a backend window whose `accessLevel` is `Disabled`.

**Ideate:**
- `ClientSession.setActiveToolWindow(id, contentName)` sets `solution.toolWindowModel.active`.
- `ClientScreen` sends its `activeWindow` (the window the focus is in, from row 51 (i)). The content name is the selected Project view's name for Project, for example `Project`. It is null for every other window, as the trace's Commit line shows.
- Not copied: the `accessLevel == Disabled` check. Ideate has no Disabled window to focus.

**Live check, own backend.** Ideate printed the values it sent:

| Action | Sent |
|---|---|
| ⌥F12 | `Terminal`, null |
| ⌥F12 again (focus back to the editor) | null |
| ⌘1 | `Project`, `Project` |
| ⌘1 again | null |

What the backend does with the value was not checked further. JetBrains Client sends it, and the saved file is not affected (see 01:35).

## Addendum 2026-12-01 03:46 IST: row 77, which ui.lnf.xml JetBrains Client writes

- Run: my own backend (`remote-dev-server.sh run`, its own `idea.config.path` in a scratch folder) and JetBrains Client 263.7307.200 (`jetbrains_client thinClient <link>`) on the Mac. In the client: Settings, search "remember size", tick "Remember size for each tool window", OK.
- Result: only the **frontend's** file changed: `~/Library/Application Support/JetBrains/IntelliJIdea2026.3/options/ui.lnf.xml` gained `<option name="REMEMBER_SIZE_FOR_EACH_TOOL_WINDOW_NEW_UI" value="true" />` in `UISettings`. The backend's `<config>/options/ui.lnf.xml` stayed the same. The client's per-process folder (`~/Library/Caches/JetBrains/IntelliJIdea2026.3/frontend/per_process_config_0/options`) holds only `applicationLibraries.xml`, `jdk.table.xml` and `path.macros.xml`; its `idea.config.path` points there, but app-level settings such as `UISettings` are saved to the IDE's own config folder.
- So Ideate is right to read `<root>/options/ui.lnf.xml` with root `IntelliJIdea2026.3` (the folder that holds `projects/`). Row 77 is done; no code change.
- Caution for later runs: JetBrains Client of this install shares the user's `IntelliJIdea2026.3` folder. Pressing OK in Settings rewrote several files there (`other.xml`, `jdk.table.xml`, `applicationLibraries.xml`, …). I unticked the box again and the user's `ui.lnf.xml` is byte for byte as before. A test that changes client settings needs the client started with a copied config folder.

## Addendum 2026-12-01 03:47 IST: incident, my JetBrains Client runs wrote into the user's IntelliJ settings

- What happened: every JetBrains Client I started tonight on the Mac (`jetbrains_client thinClient <link>` with no config flags) used the user's own `~/Library/Application Support/JetBrains/IntelliJIdea2026.3` for app settings. Five runs, all mine (each log under `~/Library/Logs/JetBrains/IntelliJIdea2026.3/frontend/2026-12-01_at_*` names port 5994): 01:27:04–01:28:35, 03:22:01–03:23:06, 03:23:07–03:23:22, 03:23:50–03:37:33 (row 74 step 8), 03:42:22–03:45:56 (row 77). The user's own IntelliJ was not running (its idea.log was last written at 00:58).
- Files under that folder with a modification time from 01:27:00 to 03:47:30, names, sizes and times only (`find -newermt`); contents not opened:

| Time (IST) | Size | File, under `IntelliJIdea2026.3/` | Run | Known state |
|---|---|---|---|---|
| 01:28:26 | 273 | `projects/291d6041…/.idea/inspectionProfiles/Project_Default.xml` | client 01:27:04–01:28:35 | no copy from before; cannot vouch |
| 01:28:29 | 1377 | `options/filetypes.xml` | client 01:27:04–01:28:35 | no copy from before; cannot vouch |
| 01:37:41 | 98 | `projects/a29a978d…/.idea/workspace.xml` | none of mine running | not written by my clients (no client ran 01:28:35–03:22:01); source unknown |
| 01:38:11 | 572 | `workspace/3l9st0RKxs542kShaCHdmt6eqGh.xml` | none of mine running | same: source unknown |
| 01:59:40 | 98 | `projects/b2080e69…/.idea/workspace.xml` | none of mine running | same: source unknown |
| 03:22:34 | 475 | `workspace/3nsHjLhmyVhhK6KvsoFn189V88x.xml` | client 03:22:01–03:23:06 | no copy from before; cannot vouch |
| 03:32:48 | 10316 | `options/features.usage.statistics.xml` | client 03:23:50–03:37:33 (step 8) | no copy from before; cannot vouch |
| 03:32:48 | 12621 | `options/trusted-paths.xml` | same | cannot vouch (may now list the be33 scratch project as trusted) |
| 03:32:48 | 13506 | `options/dataSources.local.xml` | same | cannot vouch |
| 03:32:48 | 160367 | `options/actionSummary.xml` | same | cannot vouch (action use counts) |
| 03:32:48 | 268219 | `options/KeyPromoterXStatistic.xml` | same | cannot vouch (plugin statistics) |
| 03:32:48 | 3317 | `options/airRecentProjectDirectories.xml` | same | cannot vouch |
| 03:32:48 | 744 | `options/find.xml` | same | cannot vouch (find history: my Find Action queries) |
| 03:32:48 | 7562 | `options/inline.factors.completion.xml` | same | cannot vouch |
| 03:36:49 | 5923 | `options/debugger.xml` | same | cannot vouch |
| 03:42:23 | 166 | `early-access-registry.txt` | client 03:42:22–03:45:56 (row 77) | written at client start; cannot vouch |
| 03:43:51 | 1051 | `projects/291d6041…/.idea/workspace.xml` | same, first Settings OK | cannot vouch |
| 03:43:51 | 4 | `projects/291d6041…/.idea/.name` | same | cannot vouch |
| 03:43:51 | 106426 | `options/other.xml` | same | cannot vouch |
| 03:43:51 | 21576 | `options/pluginUpdateSources.xml` | same | cannot vouch |
| 03:43:51 | 23730 | `keymaps/macOS copy.xml` | same | same bytes as `settingsSync/keymaps/macOS copy.xml` (Nov 18 copy); very likely unchanged |
| 03:43:51 | 26032 | `options/applicationLibraries.xml` | same | cannot vouch |
| 03:43:51 | 317339 | `options/jdk.table.xml` | same | cannot vouch |
| 03:43:51 | 7698 | `options/frontendRecentProjects.xml` | same | cannot vouch (likely lists the be33 scratch project) |
| 03:44:38 | 274 | `options/ui.lnf.xml` | same, second Settings OK | **changed back**: copied at 03:41:53 before the client started; now the same bytes (`diff` empty, SHA-256 `7105d593…` before and after) |
| 03:44:38 | 10433 | `options/dataSources.xml` | same | same bytes as `settingsSync/options/dataSources.xml`; very likely unchanged |
| 03:44:38 | 1480 | `options/databaseDrivers.xml` | same | same bytes as the settingsSync copy; very likely unchanged |
| 03:44:38 | 512 | `options/usage.statistics.xml` | same | cannot vouch |
| 03:44:38 | 7561 | `workspace/3oPTrWtmiwGlfklgbV7ErWwC2W7.xml` | same | cannot vouch |
| 03:44:56 | 7520 | `settingsSync/.git/index` | same | git index refresh; the settingsSync repo has no new commit (last 2026-11-18) and its tree is clean |

- Only `ui.lnf.xml` had a copy from before. Nothing else in the folder was repaired or reverted. Pending row 94 asks the user to check.
- Rule from now on (fable): a JetBrains Client starts only with its own `-Didea.config.path`, `-Didea.system.path`, `-Didea.log.path` and `-Didea.plugins.path` through `IJ_JAVA_OPTIONS`. Before clicking anything in its Settings, check the config path in its log. A check that needs the shared folder is parked for the user.

## Addendum (2026-12-03, 13:21 IST): row 72 live check, the 30 px widths

The user's IntelliJ opened xtool with its left and bottom panes at their smallest width (2026-12-03, 12:05 IST). The values come from xtool's `layoutV2`, printed by the user:

| Window | Saved value | Decoded `(px + 0.5) / total` |
|---|---|---|
| Project, Commit, `unified_weights left` | 0.017650463 | 30.5 / 1728 |
| Version Control, `unified_weights bottom` | 0.02813653 | 30.5 / 1084 |

1728 is the user's screen width, so the backend's frame had a real size (the frameSize fix, a6db8e6 / 988c6c6, works). The panes themselves were saved at 30 px.

Fable asked for a live check of four cases. It ran on ui's own backend (port 5999, vcs-demo, settings in the scratch folder r66-live/config) with Ideate at 4ee3c83. The layout file was moved aside before each case, and the backend was stopped with `remote-dev-server.sh stop`. The file was written on every stop.

| Case | Project | Commit | Version Control |
|---|---|---|---|
| 1: Ideate 1728 × 1084, Commit and Git opened | 258.5 / 1728 | 432.5 / 1728 | 357.5 / 1084 |
| 2: 1200 × 800, panes opened, then 1728 × 1084 | 258.5 / 1200 | 300.5 / 1200 | 264.5 / 1084 |
| 2b: green zoom button (the agent's click did nothing; window stayed 1200 × 800) | 258.5 / 1200 | default 0.25 | 264.5 / 800 |
| 3: 1728, then 900 × 500 (COMPACT), then 1728 | 258.5 / 1728 | 0.25 | 264.5 / 1084 |
| 4a: 1728, Hide clicked on Project and Git | 258.5 / 1728, still `visible="true"` | 0.25 | 264.5 / 1084, closed |
| 4b: 900 × 500 COMPACT from the start, panes opened there | 258.5 / 1200 | 0.25 | 264.5 / 800 |

So none of the four cases gives 30 px, and JetBrains Client was not run.

The file that was there before the check did have it. It was saved 2026-12-03 01:16 IST by the same backend. Port 5999 is ui's, so this was most likely one of ui's row 155 (gutter) runs; what that run did with the window is not recorded:

| Window | Saved value | Decoded |
|---|---|---|
| Project, Database, `left`, `right` | 0.025416667 | 30.5 / 1200 |
| Version Control, `bottom` | 0.054375 | 43.5 / 800 |
| Terminal | 0.038125 | 30.5 / 800 |

So the bug also happens with a 1200 × 800 frame, and every pane open at that time is saved at stripe size.

Seen on the way, not explained:

- **Mixed totals in case 2:** after the resize, only the visible bottom pane was saved against the new size (1084); the left panes kept 1200. The backend seems to recompute a weight only for a pane that is shown or resized.
- **Case 4b total:** the saved total is 1200 × 800, though that run only sent sizes 800 × 650 and up. The backend's own settings may keep the frame size of an earlier run (not checked).
- **The implementer's guess is wrong:** it suspected `ClientSession.setFrameSize` drops a size sent before `solution` exists. The size is sent again when the solution arrives (`frameSize?.let(frame.frameSize::set)`, ClientSession.kt ~2732).
- **Case 4a:** Hide on Project in Ideate left Project `visible="true"` on the backend; Version Control did close. This matches the older note in row 72 that the backend's Project state is not kept in step.
- **backend.out:** one `Illegal scheduler for current action, must be EdtScheduler` from `RdMap.remove` on a `DefaultDispatcher` thread.

Still open: what puts the panes at stripe width before the stop. Candidates not tried yet:
- the PORTRAIT layout with panes open;
- the window minimised or hidden at the stop;
- the app quit or disconnected before `stop`;
- a long session with editors and gutter clicks, as the 01:16 run had.

Nothing was changed in code. The results and saved files are in the scratch folder r72-live (`case<N>-before.xml`, `case<N>-after.xml`, `prior-layout.txt`).

## Addendum (2026-12-03, 13:27 IST): row 72 case 5, the panes shrink on every restart

Fable's case 5: start the backend with a saved layout file in place. It ran on ui's backend (5999, vcs-demo) with Ideate at 1728 × 1084. Each weight is `(px + 0.5) / total`.

| File | Left (Project) | Bottom (Version Control) |
|---|---|---|
| a: no file at the start, panes opened, stop | 258.5 / 1728 | 264.5 / 1084 |
| b: started with a's file, no tool window touched, 30 s, stop | 154.5 / 1728 | 189.5 / 1084 |
| c: a's file again, Project hidden and shown once | 154.5 / 1728 | 189.5 / 1084 (same as b) |
| b2: started with b's file (extra run) | 92.5 / 1728 | 136.5 / 1084 |

Each restart multiplies the left pane by about 0.6 and the bottom by about 0.72. This fits a backend frame of about 1033 × 777 before Ideate's size arrives:
- In that frame, a's left weight is 0.1495949 × 1033 ≈ 154 px.
- When the 1728 × 1084 frame size comes, the backend keeps the 154 px.
- At the stop, it saves the 154 px as a share of 1728.

A few more restarts reach the smallest pane size, 30 px at the sides. That matches the user's file (30.5 / 1728, 30.5 / 1084) and ui's 01:16 file. It also explains why the user's file has IntelliJ's own good values in its second, older layout. Cases 1 to 4 never showed it, because each started with no file.

Order of events in b, from three local `println` lines (not committed):

| Time | Event |
|---|---|
| 13:24:12.700 | The project's solution arrives; the resend at ClientSession ~2732 has `frameSize` null, so nothing is sent |
| 13:24:13.078 | The first tool window state arrives from the backend |
| 13:24:13.723 | The first `setFrameSize`, 1200 × 800 (the window size kept in the scratch ideate-data from an earlier case) |
| 13:24:15.222 | `setFrameSize` 1728 × 1084, after the agent's resize |

So the backend lays out the saved panes about 0.65 s before Ideate sends any frame size. Ideate sends no size until its window reports one after the session is up.

JetBrains Client was not run, because no single run reached 30 px. Whether JetBrains Client avoids this by sending its size before the project's tool windows are restored is not checked; that is the next comparison. No code was changed.

## Addendum (2026-12-03, 13:30 IST): row 72, JetBrains Client shrinks the panes the same way

Fable's comparison ran on ui's backend (5999, vcs-demo) with JetBrains Client 263.7307.200, using its own config, system, log and plugins folders in scratch r72-live/jbc-*. It started from case 5's good file. The client connected at 1400 × 1000 and was set to 1728 × 1084 a few seconds later with System Events. Nothing else was touched; after 30 s the backend was stopped with `remote-dev-server.sh stop`, then started again from the file it left.

| Start | Left (Project) | Bottom (Version Control) |
|---|---|---|
| Good file (case 5a) | 258.5 / 1728 | 264.5 / 1084 |
| After the 1st JetBrains Client run | 154.5 / 1728 | 189.5 / 1084 |
| After the 2nd | 92.5 / 1728 | 136.5 / 1084 |

These are Ideate's case 5b and b2 numbers to the last digit. The client's 1400 × 1000 at connect made no difference either, so the pixel widths are fixed when the backend restores the saved layout into its own frame (about 1033 × 777, inferred from the factors 0.598 and 0.717; the backend's idea.log has no line that states it). So this is the backend's behaviour with every client whose window is larger than that frame, not something Ideate sends or leaves out. The protocol trace (fable's step 2) was not needed and was not taken. No code was changed; the files are in scratch r72-live (`jbc1.xml`, `jbc2.xml`).

## Addendum (2026-12-03, 13:36 IST): row 72, with no frame size sent the panes shrink once and then hold

Fable's check: does the shrink stop when the client sends no frame size? In a scratch worktree only (not committed), `ClientSession.setFrameSize` kept storing the size but no longer set `ideFrameSynchronizerModel.frameSize`, and the resend when the solution arrives was dropped. `frameLocation` and the focus event stayed. Three backend restarts in a row from case 5's good file, Ideate at 1728 × 1084, nothing touched, 30 s, `remote-dev-server.sh stop` (ui's backend on 5999):

| After | Left (Project) | Bottom (Version Control) | Layout file |
|---|---|---|---|
| Start (case 5a) | 258.5 / 1728 | 264.5 / 1084 | — |
| Stop 1 | 154.5 / 1034 | 189.5 / 778 | written |
| Stop 2 | 154.5 / 1034 | 189.5 / 778 | not rewritten |
| Stop 3 | 154.5 / 1034 | 189.5 / 778 | not rewritten |

So the backend's off-screen frame is 1034 × 778 (only 154.5 / 1034 and 189.5 / 778 come out as whole pixels plus 0.5). Without a frame size from the client, a restore puts the saved share back as the same pixels and the stop saves the same share, so nothing drifts after the first stop. The first stop still turns 258.5 px into 154.5 px, because the share was saved against 1728 and restored against 1034. In IntelliJ on a 1728 wide screen the share 0.1494 is about 258 px, as before.

Where the backend's stored frame size is kept, in its own settings folder:
- `options/window.state.xml`: `<component name="WindowManager"><frame x= y= width= height=/>`.
- `options/recentProjects.xml`: the project entry's `<frame …/>`.
Each stop writes the frame the backend last had. While Ideate sent a size, that size was stored, which is where case 4b's 1200 × 800 came from. Even with 1728 × 1084 stored, the first run here laid the panes out at 1034 × 778, so the stored frame does not seem to set the off-screen frame's size before a client sends one. Other entries in the same file: 1004 × 728 (another project), 1400 × 1000 (IdeaHome).

For the choice (fable's, then the user's):
- **No frame size sent (as before a6db8e6):** shares stay stable from the second restart on. But they are shares of 1034 × 778, not of the client's window. a6db8e6 added the size for the 1004-wide frame and the 0 px Commit in the first part of this row.
- **Sending it, as JetBrains Client does:** shrinks the panes on every restart, for both clients.

No code was pushed.

## Addendum (2026-12-03, 13:52 IST): the user's decision for row 72, Ideate stops sending its window size

The user reproduced the shrink with only IntelliJ, its backend and JetBrains Client ("You are right, it became
thinner") and chose option 1 of three: Ideate sends no `ideFrameSynchronizerModel.frameSize` any more. This takes
back the sending part of option A (a6db8e6, 988c6c6); `frameLocation` and the focus event stay. The other two
options were: keep sending (the same as JetBrains Client, shrink included), or give the local backend its own
settings folder. Because JetBrains Client does send the size, this is a deliberate deviation and is written up as
D1 in the new `docs/deviations.md`, where every deviation goes from now on. To build (ui): remove the two
`frameSize` sets, keep a test that no size is sent, name D1 in a code comment.

## Addendum (2026-12-03, 13:59 IST): D1 built, Ideate sends no frame size

Deviation D1 (`docs/deviations.md`) is built. `ClientSession` no longer sets
`ideFrameSynchronizerModel.frameSize`: `setFrameSize`, the `frameSize` field, the resend where the solution
arrives and the caller in `ClientScreen` are gone. `frameLocation` (0, 0) and the focus `transferEvent` stay. The
code where the solution arrives names D1 in a comment.

Live check (backend on 5999 with its own settings folder, Ideate at 1728 × 1084, nothing touched for 30 s, then
`remote-dev-server.sh stop`; three restarts in a row, the first from a layout of left 258.5 / 1728 and bottom
264.5 / 1084). Weights are (px + 0.5) / total:

| Stop | Project, unified left | Version Control, unified bottom |
|---|---|---|
| 1 | 0.14941972 = 154.5 / 1034 | 0.24357326 = 189.5 / 778 |
| 2 | 0.14941972 = 154.5 / 1034 | 0.24357326 = 189.5 / 778 |
| 3 | 0.14941972 = 154.5 / 1034 | 0.24357326 = 189.5 / 778 |

The panes shrink once (to the backend's own 1034 × 778 frame, saved in `window.state.xml` and `recentProjects.xml`)
and then hold; the layout file was written only by the first stop.

No test: the only seam is a `ClientSession` built without a backend, which never gets a solution or an
`ideFrameSynchronizerModel`, so a test there would pass with or without the change.

Tests: `:compose:jvmTest` 593 total, 589 passed, 4 skipped, 0 failed; `:desktop:test` 64 total, 49 passed,
15 skipped, 0 failed. `spotlessCheck` (compose, desktop, android) and `:android:compileDebugKotlin` pass.

## Addendum (2026-12-16 11:32 IST): issue 268 checked again on main 5c684ced, with D1 in place

Own backend (IntelliJ IDEA 263.7307.200 on 6021, its own scratch config, system, log and plugins folders, a git
project with one changed file). One Ideate desktop session per start at 1728 × 1084, held for 20 s, then
`remote-dev-server.sh stop <project>` while it is still connected (the way ShellHost.stop ends a session). The
driver is a scratch `ToolWindowLayoutLiveTest` (not committed; copy in JBR/briefs/268-ToolWindowLayoutLiveTest.kt).
The user's IntelliJIdea2026.3 folder was not opened. Weights are (px + 0.5) / total.

| Start | Layout before | What the session did | Left (Commit, `unified left`) | Bottom (Version Control) |
|---|---|---|---|---|
| 1 | none (fresh) | clicked Commit and Git | 0.250498 = 251.5 / 1004 | 0.33035713 = 240.5 / 728 |
| 2 | from 1 | nothing | 0.250498 | 0.33035713 |
| 3 | from 2 | nothing | 0.250498 | 0.33035713 |
| 4 | from 3 | nothing | 0.250498 | 0.33035713 |
| 5 | 4, weights set to IntelliJ's own values from the report (0.2092014 left, 0.39160517 bottom) | nothing | 0.20966136 = 210.5 / 1004 | 0.3921703 = 285.5 / 728 |
| 6 | from 5 | nothing | 0.20966136 | 0.3921703 |

The backend's frame stays 1004 × 728 (`options/window.state.xml` and `recentProjects.xml` both say so), and every
share survives the restarts, changed only by rounding to whole pixels. IntelliJ on a 1728 wide screen would open
the left pane at about 0.21 × 1728 = 362 px, not at its smallest. So with D1 (9f953a3) the shrink of the report does
not come back. The 30 px case was the per-restart shrink while a frame size was sent (addenda of 2026-12-03 13:27
to 13:36), which D1 removed.

Seen again, not a width problem: the left top place keeps the window the session showed last (here Commit), so
`Project` is saved without `visible="true"` and IntelliJ opens with Commit in that place. IntelliJ does the same
when Commit is the last window shown there.

## Addendum (2026-12-16 11:40 IST): the Compose snapshot error in the 268 driver is the test's, not Ideate's

The scratch `ToolWindowLayoutLiveTest` failed 2 of 11 runs (the layout was saved anyway) with
`IllegalStateException: Reading a state that was created after the snapshot was taken or in a snapshot that has
not yet been applied`, from `LafManager.getCurrentTheme` (UiTheme.kt:303) ← `Islands.color` ←
`Islands.getWindowBackground` ← `ClientScreen` (ClientScreen.kt:328). `LafManager.currentTheme` is a
`mutableStateOf` in a global object, so its state record is made when the object is first touched. The test never
touches `LafManager` before `setContent`, so the object is made inside a composition snapshot, and a read from
another snapshot can fail. The apps can't get there: desktop `Main.kt` (line 114) and Android `MainActivity` (line
91) call `LafManager.loadState` before any composition, so the record is made in the global snapshot. A live test
that wants to avoid it can do the same (`LafManager.loadState` or any `LafManager` read) before `setContent`.
No issue opened.

## Addendum (2026-12-16 11:42 IST): issue 289 (row 110), test runs no longer write the user's IntelliJ settings

Checked on main 67c23243:

| Run | `ideate.jetbrains.config` | Where tabs and layout go |
|---|---|---|
| `./gradlew :desktop:run`, `hotRun*`, `:desktop:test` (build script `useScratchFolders`, row 111) | `desktop/build/agent-jetbrains-config`, or `-PjetbrainsConfig=<folder>` | only that folder |
| The packaged app | not set | the first product folder under `~/Library/Application Support/JetBrains` (newest first) that has JetBrains Client's `projects/`, the same file JetBrains Client writes; else `~/.ideate/jetbrains` |

`DataFolderTest.agentAndTestRunsDefaultToBuildFolders` already checks that every test run gets the property.
New: `DataFolderTest.aGivenJetBrainsConfigFolderIsTheOnlyOneWritten` makes a home with
`IntelliJIdea2026.3/projects`, saves a tab through `jetBrainsWorkspace(dataFolder, override, home)` (now internal,
with the override and home as parameters, as `dataFolder` has) and checks the file lands in the given folder and
nothing new appears in the product folder. It fails with the override ignored.

The packaged app still shares JetBrains Client's file (option A of the row). That is what JetBrains Client itself
does, so it is not a deviation; B or C would be one and needs the user.

## Addendum (2026-12-23 08:05 IST): Remove from Sidebar (issue 483)

Every tool window's ⋮ menu, and a terminal tab's menu, now ends with a separator and Remove from Sidebar, as
`ToolWindowImpl.GearActionGroup.getChildren` does after `ResizeActionGroup` (`RemoveStripeButtonAction`).

| Step | IntelliJ (`ToolWindowManagerImpl`) | Ideate |
|---|---|---|
| Remove from Sidebar | `hideToolWindow(id, removeFromStripe = true)`: the window closes, its button goes, `isShowStripeButton = false` | `closeWindow`, then `SavedLayout.removedFromSidebar`; the window is listed under ⋯ |
| Saved | `<window_info id="Project" … show_stripe_button="false" />` | the same attribute, in `JetBrainsWorkspace.saveLayout` |
| Shown again, e.g. from ⋯ | `isShowStripeButton = true`, the attribute is left out (true is the default) | `SavedLayout.shown`, the attribute is removed |

`show_stripe_button` was only read before, so a button hidden in JetBrains Client also stayed hidden in its file after
Ideate had shown the window. `saveLayout` now writes both ways.

Checked in the desktop app on a 263.7307.200 backend with the Project window, open when the layout was read: the
button went and Project stood under ⋯, the file had `show_stripe_button="false"`; picked under ⋯, the button came
back and the attribute was gone. Not checked by hand: a restart with a removed button, and Android.
Tests: `SavedLayoutTest.aRemovedButtonIsSavedUntilTheWindowIsShownAgain`,
`ToolWindowButtonsTest.aWindowRemovedFromTheSidebarGoesUnderMore`, `theWindowMenuEndsWithRemoveFromSidebar`.

## Addendum (2026-12-23 08:09 IST): restart with a removed button (issue 483)

Checked in the desktop app: started on a layout file with `<window_info id="Project" order="-1" weight="0.33"
show_stripe_button="false" />` (the entry as Ideate writes it, set by hand for this check), the bar had no Project
button and the attribute stayed in the file. Android is still not checked.

## Addendum (2026-12-23 08:33 IST): the first save writes IntelliJ's default layout (issue 505)

JetBrains Client loads its default layout only when a project's file has no `window_info`
(`ToolWindowManagerStateImpl.loadState`, `noStateLoaded`). With at least one, a bundled window that isn't listed gets no
stripe button (`isButtonNeeded`), and a missing `content_ui` means tabs. Ideate wrote only the windows it had touched:

| File after Ideate's first save | JetBrains Client then shows |
|---|---|
| before: `<window_info id="Project" order="-1" weight="0.33" />` alone | Project's views as tabs; on the bars only Air, Project and ⋯; no right bar |
| now: the 13 windows of `addPlatformDefaultsV2`, e.g. `<window_info content_ui="combo" id="Project" order="0" weight="0.25" />` | Project as a combo and all usual buttons |

`JetBrainsWorkspace.saveLayout` writes the 13 only into a file without a `window_info`; a file that has some keeps
them. The user's own default layout isn't used yet (issue 507).

**Files the old build wrote are not repaired by Ideate.** In JetBrains Client, Window > Layouts > Restore Default
Layout repairs one, once per project. Checked live in JetBrains Client 263.7307.200 with its own config folder:

1. A project first opened in Ideate with the fix: Project as a combo, all usual buttons.
2. A file from the old build: after Restore Default Layout every button was back and Project was closed. Closing the
   project saved 32 windows; opened again, it still had all buttons and Project as a combo.
3. Ideate then opened that project and saved: all 32 were still there; only Project's own line changed (`visible`,
   `weight`), because it was opened.

## Addendum (2026-12-23 09:59 IST): a header's tabs use the hidden buttons' room (issue 515)

Measured in JetBrains Client 263.7307.200 with the inspector: Project with Group Tabs off, header 344 wide, the
first tab at x 4. Rules from `TabContentLayout.layout`, `ToolWindowHeader` and
`InternalDecoratorImpl.updateActiveAndHoverState`.

| | Pointer elsewhere | Pointer over the window |
|---|---|---|
| Room of the buttons | 0 | 209 (insets 12 and 8; six buttons of 26; separator 7), at x 135 |
| Tabs shown | Project 67, Packages 84, Project Files 99, Production 90 of its 91 | Project 67 |
| First button | none | Show Hidden Tabs, 26 × 24, `chevronDownLarge` |

- While the tabs don't fit, the first one goes, unless it is the selected one; then the last one goes. Each counts
  1 more than its width, which is why Production loses 1. A tab cut short ends in "…".
- Only left and right windows give the hidden buttons' room to the tabs. A window at the bottom keeps it.
- Show Hidden Tabs opens a list of the hidden tabs, first row selected, 6 after the last shown tab and under the
  header. A row selects its tab. The buttons stay while the list is open.

In Ideate: `headerTabWidths` and `HeaderTabRow` (`HeaderTabs.kt`), used by every header with tabs and by the
Terminal's; `ToolWindowPanel` leaves the buttons out at alpha 0. The row no longer scrolls sideways.

The list first opened at the window's top left: on the desktop a popup of a layout without a size got the anchor
0, 0, because `boundsInWindow` is empty for it. `popupAnchor` (`WindowPopupHost.kt`) uses its position now.

Checked live on macOS: header 367 wide, all three states, choosing Scratches and Consoles, and the Terminal at the
bottom with one tab. Not checked live: a Terminal with more tabs than fit, a right window, Android.

## Addendum 2026-12-23 12:20 IST: dragging the buttons (issue 536), measured

JetBrains Client 263.7307.200 on a Mac backend, scale 2, read with intellij-inspector:

| What | Value |
|---|---|
| Left and right bar | 38 wide: 37 and a 1 wide line towards the islands |
| Stripe button | 37 × 40 |
| Separator between a side's two halves | 11 high |
| ⋯ | 37 × 40, under the left bar's second half |
| Bottom group on the left bar, from the top | Services 0, Terminal 40, Problems 80, Version Control 120 |

**The bottom group is reversed.** Its first window (order 0, Version Control) is the lowest
(`AbstractDroppableStripe.createButtonLayoutComparator`: users read it from the bottom up, and a new
button must not move the others). Ideate had it on top. Now `ToolWindowBar` reverses the groups at
the foot of a vertical bar. The phone's one bar has no foot, so its order stays.

**The order is saved.** Ideate read `order` but never wrote a changed one. `SavedLayout.moved` now
does what `DesktopLayout.setAnchor` and `normalizeOrder` do, for Move To and for the drag to come.

Theme colours for the drag (dark, `UIManager`):

| Key | Colour |
|---|---|
| `ToolWindow.Button.DragAndDrop.buttonDropBackground` | `#803671E5` |
| `ToolWindow.Button.DragAndDrop.buttonDropBorderColor` | `#FF3871E1` |
| `ToolWindow.Button.DragAndDrop.buttonFloatingBackground` | `#FF40434A` |
| `ToolWindow.DragAndDrop.areaBackground` | `#4D366ACF` |
| `ToolWindow.DragAndDrop.hintBackground` | `#1A366ACF` |
| `ToolWindow.Stripe.DragAndDrop.separatorColor` | `#FF3871E1` |
| `ToolWindow.Stripe.separatorColor` | `#21FFFFFF` |

Not measured: a drag itself. The inspector cannot drag, so its picture and gaps come from the source
(`ToolWindowDragHelper`, `AbstractDroppableStripe`).

**Found live, and fixed with it:**

- A window the backend does not list now (Commit without version control) kept its old `order` in the
  file when a move shifted it, so two windows had the same one. The save now writes it too.
- After a restart with Project at left bottom, Move To, Left Top left it open at its old place, and
  its button then opened it a second time. Compose had kept the menu's click handler with the first
  `ToolWindow` copy (left top), because two copies are equal by id. `ToolWindowState` now goes by id,
  and the actions look up the window's current place (`current` in `ClientScreen`).

## Addendum 2026-12-23 12:52 IST: dragging a button with the mouse (issue 536, part 1)

`ToolWindowDrop.kt` is the arithmetic, `ToolWindowDrag.kt` the mouse handling and the picture. A drop
calls the same `moveWindow` as Move To, and then shows the window (`finishDrop`).

Taken from the source of 263.7307.200, because the inspector cannot drag:

| What | Value | Where |
|---|---|---|
| Distance before a drag starts | 7 | `MouseDragHelper.DRAG_START_DEADZONE` |
| Picture | the button without its icon padding, opacity .85 | `ToolWindowDragHelper.THUMB_OPACITY`, `createStripeButtonDragImage` |
| "Move To Left Top" | 10 beside the picture, right of it for the left places, else left | `ToolWindowDragHelper`, `getDropTooltipTitle` |
| A button gives way | while the dragged button starts before its middle | `AbstractDroppableStripe.recomputeBounds` |
| Separator | 11 high, a line 24 wide; blue while a half is empty | `StripeButtonSeparator` |
| An empty half | a dashed 30 × 30 box, dashes 4 and 4 | `AbstractDroppableStripe.paintComponent` |
| Side area with nothing open | 350 wide, its upper and lower half | `StripeV2.getFirstVisibleToolWindowSize` |
| Bottom area with nothing open | a quarter of the panes, at least 200 high, its left and right half | `getToolWindowDropAreaBounds` |
| Over the bar | upper half: the side; below: the bottom group, up to its buttons + 40 or 350 | `StripeV2.containsPoint` |
| Areas that overlap | the window's own side first, then left, bottom, right | `ToolWindowPaneNewButtonManager.getStripeFor` |

- The foot is drawn from the bottom up, so the button above the gap is the next one in the order.
  Example: Terminal dropped between Problems and Version Control is saved as Version Control 0,
  Problems 1, Terminal 2.
- Outside every target, and with Escape, the button goes back and nothing is saved (D35).
- The phone layouts have only their bars as targets.
- Checked live on a Mac: Terminal within the foot, Structure from the left bar to the lower right
  pane, Project let go over the editor. The saved file was right each time. Not checked live: the
  phone layouts, and the look during the drag, which a stored test picture shows.
- Not in this part: the drag by a window's header, ⋯ (part 2) and touch (part 3).

## Addendum 2026-12-23 12:56 IST: dragging a window by its header, and ⋯ (issue 536, part 2)

From the source of 263.7307.200 (`ToolWindowDragHelper`), not measured:

| What | Value | Where |
|---|---|---|
| Drag by the header | on by default | advanced setting `ide.tool.window.header.dnd` |
| Distance before it starts | 7 | registry `ide.new.tool.window.start.drag.deadzone` |
| Where the pointer holds the picture | a quarter of its width and height | `startDrag`, `initialOffset` |
| ⋯: target | the left or right third of the window, by the half the pointer is in | `relocate` |
| ⋯: its room on the bar | stays, empty, during the drag | `MoreSquareStripeButton.paint` |
| ⋯: saved as | `<moreButton side="right" />` in the `ToolWindowManager` component, none for left | `ToolWindowManagerStateImpl` |

- The header's buttons and tabs, and Project's view drop-down, take their own press, so a drag
  starts on the title or the free room.
- A window let go on its own place keeps its spot among the buttons.
- ⋯ is only dragged between the two bars, so not on the phone layouts' one bar. There it keeps its
  place, whatever side the file has. It is no target for other buttons in IntelliJ either.
- Not done: IntelliJ leaves the top 14 of a bottom window's header to resizing
  (`ide.new.tool.window.resize.area.height`); Ideate resizes on the line above the header. The
  "Move to Right" menu on ⋯ (`MoreSquareStripeButton.createPopupGroup`).
- For a drop on the panes the gap opens on the bar as well (`processDropButton`), which part 1 left
  out. The window becomes the last of its new group. In IntelliJ the pointer's height decides there
  too (`recomputeBounds` moves the button's rectangle into the stripe); Ideate doesn't copy that.
- Checked live on a Mac, light and dark: Structure by its header to the lower left, ⋯ to the right
  bar, its menu there (it opens to the left), Project by its button to the lower right and by its
  header into the foot, Database from the right bar to the upper left. The saved file and the state
  after a restart were right. Not checked live: the phone layouts.

## Addendum 2026-12-23 13:28 IST: the menu of a bar button, and dragging by touch (issue 536, part 3)

From the source of 263.7307.200, not measured:

| Button | Menu | Where |
|---|---|---|
| a window's | Hide (takes the button off the bar too), Move To, Show Tool Window Names | `createPopupGroup` in `SquareStripeButton.kt` |
| ⋯ | "Move to Right Side", or Left | `MoreSquareStripeButton.createPopupGroup` |

- Ideate had no menu on these buttons. Show Tool Window Names is left out (issue 557).
- By touch: D37 in `docs/deviations.md`. The drag starts past the touch slop, counted from where the
  finger went down.
- The second finger is seen by the drag's overlay, which covers the screen: the bar gets only the
  fingers that go down on it. Compose tells a touch the system took away as a release that is
  already consumed; that ends the drag without a drop.
- On the phone layouts' one bar ⋯ has no menu, as it can't move there.
- Checked on an Android emulator (API 34). Phone upright: a long press on Project opens the menu and
  it stays after lifting; Project from the screen's edge to the right group (Android's Back gesture
  doesn't take a finger that was held first); Home during a drag puts the button back. Tablet size:
  Structure into the lower left area, ⋯ to the right bar, and its menu.
- `adb shell input motionevent` can't test this at the screen's edge: each call has its own press
  time, so Back takes the moves. `adb shell input draganddrop x1 y1 x2 y2 6000` holds first.
- Not checked live: a second finger, and a tap on ⋯'s menu entry by finger (both have tests).

## Addendum 2026-12-23 20:54 IST: the areas keep their size when the window is resized (issue 630)

Read in the 263.7307.200 sources:

| What | IntelliJ | Where |
|---|---|---|
| Saved share → size | root pane × weight, rounded down, at least 30; once, when a side opens or its windows change | `ToolWindowPane.setWeight`, `setComponent`; `ThreeComponentsSplitter.firstSize` |
| Window resized | the sizes stay, the editor takes the difference | `ThreeComponentsSplitter.doLayout` |
| Too little room | the editor goes down to 30, then both sides shrink in proportion to their sizes, each to 30 at least; the wanted sizes stay in memory | `doLayout`, registry `ide.mainSplitter.min.size` |
| Size → saved share | (size + 0.5) / root pane, for the size on screen, so squeezed ones too | `movedOrResized`, `getAdjustedRatio` |
| When it is saved | 100 ms after the tool window's own width or height changed | `ToolWindowImpl`, `componentResized` |
| Drag, Stretch, Maximize | at least 30 for the pane, the editor keeps 30, the other side its wanted size | `Divider.clamp`, `ToolWindowPane.stretch`, `setMaximized` |
| What the size covers | the component; an island is painted 3 further in on each side (compact 2), so the gap between two islands belongs half to each | `IslandsUICustomization.paintIslandAreaRaw` |

The root pane is the whole window with the header, the side bars and the status bar. Measured in JetBrains Client
263.7307.200 in a window of 1400 × 1000 with every share at 0.33: the Project window is 462 wide (0.33 × 1400) and
Problems 330 high (0.33 × 1000); the area between the bars is 1324 × 931.

Example, compact off: a window of 1200 × 900 with every share at 0.33 gives left and right 396 (islands of 390) and
the bottom 297 (291). At 1600 × 1100 they are the same, and the editor is 736 wide instead of 336.

In Ideate:

- `PaneSizes` keeps the wanted size of each area in dp, `ThreePanes` lays them out (`ThreeComponentsSplitter`; the
  bottom area outside, left and right inside). The two halves of a side and of the bottom stay ratios (`SplitPane`).
- The shares are of the whole window now. Before, they were of the room between the bars, so an area is a little
  larger than before for the same share (0.33 in 1200: 396, before about 370), as in IntelliJ.
- The saved share follows the screen after every resize, also where IntelliJ's goes stale: D53 in
  `docs/deviations.md`. The first layout after a start changes no share.
- A side squeezed when Ideate is closed keeps the squeezed share: opened again in a large window it has that share's
  size, not the old one. The same as IntelliJ.
- A phone sideways has a size of its own (`compact`), by the same rules. The sizes of the wide layout wait while a
  phone layout shows.
- Each open project keeps its sizes while another one is shown in the same window.

Checked live on a Mac with left (split), right and bottom open: 1200 × 800 → 1600 × 1000 → 1000 × 1000 → 720 × 640
(squeezed: 396 → 307) → 1200 × 800 (396 again); a drag to 296 and then 1500 × 900; Maximize, 1300 wide, Restore
(296 again); a restart at 1200 × 800. Not checked live: the phone layouts and a turned tablet (tests only).

## Addendum (2026-12-24, 21:46 IST): Show Tool Window Names (issue 557)

Measured in JetBrains Client 263.7307.200 with the names on, compact off, and read in its source:

| | JetBrains Client | Where |
|---|---|---|
| Bar | 59 wide, 1 of it the line at its inner edge; both sides get 59 when the names are switched on | `ResizeStripeManager.applyShowNames` |
| Button | 57 high with one line of text, 71 with two: 40, a gap of 3, 14 per line. ⋯ stays 40 and has no name | measured |
| Text | the title split at its first space ("Version", "Control"), each line centred; font 13 / 1.09² = 10.94; a line too long fades out over its last 3 | `SquareStripeButtonLookHorizontalText` |
| Width by dragging | the bar's inner edge, 40 to 100 (compact 33 to 100), each side by itself; a bar without buttons keeps its own width | `ResizeStripeManager.setProportion`, `checkMinMax` |
| Menu | the last item of a button's menu; the only item in the menu of the bar's empty part. ⋯ hasn't got it | `createPopupGroup`, measured |
| Drag picture | the button without its icon padding, with the room of the name but not the name | `paintDraggingButton` |
| Saved | `SHOW_TOOL_WINDOW_NAMES`, `TOOL_WINDOW_LEFT_SIDE_CUSTOM_WIDTH`, `TOOL_WINDOW_RIGHT_SIDE_CUSTOM_WIDTH` in `options/ui.lnf.xml` | `UISettings` |

In Ideate:

- `StripeNames(left, right)` holds the two widths, e.g. `StripeNames(59, 59)`; 0 is no names. A choice made in Ideate
  is kept in its own folder (D24).
- The edge is dragged in the room between the buttons and the islands (4 dp with Islands), so that a drag that starts
  on a button still moves the button.
- With names the buttons differ in length, so a drop is computed from each button's own length
  (`BarSection.dropAt`).
- The phone's one bar at the bottom has no names and no such item: IntelliJ has no bar like it.
- IntelliJ shortens two titles ("PR" for Pull Requests, "Docs" for Documentation). The backend doesn't send the short
  ones, so Ideate shows the whole title.

## Addendum (2026-12-25, 01:52 IST): named layouts, and a new project's layout (issues 731, 507)

Window ▸ Layouts, as IntelliJ has it (`ToolWindowDefaultLayoutManager`, `CustomLayoutsActionGroup`,
`StoreNewLayoutAction`, `LayoutNameInputDialog`, `ToolWindowManagerImpl.setLayout`). Example with the layouts "Custom" and
"Review", of which "Review" is the current one:

| Row | Its submenu |
|---|---|
| Default | none; a check mark while no named layout is the current one |
| Custom | Apply, Rename, Delete… |
| ✓ Review | Restore, Save Changes, Rename, Delete… (off: the current layout can't be deleted) |
| Save Current Layout as New… | none; asks for a name |

Restore Current Layout (⇧F12) and Save Changes in Current Layout are only in Find Action, as in IntelliJ. A name isn't
blank, has at most 50 characters and isn't taken.

**Where they are kept.** `ToolWindowDefaultLayoutManager` reads the user's `options/window.layouts.xml` until something is
changed in Ideate; then all of them are in Ideate's `tool-window-layouts.json` (D86). The newest product folder that has
the file is used, once at startup, not the folder of each project's IDE. Android has no such file, so "Custom" is the
standard layout there. A file that can't be read gives the standard layout, and nothing is written until a change.

**What a layout holds**, for each window: open or not, side and half, order, bar button, Group Tabs and its weight; and a
weight for each side. Weights are shares of the window (0.25), never dp, so the zoom doesn't matter. How a window floats
isn't shown in Ideate (D35), but is kept when a layout is saved over.

**Applying one** (`showWindows` in ClientScreen, the same function that restores a project's layout):

- A window the layout doesn't list gets its standard place: Terminal goes to the bottom. One without a standard place,
  such as Documentation, closes and loses its bar button; it stays under ⋯.
- A window the backend hasn't listed yet opens when it comes.
- What Hide All Windows remembered is forgotten.
- Chosen before the project's own layout is read, it is applied after that.
- On a phone the page in front stays while a window is open there; else the editor shows. The phone's own pane width stays.
- JetBrains Client shows the same windows the next time it opens the project, because both use its `workspace/<id>.xml`.

**A project without a saved layout** starts with the current named layout, and Ideate's first save writes that one into the
project's file. A project that has a layout changes only when a layout is applied.

## Addendum (2026-12-27, 21:27 IST): the second open project never had the focus (issue 959)

With two projects open on one backend, only the first one was analysed. The second showed "Paused…" in
its editors, no errors, and an empty Structure window.

| | Before | Now |
|---|---|---|
| Open `gamma`, then `alpha` in a new window | `gamma` gets `GainedFocus`, `alpha` nothing | `gamma` gets `LostFocus`, `alpha` gets `GainedFocus` |
| The backend's log for `alpha` | `activeEditors: (0)` on every run | `activeEditors: (2)`: `alpha.iml` and `Main.java` |
| `Main.java` with `int broken = "text"` | no error, Structure empty | 1 error and 2 warnings, Structure shows `Main` with `broken` |

**Why the backend waited.** `DaemonCodeAnalyzerImpl.isInActiveProject`: with one open project every editor
counts. With two or more, an editor counts only while an active window belongs to its project. The
window becomes active through `transferEvent` (`LxWindowEvent(GainedFocus)`), which JetBrains Client sends
for each project's own frame.

**Why Ideate didn't send it.** Two faults, each with its own test:
1. The wide layout has one screen for all projects (`SlidePager` hands it on). `ReportAppFocus` ran again
   only when the focus changed, not when the project did (`ReportAppFocusTest`). It now stands in
   `EditorApp` and takes the project on screen: the old one loses the focus, the new one gains it.
2. A second project is on screen before its session has the backend's models, and the event was dropped
   then. `ClientSession` now keeps the focus and sends the event with the project (`UserFocusTest`).

Ruled out on the way: a dialog that stays modal on the backend (it was entered and left, and the event
thread was idle), and the selected tab (the backend had one for `alpha`).

Checked on the desktop with a scratch backend: open `alpha` second, go to `gamma` and back. The test app
was made to count as focused all the time, because test windows stay in the background. Not checked: Android,
a phone's sliding pages, and JetBrains Client with two projects (its behaviour is taken from the table
"What JetBrains Client sends" above). While Ideate itself is in the background, no project has the focus.

**Addendum, 2026-12-27, 22:39 IST (issue 959): Android.** On a tablet emulator a file of the second project is analysed
right after the switch, and the first project's again on the way back. A phone's sliding pages are still unchecked.

## Addendum (2026-12-28, 00:21 IST): the focus and the windows after a project switch (issue 963)

After a switch the letters were lost, or went to a Terminal. The paused debugger named in the issue has
nothing to do with it.

| Two projects, the editor focused in both | Before | Now |
|---|---|---|
| Switch, both files open since connecting | no focus: letters are lost | the editor has the focus |
| Back to a project whose Terminal is open | the Terminal takes the focus | the editor keeps it |
| Back to a project that was left in its Terminal | nothing asks for the focus | the Terminal has it |
| To a project whose Terminal is closed, from one with an open Terminal | a shell of its own starts, unseen | no shell |
| To a project saved with Debug open, not debugging now | the other project's windows stay for 5 s | its own windows at once |
| To a project that has no saved layout | it takes over the other project's windows | the standard layout |

**The focus.** JetBrains Client has a frame for each project, and `FocusManagerImpl.getLastFocusedFor(frame)`
gives the focus back to what had it. Ideate has one window: `ClientSession.lastFocused` keeps the editor or
the tool window, and `ConnectController.switchProject` calls `restoreFocus()`.

**The Terminal.** A terminal asks for the focus whenever it comes on screen. `ClientSession.isComingToFront`
stops that from the switch until the project's own windows are shown. The split cells
(`TerminalSplits`) now belong to the session: one object for all projects took each project's tabs for new ones.

**The windows (wide layout only, a phone has a screen for each project).** Until its layout is read, a project
is shown with the windows of the one before. The switch no longer waits for saved windows that the backend
doesn't list; the late restore opens them when they come.

Until then the backend isn't told which of its windows are shown: it would hear `Hidden` for a Hierarchy
window that is open in its project, and empty it (issue 880).

Tests: `ProjectFocusTest`. Checked on the desktop with two projects, with and without a paused debugger. Not
checked live: a phone or a tablet, and split terminals across a switch. An editor in a window of its own gets
no focus back, as before. A Terminal restored when a project is first opened still takes the focus (issue 970).

## Addendum (2026-12-28, 14:20 IST): a finger always sees the header's buttons (issue 732)

- IntelliJ: `InternalDecoratorImpl.updateActiveAndHoverState` shows the buttons always when
  `ide.always.show.tool.window.header.icons` is on. `ToolWindowPanel` has the same switch,
  `alwaysShowsButtons`, and `ClientScreen` turns it on while `EditorFrame.fingerPress` is true (D129).
- The header's row now has two parts: the title with its buttons and tabs, and the buttons at the end, which
  get their room first. Without tabs a long title is cut with "…". Before, it pushed the buttons out of the
  window: in a window 200 wide a title of 51 letters left Locate and Hide a width of 0.

Tests: `PhoneScreenTest` (before any press, after a click, after a tap), `HeaderTabRowTest` (the long title).

## Addendum (2026-12-28, 21:03 IST): the setting "Always show tool window header icons" (issue 1025)

- **Where it is in IntelliJ:** Settings, Advanced Settings, group Tool Windows, off by default. The client reads
  its own value (`InternalDecoratorImpl.updateActiveAndHoverState`), so nothing is asked of the backend.
- **What Ideate does:** it reads the value from the client's own `options/advancedSettings.xml` when the
  project opens, as it does for the two settings for splits
  ([editor-splits.md](editor-splits.md)). The file has the entry only when it is on:
  `<entry key="ide.always.show.tool.window.header.icons" value="true" />`.
- With it on, `ToolWindowPanel.alwaysShowsButtons` is on. Off changes nothing: with a mouse the buttons show
  while the window is hovered or active, and with a finger always (D129).
- **No page for it.** Ideate's Advanced Settings page is the one the backend draws, and it changes the
  backend's own value. A change there does not reach the client's file, here or for the splits.
- A change of the file needs a new connection.

Tests: `JetBrainsWorkspaceTest` (the file), `EditorSplitsSessionTest` (into the state), `PhoneScreenTest` (the
buttons).

## Addendum (2026-12-29, 00:13 IST): the round corners stay as they are (issue 341)

Compared pixel by pixel with JetBrains Client 263.7307.200: drawing a corner the way the client does comes no closer than
Ideate's own drawing (all differences together 7.7 against 6.0, the worst pixel 0.61 against 0.95). What differs is the
smoothing of the edge, not its shape. Nothing changes.
