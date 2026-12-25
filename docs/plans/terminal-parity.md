# Terminal parity with IntelliJ (#492)

Research pass written 2026-12-21, 15:51 IST. It checks each row of issue 492 against a live JetBrains Client 263.7307.200, which was a scratch client with its own config paths and the intellij-inspector plugin, connected to a scratch backend serving a demo project. The client ran the reworked terminal engine (`TerminalViewImpl`). The UI density was the default. The inspector reports sizes in logical pixels at scale 2.0.

IntelliJ classes are under `plugins/terminal/frontend/src/com/intellij/terminal/frontend` unless another path is named. Ideate's terminal is `ui/terminal/` (`TerminalView`, `TerminalToolWindow`) and `session/terminal/` (`TerminalTab`, `TerminalKeyInput`, `TerminalTitle`, `TerminalScreen`).

Done already: the Alt bug (part 1), 83b88b8f, `TerminalKeyInput.typedText` (IntelliJ's `TerminalEmulatorKeyEventEncoder.isPrintable`).

## Measured in JetBrains Client

| What | JetBrains Client | Source of the value |
|---|---|---|
| Header | `Terminal` title label 83 wide, then one `ContentTabLabel` per tab (`Remote`, 90×41), then a 52×24 toolbar: New Tab (26×24) and New Predefined Session ▾ (26×24) | `component_tree` |
| Header buttons | the New Tab and ▾ buttons, and the ⋮ and Hide on the right, show only while the pointer is over the header or the window is active | live: `click` refused them as not showing until a `mouse_move` over the tab |
| Title badge (`TerminalEmulatorBadgeAction`) | not in the header: the window has no title actions | `component_tree` |
| ⋮ (Options), one tab | Terminal Engine ▸, Settings │ Close All, View Mode ▸, Move to ▸, Resize ▸ │ Remove from Sidebar │ Hide | live menu, rows 193×26 |
| ⋮ (Options), two tabs | the same with **Group Tabs** after Close All (#482, plan `group-tabs.md`) | live menu |
| ▾ (New Predefined Session) | a list popup of the shells the backend found: `bash (/bin/bash)`, `bash (/opt/homebrew/bin/bash)`, `zsh`, separator, ⚙ Settings | live popup, 248×121 |
| Tab right-click menu | Rename Session, Open as Editor Tab │ Close Tab, Close All Tabs, Close Other Tabs │ Split Right, Split and Move Right, Split Down, Split and Move Down │ Select Next Tab, Select Previous Tab, Show List of Tabs | live menu, rows 245×26 |
| Output editor font | JetBrains Mono 13, line height 18 (ascent 14, descent 4), line spacing 1.0, space width 8, no ligatures | `editor_metrics`; the scratch config's editor font, which Terminal settings follow by default |
| First line's top | y = 6 (`TerminalUi.blockTopInset`) | `editor_metrics` `lineY` |
| Gutter | `EditorGutterComponentImpl` 13 wide, left of the text | `component_tree` |
| Vertical scroll bar | 14 wide, starts 18 below the top | `component_tree` |
| Find (`Terminal.Find`) | a floating `SearchReplaceComponent` in the top-right corner of the output (`SearchReplaceWrapper` 500×50 at x = width − 500; the component 482×34 at 9,11). The field holds Search History, then **Match Case** and **Regex** only (no Words). Then `0/0`, ↑ Previous Occurrence, ↓ Next Occurrence, ✕ Close (26×24 each) | `component_tree`, screenshot |
| Port forwarding | a `PortForwardingWidget` panel under the output ("Your application is listening on ports:"), 0 high while no port is open | `component_tree` |

Not reached live (the inspector could not open them, so they come from the sources): the terminal right-click menu (the Air placeholder's editor is found first by `click under`, and `ShowPopupMenu` needs the window focused), the Terminal Engine submenu, copy on select, the beep, links, mouse reports, wide characters and tabs after a restart.

## The rows, confirmed

| # | Row | Status in JetBrains Client | IntelliJ class to copy | What Ideate reuses |
|---|---|---|---|---|
| 1 | Clear Buffer clears the screen too | source: two steps | `TerminalClearBufferAction` → `TerminalSessionController` (clear history, then `\\e[2J` style screen clear) | `TerminalTab.clearBuffer` (`TerminalTab.kt:221`) |
| 2 | Tab title cut | source | `StringUtil.trimMiddle(text, 30)` in `platform/execution-impl/.../TerminalTitle.kt` `buildTitle` | `TerminalTitle.kt:27` |
| 3 | Caret blink period | source | `TerminalCursorPainter`, `editorSettings.caretBlinkPeriod` | the editor's blink setting, as `EditorView` reads it |
| 4 | Wide (CJK) characters | source | `TerminalOutputModel` / JediTerm `CharUtils.isDoubleWidthCharacter` | `TerminalTab.kt:293`, `TerminalScreen` |
| 5 | Find | **live**: floating bar, Match Case + Regex | `TerminalSearchSession`, `TerminalSearchController` | `FindBar` / `FindBarState` (`ui/FindBar.kt`, `EditorSearch.kt`): hide the W toggle and the replace row, float it top-right |
| 6 | Tab right-click menu | **live** (new row, not in the issue) | `TerminalToolWindowTabsManager` actions: `Terminal.RenameSession`, `Terminal.MoveToEditor` ("Open as Editor Tab"), `Terminal.CloseTab`, close all/others, `TW.SplitRight`…, select next/previous, `ShowContent` | `ContextMenuArea` + `MenuItem` as `TerminalView` uses them; `HeaderTab` |
| 7 | Terminal right-click menu | source (`Terminal.ReworkedTerminalContextMenu`): Find, New Tab, Close Tab │ Copy, Paste, Paste from History, Select All │ Clear Buffer, Page Up, Page Down │ Line Up, Line Down │ hyperlink group | `intellij.terminal.frontend.xml` group | Ideate's four entries in `TerminalView.kt:364` |
| 8 | ⋮: Terminal Engine ▸, Settings | **live** | `Terminal.ToolWindowActions` (`TerminalToolwindowActionGroup` file) | the ⋮ builder in `ClientScreen.kt` (`options =`) |
| 9 | ▾ predefined shells | **live**: shells listed by the backend, plus Settings | `TerminalNewPredefinedSessionAction` | `DropDownMenu`; where the shell list comes from over the wire is the first build step |
| 10 | Links (OSC 8, file paths) | source | `TerminalOutputModel` hyperlinks, `Terminal.HyperlinkContextMenu` | the console link path (`HyperlinkNavigateModel` in `session/MarkupExtensions.kt`) |
| 11 | Copy on select | source, off by default | `view/impl/CopyOnSelectionHandler` | Ideate's copy |
| 12 | Mouse reports | source | `view/impl/TerminalMouseEventsHandlerImpl` | `TerminalTab.kt:105`, `TerminalView.kt:116` |
| 13 | Terminal font and spacing settings | source | `JBTerminalSystemSettingsProviderBase` | Settings ▸ Tools ▸ Terminal values over the wire |
| 14 | Beep | source | `TerminalOutputEvent.Beep` → `Toolkit.beep` | `TerminalTab.kt:101` |
| 15 | Split right / down | **live** (in the tab menu) | `TerminalToolWindowSplitContentProvider` | Ideate's tool window splits, if any |
| 16 | Paste from History | source | `Terminal.PasteFromHistory` | the editor's Paste from History, if Ideate has it |
| 17 | Tabs kept across restarts | source | `TerminalToolWindowTabsManagerImpl` | the reconnect restore |
| — | Title badge | **dropped**: not shown in JetBrains Client 263 | `TerminalEmulatorBadgeAction` | — |
| — | Group Tabs | covered by #482 | | |
| — | Port forwarding widget | **new**, not in the issue; it belongs with remote ports, not the terminal | `PortForwardingWidget` | to be filed separately |

## Order

Small bug fixes first, then what users hit most, then the rest. One push per row, each with a test that fails without it.

1. Row 1, Clear Buffer.
2. Row 2, title cut.
3. Row 4, wide characters.
4. Row 3, blink period.
5. Row 5, Find (reuse `FindBar`).
6. Row 7, terminal right-click menu (its Find and Close Tab entries need rows 5 and 6).
7. Row 6, tab right-click menu (without the split entries until row 15).
8. Row 8, ⋮ Terminal Engine and Settings.
9. Row 9, ▾ predefined shells.
10. Row 10, links.
11. Row 11, copy on select.
12. Row 12, mouse reports.
13. Row 13, font settings.
14. Row 14, beep.
15. Row 16, Paste from History.
16. Row 15, splits.
17. Row 17, tabs after a restart.

Before each row that draws something new, measure it in JetBrains Client first and add the client-vs-Ideate table to this plan as an addendum.

## Addendum (2026-12-21, 15:51 IST): row 1's class corrected

Row 1 named `TerminalClearBufferAction` and a screen-clear sequence, which were guesses. The source says otherwise. `Terminal.ClearBuffer` is `action/TerminalClearAction` (`intellij.terminal.frontend.xml:136`, ⌘K on the Mac keymaps). In the output editor, it calls `TerminalInput.sendClearBuffer()`, which sends a `TerminalClearBufferEvent` to the session, so the session clears both the history and the screen. The action is hidden on Windows (`update`). Before building row 1, find out whether Ideate's split-mode path (`RdTtyConnector`) can send that event, or whether the client clears both itself.

## Addendum (2026-12-21, 15:53 IST): build order from head, and row 1 built

Head changed the order so that what people use every day comes first:
1. Clear Buffer
2. Find (reuse `FindBar`)
3. Terminal right-click menu
4. Tab right-click menu
5. Links (`HyperlinkNavigateModel`)
6. Hover-only header buttons, and ⋮ Engine/Settings
7. ▾ shells
8. Copy on select
9. Mouse reports
10. Wide characters
11. Font settings (check the 13/18 measurement against today's editor-font numbers)
12. Title cut
13. Blink period
14. Beep
15. Paste from History
16. Splits
17. Tabs after a restart

For the rows that came from the source only (the menus, Engine, links, mouse), the live check is retried when each is built, so the plan records the measured version.

Row 1: in split mode, `TerminalClearBufferEvent` is handled on the client, in the frontend's `session/jediterm/TerminalSessionInput`, on the client's own JediTerm buffer. That is the same place Ideate keeps its buffer. So Ideate copies that handler as `clearTerminalBuffer` in `TerminalTab.kt`:
1. `clearHistory()`.
2. If the cursor row is above 0, keep the cursor's line.
3. `clearScreenBuffer()`, then `addLine` that line.
4. `linePositionAbsolute(1)`.

Nothing goes to the backend. The test is `TerminalScreenTest.clearBufferKeepsOnlyThePromptLineAtTheTop`.

## Addendum (2026-12-21, 16:00 IST): row 2, Find, built

- **The search:** `ui/terminal/TerminalSearchSession.kt` copies IntelliJ's `TerminalSearchSession`. The lines are joined by line breaks and searched with the editor's `findAll`. Each match becomes a `TerminalMatch` (row, start, end).
- **The first match shown:** `firstTerminalMatch` copies `TerminalSearchResults.firstOccurrenceAtOrAfterCaret`. That is the first match at or below the row three lines under the view's top. When that is the very first match (IntelliJ checks `index > 0`), or no match is that low, it shows the last match instead.
- **Scrolling:** a match outside the view is scrolled to the middle (`terminalTopToShow`, which follows `SelectionManager`'s `ScrollType.CENTER`).
- **The bar:** the editor's `FindBar` with `withWords = false` (Match Case and Regex only), 482 wide, 11 below the top and 9 from the right.
- **Colours:** `BLOCK_TERMINAL_SEARCH_ENTRY` and `BLOCK_TERMINAL_CURRENT_SEARCH_ENTRY`. When the scheme lacks them, the editor's `TEXT_SEARCH_RESULT_ATTRIBUTES` and `SEARCH_RESULT_ATTRIBUTES`.
- **The shortcut:** ⌘F reaches the terminal because `KeymapShortcuts.BOUND_ACTIONS` gives Terminal.Find the shortcuts of Find (`use-shortcut-of`).
- **Not done:**
  - The bar doesn't close when a program switches to the alternate screen.
  - A match across a line break is drawn on its first line only.
  - The Islands wrapper (the rounded island and its left and bottom border) isn't copied.
  - The live comparison is pending: the compose-control and intellij-inspector MCPs are disconnected.

## Addendum (2026-12-21, 16:03 IST): row 3, the terminal right-click menu, built

- **The menu:** `terminalContextMenu` in `TerminalView.kt` copies `Terminal.ReworkedTerminalContextMenu`:
  - Find, New Tab, Close Tab │
  - Copy, Paste, Select All │
  - Clear Terminal, Page Up, Page Down │
  - Line Up, Line Down.
- **Labels:** TerminalBundle's. "Clear Buffer" is now "Clear Terminal", IntelliJ's text.
- **Off states:** Copy is off without a selection. The four scrolling items are off in the alternate screen (`isOutputModelEditor`), and their keys then go to the program.
- **Scrolling:** Line Up and Line Down copy `TerminalOutputScrollingModelImpl.scrollByLines` (`TerminalOutputScrollingModel.kt`). Page Up and Page Down move by the whole lines that fit in the view.
- **Close Tab:** as the header's ✕. Closing the last tab hides the window (`TerminalToolWindow` now takes `onHide`).
- **Shortcuts, from the plugin's XML** (`PLUGIN_SHORTCUTS`):
  - New Tab: Ctrl+Shift+T, and ⌘T on the Mac keymaps (`replace-all`).
  - Line Up and Line Down: Ctrl+↑ and Ctrl+↓.
  - Page Up and Page Down: Shift+PgUp and Shift+PgDn.
  - Select All: ⌘A on the Mac.
  - Close Tab: CloseContent's shortcut (`BOUND_ACTIONS`).
- **Left for later:** Paste from History (row 15) and the hyperlink group (row 5) join this menu with their rows. The VSCode keymap's New Tab shortcut isn't copied.
- **Live check pending:** the menu itself, measured in JetBrains Client through ShowPopupMenu, still has to be compared once the MCPs are back.

## Addendum (2026-12-21, 16:07 IST): row 4, the tab right-click menu, built

- **Source:** `ToolWindowContentUi.initContentActionGroup`. The terminal adds `Terminal.RenameSession` (anchor first) and `Terminal.MoveToEditor` (anchor last) to `ToolWindowTabContextMenu`.
- **The menu (`terminalTabMenu` in `TerminalToolWindow.kt`):**
  - Rename Session, Open as Editor Tab │
  - Close Tab, Close All Tabs, Close Other Tabs │
  - Split Right, Split and Move Right, Split Down, Split and Move Down │
  - Select Next Tab, Select Previous Tab, Show List of Tabs.
- **Working now:**
  - the three Close items (closing every tab hides the window, as the ✕ does);
  - Select Next and Previous, which move from the selected tab and wrap (`NextTab`).
- **Greyed out until built:**
  - Rename Session (sets `userDefinedTitle`; needs an input popup);
  - Open as Editor Tab;
  - the splits (row 16);
  - Show List of Tabs.
- **Not copied:** the tool window's own group after the tab items (`createPopupGroup`: View Mode, Move to, Resize, Remove from Sidebar). It belongs to every tool window, not the terminal.
- **Live check pending:** compare against JetBrains Client once the MCPs are back.

## Addendum (2026-12-21, 16:09 IST): row 4, the window's group in the tab menu

- **Change:** a tab's right-click menu now ends with the window's own group (View Mode, Move To, Resize), as `ToolWindowContentUi.showContextMenu` adds `toolWindowGroup` after `initContentActionGroup`.
- **Reuse:** the group is built once in `ClientScreen`'s `Window` (`windowGroup`) and used by both the ⋮ menu and `TerminalHeaderTabs`. Nothing is copied.
- **Greyed-out items:** the items greyed out in row 4 stay where JetBrains Client has them (head, 2026-12-21). They are open rows on #492, not deviations.

## Addendum (2026-12-21, 16:15 IST): row 5, links: how IntelliJ finds them, and the plan

**Correction to the table:** `HyperlinkNavigateModel` is the console's link path, not the terminal's. The terminal's links come from their own RPC.

**What the session carries:** `RdTerminalSession` (the classic `TerminalModel` path Ideate uses) has no link data. Its members are `title`, `size`, `scroll`, `closed`, `outputConnected`, `portForwardingSession`, `initialState`, `input` and `output` (`javap`, intellij.platform.split.protocol.jar).

**How the reworked terminal gets links:** two fleet RPC APIs in plugins/terminal/src/.../hyperlinks/rpc, which do not depend on the terminal session:

| API | call | what it does |
|---|---|---|
| `TerminalHyperlinksRemoteApi` | `createNewSession(TerminalCreateHyperlinksSessionRequest(projectId))` → `TerminalHyperlinksSessionId(id: Int)` | the backend starts a `BackendTerminalHyperlinkFacade` with the project's console filters (`CompositeFilterWrapper`) |
| `TerminalHyperlinksRemoteApi` | `closeSession(projectId, sessionId)` | cancels it |
| `TerminalHyperlinksSessionRemoteApi` | `getInputEventsSink(projectId, sessionId)` → `SendChannel<TerminalHyperlinksInputEvent>` | the client sends `ContentUpdated(TerminalOutputContentUpdateDto)` and `WorkingDirectoryChanged(path)` |
| `TerminalHyperlinksSessionRemoteApi` | `getHyperlinkUpdatesChannel(projectId, sessionId)` → `ReceiveChannel<TerminalHyperlinksOutputEvent>` | the backend sends `HyperlinksUpdated(stamp, coveredStart, coveredEnd, hyperlinks)`, `TaskFinished(stamp)`, `FiltersUpdated` (send everything again) |
| `TerminalHyperlinksSessionRemoteApi` | `handleHyperlinkClick(projectId, sessionId, TerminalHyperlinkClickedEvent(hyperlinkId))` | the backend follows the link (opens the file, the URL) |
| `TerminalHyperlinksSessionRemoteApi` | `findInvisibleHyperlinks(projectId, sessionId, TerminalHoverLineRequest)` | links found only on hover |

**A content update** (`TerminalOutputContentUpdateDto`) looks like this:

```
text              "lines startLine..endLine joined by \n"
startLine         absolute line index (lines trimmed off the top still count)
endLine           inclusive
startOffset       absolute offset of text[0]
trimStartLine     first line still kept
trimStartOffset   its absolute offset
modificationStamp grows with each change
```

"The update always extends to the current end of the document" (`BackendTerminalHyperlinkHighlighter.mergeContentUpdate`). So the client sends everything from the first changed line to the end, as `TerminalOutputModelChangesTracker.getFirstChangedLineAndReset` does.

**A result** (`TerminalHyperlinkInfoDto`) has:
- `id: TerminalHyperlinkId(value: Long)`;
- `absoluteStartOffset` and `absoluteEndOffset`;
- `style`, `followedStyle` and `hoveredStyle`, each a `TerminalTextAttributesDto(attributesKey: {externalName, fallback})`, coloured from the client's scheme;
- `isInvisibleLink` and `layer`.

`TerminalHighlightingInfoDto` (colour only) and `TerminalInlayInfoDto` come over the same channel.

**OSC 8 links** are found on the frontend (`FrontendOsc8HyperlinksProcessing`, `JediTermOsc8HyperlinkFilter`) and never reach the backend.

**Plan for row 5, three pushes:**
1. **5a, `kernel/TerminalHyperlinksKernel.kt`:** the two API descriptors, in the `StructureTreeApi` style (JSON arguments; `RemoteKind.SendChannel` and `ReceiveChannel` exist in fleet.rpc.jar).
2. **5a, `session/terminal/TerminalHyperlinks.kt`:** per tab, one links session. It holds the document (history + screen lines, absolute line and offset bases, counting the lines JediTerm drops off the history top) and sends from the first changed line to the end. It also keeps the results by absolute offset.
3. **5a, `TerminalView`:** draws the link style, and the hovered style under the pointer. A click calls `handleHyperlinkClick`. The hand cursor shows on a link.
4. **5b:** OSC 8 links on the client: JediTerm's `HyperlinkStyle`; a click opens the URL.
5. **5c:** `Terminal.HyperlinkContextMenu` in the right-click menu (Open Link, Copy Link Address). Invisible (hover) links are left for later.

## Addendum (2026-12-21, 16:19 IST): row 5, the trace of JetBrains Client 263.7307.200

**How it was taken:** a scratch JetBrains Client (own config, system, log and plugins folders) against the scratch backend on 127.0.0.1:6010, with `-Didea.log.trace.categories=protocol.SEND,protocol.RECV`. It ran about 2 minutes, read only. The terminal tab came back on its own. Nothing was typed: the only output is what the shell printed at start (a logo), so no link was found.

**Calls, in order:** these are the FleetRpcModel envelopes, with requestId and the vector clock left out.

```
→ call  TerminalHyperlinksRemoteApi.createNewSession
        args {"request":{"projectId":{"id":"i9vi05a610562q2ikmjm"}}}
→ call  TerminalHyperlinksSessionRemoteApi.getInputEventsSink
        args {"projectId":{"id":"i9vi05a610562q2ikmjm"},"sessionId":{"id":0}}
← call_result  "vs889ca2vf1eb1i3rbom"          (a stream id; stream_init both ways)
→ call  TerminalHyperlinksSessionRemoteApi.getHyperlinkUpdatesChannel   (same args)
← call_result  "63ur59gpmqdshnd53app"
→ stream_data  {"type":"org.jetbrains.plugins.terminal.hyperlinks.session.TerminalHyperlinksInputEvent.WorkingDirectoryChanged",
                "workingDirectory":"/$tcp.ij/rd-<uuid>-posix/private/tmp/…/live492/project"}
← stream_data  {"type":"…TerminalHyperlinksOutputEvent.FiltersUpdated"}
→ stream_data  {"type":"…TerminalHyperlinksInputEvent.ContentUpdated",
                "update":{"text":"","startLine":0,"endLine":0,"startOffset":0,
                          "trimStartLine":0,"trimStartOffset":0,"modificationStamp":63}}
← stream_data  {"type":"…TerminalHyperlinksOutputEvent.TaskFinished","documentModificationStamp":63}
→ stream_data  ContentUpdated {"text":"skorupi\n …logo lines… \n\n<a line of spaces as wide as the screen>",
                               "startLine":0,"endLine":13,"startOffset":0,"trimStartLine":0,
                               "trimStartOffset":0,"modificationStamp":68}
→ stream_data  WorkingDirectoryChanged {"workingDirectory":"/private/tmp/…/live492/project"}
← stream_data  HyperlinksUpdated {"documentModificationStamp":68,"coveredStartOffset":0,
                                  "coveredEndOffset":451,"hyperlinks":[]}
← stream_data  TaskFinished {"documentModificationStamp":68}
```

**What this settles:**
- JetBrains Client in split mode does use these two APIs for a terminal tab. The session id is a small counter per backend project (0 for the first tab).
- `getInputEventsSink` and `getHyperlinkUpdatesChannel` each return a stream id; the events then go as `stream_data` with the full class name in `type`.
- The client sends `WorkingDirectoryChanged` twice: first an eel path (`/$tcp.ij/rd-…-posix/…`), then the plain path once the shell reports its folder.
- The text has the lines from `startLine` through the end, the screen's empty rows included. Trailing spaces are kept, and lines are joined by `\n` with no `\n` at the end.
- `coveredEndOffset` 451 is the length of that text.

**Not seen:** a `HyperlinksUpdated` with a link in it, a `handleHyperlinkClick`, and a trim. Those need output with a path or URL in it, which needs a command typed in the shell; that is the user's call (head, 2026-12-21). The result format comes from the sources (`TerminalHyperlinkInfoDto`) until then.

## Addendum (2026-12-21, 16:52 IST): row 5a built, links through the backend's filters

**What was built, and the IntelliJ class each part copies:**

| Part | Ideate | IntelliJ |
|---|---|---|
| RPC | `kernel/TerminalHyperlinksApi.kt`, `SearchKernel.terminalHyperlinks` | `TerminalHyperlinksRemoteApi`, `TerminalHyperlinksSessionRemoteApi`, `createHyperlinksSession` |
| Document and diff | `TerminalHyperlinksDocument.update` | `getContentUpdate` (first changed line to the end) |
| Trimmed lines | `TerminalScreen.discardedLines/discardedChars`, counted in `TerminalScreenReader` | `TerminalDiscardedHistoryTracker` |
| Results | `TerminalHyperlinksDocument.onOutput` | `processHyperlinksUpdatedEvent`, `TerminalHyperlinksModel.removeHyperlinks` |
| Drawing, hover, click | `TerminalView` (`terminalLinkSpans`, `terminalLinkParts`, `drawTextEffect`, `editorPointerIcon`) | `EditorTextDecorationApplier`, `EditorHyperlinkInteraction` |

**Rules taken from IntelliJ:**
- Base style: the link's `style` key chain, else `HYPERLINK_ATTRIBUTES`.
- Hover: the link's `hoveredStyle` (no change when it has none), with a hand pointer.
- Click: a plain left click (no drag) follows the link; that link then takes `followedStyle`, else `FOLLOWED_HYPERLINK_ATTRIBUTES`.
- A result is applied only up to the first offset changed since its stamp. Links whose end is in the covered range go, and so do links trimmed off the top.

**Document text, for example a 20-column grid:**

| Rows (JediTerm `isWrapped`) | Document |
|---|---|
| `see /tmp/abcdefghijk` (wrapped), `lmnopq.txt`, `$` | `see /tmp/abcdefghijklmnopq.txt\n$` |

A wrapped row is kept at full width, so offset 25 maps to row 1, column 5.

**Left for later:**
- **Alternate screen:** no links there.
- **Invisible links and highlightings:** not built.
- **Working directory:** `WorkingDirectoryChanged` is not sent, because the classic `RdTerminalSession` doesn't carry the shell's folder. The backend resolves relative paths without it.
- **Wide characters:** a run with them is not cut (row 10).
- **5b and 5c:** OSC 8 and the hyperlink menu.

**Checks:**
- **Tests:** `TerminalHyperlinksTest` (5 tests) and two in `TerminalScreenTest`. The wrapped-line test fails when the join reads the flag of the next row (6 tests, 1 failed).
- **Live check:** not done. The compose MCPs are disconnected, so it is waiting on the list. It also needs output with a path in it, and printing that means typing a command in the shell, which is the user's call.

## Addendum (2026-12-21, 16:55 IST): #495, copy reads the wrapped flag of its own row

**JediTerm's meaning:** `TerminalLine.isWrapped` is set on the row the cursor leaves when output runs past the edge, so it means "this row continues on the next one". `SelectionUtil.getSelectionText` reads it on the same row and adds no `"\n"` after such a row (bytecode, offset 261).

**Example on a 20-column terminal:**

| Output | Rows (`isWrapped`) | Copy before | Copy now |
|---|---|---|---|
| `0123456789012345678 x` | `0123456789012345678 ` (true), `x` (false) | `0123456789012345678\nx` | `0123456789012345678 x` |

**Every reader of `wrapped`:**
- **Copy:** `terminalSelectedText`, now top level in `TerminalView.kt`. Fixed. A wrapped row also keeps the space at its edge.
- **Links document:** `terminalLogicalLines`. It already read the flag the right way (row 5a).
- **Title cut:** does not read the flag.
- **Find:** does not read the flag. It joins rows with `"\n"`, so a match across a wrap is not found. That needs matches spanning two rows, and is #496.
- **Reflow on resize:** `TerminalTab.resize` calls JediTerm's `postResize`; Ideate has no reflow code of its own.
- **Writer:** `terminalLines` (`TerminalTab.kt`) builds rows from the backend's saved lines and sets the flag on each row but the last, JediTerm's meaning (`TerminalLineTest`).

**Test:** `TerminalScreenTest.aWrappedLongLineCopiesBackAsOneLine`. It fails with the old code (7 tests, 1 failed).

## Addendum (2026-12-21, 16:59 IST): links row, the working directory (research, no code yet)

**Why it matters:** the backend's filters resolve a relative path like `src/Main.java:12` against the directory sent with `TerminalHyperlinksInputEvent.WorkingDirectoryChanged`. Ideate sends none, so most links in build output are missed.

**What JetBrains Client sent in the trace (masked):**

| Event | `workingDirectory` |
|---|---|
| 1st | `/$tcp.ij/rd-xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx-posix/<scratch>/live492/project` |
| 2nd | `<scratch>/live492/project` |

**Where JetBrains Client gets it:**
- `FrontendTerminalHyperlinksProcessing.trackOutputModelChanges` waits up to 5 s for `sessionModel.terminalState.currentDirectory`, sends it before any content, then sends each change.
- `currentDirectory` comes from `addWorkingDirectoryListener` (`TerminalWorkingDirectoryTracker.kt`), which has two sources:
  1. **Shell integration**: `TerminalShellIntegrationController` parses OSC 1341 in the output. These are `initialized;current_directory=…;history_path=…` at the first prompt and `command_finished;exit_code=…;current_directory=…` after each command. Once `initialized` arrives, the heuristic stops.
  2. **Heuristic**: after Enter (debounced 500 ms), `ProcessInfoUtil.getCurrentWorkingDirectory` on the local shell process. Ideate has no local process, so this source can't be copied.
- In 263 the client starts the shell itself (the trace has no terminal session RPC, only `TerminalExecOptionsCustomizationRemoteApi`), so its own JediTerm sees the OSC 1341 bytes.

**When the scripts send OSC 1341 with the directory:**
- Only the `command-block-support-reworked.{bash,zsh}` scripts do. They are on when `INTELLIJ_TERMINAL_COMMAND_BLOCKS_REWORKED=1`.
- `LocalShellIntegrationInjector.injectShellIntegration` sets that only for the Gen2 terminal with command blocks on, and only when the Shell integration option is on (`LocalTerminalDirectRunner`, line 87).

**Ideate's side:**
- The classic `RdTerminalSession` (`intellij.platform.split.protocol.jar`) has no directory field. Its fields are `origin`, `shellCommand`, `title`, `size`, `scroll`, `closed`, `outputConnected`, `portForwardingSession`, `initialState`, `input` and `output` (raw bytes).
- So the only source is OSC 1341 in `output`, which Ideate's JediTerm drops today.

**Open question:** does the backend run the reworked scripts for a classic session that the client opened, so that the output carries `1341;initialized;current_directory=…`?
- **How to answer it:** a logging-only run against the scratch backend. Add a JediTerm custom-command listener in `TerminalTab` that logs the first field of each OSC 1341 command (`initialized`, `command_finished`, …), not the values. Open one terminal tab and type nothing; `initialized` is sent at the first prompt.
- **If it is there:** parse `initialized` and `command_finished` as `TerminalShellIntegrationController` does, keep the directory on the tab, and send `WorkingDirectoryChanged` before the first `ContentUpdated`. Wait up to 5 s first, as JetBrains Client does.
- **If it is not there:** there is no source without a backend change. That would be a deviation to raise with head.

## Addendum (2026-12-21, 17:08 IST): the logging run, and what moving to JetBrains Client's terminal path would take

### The logging run (answers the open question above)
- **Setup:** scratch backend on 6010, with Ideate on scratch data folders through `hotRunAgentAsync`. One tab was opened with Alt+F12 through the app's own agent MCP, and nothing was typed. The temporary listener was removed before any push.
- **Result:** the shell reached its first prompt in `<scratch>/live492/project`, and JediTerm got **no OSC 1341 command at all**. That emulator does pass OSC 1341 to `processCustomCommand` (`JediEmulator` bytecode), so the bytes really weren't there.
- **Why:** the backend's log line `Started com.pty4j.unix.UnixPtyProcess … from [/bin/zsh, --login, -i]` lists these added variables (names only): `JETBRAINS_INTELLIJ_ZSH_DIR`, `LC_CTYPE`, `TERM_SESSION_ID`, `TERMINAL_EMULATOR` and `ZDOTDIR`.
  - So the classic session's shell **does** load IntelliJ's zsh integration.
  - But it doesn't get `INTELLIJ_TERMINAL_COMMAND_BLOCKS_REWORKED`. The backend's `LocalTerminalDirectRunner.isGenTwoTerminalEnabled()` is hard-coded to `false`; only the client-side `ReworkedLocalTerminalRunner` returns `true`.
  - Without that variable, the reworked script never sends `initialized` or `command_finished`.
- **Conclusion:** on the classic `RdTerminalSession` there is no source for the working directory. The client can set only `shellCommand`, not environment variables, and the session has no directory field.

### How JetBrains Client 263 runs a terminal (correcting "the reworked session RPC")
There is **no terminal session RPC in 263**. The backend's terminal RPCs (`TerminalRemoteApiProvider`) are:

| RPC | Call | What it gives |
|---|---|---|
| `TerminalExecOptionsCustomizationRemoteApi` | `customizeExecOptions({projectId, shellCommand, workingDirectory, envVariables, shellIntegrationAvailable})` | the backend's customizers' command and environment |
| `TerminalProjectOptionsRemoteApi` | `getProjectOptions(projectId)` | `startingDirectory`, `shellPath`, `envData{envs, isPassParentEnvs}` |
| `TerminalTabsStorageRemoteApi` | `getStoredTabs(projectId)` | per tab `name`, `isUserDefinedName`, `shellCommand`, `workingDirectory`, `envVariables`, `processType` |
| `TerminalHyperlinksRemoteApi`, `TerminalHyperlinksSessionRemoteApi` | (row 5a) | links |

**The client starts the shell itself:**
- `startTerminalProcess` → `ReworkedLocalTerminalRunner(project).configureStartupOptions` / `createTtyConnector`, with Gen2 shell integration on.
- The process runs on the backend machine through the project's EEL, which is IntelliJ's remote-execution layer. In remote dev that is `TcpEelMachine` → `IjentSession`: the IJent agent on the backend machine, reached over TCP. Its paths look like `/$tcp.ij/rd-<uuid>-posix/<path>`, the first `WorkingDirectoryChanged` value in the trace.
- The client's own JediTerm (`frontend/session/jediterm/TerminalSessionOutput.kt`) reads the output, including OSC 1341. `TerminalShellIntegrationController` and `addWorkingDirectoryListener` turn it into `terminalState.currentDirectory`.

### What moving Ideate to that path would take
1. **An IJent client:** connect to the backend machine's IJent and spawn a PTY process, with I/O, resize and exit. Its wire protocol and the way JetBrains Client finds and connects to it are **not in the community sources** (`platform/ijent` has only the API and the deploying interfaces). Both would have to be traced in JBC and read from its jars, like the RPC trace before row 5a. This is the big unknown.
2. **Startup options as `ReworkedLocalTerminalRunner` builds them:**
   - `getProjectOptions` for the shell, starting folder and environment.
   - The integration scripts: `LocalShellIntegrationInjector` copies them to the remote side (`transferAndGetRemotePath`). Over IJent, Ideate could point at the backend's own copies, since the same plugin is on the backend.
   - `INTELLIJ_TERMINAL_COMMAND_BLOCKS_REWORKED=1`, `ZDOTDIR`, then `customizeExecOptions`.
3. **Parse OSC 1341** as `TerminalShellIntegrationController` does: `initialized`, `command_started`, `command_finished`, `prompt_shown`, `aliases_received`, … This gives the working directory and command boundaries.
4. **What stays:** Ideate's JediTerm screen, the reader, the view, Find, copy, the links document and everything drawn. JetBrains Client also runs JediTerm on its side, so only where the bytes come from changes, not what draws them: `RdTerminalSession.output/input` becomes an IJent PTY.
5. **What goes:** the classic `RdTerminalSession` put into `ThinClientTerminalHost`, which is `TerminalSessions.bind` and the backend-side tab list. Tabs would then live in Ideate, restored with `getStoredTabs`.

**Effect on #492's rows:**

| Settled by the move | Usable without the move | Unaffected (drawing or input only) |
|---|---|---|
| Links' working directory. Anything built on shell integration (command blocks, prompt marks), which isn't a #492 row yet. | ▾ shells (row 7): `getProjectOptions` and `RdTerminalSession.shellCommand`. Tabs after restart (row 17): `getStoredTabs` gives name and command, but the classic session can't take a folder. | Header buttons, copy on select, mouse reports, wide characters, font, title cut, blink, beep, Paste from History, splits, 5b OSC 8 (JediTerm already calls `setLinkUriStarted`), 5c the hyperlink menu. |

**Rough size:** the largest item on #492 by far, and it can't be sized properly until item 1 is traced.
- Items 2 to 5 are about the size of row 5a each, or less.
- Item 1 is a new protocol plus an unknown connection step. Judging by the fleet RPC work, it is several times row 5a, with a real chance it needs something on the backend that Ideate can't do.

### A cheaper option, which would be a deviation
Send `TerminalProjectOptionsDto.startingDirectory` (the backend started the shell in `<scratch>/live492/project`) as the only `WorkingDirectoryChanged`, before the first content.
- Relative links then resolve from the start folder.
- They are wrong after a `cd`.
- This is head's call, and if chosen it gets a D entry.

## Addendum (2026-12-21, 17:14 IST): row 5b, OSC 8 links

**Built, copied from the 263 sources:**
- `TerminalOsc8HyperlinkFilter` and `TerminalOsc8LinkInfo` are `JediTermOsc8HyperlinkFilter` and `JediTermOsc8LinkInfo`, installed with `setUrlHyperlinkFilter` as `JediTerminalSessionFactory` does. While an OSC 8 link is open, JediTerm writes the text with a `HyperlinkStyle` carrying the target. `TerminalScreenReader` keeps it as `TerminalRun.linkUri`.
- `terminalOsc8Spans` is `Osc8HyperlinksRenderer.reconcile`: a target is a link only if `UrlFilter`'s `URL_PATTERN_OPTIMIZED` matches it over its whole length. For example, `https://example.com/a` is a link, while `notes.txt` and `see https://example.com` are not. Runs of one target next to each other, also over a wrapped row's end, are one link with a negative id.
- Drawn as an invisible link (`EditorHyperlinkInteraction`):
  - Not hovered: plain text.
  - Hovered: `getDefaultHoveredLinkAttrs`, an underline in the terminal's default foreground at alpha 102 (light) or 127 (dark).
  - Hovered with Cmd (Ctrl off macOS) held: `HYPERLINK_ATTRIBUTES`, with the hand cursor.
  - Cmd-click opens the target through `LocalUriHandler`, as `OpenUrlHyperlinkInfo` calls `BrowserUtil.browse`. There's no followed style, as in IntelliJ.

**Not built yet (open rows on #492):**
- The URI tooltip on hover and the "Open ⌘Click" hint a plain click shows (`InvisibleHyperlinkHintManager`). Both need inspector measurements first. On touch, that hint is the only way to open a link.
- `file:` targets, which `UrlFilter` opens in the editor.
- URLs a program split with hard line breaks (`Osc8HyperlinkUtil.mergeSplitUrls`).
- Cmd pressed or released without moving the pointer: IntelliJ's key listener updates the hover; here, the next pointer event does.

## Addendum (2026-12-21, 17:23 IST): row 5c, Terminal.HyperlinkContextMenu

**From the 263 sources:**
- `Terminal.HyperlinkContextMenu` is the last entry of `Terminal.ReworkedTerminalContextMenu`, after a separator (`intellij.terminal.frontend.xml`).
- Its class, `HyperlinkContextMenuActionGroup`, runs only on the backend (`BackendOnly`). Its children are the hovered link's `HyperlinkWithPopupMenuInfo.getPopupMenuGroup` items. It finds the link through two data keys, which JetBrains Client's `TerminalViewImpl.uiDataSnapshot` fills from the hovered link:

| Key | JSON (example) |
|---|---|
| `TerminalHyperlinksSessionId` | `{"id": 3}` |
| `TerminalHyperlinkId` | `{"value": 12}` |

- The place is `EditorPopup`, because the output editor's menu comes from `ContextMenuPopupHandler`.

**Built:**
- `SearchKernel.terminalHyperlinks` hands the session id from `createNewSession` to the tab (`TerminalTab.linksSessionId`).
- A right click (or long press) on a backend link asks `ActionMenus.expand` for the group, with a `CustomDataTimestampModel` holding both keys (`ClientSession.terminalLinkContext`), as the Project and Commit windows already send theirs.
- `withLinkMenu` shows a spinner until the answer arrives, then the terminal's own items, a separator and the link's items. Off a link, or when the link has no items, the menu is the terminal's own.
- OSC 8 links have no menu, as in IntelliJ: their ids aren't known to the backend session.

**Live check pending:** what a file link's and a URL's items are.

## Addendum (2026-12-21, 17:28 IST): row 6, header buttons that show on hover

**From the 263 sources:** this is the new UI's rule for every tool window, not only the Terminal. `InternalDecoratorImpl.updateActiveAndHoverState` shows the header's buttons when any of these is true, and fades them out otherwise:

| Condition | Source |
|---|---|
| the window is narrower than 120 px | `narrow` |
| the pointer is anywhere over the window, not only its header | `HOVER_STATE_LISTENER` → `isWindowHovered` |
| a header popup (⋮) is open | `header.isPopupShowing` |
| the window has the focus | `toolWindow.isActive` |

- It is switched off by the advanced setting `ide.always.show.tool.window.header.icons` and by the client property `DONT_HIDE_TOOLBAR_IN_HEADER`. Nothing in the community sources sets that property. Ideate has neither setting.
- What fades: the header toolbar (title actions, the header toolbar, ⋮, Hide) and the tab toolbar (the Terminal's + and ▾). The tab labels stay.
- The fade is `ShowHideAnimator`, linear: showing takes 130 ms with no delay. Hiding waits 140 ms, then takes 150 ms. A fade that starts part way takes only the part left (from alpha 0.5: showing 65 ms, hiding 75 ms, no wait).
- The buttons only change alpha, so a click still reaches them while they are hidden.

**Built:** `ToolWindow` in `ToolWindows.kt` computes the alpha (`headerButtonsAlpha`, `headerFade`) and applies it to the title buttons, the header toolbar, ⋮ and Hide. It hands the alpha to `headerContent` so that `TerminalHeaderTabs` fades its +.

**Not built:** the ▾ shells button is row 7. The open state of a header button's own drop-down menu (`HeaderEntryButtons`) does not keep the buttons shown; only ⋮ does.

**Touch:** a phone has no hover, so the buttons show only while the window has the focus. A tap on the header focuses the window first (`onHeaderPress`), so the buttons appear on the first tap. As in IntelliJ, a tap on a hidden button still works.

**Live check pending.**

## Addendum (2026-12-21, 17:32 IST): row 6, the Terminal's ⋮ items

- **Source:** `TerminalToolWindowTabsManagerImpl` installs `Terminal.ToolWindowActions` as the window's gear actions. That group holds Terminal Engine ▸ (Reworked, Classic, New Terminal) and Settings. IntelliJ puts gear actions first in ⋮, before its own items for every window.
- **Settings** (`TerminalSettingsAction`) opens Settings at the page `terminal` (`TerminalUtil.TERMINAL_CONFIGURABLE_ID`). Built: `terminalGearMenu`, then a separator, then Ideate's window items. It opens through `openSettingsWindow(SettingsOpen("terminal"))`, the same path a backend `ShowSettingsRequest` takes.
- **Terminal Engine ▸** (`TerminalChangeEngineAction`) sets the client's own `TerminalOptionsProvider.terminalEngine` and opens a new tab with that engine. Ideate has one engine, its JediTerm view on the classic session, so there is nothing to switch. It is left out until head decides (a deviation entry, or a submenu with only Classic).
- **Still missing from ⋮ compared with the live table:** Close All and Remove from Sidebar. These are IntelliJ's items for every window, not Terminal rows.

## Addendum (2026-12-21, 17:34 IST): row 7, where the ▾ shells list comes from

- **JetBrains Client** (`TerminalNewPredefinedSessionAction`) asks `TerminalShellsDetectionService`. On a client that detector is `RemoteProjectShellsDetector`. It checks every path in `UNIX_BINARIES_DIRECTORIES` × `UNIX_SHELL_NAMES` with `eelApi.fs.isRegularFile`, which runs through IJent on the backend machine:

| Folders | Names | Example entry shown |
|---|---|---|
| `/bin`, `/usr/bin`, `/usr/local/bin`, `/opt/homebrew/bin` | `bash`, `zsh`, `fish`, `pwsh` | `zsh` (name only), or `bash (/opt/homebrew/bin/bash)` when one name is found twice |

- The popup is the shells, `OpenPredefinedTerminalActionProvider` items, a separator, then `Terminal.Settings`. A chosen shell opens a tab with that `shellCommand`.
- **The backend has no shell-detection RPC.** The terminal's `RemoteApi`s are tabs storage, project options, exec-options customization, hyperlinks, activity tracker and port forwarding. Ideate has no IJent.
- **What Ideate can do:** opening a chosen shell is possible, because the classic `RdTerminalSession` carries `shellCommand`. The list is the problem. The options, for head:
  1. Only the configured shell from `getProjectOptions().shellPath` (e.g. `/bin/zsh`), then Settings. That is a shorter list than JetBrains Client's, recorded as a deviation.
  2. Check the 16 paths over the connection Ideate started the backend with (SSH or Termux, as `FolderChooser` lists folders). That works only when Ideate started the backend, and it is a second channel next to the session.
  3. Wait for the IJent move.

## Addendum (2026-12-21, 17:37 IST): row 8, copy on select

- **Source:** `CopyOnSelectionHandler` copies the selected text on every selection change while the terminal has the focus. `JBTerminalSystemSettingsProvider.copyOnSelect()` turns it on in either of two cases:
  - always, where the system has an X primary selection (Linux), and it copies there;
  - elsewhere (macOS, Windows), only with "Copy to clipboard on selection", which copies to the regular clipboard.

  Both also need the registry key `editor.caret.update.primary.selection` (default true).
- **The setting** is `TerminalOptionsProvider.copyOnSelection` (default false). It is stored in `options/terminal.xml`:

  ```xml
  <component name="TerminalOptionsProvider">
    <option name="myCopyOnSelection" value="true" />
  </component>
  ```

  Its settings page (`TerminalOptionsConfigurable`) is in the frontend module, so in JetBrains Client this is the client's own file.
- **Built:** `JetBrainsWorkspace.terminalCopyOnSelection` reads it, the same way as ligatures and caret blinking. It is read once per project into `terminalCopyOnSelection` (`Typography.kt`). In `TerminalView`, `LaunchedEffect(selection)` copies when the setting is on and the terminal has the focus.
- **Not built:** the X primary selection on a Linux desktop, which Compose has no API for.
- **Live check pending.** Running it needs `myCopyOnSelection` set in the scratch config's `terminal.xml`, never in the user's.

## Addendum (2026-12-21, 17:44 IST): row 9, mouse reports built

IntelliJ's path, copied:

| IntelliJ | Ideate |
|---|---|
| `JediTerminalSession` display keeps `terminalMouseModeSet` / `setMouseFormat` | `TerminalTab` display stores `mouseMode` / `mouseFormat` |
| `JediTerminalSession.processMouseEvent` → `TerminalMouseEventEncoder.encode(…, MouseEventProcessingSettings(enableMouseReporting(), alternateBuffer, simulateScroll = true))` | `TerminalTab.mouseReport(event, column, row, reporting)`, same encoder and settings |
| `TerminalMouseEventsHandlerImpl.onMouseEvent`: encoded bytes → send, clear the selection on press and wheel, consume; null → editor handles it | `TerminalView` pointer handler on `PointerEventPass.Initial`: same; null leaves selection, tap and scroll handlers as they were |
| `AwtMouseEvent`: left 0, middle 1, others -1; modifiers shift 4, meta 8, ctrl 16; wheel 5 down / 4 up | `terminalMouseEvent(...)` in `TerminalView.kt`, same numbers |
| `TerminalOptionsProvider.mouseReporting` (`myReportMouse`, default true) | `JetBrainsWorkspace.terminalMouseReporting`, read like copy on select |

Examples (button motion mode, SGR format, cell column 2 row 3, 0-based): left press `ESC[<0;3;4M`, release `ESC[<0;3;4m`, drag `ESC[<32;3;4M`, wheel down `ESC[<65;3;4M`; right button and Shift give nothing, so the context menu and Shift-select still work.

Left open: a click on a link while a program asks for reports is sent as a report; IntelliJ lets the link handler consume it first. The wheel's units are the Compose delta rounded (AWT gives `getUnitsToScroll`); only the alternate-screen arrow keys use them.

## Addendum (2026-12-21, 17:52 IST): row 10, wide characters

What each side does with a wide (CJK) character such as `日`:

| Step | IntelliJ / JetBrains Client | Ideate before | Ideate now |
|---|---|---|---|
| Live output into the buffer | `JediTerminal.newCharBuf` puts a filler (`CharUtils.DWC`, U+E000) after it: `日\uE000` | same (same JediTerm) | same |
| Drawing | `TerminalPanel.drawChars` draws one grapheme at a time, centred on its cells | one text layout per run, so text after `日` drifts (glyph about 1 em, two cells about 1.2 em) | `TerminalScreenReader.convert` gives each wide character its own run (`cells = 2`), drawn centred on its two cells |
| Restoring the backend's saved lines | backend `TerminalWidgetConverterKt.normalize` strips the filler; client `TerminalWidgetControlKt.fromModel` doesn't add it back, so the line shifts one cell left per wide character | same | same (shortcut comment on `terminalLines`; better than JBC only if head asks) |

Example: `日本ab` reads as runs `日` at column 0, `本` at 2, `ab` at 4 (`TerminalScreenTest.eachWideCharacterIsARunOnTwoCells`). Link colours and the block cursor's character, which skip runs where text length and cells differ, now work next to CJK text.

## Addendum (2026-12-21, 17:59 IST): rows 11 to 13

| Row | IntelliJ | Ideate | Result |
|---|---|---|---|
| 11 Font | `options/terminal-font.xml`, `TerminalFontOptions`: `FONT_FAMILY`, `FONT_SIZE_2D`, `LINE_SPACING` (default 1.0), `COLUMN_SPACING` (default 1.0); with no file, the console font (`noStateLoaded`) | `JetBrainsWorkspace.terminalFont` already reads size and both spacings (row 169: cadffdf6, e4ee9579); `terminalLine(13f, 1f, 2f)` = 36 × 28 px, so 18 dp line and 14 dp baseline, matching the live table | done; font family is never read for the editor or the terminal: #497 |
| 12 Title cut | `TerminalTitle.shortenApplicationTitle` = `StringUtil.trimMiddle(title, 30)`: suffix `30 >> 1` = 15, prefix 30 − 15 − 1 = 14 | already 14 + … + 15 (`TerminalTitleTest`: `user@host:~/a/…/project/folder`) | comment fixed, 8dffad98 |
| 13 Blink | Reworked `TerminalCursorPainter.paintBlinkingCursor` waits `editor.settings.caretBlinkPeriod` | fixed 500 ms | now the editor's "Caret blinking (ms)" (`caretBlinking.periodMillis`, read from `editor.xml`); `TerminalBlinkTest` at 1000 ms |

Left open from row 13: with no cursor shape from the program, IntelliJ's default is `TerminalOptionsProvider.cursorShape` (block, underline or bar), blinking only when the editor's caret blinks (`TerminalCursorPainter.getDefaultCursorShape`). Ideate always starts with a blinking block (`TerminalTab.cursorShape`).

## Addendum (2026-12-21, 18:40 IST): row 14, beep

| Step | IntelliJ (Reworked) | Ideate |
|---|---|---|
| Program prints BEL | JediTerm display `beep()` → `TerminalBeepEvent` | `TerminalTab` display `beep()` adds 1 to `TerminalTabState.bells` (not saved) |
| Sound | `TerminalSessionController`: `if (settings.audibleBell()) Toolkit.getDefaultToolkit().beep()` | `TerminalView` calls `LocalBeep` for each new bell when `terminalOptions.audibleBell`; desktop provides the same AWT beep, Android nothing (shortcut) |
| Setting | `TerminalOptionsProvider.audibleBell` = `mySoundBell`, default true, in `options/terminal.xml` | `JetBrainsWorkspace.terminalOptions` |

Copy on select, mouse reporting and the bell now come from one read, `TerminalOptions(copyOnSelection = false, mouseReporting = true, audibleBell = true)` by default, in place of one function per option. Example: `<option name="mySoundBell" value="false" />` gives `audibleBell = false`.

## Addendum (2026-12-21, 18:56 IST): IJent traced

Item 1 above (the IJent client) is traced in [`ijent.md`](ijent.md): the deploy RPC, the RD port forward, the gRPC process API, the answers for Termux, Mac and APK size, and a plan of about 8× row 5a. The starting-folder option below is dropped by the user's decision.

## Addendum (2026-12-22, 06:44 IST): a link click while the program asks for mouse reports

IntelliJ registers two editor mouse listeners, and the order matters. `TerminalViewImpl.createOutputModelEditor` creates the link handler first (`createEditorTextDecorationApplier { consumeOnlyOnCtrlClick = true }`, with the comment "To make mouse events first handled by hyperlinks logic and only then reported to the process"). Then `setupMouseEventsHandling` adds `TerminalMouseEventsHandlerImpl`, which returns early when the event is already consumed.

What the link handler (`EditorTextDecorationApplierImpl.MyMouseListener`) does with `consumeOnlyOnCtrlClick = true`:

| Click on a link | Link followed | Sent to the program |
|---|---|---|
| Cmd-click (Ctrl elsewhere), visible or invisible | yes | no: press, drag and release are consumed (`consumeIfCtrlClickGuaranteesFollow`) |
| Plain click, visible link | yes (on release near the press) | yes: `followLink` does not consume it |
| Plain click, invisible link | no, the "Open ⌘Click" hint shows | yes |
| Move with no button, Cmd held | no | yes (all-motion mode only) |

Ideate before this change: the report handler ran first at `PointerEventPass.Initial` and consumed the event, so the tap handler never saw a reported click, and no link was followed.

Ideate now (`TerminalView` report handler):
- With Cmd/Ctrl held over a link, press, drag and release are skipped by the report handler, so the tap handler follows the link.
- A reported release near its press (within touch slop, as `EditorImpl.dragSensitivity`) follows a visible link under it.
- The invisible-link hint is still the open row "Links 5b".

Tests: `TerminalLinkReportingTest` (three cases from the table). Live check, mouse reporting on through `printf '\e[?1000h'` in zsh: a Cmd-click on `…/Main.java:5` opened Main.java at 5:1 and nothing appeared at the prompt; a plain click followed the link and typed the press/release report (`D!#D!`) at the prompt.

## Addendum (2026-12-22, 06:58 IST): OSC 8 `file:` targets and split URLs

JetBrains Client reads an OSC 8 target with `UrlFilter` (`Osc8HyperlinksRenderer`, FrontendOsc8HyperlinksProcessing.kt) and joins one URL printed over two lines with `Osc8HyperlinkUtil.mergeSplitUrls`. Ideate now does both, in `TerminalHyperlinks.kt`.

| Target printed by the program | JetBrains Client | Ideate |
|---|---|---|
| `file:///home/demo/Main.java:5:3` | `FileUrlHyperlinkInfo`, opens Main.java at line 5, column 3 | `terminalFileUrl` gives path `/home/demo/Main.java`, line 4, column 2 (0-based); `ClientSession.open` opens it at 5:3 |
| `file:///p/my%20file.kt`, `file:/p/A.kt` | paths `/p/my file.kt` and `/p/A.kt` (URLDecoder, `file:` prefix rules) | the same |
| `file://host/p/A.kt` | not a file link | not a file link |
| `file:///home/demo/index.html` | not a file link (`.html` is left to the browser) | opens in the editor, D22 |
| `file:///home/demo/Gone.java` (missing) | "Cannot Open File" / "Cannot find file file:///home/demo/Gone.java" (`Messages.showErrorDialog`) | the same dialog (`CannotFindFileDialog`) plus the log line "Backend has no file …", D22 |
| `https://example.com/a/very/long/pa` + `th` on the next line, same URI | one link (`mergeSplitUrls`) | one link |
| two parts with the same URI whose texts don't join into the URI | two links | two links |

Why D22: the shell runs on the backend's machine (IJent), so a `file:` path names a file there. Ideate opens it through the backend, not the desktop's browser.

Live check (app13, backend on port 6010): `osc8.sh` printed "Main" → `file://…/src/Main.java:2:10` and "Gone" → `file://…/src/Gone.java`. Cmd-click on Main moved the caret to 2:10 in the open Main.java. Cmd-click on Gone showed "Cannot Open File / Cannot find file file:///…/src/Gone.java", and the status bar showed "Backend has no file …". OK closed the dialog.

Tests: `TerminalScreenTest` (`anOsc8FileTargetIsALinkToTheFileAtItsLineAndColumn`, `fileUrlsAreReadAsUrlFilterReadsThem`, `aUrlSplitOverTwoLinesIsOneLink`, `partsThatDontFormTheUrlStaySeparate`) and `TerminalFileLinkTest` (`aMissingFileIsCannotFindFile`, `aFoundFileOpensInATab`). The file-link, split-URL and missing-file tests failed before the change.

## Addendum (2026-12-22, 07:20 IST): the "Open ⌘Click" hint and the URI tooltip

JetBrains Client shows two popups for terminal links:

- **The hint.** A plain click on a link that only Cmd-click opens (`invisible`: OSC 8 links and backend filter links in the new terminal) shows "Open ⌘Click" (`InvisibleHyperlinkHintManager`, platform-impl/…/execution/impl/InvisibleHyperlinkHintManager.kt). On touch, where there is no Cmd, its "Open" link is the only way to open the target.
- **The URI tooltip.** Hovering an OSC 8 link shows its target as the editor's tooltip (`installOsc8HyperlinksProcessing` sets the content component's tooltip text; `IdeTooltipManager` shows it).

Ideate does both in `TerminalView.kt` (`linkHint`, `uriTooltipAt`, `InvisibleLinkHint`). The popup box reuses `TooltipPanel`; placement reuses `PopupPlacement(above = true)`.

Head agreed (2026-12-22) to build from the sources, since the scratch JetBrains Client's window could not be made active and the inspector can't hover a text offset, so neither popup could be shown there. Each value below says where it comes from:

| Value | JetBrains Client | Ideate | Source |
|---|---|---|---|
| Hint background, border | `#33353B` | `Islands.tooltipBackground` (`TooltipPanel`) | measured live (`ToolTip.background`, `ToolTip.borderColor`, ui_color) |
| Hint text colour | `#9FA2A8` | `Islands.tooltipShortcut` | measured live (`ToolTip.shortcutForeground`); set by `createHintLabel`, InvisibleHyperlinkHintManager.kt:195–206 |
| "Open" colour | `#71A1FE`, underlined | `Islands.link`, underlined | measured live (`Link.activeForeground`); `IdeTooltipManager.getLinkForeground`, IdeTooltipManager.kt:735; Swing's default.css underlines `a` |
| Hint font | bold label font | bold | from source: `HintUtil.getInformationHint`, HintUtil.java:119–126 |
| Hint text | `Open` + nbsp + `⌘Click` (`Ctrl+Click` off the Mac) | the same, `IdeateBundle` keys `editor.invisible.link.popup.open`, `mouse.click.shortcut.text` | from source: InvisibleHyperlinkHintManager.kt:195–206 |
| Hint delay | 180 ms after the press, at most the double-click interval | `LINK_HINT_DELAY_MS` = 180, capped at `doubleTapTimeoutMillis` | from source: registry `editor.invisible.hyperlink.popup.delay.ms` |
| Hint shown only when | one click, no text selection before the press | the same (`hadSelection`) | from source: InvisibleHyperlinkHintManager `mousePressed` |
| Hint position | `HintManager.ABOVE` the clicked character; under its line when there is no room above | `PopupPlacement(at, lineHeight, above = true)` | from source: HintManagerImpl.java:486–560 |
| Hint closes on | a key that types or runs an action, a press in the editor, scrolling, another hovered link | the same, except: it closes when another link is hovered, not when the pointer leaves the link-and-hint area (`shortcut:` comment) | from source: `HIDE_BY_ANY_KEY \| HIDE_BY_SCROLLING`, InvisibleHyperlinkHintManager.kt:232; `isInsideHintOrBetweenHintAndLink` |
| Hint padding | the tooltip's | `TooltipPanel`'s 12/8/12/9 dp | from source (not measured) |
| Tooltip delay | 1200 ms | `URI_TOOLTIP_DELAY_MS` = 1200 | from source: registry.properties:347 `ide.tooltip.initialDelay` |
| Tooltip position | above the pointer (`IdeTooltip` preferred position) | 4 dp above the pointer; 20 dp below it with no room above | from source: IdeTooltipManager.kt:494, IdeTooltip.java:76. The 4 dp gap is a `shortcut:` value |
| Tooltip text | the URI | the URI, in `TooltipPanel` | from source |

Open row: measure the source-only values (position, offsets, padding, delays) live in JetBrains Client once a way exists to make its window active or hover a text offset.

Live check (app14, backend on port 6010): `osc8-links.sh` printed "Main", "Gone" and "Docs" (→ `https://example.com/docs/a/long/path`). A plain click on Main opened a 106×34 dp popup just above the row reading "Open ⌘Click" (bold, "Open" blue and underlined, "⌘Click" grey). Clicking "Open" closed it and opened Main.java. Resting on Docs opened a 261×34 dp popup with the URI, its bottom 4 dp above the pointer.

Tests: `TerminalLinkHintTest` (`aPlainClickOnAnInvisibleLinkShowsTheOpenHint`, `aTypedKeyClosesTheOpenHint`, `hoveringAnOsc8LinkShowsItsUri`, `theHintOpensAnOsc8FileTarget`). All four failed before the change. `TerminalLinkReportingTest` still passes: a plain click on an invisible link sends nothing to the link.

## Addendum (2026-12-22, 07:27 IST): colour-only highlightings from the backend's filters

A console filter result with colours and no link reaches JetBrains Client as a `TerminalHighlightingInfoDto` in the same `HyperlinksUpdated` list as the links (`Filter.ResultItem.toFilterResultDtos`, HyperlinkFilterResults.kt:23–58). `toEditorDecoration` (FrontendTerminalHyperlinksProcessing.kt:442) makes it an editor highlighting; an OSC 8 link over it doesn't drop it (`isOverlappedBy` is for links only).

| Step | JetBrains Client | Ideate |
|---|---|---|
| What crosses the wire | `style.attributesKey` only; `TextAttributes` are `@Transient`. The key is recovered from the attributes by `tryRecoverConsoleTextAttributesKey` (ConsoleTextAttributesSerializationHack.kt), so only these keys arrive: HYPERLINK, FOLLOWED_HYPERLINK, LOG_DEBUG/VERBOSE/INFO/WARNING/ERROR_OUTPUT, LOG_EXPIRED_ENTRY, NORMAL/ERROR/USER_INPUT/SYSTEM_OUTPUT | `parseHighlighting` reads the key chain into `TerminalHyperlinksDocument.highlightings` |
| No key | `style == null`, no highlighting | dropped |
| Stale results, covered range | as links (`removeHyperlinks` over the covered range) | the same code as links (`hyperlinksUpdated`) |
| Drawing order | layer `CONSOLE_FILTER` 5800 under `HYPERLINK` 5900 (`Filter.ResultItem.getHighlighterLayer` defaults) | highlightings drawn under links: background, foreground (`terminalStyledParts`), effect |
| `layer` value | read | not read (`shortcut:` comment); every platform filter keeps the defaults |
| Inlays | `TerminalInlayInfoDto`, provider `@Transient` | left out: nothing usable crosses the wire |

Live check (app15): no filter in the scratch backend sends a colour-only result (in the platform sources only DevKit's `IntelliJPlatformGradleFilter` and the console's `InputFilter` do, and neither runs in a terminal). The check covered the changed drawing path: ANSI colours, plain text and the shell's path link drew as before.

Tests: `TerminalHyperlinksTest.colourOnlyHighlightingsAreKeptBesideTheLinks` and `aLinkIsDrawnOverAHighlighting`. Both failed before the change.

## Addendum (2026-12-22, 07:34 IST): links in the alternate screen

JetBrains Client gives each buffer its own editor, output model and links session: `TerminalViewImpl` makes `alternateBufferOutputModel` (`maxOutputLength = 0`, so no history) at start, and `getOrCreateAlternateBufferEditor` runs `installBufferEditorFeatures` → `installHyperlinksProcessing` → `createNewSession` on the first switch to the alternate buffer. That session stays open until the tab closes.

| Step | JetBrains Client | Ideate |
|---|---|---|
| Alternate links session | made on the first switch, kept until the tab closes | `TerminalTab.alternateLinks()` makes a second `BufferLinks` (document + channels + session) on the first alternate snapshot; both close with the tab |
| Alternate document offsets | its own model, from 0 | `TerminalScreenReader.read` gives `discardedLines/Chars = 0` on the alternate screen; the `screen.alternate` early returns in `TerminalHyperlinksDocument.update`, `terminalLinkSpans` and `terminalLogicalLineAt` are gone |
| Clicks, hovers, context menu | go to the shown editor's session | go to `shownLinks`, the buffer of the last published snapshot (the one whose link ids the view has) |
| Folder | `WorkingDirectoryChanged` first, per session | per `BufferLinks.sentDirectory` |

Live check (app16): `printf 'alt https://example.com/alt\n' | less` drew the link inside less; after `q` the main screen's `https://example.com/main` link was drawn again.

Correction to the 07:27 addendum: the underlined path seen at the prompt there was zsh's own syntax highlighting, not a backend link. The stock backend links URLs in output; it didn't link the plain `/etc/hosts` line. The item-4 drawing check still holds for the colours and plain text.

Tests: `TerminalHyperlinksTest.theAlternateScreenIsADocumentToo` and `IjentTerminalTest.theAlternateScreenGetsALinksSessionOfItsOwn`. Both failed before the change.

## Addendum (2026-12-22, 07:36 IST): Tabs, rename a tab (`Terminal.RenameSession`), research and plan

**How JetBrains Client does it (sources, 263.7307.200).**

| Step | Where | What |
|---|---|---|
| Ways in | `intellij.terminal.frontend.xml` (`ToolWindowTabContextMenu`, first); `TerminalToolWindowTabsManagerImpl` line 375 `setTabDoubleClickActions(listOf(TerminalRenameTabAction()))`; `ContentTabLabel` line 71 | "Rename Session" first in a tab's right-click menu, and a left double-click on a tab label. No default shortcut. |
| Action | `TerminalRenameTabAction` extends `ToolWindowTabRenameActionBase` | The tab label clicked (`CONTEXT_COMPONENT`) or else the selected one (`SELECTED_CONTENT_TAB_LABEL`). |
| Initial text | `getTerminalContentDisplayNameToEdit` → `TerminalView.getFullTitleText()` | The tab's full title, e.g. `Remote (2)`. |
| Apply | `applyTerminalContentDisplayName` | `title.change { userDefinedTitle = newName }`; the stored tab keeps it (`TerminalSessionPersistedTab.name` from `userDefinedTitle`). |
| Popup | `RenamePopup.show` (platform-impl/.../ide/actions/RenamePopup.kt) | `createDialogBalloonBuilder`, callout on, no close button, no animation, hides on a key or click outside, takes focus, `Balloon.Position.above` with the pointer at the label's top centre. Content: `JBLabel(labelText)` in the bold label font, a 2 px gap, `JTextField(initialValue)` with all text selected. |
| Keys | same | Enter with text: apply and close. Enter with an empty field: the field gets the error outline (`JComponent.outline = error`), which goes away on the next edit. Escape or a click outside: close, no change. On close the focus goes back to the tab's terminal. |
| Label text | TerminalBundle `action.RenameSession.newSessionName.label` | `Session name:` |
| Balloon look | `PopupFactoryImpl.fillDialogBalloonBuilder`, `BalloonImpl`, `BalloonPopupBuilderImpl` | fill `Panel.background`; border `JBColor.DARK_GRAY` at alpha 75; `DIALOG_ARC` 6; top/bottom pointer 24 wide, 16 long; content insets 2; shadow on. |

**Ideate plan.**

1. Session side: `TerminalSessions.renameTab(id, name)` sets the tab's `userDefinedTitle` (a `TerminalTab.rename` that re-runs `updateClientTitle`) and the requested tab's `userDefinedTitle`, then `requestSave()`. This is for IJent tabs only. A classic (rd) tab's title comes from the backend's `title` property; the item stays disabled for those tabs (`shortcut:`).
2. UI: the dialog-balloon outline and constants move out of `BreakpointEditorBalloon.kt` into a shared `DialogBalloon.kt` with a `Below` / `Above` pointer, so both balloons use one shape. A `TerminalRenamePopup` (KDoc: `RenamePopup`) shows it above the tab label. Its label and field come from the house components (`fonts.label()` bold, `TextField`), with the error outline on an empty Enter.
3. Ways in: the tab menu's disabled "Rename Session" becomes live, and a double-click on a tab label opens it too.
4. Sizes: the panel's insets, the field's height and width, and the balloon's offset from the label are **to be measured** in a scratch JetBrains Client with the inspector before the UI is built. Until then the session side and the tests go first.

**Tests first.** `IjentTerminalTest`: a rename shows on the tab at once and stays over the program's title while a command runs; the stored tab gets the name. A Compose test: Enter on an empty field keeps the popup open with the error outline; Enter with text calls the rename and closes it; Escape closes without a rename.

## Addendum (2026-12-22, 07:39 IST): rename balloon, measured

I measured this in a scratch JetBrains Client 263.7307.200 with the inspector. I opened the balloon with a double-click on the "Remote" tab label. Values are in px at scale 1.

| Part | Value | Source |
|---|---|---|
| `BalloonImpl$MyComponent` | 155 × 127; empty border 24 on each side (the shadow) | measured |
| Content panel | 107 × 79; insets top 5, left 8, bottom 21, right 8 (21 = the 16 pointer + 5) | measured |
| Label | `JBLabel` "Session name:", Inter 13 bold, 91 × 17 | measured |
| Gap | `Box.Filler` 2 | measured |
| Field | `JTextField` 91 × 34 (as wide as the label; its preferred width is 69), `DarculaTextBorderNew` insets 3, text selected | measured |
| Fill | `Panel.background` #191A1C (Islands Dark) | measured (ui_color) |
| Focus ring | `Component.focusColor` #3871E1 | measured (ui_color), seen in the shot |
| Error ring | `Component.errorFocusColor` #C54E58 | measured (ui_color); the error state is from `RenamePopup`, not tried live, because I can't send keys |
| Pointer | at the bottom, its tip at the tab label's top centre (`Point(width/2, 0)`, `Position.above`) | source, and the shot |

This is the same padding as `BreakpointEditorBalloon` (8, 21, 8, 5) with the pointer at the bottom. So the shared shape needs an `above` flag. The body is as wide as the larger of the label and the field's preferred width.

## Addendum (2026-12-22, 07:49 IST): rename a tab, built and checked live

**Built.**
- `TerminalSessions.renameTab` / `canRename`: IJent tabs and tabs still waiting to start.
- `TerminalTab.rename`.
- `ClientSession.renameTerminal` / `canRenameTerminal`.
- `TerminalRenameBalloon` (`RenamePopup`), placed by `AboveAnchorCentre` over the tab.
- The dialog-balloon outline moved from `BreakpointEditorBalloon.kt` into `DialogBalloon.kt`, with the pointer at the top or the bottom.
- `HeaderTab(onDoubleClick)`.
- The tab menu's Rename Session is live for tabs that can be renamed.

Classic (rd) tabs keep the item greyed out (`shortcut:` in `renameTab`).

**Live (Ideate app18/app19, backend on 6010).**
- Rename Session in the tab menu opened a 108 × 78 balloon (JetBrains Client: 107 × 79), centred over the tab, with "Remote" selected.
- Typing "Build" and pressing Enter renamed the tab.
- Enter on an empty field kept the balloon open with the red outline.
- Escape closed it with no change.
- After an app restart the tab came back as "Build": the user-defined name was stored.
- A double-click on the tab opens the balloon.

The first live try found a bug that the tests then reproduced (`HeaderTabDoubleClickTest`). The first press already counted as a double-click, because `time - Long.MIN_VALUE` overflows. So the balloon opened on the first press and the second press closed it.

**Not done here.** There is no balloon shadow (`setShadow(true)`); `BreakpointEditorBalloon` has none either.

## Addendum (2026-12-22, 07:59 IST): rename balloon, 108 × 78 → 107 × 79

The first build was 1 dp off JetBrains Client in each direction. Both causes were in the label.

**Width: 92 against 91.**
- Compose rounds each glyph to a whole device pixel before adding them up. Bold "Session name:" in Inter 13 comes out 92 dp at density 1, and 183 px (91.5 dp) at density 2.
- Swing's `FontMetrics.stringWidth` rounds the exact advance once. Measured with AWT on the same JBR file, it is 91.41, so 91 at scale 1 and 2, with fractional metrics on or off.
- The new `TextMeasurer.stringWidth` (Typography.kt) measures at density 64 and rounds once, which gives 91.42 → 91. The desktop `StringWidthTest` checks it with the real Inter files at densities 1, 2 and 2.625.
- The label is drawn with `softWrap = false` and `TextOverflow.Visible`. Compose still lays it out 91.5 wide inside the 91 column; with wrapping on, the label showed only "Session".

**Height: 16 against 17.** The label now uses `uiWrappedText(weight = Bold)`, which is Swing's line box (17, as `JBLabel` measured). Before, it used `label()`, which is Compose's 16. `TerminalRenameBalloonTest.theBalloonIsJetBrainsClientsHeight` checks 79 at normal density; with the old style it gets 77 under the test fonts.

**Bold.** The JBR has no Inter Bold file, only Regular and SemiBold. Compose's widths for weight 700 and 600 are the same (92 / 183 px), so the weight was not the cause.

**Live (app20).** The balloon is 107 × 79 with "Session name:" on one line.

**Open.** `fillDialogBalloonBuilder` sets `setShadow(true)`. Neither this balloon nor the breakpoint balloon draws the shadow yet; this is one open row in #492 for both.

## Addendum (2026-12-22, 08:06 IST): Show List of Tabs (`ShowContent`), built and checked live

**JetBrains Client (sources).**
- `ShowContentAction` is in the tab menu after Select Previous Tab (`ToolWindowContentUi.initContentActionGroup`). Its shortcut is `ShowContent`: ⌃⇧↓ on the Mac keymap, Alt+↓ in the default one.
- `update` calls `setEnabledAndVisible(contentCount > 1)`, so with one tab the item is not in the menu at all.
- `toggleContentPopup` builds a `SelectContentStep` list popup with speed search. Each row is the content's icon and display name; terminal tabs have no icon. `setDefaultOptionIndex` picks the selected tab at the start.
- `TabContentLayout.showContentPopup` shows the popup with `showUnderneathOf` on the selected tab's label. Choosing a row selects that tab (`setSelectedContentCB`).

**Built.**
- `TerminalTabList` reuses the client list popup used by the welcome screen's Theme ▾: `PopupList`, `ClientListPopupView`, and `AppPopup(DropDownPosition(beside = false))` in the selected tab's box.
- `TerminalTabsState.listOpen` holds whether the list is open. The tab menu's item sets it; the item is left out with one tab.
- `ShowContent` is now one of the terminal's own actions (`TerminalActions.showTabList`). With one tab it returns false, so the key goes on.

**Tests.**
- `TerminalTabListTest`: a click selects that tab, rows with the same title stay apart, and the list starts on the selected tab.
- `TerminalTabMenuTest`: the item opens the list, and is not in the menu with one tab.

**Live (app21, three restored tabs).**
- The menu item, with ⌃⇧↓ shown, opened the list under the selected tab. Its left edge is at the tab's left (245 against 245.5), and Build is highlighted.
- Down + Enter selected Remote (2).
- In the terminal, ⌃⇧↓ opened the list on Remote (2). Typing "3" filtered it to Remote (3), and Enter selected it.

**Not compared.** The popup's size (101 × 88 for three rows) was not measured against JetBrains Client. It is the shared list popup, not new code.

## Addendum (2026-12-22, 08:17 IST): a list popup's least width is JBList's empty text

**Measured.** JetBrains Client's Show List of Tabs, with the three tabs "Remote", "Remote (2)" and "Remote (3)", was 108 × 88, measured with intellij-inspector in the scratch client.
- The height matches Ideate: 3 rows × 24 + 8 + 8 (plans/theme-numbers.md, row 51 (c)).
- The widest row was 101 (`SelectablePanel` 16 + text 77 + 8), and the list's BasicListUI minimum and maximum width were 101. Ideate's popup was 101 too.

**Why 108.** `JBList.getPreferredSize` takes the wider of the rows and its empty text, "Nothing to show" (`StatusText`, UIBundle `message.nothingToShow`), even when the list has rows.
- That text is a `SimpleColoredComponent`, so its width is ceil(advance + ipad 2 + 2 + border 1 + 1).
- Swing's TextLayout advance is 101.157, so the width is ceil(107.157) = 108.
- So every JetBrains Client list popup in Inter 13 is at least 108 wide.

**Built.** The shared `PopupListView` now has a least width, `listPopupMinimumWidth` (BackendPopupView.kt), minus the two 8 dp list insets its callers add. It applies to Ideate's own list popups and to backend list popups.

**Left: 107, not 108.** Skia measures "Nothing to show" at exactly 101.0 at every density from 1 to 64. Swing's TextLayout gives 101.157 on the same Inter-Regular.otf; kerning is not the cause.
- So Ideate gets 107, which is live in app22 (107 × 88).
- Head decided to keep this, with no D entry, because it is a measuring gap to close under issue 501.
- Tests: TerminalTabListTest.aShortListIsAsWideAsItsEmptyText (40 dp before the fix), and StringWidthTest.aListPopupIsAtLeastItsEmptyTextWide (107 at densities 1 and 2).

## Addendum (2026-12-22, 08:22 IST): New Predefined Session ▾, the shells list through IJent

This replaces the three options in the 2026-12-21 17:34 addendum. Ideate has IJent now, so it finds the shells the way JetBrains Client does, and no D entry is needed.

**What JetBrains Client does** (`TerminalNewPredefinedSessionAction`, frontend):
- On a click, `detectShells` asks `TerminalShellsDetectionService`. On a client, `RemoteProjectShellsDetector` sends a POSIX backend to `TerminalShellsDetectionUtil.detectUnixShells`.
- `detectUnixShells` builds 16 paths, folder first: `/bin`, `/usr/bin`, `/usr/local/bin`, `/opt/homebrew/bin`, each with `bash`, `zsh`, `fish` and `pwsh`. It checks them in parallel ("checking sequentially can be slow for remote environments") with `stat(path).resolveAndFollow()`, and keeps those whose type is a regular file. So a link to a file counts.
- `createShellInfo` adds the options `convertShellPathToCommand` would add. For example, `/bin/zsh` gets `--login -i`.
- `createOpenShellActions` groups the shells by name, in the order they were found. A name found once is one row with just the name. A name found more than once gets one row per path, as `name (path)`.
- The popup is `createActionGroupPopup`: the shell rows, then a separator if there are any, then `Terminal.Settings` ("Settings", with the settings icon). No `OpenPredefinedTerminalActionProvider` is registered in IntelliJ Community, so there are no other rows.
- A chosen row calls `createTerminalTab(shellCommand = [path] + options, tabName = the row's text)`. The name is the tab's default title, not a user-defined one.
- The button is `AllIcons.Toolbar.Expand` (new UI: `expui/general/chevronDownLarge.svg`). Its text is "New Predefined Session". It sits right after New Tab in the same toolbar.

**Example:** a Mac with Homebrew bash and fish:

| Found | Row text | Command |
|---|---|---|
| `/bin/bash` | `bash (/bin/bash)` | `/bin/bash --login -i` |
| `/opt/homebrew/bin/bash` | `bash (/opt/homebrew/bin/bash)` | `/opt/homebrew/bin/bash --login -i` |
| `/bin/zsh` | `zsh` | `/bin/zsh --login -i` |
| `/opt/homebrew/bin/fish` | `fish` | `/opt/homebrew/bin/fish --login -i` |
| — | separator, then ⚙ `Settings` | opens Settings › Tools › Terminal |

**Layout** (from the live JetBrains Client table at the top of this doc):

| What | JetBrains Client | Ideate |
|---|---|---|
| Toolbar | 52×24: New Tab and ▾, each 26 wide | + and ▾ are Ideate's 24 dp `IconButton`, with their centres 26 dp apart |
| Popup, 3 shells | 248×121 = 8 + 4 rows × 24 + a 9-high separator + 8 | the client list popup (`ClientListPopupView`): rows 24, the separator is `GroupHeaderSeparator` with no caption (4 + 1 + 4), insets 8 |
| Icon column | kept for every row, because Settings has an icon | `PopupListView`'s `iconSlot` does the same |

**Build:**
- `session/terminal/TerminalShellsDetection.kt`:
  - `DetectedShellInfo(name, path, options)`.
  - `TerminalShellsDetectionUtil.detectUnixShells(machine)` uses `IjentMachine.isRegularFile` (a `RESOLVE_AND_FOLLOW` stat), with one `async(Dispatchers.IO)` per path.
  - `createOpenShellActions(shells)` returns `OpenShellAction(presentableName, shellCommand)`.
- `TerminalSessions.detectShells()` waits for the IJent machine. With no IJent the list is empty, as `RemoteProjectShellsDetector` has no environment then.
- `TerminalSessions.open(lifetime, shellCommand, tabName)` uses the same pending-tab path as New Tab. The tab is named `tabName` and stores the command, so the command is what starts and what is saved.
- `TerminalHeaderTabs` gets the ▾ `IconButton` after +. On a click it detects the shells, then shows `AppPopup(DropDownPosition(beside = false))` with the rows and Settings.

**Tests:**
- `TerminalShellsDetectionTest`: the order the shells are found in, the options, a folder at a candidate path is skipped, and the row names (`name` vs `name (path)`).
- `TerminalTabsRestoreTest`: a predefined tab is named after its row and stores its command.

**Live (app23, Mac backend):**
- ▾ listed `bash (/bin/bash)`, `bash (/opt/homebrew/bin/bash)`, `zsh`, a separator, then ⚙ Settings. That is the Mac's three shells, in JetBrains Client's order.
- The popup window was 250×121. JetBrains Client's is 248×121, so the height matches. The 2 is the widest row's text, which is the Skia vs Swing measuring gap of issue 501.
- Enter on the first row opened a tab named `bash (/bin/bash)` running bash as a login shell. DOWN, DOWN, ENTER opened `zsh`, which ran the user's zsh startup.

## Addendum (2026-12-23, 07:32 IST): Open as Editor Tab and Return to Tool Window

**Which action.** `Terminal.MoveToEditor` is hidden in 263.7307.200: `MoveTerminalSessionToEditorAction.update` needs `toolwindow.open.tab.in.editor` off, and `registry.properties:1877` has it on. The menu shows the platform's action instead.

| Where | Item | Action | Shortcut (`$default.xml`) |
|---|---|---|---|
| Terminal tab's menu | Open as Editor Tab, icon `AllIcons.Actions.OpenNewTab` | `MoveToolWindowTabToEditorAction` | Alt+Shift+Enter |
| Editor tab's menu, first | Rename Session | `RenameTerminalEditorTabAction` | |
| Editor tab's menu | Return to Tool Window, icon `AllIcons.General.OpenInToolWindow`, then a separator | `MoveToolWindowTabFromEditorToToolWindowAction` | |

**What the client does** (`platform-impl/…/wm/impl/tabInEditor`):
- `ToolWindowEditorTabTransferController.moveContentToEditor` takes the content out of the tool window without disposing it, makes a `ToolWindowEditorTabFile` and opens it with focus. The shell keeps running. An empty tool window then hides.
- `moveContentToToolWindow` closes the editor tab, adds the content to the tool window, selects it and activates the window.
- The editor tab's title and icon follow the terminal (`TerminalToolWindowEditorTabSupport.getTabPresentationFlow`). The icon is the content's, or the Terminal window's.
- Closing the editor tab releases the content, which ends the shell. A disposed content closes its editor tab (`attachContentToFile`, `content.whenDisposed`).
- A new tab's name also skips names used by terminals in the editor (`createDefaultTabName`), e.g. "Remote" in the editor makes the next one "Remote (2)".
- The file can't be split (`FORBID_TAB_SPLIT`) and is never closed by the tab limit.

**Build, 10a (proposed; the layout is measured in JetBrains Client first):**
- `TerminalTabState.inEditor`, set by `TerminalSessions.moveToEditor(id)` and `moveToToolWindow(id)`. `TerminalSessions.replace` must keep it: a tab's snapshot is built without it, so the next output would put the tab back in the window.
- The Terminal window, its header and `toolWindowShown` count only tabs that are not in the editor.
- The editor tab is an `EditorFile` with a `tool-window-editor-tab://` path and the terminal's title, in `tabOrder` after the selected tab. It has no composite, so `saveEditors` leaves it out.
- `EditorIsland` draws the `TerminalView` for such a path. The view's setup moves out of `TerminalToolWindow` so both places share it.

**Tests:** output after a move keeps the tab in the editor; moving the only tab hides the window; Return to Tool Window selects the tab; closing the editor tab ends the shell; the shell's exit closes the editor tab; the next new tab is "Remote (2)".

**Later, 10b:** the editor tab comes back in the editor after a restart (`TerminalToolWindowEditorTabPersistenceProvider`). Until then a moved tab stays in `TerminalTabsStorage` and comes back in the Terminal window.

## Addendum (2026-12-23, 07:48 IST): 10a built, Open as Editor Tab and Return to Tool Window

**Measured in the live JetBrains Client 263.7307.200** (tabs Remote, Remote (2), Remote (3); sizes in dp), next to Ideate:

| What | JetBrains Client | Ideate |
|---|---|---|
| Open as Editor Tab on Remote | opens after the selected editor tab, selected, focused; the window stays and selects Remote (2) | same |
| Moving the window's last tab | the window hides | same |
| Return to Tool Window | the left neighbour editor is selected; the tab is the window's last, selected, focused | same |
| Editor tab | Terminal icon, title, close box | same |
| Rename Session | the balloon below the tab, centred | same |
| Status bar | only the title, e.g. `Remote`; no caret, encoding or indent widgets | same |
| Editor tab's menu | Rename Session, Return to Tool Window, then the file tab's items | same order; gaps below |

**Bug found on the way:** when the selected tab goes, `ContentManagerImpl.doRemoveContent` selects the tab selected before it (`mySelectionHistory`), else the left neighbour, else the first. Ideate selected the last tab, for a closed tab too. `TerminalTabsState.selected()` now follows that rule.

**Build:**
- `session/terminal/TerminalEditorTab.kt`: the path is `tool-window-editor-tab://Terminal/<terminal id>`, e.g. `tool-window-editor-tab://Terminal/IjentSession#1`. `SessionState.withTerminals` opens, renames and removes the editor tabs from the terminals' `inEditor`.
- `TerminalSessions.moveToEditor(id)` and `moveToToolWindow(id)`; `ClientSession.closeEditor` ends the terminal when the path is a terminal's.
- `TerminalTabContent` draws the terminal in the window and in the editor.
- `SessionState.shownBreadcrumbs` and `shownStatusWidgets` are what the status bar draws.

**Known limit:** the terminal's scroll position and selection are lost on a move, because the view is made again. JetBrains Client moves the same component.

**Not built, in JetBrains Client's editor tab menu:** Close All Read-Only, Bookmarks ▸, Open in Terminal. Greyed out in Ideate for every tab: Split and Move Right / Down, Pin Tab, Configure Editor Tabs….

**Tests:** `TerminalEditorTabTest`, `IjentTerminalTest.outputKeepsAMovedTabInTheEditor`, `TerminalTabSelectionTest`, `TerminalTabMenuTest`.

**Live (app24 and app25, Mac backend):** menu item and Alt+Shift+Enter, rename to `tests`, return, five tabs moved until the window hid, typing in the moved terminal, `exit` and Cmd+W each closing the editor tab, and the status bar for a file and for a terminal.

## Addendum (2026-12-23, 07:56 IST): 10b built, a terminal in the editor comes back after a restart

**JetBrains Client 263.7307.200, from its sources** (`ToolWindowEditorTabFileSystem.kt`, `ToolWindowEditorTabFileEditorProvider`, `TerminalToolWindowEditorTabPersistenceProvider`, `FileEntry.kt`):
- The tab is stored with the file tabs in `FileEditorManager`, not in `TerminalTabsStorage`.
- The entry's URL is `tool-window-editor-tab://` and five segments, each base64url without padding: project location hash, tool window id, persistence id, name, icon. Example: `5c1f0a7b`, `Terminal`, `IjentSession#mx-1`, `Remote`, no icon gives `NWMxZjBhN2I/VGVybWluYWw/SWplbnRTZXNzaW9uI214LTE/UmVtb3Rl/`.
- The provider is `ToolWindowEditorTabFileEditor`; its `<state>` holds one `TerminalSessionPersistedTab`, the record the window's tabs have.
- The tab shows its stored name at once. Its shell starts when the editor is first shown (`getOrRestoreSession`).

**Build:**
- `WorkspaceTab.terminal` (`WorkspaceTerminal`: title and record); `JetBrainsWorkspace.readTerminal` and `terminalFile`. `PersistentToolWindowEditorTabPath` reads and writes the path. The persistence id is the terminal's id, and a restored terminal keeps it.
- `TerminalSessions.editorTabs()` gives the records of the tabs in the editor; `TerminalTabsStorage` gets only the window's. `restoreInEditor` brings one back, not started; `select` starts it.
- `ClientSession.reopenEditors` restores the terminals between the file tabs, in the stored order. `saveEditors` writes nothing once the project has closed, because closing ends the terminals.

**Known limits:**
- A classic terminal (not through IJent) in the editor isn't stored, as in JetBrains Client.
- `JetBrainsWorkspace.save` drops editor tabs of other tool windows that JetBrains Client stored in the same file. It did so before this change.
- Not checked: JetBrains Client restoring an editor tab that Ideate wrote. That goes with item 13.

**Tests:** `JetBrainsWorkspaceTest.aTerminalsEditorTabRoundTrip`, `TerminalTabsRestoreTest.aTabInTheEditorIsNotStoredWithTheWindows`, `TerminalEditorTabTest` (`aStoredEditorTabComesBackInTheEditor`, `aMovedTabIsStoredWithTheEditorTabs`, `theStoredPathIsJetBrainsClients`). The first three fail when the line each one covers is broken.

**Live (app26 and app27, Mac backend):** Build and Remote (3) moved to the editor, Build's folder changed to `.idea`, app and backend restarted. The order was Main.java, Build, Remote (3), with Remote (3) selected and started and only `tests` in the window. Build started on its first click, in `.idea`. Closing Remote (3) removed it from the file.

## Addendum (2026-12-23, 08:06 IST): the question before closing a terminal with a running process

**JetBrains Client 263.7307.200, from its sources** (`TerminalTabCloseListenerImpl`, `TerminalToolWindowEditorTabSupport.filterTabsToClose`, `TerminateRemoteProcessDialog`, `terminalEelProcesses.kt`):
- A tab asks when its shell integration says a command runs. Without the integration it asks when the shell has child processes (`ps -e -o ppid,pid` on the backend's machine, 10 s limit; no answer counts as none).
- Tabs of the Terminal window ask one by one. Editor tabs closed together share one question.
- Title and text for one tab: `Process 'tests' Is Running`, `Do you want to terminate the process 'tests'?`. For several: `Processes Are Running`, `Do you want to terminate the processes: 'vim a', 'Build'?`. Buttons Terminate (default) and Cancel.
- Cancel keeps the running tabs. Editor tabs with nothing running still close.
- A tool window hides when its last tab goes, however it went.

**Build:** `TerminalCloseConfirmation.kt` (`TerminateQuestion`), `TerminalSessions.shouldConfirmClosing`, `LocalTerminalTtyConnector.hasRunningCommands`, `ClientSession.closeTerminals`, `closeEditors` and `answerTerminate`, `TerminateProcessDialog` over the existing `MessageDialog`.

**Bug fixed on the way:** `exit` in the last tab left an empty Terminal window, because only the close buttons hid it. `HideWithLastTab` now does it for every way a tab can go.

**Open:**
- "Don't ask again": JetBrains Client keeps it as `GeneralSettings.processCloseConfirmation` in `options/ide.general.xml`. Where Ideate keeps it is not decided, so the box is left out for now and the stored setting is not read.
- The dialog is not yet measured next to JetBrains Client.
- The question when the project or the app closes (`TerminalProcessesClosingNotifier`) is not built.
- A classic (rd) tab closes without the question (`shortcut:` in `shouldConfirmClosing`).

**Tests:** `TerminalCloseConfirmationTest`, `TerminateProcessDialogTest`, `IjentTerminalTest.closingAsksWhileACommandRuns` and `withoutTheIntegrationClosingAsksPs`.

**Live (app28, Mac backend, `sleep 300` running):** the window's tab asked; Escape kept it, Enter ended it and the window hid. An editor tab asked on Cmd+W and closed without a question at the prompt. `exit` in the last tab hid the window. Close All with Main.java and a running terminal closed nothing while asking; Cancel closed only Main.java. The `ps` way is covered by tests only.

## Addendum (2026-12-23, 08:12 IST): "Don't ask again" in the close question

Decided by intellij-head, D24. Ideate reads `processCloseConfirmation` from `options/ide.general.xml` (`TERMINATE` or `DISCONNECT`: no question). A tick made in Ideate is the line `processCloseConfirmation=TERMINATE` in its own `exit-choices.properties`, and `ide.general.xml` is never written. Nothing is kept on Cancel.

**Known limit:** Ideate has no setting to turn the question on again; the line has to be removed from the file. JetBrains Client has it in Settings.

**Tests:** `JetBrainsWorkspaceTest.readsWhetherToAskBeforeTerminating`, `TerminalCloseConfirmationTest.doNotAskAgainIsKeptBesideTheExitAnswers`, `TerminateProcessDialogTest.oneProcessIsNamed`. Not checked live yet.

**Break-check of the tests of 10a, 10b and the close question:** with their key lines broken, all 11 tests of 10a, the two of 10b not seen failing before, and the 9 of the close question fail.

## Addendum (2026-12-23, 08:24 IST): the close dialog next to JetBrains Client, and item 13

**Two differences found in the live JetBrains Client 263.7307.200, both fixed:**
- On a Mac the dialog starts with the focus on Cancel, so Enter cancels (`AlertDialog.getPreferredFocusedComponent`: the button that isn't the default). Ideate had it on Terminate. Elsewhere the default button has the focus.
- The dialog closes by itself once every process it asks about has ended (`TerminateRemoteProcessDialog`'s process listener). Ideate's stayed. Now `TerminateQuestion.isAnswered`, checked in `ClientSession.editTerminals`. Limit: it follows the shells, not the command. A command that ends while its shell goes on leaves the question open.

**Size, one process:** JetBrains Client's window is 370 × 170: icon 28, 8 to the text, title 18 high, message 17, check box 25, buttons 28, Cancel 80 and Terminate 103 wide without their 3 insets, 18 between them. Ideate's is also 370 wide, but about 3 lower (measured from a screenshot whose title and message wrapped, two lines taken off). The title line and the check box account for 1 each. Open.

**Live in Ideate (app29, Mac backend, a script that prints lines):** the focus ring was on Cancel and Enter kept the script running. A tick plus Terminate ended it and wrote `processCloseConfirmation=TERMINATE` to `exit-choices.properties`; no `ide.general.xml` was written. The next close with a running script didn't ask. With the line removed the question came back, and it went away when its shell was killed. Not checked live: a tick plus Cancel (keeps nothing, by the code).

**Item 13, JetBrains Client restores the tabs Ideate stored: works.** From a copy of Ideate's workspace file it restored the editor tab "Remote" (selected, in its folder), the window tab "Remote", and a tab whose `shellCommand` runs a script. The editor tab's path holds the config folder's `locationHash`, so it matches only with the same config folder; the check put the scratch client's own hash into the copy.

**Tests:** `TerminateProcessDialogTest.enterCancelsOnAMac` (seen failing before the fix), `TerminalCloseConfirmationTest.theQuestionClosesWithTheLastProcess`.

## Addendum (2026-12-23, 08:24 IST): item 11, splits: measured layout

JetBrains Client 263.7307.200, Mac, one Terminal pane of 1358 × 537. Sources: `InternalDecoratorImpl` (`splitWithContent`, `unsplit`), `ToolWindowSplitActions.kt`, `ToolWindowSplitAndMoveActions.kt`, `TerminalToolWindowSplitContentProvider`.

| What | Value |
|---|---|
| Split Right | `OnePixelSplitter` over the whole pane, divider 1 wide at x 679: cells 0–679 and 680–1358 |
| Split Down in a cell | nests there: top and bottom halves, the other column unchanged |
| Cell | its own rounded island, 3 insets on every side; header 41 high at (3, 3); content from y 44 |
| First cell's header | keeps the "Terminal" title; first tab label at x 83 |
| Other cells' headers | no title; first tab label at x 4, 41 high, 12 left and right |
| Tab toolbar (+, ⌄) | 52 × 24 right after the last tab, at y 8, in every cell |
| Right toolbar (Options, Hide) | 72 wide, 12 and 8 insets, 26 × 24 each; not in a cell that has another to its right |
| Selected tab | blue in the active cell, grey in the others |

**Behaviour:**
- The new tab takes the next name ("Remote (2)") and opens in the original tab's folder. The other tabs stay in the first cell.
- Close Other Tabs acts only in its own cell.
- Unsplit merges only the sibling cell: its tabs go after the first cell's, and the selection stays. An outer split stays.
- From the source: a cell whose last tab goes is unsplit, and another cell's selected tab gets the focus. Split and Move needs more than one tab in the cell. Next and Previous Splitter wrap around.

**Menu, after Close Other Tabs:** Split Right (icon), Split and Move Right, Split Down (icon), Split and Move Down, and Unsplit only when split. Rows 26 high.

**Not measured:** Split and Move, Go to Next Splitter, dragging or double-clicking the divider.

## Addendum (2026-12-23, 08:30 IST): correction, the close question does not close by itself

The addendum "the close dialog next to JetBrains Client, and item 13" is wrong on one point. JetBrains Client's question for a terminal does not go away when the process ends. `TerminateRemoteProcessDialog` has a listener for that, but both terminal callers (`TerminalTabCloseListener.runCloseQuery`, `confirmTermination`) give it a `NopProcessHandler`, which never ends. This had been read in the source of the dialog only, not seen live. The change (`TerminateQuestion.isAnswered`, c9db7f18) is taken out again: the question stays until it is answered.

The focus on Cancel on a Mac was seen live and stays.

**The hash in an editor tab's path** is made from the folder the workspace file is saved in: the first JetBrains product folder with the project, e.g. `~/Library/Application Support/JetBrains/IntelliJIdea2026.3`, and Ideate's own data folder only when there is no JetBrains folder. Test: `JetBrainsWorkspaceTest.aTerminalsEditorTabHasTheHashOfJetBrainsClientsFolder`, seen failing with the hash of Ideate's folder.

**Open:** JetBrains Client always asks before closing a tab whose `processType` is `NON_SHELL` (`TerminalTabCloseListenerImpl.shouldConfirmClosing`). Ideate treats it as a shell.

## Addendum (2026-12-23, 08:42 IST): item 11, splits: built

- `TerminalSplits` (`ui/terminal/TerminalSplits.kt`) is `InternalDecoratorImpl`'s tree: a `TerminalCell` or a `TerminalSplit` of two parts. `settle` places new tabs and drops empty cells; `splitAndMove`, `unsplit` and `moveToSplitter` are the actions, and `perform` runs them by their `TW.*` id for the tab menu and the keys.
- A new tab says where it was opened from (`TerminalTabState.origin`): + and ⌄ put it in their own cell, Split Right and Down in a new one, started in the original tab's folder.
- Each cell is a `ToolWindowPanel`. The title is in the top-left cell only, ⋮ and Hide in the top-right one only (`InternalDecoratorImpl.reshape`).
- The `TW.*` ids have the shortcuts of the editor's split actions (`use-shortcut-of`), e.g. Next Splitter ⌥⇥ on the Mac.
- A terminal's view moves with its tab (`movableContentOf`), so its scroll position and selection stay. `SplitPane` is a plain `Layout` for that: `BoxWithConstraints` composed its panes during layout, after the view had left its old place, and the view was made anew.

| Measured in Ideate | JetBrains Client | Ideate |
|---|---|---|
| First tab label in a cell without a title | x 4 | x 4 |
| Room between two cells' islands | 3 + 1 + 3 | 7 |
| New tab in Split Right | "Remote (2)", in the original tab's folder | the same |

**Seen live in Ideate:** Split Right, Split Down in a cell, ⌥⇥, Unsplit, Split and Move Right, a cell going with its last tab, dragging the divider, and hiding and showing the split window. **From the source only:** in JetBrains Client, Split and Move, the splitter keys, and what a cell selects after a tab leaves it.

**Left:** the restored tabs come back in the order they were opened, not in the cells' order. Dragging a tab into another cell isn't built.

## Addendum (2026-12-23, 09:06 IST): item 12, tabs kept across restarts

Compared with `TerminalToolWindowTabsManagerImpl` and `TerminalTabsPersistence` (from the source):

| JetBrains Client | Ideate |
|---|---|
| Stored tabs come back when the window is first shown, before the open ones | same |
| A restored tab's shell starts when the tab is first selected; the first tab is selected | same |
| Saving starts after the restore; name, command, folder and env are stored | same |
| `contentsRecursively`: the tabs of all cells in one list, so they come back in one cell | same since this change (`TerminalSessions.order`); before, in the order they were opened |
| A tab opened with `restoreOnProjectReopen(false)` isn't stored | Ideate opens no such tab |
| An untrusted project restores nothing | not built: Ideate doesn't check whether the project is trusted |

**Bug found: a reconnect lost the terminals.** The old session's tabs stayed on the screen although their shells had ended, and about 20 s later the Terminal window closed by itself. Two causes:

- The new session was never told that the window shows. The effect watched the `terminalsReady` on the screen, and that stays true during the hand-over. `TerminalWindowShown` now watches the session's own value.
- The hand-over waited for a new terminal with text. A restored one is blank until it is selected, and it couldn't be selected while the old ones were shown. A restored tab now counts (`HandOver.kt`).

**Live (Mac):** connection cut through a local proxy, with a terminal in `/tmp`. Within 9 s its tab was back with a new shell in `/private/tmp`, and it took input. What the old shell had printed is gone, as after a restart. How JetBrains Client behaves on a reconnect wasn't measured.

## Addendum (2026-12-23, 11:55 IST): #496, Find across a wrapped row

Find now searches the logical lines (`terminalLogicalLines`, as the links do) instead of the rows joined by `"\n"`. IntelliJ's reworked terminal searches its document, where a wrapped line is one line.

**Example on a 20-column terminal**, output `0123456789012345678 abcdef`:

| Search | Before | Now |
|---|---|---|
| `8 abc` | nothing | one match, marked on row 0 (columns 18 to 20) and row 1 (columns 0 to 3) |

- `TerminalMatch.end` may go past the width; `TerminalMatch.perRow` cuts it at each row's edge for drawing. The counter and Next/Previous still see one match.
- **Still open:** a regex match across a real line break is marked on its first line only.
- **Still open:** columns are text offsets, so after a wide character (CJK, two cells) a mark is drawn too far left. That was so before this change, and links have it too. That is issue 541.

**Test:** `TerminalScreenTest.findMatchesAcrossAWrappedRow`.

**Live (Mac, 2026-12-23):** a line ending in `needle`, printed so that `nee` is at the edge and `dle` on the next row, and a second `needle` below. Searching `needle` gave 1/1 before and 2/2 now, with both parts of the wrapped one marked. The Before check needed a restart: after a hot reload the app still ran the new search.

## Addendum (2026-12-23, 13:09 IST): the question when the project or the app closes

`TerminalProcessesClosingNotifier` in JetBrains Client asks once for all terminals, in the tool
window and in the editor, before the backend's "Stop the IDE Backend or Keep It Running".

| Case | Ideate |
|---|---|
| Close Project (the shown project) | asks; Terminate goes on, Cancel keeps the project |
| Close Project on another project's tab | no question: the terminals are the shown project's |
| Cmd+Q, the editor window's close button | asks, then the backend's question |
| Android's Back from the IDE screen | asks; with nothing running it leaves at once (D15) |
| Another close within a minute of Terminate | not asked again, as in IntelliJ |
| "Don't ask again" (D24) | no question from then on |
| A debugged program runs too | the terminals first, then the programs: IntelliJ adds the terminal's listener when the project starts |

One running tab is named in the title ("Process 'sh' Is Running"), more are listed.

What counts as running is `TerminalTabCloseListenerImpl.shouldConfirmClosing`, now with its
`NON_SHELL` case: a stored tab that runs a program instead of a shell always asks. Without a
connection only the shell integration's last word counts, as `ps` can't run on the backend then: a
`zsh` with a command still asks, an `sh` tab doesn't.

macOS's quit, also at logout or shutdown: `MacOSApplicationProvider` cancels it and asks first,
whatever sent it. Ideate does the same.

### An untrusted project: nothing to build

`TerminalToolWindowTabsManagerImpl` restores tabs only in a trusted project. JetBrains Client sets
the system property `idea.trust.disabled` to `true` at its start unless it runs in "light" mode
(`ThinClientInitialConfigurator.execute`, read from the bytecode), and `TrustedProjects` then says
yes for every project. So the client restores the tabs of an untrusted project too, as Ideate does.
The table row "An untrusted project restores nothing" above is wrong for a remote session.

## Addendum (2026-12-23, 13:20 IST): the message dialog's size and check box, and the link question's focus

The client's 170 for one process, by `AlertDialog`'s layout code: 20 above, title 18, 8, message 17,
12, check box 25, 22, buttons 28, 20 below. Ideate now has the same rows; the earlier "about 3
lower" came from a screenshot and is replaced by a test that reads the bounds.

| What | Before | Now, as `AlertDialog` |
|---|---|---|
| Title line (Inter 14 bold) | 16 high, Compose's line box | 18, Swing's (`UiLineBox`) |
| "Don't ask again" row | 24 high | 25 |
| Its box | 4 right of the text | lined up with the text (`checkBoxLeftOffset`) |

This holds for every message dialog, e.g. "Stop the IDE Backend or Keep It Running".

The question before a link the backend sent opens starts with the focus on Cancel on a Mac, so Enter
doesn't open the page (`getPreferredFocusedComponent`; the client's `doShowUrlConfirmation` names no
focused button). From the source and the bytecode, not seen in the live client.

**Tests:** `TerminateProcessDialogTest.oneProcessHasTheClientsLayout`,
`OpenUrlDialogTest.enterCancelsOnAMac`.

## Addendum 2026-12-23 13:46 IST: text and columns of wide characters (issue 541)

The note above ("a mark is drawn too far left") and the issue were wrong: nobody had tried it. What happened, with
`日本ab`:

| | Text of the row | Find `日本` | Copy |
|---|---|---|---|
| Before | `日 本 ab`: a space for each filler cell | not found | `日 本 ab` |
| Now, and IntelliJ | `日本ab` (`CharBuffer.normalize` in `TerminalUiUtils.kt` drops the filler) | found | `日本ab` |

- The marks were in the right place only because of those spaces. Now `TerminalScreenLine.columnAt` turns an offset
  into its column, and `terminalCells` does it over the rows of a wrapped line, for Find and for the links.
- The backend's link filters get the text without the spaces too, as JetBrains Client sends it.
- A wide character that doesn't fit in a row's last cell goes to the next row, and JediTerm leaves a space there. That
  space is text in IntelliJ too, so `x日本` isn't found over such an edge in either.
- Checked live on a Mac: Find `日本` on two rows, before and after links, and the links' lines. Copying is only covered
  by `TerminalScreenTest`.

## Addendum (2026-12-23, 14:45 IST): Find's marks and buttons (issue 562)

- **Marks:** a match's characters get the text colour of its scheme entry too, not only the background. Example:
  `BLOCK_TERMINAL_SEARCH_ENTRY` is 000000 on FFEA00 and `BLOCK_TERMINAL_CURRENT_SEARCH_ENTRY` 000000 on FF941A in both
  themes. They go over a link's colour, as IntelliJ's layer `SELECTION + 1` is above `HYPERLINK` (`terminalStyledParts`).
- **Bar:** the search field took its 400 first, so in the 482 wide bar the Next arrow was squeezed and Close was missing. Now
  the arrows, the status and Close keep their size and the field takes the rest, at most 400. The editor's bar uses the
  same component, so a narrow editor (a phone) gains the same.

## Addendum (2026-12-23, 21:01 IST): Android's Back asks the backend's question too (issue 629)

In the table of 13:09 IST, "Android's Back from the IDE screen" is now as "Cmd+Q, the editor window's close button": the
terminals' question, then the backend's.

## Addendum 2026-12-25 08:00 IST: cell backgrounds on whole pixels (issue 789)

Compared with JetBrains Client at 200 %, a picture of half blocks in the terminal. A cell is 7.8 wide there, so 15.6 pixels,
and most cell edges fall between two pixels. IntelliJ still shows no seam: `EditorPainter.fillRectExact` widens every
background to whole pixels (the left and top edge down, the right and bottom edge up), without smoothing. The characters
themselves come from the font and keep their smoothed edges; at a cell's top and bottom one row of pixels shows the
background, in JetBrains Client as well.

Ideate drew the backgrounds with their exact edges. Two neighbours each covered a part of the pixel between them, and the
dark field showed through. Now `fillCells` in `TerminalView.kt` rounds as IntelliJ does, for the text's background, links,
the selection and search matches.

## Addendum (2026-12-25, 10:39 IST): Pin Tab on a terminal in the editor (issue 851)

The row is no longer grey: a terminal's editor tab is pinned like a file's, see the addendum on pinned tabs
in `editor-splits.md`.
