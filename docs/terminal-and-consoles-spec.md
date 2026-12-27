# Terminal and consoles (spec): how IntelliJ 263 and JetBrains Client build them

Spec, 2026-11-21. What IntelliJ IDEA 2026.3 (263.7307.200) and JetBrains Client 263.7307.200 do in the five
places that show process output: the Terminal, Run, Debug, Build and Services tool windows. It covers both
the UI (what IntelliJ draws, with which settings) and the split-mode wire (what the backend sends a client).
Ideate's plan to build the same is a separate document: `terminal-and-consoles-plan.md`.

Sources:

| Short name | Path |
|---|---|
| IC | `/Users/safeuq/Files/Libraries/intellij-community-263.7307.200` (open sources) |
| client | `~/Library/Caches/JetBrains/JetBrainsClientDist/JetBrainsClient-263.7307.200-…/IntelliJ IDEA.app/Contents`, classes read with `javap -c -p` (`/Users/safeuq/.sdkman/candidates/java/current/bin/javap`) |
| protocol jar | client `lib/intellij.platform.split.protocol.jar` (`com.jetbrains.codeWithMe.model`, `com.jetbrains.rd.ide.model`) |
| model jar | client `lib/intellij.rd.ide.model.generated.jar` (`com.jetbrains.ide.model.uiautomation`: the `Be*` controls) |
| terminal jars | client `plugins/terminal/lib/terminal.jar`, `plugins/terminal/lib/modules/intellij.terminal.frontend.jar` (867 classes), `intellij.terminal.frontend.split.jar` (33) |
| JediTerm | client `lib/intellij.libraries.jediterm.core.jar` (the emulator, 176 classes, Java 11 bytecode) |

Tags: **[Seen code]** = read in the named source or class. **[Seen run]** = recorded against a test backend
(2026-11-21, IntelliJ IDEA 263.7307.200 on macOS, projects `gradle-smoke` and `smoke`, see section 10).
**[Inferred]** = follows from code but not read or run. **[Open]** = not known.

## Contents

1. Where output shows
2. Terminal: the UI (reworked engine)
3. Terminal: the split-mode wire
4. JediTerm core: the emulator API
5. Console view: the UI
6. Console view: the split-mode wire
7. Lux panels with client-drawn controls
8. Run and Debug tool windows
9. Build tool window
10. Services tool window
11. Probe record (2026-11-21)
12. Open questions

---

## 1. Where output shows

