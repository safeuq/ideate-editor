# Feature parity (plan): undo, Cmd+Click, Search Everywhere, Find in Files, Find in the editor

Plan, 2026-11-18. Five things IntelliJ has and Ideate lacks or only half has. For each: how IntelliJ and
JetBrains Client 263.7307.200 do it, what Ideate has, the design, the steps and what is still unknown.

**Rule for every design here: look and behave like IntelliJ.** Same popup, same rows, same shortcuts, same
wording. Where a finger can't do what a mouse does, the touch form is listed as an addition, not a replacement.

Sources:

| Short name | Path |
|---|---|
| IC | `/Users/safeuq/Files/Libraries/intellij-community-263.7307.200` (open sources) |
| client jars | `~/Library/Caches/JetBrains/JetBrainsClientDist/JetBrainsClient-263.7307.200-…/IntelliJ IDEA.app/Contents/lib` (`intellij.rd.client.jar`, `intellij.rd.ide.model.generated.jar`), read with `javap -c -p` |

Tags: **[Seen code]** = read in the named source or class. **[Inferred]** = follows from the code but not read
or run. **[Open]** = not known yet; the step that settles it is named.

## Summary

| # | Feature | Where the work happens | Transport | New protocol work | Size |
|---|---|---|---|---|---|
| 1 | Undo / redo | backend undoes, Ideate applies the answer | rd `RdUndoRedoRequest` (already sent) | none | small |
| 2 | Cmd+Click | backend resolves and navigates | rd `HyperlinkHighlightingModel` + `RdCallActionRequest("GotoDeclaration")` | follow a backend selection change; the usages popup | medium |
| 3 | Find in the editor | Ideate, on its own copy of the text | none for Find; rd `RdApplyPatchRequest` for Replace | none | medium |
| 4 | Find in Files | backend searches, Ideate lists | Fleet RPC `FindInFilesApi` | serialize `FindModel`; file ids | medium |
| 5 | Search Everywhere | backend searches, Ideate lists | Fleet RPC `SeRemoteApi` | **the Rhizome database client (JetBrains' library)** | large |

Suggested order: 1, 3, 2, 4, 5. 1 and 3 need nothing new from the backend. 5 has the one real unknown, so it
starts with a spike.

---

## 1. Undo and redo

### How IntelliJ does it

- The backend keeps the undo stacks (`UndoManagerImpl`, IC `platform/undo`). Every edit request starts a command
  on the backend with the client's command id, name and group (`ForeignCommandProcessor`), so each typed word,
  paste or completion is one undo step there. [Seen code: `edit-protocol-backend.md` 1.4]
- JetBrains Client undoes on its own copy first (`SpeculativeUndoServiceImpl`, `FrontendUndoManager`), then
  sends `RdUndoRedoRequest(fileEditorId, fileIds, undoStackSizes, redoStackSizes, isUndo, undoProjectId)`.
  The sizes are the stack sizes after the undo. [Seen code: `edit-protocol-client.md` 1.5]
- The backend runs IntelliJ's own Undo and answers with the changes it made plus `RdStackSizeItem(fileId,
  undoSize, redoSize)` for the global stack and each file. It never refuses or asks for a retry.
  [Seen code: `edit-protocol-backend.md` 1.6b]
- Shortcuts in the default keymaps (action ids `$Undo`, `$Redo`):

  | | Undo | Redo |
  |---|---|---|
  | macOS | ⌘Z | ⇧⌘Z |
  | Windows / Linux (`$default`) | Ctrl+Z | Ctrl+Shift+Z |

- Menu: Edit ▸ Undo *name* / Redo *name* (e.g. "Undo Typing", "Undo Paste"). The editor's context menu
  (`EditorPopupMenu`) has no undo. A step that touches several files asks first ("Undo Rename?").

### What Ideate has

- `EditSession.undo(isUndo)` sends the request with the sizes expected after the undo, and applies the answer
  like any backend patch. `ClientSession.undo()` / `redo()` call it. [Seen code]
- `EditorView.onKey` binds only **Meta+Z** and Meta+Shift+Z. On Android and Linux, Ctrl+Z does nothing. On the
  emulator `adb`'s Ctrl+Z even reached Gboard as a plain `z`.
- No way to undo by touch. No enabled state. Not tested on a device.

### Design

1. **Keys.** The platform's shortcut modifier, as paste already does (`PASTE_MODIFIER` in `LuxDialogView`):
   ⌘ on a Mac, Ctrl elsewhere. Undo = modifier+Z, redo = modifier+Shift+Z. Ctrl+Y stays IntelliJ's "Delete
   Line", so it is not redo.
2. **Enabled state.** `EditSession` already tracks `undoSizes` and `redoSizes` from `RdStackSizeItem`. Publish
   `canUndo = file stack > 0` and `canRedo` in the editor state.
3. **Touch.** Three places, all greyed out when the stack is empty:
   - Android's own undo: Gboard and hardware keyboards send `android.R.id.undo` / `redo` through
     `InputConnection.performContextMenuAction`. `EditorTextTarget` gets `undo()` and `redo()`.
   - On screen: the keyboard bar, an extra bar below the tool window bar while the virtual keyboard is open
     (decided 2026-11-18, built later). Not the main toolbar's ⋮: that is the run widget's More Actions.
   - Later, with the phone's key row over the keyboard (not part of this plan), two buttons there.
4. **While the answer is pending** the editor shows nothing new (Ideate has no local undo history). That is the
   existing behaviour and stays. Local (speculative) undo is not planned.

### Steps

1. `onKey`: use the platform modifier. Test: hardware Ctrl+Z on the emulator undoes one typed word.
2. `canUndo` / `canRedo` in `EditorFile`, from the stack sizes; unit test with recorded `RdStackSizeItem`s.
3. `EditorTextTarget.undo/redo` and the Android input connection.
4. The keyboard bar's Undo and Redo buttons (later).
5. Device test: type, paste, complete, then undo and redo each; undo across a reconnect.

### Done (2026-11-18)

Steps 1 to 4 are built.

- **Keys:** `EditorView.onKey` uses ⌘ on a Mac and Ctrl elsewhere for Z and Shift+Z.
- **Enabled state:** the backend tells its stack sizes only in the answer to an undo or redo
  (`RdStackSizeItem`), so they are unknown until the first one, and a later text edit isn't counted in them.
  `EditSession.canUndo` / `canRedo` (`undoAvailable`, `redoAvailable`):

  | What is known | Undo | Redo |
  |---|---|---|
  | nothing yet (no undo done in this session) | enabled: the backend may hold history | greyed |
  | sizes known, undo stack 0, nothing typed since | greyed | enabled when the redo stack isn't 0 |
  | sizes known, text typed since | enabled | greyed: typing empties the backend's redo stack |

- **Touch:** Android's `android.R.id.undo` / `redo` input actions call the same. There is no on-screen Undo yet:
  bdd3abf put Undo and Redo under the main toolbar's ⋮, which is the run widget's More Actions (run
  configurations), so they were taken out again (user, 2026-11-18). Decided the same day: they go in a **keyboard bar**, an
  extra bar below the tool window bar that shows while the virtual keyboard is open. Not built yet.
  **Addendum 2026-11-21:** the bar now exists (`ui/terminal/TerminalKeyBar.kt`, terminal plan phase 4) with the
  terminal's keys only (Esc, Ctrl, Tab, arrows). It sits between the tool window bar and the status bar, and shows
  while `WindowInsets.ime` has a bottom inset and a terminal has focus. Undo and Redo buttons still to add.
  **Addendum 2026-11-23:** (1) In the portrait layout, while the keyboard is docked, the tool window bar and the status bar are hidden so the keyboard bar sits
  right above the keyboard. Other layouts are unchanged. (2) Each key has a 1 dp border (`Component.borderColor` =
  control-border, on the toolbar button's 4 dp corners). (3) Two more sticky keys after Ctrl: Alt (`⌥`,
  `MacKeymapUtil.OPTION`) and ⌘ (`MacKeymapUtil.COMMAND`). A typed character with Alt on gets an Esc prefix (`\eb`,
  as the hardware path does); a key like an arrow gets `ALT_DOWN_MASK`, which `TerminalKeyEncoder.getCode` encodes
  (Alt+Up = `\e[1;3A`). ⌘ never reaches the shell, as in IntelliJ's terminal (`metaSendsEscape` is off): ⌘ then
  `c` / `v` / `a` / `k` runs copy / paste / select all / clear buffer, on every platform, through the same
  `command()` as the hardware ⌘ keys; any other key with ⌘ on sends nothing. Ctrl, Alt and ⌘ all go
  off after the next key. (4) Docked vs floating: Android has no API for it, and any open keyboard has a bottom
  inset of at least the navigation bar (which then shows the keyboard's back and switch buttons); a floating Gboard
  adds only a ~50 dp strip (Android 14 emulator), a docked one 250 dp or more. So docked = the keyboard reaches
  100 dp above the navigation bar; the keyboard bar itself shows with any open keyboard. (5) Keys are drawn
  centred by the glyph's outline (⌃ stays high: its outline doesn't come through from the fallback font, which
  keeps it apart from ↑). The arrows are `MacKeymapUtil` glyphs ← ↑ → ↓ like the other keys, chosen from the
  options at https://claude.ai/artifact/UXxhDbjrMnf3yc1sghsD8T.
- **Checked** on the emulator against the Mac backend: typed `hello`, Undo removed it, the enabled states
  followed (Undo greyed, Redo enabled), Redo brought it back and hardware Ctrl+Z removed it again (through the
  ⋮ menu that has since been removed).
- **Not checked:** Android's undo/redo input actions (Gboard shows no such button by default), and step 5's
  paste, completion and reconnect cases.

### Unknown

- **[Open]** The action's name ("Undo Typing"). The backend's answer names the command (`::Undo #Typing`), but
  the name of the *next* undo is not in `RdStackSizeItem`. Plain "Undo" / "Redo" until a source is found
  (`asyncActionsModel` presentation of `$Undo` in the editor's context is the first place to look).
- **[Open]** A multi-file undo's confirmation: expected as a backend dialog over Lux. Check with a Rename.

---

## 2. Cmd+Click: go to declaration, or show usages

### How IntelliJ does it

- Monolith: `CtrlMouseHandler` underlines the symbol under the pointer while ⌘ (Ctrl) is held;
  the click is the mouse shortcut of `GotoDeclaration`, handled by `GotoDeclarationOrUsageHandler2`
  (IC `platform/lang-impl/src/com/intellij/codeInsight/navigation/actions`): on a reference it goes to the
  declaration; on a declaration it shows its usages. Keyboard: ⌘B / Ctrl+B. ⌘⌥+click / Ctrl+Alt+click goes to
  the implementation, ⇧⌘+click to the type declaration.
- JetBrains Client, hover (`com.jetbrains.rdclient.hyperlinks.FrontendCtrlClickHost`) [Seen code]:
  - On mouse move with the modifiers held it turns them into a `BrowseMode` (`None`, `Declaration`,
    `TypeDeclaration`, `Implementation`) and, in the editing area and not over an inlay, calls

    ```
    solution.hyperlinkHighlightingModel.getElementRange(
      HyperlinkHighlightingArgs(editorId = <TextControlId>, offset = 412, mode = Declaration))
    → HyperlinkHighlightingResult(textRange = RdTextRange(408, 416), docInfo = "…")   // or
    → HyperlinkHighlightingDumpModeResult(message)                                      // while indexing
    ```
  - A non-empty range gets the hyperlink text attributes and the hand cursor. Mouse release, a key change or
    a scroll drops it.
- JetBrains Client, click: the usual action route. `FrontendCtrlClickHost` asks `ActionCallPolicy` for the
  strategy of the action id `"CtrlClick"`; the action itself is `GotoDeclaration`, run on the backend with the
  editor as context. [Seen code for the id; the dispatch to `GotoDeclaration` is **Inferred** from the keymap
  and from `InlayClickAction use-shortcut-of="GotoDeclaration"`]
- What the backend does next arrives over models Ideate already reads:
  - same file: a caret move in `backendPatches`;
  - another file: a new entry in `fileEditorsModel.backendDeferredComposites` and a selection change
    (`fileEditorsModel.selectionChanged` with `OriginKind.Backend`);
  - on a declaration: the usages popup, `RdShowUsagesSession(textControlId, popupWindowContext, scopeName,
    maxUsages, …)` under `FindUsagesModel.sessions`, shown by `FrontendShowUsagesManager` with IntelliJ's own
    Show Usages popup. [Seen code: model fields]

### What Ideate has

- `RdCallActionRequest` with the editor's timestamps runs any backend action (`ActionMenus`,
  `EditSession.actionTimestamps()`); the caret is moved to the click first for the context menu.
- Files the backend opens on its own are already picked up from `backendDeferredComposites` and named through
  the VFS.
- (Before 2026-11-18.) No modifier-hover, no handling of a backend-made selection change, no usages popup.
  `Find Usages` and `Go To` were greyed out in the editor menu. See "Built" below.

### Design

1. **Pointer (desktop, Android with a mouse).** As IntelliJ: with ⌘ (Mac) or Ctrl held, a move over the text
   asks `getElementRange` for the offset under the pointer (one request at a time, dropped when the pointer
   leaves the offset's word). The answer's range is drawn with the scheme's `CTRL_CLICKABLE` attributes
   (Islands Dark: link blue, underlined) and the pointer becomes a hand. Click: move the caret there, send
   `GotoDeclaration`. ⌘⌥ / Ctrl+Alt → `GotoImplementation`, ⇧⌘ / Ctrl+Shift → `GotoTypeDeclaration`.
2. **Keys.** ⌘B / Ctrl+B = `GotoDeclaration` at the caret; ⌘⌥B / Ctrl+Alt+B = `GotoImplementation`;
   ⌘[ and ⌘] / Ctrl+Alt+← and → = `Back` and `Forward`.
3. **Touch.** A finger has no modifier. The editor's long-press menu un-greys **Go To ▸ Declaration or
   Usages**, **Implementation(s)**, **Type Declaration** and **Find Usages**, as IntelliJ's own menu lists
   them. No new gesture, so a tap stays a caret move.
4. **Following the backend.** When the backend selects another editor (`selectionChanged`,
   `OriginKind.Backend`), Ideate shows that tab and scrolls to its caret. Today only Ideate's own selections
   are sent; backend ones are ignored.
5. **Back.** Android's Back and the toolbar get IntelliJ's `Back` action only through the keys above; Android
   Back keeps its current meaning (leave the session).
6. **Usages popup.** IntelliJ's Show Usages popup, built from `RdShowUsagesSession`: title "Usages of *name*",
   a row per usage (file icon, line, text with the match bold), a footer with the scope. A tap navigates
   through the session. This is the largest part and comes last; until then a click on a declaration does
   nothing visible, as before.

### Steps

1. Record a JetBrains Client session doing the four cases (same file, other file, library class, on a
   declaration) with the rd log. Settles the two [Open] items below.
2. `GotoDeclaration` from ⌘B and from the editor menu; follow the backend's selection change. Test on the Mac
   backend: `greeting.length()` → `String.length` opens `String.class`.
3. Hover underline and click with the modifier (desktop first).
4. `Back` / `Forward`.
5. Usages popup.

### Unknown

- **[Open]** Which action id the click sends (`GotoDeclaration` or a client-only id mapped by
  `ActionCallPolicy`). Step 1.
- **[Open]** How a library class opens: as a normal composite with decompiled text (expected), or something
  Ideate has no model for. Step 1.
- **[Open]** `RdShowUsagesSession`'s item list: the fields were read, the flow of `RdUsage` rows was not.
  Settled below.

### Built (2026-11-18)

Steps 2 to 5, checked on the Mac backend (263.7307.200) from the desktop client. Step 1 (recording JetBrains
Client) was skipped: the backend's answers settled the open items.

- **Running an action like its shortcut** (`ActionMenus.runAction`): first `AsyncActionsModel.update`
  with `AsyncActionUpdateRequest`, place `"keyboard shortcut"` (`ActionPlaces.KEYBOARD_SHORTCUT`); only if
  the answer's `PresentationModel` has the enabled flag (`0x1`), `RdCallActionRequest`. A disabled action
  is logged ("Back is disabled here") and not sent: `Back` with no history, `Forward` at the newest place.
- **Ids.** `GotoDeclaration` is IntelliJ's "Go to Declaration or Usages" (declaration-only is
  `GotoDeclarationOnly`). ⌘B / Ctrl+B and ⌘-click / Ctrl-click send it; ⌥⌘B / Ctrl+Alt+B `GotoImplementation`;
  ⌘[ ⌘] / Ctrl+Alt+← → `Back` / `Forward`.
- **Following the backend into another file.** Not `selectionChanged`: the backend never fired it with
  `OriginKind.Backend` here. It adds a `DeferredCompositeModel` to `fileEditorsModel.backendDeferredComposites`
  whose `openRequest` is `OpenWithFocusRequest(selectAsCurrent = true, openMode = DEFAULT)` (files Ideate
  opens itself come back with `selectAsCurrent = false`); for a file that is already open it sets the
  composite's `openWithFocus`. Ideate shows that tab, waiting for the document's name and text when they
  are not in yet. Same file: the caret move arrives as an ordinary backend patch.
- **Hover underline.** `solution.hyperlinkHighlightingModel.getElementRange(HyperlinkHighlightingArgs(editorId,
  offset, BrowseMode.Declaration))` answers `HyperlinkHighlightingResult(textRange = RdTextRange(408, 416),
  docInfo)`; Ideate draws the range with the scheme's `CTRL_CLICKABLE` (falls back to an underline in the
  text colour) and a hand cursor. It starts on the first pointer move with ⌘ (Ctrl) down, not on the key
  press itself, and drops on key release, pointer exit or an edit. Mouse only; a touch has no modifier.
