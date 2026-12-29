# Context menus and actions over rd

How JetBrains Client 263.7307.200 gets a context menu from the backend and runs the chosen item,
and how Ideate does the same (`session/ActionMenus.kt`). Found by reading the client's and the
backend's jars (static analysis), then tested from the desktop client against the isolated Mac
backend on port 5991 (2026-11-17).

## Not the models with "Action" in their name

| Model | What it is in 263 |
|---|---|
| `ActionsModel` (`ActionExecuteRequest`, `ActionExecutionReport`, …) | Unused: no class of the client or the backend refers to it. |
| `solution.actionPopupSession` (`ActionPopupSession`) | Only the editor's Alt+Enter hint. |
| `ActionPopupContent`, `ActionStepPopupContent` | List popups of the BeControl popup system. |
| **`protocol.asyncActionsModel`** (`AsyncActionsModel`) | **Menus and toolbars: what to show.** |
| **`documentsOperationModel.requestResponseModel`** | **Running an action** (`RdCallActionRequest`), the same channel as typing. |
| `protocol.luxModel` | Backend dialogs drawn on the client (not done in Ideate). |

## 1. Asking for a menu

The client names an action group and a place, and sends what is selected as *timestamps*: there
is no data context on the wire. The backend turns the timestamps into its own data context (the
node's file, PSI element, module), runs every action's update in it and answers.

```
asyncActionsModel.expandGroup(AsyncActionUpdateRequest(
  actionId          = "ProjectViewPopupMenu",
  timestampSetModel = ActionTimestampSetModel([
                        ProjectTimestampModel(solution.projectId),     // RdProjectId("23888a6f-…:3M6rEz4v…")
                        ProjectViewTimestampModel("ProjectPane", [17]) // keys of RdProjectViewAsyncPane.items
                      ]),
  place             = "ProjectViewPopup",
  uiKind            = PopupKindModel(mainMenu = false, searchPopup = false),
  factoryId         = null))
→ AsyncActionGroupExpandResponse(
    presentations = [ActionIdAndPresentationModel("CopyAbsolutePath", PresentationModel(flags = 0x883, text = null, …)), …],
    children      = [GroupIdAndChildrenModel("CutCopyPasteGroup", [ActionModel("$Cut"), ActionModel("$Copy"), GroupModel("CopyReferencePopupGroup"), …]), …],
    inlineActions = [])
```

| Menu | Group | Place | Context |
|---|---|---|---|
| Project tool window | `ProjectViewPopupMenu` (the pane's `popupActionGroup`) | `ProjectViewPopup` | project + `ProjectViewTimestampModel("ProjectPane", [node id])` |
| Structure tool window | `StructureViewPopupMenu` | `StructureViewPopup` | the editor's: `EditorTimestampModel` with the caret, `FileEditorTimestampModel`, … (`EditSession.actionTimestamps()`) |
| Editor | `EditorPopupMenu` | `EditorPopup` | the editor's, as for Structure: the caret is moved to the click first (`ClientSession.editorMenu`) |

A Structure node has no timestamp of its own, in JetBrains Client too, so the backend can't know
which node was right-clicked. Ideate moves the caret to the node first (selecting a node already
does), so the backend's actions see the element at the caret: right-clicking `main(String[]): void`
gave the menu for `main`.

### Reading the answer

- `children[group]` lists a group's items: `ActionModel` (and `ToggleActionModel`,
  `EditorActionModel`), `GroupModel`, `SeparatorModel`, `ActionStubModel` (blocked for clients:
  skipped).
- `presentations[id]` is the item's state in this context. Its `text`, `icon` and `description`
  are **null when they equal the action's template**, which is the `presentation` inside the
  `ActionModel`. Example: `$Cut` came with `text = null` here and `"Cu_t"` in its template. Without
  falling back to the template, Cut, Copy and Paste showed as blank rows.
- `PresentationModel.flags`: `0x1` enabled, `0x2` visible, `0x10` a submenu (popup group); most
  items also carry `0x80` and `0x800`. `0x883` is a visible, enabled item; `0x880` a hidden one; `0x893`
  a visible submenu.
- A group without `0x10` (e.g. `CutCopyPasteGroup`) shows its items in place, with no submenu.
- Text carries the mnemonic as `_`: `"Optimi_ze Imports"` shows as "Optimize Imports" (`__` is a
  real underscore).
- Shortcuts are in the item's `keymapShortcutsList`, per keymap name (`"$default"`, `"macOS"`, …),
  as AWT key codes and modifier masks: `KeyStrokeModel(keyCode = 0x43, modifiers = 0x140)` is `⇧⌘C`
  on a Mac and `Shift+Meta+C` elsewhere (`KeyStrokes`, `KeyStrokesTest`).

### Submenus

The backend fills a submenu's `children` only when that group is asked for (JetBrains Client asks
when the submenu opens). Ideate's menu panel takes all entries up front, so `ActionMenus` asks for
each visible submenu after the first answer and shows the menu when the last answer is in. On the
Mac backend the Project menu for the project root took **3 requests and 329 ms**. The first menu
after connecting took a few seconds while the backend warmed up.

`CLIENT_MENU_DUMP=1` in the client's environment logs every item as
`group > actionId 'text' flags=0x…`, e.g. `CutCopyPasteGroup > CopyPaths 'C_opy Paths' flags=0xc80`.

## 2. Running an item

```
requestResponseModel.requestsWithTime.fire(RdRequests([RdRequestHolder(requestId,
  RdCallActionRequest(
    timestampSetModel = <the menu's timestamps>,
    actionId          = "CopyAbsolutePath",
    actionPlace       = "ProjectViewPopup",
    presentation      = <the PresentationModel the menu showed>,
    inputEventModel   = null,
    isInsideCommand   = false,
    command           = null),
  …)], now))
→ responsesWithTime: RdSuccessResponse(requestId, patch)
```

The backend runs an action only if the presentation sent back has the enabled bit (`0x1`), so the
client returns the one it showed. Tested: Copy Path/Reference ▸ Absolute Path on the project root
answered in 160 ms, and the backend's copy came back over `ClipboardModel` to the Mac clipboard as
`/…/mac-backend/smoke`.

**An action's document changes come only in the success response's `patch`**, not on the
document's `backendPatches`. Seen 2026-11-17 on the Mac backend (port 5992): Comment with Line
Comment on line 6 of `Main.java` answered `RdSuccessResponse` with
`[caret(141), change(129, -'//', +''), caret(139), caretChange(187)]`. Before Ideate applied that
patch, the backend's file had the comment and Ideate's text didn't (its highlighting went off by
two characters). `ActionMenus` now hands a non-empty success patch to every edit session it
concerns (`EditSession.concerns`, then `backendPatch`). The text, caret and highlighting then
match: the comment removed, the caret on the next line, as IntelliJ moves it.

## 3. What Ideate greys out

A backend dialog opens on the backend's screen, where nobody sees it, and holds the backend's UI
thread until it closes. Ideate doesn't show backend dialogs yet (Lux), so these items are greyed:

- text ending in `...` or `…` (Rename…, Delete…, Compare With…, Show History…);
- everything under New (`WeighingNewGroup`, `NewGroup`): Java Class, File and the others ask for
  a name;
- ids seen to open a dialog, popup or tool window without the ellipsis: `ReformatCode`,
  `OptimizeImports` (options on a folder), `$Delete` (its text is "Remove Module" on a module),
  `FindUsages` (results in a tool window), `DownloadBackendFileToClient`, `OpenModuleSettings`,
  `MoveModuleToGroup`, `RecentChanges`.

The backend already leaves out actions that only run on the client (e.g. `OpenInRightSplit`).

The editor's menu also greys (seen with `CLIENT_MENU_DUMP=1`, 2026-11-17):
- `ShowIntentionActions` (Show Context Actions opens the Alt+Enter popup) and
  `CompareClipboardWithSelection` (a diff window);
- the groups `EditorPopupMenu.GoTo` and `UML.EditorGroup` (popups), `AnalyzeMenu` (tool windows),
  `RunContextPopupGroup` and `RunContextGroupMore` (Run/Debug 'Main.main()' would run the program
  with its output in a backend tool window), and `FoldingGroup` (Ideate doesn't draw folds yet).

Kept local in the editor's menu: the backend's `$Cut`, `$Copy`, `$Paste`, `EditorPaste` and
`EditorPasteSimple` items keep their text and place, but run Ideate's own cut, copy and paste, which
go through the system clipboard and the clipboard sync (docs/edit-protocol.md). `MenuItem.id` carries
the action id for this. The backend hides Cut and Copy when nothing is selected, as IntelliJ does.

What the editor's menu showed on `greeting` in `Main.java` (7 requests, 244 ms): Show Context Actions,
Paste, Copy / Paste Special ▸ (Copy Reference, Paste as Plain Text, Paste from History…), Find
Usages, Go To ▸, Folding ▸, Analyze ▸, Rename…, Refactor ▸, Generate…, Run 'Main.main()' ▸, Debug
'Main.main()' ▸, More Run/Debug ▸, Local History ▸, Compare with Clipboard, Diagrams ▸, Create Gist….

`CLIENT_EDITOR_MENU_GROUP=CodeMenu` (a debug aid) shows another group in the editor's place, e.g.
IntelliJ's Code menu, to try actions that edit the document (Comment with Line Comment, Comment
with Block Comment, Auto-Indent Lines, Rearrange Code).