| Place | Tool window id | IntelliJ class that draws it | How a split-mode backend sends it (default settings) |
|---|---|---|---|
| Terminal | `Terminal` (bottom) | `TerminalView` (reworked engine) | not a backend tool window; the client registers it. Bytes over rd `TerminalModel` (classic path) or IJent (JetBrains Client's default) |
| Run | `Run` (bottom) | `RunContentManager` → `RunnerLayoutUi` → `ConsoleViewImpl` | backend tool window; each run a `BeTab` whose content is a Lux panel; the console inside it is a client-drawn `BeConsoleViewImpl` |
| Debug | `Debug` (bottom) | same, plus the debugger tabs | **[Open]**, not probed |
| Build | `Build` (bottom) | `MultipleBuildsView` → `BuildView` (tree + console) | backend tool window, same Lux panel; the tree is a client-drawn `BeSplitComponentControl("BuildTree")` fed over Fleet RPC `BuildTreeApi` |
| Services | `Services` (bottom) | `ServiceView` | backend tool window with no tabs; content over Fleet RPC `RunDashboardServiceRpc` |

[Seen run] for the "how" column of Run, Build and Services; [Seen code] for the rest.

---

## 2. Terminal: the UI (reworked engine)

The reworked engine is the default in 263. Paths below are under IC
`plugins/terminal/frontend/src/com/intellij/terminal/frontend` unless named otherwise. [Seen code]

### 2.1 Classes

| Class | Job |
|---|---|
| `toolwindow/TerminalToolWindowTabsManager` (+ `impl/TerminalToolWindowTabsManagerImpl`) | owns the tool window's tabs: create, close, rename, keep across restarts. Sets `toolWindow.setTabActions(TerminalToolwindowActionGroup)` and `setTitleActions(TerminalEmulatorBadgeAction)` |
| `toolwindow/TerminalToolWindowTab` | one tab: a `Content` holding one `TerminalView` |
| `TerminalSessionsManager` | starts sessions and keeps them by id |
| `view/TerminalView` | the widget. Fields: `component`, `gridSize`, `title: TerminalTitle`, `outputModels: TerminalOutputModelsSet(regular, alternative, active)`, `textSelectionModel`, `sessionState`, `keyEventsFlow`, `workingDirectoryFlow`, `shellIntegrationDeferred`; `sendText(text)` |
| `view/impl/TerminalViewImpl` | makes the regular output editor at once and the alternate-buffer editor the first time a program switches to it (vim, less, top); shows the active one |
| `TerminalOutputModel` | the text and styles of one buffer: `textLength`, `lineCount`, `cursorOffset`, `screenTopOffset`, `startOffset`, `firstLineIndex`, `getText(start, end)`, highlightings, OSC 8 links. Old lines are trimmed from the top, so offsets count from `startOffset` |
| `view/impl/TerminalOutputModelController` | applies `TerminalContentUpdatedEvent(text, styles, startLineLogicalIndex, …)` to the model |
| `TerminalSession` | `getInputChannel()` (bytes, resize, signals) and `getOutputFlow()` of `TerminalOutputEvent`: `ContentUpdated`, `CursorPositionChanged`, `StateChanged`, `Beep`, `SessionTerminated`, `InitialState`, shell integration events |
| `view/impl/TerminalEditorFactory` | makes the output and alternate editors (2.3) |
| `view/impl/TerminalCursorPainter` | draws the cursor (2.5) |
| `view/impl/TerminalKeyEventsHandlerImpl`, `TerminalKeyEncodingManager` | key events to bytes with JediTerm's `TerminalKeyEncoder` (2.6) |
| `view/impl/TerminalMouseEventsHandlerImpl` | mouse reports to programs that ask for them; selection otherwise |
| `view/impl/TerminalSearchSession` | Find in the terminal |
| `view/impl/TerminalLineWrapPositionStrategy` | wraps at the grid width, not at word ends |

### 2.2 Tool window, tabs, actions

From IC `plugins/terminal/resources/META-INF/terminal.xml` and `frontend/resources/intellij.terminal.frontend.xml`:

| Item | Value |
|---|---|
| Tool window | `<toolWindow id="Terminal" anchor="bottom" icon="…TerminalIcons.OpenTerminal_13x13">`; the new UI icon is `icons/expui/toolwindow/terminal.svg` in `plugins/terminal/lib/terminal.jar` (also `terminal@20x20.svg`, `_dark` variants) |
| Tab actions (`TerminalToolwindowActionGroup`) | New Tab `Terminal.NewTab` (⌘T on macOS keymaps, Ctrl+Shift+T on `$default`, Ctrl+Shift+` on VSCode keymaps), then `TerminalNewPredefinedSession` (icon `AllIcons.Toolbar.Expand`, the ▾ of predefined shells) |
| Gear (`Terminal.ToolWindowActions`) | Engine ▸ (`Terminal.UseReworkedEngine`, `Terminal.UseClassicEngine`, `Terminal.UseNewTerminalEngine`), Settings (`Terminal.Settings`) |
| Title action | `TerminalEmulatorBadgeAction` |
| Context menu (`Terminal.ReworkedTerminalContextMenu`) | Find, New Tab, Close Tab │ Copy (`Terminal.CopySelectedText`), Paste, Paste from History, Select All │ Clear Buffer, Page Up, Page Down │ Line Up, Line Down, … |

Tab title, from IC `platform/execution-impl/src/com/intellij/terminal/TerminalTitle.kt` (`buildTitle`):

| userDefinedTitle | applicationTitle | defaultTitle | Tab shows |
|---|---|---|---|
| `null` | `null` | `null` | `Local` (bundle key `terminal.default.title`) |
| `null` | `null` | `"Remote"` | `Remote` |
| `null` | `"vim build.gradle.kts"` | `"Remote"` | `vim build.gradle.kts` (cut in the middle to 30 characters with `StringUtil.trimMiddle`) |
| `"Server"` | `"vim …"` | `"Remote"` | `Server` |

A `tag`, when set, is added as `"<title> (<tag>)"`. The full title (tooltip, `buildFullTitle`) does not cut.

### 2.3 The output editor

From `TerminalEditorFactory.createOutputEditor` and IC
`plugins/terminal/src/org/jetbrains/plugins/terminal/block/ui/TerminalUiUtils.kt` (`createOutputEditor`):

| Setting | Value |
|---|---|
| Kind | `EditorFactory.createEditor(document, project, EditorKind.CONSOLE)`; `isRendererMode = true` (read-only, no read-only hint); undo off (`UndoUtil.disableUndoFor`) |
| Scrolling | `isScrollToCaret = false`; no horizontal scroll bar; scroll pane border empty. The alternate editor has no scroll bars at all |
| Gutter | no line numbers, no gutter icons, no folding outline; gutter background not painted; free painter area hidden |
| Other | `isShowingSpecialChars = false`, `isRightMarginShown = false`, `isCaretRowShown = false`, `isBlockCursor = false` (the terminal paints its own cursor); context menu group `Terminal.ReworkedTerminalContextMenu` |
| Wrapping | soft wraps on (`setUseSoftWrapsQuiet`), `isUseCustomSoftWrapIndent = false`, `TerminalLineWrapPositionStrategy`, grid-mode optimizations on, soft wraps under the scroll bar, `EmptySoftWrapPainter` (no wrap marks) |
| Spacing | an empty block inlay of `TerminalUi.blockTopInset` = 6 px above the first line and `TerminalUi.blockBottomInset` = 6 px below the last line (`VerticalSpaceInlayRenderer`); the alternate buffer has none |
| Colors | `TerminalColorScheme` over the global editor scheme (2.4) |
| Font | from `JBTerminalSystemSettingsProviderBase`: `fontPreferences`, `lineSpacing`, `columnSpacing` (as `characterGridWidthMultiplier`), `terminalFontSize`; Settings ▸ Tools ▸ Terminal, defaults follow the editor font |
| Copy on select | `CopyOnSelectionHandler` when the setting is on |

Other `TerminalUi` values: `blockLeftInset` 9, `blockRightInset` 12 (block terminal only), `alternateBufferLeftInset` 4
(`SimpleTerminalView`).

### 2.4 Colors

From IC `platform/execution-impl/src/com/intellij/terminal/JBTerminalSchemeColorPalette.kt` and
`ConsoleHighlighter.java`:

| Terminal color | Scheme key |
|---|---|
| default foreground | foreground of `CONSOLE_NORMAL_OUTPUT`, else the scheme's default foreground |
| default background | color `CONSOLE_BACKGROUND_KEY`, else the scheme's default background |
| ANSI 0–7 | `CONSOLE_BLACK_OUTPUT`, `CONSOLE_RED_OUTPUT`, `CONSOLE_GREEN_OUTPUT`, `CONSOLE_YELLOW_OUTPUT`, `CONSOLE_BLUE_OUTPUT`, `CONSOLE_MAGENTA_OUTPUT`, `CONSOLE_CYAN_OUTPUT`, `CONSOLE_GRAY_OUTPUT` |
| ANSI 8–15 | `CONSOLE_DARKGRAY_OUTPUT`, `CONSOLE_RED_BRIGHT_OUTPUT`, `CONSOLE_GREEN_BRIGHT_OUTPUT`, `CONSOLE_YELLOW_BRIGHT_OUTPUT`, `CONSOLE_BLUE_BRIGHT_OUTPUT`, `CONSOLE_MAGENTA_BRIGHT_OUTPUT`, `CONSOLE_CYAN_BRIGHT_OUTPUT`, `CONSOLE_WHITE_OUTPUT` |
| 256-color and 24-bit (`\e[38;2;r;g;bm`) | used as given |

The 16 keys inherit: the eight base ones fall back to `CONSOLE_NORMAL_OUTPUT`, each bright one to its base
(`CONSOLE_RED_BRIGHT_OUTPUT` → `CONSOLE_RED_OUTPUT`), `CONSOLE_DARKGRAY_OUTPUT` → `CONSOLE_GRAY_OUTPUT`.

### 2.5 The cursor

`TerminalCursorPainter`:

| Shape (from the program, else the setting) | Focused | Not focused |
|---|---|---|
| block (`BLINK_BLOCK`, `STEADY_BLOCK`) | filled cell; the character under it drawn in the background color | an outlined cell (`EmptyBlockCursorRenderer`) |
| underline | a 2 px (`JBUIScale.scale(2f)`) bar at the cell's bottom | same |
| vertical bar | a 2 px bar at the cell's left | same |

- Blinks only when focused and the shape is a blinking one, with the editor's `caretBlinkPeriod`.
- Color: the foreground of the text under the cursor, with contrast adjusted; the scheme's default
  foreground when there is no text style.
- Default shape from Settings ▸ Terminal (`TerminalUiSettingsManager.CursorShape`: BLOCK, UNDERLINE, VERTICAL),
  blinking when `editorSettings.isBlinkCaret`.
- Hidden when the program hides it (`\e[?25l`).

### 2.6 Keys

- Each key becomes bytes through JediTerm's `TerminalKeyEncoder.getCode(keyCode, modifiers)`, with AWT key
  codes (`KeyEvent.VK_*`) and modifiers. Programs switch arrows and keypad to "application" mode
  (`\e[?1h`, `\e=`); the encoder follows (`arrowKeysApplicationSequences()`, `keypadApplicationSequences()`).
- Examples: Up = `\e[A`, or `\eOA` in application mode; Enter = `\r`; Backspace = `\x7f`; Ctrl+C = `\x03`;
  Tab = `\t`; Esc = `\e`.
- Typed text goes as UTF-8. Paste is wrapped in `\e[200~` … `\e[201~` when the program turned bracketed
  paste on (`\e[?2004h`).
- Typing scrolls the output to the bottom. [Inferred]

### 2.7 The alternate buffer

`\e[?1049h` switches to the alternate screen (full-screen programs); `TerminalViewImpl` shows the alternate
editor (no scroll bars, no history), and `\e[?1049l` switches back with the regular history intact.

**Addendum 2026-11-21 (phase 4, how Ideate draws it):** Ideate has its own small renderer
(`ui/terminal/TerminalView.kt`), not the editor's: a Compose canvas over a copy of JediTerm's buffer
(`session/terminal/TerminalScreen.kt`). Seen working against the live backend (PNGs in the phase 4 report):
colors from the scheme keys of 2.4, the 6 dp space above the first line and below the last, a cell grid in the
editor font (JetBrains Mono 12, line height = font height rounded up, line spacing 1.0), a filled block cursor
with the character under it in the background color, scrolling the history, drag selection, Copy / Paste /
Select All / Clear Buffer. Not done yet (marked `ponytail:` in the code): mouse reports to programs, the
terminal font and spacing settings, the editor's caret blink period (500 ms is used), find in the terminal,
IntelliJ's two-step Clear Buffer (Ideate drops the history only). The alternate buffer keeps the same grid as
the regular one (IntelliJ gives it no 6 dp space), so entering vim doesn't resize the shell. The Escape,
Ctrl, Tab and arrow keys of a phone's keyboard are the keyboard bar (plan 6.1); the tab title rule of 2.2 is
`terminalTabTitle`.

---

## 3. Terminal: the split-mode wire

### 3.1 Two paths

| | Classic split path | Reworked engine's path (JetBrains Client's default) |
|---|---|---|
| Where the shell runs | backend machine | backend machine, through the IJent agent |
| Who starts it | backend `BackendTerminalHost$MyProtocolListener` → `BackendTerminalManager.createWidgetForSpecificId(sessionId, …, shellCommand)` (`intellij.terminal.backend.split.jar`) | client: `LocalTerminalDirectRunner` over Eel; in split mode `RdProtocolEelMachine` deploys IJent with Fleet RPC `IjentDeployRemoteApi.deployIjent(IjentTlsServerBootstrap(pem))` → `IjentConnectionResult(forwardedPort, osFamily, arch, parentPidToWatch)`, then gRPC over mutual TLS |
| Wire | rd `TerminalModel.sessions`, raw bytes both ways | gRPC process API; generated protobuf classes in the closed `lib/intellij.platform.ijent.impl.jar` (1,372 classes in `…/ijent/impl/proto`), no `.proto` files in IC |
| Who emulates | the client (JediTerm) | the client (JediTerm or Ghostty) |
| Agent binaries | — | client `lib/ijent/ijent-aarch64-apple-darwin-release` (12.5 MB), `ijent-aarch64-unknown-linux-musl-release` (13.3 MB), `ijent-x86_64-unknown-linux-musl-release` (15.6 MB) |

`ReworkedTerminalModel` (`solution.reworkedTerminalModel`) is not the reworked engine's wire: its only field
is `portForwardingSessions: RdMap<Int, SessionPortForwarding>`. [Seen code]

### 3.2 rd `TerminalModel`

`Solution.terminalModel` (extension `com.jetbrains.codeWithMe.model.TerminalModel_GeneratedKt.getTerminalModel`).
[Seen code]

```
TerminalModel
  sessions: RdMap<String, RdTerminalSession>          // key e.g. "SessionId#1"

RdTerminalSession(origin: RdTerminalSessionOrigin {Host, Client}, shellCommand: List<String>?)
  title: RdProperty<RdTerminalTitle(userDefinedTitle: String?, applicationTitle: String?, defaultTitle: String?)>
  size: RdOptionalProperty<RdTerminalSize(width: Int /*columns*/, height: Int /*rows*/)>
  scroll: RdOptionalProperty<Int>
  closed: RdOptionalProperty<Boolean>
  outputConnected: RdOptionalProperty<Boolean>
  portForwardingSession: RdProperty<SessionPortForwarding>
  initialState: RdProperty<BeTerminalScreenState?>
  input: RdSignal<List<Byte>>      // async signal: client → backend, already-encoded key bytes
  output: RdSignal<List<Byte>>     // async signal: backend → client, raw PTY output

BeTerminalScreenState(cursorX, cursorY, historyLines: List<BeTerminalLine>, screenLines: List<BeTerminalLine>)
BeTerminalLine(entries: List<BeTerminalLineEntry(text, style: BeTerminalEntryStyle(foreground: BeTerminalColor,
  background: BeTerminalColor, optionsMask))>)
BeTerminalColor(index, r, g, b)
```

`input` and `output` are async signals: advise them with a scheduler (`adviseOn(lifetime, scheduler)`).

### 3.3 JetBrains Client's classic implementation

`intellij.terminal.frontend.split.jar`, package `com.jetbrains.thinclient.terminal`. [Seen code]

| Class | What it does |
|---|---|
| `ThinClientTerminalHost` | `bindWithModel(TerminalModel)`; `getOrCreate(lifetime, id, shellCommand)`: builds `RdTerminalSession(Client, shellCommand)`, sets `title = RdTerminalTitle(…)`, puts it into `sessions` under `"SessionId#…"`; when `lifetime` ends, removes the entry. Sessions the backend adds (`origin = Host`) are adopted by id |
| `ThinClientTerminalProcess` | a `Process` over one session: `getInputStream()` reads `output`, `getOutputStream()` fires `input`; `destroy()` sets `closed = true` |
| `ThinClientTerminalRunner$ThinClientTtyConnector` | JediTerm `TtyConnector` over the process; `resize(TermSize)` sets `size = RdTerminalSize(columns, rows)` when it is the size controller (the session's origin decides) |
| `ThinClientTerminalRunner` | the classic engine's runner (`CustomTerminalRunnerProvider`); binds the tab title to `title` |

The emulator runs as in a local classic terminal: JediTerm's `TerminalStarter(JediTerminal, TtyConnector,
TtyBasedArrayDataStream, …)` reads the connector and feeds `JediEmulator` (section 4).

### 3.4 What the backend does [Seen run]

| Client does | Backend answers |
|---|---|
| puts `"SessionId#probe1" → RdTerminalSession(Client, null)` with `size = (100, 30)` and `outputConnected = true` | within 0.4 s: `title = RdTerminalTitle(null, null, "Remote")`, `initialState = BeTerminalScreenState(1, 1, [], [])`, then the login shell's startup output in chunks of up to 1,024 bytes |
| fires `input` = `echo hi\r` = `[101, 99, 104, 111, 32, 104, 105, 13]` | the shell echoes each key (1–3 byte chunks), then `hi\r\n` and a new prompt |
| — the shell prints `\e]2;echo hi\a` and later `\e]2;user@host:~/gradle-smoke\a` | `title.applicationTitle` = `"echo hi"`, then `"echo"` (from `\e]1;`), then the prompt's text: the backend reads OSC 0/1/2 itself |
| `printf '\033]0;probe-title\007'` | `applicationTitle = "probe-title"` |
| sets `size = (60, 20)`, then runs `stty size` | output `20 60`: the backend resizes the PTY |
| sets `closed = true` | the map entry stays until the client removes it; the shell ends (see the addendum below) |

- The shell is the backend user's login shell (`shellCommand = null`); its working folder is the project root.
- No IntelliJ shell integration: no `\e]1341;…` codes. (IntelliJ's own scripts print
  `\e]1341;command_finished`, `\e]1341;command_history`, `\e]1341;aliases_received`, `\e]1341;clear_invoked`.)
  OSC 133 (`\e]133;A\a` prompt start, `B` input start, `C;` command start, `D;0` command end) and iTerm2's
  OSC 1337 (`CurrentDir=…`, `RemoteHost=…`) appear only when the user's own shell setup prints them.
- `defaultTitle` is `"Remote"`, so a tab with no program title shows `Remote`.

**Addendum 2026-11-21 (phase 4, closing and a first tab) [Seen run]:**

| Client does | Result |
|---|---|
| `echo $$` in the tab, then sets `closed = true` and nothing else | the shell process (the pid it printed) was gone within 5 s: **`closed = true` ends the shell** |
| then removes the map entry | nothing more to end; the entry is only bookkeeping |
| types `exit` in a tab | within 5 s the tab was gone from the client: the backend closes the session itself (it sets `closed` or removes the entry; the test could not tell which, because Ideate drops the tab on either) |
| types text while the login shell is still printing its banner (this Mac's zsh prints a long banner and a two-line prompt) | the text is lost: the shell clears typed-ahead input before its first prompt. A client has nothing to fix; a test must wait until the screen stops changing |

Ideate's `TerminalSessions.close(id)` therefore sets `closed = true` and then removes the entry, as JetBrains
Client does when its widget goes away. Row 4 of section 12 is answered. Opening the Terminal window before
the project is bound has to wait: the `terminalModel` extension exists only on the bound solution
(`SessionState.terminalsReady`).

---

## 4. JediTerm core: the emulator API

`lib/intellij.libraries.jediterm.core.jar`, packages `com.jediterm.terminal`, `com.jediterm.terminal.model`,
`com.jediterm.terminal.emulator`, `com.jediterm.core`. Its only AWT use is two default methods
`TtyConnector.resize(java.awt.Dimension…)`. [Seen code]

| Class | Members used |
|---|---|
| `TtyConnector` (interface) | `read(char[], offset, length): Int` (blocks), `write(ByteArray)`, `write(String)`, `isConnected()`, `resize(TermSize)` (default), `waitFor()`, `ready()`, `getName()`, `close()` |
| `TerminalStarter(JediTerminal, TtyConnector, TerminalDataStream, TerminalTypeAheadManager?, TerminalExecutorServiceManager)` | `start()` (the read-and-emulate loop; call on its own thread), `requestEmulatorStop()`, `sendBytes(bytes, userInput)`, `sendString(text, userInput)`, `postResize(TermSize, RequestOrigin)`, `getCode(keyCode, modifiers)`, `close()`. It is also the `TerminalOutputStream` the terminal answers through |
| `TtyBasedArrayDataStream(TtyConnector)` | the data stream over a connector (keeps escape sequences whole across reads) |
| `TerminalExecutorServiceManager` (interface) | `getSingleThreadScheduledExecutor()`, `getUnboundedExecutorService()`, `shutdownWhenAllExecuted()` |
| `model.JediTerminal(TerminalDisplay, TerminalTextBuffer, StyleState)` | the terminal state machine: `getCursorX()`/`getCursorY()` (1-based), `getSize()`, `resize(TermSize, RequestOrigin)`, `setTerminalOutput(TerminalOutputStream)`, `getStyleState()` |
| `model.TerminalTextBuffer(width, height, StyleState, maxHistoryLines)` | `lock()`/`unlock()` around reads, `getHistoryLinesCount()`, `getScreenLinesCount()`, `getLine(index)` (negative = history), `isUsingAlternateBuffer()`, `getWidth()`, `getHeight()` |
| `model.TerminalLine` | `getText()`, `isWrapped()`, `getEntries(): List<TextEntry>` / `forEachEntry`; `TextEntry` has `getText()`, `getStyle(): TextStyle` |
| `TextStyle` | `getForeground()`, `getBackground()`: `TerminalColor` (index 0–255, or RGB), `hasOption(Option.BOLD/ITALIC/UNDERLINED/INVERSE/DIM/HIDDEN)` |
| `TerminalDisplay` (interface the UI implements) | `setCursor(x, y)`, `setCursorShape(CursorShape)`, `beep()`, `scrollArea(top, height, dy)`, `setCursorVisible(Boolean)`, `useAlternateScreenBuffer(Boolean)`, `getWindowTitle()`/`setWindowTitle(String)`, `getSelection()`, `terminalMouseModeSet(MouseMode)`, `setMouseFormat(MouseFormat)`, `ambiguousCharsAreDoubleWidth()`; defaults `onResize`, `setBracketedPasteMode`, `getWindowForeground/Background` |
| `TerminalKeyEncoder(Platform)` | `getCode(keyCode, modifiers): ByteArray?`, `arrowKeysApplicationSequences()` / `arrowKeysAnsiCursorSequences()`, `keypadApplicationSequences()` / `keypadAnsiSequences()`, `setAltSendsEscape`, `setMetaSendsEscape` |
| `core.util.TermSize(columns, rows)`, `RequestOrigin {User, Remote}` | sizes |

**Addendum 2026-11-21 (phase 4, what the jar does when used from Kotlin) [Seen code, Seen run]:**

- `TerminalStarter`'s fifth constructor parameter (the type-ahead manager) is annotated non-null, and a
  `null` there fails to compile unless the call has `@Suppress("NULL_FOR_NONNULL_TYPE")`. It is only used
  when `sendBytes` / `sendString` get `userInput = true`, which would throw a `NullPointerException`; Ideate
  passes `false` always, so no manager is needed.
- `com.jediterm.core.input.KeyEvent` (`VK_UP = 38`, `VK_ENTER = 10`, `VK_ESCAPE = 27`, `VK_F1 = 112`, …) and
  `com.jediterm.core.input.InputEvent` (`SHIFT_DOWN_MASK = 64`, `CTRL_DOWN_MASK = 128`, `META_DOWN_MASK = 256`,
  `ALT_DOWN_MASK = 512`) are the AWT-free constants `getCode(keyCode, modifiers)` takes; the AWT masks
  (1, 2, 4, 8) are not the ones it reads. `JediTerminal.getCodeForKey` follows `\e[?1h` (Up becomes `\eOA`).
- The jar calls slf4j (`org.slf4j.Logger`); the client's lib folder has no slf4j jar, but SSHJ brings
  `slf4j-api`, which prints "No SLF4J providers" once and logs nothing.
- `TerminalLine` entries hold NUL (`'\u0000'`) for cells nothing was written to, and a wide character is
  followed by a filler `'\ue000'` (`CharUtils.DWC`); both take a column.
- The cursor position JediTerm reports is 1-based; `TerminalTextBuffer.getLine(i)` with `i < 0` counts back from
  the newest history line.
- The only AWT references in the jar are the three `TtyConnector.resize(java.awt.Dimension…)` default
  methods; the desktop never calls them. On Android the build (`:android:assembleDebug`) gives no warning
  for the missing class; whether ART loads `TtyConnector` without `java.awt.Dimension` is not yet run on a
  device (plan 6.3).

---

## 5. Console view: the UI

`ConsoleViewImpl`, IC `platform/consoleView/impl/src/com/intellij/execution/impl/ConsoleViewImpl.kt`, and
`ConsoleViewUtil.java` in the same folder. [Seen code]

### 5.1 The editor (`ConsoleViewUtil.setupConsoleEditor`)

| Setting | Value |
|---|---|
| Kind | `editorFactory.createViewer(document, project, EditorKind.CONSOLE)` |
| Gutter | line marker area and folding outline as the caller asks (both off for a plain run console); line numbers off; gutter background not painted |
| Other | indent guides off, no extra page at the bottom, no additional columns or lines, right margin off, caret row off, special characters off |
| Font | the console font: `UISettingsUtils.getScaledConsoleFontSize()`, the scheme's console font family |
| Highlighter | `NullEditorHighlighter` (colors come only from the printed content types) |
| Scroll bar | background = the editor background |

**Addendum 2026-11-21 (Ideate's `ConsoleEditor`, `EditorView(kind = CONSOLE)`):** no line numbers, gutter icons,
folding, indent guides, sticky lines, caret or caret row; background `CONSOLE_BACKGROUND_KEY` (editor background
when the scheme has none); typing does nothing. Text can be selected and copied (selection kept in the composable,
not in an edit session). The view follows the output while it is scrolled to the end and stays put when the user
scrolled up (the second part is not tested). Not done: the console font (editor font used), the toolbar of 5.3, input to the process, links.
The gap before the text is one gutter gap (4 dp); not compared against IntelliJ pixel by pixel.

### 5.2 Content types

Each printed piece has a `ConsoleViewContentType` (IC `platform/ide-core/src/com/intellij/execution/ui/ConsoleViewContentType.java`):

| Content type | TextAttributesKey |
|---|---|
| `NORMAL_OUTPUT` (stdout) | `CONSOLE_NORMAL_OUTPUT` |
| `ERROR_OUTPUT` (stderr) | `CONSOLE_ERROR_OUTPUT` |
| `SYSTEM_OUTPUT` (the command line, "Process finished with exit code 0") | `CONSOLE_SYSTEM_OUTPUT` |
| `USER_INPUT` (typed into the console) | `CONSOLE_USER_INPUT` |
| `LOG_DEBUG_OUTPUT`, `LOG_VERBOSE_OUTPUT`, `LOG_INFO_OUTPUT`, `LOG_WARNING_OUTPUT`, `LOG_ERROR_OUTPUT` | same names; `LOG_EXPIRED_ENTRY` too |
| ANSI colors in output | the 16 `CONSOLE_*_OUTPUT` keys of 2.4 |

Background: color key `CONSOLE_BACKGROUND_KEY`.

### 5.3 Toolbar and input

- `createConsoleActions()`: Up the Stack Trace / Down the Stack Trace (`CommonActionsManager` previous/next
  occurrence), Soft-Wrap (`ToggleUseSoftWrapsToolbarAction(SoftWrapAppliancePlaces.CONSOLE)`), Scroll to the
  End (`ScrollToTheEndToolbarAction`), Print (`Print`), Clear All; the run tab adds its own (Rerun, Stop, …).
- Typing: when the process reads stdin, typed text goes to it and shows as `USER_INPUT`.
- File paths, URLs and stack frames become links through console filters (`Filter`), followed by a click.

---

## 6. Console view: the split-mode wire

### 6.1 The control and the text control

A console in a backend tool window reaches the client as a `BeConsoleViewImpl(editorId: TextControlId)`
(model jar, `com.jetbrains.ide.model.uiautomation`). JetBrains Client builds `FrontendConsoleViewImpl`
(extends `ConsoleViewImpl`) from it with `TextControlId.toEditor()` and maps markup to content types with
`ConsoleContentTypeHandler` / `ConsoleTextControlExtensionProcessor`
(`plugins/remdev-plugin/lib/modules/intellij.platform.execution.frontend.split.jar`). [Seen code]

What arrived [Seen run]:

```
documentsOperationModel.documents[RdAbstractDocumentId("ed73181b-f882-4ed2-bd73-83e4c4f74437")]
  extensions: MarkupDocumentExtension, UndoParametersDocumentExtension
  textControls[KernelAwareTextControlId(
      kernelEditorId = "g9ojv29tmj8vgr2tv7gf",
      documentId = RdAbstractDocumentId("ed73181b-…"),
      tabIndex = 1,
      kind = Console,
      clientId = "68C7D7…-1795233107098",
      projectId = RdProjectId("23888a6f-…:3MKvw2UQ…"))]
    extensions: PermanentHeaderComponentTextControlExtension, MarkupTextControlExtension,
                CustomContextMenuExtension, HasTemplateTraversalPolicyTextControlExtension,
                ConsoleTextControlExtension(consoleInfo: TextControlConsoleInfo)
```

- The document id is an `RdAbstractDocumentId` (no file), unlike a file editor's `RdDocumentIdWithFileId`.
- `kind` is the enum `TextControlLocation` (`Unknown`, `EditorTab`, `ToolWindow`, `StandaloneWindow`,
  `Console`, `Preview`, `Diff`, `Custom`), `TextControlId.getKind()`. [Seen code]
- The text control appears at the same moment as the Lux panel that holds the console (section 7).

### 6.2 Text

Text comes as ordinary document patches on `documentsOperationModel.requestResponseModel.backendPatches`:

| Console | Patches seen |
|---|---|
| Build Output (a finished Gradle build) | one `RdResetDocumentChange` with the whole text: `9:30 AM: Executing ':app:classes :app:testClasses'…\n\n> Task :app:compileJava UP-TO-DATE\n…` |
| Application run "Main" | `RdResetDocumentChange(text = "", newVersion = (0, 127))`, carets, then one `RdDocumentChange(offset = 0, newText = "/…/bin/java -javaagent:…/idea_rt.jar=50186 -Dfile.encoding=UTF-8 …")`, then **nothing more in 60 s**, although the program printed `just a simple greeting` and `22` |

**[Open]** Why the program's own output never came. The client in that run did not create an edit session for
the console (it had no handling for `RdAbstractDocumentId`) and so never confirmed the document version.
**[Inferred]** The backend waits for that before sending more.

**[Open]** How content types travel: as markup highlighters on the document's `MarkupDocumentExtension` (the
likely way, since `ConsoleContentTypeHandler` maps highlighters), with which attribute key names.

**Addendum 2026-11-21 (phase 1, answers both [Open] items above):**

- **Output does not stop.** The backend sends every piece the program prints as its own `RdDocumentChange`,
  without waiting for the client. Run on `Slow` (prints `tick 1` … `tick 6` 0.7 s apart, then a stderr line):

  ```
  RdResetDocumentChange(text = "", newVersion = (0, 127))
  RdDocumentChange(offset = 0,   len = 407, v0 -> v1)   the command line and "tick 1\n"
  RdDocumentChange(offset = 407, len = 7,   v1 -> v2)   "tick 2\n"       0.6 s later
  …
  RdDocumentChange(offset = 442, len = 24,  v6 -> v7)   "done with an error line\n"
  RdDocumentChange(offset = 466, len = 35,  v7 -> v8)   "\nProcess finished with exit code 0"
  ```

  The 2026-11-21 probe saw "nothing more in 60 s" because the client had no handling for it: for a document
  without an edit session `ClientSession` kept the patches in `earlyPatches` and applied only
  `RdResetDocumentChange`. The [Inferred] reason (the backend waiting for the client to confirm a version) was
  wrong: with `ConsoleDocuments` applying the changes, nothing is sent back and the whole output arrives, also
  when the Run tool window is not shown, no Lux panel is visible, and the client does not report the text
  control as visible (checked each way on 2026-11-21). A short program such as `Main` finishes in about
  100 ms, so its first change already holds the command line and the whole output.
- **A console is a text control with `kind == Console`** whose document has an `RdAbstractDocumentId`; the
  client keeps its text from the patches alone (no edit session, nothing is sent back). The control's
  `MarkupTextControlExtension` and the document's `MarkupDocumentExtension` are set up as for an editor.
- **Content types are markup highlighters on the document-level markup model** (the one the client adds with
  `RdMarkupKey(projectId)`; the editor-level one stayed empty). Each is a `DefaultHighlighterModel` with
  `layer = 1001` and one `textAttributesKey`, covering exactly the printed piece:

  ```
  document:20  CONSOLE_SYSTEM_OUTPUT  0-400     '/Users/…/bin/java -javaagent:… demo.Slow'
  document:19  CONSOLE_NORMAL_OUTPUT  400-407   'tick 1\n'
  document:46  CONSOLE_ERROR_OUTPUT   442-466   'done with an error line\n'
  document:50  CONSOLE_SYSTEM_OUTPUT  466-501   '\nProcess finished with exit code 0'
  ```

  `EditorScheme.style` resolves them in Islands Dark (stderr `0xFFF75464`, stdout `0xFFBCBEC4`). A highlighter arrives a moment after its text (the "Process finished" one after the
  patch), so a console is published again when its markup changes.
- **Known limit:** when a change does not build on the version the client has (`oldVersion` differs), the
  client logs it and drops that change; every later change of that console fails the same check, so the text
  stays stale until the next `RdResetDocumentChange` for it (`ConsoleDocuments.apply`, `ponytail:` comment).

---

## 7. Lux panels with client-drawn controls

Lux = the backend paints a Swing component and the client replays the draw operations (Ideate's
`docs/lux-protocol.md`). In a tool window, a Lux component is a `BeneluxView(luxId)` control pointing at
`luxModel.components[luxId]: LxPanel`.

### 7.1 The handshake

A panel draws nothing until the client gives it a screen, a place and visibility, as JetBrains Client's
`BeneluxViewControl` does (`intellij.platform.frontend.split.jar`, `com.jetbrains.thinclient.unattendedHost`):

```
panel.graphicsConfiguration.set(<a RemoteGraphicsConfigurationModel>)   // once
panel.position.set(LxPoint(x, y))                                       // where it is on screen
panel.size.set(LxSize(width, height))                                   // when layoutSource == Frontend; else follow preferredSize
panel.visible.set(true)
panel.requestRepaint.start(lifetime, Unit)                              // ask for a whole frame
panel.graphics.drawOperations → batches to replay
panel.events.fire(LxEvent)                                              // mouse, keys, scroll back
```

At 900 × 300 the Run panel drew 97–135 operations and the Build panel 115–121. [Seen run]

### 7.2 Client-drawn controls inside a panel

`LxPanel.localComponents: RdMap<LxLocalComponentId, LxLocalComponent>`. An `LxLocalBeControl` entry carries
`control: BeControl` and `bounds: RdOptionalProperty<LxRect>` (inherited from `LxLocalComponent`). The client
draws that control itself, at `bounds` inside the panel. [Seen code]

The backend swaps in a local control (`LuxBackendLocalBeControlBinder.accept`) for: components flagged
`RemoteTransferUIManager.setWellBeControlizable` (`SplitComponentId`), `ConsoleViewImpl`, `EditorComponentImpl`
in non-modal windows, and JCEF panels. [Seen code]

Seen in Run and Build panels [Seen run]:

| Local control | What it is |
|---|---|
| `BeGrid(vertical)[BePortForwardingPanel(projectId, consoleId) (Fit), BeConsoleViewImpl(editorId) (Fill)]` | the console, with a port-forwarding bar above it (empty unless a port is forwarded) |
| `BeSplitComponentControl(placeId = "BuildTree", modelUid = 5, projectId)` | the Build tree (section 9.3) |
| `BeContextActionBehavior(actions = [], content = …)` around either of the above | the same, in the Build tool window |

`bounds` printed `<not initialized>` at the moment the entry was added. **[Open]** whether it is set later,
after layout.

**Addendum 2026-11-21 (phase 2, answers the [Open] item above) [Seen run]:** `bounds` is set after layout,
and it gets two values: first `LxRect(x=39, y=35, width=0, height=127)` when the entry is added, then
`LxRect(x=39, y=35, width=314, height=177)` about 0.1 s later. `x` and `y` are in backend pixels (dp) from
the panel's top left; the Run window's toolbars take the strip above and left of that rectangle, so the
console is not at the panel's origin. Ideate advises `bounds` and moves the console when it changes
(`LuxPanelHost`). The panel's own size is its `preferredSize` (the layout source is not the frontend), and the
backend paints everything else of the panel itself (the toolbars, the Performance side panel). Both
`BeGrid` items (port bar, console) get the grid's bounds; the empty port bar draws nothing.

**Addendum 2026-11-21 (phase 2, images) [Seen run]:** the backend sends an icon's pixels once
(`LxCacheableImage`) in the first frame that draws it, then refers to it as `LxCachedImage(id)`. For the Run
toolbar the first frame was one of a component Ideate does not draw (the backend's main window, with its
toolbar), so the toolbar's icons were "unknown cached images" and stayed blank. Ideate now keeps the pixels of
every component's frames (`LuxDialogs.bind`), and the toolbars draw.

**Addendum 2026-11-21 (phase 3, `visible`) [Seen run]:** `LxLocalComponent.visible` (`IOptProperty<Boolean>`)
is set by the backend. A Run window with a Build tree keeps one console per tree step and shows one: when a
step is selected the shown console gets `visible = true` (and a new `bounds` of width 0, then its size) and
the earlier one `visible = false`. Ideate (`LuxPanelHost`) draws only the locals that are not `visible =
false`; without that the old console stayed on top of the new one.

---

## 8. Run and Debug tool windows

### 8.1 IntelliJ

- `RunContentManager` adds one tab per run (`RunContentDescriptor`) to the Run or Debug tool window.
- The tab is a `RunnerLayoutUi` (IC `platform/execution-impl/src/com/intellij/execution/ui/layout/impl/RunnerLayoutUiImpl.java`):
  inner tabs (Console; for Debug also Debugger, Threads & Variables), a toolbar (Rerun, Stop, …) and the
  `ConsoleView`. For a Gradle task the content is a build view (tree + console) instead.

### 8.2 Split mode

`run.toolwindow.split.enabled` is false by default (`RunContentManagerImpl.isSplitRun()`); Fleet
`RunSessionsApi` / `ProcessHandlerApi` are only for that flag. [Seen code]

What arrives [Seen run]:

```
solution.toolWindowModel.availableToolWindows["Run"]          // registered on the first run
  .toolWindow.content: BeTabbedControl(tabsPlacement = TOP, selectedIndex = 0)
    tabs[0] = BeTab(
      tabName = BeLabel("Main"),          // the configuration's name; "hello" for the Gradle task
      isCloseable = true, isPinned = false, hasOccurenceNavigator = true,
      content = BeGrid[ BeGridElement(BeneluxView(luxId = 1), size = Fill) ])
    emptyContent = BeEmptyText("Nothing to show")
luxModel.components[1] = LxPanel
  localComponents[0] = LxLocalBeControl(BeGrid[BePortForwardingPanel(consoleId = 0), BeConsoleViewImpl(…)])
  // a Gradle run has one more before it: LxLocalBeControl(BeSplitComponentControl("BuildTree", modelUid = 5))
```

The models made for the other flag stay silent with default settings: `backendRunContentModel`
(`showRunDebugToolwindow: Signal<RunDebugToolwindowId>`, `portForwardingSessions`), `BackendRunProcessModel`
(executionId, displayName, configurationTypeId/Name, executorId, runnerId, `ExecutionConsoleKind`,
`runnerLayoutUiModel`, processId, `contentToolWindowId`, `consoleTextControlId`, exitCode, consoleOutput,
guestInput, terminateFromFrontend), `RunnerLayoutUiModel`, `testsRunContentModel`. No class in the protocol
jar holds a `BackendRunProcessModel`; JetBrains Client reads it from an `ExecutionEnvironment` user-data key.
[Seen code, Seen run]

Gradle tasks also report to `solution.cWMExternalSystemModel` (read by JetBrains Client's
`ThinClientExternalSystemHost`): `onStatusChangeBuild` (`StartBuildEventModel`, `ProgressBuildEventModel`,
`StartEventModel`, `OutputBuildEventModel`, `MessageEventModel`, `FinishEventModel`, `FinishBuildEventModel`),
`onTaskOutput(text, stdOut)`, `onSuccess`, `onEnd`. The Lux panel and the Build tree carry the same. [Seen run]

**Addendum 2026-11-21 (phase 2, what Ideate does with the Run window) [Seen run]:**

- *Stripe button.* Run and Build were in `availableToolWindows` (available) but `isVisibleOnLargeStripe` stays
  null, so they sat under the ⋯ button. Ideate puts Run, Debug and Build on the bottom stripe after Services
  (`DEFAULT_LAYOUT`); a button shows only while the backend lists the window as available, as for the other
  backend windows. The order after Services is a guess.
- *The backend asks for the window.* When a run starts, the backend registers the Run window with
  `BeToolWindow.state = ActiveAndFocused` (log line `Tool window Run state ActiveAndFocused`), as IntelliJ's
  "Activate tool window" does. Ideate follows it: a state other than Hidden that Ideate did not set itself shows
  the window (`ToolWindowsState.showRequest`). A Gradle build sent no state for Build, so Build only opens with its
  button.
- *A new run can take a finished run's tab.* Running `Slow` after `Main` finished made no second tab: the
  backend replaced the tab's content (a new `BeneluxView`) and renamed the tab (`tabName.text` Main to Slow).
  Ideate follows the selected tab's name. A second tab came when the first process was still running
  (`Forever`, then `Slow`: tabs `[Forever, Slow]`). The backend builds a tab's content when it is selected,
  and rebuilds it on each selection (a new Lux panel each time).
- *Closing a tab, which paths work.* `BeTab` has no close signal.
  1. `BeTabbedControl.tabs.remove(tab)` on the client: works. The log shows `Closing tab 1 (Slow) of Run` and
     the backend closes the content. For a running process the backend opens its own dialog, `Process 'Forever'
     Is Running`, with Cancel, Disconnect and Terminate; it arrives through the existing backend dialog path.
     Terminate ends the process and the tab stays gone. After the backend removes a tab it keeps the old
     selected index, so Ideate selects the neighbour itself (without it the remaining tab was never built).
     Limit: after Cancel the process keeps running but the backend does not give the tab back, and hiding and
     showing the window (`BeToolWindow.state`) does not either; the client shows no tab until the next run.
  2. The action `CloseContent` through `ActionMenus.runAction`: tried with place `ToolwindowPopup` and
     timestamps `ProjectTimestampModel` + `BeToolWindowIdTimestampModel("Run")`, then also with a
     `BeContextIdTimestampModel` from the tab (`BeTab.dataId`, `uniqueId` and `controlId` are all unset). Both
     times the backend's answer was "CloseContent is disabled here". Not used.
- Rerun, from the panel's own toolbar (a click at the first icon of the Run toolbar) works: a new console
  appears for the run.

### 8.3 Starting a run

`solution.codeWithMeRunConfigurationsModel` [Seen code, Seen run]:

```
runConfigurations: RdMap<String, CodeWithMeRunConfigurationModel>
  "Application.Main" → (name "Main", typeId "Application", factoryId, isExternalSystem false, icon, …)
  "Gradle.hello"     → (name "hello", typeId "GradleRunConfiguration", isExternalSystem true, …)
  .execute: RdCall<CwmRunConfigurationExecuteArgs(executorId), Unit>   // executorId "Run" or "Debug"
executingConfigurations: RdMap<String, Int>        // "Application.Main" → 1 while running, then 0
clientCurrentConfiguration: RdProperty<String?>    // the run widget's selection, e.g. "Gradle.hello"
getRunSelectorActionsGroup: RdCall<Unit, ActionRegistrationModel>
```

`execute.start(lifetime, CwmRunConfigurationExecuteArgs("Run"))` answered `Unit` in about 50 ms; the Run
tab appeared about 2 s later (after the build step for an Application run). An invalid configuration opens
the backend's "Edit Configuration" dialog (a Lux dialog) instead.

---

## 9. Build tool window

### 9.1 IntelliJ

`MultipleBuildsView` holds one `BuildView` per build (IC `platform/buildView/src/com/intellij/build`): a tree
of the build's steps on the left (`BuildTreeConsoleView`), the selected node's console on the right. The tab
is "Build Output" (a Gradle sync is "Sync").

Tree rows (`buildView/frontend/src/BuildTreeView.kt`, the cell renderer): [Seen code]

| Part | Look |
|---|---|
| icon | the node's icon (status: running spinner, success, warning, error) |
| title | when set: `"<title>: "` in bold |
| name | regular, e.g. `successful`, `:app:hello` |
| hint | gray, after a space, e.g. ` At 21/11/26, 9:30 AM` |
| duration | right-aligned, small font, gray (selection color when selected), formatted by `NlsMessages.formatDuration(durationMs)`; only when the registry key `build.toolwindow.show.inline.statistics` is on |

The root is hidden (`setRootVisible(false)`); a running node's duration ticks from its start time.

### 9.2 Split mode

`build.toolwindow.split` is false by default (IC `platform/ide-core-impl/resources/intellij.platform.ide.core.impl.xml`),
so `AbstractViewManager` makes the ordinary `MultipleBuildsView` on the backend and `BuildViewApi`
(`getBuildViewEventsFlow`, `setBuildContentPinned`, `disposeBuildContent`, `notifyTooWindowActivated`)
sends nothing. [Seen code, Seen run] What arrives instead:

```
availableToolWindows["Build"]                                   // registered on the first build
  tabs[0] = BeTab(tabName "Build Output", content = BeGrid[BeneluxView(luxId = 3)])
luxModel.components[3] = LxPanel
  localComponents[2] = LxLocalBeControl(BeContextActionBehavior(BeSplitComponentControl("BuildTree", modelUid = 7)))
  localComponents[3] = LxLocalBeControl(BeContextActionBehavior(BeGrid[BePortForwardingPanel(consoleId = 1), BeConsoleViewImpl(…)]))
```

### 9.3 The Build tree over Fleet RPC

`BeSplitComponentControl(placeId, modelUid, projectId)` names a component the client makes itself
(`SplitComponentProvider`, extension `frontend.splitComponentProvider`). For `placeId = "BuildTree"` that is
`BuildTreeComponentProvider` → `BuildTreeView`, whose model id is `BuildViewId(uid = modelUid,
modelIsOnClient = false)`; `UID` is a typealias for `Int` (IC `platform/core-api/src/com/intellij/platform/rpc/Id.kt`). [Seen code]

`BuildTreeApi` (IC `platform/buildView/src/com/intellij/platform/buildView/BuildTreeApi.kt`, Fleet service
`com.intellij.platform.buildView.BuildTreeApi`):

| Call | Use |
|---|---|
| `getTreeEventsFlow(buildViewId): Flow<BuildTreeEvent>` | the tree |
| `getNavigationFlow(buildViewId): Flow<BuildTreeNavigationRequest>` | the backend asks to select or open a node |
| `onSelectionChange(buildViewId, selectedNodeId: Int?)` | the client's selection; the backend shows that node's console |
| `onNavigationContextChange(buildViewId, context: BuildTreeNavigationContext)` | for previous/next problem |

Events seen [Seen run], argument `{"uid": 5, "modelIsOnClient": false}`:

```json
{"type": "com.intellij.build.BuildTreeFilteringState", "showSuccessful": false, "showWarnings": true}
{"type": "com.intellij.build.BuildNodesUpdate", "currentTimestamp": 1795233640959, "nodes": [
  {"id": 1, "parentId": 0, "icon": {"serializedValue": "Te772qZN9kcAAAAAAAAAAAAAAAA="}, "title": "hello",
   "name": "running…", "hint": null,
   "duration": {"type": "com.intellij.build.BuildDuration.InProgress", "startTimestamp": 1795233640684},
   "navigatables": [], "autoExpand": true, "hasProblems": false,
   "visibleAlways": true, "visibleAsSuccessful": true, "visibleAsWarning": false}]}
{"type": "com.intellij.build.BuildTreeExposeRequest", "nodeId": 2, "alsoSelect": false}
{"type": "com.intellij.build.BuildNodesUpdate", "nodes": [{"id": 3, "parentId": 1, "title": null,
   "name": ":app:hello", "duration": {"type": "com.intellij.build.BuildDuration.Fixed", "durationMs": 3}, …}]}
{"type": "com.intellij.build.BuildNodesUpdate", "nodes": [{"id": 1, "name": "successful",
   "hint": "At 21/11/26, 9:30 AM", "duration": {"type": "…BuildDuration.Fixed", "durationMs": 1251}, …}]}
```

- A `BuildNodesUpdate` adds or replaces nodes by `id`; `parentId = 0` is under the hidden root.
- `currentTimestamp` is the backend's clock; `BuildTreeView` keeps `timeDiff` to tick in-progress durations.
- `visibleAlways` / `visibleAsSuccessful` / `visibleAsWarning` together with the filtering state decide
  whether a row shows (successful nodes hide while `showSuccessful` is false, unless `visibleAlways`).
- `icon.serializedValue` is a serialized `IconId`; the base64 contains the icon path as UTF-16, e.g.
  `expui/status/info.svg`, `expui/run/testPassed.svg`. The short value `Te772qZN9kcAAAAAAAAAAAAAAAA=` is the
  running (animated) icon. **[Open]** the exact layout of the serialized form.

**Addendum 2026-11-21 (phase 3, answers the [Open] item above and 12 row 5) [Seen run]:** the layout of
`icon.serializedValue` (base64, little endian):

```
bytes 0-7    kind id   082e30f8db6c3911  an icon named by its path
                       4deefbdaa64df647  the spinner (AnimatedIcon.Default): 12 more bytes, all 0 (20 bytes in all)
bytes 8-19   three ints: 97, 104, 0 for info.svg; 103, 481, 0 for testPassed.svg (not needed; probably cache ids)
bytes 20-23  int n = the path length in characters
bytes 24..   the path, UTF-16LE, n characters, e.g. "expui/status/info.svg"
then         byte 1, int 12 + "com.intellij" in UTF-16LE (the icon's class loader), 0, int 16, int 16, zeros
```

Examples: `expui/status/info.svg` (a warning or info node), `expui/run/testPassed.svg` (a finished step or
build). Ideate reads only the kind and the path (`BuildTreeClient.decodeIcon`); an unknown kind gives no icon,
so one odd icon doesn't break the tree. The running icon has no path: Ideate draws the eight frames of
`process/step_1.svg` to `process/step_8.svg` (the icons of `AnimatedIcon.Default`), 100 ms each; there is no
`expui/status/running.svg` in the icons jar.

More about the events, seen on `gradle-smoke` (task `hello`) [Seen run]:

- The first event is `BuildTreeFilteringState(showSuccessful = false, showWarnings = true)`. A finished step
  that was `visibleAlways` while it ran changes to `visibleAlways = false, visibleAsSuccessful = true`, so with
  `showSuccessful = false` **`:app:hello` is hidden once it has finished**. What stays: the root (`hello:
  successful At 21/11/26, 1:07 PM`, `visibleAlways`) and a warning node (`New Minor Gradle Version
  Available`, `visibleAsWarning`). So IntelliJ's own Build tree shows `:app:hello` only while it runs, unless
  the panel toolbar's eye button ▸ "Show Successful Steps" is on. That choice comes as a new
  `BuildTreeFilteringState(showSuccessful = true)` and the row shows (with its console).
- Rule Ideate uses: a node shows when `visibleAlways`, or `showSuccessful && visibleAsSuccessful`, or
  `showWarnings && visibleAsWarning`, or something below it shows.
- A node's JSON can carry `"duration": null`; `title` and `hint` are `null` or text; `navigatables` is
  `[{"serializedValue": {"id": 1, "canNavigate": true, "canNavigateToSource": true}}]` for a warning with a
  link. Ideate ignores them (no source navigation yet).
- Durations read as ICU short lists, like `NlsMessages.formatDuration`: `11 ms`, `1 sec, 251 ms`,
  `1 min, 5 sec` (the keys `nls.duration.ms.short`, `sec.short`, `min.short`, `hr.short` in
  `intellij.platform.ide.core.jar`).
- A step's console is its own console: selecting the warning node made the backend show a different console
  (another `kernelEditorId`, text `Gradle 9.6.0 is not the latest minor version. …`), selecting `:app:hello`
  another (`> Task :app:hello`, `hello`), selecting the root the whole run again. The old consoles stay in the
  Lux panel as `localComponents` with `visible = false` (see the 7.2 addendum).
- `onSelectionChange(buildViewId, selectedNodeId)` answered `Unit` and needed no other change.

---

## 10. Services tool window

- IntelliJ: `ServiceView`: a tree of services (run configurations of dashboard types, Docker, databases) on
  the left, the selected one's content on the right; for a run configuration, its `RunContentDescriptor`.
- Split by default: `services.view.split.enabled` = true, `services.view.split.run.luxing.enabled` = true. [Seen code]
- Fleet `RunDashboardServiceRpc` (IC `platform/execution.dashboard/src/com/intellij/platform/execution/dashboard/splitApi/RunDashboardServiceRpc.kt`):
  `getSettings`, `getServices(projectId): Flow<List<RunDashboardServiceDto>>`, `getStatuses`,
  `getCustomizations`, `getConfigurationTypes`, `getNavigateToServiceEvents`, `getLuxedContentEvents`,
  `startLuxingContentForService(projectId, id): ComponentDirectTransferId?`, `pauseLuxingContentForService`,
  `getAvailableConfigurations`, `getExcludedConfigurations`, `setNewExcluded`, `restoreConfigurations`,
  `hideConfigurations`, `getRunManagerUpdates`, `editConfiguration`, `copyConfiguration`, `hideConfiguration`,
  `updateConfigurationFolderName`. Also `RunDashboardManagerRpc`, `ServiceViewRpc`.
- [Seen run]: the backend registers `Services` as a backend tool window with no tabs ("Nothing to show");
  `getServices({"id": <kernel project id>})` answered `[]` in projects with only Application and Gradle
  configurations.

---

## 11. Probe record (2026-11-21)

How the [Seen run] facts were recorded, so they can be checked again:

- Backend: IntelliJ IDEA 263.7307.200 `remote-dev-server.sh run <project> --listenOn 127.0.0.1 --port 5991`
  with its own config/system/log folders (`/Users/safeuq/Files/Projects/Java/JBR/local-test-backend.md`).
- Projects: `gradle-smoke` (`settings.gradle.kts` with `include("app")`; `app/build.gradle.kts` with
  `plugins { java }` and a `hello` task that prints `hello`; a shared run configuration
  `.idea/runConfigurations/hello.xml` of type `GradleRunConfiguration` for `:app:hello`) and `smoke` (one Java
  module `smoke.iml`, `src/demo/Main.java` printing two lines, a temporary Application configuration `Main`).
- Client: Ideate's `ClientSession` in a headless JUnit test (no window), with a temporary logging class.
  Steps: open a terminal session at 5 s, run a configuration at 25 s, run the action `CompileDirty`
  (Build Project) at 70 s, dump tool window contents and Lux local controls with rd's `printToString()`.
- The probe code is listed in the plan, appendix A.

## 12. Open questions

| # | Question | Where it matters |
|---|---|---|
| 1 | ~~Why a running program's console got only its first change (6.2)~~ answered 2026-11-21: the client dropped the changes; the backend sends them all (6.2 addendum) | plan phase 1 |
| 2 | ~~Which markup carries console content types, and its key names (6.2)~~ answered 2026-11-21: document-level markup, `DefaultHighlighterModel` with `CONSOLE_*_OUTPUT` keys (6.2 addendum) | plan phase 1 |
| 3 | ~~Whether `LxLocalComponent.bounds` is set after layout (7.2)~~ answered 2026-11-21: yes, `x`/`y` offset by the toolbars, size 0 first (7.2 addendum) | plan phase 2 |
| 4 | ~~Whether `closed = true` ends the terminal's shell (3.4)~~ Answered 2026-11-21: yes, the shell is gone within 5 s | plan phase 4 |
| 5 | ~~The serialized `IconId` layout (9.3)~~ answered 2026-11-21: kind id, path length, UTF-16 path (9.3 addendum) | plan phase 3 |
| 6 | Debug tool window: not probed | plan phase 6 |
| 7 | Services content: needs a project with a dashboard service, e.g. Spring Boot | plan phase 5 |

## Addendum (2026-11-22): the terminal on a Termux backend

Seen with xtool on the phone (backend 263.7307.200 started by the app, Ideate on the Mac over SSH and on the
phone, Gateway on the Mac):

| Client | What happens | Cause (backend `idea.log`, process environment) |
|---|---|---|
| Ideate (classic `TerminalModel` path) | the tab never shows a shell | `Failed to start [/bin/sh] in …/xtool` ← `PtyHelpers: Cannot load native pty executor library` ← `UnsatisfiedLinkError: Unable to locate JNA native support library`. The backend starts the shell through pty4j, whose `libpty.so` and JNA's `libjnidispatch.so` in the install are glibc builds |
| Gateway / JetBrains Client (IJent path) | a shell starts, but `/bin/sh` (Android's), not zsh | IJent is static, so it runs; it inherits the backend's environment, which has no `SHELL`, and Android's `/etc/passwd` has no entry for `u0_a404` |

Why `/bin/sh` in both: the app started the backend through Termux's RUN_COMMAND, which reads no profile, so the
backend had no `SHELL` (an SSH login has `SHELL=/data/data/com.termux/files/usr/bin/zsh`). IntelliJ then tries
`/bin/bash`, which Android doesn't have, and falls back to `/bin/sh`.

- Fixed in the app: `AndroidTermux` runs `start` and `stop` as
  `login -l -c 'exec intellij-backend "$@"' intellij-backend <arguments>`. Termux's `login` sets `SHELL` from
  `~/.termux/shell` and `-l` reads the profile, as an SSH login does. Checked on the phone with an empty
  environment: `SHELL=…/zsh`, login shell, `IDEA_JDK` from `~/.zshenv`, `status --json` output unchanged.
  `status` and `link` still run directly, so nothing a profile prints reaches the parsed output.
- Not fixed: the libraries. The install script (which installs the patched JBR, IntelliJ and its libraries;
  nobody updates the backend's IntelliJ on their own) ships Bionic builds as the default files, in place of the
  glibc ones, with no backup and no extra VM options. The launcher's own
  `-Djna.boot.library.path=…/plugins/jna-plugin/lib/jna/aarch64` and
  `-Dpty4j.preferred.native.folder=…/plugins/pty4j-plugin/lib/pty4j` already point at them:
  `<idea>/plugins/jna-plugin/lib/jna/aarch64/libjnidispatch.so` and
  `<idea>/plugins/pty4j-plugin/lib/pty4j/linux/aarch64/libpty.so`. JNA 5.19.1 (native interface 7.0.4)
  publishes `dist/android-aarch64.jar`, a Bionic build reporting 7.0.4. `libpty.so` (only `exec_pty`, from
  pty4j's `exec_pty.c` and `openpty.c`) has to be built with Termux's clang.

## Addendum (2026-11-23): letters vanishing while typing

Typing `echo` on the phone showed `e  o`: JediTerm's buffer and the screen snapshot both held `echo`, but the canvas painted some letters invisible until the screen was redrawn (e.g. by closing the keyboard).

Cause: Compose's `TextMeasurer` caches layouts by text and the attributes that change the layout; color is not one of them. `drawText(measurer, "c", topLeft, style)` therefore reused the layout of `"c"` last measured under the cursor, painted in the field background color. `TerminalView` now measures first and passes the color at draw time (`drawText(layoutResult, color = …)`), for both the text runs and the character under the cursor.

## Addendum (2026-11-23): the screen after a reconnect

A session that was open before the connection (Ideate reconnected, or Android restarted the app in the background) came back empty until the shell printed something new. The backend sends the screen so far in the session's `initialState` (`BeTerminalScreenState`: `historyLines`, `screenLines` of styled entries, `cursorX`, `cursorY`); JetBrains Client's `setInitialState` (intellij.platform.frontend.split.jar, `TerminalWidgetControlKt`) clears JediTerm's buffers, adds those lines, moves the cursor, and sets `initialState` back to null. `TerminalTab` now does the same, before it reads the output. Style entries: `optionsMask` bit n = `TextStyle.Option` number n; a color with `index` ≥ 0 is a palette color, else RGB. Switching apps through Recents keeps the connection, so the screen was never lost there.


## Addendum (2026-11-23): a blank "Local" tab after the app restarts

Seen on the S24 (xtool on the phone backend) after the app was installed again over a running backend. The Terminal showed a "Local" tab with a lone cursor, no prompt, and typed commands never reached the shell (not in `~/.zsh_history`), though the backend had started a shell. A tab opened later with `+` worked.

Reproduced on the Mac with a test backend:

| Step | Client log | Result |
|---|---|---|
| open a terminal, then kill the client (as an install does) | `SessionId#1 added (Client)` | |
| start the client again, open the Terminal | `SessionId#1 added (Host)` | the old shell, restored |
| press `+` | `SessionId#1 removed`, `SessionId#1 added (Client)` | blank "Local" tab, no `Started …UnixPtyProcess` in idea.log, the restored tab gone |

Cause: `TerminalSessions.open` numbered tabs `SessionId#1`, `#2`, … from a counter that starts at 1 again with every app start. The sessions from before the restart are still in `terminalModel.sessions` under their old ids (`origin = Host` now), so a new tab could take the id of one of them. Putting a new `RdTerminalSession` under an existing key replaces the entry: the restored tab goes, and the backend starts no shell for the replacement, so it keeps the backend's default title, "Local".

JetBrains Client doesn't hit this: `ThinClientTerminalHost.getOrCreate` keys a new session `<ClientId.localId.value><n>` (concatenated with nothing between), and the client id is new for each connection. Only an id passed in as `SessionId#<id>` (a session the backend already has) keeps that prefix, which it strips.

Fix (2026-11-23): `open` takes the first `SessionId#<n>` from the counter on that isn't in the map (`TerminalSessions.freeSessionId`, tested in `TerminalSessionsTest`). Checked on the Mac: with the restored `SessionId#1` open, `+` added `SessionId#2` with a working shell, and the restored tab stayed.

## Addendum (2026-11-23): the blank "Local" tab after `exit` in a restored tab

The fix above (a new tab skips ids still in the map) wasn't enough. Checked on the S24+:

| Step | Log |
|---|---|
| Ideate restarts with one tab open | `Terminal SessionId#1 added (Host)` |
| `exit` in that tab | `Terminal SessionId#1 removed` |
| the Terminal window is hidden and shown again (no tabs, so it opens one) | `Terminal SessionId#1 added (Client)`: blank "Local" tab, no shell after 30 s |
| `+` | `Terminal SessionId#2 added (Client)`: a working shell |

`SessionId#1` was no longer in the map, so it counted as free, but the backend starts no shell for an
id it has had before. Ids are now `SessionId#<run>-<n>`, e.g. `SessionId#mhxk2v1c-1`, where `<run>` is
the app run's start time in base 36, so no id is ever used twice for a backend. JetBrains Client does
the same with `<its client id><n>`.

Checked on the S24+ after the change: Ideate restarted with `SessionId#1` and `SessionId#2` restored,
`exit` in both, the Terminal hidden and shown: `Terminal SessionId#mwtayb5s-1 added (Client)` with a
working shell; `+` then gave `SessionId#mwtayb5s-2`, also working.

## Addendum (2026-11-23): the Build tab in phone portrait

On a phone held upright the backend's layout (tree left, console right, a toolbar strip on each side) leaves the
console about 220 dp wide. Ideate now lays the Build window out itself: the console on top, the tree below it.

### Probe answers (Mac backend, `gradle-smoke`, Build ▸ Build Project) [Seen run]

1. **Where the toolbars sit.** Both are vertical strips inside the panel, full height, none above the console or
   the tree. Left strip 33 dp wide (32 and a divider): Rerun, Stop, Pin, and the eye (Show Warnings, Show
   Successful Steps), one button every 26 dp from the top. Right strip 32 dp wide at the panel's right edge:
   the console's Soft-Wrap, Scroll to the End, Clear All. Same widths at every size:

   | Window (dp) | Panel (dp) | Tree `bounds` | Console `bounds` |
   |---|---|---|---|
   | 1200 × 800 | 754 × 211 | x 33, y 0, 238 × 211 | x 272, y 0, 450 × 211 (right strip 722 to 754) |
   | 800 × 600 | 486 × 145 | x 33, y 0, 149 × 145 | x 183, y 0, 271 × 145 |
   | 411 × 891 (phone upright) | 411 × 764 | x 33, y 0, 124 × 764 | x 158, y 0, 221 × 764 (right strip 379 to 411) |

2. **`bounds` after layout.** It is set after layout, twice: first at the size the panel had before Ideate told it
   its own (e.g. 369 × 308), then at the real one about 0.1 s later. The backend lays out from the size Ideate
   sets (`layoutSource` is the frontend), so a narrow panel gives narrow `bounds`:

   | Panel width Ideate reports | Tree `bounds` width | Console `bounds` | What is drawn |
   |---|---|---|---|
   | 754 | 238 | x 272, width 450 | both strips, tree, console |
   | 65 | 8 | x 42, width -9 | the two strips side by side (left 0 to 33, console's 33 to 65) |
   | 33 | 0 | x 32, width 0, then -32 | the left strip only; the console's strip is cut off |

   Negative widths are normal; the controls still exist and `visible` still switches the step consoles.
3. **A narrow panel still draws and clicks.** At width 33 and 65 the strips draw fully (screenshots in the
   scratch dir, `probe-panel-65-wide.png`). Clicks reach the backend: at width 33 Rerun started a new build (the
   console's last line went from `7:27:05 PM: Execution finished …` to `7:27:56 PM: …`), and the eye opened its
   list popup (Show Warnings, Show Successful Steps). The tree and console keep working at width 0: Ideate
   draws them from `BuildTreeApi` and the text control, not from `bounds`.

### Layout (`LuxPaneView`, `stackedBuild`)

Only for `ScreenLayout.PORTRAIT` (taller than wide, so also a tablet held upright), the Build window, and a panel
with a Build tree. Everything else (desktop, tablet or phone sideways, the Run window) is unchanged.

```
411 dp wide, Build window 764 dp tall
 0     65                                  411
 +------+----------------------------------+
 |strips| console (67%)  <- locals' bounds ignored, `visible` still honored
 |33+32 |----------------- drag border ----|
 |      | Build tree (33%)                 |
 +------+----------------------------------+
```

- Ideate tells the backend the panel is 65 dp wide (`BUILD_STRIPS_WIDTH` = 33 + 32; 73 since "Toolbars as rows") and as tall as the pane, taken
  from the whole pane (`positionInWindow` and size), not `boundsInWindow`, so a page slide doesn't resize it.
- The strips are the panel's own drawing at the left; the console and tree fill a `SplitPane` (stacked) beside it,
  with the console's share starting at 0.67. The border drags as every other split does; the share is kept while
  the window is shown.
- Tree selection to console switching is unchanged (`visible`).
- Checked on the desktop at a 411 × 891 window (`RunTabsLiveTest.buildPortrait`): panel 65 × 764, console above
  the tree, the eye menu opens, Show Successful Steps adds the task rows (2 to 8 rows), selecting `:app:testClasses`
  shows that step's console. `StackedBuildTest` covers the choice of layout.
- **Superseded below:** the strips are no longer shown as a column; see "Toolbars as rows".

### Toolbars as rows (cell geometry, the remap, popups) [Seen run, desktop 411 x 891, Mac backend, dark theme]

The two toolbars are now horizontal rows: the console's above the console, the Build tree's above the tree, each
with a 1 px line in `IslandsDark.toolWindowBorder` under it, and the existing line between console and tree.

```
[ Soft-Wrap  Scroll to the End  Clear All ]
-------------------------------------------   1 px
[ console                                 ]
============ drag split, 1 px line ========
[ Rerun  Stop  Pin  Filter ]
-------------------------------------------   1 px
[ Build tree                              ]
```

The buttons are still drawn by the backend (BuildView builds their actions in code, so they are not registered
action groups). Ideate keeps the Lux panel, receives its bitmap, and does not show it. `BuildToolbarRow` cuts each
button's 22 x 22 dp cell out of the bitmap and draws the cells in a row. Code: `BuildToolbarCells.kt`.

**Panel width is now 73, not 65.** At 65 (33 + 32) the backend gives the tree its least width, 8, and the tree's
border sits at x = 41, with the console's own area to its right. Both are painted over the console strip, so a
Soft-Wrap, Scroll to the End or Clear All cell lost its left 9 dp: a vertical border line ran through every cell and
the hover frame was cut on the left. With 33 + 8 + 32 = 73 the console's strip starts at x = 41, clear of the tree.
Measured at 73 by hovering each button (the backend draws a 22 x 22 rounded frame, seen whole inside the cell):

| Button | Strip | Cell x | Cell y (top) | Icon (16 x 16) centre |
|---|---|---|---|---|
| Rerun | left | 5 | 4 | 16, 15 |
| Stop | left | 5 | 30 | 16, 41 |
| Pin | left | 5 | 56 | 16, 67 |
| Filter (eye) | left | 5 | 82 | 16, 93 |
| Soft-Wrap | console's | 46 | 4 | 57, 15 |
| Scroll to the End | console's | 46 | 30 | 57, 41 |
| Clear All | console's | 46 | 56 | 57, 67 |

Every cell is 22 dp square, a button every 26 dp from 4 dp under the panel's top. (At 65 the same buttons were 8 dp
further left, x 38; their icons are the same.) `ponytail:` fixed numbers from one backend and theme; read the places
from the backend, or find the frames in the bitmap, if a theme or scale moves them.

**Row look.** The row is IntelliJ's horizontal toolbar as `ToolWindowToolbar` (Gradle) has it: 7 dp at the sides, 5 dp
above and below a 22 dp button (row 32 dp, icons centred, 8 dp above and below). The gap is 4 dp, the backend's own
26 dp pitch. A 16 dp icon sits 3 dp inside its cell, so the first icon is 10 dp from the row's edge and the icons are
10 dp apart. The 1 px lines are 1 physical pixel, as the line between console and tree.

**The remap.** Each cell takes the existing pointer path (`luxPointer`, the one a whole panel uses) with `origin` set
to the cell's top left in the strip: the event point is the cell's origin plus the point inside the cell, and
`xAbs`/`yAbs` are the panel's place plus that. Hover (Entered, Moved, Exited), press, release and click, a touch's
Entered and two Moved before its press, all work as in the panel. Example: a press 11 dp right and 11 dp down inside
the Pin cell is sent at panel point (16, 67). `BuildToolbarCellsTest` checks the cells and this mapping.

**Popups.** Seen: the backend places a button's menu and its tooltip from the panel's place on the screen plus the
button's place in the panel, so with the panel at the pane's top left they opened at the old strip position, e.g. the
Filter menu near the top of the window while the Filter button is at the bottom. All seven buttons sit in one vertical strip, but the two rows sit at
different heights, so no single panel place suits every cell. A cell therefore moves the panel when the pointer enters
or presses it: it tells the backend (the existing `resizeBackendPanel`, same size) the panel's top left is the cell's
screen place minus the cell's place in the panel (`BuildCell.panelOrigin`). Seen after that: the Pin Tab tooltip and
Soft-Wrap's tooltip open right under their buttons, and the Filter menu (Show Warnings, Show Successful Steps) opens
under the eye just below it, its left edge 4 dp right of the button's. Show Successful Steps changed the rows from 2 to 8.

**Checked** (`RunTabsLiveTest.buildPortrait`, 411 x 891): the panel is 73 x 764; Filter opens its menu and Show
Successful Steps adds rows; selecting a step switches the console; Soft-Wrap toggles (its button shows selected);
Scroll to the End works; Clear All empties the build's console (the trash button goes faint, and the build's console
is blank when its row is selected again; the selected step keeps its own console); Rerun starts a new build. Hover
frames were seen on Rerun, Pin, Filter, Soft-Wrap, Scroll to the End and Clear All; Stop is disabled and shows none.

**Known, not changed.** In the test the next hover after a tooltip was showing is sometimes not drawn (for example
Scroll to the End right after Soft-Wrap's tooltip). The events sent are right (an Entered at the cell's own point
and an Exited from the old cell); the first mouse event after a tooltip seems to close it in the backend. The old
strip had the same events.

Only on a phone: the stacked layout needs `ScreenLayout.PORTRAIT` and a window narrower than 600 dp
(Android's tablet line, as in `screenLayout`); a tablet upright keeps the backend's layout. Checked on
the S24+ (411 dp wide) with xtool's Sync tab: console on top, the tree (`xtool: finished`) below, both
toolbar strips on the left; dragging the divider moves it.

Checked on the S24+ (xtool's Sync tab): both rows drawn with their lines, and the Filter menu opens
under its button.

## Addendum (2026-11-23): stacked BuildView in any window

IntelliJ's `BuildView` (tree | console, the console with its own `BuildConsole` toolbar on its right) is shown in two places: the Build window (with a `BuildView` toolbar strip on the left: Rerun, Stop, Pin, Filter) and the Run window for a Gradle or Maven task (BuildView alone, under the Run tab's own horizontal toolbar row). The stacked layout on a phone held upright now applies to any Lux panel whose locals hold both a `PanelBuildTree` and a `PanelConsole`, in any window (`stackedBuildView(portrait, locals)`), with the strips read from the locals' bounds (`buildStrips`).

Measured bounds (Ideate's log "Lux panel N: local M has bounds"):

| Window | Panel width | Tree | Console | Strips |
|---|---|---|---|---|
| Run (S24, 411 dp) | 411 | `x=0, y=32, width=135, height=681` | `x=136, y=32, width=243, height=681` | top row 0..32, no left strip, console strip x 379..411 |
| Build (stacked) | 73 | `x=33, y=0, width=10` | `x=44, y=0, width=-3` | left strip 0..33, no top row, console strip from 41 to 73 |

Rule, in panel dp:

- Top row: y 0 until the smaller `y` of the tree and the console (0: none). Drawn whole, full width, cut from the Lux bitmap, with pointer events sent to the panel at the same spot. The backend already draws a line under it, so Ideate adds none.
- Left strip: x 0 until the tree's `x` (0: none).
- Console strip: from the console's right edge (`x + width`) to the panel's right edge.
- A strip's buttons are 22 dp squares at (strip left + 5, strip top + 4 + 26 * index), where the strip top is the top row's bottom. Build: x 5 and x 46, y 4 + 26 i (as before). Run's console cells: x 384, y 36 + 26 i.
- Width told to the backend: with a left strip (tree `x` > 0, Build) 73, as before; without one (Run) the pane's full width, so the backend's own top row stays whole. The tree's `x` is the same at any width, so the rule doesn't flip.
- Order, top to bottom: top row; then a split with the console toolbar row and console first, the `BuildView` toolbar row (only with a left strip) and tree second.

Checked on the Android emulator (Pixel_3a_API_34, portrait) against a Mac backend: Run window after the Gradle task `projects` shows the console on top and the tree below, Run's toolbar row whole (its ⋮ opens "Modify Run Configuration..." under it), and the console toolbar row's Soft-Wrap toggles; the Build window after a Gradle sync looks as before and its Filter menu opens under the button.

## Addendum (2026-11-26): ANSI colours in consoles

The backend removes ANSI escapes from console output and sends each coloured range as a `CustomStyleHighlighterModel` with `lightAttributes` and `darkAttributes`. The client used only the text attributes key, so the colours were lost. `RawHighlight` now keeps both styles (`IdeaTextAttributes.toStyle()`), and `toHighlight` uses the dark one when `EditorScheme.isDark`, else the light one, in place of the key lookup, as JetBrains Client's `FrontendCustomStyleHighlighterModelHandler` does. `isDark` follows IntelliJ's `ColorUtil.isDark` on the TEXT background: `(luminance + 0.05) / 0.05 < 4.5`, so `0x1E1F22` is dark and `0xFFFFFF` is not. This runs in the shared highlighter path, so editors get these highlighters too, as in JetBrains Client.

The colours inside those attributes arrive as `DualColor` (a backend `JBColor`, light and dark values; e.g. red is `DualColor(light = 240,82,79, dark = 240,82,79)` under Islands Dark), which `toArgb` used to drop. `toStyle(dark)` now takes the dark half for `darkAttributes` and the light half for `lightAttributes`; scheme loading still passes nothing and keeps leaving `DualColor` out. Checked live on a backend with Islands Dark: `\u001b[31mred` shows in `0xF0524F`, `\u001b[1;32m` in bold `0x5C962C`, `\u001b[44m` on a `0x3993D4` background.

## Addendum 2026-12-23 07:57 IST: links in consoles (issue 494)

The "links" the 2026-11-21 ConsoleEditor addendum lists as not done now work.

- **What the backend sends.** A `HyperlinkHighlighterModel` in the console's text control markup, e.g. for `Main.java:9`, `IllegalStateException` and `https://www.jetbrains.com/` in `Main`'s output, with `HYPERLINK_ATTRIBUTES` as its key. Ideate already drew that style; it now also keeps that the range is a link (`Highlight.link`).
- **Pointer and click** (`EditorHyperlinkSupport`). The hand shows over a link's text. A left click or a tap follows it; a drag, a middle or right click doesn't. Where links overlap, the shortest wins, then the leftmost. JetBrains Client gives a console link no hover style (`FrontendHyperlinkHighlighterModelHandler` passes none), so neither does Ideate.
- **Following** fires `HyperlinkNavigateModel.navigate` with the highlighter's id. The backend opens a file itself. The last link followed has `FOLLOWED_HYPERLINK_ATTRIBUTES`; the one before gets its own look back.
- **URLs.** The backend doesn't open them: it fires `RemoteControlSession.openUrl` (it forwards a localhost URL's port first), and Ideate didn't listen. It now asks, as `UnattendedHostSession.doShowUrlConfirmation` ("Remote Development", "Remote host wants to open the following URL: …", Open and Cancel), then opens the device's browser. This serves everything on the backend that calls `BrowserUtil.browse`, not only consoles.
- **Left:** the dialog's "Do not ask for 'www.jetbrains.com'" box and the Trusted Domains settings page it fills.
- **Live check** (`ConsoleLinksLiveTest`): a click on `Main.java:9` opens the file at line 9; a click on the URL asks, and Open opens it. A backend drops a run asked for while it still indexes a project it just opened.

## Addendum 2026-12-23 08:40 IST: two links on the same text (#506)

For a stack trace's `Main.java:9` the backend sends two links with the same range and layer. Clicked in JetBrains Client (263.7307.200), the text turns the followed colour, and goes back to the link colour when another link is followed.

- **Which one is followed:** the shortest, then the leftmost, then the first (`EditorHyperlinkSupport.choosePreferredLink`).
- **Which one shows:** the same one. `IterationState` compares the layer, then the length; for equal ones the first stays on top ("that's how IterationState works de facto", says `choosePreferredLink`).
- **Ideate:** `ConsoleEditor` sorts its highlights that way before painting, so the followed link is the one on top. Before, the last of two equal links was on top, and the text stayed blue.

## Addendum 2026-12-23 08:53 IST: the followed colour, checked live (#506)

`ConsoleLinksLiveTest` now waits until the clicked `Main.java:9` is drawn in the followed colour. It passed three times in a row with the fix of 885e5a53, and never got there on the commit before it. The backend sends two links with the same range and layer there (for example ids 28 and 32, both 396..407, layer 5900) and the click follows the first. The colour arrives in its own message after the editor has opened, so a screenshot taken at once can still be blue.

## Addendum 2026-12-23 09:15 IST: Debug in split mode (issue 508)

Section 8.2 holds for Run only. For Debug the backend sends no tool window over rd. It sends a session
(`XDebuggerManagerSessionEvent.ProcessStarted`) over Fleet RPC, and the program's output as a text control of
kind `Console`; `solution.debuggerConsoleInfoModel.consoleInfoIdsMapping` ties the two by the session's
`consoleId` (e.g. `1`). In section 8.3, `CwmRunConfigurationExecuteArgs("Debug")` fails with `Must be
DefaultRunExecutor.EXECUTOR_ID`; the `Debug` action works. Details:
[`plans/debug-tool-window.md`](plans/debug-tool-window.md).

## Addendum 2026-12-23 18:37 IST: trusted domains (issue 504)

The box and the settings page that the addendum on issue 494 lists as left are there. From JetBrains Client 263.7307.200:

- **The question** (`UnattendedHostSession.doShowUrlConfirmation`). "Do not ask for 'www.jetbrains.com'" is off at first. Open with a tick adds the host; Cancel saves nothing. Only the exact host counts: `jetbrains.com` doesn't trust `www.jetbrains.com`. The port and `http` or `https` make no difference.
- **What Ideate adds** (D50). Its own list, taken once from the client's; hosts compared in lower case and ASCII, so `bücher.example` is `xn--bcher-kva.example` and a look-alike name is another host. An address that isn't plain `http` or `https`, or in which `java.net.URI` finds no host, is always asked about and has no box. A damaged list trusts nothing.
- **The page** (`TrustedDomainsSettingsConfigurable`, Settings | Tools, weight 110; `TrustedDomainsPanel`, an `AddEditDeleteListPanel`). Without a Tools group from the backend it is at the root.

| Part | Measured |
|---|---|
| Panel in the page | x 16, y 11; 16 right and below |
| Title line | 20 high, text at the left edge |
| Frame | 1 all round |
| Toolbar | 24 high and a 1 line below; Add, Remove, Edit 26 × 24 each (drawn 22), no gaps. Remove and Edit are off without a selection |
| List | 4 above and below; rows 24 high, full width, text at 1 |
| Empty list | "No trusted domains yet", centred, a third of the free height above it (`StatusText`) |
| Add and Edit dialog | titled "Add Trusted Domain" for both; 393 × 143: as wide as its message on one line needs; OK is off while the field is empty |

- Domains are sorted without regard to case; an added one is last until the page is opened again. After Remove the row that takes the place is selected. Keys in the list: Enter edits, Delete (Backspace on a Mac) removes, ⌘N or Alt+Insert adds.
- **Left:** typing to find a row (`ListSpeedSearch`) and selecting several rows.
- **Checked live** against a 263.7307.200 backend, at desktop and phone width: the client's list taken once, Add, Edit, Remove, Apply and OK, and the question for a link on a settings page answered with a tick and Cancel, which saved nothing. Opening a trusted page was checked in tests only, with a stand-in for the browser.
