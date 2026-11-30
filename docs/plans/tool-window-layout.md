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
