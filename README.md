# Ideate

A native client for IntelliJ's split mode (remote development), written with Compose. It connects to an IntelliJ backend and shows IntelliJ's Project and Structure tool windows and an editor with the backend's highlighting and completion, in IntelliJ's Islands Dark look. It runs as an Android app (Ideate) and on the desktop JVM.

Ideate is an independent project. It is not affiliated with, endorsed by or sponsored by JetBrains s.r.o. JetBrains and IntelliJ IDEA are trademarks of JetBrains s.r.o.

The backend side, IntelliJ running on an Android phone in Termux with our JBR build and the `intellij-backend` script the app calls, is in [safeuq/intellij-backend-android](https://github.com/safeuq/intellij-backend-android). The contract between the two is in its [`connections.md`](https://github.com/safeuq/intellij-backend-android/blob/main/docs/connections.md).

```
compose/        shared code: connection/ (TLS, frames, rd wire), session/ (rd models), ui/
desktop/        the JVM launcher (./gradlew :desktop:run)
android/        the Android app (./gradlew :android:assembleDebug)
spikes/         rd-on-art (rd and the protocol models on ART), session-capture (summarizes an rd trace)
docs/           all documentation (below)
```

| Doc | What |
|---|---|
| [`client.md`](docs/client.md) | code layout and modules; run the desktop build |
| [`deviations.md`](docs/deviations.md) | every place where Ideate on purpose does something else than JetBrains Client or IntelliJ, with the reason; new deviations are added here |
| [`android-app.md`](docs/android-app.md) | build, install and run the Android app |
| [`release-dmg.md`](docs/release-dmg.md) | build the macOS disk image of the desktop app (`:desktop:packageDmg`): what is bundled, how it was checked, what is open before a public release |
| [`split-protocol.md`](docs/split-protocol.md) | how JetBrains Client talks to the backend, and running rd on Android |
| [`edit-protocol.md`](docs/edit-protocol.md) | the editing messages in detail |
| [`edit-protocol-client.md`](docs/edit-protocol-client.md) | how JetBrains Client sends edits, guesses their result, rebases on the backend's answers, retries and recovers (decompiled) |
| [`edit-protocol-backend.md`](docs/edit-protocol-backend.md) | how the backend runs, checks and answers edit requests: version checks, retry and silent-drop rules, offset shifting, response contents (decompiled) |
| [`completion-protocol.md`](docs/completion-protocol.md) | code completion over Fleet RPC |
| [`structure-protocol.md`](docs/structure-protocol.md) | the Structure tool window over rd (`CodeStructureTreeModel`), and the Fleet RPC `StructureTreeApi` the Ctrl+F12 popup uses |
| [`tool-windows.md`](docs/tool-windows.md) | which tool windows the backend has (`ToolWindowModel`), how the bar orders them and what goes under ⋯; the Project view's panes (Project, Packages, scopes) and the BeTreeGrid the backend draws them with |
| [`action-protocol.md`](docs/action-protocol.md) | context menus from the backend (`AsyncActionsModel.expandGroup`) and running their actions (`RdCallActionRequest`); which items Ideate greys out |
| [`lux-protocol.md`](docs/lux-protocol.md) | backend Swing dialogs over rd (Lux): a remote canvas of draw operations, how JetBrains Client shows them, why the semantic BeDialog route isn't used, and a plan for Ideate |
| [`mobile-layout.md`](docs/mobile-layout.md) | the main window on phone and tablet, portrait and landscape: bars, swipes, which layout when |
| [`intellij-look.md`](docs/intellij-look.md) | IntelliJ's Islands Dark look: colors, fonts, metrics, icons |
| [`ui-components.md`](docs/ui-components.md) | plan: one shared component per IntelliJ widget, laid out like Jewel, styled from Islands Dark theme keys |
| [`ssh-connections.md`](docs/ssh-connections.md) | plan for the SSH page (Gateway's SSH connections): how Gateway finds IDEs and recent projects on a host, opens a project, and forwards the port |
| [`local-backends.md`](docs/local-backends.md) | plan for the desktop's This computer page: find installed IDEs (Toolbox, Applications folders), list projects from IDE and backend history, start, stop and reconnect without pasting a link |
| [`feature-parity-plan.md`](docs/feature-parity-plan.md) | plan for undo/redo, Cmd+Click (go to declaration or usages), Search Everywhere, Find in Files and Find in the editor: how IntelliJ and JetBrains Client do each, the design and the open questions |
| [`plans/project-widget-popup.md`](docs/plans/project-widget-popup.md) | plan for the project widget's popup (New Project…, Open…, Clone Repository…, open and recent projects): how IntelliJ builds it, what JetBrains Client leaves out, the design and the open questions |
| [`plans/problems-view.md`](docs/plans/problems-view.md) | plan for the Problems tool window (File and Project Errors tabs) and problems in the editor (scrollbar marks, hover text, the corner counter): how JetBrains Client builds each on its own side, the design in four phases |
| [`plans/main-menu.md`](docs/plans/main-menu.md) | plan for the main menu (pending row 42): the macOS system menu bar and IntelliJ's three-line main menu button elsewhere; how IntelliJ builds each, what JetBrains Client sends (traced), what the backend answers Ideate (41 requests, 188 ms for the whole tree), and the phases with their live checks |
| [`plans/run-toolbar.md`](docs/plans/run-toolbar.md) | plan for the main toolbar's run controls (configuration selector, Run, Debug, Stop, More Actions): how IntelliJ builds them, what JetBrains Client sends for each, the design and the open questions |
| [`plans/debug-tool-window.md`](docs/plans/debug-tool-window.md) | plan for the Debug tool window (issue 508): the debugger messages the backend sends, JetBrains Client's class for each, the measured layout and the build steps |
| [`plans/dialog-look.md`](docs/plans/dialog-look.md) | plan for dialogs with a title bar and dividers (pending row 55): title bar, line, content, line, action buttons, as IntelliJ's `COMPACT` dialog style and its `DialogHeader`; the existing `DialogWrapper` model, the sizes and theme keys, the steps and live checks |
| [`plans/tool-window-layout.md`](docs/plans/tool-window-layout.md) | research and plan for the tool window layout (pending rows 71 and 72): why Ideate forgets the open windows and sizes, how the backend saves sizes measured in its own frame into IntelliJ's layout file, and how JetBrains Client sends its window size (`IdeFrameSynchronizerModel`) |
| [`plans/pull-requests-window.md`](docs/plans/pull-requests-window.md) | the Pull Requests tool window (issue 270): logged-out comparison with JetBrains Client; the stripe gaps it found (issues 468, 469) |
| [`plans/terminal-parity.md`](docs/plans/terminal-parity.md) | terminal parity with IntelliJ (issue 492): each gap checked against a live JetBrains Client, the client class to copy for each, what Ideate reuses, and the build order |
| [`plans/terminal-port-forwarding.md`](docs/plans/terminal-port-forwarding.md) | the bar above the terminal's output with the ports its programs listen on, and forwarding them to this device (issue 493): IntelliJ's classes, the layout, and what Ideate does |
| [`plans/ijent.md`](docs/plans/ijent.md) | how JetBrains Client reaches the backend machine through IJent (deploy RPC, RD port forward, gRPC process API), Termux, Mac and APK-size answers, and the sized plan for moving Ideate's terminal onto it (issue 492) |
| [`plans/coverage-marks.md`](docs/plans/coverage-marks.md) | issue 881: the coverage bars in the editor's gutter: what the backend sends, IntelliJ's place, width and colours, and the two parts of the work |
| [`plans/connection-widget.md`](docs/plans/connection-widget.md) | the connection widget and its popup, Backend Status Details (issue 518): JetBrains Client's classes and models, the measured sizes, what is built and which tabs are still to come |
| [`plans/search-everywhere-tabs.md`](docs/plans/search-everywhere-tabs.md) | research and plan for Search Everywhere's tabs (pending row 73): why All, Actions and Text don't switch (not wired, a notice instead), the Tab key IntelliJ binds to next/previous tab, and the hover: in Islands IntelliJ paints these tabs with the tool window header-tab painter (`IslandsTabPainter`) |
| [`plans/typing-out-of-step.md`](docs/plans/typing-out-of-step.md) | row 99: typing many lines in one go; which inputs give "beyond recovering" retries and why (as JetBrains Client), why newlines alone can be lost, and the safety net that takes the backend's state then |
| [`plans/regression-tests.md`](docs/plans/regression-tests.md) | rows 113 and 116: a test for every fixed bug; replay tests without a backend, backend tests in `:compose:backendTest`, and how the backend (IntelliJ IDEA `idea-2026.3-aarch64.dmg`) would be downloaded like JetBrains Client; proposal, nothing built |
| [`plans/protocol-replay-tests.md`](docs/plans/protocol-replay-tests.md) | rows 113, 116, 118 part 2, 122, 143: tests against a fake backend (a second rd protocol in the test's process), the seam in `BackendConnection`, the phases and their failing-first checks; plan, nothing built |
| [`plans/settings-and-project-structure.md`](docs/plans/settings-and-project-structure.md) | row 157: the Settings window (Ideate's own, backend pages over `RemoteSettingsModel`, which pages are the client's and which the backend's) and Project Structure (a backend Lux dialog); read from JetBrains Client's classes, nothing run live, nothing built |
| [`plans/text-effect-lines.md`](docs/plans/text-effect-lines.md) | row 156: why the ⌘-hover underline can look thinner than IntelliJ's although the arithmetic is the same (the baseline is not on a whole pixel), IntelliJ's numbers for JetBrains Mono 12 and 13, and the plan to measure and fix |
| [`plans/ligatures.md`](docs/plans/ligatures.md) | row 169: where JetBrains Client takes the editor's and the terminal's ligature setting from (the client's own `editor-font.xml` and `terminal-font.xml`, separately; default off), what Ideate does (always on), and the smallest change to read them |
| [`plans/client-layout-inspector.md`](docs/plans/client-layout-inspector.md) | row 165: reading JetBrains Client's layout (component bounds, insets, baselines, editor line metrics, pictures) from inside its Java process with the test driver the client already ships, no mouse needed; and the rule that every UI change carries a layout table against the client |
| [`plans/ui-text-line-box.md`](docs/plans/ui-text-line-box.md) | row 171: why UI text sits 0.5 to 1 unit lower than in JetBrains Client (Swing rounds ascent and descent up to whole units: Inter 13 is 13 + 4 = 17 high; Compose's box is 16), why the text's width was never different (same font files; the client's 187 was derived, not measured), and the proposed line box fix with its test |
| [`plans/client-frame-layout-values.md`](docs/plans/client-frame-layout-values.md) | rows 180, 182, 183, 184: the client's stripe, tool window header, editor tab and status bar sizes read with intellij-inspector (normal density); what they say about each row |
| [`plans/compose-control.md`](docs/plans/compose-control.md) | row 167: moving the agent window control code (the `compose-control` MCP server, registered as `ideate-window` until 2026-12-05, `ComposeWindowInput`, the agent cursor, the stdio bridge) into its own repository `compose-control`, which names change, and how ideate-editor then uses it (git submodule and included build) |
| [`plans/backend-tool-windows.md`](docs/plans/backend-tool-windows.md) | row 47: every tool window the backend registers, whether Ideate shows it and its content draws, and the header actions (gear menu, title buttons, header toolbar) Ideate doesn't draw yet; plan to add them |
| [`plans/intention-popup.md`](docs/plans/intention-popup.md) | row 102: the Alt+Enter list is the backend's list popup; why it showed at the top and ran nothing on a click, and the changes (at the caret, a click is a final choice, Show Context Actions enabled) |
| [`plans/message-bundle.md`](docs/plans/message-bundle.md) | the message bundle (pending row 50): user-facing texts in `messages/IdeateBundle.properties` read by `IdeateBundle.message`, the Android packing check, key naming, the test, and the list of texts still in code |
| [`plans/stacked-split-phone.md`](docs/plans/stacked-split-phone.md) | plan for split tool windows on a phone held upright (pending row 64): which windows have a side-by-side split and how each is drawn, why the Git log can only be cut from the backend's picture, finding the divider in the bitmap, the sizes told to the backend, the height choice for the user, and the standard for Services and Debug |
| [`plans/gutter-icons.md`](docs/plans/gutter-icons.md) | row 155: gutter icon clicks as JetBrains Client runs them (`editor:LINE_MARKERS_AREA:gi=<highlighter id>:kd=<kind>`), the left/right click rules from EditorGutterComponentImpl, every icon of a line with IntelliJ's sizes, and what tooltips and breakpoints still need |
| [`plans/join-link-mask.md`](docs/plans/join-link-mask.md) | issues 283 and 302: the connect page's join token masked with a reveal button, IntelliJ's text field extension measured in JetBrains Client, and why the semantics need their own override (D13) |
| [`plans/second-join.md`](docs/plans/second-join.md) | issue 457: a second join link while a session is open; JetBrains Client keeps the first session and fails the second in its own "Remote Development" window (join tokens work once); the open session now stays, the window is next |
| [`plans/library-tab-reopen.md`](docs/plans/library-tab-reopen.md) | issue 301 (b): a JDK source tab reopened after a restart shows 192 errors and the wrong scroll while a ⌘B open is clean; what JetBrains Client sends on reconnect (traced) and how to take such a trace |
| [`plans/check-box-gap-and-icon-button-focus.md`](docs/plans/check-box-gap-and-icon-button-focus.md) | Check box label gap (449) and IconButton focus and press (456), measured at normal density |
| [`plans/logpoint-inline-box.md`](docs/plans/logpoint-inline-box.md) | issue 450: the logpoint inline "Log:" box (closed `intellij.debugger.logpoints.frontend`), when it shows, what it sends, sizes measured at normal density, and the block-inlay rows it needs |
| [`plans/inline-hints.md`](docs/plans/inline-hints.md) | issue 601: parameter names and inferred types inside a line: the two rd models, the bytes of a declarative hint, sizes measured in the client, and the one column ↔ x mapping of a row |
| [`plans/window-bounds.md`](docs/plans/window-bounds.md) | issue 631: position and size of the windows on reopening: IntelliJ's rules, the file, and how the window finds its place before the project is known |
| [`plans/this-device-projects.md`](docs/plans/this-device-projects.md) | issue 633: the This device page's projects as on IntelliJ's welcome screen: measured sizes, behaviour, what the refresh costs |
| [`plans/frontend-actions.md`](docs/plans/frontend-actions.md) | the 116 actions with a shortcut that JetBrains Client runs itself and Ideate has no code for, with the part they need, and the notice for a shortcut that does nothing |
| [`plans/quick-documentation.md`](docs/plans/quick-documentation.md) | the documentation popup of F1: its calls, the sizes measured in JetBrains Client, how the backend's HTML is shown, and what is left out |
| [`plans/notifications.md`](docs/plans/notifications.md) | issues 587 and 664: the backend's notifications, macOS shortcut conflicts and refused ports as balloons: what the client does, the sizes, what is left |
| [`plans/soft-wraps.md`](docs/plans/soft-wraps.md) | issue 602: soft wraps: the client alone breaks lines, the break rules, the places that assume one line is one row, the two sides of a wrap, and the steps |
| [`plans/breakpoints-dialog.md`](docs/plans/breakpoints-dialog.md) | issue 538: the View Breakpoints dialog (⇧⌘F8): what JetBrains Client shows, its data and sizes, and the two parts it is built in |
| [`plans/breakpoint-expression-editor.md`](docs/plans/breakpoint-expression-editor.md) | issue 444: breakpoint condition, log expression and Log box fields as code editors on backend documents (`XBreakpointApi.createDocument`, `bindToBackend`): the client flow, what Ideate has, what to trace and measure first, build steps |
| [`plans/unconfirmed-edits.md`](docs/plans/unconfirmed-edits.md) | issue 689: edits the backend hadn't confirmed go back into the file at the next connection: what is kept, how the file is found again, the merge, the cases |
| [`plans/merge-window.md`](docs/plans/merge-window.md) | plan for a merge window with three texts (issue 690): what the backend sends when it opens one, what Ideate shows today, IntelliJ's classes for each part, the layout on a phone |
| [`plans/recent-files.md`](docs/plans/recent-files.md) | Recent Files and Switcher (issue 676): the backend's calls, the popup's rules and measured sizes, what is left out |
| [`plans/editor-strips.md`](docs/plans/editor-strips.md) | the notes over and under an editor (issue 752), e.g. "JDK is missing" with its link: what the backend sends, IntelliJ's classes, measured sizes, how a phone shows them, what is left out |
| [`plans/editor-splits.md`](docs/plans/editor-splits.md) | editor splits (issue 737): who owns them in JetBrains Client, IntelliJ's rules, one file in two windows, measured layout, phone and tablet, the four pushes |
| [`plans/editor-tabs.md`](docs/plans/editor-tabs.md) | editor tabs (issues 991, 992, 853): the folder for files with the same name, the path as tooltip, the measured Editor Tabs page |
| [`plans/editor-windows.md`](docs/plans/editor-windows.md) | editor tabs in a window of their own (issue 738): what JetBrains Client does and saves, how Ideate holds the windows' trees, the steps |
| [`plans/file-previews.md`](docs/plans/file-previews.md) | files with a preview (issue 739): who makes it, IntelliJ's classes, measured sizes, what a preview may load, the order of the pushes; pictures in a tab (issue 768) |
| [`plans/zoom-ide.md`](docs/plans/zoom-ide.md) | Zoom IDE (issue 740): the steps and actions, where the zoom is kept, what happens to painted panels, sizes and layouts, the balloon, dialogs and open popups |
| [`plans/docked-popups.md`](docs/plans/docked-popups.md) | popups docked to the bottom edge on small screens (issue 858): what the user chose and rejected, the shared placement, the caret, the order, the checks |
| [`plans/tree-several-rows.md`](docs/plans/tree-several-rows.md) | several selected rows in a tree (issue 842): which trees, clicks and keys, what the backend is told, new row ids, the menu, touch, the order of the pushes |
| [`plans/tree-row-dragging.md`](docs/plans/tree-row-dragging.md) | dragging rows in Project (issue 866): what a drop on a folder or an editor does, what the backend is told, IntelliJ's classes and values, what is left out |
| [`plans/file-transfer.md`](docs/plans/file-transfer.md) | files between Ideate's computer and the backend (issues 938, 869): dropping files on Project, dragging rows out, Download File to Local Machine, the transfer protocol, the five pushes, what was decided |
| [`plans/saved-passwords.md`](docs/plans/saved-passwords.md) | saved passwords (issue 906): how the backend asks the client for a login, what each answer leads to, the question before the first access, and where Ideate keeps passwords on each system |
| [`plans/android-fast-typing.md`](docs/plans/android-fast-typing.md) | issues 895, 896, 897: a keyboard language that turns Latin letters into another script loses letters typed fast; the measurement and a possible remedy |
| [`plans/editor-markup.md`](docs/plans/editor-markup.md) | highlights in large files (issue 928): what one letter costs, which IntelliJ classes the parts follow, the three steps, the measurements |
| [`plans/session-state-groups.md`](docs/plans/session-state-groups.md) | the fields of `SessionState` in groups (issue 810): why, which fields go where, in what order, the rules for new state |
| [`plans/preview-tab.md`](docs/plans/preview-tab.md) | Enable Preview Tab (issue 835): when a file opens in a tab the next one replaces, what makes it a normal tab, IntelliJ's classes, what is left out |
| [`plans/colour-chooser.md`](docs/plans/colour-chooser.md) | the colour chooser (issue 1004): IntelliJ's popup and dialog, what a remote client is asked, what happens in Ideate today, the smallest useful version |
| [`plans/inspection-results.md`](docs/plans/inspection-results.md) | the results of Inspect Code (issue 1044): what the backend sends, what JetBrains Client shows, the smallest version in steps |
| [`plans/saved-screen.md`](docs/plans/saved-screen.md) | the screen kept for the next start on Android (issue 1120): why it made Ideate stop responding, what it holds now, sizes |
| [`mcp/setup.md`](docs/mcp/setup.md) | set up the two MCP servers that let an agent see and drive the running desktop app (Compose Hot Reload's, and Ideate's own for clicks at points) |

Every finding goes into the matching doc in the same commit as the work; a new doc gets a row above.

## License

Ideate's own code is under the [Apache License 2.0](LICENSE). Parts from other projects are listed in [NOTICE](NOTICE). The JetBrains and other libraries that the build downloads keep their own licenses.