- **Usages popup.** On a declaration the backend adds an `RdShowUsagesSession` to `solution.findUsagesHost
  .sessions` (title HTML `<b>Method</b>&nbsp;<b>twice(int)</b>&nbsp;<font …>of demo.Caller</font>`, scope
  "Project and Libraries", `maxUsages = 100`, `navigateToSingleUsageImmediately = true`) and streams rows into
  `usages.items` in batches, then sets `isSearchComplete = true`. Rows were `RdMergeableUsage`: the line text
  (`'    return twice(new Other().next());'`), document offsets 63–68, `position` with 0-based line and
  column, and grouping texts (the `FileGroupingRule` group is the file name). JetBrains Client
  (`FrontendUsageManagerHost`) waits 200 ms and shows nothing when `handledOnBackend` is true. Ideate:
  - a single usage with `navigateToSingleUsageImmediately`: goes there at once (no popup);
  - otherwise the popup once two rows are in or the search is complete: title, count, a row per usage
    (line number, the line with the usage bold, file name), the scope; ↑ ↓ Enter Esc, click;
    "No usages found in …" for none;
  - going: `usages.navigateTo(RdUsageNavigationData(index, requestFocus = true))`, then the client removes the
    session from `sessions` (as JetBrains Client does when its popup closes); Esc or a click outside only
    removes it.
- **Hidden in the editor menu's Go To**: Related Symbol (`GotoRelated`) and Test (`GotoTest`) open chooser
  popups; `Jdbc.OpenEditor.Data`, `Jdbc.OpenEditor.DDL`, `GotoRow` and `sql.SelectInDatabaseView` open data
  editors, a grid dialog or the Database tool window.
- **Library classes.** ⌘B on `String.length` made the backend open JetBrains' decompiler licence dialog
  (a Lux dialog). Ideate drew it 555 × 158 with its buttons cut off. The licence was not accepted, so what
  a decompiled class looks like is still open, and so is the dialog's height.
- Since issue `#579` clicks go through the keymap, so ⇧⌘-click (type declaration) works too.
- Not yet: Show Usages' "more usages" and scope
  change, a file icon per row.

---

## 3. Find and replace in the editor

### How IntelliJ does it

- ⌘F / Ctrl+F opens a bar at the top of the editor (`EditorSearchSession`, `SearchReplaceComponent`,
  IC `platform/lang-impl/src/com/intellij/find`); ⌘R / Ctrl+R adds the replace row.
- The bar, left to right:

  | Row | Contents |
  |---|---|
  | Find | search field with history ▾ and, inside it, New line, **Cc** (match case), **W** (words), **.\*** (regex); then "3/12" or "0 results"; ↑ ↓ (previous / next); filter (Anywhere / In Comments / In String Literals / …); ⋮ (Select All Occurrences, Find in Selection, …); ✕ |
  | Replace | replace field with history ▾, New line, **Aa** (preserve case); buttons **Replace**, **Replace All**, **Exclude** |

- Behaviour: every match in view is highlighted as you type (`LivePreviewController`), the current one more
  strongly; Enter / ↓ = next, Shift+Enter / ↑ = previous, wrapping at the ends; Esc closes and leaves the
  caret on the current match; ⌘G / F3 repeats after closing. The field starts with the selection, or the word
  history's last entry.
- Matching is `FindManager.findString` on the document's text: plain text, whole words, or
  `java.util.regex` with `MULTILINE`; Replace with regex supports `$1` groups; Preserve Case adapts the
  replacement's case.
- JetBrains Client has no code of its own for this: `intellij.rd.client.jar` has no search-session class, so
  IntelliJ's bar runs on the client's copy of the document. A replacement is an ordinary local document
  change, sent as a patch. **[Inferred]** from the absence of client classes and from how every other local
  edit travels (`edit-protocol-client.md`).

### What Ideate has

- The document's full text in `EditSession.text`; highlighters drawn from backend markup; a shared
  `SearchTextField` component; `RdApplyPatchRequest` for local caret moves.
- No search bar. No way to send a local text change that isn't a typed key, a paste or a completion.

### Design

Everything runs in Ideate, as in JetBrains Client.

1. **Bar**: IntelliJ's, same order and icons, above the editor's text and under the tabs. On a phone the two
   rows keep IntelliJ's order; the filter and ⋮ go into one overflow menu when the row is narrower than its
   content.
2. **Search** (`ui/EditorSearch.kt`, pure Kotlin, unit tested): `findAll(text, FindOptions(query, matchCase,
   wholeWords, regex)) → List<IntRange>`. Plain search is `indexOf` with `ignoreCase`; whole words checks the characters on both sides of a match, as `FindManagerImpl` does; regex is `java.util.regex`
   with IntelliJ's flags. An invalid regex shows IntelliJ's red field and "Bad pattern". Re-run 100 ms after
   typing stops and after every document change.
3. **Highlights**: matches painted with the scheme's `TEXT_SEARCH_RESULT_ATTRIBUTES`, the current one with
   `SEARCH_RESULT_ATTRIBUTES` plus IntelliJ's border, and marks in the scrollbar when Ideate has one.
4. **Keys**: ⌘F / Ctrl+F, ⌘R / Ctrl+R, Enter, Shift+Enter, Esc, ⌘G / F3 and ⇧⌘G / Shift+F3. On touch the bar
   opens from the keyboard bar (section 1; later) and the soft keyboard's action key is "next".
5. **Replace**: a new `EditSession.replace(range, text)`: a local document change in a command named as
   IntelliJ names it ("Replace"), sent as `RdApplyPatchRequest`, rebased like any pending edit. **Replace
   All** is one command with the changes from the last match to the first, so it is one undo step.
   Regex groups and Preserve Case follow `FindManagerImpl`'s replacement rules.
6. **Not in the first version**: the In Comments / In String Literals filters (they need the backend's
   lexer), Select All Occurrences and Find in Selection. Their menu entries show greyed out.

### Steps

1. `EditorSearch` matching with tests ported from IntelliJ's `FindManagerTest` cases.
2. The bar and highlights, find only.
3. `EditSession.replace` (check the patch shape against a recorded JetBrains Client Replace first), then
   Replace and Replace All.
4. Phone layout and keyboard action.

### Unknown

- **[Open]** The exact patch JetBrains Client sends for Replace and Replace All (command name, group id, one
  patch or several). Record it before step 3.

---

## 4. Find in Files and Replace in Files

### How IntelliJ does it

- ⇧⌘F / Ctrl+Shift+F opens the Find in Files popup (`FindPopupPanel`, IC `platform/lang-impl/src/com/intellij/
  find/impl`); ⇧⌘R / Ctrl+Shift+R the same with a replace field.

  | Part | Contents |
  |---|---|
  | Title row | "Find in Files", match count ("12 matches in 3 files"), **File mask** checkbox and field, filter, pin |
  | Fields | search field with Cc / W / .\*; replace field (replace mode) with Aa |
  | Scope row | **In Project**, **Module**, **Directory**, **Scope**, each with its chooser |
  | Results | one row per match: the line with the match bold, then path and line number, right aligned |
  | Preview | the file around the selected match, editable in IntelliJ |
  | Footer | **Open in Find Window** (⌘⏎); in replace mode **Replace All** and **Replace** |

- Since 2026.x the popup is split (`find.in.files.split`, default `true`): the frontend draws it and asks the
  backend over Fleet RPC, service `com.intellij.platform.find.FindInFilesApi`
  (IC `platform/find/src/FindInFilesApi.kt`) [Seen code]:

  ```
  findByModel(findModel: FindModel, projectId: ProjectId,
              filesToScanInitially: List<VirtualFileId>, maxUsagesCount: Int): Flow<FindInFilesResult>
  performFindAllOrReplaceAll(findModel, openInNewTab: Boolean, projectId)
  checkDirectoryExists(findModel): Boolean
  ```
- A result is `FindInFilesResult(presentation: List<SerializableTextChunk>, line, navigationOffset,
  mergedOffsets, length, fileId: VirtualFileId, presentablePath, shortenPresentablePath, backgroundColor,
  tooltipText, iconId, fileLength)`. Example: `line = 6`, `navigationOffset = 229`, `length = 8`,
  `shortenPresentablePath = "src/demo/Main.java"`.
- `FindModel` (IC `platform/indexing-api/src/com/intellij/find/FindModel.kt`) is `@Serializable`: the query,
  the replacement, match case, whole words, regex, `searchContext`, file mask (`fileFilter`), and the scope
  (`isProjectScope`, `moduleName`, `directoryName` + `isWithSubdirectories`, `customScopeName` /
  `customScopeId`).
- The frontend asks again on each change of the query (`FindAndReplaceExecutorImpl`: a new search cancels the
  running one; "load more" extends it).
- **Open in Find Window** and **Replace All** run wholly on the backend (`performFindAllOrReplaceAll` →
  `FindInProjectManager.findInPath` / `ReplaceInProjectManager.replaceInPath`). The source says the results
  are *not* sent back; they show in the backend's Find tool window. [Seen code: the API's comment]
- A single **Replace** changes the selected usage (`ReplaceInProjectManager.replaceUsage`).

### What Ideate has

- `FleetRpc` with calls, subscriptions and streams (used by completion and Structure); the kernel project id;
  opening a file by path and moving the caret; the Fleet icon id decoder (`iconPath`).
- No popup. "Find in Files" is greyed out.

### Design

1. **Popup**: IntelliJ's layout in a dialog window. On a phone it is full width with the preview under the
   list, hidden while the keyboard is up.
2. **Search**: on each query change (debounced 100 ms, the delay `FindPopupPanel` reschedules with), cancel the running call and
   start `findByModel` with `maxUsagesCount = 1000`; rows appear as they stream in. Scope chooser: In
   Project and Directory first (Directory uses the folder chooser Ideate already has); Module and Scope
   after.
3. **Rows**: `presentation` chunks drawn with their attributes, then `shortenPresentablePath` and `line + 1`.
4. **Open a result**: Enter or a tap opens the file at `navigationOffset` and closes the popup (pinned: stays).
5. **Preview**: the result's file around the match. First version: the lines Ideate can get by opening the
   document read-only in the background; if that proves heavy on the phone, the preview shows only the
   matching line and its neighbours from `presentation`.
6. **Replace**: single Replace opens the file and uses `EditSession.replace` (section 3). **Replace All**
   calls `performFindAllOrReplaceAll`; the backend's confirmation comes over Lux.
7. **Open in Find Window**: needs the Find tool window, which Ideate doesn't show yet (it is a backend
   window). Greyed out until tool windows drawn by the backend exist.

### Steps

1. Call `findByModel` from a throwaway command and log the JSON: settles the `FindModel` and `VirtualFileId`
   wire forms.
2. Popup with the field, options, In Project scope and results; open on Enter.
3. File mask, Directory scope, match count, "load more".
4. Preview.
5. Replace mode: Replace, then Replace All.

### Unknown

