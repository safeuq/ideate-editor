# One connection for every open project

Stage 2 of docs/plans/project-tabs.md. Written 2026-11-24, 10:57 IST from a read of
`session/ClientSession.kt` (2 347 lines at 3ab4fc0) and the 263.7307.200 model classes. This is the
design and the order of work; each step gets its own section with names down to functions before
it is built (the standing rule for plans), and the "to verify" points are checked live first.

## What the backend gives us

| Fact | Evidence |
|---|---|
| Every open project is an entry of `protocol.solutionModel.solutions` on the one connection | `ClientSession.createModels`, log "Project … added; showing …" for the second project |
| Almost everything a project shows hangs off its `Solution`: `projectViewModel`, `fileEditorsModel`, `editorTabsModel`, `codeWithMeRunConfigurationsModel`, `navigationBarModel`, `solutionLifecycle`, `isLoaded`, structure, usages | the local `bindSolution` in `createModels` |
| An editor names its project: `TextControlId(projectId, documentId, kind, tabIndex, clientId)`; so does a tab: `RdFileEditorCompositeId(projectId, fileId, index, clientId)` | getters of the classes in `lib/intellij.rd.ide.model.generated.jar` |
| A document does not (`RdDocumentId` has no project); its markup is per project: `RdMarkupKey(projectId)`, plus one without a project | `documentsModel.documents.view` in `createModels` |
| Actions take the project in their context: `ActionTimestampSetModel(listOf(ProjectTimestampModel(projectId)))` | `runProjectAction`, `ProjectWidget`, `RunToolbar` |
| JetBrains Client keeps a window per solution on one connection, all live | the product's behaviour; `ThinClientRdProjectViewSession` |

## Where each thing lives

| `BackendConnection` (new, one per link) | `ClientSession` (one per open project) |
|---|---|
| `Connection.open`, `SplitWire`, `Protocol("ThinClient", …)`, `SingleThreadScheduler(lifetime, "rd")`, the connection's `LifetimeDefinition` | a child lifetime of the connection's, ended when its solution is removed |
| `DefaultRegistryModel` set on `highlighterRegistrationHostModel.registry`, and `schemes` | `applyEditorScheme` reads the shared schemes |
| the request sequence: `requestIds`, `retryTimestamp`, `sendRequest`; `responsesWithTime` handed to every session (each knows its pending ids) | `editSessions`, `earlyPatches`, `documentTexts` for the text controls whose `projectId` is this project's |
| `backendPatches`: handed to every session (`EditSession.concerns(patch)` already filters) | consoles, build trees, terminals of this project |
| `documents.view`: sets the project-less markup once; hands each text control to the session of `controlId.projectId` | the project's own markup under `RdMarkupKey(projectId)` |
| `FleetRpc(protocol.fleetRpcModel, …)`, `BackgroundTasks` | `Completion`, `SearchEverywhere`, `TerminalSessions`, `BuildTrees` made with the shared `FleetRpc` and this project's `dataContextBlob` |
| `vfsModel`, `clipboardModel`, `shellModel.deferredIconReady` (`readyIcons`) | `ProjectWidget`, `RunToolbar`, `projectViews`, `toolWindows`, `backendViews`, `statusWidgets`, `breadcrumbs`, structure, usages |
| `LuxDialogs` and `BackendPopups`: one each; what they show goes to the session on screen | `SessionState` (one per project) |
| the list of open projects (`OpenProject`), for the tabs | |

## Order of work

Each step leaves one project working exactly as today, passes `:compose:jvmTest`, and is checked
live with two projects before the next starts.

1. **`BackendConnection` with no change in behaviour.** Move the body of `ClientSession.connect`
   into it. `ClientSession` receives the connection instead of a `JoinLink`. `ConnectController`
   still makes one connection per session.
2. **Shared state moves over**, one group per commit: the registry and schemes; the request
   sequence; `FleetRpc` and `BackgroundTasks`; vfs, clipboard, deferred icons; popups and dialogs.
3. **A session per solution.** `BackendConnection` makes a `ClientSession` for each entry of
   `solutions` and ends it when the entry goes. The session no longer waits for "its" solution
   (`project`, `isShownProject`, the welcome-project hand-off move to the connection). Text
   controls are routed by `controlId.projectId`.
4. **`ConnectController` shows one of them.** It keeps the connection and `shown`; a tab or a row of
   the widget's popup only changes `shown`. `switchProject`, `SWITCH_WAIT_MILLIS` and the terminate
   frame on a switch go. A lost connection reconnects once and every project binds again. The saved
   screen and `OpenEditors.Slot` are per host path.
