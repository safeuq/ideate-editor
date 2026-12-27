# Structure tool window: Logical and Physical views (#241)

Issue: https://github.com/safeuq/ideate-editor/issues/241. A file with several structure views
(a Spring bean class has Logical and Physical) showed only the first in Ideate.

## How IntelliJ does it

- `StructureViewWrapperImpl.rebuildImpl` (platform/structure-view-impl/.../StructureViewWrapperImpl.kt):
  for a `StructureViewComposite` it adds one content tab per `StructureViewDescriptor`, named
  `view.title`. Logical comes first, then Physical (`StructureViewBundle`:
  `structureview.tab.logical=Logical`, `structureview.tab.physical=Physical`).
- The selected tab is `StructureViewState.selectedTab`, saved on rebuild and on project close.
- JetBrains Client draws the Structure window from the backend (a Lux view), with the tabs in the
  client's tool window header.

## What Ideate gets over the wire

- The rd structure tree (`CodeStructureTreeModel`) is the composite's first view: Logical when the
  file has one. For `GreetingService` (a `@Service`) it is 12 nodes:
  `GreetingService › Autowires › Greeter › Autowired In / Methods`, `Autowired In`, `Methods › welcome()`.
- `StructureTreeApi.createStructureViewModel(projectId, id, fileEditorId, fileId)`
  (`BackendStructureTreeService`, line 143) builds the **Physical** view of a
  `PhysicalAndLogicalStructureViewBuilder`. Probe on the scratch Spring project, 56 ms after the rd tree:

| Field | Value |
|---|---|
| `rootNodeShown` | `false` |
| `minimumAutoExpandDepth` | `2` |
| sorters | `KIND` (on), `VISIBILITY_SORTER` (off), `ALPHA_COMPARATOR` (on) |
| node providers | `SHOW_INHERITED` (off) |
| `nodes` flow | first JSON `null`, then a `TreeNodesDto` |
| `rootNode` | id 0, `GreetingService.java` |
| `nodes` | `GreetingService` (id 1, parent 0, index 0), `welcome(): String` (id 2, parent 1, index 0), `greeter: Greeter` (id 3, parent 1, index 1) |
| `deferredProviderNodes` | a UID string |

  The backend sorts; `index` is `wrapper.index` (`processTreeElement`).
- No RPC says whether the file has a Logical view. Ideate compares the two trees: when the names
  below the root differ (order aside), the file has two views (`StructureViews.differ`).

## Measured in JetBrains Client 263.7307.200 (intellij-inspector, scale 2.0)

Structure tool window header, `GreetingService.java` open:

| Part | Class | x | Width | Height | Insets (L/R) | Font |
|---|---|---|---|---|---|---|
| Title "Structure" | `TabContentLayout$2` | 0 | 88 | 41 | 12 / 16 | Inter 13 bold |
| Tab "Logical" (selected) | `ContentTabLabel` | 88 | 68 | 41 | 12 / 12 | Inter 13 plain |
| Tab "Physical" | `ContentTabLabel` | 156 | 75 | 41 | 12 / 12 | Inter 13 plain |
| Header toolbar | `ToolWindowHeader$toolbarPanel$1` | 246 | 98 | 41 | 12 / 8 | 3 buttons: view options (eye), Options, Hide |

- The tab labels are the same `ContentTabLabel` pills as the Problems window, so Ideate reuses
  `HeaderTab` after the title and `Islands.headerTitleEndInset` (16).
- Logical is selected when the file opens. The Logical tab's root row is the bean,
  `GreetingService demo | SINGLETON`, shown.
- The inspector's click lands on a component's centre and could not select the Physical label, so
  the Physical content is taken from the probe above.

## Ideate's design

- `ClientSession.followPhysicalStructure(path)` opens a `createStructureViewModel` for the selected
  file, collects its `nodes` flow into `StructureViews.physicalTree`, and closes it
  (`structureViewModelDisposed`) on file change or when Structure hides, as
  `StructureUiModelSession`/`callDisposeModel` do.
- `SessionState.structurePhysical` is set only when the Physical tree differs from the rd tree, so
  a plain class shows no tabs.
- Header: title, then `Logical` and `Physical` `HeaderTab`s. Logical shows the rd tree, Physical
  the RPC tree. A Physical row navigates with `navigateToElement(projectId, id, elementId)`;
  Logical rows move the caret as before.
