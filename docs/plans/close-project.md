# File ▸ Close Project (issue 455)

Issue: https://github.com/safeuq/ideate-editor/issues/455

Today Ideate shows File ▸ Close Project greyed (`MainMenuClientItems`, row `File / Close Project`).
A project tab's close button runs the backend's `CloseProject` action
(`ClientSession.closeProject`, through `actionMenus.runAction`). Search Everywhere lists the
backend's Close Project row. JetBrains Client does neither: it closes the project itself and tells
the backend with a signal.

## How it was checked (2026-12-16, 10:39 to 10:42 IST)

- Backend: IntelliJ IDEA 263.7307.200 `remote-dev-server.sh run` on port 6020, own
  `-Didea.*.path` folders, heap cap `$CLAUDE_BACKEND_JVM`. Projects `project` (started with it) and
  `beta` (sent to the running backend by a second `remote-dev-server.sh run …/beta` with the same
  folders: the folder lock hands the path over, no dialog in the client).
- Client: JetBrains Client 263.7307.200, own config/system/log/plugins folders (a copy of the 443
  scratch config), `$CLIENT_JVM` cap, rd trace (`protocol.SEND,protocol.RECV`), intellij-inspector
  plugin. **Density: default** (no `uiDensity` in the client's or the backend's config).
- Close Project run with `run_action CloseProject` in the active window. No dialog button was
  pressed; the dialog's buttons were read from the bytecode.

## What JetBrains Client does (**seen**)

| Case | What happens in the client | What it sends | Backend |
|---|---|---|---|
| Two projects (`project`, `beta`), Close Project in `beta`'s window | `beta`'s window (a macOS window tab) closes; `project`'s stays. No dialog. | `ThinClient.CodeWithMeConnectionExtModel.closeProject` = `RdProjectId("23888a6f-…:3NXeJqSgdohpAfkArHUf6vGeXOE")` (`beta`'s id) | Disposes `beta` (`Project beta is removed from the list of … open projects`); keeps `project`; keeps running |
| Last project (`project`), Close Project | The project window stays and the dialog "Stop the IDE Backend or Keep It Running" opens over it | `ThinClient.SolutionModel.solutions.[2].gatewayCustomizationModel.exitCall` = `<unit>`; no `closeProject` | `project` stays open; the backend keeps running while the dialog is up |

## Which classes (**read from bytecode**, 263.7307.200)

| Step | Class and method | What it does |
|---|---|---|
| 1 | `com.jetbrains.thinclient.ThinClientCloseProject` (extends `com.intellij.ide.actions.CloseProjectAction`) | The client's Close Project. Only overrides `showWelcomeFrameIfNeeded`: when `WindowManager.getAllProjectFrames()` is empty, calls `ThinClientWelcomeManager.showWelcomeScreenOrExit()` |
| 2 | `CloseProjectsActionBase.actionPerformed` (platform source) | Closes the current project (`canClose: project === currentProject`); `update` hides the action for the default project and for the welcome project when it is the only one open (`CloseProjectAction.shouldShow`) |
| 3 | A project closed on the client | `CodeWithMeConnectionExtModel.closeProject(RdProjectId)` fires (seen in the trace) |
| 4 | `com.jetbrains.thinclient.welcomeScreen.ThinClientWelcomeManager.showWelcomeScreenOrExit` | `invokeLater`: no project frames left and a remote-dev session (`isRemoteDevSession`) with no `exitSuppressReasons` → logs "Exit application instead of showing welcome frame in remote dev session" and calls `Application.exit()`. Not a remote-dev session → `WelcomeFrame.showIfNoProjectOpened()` |
| 5 | `com.jetbrains.thinclient.unattendedHost.closeNotification.UnattendedHostClientApplicationListener.askUserAboutClosing(project)` (frontend split module) | On exit: reads `solution.gatewayCustomizationModel.exitCustomizationInfo`. Null → exits with no dialog. Otherwise fires `exitCall`, then `showDialogOrNot(info)`, then `notifyHostAboutClientExit(answer, model)` |
| 6 | `showDialogOrNot(info)` | `info.exitSilently` → answer 0 with no dialog. A remembered answer (`PropertiesComponent.getInt(KEY_PREFIX + info.key, 2)`, set by "Don't ask again") other than 2 → that answer. Otherwise `MessageDialogBuilder.Message(info.title, info.text)` with buttons `[primary, secondary, third?, Cancel]`, primary as default and focused, a "Don't ask again" option |
| 7 | `notifyHostAboutClientExit(answer, model)` | 0 → `exitPrimaryAction.fire()`, exits if `primaryActionWillExit` (default true); 1 → `exitSecondaryAction`, `secondaryActionWillExit`; 3 → `exitThirdAction`, `thirdActionWillExit`; 2 (Cancel) → nothing, no exit |

