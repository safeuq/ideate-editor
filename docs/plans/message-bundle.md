# Plan: one message bundle for user-facing texts (pending row 50)

Written 2026-12-02, 02:37 IST, by an implementer session. Code and this plan are in the same change.

The request: user-facing texts go into one message bundle, as IntelliJ does with `DynamicBundle` over
`messages/*Bundle.properties` (for example `GatewayBundle.properties` in `intellij.gateway.core.jar`).

## The bundle

- File: `compose/src/commonMain/resources/messages/IdeateBundle.properties`, 170 keys.
- Read with Java's `ResourceBundle.getBundle("messages.IdeateBundle")`. The `compose` module has
  only JVM targets (`jvm` and `android`), so commonMain already uses `java.*` (27 files import it);
  no expect/actual is needed.
- Non-ASCII characters (`…`) are written as `\u2026` escapes, so the file reads the same whether a
  platform loads properties as UTF-8 (Java 9+) or ISO-8859-1.

## Android packing (checked)

`./gradlew :android:assembleDebug`, then `unzip -l android/build/outputs/apk/debug/ideate-debug.apk`:

| Entry in the APK | Size |
|---|---|
| `messages/IdeateBundle.properties` | 9192 |
| `themes/darcula.theme.json` (already there, same mechanism) | 35940 |

The Android KMP library packs `compose` commonMain resources into the APK as Java resources, so no
copy in `android/src/main/resources` is needed.

## The accessor

`compose/src/commonMain/kotlin/io/github/safeuq/ideate/client/IdeateBundle.kt`:

| Call | Result |
|---|---|
| `IdeateBundle.message("problems.toolbar.view.options")` | `View Options` |
| `IdeateBundle.message("project.closed.title", "beta")` | `Project closed: beta` |
| `IdeateBundle.message("no.such.key")` | throws `IllegalArgumentException` naming `no.such.key` |

- With parameters the value goes through `MessageFormat`, as IntelliJ's `AbstractBundle.message`.
  Then a quote is written `''` in the file (`Couldn''t connect: {0}`). Without parameters the
  value is shown as written (`Couldn't start the IDE Backend.`).
- Numbers are passed as strings (`attemptNumber.toString()`) so MessageFormat doesn't group them.

## Key naming

IntelliJ's style, area first: `problems.toolbar.view.options`, `problems.counter.analyzing`,
`project.closed.title`, `connect.take.over.message`, `ssh.form.username`, `dialog.cancel`.
Texts shared by several places share one key (`dialog.ok`, `dialog.cancel`, `tree.expand.all`).

## What moved

- Row 74: Search Everywhere's client actions (Search Everywhere, Go to Class…/File…/Symbol…, group
  Navigate) in `session/ActionSearch.kt`; "Include disabled actions" in `ui/SearchEverywherePopup.kt`.
- Row 45: `ParameterInfo.NO_PARAMETERS` ("<no parameters>").
- Row 80: the Commit toolbar's Expand All / Collapse All (`ClientSession.changesToolbarEntries`), and
  the same texts in `ui/ClientScreen.kt`.
- Row 44: the Problems toolbar and menu (View Options, Show Other Problems, Severity, Name, Group by
  Inspection, Show Preview, Expand All, Collapse All, Copy Problem Description, Jump to Source); the
  counter texts (Analyzing…, Paused…, OFF, the hover popup lines, the daemon reasons and Indexing…/
  Syncing…/Processing…).
- Row 118: `closedProjectMessage` (title "Project closed: {0}" / "Project closed", and its message).
  Row 115's log line stays in code (not user-facing).
- Because the total was well over 120: the connect pages and their dialogs and messages
  (`connect/ConnectController.kt`, `ConnectScreen.kt`, `SshPage.kt`, `SshController.kt`,
  `FolderChooser.kt`, `StartProgress.kt`), including the `ConnectMessage` texts and SSH form errors.

About 170 literal sites moved into 170 keys.