- Collapse All works on the shown tab's tree.

## Gaps left (issues)

- The selected tab is kept in memory only; IntelliJ saves it per project (`StructureViewState`).
- Physical's root (`GreetingService.java`) is shown; IntelliJ hides it (`rootNodeShown:false`).
  Ideate's rd tree also shows its file root, so both tabs keep one rule for now.
- Sorters and node providers from the model (`KIND`, `ALPHA_COMPARATOR`, `SHOW_INHERITED`) are not
  offered; the eye button (view options) is not drawn.
- IntelliJ's Structure header has no Expand All / Collapse All buttons; Ideate's has.

## Live check (2026-12-16, scratch Spring project, backend 6010)

- `GreetingService.java`: header `Structure  Logical  Physical`, Logical selected; Logical shows
  the rd tree (Autowires / Autowired In / Methods). Physical shows `GreetingService.java ›
  GreetingService › welcome(): String, greeter: Greeter`.
- Physical `greeter: Greeter` click: caret to 9:19 (`navigateToElement`).
- `Plain.java` (no Spring view): no tabs, the plain tree.

## Addendum (2026-12-16, 14:38 IST): no Expand All / Collapse All in the header (#476)

- IntelliJ's new UI puts them in the gear menu (`StructureViewComponent.getDotsActions` →
  `setAdditionalGearActions`), but JetBrains Client's Structure ⋮ menu, measured with the
  inspector on GreetingService.java, has none: Navigate with Single Click (on), Always Select
  Opened Element, Group Tabs, View Mode, Move to, Resize, Remove from Sidebar.
- Ideate's Structure header now has no buttons of its own (`headerActions` in ClientScreen.kt,
  test HeaderActionsTest). Folding rows by hand still works.
- Ideate's ⋮ menu has View Mode, Move To and Resize only; Navigate with Single Click, Always
  Select Opened Element, Group Tabs and Remove from Sidebar are not offered (issue filed).

## Addendum (2026-12-16, 14:52 IST): the file root is hidden (#474)

- JetBrains Client's `ProtocolStructureViewBuilder.isRootNodeShown()` returns `false` (bytecode,
  `intellij.rd.client.jar`), and the Physical model says `rootNodeShown: false`. Ideate now keeps
  that in `StructureTree.rootShown` (false for the rd tree, the model's value for Physical) and
  `toProjectTree` drops `nodes[0]`, so its children are the top rows. Tests: StructureRootTest,
  StructureViewsTest.rootShownComesFromTheModel.
- Live (backend 6010): Plain.java shows `Plain` on top; GreetingService's Logical tab shows the
  bean on top, its Physical tab the class.
- The bean row reads `GreetingService`: the rd node's `name` and `shortName` are both that, and
  JBC's rd presentation has no location string. JBC's `GreetingService demo | SINGLETON` comes
  from another path; issue 478.

## Addendum (2026-12-16, 15:04 IST): the tab is kept per project (#473)

- IntelliJ: `StructureViewWrapperImpl` writes the selected content's `tabName` into the project
  service `StructureViewState.selectedTab` (workspace file) on rebuild and on project close, and
  selects that tab when a composite view is built again.
- Ideate: `SessionState.structureTab`, set by `ClientSession.setStructureTab`, which writes
  `<component name="StructureViewState"><option name="selectedTab" value="Physical" /></component>`
  into JetBrains Client's workspace file (`JetBrainsWorkspace.saveStructureTab`);
  `reopenEditors` reads it back. Ideate saves on each tab click rather than on rebuild; the
  stored value is the same. Test: JetBrainsWorkspaceTest.structureTabRoundTrip.
- Live: Physical chosen, app restarted, Physical still selected; the scratch workspace file held
  the component above.

## Addendum (2026-12-16, 15:09 IST): JetBrains Client's Structure is a backend Lux panel (#475, #478)

Measured with the inspector in JetBrains Client 263.7307.200 on GreetingService.java (backend 6010):

| Part | Component | Where it is built |
|---|---|---|
| Title, `Logical`, `Physical` tabs | `TabContentLayout$2`, `ContentTabLabel` (frontend) | the backend tool window's contents, one per view |
| Header: eye, Options, Hide | `ActionButton`s in `ToolWindowHeader$1`; the eye has no accessible name | backend title actions (`StructureViewWrapperImpl.updateHeaderActions`: the `Structure.ViewOptions` group when `AppMode.isRemoteDevHost()`) |
| Tree | `BeneluxView(luxId=2)` → `LuxFrontendPanel` | painted by the backend: its own `StructureViewWrapperImpl` and `StructureViewComponent` |

- So JBC does not use the rd `CodeStructureTreeModel` or `StructureTreeApi` for this window: the
  whole tree is the backend's Swing tree over Lux. That is why it has both tabs, the eye menu
  (Sort: By Kind, By Visibility, Alphabetically; Filter: Inherited; Group …, from
  `StructureViewComponent.getViewActions`) and the Logical root `GreetingService` with a grey
  `demo | SINGLETON` part, none of which the rd tree carries.
- JBC's Logical tab shows the bean as the top row with Autowires, Autowired In and Methods
  collapsed.
- The backend lists Structure in `toolWindowModel.availableToolWindows` (BackendToolWindows.kt
  notes its icon), and Ideate already shows backend tool windows with Lux panes
  (`BackendToolWindowContent`, `ProjectViews.showPanel`).
- The eye menu could not be opened with the inspector (no accessible name to click by); its
  entries above come from the source and the Physical model's actions (`KIND`,
  `VISIBILITY_SORTER`, `ALPHA_COMPARATOR`, `SHOW_INHERITED`).