## 4. By touch

Tested on the Pixel 3a emulator (API 34, phone portrait) against a Mac backend at bb3bc92,
2026-11-17. Touch needed nothing beyond what ContextMenuArea already does (docs/intellij-look.md,
section 13); no fix came out of the test.

| Where | Long press on | Menu | What ran |
|---|---|---|---|
| Project | `Main`, `Other` | ProjectViewPopupMenu, 3 to 6 requests, 164 to 449 ms | Copy Path/Reference… ▸ Absolute Path: Android's clipboard toast showed `/private/tmp/…/smoke/src/demo/Main.java`; Reload from Disk: `SynchronizeCurrentFile ran` |
| Structure | `main(String[]): void` | StructureViewPopupMenu, 5 requests, 92 ms | nothing (Back) |
| Editor | `greeting` on line 6 | EditorPopupMenu, 7 requests, 254 ms | nothing (Back) |

What held in each case:
- The row (Project, Structure) or the caret (editor) moves to the pressed spot before the menu
  asks the backend, so the menu is for what was pressed. In the editor the caret landed in
  `greeting` (its usages lit up) with no selection, and the pager stayed on the editor page.
- The menu opens centred over the tool-window page (rows were 40 dp then; IntelliJ's 24 dp since
  2026-11-20), and scrolls by dragging when it
  is taller than the screen (the Project menu is: Reload from Disk is below the fold).
- Submenus (Copy Path/Reference… ▸) open in place, centred too.
- Back closes the menu only; the page under it stays.
- A dialog group's submenu (Go To ▸, Folding ▸, Analyze ▸) opens, its items are grey.

Not tested: Comment with Line Comment through `CLIENT_EDITOR_MENU_GROUP`, since an environment
variable can't be set for an Android app. The desktop app covers that path.

