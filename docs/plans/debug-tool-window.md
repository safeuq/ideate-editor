# Plan: the Debug tool window (issue 508)

Drafted 2026-12-23. Nothing here is built yet. This is phase 6 of
[`terminal-and-consoles-plan.md`](../terminal-and-consoles-plan.md): Debug starts the program on the
backend today, but Ideate shows no session, no current line and no message.

Build: IntelliJ 263.7307.200. "**Seen**" means it arrived in a probe of Ideate on a backend of our own
(2026-12-23, `Main` with a breakpoint on line 5). "**Source**" means it is read from
`intellij-community-263.7307.200/platform/xdebugger-impl`, not seen on the wire. The classes under
"Console" are closed source; their calls are read from the client's bytecode.

## 1. What the probe settled

| Question | Answer |
|---|---|
| Which protocol carries the session? | Fleet RPC, package `com.intellij.platform.debugger.impl.rpc`. Ideate already calls it for breakpoints (`kernel/DebuggerKernel.kt`, `DebuggerJsonApi`) |
| Does the backend send a "Debug" tool window over rd, as it does for Run? | No. No Debug window was logged and no stripe button appeared. **The client makes the window itself** (`XDebugSessionTab.create`) |
| Where does the console come from? | rd: a text control of kind `Console`, the same as a Run console. `state.consoles` already had its text while the program was paused |
| How is that console tied to the session? | The session has `consoleViewData.remoteData.consoleId = 1`; `solution.debuggerConsoleInfoModel.consoleInfoIdsMapping[1]` is a `ConsoleInfo(executionConsoleKind, consoleTextControlId, beModel)` (bytecode; not read by Ideate yet) |
| Does the current line come over rd? | No. While paused the editor showed only the breakpoint. The client draws it |
| How does Debug start? | Only with the toolbar's backend action `Debug`. `CwmRunConfiguration.execute("Debug")` fails with `Must be DefaultRunExecutor.EXECUTOR_ID`. The KDoc of `ClientSession.runConfiguration` says `Debug` works, and the failure is not shown; both are fixed in part 0 |

## 2. Messages and who handles them

### 2.1 In order, for one run

| # | Message | Example (seen) | JetBrains Client's class |
|---|---|---|---|
| 1 | `XDebuggerManagerApi.sessions(projectId)` | `{"list":[],"currentSessionId":null,"eventFlow":"e5cg…"}`; after a reconnect `list` holds the running sessions (source) | `FrontendXDebuggerManager` |
| 2 | event `ProcessStarted(sessionDto)` | `id {"uid":9}`, `sessionName "Main"`, `sessionDataDto.id {"uid":10}`, `processHandlerDto.processHandlerId {"uid":17}`, `consoleViewData…consoleId 1` | `FrontendXDebuggerManager` makes a `FrontendXDebuggerSession` |
| 3 | `sessionDto.currentStateMessageFlow` | `"Connected to the target VM, address: '127.0.0.1:60168', transport: 'socket'"`, `"Paused"`, `"The application is running"`, `"Debug stopped"` | `FrontendXDebuggerSession` |
| 4 | `XDebugSessionTabApi.sessionTabInfo(sessionDataId)` | one `XDebuggerSessionTabInfo`: `iconId`, `forceNewDebuggerUi false`, `withFramesCustomization false`, `showTab` (Deferred), `tabLayouterDto` (Deferred); the flow stays open | `FrontendXDebuggerSession` → `XDebugSessionTab.create`, waits for `showTab`, then `tab.showTab` |
| 5 | event `CurrentSessionChanged(previousSession, currentSession)` | `null` → `{"uid":9}`; at the end `{"uid":9}` → `null` | `FrontendXDebuggerManager` |
| 6 | `sessionDto.sessionEvents`: `SessionPaused` | `state.isPaused true`, `suspendContextDto.id {"uid":18}`, `executionStack.displayName "\"main\"@1 in group \"main\": RUNNING"`, `stackFrame.stackFrameId {"uid":20}`, `topSourcePositionDto {"line":4,"offset":128,"fileId":…}` | `FrontendXDebuggerSession` (state, suspend context, frame) |
| 7 | `pausedInfo` flow of message 4 | `{"pausedByUser":true,"topFrameIsAbsent":false}` | `FrontendXDebuggerSession` → `tab.onPause` |
| 8 | `BeforeSessionResume`, then `SessionResumed` | `state.isPaused false` | `FrontendXDebuggerSession` |
| 9 | `ProcessStopped(sessionId)`, then `SessionStopped` | `state.isStopped true`. **`isPaused` can still be `true`** when the program was stopped while paused, so check `isStopped` first | `FrontendXDebuggerManager`, `FrontendXDebuggerSession` |

`line` counts from 0: `"line":4` is line 5 in the editor.

### 2.2 Asked for while paused

| Call | Answer (seen) | JetBrains Client's class |
|---|---|---|
| `XDebugSessionApi.computeExecutionStacks(suspendContextId)` | `NewExecutionStacksEvent`: first `"main"@1 …`, then `"Common-Cleaner"@943 in group "InnocuousThreadGroup": WAIT`; then the flow ends | `FrontendXSuspendContext` |
| `XExecutionStackApi.computeStackFrames(stackId, 0, null)` | `XNewStackFrames(frames, last)`: text `"at Main.main(Main.java:5)"`; then `NewPresentation` twice for the same frame: `"Computing frame…"`, then `"main:5, Main"` | `FrontendXExecutionStack`, `FrontendXStackFrame` |
| `XValueApi.computeChildren(id)` | `AddChildren(names ["args","total","index"], children, isLast)`, then one `XValuePresentationEvent` per value; the flow stays open and must be cancelled on resume | `FrontendXValueContainer`, `FrontendXValue` |

Traps the probe hit:

- `computeChildren` takes a polymorphic id. `{"uid":20}` fails with "Class discriminator was missing"; send
  `{"type":"com.intellij.platform.debugger.impl.rpc.XStackFrameId","uid":20}`, and `…XValueId` for a value.
- Every value's presentation came as `ExtendedPresentation(presentation, isModified)` around an advanced one:
  `separator " = "`, `presentationType "String[0]@937"`, `parts [{"type":"…Value","text":"[]"}]`,
  `hasChildren`. Draw `args` + ` = ` + `{String[0]@937} ` + `[]`.
- A frame's text changes after it arrives, so a row must follow `NewPresentation`.
- `Deferred` fields (`showTab`, `topFrame`, `descriptor`) come as a stream id such as `"8oj34ubh…"`.
  `JsonWithFlows` reads flows only; part 1 needs the one-value case for `showTab`.
- Icons are serialized as for breakpoints (`serializedValue`).

### 2.3 Sent by the client

| Control | Call | State |
|---|---|---|
| Resume, Pause, Step Over, Into, Out | `XDebugSessionApi.resume(id)`, `pause(id)`, `stepOver(id, ignoreBreakpoints)`, `stepInto(id)`, `stepOut(id)` | resume and stepOver seen, the others source |
| Stop | `com.intellij.execution.rpc.ProcessHandlerApi.destroyProcess(processHandlerId)`; it answers with a Deferred | seen: the session ended 26 ms later |
| Mute Breakpoints | `XDebugSessionApi.muteBreakpoints(sessionDataId, muted)`; the state comes back in `breakpointsMutedFlow` | source |
| Click on a frame | `setCurrentStackFrame(sessionId, suspendContextId, executionStackId, frameId, isTopFrame)` | source |
| Select or close a session tab | `XDebuggerManagerApi.sessionTabSelected(projectId, sessionId)`, `sessionTabClosed(descriptorId)` | source |
| Evaluate, watches | `XDebuggerEvaluatorApi.evaluateXExpression(frameId, expression, position, origin)`; `origin` is an `XEvaluationOrigin` name, e.g. `DIALOG`, `WATCH` | source; `evaluate` was only seen refusing a wrong `origin` |

### 2.4 The current line

`ExecutionPointManagerChangeListener` draws it from the session's own events (paused, resumed, stopped,
frame changed, active session changed); `UpdateExecutionPositionRemoteTopicListener` redraws it on a
backend topic. The position is `topSourcePositionDto` for the top frame, else the chosen frame's
`sourcePosition`.

### 2.5 Console

`FrontendXDebuggerConsoleViewConverter` takes `consoleId`, waits in `FrontendConsoleViewHost.getConsoleInfo`
for the entry of `consoleInfoIdsMapping`, and gives the `ConsoleInfo` to `ThinClientDebugConsoleFactory`.
Without a project or an entry it logs a warning and shows no console.

## 3. Layout

Measured with intellij-inspector in JetBrains Client 263.7307.200, window 1400 × 1000, dark islands theme,
Inter 13. Positions are inside the content, below the tool window header (x, y, width × height).

| Part | Place | Details |
|---|---|---|
| Header | the usual one | title "Debug"; tab "Main" with the configuration's icon, a green dot while it runs, and ×; ⋮ and hide on the right. The stripe button has a green dot |
| Toolbar | 3, 0, 293 × 34 | insets left 7, right 12; buttons 26 × 24 at y 5 |
| Toolbar buttons (x) | Rerun 10, Stop 36, line 62, Resume 69, Pause 95, Step Over 121, Step Into 147, Step Out 173, line 199, View Breakpoints 206, Mute Breakpoints 232, More 258 | each line is 7 wide |
| Tab "Threads & Variables" | 296, 0, 150 × 35 | insets 5, 8, 5, 8; pill 134 × 25; text 4 in |
| Tab "Console" | 445, 0, 77 × 35 | pill 61 × 25 |
| Layout Settings | 1293, 6, 22 × 22 | 3 from the right |
| Border under the row | y 34, 1 high | `#26282C` |
| Frames, line, Variables | y 35; 263, 1 and 1054 wide | |
| Thread box | 263 × 32, then 1 border | filter button 26 × 24 at x 200; arrow 30 × 32 at x 233 |
| Frame list | from y 68 | 4 above and below; rows 24; "main:8, Main" |
| Hint under the frames | 22 high | text at x 8; close button 16 × 16 |
| Evaluate field | 1054 × 32, then 1 border | text x 11, y 7, line 18; "Evaluate expression (⏎) or add a watch (⇧⌘⏎)"; Add to Watches 26 × 24; arrow 30 × 32 |
| Variables tree | insets 4, 12, 4, 12 | rows 24; the first level starts at x 31 |

| Colour | Value |
|---|---|
| Value name (`Debugger.Variables.valueForeground`) | `#F0AC81` |
| Type, "Collecting data…", "Evaluating…" | `#6F737A` |
| Error | `#F57E84` |
| Changed value | `#548AF7` |
| Evaluate field, tool window | `#191A1C` |
| Selection, without focus | `#2A4371`, `#33353B` |
| Text | `#D1D3D9` |

Main toolbar during a session: Resume, a green Rerun, a red Stop. In the editor the current line is a band
over the full width, drawn over the breakpoint's red one; the breakpoint's icon gets a check mark; the caret
moves to the line; inline values are grey italics after the code (`total: 10`).

Not measured: the Console tab (part 1 draws the same `ConsoleEditor` as Run) and the current line's exact
colour. The colour must be read from the scheme key (`EXECUTIONPOINT_ATTRIBUTES`) in part 2.

## 4. Structure

| New | What it does |
|---|---|
| `kernel/DebugSessionKernel.kt` | the API descriptors of section 2 (`XDebugSessionApi`, `XDebugSessionTabApi`, `XExecutionStackApi`, `XValueApi`, `ProcessHandlerApi`), in the way `DebuggerKernel.kt` does it |
| `session/DebugSessions.kt` | the session list and each session's state from the events; like `FrontendXDebuggerManager` and `FrontendXDebuggerSession`. No Compose, so it is tested with recorded JSON |
| `SessionState.debug: DebugState` | `sessions: List<DebugSession>`, `current: id?`. A session has name, icon, message, `paused`, `stopped`, `muted`, `consoleEditorId`, and later threads, frames and values |
| `ui/DebugToolWindow.kt` | the content of section 3 |

Reused: `DebuggerJsonApi` and `JsonWithFlowsSerializer`; `ConsoleEditor`; the header's tab chips
(`HeaderTabList`); the tool window's stripe button and place for `Debug` (`ToolWindows.kt`);
`ExpressionEditor` for the evaluate field; the breakpoints' mapping between `fileId` and an open editor.

The window is Ideate's own: it is listed while `debug.sessions` is not empty, not when the backend lists it.
`Debug` stays in `RUN_WINDOWS` for its tab chips.

## 5. Build steps

Each part is one push, with tests from the probe's messages, one live test on our own backend, and a
Before/After entry.