Left in code on purpose: log lines and `println`, exception texts from `check`/`error` (one
`check(...) { "Cancelled" }` in `SshController` included), protocol matches (`"Backend terminated the
wire"`, `MainMenuClientItems` rows that match the backend's menu names), product names (Ideate,
Termux) and `COMMIT_MESSAGE_HINT`.

## The test

`compose/src/jvmTest/kotlin/io/github/safeuq/ideate/client/IdeateBundleTest.kt`:

- scans `compose/src/commonMain`, `desktop/src/main` and `android/src/main` for
  `IdeateBundle.message("…")` keys; every key must be in the file and every key in the file must be
  used;
- `project.closed.title` with `beta` gives `Project closed: beta`, `connect.failed` gives
  `Couldn't connect: timeout` (the `''` rule);
- a missing key throws, naming the key.

With `problems.toolbar.view.options` removed from the file it fails ("keys used in code but missing
from the bundle"). `StartStepTest` (row 118's title check) still passes.

## What remains

238 text sites are still literals in code. Found by scanning compose `ui/`, `session/` and the desktop
and Android sources for capitalised string literals, then leaving out logs, exceptions, icon paths,
action ids and theme/keymap/gallery data. Some rows may still be ids the backend matches (e.g. tool
window ids in `ToolWindows.kt`); check each when moving it.

| Place (file:line) | Text |
|---|---|
| compose …/ui/MainMenuButton.kt:29 | Main Menu |
| compose …/ui/SearchEverywherePopup.kt:214 | Searching ${popup.tab.title.lowercase()} isn't available in Ideate yet |
| compose …/ui/SearchEverywherePopup.kt:215 | Nothing found. |
| compose …/ui/StructureView.kt:50 | No file is open |
| compose …/ui/StructureView.kt:50 | Loading… |
| compose …/ui/ToolWindows.kt:150 | Project |
| compose …/ui/ToolWindows.kt:151 | Commit |
| compose …/ui/ToolWindows.kt:152 | Structure |
| compose …/ui/ToolWindows.kt:154 | Version Control |
| compose …/ui/ToolWindows.kt:155 | Problems |
| compose …/ui/ToolWindows.kt:156 | Problems View |
| compose …/ui/ToolWindows.kt:157 | Terminal |
| compose …/ui/ToolWindows.kt:158 | Services |
| compose …/ui/ToolWindows.kt:162 | Run |
| compose …/ui/ToolWindows.kt:163 | Debug |
| compose …/ui/ToolWindows.kt:164 | Build |
| compose …/ui/ToolWindows.kt:166 | Notifications |
| compose …/ui/ToolWindows.kt:167 | AIAssistant |
| compose …/ui/ToolWindows.kt:168 | Database |
| compose …/ui/ToolWindows.kt:169 | Gradle |
| compose …/ui/ToolWindows.kt:170 | Maven |
| compose …/ui/ToolWindows.kt:649 | Options |
| compose …/ui/ToolWindows.kt:828 | Show hidden actions |
| compose …/ui/ToolWindows.kt:971 | Move To |
| compose …/ui/ToolWindows.kt:973 | Left Top |
| compose …/ui/ToolWindows.kt:974 | Left Bottom |
| compose …/ui/ToolWindows.kt:975 | Bottom Left |
| compose …/ui/ToolWindows.kt:976 | Bottom Right |
| compose …/ui/ToolWindows.kt:977 | Right Bottom |
| compose …/ui/ToolWindows.kt:978 | Right Top |
| compose …/ui/ToolWindows.kt:1008 | Resize |
| compose …/ui/ToolWindows.kt:1010 | Stretch to Left |
| compose …/ui/ToolWindows.kt:1011 | Stretch to Right |
| compose …/ui/ToolWindows.kt:1012 | Stretch to Top |
| compose …/ui/ToolWindows.kt:1013 | Stretch to Bottom |
| compose …/ui/ToolWindows.kt:1015 | Restore Tool Window Size |
| compose …/ui/ToolWindows.kt:1015 | Maximize Tool Window |
| compose …/ui/ToolWindows.kt:1050 | View Mode |
| compose …/ui/ToolWindows.kt:1052 | Dock Pinned |
| compose …/ui/ToolWindows.kt:1053 | Dock Unpinned |
| compose …/ui/ToolWindows.kt:1054 | Undock |
| compose …/ui/ToolWindows.kt:1055 | Float |
| compose …/ui/ToolWindows.kt:1056 | Window |
| compose …/ui/UsagesPopup.kt:80 | No usages found in ${popup.scope} |
| compose …/ui/ProblemsToolWindow.kt:46 | File |
| compose …/ui/ProblemsToolWindow.kt:47 | Project Errors |
| compose …/ui/ProblemsToolWindow.kt:81 | Open file in editor to see problems |
| compose …/ui/ProblemsToolWindow.kt:82 | No problems in ${file.path.substringAfterLast('/')} |
| compose …/ui/ProblemsToolWindow.kt:329 | Show Quick-Fixes |
| compose …/ui/ProblemsToolWindow.kt:421 | No errors found by the IDE |
| compose …/ui/ClientScreen.kt:635 | Project |
| compose …/ui/ClientScreen.kt:1527 | Connecting… |
| compose …/ui/ClientScreen.kt:1555 | Close |
| compose …/ui/ClientScreen.kt:1555 | Ctrl+F4 |
| compose …/ui/ClientScreen.kt:1556 | Close Other Tabs |
| compose …/ui/ClientScreen.kt:1560 | Close All Tabs |
| compose …/ui/ClientScreen.kt:1561 | Close Tabs to the Left |
| compose …/ui/ClientScreen.kt:1562 | Close Tabs to the Right |
| compose …/ui/ClientScreen.kt:1570 | Split and Move Right |
| compose …/ui/ClientScreen.kt:1571 | Split and Move Down |
| compose …/ui/ClientScreen.kt:1573 | Copy Absolute Path |
| compose …/ui/ClientScreen.kt:1573 | Ctrl+Shift+C |
| compose …/ui/ClientScreen.kt:1576 | Copy File Name |
| compose …/ui/ClientScreen.kt:1577 | Select In… |
| compose …/ui/ClientScreen.kt:1577 | Alt+F1 |
| compose …/ui/ClientScreen.kt:1578 | Open In |
| compose …/ui/ClientScreen.kt:1580 | Configure Editor Tabs… |
| compose …/ui/ClientScreen.kt:1688 | Show Hidden Tabs |
| compose …/ui/ClientScreen.kt:1754 | Close $fileName |
| compose …/ui/ClientScreen.kt:1762 | Run |
| compose …/ui/ClientScreen.kt:1762 | Debug |
| compose …/ui/ClientScreen.kt:1762 | Build |
| compose …/ui/ProjectTabs.kt:199 | Close $name |
| compose …/ui/InspectionsWidget.kt:139 | Inspections |
| compose …/ui/InspectionsWidget.kt:195 | Previous Highlighted Error |
| compose …/ui/InspectionsWidget.kt:203 | Next Highlighted Error |
| compose …/ui/StatusBar.kt:105 | Position |
| compose …/ui/StatusBar.kt:277 | Hide processes (${tasks.size}) |
| compose …/ui/StatusBar.kt:302 | Show all processes |
| compose …/ui/StatusBar.kt:378 | Resume |
| compose …/ui/StatusBar.kt:379 | Pause |
| compose …/ui/StatusBar.kt:380 | Cancel |
| compose …/ui/StatusBar.kt:461 | Processes |
| compose …/ui/StatusBar.kt:468 | Hide |
| compose …/ui/WelcomeScreenRightTabComboBoxModel.kt:68 | IntelliJ (Windows) |
| compose …/ui/WelcomeScreenRightTabImpl.kt:167 | Theme:  |
| compose …/ui/WelcomeScreenRightTabImpl.kt:175 | Keymap:  |
| compose …/ui/EditorView.kt:891 | Copy |
| compose …/ui/EditorView.kt:900 | Show Context Actions |
| compose …/ui/EditorView.kt:907 | Copy / Paste Special |
| compose …/ui/EditorView.kt:909 | Copy Absolute Path |
| compose …/ui/EditorView.kt:912 | Copy File Name |
| compose …/ui/EditorView.kt:913 | Copy Reference |
| compose …/ui/EditorView.kt:915 | Copy as Plain Text |
| compose …/ui/EditorView.kt:916 | Copy as Rich Text |
| compose …/ui/EditorView.kt:918 | Paste from History… |
| compose …/ui/EditorView.kt:920 | Paste as Plain Text |
| compose …/ui/EditorView.kt:928 | Cut |
| compose …/ui/EditorView.kt:935 | Copy |
| compose …/ui/EditorView.kt:941 | Paste |
| compose …/ui/EditorView.kt:947 | Column Selection Mode |
| compose …/ui/EditorView.kt:949 | Find Usages |
| compose …/ui/EditorView.kt:950 | Go To |
| compose …/ui/EditorView.kt:951 | Folding |
| compose …/ui/EditorView.kt:952 | Refactor |
| compose …/ui/EditorView.kt:953 | Generate… |
| compose …/ui/EditorView.kt:953 | Generate |
| compose …/ui/EditorView.kt:956 | Run… |
| compose …/ui/EditorView.kt:962 | Debug… |
| compose …/ui/EditorView.kt:967 | More Run/Debug |
| compose …/ui/EditorView.kt:969 | Open In |
| compose …/ui/EditorView.kt:970 | Local History |
| compose …/ui/EditorView.kt:971 | Git |
| compose …/ui/EditorView.kt:973 | Compare with Clipboard |
| compose …/ui/EditorView.kt:1493 | Show Context Actions |
| compose …/ui/EditorView.kt:1810 | More actions |
| compose …/ui/EditorView.kt:1810 | Alt+Enter |
| compose …/ui/MainToolbar.kt:279 | Stop |
| compose …/ui/MainToolbar.kt:330 | Search Everywhere |
| compose …/ui/MainToolbar.kt:347 | Back to the editor |
| compose …/ui/ProjectTreeView.kt:87 | Project |
| compose …/ui/ProjectTreeView.kt:332 | Collapse |
| compose …/ui/ProjectTreeView.kt:332 | Expand |
| compose …/ui/ProjectTreeView.kt:356 | Checked |
| compose …/ui/ProjectTreeView.kt:357 | Partly checked |
| compose …/ui/ProjectTreeView.kt:358 | Not checked |
| compose …/ui/popup/BackendPopupView.kt:476 | Options |
| compose …/ui/terminal/TerminalToolWindow.kt:79 | New Tab |
| compose …/ui/terminal/TerminalView.kt:370 | Copy |
| compose …/ui/terminal/TerminalView.kt:375 | Paste |
| compose …/ui/terminal/TerminalView.kt:375 | Terminal.Paste |
| compose …/ui/terminal/TerminalView.kt:376 | Select All |
| compose …/ui/terminal/TerminalView.kt:378 | Clear Buffer |
| compose …/ui/terminal/TerminalView.kt:649 | Switcher |
| compose …/ui/terminal/TerminalKeyBar.kt:70 | Esc |
| compose …/ui/terminal/TerminalKeyBar.kt:71 | Ctrl |
| compose …/ui/terminal/TerminalKeyBar.kt:72 | Alt |
| compose …/ui/terminal/TerminalKeyBar.kt:73 | Command |
| compose …/ui/terminal/TerminalKeyBar.kt:73 | Meta |
| compose …/ui/terminal/TerminalKeyBar.kt:74 | Tab |
| compose …/ui/terminal/TerminalKeyBar.kt:77 | Left |
| compose …/ui/terminal/TerminalKeyBar.kt:78 | Up |
| compose …/ui/terminal/TerminalKeyBar.kt:79 | Right |
| compose …/ui/terminal/TerminalKeyBar.kt:80 | Down |
| compose …/ui/component/SearchTextField.kt:50 | Search |
| compose …/ui/component/SearchTextField.kt:82 | Recent searches |
| compose …/ui/component/SearchTextField.kt:82 | Search |
| compose …/ui/component/SearchTextField.kt:156 | Clear |
| compose …/ui/component/RadioButton.kt:63 | Selected |
| compose …/ui/component/RadioButton.kt:64 | Disabled |
| compose …/ui/component/RadioButton.kt:64 | Focused |
| compose …/ui/dialog/DialogWrapper.kt:107 | OK |
| compose …/ui/theme/Islands.kt:512 | Darcula |
| compose …/ui/theme/Islands.kt:519 | Darcula |
| compose …/ui/lux/BuildToolbarCells.kt:93 | Rerun |
| compose …/ui/lux/BuildToolbarCells.kt:93 | Stop |
| compose …/ui/lux/BuildToolbarCells.kt:93 | Pin |
| compose …/ui/lux/BuildToolbarCells.kt:93 | Filter |
| compose …/ui/lux/BuildToolbarCells.kt:96 | Soft-Wrap |
| compose …/ui/lux/BuildToolbarCells.kt:96 | Scroll to the End |
| compose …/ui/lux/BuildToolbarCells.kt:96 | Clear All |
| compose …/connect/SshController.kt:533 | Ideate on $deviceName |
| compose …/connect/SshController.kt:587 | Ideate on $deviceName |
| compose …/connect/SshController.kt:606 | PRIVATE KEY |
| compose …/ui/lux/LuxDialogView.kt:902 | Toolbar |
| compose …/ui/lux/LuxDialogView.kt:1064 | Commit Message |
| compose …/session/ParameterInfo.kt:64 | Parameter info: ${context.items.size} signatures, current ${context.items.map { it.currentArgumentIdx }},  |
| compose …/session/RunToolbar.kt:44 | Current File |
| compose …/session/RunToolbar.kt:142 | XDebuggerResumeAction |
| compose …/session/RunToolbar.kt:143 | Run |
| compose …/session/RunToolbar.kt:145 | Debug |
| compose …/session/EditSession.kt:404 | Paste |
| compose …/session/EditSession.kt:405 | Paste |
| compose …/connect/ConnectScreen.kt:924 | Host unreachable |
| compose …/session/JetBrainsWorkspace.kt:403 | UISettings |
| compose …/session/LuxDialogs.kt:232 | Backend ${if (dialog.popup)  |
| compose …/session/ActionSearch.kt:288 | Other.KeymapGroup |
| compose …/session/SearchEverywhere.kt:25 | All |
| compose …/session/SearchEverywhere.kt:26 | Classes |
| compose …/session/SearchEverywhere.kt:27 | Files |
| compose …/session/SearchEverywhere.kt:28 | Symbols |
| compose …/session/SearchEverywhere.kt:29 | Actions |
| compose …/session/SearchEverywhere.kt:30 | Text |
| compose …/session/ClientSession.kt:653 | Run |
| compose …/session/ClientSession.kt:985 | Search Everywhere |
| compose …/session/ClientSession.kt:985 | Double ⇧ |
| compose …/session/ClientSession.kt:985 | Double Shift |
| compose …/session/ClientSession.kt:988 | Class… |
| compose …/session/ClientSession.kt:988 | Ctrl+N |
| compose …/session/ClientSession.kt:989 | File… |
| compose …/session/ClientSession.kt:989 | Ctrl+Shift+N |
| compose …/session/ClientSession.kt:992 | Symbol… |
| compose …/session/ClientSession.kt:992 | Ctrl+Alt+Shift+N |
| compose …/session/ClientSession.kt:1409 | Action search: ${children.size} groups read in  |
| compose …/session/ClientSession.kt:2018 | Text control ${controlId.kind} for document $documentId left alone:  |
| compose …/session/ClientSession.kt:2286 | Composite $compositeId model: editors  |
| compose …/session/ClientSession.kt:2464 | Project ${newSolution.projectId.value} ($hostPath) added; shown once the welcome project closes |
| compose …/session/ClientSession.kt:2978 | Diff |
| compose …/session/ClientSession.kt:3030 | Unified diff state: masterSide ${unified.masterSide} |
| compose …/session/ClientSession.kt:3103 | Diff side ${embeddedEditorKey(controlId)}: document $documentId already claimed by  |
| compose …/session/ClientSession.kt:3202 | Console text control without a kernel editor id: $controlId |
| compose …/session/ClientSession.kt:3392 | Diff document $documentId published as side $sideKey:  |
| compose …/session/ClientSession.kt:3628 | HH:mm:ss.SSS |
| compose …/session/ClientSession.kt:3647 | Project |
| compose …/session/ClientSession.kt:3649 | Commit |
| compose …/session/ClientSession.kt:3692 | WEAK WARNING |
| compose …/session/ClientSession.kt:3694 | SERVER PROBLEM |
| compose …/session/terminal/RdTtyConnector.kt:70 | Remote terminal |
| compose …/session/changes/ChangesViewClient.kt:168 | Unversioned Files |
| compose …/session/changes/ChangesViewClient.kt:331 | RefreshRequested without a counter: $event |
| compose …/session/changes/ChangesViewClient.kt:344 | SelectPath without a path: $event |
| LogFile.kt:79 | Mac |
| compose …/session/ActionMenus.kt:746 | Ctrl |
| compose …/session/ActionMenus.kt:747 | Alt |
| compose …/session/ActionMenus.kt:748 | Shift |
| compose …/session/ActionMenus.kt:749 | Meta |
| compose …/session/ActionMenus.kt:761 | Backspace |
| compose …/session/ActionMenus.kt:762 | Delete |
| compose …/session/ActionMenus.kt:763 | Enter |
| compose …/session/ActionMenus.kt:764 | Escape |
| compose …/session/ActionMenus.kt:765 | Tab |
| compose …/session/ActionMenus.kt:766 | Space |
| compose …/session/ActionMenus.kt:767 | Left |
| compose …/session/ActionMenus.kt:768 | Up |
| compose …/session/ActionMenus.kt:769 | Right |
| compose …/session/ActionMenus.kt:770 | Down |
| compose …/session/ActionMenus.kt:771 | Home |
| compose …/session/ActionMenus.kt:772 | End |
| compose …/session/ActionMenus.kt:775 | Insert |
| IdeateLocals.kt:45 | Mac |
| MacTitleBar.kt:36 | Mac |
| MacTitleBar.kt:100 | NSAppearanceNameVibrantDark |
| MacTitleBar.kt:100 | NSAppearanceNameVibrantLight |
| compose …/session/BackendPopups.kt:392 | BeneluxView ${control.luxId} (no LxPanel) |
| MacFullScreenControlsManager.kt:18 | Mac |
| compose …/session/terminal/TerminalTitle.kt:16 | Local |
| MacMenuBar.kt:39 | Mac |
| MainActivity.kt:113 | Make one in Termux with `ssh-keygen -t ed25519` (or run `intellij-backend setup`) |

## Addendum (2026-12-02, 02:54 IST): the rest of the texts (row 121)

The 238 rows above were checked one by one. A text moved when nothing compares it (`==`, `when`,
`startsWith`, map keys) and the backend doesn't send it or match it. The bundle went from 170 to
295 keys (125 added); code now has 140 more `IdeateBundle.message` calls.

| Batch | Calls moved | Keys added | `:compose:jvmTest` (total / passed / skipped / failed) |
|---|---|---|---|
| compose `ui/` (component/ included: its texts are shown) | 123 | 110 | 475 / 471 / 4 / 0 |
| compose `session/` | 14 | 13 | 475 / 471 / 4 / 0 |
| desktop | 0 (every listed row is an OS check) | 0 | n/a |
| android | 3 | 2 | 475 / 471 / 4 / 0 (final run) |
| **Total** | **140** | **125** | |

Final run: `:compose:spotlessApply :desktop:spotlessApply :compose:jvmTest :desktop:compileKotlin
:android:assembleDebug` passed; the APK packs `messages/IdeateBundle.properties` (13908 bytes).
`IdeateBundleTest` scans `compose/src/commonMain`, `desktop/src/main` and `android/src/main`,
which are all the folders touched.

Changes in shape, beyond a literal turned into a call:

- `ProblemsTab` and `SearchTab` lost their `title` constructor parameter; `title` is now a
  getter with a `when` over the entries, so each key stays a literal the test can find.
- `moveToMenu` took its icon name from the label (`moveTo${label.replace(" ", "")}.svg`); it now
  carries the icon name (`LeftTop`, …) next to the label, so a translated label can't break the icon.
- `RunToolbar.CURRENT_FILE` is a `val` now.
- Shared keys reused: `dialog.cancel` (task Cancel button), `dialog.ok` (error dialog),
  `action.search.everywhere` (toolbar button, Navigate menu), `editor.menu.copy`/`paste`
  (editor and terminal menus), `editor.copy.absolute.path`/`file.name` and `editor.open.in`
  (tab menu and editor menu), `toolwindow.options`, `editor.tabs.close.named` (editor and
  project tabs), `ssh.openssh.termux.folder` (Android's OpenSSH label and folder).
- Moved though not in the list above, found next to listed rows: Pin Tab, Split Right, Split Down,
  the empty editor hint, "IntelliJ (macOS)", Termux's ~/.ssh.

### Left in code

| Place (file:line) | Text | Reason |
|---|---|---|
| ui/ToolWindows.kt:150-170 | Project, Commit, Structure, Version Control, Problems, Problems View, Terminal, Services, Run, Debug, Build, Notifications, AIAssistant, Database, Gradle, Maven | tool window ids the backend sends, matched against its windows |
| ui/ClientScreen.kt:635 | Project | sent to the backend as the active content name |
| ui/ClientScreen.kt:1762 | Run, Debug, Build | tool window ids (`RUN_WINDOWS`) |
| ui/ClientScreen.kt:1555,1573,1577; ui/EditorView.kt:1810 | Ctrl+F4, Ctrl+Shift+C, Alt+F1, Alt+Enter | key labels |
| ui/StatusBar.kt:105 | Position | status widget id compared with `it.id` |
| ui/MainToolbar.kt:279 | Stop | action id compared with `actionId` |
| ui/terminal/TerminalView.kt:375, 649 | Terminal.Paste, Switcher | action ids |
| ui/terminal/TerminalKeyBar.kt:70-80 | Esc, Ctrl, Alt, Command, Meta, Tab, Left, Up, Right, Down | key names |
| ui/component/RadioButton.kt:63-64 | Selected, Disabled, Focused | parts of icon file names (`radioSelectedFocused.svg`) |
| ui/theme/Islands.kt:512, 519 | Darcula | theme id compared with `currentTheme.id` |
| ui/lux/LuxDialogView.kt:1064 | Commit Message | `COMMIT_MESSAGE_HINT`, left in row 50 |
| connect/SshController.kt:533, 587 | Ideate on $deviceName | name of the stored key in the secret store; changing it would lose saved keys |
| connect/SshController.kt:606 | PRIVATE KEY | matched in the pasted key text |
| connect/ConnectScreen.kt:924 | Host unreachable | a comment; the text moved in row 50 |
| session/ParameterInfo.kt:64 | Parameter info: … | log line |
| session/RunToolbar.kt:142-145 | XDebuggerResumeAction, Run, Debug | action ids compared with `actionId` |
| session/EditSession.kt:404-405 | Paste, Paste | command name and group id sent to the backend |
| session/JetBrainsWorkspace.kt:403 | UISettings | component name in the settings file |
| session/LuxDialogs.kt:232 | Backend … | log line |
| session/ActionSearch.kt:288 | Other.KeymapGroup | action group id |
| session/ClientSession.kt:653 | Run | executor id |
| session/ClientSession.kt:985-992 | Double ⇧, Double Shift, Ctrl+N, Ctrl+Shift+N, Ctrl+Alt+Shift+N | key labels |
| session/ClientSession.kt:1409, 2018, 2286, 2464, 3030, 3103, 3202, 3392 | Action search: …, Text control …, Composite …, Project … added …, Unified diff state …, Diff side …, Console text control …, Diff document … | log lines |
| session/ClientSession.kt:3628 | HH:mm:ss.SSS | date pattern |
| session/ClientSession.kt:3647, 3649 | Project, Commit | tool window ids |
| session/ClientSession.kt:3692, 3694 | WEAK WARNING, SERVER PROBLEM | severity ids (map keys) |
| session/terminal/RdTtyConnector.kt:70 | Remote terminal | JediTerm connector name, not shown |
| session/changes/ChangesViewClient.kt:331, 344 | RefreshRequested …, SelectPath … | log lines |
| session/BackendPopups.kt:392 | BeneluxView … | log line |
| session/ActionMenus.kt:746-775 | Ctrl, Alt, Shift, Meta, Backspace, Delete, Enter, Escape, Tab, Space, Left, Up, Right, Down, Home, End, Insert | key names |
| desktop LogFile.kt:79, IdeateLocals.kt:45, MacTitleBar.kt:36, MacFullScreenControlsManager.kt:18, MacMenuBar.kt:39 | Mac | `os.name` checks |
| desktop MacTitleBar.kt:100 | NSAppearanceNameVibrantDark, NSAppearanceNameVibrantLight | AppKit constant names |

## Addendum (2026-12-02, 03:10 IST): live check (row 121)

Build 94376fc plus the cascade-keys fix, vcs-demo on port 5999. A static pass over every `IdeateBundle.message("…")` call found every key in the properties file and each call passes as many arguments as its text has `{n}` places. Live: checked 13 places, 0 wrong. No `{`, `''`, `\u` or key name showed anywhere.

| Place | Text seen | Result |
|---|---|---|
| Project widget popup | New Project..., Open..., Clone Repository..., IntelliJ IDEA Home, Open Projects, Recent Projects | OK |
| Run selector | Current File, Edit Configurations... | OK |
| More Actions (toolbar ⋮) | Nothing here | OK |
| Main menu | in the macOS menu bar on desktop, not in the window | not checked |
| VCS widget | not shown for vcs-demo | not checked |
| Project header and ⋮ | Project; View Mode, Move To, Resize | OK |
| Move To cascade | Left Top (disabled), Left Bottom, Bottom Left, Bottom Right, Right Bottom, Right Top, each with its icon | OK |
| Resize cascade | Stretch to Left, Stretch to Right, Stretch to Top, Stretch to Bottom, Maximize Tool Window | OK |
| Commit header and ⋮ | Commit, Changes 1 file, Unversioned Files 9 files, Amend last commit, Commit, Commit and Push...; Show on Double-Click, Configure Local Changes, View Mode, Move To, Resize | OK |
| Terminal header and ⋮ | Terminal, tab title, +; View Mode, Move To, Resize | OK |
| Search Everywhere | All, Classes, Files, Symbols, Actions, Text; Actions tab: Include disabled actions | OK |
| Problems | Problems, File, Project Errors, "Open file in editor to see problems", "2 problems"; View Options: Warning, Debugger Suggestion, Weak Warning, Server Problem, Show Other Problems, Severity, Name, Group by Inspection | OK |
| Lux dialog (Rollback Changes, closed with Close) | Rollback Changes, 1 modified, Delete local copies of added files, Close, Rollback | OK |
| Editor tab menu | Close, Close Other Tabs, Close All Tabs, ..., Copy Absolute Path, Copy File Name, Select In..., Open In, Configure Editor Tabs... | OK |
| Editor menu | Show Context Actions, Paste, Copy / Paste Special, ..., Run 'Main.main()', Debug 'Main.main()', Local History, Git, Diagrams | OK |
| Connect pages (semantic tree only) | Connections, This device, SSH, Link; Recent Projects, New Project, Search, Running, Last active: …; Recent SSH Projects, "Work on your code on another host using SSH"; Connect by Link, "Join link (printed by intellij-backend link or remote-dev-server.sh)", "File to open, optional (absolute path on the backend)", Connect | OK |
| Left/Right in ⋮ → Move To | Left closed the cascade and left Move To selected; Right opened it again with its first enabled row selected | OK |

The footer of Search Everywhere did not show with the queries tried ("Main" on Files and Actions), so it was not checked.
