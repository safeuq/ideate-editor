# A test for every fixed bug, and a downloaded backend for the tests that need one (pending rows 113 and 116)

Started 2026-12-02 01:49 IST. The user asked for a test for each case we fix, so a later change does not break it
again, and for the backend to be downloaded the way JetBrains Client is when a test needs one. This is the proposal
as given to the user; they asked for it to be saved as a plan. **Nothing here is built yet.** The licence question
in "Not known yet" must be answered before any code is written.

Standing rule since 2026-12-01 (pending row 113): every bug fix lands with a test that fails without the fix. Where
that is not possible, the pending row says why in one sentence. Reports give totals (total / passed / skipped /
failed), not "pass".

## Two kinds of test

| Kind | Needs a backend | Runs in | Use it for |
|---|---|---|---|
| Replay test (row 113) | No | `:compose:jvmTest`, before every push | Bugs caused by the order of backend messages. Example: row 112, where a file had composite id 24 and got a second one, 29, after a diff tab |
| Backend test (row 116) | Yes | a new task `:compose:backendTest`, run on demand and before each release DMG | Bugs where the backend's own answer matters. Example: row 101, where the backend refused every select because Ideate guessed the editor id (`text-editor#3` guessed, `text-editor#2` real) |

How to choose: write a replay test when the bug can be shown by feeding recorded messages into `ClientSession` or
`EditSession`. Write a backend test only when that is not possible. A replay test takes milliseconds; a backend
takes about a minute to start.

`backendTest` is never part of `:compose:jvmTest`, so the run before each push stays fast and needs no download.

## Replay tests (row 113)

A test helper feeds `ClientSession` / `EditSession` a recorded order of protocol events (deferred composite, text
control, composite model, patches, answers) with no backend. The order is written by hand or taken from an app log
(`~/Library/Logs/Ideate/ideate.log`, row 115). First cases: row 112's two composites for one file, and row 101's
editor id arriving after the text control.

Still to be written before this is built, as row 113 says: which seams `ClientSession` needs, what one recorded
event looks like, and how a log line maps to one. That goes into this file as an addendum.

## Downloading the backend (row 116)

Checked on 2026-12-02 against `https://download.jetbrains.com` (HEAD requests) and the releases list at
`https://data.services.jetbrains.com/products/releases?code=IIU&type=release,eap,rc`:

| What | File | Result | Size |
|---|---|---|---|
| JetBrains Client (downloaded today) | `idea/code-with-me/JetBrainsClient-263.7307.200-aarch64.sit` | 200 | 923,913,247 bytes |
| IntelliJ IDEA 2026.3 (build 263.7307.200), Apple silicon | `idea/idea-2026.3-aarch64.dmg` | 200 | 1,559,271,818 bytes |
| Its checksum | `idea/idea-2026.3-aarch64.dmg.sha256` | 200 | 90 bytes |
| The same, Intel Mac | `idea/idea-2026.3.dmg` | in the releases list | 1,617,547,564 bytes |
| Linux | `idea/idea-2026.3.tar.gz`, `idea/idea-2026.3-aarch64.tar.gz` | in the releases list | about 1.66 GB |
| By build number: `idea/idea-263.7307.200-aarch64.dmg`, `idea/ideaIU-263.7307.200-aarch64.dmg`, the `.tar.gz` and `.sit` forms | | 404 | |
| A zip-style macOS archive: `idea/idea-2026.3-aarch64.sit` | | 404 | |

Two differences from the client download:

- **The name.** A release is named by version (`idea-2026.3-aarch64.dmg`). Only preview builds are named by build
  number (`idea-263.8311.100-aarch64.dmg` for the 2026.3.1 release candidate). So the build number in
  `jetbrains.client.build` cannot be used to form the name.
- **The format.** macOS has a `.dmg` only. The client's `.sit` is a zip archive and is unpacked with
  `/usr/bin/unzip`; a `.dmg` has to be mounted.

Changes, all in `ideate-gradle/src/main/kotlin/io/github/safeuq/ideate/gradle/JetBrainsClientPlugin.kt` unless
named otherwise:

1. **New property** `jetbrains.backend.version=2026.3` in `gradle.properties`, next to
   `jetbrains.client.build=263.7307.200`.
2. **A folder the developer names wins**, in the client's order: `-Pjetbrains.backend.home=…`,
   `jetbrains.backend.home` in `local.properties`, the `JETBRAINS_BACKEND_HOME` variable. Example value:
   `/Users/<name>/Applications/IntelliJ IDEA.app`. Nothing is downloaded then.