- **[Open]** `FindModel`'s JSON (kotlinx serialization of a class with many defaults) and `VirtualFileId`
  (expected: the same file id rd's VFS uses). Step 1.
- **[Open]** Whether `SerializableTextChunk` carries colours as ids or values.
- **[Open]** Where the backend's Replace All confirmation and its result ("12 occurrences replaced") appear
  for a client without the Find tool window.

---

## 5. Search Everywhere

### How IntelliJ does it

- Double ⇧ opens the popup (`SearchEverywhere` action); ⌘O / Ctrl+N, ⇧⌘O / Ctrl+Shift+N, ⌥⌘O / Ctrl+Alt+Shift+N
  and ⇧⌘A / Ctrl+Shift+A open it on a tab.
- 263 uses the new, split implementation (`search.everywhere.new.enabled=true`), IC `platform/searchEverywhere`
  (`frontend`, `backend`, `shared`).

  | Part | Contents |
  |---|---|
  | Tabs | **All**, **Classes**, **Files**, **Symbols**, **Actions**, **Text** (ids `SearchEverywhereContributor.All`, `ClassSearchEverywhereContributor`, `FileSearchEverywhereContributor`, `SymbolSearchEverywhereContributor`, `ActionSearchEverywhereContributor`, `TextSearchContributor`), then tabs plugins add |
  | Right of the tabs | scope or type filter of the tab, "Include non-project items" checkbox, preview toggle, Open in Find Tool Window |
  | Field | search icon, the query, a hint ("Type / to see commands") |
  | List | rows by kind: icon, name with the match highlighted, container ("in demo"), location on the right; group separators in All ("Classes", "Files", …); "… more" |
  | Footer | the selected item's extended info (path) and shortcut hints |

- All of it is one Fleet RPC service, `com.intellij.platform.searchEverywhere.impl.SeRemoteApi`
  (IC `platform/searchEverywhere/shared/src/impl/SeRemoteApi.kt`) [Seen code]. The calls a first version needs:

  ```
  getAvailableProviderIds(projectId, session, dataContextId): SeSortedProviderIds?
  getItems(projectId, session, providerIds: List<SeProviderId>, isAllTab, params: SeParams,
           dataContextId, requestedCountChannel: ReceiveChannel<Int>): Flow<SeTransferEvent>
  itemSelected(projectId, session, itemData, modifiers: Int, searchText, isAllTab): Boolean
  getSearchScopesInfoForProviders(…), getTypeVisibilityStatesForProviders(…), getDisplayNameForProviders(…)
  ```
- `SeParams(inputQuery = "main", filter = SeFilterState.Data(mapOf(…)))`. The stream gives
  `SeTransferItem(itemData)`, `SeTransferSkippedItem(providerId)` and `SeTransferEnd(providerId)`.
  The frontend asks for more by sending counts on `requestedCountChannel` ("give me the next 50").
- `SeItemDataImpl(uuid, providerId, composedWeight, presentation, uuidsToReplace, additionalInfo, itemRef)`;
  `presentation` is one of `SeTargetItemPresentation` (classes, files, symbols: icon, text with matched
  ranges, container text, location text and icon), `SeActionItemPresentation`, `SeTextSearchItemPresentation`
  and a few more.
- Choosing a row is `itemSelected(…)`: the backend navigates (opens the file, runs the action) and answers
  whether the popup should close.
- The frontend's own work: one stream per tab, merging and ordering by weight (`SeResultsCountBalancer`,
  `uuidsToReplace` replaces earlier rows), and the tab's filter editor.

### The hard part: the session

`session` is not a string. `SeSessionImpl(ref: DurableRef<SeSessionEntity>)` points at an entity in Rhizome,
the database that the frontend and the backend keep in sync. JetBrains Client creates it itself:

```kotlin
// IC platform/searchEverywhere/shared/src/SeSessionEntity.kt
suspend fun createSession(): SeSession = change { shared { SeSessionEntity.new {} } }.ref().let { SeSessionImpl(it) }
```

The backend looks the entity up for every item (`SeItemEntity.createWith`: `session.asRef().derefOrNull()
?: return null`), so a made-up id gives **no results**. [Seen code]

Ideate has no Rhizome database: completion and Structure only needed ids that came over rd
(`completion-protocol.md` section 5).

**Decided 2026-11-18: bring up the real database client, with JetBrains' own library**, as Ideate does for rd.
A hand-made "create session" transaction was the first idea and is dropped: it would write to a database it never
reads, couldn't see a rejected transaction, and more features will need the database.

How JetBrains Client starts it [Seen code, decompiled `remdev-plugin.jar` and
`intellij.platform.kernel.base.frontend.split.jar`]:

```kotlin
// FrontendRemoteApiProviderService: one Fleet RPC client over the rd model FleetRpcModel
val client = fleetClient(ClientId(UID.random()), RdTransportFactory.client { protocol },
                         abortOnError = …, requestInterceptor = ClientCausalityRequestInterceptor)
fun <A> resolve(d: RemoteApiDescriptor<A>) = client.asServiceProxy().proxy(d, route, InstanceId(d.apiFqn))

// FrontendKernelService: the database, kept in step with the backend's
withKernel(middleware) {                                   // withTransactor { withRete { … } }
  withRebaseLoop(async { resolve(remoteApiDescriptor<RemoteKernel>()) }, CommonInstructionSet,
                 reconnectWhenBroken = true) {
    handleEntityTypes(transactor(), this)                  // registers every plugin's entity types
    …
  }
}
```

- `fleet.rpc.jar`, `fleet.rhizomedb.jar`, `fleet.rhizomedb.transactor.jar` and
  `fleet.rhizomedb.transactor.rebase.jar` are in JetBrains Client's `lib` (about 6 MB), with their sources in IC
  under `fleet/`. `RemoteKernel` (service id `fleet.reserved.RemoteKernel`) is
  `subscribeWithChunkedSnapshot(author)` → the snapshot, a vector clock and a flow of transactions, plus
  `transact(frontendTxs)` for the client's own.
- `ClientCausalityRequestInterceptor` adds the client's vector clock to each call and waits until the local
  database has caught up with the answer's.
- The session entity type is `SeSessionEntity` (`DurableEntityType`, ident
  `com.intellij.platform.searchEverywhere.SeSessionEntity`). Ideate declares a type with the same ident instead
  of loading IntelliJ's platform jars.

### What Ideate has

- `FleetRpc` (calls, subscriptions, outgoing streams with refill), the kernel project id, the icon id
  decoder, camel-hump match painting from completion, the popup and list components.
- No Rhizome, no data context ids.

### Design