- Open decision (head): show Structure through the backend tool window path, as JBC does, which
  would replace `StructureView` (rd tree + `StructureTreeApi` Physical tab) and cover #475 and
  #478; or keep the native tree and add the eye menu on top of `setTreeActionState` (Physical
  only; the rd tree has no sorter or filter call), which would need a D entry.

## Addendum (2026-12-16, 15:17 IST): spike, Structure through the backend tool window path (#475, #478)

Throwaway change, not committed: in `ClientScreen.kt` Structure was left out of the native
`StructureView` branch and added to `backendShown`, so it went through
`BackendToolWindowContent` like Gradle. Backend 6010, fresh start; Ideate desktop at 1200×800,
then 400×860 (phone size).

| Check | Result |
|---|---|
| Content arrives as a `BeneluxView` | Yes. Log: `Tool window Structure state Active`, then tabs `[""]` for `Main.java` and `["Logical", "Physical"]` for `GreetingService.java` |
| Tree | Backend Lux panel; rows have JBC's visibility marks; root `GreetingService` with grey `demo │ SINGLETON` (#478 covered) |
| Eye button | Shows in the header after the title; opens a menu through Ideate's menu code: Alphabetically, By Kind, By Visibility / Anonymous Classes, ✓Fields, Inherited, Lambdas, ✓Non-public / Members by Defining Type, Properties (#475 covered). Separators have no "Sort"/"Filter"/"Group" titles |
| Tap expand arrow | Works (Methods opened, `welcome(): String` shown) |
| Double tap a row | Selects it and moves the editor caret to 11:17 (navigation works) |
| Tabs | Shown, but a tap only moves Ideate's highlight: the content stays Logical and the backend's selected index stays 0. The first highlight came from Ideate's own `structureTab` (473), not from the backend. Gap to close if we take this path |
| Phone size (400×860) | Panel fits the width; text the same size as the native Project tree; tree too short to try scrolling |

Screenshots (scratch, not in the repo): `spike-desktop-1.png`, `spike-desktop-greeting.png`,
`spike-eye-menu.png`, `spike-tab-phys.png`, `spike-tab-logi.png`, `spike-expand.png`,
`spike-phone-structure.png`, `spike-phone-tap.png`.

Decision is the user's (via head): take this path (replacing `StructureView`, 241/474/473) or keep
the native tree.

## Addendum (2026-12-16, 16:04 IST): decision and build plan, Structure as Lux with the native tree as fallback (#475, #478)

The user decided (via intellij-head): Structure shows the backend's Lux window, as JetBrains Client does; the
native tree stays as the fallback, so it stays live and tested.