5. **Shown and hidden.** A hidden project's editors stop saying they are visible and focused
   (`visibleChangedFromFrontend`, `focusChangedFromFrontend`), its tool windows are not asked for
   content, and popups go to the shown project.

## To verify live before step 3

- Do `fileEditorsModel`, `projectViewModel` and the run widget of a second solution answer while
  the first is bound too? (Expected yes: JetBrains Client does it.)
- Which Fleet RPC services need the project in the call, and whether one kernel connection serves
  both projects' completion, Search Everywhere and terminals.
- Whether the backend sends a document's text controls of both projects to this client when the
  same file is open in both.
- What `focusProjectWindow` and `closeRequested` mean for a client that shows both.

## Addendum (2026-11-24, 11:09 IST): a second solution answers while the first is bound; step 1 done

Checked live before any refactoring (backend on 5997, `alpha` shown, `beta` also open). For the
solution that is not shown, a throwaway change set `solutionLifecycle.readyForExtsRegistration` and
viewed `projectViewModel.panes` and the Project pane's `items`. The backend answered at once, on
the same connection, while `alpha` stayed bound:

```
…/beta isLoaded true
…/beta pane ProjectPane | PackagesPane | Scope
…/beta item 1 beta | item 2 External Libraries | item 3 Scratches and Consoles
```

So the first "to verify" point holds: two solutions can be bound at once. Also seen in the code:
Fleet RPC names a project by `RdCodeWithMeProject.kernelProjectId`, so its services are per project
already.

Step 1 is built: `session/BackendConnection.kt` has the body of the old `ClientSession.connect`
(`open(onAccepted, onLost, onReady)`), the lifetime, the rd scheduler, `close()` and
`ProtocolMarshallers`. `ClientSession` makes one for itself (`connection`), takes its `lifetime`
and `scheduler` from it, and `stop()` calls `connection.close()`. No change in behaviour: connect,
a tab click and the switch were checked live.

## Addendum (2026-11-24, 11:40 IST): every open project now uses the one connection

Built and checked live (backend on 5997 with `alpha` and `beta`, both project tabs clicked back
and forth, a file edited and completion used in each).

What was built:

- `ClientSession` has a new constructor parameter `sharedConnection: BackendConnection? = null`.
  The first session opens the connection; a session for another project gets the first one's
  `connection`, calls `BackendConnection.attach(sessionLifetime, onLost, onReady)` and binds its
  own solution on the protocol that is already there. Its lifetime is nested in the connection's;
  `stop()` closes the connection only in the session that opened it.
- `ConnectController.switchProject(current, hostPath)` no longer disconnects. It keeps the opening
  session in `opener` and the others in `joined` (key: host path, e.g. `/work/beta`), makes a
  joined session the first time a project is shown, and afterwards only changes which session is
  on screen. `stopSessions()` stops all of them. `SWITCH_WAIT_MILLIS` and the `switchedTo` guard
  are gone.
- The log shows one `Connection accepted` for both projects, and
  `Joined the open connection for /work/beta, models created` for the second.

Things that exist once per connection, each found by a failure when two sessions made their own:

| Thing | Where it lives now | What went wrong with one per session |
|---|---|---|
| highlighter registry and colour schemes | `BackendConnection.registry(protocol)`, `schemes` | schemes arrive once; the joined session's editor stayed empty because `state.scheme` was null. A joined session now copies `connection.schemes` and applies the current theme's |
| request id sequence, retry timestamp | `requestIds`, `retryTimestamp` | two sessions would reuse ids on the same wire |
| `CommandChain` | `commands` | the backend's command order is per client, not per project |
| `FleetRpc` | `fleet(protocol)` | a second one took over the first one's streams |
| completion `responseFlow` | `completionResponses(sessionLifetime, handler)` | the backend ended the earlier flow with `RuntimeException: Reconnection` |
| completion `commandFlow` | `completionCommands` | the backend closed the earlier stream: `Fleet RPC stream … (commandFlow) closed` |
| toolbar `factoryId` | `nextFactoryId()` (1, 2, …) | with the constant `1` in both, alpha's project widget showed "beta" |

Also needed:

- A joined session finds its `projectId` in `solutionModel.solutions` by host path.
- Text controls of another project arrive on the same connection. A session skips them and keeps
  their document ids in `foreignDocuments`, otherwise the other project's file showed up as a tab
  named `document-<id>`.
- The markup model without a project (`RdMarkupKey(null)`) is set by the first session only.

Not checked, or left as it is:

- Backend popups and Lux dialogs are bound per session; a session that is not on screen does not
  show its own.