1. **Popup**: IntelliJ's, centred near the top of the window at IntelliJ's `BigPopup` size on desktop, full width
   on a phone with the tabs scrolling sideways. Opened by double ⇧ (two Shift presses with no other key between them,
   with `ModifierKeyDoubleClickHandler`'s timing: released within 500 ms, pressed again within 300 ms), the tab shortcuts above, and on touch the magnifier in the
   main toolbar, where IntelliJ's new UI has it.
2. **Tabs**: All, Classes, Files, Symbols, Actions first; Text after Find in Files works (same results type).
   The provider ids for All come from `getAvailableProviderIds`.
3. **Search**: per query (debounced 100 ms) cancel the tab's stream and start `getItems`, asking for 50 rows
   and 50 more when the list nears its end. Rows are ordered by weight; an item whose `uuidsToReplace` names
   shown rows replaces them. In All, rows are grouped by provider in the backend's order with IntelliJ's
   separators.
4. **Rows**: by presentation type. Targets: icon, text with the matched ranges bold, container text in grey,
   location right aligned. Actions: name, shortcut, the toggle state.
5. **Choosing**: Enter or a tap calls `itemSelected` and closes the popup when it answers true. The backend
   opens the file; Ideate follows its selection change (section 2, step 4 is a prerequisite).
6. **Filters**: "Include non-project items" and the scope chooser of each tab, from
   `getSearchScopesInfoForProviders`. Type filters and preview later.
7. **Session lifetime**: one session per popup opening, retracted when it closes.

### Steps

1. **Spike on the desktop (go / no-go), in three parts:**
   1. JetBrains' Fleet RPC client over Ideate's `FleetRpcModel`: resolve `RemoteKernel` and read the snapshot.
   2. The database: `withTransactor`, `withRete`, `withRebaseLoop`; log how many entities arrive and stay in
      step.
   3. Create a `SeSessionEntity`, call `getItems` for the Files tab. Done when `Main` returns `Main.java` on
      the Mac backend.
   Then the same on Android (the jars need the ART patching the rd jars get).

   **Spike results, 2026-11-18, desktop against the Mac backend** (then `KernelSpike.kt` behind
   `CLIENT_KERNEL_SPIKE=1`; since step 2 it is `compose/…/kernel/SearchKernel.kt`, always on):

   | Part | Result |
   |---|---|
   | 1. JetBrains' `rpcClient` over `FleetRpcModel`, next to Ideate's own `FleetRpc` | works. Each client has its own origin id and takes only envelopes addressed to it. Route `fleet`, instance id = the API's name (`fleet.kernel.rebase.RemoteKernel`). `subscribeWithChunkedSnapshot(null)` answered with a vector clock and the snapshot |
   | 2. Local database following the backend's | works, set up as IntelliJ's `startClientKernel`: `withTransactor(FollowerTransactorMiddleware(DefaultInstructionSet.encoder()), defaultPart = FrontendPart)`, `withRete`, `withRebaseLoop(…, DefaultInstructionSet, …)`. 30 entities after the snapshot (bookkeeping types only on a fresh backend) |
   | 3a. Create a `SeSessionEntity` | works locally, no rejection from the backend. Ideate declares the type itself (`SearchSessionEntity`): a type is known by its name, and the module is always `<unknown>`; a reference travels as `{"uid": "…"}` |
   | 3b. `SeRemoteApi.getItems` with that session | works: the Files tab for `Main` returned one item, `Main.java` in `src/demo` (`presentableText`, `containerText`, `locationText` "smoke", `iconId`, matched ranges), then `SeTransferEnd`. Details below |

   What it took:
   - Fleet's logging finds its factory through Java's service loader and fails without one:
     `FleetLoggerFactory`, registered in `META-INF/services/fleet.util.logging.KLoggerFactory`.
   - kotlinx-coroutines 1.11 (the jars call `SendChannel.close`'s default-argument bridge, missing in 1.9). The
     desktop moved to 1.11.0 through `kotlinx-coroutines-swing`. None of the jars use JetBrains' coroutines fork.
   - The jars, from JetBrains Client's `lib`: `fleet.rpc`, `fleet.rhizomedb`, `.transactor`, `.transactor.rebase`,
     `fleet.util.core`, `.serialization`, `.logging.api`, `.codepoints`, `fleet.multiplatform.shims`,
     `fleet.reporting.api`, `.shared`, `fleet.bifurcan`, `fleet.fastutil`, `fleet.openmap`, `fleet.radixTrie`,
     `intellij.libraries.kotlinx.collections.immutable`.
   - The call (3b), as JSON through JetBrains' RPC client, with no IntelliJ platform jars:
     - `SearchApi` and its descriptor are written by hand (JetBrains' RPC compiler plugin generates them for
       IntelliJ). Every argument and the item stream are `JsonElement`; `requestedCountChannel` is a
       `ReceiveChannel<Int>` that Ideate sends 50 on.
     - Arguments: `projectId` `{"id": "<kernel project id>"}`; `session`
       `{"type": "com.intellij.platform.searchEverywhere.SeSessionImpl", "ref": {"uid": "lu5lflrsb7pt7o8n5kgf"}}`;
       `providerIds` `[{"value": "FileSearchEverywhereContributor"}]`; `params`
       `{"inputQuery": "Main", "filter": {"type": "com.intellij.platform.searchEverywhere.SeFilterState.Empty"}}`.
     - The database position: JetBrains Client's `ClientCausalityRequestInterceptor` (decompiled,
       `intellij.platform.kernel.base.frontend.split.jar`) puts `db().clientClock.compressed()` in the call's meta
       under `CompressedVectorClock`. Ideate's copy leaves it off `RemoteKernel`'s own calls: on `transact` the
       backend waited for the very changes the call carried ("Timed out waiting for clock … sentTxs=1").
     - `dataContextId` is required: with `null` the backend logs "Cannot create providers on the backend: no
       serialized data context" and answers nothing. It is `{"serializedValue": "<base64>"}`, the bytes of an
       rd `ActionTimestampSetModel`, as JetBrains Client's `FrontendDataContextRpcSerializer` writes it. The spike
       sends only `ProjectTimestampModel(projectId)`. It must be written with a serialization context without
       the connection's intern table, or the project id goes out as a number (`02000000`) and the backend fails
       with "Expected 4 bytes in buffer, only 0 available".
   - `ChangeDocument` (IntelliJ's `CommonInstructionSet` adds it to `DefaultInstructionSet`) is left out: it is in
     IntelliJ's platform jars. Not needed so far; a backend transaction using it would stop the rebase loop.
2. Popup with the Files tab end to end, including opening the result. **Done 2026-11-19**, with Classes and Symbols
   (they use the same row kind):
   - `kernel/SearchKernel.kt` is the spike made permanent: it starts with every project that has a kernel id
     (no switch any more), creates the session with the popup's first search and deletes it when the popup
     closes, as `SeFrontendService` does. `getItems` asks for 50 items and 50 more each time those arrived
     (`SeFrontendItemDataProvidersFacade`); `itemSelected(…, modifiers = 0, searchText, isAllTab = false)` opens
     the item, and its answer says whether the popup closes.
   - `session/SearchEverywhere.kt`: one search per query (the last one is cancelled), rows sorted by
     `SeComposedWeight` (key by key in `order`, then `id`; a missing component counts as its key's default),
     `uuidsToReplace` removes the rows an item replaces. An empty query shows nothing (IntelliJ's Files tab shows
     recent files there).
   - `ui/SearchEverywherePopup.kt`: see intellij-look.md section 21. Opened by the magnifier at the right end of
     the main toolbar, double ⇧ (`ModifierKeyDoubleClickHandler`'s timing: four Shift events, each within 300 ms
     of the one before, no other key between, none less than 100 ms after another key), and ⌘O / ⇧⌘O / ⌥⌘O (Ctrl+N, Ctrl+Shift+N, Ctrl+Alt+Shift+N) for
     Classes, Files and Symbols. All, Actions and Text say "not supported yet".
   - Checked on the desktop and the Pixel 3a emulator: "Main" → `Main.java` (Files), `Main` (Classes), `Main` and
     `main(String[])` (Symbols); Enter or a tap on `.gitignore` opened it and closed the popup; Escape closes.
   - Not confirmed: double ⇧. The automation tool's lone Shift press does not arrive as a key event, so it is
     covered by `DoubleShiftTest` only.
   - **Fixed 2026-11-23: typed characters no longer count as a double ⇧ on Android** (pending 42). On the S24,
     `adb shell input text 'echo $0 $$'` in the Terminal opened Search Everywhere. Each `$` is Shift down, `4`
     down and up, Shift up, a few ms apart. While the editor or the Terminal takes text, Android hands every key
     to the keyboard app before the view (`ViewRootImpl`'s IME stage). The keyboard app kept the `4` and
     committed "$" as text, but passed the Shift on, so `onPreviewKeyEvent` saw Shift down/up twice with nothing
     between. Android's input log (`dumpsys input`, RecentQueue) showed the 4 events of `input keyevent
     SHIFT_LEFT SHIFT_LEFT` 15, 6 and 4 ms apart.
     - `ClientScreen` also feeds `DoubleShift` from `Modifier.onPreInterceptKeyBeforeSoftKeyboard`, which sees
       every key before the keyboard app. Once an event has come that way, `DoubleShift` ignores the ones from
       `onPreviewKeyEvent`. That path repeats the same keys. A first build that skipped only an event object it had
       already counted still missed some real double ⇧ in the editor (it opened in 2 of 9 tries), so something else
       also arrives there; most likely the keyboard app's own Shift events (`InputConnection.sendKeyEvent`), not
       proven. With only the pre-keyboard events counted it opened every time.
     - Desktop Compose never calls that hook (`FocusOwnerImpl.dispatchInterceptedSoftKeyboardEvent` has no
       desktop caller in CMP 1.10.3), so the desktop counts keys from `onPreviewKeyEvent` as before.
     - Also as in `ModifierKeyDoubleClickHandler`: a Shift event less than 100 ms after another key doesn't count.
     - Checked on the S24 (xtool on the phone backend), second build. Editor: `$$$$` typed, no popup; double ⇧
       opened it 4 of 4 times. Terminal: `echo $0 $$`, no popup; double ⇧ opened it 3 of 3 times. Desktop: not
       run, see above.
   - **Fixed 2026-11-19: the caret lands on the chosen symbol.** Before, the editor stayed at line 1 (another
     file) or where it was (the same file). The backend runs IntelliJ's own navigation (`itemSelected` →
     `OpenFileDescriptor.navigateIn`) and the caret move does arrive: a `backendPatches` patch with one
     `RdCaretStateChange`, e.g. `method399` in Big.java → offset 64440, line 3596. In another file it comes after
     the opening `RdCaretStateSnapshot` (offset 0). What never comes is a scroll: `TextControlModel.scrolling`,
     `requestFocusFromBackend` and `initialState` (null) stay silent, so the frontend has to scroll itself, as
     `OpenFileDescriptor` asks with `scrollToCaret(ScrollType.CENTER)`. Ideate counts such caret moves in a
     backend patch, not in an answer to its own request (`EditSession.backendCaretMoves`), and the editor
     centres the caret's line on each (`EditorFile.caretToShow`, shared with the reopened file's caret). Checked
     on the Pixel 3a emulator: method399 opens Big.java at line 3596; method10 in the open Big.java goes to line
     95. Test: `EditRetryTest.onlyCaretMovesTheBackendMakesByItselfAreCounted`.
3. All (merging, groups, "more").
4. Actions (running one is `itemSelected`; results that open dialogs come over Lux).
5. Filters, then the Text tab.

### Unknown

- **[Answered 2026-11-18, desktop]** Whether JetBrains' Fleet jars run outside IntelliJ: they are built against JetBrains' coroutines
  fork and may reach for platform classes (logging, tracing). Step 1.
- **[Answered 2026-11-18: they can]** Whether two RPC clients (Ideate's hand-written `FleetRpc` and JetBrains') can share one
  `FleetRpcModel`, or completion and Structure must move onto JetBrains' client first. Step 1.
- **[Answered 2026-11-18]** Android: they run on ART. The same spike on the Pixel 3a emulator (API 34) against the Mac
  backend returned `Main.java` for "Main", and the editor kept working beside it. Turned on with
  an intent extra (`--ez kernelSpike true`; removed in step 2). What it took:
  - The Fleet jars go through `prepareProtocolJars` like the rd jars (class version lowered to 61 for D8).
    None of them needed the `sun.misc.Unsafe` shim.
  - `kotlinx-coroutines-android` 1.11.0, as on the desktop.
  - The APK leaves out each jar's `entityTypes.txt` ("used for validation only"), `__index__` and
    `META-INF/MANIFEST.mf`: they share names across jars and only JetBrains' build tools read them.
  - The APK grew from 49.0 MB to 52.5 MB.
  - The spike code moved to `compose` (`io.github.safeuq.ideate.client.kernel`); both apps register `FleetLoggerFactory`
    in `META-INF/services`. One jar list, `fleetJars` in the root build script.
- **[Answered 2026-11-18]** `dataContextId`: `null` gets no results; a data context naming only the project is
  enough for the Files tab (spike part 3b). The editor's context (`EditSession.actionTimestamps()`) is the next
  thing to send, for tabs that look at the current file.
- **[Open]** If the spike fails: the fallback is the backend's own Search Everywhere popup over Lux, which
  would look like IntelliJ but not feel native (no soft-keyboard hints, scaled on a phone).

---

## Shared pieces

| Piece | Used by | Notes |
|---|---|---|
| Platform shortcut modifier (⌘ on a Mac, Ctrl elsewhere) in `EditorView.onKey` | 1, 2, 3, 4, 5 | today only paste and select-all in Lux dialogs use it |
| Follow a backend-made editor selection | 2, 4, 5 | `fileEditorsModel.selectionChanged`, `OriginKind.Backend` |
| `EditSession.replace(range, text)` as `RdApplyPatchRequest` | 3, 4 | one command, one undo step |
| Text with matched ranges bold | 2 (usages), 4, 5 | completion already paints camel-hump matches |
| A recording of JetBrains Client doing each feature | 2, 3, 4, 5 | one session, recorded as in `split-protocol.md`, "A recorded session" |
| Touch entries: a magnifier in the main toolbar; the keyboard bar (below the tool window bar while the virtual keyboard is open) for Undo, Redo, Find…, Replace… | 1, 3, 4, 5 | the keyboard bar is decided, built later; never the run widget's ⋮ |

## Addendum 2026-12-02 03:14 IST: Undo and Redo on the keyboard bar (row 30)

Section 1, step 4 is built (ideate-editor 7b164f2). While the soft keyboard is open and the editor island has the
focus, the keyboard bar holds Undo and Redo: IntelliJ's `AllIcons.Actions.Undo` and `Redo`
(`expui/general/undo.svg`, `redo.svg`) on the bar's key caps, greyed at 0.4 alpha as `IconButton` greys a
disabled action. They are enabled from `EditorFile.canUndo` / `canRedo`, which come from the backend's stack sizes
(`RdStackSizeItem`, the table above). A tap runs `ClientSession.undo` / `redo` and doesn't take the focus, so
the keyboard stays open. With a terminal focused the bar keeps the terminal's keys. Code: `EditorKeyBar` in
`ui/terminal/TerminalKeyBar.kt`; the editor's focus comes from `onFocusChanged` on the editor island in
`ClientScreen`.

Checked on the Android emulator (soft keyboard, Main.java): before, no bar over the keyboard; after, Undo (enabled:
the stack isn't known yet) and Redo (greyed). Typed `x` (`grex`), Undo gave `gre` with Undo still on and Redo on,
Redo gave `grex` with Undo on and Redo greyed, and a last Undo left Undo greyed (stack 0) and Redo on. No unit test:
the bar has no logic of its own beyond the existing `canUndo` / `canRedo` table.

## Addendum 2026-12-02 06:28 IST: the keyboard bar's Undo and Redo (rows 147, 139)

| Case | Before | After |
|---|---|---|
| String.java from the JDK's src.zip (Ctrl+B), never edited | Undo enabled (undo history unknown counts as yes); a tap did nothing | Undo greyed: while the history is unknown, `ClientSession.askUndo` asks the backend's `$Undo` update in that editor's context (as IntelliJ greys its Undo) and `EditSession.backendUndo` holds the answer |
| Main.java after a fresh backend start | Undo enabled | Greyed; typing `q` turns it on, Undo removes the `q` and turns Redo on |
| Commit message box focused on a phone | No keyboard bar (it needed the editor area to have the focus) | The bar shows (`SessionState.keyBarEditor`) |

The text control's `isReadonly` flag was tried first: the backend sends `false` for String.java, so it doesn't tell. Still open (pending row 149): Undo in the commit message box does nothing, because `EditSession.undo` needs a file editor id for `RdUndoRedoRequest` and the box has none. Running `$Undo` in the box's context is the likely fix. Tests: UndoAvailableTest.unknownStacksFollowTheBackendsUndoUpdate, UndoTargetTest.aFocusedEmbeddedEditorGetsTheBarOutsideTheEditorArea; both fail without the fix. Checked on the emulator (Pixel 3a, API 34).

Correction (06:37 IST): the open item above is pending row 150, not 149; row 149 is the library tab missing after an app restart.

## Addendum 2026-12-02 06:43 IST: rows 152 and 151 (from ui's second reading)

Row 152, the `$Undo` answer going stale. On the emulator, Main.java was opened with `String greeting="…"` after a fresh backend start. Before Reformat Code (Ctrl+Alt+L) the keyboard bar showed Undo greyed (the backend's `$Undo` said no). After it, the text read `String greeting = "…"` and Undo was enabled; tapping Undo put `greeting=` back and turned Redo on. The fix doesn't depend on whether an RdStackSizeItem arrives after a backend command. Any document change the backend makes itself (`EditSession.backendPatch` with an RdDocumentChange or RdResetDocumentChange for this document) drops `backendUndo`, so Undo falls back to "unknown counts as yes". Test: BackendUndoTest (2), which fails without the fix.

Row 151, a shortcut kept waiting. When the action queued by `ClientSession.onRdOr` threw, `dropped` never ran: the key waited the full 500 ms and was kept. Now `IScheduler.queueOrDrop` runs `dropped` after logging the failure. An action that had already answered can then answer twice, so KeymapDispatcher takes only the first answer per action; otherwise the next candidate would be asked twice. Tests: StoppedSchedulerTest.anActionThatThrowsIsDropped and KeymapDispatcherTest.aSecondAnswerForOneActionIsIgnored; each fails without its part.

## Addendum (2026-12-02, 06:41 IST): keyboard bar Undo and Redo in the commit message box (row 150)

The commit message box is an in-memory document in an embedded editor, so it has no file editor id, and `RdUndoRedoRequest` needs one. Before this change the bar's Undo and Redo did nothing there. Ideate now follows JetBrains Client's `UndoRedoActionCustomization.getActionCallStrategy` (docs/edit-protocol-client.md 1.5): with a known file editor id, Undo and Redo send `RdUndoRedoRequest` as before; without one, `ClientSession.undo` / `redo` run `$Undo` / `$Redo` on the backend in the editor's context, the same path a shortcut takes (`undoPath` in EditSession.kt). The bar's Undo greys from the backend's `$Undo` update (`askUndo`), and Redo stays enabled on that path, because the stacks' sizes never arrive for it; a disabled `$Redo` does nothing.

## Addendum (2026-12-02, 15:15 IST): ⇧⌘F Find in Files (row 28)

Steps 1 and 2 of section 4 are done: find only, In Project scope.

**Wire forms** (seen live on 263.7307.200, project `alpha`, query "value"), answering section 4's first two [Open] items:

- `FindModel` is sent as kotlinx writes it: properties by their Kotlin names, defaults left out. The query is the private backing field `myStringToFind`. Example sent: `{"myStringToFind":"value","isMultipleFiles":true,"isProjectScope":true}`. The options are `isCaseSensitive`, `isWholeWordsOnly` and `isRegularExpressions`. `projectId` is `{"id": kernelProjectId}`, `filesToScanInitially` is `[]`.
- `VirtualFileId` is opaque: `{"serializedValue":"RErg1wOBqwcQAAAAMgEAADIBAACEN0gzogEAAAAAAAAAAAAAAAAAAA=="}`. Ideate doesn't read it and opens the file from `presentablePath` instead, which is relative to the project (`src/Main.java`).
- `SerializableTextChunk` is `{"text":"value","foregroundColorId":{"serializedValue":"<base64>"},"fontType":1,"effectType":"BOXED","effectColor":null}`. Colours are opaque serialized `ColorId`s, not values. The match has `fontType` 1 (`Font.BOLD`). The first chunk is the line number (`"2"`).
- The rest of a result looks like this: `"line":1,"navigationOffset":28,"mergedOffsets":[28],"length":5,"presentablePath":"src/Main.java","shortenPresentablePath":"Main.java","backgroundColor":null,"iconId":null,"fileLength":41`. `iconId` was null for a `.java` file.
- When nothing matches, the stream simply ends (a query for "zebrafish" in alpha, which has no such text).

**Built:**

- `compose/.../client/kernel/FindInFilesKernel.kt`:
  - `FindInFilesQuery.toFindModel()`
  - `FindInFilesRow.decode` (drops the line-number chunk)
  - `FindInFilesApi` / `FindInFilesApiDescriptor` (hand-written `findByModel` stub)
- `SearchKernel.findInFiles(query, maxUsagesCount, onResult, onEnd)`: the API is proxied on Search Everywhere's existing Fleet RPC connection (`Connected.findInFiles`).
- `ClientSession`:
  - `openFindInFiles` (starts with the editor selection as the query)
  - `closeFindInFiles`
  - `findInFiles` (limit `FIND_IN_FILES_LIMIT` = 1000)
  - `openFindResult` → `openSelected(path, offset, length)` (shares `openAt` with `open(path, line, column)`)
  - `SessionState.findInFiles`
- `FindInPath`:
  - It is no longer in `ActionMenus.UNSHOWN_ACTIONS`.
  - `rootKeys` in `ClientScreen` takes ⇧⌘F, and `runMainMenuAction` takes the Edit ▸ Find ▸ Find in Files… item.
- `ui/FindInFilesPopup.kt`:
  - It has the title and match count (`matchCountText`: "1 match in 1 file", "1000+ matches in 12+ files"), the search field with `TextToggles` (Cc / W / .*), and the scope row (In Project; Module, Directory and Scope greyed out).
  - Each row shows the line with the match bold, then the short path and line + 1.
  - Searches are debounced by 100 ms, and each new one cancels the running call.
  - ↑/↓ move the selection, Enter or a click opens the file, and Esc closes the popup.
- `FindInFilesKernelTest` covers encode, decode, the count text and the routing.

**Left:**

- File mask
- Directory, Module and Scope
- Preview
- "Load more" past 1000
- Replace and Replace All
- Open in Find Window
- Files outside the project (a `~/…` `presentablePath`) don't open, because that needs `VirtualFileId` resolved.
- The file icon is drawn from `iconId` only when the backend sends one.

## Addendum (2026-12-02, 15:17 IST): ⌘F find bar (row 26)

Steps 1 and 2 of section 3 are built: find only, no Replace.

- **Matching**: `compose/.../ui/EditorSearch.kt`. `findAll(text, FindOptions(query, matchCase, wholeWords,
  regex))` returns `FindResult.Matches(ranges)` or `FindResult.BadPattern(message)`. Plain search is
  `indexOf` with `ignoreCase`, going on after each match's end (`aa` in `aaaa` gives 2 matches); whole words
  want no Java identifier character on either side; regex is `java.util.regex` with `MULTILINE` and, unless
  Cc is on, `CASE_INSENSITIVE`, empty matches skipped. `currentIndex(ranges, caret)` is the first match at
  or after the caret, else 0. `findBarOpenQuery(selection, lastQuery)` gives the bar's first query: a
  one-line selection, else the last query. Tests: `EditorSearchTest` (9).
- **Bar**: `ui/FindBar.kt`, `FindBar(...)` and the per-tab `FindBarState` (kept in `EditorView`, one per
  file path, like the list states). Order as `SearchReplaceComponent`'s find row: `SearchTextField` with the
  SE Text tab's Cc / W / .* icons (`expui/inline/matchCase.svg`, `exactWords.svg`, `regex.svg`), the status
  ("2/4", "0 results", or the pattern error, field border and text in `Label.errorForeground`), ↑ ↓
  (`expui/general/up.svg`, `down.svg`, IntelliJ's New UI icons for `previousOccurence` / `nextOccurence`)
  and ✕. Background `Editor.SearchField.background`, 1 px `Separator.separatorColor` line below.
- **Keys**: `EditorView.performEditorAction` takes `Find` (opens the bar, selection or last query, text
  selected, field focused), `FindNext` and `FindPrevious` (⌘G / ⇧⌘G, also after the bar is closed), before
  the read-only branch. In the field: Enter / ↓ next, Shift+Enter / ↑ previous, wrapping; Esc closes and
  focuses the editor again (`refocusAfterFind`, asked after the bar left the layout; asked at once the
  request was lost). The search runs again 100 ms after the query or a toggle changes (selecting the first
  match from where the bar opened) and after document changes (keeping the selection).
- **Highlights**: the matches go into `shownHighlights` as `Highlight`s with only a background:
  `TEXT_SEARCH_RESULT_ATTRIBUTES`, the selected match `SEARCH_RESULT_ATTRIBUTES`. Only while the bar is open.
- `TextField` / `SearchTextField` gained `selectAllAtStart` and `error`.

Checked live on desktop with vcs-demo's `Main.java`: `in` gives 1/4 with all four painted; Enter, Shift+Enter,
↓, ↑ step and wrap; W gives "0 results" in red; `.*` with `Sys.*m` gives 1/1; `Sys.*m(` shows "Unclosed
group" in red; Esc closes with the match selected and ⌘G moves on to the next.

Left:
- Replace (steps 3 and 4 of section 3), the filters, Select All Occurrences, Find in Selection, history ▾,
  the phone layout and the keyboard bar entry.
- The inspections widget (⚠ ▲ ▼ at the editor's top right) still draws over the bar's right end, over ✕.
- ⌘A in the find field did not select the field's text in the live check; not looked into.
- The ✕ clear button inside the field takes the focus from the field; typing then goes to the editor.
- No scrollbar marks for the matches; a match off to the side is not scrolled into view sideways.

Follow-up (2026-12-02, 15:22 IST), row 26 review fixes:
- The field's ✕ clear icon (`SearchTextField`'s `ClearButton`, so Search Everywhere too) is no longer
  focusable: clicking it keeps the caret in the field, as IntelliJ does. Before, it took the focus and the
  next typed keys went to the editor. Test: `desktop/.../SearchFieldFocusTest`.
- The inspections widget moved from `ClientScreen` into `EditorView`'s new `topEndOverlay` slot, drawn over
  the text area under the find bar, as IntelliJ's widget lives in the editor's scroll pane below
  `SearchReplaceComponent`. It no longer covers ✕.
- A match off to the side now scrolls into view sideways (`sidewaysScrollToShow` in `EditorSearch.kt`,
  tested in `EditorSearchTest`).
- ⌘A in the find field already selected the field's text when checked again live (editor selection
  unchanged), so nothing was changed for it. The earlier failed ⌘A came after the clear icon had taken the
  focus. The agent MCP sends AWT key events, so a real keyboard's path through the macOS menu bar's
  Select All accelerator was not checked.

## Addendum (2026-12-10, 10:36 IST): what Replace sends (row 26, issue 259)

Answers section 3's open question from IntelliJ 263.7307.200's sources and the edit protocol notes, not from a live recording. **[Seen code]** unless marked.

**Replace** (`LivePreviewController.performReplace` → `FindUtil.doReplace`):

1. An undo-transparent action moves the caret to the match's end.
2. `CommandProcessor.executeCommand(project, …, name = null, group = null)` runs `document.replaceString(start, end, replacement)`.
3. The search results update and the next match is selected.

`DocumentMutatorImpl.replaceString` goes through `OptimizedTextReplacement`, which trims the common prefix and suffix. So the one document event only covers what changed:

| Text | Match | Replacement | Event: offset, oldText → newText |
|---|---|---|---|
| `fooBar` | 0..6 | `fooBaz` | 5, `r` → `z` |
| `foo bar` | 0..3 | `baz` | 0, `foo` → `baz` |
| `abc` | 0..3 | `abc` | no event |

**Replace All** (`performReplaceAll` → `FindUtil.replace(…, delegate)` → `doReplace(toPrompt = false)`):

- It collects every match that the delegate doesn't exclude, starting from 0 (the bar's model is global).
- It builds the new text, then runs one command (name null) with these steps:
  - `document.setText(newText)`;
  - the caret moves to its old offset, shifted by each replacement that ends before it;
  - the selection is removed.
- `setText` is `replaceString(0, length, text, wholeText = true)`. It is also trimmed, so the event covers the first through the last changed character, with `isWholeTextReplaced = true`.
- On the wire that is one `RdDocumentChange` with `isWholeTextReplaced = true`. The receiver applies it as prefix + newText + suffix (edit-protocol.md), the same as a range change. The flag is not part of the version hash (`VersionHashes.change`).
- Afterwards the status bar shows `FindBundle "0.occurrences.replaced"` ("{0} occurrences replaced"), through `ReplaceInProjectManager.reportNumberReplacedOccurrences`.

**On the wire** (edit-protocol-client.md: a frontend-only command is recorded and sent as `FrontendApplyPatchRequest` = `RdApplyPatchRequest(patch)`):

- A command with no name travels as `RdCommandName("#")` at start and finish, group null, not transparent.
- The patch is `[cmd start "#", RdCaretStateSnapshot(wrap=true), RdDocumentChange, RdCaretStateSnapshot(wrap=false), cmd finish "#"]`. **[Inferred]** from the typing patches' shape.
- Whether a transparent marker follows a command whose patch is already sent: **[Open]**, check live.

**Replacement text** (`FindManagerBase.getStringToReplace`):

- With .* on, `RegExReplacementBuilder` builds it. It handles `$0`–`$9`, `${name}`, the escapes `\n \r \t \b \f \xhh`, and the case escapes `\l \u \L \U \E`. A bad template throws IllegalArgumentException, which becomes "Invalid replacement string" (`find.replace.invalid.replacement.string.title`).
- Then Preserve Case: registry `ide.find.word.based.preserve.case=true` picks `PreserveCaseUtil.applyCase(found, replacement)` (word by word), not `replaceWithCaseRespect`.
- Test cases to port: `PreserveCaseUtilTest` (applyCase) and `FindManagerTest.doTestRegexpReplace` (e.g. `SOMETHING`, find `ome`, `\l$0` → `SoMETHING`).

**Split for the build:**

- (a) qwen: `ui/EditorReplace.kt`, a port of the replacement rules, the trimming and Replace All's text and caret, plus `EditSession.replace` sending the patch above. Test-first.
- (b) ui: the replace row (⌘R, Replace, Replace All, Exclude, Aa), checked live, which also settles the marker question.

## Addendum (2026-12-23, 15:15 IST): the replace row (issue 259, part 1)

Section 3's step 3 is built. Measured in JetBrains Client 263.7307.200 with the inspector before building
(`SearchReplaceComponent`, 840 × 68 with the replace row, 34 without it):

| Part | JetBrains Client | Ideate |
|---|---|---|
| chevron before the fields | 26 × 24, "Hide Replace Field" / "Show Replace Field" | the same |
| replace field | under the search field, as wide; history, New Line, Aa | the same without New Line |
| Replace, Replace All, Exclude | painted 68, 81 and 68 wide, 24 high, 6 apart, font 11, grey without matches | the same |
| a bar narrower than 440 | not measured | the buttons are in a row of their own under the field |

How it works:

- ⌘R opens the bar with the row and ⌘F hides the row again (`SwitchToReplace`, `SwitchToFind`). In a read-only
  file there is no chevron and ⌘R opens the find bar.
- Tab goes from the search field to the replace field and Shift+Tab back. Enter in the replace field replaces.
- **Replace** (`EditorView.replaceCurrent`): the caret to the match's end, one change, then the next match from
  the end of the replacement. **Replace All** (`replaceEvery`): one change over the whole text, without the
  excluded matches. **Exclude** strikes the match out and goes on; the button says Include on an excluded one.
  `movedRanges` moves the excluded ranges when the text changes, as IntelliJ's RangeMarkers do.
- A bad template (`$9` with no such group) shows the dialog "Replace Error".

Checked live against a 263.7307.200 backend: `local` → `remote` in a file with 5 matches: Replace, Exclude, Replace
All, then ⌘Z twice. The backend's Structure window followed each change, and each ⌘Z took back one step. So
no transparent marker is needed after the request; the open question of the 2026-12-10 addendum is closed.

Different from JetBrains Client: Replace with no match selected (after a click in the text) selects the next
match and replaces it on the second press; IntelliJ remembers its last match and replaces that.

Left for part 2: the filter and ⋮ menus, Search in Selection, Select All Occurrences, New Line in the fields,
the marks at the right edge, the replacement preview, "n occurrences replaced" in the status bar.

## Addendum (2026-12-23, 15:45 IST): the filter and ⋮ menus (issue 259, part 2)

After the status come four buttons of 26 × 24, as measured for part 1: up, down, filter, more.

| Part | JetBrains Client | Ideate |
|---|---|---|
| status | 77 × 22 (the room of "9888 results"), font 11, grey, centred | the same |
| filter button | `expui/general/filter.svg`, with the live dot when a filter is on | the same |
| filter menu | Search In Selection; heading "Search Scope"; Anywhere, In Comments, In String Literals, Except Comments, Except String Literals, Except Comments and String Literals | the same, without the shortcut |
| ⋮ menu | Open Results in Find Window; heading "Multiple Cursors"; Select All Occurrences; Scroll to Results During Typing | the same; the first two actions are grey |
| marks at the right edge | every match but the selected one, in `TEXT_SEARCH_RESULT_ATTRIBUTES`' stripe color | the same |
| a bar narrower than 440 | not measured | the status and its buttons are in a row under the search field |

How it works:

- **Search Scope** (`matchesInScope` in EditorSearch.kt): the comments and the string literals are the
  backend's highlighters with those keys (`EditorFile.comments`, `EditorFile.strings`), with neighbours joined,
  because a string with an escape comes as three. A file that isn't highlighted yet has none of either.
- **Search In Selection** (`FindBarState.inSelection`): the editor's selection is the scope and stays, so the
  current match is kept apart (`scopedMatch`), as IntelliJ's `SearchResults.myCursor`. Replace and Replace All
  put the selection back round the changed text. With nothing selected the status says "No selection".
- ⌘R with several lines selected opens the bar with an empty query and Search In Selection on
  (`FindUtil.configureFindModel`).
- A menu can have headings now (`MenuHeading`, drawn by `GroupHeaderSeparator`); toolbars show a separator.

Checked live against a 263.7307.200 backend on macOS: two lines selected and ⌘R (3 of the 5 matches), In String
Literals (1), Replace, Replace All (the line outside the selection kept its text), ⌘Z twice, "No selection",
Search In Selection off (5), and a new query with Scroll to Results During Typing off (the caret stays).
Not checked live: the Except scopes and the narrow bar (both have tests), and a phone.

Open: several cursors and Select All Occurrences are issue 585; New Line, the replacement preview, the status text
after Replace All, the menus' shortcuts and saving the scroll setting are issue 586; Open Results in Find Window
comes with the Find window (issue 258).

## Addendum (2026-12-23, 15:58 IST): Find in Files: file mask, filter, Module and Directory (issue 258)

Step 3 of section 4. Sizes from the inspector (`FindPopupPanel`, JetBrains Client 263.7307.200): title row 42 high,
the mask's combo box 85 × 34 and the scope's 300 × 34, both with their border's 3 on each side.

**Sent in the `FindModel`**, on top of the 2026-12-02 form:

| Choice | Fields |
|---|---|
| In Project | `"isProjectScope":true` |
| Module `app` | `"isProjectScope":false,"moduleName":"app"` |
| Directory `/p/src` | `"isProjectScope":false,"directoryName":"/p/src"`, and `"isWithSubdirectories":false` when not recursive |
| File mask | `"fileFilter":"*.kt"` |
| Filter | `"searchContext":"IN_COMMENTS"` (the enum's names; left out for Anywhere, which is `ANY`) |

- `isProjectScope` is true by default in `FindModel`, so the other scopes send `false`.
- **A folder that isn't there must not be searched.** `FindInProjectUtil.getScopeFromModel` then falls through to
  all files. `SearchKernel.findInFiles` asks `checkDirectoryExists(findModel)` first and the popup says "Directory
  is not found".
- The modules are the first event of `ModuleStateApi.getModulesUpdateEvents(projectId)`:
  `{"type":"…ModulesAddedEvent","moduleNames":["app"]}`. The popup asks each time it opens, so a module added while
  it is open is missing until the next time.
- An empty mask, or one with `;`, is told and nothing is searched (`fileMaskProblem`).
- Directory starts with the selected file's folder. The mask and the filter are kept for the next popup of the run.

Checked live against a 263.7307.200 backend on macOS: each scope, a folder that isn't there, `*.kt` in a project
without Kotlin files, In Comments (1 of 5 matches). Not checked live: a project with several modules, the recursive
button, a phone.

Different from JetBrains Client: the masks in the list are fixed (IntelliJ puts the project's languages first and
adds what was typed), and Directory has no list of recent folders and no browse button.

Left: Scope, the preview, Replace in Files, Open in Find Window, files outside the project.

## Addendum (2026-12-23, 16:45 IST): Replace in Files (issue 258)

⇧⌘R, or ⇧⌘R in the open Find popup; ⇧⌘F goes back. Sizes from the inspector (`FindPopupPanel`, JetBrains Client
263.7307.200, 719 wide):

| Part | Size |
|---|---|
| Title row, find row, replace row, scope row | 42, 40, 40, 42 high |
| List | 238 high, rows of 24; one row per match, not per line as in Find |
| Bottom row | 44 high; Replace All 102 × 34, Replace 83 × 34, 6 apart |

**Who replaces.** As in JetBrains Client:

| Button | Who | How |
|---|---|---|
| Replace (Enter) | the client | the match's own document, through the editor (D48) |
| Replace All (⇧⌥Enter) | the backend | `FindInFilesApi.performFindAllOrReplaceAll(findModel, openInNewTab, projectId)` with `"isReplaceState":true,"myStringToReplace":"tiger9","isPromptOnReplace":false` |

- Replace All asks first when the matches are in more than one file: "Replace 6 occurrences of 'zebra' across 3 files
  with 'tiger9'?" The backend searches again, so it never uses old positions, and makes one command of it.
- Replace looks at the text again before it changes anything: a match must still start at the same offset, on the same
  line, with the same length. "foo foo" with the second one chosen changes the second one. A moved match is told.
- **A read-only file.** Replace asks `VfsModel.findFile` for `isWritable` first and says "Locked.java is read-only;
  nothing was replaced". It has to ask: the backend answers a patch for a read-only file with success and doesn't
  apply it (issue 595). With Replace All the backend shows its own Clear Read-Only Status dialog; Cancel replaces
  nothing in any file.
- **Undo.** One Undo takes back a whole Replace All, also in files that aren't open. The answer to Undo is one patch
  with the changes of every document; Ideate gave it only to the editor that asked, so another open tab kept the
  replaced text (issue 598, fixed here).
- The count in the title is that of the search and doesn't go down after a Replace, as in the client.

Checked live against a 263.7307.200 backend on macOS: Replace by key and by mouse, two matches in one line, a file that
was open and one that wasn't, the read-only file with both buttons, Replace All with one Undo (three files, one of them
not open), a regular expression with a group that isn't there ("No group 9"), ⇧⌘R in the Find popup. Not checked live:
a file changed after the search (it has a test), a narrow window, a phone.

Known limit: the modules are read when the popup opens. A module removed before Replace All could make the backend use
the whole project.

Left: Scope, the preview, Open in Find Window, several rows at once ("Replace N Occurrences"), files outside the
project.

## Addendum, 2026-12-23 17:06 IST: edits in a read-only file (issue 595)

Ideate changed its own text first and sent the change; for a read-only file the backend didn't take it, so the editor
showed text the file doesn't have.

**Where the wrong "success" comes from.** `BackendApplyPatchRequestProcessor.applyClientPatch` checks the versions
twice (263.7307.200, decompiled):

| Check | When it fails |
|---|---|
| `patch.expectedItemVersions`, before applying | the request is answered with "retry" |
| `patch.updatedItemVersions`, after applying | only `error("Post-apply patch validation failed: …")` in the backend's log; the answer is still success |

So success means "the backend started from the same versions", not "the document took the change". By this code any
patch the document doesn't take looks like success, whatever the reason; read-only is the one case seen.

**What JetBrains Client does.** `EditorModificationUtil.requestWriting` runs before an edit. In the client the file's
flag is `RdFileProperties.isWritable` (`ThinClientVirtualFile`), kept up to date by `VfsModel.updates`.
`ThinClientRequestWriteAccessProvider` refuses the edit when it is false and calls
`UserPermissionModel.requestWriting(fileIds)`, once at a time per list of files. The backend's
`WritingRequestProtocolListener` answers that with `ReadonlyStatusHandler.ensureFilesWritable`: the Clear Read-Only
Status dialog. The editor shows the hint "File is read-only".

**What Ideate does.** The same, in `EditSession.edit`, which every local change goes through: typing, Enter, Backspace,
Delete, paste, duplicate, delete, start and split a line, a completion item, Replace and Replace All of the find bar.
Undo and Redo are made by the backend, which asks by itself. A file whose flag isn't known yet is asked for with
`VfsModel.findFile` when its editor opens, and counts as writable until the answer.

The hint (`HintUtil.createInformationLabel`, `HintHint.Status.Info`): tooltip background and border, insets 12, 12, 14,
12, bold label text, above the caret's line at the caret; any key except a modifier, a change of the caret or text and
scrolling close it. These values are from the sources. In JetBrains Client only the dialog could be seen, not the hint
(its window had no focus), so the hint isn't compared with it.

Checked live on macOS: typing and Backspace in a read-only file (one dialog for two keys, text unchanged), Cancel, OK
and typing on, Replace All of the find bar, a file made read-only with the status bar's lock while open, then Undo (the
backend asks, text unchanged). After that Undo the backend's caret is at the change and Ideate's isn't (issue 600).
A file changed with `chmod` outside the backend wasn't noticed within 6 seconds. With a test only: paste and the other
edits. Not checked: a file inside a jar, a phone.

## Addendum (2026-12-23, 17:27 IST): Find in Files: preview, Scope, Open in Find Window (issue 258)

**Preview.** Under the list, for the selected match. A file with a tab shows its open document; any other file is read
with `VfsModel.findFile` and `getContent(fileId)`, which needs no editor in the backend. Limits: 2,500,000 bytes, 10 s,
UTF-8. Colours come from Ideate's own Java and Kotlin lexers; other languages are plain. A click selects, Enter or a
double-click opens. Measured in JetBrains Client 263.7307.200 (dialog 719 × 943): list 238, preview title 37, preview
455, bottom row 44, Open in Find Window 164 × 34. A window with less than 140 left for the preview shows the list alone,
and there a click opens.

**Scope.** The list is the backend's: `ScopeModelApi.createModelAndSubscribe(projectId, modelId, "FIND", null)`. The
search gets `"isCustomScope":true,"customScopeName":"Current File","customScopeId":"…"`. For an id it doesn't know the
backend searches all files, so a scope that disappeared stops the search ("The scope is not there any more"). Scopes
that ask something first are left out.

**Open in Find Window** (⌘⏎ / Ctrl+Enter): `performFindAllOrReplaceAll(findModel, openInNewTab, projectId)`. In replace
mode the model has no `isPromptOnReplace:false`, so nothing is replaced until Replace or Replace All in the Find window.
Section 4's "greyed out until backend-drawn tool windows exist" no longer holds: Ideate shows the backend's window.

- The backend registers Find with the first search and sets it Active. Ideate looked for the window only among those
  with a stripe button, and Find is under ⋯, so nothing opened. Every window under ⋯ had this fault, and after a main
  menu item Ideate also called such a window not supported. Both now look at all available windows.

Checked live against a 263.7307.200 backend on macOS: the preview of an open and of a closed file, Current File (1 of 7
matches), Open in Find Window by button and by key, in a new tab, and in replace mode with the files unchanged. Not
checked live: a double-click, a window too low for the preview, a phone, a scope that disappears, a main menu item that
opens a window under ⋯.

Left: issue 609 (the rest of the popup) and issue 608 (the Find window's own preview shows no text).

### Addendum 2026-12-24 10:45 IST: the Find window's preview (issue 608)

The Find window's preview (`UsagePreviewPanel`) comes as a `BeEditorImpl` in the window's Lux panel, with a text control of kind `Preview`. Its bounds cover the whole editor; the backend's own drawing below has the line numbers, but never the text.

| The file | Before | Now |
|---|---|---|
| has a tab | The control was left alone: the backend's line numbers, no text | The tab's text, with the preview's own marked usages |
| has no tab | Drawn as the commit message box: text, no line numbers, no caret line | Its own edit session, drawn like the preview in the Find in Files popup |
| gets a tab while it is previewed | | Changes to the tab's text; the mark stays |
| loses its tab while it is previewed | | Gets its own edit session back |

- The marked usages are the highlighters with `SEARCH_RESULT_ATTRIBUTES` in the control's own markup, kept apart as for a diff side (`DiffMarks.source`). As in `UsagePreviewPanel.highlight`, all are marked and the caret goes to the end of the first, with its line in the middle.
- A file's path can come after its preview: first `document-92651`, then the real one. `publishPreviews` follows it.
- A tab opened over a preview loads the text that is there already. That counted as an insertion at 0 and moved every mark past the end of the text; the same text moves nothing now.
- Left: the preview is read-only, in JetBrains Client it can be typed in (issue 609, together with the popup's preview). The look wasn't compared in JetBrains Client: "Open in Find Window" pressed through the inspector does nothing there.

## Addendum (2026-12-24, 20:18 IST): Find in Files: a file directly in the project's folder (issue 730)

- **What the backend sends:** a row's `presentablePath` is `src/Main.java` for a file below the project's folder, but `~/demo/notes.md` for one directly in it or outside the project. Ideate took both as a path below the folder, so the preview said "This file can't be shown" and Enter opened nothing.
- **Now:** the file comes from the row's `fileId` through `VfsModel.findFile`, as JetBrains Client does it, for the preview, for opening and for Replace (`ClientSession.findResultPath`, `FindResultFileTest`).
- **Checked live** on the desktop: preview and Enter for `notes.md`. Replace only in the test.

## Addendum (2026-12-24, 23:55 IST): the find bar's menu shortcuts and "n occurrences replaced" (issue 586, first part)

| What | Now | IntelliJ's class |
|---|---|---|
| Search In Selection, find only | ⌃⌥E (`ToggleFindInSelection`) | `ToggleFindInSelectionAction.getShortcut` |
| Search In Selection, with the replace row | ⌘R (`Replace`) | the same |
| Search In Selection, Emacs keymap or one that extends it | no shortcut | `KeymapUtil.isEmacsKeymap` |
| Open Results in Find Window (still grey) | ⌥F7 (`FindUsages`) | `FindAllAction.getShortcut` |
| Status bar after Replace All | "5 occurrences replaced" | `ReplaceInProjectManager.reportNumberReplacedOccurrences` |

- The shortcut shown for Search In Selection also works while the bar has the focus. ⌘R in the open replace row
  switches Search In Selection; with find only it does not.
- Edit > Search In Selection and Edit > Find > Search In Selection are on while the bar is open
  (`ToggleFindInSelectionAction.update`). Find Action still shows it grey.
- The count leaves out excluded matches, and comes also when the replacement is the text that was there.
- Checked live on the desktop with the macOS keymap; the Emacs keymap only in the test (`FindBarActionsTest`).
- Left in issue 586: Replace with no match selected, saving Scroll to Results During Typing, the New Line button, the
  shortcut in the empty field's "Search in selection" hint, the preview of the replacement.

## Addendum (2026-12-25, 00:21 IST): Replace with the caret elsewhere (issue 586, second part)

| Case | Before | Now, as `SearchResults` |
|---|---|---|
| "1/3" shown, a click puts the caret elsewhere | "3 results", Replace only selected the next match | still "1/3", Replace replaces the first match |
| The caret comes into a match or to its edge | not current unless selected exactly | it is the current one, e.g. "2/3" (`caretPositionChanged`) |
| The text changes | the current match was lost | the match that touches the old one, else the next from the caret, else the first (`updateCursor`) |

- `FindBarState.current` is IntelliJ's `myCursor`. Replace and Exclude act on it; Find Next still starts from the caret.
- IntelliJ also removes the selection when the caret comes to a match; Ideate leaves it.
- Left in issue 586: saving Scroll to Results During Typing, the New Line button, the shortcut in the empty field's
  "Search in selection" hint, the preview of the replacement.

## Addendum (2026-12-25, 00:26 IST): Scroll to Results During Typing is kept (issue 586, third part)

- It starts as JetBrains Client stored it: `SCROLL_TO_RESULTS_DURING_TYPING` of the component `FindSettings` in
  `options/find.xml`, on when it isn't there. A choice made in Ideate goes to `ui-choices.properties`, e.g.
  `SCROLL_TO_RESULTS_DURING_TYPING=false` (D24).
- The main menu's row comes from the backend and would switch the backend's setting. With an editor on screen it is
  Ideate's own item now, with its tick (`EditorView.withLocalClipboard`).

## Addendum (2026-12-25, 00:39 IST): New Line and the empty field's text (issue 586, fourth part)

Measured in JetBrains Client 263.7307.200 with the inspector before building (`SearchTextArea` in
`SearchReplaceComponent`; heights without its border of 3 above and below):

| Part | JetBrains Client | Ideate |
|---|---|---|
| New Line button | 22 × 22, `expui/inline/newLine.svg`, right after ✕, 8 before Cc or Aa, in both fields | the same |
| Cc, W, .* | 22 wide, 4 apart | the same; they had no gap before |
| field with 1, 2, 3 lines | 28, 43, 60 high; lines 17 apart; more lines scroll (`ide.find.max.rows` 3) | the same; compact mode starts at 24 (JetBrains Client's compact mode not measured) |
| icons with several lines | on the first line; Replace, Replace All and Exclude stay in place | the same |

How it works:

- The button and ⇧⌘Enter (Ctrl+Shift+Enter elsewhere, `getNewLineKeystroke`) put a line break in place of the field's
  selection. Enter still finds the next match. A search with a line break matches over the line's end.
- `TextField(newLines = true)` is a one-line field until its text has a line break. The terminal's bar, Find in Files
  and Search Everywhere don't have it.
- The empty search field's text (`searchHint`, `EditorSearchSession.getEmptyText`): `Search`; with toggles on, the first
  two, e.g. `match case and regex`; with Search In Selection `Search in selection only`, and with several lines selected
  `Search in selection. ⌃⌥E to search for selected text` (⌘R while the replace row is open).

Different from JetBrains Client: a long line in a search that also has a line break wraps; IntelliJ's scrolls sideways.

Left in issue 586: the replacement preview, and New Line in Find in Files' fields (`FindPopupPanel` has it too).

## Addendum (2026-12-25, 00:55 IST): the replacement's preview, and New Line in Find in Files (issue 586, last part)

With the replace row open and Regex on, a balloon under the current match shows what it would become
(`LivePreview.showReplacementPreview`). Example: search `(val)ue`, replace `$1_new`: the balloon has `val_new`.

| Replace field | Balloon |
|---|---|
| `$1_new` | `val_new` |
| `plain` | none: the result is the field's own text (`ide.find.show.replacement.hint.for.simple.regexp` is off) |
| empty | none, for the same reason |
| `\l` (makes an empty text) | `<empty string>` in the UI font |
| `$2` (no such group) | none |

Measured in JetBrains Client 263.7307.200 with the inspector before building, without its shadow:

| Case | Text | Balloon with its pointer | Ideate |
|---|---|---|---|
| one line, `val_new` | 55 × 30, baseline 20 | 81 × 60 | the same |
| two lines, `val` and `    new one` | 86 × 48, lines 18 apart | 112 × 78 | the same |
| `<empty string>` | 95 × 17 | 121 × 47 | the same |

- The pointer is 10 high and 14 wide, the corners 4. Its tip is halfway between the x of the match's start and end, at
  the bottom of the match's last line. Colour `IdeTooltipManager.GRAPHITE_COLOR` (100, 100, 100, 230), text gray 200 in
  a dark theme and 240 in a light one.
- It is there while the match's start is in view (`SearchResults.insideVisibleArea`), and only for a search that is up
  to date with the text and the options (`FindBarState.resultIn`, `searched`).
- At most 500 characters, a tab as 4 spaces (`UsagePreviewPanel.createPreviewHtml`).
- Different from JetBrains Client: no soft shadow round it, as with the breakpoint's balloon (`dialogBalloon`).

Find in Files and Replace in Files have New Line in both fields (`FindPopupPanel` uses `SearchTextArea` too): the button
and ⇧⌘Enter, which opened the Find window before. A match over a line's end is found, shown and replaced.

## Addendum (2026-12-25, 01:17 IST): the balloon's shadow

The missing soft shadow round the replacement preview is issue 788.

## Addendum (2026-12-25, 06:07 IST): Find in Files: recent folders and masks; the find bar's results in the Find window (issue 609, first part)

Measured in JetBrains Client 263.7307.200, dark theme:

| Part | JetBrains Client | Ideate |
|---|---|---|
| Folder list | newest first, at most 8 rows visible; rows 24 high, text at 16, 8 above and below; the selected row blue, 8 from the sides; as wide as the longest path + 56 | the same, but the longest path + 32 |
| Where it opens | under the field, its text in line with the field's | the same |
| An empty folder in the list | kept, a blank row | left out |
| Mask list | the last used first, then the languages' masks | the same |
| For the next opening | the scope, the folder and the mask's tick stay | the folder and the tick stay; the scope starts with In Project |
| No search text, but a mask | lists the first line of each matching file | searches nothing yet (issue 609, next part) |
| Find bar ⋮, "Open Results in Find Window" (⌥F7) | tab "Occurrences of 'names'", target "… in File 'Renderers.java'"; the bar stays open | the same, but the target ends in "with mask 'Renderers.java'" |

- **Where they are kept:** folders in the project's workspace file, component `FindInProjectRecents`, as `FindInProjectSettingsBase` does it (at most 300, the newest last). Everything else in that file stays, and a file that can't be read is left alone. Masks are in Ideate's own search settings, as JetBrains Client keeps them for all projects.
- **Limit:** a folder that JetBrains Client saved with a path macro (`$PROJECT_DIR$/…`, `$USER_HOME$/…`) isn't offered, since those macros stand for folders on this device.
- **One file as a scope:** the backend's search has no such scope, so Ideate searches the file's folder, not its subfolders, with the file's name as the mask. That is where the title's "with mask" comes from.
- **The Module and Scope lists** are the same plain list now, instead of a menu with check marks.

Checked live on macOS: all four lists, choosing by click and by key, Escape (first the list, then the popup), folders still there after a restart, ⌥F7 with 2 results in one file. Not checked: a phone or tablet, a workspace file written by JetBrains Client with macros (in a test only).

## Addendum (2026-12-25, 06:28 IST): Find in Files: a window of its own with a pin, every match marked (issue 609, second part)

Measured in JetBrains Client 263.7307.200, main window 1400 × 1000:

| Part | JetBrains Client | Ideate |
|---|---|---|
| Window | undecorated, moved by its title, resized at its edges; opens in the middle, 115 below the main window's top (135 with the navigation bar); size and place kept per project | the same on the desktop, always 115; on Android a layer inside the window, as before |
| First size | 649 × 837 to 721 × 945, from the width of its fields | 721 × 945 |
| Smallest size | 649 × 243 | the same |
| Title row | 42 high; filter and pin 22 × 22, 28 apart | the same |
| Pin | kept for all projects; pinned, the popup stays when a match is opened and when the main window is used | the same; no pin on Android (D60) |
| Closes, pinned or not | Escape, Open in Find Window, Replace All | the same |
| ⇧⌘F in the main window while it is pinned | the same window, with the selection as the new query, or an empty field | the same |
| Another app gets the focus | stays open, pinned or not | the same |
| List and preview | a divider at a third of the height; without a match only the list | the same; a moved divider isn't kept for the next popup |
| Without rows | "Type search query to find in files" or "Nothing found" in the middle | the same; on Android "Nothing found" under the fields |
| A line with several matches | one row; the preview marks all of them, the caret after the first | the same |
| A file mask and no text | lists the first line of each matching file; not when replacing | the same |
| Find bar ⋮, "Open Results in Find Window" | "… in File 'Renderers.java'" | the same |
| Folder list | as wide as the longest path + 56 | the same |

- **One file as a scope:** the backend's list of scopes has "Current File", its selected editor's file. Ideate asks for the list again for each search. When the scope isn't there, it searches the file's folder with the name as the mask, as before; a comma or a leading "!" in the name becomes "?" there, since a mask gives them a meaning.
- **Encoding:** the preview's text is the backend's document, so a file in ISO-8859-1 is right.
- **Colours** of a file without a tab: Java and Kotlin only (issue 836). The backend sends none.

Checked live on macOS: pin, moving, opening a match, a new query from the main window, Escape, the mask without text, the folder list, the title in the Find window, a file in ISO-8859-1. In tests only: closing with a click into the main window, and staying open for another app, because the test windows never get the real focus.

## Addendum (2026-12-25, 06:49 IST): Find in Files: several rows, "Replace N Occurrences" (issue 609, third part)

Measured in JetBrains Client 263.7307.200 with two small files; the counts and texts from `FindPopupPanel` and `UsagePreviewPanel`:

| Part | JetBrains Client | Ideate |
|---|---|---|
| Choosing rows | drag; Shift+click for a range; ⌘+click or Ctrl+click one by one; an arrow key goes back to one row | the same with a mouse; a finger chooses one row |
| Button | "Replace", "Replace 2 Occurrences"; off without a chosen row | the same |
| Preview, rows of one file | all of them marked, the caret at the first | the same |
| Preview, rows of several files | "Several files selected." and in grey "Select occurrences from one file to preview.", in the middle, no title | the same |
| Two rows of one file | both replaced; one Undo brings both back | the same |
| Rows of two files | both rows leave the list, one file is changed, no message | both files are changed, each with its own Undo (D48) |
| Afterwards | the row at the first chosen one's place is chosen | the same |
| Enter or double click with several rows | opens the last one | Enter the same; a double click opens the clicked row |

- **Order:** the files from the last to the first, and in a file the matches from the last to the first, so none moves another. A file's matches are one command.
- **A file changed since the search:** if one of its chosen matches isn't at its place any more, none in that file is replaced.
- **What wasn't replaced** stays in the list and stays chosen; the line below says "38 of 40 occurrences replaced." and why.
- **Tabs:** files that aren't open open behind the current tab.
- **Connection lost:** files done before stay changed. Ideate waits at the current file and goes on once the connection is back. If that file's answer never comes, it doesn't start the others.
- **Clicks:** the first click of a double click chooses its row at once, so a ⌘+click right after it adds to that row.

Checked live on macOS: a range by dragging and with Shift+click, ⌘+click, two matches of one line, their Undo, 40 rows in 40 files with two files changed since the search (38 replaced, about 8 s, the current tab stayed), and 40 files with the connection cut for 6 s in the middle: all 40 replaced, each once. In tests only: an answer that never comes. Ideate has no limit on open tabs, so none is closed.

## Addendum 2026-12-25 08:37 IST: the Find window's preview can be typed into (issue 827)

- The preview and the file's tab share one edit session, each with its own caret. Without a tab the preview alone holds it, and a tab opened later has the preview's Undo history.
- The session ends when no editor uses it and the backend has confirmed every letter, so choosing another usage or closing the Find tab right after typing loses nothing. With the connection cut, the text is kept by its path as in a tab.
- Checked live with a connection delayed by 0.15 s each way: typing with and without a tab, Enter, Tab, Undo, ⌘S (saves the file without a tab), closing the tab and the Find tab, typing while the connection was cut. Escape goes back to the editor. A read-only file asks "Clear Read-Only Status", as in a tab.
- Not checked live: the merge window after a restarted backend; tests cover that the preview's text is handed over for it.
- Left: the popup's preview is read-only.

## Addendum 2026-12-25 09:26 IST: the preview in Find in Files and Replace in Files can be typed into (issue 827)

- The popup's preview is an editor of the client's own, without a tab, as in JetBrains Client. It shares one edit session with the file's tab if there is one, and has the backend's colours and marks.
- **The matches move with the typed text**, in the list and in the preview. "Replace" waits for the typed letters first and checks the place again; a letter typed while it runs moves the remaining matches afterwards. The text a row shows stays that of the search.
- **"Replace" opens no tab** for the file in the preview (D48). The change isn't on disk until the file is saved, in the same cases as text typed there.
- **Keys:** Enter, Tab and Undo belong to the text, Escape closes the popup, ⌘Enter opens the Find window. ⌘S does nothing while the popup is open, as in JetBrains Client; after Escape it saves the file, also without a tab.
- A preview opened just before a caret move or a letter could lose the backend's answer about its version, and the next change was refused. The answer now goes under the waiting change.
- Checked live with a connection delayed by 0.15 s each way: typing and "Replace" right after it with and without a tab, Enter, Tab, Undo, letters typed while the connection was cut followed by Escape (there after the reconnect and saved), a match at line 2903 of a Java file, ⌘Enter. A read-only file asks "Clear Read-Only Status"; the popup comes back after it.
- After a cut the backend saves by itself and takes the spaces off a line that has nothing else, so a new line's indent can be gone. The same happens in a tab.
- Not checked live: the popup open while the backend restarts; typing by touch.

## Addendum (2026-12-25, 11:38 IST): Go To ▸ Test is shown (`#878`)

A click or tap on a row of a chooser popup now chooses it (docs/lux-protocol.md, "Chooser popups"), so `GotoTest` left
`UNSHOWN_ACTIONS`. Live on macOS: ⇧⌘T in a class without a test, one click on "Create New Test…" opened the backend's
dialog "No Test Roots Found", which was cancelled. Not tried: a list with several tests, a device. Tests:
`ChooserPopupTest`.

## Addendum 2026-12-25 10:35 IST: "…" beside the folder and the scope in Find in Files (issue 826)

- **Directory "…"** opens the backend's Select Path dialog at the folder of the field. OK puts the chosen folder into the field; after OK and Cancel the field has the focus.
- **Scope "…"** opens the backend's Scopes dialog. A scope made there is chosen and searched at once.
- **Scopes that ask first**, e.g. Class Hierarchy, are in the list now. Choosing one opens the backend's question ("Choose Base Class of the Hierarchy to Search In"), and the search waits for the answer.
- The popup is hidden while such a dialog is open and comes back after it, also when it isn't pinned.
- Sizes from JetBrains Client: the button 28 × 28, 6 beside the combo box; the folder's combo box 262 wide, the scope's 294; the recursive button 8 after "…".
- Checked live in Ideate on macOS: a chosen folder, Cancel in the folder dialog, a new scope `file:src//*`, Class Hierarchy of `Main` (3 matches, all in `Main.java`).
- Compared with JetBrains Client (measured 11:55 with its window in front):

| Case | JetBrains Client | Ideate |
|---|---|---|
| While a dialog is open | the popup stays visible under it and answers nothing | the popup is hidden |
| Folder, OK or Cancel | focus in the folder field | the same |
| Scopes, OK or Cancel | focus where it was before, e.g. in the search field | the same |
| Scopes, OK without a change | the scope selected in the dialog is chosen | the same |

- **A click on a scope's tab** no longer takes the focus. It stays in the search or the replace field; from anywhere else, e.g. the folder field, it goes to the search field (`FindPopupPanel.updateScopeDetailsPanel`).
- The backend shows these dialogs only for a client window that has the focus.
- Left: matches in files outside the project.

## Addendum 2026-12-27 17:40 IST: Ctrl+Shift+F and Ctrl+Shift+R in the preview of Find in Files (issue 898)

- With the caret in the preview, the shortcuts of Find in Files and Replace in Files now switch the open popup, as they do from its fields. `FindUIHelper.registerAction` has both for the whole popup.
- Text selected in the preview becomes the text to search for (`FindUtil.initStringToFindWithSelection`), up to 9,999 characters. With Regex on, its special characters are escaped (`StringUtil.escapeToRegexp`).

| Selected in the preview | Regex | Search field after the shortcut |
|---|---|---|
| nothing | on or off | unchanged, e.g. `println` |
| `a.b(c)` | off | `a.b(c)` |
| `a.b(c)` | on | `a\.b\(c\)` |

- A shortcut's second stroke still goes to the editor when that took the first.
- Checked on the Mac: `println` stayed without a selection; with `field1` selected in the preview, Replace in Files opened with `field1`.
- Left: a drag in a preview without the focus selects in the main editor's file (issue 942).

## Addendum 2026-12-27 17:59 IST: a drag gives the editor the focus (issue 942)

- A drag over text with the mouse now gives that editor the focus before it selects, as a click does (`EditorImpl.MyMouseAdapter`). Dragging a rectangle or over the line numbers did so already.
- Before, with the focus in the search field of Find in Files, a drag in the preview selected in the main editor's file: caret moves go to the embedded editor with the focus, else to the selected tab.

## Addendum 2026-12-27 18:42 IST: Find in Files in a low window (part of issue 943)

- In a low window, e.g. 900 x 430 dp, the list of results now gives way, so the preview's end and the buttons (Replace, Replace All, Open in Find Window) are always seen. Before, the list took 60% of the window's height whatever the fields above it needed.
- Left: on a tablet in desktop mode, Android tells only the focused window about the soft keyboard. That is the popup, so the main window keeps its full height and the buttons are still under the keyboard.

## Addendum 2026-12-28 03:46 IST: Find in Files outside the project (issue 893)

- The scope All Places also searches the libraries. A custom scope does so when its `isSearchInLibraries()` says yes (`FindInProjectTask`).
- Its matches open, e.g. `public interface Shape` in the JDK's `java/awt/Shape.java`: the tab comes up at line 78 with the match selected, and the preview shows the file with its path. Earlier parts of this plan list files outside the project as left; that is done for this scope.
- New: a row has the background the backend sends for its file (`FindInFilesResult.backgroundColor`), which is yellow for a file outside the project. The selection is drawn over it.
- Replace in Files there: Replace All brings IntelliJ's question "Non-Project Files Protection", and Cancel leaves every file unchanged. Replace for one match changes a plain file outside the project without that question (issue 980); one in a zip of sources is refused as read-only.
- Not tried: the scope Scratches and Consoles.

## Addendum 2026-12-28 03:59 IST: Replace in Files asks before it changes a file outside the project (issue 980)

What the backend does with a change of a file outside the project, e.g. one in a library folder:

| Request | IntelliJ's question "Non-Project Files Protection" |
|---|---|
| `RdTypeKeyRequest` (a typed letter), `RdCallEditorActionRequest` (Enter, Backspace, Delete) | asked; Cancel takes the edit back |
| `FindInFilesApi.performFindAllOrReplaceAll` (Replace All) | asked; Cancel leaves every file as it was |
| `RdApplyPatchRequest` | not asked: the file is changed |

- Replace for the chosen matches went as `RdApplyPatchRequest`, so it wrote without a question. IntelliJ asks in `ReplaceInProjectManager.ensureUsagesWritable`.
- Now, for a file whose row has a background or that isn't under the project's folder, one character of the first match goes with the backend's own `EditorDelete`. Once that is confirmed, the rest and the file's other matches follow in the same undo group (`EditSession.askFirst`). After OK the file's next edits go without that step. There is no time limit while the question is open.
- `performFindAllOrReplaceAll` takes only the search, not a list of matches, so it can't do one match. `UserPermissionModel.requestWriting` makes the backend ask, but its answer doesn't say whether the user allowed it.
- Checked on the Mac with a file in a library folder: Cancel gives back the text and the caret, and the popup says that nothing was replaced. OK replaces it, and one Undo takes it back. A file inside the project is changed at once and asks nothing.
- The find bar's Replace and Replace All, and Cut, go the same way (issue 982, first part): one question for the whole run, Cancel leaves every match and the selection as they were, OK makes one undo step.
- The backend's Delete can take more than the one character: in a collapsed region it takes the whole region. So the rest is worked out from the text that is left after it. Checked on the Mac at 04:18 IST with Replace All and a match in a collapsed method: Cancel gives everything back, OK replaces all three matches and keeps the method's body, one Undo takes it back. The method is expanded afterwards. Cut was checked by tests only.
- Limits: a connection that ends between the two steps leaves the match deleted. Not tried: several matches of one file outside the project (a test only), and what JetBrains Client does.
- Left (issue 982): the other edits sent as `RdApplyPatchRequest` still go without the question, by the code: a drop of text, text and corrections of a soft keyboard, and edits in column mode.

## Addendum 2026-12-28 04:35 IST: the shadow of balloons (issue 788)

- Every balloon with a pointer (replacement preview, backend balloons such as "No related symbols", breakpoint editor, Rename Session, the IDE scale) has IntelliJ's soft shadow (`BalloonImpl.MyComponent.paintShadow`, `ShadowBorderPainter.createShadow`).

| On a 2x screen | IntelliJ's code | Ideate |
| --- | --- | --- |
| black | 20% before the blur | the same |
| blur | an average over 24 px | a blur of the same spread |
| place | 12 px wider, then 5 px left and 2 px down | the same |
| measured right of "No related symbols" | about 12 to 14% at the edge, gone after 15 px | 14%, gone after 15 px |

- On a screen denser than 2x (phones) the shadow grows with the density, so it looks as large as on the Mac.
- "No related symbols" is 136 x 27 dp plus its 10 dp pointer, as measured in JetBrains Client. It was 4 dp too wide and too high: `BalloonPopupBuilderImpl.myContentInsets` is room between the balloon and the window's edge, not around the text.
- The popup has room for the shadow at the sides and at the end without the pointer, none beyond the pointer's tip, so a press on the replaced text still reaches the editor.
- Different from IntelliJ (deviation D119): a press on the shadow closes the balloon, but does not go on to what is under it. The replacement preview does not close at a press, so there such a press does nothing.
- Not tried on a phone or tablet.

## Addendum 2026-12-28 04:49 IST: colours of JSON, YAML and XML files without a tab (issue 836)

- `syntaxColours` (SyntaxColours.kt) now also colours JSON, YAML and XML. It is used where the backend colours nothing: the merge window, the source preview of the Breakpoints dialog, and Find in Files' popup when no preview editor of the backend comes. Usually that popup has the backend's own editor, with the backend's colours for every language. The file extensions are those of IntelliJ's file types.
- The keys are those of `JsonSyntaxHighlighterFactory`, `YAMLSyntaxHighlighter` and `XmlFileHighlighter`. In XML a token can have two keys, e.g. a tag's name has `XML_TAG` and over it `XML_TAG_NAME`; the names are told apart by the lexer's state, as in `XmlHighlightingLexer`.
- A lexer that fails, or whose class doesn't load, leaves the text in one colour (`coloursOrNone`).
- Left: the name of a JSON property has the colour of a string (its own comes from an annotator of the backend), and so do escapes in a JSON string. Every other language stays in one colour until the file has a tab.
- Size of the debug APK: 80,064,347 bytes before, 80,246,399 bytes (182 KB more) after.
- Seen live on the desktop: an XML file in the merge window. JSON and YAML there, the Breakpoints dialog and the popup's fallback are covered by tests of `syntaxColours` only.
- Not checked yet: the lexers on an Android device.

## Addendum 2026-12-28 05:12 IST: several keys on one piece of text (issue 989)

For a tag's name in XML the backend sends two keys, `XML_TAG` and `XML_TAG_NAME`. IntelliJ lays each over the ones before it (`LayeredTextAttributes`, `TextAttributes.merge`): a colour that is set replaces the earlier one, bold and italic add up. `EditorScheme.style` took only the first key it found, so in the light scheme tags, attributes and values were black, in tabs too. It now merges them the same way and remembers the result per list of keys, as every highlight asks for its style; a single key is looked up as before.

| Keys | Light scheme before | After |
|---|---|---|
| `XML_TAG`, `XML_TAG_NAME` | black | the colour of a tag's name |
| `XML_TAG`, `XML_ATTRIBUTE_VALUE` | black | the colour of a string |

A terminal link's own style and `HYPERLINK_ATTRIBUTES` were passed as two keys though the second is only a fallback; they are one chain now.

### Addendum 2026-12-28 05:40 IST: a wrapped file has its text in the first frame (issue 859)

- A file with soft wraps (by default Markdown and text files) had no text and no line numbers for one frame when its editor came up in place of another kind of tab, such as a terminal. The width to wrap at was known only after the first layout. A file without soft wraps had its rows in the first frame already.
- The first frame now wraps at the width the window's text editor had last (`EditorPlaces.viewport`). If the width has changed since, the second frame wraps again at the real one. In a window that hasn't shown a text file yet the first frame stays empty, as before.
- That width only draws rows. Scrolling and putting the file back to its place still wait for the real size; without that, a file came back a few characters away from where it was.
- Checked with tests that look at single frames (`EditorFirstFrameTest`), not live.

## Addendum 2026-12-28 09:05 IST: IntelliJ's question before the first edit of a file outside the project (issue 982)

This replaces the first part's own ways for typing, Delete and Cut. One gate in `EditSession` (`askBeforeEdit`, `questionAnswered`) now stands before every edit: typing, Enter, Backspace, Delete, Cut, Paste, Duplicate, the find bar's Replace and Replace All, a drop, and the soft keyboard's corrections and suggestions.

IntelliJ asks "Non-Project Files Protection" when an action that writes starts (`EditorWriteActionHandler`), but not for a change the client has already made. So before the first edit of such a file the client sends an action that writes nothing, and holds back everything after it until the answer.

| The file | The action | What OK leaves |
|---|---|---|
| two neighbouring lines in order, e.g. `import a;` / `import b;` | Sort Lines on both; equal lines near the caret first | the text, Undo and Redo as they were |
| no such lines (empty, one line, every line smaller than the one before) | Enter at the end, taken back with one Undo | the text as it was |

- The user sees the edit at once, below the question. Cancel takes it back, with the carets and the selection as before. After OK the held edits go in their order.
- Before a held edit goes, the whole text is compared with the text before the action. If it differs, one Undo is sent and the text compared again. If it still differs, nothing is sent and the merge window shows the held edits.
- If the connection goes while the question is open, the question and the held edits are still there after the reconnect. If the backend is gone for good, they go the way of other unsent edits.
- Undo while the question is open takes back a held edit, never an older step.
- A file of the project costs nothing. A file outside it that IntelliJ doesn't ask about (edited recently, or its folder allowed) costs one round trip for its first edit.

Seen live on the desktop, with a scratch project and scratch files outside it: OK and Cancel, an open completion list, open parameter info, two carets with a selection, "all files in this directory" and then the next file, an empty file, a file of one line, a read-only file, a connection cut twice while the question was open, a view scrolled far down, and a file changed on disk meanwhile (IntelliJ then asks its "File Cache Conflict").

Limits:

- A second client that has the same file open was not looked at. For the moment of the action, `RdCaretStateChange` tells every client about the selection it makes, so the other client may see that selection.
- A change by another client between the Undo and its answer makes the comparison fail; the held edits then go to the merge window.
- In an embedded editor without an Undo of its own and without two lines in order nothing is asked, as before.
- Not tried: a live template, a folded region at the end of the file, and the soft keyboard on a device.

## Addendum (2026-12-28, 10:29 IST): Tab, Enter and Escape in a live template (issue 1006)

What was wrong: with `fori` expanded and `i` selected, Tab ran `EditorTab` and replaced every copy
of the field with spaces (`for (int   = 0;   < ;   ++)`); Enter put a line break into every copy.

IntelliJ's order for one key: `KeymapImpl.getActionIds` sorts by registration, and
`PriorityEditorLangActions.xml` is registered first; then the promoters move actions
(`TabActionsPromoter` puts `BraceOrQuoteOut`, `NextParameter` and `EditorTab` last).
`KeymapDispatcher.promote` now does both. The promoter alone is not enough: Tab then ran
`EditorIndentSelection`, since the field is selected.

| Key | Asked in this order |
|---|---|
| Tab | list item (only with a list open), expand the abbreviation, next field, indent the selection, inline completion, `EditorTab` |
| Shift+Tab | previous field, `EditorUnindentSelection` |
| Enter | list item, next field (only in a template), `EditorEnter` |
| Escape | list, selection, then the template ends (the backend's `EscapeHandler`; it was right before) |

- Enter doesn't end a template, it goes to the next field: `NextTemplateVariable` has Enter as a
  second shortcut. After the last field the caret goes to the template's end.
- The fields arrive as `LiveTemplateHighlighterModel` marks and go when the template ends. Enter reads
  them (`RawKind.TEMPLATE`), so outside a template it stays local and asks nothing. The check is in
  `ClientSession.key`, which the soft keyboard's Enter uses too.
- `ExpandLiveTemplateByTab` is in the backend's `BLACK_LISTED_ACTION_IDS`, so it isn't among the
  registered ids; asked by its id, the backend runs it. `NextParameter` and `BraceOrQuoteOut` are in
  that list too and are still not asked.
- Checked live on the Mac: each row above, letters typed right after Enter, a plain Tab at a line's
  start, Tab and Shift+Tab with three lines selected.
- All actions of a key are asked at once (`ActionMenus.runFirstEnabled`), and the first enabled one
  in the order above runs. JetBrains Client does the same with one `rearrange` request per key
  (`FrontendActionUpdateInterceptor`); Ideate sends one `update` per action without waiting in
  between, since that also answers for the ids of `BLACK_LISTED_ACTION_IDS`. The list and the
  selection are judged without asking. The wait of a plain Tab on the Mac, three Tabs each, without
  the first one after the start:

  | | Round trips | Backend on the same machine | 100 ms added per round trip |
  |---|---|---|---|
  | Before this issue | 3 | 22 to 29 ms | 335 to 338 ms |
  | Now | 1 | 8 to 9 ms | 109 to 113 ms |

- Letters typed while a Tab waits come after it, in order (`12⇥34⇥56` with 100 ms added). With 4 s
  added the Tab is given up at the limit (D31; 3 s here, 1 s on Android), the letters behind it are
  kept, and the late answer runs nothing.
- Not checked: the soft keyboard on a device.

The question before a file outside the project is edited (issue 982) was also checked live: a
read-only file, column selection mode, a live template and letters typed quickly.

## Addendum (2026-12-28, 20:16 IST): Find in Files opens with the last search (issue 1031)

The popup opened empty each time. What it starts with now, as `FindInProjectManager.findInProject`,
`FindPopupPanel.saveSettings` and `FindSettings` do it:

| | Opened again | After a restart | Where it is kept |
|---|---|---|---|
| Text | the last one, selected; an emptied field stays empty | the same | the project's workspace file, `FindInProjectRecents`, `findStrings` |
| Replacement | the last one of Replace in Files | the same | the same component, `replaceStrings` |
| Match case, Words, Regex, the file mask's tick, "Open results in new tab" | as left | the same | Ideate's search settings, for all projects |
| Filter (Anywhere, In comments…), Preserve case | as left | Anywhere, off | the running app |
| In Project, Module, Directory, Scope | as left | In Project (`ide.remember.last.search.scope` is off) | the running app |

- **What comes first:** the editor's selection, then the text of the editor's open find bar, then
  the last search. With Regex on, a selection's special characters are escaped: `a.b` gives
  `a\.b`. Replace in Files takes the find bar's replacement too.
- **A pinned popup** that is opened again without a selection keeps the text in its field (D134).
- **A scope from the Scope list** has another id each time, so it is found by its name. If it is
  gone, the whole project is searched. One that asks for a class first ("Class Hierarchy") isn't
  asked for again; the whole project is searched.
- **Compared live with JetBrains Client 263.7307.200:** the text and Match case when opened again and
  after a restart, the emptied field, the pinned popup. The rest is from the source.
- **JetBrains Client writes these when it is left normally.** One that is killed starts with an empty
  field; Ideate writes them when the popup closes.
