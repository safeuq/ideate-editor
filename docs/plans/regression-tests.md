# Regression tests for every fix (plan, 2026-12-14)

The user asked (2026-12-14): every fix gets a test so it isn't broken again, and every test class or method links to its bug on the Ideate project with a short description of what it guards.

## How the list was made

- 306 closed issues on safeuq/ideate-editor (all migrated rows are typed Bug, so features are in it too).
- Each issue was matched to its commits by the commit links in its body ("Commit: safeuq/ideate-editor@…") and by "row N" / "issue N" in commit messages.
- Result: 186 fixes changed a test in the same commit, 98 changed code with no test, 18 were docs only, 4 have no commit on main.
- Only 27 of the 212 test files name an issue or row today.
- Plus the fixes of 2026-12-10: a55b416 (issue 364 crash, has test `aFileOpenTwiceIsSavedOnce`) and c2ed9cd (one connections window, issue 364, no test).

A commit that changed "a test" does not prove the test guards that bug; step 1 checks each one.

## The link rule

Every test method (or its class, when all its methods guard one bug) has a KDoc that starts with the bug link and one line on what it guards:

```kotlin
/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/364
 * A file open in two tabs is saved once; Android's DOM threw on the second append.
 */
@Test
fun aFileOpenTwiceIsSavedOnce() { … }
```

A guard test, `TestLinksTest` (compose jvmTest), reads every `*Test.kt` under `compose/src/jvmTest` and `desktop/src/test` and fails when a `@Test` has neither its own `Bug: https://github.com/safeuq/ideate-editor/issues/N` line nor one on its class. Tests that guard a feature, not a bug, link the feature's issue the same way. It lands first, with a list of the files not yet done, so it can be turned on file by file.

## Step 1: link the existing tests (186 fixes)