- The tool window layout is one for all projects.
- Closing the last project, and a tab for IntelliJ IDEA Home.
- Seen once in the opening session, one second after connect, not looked into:
  `Out of step with the backend (backend patch expects [-1, -1] …)` while `alpha.iml` was restored.

Live checks here used the two MCP servers of `docs/mcp/setup.md`; the app has to be started with
`-PagentMcpPort=5979` for `ideate-window` to connect.

## Addendum (2026-11-24, 12:00 IST): a project closed and opened again could not expand its tree

Reported with `xtool` and `commons` open: in `commons`, clicking a chevron in the Project tree did
nothing. The app's log gave the sequence:

```
11:43:00 Joined the open connection for …/commons, models created     (its session joins)
11:43:31 Running CloseProject                                         (commons' tab closed while xtool is on screen)
11:43:31 Shown project closed; switching to …/xtool                   (logged by commons' session)
11:43:37 Backend list popup 6: chose 'commons'                        (opened again)
11:43:37 Project … (…/commons) added                                  (no "Joined the open connection" line)
```

Cause, two parts:

1. `ConnectController.switchProject` stopped the sessions of closed projects only after its
   `if (session === target) return`. Closing a tab that is not selected asks for a switch to the
   project already on screen, so it returned before the cleanup and the closed project's session
   stayed in `joined`.
2. Opening the project again took that session from `joined`. Its `solutions.view` was still
   alive, so it bound the new solution, but `loadedChildren` and `tree.expanded` still held the
   old tree's row ids. The new rows repeat those ids, and `expand(nodeId)` sends
   `pane.expand.start` only when `loadedChildren.add(nodeId)` is true: nothing was sent. The root
   showed as expanded with no children.

Reproduced on the test backend with two Gradle projects (`gone`, `gtwo`): show `gtwo`, show
`gone`, close `gtwo` from its tab, open `gtwo` from the project popup → only the root row, External
Libraries and Scratches.

Fix:

- `ClientSession.bindSolution`: when the shown solution ends, `pane = null`,
  `loadedChildren.clear()` and `tree = ProjectTree()`. This also covers the session that opened the
  connection, which cannot be replaced, when its own project is closed and opened again.
- `ClientSession.projectClosed`: set when the project of a joined session closes.
  `ConnectController.switchProject` uses a joined session only while `projectClosed` is false,
  otherwise it stops it and makes a new one (the project starts from an empty screen, as a first
  open does).
- A joined session's `onProjectSwitch` no longer moves the screen when its project was closed
  while another project is shown; the session is stopped and removed from `joined` there.

Checked live with the same steps: the log shows a second `Joined the open connection for …/gtwo`,
the tree is complete and folders expand; the screen stays on `gone` when `gtwo`'s tab is closed.

Not checked: the opening session's own project closed and opened again (the tree reset is there,
other state such as editor tabs was not looked at).

## Addendum (2026-12-02, 02:11 IST): second project opened blank (row 114)

**Reproduction.** Backend on alpha (also xtool), then the project widget's popup, beta (also
commons), New Window. The screen switched to the second project and stayed on an empty Project
tree, "Connecting…" in the editor area, a blank project name, no project tabs and no tool window
stripes beyond Project and Terminal. The log stopped after `Project switch to …/beta` and
`Color scheme Islands Dark ready`; `Joined the open connection for …/beta` never came. Stderr:

```
Uncaught exception in thread rd
java.lang.IllegalArgumentException: Duplicate handler: function backendRegistered
  at …RdSignal.advise
  at …ClientSession.createModels(ClientSession.kt:1869)
```

**Bisect** (same steps each time, fresh data folder, backend restarted before each start):