3. **Download when none is named**: the existing Ivy repository "JetBrains IDE Installers" gets a second
   `includeModule("idea", "idea")`; the notation is group `idea`, name `idea`, version `2026.3`, classifier
   `aarch64` on Apple silicon, ext `dmg`. A second artifact transform, `ExtractIntelliJIdea`, mounts the `.dmg`
   read-only (`hdiutil attach -nobrowse -readonly -mountpoint <folder>`), copies `IntelliJ IDEA.app` into Gradle's
   transform cache with `ditto` (it keeps symbolic links), and unmounts it in a `finally`.
4. **Build check**: fail when `Contents/Resources/product-info.json` of the result does not carry the
   `buildNumber` of `jetbrains.client.build`, naming both values.
5. **Resolved only when needed**: the backend is resolved by the `backendTest` task, not while Gradle configures
   the build. The client is resolved on every build; 1.56 GB must not be added to that.
6. macOS only for now, as the client download is.

## What a backend test does

1. Starts `<backend>/Contents/bin/remote-dev-server.sh run <fixture project> --port <free port>` with
   `IJ_JAVA_OPTIONS` setting `-Didea.config.path`, `-Didea.system.path`, `-Didea.log.path`, `-Didea.plugins.path`
   (all under `compose/build/backend-test/`) and `-Didea.project.path=<scratch folder>`.
2. Reads the join link with `remote-dev-server.sh status <fixture project>` into a variable. It is a secret: never
   printed, never written to a report.
3. Connects a `ClientSession` with no window, does the steps of the bug, and checks the result.
4. Stops the backend with `remote-dev-server.sh stop <fixture project>` with the same `IJ_JAVA_OPTIONS`.

One backend is shared by all tests of a run. The fixture project is a small Java project in the test resources,
copied to a scratch folder before the backend opens it. The tests never use ports 5993 or 5996, the user's own
backend, or the folder `~/Library/Application Support/JetBrains/IntelliJIdea2026.3`.

## Not known yet

- **Licence.** Not checked: whether a downloaded IntelliJ IDEA with an empty config folder accepts a client without
  a licence. Every test backend so far ran from the user's installed copy. If it refuses, the download alone gives
  no working backend and item 2 (a named folder) is the only way. Check this first, on port 5997.
- **When backend tests run.** Suggested: on demand and before each release DMG, not before every push. The user has
  not decided.

## Order of work

1. Check the licence point.
2. Write the replay helper's detail (seams, event format, log mapping) into this file.
3. Build the replay helper with rows 112 and 101 as first cases.
4. Add the backend download and `backendTest` with one first case.

## Addendum (2026-12-02 05:31 IST): the live desktop tests that already exist

The plan above did not know that `desktop/src/test` already holds 15 tests that drive the real screen against a live
backend. They are skipped unless `DRIVER_LINK` is set, so a normal `./gradlew :desktop:test` reports them as skipped
(52 desktop tests before this addendum: 37 ran, 15 skipped). Run on main 5ce69fe and on yesterday's main 4e55224 on
2026-12-02 (runtime, backend on port 5994).

| Test | What it covers | Project | Result on 5ce69fe |
|---|---|---|---|
| ConsoleRunTest.programOutputArrives | Run `Main` and `Slow`; the console text grows as the program prints, stderr colored | smoke | pass |
| TerminalUiTest.terminalToolWindow | Terminal window from its bar button, `ls -la` with colors | smoke | pass |
| TerminalLiveTest.terminalAgainstALiveBackend | Terminal session, input and output | smoke | pass |
| LuxPopupLiveTest.branchesCloseOnOutsideClick | Git branches popup closes on an outside click | smoke (a git repo) | pass |
| LuxPopupLiveTest.branchesSearchTakesText | Typed keys filter the branches popup | smoke (a git repo) | pass |
| DesktopDriverTest.gradleToolWindowAndToolbar | Gradle window, toolbar Expand All | gradle-smoke | pass |
| DesktopDriverTest.statusBar | Status bar widgets and breadcrumbs | smoke, `DRIVER_FILE` = Main.java's path | pass |
| RunTabsLiveTest.buildTab | Build window after Build Project | gradle-smoke | pass |
| RunTabsLiveTest.buildWindowTree | Build tree in the Build window | gradle-smoke | pass |
| RunTabsLiveTest.buildPortrait | Build window on an upright phone | gradle-smoke, `DRIVER_WIDTH=411 DRIVER_HEIGHT=891` | pass |
| RunTabsLiveTest.runTabs | Run tabs, Rerun click, `Forever` and `Slow` tabs | smoke | fails (line 177), also on 4e55224 |
| RunTabsLiveTest.closeRunningTab | Close a running tab; the backend's "process is running" dialog | smoke | fails (line 242), also on 4e55224 |
| RunTabsLiveTest.terminateRunningTab | Terminate in that dialog | smoke | fails (line 272), also on 4e55224 |
| RunTabsLiveTest.buildTree | Build tree in the Run window of `hello`, Show Successful Steps | gradle-smoke | fails (line 351), also on 4e55224 |
| WindowDriverTest.hoverClickAndType | A real window: hover tooltip on Rerun, click, type | smoke | fails waiting for the tooltip (line 49), also on 4e55224 |

