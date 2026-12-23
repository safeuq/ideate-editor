# Deviations from JetBrains Client and IntelliJ

Ideate's rule is to follow IntelliJ and JetBrains Client exactly. This file lists every place where Ideate does
something else **on purpose**. A difference that is not listed here is a bug or a gap (those live in
`intellij-backend-android` `docs/pending.md`), not a decision.

Rules for this file (the user's instruction, 2026-12-03: "Going forward, all deviations shall be noted here"):

- Every deliberate deviation gets a numbered entry here in the same commit as the code that makes it.
- An entry says what JetBrains Client or IntelliJ does (with the class or protocol field), what Ideate does, why,
  who decided and when, where the code is, and what would let us go back.
- The code at the deviation carries a comment that names the entry, e.g. `// Deviation D1 (docs/deviations.md)`.
- Entries are never edited after the fact; a change or a reversal is a dated addendum under the entry.
- Deviations made before 2026-12-03 are not collected here yet (pending row 159).

## D1: Ideate does not send its window size to the backend

| | |
|---|---|
| Decided | The user, 2026-12-03 ("Go with option 1"), pending row 72 |
| JetBrains Client | `FrontendIdeFrameSynchronizer` sets `solution.ideFrameSynchronizerModel.frameSize` to its window's size (e.g. `LxSize(1728, 1084)`), and again on every resize. The backend's `UnattendedHostFrameSyncProtocolListener` makes its own frame that size |
| Ideate | Sends no `frameSize`. It still sends `frameLocation` (0, 0) once and the focus `transferEvent`. The backend's frame stays at its own size, 1034 × 778 |
| Code | `ClientSession.setFrameSize` and the resend where the solution arrives (`ideFrameSynchronizerModel`); the caller in `ClientScreen` |

**Why.** Sending the size makes the backend shrink the saved tool window widths on every restart, and a backend
started from the IntelliJ install shares its layout file with IntelliJ
(`~/Library/Application Support/JetBrains/IntelliJIdea2026.3/workspace/<id>.xml`), so IntelliJ itself then opens
the project with thin tool windows. The user saw this in IntelliJ twice (2026-11-30 and 2026-12-03).

What happens, measured on an own backend (build 263.7307.200), values as `(pixels + 0.5) / total`:

| Client sends its size (1728 × 1084) | After start 1 | After start 2 | After start 3 |
|---|---|---|---|
| Left pane (Project) | 258.5 / 1728 | 154.5 / 1728 | 92.5 / 1728 |
| Bottom pane (Version Control) | 264.5 / 1084 | 189.5 / 1084 | 136.5 / 1084 |

| Client sends no size | After stop 1 | After stop 2 | After stop 3 |
|---|---|---|---|
| Left pane | 154.5 / 1034 | 154.5 / 1034 | 154.5 / 1034 |
| Bottom pane | 189.5 / 778 | 189.5 / 778 | 189.5 / 778 |

The backend restores the saved share into its own 1034 × 778 frame before any client is connected
(0.1496 × 1034 = 154 px). When the client's size arrives the backend keeps the pixels, and the stop saves
154.5 / 1728, a smaller share. Each restart multiplies the left width by 1034 / 1728 ≈ 0.6 and the bottom by
778 / 1084 ≈ 0.72, down to the panes' smallest size (30 px at the sides). With no size sent, share and frame stay
the same and nothing drifts.

**JetBrains Client has the same fault.** Two restarts with JetBrains Client 263.7307.200 gave the same numbers to
the last digit, and the user reproduced the thin tool window with only IntelliJ, its backend and JetBrains Client
(2026-12-03). So this is the backend's behaviour for every client that sends a size; Ideate deviates so that it
does not harm IntelliJ's layout.

**Cost of deviating.** The saved shares are shares of 1034 × 778 and not of the user's screen. A share is a
share, so IntelliJ opens a pane at the same part of its window as the backend had (154 / 1034 of 1728 is about
258 px); this was worked out, not seen in IntelliJ. Anything on the backend that depends on the client's real
window size (none known) gets 1034 × 778.

**Going back.** When a backend build keeps the share (not the pixels) on a frame resize, or restores the layout
after the client's size arrives. Check with the three restarts above.

All measurements and the earlier history: `docs/plans/tool-window-layout.md` (addenda of 2026-12-03).

## Addendum (2026-12-03, 13:55 IST): the deviations made before 2026-12-03 (pending row 159)

Collected from the two building sessions' own lists (ui and runtime). Each line is as the session reported it;
fable did not read the code again for this list. "Decided by" matters: an entry not decided by the user is
**waiting for the user's yes or no**, and is marked so.

| Entry | JetBrains Client or IntelliJ | Ideate | Why | Decided by | Code and commit |
|---|---|---|---|---|---|
| D2 | The change marker popup of JetBrains Client (`FrontendVcsGutterMarkRenderer.showHintAt`) has Previous, Next, Rollback, Show Diff | Also a Copy button, as IntelliJ's own popup has (`CopyLineStatusRangeAction`) | IntelliJ's local popup has it and the old text is already in the client | ui; **waiting for the user** | `EditorView` change popup, aac2181; `docs/plans/gutter-icons.md` "Built" |
| D3 | Opening the change marker popup leaves the caret; the client passes the range to Rollback / Show Diff in its data context | The caret moves to the range's first line | The backend's `LineStatusActionBase` takes the range at the caret, and Ideate's action call has no field for a range | ui; **waiting for the user** (also listed as open in row 155 group C) | `EditorView.showChange`, aac2181 |
| D4 | A click on the scrollbar's marks with two highlighters equally close: IntelliJ takes whichever its hash set gives first | Ideate takes the error | The same click must always give the same result, and the error is the more useful one | ui; **waiting for the user** | `ErrorStripe`, 7b1d356; `docs/intellij-look.md` "The tie rule differs from IntelliJ on purpose" |
| D5 | Main menu: IntelliJ asks for the top level every 500 ms and for one menu when it opens | The whole tree is fetched once up front and kept (41 requests, 188 ms) | A menu opens at once, also on a slow link | ui; **waiting for the user** | 112e797; `docs/plans/main-menu.md` decision 1 |
| D6 | A submenu opens beside its parent | Where there is no room (a phone) the submenu replaces the parent, with a back row; in a window it opens beside it as in IntelliJ | A phone is too narrow for two menus side by side | the user (their request) | 3631bc4; `docs/plans/main-menu.md` |
| D7 | A right click opens the menu at the pointer | On a phone a right click or long press opens the menu in the middle of the window (gutter menus at the press point) | A menu at a finger near the edge would be cut or hidden under the hand | ui; **waiting for the user** | a88291e; `docs/intellij-look.md` menu placement table |
| D8 | IntelliJ's dialogs: the system's close control; a product icon at the title's left on Windows; in COMPACT the top divider line only on Windows | An × close button on Windows, Linux and Android (none on a Mac); no product icon on Windows; both divider lines on every system | Ideate draws its own dialog frame; the user asked for the dividers | the user for the dividers; ui for the × and the icon, **waiting for the user** | d525510; `docs/plans/dialog-look.md` questions 2 to 4 |
| D9 | The welcome project's feature buttons: `getButtonsPerRow` | They wrap to the width on a phone | The fixed count does not fit a phone | ui; **waiting for the user** | 4b6d61c; `docs/plans/welcome-editor-buttons.md` |
| D10 | Search Everywhere's header keeps tabs and actions in one row at any width IntelliJ has | At phone width the tabs scroll sideways and the header actions keep IntelliJ's sizes at the row's right end; at desktop width nothing differs | The tabs do not fit a phone; the rejected option was a second row for the actions | runtime, approved by fable; **waiting for the user** | `SearchHeaderRow` in `SearchEverywherePopup.kt`, 8de6d35; `docs/plans/search-everywhere-actions.md`, addendum 2026-12-02 06:37 |
| D11 | The client decides whether Undo is enabled from its own undo manager | For a file whose undo history Ideate does not know, the keyboard bar's Undo asks the backend for the `$Undo` update; until the answer Undo stays enabled; the answer is dropped when the backend changes the document | Ideate has no undo history for a file it did not edit in this session | runtime; **waiting for the user** | `EditSession.undoAvailable` / `backendUndo`, `ClientSession.askUndo`, feb837b + a4da982 (rows 147, 152) |
| D12 | An auto-hiding floating toolbar box (open-in-browser) shows only on `EditorMouseMotionListener.mouseMoved` in `EditorFloatingToolbar` | A touch press in the editor (`PointerType.Touch`) also shows it; a mouse press does not, as in IntelliJ | A touch screen sends no moves, so the phone would never show the box | intellij-head, 2026-12-16 | `showsFloatingToolbar` in `EditorFloatingToolbar.kt` (issue 443) |
| D13 | JetBrains Client has no join-link field; IntelliJ's password field (`JBPasswordField`) has no reveal button | The connect page's Join link field shows the `jt` token as `•` dots, with a reveal button at its right end copied from IntelliJ's text field extension (`TextFieldWithPopupHandlerUI.IconButton`, `expui/general/show.svg` / `expui/actions/toggleVisibility.svg`); the semantic tree and screen readers get only the masked link, also while it is revealed | The user asked for the token to be masked with a reveal button, which also protects it in screen shares and agent screenshots | the user, 2026-12-16 (issues 283, 302) | `JoinLinkField` in `connect/JoinLinkField.kt`; `docs/plans/join-link-mask.md` |
| D14 | `UserFocusManager.updateCurrentFocus` sends a tool window's focus as `RdToolWindowFocusLocation(id, tab name, path)`, the path naming the focused component inside the window (`collectNodesPath`) | Ideate sends an empty path | Ideate has no Swing component tree to describe; the backend then marks the tool window's own component focused | intellij-head, 2026-12-16 | `ClientSession.sendUserFocus` (issue 448); `docs/plans/editor-focus-for-backend.md` |
| D15 | With no project frame left, `ThinClientWelcomeManager.showWelcomeScreenOrExit` exits JetBrains Client (`Application.exit`), after the backend's exit question (`UnattendedHostClientApplicationListener`) | The question is asked the same way; where the client would quit, Ideate ends the session and shows the connect screen. Quitting Ideate itself (Cmd+Q) does quit after the answer, as the client does. In the question's text, "the JetBrains Client" and "JetBrains Client" read "Ideate"; everything else is the backend's | The connect screen is Ideate's welcome, and one Ideate serves many backends, so quitting the app would drop the others | intellij-head, 2026-12-16 | `ClientSession.notifyHostAboutClientExit`, `ConnectController` leaving on `SessionState.exited` (issue 455), `ConnectController.quit` (issue 490), `withOwnName` (issue 491, decided by the user 2026-12-19, "the" dropped 2026-12-23); `docs/plans/close-project.md` |
| D16 | An empty breakpoint expression field (Log box, Condition, Evaluate and log) is sent to `XBreakpointApi.createDocument` in the file's language: `XDebuggerEditorBase.setExpression` takes `LanguageUtil.getFileLanguage(sourcePosition.file)`, e.g. `{"id":"JAVA"}` | Ideate sends the language of the breakpoint's other expression (the condition for the Log box, the log expression for Condition), else `null` | Ideate does not know a file's language. The backend accepts `null`: `createBackendDocument` passes it to the breakpoint type's editors provider, which takes the language from the source position's context. A file-extension table would leave a Groovy, Scala or XML logpoint with no field | intellij-head (issue 444) | `ExpressionDocuments.createDocumentArgs`; `docs/plans/breakpoint-expression-editor.md` |
| D17 | Search Everywhere's Actions tab: `GotoActionModel.collectActions` walks the client's own action tree, which lacks groups from modules the client excludes in frontend mode (e.g. `intellij.vcs.git.backend` and its `Git.MainMenu` in `VcsGroups`), so Push… has no location | Ideate walks the backend's tree and shows Push… under `Git` (its `Git.MainMenu` path is visible) | The protocol does not say which module a group comes from; matching would need a client-version-bound list of excluded groups. Cosmetic | intellij-head, 2026-12-16 (issue 244, option b) | `ActionSearch.location`; `docs/plans/search-everywhere-actions.md`, addendum "row 90 / #244" |
| D18 | IJent's mutual TLS certificates (`MutualTlsCertificatesFactory`): the CA, server and client keys are all Ed25519, signed with Ed25519 | Where the platform has no Ed25519 `KeyFactory`, all three are ECDSA P-256 keys signed with SHA256withECDSA; names, SANs, key usages and validity stay as JetBrains Client has them. A desktop JVM has Ed25519, so desktop keeps it | Android 14 (API 34) has no Ed25519 `KeyFactory` (`NoSuchAlgorithmException: Ed25519 KeyFactory not available`), so its TLS (Conscrypt) can't read or sign with the client key; loading the key through BouncyCastle would not help, since Conscrypt still has to sign the handshake. IJent (rustls) accepts P-256: checked live on desktop, 2026-12-21. Back to Ed25519 once Android's KeyFactory has it: `KeyType.forPlatform` then picks it on its own | intellij-head, 2026-12-21 (issue 492) | `MutualTlsCertificatesFactory.KeyType` in `session/Ijent.kt`; `IjentTlsTest` (android); `docs/plans/ijent.md` |
| D19 | Paths in the shell command are read on the client's own disk: `LocalTerminalStartCommandBuilder.convertShellPathToCommand` keeps a shell path as one argument only if `isAbsoluteFilePathAndExists(shellPath)` on the client, else splits it with `ParametersListUtil.parse`; `LocalShellIntegrationInjector.addBashRcFileArgument` expands `~` in a user's `--rcfile` with the client's home (`OSAgnosticPathUtil.expandUserHome`) | Both are read on the backend's machine through IJent: the shell path with `stat` (symlinks followed), `~` with `getUserHome`. Shell path `/opt/my shell/zsh` (a file on the backend): JetBrains Client on a phone `[/opt/my, shell/zsh, --login, -i]`, Ideate `[/opt/my shell/zsh, --login, -i]`. `--rcfile ~/.bashrc_extra`: JetBrains Client on a phone `JEDITERM_USER_RCFILE=/data/user/0/io.github.safeuq.ideate/.bashrc_extra`, Ideate `/Users/me/.bashrc_extra` | The shell runs on the backend's machine, and a phone has neither its shells nor its home. JetBrains Client's own code marks the gap: "TODO: OS of the target environment should be used here. But to understand the target environment, we need to parse the shell command... This loop need to be untangled." On a Mac client with a Mac backend for the same user both give the same result | intellij-head, 2026-12-21 (issue 492) | `LocalTerminalStartCommandBuilder.convertShellPathToCommand` in `session/terminal/LocalOptionsConfigurer.kt`; `LocalShellIntegrationInjector.expandUserHome`; `ReworkedLocalTerminalRunnerTest` (`aSpacedShellPathOnTheBackendStaysOneArgument`, `aUsersRcfileExpandsWithTheBackendsHome`); `docs/plans/ijent.md` |
| D20 | JetBrains Client keeps the workspace file's state in memory and writes `workspace/<id>.xml` when the project is saved (`SaveAndSyncHandlerImpl`: when the frame loses focus, after the IDE is idle for `inactiveTimeout` seconds, on closing the project) | Ideate writes the file right after each change: the editor tabs (`FileEditorManager`), the tool window layout, `ProblemsViewState`, `StructureViewState`, and the terminal tabs (`TerminalTabsStorage`, at most every 300 ms as `TerminalTabsPersistence` samples them). Values and format are JetBrains Client's | Ideate has no component store and no save points; on a phone the app can be killed without a closing step, so a write at "project save" may never come | intellij-head, 2026-12-21 (issue 492) | `JetBrainsWorkspace` (`save`, `saveLayout`, `saveProblemsOptions`, `saveStructureTab`, `saveTerminalTabs`); `TerminalTabsStorage.updateStoredTabs`; `docs/plans/ijent.md` |
| D21 | The first show of the Terminal window moves the backend's stored tabs once (`TerminalTabsStorageMigration.getBackendTabsOnce`): `runWithModalProgressBlocking` waits up to 2 s for `getStoredTabs`, with the UI blocked behind a modal progress | Ideate waits on a background thread, with no modal and the same 2 s limit; an empty window shows a waiting tab named `Remote` meanwhile, which the restored tabs replace in one change, or which starts as the new tab when there are none | Blocking the UI thread freezes Android (and a modal has no place in a phone layout); head asked for the tabs' loading state instead of an empty window | intellij-head, 2026-12-21 (issue 492) | `TerminalSessions.toolWindowShown`, `ClientSession.terminalToolWindowShown`; `TerminalTabsRestoreTest` (`aWaitingTabShowsWhileTheStoredTabsLoad`, `aTabOpenedDuringTheRestoreKeepsTheStoredTabs`); `docs/plans/ijent.md` |
| D22 | An OSC 8 `file:` link (`Osc8HyperlinksRenderer` → `UrlFilter.FileUrlHyperlinkInfo`) is looked up on the client's own disk (`LazyFileHyperlinkInfo` → `StandardFileSystems.local()`); a `file:…/x.html` target opens in the client's browser (`OpenUrlHyperlinkInfo`); a missing file shows `Messages.showErrorDialog` "Cannot find file …" | Ideate opens the backend's file at that path, at its line and column (`ClientSession.open`, the backend VFS's `findFile`), `.html` files included; a missing file shows the same error dialog and is logged. `file:///Users/me/p/src/Main.java:5:3`: JetBrains Client on a phone finds no such file, Ideate opens the backend's `Main.java` at line 5, column 3 | The shell runs on the backend's machine (IJent), so its `file:` paths name the backend's files; Ideate has no files of its own, and the client's browser can't open a file on the backend's machine (on Android there is no such path at all). On a Mac client with a Mac backend for the same user both open the same file, apart from `.html` | intellij-head, 2026-12-22 (issue 492) | `terminalFileUrl` in `session/terminal/TerminalHyperlinks.kt`; `ClientSession.open(TerminalFileUrl)`; `CannotFindFileDialog`; `TerminalScreenTest` (`anOsc8FileTargetIsALinkToTheFileAtItsLineAndColumn`, `fileUrlsAreReadAsUrlFilterReadsThem`), `TerminalFileLinkTest`; `docs/plans/terminal-parity.md` |
| D23 | A join link opened while a session is open doesn't end that session; the first window stays connected (issue 457, docs/plans/second-join.md) | Ideate has one window. When the backend accepts the new link, the connection shown before ends: every session on it stops, its backend keeps running and no exit question is asked. If the new link fails, the first connection stays | One window can show one connection; the old one stayed connected with no screen and nothing could close it | intellij-head, 2026-12-23 (issue 458) | `ConnectController.startSession`; `SecondJoinTest.anAcceptedLinkEndsTheConnectionBefore` |
| D24 | "Don't ask again" in the question before closing a running process (`TerminateRemoteProcessDialog`) sets `GeneralSettings.processCloseConfirmation` to `TERMINATE`, written to `options/ide.general.xml` in the client's config folder | Ideate reads that setting as JetBrains Client does (`TERMINATE` or `DISCONNECT`: no question), but keeps a tick made in Ideate in its own data folder: the line `processCloseConfirmation=TERMINATE` in `exit-choices.properties` (Android: the `exitChoices` preference). It never writes `ide.general.xml`. A tick in Ideate doesn't change JetBrains Client | That file holds the user's app-wide IntelliJ settings, and a running client can overwrite it | intellij-head, 2026-12-23 (issue 492) | `ExitChoices.writeTerminateSilently`, `JetBrainsWorkspace.asksBeforeTerminating`, `ClientSession.answerTerminate` |
| D25 | A link that the backend declines, or that can't connect, shows "Connection Declined by Host: User Declined" or the client's own error, with no next step | On the connect screen Ideate says why (declined, restarted, not reachable) and how to get a new link: `remote-dev-server.sh status`, in Termux `intellij-backend link`. With a session open, the window stays JetBrains Client's (issue 457) | JetBrains Client is started by Gateway, which gets a new link itself; in Ideate the user has to | intellij-head, 2026-12-23 (issue 510) | `linkFailedText` in `ConnectController.kt`; `LinkFailedTextTest` |

Not entries, on purpose:

- Things Ideate has and the client does not have at all (the phone layouts, the keyboard bar and where it shows,
  the This device page): these are additions with their own specs, not a different way of doing what the client
  does. Example: the keyboard bar showing while the commit message box has the focus (feb837b, row 139).
- Missing work (e.g. the gutter menu acting on the caret line, fold state lost on reconnect): these are rows in
  `docs/pending.md`.
- The window size sent only in the wide layout (988c6c6): gone with D1.

Runtime could not tell its commits from ui's for the time before its notes begin, so older deviations may still be
missing; a session that finds one adds it as the next number.