| Part | What you can do after it | Work |
|---|---|---|
| 0. Say so | Debug tells you that Ideate can't show the session yet, instead of nothing | listen to `sessions`; on `ProcessStarted` show a notice; correct `runConfiguration`'s KDoc and show a failed `execute`. The notice goes away with part 1 |
| 1. Session and console | see the program's output, its state, and use Resume, Pause and Stop | `DebugSessionKernel`, `DebugSessions`, the window with tabs and toolbar, the console through `consoleInfoIdsMapping`; opens at `showTab`; after a reconnect the sessions come from `list` |
| 2. Frames and the current line | see where the program stopped and go through its callers | threads box, frame list with `NewPresentation`, `setCurrentStackFrame`; the line band; the editor opens at the position |
| 3. Variables | read values | the tree with `computeChildren` per opened row, presentations, "Collecting data…", errors, `TooManyChildren`; flows cancelled on resume |
| 4. Stepping | step, mute breakpoints | Step Over, Into, Out with IntelliJ's shortcuts, Mute, View Breakpoints, More |
| 5. Evaluate and watches | evaluate an expression, keep watches | the field, results as the first rows, watches |

Buttons of a later part are left out until that part, so no button does nothing.

Later, not in this plan: inline values in the editor (`XValueApi.computeInlineData`), smart step into, Run to
Cursor, Set Value, the Layout Settings menu, additional tabs (`FrontendXDebuggerSessionAdditionalTabs`), and
`tabLayouterEvents`.

### Tests

- `DebugSessionsTest` (recorded JSON): started → paused → resumed → stopped; **stopped while paused**, where
  `isPaused` stays `true`; two sessions and `CurrentSessionChanged`; a reconnect with a running session in
  `list`; a frame whose text changes from "Computing frame…" to "main:5, Main".
- A layout test for the sizes in section 3.
- `DebugLiveTest`: breakpoint, press Debug, wait for the console and "Paused", Resume, Stop. It presses the
  toolbar button, because `execute` refuses `Debug`.

## 6. Open

| Question | Settled in |
|---|---|
| What `showTab` and `tabLayouterDto` hold | part 1 |
| Which `ConsoleInfo.beModel` a Java program gets, and whether tests use another one | part 1 |
| Whether `Resume` in the main toolbar arrives from the backend by itself (`compositeResumeGroup`) | part 1 |
| Whether the backend opens the file at a pause, or the client must ask for it | part 2 |
| The shape of `evaluateXExpression`'s answer | part 5 |

## Addendum 2026-12-23 09:10 IST: part 0 is built; changes from the review

Part 0: the status bar says "Debugging Main. Ideate can't show debug sessions yet" when a session starts
(`ClientSession`, `debugSessionNotice`). `runConfiguration` lost its executor parameter, since only `Run`
is accepted there.

Changes to the parts:

- **Stepping moves to part 2.** Step Over, Into and Out come with the current line. Part 4 keeps Mute, View
  Breakpoints and More.
- **Closing (part 1).** Trace what JetBrains Client does when a session's tab, the project or the app is
  closed while the program runs or is paused: the question, stop or detach, and `sessionTabClosed`. Reuse
  Ideate's existing terminate question.
- **Reconnect (part 1).** The live test drops the connection while paused. The session, its state and its
  console text come back from `list`, and the old flows are cancelled.
- **Phone (part 1).** Say how the window looks in the compact layout, as the other tool windows do it.
  Anything new there needs an entry in `docs/deviations.md`, asked for first.
- **Traffic.** Threads, frames and children are asked for only while that part shows. Their flows are
  cancelled on resume, on stop, and when the window is hidden.
- **Privacy.** Values, evaluated expressions and console text never go into the log. Recorded JSON in tests
  comes only from our own test program.
- **Unknown types.** An event or presentation type Ideate doesn't know is skipped with one log line that
  names the type only. It does not end the session's flow.
- **Library frames (part 2).** Test a frame in a class with no project file (a breakpoint in a lambda the JDK
  calls), and show what JetBrains Client shows.

## Addendum 2026-12-23 09:27 IST: part 1 is built

The Debug window shows with a tab for each session, its console, Stop, Resume and Pause. The notice of part 0 is
gone. Code: `session/DebugSessions.kt` (the sessions), `kernel/DebugSessionKernel.kt` (the calls),
`ui/DebugToolWindow.kt`, `ClientSession.startDebugSessions` and `followDebugConsoles`.

**Console.** `debuggerConsoleInfoModel.consoleInfoIdsMapping[consoleId]` for a Java program holds:

| Field | Value |
|---|---|
| `executionConsoleKind` | `BeControlledConsole` |
| `consoleTextControlId` | `null` (this plan expected the id here) |
| `beModel` | a `BeneluxView` with the id of a Lux panel |