The dialog's text comes from the backend (`GatewayExitCustomizationInfo`: `key`, `title`, `text`,
`exitSilently`, three button texts, three `…WillExit`); the client only lays it out.

| `GatewayExitCustomizationInfo` field | Value seen |
|---|---|
| `title` | Stop the IDE Backend or Keep It Running |
| `text` | You are about to close the JetBrains Client. Do you also want to stop the IDE backend or keep it running on the host? |
| `primaryActionButtonText` | Close and Stop (answer 0, default, blue) |
| `secondaryActionButtonText` | Close and Keep Running (answer 1) |
| `thirdActionButtonText` | none |

## The dialog (**measured**, default density, px at scale 1)

`com.intellij.ui.messages.AlertDialog` (`MessageDialogBuilder` on the New UI), in
`DialogWrapperPeerImpl$MyDialog`.

| Part | JetBrains Client | Ideate `MessageDialog` today |
|---|---|---|
| Window | 519 × 187 (min 515 × 187) | 370 wide for a message ≤ 130 characters, 440 above |
| Content insets | top 20, left 20, bottom 17, right 17 | 20 all round |
| Icon | `informationDialog`, 28 × 28 label in a 28-wide column; text column starts at x 36 | 32 px icon |
| Title | Inter 14 bold, height 18, at y 0, left inset 4 | `JBFont.h4` |
| Message | Inter 13, 2 lines, height 34, at y 26, left inset 4 | same |
| "Don't ask again" | `JCheckBox` at y 68 + 4 (wrapper top inset 4), 122 × 25, baseline 17 | none |
| Buttons row | y 116 (68 + 48), height 34, width 442 | — |
| Buttons | Cancel 86 × 34 at x 4; Close and Keep Running 194 × 34 at x 102; Close and Stop 138 × 34 at x 308 (gaps 12) | `DialogWrapper` south panel |

The window is wider than 370 because the three buttons need 442: AlertDialog sizes to its
buttons row.

## Plan

Follow the client's classes and names:

1. `ClientSession.closeProject(hostPath)` becomes the copy of `CloseProjectsActionBase` +
   `ThinClientCloseProject`: with another project still open, fire
   `protocol.codeWithMeConnectionExtModel.closeProject(projectId)` (not the backend's action); the
   backend removes the solution and the existing `solutions.view` termination closes the tab.
   With none left, call `showWelcomeScreenOrExit()`.
2. `showWelcomeScreenOrExit()` (named as `ThinClientWelcomeManager`'s): Ideate is always a
   remote-dev session, so it goes to the exit path, `askUserAboutClosing()`.
3. `askUserAboutClosing()` (as `UnattendedHostClientApplicationListener`): read
   `gatewayCustomizationModel.exitCustomizationInfo`; null → exit; else fire `exitCall`, show the
   dialog through `MessageDialog` (or skip it for `exitSilently` / a remembered answer), then
   `notifyHostAboutClientExit(answer)` fires the matching `exit…Action` and exits when the
   `…WillExit` says so.
4. "Exit" in Ideate: end the session and go back to the connect screen
   (`ConnectController`'s back path). Ideate is not one client per backend, so it does not quit
   the app. **Deviation to ask intellij-head (D15).**
5. File ▸ Close Project: drop the row from `MainMenuClientItems` and add an enabled item that calls
   `closeProject(shown project)`. Hidden for the welcome project when it is the only project
   (`CloseProjectAction.shouldShow`).
6. Search Everywhere's Close Project row runs the same `closeProject`, not the backend's action.
7. Shortcut: none. `CloseProject` has no shortcut in any IntelliJ keymap
   (platform/platform-impl/resources: only the action and its `PlatformActions.xml` reference).
8. `MessageDialog` grows what the dialog needs: a "Don't ask again" check box and a width taken
   from the buttons row when that is wider. The answer is kept under `KEY_PREFIX + info.key` in
   Ideate's own settings, as `PropertiesComponent` keeps it.

Tests first (FakeBackend scenes in testing/BackendScenes.kt): two projects → `closeProject` fires
with the closed project's id and nothing else; last project → `exitCall` fires and the dialog shows
the backend's title, text and buttons; each answer fires its `exit…Action`; Cancel fires none and
keeps the session; `exitSilently` skips the dialog; the dialog keeps the measured sizes.

Not covered here: issue 360 (a backend with no project). With "Close and Keep Running" the backend
keeps `project` open, so 360 is not needed for this.

## Addendum 2026-12-16 11:00 IST: built and checked

intellij-head approved D15 (exit → connect screen) and keeping "Don't ask again". Built as planned:

| Client | Ideate |
|---|---|
| `ThinClientCloseProject` + `DisconnectOnProjectClosingListener` (fires `closeProject(RdProjectId)` when a project closes and the quit isn't confirmed) | `ClientSession.closeProject`: menu row, Search Everywhere's `CloseProject` row and the project tab's × all go here; the tab no longer runs the backend's action |
| `ThinClientWelcomeManager.showWelcomeScreenOrExit` | `ClientSession.showWelcomeScreenOrExit` |
| `UnattendedHostClientApplicationListener.askUserAboutClosing` / `showDialogOrNot` / `notifyHostAboutClientExit` | the same names in `ClientSession`; the question is `SessionState.exitQuestion`, shown by `ExitQuestionDialog` |
| `ModelRegistrationListener` makes `gatewayCustomizationModel` at once | the solutions view makes it for every solution; made later, the backend's `exitCustomizationInfo` never arrived (seen in the fake-backend test) |
| `PropertiesComponent` `UNATTHSTCLNT_ON_CLOSE` + key = answer | `ExitChoices` in a `StoredText` (desktop `exit-choices.properties`, Android preference `connection/exitChoices`), same name |
| `Application.exit()` | `SessionState.exited` → `ConnectController.leave()` (D15) |

Live (2026-12-16 10:59 IST, IntelliJ IDEA 263.7307.200 backend on 6020, `project` + `beta`,
`CloseProjectLiveTest`): closing `beta` → backend "Project beta is removed … being disposed",
its tab went; closing `project` → the backend's question showed with its own title, text and
buttons; Close and Keep Running → `exitSecondaryAction`, session ended, the backend kept running
(port 6020 still listening).

| Exit question, default density | JetBrains Client | Ideate (live) |
|---|---|---|
| Window width | 519 | 482 (buttons narrower, 32 icon) |
| Button order (Mac) | Cancel, Close and Keep Running, Close and Stop | same |
| Default / focused | Close and Stop | same |
| "Don't ask again" | under the message, 12 below it, 22 above the buttons | same gaps |
| Cancel button | 80 (86 with insets) | 72 |

Button widths and the icon size are issue 465. Issue 360 isn't needed: the last project's case
never closes the backend's project unless Close and Stop stops the backend.

The greyed `MainMenuClientItems` row stays in the table; `ClientSession.withCloseProject` makes it live (enabled, runs `closeProject`), so it keeps its place after Recent Projects.

## Addendum 2026-12-16, 11:08 IST: the dialog's button widths (issue 465)

Read from the 263.7307.200 sources, then checked against the table above:

- `DarculaButtonUI.getDarculaButtonSize` gives a button the text plus 14 each side, at least 72, plus its 3 insets each side (`DarculaButtonPainter.getBorderInsets`).
- `AlertDialog.createJButtonForAction` then widens any button that isn't below that minimum: it checks how far the text starts from the button's edge (`UIUtil.getButtonTextHorizontalOffset`, which centres the text in the width less the right inset only), and makes that 20 if it is less.
- Visible widths, without the insets: Cancel 42 of text → 72 → 80; Close and Stop 94 → 122 → 132; Close and Keep Running 150 → 178 → 188. These are the client's measured values.
- The buttons panel (`HorizontalLayout`, 12 between buttons with their insets) is 86 + 194 + 138 + 24 = 442, so the visible gap is 18.
- `calculateInitialSize`: a panel over 348 sets the dialog to the panel plus 20 + 28 + 12 + 17 = 519.

Ideate now does the same:
- `alertButtonWidth` (Button.kt);
- `DialogButtons(alert = true)`, which gives each button that width and puts them 18 apart;
- `alertButtonsWidth` and `alertDialogWidth` (MessageDialog.kt), with the 28 icon from issue 459.

Tests:
- `AlertButtonsTest` checks 80/132/188, 442 and 519, then the drawn widths and the 18 gaps.
- `ExitQuestionDialogTest.theDialogGrowsWithItsButtons` now expects 519. It was 526 before the fix, and the drawn Cancel was 72.

## Addendum 2026-12-23, 07:49 IST: quitting the app (issue 490)

Cmd+Q ended the process at once: desktop Ideate had no quit handler, so nothing was sent and the backend still reported `controllerConnected: true` about 25 s later.

Traced in JetBrains Client 263.7307.200 with three projects open and macOS's Quit event sent to it (`-Didea.log.trace.categories=protocol.SEND`):

| Moment | What the client sends or shows |
|---|---|
| Quit | `solutions.[14].gatewayCustomizationModel.exitCall`, once, for one of the three projects |
| The question (`DefaultGatewayExitMsg`) | one dialog; the app stays open until it is answered |
| Keep Running (kept with "Don't ask again" in this run) | `exitSecondaryAction` on the same project; no `closeProject` for any project |
| After that | the connection is terminated and the process ends |

`UnattendedHostClientApplicationListener.canExitApplication` (bytecode) asks for each open project until one answer lets it go, which is why there is one question. A survey window ("Share Your Experience") came between the question and the answer's action; Ideate has none.

Ideate:
- `Main.kt` sets `Desktop.setQuitHandler`, as `MacOSApplicationProvider` does: macOS's quit is cancelled and the app exits by itself. The connections window's close button takes the same way.
- `ConnectController.quit` asks through `ClientSession.exitApplication`. Cancel keeps the app; without a working connection nothing is asked.
- The process then waits until the connection has ended, at most 2 s (`QUIT_WAIT_NANOS`). The connection ends on a daemon thread, which would otherwise die with the app before the backend is told; the limit keeps a dead backend from blocking the quit.

Checked live, same three projects: one question; after Cancel the app was open and the backend had all three as connected; after Close and Keep Running the app was gone and all three were `controllerConnected: false`.

Tests: `QuitTest`, `CloseProjectTest.quittingAsksOnceAndTellsTheBackend`, `CloseProjectTest.cancelStopsTheQuit`.

Not the cause of a project missing from the lists: This device still listed a newly opened project after such a quit. The Link page keeps one entry per host and port, so a second project opened in the same connection gets none; that is open in issue 490.

## Addendum 2026-12-23, 07:50 IST: the question names Ideate (issue 491)

The backend's text names the wrong app. `withOwnName` (ExitQuestion.kt) replaces only that name, with `product.name` from the bundle:

| | Text |
|---|---|
| Backend | You are about to close the JetBrains Client. Do you also want to stop the IDE backend or keep it running on the host? |
| Ideate | You are about to close the Ideate. Do you also want to stop the IDE backend or keep it running on the host? |

The title, the buttons, the answers and any text without that name stay as the backend sends them. Test: `CloseProjectTest.theQuestionNamesIdeate`.

## Addendum 2026-12-23, 08:12 IST: "the" goes too (issue 491)

The user's wording: "You are about to close Ideate. Do you also want to stop the IDE backend or keep it running on the host?" `withOwnName` now replaces "the JetBrains Client" as a whole, and "JetBrains Client" where it stands without "the". Same test.

## Addendum (2026-12-23, 21:01 IST): Back asks too, and the message follows the answer (issue 629)

| Left by | Answer | Ideate shows |
|---|---|---|
| Android's Back, the window's close button, Close Project | Close and Stop | the connect screen, no message |
| the same | Close and Keep Running | "Disconnected. The backend keeps running; tap it under History to reconnect." |
| the same | Cancel | the project |
| the same, with an answer kept by "Don't ask again" | not asked | as for that answer |
| the same, connection down or no question from the backend | not asked | the message: nothing stopped the backend |

- **Which answer stops the backend.** The client isn't told; only the backend's provider knows. IntelliJ's own is
  `DefaultGatewayExitCustomizationProvider` (`rememberId` = `DefaultGatewayExitMsg`), whose `primaryAction` stops it. So
  `ClientSession.stopsBackend` is true for the primary answer to the question with that key, and for no other question.
  The button's text isn't used.
- **Two quick Backs** ask once (`ClientSession.exiting`). Back while the question is open closes it, which is Cancel.
- **Lost edits** still show after every answer.
- An editor window closed under desktop windowing (`EditorActivity.onDestroy`) still leaves without a question, as the
  window is gone by then. The backend keeps running, so the message is right there.

Live on the desktop, 2026-12-23: the close button with Cancel, twice quickly, Keep Running (message, backend still there)
and Stop (no message, backend process gone); Close Project with Keep Running and Stop, the same.
Tests: `LeaveProjectTest`.

## Addendum (2026-12-23, 21:09 IST): Back on a phone, and the missing Cancel (issue 629)

On a Galaxy S24+ (Android, upright, 415 dp wide) with a scratch backend:

| Back pressed | Result |
|---|---|
| in the IDE screen | the question |
| on the question | Cancel, the project stays |
| twice quickly | one question |
| on the Project page, with the main menu open, with Search Everywhere and its keyboard | closes that; no question |
| then Close and Keep Running | the message; the backend still there |
| then Close and Stop | no message; the backend's process gone |

**Cancel was not there.** The three buttons need 442 and don't fit; a `Row` gives the last one no width. `DialogButtons` is
a `FlowRow` now: one row where it fits, as IntelliJ, otherwise the last buttons go to a second row. Test:
`ExitQuestionDialogTest.aPhoneShowsAllThreeButtons`.

Not checked: Back under desktop windowing, a phone held sideways, a terminal that runs something on the phone.

## Addendum 2026-12-24, 17:22 IST: a running program is asked about before its project closes (issue 543)

Checked with JetBrains Client 263.7307.200, two projects open, the endless Shell Script `Forever` started with Run in one of them: closing that project asked nothing, the project was gone and `Forever` ran on, where nobody could see or stop it. The client fires `codeWithMeConnectionExtModel.closeProject`, and the backend closes the project without its listeners' questions.

Ideate now runs the backend's `CloseProject` action for that project instead (`ClientSession.closeProjectNow`, D70 in `docs/deviations.md`). The backend then asks as IntelliJ does (`BaseContentCloseListener.canClose`, `TerminateRemoteProcessDialog`).

| Program in the project | Who asks | Checked live |
|---|---|---|
| started with Run | the backend, "Process 'Forever' Is Running" | Cancel: project, tab and program stay. Terminate: the program ends, the project closes. Also for a project that isn't shown |
| started with Debug | Ideate (`SessionState.projectClosing`, issue 533) | the backend doesn't ask: with Ideate's question switched off, the project closed and the debugged `Loop` ran on |
| `Loop` in Debug, `Forever` and `Forever2` with Run | first Ideate about `Loop`, then the backend about the other two, one after the other | each program was asked about once |

- Each program is ended when its question is answered, as in IntelliJ. Cancel at a later question keeps the project, but the programs already ended stay ended.
- If the backend doesn't take the action, the project stays open and the log says so. There is no fallback to the signal: it would close without asking.
- The connection drops for about 20 s while the backend's question is open, and the same Ideate comes back: the question is still there, Cancel works, and project and program stay (checked through a relay stopped in between).
- Ideate killed while the question is open: the project stays open until a new Ideate connects. The backend then drops the old session and acts as if Disconnect had been chosen: the project closes, its programs run on. If nobody comes back, `WireStorage` ends the old session after 7 days (`rdct.connection.rd.reconnection.timeout.seconds`, read from the bytecode); that should then go the same way, not tried.
- Quitting Ideate is unchanged (issue 490). It doesn't close projects, so no program is asked about; after Keep Running the backend and what runs in it go on.

Tests: `CloseProjectTest` (the action is run and not the signal; `cancelInTheBackendsQuestionKeepsTheProject`).

## Addendum 2026-12-24, 19:10 IST: Ideate ends without a goodbye (issue 658)

On an ordinary end Ideate sends `FORCE_TERMINATE_WIRE` (`SplitWire.terminate`). Without it the backend takes the end for a lost connection, keeps the client's session and waits for the client. What belongs to the session stays too: a port forwarded to the backend (#607) goes on listening on the backend's `127.0.0.1`, e.g. 18201, and a program that connects there is accepted and then hangs.

| How Ideate ends | Goodbye | The backend's listener |
|---|---|---|
| Close Project, Close and Keep Running | yes | gone after about 3 s (measured) |
| Quit (Cmd+Q, the Dock's Quit, macOS logout) | yes, after the exit question if a project is open | as above; logout is read from the code, not tried |
| `kill` (SIGTERM), `kill -9`, a crash, Android ending the process | no | there until an Ideate connects again, or for 7 days at most |

- **7 days, not without a limit.** `rdct.connection.rd.reconnection.timeout.seconds` is -1 by default, and `WireStorage` takes 7 days then (read from the bytecode, not waited for).
- **It stays like this.** A handler for SIGTERM would help neither after a crash nor on Android. A new connection to the backend ends the old session, and its listener with it. From the code JetBrains Client does the same; not checked live.
- **macOS logout is an ordinary quit.** macOS asks the app through `applicationShouldTerminate:`; JetBrains Runtime passes that on (`ApplicationDelegate.m`, `NOTIFY_QUIT`), and Ideate's quit handler (`Main.kt`) runs `ConnectController.quit`. The handler answers macOS with `cancelQuit()` and ends the app itself, as IntelliJ's does (`MacOSApplicationProvider`). So macOS may say that Ideate interrupted the logout, and an exit question that nobody answers keeps Ideate open.