When the backend serves Lux [bytecode: `BackendToolWindowModeProvider.getDefaultMode` in
`intellij.platform.backend.split.jar`]: `Structure` is `PROJECTOR_INSTANCING` when
`remoteDev.toolwindow.structure.lux.enabled` is on, else `FALLBACK`. `BackendServerToolWindowManager` hands only
some modes to `BackendToolWindowHost.registerClientToolWindow`, which is what fills
`toolWindowModel.availableToolWindows`; with `FALLBACK` JetBrains Client uses its own frontend Structure
[inferred from the switch; the FALLBACK case was not seen live, this backend has the flag on].

| Part | Lux (backend lists `Structure`) | Fallback (not listed) |
|---|---|---|
| Rule | `structureIsLux(state.toolWindows)` in `ClientScreen.kt` | same, false |
| Content | `BackendToolWindowContent` (Lux panel, as Gradle) | `StructureView` (rd tree + RPC Physical), unchanged |
| Header tabs | `BackendHeaderTabs`, a tap → `selectBackendTab` → `content.selectedIndex` (as JetBrains Client selects a backend window's content) | Ideate's Logical/Physical `HeaderTab`s, `setStructureTab` |
| Shown to the backend | in `backendShown` → `setBackendToolWindowsShown` | `StructureVisibility` → `setStructureVisible` |
| Eye button | the backend's title action (`HeaderActions.TITLE`) | none |

Tests: `StructureLuxTest` (listed → Lux; not listed → native).

## Addendum (2026-12-16, 16:14 IST): the FALLBACK case checked live

With the backend started with `-DremoteDev.toolwindow.structure.lux.enabled=false`, it does not list `Structure` at all, so
before this fix the Structure stripe button was gone and the native tree could not be opened. `toolWindowButtons` now adds
Ideate's own `ToolWindow.STRUCTURE` when `structureIsLux` is false (test `anUnlistedStructureWindowStillHasItsButton`).
Live: the button is at left bottom and the native tree shows GreetingService, `greeter: Greeter` and `welcome(): String`, with no
Logical/Physical tabs, because with the flag off `PhysicalAndLogicalStructureViewBuilder.wrapPhysicalBuilderIfPossible` gives
the physical builder only.

## Addendum (2026-12-16, 17:02 IST): the ⋮ menu's navigation toggles (#477)

| Ideate ⋮ menu | Items |
|---|---|
| Before | View Mode, Move To, Resize |
| Backend list, sent as is | Expand All, Collapse All, Navigate with Single Click (on), Always Select Opened Element, then View Mode, Move To, Resize |
| After | Navigate with Single Click (on), Always Select Opened Element, View Mode, Move To, Resize |

- Where the list comes from: `StructureViewWrapperImpl` calls `setAdditionalGearActions(dotsActions)` in its
  content manager's `selectionChanged`. The backend's `HeaderActionsTracker` (backend.split,
  `BackendToolWindowHost.kt`) copies `toolWindow.decoration.actionGroup` into `additionalGearActions` only when
  the window turns visible (`isActive` flips). When Structure is already Active at connect, the copy is taken
  with no tabs yet (`tabs []` at the same millisecond) and is empty; hiding and showing the window sends all five.
  JetBrains Client reads the same model, so this is not changed in Ideate.
- Expand All and Collapse All come marked `FrontendOnly` (`ExpandAllAction` is
  `ActionRemoteBehaviorSpecification.Frontend`). JetBrains Client's `BackendIdeActionViewControlKt.toAnAction`
  (intellij.rd.ui) finds no client action for them and puts a hidden
  `EmptyAction.createEmptyAction("action.unavailable", null, false)` in their place. Ideate now leaves out every
  `FrontendOnly` header action (`shownOnClient` in BackendToolWindowViews.kt, test HeaderActionShownTest).
- Still missing: Group Tabs (`ToolWindowImpl.ToggleContentUiTypeAction`, tabs as a combo box) and Remove from
  Sidebar (`RemoveStripeButtonAction`). Both are IntelliJ's own window items that Ideate would build itself.

## Addendum (2026-12-16, 17:11 IST): JetBrains Client and the empty gear list

Checked on a scratch JetBrains Client 263.7307.200 (own idea.* folders, intellij-inspector) on backend 6010:

| Run | Order | Structure ⋮ menu in JetBrains Client |
|---|---|---|
| 1 | connect, show Structure (no file open), then open GreetingService.java (Logical/Physical tabs appear) | Group Tabs, View Mode, Move to, Resize, ─, Remove from Sidebar: no navigation toggles |
| 2 | restart backend and client with the same client folders | the client brought back its default layout: Project open, Structure hidden, no file open |

So JetBrains Client has the same timing: the gear list is copied when the window turns visible
(`HeaderActionsTracker`), and nothing asks again when Structure's content arrives later. The toggles show only
when Structure turns visible with a file already open (the #476 measurement). Structure open at connect does not
happen in JetBrains Client's own flow (run 2); in Ideate it does, because Ideate shows its saved windows at connect.
Nothing changed in Ideate for this.

## Addendum (2026-12-16, 17:39 IST): #484, holding Structure back until an editor is selected does not help

Tried: `backendShownIds` in ClientScreen.kt left a Lux Structure out of `setBackendToolWindowsShown` until
`state.selectedEditor` was set, so the backend would hear Structure turn visible with a file already open.

Live run (backend 6010, Structure open at connect, Main.java restored), Ideate's log:

| Time | Event |
|---|---|
| 17:38:53.204 | backend: Changing selected editor (Main.java) |
| 17:38:53.345 | Tool window Structure state Active (held back about 2.5 s, as meant) |
| 17:38:53.347 | Tool window Structure: tabs [], selected 0 |

The ⋮ menu still had only View Mode, Move To and Resize. So the empty list does not come from the file being
missing: the backend builds Structure's content (its tabs, and with them the gear list from
`StructureViewWrapperImpl.selectionChanged`) only after the window's first show, and `HeaderActionsTracker`
copies the list at that same show. The #476 measurement worked because it was a second show, with the content
already built. The change was not pushed.

Left to try: when a shown window's `tabs` turn non-empty for the first time, send Hidden and then Active once,
so the tracker copies the list again. That is a second visibility change that JetBrains Client never sends, so
it needs a D entry agreed first, and a check that the backend does not drop and rebuild Structure's tree on it.

## Addendum (2026-12-23, 17:28 IST): issue 359 part 1, a double click gives the editor the focus

A double click on a row in Structure, Project, Packages or Problems moved the caret or opened the file, but the focus stayed in the tool window, so typing afterwards did nothing in the editor. JetBrains Client: `EditSourceOnDoubleClickHandler` → `OpenSourceUtil.navigate(requestFocus = true)`. There are two ways in Ideate:

| Window | Who handles the double click | What Ideate does |
|---|---|---|
| Project, Packages, Problems (Ideate's own trees) | Ideate | `ClientScreen.onOpenedFromWindow` asks for the editor's focus |
| Structure (painted by the backend) | the backend, which sends an `OpenWithFocusRequest` | `ClientSession.followOpenRequest` counts `SessionState.editorFocusRequests` up, and the screen follows it |

The requests as traced on a live backend:

| Cause | `requestFocus` | `selectAsCurrent` | Editor takes the focus |
|---|---|---|---|
| tab restored at connect | true | false | no |
| click in Structure | false | true | no |
| double click in Structure | true | true | yes |

JetBrains Client doesn't look at what caused a request: `FrontendFileEditorHost` passes both flags to `openFile`, and `focusEditorOnComposite` only checks that the editor is still the shown one (or `forceFocus`). Ideate does the same.

A file that had no tab yet: the backend's request waits for the tab (`backendFocusEditor`). For Ideate's own trees the old editor had the focus and lost it when it went away, so a newly shown editor takes the focus when the editor had it last and no other view has it by then.

Not after a finger's press, in both ways (the type of the press; Compose's `InputMode` is no help, a mouse click sets it to Touch too): the editor's focus opens the soft keyboard, which would cover the text just shown. A single click leaves the focus where it was.

## Addendum (2026-12-23, 17:34 IST): issue 359, the phone

The backend's focus request also turns an upright phone back to the editor page (`onNavigated`), as a double tap in Ideate's own trees does. That holds for a finger too: only the editor's focus, and with it the keyboard, stays away.

## Addendum (2026-12-24, 15:51 IST): issue 677, ⌘F12

Until the popup (`FileStructurePopup`) is built, ⌘F12, Navigate | File Structure and the Actions tab show the
Structure window and give it the focus; a second press leaves it open. The popup comes next, measured first.

## Addendum (2026-12-24, 16:17 IST): issue 677, the File Structure popup, measured

JetBrains Client 263.7307.200, dark theme, `src/Greeter.java` with a field, methods and an inner class; sizes in dp.

| Part | Measured |
|---|---|
| Window | 540 × 539, in the middle of the project window; `AbstractPopup`, resizable and movable |
| Title | the file's name, 39 high, 13 bold, centred, text insets 12 above and 10 below; not active `Popup.Header.inactiveForeground` #73767C |
| Bar with the check boxes | 28 high (`Popup.toolbarHeight`), 10 on the left; three columns of equal width (166, the widest text), 10 between them; font 11; box 24 with its 4 insets |
| Texts | `Inherited members (⌘F12)`, `Anonymous classes (⌘I)`, `Lambdas (⌘L)` |
| Gear | 16 icon with 4 on both sides, at the right edge; the spinner (16) left of it while an update is pending |
| Tree | under a line of 1 (`Popup.Toolbar.borderColor`, here the same as the background) and above another; `Popup.background`; rows 24, 4 above the first, insets 12, the same as the Project tree |
| Rows | top row's icon at 34, its children 19 further in; the inner class stays closed (`minimumAutoExpandDepth` 2) |
| Typing field (`SpeedSearchBase.SearchPopup`) | 30 high with its border of 1 (`SpeedSearch.borderColor`), background `SpeedSearch.background`; magnifier 16 at 9, text at 35; as wide as the text, at least "Search", + 52; over the popup's top left; no match: text in `SpeedSearch.errorForeground` |
| Gear menu | 196 × 121 under the gear: the sorters, a line, "Narrow down on typing"; what is on has a tick |
| "Start typing to filter elements" | not shown here (`popup.advertiser.speed.search`) |

The flow in `FileStructurePopup.kt`, `StructureUiModelImpl.kt` and `SpeedSearchBase.java`: typing keeps the matches and what is
above them, all open; with no match the first check box that is off is turned on, and Backspace turns it off again;
Enter, F4 and a click go to the element and close the popup; Left, Right and Enter close the typing field; Escape
closes the field first, then the popup; Up and Down go from match to match while the field is open.

## Addendum (2026-12-24, 16:57 IST): the popup is built

`session/FileStructureModel.kt` is `StructureUiModelImpl` with the tree of `FileStructurePopup`, `ui/FileStructurePopup.kt`
draws it, and `ClientSession.openFileStructure` runs the calls. ⌘F12, Navigate | File Structure and the Actions tab
open it instead of the Structure window. The size and "Narrow down on typing" are kept in `file-structure-popup.json`.

Seen on the wire: an `IconId` and a `ShortcutId` are models in rd's polymorphic form as base64, so the session's
serializers read them, e.g. `KeyboardShortcutModel` for ⌘I and ⌘L. A row's icon is a `RowIconModel` with the element's
icon and its visibility. Inherited members come with a `DeferredIconModel`; the real icon follows on
`ShellModel.deferredIconReady`.

Compared with JetBrains Client on the same file: the same positions of title, boxes, rows and gear to the pixel; only
the second and third box are half a dp further right, because the texts' widths round differently.

Seen live on macOS: typing with the highlight, no match with all three boxes turning on, Escape back to the start,
⌘F12 and ⌘L on the boxes, the gear's menu, Enter and a click with the keys back in the editor, resizing, and the size
at the next opening.

## Addendum (2026-12-25, 06:27 IST): the tab is in the project's file (issue 831)

Correction to the addendum of 2026-12-16, 15:04 IST: `StructureViewState` belongs in
`projects/<hash>/.idea/workspace.xml`, not in `workspace/<ProjectId>.xml`. Ideate keeps it there now and moves an old value
over once; see the last addendum of [`problems-view.md`](problems-view.md). The Structure tab itself was not seen in
JetBrains Client, only the same storage in its sources and the measurement with `ProblemsViewState`.

## Addendum (2026-12-27, 23:49 IST): File Structure's search on Android (issue 949)

The popup has a search icon in its title row on Android; see deviation D116 and the last addendum of
[`recent-files.md`](recent-files.md).