| Commit | Result |
|---|---|
| 4e55224 (origin/main) | bad: blank, Duplicate handler |
| 5ac8641 (user's packaged build, xtool then commons) | bad: blank, Duplicate handler |
| 46ec772 Shortcut table for the active keymap (row 51) | bad: blank, Duplicate handler |
| 2aa216a (46ec772's parent) | good: tabs alpha / beta, beta's tree |

First bad commit: **46ec772**. 5ac8641 / 4e95914 (row 112) and 2a8a6b0 / 4b6f200 (row 101) are not
the cause; they only sit after it.

**Cause.** Every project's session on the one connection (b1202c4) advises the same
`asyncActionsModel.registerActions` signal. 46ec772 added
`registerActions.advise(lifetime, KeymapShortcuts::backendRegistered)`. `KeymapShortcuts` is an
object, so that function reference is equal in every session, and rd's `Signal.advise` refuses an
equal handler ("Duplicate handler"). The second session's `createModels` threw on the rd thread
and the session never bound its project. A lambda that captures nothing would fail the same way:
Kotlin makes it one shared instance.

**Fix.** `adviseActionRegistrations` in ClientSession.kt advises the keymap with a lambda that
captures the session's lifetime (a new handler per session) and `actionSearch::backendRegistered`
(bound to the session's own ActionSearch). Row 112's composite map is per session and was not
touched.

**Test.** `SecondProjectSessionTest.everyProjectSessionOnOneConnectionAdvisesActionRegistrations`
advises one `Signal` for three sessions and fires it. With the old function reference it fails with
`Duplicate handler: function backendRegistered`; with the fix it passes. :compose:jvmTest 461
tests, 457 passed, 4 skipped, 0 failed.

**Live after the fix.** alpha, then beta from the popup: tabs alpha / beta, Main.java opened,
click at the end of line 2 put the caret there, typing ` // b` showed, Cmd+Z removed it. gamma from
the popup: three tabs, gamma's tree. beta's tab close button closed beta (the backend closed the
project; Search Everywhere's Close Project says it is not supported yet). alpha after that: Main.java
through Search Everywhere, click and typing work, Cmd+Z undid. xtool, then commons from the popup:
tabs xtool / commons, commons' tree and its README open. Row 112's diff case was not repeated
(alpha had no changes to diff).

## Addendum (2026-12-02, 02:31 IST): a project that fails to start shows the error (row 118)

**What happens now.** A project whose session throws while it starts is closed, as its tab's close
button closes it, and the user is told why. Before, the throw escaped into rd (row 114's bug) and
the user saw a blank project ("Connecting…", empty tree, no tabs) with the trace only on stderr.

**The guarded step.** `ClientSession.runStartStep(name) { … }` wraps `createModels` in both places
it runs on the rd thread: the callback of `sharedConnection.attach` (a project joining the open
connection, "Joined the open connection for …") and the callback of `connection.open` (the first
project, "rd protocol up"). Those two callbacks are the only start-up code before the session is
usable; the handlers bound in `createModels` already run through `onRd`, which catches. The step
catches once, writes `FAILED to start (createModels): …` and the stack trace to stdout/stderr, which
the app log (`ideate.log`, row 115) copies, and sets `SessionState.startFailure`, e.g.
`createModels: java.lang.IllegalStateException: …`. The "models created" line is logged only on
success.

**The close and the message.** `ConnectController.projectFailed` reacts to `startFailure`:
- a joined project (e.g. beta next to alpha): its session stops, the backend's `CloseProject` runs
  through the session that opened the connection (the failed one has no models), the screen goes
  back to that session's project, and a message shows over it;
- the connection's only project (the first one failing in `createModels`): the editor window
  leaves and the connect page shows the same text in its error dialog.
Title `Project closed: <name>` (just `Project closed` when the first project's path is not known
yet), text `This project could not be prepared for the remote session, so it has been closed. See
the log for details.` Ideate has no notification balloon, so the message uses the connect pages'
error component, `MessageDialogOk` (IntelliJ's message dialog, error icon, OK). There is no Retry:
the user reopens the project from the project popup.

**Source of the behaviour.** JetBrains Client
`plugins/remdev-plugin/lib/modules/intellij.platform.frontend.split.connection.jar`, bundle
`messages/PlatformFrontendSplitConnectionBundle.properties`, keys `ij.light.handover.failed.title`
/ `ij.light.handover.failed.by.client`, classes `IjLightHandoverNotifications` and
`LightModeConnectionServiceImpl` (`evolveLightProject`): the "IJ Light" handover path. For the
plain thin client start no handling was found: keys `connection.status.failed.to.open.project` and
`error.project.open.failed` are used by no class unpacked. Read from the jars only, not seen live.

**Test.** `StartStepTest.failedStepSetsStartFailure` (compose jvmTest) throws inside
`runStartStep` and checks `startFailure` and the message title. With `runStartStep` reduced to a
plain call (origin/main's behaviour) it fails: `IllegalStateException at StartStepTest.kt:15`, the
throw escapes. Full run: 466 tests, 462 passed, 4 skipped, 0 failed.

**Live (port 6002, temporary uncommitted throw in `createModels`, once).** alpha, then beta from the
popup (New Window): beta failed, the log had the stack trace, `CloseProject` ran, alpha stayed with
"Project closed: beta"; after OK a click expanded `src` and typing in Main.java worked. beta again
from the popup (throw used up): tabs alpha / beta, beta's tree. The first project failing: the
connect page showed "Project closed" with the text above (read through the semantic tree; this run
showed "Project closed: project" and the title was then changed to drop the placeholder).