Test-tool notes:
- Two `adb shell input tap` calls are too slow for a double tap (each starts a JVM), so a
  double tap on a Project row doesn't open the file. Select the row, then `input keyevent
  KEYCODE_ENTER` (ProjectTreeView opens a leaf on Enter).
- A long press is `input swipe X Y X Y 1200`.
- Connect only once the backend has finished starting (about a minute after its join link
  prints). A client that joined 25 s in got no project, and kept the controller seat, so the next
  try was refused (`USER_DECLINED`) until the backend restarted (2026-11-17).

## Not done

- Backend dialogs over Lux (`luxModel.components`: `LxDialog`, `LxFrame`), which would enable the
  greyed items.
- `uiAutomationInteractionModel.contextMenu`: a menu the backend pushes, in the same
  `AsyncActionGroupExpandResponse` shape.

## Addendum (2026-11-24): the run widget in the main toolbar

What JetBrains Client 263.7307.200 does was traced by the intellij-fable session (docs/plans/run-toolbar.md). Ideate now does the same:

| Control | Ideate sends | Example answer |
|---|---|---|
| The buttons | `expandGroup("composite:Debug;MoreRunToolbarActions;Run;RunToolbarMainActionGroup;RunToolbarTopLevelExecutorActionGroup;Stop;compositeResumeGroup", place "NewUiRunToolbar", ToolbarKindModel(true), factoryId = null)` | idle: Run, Debug, More, `InactiveStopActionPlaceholder`; running: Rerun, Debug, Stop, More |
| Selector name | nothing; `clientCurrentConfiguration` looked up in `runConfigurations` | `null` → "Current File"; `"Gradle.forever"` → "forever" |
| Selector popup | `expandGroup("composite:RunConfigurationsActionGroup", "popup@RunToolbarPopup", [ProjectTimestampModel])`; the children come under the plain id `RunConfigurationsActionGroup` | the configuration rows, "Current File", "Edit Configurations…" |
| Run, Debug, Stop | `update`, then `RdCallActionRequest(id, "NewUiRunToolbar")` with the editor's timestamps (or the project's alone); no `ControlTimestampModel` needed | `executingConfigurations[id]` goes to 1, then to 0 after Stop |

A `null` factoryId is accepted for a toolbar. The buttons are asked for again when `clientCurrentConfiguration` or `executingConfigurations` change, when the selected editor changes, and after one of the buttons' actions has run.

`PresentationModel.flags` are IntelliJ's `Presentation.myFlags` copied as they are (`ActionsKt` copies them through a VarHandle on `myFlags`). Their bits are `IS_ENABLED` 0x1, `IS_VISIBLE` 0x2, `IS_KEEP_POPUP_IF_REQUESTED` 0x4, `IS_KEEP_POPUP_IF_PREFERRED` 0x8, `IS_POPUP_GROUP` 0x10, `IS_PERFORM_GROUP` 0x20, `IS_HIDE_GROUP_IF_EMPTY` 0x40, `IS_DISABLE_GROUP_IF_EMPTY` 0x80 and `IS_TEMPLATE` 0x1000. A run configuration's row is 0x8b3, a popup group that is also performed when chosen, so Ideate's menu shows it as an item that runs.

Build is not in the row any more, because IntelliJ's run widget has no Build button. More Actions still says "not supported" until `ActionPopupContent` is handled.

## Addendum (2026-11-24): the run widget's More Actions, debugger states and fills

**More Actions.** A click on More Actions sends `RdCallActionRequest("MoreRunToolbarActions", "NewUiRunToolbar", inputEventModel = ScreenPointMouseEvent(…, componentRect = the button's bounds))`. Ideate sends the bounds in window dp. The backend then adds a popup, `activePopups[n] = BeAbstractPopup(content = ActionPopupContent(step), context = BePopupPositionScreenPointContext(x, y))`, whose point is in the same coordinates as the bounds that were sent. `ActionPopupContent.step` is an `ActionStepPopupContent`: a `StepPopupContent` with a `place` added. Its lines are `BeActionPopupLine`s, which are `BeListPopupLine`s that also carry the `action`. What a line shows is in its `columnElements`, for example a `BeLabel` icon followed by the `BeRichText` "Rerun 'Application: Alpha'". The action's template text ("R_un") is not what is shown. A `BeHeader(SEPARATOR)` in a line starts a titled section, such as "Configuration" above Edit… and Delete. Choosing a row fires `items[i].signal`; the client sends no `RdCallActionRequest` for it (seen by intellij-fable in a traced JetBrains Client). The backend answers `result` OK, then CANCEL, then CLOSE, and the client then removes the popup. This is the same sequence as for a `WizardPopupContent`.

**Running buttons.** `PresentationModel.clientProperties` carries `NameEnumValue(enum = "ExecutorActionStatus", name = "EXECUTOR_ACTION_STATUS", ordinal)` on Run, Debug and `ConfigurationXDebuggerResumeAction`. The ordinals are NORMAL 0, LOADING 1 and RUNNING 2. `RunWidgetButtonLook` fills a button when it is enabled and either RUNNING or Stop:

| Button | Fill | Icon |
|---|---|---|
| RUNNING Run or Debug | `RunWidget.runningBackground` (dark `#338555`, light `#4E9D6C`) | `RunWidget.runningIconColor` (white) |
| Stop | `RunWidget.stopBackground` (dark `#C54E58`, light `#E4656E`) | `RunWidget.runningIconColor` |
| Other Run or Debug | none | `RunWidget.runIconColor` (dark `#4E9D6C`) |
| Anything else | none | `RunWidget.iconColor` (dark `#C3C5CB`) |

The fill blends `RunWidget.hoverBackground` on hover and `RunWidget.pressedBackground` when pressed.

**Debugger.** `filterOutRunIfDebugResumeIsPresent` (RedesignedRunWidget.kt) removes Run when a debugger Resume or Pause button is visible. Otherwise it removes Debug when an inline Stop is visible. The backend keeps Run visible in its answer, so Ideate applies the same filter. Pause and Resume are both `ConfigurationXDebuggerResumeAction`; only its presentation changes.

**Stop while debugging (open).** `StopAction` is `ActionRemoteBehaviorSpecification.FrontendOtherwiseBackend`. JetBrains Client updates Stop itself, from its own run sessions (`StopAction.getActiveStoppableDescriptors`), and doesn't use the backend's answer. While a Gradle task was being debugged, the backend answered `Stop` 0x880 (hidden) for the whole session, so Ideate shows no Stop button then. For a plain Run the backend's answer shows Stop. To fix this, Ideate needs the list of running sessions that the client builds its Stop from.

**Updates.** While Run or Debug reports RUNNING or LOADING, Ideate asks for the buttons again every 500 ms, as IntelliJ's toolbar updates on a timer. A Gradle debug session changes no `executingConfigurations` entry, so without this nothing would show Pause, Resume or the end of the session.

## Addendum (2026-11-24): run widget icons are drawn from their stroke variants

`RunWidgetButtonLook.paintIcon` passes every button's icon through `toStrokeIcon(icon, colour)`
(`platform/util/ui/src/com/intellij/ui/icons/stroke.kt`). An icon that has a `_stroke.svg` sibling
in the icons jar is drawn from that file, a white outline recoloured to the colour. Other icons
keep their shape, and only their known stroke colours change:

| Button | File drawn | Colour (Islands Dark, idle) |
|---|---|---|
| Run | `expui/run/run_stroke.svg` (outline, 1.5 wide) | `RunWidget.runIconColor` (green) |
| Debug | `expui/run/debug_stroke.svg` | `RunWidget.runIconColor` |
| Stop | `expui/run/stop_stroke.svg` | `RunWidget.runningIconColor` (white, on red) |
| Rerun | `expui/run/restart.svg` (no stroke file; one `#6C707E` shape) | white on green while running |

Before this, Ideate tinted `run.svg` and `debug.svg` whole, so the pale inner fill (`#F2FCF3`) took
the tint too and Run and Debug showed as solid green shapes. `IconButton` now loads the
`_stroke.svg` file when it has a tint and the jar has one.

## Addendum (2026-11-24): list popups fit their rows and highlight the row under the pointer

More Actions (`ActionPopupContent`) and the project widget's popup go through `BackendPopups.showList`
and `PopupListView`. That view was capped at New ▸ File's 300 dp and painted only the row the
backend selects on Up and Down. A list popup (`PopupList.listPopup`) now follows IntelliJ's
`ListPopupImpl`:

| | Before | Now |
|---|---|---|
| Width | at most 300 dp; "Profile 'xtool [spotlessApply]' with 'IntelliJ Profiler'" wrapped and was cut by the 24 dp row | the longest row (`IntrinsicSize.Max`, as `Menu`), at least the popup's `minimumSize` (`BeControlSizeCustom`, 310 for More Actions, `MINIMAL_POPUP_WIDTH`) |
| Row text | could wrap | one line, ellipsis when the window is narrower |
| Highlight | `isSelected` from the backend only | the hovered row becomes `selected`, so hover and Up/Down share one highlight |

## Addendum (2026-11-24): list popup rows take their icon from a label too

JetBrains Client's `PopupLineStep.getIconFor` returns the icon of the first `BeAbstractText`
descendant of the line that has one, and `BeLabel` is a `BeAbstractText`. A More Actions row
(`BeActionPopupLine`) carries its icon on an empty label, traced by intellij-fable for "Run 'Alpha'":

```
columnElements = [BeStyleControl → BeGrid → BeGrid → BeGrid[ BeStyleControl → BeLabel(text = "", icon = ImageIconModel("expui/run/run.svg")), BeSpacer ], BeGrid[ BeRichText("Run 'Alpha'") … ]]
```

`BeRow.of` read icons only from `BeIcon` and `BeRichText`, so these rows had none. It now reads a
label's icon too.

A row without an icon (Edit…, Delete) gets an empty 16 dp slot once any row of the list has an
icon, as `PopupFactoryImpl.ActionItem` gives such an action `EmptyIcon.create(maxIconWidth,
maxIconHeight)`. Its text then lines up with "Run 'Forever'" above it. The "Configuration" header
stays at the left inset.

## Addendum (2026-11-24): GroupHeaderSeparator, run button widths, the selection log

**Section headings.** IntelliJ draws the heading above a group of list rows with one component,
`GroupHeaderSeparator`, in list popups (`PopupListElementRenderer.createSeparator`), combo boxes
(`GroupedComboBoxRenderer`), completion (`LookupCellRenderer`) and tab lists (`JBTabsImpl`). Ideate
now has the same as `ui/component/GroupHeaderSeparator.kt`, used by `PopupListView` (More Actions'
"Configuration", the project popup's "Open Projects" and "Recent Projects", and their plain lines):

| Part | IntelliJ (new UI) | Value |
|---|---|---|
| Line | `Popup.separatorInsets` (default 4,8), 1 px, `Popup.separatorColor` | dark `popup-border` #33353B, light `dialog-border` #E9EAEE (theme `"*"` map) |
| Caption | `Popup.separatorLabelInsets` (default 3,16) | 3 above and below, 16 from the cell |
| Font | `RelativeFont.BOLD.derive(JBFont.smallOrNewUiMedium())` | bold, 12 next to the 13 UI font |
| Colour | `Popup.separatorForeground` | `text-secondary` |
| First row | `setHideLine(myCurrentIndex == 0)` | caption only |

The insets are from the list cell; a row's selection is `Popup.Selection.leftRightInset` (8) in
from it, so in Ideate (rows at the selection's edge) the line spans the rows and the caption starts
with their icons.

**Run buttons.** The 34 × 32 measured in JetBrains Client is the button component with its border:
`RunWidget.actionButtonWidth.compact` 26 plus `RunWidget.toolbarBorderDirectionalGap.compact` 4 on
each side (normal: 30 and 2). `RunWidgetButtonLook` paints the hover, pressed and running fills
inside the border, so the highlight is 26 × 26, not 34 wide. The More Actions anchor still uses the
whole 34.

**Selection log.** `RunToolbar` logs `Run selection: <clientCurrentConfiguration> → <name>` each
time it shows the selection, e.g. `Gradle.forever2 → forever2`, or `null → (not in the 5
configurations)` for Current File. Choosing forever2 and then Current File in the selector changed
the label both times on the test backend (2026-11-24).

## Addendum (2026-11-24): HTML in menu texts

A presentation text can be HTML, which Swing labels render. The run configurations popup's
"All Configurations" row comes as
`<html>All Configurations&nbsp;&nbsp;<a style="color:#9fa2a8;">15</a></html>` (IntelliJ's
`RunToolbarPopup.kt`: the count in `StatusBar.Widget.FOREGROUND`). Ideate printed it as it is.

Compose has `AnnotatedString.fromHtml` only in androidx Compose on Android, where it runs
`android.text.Html.fromHtml(…, FROM_HTML_MODE_COMPACT)`; Compose Multiplatform 1.12.2 has none in
common or desktop code (1.7.3's desktop one threw `UnsupportedOperationException`). The user chose
Android's engine on both platforms, so `ui/component/HtmlText.kt` ports it into the shared code:
TagSoup 1.2.1 (the parser `android.text.Html` uses) and `HtmlToSpannedConverter`, writing each span
as the style Compose's `Html.android.kt` maps it to. `swingText(text, colored)` sends text starting
with `<html>` through it, and `MenuRow` draws every menu label with it.

| Input | Shown |
|---|---|
| `<html>All Configurations&nbsp;&nbsp;<a style="color:#9fa2a8;">15</a></html>` | All Configurations  15 (Android ignores the style of an `<a>` without `href`, so 15 is not grey as in IntelliJ) |
| `<b>Bold</b>` | bold |
| `<span style="color:#9fa2a8">grey</span>` | grey |

Not ported: Compose's `<annotation>` handler and its list bullets, fonts by system name.

## Addendum (2026-11-26, 10:20 IST): the main menu

Seen while planning pending row 42 (docs/plans/main-menu.md has the full tables), on a test backend
with `Main.java` open and in a traced JetBrains Client 263.7307.200.

| What | Value |
|---|---|
| The client's top-level request | `expandGroup("composite:BuildMenu;MainMenu;MainMenu__customized", place "MainMenu", PopupKindModel(mainMenu = true, searchPopup = false), factoryId = null)`, about every 500 ms |
| The client's request when View opens | one `expandGroup` with a `composite:` id of that menu's backend groups (`…;ViewAppearanceGroup;ViewMenu;ViewRecentActions;ViewSource`), same place and kind |
| Choosing File ▸ Save All | `RdCallActionRequest(actionId = "SaveAll", actionPlace = "MainMenu", presentation = the one shown, inputEventModel = null)` |
| A toggle's state | `PresentationModel.clientProperties` holds `NameBooleanValue(name = "selected", value)`, e.g. `EditorToggleUseSoftWraps`: `false` |
| Ideate asking for plain `MainMenu` and every visible submenu | 41 requests, 188 ms, 764 entries: File, Edit, View, Navigate, Code, Refactor, Build, Run, Tools, VCS, Help |
| Not in the backend's answer | Window, the application menu, View ▸ Tool Windows, File ▸ New / Open… / Recent Projects: the client's own actions |

41 is one more than `ActionMenus.MAX_REQUESTS` (40), so the main menu needs a higher limit.

## Addendum (2026-11-26, 10:35 IST): the main menu built (docs/plans/main-menu.md, phases 1 to 3)

Checked live on an own backend (IntelliJ 263.7307.200, port 5997, project `demo` with
`src/Main.java`, no JDK configured), desktop app from the worktree with hot reload, on the Mac.

### What the code does

| Part | Where |
|---|---|
| The tree | `ClientSession.refreshMainMenu()`: `ActionMenus.expand("MainMenu", place "MainMenu", the selected editor's context, PopupKindModel(true, false), maxRequests = 200)`, top level kept as `SubMenu`s, published as `SessionState.mainMenu` |
| A chosen item | `runMainMenuAction(actionId)`: `$Undo`, `$Redo` are Ideate's own; anything else `ActionMenus.runAction` (update, then run if enabled) with the context at the click; then a refresh |
| Ideate's own items | Navigate starts with Search Everywhere, Class…, File…, Symbol… (`searchEverywhere.open(tab)`), only while Search Everywhere is there; Cut, Copy, Paste through the editor's `withLocalClipboard` (also inside Edit ▸ Paste, which is a submenu here) |
| Toggles | `MenuItem.checked` from `ToggleActionModel` + `NameBooleanValue("selected")`; the popup shows `expui/actions/checked.svg`, the macOS bar a `JCheckBoxMenuItem` |
| macOS | `desktop/…/MacMenuBar.kt`: a `JMenuBar` on the editor window, given through `LocalMainMenuBar` (IdeateLocals); accelerators from `MenuItem.keyStroke` (one-stroke shortcuts, never Enter) |
| Elsewhere | `ui/MainMenuButton.kt`: `IconButton` with `expui/general/windowsMenu@20x20.svg` at 20 dp, first in the main toolbar, popup through the run selector's `DropDownMenu` (AppPopup, `Menu`); Alt+\ opens it (not on macOS). `CLIENT_MAIN_MENU_BUTTON=1` shows it on a Mac too |
| Refreshes | the project appears, the selected editor changes, `executingConfigurations` changes, an item or a run widget button ran, a macOS menu opens, the window gains the focus, the button is pressed. No 500 ms timer |

### Found

| Finding | Detail |
|---|---|
| Inline groups come back empty | Build's `Java.BuildMenu` (flags `0x1883`: not a popup) had no children in the `BuildMenu` answer, so Build showed only Groovy Resources. `ActionMenus.expand` now also asks for a visible inline group whose children are missing. The main menu then takes **110 requests, 40 to 170 ms** (was 41); Build shows Build Project, Build Module 'demo', Recompile 'Main.java', Rebuild Project, Build Artifacts…. Context menus get the same rule (still capped at 40) |
| `&&` in labels | Edit ▸ `Emoji && Symbols`: `ActionMenus.label` now turns `&&` into `&` |
| A `JMenuBar` on the custom-title-bar window | goes to the system bar; the window's content (full-size content, toolbar in the title bar) is unchanged. The bar reads: Apple, MainKt (the app name under hotRun), File, Edit, View, Navigate, Code, Refactor, Build, Run, Tools, VCS, Help |
| Accelerators | kept. ⌘C on a selection then ⌘V in the editor pasted once; the log had no `Running $Copy` / `$Paste` |
| A bar rebuilt while a menu is open | held back until the menu closes, then applied after 500 ms so the chosen item's action is not removed first |
| AppleScript `click menu item` | works only while the app is frontmost, and needs ~1.5 s after it becomes frontmost: the focus refresh rebuilds the bar and the first lookup fails |
| File menu | the backend does send New, Open… and Recent Projects (the plan's 09:56 table said they were missing) |
| Project tabs | each project's session has its own tree; with `demo` (Main.java open) Build shows "Build Module 'demo'", "Recompile 'Main.java'"; after switching to `beta` (no editor) "Build Module", "Rebuild", "Recompile"; back on `demo` the first again |
| Icons on Android | `android/build/generated/client-assets/icons.jar` has `expui/general/windowsMenu@20x20.svg`, `_dark`, `expui/actions/checked.svg`, `_dark` |

### Greyed out (added to `ActionMenus.UNSHOWN_ACTIONS`)

Tried from the macOS bar with the caret on `System.out`:

| Item | Id | What happened |
|---|---|---|
| View ▸ Quick Definition | `QuickImplementations` | ran; log `Backend popup 2: not shown inside: BeDynamicControlContainer` |
| View ▸ Show Siblings, Parameter Info, Type Info, Context Info | `ShowSiblings`, `ParameterInfo`, `ExpressionTypeInfo`, `EditorContextInfo` | ran; nothing reached Ideate |
| View ▸ Quick Type Definition | `QuickTypeDefinition` | not tried; same kind as Quick Definition |
| View ▸ Show Bytecode | `BytecodeViewer` | ran; nothing shown |
| Navigate ▸ Type Hierarchy | `TypeHierarchy` | ran; `Tool window Hierarchy state ActiveAndFocused`, which Ideate doesn't draw. `MethodHierarchy`, `CallHierarchy` greyed with it (not tried) |

Shown and working: Code ▸ Generate… (list popup), Surround With…, Refactor ▸ Refactor This…, VCS ▸ VCS Operations Popup…, Run ▸ Run… (all `activePopups` lists), File ▸ Invalidate Caches… (Lux dialog; Cancel closed it), Navigate ▸ Implementation(s), Help ▸ Learn IDE Features (`Tool window Learn state Active`; not checked whether Ideate shows it). Insert Live Template… ran with nothing logged; left enabled, not checked on screen.

Items that act on the backend's machine are left as the real client has them. Tried: Invalidate Caches… (dialog, cancelled). Not tried: Show Log, Edit Custom VM Options…, Close Project, Power Save Mode.

### Known limits

- The context is always the selected editor's (else the project's), never a focused Project tree row.
- Windows and Linux desktop were not run; the button was checked on the Mac with `CLIENT_MAIN_MENU_BUTTON=1`. Alt+\ is off on macOS, so it was not tried. The phone was not run.
- Ideate's own Navigate items have no accelerator in the macOS bar (their keys are handled in `ClientScreen`; an accelerator would run them twice), so the bar shows no shortcut for them.
- "Menu … not built: Task finished in Cancelled state" shows in the log for a few `New` groups when refreshes overlap; the next refresh fills them.
- Type, Method and Call Hierarchy do nothing after a client started a second session on the same backend, until the backend is restarted. It is a fault of the backend, JetBrains Client has it too (2026-12-28, issue 968, [`split-protocol.md`](split-protocol.md)).

## Addendum (2026-11-26, 11:30 IST): the main menu's follow-up items (docs/plans/main-menu.md, 11:00 addendum)

Checked live on an own backend (263.7307.200, port 5997, project `demo`, `src/Main.java` open,
caret on `println`), desktop app from the worktree with `CLIENT_MAIN_MENU_BUTTON=1`, on the Mac.

### What the code does

| Part | Where |
|---|---|
| Context from the last focused pane | `ClientScreen` puts `onFocusChanged` on the editor's and the Project tree's modifier; on gaining the focus they call `ClientSession.paneFocused(FocusedPane.EDITOR / PROJECT)`. The session keeps the last one (the menu popup taking the focus changes nothing). `mainMenuContext()`: with the Project tree last, `ProjectTimestampModel`, `NavigatablesArrayTimestampModel([])`, `ProjectViewTimestampModel("ProjectPane", [tree.selected])`, `ControlTimestampModel(ToolWindowComponentId(projectId, "Project"))`, `CustomDataTimestampModel([CustomDataSerialized("TOOL_WINDOW_ID", "\"Project\"")])`; else `actionContext()` (the editor's, as before). Used by `refreshMainMenu` and `runMainMenuAction`; the run widget and the Project context menu are unchanged. The menu is refreshed when the pane changes and when the selected tree row changes with the tree last |
| Run and react | `runMainMenuAction` keeps the item (`MainMenuRun`: action id, label, start). For 5 s after it: a `BackendPopups` popup with `unknown` content calls `onUnknownContent`, and the session cancels it (`BackendPopups.cancel`); a tool window the backend sets shown that has no stripe button (`toolWindowButtons`) is set Hidden again on the backend (`BackendToolWindowViews.hideOnBackend`, so the next run shows it again). Both log `<action id> opened <what>, which Ideate doesn't show` and set `SessionState.notice`, which `ClientScreen` puts in its existing status bar notice for 3 s: "<item label> is not supported in Ideate yet" |
| Grey list | `ActionMenus.MAIN_MENU_SHOWN_ACTIONS` (`QuickImplementations`, `QuickTypeDefinition`, `TypeHierarchy`, `MethodHierarchy`, `CallHierarchy`) is passed as `expand(shownActions = …)` by the main menu only; `MenuTree` leaves those enabled. Context menus pass nothing, so their grey list is as it was. `ShowSiblings`, `ParameterInfo`, `ExpressionTypeInfo`, `EditorContextInfo`, `BytecodeViewer` stay greyed everywhere |
| The client's own items | `session/MainMenuClientItems.kt`: the 138 rows of `main-menu-client-items.tsv` as `ROWS`; `merge(menus)` runs after `withOwnItems`. Each row is a disabled `MenuItem` (or a disabled `SubMenu` with no entries) after its `after` label under its parent; anchor not there: after the previous row when it went under the same parent, else at the end; label already there: skipped; parent submenu not there: skipped. Tested in `MainMenuClientItemsTest` (anchor found, anchor missing, duplicate skipped, whole Window menu) |

### Seen

| Check | Result |
|---|---|
| Navigate in the popup | Text…, Line:Column…, Next/Previous Highlighted Error after Symbol…, greyed; Select In…, Jump to Navigation Bar after Navigate in File; File Structure after Related Symbol…; Type Hierarchy enabled (Method and Call Hierarchy greyed by the backend at that caret) |
| Edit ▸ Find in the popup | Find… to Unselect Occurrence and Search In Selection before Scroll to Results During Typing; the word-at-caret rows, Find in Files…, Replace in Files… after it; all greyed |
| macOS bar | `Apple, MainKt, File, Edit, View, Navigate, Code, Refactor, Build, Run, Tools, VCS, Window, Help` (Window empty) |
| Navigate ▸ Type Hierarchy | `Tool window Hierarchy state ActiveAndFocused`, `TypeHierarchy opened tool window Hierarchy, which Ideate doesn't show`, `Tool window Hierarchy state Hidden`; status bar "Type Hierarchy is not supported in Ideate yet". A second run gave the same |
| View ▸ Quick Definition | `Backend popup 1: not shown inside: BeDynamicControlContainer`, `Backend popup 1 cancelled`, `QuickImplementations opened popup 1, which Ideate doesn't show` |
| Project tree context | `src` selected: File ▸ New has Java Class. `.idea` selected: no Java Class in New. `demo` (root) selected, File ▸ New ▸ File → `demo/tree-context-check.txt`; `.idea` selected → `demo/.idea/idea-row-check.txt` (with the editor's context it would have gone next to `Main.java` in `src`) |

### Not checked

- Quick Type Definition, Method Hierarchy, Call Hierarchy were not run (same paths as Quick Definition and Type Hierarchy).
- Going back to the editor's context after clicking in the editor was not run live; it is the same `paneFocused` call.
- Windows, Linux and the phone were not run.
- The 5 s window is a time window, not the action's own answer: a popup with unknown content opened by something else within 5 s of a main menu item would be cancelled too.

## Addendum (2026-11-30): the run popup's row filter and "All Configurations" (rows 46 and 48)

The run popup (`composite:RunConfigurationsActionGroup` in `popup@RunToolbarPopup`) gives every configuration row a `SEARCH_TAG` client property (a `NameStringValue`): `recent`, `pinned`, `regular-hide`, `regular-show`, `regular-dupe` or `hidden`. The toggle row is `AllRunConfigurationsToggle`, with `selected` true when it is open. `MenuTree.entries` now keeps rows as `RunConfigurationsActionGroupPopup.shouldBeShowing` does (RunToolbarPopup.kt): `regular-show` always; toggle open, all but `hidden`; toggle closed, untagged, `pinned` and `recent` only. A menu without the toggle shows all but `hidden`. Ideate's menus have no type-to-filter, so IntelliJ's filtering branch (all but `regular-dupe`) is not used. `tidy` then drops separators left first, last or doubled.

`AllRunConfigurationsToggle` has `KeepPopupOnPerform.Always` in IntelliJ, which the backend does not send. `ActionMenus.KEEP_POPUP_ACTIONS` names it: its `MenuItem` has `keepOpen = true`, so `Menu` does not close on its click, and once the backend has answered the run, `ActionMenus.show` asks for the same group again and publishes it under the same serial. Seen live on 263.7307.200 with Beta run once: closed, Beta / All Configurations 6 / Current File / Edit Configurations…; one click, the popup stays open and shows Alpha, Beta, Delta, Epsilon, Gamma, Zeta under it with a down chevron; a second click hides them.

## Addendum 2026-11-30: the backend's own context menus (row 43)

Some backend components open their context menu themselves, for example a right click on a commit in the Git log. The backend's `BackendActionManager.createActionPopupMenu(...).show` does not open a Swing menu there. It sets `protocol.uIAutomationInteractionModel.contextMenu`, an `IProperty<BeActionMenu?>`. A `BeActionMenu` (package `com.jetbrains.rd.ide.model`) has these fields, with the values seen on 263.7307.200:

| Field | Example |
|---|---|
| `group: ActionRegistrationModel` | a `GroupModel` with `actionId = "Vcs.Log.ContextMenu"`; the changes tree's menu is `d@:376:DefaultActionGroup:4ba31cfb-…` |
| `response: AsyncActionGroupExpandResponse` | the top level's children and presentations, already computed |
| `place: String` | the place the items run with |
| `context: BePopupPositionContext` | `BePopupPositionDirectTransferContext(luxId = 2, x, y)` |

JetBrains Client's `ThinClientPopupsHost` handles it with `model.contextMenu.viewNotNull(lifetime) { _, menu -> showBeMenu(menu) }`. It only reads the property and never sets it back to null. Each new non-null menu replaces the open one. The top level is built from `menu.response` with no expand request; submenus are asked for with the usual `expandGroup`; chosen items run with `menu.place`. The position depends on the context type: `BePopupPositionDirectTransferContext(luxId, x, y)` is (x, y) from the top-left corner of the Lux panel with that id, which is the Git log's case. Other types are not placed by Ideate yet and open in the middle of the window. The `rdct.new.action.menu` registry path in the same class is not used and was not checked.

Ideate does the same: `ClientSession.showBackendMenu` gives the response to `ActionMenus.showSent` (which is `expand(..., firstAnswer = response)`), and `ClientScreen` shows the result with `MenuAt` at `surface.x + x`, `surface.y + y` in dp, where `surface` is the tool window's Lux panel found by `BackendToolWindowViews.panelPlace(luxId)`. The right click reaches the backend as a press with `BUTTON3` and `popupTrigger = true` (`LuxDialogView.luxPointer`); without that the backend opens no menu.

The timestamps Ideate sends with the items are what JetBrains Client's timestamp providers give for a component in a tool window: `ProjectTimestampModel(projectId)`, `BeToolWindowIdTimestampModel("Version Control")` (`BeToolWindowIdTimestampModelProvider`) and `ControlTimestampModel(ToolWindowComponentId(projectId, "Version Control"))` (`ControlsIdTimestampProvider` with `ToolWindowComponentIdOwner`). The backend reads the last one as the window's selected tab's component, so an action sees that panel's data, e.g. the Git log's selected commits. The client's `ContextComponentTimestampModel` is a `TransientTimestampModel` and is never sent.

Live check on 263.7307.200: the right click on "Second commit" opened Copy Revision Number, Create Patch…, Cherry-Pick, Checkout Revision, Reset Current Branch to Here…, New Branch… and the rest at the click, with no submenus. Escape closes it, a left click selects the row with no menu, and the Project tree's menu is unchanged. Copy Revision Number copies the clicked commit: `6393906ee2f2…` for "Second commit" and `6318209548a0…` for "First commit". Without the `ControlTimestampModel` it ran but copied "". Not covered here: Show Diff in the changes tree's menu runs, but Ideate has no diff viewer and opens a plain `document-…` editor tab (as in pending row 63). A right click in a Run or Git console reaches Ideate's own console menu, because Ideate draws the console text itself.

## Addendum (2026-12-01, 06:05 IST): the context id of the panel under the click (pending row 88)

The items of a backend menu from a Lux panel in a tool window also need
`BeContextIdTimestampModel(contextId, BePoint(x, y))`:
- `contextId` is the `dataId` of the `BeneluxView` that holds the panel, e.g. 23 for the Version
  Control window's.
- `(x, y)` is the menu's `BePopupPositionDirectTransferContext` point, e.g. (131, 101).

JetBrains Client registers the same provider: `rdclient.actionTimestampProvider`
`com.jetbrains.rd.ui.bindable.views.BeContextIdTimestampModelProvider` in `intellij.rd.client.xml`.

| Timestamps sent | Example action | What happens |
|---|---|---|
| only `ToolWindowComponentId` | Branches tree → New Branch from 'master'… | the backend sees the Log tab's component, which has no selected branch. `GitSingleRefAction.getRef(e) ?: return` returns quietly: `GitCheckoutAsNewBranch ran`, but no dialog. |
| with `BeContextIdTimestampModel` | the same | the backend sees the branches tree under the click, and the dialog "Create Branch from master" opens. Rename… is the same. |

The branches tree's separators come from the backend: one between each of its sections. Ideate
hides the invisible items and merges adjacent separators (`ActionMenus.tidy`). That leaves one
between every two visible items, as the sections each have one visible item here.

Correction (2026-12-01, 04:41 IST): the addendum headed "06:05 IST" (pending row 88) was not taken from the clock; it was written at 03:34 IST (commit 6684500).

## Addendum (2026-12-23, 10:20 IST): a shortcut right after typing (issue 520)

Seen on 263.7307.200, on a backend that had just started, with a letter typed 0 to 40 ms before
Reformat Code. The key was lost in two ways:

| Backend's answer | Reason | Ideate before | Ideate now |
|---|---|---|---|
| `update`: "Task finished in Cancelled state" | `PatchEngineRetryException`: "The offset was changed beyond recovering". The caret in the request names a text version the backend has already dropped, e.g. `RdDocumentVersion(2, …)`, or -1 before the first text | took it as "disabled" | asks again with the current caret, at most 5 times in all (`ActionMenus.UPDATE_TRIES`) |
| `RdCallActionRequest`: `RdRetryResponse` "Caret position was changed" | the letter arrived between the `update` and the run | logged "did not run" | sends the pending edits again, then asks for the action again, for at most 3 s after the first run (`ActionMenus.REPEAT_MS`) |

- `BackendAsyncActionHost.executeRequest` turns `PatchEngineException`, `ProcessCanceledException`
  and `IndexNotReadyException` into `CancellationException`. So Cancelled means "can't tell now", not
  "disabled". An `update` runs nothing, so asking twice is safe.
- After an `RdRetryResponse` the backend drops every request with the older retry timestamp without
  an answer (docs/edit-protocol-backend.md 2.5). Ideate did not send the pending edits again when the
  refused request was an action; now it does (`ClientSession`, `responsesWithTime`).
- `ActionMenus.retry(id)` repeats only the runs from the refused request on. Example: action 7, then
  edit 8 is refused: action 7 was processed, so it is not repeated. Action 9 was dropped, so it is.

### How long a key waits

IntelliJ (`IdeKeyEventDispatcher.processAction`, `Utils.runWithPotemkinOverlayProgress`; read in the
community sources, not watched live) blocks the UI thread with no limit. Keys typed meanwhile come
after the action. After 3 s (`DEFAULT_PROGRESS_DELAY_MILLIS` = 300 ms, times 10) an overlay shows
"⎋ to cancel, ⌘D to dump threads (N sec)", and the keys queued so far are dropped.

JetBrains Client asks once for all candidate actions (`rearrange`,
`FrontendActionUpdateInterceptor.runUpdateSessionForInputEvent`) and skips the backend's actions when
it isn't connected. That class doesn't repeat a cancelled request; whether something above it does
was not established.

Ideate has no overlay and gives the key up after 3 s, on Android after 1 s (deviation D31 in
docs/deviations.md).

### Checked

`ShortcutAfterTypingLiveTest` (Reformat Code 0, 20, 40 and 100 ms after a letter, 8 rounds, a fresh
backend each time) on a file with 40 and one with 1500 lines: both answers above came up in both
runs, and each of the 32 presses ran exactly once.

Open: issue 525 (a patch with 1500 changes blocks the session for 6 to 11 s, so a key pressed then is
given up) and issue 526 (a letter typed right after the shortcut can go in before a repeated action).

## Addendum (2026-12-23, 19:10 IST): ids the backend makes up (issue 615)

An action without a fixed id gets one from the backend, e.g. `d@:252:DefaultActionGroup:90b47085-…`
(`ActionProvider.makeDynamicId`). The backend forgets it 30 s later (`DynamicActionsIdHolder`, checked every 10 s)
unless the client confirms it with `AsyncActionsModel.syncRegisteredActions`:

| Client sends | Backend does |
|---|---|
| `added = [d@:252:…]` | keeps the action until the id is given back or the connection ends |
| `removed = [d@:252:…]` | forgets it |
| nothing | forgets it after 30 s; a group asked for by it is then empty |

**JetBrains Client.** `FrontendRegistrar` (intellij.rd.client) holds its action objects weakly. A new dynamic id is
`added`; when its action object is collected, the id is `removed`. `FrontendActionsRegistrationHost` sends what changed
every 10 s.

**Ideate.** The same, in `session/FrontendRegistrar.kt`, one for a connection, because two projects can hold the same id.
Ideate has no action objects; its buttons, menu rows and the backend's controls hold the id string that came in the
model, so the registrar holds that string weakly (`java.lang.ref.WeakReference`, on desktop and Android). Code that
copies such an id must keep the original string as well, or the id is given back too early.

Ids are registered where they come in: every answer for a menu or toolbar (`ActionMenus`), the run widget, a tool
window's header lists (when the project opens, not when the window first shows), its content's toolbar, and the
connection popup's Ports tab.

Live, 2026-12-23: the Ports tab's + menu left open for 65 s, then a row chosen: it ran. Database's Refresh and Open
Console: the backend still answered for them 96 s after their ids came. Unused ids went back 10 s after the first answer.
Not checked: a phone. Not registered: the actions the backend announces by itself (`registerActions`), which Ideate
keeps for Search Everywhere and the keymap; none with a dynamic id has been seen there, but nobody looked for one.

## Addendum (2026-12-24, 13:49 IST): a refused action keeps its place (issue 526)

Type `a`, press Reformat Code, type `b` at once, and the backend refuses the action's run
("Caret position was changed"):

| | Sent again | Order on the backend |
|---|---|---|
| Before | `a`, `b`, then a new `update` for the action, then its run | `a`, `b`, Reformat Code |
| Now | `a`, the action's run, `b` | `a`, Reformat Code, `b` |

JetBrains Client holds edits and actions in one queue and sends what is pending again in that order
(`FrontendAsyncRequestExecutorNew.resendPendingRequests`). Ideate has the edits in each editor's
`EditSession` and the actions in `ActionMenus`; `ClientSession.resendInOrder` puts both back in the
order of their request ids.

- The action goes with the carets it had when it was pressed (`EditSession.actionTimestamps(beforeRequest)`),
  not those after `b`.
- There is no second `update`: its answer takes a few milliseconds, and later letters went first
  meanwhile. The presentation of the first `update` is sent again.
- The limits stay: 3 s after the first run (`REPEAT_MS`), `UPDATE_TRIES` in all.
- An edit that is refused twice is given up, and its editor's later edits are replayed first; an
  action then runs after them, at the carets of that time.

Live (`ShortcutAfterTypingLiveTest`, now with a letter right after the shortcut; 40 lines, a fresh
backend): 32 presses, one refused, each ran exactly once, and all 64 letters were there in the order
they were typed.

The wait of up to 3 s for the first answer (D31) is unchanged.

## Addendum 2026-12-24 20:40 IST: a success answer doesn't say that the action ran (`#734`)

| | What it says when the backend refuses, e.g. Debug while its editor component isn't showing |
|---|---|
| Backend's log | `WARN ActionManagerImpl - Action is not performed because target component is not showing: action=Debug` |
| Answer | an ordinary `RdSuccessResponse` |
| Ideate's log, before | `Debug ran` |
| Ideate's log, now | `Debug answered` |

`ActionManagerImpl.performWithActionCallbacks` returns `AnActionResult.ignored(…)`, and the backend's
`BackendCallActionRequestProcessor` drops it (263.7307.200). So no client can know, and Ideate shows nothing, as
JetBrains Client does (read in `FrontendAsyncActionHost`, not tried). When an action does nothing, look into the
backend's log. Older notes in these docs still quote `… ran`.

## Addendum (2026-12-25, 10:23 IST): the Project tree's menu beside JetBrains Client's (issue 856)

Both sides with the same backend (263.7307.200), a right click on `Notes.md` and a wait of 10 s. The answer of
`asyncActionsModel.expandGroup` is one answer to one request: no update follows it, so nothing was missed later.

| Item | Ideate, before | JetBrains Client | Why, and what Ideate does now |
|---|---|---|---|
| Bookmarks | grey, empty | Add Bookmark F3 | Ideate's context left out the tool window; `contextBookmark` looks for `TOOL_WINDOW` = Project. `projectMenu` now sends `toolWindowContext`, as an action on the tree does |
| Helm, Open in Browser | grey, empty | left out | Flags `0x8d2` hold `0x40`, `IS_HIDE_GROUP_IF_EMPTY`. `MenuTree` now leaves such a submenu out when it has no visible item, as `ActionUpdater.expandGroupChild` does, in every menu |
| Find Usages | grey | on | It was in `UNSHOWN_ACTIONS`, though the Find window shows its result by now. Taken off the list, for every context menu |
| Download File to Local Machine | grey | on | The backend sends it enabled (`0x883`), but Ideate can't receive a file: stays grey, #869. Since 2026-12-27 it is on in Ideate, see [file-transfer.md](plans/file-transfer.md) |
| Open in Terminal | missing | on | An action of the client (`Terminal.OpenInReworkedTerminal`); the backend's own hides itself with the new terminal: #868 |
| Add to Agent Context | missing | on | It belongs to JetBrains Client's own AI features, which Ideate doesn't have (D103) |
| Inspect Code… | under Analyze | also in the menu itself | IntelliJ with Java shows it only under Analyze too. Ideate stays with that (D103) |

A submenu with `0x892` (no `0x40`) and no visible item stays, disabled. Section 3 above is from November: what else
of its list can be shown by now is #870.

## Addendum (2026-12-25, 10:54 IST): Open in Terminal in the Project tree's menu (issue 868)

The backend sends its own `Terminal.OpenInTerminal` hidden (`0x880`) while the new terminal is on. The client adds
`Terminal.OpenInReworkedTerminal` (`RevealFileInReworkedTerminalAction`) as the last item of `RevealGroup`. Ideate
does the same in `ClientSession.projectMenu`; `ClientItem.last` says that an item goes to the end of its group.

| Row | The new tab starts in |
|---|---|
| `project/Notes.md` | `project` |
| `project/src` | `project/src` |
| the project's root | `project` |
| External Libraries | no item: the row has no path |

The folder goes into the new tab's start options (`TerminalSessions.open(workingDirectory)`), the field a split and a
stored tab already use, so nothing is typed into the shell. The Terminal window opens and gets the keyboard.

Live (263.7307.200), `pwd` typed without a click: right for the file, also as the window's first tab, and for the
folder. The root is checked by a test only. In JetBrains Client the item has the same place, text and icon.

Two limits. Without IJent the classic session starts in the project's folder, because its model has no field for one.
And when the backend sends `RevealGroup` as a submenu (three or more visible items), IntelliJ calls the item
"Terminal"; Ideate still says "Open in Terminal". Not tried with such a project.

## Addendum (2026-12-25, 11:29 IST): the Open In submenu (issue 876)

`RevealGroup` is a `SmartPopupActionGroup`: a submenu from three visible items on. The backend decides that without
the client's own Open in Terminal, so with two items of its own it sends the group as not a submenu, while JetBrains
Client counts three. Seen in JetBrains Client 263.7307.200, a right click in Project; Ideate now shows the same:

| Row | Remote on GitHub | Below Open in Right Split |
|---|---|---|
| `page.html` | no item for it (not committed) | Open in Browser ▸, Open in Terminal |
| `page.html` | yes | Open In ▸: Browser ▸, View in Browser, Terminal |
| `Find.java` | yes | Open In ▸: View in Browser, Open in Terminal |

The last row is a submenu of two with the long name. `SmartPopupActionGroup.update` counts Open in Browser, which is
visible but empty for a Java file and is left out afterwards; `RevealGroup.postProcessVisibleChildren` counts what
is left, and gives the short names (`<override-text place="RevealInPopup">`) only from three on. This is read from
the sources and fits what was seen. `MenuTree` counts the same two ways (`isOpenInSubmenu`, `inOpenIn`).

The first row wasn't looked at live in Ideate, only in the test. One difference is left: JetBrains Client shows a
globe icon at Browser, Ideate none.

## Addendum (2026-12-25, 11:25 IST): items Ideate greyed out itself, tried again (issue 870)

Tried with the backend 263.7307.200 on macOS, with `UNSHOWN_ACTIONS` and `UNSHOWN_GROUPS` switched off. Issue 870
has the result of every row. Taken off the lists, for context menus and the main menu:

| Item | What opens in Ideate |
|---|---|
| Run, Debug, More Run/Debug (`RunContextPopupGroup`, `RunContextGroupMore`) | the Run, Debug and Coverage windows; Profile: the Run window, then the Profiler window with its flame graph; Modify Run Configuration: its dialog. The Run window keeps the title of its first run, as the backend sends no other (#889) |
| Local History: Show History, for Selection, Project History | the dialog with the versions and the diff; its title bar is empty (#882) |
| Recent Changes | the Local History window, tab Recent |
| Compare With… (`CompareTwoFiles`), Compare File with Editor | a file chooser, then a diff tab; a diff tab |

This replaces the reasons of November (section 3 and "Greyed out") for these items. The hierarchies work too, but
stay grey in context menus until #880. The lists in `ActionMenus` say for each id that is left why it stays.

A shortcut doesn't look at the lists: it asks the backend and runs the first enabled action, so these items' keys
ran before too. ⌘D on a changed file opens the diff against Git, not Compare With…, although the menu shows ⌘D there:
IntelliJ orders the two the same way (`VcsActionPromoter`).

## Addendum (2026-12-27, 23:56 IST): the hierarchies are off the grey list (issue 880)

Tried with the backend 263.7307.200 on macOS. Type, Method and Call Hierarchy are no longer in `UNSHOWN_ACTIONS` and
`MAIN_MENU_SHOWN_ACTIONS`; this replaces what the tables above say about them.

A hierarchy run while the Hierarchy window is open takes the place of its only tab
(`BrowseHierarchyActionBase.createAndAddToPanel`). The backend then sends two states at once:

| Time | State of the tool window |
|---|---|
| 23:55:04.372 | `Hidden` |
| 23:55:04.408 | `ActiveAndFocused` |
| 23:55:04.431 | `Active` |

Before, Ideate closed the window at `Hidden` and missed the second state. It also must not answer the first one with
`Hidden` any more once the second is there: the backend then empties the new hierarchy ("Nothing to show"). Seen
live: six Call Hierarchies in a row, then a Type and a Method Hierarchy; the window stayed and was filled each time.

Left: after a client connected a second time to the same backend, hierarchies do nothing (issue 968; the backend's log
has the errors). Related Symbol stays grey: with a result, the rows of its list stay at "Loading…" (issue 967).

## Addendum (2026-12-28, 00:45 IST): Type Info is off the grey list (issue 964)

Tried with the backend 263.7307.200 on macOS. This replaces the row "ran; nothing reached Ideate" under "Greyed out".

| Item | What the backend sends | In Ideate now |
|---|---|---|
| Type Info on an expression | a hint with a label, `int`; first the list "Expressions" when several fit | shown above the caret |
| Type Info on an empty line | a hint with an error label, "No expression found" | shown, with icon and the error background |
| Parameter Info | its own model, no hint | worked before |
| Context Info | a hint with a `BeEditorFragment` | not drawn, stays grey (issue 972) |
| Show Siblings | not run; `ShowSiblingsAction` is a `ShowImplementationsAction`, the popup of Quick Definition | stays grey |

How the hints arrive and close: `lux-protocol.md`, addendum of the same day.

## Addendum (2026-12-28, 01:20 IST): rows of a list that come again (issue 967)

A list of code elements drawn by `PsiElementListCellRenderer`, e.g. Related Symbol, opens with "Loading…" in each row. The names are worked out in the background
(`PsiElementBackgroundPresentationComputer`); then the list's model reports a change of its contents. The backend
answers that about 300 ms later: it clears the rows (`StepPopupContent.items`, or the children of a chooser's
`BeTreeGrid`) and adds each one again. Nothing else in the popup changes, and `loaded` doesn't come a second time.

Ideate read the rows once, at `loaded`. It now follows the list and, 50 ms after a change, reads all of it again; the
selected place stays (`ListPopupImpl.onModelChanged`), or is the row the backend selected in a chooser. Related Symbol
is off the grey list.

Tried with two tests of a class: Related Symbol opened with "Loading…" and had the names 0.4 s later; a choice after
that opened the right file. Go to Test's list has its names from the start and didn't come again. The other users of
the renderer (gutter icons with several targets, Move Class to Module, the choosers of some quick fixes) are not tried.

The margin around a heading inside a row (0, 3, 0, 3 around "Tests") belongs to the heading. Ideate took it for the
row's, so the first row under a heading stood 8 further left than the others.

## Addendum (2026-12-28, 03:10 IST): the module in Go to Test's list (issue 973)

A row of Go to Test's list, e.g. a test in the package `first`, is a `BeGrid` with these cells:

| Cell | Example | Alignment |
|---|---|---|
| icon | the class icon | left |
| name | `ShapeSidesTest`, in the file's colour (red: not in Git) | left |
| package | ` (`, `first`, `)`, each a grey `BeRichText` | left |
| module | `project-java` | `BeAlignment.Right` |
| icon | the module's | left |

Ideate joined all texts, so the row read "ShapeSidesTest (first)project-java", without colours and without the module's
icon. A right-aligned cell behind the row's text, and what follows it, is now the row's `location`: it stands at the
row's right end with its icon, as `GotoTargetRendererNew` lays it out. A list popup's texts keep the colours the backend
sends; a selected or greyed row has one colour. In a tree the location is appended to the text.

Tried with two tests of a class in the light theme and compared with JetBrains Client in the dark one.

## Addendum (2026-12-28, 03:46 IST): a submenu's icon (issue 886)

The backend sends an icon for a group as for an action, e.g. the globe of Open in Browser in the menu of an HTML file.
Ideate's menus had it but never drew it. They do now, as `ActionMenu.updateIcon` does, so other groups show theirs as
well, e.g. Diagrams. Seen in the editor's menu in the light theme.

## Addendum (2026-12-28, 11:59 IST): a button without a text, and Context Info (issues 990, 972)

An action that makes its own component (`CustomComponentAction`) can come without a text. `HideCoverageInfoAction` in the
hint of a line's coverage has the flags of a visible, enabled action (0x883) and the text null: its text is that of the
`LinkLabel` in `createCustomComponent`.

| Step | Value |
|---|---|
| Ideate asks | `asyncActionsModel.getComponent` with `ActionComponentRequest(actionId, place, factoryId, projectId)`, e.g. the place of the hint's toolbar and a new `factoryId` |
| The backend answers | the component as a control, for a link a `BeLink`; its `content` is the text |
| A click | runs the action by its id, as for the other buttons, and closes the hints as the link's `doClick` does |

`ClientSession.withLinkTexts` does this for the toolbars of hints only. The project widget asks the same way
(`ProjectWidget`).

Context Info: Ideate draws a `BeEditorFragment` in a hint now, but the entry stays grey. JetBrains Client shows nothing
for it either, tried with the caret in a method whose first line is scrolled off the top; the reason isn't known.

## Addendum (2026-12-28, 13:38 IST): Related Symbol's rows and title (issue 976)

A row's icon can be a `RowIconModel`: several pictures side by side, e.g. a class and the open lock of a public class.
Ideate drew only the first one; it now draws all, 16 each. The grey file name comes with the row's own colours (see the
addendum of issue 973).

A popup's title is bold and in the middle, 39 high with one line of text: 12 above it and 10 below (`TitlePanel`,
`JBUI.CurrentTheme.Popup.headerInsets`). Ideate had that for its own lists and now uses it for the backend's popups as
well. Measured in JetBrains Client on "Choose Target".

The line "Press F1 to toggle preview" under the list comes as `BeAbstractPopup.settings.adText`. Ideate has no intention
preview, so F1 would do nothing there, and the line isn't shown.

## Addendum (2026-12-28, 21:09 IST): the greyed menu items tried again (issues 870, 1042)

The list above greys `AnalyzeMenu` and `FoldingGroup` as whole groups. That is over: no group is greyed any more, only
the items below. Tried on macOS with backend 263.7307.200.

| Item | Result | Now |
|---|---|---|
| Fold Code Block, Expand/Collapse Doc Comments | works | follows the backend |
| Fold Selection / Remove Region | the region is made but stays open, and the selection stays; JetBrains Client does the same | follows the backend |
| Show Bytecode | works | follows the backend |
| Code Cleanup, Silent Code Cleanup | dialog, then a notification; tried on a file with nothing to clean up | follows the backend |
| Configure Current File Analysis | the popup is complete; nothing was chosen | follows the backend |
| Infer Nullity | both dialogs are complete; cancelled at the question about adding the annotations library | follows the backend |
| Dependencies, Backward, Module and Cyclic Dependencies | work | follow the backend |
| Data Flow from Here | works; Data Flow to Here, the same window, wasn't clicked | follow the backend |
| Locate Duplicates | works, see below | follows the backend |
| Inspect Code | the tab with the results is missing in Problems (issue 1044) | grey, in the main menu too |
| Run Inspection by Name | the popup's field takes no letters (issue 1043) | grey, in the main menu too |
| Show Diagram | the diagram's editor gets no tab (issue 1046) | grey |
| Quick Definition, Quick Type Definition, Show Siblings | the popup shows no code (issue 1047) | grey |
| Vulnerable Dependencies | not tried: it can ask a server about the project's libraries | grey in context menus |
| Compare with Clipboard and the database items | not tried: the clipboard, no database | grey |

Expand, Collapse and the Expand to Level items are missing or grey in the editor's Folding menu: they run in the client,
so the backend doesn't send them (issue 1045).

**A tool window whose last tab closes.** For Duplicates the backend sends the hide request and takes the window's button
away at the same time. Ideate looked the window up by its button, found none and left it on screen, empty. It now finds
the open window itself. The focus goes to the editor also when the window was only about to get it: the press on the
tab's cross asks for the focus while the window already goes.

## Addendum (2026-12-28, 21:52 IST): the client's rows in Folding

Issue 1045. In the editor's context menu the backend sends `FoldingGroup` without the actions that run in the client
(`ActionRemoteBehaviorSpecification.Frontend`): Expand, Collapse, their Recursively and All forms, Toggle Folding, and the
levels 1 to 5 of Expand to Level and Expand All to Level. JetBrains Client (263.7307.200) shows them all, in the order and
with the lines of `FoldingGroup` in `LangActions.xml`.

- `MainMenuClientItems.withFoldingRows` puts the same rows into the context menu's Folding that the main menu's gets
  (`ROWS`, menu Code). They act on the editor that was clicked.
- `MainMenuClientItems.withFoldingLines` adds the lines that are missing, in both menus.
- Toggle Folding (`ExpandCollapseToggleAction`) is new: `Folding.toggleAt` turns the only region that starts on the caret's
  line, else the innermost one around the caret.

**Addendum, 28 Dec 2026, 22:23 IST.** Quick Definition (`QuickImplementations`), Quick Type Definition and Show Siblings show their popup with the
source now, so they are no longer grey in the menus (issue 1047, [plans/quick-definition.md](plans/quick-definition.md)).

**Addendum, 28 Dec 2026, 23:05 IST.** Show Diagram opens its diagram in a tab, so it is no longer grey in the menus (issue 1046,
[lux-protocol.md](lux-protocol.md)).

**Addendum, 28 Dec 2026, 23:40 IST.** Vulnerable Dependencies was tried in JetBrains Client (263.7307.200) and in Ideate, on a project without
libraries: nothing opens in either, and no account or consent is asked for. The tab comes from the module
`intellij.packageChecker.securityTab`, which needs `intellij.platform.monolith`, and a remote-development backend leaves that
out (its log lists it as excluded). The item stays grey, now in the main menu too (issue 1061).

**Addendum, 29 Dec 2026, 03:29 IST.** Four gaps against JetBrains Client are closed.

- An editor tab's menu has the backend's rows now (issue 1094). Ideate asks for the group `EditorTabPopupMenu` in the place
  `EditorTabPopup`, with the file of the tab that was clicked, not the active one. Select In…, Open In ▸, Copy Absolute Path
  and Copy File Name are gone from it: IntelliJ's tab menu has none of them. The two copies are in Copy Path/Reference….
- The editor's own menu has Open in Terminal, which Ideate runs itself (issue 1095).
- Run and Debug in the context menus show their shortcuts (issue 1093).
- View ▸ Tool Windows lists the project's windows (issue 1096), see [plans/main-menu.md](plans/main-menu.md).

**Addendum, 29 Dec 2026, 07:47 IST.** More rows of JetBrains Client (263.7307.200), issue 1148.

- The gutter's menu ends with Configure Gutter Icons…, below a separator (`GutterIconsConfigurable.ShowSettingsAction`). It is
  the client's own row and opens Editor, General, Gutter Icons. Configure Soft Wraps… is left out: its page, Editor, General,
  has no content in Ideate yet.
- Project's ⋮ has Edit Scopes… (`ScopeView.EditScopes`). The backend sends the row and runs it.
- View, Active Editor, Increase and Decrease Font Size change one editor only, one step at a time from 8 to 40. "In All
  Editors" goes on from the active editor's size and takes its own size away. Consoles and diffs have no size of their own,
  and an editor's size isn't kept when its file is closed or Ideate is started again.
- Not checked: a phone and a tablet.

**Addendum, 29 Dec 2026, 08:19 IST.** Appearance in the gutter's menu has the client's three rows, before the backend's Show
Sticky Lines and Breadcrumbs (`EditorGutterPopupMenu.Appearance`, issue 1154). They change all editors.

- Show Line Numbers and Show Indent Guides also change the selected editor if it was switched by itself in View, Active Editor
  (`ToggleShowLineNumbersGloballyAction.setSelected`).
- Breakpoints Over Line Numbers (`ShowBreakpointsOverLineNumbersAction`) is grey while no line numbers are shown. With it off a
  breakpoint is an icon at the right edge of the icons area, and the line keeps its number. A click on that area sets or
  removes the breakpoint, a click on the number doesn't. A second icon in a line makes the area wider, so the text moves to
  the side, as in IntelliJ. With it on but no line numbers the icon is the first from the left.
- All three start as JetBrains Client stored them (`editor.xml`, and `showBreakpointsOverLineNumbers` in `ui.lnf.xml`). A
  choice made in Ideate is kept in Ideate's own file.
- Highlight Only Current Declaration is still missing.
- Not checked: a phone and a tablet.

## Addendum (2026-12-29, 08:59 IST): issue 1155, Cache Recovery

A group the client has itself is named in its parent only by an `ActionStubModel`, without text. The answer can still hold
the group's rows. Cache Recovery (`CacheRecovery`, `CacheRecoveryActionGroup`) in File and in Project's context menu is such
a group: `children["CacheRecovery"]` has eight rows, `presentations` their state. Ideate dropped every stub, so it showed no
submenu in Project and a grey row in File. Now `MenuTree` makes the submenu from the rows sent; the group's text is the
client's own. With no visible row there is no submenu. Every other stub stays out as before.

| Row | In File | In Project, on a file |
| --- | --- | --- |
| `CallSaul` | "Repair IDE", `0x983` (visible) | "Repair IDE on File", `0x983` (visible) |
| the other seven, e.g. Rescan Project Indexes | `0x980` (hidden) | `0x980` (hidden) |

The seven show only in an IDE in internal mode. What Repair IDE does (`Saul.kt`, `RecoveryWorker`): it runs the steps from
the highest `performanceRate` down, one at a time. The first, Refresh Indexable Files (9999), reads the files from disk
again and starts at once. After each step a notification offers "Everything Works Now", which stops, and the next step.
On a file only the first two steps apply (the second is Rescan Project Indexes, 9990). From File it goes on to reopening
the project, dropping the indexes and restarting the backend, each only after its button is pressed.

Test: `ActionMenusTest.cacheRecoveryShowsTheRowsTheBackendSent`.

Looked at in the running app on a Mac: the submenu in both menus; "Repair IDE on File" on a text file, whose notification
came at once with both buttons; "Everything Works Now" closed it and nothing more ran. Not checked: "Repair IDE" from File
and the buttons that start a next step (never pressed), a phone, a tablet.