For each fix below, find the test methods its commits added or changed (`git show <sha> -- '*Test.kt'`), check that the test fails without the fix (revert the fix's production lines in a scratch worktree, run that test), and add the KDoc. A test that does not fail without its fix is reported, not linked: the fix then moves to step 2.

This is mechanical: qwen tasks of 20 fixes each, about 10 tasks.

## Step 2: new tests, easy (28)

A JVM unit test, or a FakeBackend replay test (row 113 harness: `BackendScenes.kt`, `FakeBackendTest.kt`). Each is written failing-first: remove the fix's lines, see the test fail, restore.

| Bug | Title | Test |
|---|---|---|
| [13](https://github.com/safeuq/ideate-editor/issues/13) | SSH hosts ask "Take over?" when a running backend has another client;  | SshController with a fake status: "Take over?" when another client is connected |
| [18](https://github.com/safeuq/ideate-editor/issues/18) | SSH host key question matches Gateway's | host key question text (title, key type, MD5 line) from SshConnector |
| [24](https://github.com/safeuq/ideate-editor/issues/24) | Known limit removed | same as 18: dialog title |
| [25](https://github.com/safeuq/ideate-editor/issues/25) | New ▸ File, Directory and Java Class name popups (BeControl activePopu | replay: New ▸ File/Directory/Java Class popups open |
| [28](https://github.com/safeuq/ideate-editor/issues/28) | New ▸ Java Class | replay: New Java Class kind list |
| [51](https://github.com/safeuq/ideate-editor/issues/51) | Every tool window opens (header + "Tool window not implemented" for th | every tool window opens, unknown ones show the placeholder |
| [67](https://github.com/safeuq/ideate-editor/issues/67) | Project and Structure headers get IntelliJ's buttons (user request | replay: Project and Structure headers get the backend buttons |
| [71](https://github.com/safeuq/ideate-editor/issues/71) | Backend popups go where the backend placed them | replay: backend popups open where the backend placed them |
| [83](https://github.com/safeuq/ideate-editor/issues/83) | Row 44, extra "127.0.0.1 | ConnectController with a fake Termux: no extra "Running" row when the port probe and status race |
| [103](https://github.com/safeuq/ideate-editor/issues/103) | Restored scroll rounded to whole lines; the file a history reconnect o | restored scroll rounds to whole lines; history reconnect file gets its caret |
| [105](https://github.com/safeuq/ideate-editor/issues/105) | Tool windows | replay: closing the last tab collapses a tool window the backend hides |
| [117](https://github.com/safeuq/ideate-editor/issues/117) | Run widget icons drawn from their _stroke.svg variants (outlined Run,  | run widget icon path maps to its _stroke.svg variant |
| [119](https://github.com/safeuq/ideate-editor/issues/119) | More Actions rows show their icons (read from the row's label, as Popu | More Actions row icon read from the row label |
| [128](https://github.com/safeuq/ideate-editor/issues/128) | Project tabs, stage 2 | replay: two projects over one backend connection |
| [130](https://github.com/safeuq/ideate-editor/issues/130) | Project tab corner radius from the theme's Island.arc (10 dp) | project tab corner radius equals the theme Island.arc |
| [131](https://github.com/safeuq/ideate-editor/issues/131) | A project closed from a tab that is not selected and opened again coul | replay: a project closed from an unselected tab opens again and expands |
| [144](https://github.com/safeuq/ideate-editor/issues/144) | The connect screen's device page no longer lists open ports 5990 to 59 | device page lists no open ports 5990-5999 |
| [147](https://github.com/safeuq/ideate-editor/issues/147) | This device page on the desktop (#20) | this device page reads IntelliJ's recentProjects.xml |
| [161](https://github.com/safeuq/ideate-editor/issues/161) | Run widget follows the selected editor | replay: the run widget follows the selected editor |
| [180](https://github.com/safeuq/ideate-editor/issues/180) | 70 | replay: backend menus from a panel open at the backend position |
| [181](https://github.com/safeuq/ideate-editor/issues/181) | 88 | replay: Git branches New Branch/Rename open their dialogs |
| [183](https://github.com/safeuq/ideate-editor/issues/183) | 74 | Search Everywhere Actions tab: IntelliJ's matcher ranks the backend's actions |
| [187](https://github.com/safeuq/ideate-editor/issues/187) | 89 | replay: a diff text control never closes or replaces a file's tab |
| [200](https://github.com/safeuq/ideate-editor/issues/200) | Row 82 | replay: Commit changes list right click/long press selects the row first |
| [206](https://github.com/safeuq/ideate-editor/issues/206) | 87 | replay: commit message box does not move the breadcrumbs |
| [220](https://github.com/safeuq/ideate-editor/issues/220) | Row 111 | agent runs put Ideate data and JetBrains config under build/ |
| [288](https://github.com/safeuq/ideate-editor/issues/288) | Row 111 | test runs never read or write the real data folder |
| [353](https://github.com/safeuq/ideate-editor/issues/353) | Row 193 | title bar gradient blends like the client (not Oklab lerp) |

## Step 3: new tests, medium (33)

A Compose UI test with `runComposeUiTest` in `desktop/src/test` (as `PopupLayerTest`, `SearchHeaderRowTest`): sizes and positions from semantics bounds, touch and mouse input from `performTouchInput`/`performMouseInput`. Some need a shared fixture first (a `ClientScreen` with a fake session); building it is the first task of this step.

| Bug | Title | Test |
|---|---|---|
| [8](https://github.com/safeuq/ideate-editor/issues/8) | Stripe selected button stays #393B40 | stripe button colour for an open unfocused tool window |
| [9](https://github.com/safeuq/ideate-editor/issues/9) | Shared UI components, last pieces | Link colour and click |
| [16](https://github.com/safeuq/ideate-editor/issues/16) | #10 (runtime) | completion popup closes when the editor loses focus |
| [33](https://github.com/safeuq/ideate-editor/issues/33) | Toolbar dropdowns (project widget, Current File) get IntelliJ's box | toolbar dropdown box height and padding |
| [37](https://github.com/safeuq/ideate-editor/issues/37) | Phone upright (user request) | phone upright: one island flush with the screen sides |
| [38](https://github.com/safeuq/ideate-editor/issues/38) | Split gap widens to 12 dp around the pill while a finger drags (the pi | split gap widens to 12 dp while dragging |
| [39](https://github.com/safeuq/ideate-editor/issues/39) | Split pill shows as soon as a finger presses the border, not only afte | split pill shows on press |
| [44](https://github.com/safeuq/ideate-editor/issues/44) | The soft keyboard's Enter takes the selected suggestion instead of ins | Enter with the completion popup open takes the item (common key path; the soft keyboard part is Android) |
| [55](https://github.com/safeuq/ideate-editor/issues/55) | Editor gutter | gutter line numbers start after the annotation area |
| [57](https://github.com/safeuq/ideate-editor/issues/57) | Editor tab row | tab row scrolls sideways, last tab keeps its × |
| [62](https://github.com/safeuq/ideate-editor/issues/62) | Progress popup on a phone held upright | progress popup round × on a narrow window |
| [63](https://github.com/safeuq/ideate-editor/issues/63) | Progress popup | progress popup height is the same with and without × |
| [64](https://github.com/safeuq/ideate-editor/issues/64) | Connect screen | "Take over?" in a message dialog |
| [68](https://github.com/safeuq/ideate-editor/issues/68) | Trees select on release, so a swipe that starts on a row no longer sel | trees select on release; a swipe from a row selects nothing |
| [73](https://github.com/safeuq/ideate-editor/issues/73) | Menus and popup lists use IntelliJ's 24 dp rows for touch too (were 40 | menu and popup rows are 24 dp, also for touch |
| [79](https://github.com/safeuq/ideate-editor/issues/79) | Phone held upright | phone upright: breadcrumbs are the editor island footer, 28 dp |
| [88](https://github.com/safeuq/ideate-editor/issues/88) | Tool window bar buttons show IntelliJ's HelpTooltip (name; no shortcut | tool window bar buttons show the HelpTooltip |
| [109](https://github.com/safeuq/ideate-editor/issues/109) | Phone upright | after closing the last tab both swipe directions work |
| [118](https://github.com/safeuq/ideate-editor/issues/118) | List popups (More Actions, the project widget's) as wide as their long | list popup as wide as its longest row |
| [133](https://github.com/safeuq/ideate-editor/issues/133) | Phone layouts | project switch slides the screens |
| [135](https://github.com/safeuq/ideate-editor/issues/135) | Phone project slide | project slide keeps the screen width |
| [136](https://github.com/safeuq/ideate-editor/issues/136) | Phone upright | island pages keep their width while swiped |
| [145](https://github.com/safeuq/ideate-editor/issues/145) | Connecting | connect window shows the "Connecting to" popup with Cancel |
| [148](https://github.com/safeuq/ideate-editor/issues/148) | The handshake popup reads "Establishing connection" / "Performing hand | handshake popup texts |
| [149](https://github.com/safeuq/ideate-editor/issues/149) | Progress popups name no project, host or script (user request) | progress popups name no project, host or script |
| [158](https://github.com/safeuq/ideate-editor/issues/158) | SSH page with no hosts showed two buttons (New Project, New Connection | empty SSH page shows one button |
| [159](https://github.com/safeuq/ideate-editor/issues/159) | Empty SSH page | empty SSH page: no gap between the two lines |
| [163](https://github.com/safeuq/ideate-editor/issues/163) | Empty SSH page | empty SSH page: New Project 26 dp below the text |
| [165](https://github.com/safeuq/ideate-editor/issues/165) | No inline error messages | a dialog error opens the error message dialog over it |
| [201](https://github.com/safeuq/ideate-editor/issues/201) | Row 81 | Commit window: double click selects and runs the backend action |
| [204](https://github.com/safeuq/ideate-editor/issues/204) | 69, step 4 | replay: Git log diff draws change and syntax colours |
| [205](https://github.com/safeuq/ideate-editor/issues/205) | 69, step 5 | replay: diff tab shows the backend diff toolbar |
| [209](https://github.com/safeuq/ideate-editor/issues/209) | Row 96 item 1 | replay: side by side/Unified switch redraws |

## Step 4: complex (28)

These need something the repo does not have yet. Proposed order:

1. **Android tests** (21, 23, 36, 45, 46, 50, 85, 95, 364/c2ed9cd): add an `android/src/test` source set with Robolectric for activities, the manifest and services; the soft keyboard ones need an instrumented test on the emulator.
2. **Screenshot tests** (19, 20, 80, 81, 104, 125, 164, 282): `desktop/.../Snapshots.kt` already renders; compare against stored PNGs with a small tolerance.
3. **Live backend tests** (26, 56, 69, 70, 82): run against a scratch backend like `LuxPopupLiveTest`, skipped unless a variable names the backend.
4. **macOS window** (30, 106, 120, 140) and **live SSH** (4): checked by hand from a list, not automated.

| Bug | Title | Why complex |
|---|---|---|
| [4](https://github.com/safeuq/ideate-editor/issues/4) | SSH | live SSH to a Mac (needs the ideate-sshd container) |
| [12](https://github.com/safeuq/ideate-editor/issues/12) | Shared components tried on Android (emulator | Android emulator |
| [19](https://github.com/safeuq/ideate-editor/issues/19) | Tree selection band | pixel look (screenshot test) |
| [20](https://github.com/safeuq/ideate-editor/issues/20) | Start popup | animation (screenshot over time) |
| [21](https://github.com/safeuq/ideate-editor/issues/21) | Screen off | Android foreground service and Doze |
| [23](https://github.com/safeuq/ideate-editor/issues/23) | No foreground service or connection notification | Android Doze |
| [26](https://github.com/safeuq/ideate-editor/issues/26) | 11b | Lux dialogs need a live backend |
| [30](https://github.com/safeuq/ideate-editor/issues/30) | Main toolbar drawn in the title bar (user request) | macOS title bar (JBR CustomTitleBar) |
| [36](https://github.com/safeuq/ideate-editor/issues/36) | Android system bars (user request) | Android system bars |
| [45](https://github.com/safeuq/ideate-editor/issues/45) | Tapping the editor brings the soft keyboard back after Back hid it (us | Android soft keyboard |
| [46](https://github.com/safeuq/ideate-editor/issues/46) | Tapping the editor brings the soft keyboard back after the hardware Es | Android soft keyboard and hardware Escape |
| [50](https://github.com/safeuq/ideate-editor/issues/50) | Connections window and editor window are two windows (user request) | Android activities (no Android test source set yet) |
| [56](https://github.com/safeuq/ideate-editor/issues/56) | Backend dialogs follow every preferred size, as JetBrains Client does | Lux dialog sizes need a live backend |
| [69](https://github.com/safeuq/ideate-editor/issues/69) | Welcome project (user request, IntelliJ's IdeaHome screen) | Lux welcome panel needs a live backend |
| [70](https://github.com/safeuq/ideate-editor/issues/70) | The welcome panel is drawn whole after a client reconnects | Lux redraw after reconnect, live backend |
| [75](https://github.com/safeuq/ideate-editor/issues/75) | Editor mouse pointer as IntelliJ (user request) | pointer icons per area |
| [80](https://github.com/safeuq/ideate-editor/issues/80) | Editor lines (user request) | pixel look of the footer line |
| [81](https://github.com/safeuq/ideate-editor/issues/81) | Sticky lines (user request) | pixel look of the sticky lines border |
| [82](https://github.com/safeuq/ideate-editor/issues/82) | Terminal | terminal echo over a live shell |
| [85](https://github.com/safeuq/ideate-editor/issues/85) | Launcher icon over a task started by am start -n stacked a second conn | Android activities (same family as 364) |
| [95](https://github.com/safeuq/ideate-editor/issues/95) | Ideate starts Termux's ssh-agent when it isn't running (user request,  | Termux ssh-agent on the phone |
| [104](https://github.com/safeuq/ideate-editor/issues/104) | Build tab on a phone upright | pixel look of the Build tab divider |
| [106](https://github.com/safeuq/ideate-editor/issues/106) | Desktop full screen on macOS keeps the window's buttons in the toolbar | macOS full screen |
| [120](https://github.com/safeuq/ideate-editor/issues/120) | macOS traffic lights grey, not black, when the window is unfocused in  | macOS window appearance |
| [125](https://github.com/safeuq/ideate-editor/issues/125) | Tree selection band scrolls with the content at both ends (drawRowBand | pixel look of the selection band while scrolling |
| [140](https://github.com/safeuq/ideate-editor/issues/140) | Desktop | AWT window background on resize |
| [164](https://github.com/safeuq/ideate-editor/issues/164) | Dialogs (Connect to SSH, Choose IDE and Project, folder chooser, backe | look of dialogs (screenshot test) |
| [282](https://github.com/safeuq/ideate-editor/issues/282) | Row 100 | row alignment against JetBrains Client (screenshot test) |

## No test needed (9)

| Bug | Title | Why |
|---|---|---|
| [6](https://github.com/safeuq/ideate-editor/issues/6) | Build reads jetbrains.client.lib from local.properties, as the user's  | build setup |
| [32](https://github.com/safeuq/ideate-editor/issues/32) | desktop | build setup |
| [138](https://github.com/safeuq/ideate-editor/issues/138) | macOS DMG of the desktop app | packaging |
| [139](https://github.com/safeuq/ideate-editor/issues/139) | DMG version is 0.1.0 | packaging |
| [141](https://github.com/safeuq/ideate-editor/issues/141) | Android app uses the Ideate launcher icon (dark set, bulb on black) | launcher icon resource |
| [189](https://github.com/safeuq/ideate-editor/issues/189) | Row 58 | a screenshot task, not a fix |
| [232](https://github.com/safeuq/ideate-editor/issues/232) | 121 | texts moved to the bundle; covered by the bundle tests if any |
| [250](https://github.com/safeuq/ideate-editor/issues/250) | Row 56 | Gradle property |
| [347](https://github.com/safeuq/ideate-editor/issues/347) | Row 187 | rename, not a bug |



## Who does what

- qwen writes the tests (local model, no plan usage): one brief per batch, test-first, the link rule in every brief.
- intellij-head reviews, runs the suites, pushes.
- Order: the guard test, then step 1, then step 2, then step 3; step 4 waits for the user's choice of which tools to add.


## Addendum 2026-12-14: who does what, and accessibility tests

The user decided (2026-12-14): implement everything except tests that drive macOS accessibility; never write a test that already exists.

**Accessibility tests: noted, skipped.** 30 (toolbar in the title bar) and 106 (full screen keeps the window buttons) could be checked through macOS accessibility (System Events via `osascript`: window frame and the frames of the close/minimise/zoom buttons). Not done now: they need Accessibility permission, a real window, and bring the window to the front. They stay checks by hand. 120, 140 and 75 are tested from inside the app instead (the values the fix sets), see the UI list.

**Before writing any test:** look for one that already covers the fix (`git grep` for the function, the issue number, the row number; the step 1 table below lists the test files each fix's commits touched). If one exists and fails without the fix, only add the `Bug:` KDoc. Write a new test only when none exists or the existing one does not fail without the fix.

| Session | Work |
|---|---|
| qwen (tasks from intellij-head, one at a time) | `TestLinksTest`; step 1 in 10 batches of 20 (table below); then the 28 easy tests |
| intellij-android-ui | the 33 medium tests; the 8 screenshot tests (19, 20, 80, 81, 104, 125, 164, 282); app-side checks for 75 (pointer icon the code sets per area), 120 (window appearance the code sets when unfocused), 140 (AWT window background equals the theme's) |
| intellij-android | Android: Robolectric source set and tests for 21, 23, 36, 50, 85, 95 (fake Termux) and 364 / c2ed9cd (one MainActivity, `singleTask`); emulator tests for 45, 46; live-backend tests for 26, 56, 69, 70, 82 (skipped unless a backend is given, as `LuxPopupLiveTest`); live SSH test for 4 (ideate-sshd container, as `SshSessionTest`) |

Every new or linked test: the `Bug:` KDoc line plus one line on what it guards; failing-first (undo the fix, see it fail, restore); commit subject ends with `(issue N)`.

### Step 1 table (186 fixes, 10 batches)

| Batch | Bug | Title | Commits | Test files the commits touched |
|---|---|---|---|---|
| 1 | [1](https://github.com/safeuq/ideate-editor/issues/1) | Row 197 | 097bd1c 7d68fa8 | KeymapGestureRunTest.kt, PopupWidthTest.kt |
| 1 | [2](https://github.com/safeuq/ideate-editor/issues/2) | Context menus from the backend | 0a42d25 bb3bc92 | KeyStrokesTest.kt |
| 1 | [3](https://github.com/safeuq/ideate-editor/issues/3) | Shared UI components, steps 1 to 9 (theme, Button, TextField | 6d43a84 04f0664 | UiDensityTest.kt |
| 1 | [14](https://github.com/safeuq/ideate-editor/issues/14) | Search field's history popup (5 recent searches, newest firs | a50902f | SearchHistoryTest.kt |
| 1 | [15](https://github.com/safeuq/ideate-editor/issues/15) | Paste from the Android soft keyboard | 4bfde74 | KeyboardTextTest.kt |
| 1 | [17](https://github.com/safeuq/ideate-editor/issues/17) | Backend dialogs over Lux | b41edc0 a4ad924 | LuxPainterTest.kt |
| 1 | [22](https://github.com/safeuq/ideate-editor/issues/22) | #12 | bdc23a8 | OpenEditorsTest.kt |
| 1 | [27](https://github.com/safeuq/ideate-editor/issues/27) | #13 | 8029cee | OpenEditorsTest.kt |
| 1 | [29](https://github.com/safeuq/ideate-editor/issues/29) | Tool window bar, tree indent, git colours and titles as Gate | 9ebbcd4 | InitialsTest.kt |
| 1 | [31](https://github.com/safeuq/ideate-editor/issues/31) | #14, #15 | 9fe1d06 | ToolWindowButtonsTest.kt |
| 1 | [34](https://github.com/safeuq/ideate-editor/issues/34) | Pane layout part A (shared with runtime) | 932b77f | OpenEditorsTest.kt, SplitPaneTest.kt |
| 1 | [35](https://github.com/safeuq/ideate-editor/issues/35) | Pane layout part B (user spec, reviewed as https | 65ada5f 799e7a7 | ToolWindowButtonsTest.kt |
| 1 | [40](https://github.com/safeuq/ideate-editor/issues/40) | Wide backend dialogs stay readable | a474715 | DialogFitTest.kt |
| 1 | [41](https://github.com/safeuq/ideate-editor/issues/41) | Completion popup closes when Backspace reaches the prefix's  | 503c909 | CompletionTest.kt |
| 1 | [42](https://github.com/safeuq/ideate-editor/issues/42) | Typing stopped for good after the backend answered an edit w | e0ee98b | EditRetryTest.kt |
| 1 | [43](https://github.com/safeuq/ideate-editor/issues/43) | Typing and caret moves all refused after a reconnect ("not m | b886130 | EditRetryTest.kt |
| 1 | [47](https://github.com/safeuq/ideate-editor/issues/47) | Editor protocol read in full on both sides (item 24, user re | 28bf0fc | EditRetryTest.kt |
| 1 | [48](https://github.com/safeuq/ideate-editor/issues/48) | Item 23, the first refused edit after a reconnect (The offse | 28bf0fc | EditRetryTest.kt |
| 1 | [49](https://github.com/safeuq/ideate-editor/issues/49) | SSH | 2e00e1f | ShellHostTest.kt |
| 1 | [52](https://github.com/safeuq/ideate-editor/issues/52) | Editor text effects painted as IntelliJ's EffectPainter2D do | 599d8fa | EditorEffectsTest.kt |
| 2 | [53](https://github.com/safeuq/ideate-editor/issues/53) | Undo / redo parity (item 25), keys and state | bdd3abf 4b94f7e | UndoAvailableTest.kt |
| 2 | [54](https://github.com/safeuq/ideate-editor/issues/54) | Item 27, go to declaration or usages | 000a2ef | ShellHostTest.kt, UsageRowTest.kt |
| 2 | [58](https://github.com/safeuq/ideate-editor/issues/58) | Search Everywhere rows | 72adb50 1485de3 d6e720f 2f45ec0 02a3246 | SearchEverywhereTest.kt, SearchFiltersTest.kt, ShortenContainerTextTest.kt |
| 2 | [59](https://github.com/safeuq/ideate-editor/issues/59) | Navigation lands on the declaration | 7a5a74f | EditRetryTest.kt |
| 2 | [60](https://github.com/safeuq/ideate-editor/issues/60) | A second project opens in the running backend, as Gateway do | b85440b | ShownProjectTest.kt |
| 2 | [61](https://github.com/safeuq/ideate-editor/issues/61) | This phone | 5cd2d36 | OpenProjectPathTest.kt |
| 2 | [66](https://github.com/safeuq/ideate-editor/issues/66) | Editors no longer reopen across projects (user report) | f6c4cc2 | OpenEditorsTest.kt |
| 2 | [72](https://github.com/safeuq/ideate-editor/issues/72) | Gradle tool window | e5a19b8 | ToolbarRefreshTest.kt |
| 2 | [74](https://github.com/safeuq/ideate-editor/issues/74) | Status bar (user request, phone layout as proposed) | 0071a3b | DesktopDriverTest.kt, StatusBarTest.kt |
| 2 | [76](https://github.com/safeuq/ideate-editor/issues/76) | Desktop popups past the window's edge (user report | 5d3b06e fd08948 | PopupWindowTest.kt |
| 2 | [77](https://github.com/safeuq/ideate-editor/issues/77) | Pasted error "Task … rejected from …SingleThreadSchedulerBas | efa2556 | StoppedSchedulerTest.kt |
| 2 | [78](https://github.com/safeuq/ideate-editor/issues/78) | Status bar task laid out as IntelliJ's InfoAndProgressPanel  | d85e98e | InlineProgressTest.kt |
| 2 | [84](https://github.com/safeuq/ideate-editor/issues/84) | Row 43, terminal empty after a reconnect (also when Android  | b16c16c | TerminalLineTest.kt |
| 2 | [86](https://github.com/safeuq/ideate-editor/issues/86) | Reconnect keeps the screen (user report | bab1a6b 099dd98 | HandOverTest.kt |
| 2 | [87](https://github.com/safeuq/ideate-editor/issues/87) | Double Shift no longer opens Search Everywhere for the Shift | 9a9045f 72135bc | DoubleShiftTest.kt |
| 2 | [89](https://github.com/safeuq/ideate-editor/issues/89) | Keyboard bar (user request) | 957bf29 3a60a14 5affc2a | TerminalKeyInputTest.kt |
| 2 | [90](https://github.com/safeuq/ideate-editor/issues/90) | Blank "Local" terminal tab after the app restarts (S24, user | a6b128c | TerminalSessionsTest.kt |
| 2 | [91](https://github.com/safeuq/ideate-editor/issues/91) | Termux's ~/.ssh on Android (user request) | 7ac8032 | SshSetupTest.kt |
| 2 | [92](https://github.com/safeuq/ideate-editor/issues/92) | Reconnect stays invisible (user report on the S24 | 8cb6f53 | ForegroundClockTest.kt, HandOverTest.kt, SavedScreenTest.kt |
| 2 | [93](https://github.com/safeuq/ideate-editor/issues/93) | Backend dialogs wider than a portrait phone (row 46) | 4285f42 aabed26 29f61f7 | RunPopupFilterTest.kt |
| 3 | [94](https://github.com/safeuq/ideate-editor/issues/94) | Leaving a session threw NetworkOnMainThreadException (row 47 | aba9315 96355e1 96d6888 ccaf642 5777801 | SavedLayoutTest.kt, SettingsLookTest.kt, StretchTest.kt |
| 3 | [96](https://github.com/safeuq/ideate-editor/issues/96) | Blank "Local" terminal tab, the exit path (S24 check the UI  | 55d3c97 | TerminalLiveTest.kt, TerminalSessionsTest.kt |
| 3 | [97](https://github.com/safeuq/ideate-editor/issues/97) | Restored terminal after a reconnect matched to the live one  | a0c065a d209d6a 313896f f763eff | ParameterInfoTest.kt, TerminalLineTest.kt |
| 3 | [98](https://github.com/safeuq/ideate-editor/issues/98) | Editor tabs kept in JetBrains Client's own files (workspace/ | 38dc4c9 | JetBrainsWorkspaceTest.kt, OpenEditorsTest.kt, jetbrains-workspace-sample.xml |
| 3 | [99](https://github.com/safeuq/ideate-editor/issues/99) | Build tool window on a phone upright (user request) | 979922a | RunTabsLiveTest.kt, StackedBuildTest.kt |
| 3 | [100](https://github.com/safeuq/ideate-editor/issues/100) | Editor tabs reopen at the same scroll position with the sele | 33f4a0d | JetBrainsWorkspaceTest.kt |
| 3 | [101](https://github.com/safeuq/ideate-editor/issues/101) | Build tool window on a phone upright, follow-up (user reques | 418af4a c22d9a1 d32a5e6 | BuildToolbarCellsTest.kt, RunTabsLiveTest.kt, StackedBuildTest.kt, TerminalLineTest.kt |
| 3 | [102](https://github.com/safeuq/ideate-editor/issues/102) | Wide layout (desktop, tablet sideways; user comment on "IDEa | b3a470b | ToolWindowButtonsTest.kt |
| 3 | [107](https://github.com/safeuq/ideate-editor/issues/107) | Phone upright | fc1f086 | BuildToolbarCellsTest.kt, StackedBuildTest.kt |
| 3 | [108](https://github.com/safeuq/ideate-editor/issues/108) | Lux console scrolls sideways on a phone (shares the tool win | e1c08d4 | BuildToolbarCellsTest.kt, StackedBuildTest.kt |
| 3 | [110](https://github.com/safeuq/ideate-editor/issues/110) | Desktop full screen on macOS, corrected | f75b0e0 | WindowDriver.kt |
| 3 | [111](https://github.com/safeuq/ideate-editor/issues/111) | Touch drags in the editor, console and Project/Structure tre | 4ee0588 | PannedAxesTest.kt |
| 3 | [112](https://github.com/safeuq/ideate-editor/issues/112) | Lux named colours resolve as JetBrains Client does (JBColor. | f48390d 725e2d5 | ThemeKeysTest.kt |
| 3 | [113](https://github.com/safeuq/ideate-editor/issues/113) | Theme icons, as IntelliJ | 57c694d | IconJarTest.kt |
| 3 | [114](https://github.com/safeuq/ideate-editor/issues/114) | Islands Light follows the OS live (themes step 2) | 71446d9 | IslandsTest.kt, UiDensityTest.kt, WindowDriver.kt |
| 3 | [115](https://github.com/safeuq/ideate-editor/issues/115) | Run widget works, as JetBrains Client (plan by intellij-fabl | 92634f7 | RunToolbarTest.kt |
| 3 | [116](https://github.com/safeuq/ideate-editor/issues/116) | Run widget | 28c7bab | RunToolbarTest.kt |
| 3 | [121](https://github.com/safeuq/ideate-editor/issues/121) | Project widget (main toolbar) | bc1f64b 858dad9 da5c375 cafe582 | BackendPopupRowTest.kt |
| 3 | [122](https://github.com/safeuq/ideate-editor/issues/122) | GroupHeaderSeparator (bold medium caption, Popup.separatorIn | 6cf54ad | IslandsTest.kt |
| 3 | [123](https://github.com/safeuq/ideate-editor/issues/123) | HTML menu texts (e.g. the selector's <html>All Configuration | f16c621 | HtmlTextTest.kt |
| 4 | [124](https://github.com/safeuq/ideate-editor/issues/124) | Project popup, user reports | 9782cdb 6408ad7 | BackendPopupRowTest.kt |
| 4 | [126](https://github.com/safeuq/ideate-editor/issues/126) | Project tabs, stage 1 | c48a24c | ProjectTabsTest.kt |
| 4 | [127](https://github.com/safeuq/ideate-editor/issues/127) | Usages popup after a ⌘-click closes on a press outside it (p | 7c4c7fd | PopupWindowTest.kt |
| 4 | [129](https://github.com/safeuq/ideate-editor/issues/129) | Project tabs look as IntelliJ (header gradient behind the ba | a33b523 | ProjectTabsTest.kt |
| 4 | [132](https://github.com/safeuq/ideate-editor/issues/132) | "Out of step with the backend" on every reopened editor | 6c0a651 | CaretRestoreOrderTest.kt |
| 4 | [134](https://github.com/safeuq/ideate-editor/issues/134) | SlidePager | f73eaa5 | PagerSlotsTest.kt |
| 4 | [146](https://github.com/safeuq/ideate-editor/issues/146) | This device page, data side (ideate-editor docs/local-backen | bc1746a c32f2b7 | HostDataTest.kt, RemoteHostTest.kt, ShellHostTest.kt |
| 4 | [150](https://github.com/safeuq/ideate-editor/issues/150) | Plain error messages (user request) | 1b95592 | ShellHostTest.kt, TermuxAgentBridgeTest.kt |
| 4 | [151](https://github.com/safeuq/ideate-editor/issues/151) | #49 parts 1, 2, 4 (This device follow-ups) | 97676e2 6186a7b | HiddenRecentProjectsTest.kt, TextCutTest.kt |
| 4 | [152](https://github.com/safeuq/ideate-editor/issues/152) | #33 Welcome project | 4b6d61c | WelcomeFeatureGridTest.kt |
| 4 | [153](https://github.com/safeuq/ideate-editor/issues/153) | #42 Main menu, phases 1 to 3. The backend's MainMenu tree is | 26423df 93bbab1 1a644d5 | ActionMenusTest.kt |
| 4 | [154](https://github.com/safeuq/ideate-editor/issues/154) | #42 Main menu follow-up. Items act on the last focused pane | 0d35156 | MainMenuClientItemsTest.kt |
| 4 | [155](https://github.com/safeuq/ideate-editor/issues/155) | #54 Submenus open beside their parent in a window, as Intell | 9a00d09 | SubmenuPositionTest.kt |
| 4 | [156](https://github.com/safeuq/ideate-editor/issues/156) | Tool window header tabs (Terminal, Run/Build, Problems) draw | f6d94ea | IslandsTest.kt |
| 4 | [157](https://github.com/safeuq/ideate-editor/issues/157) | Run console showed ANSI-coloured output without colour; colo | d23e286 | CustomStyleTest.kt |
| 4 | [160](https://github.com/safeuq/ideate-editor/issues/160) | SSH from the Tab S6 Lite to the S24 showed "No reply from th | 542fc70 | RemoteHostTest.kt |
| 4 | [162](https://github.com/safeuq/ideate-editor/issues/162) | #57 ideate-editor main not formatted | a5d1ef0 | RemoteHostTest.kt |
| 4 | [166](https://github.com/safeuq/ideate-editor/issues/166) | Right-click menu in the Git (VCS) tool window | aeda4e6 64b7079 3aacb28 116d804 8ebc104 | ActionMenusTest.kt, DiffGeometryTest.kt, DiffMarksTest.kt, DiffPairingTest.kt |
| 4 | [167](https://github.com/safeuq/ideate-editor/issues/167) | Git window | aeda4e6 | ActionMenusTest.kt |
| 4 | [168](https://github.com/safeuq/ideate-editor/issues/168) | Search Everywhere tabs (owner ui) | bf8ed73 e638bd9 3398329 38b63a9 86965b5 | ActionSearchTest.kt, SearchEverywhereTest.kt |
| 5 | [169](https://github.com/safeuq/ideate-editor/issues/169) | Run configuration dropdown | 29f61f7 | RunPopupFilterTest.kt |
| 5 | [170](https://github.com/safeuq/ideate-editor/issues/170) | Cmd+O (Go to Class) works on a freshly opened client before  | 29f61f7 | RunPopupFilterTest.kt |
| 5 | [171](https://github.com/safeuq/ideate-editor/issues/171) | Tool windows | 6ea730f f93e619 b6ae87d 2aa216a d01d997 | JetBrainsWorkspaceTest.kt, SavedLayoutTest.kt |
| 5 | [172](https://github.com/safeuq/ideate-editor/issues/172) | Tool window layout extras (row 76) | 03f2838 29cb7d8 230f38b f78a430 d3d5df6 | JetBrainsWorkspaceTest.kt, NextSideWeightsTest.kt, SavedLayoutTest.kt, ToolWindowButtonsTest.kt |
| 5 | [173](https://github.com/safeuq/ideate-editor/issues/173) | Commit window (row 63) | 13c24be 39cf701 | ChangesViewClientTest.kt, SavedLayoutTest.kt |
| 5 | [174](https://github.com/safeuq/ideate-editor/issues/174) | Tool windows (row 66) | d61d3ec | BackendTabsTest.kt |
| 5 | [175](https://github.com/safeuq/ideate-editor/issues/175) | Commit message box (row 83) | 749f15a 07056bc | EmbeddedEditorTest.kt |
| 5 | [176](https://github.com/safeuq/ideate-editor/issues/176) | 68 | 2be4831 | SpinningProgressTest.kt |
| 5 | [177](https://github.com/safeuq/ideate-editor/issues/177) | 65 | adbde89 | TouchLongPressEventsTest.kt |
| 5 | [178](https://github.com/safeuq/ideate-editor/issues/178) | 79 | 265e9a2 | NextSideWeightsTest.kt |
| 5 | [179](https://github.com/safeuq/ideate-editor/issues/179) | 78 | 265e9a2 | NextSideWeightsTest.kt |
| 5 | [184](https://github.com/safeuq/ideate-editor/issues/184) | 86 | dc5ce33 | CompletionTest.kt |
| 5 | [186](https://github.com/safeuq/ideate-editor/issues/186) | 90 | bc63fe2 | ActionSearchTest.kt |
| 5 | [188](https://github.com/safeuq/ideate-editor/issues/188) | 69, step 1 | a40c41e | DiffPairingTest.kt |
| 5 | [190](https://github.com/safeuq/ideate-editor/issues/190) | Row 45 | 313896f f763eff | ParameterInfoTest.kt |
| 5 | [191](https://github.com/safeuq/ideate-editor/issues/191) | Row 92, the action part | 9f8757c | ActionSearchTest.kt |
| 5 | [192](https://github.com/safeuq/ideate-editor/issues/192) | Row 173 | f167800 | DialogLookTest.kt |
| 5 | [193](https://github.com/safeuq/ideate-editor/issues/193) | Row 172 | 96355e1 | SettingsLookTest.kt |
| 5 | [194](https://github.com/safeuq/ideate-editor/issues/194) | Row 171 | 96355e1 0d5e654 8a8013a 7f1eb5b f6f2cb3 | SettingsLookTest.kt, UiLineBoxTest.kt |
| 5 | [195](https://github.com/safeuq/ideate-editor/issues/195) | Row 170 | f167800 954b76c 7e07c54 | DialogLookTest.kt |
| 6 | [196](https://github.com/safeuq/ideate-editor/issues/196) | Row 169 | 5ef8340 5fb5dfb dca4d5c e4ee957 4c6041d | CellMetricsWidthsTest.kt, ConsoleFontTest.kt, ConsoleLigaturesTest.kt, IslandsTest.kt, JetBrainsWorkspaceConsoleLigaturesTest.kt, JetBrainsWorkspaceTest.kt |
| 6 | [197](https://github.com/safeuq/ideate-editor/issues/197) | Row 168 | ae01b08 9991935 | PaneAreaTest.kt |
| 6 | [198](https://github.com/safeuq/ideate-editor/issues/198) | Row 84 | d112660 | ChangesViewClientTest.kt |
| 6 | [199](https://github.com/safeuq/ideate-editor/issues/199) | Row 80 | 67cae77 | ChangesViewClientTest.kt |
| 6 | [202](https://github.com/safeuq/ideate-editor/issues/202) | 69, step 2 | 8ebc104 | DiffMarksTest.kt |
| 6 | [203](https://github.com/safeuq/ideate-editor/issues/203) | 69, step 3 | 116d804 | DiffGeometryTest.kt |
| 6 | [207](https://github.com/safeuq/ideate-editor/issues/207) | 96, part 1 | ccef91a | DiffMarksTest.kt |
| 6 | [208](https://github.com/safeuq/ideate-editor/issues/208) | 96, part 3 | 31fe4b9 | OpensFileTabTest.kt |
| 6 | [210](https://github.com/safeuq/ideate-editor/issues/210) | Row 96 item 2 | ff15c5d | UnifiedLineNumbersTest.kt |
| 6 | [211](https://github.com/safeuq/ideate-editor/issues/211) | Row 69 long-file checks | 3d1c300 6aee277 | EditRetryTest.kt |
| 6 | [213](https://github.com/safeuq/ideate-editor/issues/213) | Row 91 | 36bd9d6 | ActionFooterTextTest.kt |
| 6 | [214](https://github.com/safeuq/ideate-editor/issues/214) | Row 97 | 3f9a439 | ToolbarOverflowTest.kt |
| 6 | [215](https://github.com/safeuq/ideate-editor/issues/215) | Row 75 steps 1–3 | 47d791a 0785d2a | IslandsTest.kt, ThemeNumbersTest.kt |
| 6 | [216](https://github.com/safeuq/ideate-editor/issues/216) | Row 108 | baf88cb | AgentCursorLookTest.kt, AgentCursorOverlay.kt, AgentMcpServer.kt, ComposeWindowInput.kt |
| 6 | [217](https://github.com/safeuq/ideate-editor/issues/217) | Row 108 | ee48b68 | AgentCursorOverlay.kt |
| 6 | [218](https://github.com/safeuq/ideate-editor/issues/218) | Row 75 | 7353e3f | ThemeNumbersTest.kt |
| 6 | [219](https://github.com/safeuq/ideate-editor/issues/219) | Row 108 | 8dc328c | ComposeWindowInput.kt |
| 6 | [221](https://github.com/safeuq/ideate-editor/issues/221) | Row 108 | 82cf0f6 | AgentCursorOverlay.kt, ComposeWindowInput.kt |
| 6 | [223](https://github.com/safeuq/ideate-editor/issues/223) | 112 | 5ac8641 94402c2 729b94e ea748d6 9c968fe | BackendScenes.kt, FakeBackend.kt, FakeBackendTest.kt, PairedWire.kt, TwoCompositesTest.kt |
| 6 | [224](https://github.com/safeuq/ideate-editor/issues/224) | 115 (user, 2026-12-01 15 | be0f6c3 | LogFileTest.kt |
| 7 | [225](https://github.com/safeuq/ideate-editor/issues/225) | 114 (user, 2026-12-01/02) | 9e3ddd1 b18816d f5f9e67 2dd7fd1 41ba57b | ActionMenusTest.kt, HostKeymapTest.kt, IconJarTest.kt, IslandsFromThemeTest.kt, IslandsTest.kt, KeyEventStrokesTest.kt |
| 7 | [226](https://github.com/safeuq/ideate-editor/issues/226) | 75 (open part, 2026-12-02) | ab2cad4 | ThemeNumbersTest.kt |
| 7 | [227](https://github.com/safeuq/ideate-editor/issues/227) | 119 | 848d15b | UiDensitySourceTest.kt |
| 7 | [228](https://github.com/safeuq/ideate-editor/issues/228) | 118 part 1 | 9e9ee81 | StartStepTest.kt |
| 7 | [229](https://github.com/safeuq/ideate-editor/issues/229) | 50 | cfdee1d | IdeateBundleTest.kt |
| 7 | [230](https://github.com/safeuq/ideate-editor/issues/230) | 117 | d2a4e34 | ComposeWindowInput.kt, ComposeWindowInputTest.kt, PopupWindowTest.kt |
| 7 | [231](https://github.com/safeuq/ideate-editor/issues/231) | 108 (open gap) | d2a4e34 | ComposeWindowInput.kt, ComposeWindowInputTest.kt, PopupWindowTest.kt |
| 7 | [233](https://github.com/safeuq/ideate-editor/issues/233) | Row 108 follow-up, menu keys | 3c9ec7c | PopupWindowTest.kt |
| 7 | [234](https://github.com/safeuq/ideate-editor/issues/234) | 124 (a) | dd605fd 94402c2 729b94e ea748d6 9c968fe | BackendScenes.kt, FakeBackend.kt, FakeBackendTest.kt, PairedWire.kt, PopupWindowTest.kt |
| 7 | [235](https://github.com/safeuq/ideate-editor/issues/235) | 128 | 7ba6dff | TextToggleMnemonicTest.kt |
| 7 | [236](https://github.com/safeuq/ideate-editor/issues/236) | 131 (2026-12-02 04 | 885957e | HeaderAndIconButtonFocusTest.kt |
| 7 | [237](https://github.com/safeuq/ideate-editor/issues/237) | 130 (2026-12-02 04 | 06893c4 | HeaderAndIconButtonFocusTest.kt |
| 7 | [238](https://github.com/safeuq/ideate-editor/issues/238) | 132 (2026-12-02 04 | df06c86 | FocusBackToEditorTest.kt, PopupLayerTest.kt |
| 7 | [239](https://github.com/safeuq/ideate-editor/issues/239) | 144 (2026-12-02 06 | 7788468 b005b45 | ShortcutAnswerTest.kt, ShownProjectClosedTest.kt, StoppedSchedulerTest.kt |
| 7 | [240](https://github.com/safeuq/ideate-editor/issues/240) | 150 (2026-12-02 07 | 6b2e266 3357f8a | UndoAvailableTest.kt |
| 7 | [245](https://github.com/safeuq/ideate-editor/issues/245) | Row 98 | 9809976 | JetBrainsWorkspaceTest.kt |
| 7 | [246](https://github.com/safeuq/ideate-editor/issues/246) | Row 97 | 3f9a439 7f830e8 | ToolbarOverflowTest.kt |
| 7 | [266](https://github.com/safeuq/ideate-editor/issues/266) | Row 47 | ed99b02 5e54fe4 5777801 ccaf642 96d6888 | SavedLayoutTest.kt, SettingsLookTest.kt, StretchTest.kt |
| 7 | [269](https://github.com/safeuq/ideate-editor/issues/269) | Row 69 | aeda4e6 3d1c300 a40c41e f3a5fb3 64b7079 | ActionMenusTest.kt, DiffGeometryTest.kt, DiffMarksTest.kt, DiffPairingTest.kt |
| 7 | [274](https://github.com/safeuq/ideate-editor/issues/274) | Row 91 | 2449819 36bd9d6 d5a947b | ActionFooterTextTest.kt, ActionNameMatchTest.kt |
| 8 | [275](https://github.com/safeuq/ideate-editor/issues/275) | Row 93 | e638bd9 3097fb3 b46454b cd009e4 61299a3 | SearchEverywhereTest.kt |
| 8 | [277](https://github.com/safeuq/ideate-editor/issues/277) | Row 96 | ccef91a 25afe6e ff15c5d 31fe4b9 | DiffMarksTest.kt, OpensFileTabTest.kt, UnifiedLineNumbersTest.kt |
| 8 | [281](https://github.com/safeuq/ideate-editor/issues/281) | Row 101 | 4b6f200 2a8a6b0 94402c2 | FakeBackendTest.kt, FileEditorIdTest.kt |
| 8 | [285](https://github.com/safeuq/ideate-editor/issues/285) | Row 106 | 966e872 | PatchDocumentsTest.kt |
| 8 | [295](https://github.com/safeuq/ideate-editor/issues/295) | Row 123 | e5172e7 8128720 | ComposeWindowInputTest.kt |
| 8 | [296](https://github.com/safeuq/ideate-editor/issues/296) | Row 136 | 5dcf745 | MenuKeysTest.kt, SearchEverywhereTest.kt, SessionSlotTest.kt |
| 8 | [297](https://github.com/safeuq/ideate-editor/issues/297) | Row 154 | feb837b fa4828d c55ba40 | GutterMarkupsTest.kt, SearchEverywhereTest.kt, TrackPointerTest.kt, UndoAvailableTest.kt, UndoTargetTest.kt |
| 8 | [298](https://github.com/safeuq/ideate-editor/issues/298) | Row 153 | feb837b 7461b5e 1175de5 | DisposedOwnerGuardTest.kt, PopupRemovedOnResizeTest.kt, UndoAvailableTest.kt, UndoTargetTest.kt |
| 8 | [299](https://github.com/safeuq/ideate-editor/issues/299) | Row 152 | a4da982 | BackendUndoTest.kt, KeymapDispatcherTest.kt, StoppedSchedulerTest.kt |
| 8 | [300](https://github.com/safeuq/ideate-editor/issues/300) | Row 151 | a4da982 | BackendUndoTest.kt, KeymapDispatcherTest.kt, StoppedSchedulerTest.kt |
| 8 | [303](https://github.com/safeuq/ideate-editor/issues/303) | Row 147 | 0951b5c feb837b | ClosedProjectsTest.kt, HeldCountsTest.kt, ProjectFailedTest.kt, UndoAvailableTest.kt, UndoTargetTest.kt |
| 8 | [304](https://github.com/safeuq/ideate-editor/issues/304) | Row 146 | 0951b5c 13b63fa | ClosedProjectsTest.kt, HeldCountsTest.kt, KeymapDispatcherTest.kt, ProjectFailedTest.kt, ToolWindowContextTest.kt, UndoTargetTest.kt |
| 8 | [305](https://github.com/safeuq/ideate-editor/issues/305) | Row 145 | 0951b5c 8de6d35 | ClosedProjectsTest.kt, HeldCountsTest.kt, ProjectFailedTest.kt, SearchHeaderRowTest.kt, UndoTargetTest.kt |
| 8 | [306](https://github.com/safeuq/ideate-editor/issues/306) | Row 143 | f511472 0ef970a d090973 a985405 7316467 | LuxPaneClicks.kt, RunTabsLiveTest.kt, WindowDriverTest.kt |
| 8 | [307](https://github.com/safeuq/ideate-editor/issues/307) | Row 142 | bcedcb9 | DesktopDriverTest.kt, LuxPopupLiveTest.kt, ProcessStateFirstTest.kt, RunTabsLiveTest.kt, TerminalUiTest.kt, WindowDriver.kt |
| 8 | [308](https://github.com/safeuq/ideate-editor/issues/308) | Row 141 | 0951b5c | ClosedProjectsTest.kt, HeldCountsTest.kt, ProjectFailedTest.kt, UndoTargetTest.kt |
| 8 | [309](https://github.com/safeuq/ideate-editor/issues/309) | Row 140 | 0951b5c | ClosedProjectsTest.kt, HeldCountsTest.kt, ProjectFailedTest.kt, UndoTargetTest.kt |
| 8 | [310](https://github.com/safeuq/ideate-editor/issues/310) | Row 139 | 0951b5c feb837b | ClosedProjectsTest.kt, HeldCountsTest.kt, ProjectFailedTest.kt, UndoAvailableTest.kt, UndoTargetTest.kt |
| 8 | [311](https://github.com/safeuq/ideate-editor/issues/311) | Row 138 | 0951b5c | ClosedProjectsTest.kt, HeldCountsTest.kt, ProjectFailedTest.kt, UndoTargetTest.kt |
| 8 | [312](https://github.com/safeuq/ideate-editor/issues/312) | Row 137 | b005b45 | ShortcutAnswerTest.kt, StoppedSchedulerTest.kt |
| 9 | [313](https://github.com/safeuq/ideate-editor/issues/313) | Row 135 | 5ce69fe 5dcf745 | MenuKeysTest.kt, SearchEverywhereTest.kt, SessionSlotTest.kt |
| 9 | [314](https://github.com/safeuq/ideate-editor/issues/314) | Row 134 | 5dcf745 | MenuKeysTest.kt, SearchEverywhereTest.kt, SessionSlotTest.kt |
| 9 | [315](https://github.com/safeuq/ideate-editor/issues/315) | Row 133 | 5ce69fe 5dcf745 | MenuKeysTest.kt, SearchEverywhereTest.kt, SessionSlotTest.kt |
| 9 | [316](https://github.com/safeuq/ideate-editor/issues/316) | Row 129 | 3ddbd0d | IdeateBundleTest.kt |
| 9 | [317](https://github.com/safeuq/ideate-editor/issues/317) | Row 127 | 7ca5e88 | ProjectFailedTest.kt |
| 9 | [318](https://github.com/safeuq/ideate-editor/issues/318) | Row 126 | 7ca5e88 | ProjectFailedTest.kt |
| 9 | [319](https://github.com/safeuq/ideate-editor/issues/319) | Row 125 | 7ca5e88 | ProjectFailedTest.kt |
| 9 | [322](https://github.com/safeuq/ideate-editor/issues/322) | Row 156 | 16177e5 ba112c2 e3a9040 ec3bb14 016f2db | EditorEffectsTest.kt, EditorLineMetricsTest.kt |
| 9 | [324](https://github.com/safeuq/ideate-editor/issues/324) | Row 158 | 3e29c7f | PopupWindowTest.kt |
| 9 | [326](https://github.com/safeuq/ideate-editor/issues/326) | Row 160 | ce71307 c55ba40 | GutterIconsTest.kt, GutterMarkupsTest.kt, TrackPointerTest.kt |
| 9 | [327](https://github.com/safeuq/ideate-editor/issues/327) | Row 163 | c76306d 8128720 | ComposeWindowInput.kt, ComposeWindowInputTest.kt |
| 9 | [328](https://github.com/safeuq/ideate-editor/issues/328) | Row 164 | c76306d 29bdfdc | ComposeWindowInput.kt, ComposeWindowInputTest.kt, PopupWindowTest.kt |
| 9 | [329](https://github.com/safeuq/ideate-editor/issues/329) | Row 166 | 18215a0 | TerminalLineTest.kt |
| 9 | [330](https://github.com/safeuq/ideate-editor/issues/330) | Row 162 | ea748d6 3e29c7f | FakeBackend.kt, PopupWindowTest.kt |
| 9 | [331](https://github.com/safeuq/ideate-editor/issues/331) | Row 161 | 18d6649 f682cf3 | EditorSearchTest.kt, FindInFilesKernelTest.kt, FindInFilesPagingTest.kt, FindRow161Test.kt |
| 9 | [333](https://github.com/safeuq/ideate-editor/issues/333) | Row 167 | 01aa2bb a8a0c60 3cce146 | AgentCursorLookTest.kt, AgentCursorOverlay.kt, AgentMain.kt, AgentMcpServer.kt, AgentMcpServerTest.kt, AgentWindowBridge.kt |
| 9 | [334](https://github.com/safeuq/ideate-editor/issues/334) | Row 176 | 6773dd0 | IslandsFromThemeTest.kt |
| 9 | [335](https://github.com/safeuq/ideate-editor/issues/335) | Row 175 | 6773dd0 beeff6e d2c7477 | IslandsFromThemeTest.kt, ProjectTabsTest.kt |
| 9 | [336](https://github.com/safeuq/ideate-editor/issues/336) | Row 174 | cc1e8cf db499db 17e7385 1175de5 da30697 | PopupRemovedOnResizeTest.kt |
| 9 | [340](https://github.com/safeuq/ideate-editor/issues/340) | Row 180 | 1876760 91d1ff6 bcdd7a2 | IslandsTest.kt |
| 10 | [343](https://github.com/safeuq/ideate-editor/issues/343) | Row 184 | 1705316 354082b bcdd7a2 | IslandsTest.kt |
| 10 | [350](https://github.com/safeuq/ideate-editor/issues/350) | Row 190 | d95baa5 | IconJarTest.kt |
| 10 | [352](https://github.com/safeuq/ideate-editor/issues/352) | Row 192 | 05130d2 | IslandsTest.kt |
| 10 | [354](https://github.com/safeuq/ideate-editor/issues/354) | Row 194 | f1dc59b | IslandsTest.kt |
| 10 | [355](https://github.com/safeuq/ideate-editor/issues/355) | Row 195 | 6dfbc72 | EditorTabCloseButtonTest.kt |
| 10 | [356](https://github.com/safeuq/ideate-editor/issues/356) | Row 196 | e8169e4 | TabOrderInsertTest.kt |

## Addendum 2026-12-14 09:40 IST: Android unit tests (Robolectric)

`android/src/test` now exists, with Robolectric 4.18.1 (`testOptions.unitTests.isIncludeAndroidResources`, so the merged manifest and resources are read). Run: `./gradlew :android:testDebugUnitTest`, with a JDK 17+ as `JAVA_HOME` (about 40 s, the first run downloads the android-all jar).

| Bug | Test | Fails without the fix |
|---|---|---|
| [21](https://github.com/safeuq/ideate-editor/issues/21) | `ForegroundTest.connectionIsRetriedOnlyWhileAWindowIsStarted`: `IdeateProcess.started` keeps `inForeground` true while either window runs, false when both stopped | yes (no `inForeground` update) |
| [23](https://github.com/safeuq/ideate-editor/issues/23) | `ForegroundTest.noForegroundService`: no service, no `FOREGROUND_SERVICE` permission | yes (6053d80's service put back) |
| [36](https://github.com/safeuq/ideate-editor/issues/36) | `AndroidWindowsTest.systemBarsAreTransparent`: transparent status and navigation bars, no contrast scrim, cutout mode ALWAYS (EditorActivity with no controller, which redirects at once) | yes (no `edgeToEdge`) |
| [50](https://github.com/safeuq/ideate-editor/issues/50) | `AndroidWindowsTest.editorOpensInItsOwnTaskOnlyInMultiWindow` | yes (no task flags) |
| [85](https://github.com/safeuq/ideate-editor/issues/85) | `AndroidWindowsTest.launcherIntentOverAnotherTaskRootFinishes` | yes (no `isTaskRoot` check) |
| [95](https://github.com/safeuq/ideate-editor/issues/95) | `TermuxAgentStartTest`: a fake Termux (a `ContextWrapper` that answers RUN_COMMAND through its PendingIntent); no bridge → `intellij-backend ssh-agent start` once, never again after a failure | yes (no start) |
| [364](https://github.com/safeuq/ideate-editor/issues/364) | `AndroidWindowsTest.mainActivityIsSingleTask` | yes (no `launchMode`) |

The link line: ktfmt (spotless) joins a KDoc's first lines into one paragraph, so the `Bug:` line is followed by an empty `*` line to stay on its own. `TestLinksTest` should accept that form.

## Addendum (2026-12-14, 09:41 IST): where the UI tests live

Most composables the step 3 fixes touched are `internal` to the compose module (`SshPage`, `ConnectStyles`, `StartProgress`'s helpers). A test in `desktop/src/test` cannot see them. So compose's jvmTest now has the same UI-test dependencies as the desktop module: `libs.compose.ui.test`, plus `org.jetbrains.compose.desktop:desktop-jvm-<os>-<arch>` for Skia (what `compose.desktop.currentOs` gives the desktop module). With them, the UI tests use `runDesktopComposeUiTest` in `compose/src/jvmTest`, next to the code they test, and the link guard test already scans that folder. `desktop/src/test` stays for what needs the desktop app itself (windows, the agent, Lux painting).

First batch:

| Bug | Test |
|---|---|
| 158 | `EmptySshPageTest.anEmptyPageHasOneButton` |
| 159 | `EmptySshPageTest.theTwoLinesHaveNoGap` |
| 163 | `EmptySshPageTest.newProjectIs26DpBelowTheText` |
| 62 | `StartProgressTest.aNarrowPopupCancelsWithTheRoundCross` |
| 63 | `StartProgressTest.theCrossDoesNotMakeThePopupTaller` (without the fix: 66 dp instead of 46) |

Each one failed with its own fix undone in today's code, and passed with the fix restored.

## Addendum 2026-12-14 09:44 IST: emulator tests for 45 and 46

`android/src/androidTest/.../SoftKeyboardTest.kt` (Compose `createComposeRule`, a box with `editorTextInput` and focus): keyboard shows, Back (45) or Escape (46) hides it, a tap must bring it back. Not part of the normal run: `ANDROID_SERIAL=<emulator> ./gradlew :android:connectedDebugAndroidTest`, after `adb shell settings put secure show_ime_with_hard_keyboard 1` (an emulator has a hardware keyboard, so no soft keyboard shows otherwise). Checked on `Pixel_3a_API_34_runtime` started with `-read-only -no-window`: both pass, both fail with the tap branch of `EditorTextInputNode.onPointerEvent` turned off ("keyboard not shown after tapping the editor").
## Addendum (2026-12-14, 09:50 IST): shared UI test setup, second batch

Shared setup for Compose UI tests is in `compose/src/jvmTest/kotlin/io/github/safeuq/ideate/client/testing/UiTestSupport.kt`. Use it instead of writing another wrapper:

- `showUi(width, height, content, check)`: `runDesktopComposeUiTest` with every icon a red square, waits for idle, then runs `check`.
- `testFonts`: `ClientFonts(FontFamily.Monospace, FontFamily.SansSerif)`.
- `boundsOfText(text)` and `boundsOfTag(tag)`: a node's bounds in dp.

`showUi` also turns off coroutines-test's `catchNonTestRelatedExceptions`. Without that, a UI test failed with `UncaughtExceptionsBeforeTest` whenever a kernel test had run before it: fleet's `RpcClient` and `Transactor` coroutines throw `NoSuchMethodError: SendChannel.close$default` against coroutines 1.9.0. Once the first UI test has run, coroutines-test collects every uncaught exception in the JVM. The switch is internal in 1.9.0, so it is set through its static setter. Compose jvmTest now also registers `FleetLoggerFactory` (as the desktop and Android apps do), which ends the `KLoggers` "Collection is empty" errors from the same tests.

| Bug | Test |
|---|---|
| 39 | `SplitPaneTouchTest.aPressWidensTheGapBeforeTheFingerMoves` |
| 38 | `SplitPaneTouchTest.aFingerDragKeepsTheGapAt12Dp` |
| 73 | `TouchMenuRowsTest.aLongPressMenuHas24DpRows` (without the fix: 40 dp) |
| 118 | `PopupWidthTest.aListPopupFitsItsRows` |

Each one failed with its own fix undone, and passed with the fix restored.


## Addendum 2026-12-14 09:51 IST: 26 and 56 on the fake backend, not a live backend

Both fixes are in `LuxDialogs`, which the fake backend (`compose/src/jvmTest/.../testing/FakeBackend.kt`) runs through the real `createModels`, so they are fake-backend tests and need no live backend: `compose/src/jvmTest/.../session/LuxDialogsTest.kt`. The new scene `IProtocol.showLuxDialog(id, preferred)` in `testing/BackendScenes.kt` shows an `LxDialog`; use it for any other Lux dialog test.

| Issue | Test | Fails without the fix |
|---|---|---|
| 56 | `aDialogFollowsEveryPreferredSize`: 555 × 158, then 555 × 389 after showing | "expected (555, 389) but was (555, 158)" with `fit()` keeping the first size |
| 26 | `aDialogTakesItsPositionAndTextFocus`: position (282, 242); `acceptsText` follows `inputLocation` | "(0, 242)" without the position advise; "expected true" without the `inputLocation` advise |

Not covered: 26's popup leaving the focus with its dialog. The backend's popups are a window class the client does not have, so they arrive as `LxWindow_Unknown`, which the fake backend cannot send without hand-written bytes.

## Addendum 2026-12-14 (intellij-head): simple tests to qwen, complex to the other sessions

The user decided (2026-12-14): from the next test on, simple tests go to qwen and complex tests to intellij-android-ui and intellij-android. qwen gets a complex test only when no simple ones are left.

| Session | Remaining work |
|---|---|
| qwen | step 1 batches 1–10 (linking); the 28 easy tests; moved from intellij-android-ui: 8 (stripe button colour), 33 (toolbar dropdown box), 148 and 149 (popup texts), 75 (pointer icon per area, via hover), 120 (window appearance when unfocused), 140 (AWT window background) |
| intellij-android-ui | 165, 64, 145 (connection flow); screenshot tests 19, 20, 80, 81, 104, 125, 164, 282; FakeBackend-scene tests 16, 37, 44, 57, 68, 79, 109, 201, 204, 205, 209 |
| intellij-android | 82, 69, 70, 4; then a share of intellij-android-ui's complex list, split between them |

## Addendum 2026-12-14 09:58 IST: 70 as a UI test, 82 has no failing test

| Issue | Test | Without the fix |
|---|---|---|
| 70 | `compose/src/jvmTest/.../ui/lux/LuxPaneRepaintTest`: `LuxPaneView` on a fake-backend session (through `showUi`); the panel goes from 300 to 360 wide, and `onRepaint` must run once for each new bitmap | fails at the first check, "expected 1 but was 0", with `LaunchedEffect(bitmap) { onNewBitmap?.invoke() }` removed from `rememberLuxFrame` |
| 82 | none | A `showUi` test that drew "b" under the focused cursor, then as a run of its own, passed with e2452d1 undone too. On Compose Multiplatform 1.13.0, a `TextMeasurer` cache hit still shares the old paragraph (`multiParagraph` is the same object), but its `layoutInput.style.color` is the new color, and `drawText` paints in that color. So the bug cannot come back on this Compose version, and a test cannot fail first. If Compose is downgraded, write the test then: frame 1 is `TerminalRun(0, 2, "ab")` with the cursor at column 1, and frame 2 is `TerminalRun(0, 1, "b")` with the cursor at column 5. |

Live tests for 70 and 82 are not needed.

## Addendum 2026-12-14 10:01 IST: 69 on the fake backend

`compose/src/jvmTest/.../session/WelcomePaneTest.kt` guards 69 without a live backend. The new shared scene `IProtocol.showLuxPane(solution, luxId)` in `testing/BackendScenes.kt` gives the solution's Project window a default `RdProjectViewBePane` ("Projects and Files") whose control is a `BeneluxView` of an `LxPanel`. The test checks that the pane is the current one and that `projectViews.panel` is that panel.

| Part of the fix undone | Failure |
|---|---|
| `is BeneluxView -> showPanel(…)` in `ProjectViewPanes.showTree` | "no panel for the welcome pane" |
| the switch to a default pane in `ProjectViewPanes.bind` | "expected Projects and Files but was null" |

Not covered by a test: 69's other two commits. b8b0109 is the choice in a backend list popup running its action, and 87c408e is `closeRequested` handing over to a project opened in This Window.

## Addendum 2026-12-14 10:03 IST: 4 in SshSessionTest

`SshSessionTest.aHostKeyAnswerAfter30SecondsIsWaitedFor` guards the key-exchange timeout from 32b2677. Its host key check answers "no" after 35 s, so the connection must end with `HOST_KEY_NOT_VERIFIABLE`, not with SSHJ's timeout. It stops before any log-in, so any SSH server will do. It ran against this Mac's Remote Login:

`IDEATE_SSH_TEST_HOST=127.0.0.1 IDEATE_SSH_TEST_PORT=22 IDEATE_SSH_TEST_USER=$(whoami) ./gradlew :compose:jvmTest --tests '*SshSessionTest.aHostKey*'` (about 40 s).

It also runs against the `ideate-sshd` container, like the other tests in the class. With the transport timeout kept at 30 s during the key exchange, it fails with "Timeout expired: 30000 MILLISECONDS".

Not covered: 4's host key question shown as a message dialog above the Connect dialog (`MessageDialog`, a UI test), and the end-to-end project open.

## Addendum (2026-12-14, 10:04 IST): screenshot tests

`assertScreenshot(name, node = onRoot())` in `testing/UiTestSupport.kt` compares a node's pixels with `compose/src/jvmTest/resources/screenshots/<name>.png`. A pixel differs when a channel is more than 8 apart, and at most 0.1 % of the pixels may differ. On a mismatch the actual image goes to `compose/build/screenshots/<name>.png`. `./gradlew :compose:jvmTest -PrecordScreenshots=true --tests '*<Test>*'` writes the stored image instead; look at it before committing. A dialog is its own root: pass `onAllNodes(isRoot())[1]`. Infinite transitions don't advance under the test clock, so an animation is checked on its first frame only.

| Bug | Test | Without the fix |
|---|---|---|
| 164 | `DialogScreenshotTest.aDialogHasATitleBarAndTwoLines` | no line above the buttons: 3320 pixels differ |
| 20 | `ProgressBarScreenshotTest.theIndeterminateBarIsIntellijs` | a plain fill: 1092 pixels differ |
| 104 | `SplitLineScreenshotTest.aOnePixelSplitPaintsItsLine` | no line: 120 pixels differ |

## Addendum (2026-12-14, 10:10 IST): screenshot tests, second batch

| Bug | Test | Without the fix |
|---|---|---|
| 19 | `TreeBandScreenshotTest.theSelectionBandScrollsWithTheRow` | band stops at 0 with a rounded corner: 14 pixels differ (the test allows none) |
| 125 | same test | band's right end stays at the panel: 251 pixels differ |
| 282 | `CommitTreeScreenshotTest.commitRowsHaveTheClientsCheckBoxes` | 16 dp box, icon 20 dp after it: 1472 pixels differ |
| 80 | `UnderTabsBorderTest.tabsShowTheLine` (existing; KDoc added) | no line under the tab row: fails |
| 81 | `UnderTabsBorderTest.stickyLinesHideIt` (existing; KDoc added) | line kept over sticky lines: fails |

Not covered: 80's other half, the footer line drawn as the gutter's (`EditorBorder` instead of a 1 dp Box). At the test's density the two paint the same pixels.

Tests show icons as red squares (`showUi`'s `IconProvider`), so tree screenshots check where things are, not how the icons look.
## Addendum 2026-12-14 10:12 IST: 209, 205 and 204 on the fake backend

`compose/src/jvmTest/.../session/DiffTabTest.kt`. New shared scenes in `testing/BackendScenes.kt`:

| Scene | What the backend does |
|---|---|
| `showDiffTab(compositeId, content)` | a composite whose only editor is a `DiffBeFileEditorModel` with `content` (Show Diff) |
| `diffGrid(controls…)`, `diffGridItems(controls…)` | a `BeGrid` holding the toolbar and viewer; new `items` is a viewer switch |
| `sideBySideViewer(left, right)`, `unifiedViewer(control)` | the viewers, built with `ActionReferenceModel` and an empty `DiffExtensionData` |
| `addLuxPanel(luxId)` | a backend-painted `LxPanel`; `showLuxPane` now uses it |

| Test | Fix undone | Failure |
|---|---|---|
| 209 `switchingToUnifiedRedrawsTheTab` | the `grid.items.change` watch in `openDiff` | "expected [kernel:diff-unified] but was [kernel:diff-left, kernel:diff-right]" |
| 205 `theDiffTabTakesTheBackendsToolbar` | the `DiffViewerTree.luxView` block in `refresh` | "toolbar Lux id expected 4 but was null" |
| 204 `aPaneTitleInsideAGridBagPanelIsShown` (calls `DiffViewerTree.read` directly) | the `BeGridBagLayoutPanel` branch in `walk` | "expected [a1b2c3 Main.java, Main.java] but was [, ]" |

Not covered: 204's main part, early patches replayed into a diff side's session no longer pushing its highlights past the end of the text. That test needs a scene where the backend fills the side's client-made markup model (`MarkupTextControlExtension.markup`) with highlighters before the viewer claims the control. No such scene exists yet.

## Addendum 2026-12-14 10:14 IST: 201 and 68 in ProjectTreeGesturesTest

`compose/src/jvmTest/.../ui/ProjectTreeGesturesTest.kt` runs `ProjectTreeView` through `showUi`; no backend.

| Test | Fix undone | Failure |
|---|---|---|
| 201 `aDoubleClickOnAFileRowRunsItsOwnAction` | `onDoubleClick` for rows without children (back to `openOrToggle`) | "double clicked expected [2] but was []" |
| 68 `aSwipeThatStartsOnARowSelectsNothing` | `onPress` without `tryAwaitRelease` (select on touch-down) | "only the tap selects expected [1] but was [1, 2]" |

The swipe is an 80 px drag from the row's middle. `swipeUp()` stays inside the 24 dp row, under the touch slop, so it is a tap and the test passed even with the fix undone.

Not covered:
- 201's `changesShowDiff` running `Diff.ShowDiff` with `CHANGES_VIEW_SELECTION`: it needs a scene for the backend's action system.
- 68's phone pager asking only the panel under the finger (`SidewaysScroll.bounds`).
- 68's Structure hiding 30 s after its file's tab closes.

## Addendum 2026-12-14 10:17 IST: 44 and 16 in EditorLookupTest

`compose/src/jvmTest/.../ui/EditorLookupTest.kt` runs `EditorView` through `showUi` with a completion popup (`Lookup`) and records what `EditorActions` receives; no backend. The 44 test takes the soft keyboard's target through `LocalEditorTextInput` and sends `KeyboardText.commit("\n")`, as Gboard does.

| Test | Fix undone | Failure |
|---|---|---|
| 44 `theSoftKeyboardsEnterTakesTheSelectedSuggestion` | `enter()` without the `currentLookup` branch | "expected [lookup ACCEPT] but was [key ENTER]" |
| 16 `theCompletionPopupClosesWhenTheEditorLosesFocus` | the `LaunchedEffect(focused)` that cancels the lookup | "expected [lookup CANCEL] but was []" |

Not covered: 16's Gboard Paste check (`performContextMenuAction`), which is Android only.

## Addendum 2026-12-14 10:25 IST: phone-screen tests (37, 57, 79); 109 not covered

`ui/PhoneScreenTest.kt` renders `ClientScreen` at 411 × 800 dp over a FakeBackend session. Each test fails with its fix undone.

| Issue | Test | Fix undone for the check | Failure seen |
|---|---|---|---|
| 37 | `aLoneIslandAtRestIsFlushAndSquare` | `LocalIslandRadius provides Islands.islandRadius` | the island is `(1, 33, 410, 741)` with 8 dp corners |
| 57 | `theSelectedTabScrollsIntoView` | the selected-tab `LaunchedEffect` skipped | the row did not scroll to the selected last tab |
| 79 | `theBreadcrumbsAreTheEditorsFooter` | `breadcrumbsFooter = false` | no "Crumb.java" node under the editor |

New shared scenes in `testing/BackendScenes.kt`:

- `IProtocol.expectEditorSchemes()` runs before the session starts, and `IProtocol.sendEditorSchemes()` runs after it. They send "Darcula" (TEXT only) and an empty "Islands Dark". Without schemes the editor stays on "Connecting…". The backend has to create the `highlighterRegistrationHostModel` extension first, or else the registry the client sets is lost.
- `answerBreadcrumbs(solution, "demo", "Crumb.java")` answers `getNavBarElements`.

Not covered: 109. A sideways swipe after the last tab closes still turns to the Project page even with both parts of the fix undone (the `tabRow` reset on dispose and `scroll.fit(0f, 0f)` in EditorView). The test pager doesn't reproduce the stale scroll, so the test was dropped.


## Addendum (2026-12-14, 10:25 IST): simple tests moved from qwen, first two batches

| Bug | Test | Without the fix |
|---|---|---|
| 117 | `StrokeIconTest.aTintedButtonAsksForTheStrokeVariant` | only `run.svg` is asked for |
| 119 | `BackendPopupRowTest.aLabelsIconIsTheRowsIcon` | row icon null |
| 130 | `ProjectTabScreenshotTest.theSelectedTabHasTheIslandsCorners` | 5 dp corners: 73 pixels differ |
| 353 | `ProjectGradientTest.theCentreIsBlendedAsTheClientDoes` | lerp: 41, 84, 147 instead of 41, 88, 157 |
| 103 | `RestoredScrollTest.aRestoredScrollStartsOnAWholeLine` (`restoredScroll` pulled out of EditorView) | row 27 at offset 4 instead of 0 |
| 183 | `ActionSearchTest.\`an exact name comes before names that only start with it\`` (existing; KDoc added) | ReformatCode before Format |
| 148 | `ConnectingUntilAcceptedTest.theHandshakePopupIsNamedAsTheClients` | no title |
| 149 | `ProgressPopupTextTest.theConnectingPopupNamesNoProject` | "Connecting to alpha" |
| 18, 24 | `HostKeyQuestionTest.theHostKeyQuestionHasGatewaysTitle`, `HostKeyFingerprintTest.aHostKeyIsNamedAsGatewayDoes` | title "SSH"; `SHA256:…` fingerprint |
| 13 | `SshTakeOverTest.aRunningBackendWithAnotherClientAsksFirst` (`otherClientConnected` pulled out of SshController) | no question |
| 147 | `ThisDevicePageTest.thisComputersProjectsShow` | this computer stays CONNECTING with no projects |

Not covered:
- 103's other half: the file a history reconnect opens gets its saved caret. That needs a session with saved editors (a FakeBackend scene).
- 83 and 144: edda9fa (144) removed the open-port rows, and 83's fix was inside that code. Nothing is left to test.
- 18: the key type text (`ssh-rsa` rather than `RSA`) is built in SshController's private host key check. Only the fingerprint is tested.

Shared: `testSshActions` in `connect/ConnectScreenSupport.kt`, and `MemorySecrets` in `testing/MemorySecrets.kt`. The SSH page's dialogs, progress and question are drawn by `SshOverlays`, not `SshPage`. Issue 367 came from testing `SshPage` and was closed as not a bug.

## Addendum (2026-12-14, 10:30 IST): simple tests, third batch

| Bug | Test | Without the fix |
|---|---|---|
| 8 | `StripeLookTest.islandsDark`, `highContrast` (existing; KDocs added) | an open, unfocused button gets the focused blue |
| 33 | `ToolbarDropdownScreenshotTest.aHoveredDropdownHasIntelliJsBox` | no hover fill: 1240 pixels differ |
| 75 | `EditorPointerIconTest.eachAreaHasIntelliJsPointer` (`editorPointerIcon` pulled out of EditorView) | the arrow over the text |
| 120 | `WindowAppearanceTest.theWindowsAppearanceFollowsTheTheme` (desktop; `decorateWindowHeader` now internal) | no `apple.awt.windowAppearance` |
| 140 | `WindowAppearanceTest.theAwtWindowHasTheThemesBackground` (desktop; `paintWindowBackground` pulled out of IdeateWindow) | the AWT window stays #EEEEEE |
| 220, 288 | `DataFolderTest.aGivenDataFolderIsUsed` (desktop; `dataFolder` pulled out of main) | `-Dideate.data` ignored, always ~/.ideate |

Not covered:
- 8: the hash head listed (6d52c3e) is the link and avatar commit. The stripe colours are tested in `stripeLook` itself.
- 220/288: the Gradle run tasks' default folders under build/ (desktop/build.gradle.kts). Only the Main.kt half is tested.
- 120: `apple.awt.application.appearance=system` at the top of main.
## Addendum 2026-12-14 10:33 IST: 206, 187 and 161 on the fake backend

Each test fails with its fix undone.

| Issue | Test | Fix undone for the check | Failure seen |
|---|---|---|---|
| 206 | `session/BreadcrumbsTest.anEmptyAnswerKeepsTheCrumbs` | Breadcrumbs publishes an empty answer | crumbs `[]` instead of `[demo, Main.java]` |
| 187 | `session/FileTabTest.aTabOpenedAfterTheDiffGetsTheText` | `diffCameFirst = false` | the tab has no text |
| 161 | `session/RunWidgetTest.theWidgetAsksAgainWhenTheEditorArrives` | no `runToolbar?.refresh()` when the composite's model arrives | run widget asks: 2 before the editor, 2 after |

New shared scenes in `testing/BackendScenes.kt`:

- `addTextControl(document, project, name, kind)` adds a second text control.
- `openDocument(..., kind)` takes a control kind; `Diff` gives a document with no tab.
- `answerFileOpen(project, path, backendId, index)` answers `findFile` and `requestComposite`, so `session.open(path)` gets a composite.

Not covered:

- 206's other half: the crumbs follow the file tab while the commit box has the focus. That needs an embedded editor with the focus.
- 187's "a diff control on an open file leaves the tab alone". That test passed with the guard removed, because a diff control now waits for its viewer either way.

## Addendum 2026-12-14 10:39 IST: 131, 105, 51 and 67; 128 already has a test

Each test fails with its fix undone.

| Issue | Test | Fix undone for the check | Failure seen |
|---|---|---|---|
| 131 | `session/FakeBackendTest.aClosedProjectsSessionIsNotUsedAgain` | no `projectClosed = true` | alpha's session still counts as open |
| 105 | `session/BackendToolWindowTest.theBackendHidingAShownWindowHidesIt` | only Active asks to show, Hidden asks nothing | `showRequest` null |
| 51 | `session/WrappedIconTest.aWrappedIconShowsTheIconInside` | no `IconWithOverlayModel` case | `[]` instead of the Problems icon |
| 67 | `session/ProjectTreeHeaderTest.expandSelectedOpensFoldersAsTheyArrive` | rows arriving under Expand Selected don't open | expanded `[1, 2]` instead of `[1, 2, 3]` |

128 already has a test: `FakeBackendTest.twoProjectsOnOneConnectionBothMakeTheirModels`. It only needs its Bug link (step 1).

New scenes in `testing/BackendScenes.kt`:

- `addToolWindow(solution, id)` registers a tool window in `toolWindowModel.availableToolWindows`.
- `addProjectPane(solution, rows, children)` and `projectRow(parentId, text, folder)` make a Project pane whose `expand` adds the child rows.

Not covered:

- 51's placeholder text: the "Tool window not implemented" text was removed later (105).
- 131's ConnectController half, which makes a new session for a reopened project.

## Addendum 2026-12-14 10:45 IST: 128 linked; 200, 71 and 180

Each test fails with its fix undone.

| Issue | Test | Fix undone for the check | Failure seen |
|---|---|---|---|
| 128 | `session/FakeBackendTest.twoProjectsOnOneConnectionBothMakeTheirModels` (existing, Bug link added) | the second session opens its own connection instead of `sharedConnection.attach` | `ConnectException: Connection refused` |
| 200 | `ui/ProjectTreeGesturesTest.aLongPressSelectsTheRowBeforeTheMenu` | no `onSelect(node)` before `menu(node)` | `[menu 2]` instead of `[select 2, menu 2]` |
| 71 | `session/BackendPopupPlaceTest.aPopupOpensWhereTheBackendPlacedIt` | `anchorOf` returns null for a Lux point | anchor `null` instead of `(57, 191)` |
| 180 | `session/BackendPopupPlaceTest.aBackendMenuFromAPanelOpensWhereTheBackendPlacedIt` | no `anchorOf` fallback for a backend menu | anchor `null` |

`tests-without-links.txt` no longer lists `FakeBackendTest.kt`.

New scene in `testing/BackendScenes.kt`: `showBackendPopup(id, project, content, position)` puts a `DefaultPopupContent` popup in `activePopups`. The test fires its `loaded` after a settle.

Not covered: 200's session half, the `ChangesViewPopupMenuShared` request. The changes list comes over the Fleet kernel, which the fake backend doesn't serve.

## Addendum 2026-12-14 10:49 IST: 181, 25 and 28

Each test fails with its fix undone.

| Issue | Test | Fix undone for the check | Failure seen |
|---|---|---|---|
| 181 | `session/BackendMenuContextTest.aMenuInAToolWindowPanelSendsThePanelsContext` | no `BeContextIdTimestampModel` for the panel | context ids `[]` instead of `[42]` |
| 25 | `session/BackendPopupContentTest.aNamePopupShowsItsFieldAndItsHint` | the field left out; then the Lux hint left out | `[PopupLux]`; then `[PopupTextField]` |
| 28 | `session/BackendPopupContentTest.theJavaClassKindsShowAsAList` | the `BeTreeGrid` list left out | no `PopupList` |

This completes the 14 fake-backend tests from the step 2 table. Not covered: 109 (the test passed with its fix undone) and 200's session half (the changes list comes over the Fleet kernel).

## Addendum (2026-12-14, 11:11 IST): step 1, batch 6 linked

Each row names how its tests were shown to guard the fix:

- **main-undo:** the fix's production lines were undone on today's main and the tests failed.
- **born-in-fix (main):** undoing the fix on main leaves the production code compiling, but the tests call a function the fix created, so they can't compile.
- **parent:** the fix no longer undoes cleanly on main (later commits built on it). The tests were run on the fix's parent commit with the fix's own test files added. In every batch 6 row of this kind the tests then call a function or field the fix created, so they can't compile there. The test on main was compared with its version in the fix commit; changes are listed below.

| Bug | Method | Tests linked |
|---|---|---|
| 196 | parent | `JetBrainsWorkspaceTest` (readsLigaturesForTheEditorAndTheTerminalSeparately, readsTerminalColumnSpacing, readsLineNumberFontSizeDelta), `IslandsTest.ligatureFeaturesFollowTheSetting`, `JetBrainsWorkspaceConsoleLigaturesTest` (all 4), `ConsoleLigaturesTest.aConsoleTakesTheConsoleFlag`, `CellMetricsWidthsTest.spreadsTheCellByTheColumnSpacing`, `ConsoleFontTest.lineNumberFontSizeTakesTheDelta` |
| 197 | born-in-fix (main) | `PaneAreaTest` (all 6) |
| 198 | parent | `ChangesViewClientTest.aGroupWithSomeFilesTickedIsPartlyCheckedAndTheSelectedPathIsTheSelectedRow` |
| 199 | parent | `ChangesViewClientTest.theSelectionIsSentAsJetBrainsClientsChangesViewSelection` |
| 202 | parent | `DiffMarksTest` (7 tests) |
| 203 | parent | `DiffGeometryTest` (all 4) |
| 207 | parent | `DiffMarksTest.unifiedBlockColourFollowsItsBackgroundType` |
| 208 | born-in-fix (main) | `OpensFileTabTest` (only an EditorTab control makes a file tab) |
| 210 | parent | `UnifiedLineNumbersTest` (both) |
| 211 | main-undo | `EditRetryTest.aCaretMovedWhileTakingTheBackendsStateIsCounted` |
| 213 | parent | `ActionFooterTextTest` (all 3) |
| 214 | parent | `ToolbarOverflowTest` (hidesWhatDoesNotFit, lastNeedsNoReserve, nothingFits) |
| 215 | parent | `ThemeNumbersTest` (readsIslandsDarkNumbers, darculaKeepsTheOldTabHeight) |
| 218 | parent | `ThemeNumbersTest.insetsFallBackToTheDefaultWhenTheKeyIsMissing` |
| 223 | main-undo | `TwoCompositesTest.theNewestCompositeIsUsedAndActionsAreNotHeld`, `FakeBackendTest.aSecondCompositeForOneFileIsUsed`. Undo used: `recordComposite` keeps the first composite again (`putIfAbsent`, as before the fix); both tests fail. |
| 224 | parent | `LogFileTest` (all 3) |

Tests changed since the fix (they still check the same thing):

- 215: both tests now run inside `inDensity(UiDensity.NORMAL)`. The numbers they assert are the same.
- 218: the Darcula half used to assert `DARCULA.insets(...) ?: listOf(6, 20, 6, 20)` equals the default; it now asserts `DARCULA.insets(...)` is null. Both say Darcula has no such key, so the caller's default applies.
- 223: `FakeBackendTest.aSecondCompositeForOneFileIsUsed` now gets the editor ids through the shared `namedEditorIds(requests)` helper instead of its own chain. Same assertion.

Tested in compose-control: 216 (`AgentCursorLookTest`).

Not covered: 217 (the agent cursor hides when idle), 219 (no glide to the same point), 221 (click first). Their fixes have no test here or in compose-control.

`tests-without-links.txt` loses 11 files that are now fully linked.

## Addendum (2026-12-14, 11:20 IST): step 1, batch 7 linked

Methods as in the batch 6 addendum. Where the main undo was only partial (one of the fix's files no longer reversed on main), the tests that still compiled and passed prove nothing; those tests were checked on the fix's parent instead, and the row names both methods.

| Bug | Method | Tests linked |
|---|---|---|
| 225 | parent | `SecondProjectSessionTest.everyProjectSessionOnOneConnectionAdvisesActionRegistrations`, `StripeLookTest` (all 3), `IslandsTest.selectedEditorTabFollowsFocus`, `IslandsFromThemeTest` (High Contrast has square touching islands…, isIslands follows the merged Islands key), `LafManagerTest` (findTheme finds all 8 themes…). The last three failed on the parent; the rest can't compile there. |
| 226 | main-undo | `ThemeNumbersTest.compactDensityReadsTheCompactKeyFirst` |
| 227 | born-in-fix (main) | `UiDensitySourceTest` (both) |
| 228 | parent | `StartStepTest.failedStepSetsStartFailure` |
| 229 | parent | `IdeateBundleTest` (fillsMessageFormatParameters, missingKeyThrowsNamingTheKey) |
| 230, 231 | parent (same commit, d2a4e34) | `PopupWindowTest.cascadeSubmenuSurvivesRebuiltEntries` (fails on the parent) |
| 233 | parent | `PopupWindowTest.leftClosesCascadeAndRightReopensIt` (fails on the parent) |
| 234 | main-undo + parent | main-undo: `FakeBackendTest` (actionsWaitForTheFileEditorId, aSecondCompositeForOneFileIsUsed; both added by this row's commits). parent: `PopupWindowTest` (choosingGivesTheKeysBackToTheField, escapeGivesTheKeysBackToTheField fail on the parent; dd605fd's `ClientScreen.kt` and `IconButton.kt` no longer reverse on main). |
| 235 | born-in-fix (main) | `TextToggleMnemonicTest` (both; the fix made the `mnemonic` helper's target) |
| 236 | born-in-fix (main) | `HeaderAndIconButtonFocusTest` (header press makes the window active) |
| 237 | born-in-fix (main) | `HeaderAndIconButtonFocusTest` (tab reaches a focusable icon button) |
| 238 | parent | `FocusBackToEditorTest` (all 3). On main the undo of `ClientScreen.kt` fails, so they still compile and pass there. |
| 239 | born-in-fix (main) + main-undo + parent | born-in-fix: `ShownProjectClosedTest` (both). main-undo: `ShortcutAnswerTest.anEditorWithoutBackendActionsAnswersAtOnce`. parent: `ShortcutAnswerTest.aSessionNotConnectedAnswersAtOnce` (fails), `StoppedSchedulerTest.anActionAfterTheSessionStoppedIsDroppedAndLogged` (can't compile). |
| 240 | born-in-fix (main) | `UndoAvailableTest` (theCommitMessageBoxRunsTheBackendAction, aGuessedTabIdRunsTheBackendActionUntilTheRealIdArrives, redoIsOfferedOnTheBackendActionPath). 6b2e266's `noFileEditorIdRunsTheBackendAction` no longer exists; 3357f8a replaced it. |
| 245 | parent | `JetBrainsWorkspaceTest.problemsOptionsRoundTripKeepsTheRest` (main undo of `JetBrainsWorkspace.kt` fails) |
| 246 | born-in-fix (main) + parent | born-in-fix: `ToolbarOverflowTest.popupPositionRightAlignsForRightSide`. parent: the other 3 (3f9a439, shared with 214). |
| 266 | main-undo + parent | main-undo: `SavedLayoutTest.aMovedWindowIsSavedAtItsNewPlace`. parent: `StretchTest.aStretchMovesTheSideAndStopsShortOfTheEdge` (96d6888's `ToolWindows.kt` no longer reverses on main). |
| 269 | parent | `ActionMenusTest.aMenuTheBackendSentIsPublishedWithoutAskingForItsGroup`, `DiffPairingTest` (all 3; a40c41e is shared with 188) |
| 274 | parent | `ActionNameMatchTest` (both), `ActionFooterTextTest` (all 3; 36bd9d6 is shared with 213) |

Tests changed since the fix (they still check the same thing):

- 225: `IslandsTest.selectedEditorTabFollowsFocus` now gets the colours from `Islands.headerTabColors(selected = true, active = focused, hovered = false)` instead of `editorTabSelectedColors(focused)`; the asserted colours are the same. `IslandsFromThemeTest` (High Contrast…) now checks six values per island instead of five, Islands Dark's tab height is 41 dp instead of 40, and Islands Light is checked too. It still asserts square touching islands for High Contrast and round ones for Islands.
- 230, 231, 233: the `PopupWindowTest` steps now run inside `stepWithFocusRetry`; same assertions.
- 234: `FakeBackendTest.aSecondCompositeForOneFileIsUsed` uses the shared `namedEditorIds` helper (as in batch 6).

Not covered: none in batch 7.

`tests-without-links.txt` loses 14 files that are now fully linked.

## Addendum 2026-12-14 11:23 IST: step 1, batches 4 and 5 linked

Method per row: **main-undo** (the fix's production lines reversed on today's main, test fails), **parent** (the fix commit's test files run at the fix's parent, test fails), **born-in-fix** (the test calls a function, type or parameter the fix created, so at the parent it has a compile error inside the test itself; counted as failing). A born-in-fix test was linked only when a compile error falls inside it, or inside a helper it calls that uses the new symbol. "Test file changed on main" means the test file differs between the fix commit and main.

| Bug | Tests linked | Method | Test file changed on main |
|---|---|---|---|
| 124 | 4 | born-in-fix | yes |
| 126 | 1 | born-in-fix | yes |
| 127 | 1 | main-undo | yes |
| 129 | 1 | born-in-fix | yes |
| 132 | 1 | main-undo | no |
| 134 | 3 | born-in-fix | no |
| 146 | 11 | born-in-fix, parent | yes |
| 150 | 1 | born-in-fix | yes |
| 151 | 7 | born-in-fix | no |
| 153 | 3 | born-in-fix | yes |
| 154 | 4 | born-in-fix | no |
| 155 | 3 | born-in-fix | no |
| 156 | 1 | born-in-fix | yes |
| 157 | 2 | born-in-fix | no |
| 160 | 1 | parent | yes |
| 166 | 12 | born-in-fix | yes |
| 167 | 1 | born-in-fix | yes |
| 168 | 6 | born-in-fix | yes |
| 169 | 3 | born-in-fix | no |
| 170 | 3 | born-in-fix | no |
| 171 | 6 | born-in-fix | yes |
| 172 | 18 | born-in-fix, parent | yes |
| 173 | 4 | born-in-fix | yes |
| 174 | 1 | born-in-fix | no |
| 175 | 1 | born-in-fix | no |
| 176 | 1 | born-in-fix | no |
| 177 | 1 | born-in-fix | no |
| 178 | 1 | main-undo | no |
| 179 | 1 | main-undo | no |
| 184 | 1 | parent | yes |
| 186 | 1 | born-in-fix (main-undo does not compile) | yes |
| 190 | 6 | born-in-fix | no |
| 191 | 1 | born-in-fix | yes |
| 192 | 1 | born-in-fix | no |
| 193 | 5 | born-in-fix | yes |
| 194 | 10 | born-in-fix | yes |
| 195 | 1 | born-in-fix | no |

Tests that carry two Bug lines are shared by two rows whose fix is the same commit: 166 and 167 (`aeda4e6`), 169 and 170 (`29f61f7`), 178 and 179 (`265e9a2`), 192 and 195 (`f167800`), 193 and 194 (`96355e1`).

Not covered, nothing linked:
- 152: `WelcomeFeatureGridTest.kt` is gone from main.
- 162: formatting only (spotlessApply); `RemoteHostTest` passes at the parent.
- 188: linked already by 0f29cf7 (with 269).

Tests a row's commits added or changed that were left unlinked:
- 160 `RemoteHostTest.launchErrorsStillFail`: passes at the parent.
- 172 `NextSideWeightsTest.aWindowWithNoSavedWidthKeepsTheCurrentOne`, `ToolWindowButtonsTest.aHiddenButtonGoesUnderMoreAndAPlacedOneOnTheBar`: gone from main (renamed or replaced; the replacements are linked).
- 169/170 `RunPopupFilterTest.withoutTheToggleAllButHiddenShow`, 192/195 `DialogLookTest` south padding, 194 desktop `UiLineBoxTest.labelKeepsComposeBox`, 150 `TermuxAgentBridgeTest.aBridgeThatCantReachTheAgentSaysHowToStartIt`: no compile error of their own at the parent, and they can't run there because other tests in the file don't compile.
- Tests a commit only edited (not added) with no compile error inside them, e.g. `JetBrainsWorkspaceTest.convertsBetweenOffsetsAndPositions`, `SearchEverywhereTest.rowsInWeightOrder`: they guard older fixes.

## Addendum (2026-12-14, 11:24 IST): step 1, batch 8 linked

Methods as in the batch 6 and 7 addenda.

| Bug | Method | Tests linked |
|---|---|---|
| 275 | parent | `SearchEverywhereTest`: anExactMatchAtTheTopGoesAboveTheFrozenRows, aTabsFirstBatchIsFrozenAtOnce (fails), aLaterRowGoesBelowTheFrozenRows, aRowReplacedBeforeItArrivesIsNotShown (fails on cd009e4's parent), allTabActionRowsGoInAmongTheBackendRowsByMatchWeight |
| 277 | parent | `DiffMarksTest.unifiedBlockColourFollowsItsBackgroundType`, `UnifiedLineNumbersTest` (both), `OpensFileTabTest` (commits shared with 207, 210, 208) |
| 281 | main-undo + parent | main-undo: `FakeBackendTest.actionsWaitForTheFileEditorId`. parent: `FileEditorIdTest` (both; `EditSession.kt` no longer reverses on main) |
| 285 | born-in-fix (main) | `PatchDocumentsTest` (both) |
| 296 | parent | `SearchEverywhereTest.lateScopesOfAClosedPopupAreDropped` (fails; `SearchEverywhere.kt` no longer reverses on main). 5dcf745's `MenuKeysTest` and `SessionSlotTest` belong to rows 133–135. |
| 299 | main-undo | `BackendUndoTest.aBackendDocumentChangeDropsTheUndoAnswer` |
| 300 | born-in-fix (main) + main-undo | `StoppedSchedulerTest.anActionThatThrowsIsDropped` (born-in-fix), `KeymapDispatcherTest.aSecondAnswerForOneActionIsIgnored` (fails) |
| 303 | parent | `UndoAvailableTest.unknownStacksFollowTheBackendsUndoUpdate` |
| 304 | parent | `ToolWindowContextTest` (all 3), `KeymapDispatcherTest.vcsPairsAreAskedInPromotedOrder` |
| 305 | parent | `SearchHeaderRowTest.headerActionsKeepTheirSizeAtPhoneWidth` |
| 308 | parent | `ProjectFailedTest.theStartFailureWaitEndsWithItsScope` (fails) |
| 309 | parent | `ClosedProjectsTest.leavingDropsTheClosedProjectMessages` (fails) |
| 310 | parent | `UndoTargetTest` (theFocusedDiffSideIsTheUndoTarget, withoutAFocusedEmbeddedEditorTheSelectedTabIs, aFocusedEmbeddedEditorGetsTheBarOutsideTheEditorArea) |
| 311 | parent | `HeldCountsTest` (both) |
| 312 | main-undo + parent | main-undo: `ShortcutAnswerTest.anEditorWithoutBackendActionsAnswersAtOnce`. parent: `ShortcutAnswerTest.aSessionNotConnectedAnswersAtOnce` (fails), `StoppedSchedulerTest.anActionAfterTheSessionStoppedIsDroppedAndLogged` (commit shared with 239) |

0951b5c is listed for 303 to 311, but its message names rows 138–141 only (bugs 311, 310, 309, 308). Each of its tests is linked to the one bug it was written for; 303, 304 and 305 get only their own commits' tests.

Tests changed since the fix (same checks):

- 275: `aRowReplacedBeforeItArrivesIsNotShown` builds its search with the shared `fakeSearch` helper instead of its own fake backend.
- 296: asserts `popup?.scopes?.get(SearchTab.TEXT)` is null instead of `popup?.textScopes` (the field was generalised per tab).
- 309: builds its controller with the shared `testConnectController()`.

Not covered:

- 295: its test (`press escape in a popup dialog dismisses it`, e5172e7) was in `ComposeWindowInputTest`, which moved to compose-control without it.
- 297: the row's only own commit, fa4828d, adds a test and no fix; feb837b and c55ba40 are other rows' fixes.
- 298: the guard 7461b5e added and its test were removed by 1175de5 when Compose 1.13.0 fixed the cause. The renamed `PopupRemovedOnResizeTest` would need Compose 1.12.2 to fail; not tried.
- 306, 307: the fixes are to the live tests themselves (skipped without a backend); there is no production fix to undo.

`tests-without-links.txt` loses the files now fully linked: ClosedProjectsTest FileEditorIdTest PatchDocumentsTest StoppedSchedulerTest ToolWindowContextTest UndoTargetTest HeldCountsTest SearchHeaderRowTest.

## Addendum (2026-12-14, 11:30 IST): step 1, batch 9 linked

Methods are as in the batch 6 to 8 addenda. Batch 10 went to intellij-android, along with my undo results for it.

| Bug | Method | Tests linked |
|---|---|---|
| 313 | parent | `MenuKeysTest`: sameLabelRowsHaveTheirOwnKeys, inPlacePathFollowsTheCurrentEntries. `Menu.kt` no longer reverses on main, so the main run proves nothing. |
| 314 | parent | `MenuKeysTest.upAndDownWrap` |
| 315 | parent | `MenuKeysTest`: enterChoosesTheSelectedRowOnlyWhileSelectable, sameLabelRowsHaveTheirOwnKeys (5ce69fe follows up rows 133 and 135) |
| 296 | parent | `SessionSlotTest.aSessionMadeAfterTheCloseIsNotKept` (row 136; missed in batch 8) |
| 316 | main-undo | `IdeateBundleTest.noCommentHoldsABundleCall` (fails) |
| 317 | parent | `ProjectFailedTest.theStartFailureWaitEndsWithTheSession` |
| 318 | parent | `ProjectFailedTest.aShownFailureSwitchesToAProjectStillOpen` |
| 319 | parent | `ProjectFailedTest.twoFailuresKeepBothMessages` |
| 322 | parent | `EditorEffectsTest.endsAreCutToWholeUnits`, `EditorLineMetricsTest`: size12IsWhatJetBrainsClientMeasured, size13 (ec3bb14; the row's other commits add no tests) |
| 326 | parent | `GutterMarkupsTest` (all 3), desktop `TrackPointerTest.pointerMoveIsTrackedInWindowDpThroughAConsumingChild` (c55ba40; ce71307 is row 155's feature that was reviewed) |
| 329 | parent | `ui/terminal/TerminalLineTest` (both) |
| 331 | parent | `FindInFilesPagingTest` (all 8), `FindRow161Test` (both) (f682cf3; 18d6649 is row 26's feature that was reviewed) |
| 335 | parent | `IslandsFromThemeTest`: the island edge is the area grown by half a unit, moved half a device px right and down (beeff6e; d2c7477 is row 179, 6773dd0 row 176) |
| 340 | born-in-fix (main) | `IslandsTest.stripeTopInsetIsOneUnit` |

For 317–319, 322, 326, 331 and 335, undoing the fix on today's main breaks production code (later code uses what the fix added), so these rows use the parent check. There, each test can't compile without the fix.

Tests changed since the fix: 329's `matchesTheClientsTerminal` now passes a density of 1 as `terminalLine`'s new second argument; the expected values are the same. The other tests apply.py flagged differ only outside the function body.

Tested in compose-control: 327 (row 163). Its test, `a press that removes the listener does not fail the release`, is in compose-control's `ComposeWindowInputTest`.

Not covered:

- 324, 328: test-only fixes (3e29c7f, 29bdfdc).
- 330: a test that failed while the screen was locked. ea748d6 is row 113's fix, and 3e29c7f changes only the test.
- 333: moving code to compose-control; there is no fix to undo.
- 334: 6773dd0's tests pass at its parent.
- 336: the Compose 1.13.0 bump. 1175de5's test passes at its parent; a run on Compose 1.12.2 was not tried (as for 298).

`tests-without-links.txt` drops the files that are now fully linked:.

## Addendum 2026-12-14 11:32 IST: step 1, batch 10 linked

Same methods as the batches 4 and 5 addendum. No commit in batch 10 is shared between rows.

| Bug | Tests linked | Method | Test file changed on main |
|---|---|---|---|
| 343 | 1 (IslandsTest.editorTabRowAndShapeFollowTheDensity) | born-in-fix (1705316; 354082b and bcdd7a2 touch no test; main-undo does not apply) | yes |
| 350 | 3 (IconJarTest) | born-in-fix for layeredPathKeepsOneLayerAsIs; parent for the two layeredSvg tests (they fail with "Required value was null" at the parent when the layeredPath test is left out) | no |
| 352 | 2 (IslandsTest selected-foreground tests) | born-in-fix | yes |
| 354 | 1 (IslandsTest.inactiveAlphaFollowsTheTheme) | born-in-fix | yes |
| 355 | 2 (EditorTabCloseButtonTest) | born-in-fix | no |
| 356 | 7 (TabOrderInsertTest) | born-in-fix | no |

Left unlinked: IslandsTest.stripeTopInsetIsOneUnit (1705316 only edited it, no compile error inside it) and IconJarTest's theme-palette test (older). EditorTabCloseButtonTest and TabOrderInsertTest are now fully linked and left tests-without-links.txt.

## Addendum 2026-12-14 11:38 IST: phase 2, the 54 files in links-phase2-android.txt

139 tests linked. Each test's issue comes from the commit that added it: the row the commit names (mapped to the issue titled "Row N:" or "N:"; row 83 is issue 175), or the issue whose status line cites that commit. Feature tests had no undo run. The bug rows were checked: 301's two ReopenLibraryTabTest tests can't compile at f24df38's parent (born-in-fix); 239's FakeBackendTest.theConnectionEndingDoesNotSwitchProjects needs the FakeBackend that 9c968fe created (born-in-fix).

Left unlinked, 80 tests: no issue found, or the test passes without its fix. By the commit that added them:

- 92d71ae (Add WorkerHost and ShellHost, picked by RemoteHosts): `RemoteHostSshTest.answersAndAgreesWithTheShell`, `RemoteHostTest.parsesAStatus`, `RemoteHostTest.aStatusFromTheStatusCommandWithoutABackendIsNotReady`, `RemoteHostTest.recentProjectsFollowGateway`, `RemoteHostTest.installedIdesDropUnknownProducts`, `RemoteHostTest.workerRepliesSkipNoiseAndThrowErrors`, `RemoteHostTest.logsDirIsGatewaysPerProjectFolder`, `RemoteHostTest.fallsBackToTheShellWithoutAWorkingWorker`, `RemoteHostTest.statusIsNullWhileTheBackendStarts`
- d74e9e6 (Show no arrow on empty folders in the folder chooser): `FolderListingTest.emptyFolderHasNoArrowBeforeItIsExpanded`, `FolderListingTest.folderWithSubFoldersHasAnArrowBeforeItIsExpanded`, `FolderListingTest.hiddenSubFoldersCountOnlyWhenHiddenFilesAreShown`, `FolderListingTest.loadedListingWinsOverTheParentsListing`, `FolderListingTest.rootKeepsItsArrowUntilLoaded`, `FolderListingTest.parsesTheListingAndSortsIgnoringCase`, `FolderListingTest.rejectsAListingInTheOldFormat`, `FolderListingTest.scriptReportsSubFoldersOfEachFolder`
- 7e5798b (Filter backend popups with IntelliJ's speed search matcher): `BackendPopupsSpeedSearchTest.speedSearchMatcherGcMatchesGetCount`, `BackendPopupsSpeedSearchTest.speedSearchMatcherBetMatchesBetaAndBetaCase`, `BackendPopupsSpeedSearchTest.speedSearchMatcherXyzDoesNotMatchBeta`, `BackendPopupsSpeedSearchTest.speedSearchMatcherBStarFindsBeta`, `BackendPopupsSpeedSearchTest.popupFiltersGetTypeWhenTypeGc`, `BackendPopupsSpeedSearchTest.popupEmptyFilterShowsAll`, `BackendPopupsSpeedSearchTest.popupShowsDetailsTextToo`
- baff9f9 (Finish completion with the selected item on . , ; = space : ( as Intel): `CompletionTest.charFilterResultIdentifierCharactersAddToPrefix`, `CompletionTest.charFilterResultFinishCharactersSelectAndFinish`, `CompletionTest.charFilterResultHyphenWithMatchesAddToPrefix`, `CompletionTest.charFilterResultHyphenWithoutMatchesHides`, `CompletionTest.charFilterResultOtherCharactersHideLookup`, `CompletionTest.aFinishCharacterInAFocusedPopupIsLeftToTheBackend`
- b64109c (Keep highlights in place when text is typed at their end): `TextEditTest.insertingAtTheEndLeavesTheRangeAlone`, `TextEditTest.insertingAtTheStartMovesTheRange`, `TextEditTest.insertingInsideGrowsTheRange`, `TextEditTest.replacingTheEndKeepsTheReplacementInside`, `TextEditTest.deletingTheWholeRangeLeavesAnEmptyRange`, `TextEditTest.anEmptyRangeAtTheInsertionPointMoves`
- be401a6 (Fix large-file scrolling, editor swipes, scroll-as-tap; add indent gui): `IndentGuidesTest.methodBodyGetsOneGuideAtTheMethodsIndent`, `IndentGuidesTest.blankLinesInsideABlockKeepItsGuide`, `IndentGuidesTest.blankRunBeforeAClosingBraceStaysInTheBlock`, `IndentGuidesTest.commentLinesCountAsBlank`, `IndentGuidesTest.tabsAdvanceToTheNextTabStop`
- f75e97b (Write shortcut text as IntelliJ's KeymapTextContext does): `KeyStrokesTest.macEnterIsReturnSymbol`, `KeyStrokesTest.macPunctuationIsTypedAsOnTheKeyboard`, `KeyStrokesTest.macKeySymbols`, `KeyStrokesTest.namedKeyCombinations`, `KeyStrokesTest.bracketsAndBackslash`
- 0e628e2 (Show ~/.ssh's public key in the New Connection dialog for the OPEN_SSH): `OpenSshPublicKeyTest.firstExistingKeyWinsAndLaterFilesAreNotRead`, `OpenSshPublicKeyTest.fallsBackToRsa`, `OpenSshPublicKeyTest.noFileOrBlankFileIsMissing`, `OpenSshPublicKeyTest.aFailedReadIsFailedWithItsMessage`, `OpenSshPublicKeyTest.missingTextSaysWhyAndWhatToDo`
- a050c15 (List every problem at the pointer in the problem hover, as IntelliJ do): `ProblemsViewTest.problemsAtShowsErrorAndWarningAtTheSameOffset`, `ProblemsViewTest.problemsAtDeduplicatesByTooltipText`, `ProblemsViewTest.problemsAtSortsSameSeverityByCaseSensitiveText`, `ProblemsViewTest.problemsAtSkipsHighlightsNotCoveringTheOffset`
- 864704b (Port IntelliJ's NaturalComparator and use it where the client does): `NaturalCompareTest.testNaturalCompareTransitivity`, `NaturalCompareTest.testNaturalCompareStability`, `NaturalCompareTest.testNaturalCompare`
- 1a7ab28 (Add a close button to each editor tab): `TabCloseTest.selectsTheLeftNeighbour`, `TabCloseTest.firstTabSelectsTheNextOne`, `TabCloseTest.lastRemainingTabSelectsNothing`
- 4fe2986 (Add the SSH layer: sessions over SSHJ, generated keys, RemoteHost): `SshSessionTest.passwordLoginRunsCommandsInTheLoginShell`, `SshSessionTest.keyFileLoginAndAGeneratedKeyWork`, `SshSessionTest.forwardReachesAPortOnTheHostsLoopback`
- 081ff82 (Show the connect screen on the desktop too): `ConnectionHistoryTest.readsHistoryWrittenByOrgJson`, `ConnectionHistoryTest.savesNewestFirstOnePerKeyAndReadsBack`
- 3ba51d8 (Add the SSH page: hosts, projects, Connect to SSH, Choose IDE and Proj): `LastActiveTest.recentTimesInMinutes`, `LastActiveTest.todayYesterdayThenTheDate`
- 016bd61 (Add a Compose client that opens a file over split mode): `FrameChannelTest.framesRoundTripThroughOneDeflateStream`, `FrameChannelTest.everyFlushEndsWithSyncMarkerAndUncompressedBytesMatchTheDoc`
- a54b5c7 (Add the code completion popup): `CompletionTest.camelHumpsMatchLikeTheRecordedPopup`, `CompletionTest.iconIdBlobHoldsTheIconPath`
- 56939e2 (Client: typing, caret and undo; gutter icons; measured look): `VersionHashesTest.documentHashesFollowTheRecordedChain`, `VersionHashesTest.caretHashesMatchTheRecordedEditorVersions`
- 31e2f5f (Add the connect screen with history and reconnecting): `ClientCertificateTest.storedIdentityDecodesToTheSameKeyAndCertificates`
- eafa065 (Problem counter, data: the document's analysis state and counts per se): `ProblemsViewTest.statusItemsCountPerSeverityMostSevereFirst`
- 4c63aed (Show IntelliJ's Project tree and a highlighting editor in the client): `ProjectTreeTest.visibleRowsFollowSortKeysAndOnlyShowChildrenOfExpandedNodes`
- 38482e5 (Connect and refresh an SSH host with one login shell each): `RemoteHostTest.picksTheWorkerInOneCallAndCallsItGatewaysWay`
- 542fc70 (passes at the parent of its fix 542fc70 (issue 160), checked in batch 4): `RemoteHostTest.launchErrorsStillFail`
- a4da982 (passes at the parent of its fix a4da982 (issue 299)): `BackendUndoTest.aPatchForAnotherDocumentKeepsIt`
## Addendum (2026-12-14, 11:40 IST): step 1, batch 3 linked

Batch 3 moved to intellij-android-ui from qwen. The methods are the same as in the batch 6 to 9 addenda. Only one row's fix still undoes cleanly on today's main (108). Every other fix either breaks production code when undone on main (later code uses what it added) or no longer reverses there, so the rest use the parent check.

| Bug | Method | Tests linked |
|---|---|---|
| 96 | born-in-fix (main) | `TerminalSessionsTest.idsAreUniquePerRun` |
| 97 | parent | `session/terminal/TerminalLineTest`: entriesBecomeOneLineWithTheirStyles, aLineLongerThanTheGridWrapsIntoRows (a0c065a; the Parameter Info commits listed for this row are row 45's feature) |
| 98 | parent | `JetBrainsWorkspaceTest` (6 tests of 38dc4c9), `OpenEditorsTest` (all 3) |
| 99 | parent | `StackedBuildTest`: stripsAreBothToolbarColumns, anyPanelWithATreeAndAConsoleOnAPhoneUpright (979922a's onlyBuildWindowWithATreeOnAPhoneUpright, renamed and widened by fc1f086) |
| 100 | parent | `JetBrainsWorkspaceTest`: keepsTheScrollUnlessGivenOne, anchorIsTheSelectionEndThatIsNotTheCaret |
| 101 | parent | `BuildToolbarCellsTest` (4 tests of c22d9a1), `StackedBuildTest.stripsAreBothToolbarColumns` (fails). 418af4a's tests pass at its parent. |
| 102 | parent | `ToolWindowButtonsTest.eachLayoutKeepsItsOwnRule` (fails) |
| 107 | parent | `BuildToolbarCellsTest.runCellsAreUnderItsToolbarRow`, `StackedBuildTest`: anyPanelWithATreeAndAConsoleOnAPhoneUpright, stripsComeFromTheBounds |
| 108 | main-undo | `StackedBuildTest.stripsComeFromTheBounds` (fails, also at the parent) |
| 111 | parent | `PannedAxesTest` (both) |
| 112 | parent | `ThemeKeysTest.refusesALineThatIsNotAColor` |
| 113 | parent | `IconJarTest` (the 4 tests of 57c694d) |
| 114 | parent | `IslandsTest.chromeColorsFollowTheTheme`, `UiDensityTest.sizesFollowTheDensity` |
| 115 | parent | `RunToolbarTest` (the 3 tests of 92634f7) |
| 116 | parent | `RunToolbarTest.aVisibleDebuggerResumeTakesRunsPlace` (fails) |
| 121 | parent | `BackendPopupRowTest`: aProjectRowHasItsNameItsPathBelowAndItsDeferredIcon (bc1f64b), aProjectRowCanCarryItsAvatar (858dad9) |
| 123 | parent | `HtmlTextTest` (all 7) |

Tests changed since the fix, beyond formatting:

- 99: `stripsAreBothToolbarColumns` now expects 33 + 8 + 32 instead of 33 + 32 (the tree's least width was added by the 2026-11-23 cell geometry spec).
- 101, 107: the console strip's cells sit 3 further right (row 108's fix), and the cells come from `buildCells` instead of the two constant lists.
- 102: `ToolWindowState.open` no longer takes the layout. The wide part still asserts both side panes and the bottom area open together (this row's fix). The phone parts now assert a later rule: windows stay open, and the screen shows one.
- 121: the path is asserted as `row.details` (`RowDetail`) instead of `row.description`.

Not covered:

- 94: the fix commit aba9315 adds no test. The row's other commits are row 47 and row 157 features.
- 110: no test.
- 122: 6cf54ad's `IslandsTest.groupHeaderKeysResolve` passes at its parent, so it is linked to issue 368 as a behaviour check (head's rule of 2026-12-14).

`tests-without-links.txt` drops the files that are now fully linked: BackendPopupRowTest OpenEditorsTest RunToolbarTest TerminalLineTest PannedAxesTest HtmlTextTest BuildToolbarCellsTest StackedBuildTest.

## Addendum (2026-12-14, 11:45 IST): step 1, corrections to 334 and 336

- 334 is covered after all. 6773dd0 put its test in a second class, `EditorTabUnderlineHeightTest`, inside `IslandsFromThemeTest.kt`. The step 1 runs picked tests by the file's name, so that class never ran. With 6773dd0's `Islands.kt` change undone on today's main, `follows the theme and density` fails ("expected: <3.0.dp> but was: <4.0.dp>"). It is now linked to 334 (main-undo). The other step 1 rows of batches 3 and 6 to 9 were checked for test files with a second class. The others (240's `UndoPathTest`, already linked; 326's `PointAnchorTest`, from row 155's feature; 307's helper class) change nothing.
- 298 and 336: `PopupRemovedOnResizeTest.aPopupRemovedByAResizeLaysOutWithoutAnError` passes without the fix, so it is linked to issue 368 as a behaviour check.

`tests-without-links.txt` drops: IslandsFromThemeTest, PopupRemovedOnResizeTest.

## Addendum 2026-12-14 11:47 IST: phase 2, the last 80 tests

Decided by intellij-head. The 78 tests with no issue link to one closed issue per adding commit, opened after the fact: 92d71ae → 369 d74e9e6 → 370 7e5798b → 371 baff9f9 → 372 b64109c → 373 be401a6 → 374 f75e97b → 375 0e628e2 → 376 a050c15 → 377 864704b → 378 1a7ab28 → 379 4fe2986 → 380 081ff82 → 381 3ba51d8 → 382 016bd61 → 383 a54b5c7 → 384 56939e2 → 385 31e2f5f → 386 eafa065 → 387 4c63aed → 388 38482e5 → 389.

RemoteHostTest.launchErrorsStillFail (160) and BackendUndoTest.aPatchForAnotherDocumentKeepsIt (299) link to issue 368 as behaviour checks: they do not fail without their fix.

Row 155 (issue 321) got the undo check: 35 of its 36 tests have a compile error inside them at their fix's parent; GutterIconsTest.theHandShowsAsInIntelliJ compiles at 22a2b5d's parent and fails there. All 36 stay linked.
## Addendum (2026-12-14, 12:00 IST): phase 2, the 53 files of links-phase2-qwen.txt

All 214 unlinked tests in these files are linked; the 51 files still on `tests-without-links.txt` leave it (38 remain, qwen's task 105). Each test takes its issue from the commit that added it: the row the commit names, or the issue that cites the commit.

Bug-fix tests, checked by undoing the fix:
- main-undo: 359 (`TreeRowCurrentHandlersTest`, 7c5ccb8 undone on main, fails).
- parent (the test fails or can't compile at the fix's parent): 322 (ffef935), 194 (8a8013a), 252 (55154fc), 196 (5ee60fd, 1a875f0), 259 (703703f: `SearchFieldFocusTest` fails, `EditorSearchTest` can't compile), 262 (d1f85cc).
- born-in-fix (on main, only the test fails to compile): 349 (86a0780, 0454f7e), 339 (d2c7477), 323 (76214c8), 195 (f167800), 1 (7d68fa8), 238 (df06c86), 307 (bcedcb9: `ProcessStateFirstTest` calls the helper the fix added, and checks the case without it itself).
- 295: `PopupEscapeInputTest` was added as a guard; the bug never reproduced, so there is nothing to undo.
- 433 (4e47400): `LuxPopupLiveTest` is a live test, skipped without a backend; not undo-checked.

Feature tests: linked to the feature's issue (259, 267, 252, 261 and 260, 29, 17, 152, 323). Commits with no issue got one closed issue each, added to the project: eaa8b56 → 390, 25a9ce1 → 391, 3153786 → 392, 1271fcf → 393, bc9f421 → 394, 10ead25 → 395, d250c9b → 396, a3a1f3c → 397, b24647e → 398, 94f14a6 → 399, d6ae0b9 → 400, 1425edf → 401, a9b4def → 402, fb6b1df → 403, 2db3ac0 → 404, 12af0ce → 405, e7e45ad → 406, 33f90ef → 407, a9f37c5 → 408, eeb0a5f → 409, 7d70a0e → 410, a099bb7 → 411, 1c6d879 → 412, 7b309c9 → 413, fa810d3 → 414, fb4f40e → 415, 3cdbe78 → 416, f53aaac → 417, beaff19 → 418, c7afb01 → 419, 40098fa → 420, 0496ce2 → 421, f0e12e1 → 422, 929f400 → 423, 7f67727 → 424, cbcd5ec → 425, bcf773a → 426, 489b38a → 427, adfbbc0 → 428, 6a7b82c → 429, dc23dbd → 430, b06ca5f → 431, 19a1d39 → 432, 4e47400 → 433, a9f93ba → 434, 7165a3f → 435.

The step 1 scripts now run every class in a test file, not only the class named like the file (the 334 miss).

## Addendum 2026-12-14 12:07 IST: issue 368's fake-backend group

Each test fails on main with its fix undone. Scenes are in BackendScenes.kt.

| Issue | Commit | Test | Scene added |
|---|---|---|---|
| 69 (list popup choice, b8b0109; closeRequested, 87c408e) | 5136bb5 | BackendListPopupTest, WelcomeProjectHandOverTest | showBackendListPopup; addSolution(welcome = true); FakeBackend.session(null) |
| 103 (caret half, 2dfc6e9) | fff499b | ReconnectCaretTest | openDocument(fileId, withCaret); FakeBackend.session(initialFile, savedEditors) |
| 201 (Diff.ShowDiff runs, c9b62fc) | f4b73c8 | ChangesListActionsTest.showDiffRunsTheBackendsActionOnTheSelection | recordActionCalls |
| 200 (row menu, session half, 3b48329) | 0810007 | ChangesListActionsTest.theRowMenuIsTheBackendsChangesPopupOnTheSelection | none |
| 26 (popup leaves focus with its dialog, db50292) | ddb224f | LuxDialogsTest.aPopupLeavesTheFocusWithItsDialog | showLuxPopup |

Findings:
- 200/201 need no Fleet kernel changes list: `changesContext()` sends `CHANGES_VIEW_SELECTION` even for an empty list, which is enough to check the action and its context.
- 26 needs no hand-written bytes: `LxWindow` is a concrete, registered class, so the fake backend sends a popup as `LxWindow` directly.
- 103: the client restores a caret only after the first caret item (`RdCaretStateSnapshot`) gives the editor a caret version. A caret move is held until the composite's editor model arrives (`setCompositeEditor`).
- 204 went to intellij-android-ui (head, 2026-12-14).
## Addendum (2026-12-14, 12:08 IST): 204 covered (from issue 368)

`DiffTabTest.marksMadeBeforeTheSidesSessionStayInPlace` guards 3aacb28's fix for the Git log diff's change and syntax colours. Two diff sides (`openDocument` with kind `Diff`, `controlName` and `withMarkup`) get their full text before any diff viewer. The backend then marks lines 2 (13 to 22) in each side's markup (`addDiffMark`, a `DiffLineMarkHighlighterModel`). Only after that does `showDiffTab` show them side by side. Each side's edit session replays the early full-text patch, and the marks must stay at 13 to 22. With the `replayingEarlyPatches` check undone on main, the test fails: "diff-left ==> expected: <[(13, 22)]> but was: <[]>" (the marks were moved past the text's end). The fix's other half, the left pane title in a `BeGridBagLayoutPanel`, was already covered by `aPaneTitleInsideAGridBagPanelIsShown`.

New scene steps in `testing/BackendScenes.kt`: `openDocument` takes `controlName` (the control's `kernelEditorId`, which keys a diff side) and `withMarkup` (a `MarkupTextControlExtension` on the control). `addDiffMark` fires a changed block into the markup the client set on that control; it touches `vcsModel` first, which registers the diff marks' serializers.

## Addendum (2026-12-14, 12:11 IST): 120's appearance line and 220/288's build folders covered (from issue 368)

- **120:** Main.kt's `apple.awt.application.appearance=system` line moved into `useSystemAppearance()`, and `WindowAppearanceTest.theWindowsAppearanceFollowsTheTheme` calls it and checks the property. Without the line, the test fails: "expected: <system> but was: <null>".
- **220, 288:** the build script's scratch-folder defaults moved into `useScratchFolders()`. `hotRunAgent` and now also the desktop `test` task call it, so desktop tests no longer fall back to ~/.ideate either. `DataFolderTest.agentAndTestRunsDefaultToBuildFolders` checks that `ideate.data` is `desktop/build/agent-data` and `ideate.jetbrains.config` is `desktop/build/agent-jetbrains-config`. A run given `-PideateData` or `-PjetbrainsConfig` sets `ideate.test.folderOverride=true` and the test returns early. Without the `-D` arguments, the test fails: "expected: <…/desktop/build/agent-data> but was: <null>".

## Addendum (2026-12-14, 12:13 IST): issue 366 fixed (fleet and coroutines 1.9)

Cause: the compose module had no direct coroutines dependency, so Compose's 1.9.0 won there, while JetBrains' Fleet jars are built against 1.11 and call `SendChannel.close$default`, which 1.9 lacks. The desktop and Android apps were not affected: they already resolve 1.11 (kotlinx-coroutines-swing and kotlinx-coroutines-android 1.11.0). Only compose's tests ran on 1.9. Fix: compose's commonMain depends on `kotlinx-coroutines-core` 1.11.0 (catalog version `kotlinx-coroutines`, shared with coroutines-swing), so kotlinx-coroutines-test also resolves to 1.11.0. The `catchNonTestRelatedExceptions` workaround in `showUi` is removed. `FleetCoroutinesTest.fleetsCloseCallResolves` calls `close$default` and fails on 1.9 with "NoSuchMethodException: …SendChannel.close$default(…)".

## Addendum 2026-12-14 12:19 IST: 4, 18, 68 and 206's focus half

| Issue | Test | Fails with the fix undone |
|---|---|---|
| 18 | `connect/HostKeyTextTest.theQuestionNamesTheKeyAsGatewayDoes` | key type `RSA` instead of `ssh-rsa` (old `removePrefix("ssh-").uppercase()`) |
| 4 | `connect/HostKeyQuestionTest.theQuestionIsAnsweredAboveTheConnectDialog` | no OK node when QuestionDialog is removed from SshOverlays or drawn first |
| 68 | `ui/PhoneSplitPageTest.aSwipeAsksOnlyTheWindowUnderTheFinger` | "the swipe is not Project's" without the bounds check |
| 68 | `ui/PhoneSplitPageTest.structureHidesThirtySecondsLate` | "not yet": the hide is sent at once without the delay |
| 206 | `session/BreadcrumbsTest.theCommitBoxsFocusLeavesTheCrumbsOnTheFileTab` | the request names the commit box's editor when `refreshBreadcrumbs` uses `selectedEditSession()` |

The pieces that had to move so they could be tested: `unknownHostKeyText` (SshController.kt), `SidewaysScroll.scrollsAt`, `StructureVisibility` (ClientScreen.kt), and `answerBreadcrumbs(asked = …)` in BackendScenes.kt. Commits: a80bf23d, 84404728, 673408ec and 406274dd. 187, 120's property line and the Gradle folders for 220/288 were skipped as head asked, but 120 and 220/288 were covered by af03dac7 in the meantime.
## Addendum (2026-12-14, 12:20 IST): issue 368's "No test for the bug in its commits" group (3, 27, 297, 94, 110)

- **27:** `ReconnectCaretTest.aCaretMoveIsSavedASecondLater`. A caret move with no tab change is in the saved tabs after `SAVE_DELAY_MS`. Without the `saveEditorsSoon()` call in the edit session's `changed`, it fails: "expected: <TextPosition(line=0, column=10)> but was: <null>". The restore half was already covered by `theFileAReconnectOpensGetsItsSavedCaret` (103).
- **94, restarted backend:** the `"does not match fp"` text that ConnectController matched now lives in one place, `isBackendRestart` in Connection.kt, next to `FingerprintTrustManager` (now internal). `BackendRestartTest` makes the trust manager fail on a new certificate and checks that the failure, as `failure.toString()` brings it to `connectionLost`, reads as a restart, and that "Connection refused" doesn't. With the match broken, the test fails. Not covered: `stop()` ending the rd lifetime off the main thread (the JVM has no `NetworkOnMainThreadException`, and the lifetime is private) and MainActivity skipping the restore for a launch link (the Android activity has no tests).
- **297:** a guard test, `SearchEverywhereTest.tabAndShiftTabVisitEveryTabOnceAndWrap`, already existed; it now carries the issue link. The fault was the agent's key path, not the app, so there is no fix to undo.
- **3:** a feature build-out (shared components, steps 1 to 9), not a bug fix, so there is no single fix to undo.
- **110:** macOS full-screen buttons, drawn by JBR and macOS: the title bar set once, JBR's ARGB colour, and the SDK 26 launcher. A test can't observe them; only a live check can.

## Addendum (2026-12-14, 12:28 IST): issue 94's other two parts covered

- **Launch-link restore:** MainActivity's check moved into `restoresSavedScreen(intent, controller)`. `LaunchLinkRestoreTest.aLaunchLinkSkipsTheSavedScreen` (Robolectric, android/src/test) builds the Intent with and without `joinLink` and counts reads of the saved session. With the link check removed, it fails: "the saved session was read for a launch with a link. Expected <0>, actual <1>". The whole activity is not launched, because its onCreate loads fonts and icons and connects.
- **Leaving off the main thread:** the fix now lives in `BackendConnection.close()` (moved there by b1202c4). `LeaveOffTheCallingThreadTest.closeEndsTheLifetimeOnAnotherThread` (compose jvmTest) records the thread the connection's lifetime ends on. With `terminate()` called directly, it fails: "the lifetime ended on the calling thread". It doesn't need Robolectric: the fix is about which thread runs the work, and a plain JVM test can see that.

## Addendum 2026-12-14 12:33 IST: tests that now fail without their fix (109, 122, 322); 160, 299 and the label cap stay behaviour checks

| Issue | New test | Fails with the fix undone |
|---|---|---|
| 109 | `ui/PhoneScreenTest.aSwipeAfterTheLastTabClosesTurnsThePage` | the tab row's reset on dispose removed: after 12 tabs, a tab-row scroll to 278 and closing all tabs, a right swipe where the row was leaves the page on the editor ("the Project page shows") |
| 122 | `ui/popup/PopupHeadingTest.onlyALaterHeadingHasALine` | old separator: first caption 9 dp down instead of 3; `hideLine = false` only: 12 dp |
| 322 | `ui/EditorEffectsTest.anUnderlinesEndsAreCutToWholeUnits` | `toWholeUnit` lines in `drawTextEffect` removed: pixels at x 10 and 21 half covered |

The addendum of 10:25 IST said 109 couldn't be reproduced. That attempt swiped toward Project without scrolling anything first, so the stale scroll value was 0. 109's editor half (`scroll.fit(0f, 0f)` in EditorView) is still not covered, because the fake scene's editor stays "Paused…" and gets no sideways range. The old tests `IslandsTest.groupHeaderKeysResolve` and `EditorEffectsTest.endsAreCutToWholeUnits` stay as behaviour checks.

These three stay behaviour checks because they guard against a fix that goes too far, so the code before the fix passes them too:
- `RemoteHostTest.launchErrorsStillFail` (160). `launchWithoutAReplyIsStarted` guards the fix.
- `BackendUndoTest.aPatchForAnotherDocumentKeepsIt` (299). `aBackendDocumentChangeDropsTheUndoAnswer` guards the fix.
- `PopupWidthTest.aLabelPopupKeepsTheCap` (from 7d68fa80, row 197). `aLuxPanelPopupTakesThePanelsWidth` guards the fix.

Commits: a02df556, 188cc778 and 2db2a853.
## Addendum (2026-12-14, 12:36 IST): 80 covered; 298/336 checked on Compose 1.12.2

- **80:** `EditorBorderTest.aOneDpLineIsAStrokeNotARoundedBox` draws `EditorBorder` (the footer's and the sticky lines' 1 dp line, drawn as the gutter's) at density 2.625 (the S24+). It reads the pixel rows: 2 solid, the third partly covered, the fourth empty. With `EditorBorder` back to e810522's 1 dp `Box`, it fails: "row 2 should be partly covered: [255, 255, 255, 0]". At the test's density of 1 the two can't be told apart.
- **298, 336:** in a throwaway worktree with Compose set back to 1.12.2 (`compose-multiplatform`, foundation and desktop-jvm; one desktop test file also needed an `ExperimentalTestApi` opt-in to compile), `PopupRemovedOnResizeTest.aPopupRemovedByAResizeLaysOutWithoutAnError` fails: "the measure loop threw at the window's exception handler ==> expected: <null> but was: <java.lang.IllegalArgumentException: RootNodeOwner is already disposed>". It now links 298 and 336 instead of 368 and guards the 1.13.0 bump. This supersedes the earlier "not tried" and "behaviour check" notes for 298 and 336. The downgrade was not pushed.

## Addendum (2026-12-14, 12:40 IST): 82 covered on Compose 1.13.0

- **82:** `compose/src/jvmTest/.../ui/terminal/TerminalTextColorTest.aLetterDrawnAgainTakesItsNewColor` shows `TerminalView` with one run "b" in red, then the same run in green, and counts strongly red and green pixels. With e2452d1 undone (the run drawn through `drawText(measurer, run.text, topLeft, style)` again), it fails on Compose 1.13.0: "frame 2's b: 27 red pixels, 0 green pixels". The 09:58 note that 82 "cannot regress on Compose 1.13.0" holds only for `drawText(layout)` of a cache hit; the `drawText(measurer, …)` overload the old code used still draws the cached color. No Compose downgrade was needed.

## Addendum (2026-12-14, 12:43 IST): 109's editor half covered

- **109 (editor):** `ui/PhoneScreenTest.aSwipeAfterTheEditorClosesTurnsThePage` opens one file whose line is about 430 characters long, swipes left in the editor (scrolling it sideways along that line), closes the tab, then swipes right where the editor was. With `DisposableEffect(scroll) { onDispose { scroll.fit(0f, 0f) } }` removed from EditorView, it fails: "the Project page shows". No scene step was needed: the editor's sideways range comes from its longest line (`scroll.max` from `longestLine`), and the earlier fake document's "class A {}" fit the screen. The "Paused…" text is the status bar, not the editor. `session()` in the test takes the document `text` now.

## Addendum 2026-12-16 08:56 IST: task 105, the last 18 files linked

- 73 tests in 18 files get their `Bug:` link, from qwen's map (test, adding commit, issue), checked again: every adding commit matches `git log -S`, and every issue names the commit in its body or by its row. `tests-without-links.txt` is now empty, so every test in the repo carries a link.
- The 15 tests whose commits had no issue link to 436–442 (fbe4a08b→436, 99937c2d→437, 57ed8606→438, bad98d12→439, 446afb5c→440, 35055410→441, 936d95cd→442).
- `queriesBeforeProviderIdsAskOnceAndSearchTheLatest` (226c504f, "row 73 review") links 257: row 73 has no issue of its own, and 257's body lists rows 73 and 93 as part of it.
- Undo checks. 8cc4bf55 (278): with the "changed beyond recovering" branch in `EditSession.retry` turned off, `EditRetryTest.anEnterTheBackendCantPlaceTwiceTakesTheBackendsState` fails ("expected: <1> but was: <0>"); `otherSecondRetriesStillDropTheEdit` passes, because it guards against the fix going too far, so it links 368 as a behaviour check. f24df388 (301): with `ideate-url` neither written nor read in `JetBrainsWorkspace`, `aLibraryTabKeepsItsUrl` fails ("expected: <[null, jrt:///…/String.class]> but was: <[null, null]>").
- `TerminalSessionsTest` has one test, so its link goes in the class KDoc.

## Addendum (2026-12-16, 10:17 IST): `SoftKeyboardTest.tapAfterEscape` skips on keyboards that stay shown on Escape (issue 446)

On the S24+ (Gboard), an injected Escape leaves the soft keyboard shown, so the test failed for a reason that isn't ours. It now waits 5 s for the keyboard to hide after Escape and, if it doesn't, skips with `assumeTrue`: "needs a soft keyboard that hides on Escape (AOSP); <keyboard id> stays shown". On the emulator (AOSP keyboard) it still runs in full. `tapAfterBack` is unchanged.

## Addendum 2026-12-29 02:20 IST: 187's open tab

The addendum of 2026-12-14 left out 187's "a diff control on an open file leaves the tab alone", because its test passed without the guard. The guard is still needed, and now has a test that fails without it.

| Issue | Test | Fix undone for the check | Failure seen |
|---|---|---|---|
| 187 | `session/FileTabTest.aDiffOfAnOpenFileLeavesItsTabAlone` | `untabbedControlAdded` doesn't ask whether the document has an editor tab | the open file has no tab: `[]` instead of its text |
