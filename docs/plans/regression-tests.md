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