The text is a `PanelConsole` inside that panel, exactly as in the Run window, so the same `LuxPaneView` and
`LuxPanelHost` show it. A console of another kind (a test run's tree) logs its kind and shows nothing yet.

**The window.** The backend doesn't list a Debug window, so `List<BackendToolWindow>.withDebug` adds it while there
are tabs. It closes with its last tab.

**Closing.**

| What closes | What happens |
|---|---|
| A tab whose program ended | It closes; `sessionTabClosed` is sent; the left neighbour is selected |
| A tab whose program runs or is paused | "Process 'Main' Is Running" with Terminate, Disconnect and Cancel. Terminate closes the tab once the program has ended. "Don't ask again" keeps TERMINATE or DISCONNECT (D24); a saved `processCloseConfirmation` of either is followed |
| The last project | The backend's own exit question comes, with the session still paused behind it; after Cancel it is still paused |

**Reconnect.** The live test cuts the connection while paused: the new session gets the tab, the paused state and
the same console text from `sessions`' `list`. The old flows end with the old connection's scope.

**Phone (411 × 780 dp).** The window is a page of its own, as Run and Terminal are; nothing new.

**Section 6, answered.** The main toolbar's Resume and Rerun arrive from the backend by themselves.
`tabLayouterDto` was not needed for the console.

**Not in part 1:**

- Rerun in the window's toolbar goes to part 4.
- The green dot on the tab and the stripe button while a program runs is in no part yet.
- Not compared with JetBrains Client on screen: what Disconnect leaves behind, and closing one of several projects
  with a session running.

## Addendum 2026-12-23 10:21 IST: part 2 is built

The Debug window has two views, Threads & Variables and Console. The first shows the paused thread and its frames,
the editor shows the line, and Step Over, Into and Out work from the toolbar. Code: `DebugSessions` (threads,
frames, steps), `ClientSession.followExecutionPoint`, `ui/DebugToolWindow.kt` (`FramesView`, `FrameList`,
`ThreadBox`), the band in `ui/EditorView.kt`.

**What is asked for, and when.** Frames only while Threads & Variables shows, the other threads only when the
thread box opens (IntelliJ does the same). Both requests end on resume, on stop and when the view is hidden.

**Which view shows.** Console at the start, Threads & Variables at the first pause of a tab, Console when the
program ends. Later pauses leave the chosen view alone.

**Frames of the JDK.** With a breakpoint in a lambda called by `List.forEach`, both clients show:

| Row | Line in the editor |
|---|---|
| `lambda$main$0:11, Main` | 11, in the bright band |
| `2 hidden frames` (grey) | none; a click selects the row and doesn't unfold it |
| `main:10, Main` | 10, in the dim band |

Another thread's top frame is often in the JDK (`wait:-1, Object`). Choosing it opens `Object.class`, and a new
backend then asks about the licence of its decompiler. The program can't be resumed until that is answered.

**Compared with JetBrains Client, side by side (dark theme).**

| Part | JetBrains Client | Ideate |
|---|---|---|
| Toolbar buttons | 26 × 24, tabs 12 after the last one | the same (was 22 × 22) |
| Frame name | 16 for an icon and 4 after it, also without an icon | the same (was at the row's start) |
| Selected view tab | blue while the window has the focus | the same (was always grey) |
| The line's bands, frame rows, thread box height | | the same |
| Drop Frame arrow in the first row | yes | not yet: part 5 or later |
| Filter button in the thread box (Hide Library Frames) | yes | not yet: part 5 or later; the backend's setting is used |
| Thread name when narrow | shortened in the middle | cut at the end; looked at again in part 3, when the list gets narrow |
| Hint "Switch frames from anywhere…" | yes | left out |
| Check mark on a breakpoint | yes | not yet: issue 524 |

**After a reconnect** the frames, the line and the caret come back. This found a fault: the pause opened the file
while the tabs were still being reopened, the backend made two editors for it, and cancelled every action update
from then on. `ClientSession.openFile` now asks once for a file until its editor is there (`OpenFileTwiceTest`).

**Closing, seen live.**

| What closes | What happens |
|---|---|
| A paused session, with Disconnect | the program goes on to its end. Pressed in the first moment of the pause it can stay suspended: issue 523 |
| One of two projects, with a paused session in it | no question; the project and its Debug tab go. The program was still there 3 s later and was gone once the backend had stopped |

**Not checked:** the light theme, and F7, F8, ⇧F8 and F9 pressed in the running app.

**Limits.** Going back to a thread selects its first frame again, not the one chosen before, and asks for its
frames again.

## Addendum 2026-12-23 10:47 IST: a test's tree and output (issue 517)

Part 1's addendum says that a test run's console is of another kind. For a JUnit 4 class (IntelliJ's own runner,
seen live) it isn't:

| Debugging | `executionConsoleKind` | What the panel holds |
|---|---|---|
| `Main` | `BeControlledConsole` | the console |
| `SumTest` (3 tests) | `BeControlledConsole` | the tree and its buttons, painted by the backend; the console, inside a `BeStyleControl` |

So the tree already showed. The output beside it stayed blank, in the Run window too: `LuxPanelHost.kindsOf` didn't
look into `BeStyleControl`. It does now (`TestConsoleTest`).

The backend also sends each step of a test run as `TestsRunContentModel.testEvent`, from which JetBrains Client can
build a tree of its own (`ThinClientTestConsoleProperties`). Ideate doesn't need it while the backend paints one.

**Not checked:** a test run by Gradle or Maven, JUnit 5, and TestNG.

## Addendum 2026-12-23 11:29 IST: part 3 is built

Beside the frames, the Debug window shows the selected frame's variables: icon, name, type and value. An object opens
into its fields. Code: `session/DebugVariables.kt` (what each `computeChildren` event does to the rows),
`DebugSessions.loadVariables` and `loadChildren`, `VariablesView` in `ui/DebugToolWindow.kt`.

| What | How it works |
|---|---|
| Children | `XValueApi.computeChildren(id)`; the id needs its type, e.g. `{"type":"…XStackFrameId","uid":20}` |
| After a step | the rows that were open, and the selected one, are open again in the same frame (`equalityObject`; the last 100 frames are remembered) |
| A changed value | its name is blue, e.g. `index` from 0 to 1 |
| More than 100 children | a row "… more items" that loads the next ones |
| While the program runs | the last values stay for 100 ms, then "Variables are not available" |

**Layout.** The divider can be dragged. As in JetBrains Client, one proportion holds for both forms (side by side, and
frames above variables). Ideate forgets it when it quits. The frames are above the variables when the window is
docked left or right, and on an upright phone (D32).

**Keys.** F8, F7, ⇧F8 and F9 work with the focus in the Debug window and in the editor. (F9 is Resume in the "macOS"
keymap too, beside ⌥⌘R.) This found a fault: a step longer than 100 ms emptied the frames list, the focus went with it,
and the next keys did nothing. The two lists now stay in place while they are empty (`FrameListTest`). Five F8 at 150 ms
each made exactly five steps. Pressed with no pause between them, some were dropped: the program was running then.

⇧F8 in a lambda that `List.forEach` calls stops at the statement after the call. That is the debugger's own stop: the
same call without the key gives the same line.

**Reconnect.** With issue 516 the session goes on after a dropped connection: the frames, variables, current line and
console stay, and the next step's values arrive. The window's buttons and keys are off while there is no connection.

**Not in part 3:** a value's links, "View" on a long text, and the right-click menu: issue 532.

**Not checked yet:** side by side with JetBrains Client, the light theme, the window docked at the side, dragging the
divider in the running app, JUnit 5, and a test run by Gradle.

## Addendum 2026-12-23 11:49 IST: part 3 beside JetBrains Client, and the open checks

Both on the same backend and program, paused at the same line.

| Part | JetBrains Client | Ideate |
|---|---|---|
| Rows | 24 high, insets 4 and 12; icon, name, type in grey, value | the same rows (22 in the compact density) |
| Changed value | name in blue | the same |
| Width of the frames | 0.2 of the window, kept after a restart | 0.2, forgotten on quit: issue 524 |
| Thread name when narrow | shortened in the middle: `"main"@1 i…n": RUNNING` | cut at the end: `"main"@1 in group "main"…` |
| While the values load | "Collecting data…" | the same |
| Values in the editor behind each line | yes, a changed one in yellow | not yet: issue 534 |
| Evaluate field above the variables | yes | part 5 |
| Rerun, View Breakpoints, Mute, More, green dots | yes | part 4 |

**Steps pressed quickly.** A step action is on only while the client's own session state says paused
(`XDebuggerSuspendedActionHandler`), so a press during the run is dropped there as in Ideate. Read in the source;
five steps sent one after the other all arrived there.

**Closing.**

| What closes | JetBrains Client | Ideate |
|---|---|---|
| One of two projects, with a paused program in it | asks "Process 'Main' Is Running"; Cancel keeps the project, Terminate ends the program and closes it | asks nothing: issue 533 |
| The tab, with Disconnect right after the first pause | the program stayed suspended in 1 of 2 runs, at the same place as with Ideate | the same: issue 523 isn't Ideate's fault |

**Light theme.** The current line's text is white there. Two faults showed: words with a colour of their own kept it,
and a warning's yellow background hid the white text. Both fixed (`StyledLineTest`). After a change of the theme the
frames keep their old colours until the next pause.

**Tests, seen live.** JUnit 5 and a test run by Gradle pause, show their variables, and end with the tree and the
output, in Debug and in Run.

**The divider** can be dragged with the mouse. **Not checked yet:** the window docked at the side.

## Addendum 2026-12-23 11:59 IST: part 4, first half (issues 508 and 524)

| Part | Where it comes from | In Ideate |
|---|---|---|
| Check mark on a breakpoint | `currentSessionCustomPresentation` of `BreakpointPresentationUpdated`, `initialCurrentSessionCustomPresentation` at the start | `LineBreakpoint.sessionIcon`; `Breakpoints.inSession` drops it when the selected tab's program has ended |
| Muted breakpoints | `breakpointsMutedFlow` of the session's data | grey dots, `breakpointMuted.svg` and `breakpointMutedDisabled.svg` |
| Mute Breakpoints | `XDebugSessionApi.muteBreakpoints(sessionDataId, muted)` | the button changes when the backend answers |
| Rerun | `tabInfo.executionEnvironmentProxyDto`: `rerunIcon`, `isStarting`, and the channel `restartRequest`, which takes one `Unit` | works for a running, a paused and an ended program; the new tab takes the old one's place |
| Green dots | the New UI's success badge (`LiveIndicatorIcons`) | on the tab's icon and the stripe button (`liveBadge`) |

The order of the icons is `XBreakpointUIUtil.calculateSpecialIcon`'s. The tab's icon is `tabInfo.iconId`, at half
strength for a tab that isn't selected or whose program has ended.

**View Breakpoints is its own step.** `ViewBreakpointsAction` is `FrontendOnly`: JetBrains Client draws the dialog
itself, and a backend asked for it only sends the request back to the client.

## Addendum 2026-12-23 12:20 IST: the rest of issue 524

| Part | JetBrains Client | In Ideate |
|---|---|---|
| Reset Frame's arrow | `XDebuggerFramesList`: in the place of the icon, on the row under the mouse, without one on the selected row; only when `XStackFrameDto.canDrop` is `YES`. For `UNSURE` the client asks `XExecutionStackApi.canDrop` once | `DebugFrame.canDrop` (null = unsure), `DebugSessions.askCanDrop`, `dropFrame`; Delete does the same (Backspace on a Mac) |
| Filter in the thread box | `ShowLibraryFramesAction`, only when the session's `isLibraryFrameFilterSupported`; its value goes along as `ComputeFramesConfig.includeLibraryFrames` | `DebugState.libraryFrames`; a change loads the frames again |
| Thread name when narrow | shortened in the middle | the same (`trimCenter`; Compose's `TextOverflow.MiddleEllipsis` cuts at the end on the desktop) |
| Divider | `debugger.layout.watches.defaultThreadsProportion` in `options/other.xml` | kept in `ui-choices.properties` (D24) |

**The backend stores the filter too.** Until now Ideate sent no config, so the backend used its own setting. With a
config, the value sent becomes the backend's setting (`BackendXExecutionStackApi`), as with JetBrains Client.

**Loaded again, a frame has a new id.** The selected frame is then found by its `equalityObject`, e.g. "main:10, Main"
stays selected when the libraries' frames appear above it.

**Correction: the divider starts at 0.35, not 0.2.** The table of 11:59 and section 3 have 0.2, measured in a client
whose settings had been used before. The class says 0.35 (`XDebugSessionTab3`, read with `javap`).

**Left out:** the description in the arrow's tooltip ("Go back to the previous frame. …"); `HelpTooltip` has titles only.

**Issue 523 again.** With the test program's new method call, Disconnect left the program suspended in 2 of 3 runs, also
3 s after the pause. The live test now notes it, ends the program and goes on.

**Not checked:** the window docked at the side. Ideate can't move a tool window yet (issue 536); the same stacked form
shows on a phone and is right there.

## Addendum 2026-12-23 12:57 IST: closing a project (#533)

IntelliJ's `BaseContentCloseListener.canClose(project)` asks about each running program, one after
another; Cancel keeps the project open. `ClientSession.closeProject` does the same for debug
sessions (`SessionState.projectClosing`). It finds them in `BackendConnection.debugSessions` by project
id, because a project's tab can be closed from another project's window. The project closes once the
last program has ended, and "Don't ask again" applies as for a debug tab.

Leaving the last project still shows the backend's own question. Programs started with Run are not
asked about: the backend draws that window (#543).

## Addendum 2026-12-23 13:40 IST: plan for Copy Value and View (issue 532, items 1 and 2)

| Part | JetBrains Client | Plan for Ideate |
|---|---|---|
| Copy Value | `AbstractXFetchValueAction`: on once the value is there. Without an evaluator, or one with `isShowValuePopup` false, it copies the raw value; otherwise it fetches the full text first | `DebugValue.raw` and `DebugValue.fullValue`; `DebugSessions.fullValue(id, row)`; one entry in the tree's right-click menu (`ProjectTreeView.onMenu`, `menuEntries`), also by long press |
| The raw value | `XValuePresentationUtil.computeValueText`: the parts' texts, without quotes, escapes or shortening | the same, from the presentation's `parts`. Example: `"a\nb"` in the row is copied as `a`, line break, `b` |
| View | `XValueFullValueEvaluatorEvent`: the evaluator's `linkText` after the value, as a link; a null evaluator takes it away | a link piece at the end of the row |
| A click on it | `XValueApi.evaluateFullValue(id)`, a flow of `Evaluated(fullValue)` or `EvaluationError(errorMessage)`; the popup says "Evaluating…" until then | the same popup through `AppPopup`; the flow is cancelled when the popup closes |
| The popup | `VisualizedTextPopupUtil`: half the frame's size, then as the user left it (`XDebugger.FullValuePopup`) | half the window's size; full width on a phone |
| An evaluator without a popup | `HeadlessValueEvaluationCallback`: the result replaces the value in the row | asks the backend; the new presentation comes by itself where the backend sends one. To check live |

**Privacy.** The full text goes to the popup or the clipboard only; the log names the failure's class.

**Left for later:** the popup's tabs for JSON, XML and HTML (`TextValueVisualizer`, plugins of the client), its
remembered size, and copying several rows (Ideate's tree selects one).

**Measure first**, in JetBrains Client with the inspector: the link's colour and gap, the popup's font, insets and border.

## Addendum 2026-12-23 14:13 IST: "View" link and value popup, measured (issue 532)

Measured in JetBrains Client 263.7307.200 with intellij-inspector, 1400 × 1000 frame, Islands Dark.

| What | JetBrains Client | Ideate |
|---|---|---|
| "… View" after a value that fits | 2 after the text | same |
| "… View" of a cut off value | ends 4 before the tree's right edge, straight on the cut text | same |
| Link colour | `Link.secondaryForeground` #71A1FE | same |
| Popup size | half the frame: 700 × 500; can be changed, then remembered | half the window; on a phone the whole width; can't be changed |
| Popup place | right edge at the click, 5 below it, with no room 5 above (`ScreenUtil.fitToScreenVertical`) | the same, from the middle of the link |
| Popup content | an editor viewer without line numbers: 1 border, a strip of 24 with its line 3 before the text, JetBrains Mono 13, lines of 22, soft wraps | the same look; no caret row, no soft wrap arrows |
| Short texts | `a\nb "c"` shows on two lines, quotes as they are | same |

- A popup's position provider gets places in the screen's usable area, not in the window: a point has
  to be measured from the popup's parent layout (`anchorBounds`).
- Not done: the tabs for JSON, XML and HTML, and changing the popup's size.

## Addendum 2026-12-23 14:23 IST: part 5, Evaluate and Watches

Two pushes: **5a** the field and its result, **5b** the watches. Both are rows of the variables' tree, as
`WatchesRootNode` does it: `[result][watches…][the frame's own rows]`.

### The calls

| Step | Call or place | Example |
|---|---|---|
| The field's document | `XDebugSessionApi.createDocument(frontendDocumentId, sessionId, expression, sourcePosition, evaluationMode)` | `EXPRESSION`; the same answer as `XBreakpointApi.createDocument`: `XExpressionDocumentDto` |
| Evaluate | `XDebuggerEvaluatorApi.evaluateXExpression(frameId, expression, position, origin)` | origin `INLINE` for the field, `WATCH` for a watch |
| Its answer | `TimeoutSafeResult<XEvaluationResult>` | `Evaluated(xValue)`, `EvaluationError(errorMessage)`, `InvalidExpression(error)` |
| The value's text | flows in `xValue.presentationData`: `presentation`, `fullValueEvaluator`, `additionalLink` | the same forms as `XValuePresentationEvent` and `XValueFullValueEvaluatorEvent` |
| Its children | `XValueApi.computeChildren(XValueId)` | as for any row |
| Watches | no call: the client holds them, by `XDebugSessionDataDto.configurationName` | `Main` → `i`, `longText.length()` |

`XValueDto.name` of an evaluated value is not the row's name: that is `result`, or the watch's expression.

### 5a. The field and its result

- `kernel/DebugSessionKernel.kt`: `createDocument` in `DebugSessionApiDescriptor`; a new
  `DebuggerEvaluatorApiDescriptor`; `DebugApis.evaluator`.
- `session/ExpressionDocuments.kt`: `ExpressionField.EVALUATE("EXPRESSION", "evaluateExpression")`. The arguments
  are built from a session id and the frame's position.
- `session/DebugVariables.kt`: `Place.RESULT` and `Place.WATCH` before `MESSAGE`; `evaluating(expression)` puts the
  result row first, in place of the older one, and selects it; `evaluated(row, answer)` gives it its `XValueId` and
  text.
- `session/DebugSessions.kt`: `evaluate(id, expression)`. The result stays when another value changes. It goes with
  the next pause, resume or change of the frame (`beforeTreeBuild`: any event but `SETTINGS_CHANGED`).
- `ui/DebugToolWindow.kt`: `EvaluateField` above the variables, 32 high and a line below. It reuses the balloon's
  editor, its list of recent expressions and its completion.

| Key | What it does |
|---|---|
| Enter | closes the list of recent expressions if it is open, else saves the text there and evaluates it |
| Cmd+Shift+Enter (Ctrl+Shift+Enter) | Add to Watches (5b) |

An error is the result row's text, in red. An empty field does nothing.

### 5b. Watches

- A watch is evaluated at each pause and each change of the frame, only while the view shows.
- `InvalidExpression` makes the whole row grey, name too, with the watch icon. Java answers so for both kinds, e.g.
  `1 / total = java.lang.ArithmeticException : / by zero` and
  `1 / total + nothing = Expression type unknown: nothing`. `EvaluationError` is red with the error icon.
- The menu of a row: New Watch…, Remove Watch, Remove All Watches, Edit…, a separator, then Copy Value.
  Delete removes the selected watch; a click on the selected watch edits it; a double click on the empty space makes a
  new one. Removing selects the watch that takes its place, else the last one.
- They are kept in the workspace file, in IntelliJ's form, so that JetBrains Client reads them too:
  `<watches-manager><configuration name="Main"><watch expression="i" language="JAVA" /></configuration></watches-manager>`
  in the component `XDebuggerManager`. A paused watch and inline watches in that file are kept as they are.

**Measured** in JetBrains Client 263.7307.200, 1400 × 1000 frame, Islands Dark: the field and the tree as in section 3.
The field keeps its text after Add to Watches. A text with an error gets the combo box's red frame. The button is grey
while the field is empty; its glasses are blue otherwise. A new watch goes below the others and is selected.

**To find out live, before 5b:** whether JetBrains Client writes this component at all. `XDebuggerManagerImpl`, which
saves it, belongs to the backend; the client's own `XDebuggerWatchesManagerImpl` has no `@State`. If the client
forgets its watches, keeping them is a deviation, to be asked for first.

**Not in part 5:** pausing a watch, moving watches up and down, paste and drag, inline watches, the Evaluate dialog
(Alt+F8).

**Tests.** `DebugVariablesTest`: the result before the watches before the frame's rows; a second result replaces the
first; it goes at the next pause; the error texts. `DebugSessionsTest`: Enter's call with the frame's id; nothing is
asked while the view is hidden; an expression never reaches the log. Later `JetBrainsWorkspaceTest`: watches written
and read, other content kept.

## Addendum 2026-12-23 14:46 IST: part 5a as built

- **The field has a new document for each place in the program**, as `XDebuggerEditorBase.setSourcePosition` makes
  one, with the text it had. The older document closes when the new one is there, so the field never goes blank. The
  editor is made anew too: the session learns which document has the keys only from an editor that gets the focus.
  Without that, what was typed after a step went into the program's source.
- **`ExpressionField` has no `EVALUATE`**: its fields are a breakpoint's. The history is `evaluateExpression`.
- After an evaluation the frame's rows are asked for again (`rebuildViews`), and the result stays: `total = 7` shows
  `result = 7` and `total = 7`. The backend isn't told (`triggerUpdate`), as nothing else of Ideate's needs it.
- `evaluateXExpression` answers with a `Deferred`, read with `RemoteKind.Deferred`. An unknown name is an error of the
  result row: `result = Cannot find local variable 'nothing'`.
- The hint is "Evaluate expression (⏎)" until there are watches (5b); then also the button and its shortcut.
- After a step the caret is at the start of the text; not compared with JetBrains Client.
- `BackendXDebugSessionApi`'s `SettingsChanged` doesn't rebuild the rows yet.

## Addendum 2026-12-23 14:59 IST: watches, first half of part 5b

- **JetBrains Client keeps its watches, so Ideate does too, and that is no deviation.** The note above that
  `XDebuggerManagerImpl` belongs to the backend was wrong: it is in `intellij.platform.debugger.impl.jar`, which the
  client loads, and the client's log has `Saving Project(…) XDebuggerManager took 20 ms`. Its files had no such
  component because the project had no watches. A file with a watch from the client itself was not seen yet.
- The name of the configuration is the run configuration's type, e.g. `Application`, not `Main`
  (`XDebugSessionImpl.computeConfigurationName`): all applications share their watches.
  `<configuration name="Application"><watch expression="total + 100" /></configuration>`. Ours has no `language`
  yet: the Evaluate field's expression has none. The backend evaluates it all the same.
- Built: Add to Watches (button and shortcut), the rows, Remove Watch, Remove All Watches, Delete, and saving. A paused
  watch from the file shows "The watch is paused" and isn't evaluated.
- `DebugWatch` is not a data class: two watches of the same expression are two watches.
- A row that comes in above the first one stayed out of sight, as the list keeps the row at its top. `ProjectTreeView`
  now looks at the layout after the next frame, and doesn't count a row that is only in the inset as visible.
- Left for the second half: New Watch…, Edit… and the double click, with the editor in the row.

## Addendum 2026-12-23 15:19 IST: New Watch and Edit in the row, second half of part 5b

Measured in JetBrains Client (`WatchInplaceEditor`, a `XDebuggerExpressionComboBox` over the tree):

| Part | IntelliJ | Ideate |
|---|---|---|
| Combo box | 34 high with its 3 border, frame 28 | frame 28, 14 above and below the middle of the 24 row |
| Start | 20 after the row's icon starts, frame at 23 | the same |
| End | the visible right edge, frame 3 before it | the same |
| Buttons | only the arrow of the recent expressions | the same |

- Ways in: New Watch… and Insert, a double click on empty space, Edit… and F2, and a click on a watch that was already
  selected, once it can no longer become a double click. A new watch comes below the selected one, else at the end.
- Ways out: Enter keeps the text, and so does a click on something that takes the focus; an empty field leaves no watch.
  Escape, a step, a resume and another frame drop it. A pick from the recent list ends the edit at once
  (`doPopupOKAction`). Only a kept text goes into the history, whose id is `watch`.
- **A field that is removed loses the focus first**, which looks like a click elsewhere: Escape and a step put the
  dropped text into the history. The field now waits a frame: only one that is still there was left. After a step the
  tree has the keys again.
- After a click on another row that row is selected, not the watch.
- `ProjectTreeView` tells where any row is (`placedRow`), not only the selected one: New Watch clears the selection.
- Differences left: IntelliJ keeps the text on any press in the window, Ideate when the focus moves. New Watch does
  nothing while no variables are shown. Copy, paste and move of watches, and Pause Watch, aren't built.
- Not checked: a phone's layout, and Escape from a real keyboard while the recent list is open.

## Addendum 2026-12-23 15:31 IST: values in the editor (issue 534)

How JetBrains Client does it (`XValueNodeImpl.updateInlineDebuggerData`, `XDebuggerInlayUtil`, `InlineDebugRenderer`),
and Ideate now too:

- When a variable has its value, `XValueApi.computeInlineData(xValueId)` gives the lines to show it at, e.g. for
  `total` line 3 (its declaration) and line 5 (the current line, which uses it). Only when it answers `UNSURE`,
  `computeSourcePosition` is asked instead. Only lines of the frame's own file count. Watches and results don't show.
- The text is `total: 3`; a value without text shows its type, one with an error only its name. In a line the values
  are ordered by their place in the file.
- The colours are `DEBUGGER_INLINED_VALUES`, on the debugger's line (of any frame)
  `DEBUGGER_INLINED_VALUES_EXECUTION_LINE`, and for a changed value `DEBUGGER_INLINED_VALUES_MODIFIED`. The font style
  is the execution line's everywhere.
- A changed value stays marked until the program ends. What counts is what the same line showed before, so a value that
  is new on a line is not marked there. Of `[1, 2]` and then `[1, 5]` only the `5` is marked.
- "Show values inline" is `<show-values-inline>` in `options/debugger.xml`, on when it is missing. It is read when the
  project opens.

Measured beside JetBrains Client, same program and pause, in pixels at scale 2:

| Gap | IntelliJ | Ideate |
|---|---|---|
| From the line's end to the first value | 47 | 47 |
| Between two values | 67 | 63 with the arrow's place 14 wide; now 16 wide |

- The values are asked for while an editor shows the debugger's line, also when the Debug window is hidden.
- Left out: hover and the click popup (#584), inline watches (#582).
- Limit: the values stay at their line numbers when lines are added above them during a pause.
- Not checked: a value with an error from a real program, and a phone's layout.

## Addendum 2026-12-24 15:37 IST: the click popup of a value in the editor, measured (issue 584)

JetBrains Client 263.7307.200, screen 1728 × 1117, sizes in its own units.

Hover (`InlineDebugRendererBase`): from the text's start on, the whole text gets the colour of
`REFERENCE_HYPERLINK_COLOR` (on the debugger's line `EXECUTIONPOINT_ATTRIBUTES`), the pointer is a hand, and
`AllIcons.General.LinkDropTriangle` stands right behind the text, in the place kept free for it.

A click (`InlineDebugRenderer.onClick`) opens a popup at the value's left edge (11.7 left of its text), directly below
its line. It opens no second one while one shows. `InlineTextValuePopupProvider` takes the values whose
`XValueDto.textProvider` says `shouldShowTextValue`; every other value opens as a tree.

| | Text (`XDebuggerTextInlayPopup`) | Tree (`XDebuggerTreeInlayPopup`) |
|---|---|---|
| Shows | the full value, wrapped, in an editor without line numbers | the value as the only top row, selected and open |
| Width | the wider of text and bar, + 30 | the wider of rows and bar, + 30 |
| Height | the text's + the bar's | the rows' bottom + 30 + the bar's |
| At least | a fifth of the screen (170) × a seventh (100) | - |
| At most | 650 × 400, half the screen | half the screen |
| Seen | 7,200 characters: 650 × 315; two lines: 380 × 183 | four rows: 864 × 157; one row: 384 × 84 |
| Background | the editor's | `Popup.background` |
| Bar, 27 high | Show as object, Set value F2, Add as inline watch | Set value F2, Create renderer, Add as inline watch |

The links are 10 from the bar's left edge and 5 from its top. When the popup would pass the screen's right edge, it
moves left. The tree has its own rows: what is opened in it doesn't open in the Variables view.

Ideate gets both forms and "Show as object". "Set value" belongs to #532, "Add as inline watch" to #582. Without a
link the tree has no bar.

## Addendum 2026-12-24 16:43 IST: a value's popup in the editor (issue 584)

A click on a value behind a line opens its popup: a text as text, with "Show as object" below it, anything else as a
tree. The code is `InlineValueLinks` (hover, click, place) and `InlineValuePopup` (the two forms). Known differences from
JetBrains Client:

| | JetBrains Client | Ideate |
|---|---|---|
| Height for one very long line (7,200 characters) | 315 | up to 400 |
| The sizes are parts of | the screen | the window |
| Width in a window narrower than 600 | half the screen | up to the whole window (D66) |
| No room below the line | not measured | the popup goes above the line |
| Right click in the tree | a menu | nothing yet |
| Bar below the tree | Set Value, Jump To Source and others | none yet; it comes with the rest of issue 532 |

The click that opens the popup also moves the caret, and each caret move makes the editor's content anew. The links must
outlive that (`rememberInlineValueLinks`), or the popup closes at once. That happened at the first click after a start.

## Addendum 2026-12-24 18:51 IST: Set Value in the Variables view (issue 532)

F2 or "Set Value…" in a row's menu puts a field after the name, with the value as text, all selected. Enter or a click
elsewhere sets it, Escape cancels. Example: `total = 0`, then `40 + 2`, gives `total = 42` in the tree and behind the line.
A watch keeps F2 for its own expression, and its menu has no "Set Value…", as in IntelliJ (`XSetValueAction`).

| Step | IntelliJ | Ideate |
|---|---|---|
| Which values | `XValueDto.canBeModified`, a `Deferred`, on the wire a stream with one element | `DebugValue.canBeModified` |
| The field's text | `XDebuggerValueModifierApi.initialValueEditorText` | `DebugSessions.editValue` |
| Setting it | `setValue`, "Modifying value…" in the row meanwhile | `DebugSessions.finishValue` |
| Afterwards | `rebuildAllSessionsViews` | the variables of the selected frame are asked for again |
| An error | `Messages.showErrorDialog`, e.g. "Cannot find local variable 'nothing'" | `ErrorDialog`; the message is not logged |

The field's text comes from the backend a little after the field, so it is selected the way a file's saved caret is put
back (`caretsToRestore`). Still open in issue 532: Set Value in the two popups of a value in the editor, and Jump To
Source and Jump To Type Source.

## Addendum 2026-12-24 19:09 IST: Set Value in a value's popup, Jump To Source (issue 532)

Both popups have the bar of `XDebuggerPopupPanel` now, 27 high, also when it has no link:

| Popup | Links | While editing |
|---|---|---|
| Text (`XDebuggerTextPopup`) | Show as object, Set value (F2) | Set (Ctrl+Enter), Cancel (Escape) |
| Tree (`XDebuggerTreePopup`) | Set value (F2), when the selected row can be changed | Set (Enter), Cancel (Escape) |

- The tree's field is the one of the Variables view (`RowField`). The methods of `DebugSessions` take the popup's
  `ValueTree` for a row in it.
- A text goes to the program as a string literal (`javaStringLiteral`): typed `a "b"`, sent `"a \"b\""`. Only
  Java's debugger takes one, so other kinds (`XDescriptor.kind` not "JavaValue") have no "Set value" there.
- After a value is set the popup asks for its value again and opens the rows that were open.

"Jump To Source" and "Jump To Type Source" in the Variables view's menu call `navigateToXValue` and
`navigateToXValueType` of `XDebuggerNavigationApi`. The backend opens the file, as for a click there; the client gets no
position. Keys: F4, on a Mac also ⌘↓, and Shift+F4.

Not there yet: the menu for a right click in the popup's tree, "Create Renderer" (issue 701) and "Add as Inline Watch"
(issue 582) in its bar.

## Addendum 2026-12-24 19:20 IST: values come after "1 usage" (issue 703)

A line's values and its "1 usage" are both after-line-end inlays in IntelliJ and stand side by side, the entries first:
`{  1 usage  Author  value: 0`. Ideate drew both from the line's end. `EditorLine` now adds the entries' width
(`CodeVisionBounds.widthsBehind`) and their margins (5 on each side, `InlineCodeVisionInlayRenderer`) to where the
values start, so clicks and the width to scroll follow.

## Addendum 2026-12-24 19:41 IST: Create Renderer in the popup's tree (issue 701)

- **Link:** "Create renderer" in the bar of a value's tree popup, for a Java value (`XDescriptor.kind` is "JavaValue"), behind "Set value", without a shortcut. The popup closes.
- **Call:** `showCreateRendererDialog(xValueId)` of `com.intellij.java.debugger.impl.shared.rpc.JavaDebuggerLuxActionsApi`. The backend opens "Java Type Renderers" with a new entry for the value's type as a Lux dialog.
- **Checked live** with IntelliJ 263.7307.200: the dialog opens for an `int`.
- **Not there yet:** "Create Renderer" in the Variables view's menu (View as), and "Add as Inline Watch" (issue 582).

## Addendum 2026-12-24 19:40 IST: pause, move, copy and paste of watches (`#582`, first part)

- **Pause Watch / Resume Watch** (`XPauseWatchAction`): in the menu after Edit…. A paused watch keeps
  its value until the next stop. Then its row says "The watch is paused… Evaluate" and asks the
  backend for nothing. Evaluate (`WatchNodeImpl.EvaluateLink`) fetches the value for this stop only.
- **Move** (`XMoveWatchUp`, `XMoveWatchDown`): ⌥⇧↑ and ⌥⇧↓. The order is saved and nothing is
  evaluated again.
- **Duplicate** (`XCopyWatchAction`): ⌘D. A watch's copy goes right below it. On a value it adds a
  watch of the value's expression (`XValueApi.computeExpression`), else of its name.
- **Copy and Paste**: ⌘C is Copy Value, as before. After it on a watch, ⌘V adds that watch again
  below the others (`XWatchTransferable`). Any other text on the clipboard does nothing.
- Two watches of the same expression: at the next stop the selection is on the first of them,
  because the selection is found again by name.
- Checked in the running app: pause, resume, Evaluate, move down, duplicate. Copy and Paste only by
  test, as they use the computer's clipboard.
- Still open: inline watches, dragging a value into the watches, New Watch… while the program runs.

## Addendum 2026-12-24 19:42 IST: how inline watches work in IntelliJ (`#582`, second part, not built yet)

Read in the sources of 263.7307.200, `platform/xdebugger-impl`; not looked at in a running IntelliJ.

| Part | IntelliJ | Class |
|---|---|---|
| What it is | an expression, a file and a line; it belongs to the project, not to a run configuration | `InlineWatch` |
| Stored as | `<inline-watch fileUrl="…" line="9"><watch expression="total * 2" language="JAVA" /></inline-watch>` in `watches-manager`, after the configurations; the line counts from 0 | `InlineWatchState` |
| In the tree | a group "Inline Watches", the very first row, only while there is one; its children are the inline watches | `InlineWatchesRootNode` |
| A row | like a watch's, then a link " Watches.java:10" that opens the line | `InlineWatchNodeImpl.getLink` |
| Evaluated | at each stop, if the program stands in the watch's file; else the row has its name and no value | `XInlineWatchValue.computePresentation` |
| In the editor | behind its line, next to the variables' values, while values show inline | `InlineWatchNodeImpl.shouldUpdateInlineDebuggerData` |
| Line moves | with the text, 300 ms after a change; a watch whose place is gone is removed | `XDebuggerWatchesManagerImpl.updateInlines` |
| Adding | a field at the caret; Enter adds the watch, an empty field adds none | `InlineWatchInplaceEditor` |
| Editing | the watch is taken away and the field has its expression; Escape puts it back | `InlineWatchInplaceEditor.cancelEditing` |
| Pop-up | "Add as Inline Watch"; for an inline watch's own value "Edit Watch Expression" | `XDebuggerTreeInlayPopup`, `XDebuggerTextInlayPopup` |

Moving a watch up or down leaves the group out: the first watch below it can't go above it.

Ideate keeps stored inline watches as they are (`JetBrainsWorkspace.saveWatches`) and doesn't show them. Steps:
read and save them, the group and its values, the values behind the lines, then the field in the editor and the links.

## Addendum 2026-12-24 20:10 IST: tabs and size of the value popup (issue 570)

| What | JetBrains Client | Ideate |
|---|---|---|
| Tabs | `VisualizedTextPopupUtil.collectVisualizedTabs`: HTML, XML, JSON, JWT, URL (decoded), Raw. No tab row when only Raw is there | the same (`visualizedTexts`), worked out off the UI thread; Raw shows until then |
| JSON | Jackson's `DefaultPrettyPrinter`: `"a" : [ 1, 2 ]` | the same text, but a number stays as it was written: `1.50`, not `1.5` |
| XML | `javax.xml` with indent 4; entities and outside files aren't read | the same |
| HTML | a Swing `JEditorPane` | the view of Quick Documentation, nothing is loaded (D73) |
| Chosen tab | kept per set of tabs (`DEBUGGER_VISUALIZED_TEXT_SELECTED_TAB#…`) | the same, in `full-value-popup.json` |
| Size | `XDebugger.FullValuePopup`: half the frame until changed | the same on the desktop; on Android it can't be changed yet (D73) |
| Moves | by the tab row (`WindowMoveListener` on the `JBTabbedPane`) | the same; without tabs it doesn't move |
| Too little room | `ScreenUtil.fitToScreenVertical`: lower, on the side with more room | the same; the stored size stays |
| Longest text | 20 MB (`FileSizeLimit`); colours up to 100,000 characters | the same |

Colours: `JsonSyntaxHighlighterFactory`'s and `XmlHighlighterColors`' keys, found by a small scanner in `MarkupColours.kt`. Escapes and entities have no colour of their own, and formatted JSON and XML can't be folded.

## Addendum 2026-12-24 20:32 IST: inline watches are built (`#582`, second part)

- **Shown** as in the table above: the group "Inline Watches", the values behind their lines, and the line that moves
  with the text. They are read from and saved to the workspace file.
- **Added** from the editor's menu ("Add Inline Watch", or "Add to Watches" for an ordinary watch) and from the popup of
  a value behind a line ("Add as Inline Watch"). With an expression at the caret the menu adds the watch at once,
  without one it opens the field.
- **Edited** in a field in the watch's line, from the popup's "Edit Watch Expression". How that differs from IntelliJ is
  D74 in `docs/deviations.md`. The field keeps a text field's height and is centred on the line
  (`InplaceEditor.setInplaceEditorBounds`).
- **The menu's items are the client's.** The backend's `EditorPopupMenu` doesn't have those of `EditorPopupMenuDebug`,
  so Ideate adds these two itself, after Rename, Refactor and Generate. The rest of that group is issue 747.
- **The expression at the caret** is `XDebuggerEvaluatorApi.expressionInfoAtOffset`. Its document id is a
  `serializedValue`: the base64 of the polymorphic rd `RdDocumentId`, not JSON.
- **An undeclared method fails quietly.** `XValueApi.computeExpression` was not in `ValueApiDescriptor`, so Duplicate Watch
  on a value always fell back to the value's name, e.g. `size` instead of `list.size`. The fakes in `DebugSessionsTest`
  now refuse a method that its descriptor doesn't have, or with another number of parameters.
- Checked in the running app on the desktop: both ways of adding, the field, Escape, a click elsewhere, the place links.
  By test only: a folded or scrolled line, an emptied field, the program's end while editing. Not looked at on a phone.
- Left over: dragging a value or text into the watches, and New Watch… while the program runs (issue 748).

## Addendum 2026-12-24 20:39 IST: the execution line and the values move with an edit (`#741`)

The paused line and the values behind the lines had fixed line numbers: Enter above them left both one line too high
until the next pause. IntelliJ keeps both as marks in the text, so nothing is sent by the backend. Ideate moves them in
`ClientSession.moveExecutionPoint`:

| What | Where its mark is | IntelliJ | Enter in the middle of the line |
|---|---|---|---|
| Execution line | the line's first character that is no space | `MarkupModelImpl.addLineHighlighter` | it stays |
| Values, inline watches | the line's end | `XDebuggerInlayUtil`, `addAfterLineEndElement` | they go down |

A deleted line takes its band and values away; Undo of that doesn't bring them back, the next pause does.
Checked in the running app on the desktop: Enter above, then Undo. By test only: the deleted line and Enter in the line.
Left out: values of a second program that is paused in the same file, while its tab isn't the selected one.

## Addendum 2026-12-24 21:46 IST: the debugger's items in the editor's menu (`#747`)

- **Why they were missing:** the backend never sends them, and Ideate dropped nothing. `RunToCursorAction`,
  `ForceRunToCursorAction` and `EvaluateInConsoleAction` are `SplitDebuggerAction`s, whose behaviour is
  `ActionRemoteBehavior.FrontendOnly`: JetBrains Client adds the rows of `EditorPopupMenuDebug` itself. Their keys
  (on macOS ⌥F8, ⌥F9 and ⌥⌘F9) did nothing for the same reason. Both now go through `ClientSession.debugAction`.
- **Run to Cursor** is `XDebugSessionApi.runToPosition(sessionId, sourcePositionDto, ignoreBreakpoints)`; Force Run to
  Cursor is the same with `true`. Example with a breakpoint on line 11 of a loop and the caret on line 10: Force goes to
  line 10 of the next round, past the breakpoint.
- **Not there or grey:** in a context menu IntelliJ leaves out a debugger's action that can't run
  (`XDebuggerActionBase.myHideDisabledInPopup`), so the rows are missing without a paused program. Run to Cursor also
  needs `isRunToCursorActionAllowed` of the session's state.
- **Evaluate Expression…** uses the Evaluate field: D77 in `docs/deviations.md`. The dialog is issue 755.
- **Evaluate in Console is left out.** IntelliJ shows it only when the program's console takes code
  (`XEvaluateInConsoleFromEditorActionHandler.getConsoleExecuteAction`, e.g. a Python console). Ideate has no such console.
- **A click on a line number** doesn't run to the cursor in IntelliJ's new UI
  (`GutterUiRunToCursorEditorListener.isEnabled`). A button at the line under the mouse does it instead: issue 756.
- Checked in the running app on the desktop: the menu, the three keys, the closed window, the Console view, the list of
  recent expressions. Not by touch.

## Addendum 2026-12-24 22:32 IST: "View as" with Auto and the renderers (`#745`)

- **Classes:** `ViewAsGroup`, `RendererAction` and `AutoRendererAction` make the menu, `JavaValueDescriptorState` holds
  what it shows. Ideate has them as `viewAs` (`DebugToolWindow.kt`) and as `DebugValue.renderer` and `renderers`.
- **Where the entries come from:** the value's `JavaValueDescriptor` has two streams. `applicableRenderersFlow` sends the
  renderers that fit, e.g. `[{"id":{"uid":7},"name":"Collection"},{"id":{"uid":8},"name":"Object"}]`; `rendererFlow` sends the
  one in use, e.g. `{"id":{"uid":7},"name":"Collection"}`. As JetBrains Client does, Ideate reads both for every Java value
  as soon as its descriptor arrives, for as long as the value is in the tree.
- **The menu:** Create Renderer, Auto (only with more than one renderer), then one row for each renderer with a mark at the
  one in use. Without a fitting renderer "View as" is grey, as an IntelliJ group without entries.
- **A click** is `JavaDebuggerSessionApi.setRenderer({"uid":8}, [value id])`, and `setRenderer(null, …)` for Auto. The new
  text comes by itself through the stream of the value's parent. What is under the value is asked for again
  (`XValueNodeImpl.clearChildren`), as another renderer can show other children.
- Checked in the running app on the desktop with an `ArrayList` of two texts: the menu shows Auto, List (marked), Collection,
  toString and Object. Object shows the fields `elementData`, `size` and `modCount` in place of the two elements and moves the
  mark; Auto brings the elements back. The inline values in the editor follow. Not by touch.

## Addendum 2026-12-24 22:12 IST: the value of an expression in the text (`#743`)

- **Three ways**, as in `ValueLookupManager` and `QuickEvaluateAction`:

| How | Asks after | Runs methods | Shows |
|---|---|---|---|
| mouse over the text | 700 ms without a move | no | a tip; with children an arrow in it, a click opens the tree |
| Alt held over the text, then a click | at once | yes | the tree or text at once, a tip for a plain value |
| Quick Evaluate Expression (⌥⌘F8) | at once | yes | the same, under the caret |

- **What is evaluated:** the backend says what is at the place, `expressionInfoAtOffset(frame, document, offset,
  sideEffectsAllowed)`. Example: over `names` in `names.get(0)` it answers `names`, over `get` nothing for the mouse and
  `names.get(0)` for a click. With a selection around the place, the selected text is taken instead (not for the mouse).
- **How:** `evaluateXExpression` with the origin `EDITOR` and the expression's own place. "Evaluating…" shows after 200 ms.
  An error shows only for a click or the key; the mouse then shows nothing.
- **Shape:** `QuickValue` (range, tree) comes from `DebugSessions.quickValue`; `QuickValueTips` holds the tip; the popup
  is the one of the inline values, without its watch link. The expression is marked with `EVALUATED_EXPRESSION_ATTRIBUTES`,
  on the paused line with `EVALUATED_EXPRESSION_EXECUTION_LINE_ATTRIBUTES`.
- **The tip closes** with a key, scrolling, another text, another frame, and when the mouse has left the expression and the
  tip for 300 ms.
- **Left out:** `evaluateInDocument`, for debuggers that evaluate by place and not by text; Java's isn't one.
- **A click with a shortcut asks the window's own actions first**, as a key does: `KeymapDispatcher.windowActions`, set by
  `ClientScreen`. Before, Alt+click sent Quick Evaluate Expression to the backend, which showed nothing; the same held for
  Go to Line, Resume and the others when the keymap gives them a click.
- Checked in the running app on the desktop (22:33 IST): the tip, its tree, a tip on the paused line, no tip over a method,
  the underline and click with Alt, the key at the caret and with a selection, Escape. Not checked: closing by scrolling, an
  expression with an error, by touch (only the key's action is there, the mouse's ways are not).

## Addendum 2026-12-24 22:39 IST: watches without a paused program, and by dragging (`#748`)

- **While the program runs** IntelliJ keeps the watches in the tree: `XVariablesView.clear` makes a new root without a
  frame, whose watches have a name and no value, above "The application is running". Example: a watch `total` shows as
  `total = 3` at a breakpoint and as `total` after Resume. New Watch…, Edit, Remove and the others work there.
- **In Ideate** `DebugTab.withoutFrame` holds that tree, and `DebugTab.variables` gives it or the pause's. The backend's
  message is a row of it (`DebugVariables.saying`), no tree of its own any more.
- **What can be dragged with the mouse:** a value or a watch of the variables (`XDebuggerTreePanel`), and the selected text
  of an editor. Let go on the variables it becomes the last watch (`XWatchesViewImpl.drop`); a value gives its evaluation
  expression, e.g. `names.get(0)`, and nothing without one. A row does nothing on itself.
- **How:** `WatchDrag` in `WatchDrag.kt`, one per project, follows the mouse after 5 dp and draws the picture and the hint
  "Add to watches". The editor asks it through `InlineValueLinks`, as `EditorView` has no room for another variable.
- **Only while the variables show** does a press in the selection drag the text; otherwise it selects as before. Text let
  go in the editor would move in IntelliJ: issue 767.
- **Left out:** dragging from the Evaluate field and the popups, from other apps, and more than one value at a time
  (Ideate's tree selects one).
- **The gutter's menus** have none of the debugger's items (`EditorPopupMenuDebug` is a part of the editor's own menu):
  `BackendMenu.isEditorPopup`, issue `#771`.
- Checked in the running app on the desktop (22:58 and 23:35 IST): dragging a value and selected text, a click in the
  selection, the watches while the program runs, New Watch… there (`1 + 2` shows ` = 3` at the next stop), the run icon's
  menu at a breakpoint. Not checked: Edit and Remove while the program runs, by touch.

## Addendum (2026-12-24, 23:12 IST): why the buttons stopped after a reconnect (issue 508)

Above it says that the backend made two editors for a file and cancelled every action update from then on. The first half is
right; the cause was ours. JetBrains Client has two editors of one file with every Split Right, and the backend answers the
updates of both. Ideate let the second text control replace the file's edit session. The backend sends a document's text
once, so the new session never got a text or versions, and each update sent with its data came back cancelled.

A second editor joins the file's edit session now (issue 737, `EditSession.addEditor`). `ClientSession.openFile` still asks only
once for a file that is on its way. The traces are in [editor-splits.md](editor-splits.md), section 4.

## Addendum 2026-12-25 00:00 IST: the button at the line under the mouse (`#756`)

- **What IntelliJ does** (`RunToCursorService`, `XDebuggerInlayUtil`'s hover): while the program is paused, the line under
  the mouse has a button, Run to Cursor, or Resume at the line the program stands at. It shows with the mouse in the
  gutter or left of the text, only at lines that can hold a line breakpoint.
- **Where:** an indented line has it inside the text's left edge, at the first column. A line without room there, e.g. a
  last `}`, has it in the gutter, unless a fold arrow or an icon is there. An empty line has none.
- **In Ideate:** `RunToCursorButton` holds the place and draws it; it hangs on `InlineValueLinks`, as `EditorView` has no
  room for another variable. `canRunTo` asks the line's breakpoint types for one with a hover icon.
- **The position needs the line's start:** the backend uses the offset it is sent
  (`SerializedXSourcePosition.getOffset`). With -1 the program ran to its end. `DebugPosition.ofLine` gives e.g. line 1,
  offset 4 for `two` in `one\n  two`.
- **The bulb moves away** while the program is paused: to a line next to the caret's and 24 dp to the right.
- **Left out:** more actions in the button (`XDebugger.RunToCursorInlayExtraActions`), the setting
  `debugger.inlay.run.to.cursor`, the hover colour over a line with its own background other than the program's line. By
  touch there is no button: it needs a mouse. A key hides it only when pressed in the editor.
- Checked in the running app on the desktop (23:53 to 00:00 IST): the button at an indented line, in the gutter at the
  last `}`, none at the method's line, a click runs to line 11, Resume there runs on, the bulb's place. Not checked: a
  light theme, by touch.

## Addendum 2026-12-25 00:22 IST: dragging selected text in the editor (`#767`)

- **What IntelliJ does** (`EditorImpl.runMouseDraggedCommand`): a press inside the selection that moves 5 px drags the
  text. A drop in the text moves it, a drop on the watches adds a watch. With the setting "Move code fragments with
  drag-and-drop" off (`IS_DND_ENABLED` in `editor.xml`) the drag selects, and nothing goes to the watches either.
- **In Ideate:** `dragsSelection` starts the drag that the watches already had, and `WatchDrag.overEditor` holds the place
  in the text. `EditSession.drop` sends one `RdApplyPatchRequest` with the insertion and the deletion; see D82 in
  [deviations.md](../deviations.md) for the indentation. The moved text is selected afterwards, the caret at its start.
- **Copy instead of move:** ⌘ on a Mac, at the press or later; ⌥ only when it is pressed after the drag began, as ⌥ with
  the press selects a column. Ctrl on the other systems.
- **Nothing changes** when the text is dropped inside the selection, after Escape, or when the file is read-only.
- **Left out:** no scrolling by itself at the editor's edge (the wheel scrolls during the drag), no drop in another
  editor, no other mouse pointer for a copy, no drag with several carets. A finger's long press and drag still selects.
- Checked in the running app on the desktop (00:20 to 00:22 IST): the move, one Undo for it, the copy with ⌘, a drop
  inside the selection, a click in the selection, the drag to the watches. By tests only: Escape, a refused change, the
  setting. Not checked: ⌥ pressed during the drag, Linux and Windows.
- The buttons of `#756` were also looked at in the light theme (00:27 IST): Run to Cursor on the editor's background and
  the white Resume on the program's line can both be read, and so can the drop caret.

## Addendum 2026-12-25 08:49 IST: the Evaluate dialog, expression mode (`#755`)

Evaluate Expression… opens the dialog now, so D77 is withdrawn. D83 in [deviations.md](../deviations.md) says what differs.
Still to come: the code fragment mode, then the menu of the values.

Measured in JetBrains Client 263.7307 (dark theme, macOS, 25 Dec, about 08:16 IST), in dp:

| Part | Size |
|---|---|
| Window | 500 x 350 with the title (29); at least 474 x 182; in the middle of the main window; title "Evaluate" |
| Insets | 8 top and bottom, 12 left and right |
| "Expression:", "Result:" | 17 high; the field 5 below the first |
| Field | 34 high with 3 of insets, drawn 28; the expand icon, a divider, the arrow |
| "Use ⇧⌘⏎ to add to Watches" | 11 pt, secondary colour, right; 22 high with 2 above and 6 below |
| Result | the rest; rows 24 high, 4 above and below; "Nothing to show" while empty |
| Code fragment mode | "Code fragment:" 17; the editor 92 high with a border of 1; "Use ⌥↓ and ⌥↑ to navigate through the history" 14 high; the divider 7, half and half |

- **What IntelliJ does:** the dialog opens with the selected text or the expression at the caret, all of it selected, and
  evaluates nothing. Enter, the button and nothing else evaluate; the focus stays in the field. The answer is the row
  `result = …`, selected and open; an error is a red row without `result`. ⇧⌘⏎ adds a watch and evaluates nothing.
  After a step or Resume the text and the old result stay. A slow expression shows "Evaluating…"; its answer goes
  nowhere once another one was sent. The dialog closes with its debug session.
- **In Ideate:** `session/EvaluateDialog.kt` holds what the dialog does, `DebugSessions.evaluateInDialog` asks the backend
  (origin `DIALOG`) and then loads the variables again, as an expression can change them.
- **Which editor has the keys:** each window keeps its own focus. With the dialog's field focused, a click in the main
  editor moved the caret of the field. `WindowFocus` remembers each window's embedded editor, and the window that is
  clicked or activated tells the session. The fields of the Breakpoints window had the same fault.
- **Left out:** the Help button (Ideate's dialogs have none), Alt+R for the tree, and the selected variable of the Debug
  window as the expression.

## Addendum (2026-12-25 09:21 IST): code fragments in the Evaluate dialog

Measured in JetBrains Client 263.7307, in a dialog of 500 × 350:

| Part | IntelliJ | Ideate |
|---|---|---|
| Label "Code fragment:" | 17 high | the same |
| Editor | 476 × 92 with a border of 1, collapse icon at its top right | the same |
| Hint "Use ⌥↓ and ⌥↑ to navigate through the history" | 11 pt, at the right, 14 high | the same |
| Splitter | 0.5, divider 7, saved as `#xdebugger.evaluate.splitter` | the same; a pane keeps 60 dp at least, so in a small dialog the ends are nearer than IntelliJ's 20 % |

- `XDebuggerEvaluationDialog.switchToMode`: the expand and collapse icons, Shift+Enter in the
  fragment and Alt+M change the mode. Text, caret and result stay. The mode the user chose last is
  kept, in Ideate's own settings. A selection with a line break opens as a code fragment whatever the
  kept mode is, and doesn't change it.
- Enter is a new line in a fragment, Ctrl+Enter evaluates. In IntelliJ Ctrl+Enter comes from the
  dialog's default button; that is read in the sources, not tried.
- Fragments have a history of their own (`evaluateCodeFragment`). ⌥↓ goes to the older one, ⌥↑ back.
- An empty expression is sent as IntelliJ does; the Java debugger answers "undefined".
- The size of the dialog is kept, `DialogWrapper.getDimensionServiceKey` is `#xdebugger.evaluate`.
- The result was loaded by the part that shows it. Each mode has its own, so a change of the mode
  while the children were on their way listed them twice. The dialog loads it now.
- The result has no background of its own: in IntelliJ dialog and tree are both `#F7F8F9` in Islands
  Light, but Ideate's dialogs are white there, and a grey tree stood out.
- The Debug window's own field shows line breaks when it is expanded; they stayed folded.

## Addendum (2026-12-25 09:55 IST): the menu of a value in the Evaluate dialog's result

- The result has the menu and the keys of the Debug window's variables, as in IntelliJ, where
  `XDebugger.Evaluation.Dialog.Tree.Popup` holds only `XDebugger.ValueGroup`. Both use
  `ValueActions`. Add to Watches is part of that group, so the variables' menu has it now too.
- After a Set Value anywhere, the result is not evaluated again; only what is in it is asked for
  again (`EvaluatingExpressionRootNode.rebuild`). So `total` set to 50 on the result's own row still
  shows the old 3 there, while the Debug window shows 50. IntelliJ creates the result with
  `contextSet = true` (`JavaDebuggerEvaluator`), and `JavaValue.computePresentation` then keeps the
  value it has. Read in the sources, not tried in IntelliJ.
- The backend sends no new text for a result that did not change, so Ideate puts the old one back
  in place of "Modifying value...".
- An error from Set Value shows in the main window; the Evaluate dialog is hidden until OK, then it is back.
- Entries of `XDebugger.ValueGroup` that are still missing: issue 863.
- The white background of Ideate's dialogs in Islands Light: issue 864.

## Addendum (2026-12-25 10:45 IST): Copy Name and Evaluate Expression… in the menu of a value (issue 863)

- In IntelliJ's order: Set Value, Copy Value, Copy Name, a separator, Evaluate Expression…, Add to
  Watches. `ValueActions` has them, so the Debug window and the Evaluate dialog's result both do.
- Copy Name (`XCopyNameAction`) copies the row's name, e.g. `total`. It is on for a value and a
  watch, off for a group or a message.
- Evaluate Expression… (`XDebuggerEvaluateActionHandler`) asks the backend for the value's own
  expression (`XValue.calculateEvaluationExpression`), e.g. `this.total` for the field `total`, and
  opens the Evaluate dialog with it selected. A watch gives its own. Nothing is evaluated by that.
- It is on while the program is paused. IntelliJ has it on for every row and opens the dialog empty
  where there is no expression; Ideate greys it for a group and a message. Whether a value has an
  expression is known only after asking: without one the dialog opens empty, or keeps its text when
  it was open.
- From the result of the Evaluate dialog the expression goes into the same dialog's field; the last
  result stays until the next Evaluate (D83).
- The entry shows no key: ⌥F8 takes the editor's expression, also when the focus is in the tree. In
  IntelliJ it takes the selected value there. Open in issue 863.

## Addendum (2026-12-25 11:05 IST): ⌥F8 with the focus in a tree of values (issue 863)

- Evaluate Expression… (⌥F8, Alt+F8 on Windows and Linux, or the keymap's own key) takes the
  selected value while the focus is in the Debug window's values or in the Evaluate dialog's result,
  as `XDebuggerEvaluateActionHandler.extractFocusedDataContext` does. With nothing selected the
  dialog opens empty. With the focus elsewhere it takes the editor's expression, as before.
- The window gets its keys before the focused view, so the tree can't take this one as it takes F2.
  The tree says that it has the focus (`FocusedValues`), and the one action asks for that.
- Each window keeps its own focus while another one is used (`WindowFocus`): the tree of the window
  used again has the key again, as an embedded editor has its keys.
- The entry in a value's menu shows the key now.
- Not the same as IntelliJ: from Ideate's own main menu, whose popup takes the focus, the action
  still uses the editor's expression.

## Addendum (2026-12-28 01:21 IST): several selected values (issue 952)

The variables and the Evaluate dialog's result can have several selected rows. What each action does with them, and
the difference in their order (D117), is in the last addendum of [tree-several-rows.md](tree-several-rows.md).

## Addendum (2026-12-28 03:13 IST): typing in the list of frames finds a frame (issue 844)

`XFramesView.installSpeedSearch` gives the list a `ListSpeedSearch`. `FrameList` uses the trees' `TreeSpeedSearch` for it,
with the same field, keys and marks (table in [tool-windows.md](../tool-windows.md), issue 837).

- It searches all the text a row shows, the grey part too (`getStackFramePresentableText`). Example: with `main:5, Main`
  selected and `forEach:75, Iterable` below it, `fo` selects `forEach:75, Iterable` and shows its variables, as a click does.
- While the field is open Backspace takes a letter away; on macOS it resets the frame otherwise.
- Speed Search in ⋮ opens the field of the frames, the first list of the window, not the one of the variables.
- Not there: the search in the thread box's list. IntelliJ also has it in the list of threads of its other layout
  (`XThreadsFramesView`), which Ideate doesn't have.

## Addendum (2026-12-28 03:32 IST): Pin Tab, and which tab a new run takes (issue 817)

The client decides which tab a new run takes, not the backend: `XDebugSessionTab.showTab` →
`RunContentManagerImpl.showRunContent` → `getContentFromManager`. So the pin stays in the client too. Measured in
JetBrains Client 263.7307.200 with two small programs, `PinA` and `PinB`, that end at once:

| Tabs before | Then | Tabs after |
|---|---|---|
| `PinB`, ended | Debug `PinA` | `PinA`: the tab of the other program is gone |
| `PinA`, ended and pinned | Debug `PinA` | the pinned `PinA`, and a new `PinA` beside it, selected |
| `PinA`, ended and pinned, the only one | Rerun in this tab | the same: the pinned one stays, a new one beside it |
| two `PinA`, both ended, no pin, the second selected | Rerun | two: the new run took the second one's place |

A new run takes an ended tab without a pin: one with the same name, else any; of several, the selected one. With none it
gets a tab of its own at the end. Ideate looked only for the same name, so each run of another program left one more ended
tab; it follows the table now (`DebugState.replacedBy`).

- `DebugTab.pinned` keeps the pin. The tab's menu and the pin in place of the ✕ are the ones of the backend's tabs.
- A pin is gone when its tab is closed.
- Not there: the advanced setting "Make configurations pinned by default" (`start.run.configurations.pinned`), which pins
  each new tab. Ideate doesn't read it.

Checked in Ideate on macOS, 2026-12-28 03:39 IST, against a 263.7307.200 backend: "Pin Tab" in the tab's menu puts a pin in
place of the ✕; Rerun in the pinned, ended tab opens a second tab beside it; Debug of another program then takes the second
tab's place, and the pinned one stays; a click on the pin brings the ✕ back. Not checked: touch, and the tab menu on Android.

## Addendum (2026-12-28 08:56 IST): four entries of Java's debugger in a value's menu (issue 863)

The backend does the work and opens its own dialogs; Ideate only asks. The rules come from the open sources:

| Entry | Place | When | Call |
|---|---|---|---|
| Show {type} Objects…, e.g. "Show ArrayList Objects…" | after Add to Watches | on when the value is an object and the program can list objects; without an object it is "Show Instances", off | `showInstancesDialog` |
| Calculate Retained Size… | after it | there when the program can evaluate and the memory agent is on; on for an object | `showCalculateRetainedSizeDialog` |
| Mute Renderers | after View as | every Java program; a mark while muted | `muteRenderers` |
| Customize Data Views… | last | every Java program; not in the Evaluate dialog's result | `showCustomizeDataViewsDialog` |

- Classes: `ShowInstancesByClassAction`, `CalculateRetainedSizeAction`, `MuteRenderersAction`,
  `CustomizeContextViewAction`; the program's state is `JavaDebuggerSessionDto`.
- The mark of Mute Renderers follows the backend, not the click.
- The memory agent is `ENABLE_MEMORY_AGENT` in the client's `options/debugger.xml`, off when it is missing, as in every
  release build. So Calculate Retained Size… is not there until the agent is switched on.
- Muting or changing the data views ends in `SettingsChanged` for the session. The values are asked for again then, as
  after a new value.
- Order and texts are from the sources and were not compared with JetBrains Client.

Seen in Ideate with a scratch backend and `list = new ArrayList<>(…)`, `count = 2`:

- Show ArrayList Objects… lists 51 instances; Calculate Retained Size… says 48 B, shallow 24 B. For `count` both are off.
- Mute Renderers: `size = 2` becomes `size = … size()` at once and comes back when it is switched off.
- Customize Data Views…, "Show hex value for primitives", OK: `count = 2 (0×2)` at once.
- If the agent is on in the client but off on the backend, the backend's dialog says that the agent couldn't be loaded.

Not checked: touch, a program of another debugger, and Mute Renderers from the Evaluate dialog (only seen in its menu).

## Addendum (2026-12-28 09:24 IST): Evaluate Expression… from the main menu (issue 863)

The addendum of 2026-12-25 says that from Ideate's own main menu the action uses the editor's expression. It doesn't: it
takes the value selected in the tree that had the focus, as in IntelliJ. The tree keeps its focus while a menu is open.

Seen in Ideate on macOS, with values selected in the variables: Run | Debugging Actions | Evaluate Expression… opened the
dialog with `alpha`, Find Action with `beta`. The menu inside the window, as on Android, is covered by a test
(`EvaluateDialogTest.aMenusEvaluateTakesTheTreesValue`). Not checked: a real mouse, the menu bar of macOS, and Android itself.

## Addendum (2026-12-28 09:36 IST): Pin to Top (issue 863)

A pinned member is the first one in every value of its type, e.g. `size` in each `java.util.ArrayList`. The client does it
alone; the backend only says what can be pinned (`XValueDto.pinToTopData`, `XPinToTopData`).

| Row | `canBePinned` | Its type (`tag`) | Entry in the menu |
|---|---|---|---|
| `list`, a variable of the frame | true | `java.util.ArrayList` | off: a frame has no type |
| `size` under it | true | `int` | "Pin to Top", then "Unpin" |
| `0`, an array's element | false | | not there |

- What is kept is the parent's type and the row's name: `<PinnedItemInfo parentTag="java.util.ArrayList" memberName="size" />`
  in `<pin-to-top-manager><pinned-members>` of the project's `XDebuggerManager`, beside the watches. The form follows from
  `PinToTopManagerState`; it was not compared with a file that JetBrains Client wrote.
- `customMemberName` and `customParentTag` take the place of the name and the type; `pinned`, when it is there, wins over
  the kept list.
- A pinned row has `pinnedItem.svg` for its icon. Over another row that can be pinned the mouse turns the icon into
  `unpinnedItem.svg` after 300 ms, and a click on the icon pins or unpins; the row is selected too.
  A finger's tap there only selects the row (D123).
- The same holds in the Evaluate dialog's result and in the popup of a value in the editor.
- The entry stands before View as. IntelliJ's place depends on the order its plugins load in; it was not compared.
- Classes: `XDebuggerPinToTopAction`, `XDebuggerPinToTopManager`, `PinToTopUtil`.

Seen in Ideate on macOS with a scratch backend and `new Throwable()` as the expression: a click on the icon of `cause` put it
before `backtrace`, the project's file had the entry, and Unpin took both back. Not checked: touch, the popup in the editor
and the Evaluate dialog by hand, a real mouse.

## Addendum (2026-12-28 09:52 IST): Mark Object… (issue 863)

A label on an object, so that it is known again wherever it turns up. The backend keeps the marks and tells every value of
the same object (`XValueDto.valueMark`); the client asks nothing again.

| Row | `canMarkValue` | `valueMark` | Entry in the menu | The row |
|---|---|---|---|---|
| `list`, an object | true | none | "Mark Object…" | `list = …` |
| `list` after it | true | `first` | "Unmark Object" | `[first] list = …` |
| `count`, an int | false | none | not there | `count = 2` |

- It is the first entry of its group, with the shortcut of Toggle Bookmark: F3 on macOS, F11 elsewhere. As in the other
  entries, the keys are fixed and don't follow a changed keymap.
- "Select Object Label" suggests the value's name. An empty label marks nothing.
- The label is bold and in the mark's colour, in the variables, the Evaluate dialog and the popup of a value in the editor,
  not in the values shown behind the code.
- Ideate sends no colour and the backend then takes red. A mark with another colour, set by another client, shows in that
  one. The button that chooses the colour is missing: issue 1004.
- Classes: `MarkObjectAction`, `XMarkObjectActionHandler`, `ValueMarkerPresentationDialogBase`, `XValueNodeImpl.updateText`.

Seen in Ideate on macOS with a scratch backend: `list` marked, the result of the expression `list` had the label at once, and
F3 on the result took both away. Not checked: touch, the Evaluate dialog and the editor's popup by hand, a mark from another
client (only in a test), and the dialog's sizes against JetBrains Client.

## Addendum (2026-12-28 10:04 IST): View Text (issue 863)

The text of a value in a window of its own, which doesn't block. It is the text that Copy Value copies.

| Selected | Entry in the menu | Window |
|---|---|---|
| `greeting`, a String that can be set | "View/Edit Text" | the text to edit; Set and Close |
| `count`, an int | "View Text" | `2`, only to read; Close |
| both | "View Text" | `greeting = "say "hi""` and `count = 2`, a line each; Close |

- Whether it is a String comes from the backend (`JavaValueDescriptor.isString`). The entry is off when Copy Value is.
- Set works after the first change. It sends the text as a Java literal: `a`, a line break and `"b"` go as `"a\n\"b\""`.
  An error shows in the dialog that Set Value uses.
- The entry stands between Pin to Top and View as, and the text area is 300 x 200, both as in the sources.
- The window keeps its place and size for each project. A saved window narrower than 350 came back 350 wide, the least width
  of a project window; dialogs now keep their own size.
- One window at a time: a second View Text takes the place of the first, where IntelliJ opens another window.
- Classes: `ViewTextAction`, `ViewTextActionBase`, `TextViewer`.

Seen in Ideate on macOS with a scratch backend: both windows, and Set gave `greeting` a new text with quotes and a line break.
Not checked: touch, several rows and the Evaluate dialog by hand, an error from Set, a very long text, and the look against
JetBrains Client, e.g. the 3 before the text.

## Addendum (2026-12-28 11:10 IST): Inspect…, and a window for each value (issue 863)

Inspect… is the first entry of a value's menu, on for one value. It opens the value as a tree in a window that doesn't block.

| Step | Shown |
|---|---|
| Inspect… on `point` | window "Inspect 'point'", `point` open and selected |
| `corner` selected, Set As Root | `corner` is the only top row; the title stays |
| Back, or Alt+Left | `point` again, open as before |
| Inspect… on `point` again | a second window |
| a value is set in the same pause | the children are asked for again |
| Step Over in the same method | after the pause, `point` evaluated again, with its new values |
| Step Into another method, or the program runs on | the old tree in grey, with the line "These values are from an earlier pause of the program." |

- View Text now opens a window each time too, so text typed in one stays when another opens. This replaces "One window at a
  time" in the addendum above. The open windows are one list, `DebugState.valueWindows`.
- Set As Root is on for a row below the top that can be opened. There is room for 11 roots besides the first.
- It keeps its place and size for each project; a second window opens at the same saved place, as in the sources.
- Classes: `XInspectAction`, `XInspectDialog`, `XDebuggerTreeCreator`, `DebuggerTreeWithHistoryPanel`.

### At a later pause (deviation D124)

The backend forgets a pause's values when the program goes on. In JetBrains Client an open Inspect window stays at
"Collecting data…" after one Step Over (measured 2026-12-28). Ideate asks for the value's expression when the window opens, and
evaluates it at each later pause.

| Inspected | Its expression | At the next pause |
|---|---|---|
| the variable `list` | `list` | evaluated again |
| a field | `((Point)this.point).x` | evaluated again; a cast is no call |
| an element of a list | `list.get(0)`, if the backend gives a call | grey: a call could change something |
| a result or a watch, and every row in it | `counter.incrementAndGet()` | grey: it would count one up at each step |
| `total` after a step into another method, thread or depth of the stack | `this.total` | grey: it may belong to another object |

- Grey, too, when the evaluation fails. The next pause in the same method tries again.
- For half a second after the program goes on, the old values stay as they are, so that a step doesn't flicker.
- Old values: no menu, Set As Root is off, a row that wasn't loaded doesn't open, and Copy Value works on what is loaded.
- Limits: a call is found by the expression's text, in Java's form only. The same method can be called again at the same depth
  for another object, e.g. `a.sum()` and then `b.sum()`: `this.total` is then the second one's. While the frames aren't loaded,
  the depth isn't known and isn't compared.

### Measured in JetBrains Client (2026-12-28, 263.7307.200)

| Window | Size | Parts |
|---|---|---|
| Inspect 'list' | 210 × 581 at the first opening | title 29; insets 8, 12, 8, 12; toolbar 34 with buttons 26 × 24; framed tree, rows 24 |
| View/Edit Text | 324 × 287 | framed text 300 × 200; Set (off until the text changes), Close |

Ideate's Inspect window is 400 wide at first, part of D124: the line about old values and most values don't fit in 210.
The title bar's button closes View/Edit Text without a question, also with changed text (`DialogWrapper.doCancelAction`).

### Seen live, and not checked

Seen in Ideate on macOS with a scratch backend: `list` over four pauses (size 2, 3, 4, with the new elements); a new root and
Back; `list.size() + 100` grey after one step; grey in another method, and after Step Out current again with the same rows open;
in a method that calls itself, `depth` stays 2 in grey while the deeper call has 1; two windows of each kind, where typed text in
the first View/Edit Text stays; Close shuts only its own window.
Not checked by hand: a phone's size and touch, a value set while it is inspected, Escape, Forward, several threads, a language
other than Java.

## Addendum (2026-12-28, 12:00 IST): Show types is left out, D125 withdrawn

"Show types" in a value's menu switches the type in front of a value on and off: `list = {ArrayList@1135} size = 2` or
`list = size = 2`. It was tried with the choice in Ideate's own settings (planned as D125), and is left out.

| Sent to the backend | Effect |
|---|---|
| `DebuggerSettings.SHOW_TYPES` = `false` with the project's id | none, also after a step |
| the same without a project's id, at the start and as a later change | none |
| the whole `DebuggerSettings` element | not tried, see below |

- `DebuggerSettings` keeps its state as one XML element, not option by option (`StateStorageBackedByController`), so a single
  option has no key of its own.
- `DebuggerSettings.loadState` first sets every option to its default. An element with only `SHOW_TYPES` would also reset the
  stepping filters, the choice for reloading changed classes and the rest in the backend, without a word.
- Changing one option safely needs the backend's complete settings first. Whether it ever sends them is open: `#1012`.
- After such a change Ideate has to ask for the values itself: `triggerUpdate` rebuilds the backend's side, but no
  `SettingsChanged` comes back (`settingsChangedFromFrontend`).

The number D125 isn't used again.

## Addendum (2026-12-28, 15:15 IST): the backend doesn't send its debugger settings (issue 1012)

No: not when Ideate connects, and not while a Java program is being debugged.

Listened to every settings change the backend sends (`settingsChanges`), with names and sizes only, on a scratch backend:

| When | Changes | `DebuggerSettings` |
|---|---|---|
| Connecting, then 20 to 45 s, three runs | 103 each time, e.g. `ProjectViewState`, `VcsManagerConfiguration`, `XDebuggerSettings.debuggers` | none |
| A debug session of `Forever.java`, 40 s, one run | none | none |

The backend had something to send: its `options/debugger.xml` holds a `DebuggerSettings` with the stepping filters.

This is how the sources declare it: `JavaDebuggerSettingsProvider` says `InitialFromFrontend`. Later changes go both ways, but the
first value comes from the client only, so the client's settings count. `ShowTypesAction` is a `SplitDebuggerAction`
(`FrontendOnly`): it changes the client's own `DebuggerSettings`, and the client saves and sends them. The backend can't
be asked to run the action. "Show types" is on no settings page either.

What that leaves for Ideate:

| Way | What it means |
|---|---|
| As the sources do it: keep a complete `DebuggerSettings` in Ideate and send it | It replaces the backend's own: stepping filters added in IntelliJ on that computer would be gone |
| Read the backend's `options/debugger.xml`, change one option, send the whole | Not IntelliJ's way, and the file can be older than what the backend has in memory |
| Leave "Show types" out | As now; types always show |

Not checked: whether the backend sends the whole element after one of these options is changed on its side, e.g. on the Stepping
page of the settings. That would have been a change of a setting. It also wouldn't help before the first such change. Nor was a pause
at a breakpoint checked.

## Addendum (2026-12-28, 20:29 IST): a value's menu compared with JetBrains Client (issue 863)

The keys come from the active keymap now, in the menu and in the tree:

| Entry | Its keys | `$default` | `NetBeans 6.5` |
|---|---|---|---|
| New Watch… | `XDebugger.NewWatch`, and `NewElement` as in `XWatchesViewImpl` | Insert, Alt+Insert | Ctrl+Shift+F7 and its New… |
| Remove Watch | `$Delete` | Delete | Delete |
| Set Value…, Edit… of a watch | `XDebugger.SetValue` | F2 | F2 |

The value popups keep their fixed F2, as `XDebuggerTreePopup` has it.

Compared with a running JetBrains Client 2026.3 and a remote backend, for an `int`, an array, a list, an object, a string and an
expression the debugger shows by itself (`point.x`). It has these entries that Ideate doesn't:

| Entry | Why not |
|---|---|
| New Class Level Watch…, Filter…, Adjust Range… | Shown in JetBrains Client, but without effect in a remote session, 2026.3 |
| Show types | See the addenda for issue 1012 |
| Show PSI Structure… | Was grey for every value; a tool for plugin developers |
| "Explore Elements" after a list's value | Not built, issue 1036 |

Two more differences are gone: Remove All Watches is enabled as soon as the tree has a row, with or without a watch
(`XRemoveAllWatchesAction.isEnabled`), and New Watch…, Evaluate Expression… and Add to Watches have their icons.

Not tried: these entries for a value inside a class instance, and a newer IntelliJ. The menu of a watch added by hand wasn't
compared.

## Addendum (2026-12-29, 02:58 IST): the toolbar's ⋮ and a frame's menu (issues 1107 and 1108)

**The toolbar's ⋮** (`XDebugger.ToolWindow.TopToolbar3.Extra`) is the last button. It opens IntelliJ's rows, in IntelliJ's order,
as far as Ideate can run them:

- Force Step Over, Force Step Into
- Run to Cursor, Force Run to Cursor
- Show Execution Point
- Evaluate Expression…, Reset Frame

Each row runs the same action as its row in the Run menu and is on when that row is on (`MainMenuClientItems`). The Run
menu's Reset Frame works now too: it takes the current frame back, when the backend allows it (`ResetFrameAction`).
Not there yet: Smart Step Into (issue 1103), Step Out of Code Block, Get Thread Dump, Debugger Settings.

**A right click on a frame** (`XDebugger.Frames.Tree.Popup`) selects the frame and opens a menu with Reset Frame and Copy
Stack. Copy Stack copies the text of all rows, one line each, and " - " with the caption for each separator above a row
(`XDebuggerFramesList.copyStack`). Only plain text is copied; IntelliJ adds the same text as HTML.
Not there yet: Customize Threads View…, Add Stepping Filter…, Export Threads…, Async Stack Traces. Throw Exception and
Force Return change the running program and are left out for now.

## Addendum (2026-12-29, 03:00 IST): plan for Smart Step Into (issue 1103)

Read in `XDebuggerSmartStepIntoHandler` and `XDebugSessionApi` of the IntelliJ sources, not built yet.

**What IntelliJ does.** Smart Step Into (⇧F7) is on while the program is paused and its debugger supports it
(`smartStepIntoHandlerDto`). It asks the backend for the calls on the execution line (`computeSmartStepTargets`):

| The answer | What happens |
|---|---|
| null, or no text editor for the top frame's file | Step Into |
| an empty list | `smartStepIntoEmpty` |
| one call | the program steps into it at once (`smartStepInto` with its id) |
| more calls, each with a range | they are marked in the editor, and the first one is chosen |
| more calls, some without a range | a popup list at the line: icon and text, with the handler's title |

**Choosing in the editor.** All targets have the colour of "Smart step into target", the chosen one that of "Smart step
into selection". ← and → go to the previous and next target, ↑ and ↓ to the nearest one on another line, Tab to the next,
Enter or ⇧F7 again steps into the chosen one, a click into the clicked one. Escape, an edit, or any news of the session
(resumed, paused, stopped, another frame) ends the choice. The first three times a hint above the target explains the keys.

**Steps for Ideate.**

1. `DebugSessionKernel`: the three calls. `DebugSessions`: a `SmartStep(targets, chosen)` in the tab's pause, so that every
   new pause drops it by itself. The table above and the choice of the neighbour are plain functions with tests.
2. `EditorView`: draws the two colours over the ranges, and takes the keys and the click while a choice is open. All other
   keys work as before and an edit ends the choice.
3. The Run menu's row, Find Action, the key from the active keymap, and the row in the Debug toolbar's ⋮ after Force Step
   Into. F7 stays Step Into.
4. The popup for targets without a range uses the existing list popup.

## Addendum (2026-12-29, 03:06 IST): Smart Step Into as built (issue 1103)

- `SmartStep` holds the calls and the chosen one, in `DebugPause.smartStep`: a new pause, news of the session or an edit of
  the paused file ends the choice. `DebugSessions.smartStepInto` does what the plan's first table says. An answer for a
  pause that is over is dropped.
- `SmartStepChoice` marks the calls and takes the keys and the click; `EditorView` only asks it.
- **Differs from IntelliJ:** when the paused line's file is not the tab in front, Ideate does Step Into. The hints
  that explain the keys and describe a call are left out: our hint stands at the caret, not at a call. The popup, for
  calls without a place in the text, opens at the caret and does not mark the selected row's call.

## Addendum (2026-12-29, 03:40 IST): Smart Step Into beside JetBrains Client (issue 1103)

Compared on the Mac on `System.out.println(size(3));`, Islands Dark and Islands Light. The same calls are marked, `size` is
chosen first in both, the fill and frame colours are equal, and a click on `size` stops in `size`. JetBrains Client also
shows the hint about the arrow keys and Escape, which is left out here.

Tried in Ideate only: the arrow key, Tab, Escape, and the shortcut while the Debug window has the focus. Not tried live:
Enter, up and down, a click elsewhere, the row in the ⋮ menu, the popup for calls without a place, and touch.

## Addendum (2026-12-29, 04:37 IST): Smart Step Into, the rest of the live check (issue 1103)

Tried in Ideate on the Mac, on the same line, after the rebase:

- **Smart Step Into** in the ⋮ menu of the Debug window marks the calls like the shortcut.
- ↑ and ↓ move to the other call, and the caret stays where it is. Enter steps into the chosen call. The file's text did
  not change.
- A click beside the calls moves the caret, and the choice stays open. IntelliJ's sources have nothing that closes it on such
  a click either.
- The shortcut pressed while the choice is open steps into the chosen call, as in `XDebuggerSmartStepIntoHandler`.

Still not tried: the popup for calls without a place in the text, and touch.