The four RunTabsLiveTest failures and their reasons are pending row 143. WindowDriverTest also failed twice out of three on
main with a different error, a snapshot error at `LafManager.currentTheme`; that was a race in the tests' setup, fixed
with row 142 (see below), and its tooltip timeout is the same as on 4e55224.

How they are started:

1. One backend per test. A backend refuses a second new client, so one join link serves one test; the KDoc of
   `TerminalLiveTest` and `LuxPopupLiveTest` says so. Item 3 of "What a backend test does" above (one backend shared by
   all tests of a run) does not hold for these tests.
2. Start the backend with its own `idea.config.path`, `idea.system.path`, `idea.log.path` and `idea.plugins.path`
   (in `IJ_JAVA_OPTIONS`), a free port, and the project folder as the argument of `remote-dev-server.sh run`.
3. Read the join link from the backend's output into a shell variable only, and pass it as `DRIVER_LINK` in the
   environment of `./gradlew :desktop:test --rerun --tests '<class>.<method>'`. `--rerun`, because Gradle does not see
   an environment change and would report the test task as up to date.
4. Give the test JVM `ideate.data` and `ideate.jetbrains.config` scratch folders (the test task does not set them).
5. Stop the backend after each test, by its exact PID, and wait for the port to be free.

The test projects, made in a scratch folder (Appendix B of docs/terminal-and-consoles-plan.md, with these additions):

- `smoke`: `src/demo/Main.java`, `Slow.java`, and `Forever.java`, which prints `waiting forever` and then sleeps
  (RunTabsLiveTest waits for that text). Shared configurations `Main`, `Slow` and `Forever` in
  `.idea/runConfigurations`. It must be a git repository with one commit for LuxPopupLiveTest's branches popup.
- `gradle-smoke`: as in Appendix B, plus `.idea/gradle.xml` linking the Gradle project, so the backend imports it on
  open. The first Gradle test after a clean start downloads Gradle 9.6.0 and can time out; run one Gradle test first.

## Addendum (2026-12-02 05:31 IST): row 142, state made after the first composition's snapshot

`WindowDriver.open` composed `ClientScreen` before anything had made `LafManager`, `KeymapManager` or
`KeymapDispatcher`. When the session's thread made one of them while the first composition ran, its state was newer
than the composition's snapshot, and reading it there threw "Reading a state that was created after the snapshot was
taken or in a snapshot that has not yet been applied" (at `MacTitleBar.kt:53`). The app is not affected: Main.kt and
MainActivity load laf.xml and keymap.xml, and so make these objects, before the first composition. The live tests now
call `makeProcessStateFirst()` before they compose, as Main.kt does. `ProcessStateFirstTest` makes the three objects
in a fresh class loader after a snapshot was taken and reads them in it: the error without the call, a read with it.
Making the state with `Snapshot.global { mutableStateOf(…) }` does not help; a probe showed such a state is still
unreadable in a snapshot taken before it.

## Addendum (2026-12-02, 18:17 IST): the plan for row 113 is in its own file

The detailed plan is [`protocol-replay-tests.md`](protocol-replay-tests.md). Three things in this file change with it:

- "Replay tests" are not replays of recorded bytes. The test starts a second rd protocol in its own process and
  drives it as the backend (checked: a solution added on that side arrived in the client's `solutionModel`, 1 test,
  0.09 s). Recorded bytes would break whenever the client makes its models in another order.
- The downloaded backend (row 116) moves to the last phase. It is only needed on a machine without IntelliJ IDEA
  263.7307.200.
- "One backend is shared by all tests of a run" does not hold: a backend refuses a second new client, so it is one
  backend per test.

## Addendum (2026-12-09, 02:14 IST): row 143 runs

`RunTabsLiveTest.runTabs` passes since `be7aefc`. Its Rerun click is now the main toolbar's run widget, the node with
the content description "Run the selected configuration", because the landscape Run panel is one backend Lux bitmap
with no node for its toolbar row (Rerun, Stop, … are pixels; the named toolbar cells exist only in the stacked
portrait build view).

The `smoke` project needs `.idea/workspace.xml` with `<component name="RunManager" selected="Application.Main" />`
inside `<project version="4">`. Without it the backend selects the first configuration by name (`Application:
Forever`), the widget runs Forever, and the next run of Forever stops on the backend's "Process 'Forever' Is
Running — not allowed to run in parallel" dialog. The file also pins the selection between runs, because the backend
rewrites it to whatever the widget last ran.

The backend's plugins folder must hold `Kotlin/lib/jps/kotlin-jps-plugin.jar` (33,917,039 bytes, copied from the
IntelliJ app's `plugins/Kotlin/lib/jps/`). Without it the Make step before a run fails with "kotlin-jps-plugin.jar
doesn't exist" and no console appears.

The five tests, run 2026-12-09 with one fresh backend each on port 5997 (IST times are when each run ended):

| Test | Result | IST | Reason when it fails |
|---|---|---|---|
| `RunTabsLiveTest.runTabs` | passes (19.4 s) | 01:50 | — (was the fixed-pixel Rerun click at the old line 177; fixed by `be7aefc`) |
| `RunTabsLiveTest.closeRunningTab` | passes | 02:04 | — (the old failure, the dialog never coming, did not reproduce) |
| `RunTabsLiveTest.terminateRunningTab` | passes | 02:07 | — (same) |
| `WindowDriverTest.hoverClickAndType` | fails, unchanged | 02:10 | hovers the panel's Rerun at fixed pixels (default 431 × 577): the landscape Run panel paints it as backend pixels, so no tooltip node ever appears ("Timed out after 10 s waiting for the tooltip's Lux dialog and window", line 49) |
| `RunTabsLiveTest.buildTree` | fails, at line 359 | 02:12 | the "Show Successful Steps" eye button of the backend-painted build toolbar is clicked at fixed pixels (513 × 576, 592 × 634) that match no node (the window's semantics dump has no content description), so the step `:app:hello` never appears (20 s timeout). It gets further than the old failure: the run, the root row and the warning step all pass |

The live runs went through a scratch script (an example, not a repo path), in five steps:

1. Check port 5997 is free with `lsof` and stop if it is not.
2. Start `remote-dev-server.sh run <project> --listenOn 127.0.0.1 --port 5997` with a fresh `idea.system.path` and
   `idea.log.path` per test, the shared config and plugins folders.
3. Read the join link into a shell variable only (never print it; logs are printed through a mask for `#tokens`).
4. Run `./gradlew --no-daemon -q :desktop:test --rerun --tests '<class>.<method>'` with `DRIVER_LINK`, `DRIVER_OUT`
   and `JAVA_TOOL_OPTIONS` holding the test JVM's `ideate.data` and `ideate.jetbrains.config` scratch folders.
5. Stop the backend by its exact PID after `ps -o command= -p`, then anything still on 5997, and print the pass or
   fail verdict from the JUnit XML.

## Addendum (2026-12-09, 04:00 IST): pane-relative clicks

Commit `a985405` tags the `Box` in `LuxPaneView` `"LuxPane"`. Commit `d090973` adds `LuxPaneClicks.kt`
to the desktop tests: `panePoint` finds the largest pane tagged `"LuxPane"` and returns a click point
the pane's top-left plus an offset that was measured on a screenshot of the same test.

The semantics bounds (`boundsInRoot`) are in physical pixels, while the `WindowDriver` takes logical
pixels, so the pane's top-left is divided by the node's own `layoutInfo.density.density`. On a 2x
screen the click otherwise lands at twice the distance from the window's top-left corner.

The five row-143 tests as of 2026-12-09, each run with one fresh backend on port 5997 (IST times are
when each run ended):

| Test | Result | IST | Reason when it fails |
|---|---|---|---|
| `RunTabsLiveTest.runTabs` | passes | 03:47 | — |
| `RunTabsLiveTest.closeRunningTab` | passes | 02:04 | — |
| `RunTabsLiveTest.terminateRunningTab` | passes | 02:07 | — |
| `WindowDriverTest.hoverClickAndType` | passes | 03:58 | — (the Terminal stripe click went from the fixed pixels (17 × 660) to the stripe node's centre; runs 1 and 2 failed one step earlier, the click into `Main.java` landing on the empty background before the editor rendered, fixed with a 2 s settle) |
| `RunTabsLiveTest.buildTree` | fails | 03:21 | the eye click reaches the backend — the click point is the eye glyph's centre and a tooltip appears over the button — but the tree's filtering state never changes and `:app:hello` never appears. Issue 358: the backend log shows "Illegal scheduler for current action" around the click |

`runTabs` runs on the `smoke` project, not `gradle-smoke`. Restore `smoke/.idea/workspace.xml` with
`git checkout` before each run: the backend rewrites it (changelist entries, completion-feature
state) and the run configuration must stay as committed.
