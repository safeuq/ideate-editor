# Gutter icons: clicks, every icon of a line, right-click menu (pending row 155)

Before this change Ideate drew only the first icon of a line (`gutterIconsByLine[line]?.firstOrNull()`
in `EditorView.kt`) and a click on it moved the caret like a click on the text.

## What JetBrains Client does (intellij.rd.client.jar / intellij.rd.platform.jar 263.7307.200)

- `FrontendGutterMarkModelHandlerKt.createRenderer(model: GutterMarkRendererModel, id: Long, …)`,
  `id` being the highlighter's id. With the patch engine on (Ideate's case) it builds a
  `FrontendAsyncGutterIconRenderer`. Its `getClickAction()`, `getMiddleButtonClickAction()`,
  `getRightButtonClickAction()` and `getPopupMenuActions()` are a `BackendAction`, or a
  `BackendActionGroup` when `presentation.isPopupGroup`, whose action id is
  `makeGutterIconRendererActionId(kind, id)`:

  | kind (`com.jetbrains.rd.actions.GutterActionKind`) | example action id |
  |---|---|
  | `LEFT_CLICK` | `editor:LINE_MARKERS_AREA:gi=17:kd=LEFT_CLICK` |
  | `MIDDLE_CLICK` | `editor:LINE_MARKERS_AREA:gi=17:kd=MIDDLE_CLICK` |
  | `RIGHT_CLICK` | `editor:LINE_MARKERS_AREA:gi=17:kd=RIGHT_CLICK` |
  | `POPUP_GROUP` | `editor:LINE_MARKERS_AREA:gi=17:kd=POPUP_GROUP` |

  It runs like any backend action, in the editor's data context.
- `GutterMarkRendererModel` fields (constructor order): `icon`, `priority: List<Long>`,
  `kind: RdPopupMenuItemKind`, `isNavigatable`, `alignment: AlignmentModel`, `supportsDnD`,
  `leftAction`, `middleAction`, `rightAction`, `popupGroup` (each `PresentationModel?`; null means
  no such action, so a click does nothing).
- Without the patch engine the older `FrontendGutterIconRenderer` fires
  `GutterMarkActionModel.leftClick` with `RdGutterExecutionRequest(id, start, end)`. Ideate does not
  use that path.
- Order of several icons on one line: `GutterMarkWeight(weightBy(model.kind), model.priority)`.
  `GutterMarkWeightKt.getWeightBy(kind)` = `PriorityAction.Priority.TOP` weight + 1 + the
  `IntentionGroup` priority of the kind: ErrorFix → ERROR 30, InspectionFix → INSPECTION 20,
  Notification → NOTIFICATION 7, Intention → OTHER 0, Gutter → GUTTER -5, Other → EMPTY_ACTION -10.
  `GutterMarkWeight.Companion.compareByBackend` compares the `priority` lists from their last
  element. `alignment` (LEFT, RIGHT, CENTER, LINE_NUMBERS) says where in the icons area.
- Tooltip: hover goes through `GutterMarkHoverModel.hover(RdGutterHoverRequest(id, eventType))`;
  the text comes from a `TooltipProviderModel` under `GUTTER_MARK_TOOLTIPS_KEY`.
- Breakpoints are not gutter marks (see the last section).

## Sizes (EditorGutterComponentImpl, community 263.7307.200)

| value | IntelliJ | Ideate |
|---|---|---|
| icons area, minimum | `START_ICON_AREA_WIDTH` 17 | 17 dp |
| gap between icons | `GAP_BETWEEN_ICONS` 3 | 3 dp |
| icons area for n icons | `calcIconAreaWidth`: 1 + icons + gaps, then + 1 | `2 + n × 14 + (n − 1) × 3`, at least 17: one icon 17, two 33 |
| first icon's x | `processIconsRowForY`: `getIconAreaOffset() + 2` | `iconAreaLeft + 2` |
| icon size | the icon's own (scaled) | 14 dp, as before |

## What Ideate does now

- `SessionState.kt`: `GutterIcon(offset, iconPaths, id, hasLeftAction, hasRightAction,
  hasPopupGroup, kindWeight, priority)`.
- `ClientSession.kt`: `HighlighterElement.toRaw()` fills `RawHighlight.gutterIcon` from the
  `GutterMarkRendererModel`; `EditorFile.gutterIcons` is `GutterIcons.ordered(…)` sorted by offset.
  `gutterAction(actionId)` runs the id through `ActionMenus.runAction` in place `ICON_NAVIGATION`
  (`ActionPlaces.EDITOR_GUTTER`, constant `GUTTER_PLACE`) with the editor's
  `session.actionTimestamps()`; the caret does not move (the client does not move it either).
  `gutterMenu(groupId)` shows the POPUP_GROUP group through `ActionMenus.show` as
  `SessionState.contextMenu`, the same path the editor's context menu (`editorMenu`) takes.
- `GutterIcons.kt` (new, session package): `gutterActionId(kind, id)`,
  `gutterClickAction(icon, rightButton)`, `kindWeight`, `ordered`, `iconsAreaWidth`. The click rule
  follows `EditorGutterComponentImpl`, not only the renderer's actions:

  | click | renderer has | runs | IntelliJ code |
  |---|---|---|---|
  | left | `leftAction` | `…:kd=LEFT_CLICK` | `invokeGutterAction` |
  | left | no `leftAction`, a `popupGroup` | `…:kd=POPUP_GROUP` as a menu | `isPopupAction` → `invokePopup` |
  | right | `rightAction` | `…:kd=RIGHT_CLICK`, no menu | `invokePopup`, `getRightButtonClickAction` first |
  | right | no `rightAction`, a `popupGroup` | `…:kd=POPUP_GROUP` as a menu | `invokePopup` |
  | either | neither | nothing (a left click does not move the caret) | |
- `EditorView.kt`: `EditorActions.gutterAction` / `gutterMenu`; every icon of a line is drawn side
  by side (`EditorLine(gutterIconPaths)`, `EditorMetrics.iconLeft`); the gutter widens to
  `iconsAreaWidth` of the busiest line; `gutterIconAt(position)` hit-tests the icon's cell (icon +
  gap); a tap there does what the table says instead of moving the caret (a popup group opens with
  `MenuAt` at the click, state `gutterMenuAnchor`); the pointer is a hand over an icon a click
  does something on; a right click there goes through `ContextMenuArea` (new parameter
  `opensMenu`: false for a right-click action that is not a menu).
- `ContextMenu.kt`: `ContextMenuArea` reads `onOpen` / `opensMenu` through `rememberUpdatedState`.
  Its pointer handler is `pointerInput(Unit)` and kept the lambdas of the first composition, when
  the editor had no gutter icons yet, so a right click on an icon fell through to the editor menu
  until a hot reload. `EditorView` reads the icons through `rememberUpdatedState` for the same
  reason.
- Test: `compose/src/jvmTest/.../session/GutterIconsTest.kt`.

## Live check (vcs-demo, backend 5999)

- The run marker on Main.java line 3 is
  `GutterIcon(offset=28, iconPaths=[expui/gutter/run.svg], id=3000, hasLeftAction=false,
  hasRightAction=false, hasPopupGroup=true, kindWeight=-5, priority=[])`: no click action, only a
  popup group. So the brief's first expectation (LEFT_CLICK opens the Run/Debug list) does not
  hold; IntelliJ shows the popup group on a left click instead (`isPopupAction`).
- The backend accepts `editor:LINE_MARKERS_AREA:gi=4000:kd=POPUP_GROUP` through `ActionMenus.show`
  ("Menu editor:LINE_MARKERS_AREA:gi=4000:kd=POPUP_GROUP: 1 requests, 65 ms") and answers Run
  'Main.main()', Debug 'Main.main()', Run … with Coverage, Profile … with 'IntelliJ Profiler',
  Modify Run Configuration…. Left and right click both show it at the icon. It is Ideate's own menu
  (no backend popup, so no `BePopupPositionEditorGutterContext` handling was needed).
- Esc closes it. Nothing in it was chosen.

## Not done

- **Tooltip.** Needs `GutterMarkHoverModel.hover(RdGutterHoverRequest(id, eventType))` on hover and
  reading the text from the `TooltipProviderModel` the backend puts under
  `GUTTER_MARK_TOOLTIPS_KEY`. Ideate's tooltip code shows text it already has (problems), so this
  needs a new request/response path; left for a later row.
- **Alignment.** Every icon is drawn left-aligned; RIGHT, CENTER and LINE_NUMBERS alignment are not
  read yet.
- **Order direction.** `GutterIcons.ordered` sorts both keys ascending; not yet checked live against
  a line with two icons of different kinds.
- **Middle click** (`MIDDLE_CLICK`) is not wired.
- **Breakpoints.** A click on an empty gutter spot in IntelliJ toggles a line breakpoint through
  XDebugger, not through gutter marks. In Ideate this would be the backend action
  `ToggleLineBreakpoint` run in the editor's context with the caret moved to that line first (the
  action works at the caret line), e.g. `actionMenus.runAction("ToggleLineBreakpoint",
  GUTTER_PLACE, session.actionTimestamps())`. The breakpoint icon then arrives as a highlighter
  from the debugger's markup; whether it comes as a `GutterMarkHighlighterModel` with its own click
  actions needs a live check. Not built.

## Addendum (2026-12-02, 23:23 IST): group A

Test files (untracked, vcs-demo/src/demo): `Shape.java` (interface, `area()`), `Circle.java`
(implements Shape, `main`, recursive `depth`), `Square.java`.

### Built

- **Navigation icons.** A gutter click now sends a mouse event with the action:
  `ClientSession.gutterAction(actionId, point)` passes `clickAt(point)` (a
  `ScreenPointMouseEvent`, window dp) as `RdCallActionRequest.inputEvent`. Without it the backend
  failed in `NavigateAction.actionPerformed` ("Argument for @NotNull parameter 'e' of
  GotoImplementationHandler.navigateToImplementations must not be null", backend idea.log) and
  Shape's two-target icon showed nothing. With it:
  - Shape line 3 (two targets) → backend list popup "Choose Implementation of **Shape** (2 found)",
    context `BePopupPositionMousePositionContext` (not `…EditorGutterContext`). New
    `pointAnchor(context, mousePoint)` in BackendPopups.kt puts it at the last gutter click
    (`BackendPopups.mousePoint`, set by `gutterAction`). The popup title is HTML and is now shown
    through `swingText` (BackendPopupView).
  - Circle line 4 "implements" (one target) → the backend navigates to `Shape.area`.
  - `BePopupPositionEditorGutterContext` was not seen. In JetBrains Client only `BeHintViewBuilder`
    and `BalloonViewControl` (intellij.platform.frontend.split.jar) read it, for hints and balloons
    (`getLocation`: the line's y + lineHeight/2, x = the single gutter renderer's centre, else
    iconAreaOffset + iconsAreaWidth/2). List popups go through `BestEditorPointShowPopupHandler`
    (any `BePopupPositionEditorContext` → `showInBestPositionFor(editor)`, at the caret), which
    Ideate already does. Not built.
- **Hover.** `GutterIcon` gained `isNavigatable`, `hasMiddleAction`, `alignment`.
  `GutterIcons.showsHand`: hand when the icon navigates or a click does something. (IntelliJ's
  `updateCursorAtMousePointer` shows the hand only for `isNavigateAction` or a LINE_NUMBERS icon
  with a click action; the brief asked for both.) Hover highlight: EditorGutterComponentImpl 263
  paints **no** background behind a hovered icon (only the loading icon while an action runs and
  the line-number hover icon at `Breakpoint.iconHoverAlpha`), so none is drawn.
- **Tooltip.** As the client: on entering an icon `GutterMarkHoverModel.hover(RdGutterHoverRequest(id,
  Start))`, on leaving `End` (`HoverEditorGutterListener` → `FrontendGutterIconRenderer.onHover`).
  After `TOOLTIP_DELAY_MS` (500) `TooltipProviderModel.getTooltip(id)` of the
  `GUTTER_MARK_TOOLTIPS_KEY` provider of the markup the highlighter came in
  (`ClientSession.gutterMarkups`), as `FrontendStringTooltipCalculator.getTooltip` →
  `calculateTooltip` → `requestTooltip` (`startAndAdviseSuccess`). Answer: `StringTooltipModel.text`
  (HTML, e.g. "Is implemented by Circle (demo) Square (demo) Press ⌥⌘B to navigate") or
  `RichTooltipModel.richText.parts` joined. Shown with `StripeMarksTooltip`, top-left at the icon's
  right + 4 dp, the line's top (IntelliJ's `atRight` of the icon centre). EditorView:
  `hoveredGutterIcon`, `gutterTooltip`; `EditorActions.gutterHover` / `gutterTooltip`.
- **Hit area.** `GutterIcons.iconIndexAt(lefts, iconSize, x)`: `left <= x <= left + iconSize`
  (`getPointInfo`), not the 3 dp gap. The y range is the whole line (IntelliJ also checks the
  icon's own height; left out).
- **Alignment.** `GutterIcons.iconLefts(alignments, iconSize, gap, areaWidth, lineNumbersRight)`
  ports `processIconsRowForY`: LEFT from 2 in, RIGHT from the area's right edge leftwards, CENTER
  in what is left (`leftSize + (area − leftSize − rightSize − middleSize) / 2`), LINE_NUMBERS
  right-aligned in the numbers column (LEFT without line numbers); `EditorMetrics.iconLefts` and
  the drawing use it; LINE_NUMBERS icons don't widen the area (`isMergedWithLineNumbers`).
  Fable's note: `calcIconAreaWidth` counts 1, adds the icons and gaps, then +1, while
  `processIconsRowForY` draws from `getIconAreaOffset() + 2`; so one icon sits at 2..16 of 17 and
  two at 2 and 19 of 33, the last ending at the right edge. That is IntelliJ's own layout and Ideate
  now matches it; a single icon was never centred in IntelliJ.
- **Middle click.** `GutterIcons.middleClickAction` → `…:kd=MIDDLE_CLICK` on a middle button or
  Alt+left click (`invokeGutterAction`: BUTTON2 or BUTTON1 with ALT), only when
  `GutterMarkRendererModel.middleAction` is set. No icon in vcs-demo has one, so not checked live.
- Tests: `GutterIconsTest` (layout, hit, middle, hand), `PointAnchorTest`.

### Found, not built

- **Two icons on a line:** none in vcs-demo (Circle's class line has only the run icon; `main` has
  run; `area` has implements; `depth` has the recursive-call icon). `ordered` is unchecked live.
- **Drag (DnD).** `GutterMarkDnDModel` (`GUTTER_MARK_DND_MODEL_KEY`): signals `copy(DndCopyArgs(
  gutterMarkId: Long, line: Int, file: RdFileId, actionId: Int))` and `remove(gutterMarkId: Long)`.
  `FrontendAsyncGutterIconRenderer.getDraggableObject` returns an object only when
  `supportsDnD`; its `copy(line, file, action)` fires `copy` when the file is an
  `IProtocolVirtualFile` (its `getFileId`), `remove()` fires `remove(id)`. `actionId` is the
  DnD action (AWT DnDConstants). Not built: it needs a gutter drag gesture and a drop line, and a
  live drag changes files (breakpoints).
- **Tooltip over a popup:** after a click the tooltip may come back over the backend's list (the
  pointer stays on the icon); IntelliJ hides tooltips when a popup opens. Small follow-up.
- **Phone long press** (item 9): not run in this session.
- PopupWindowTest has 2 failures on origin/main d3cee7e too (not from this change).

**Follow-up (review).** The hand now follows IntelliJ's `updateCursorAtMousePointer`: it shows only
for `isNavigatable`, or for a LINE_NUMBERS icon with a click action, so the run icon keeps the
arrow (`GutterIcons.showsHand`). A click that runs an icon's action or opens its menu, left or right,
hides that icon's tooltip. EditorView's `tooltipHiddenFor` then keeps it hidden until the pointer
leaves the icon (`GutterIcons.tooltipHiddenAfterMove`), since IntelliJ hides tooltips when a popup
opens. Phone (Pixel 3a, API 34, backend 5999): a long press on Main.java's run icon opens the
Run/Debug/Coverage/Profile/Modify menu, placed mid-screen rather than at the icon. A tap on
Shape's "implemented by" icon opens "Choose Implementation of Shape (2 found)" at the tap. The
first tap on a freshly opened file only focused the editor and brought up the keyboard; the
second tap ran the action. No tooltip appears on touch.

## Addendum (2026-12-02, 23:42 IST): group B

- **Gutter menu.** A right click (or long press) in the gutter off any icon (line numbers, empty
  icon area, folding) now opens IntelliJ's gutter menu: `ClientSession.gutterAreaMenu` shows the
  backend group `EditorGutterPopupMenu` (IdeActions.GROUP_EDITOR_GUTTER) at place
  `EDITOR_GUTTER_POPUP_PLACE` = `"ICON_NAVIGATION_SECONDARY_BUTTON"` (ActionPlaces.EDITOR_GUTTER_POPUP),
  through `actionMenus.show` like the icon menu. Which menu a right click opens:
  `GutterIcons.rightClickMenu(icon, inGutter)` → `RightClick` (ICON_ACTION, ICON_MENU, NOTHING,
  GUTTER_MENU, EDITOR_MENU), following `invokePopup`: an icon with neither a right action nor a
  popup group now opens nothing (before: the editor's menu). The caret is not moved
  (`invokePopup` doesn't move it). The click line is not sent: `actionMenus.show` has no field for
  it (IntelliJ puts it in `EditorMousePopupActionGroup`); the menu's actions get the editor's
  context. Live (vcs-demo Main.java, right click on line 2's number): Annotate with Git Blame, Add
  Bookmark, Add Mnemonic Bookmark…, Soft-Wrap, Appearance ▸, at the click.
- **Line numbers.** A mouse press on a line number (no icon there, `x < lineNumbersRight`) selects
  the line with the caret at the next line's start; a drag extends line by line; ⇧-press extends
  from the selection's anchor line. `GutterIcons.lineNumberSelection(pressLine, currentLine,
  lineStarts, textLength)` → (anchor, caret), as EditorImpl (`selectLineAtCaret`, the drag's lead
  swap). Touch taps on line numbers still only move the caret (not built). ⇧-click not checked live
  (the agent MCP click has no modifiers).
- **Phone.** (a) Gutter menus (icon group and gutter menu) now all show at `gutterMenuAnchor` via
  `MenuAt(..., atAnchorOnPhone = true)`; before, a long press went through ContextMenuArea's own
  menu, which centres every touch menu (`centered = byTouch || phone`), and MenuAt centred on any
  phone. (b) A tap on a gutter icon no longer calls `focusRequester.requestFocus()`, so no keyboard
  comes up and the action runs at once.
- Tests: `GutterIconsTest.rightClickOpensTheMenuOfItsArea`, `lineNumbersSelectWholeLines`.

## Addendum (2026-12-03, 00:06 IST): group C, change markers

### Protocol found

- `VcsGutterMarkHighlighterModel` (vcs protocol split jar) adds only `type: Byte` to `HighlighterModel`.
  Live, vcs-demo Main.java line 5 (`Hello, world` → `Hello, world!`): `type = 1 layer = 5999
  isExactRange = false isGreedyToLeft/Right = true isThinErrorStripeMark = true textToHighlight = null
  textAttributesKey = null id = 10 properties.attributeId = "IJ.VCS_MARK" start = 78 end = 118`.
- `type` is IntelliJ's `com.intellij.openapi.vcs.ex.Range` constant: 0 EQUAL (whitespace only),
  1 MODIFIED, 2 INSERTED, 3 DELETED. (`DiffMarkerType` INSERTED/DELETED/MODIFIED is a separate enum,
  not used by this model.)
- Lines, as `FrontendVcsGutterMarkRenderer.createLstRange`: line1 = start's line; line2 = line1 for
  DELETED, else end's line + 1; `hasVcsLines` false only for INSERTED.
- Colours: `LineStatusMarkerColorScheme`: ADDED_LINES_COLOR / DELETED_LINES_COLOR / MODIFIED_LINES_COLOR /
  WHITESPACES_MODIFIED_LINES_COLOR; ignored variants IGNORED_*_LINES_BORDER_COLOR (not sent by the client
  path, `DefaultFlagsProvider.DEFAULT`). Scrollbar: `VcsMarkerTextAttributes.getErrorStripeColor` →
  DIFF_INSERTED / DIFF_DELETED / DIFF_MODIFIED attributes' stripe colour (thin mark).
- Old text: `Solution.vcsModel.getVcsGutterMarkerOldContent(VcsGutterMarkerId(10, documentId))` answered
  `"    System.out.println(\"Hello, world\");"` (39 chars) live. Not called for INSERTED.
- Popup toolbar (client): `VcsShowPrevChangeMarker`, `VcsShowNextChangeMarker`,
  `Vcs.RollbackChangedLines`, `Vcs.ShowDiffChangedLines` (ActionManager, place TOOLBAR), no Copy and no ⋮
  (`setReservePlaceAutoPopupIcon(false)`). Rollback/Show Diff are `LineStatusActionBase`: without the
  client's data provider range they act on the caret's lines.

### Built

- `ChangeMarkers.kt` (session): `ChangeMarker`, `ChangeLines`, `colorKey`, `stripeKey`, `lines`,
  `paintedLines`, `paintedSpan` (new UI: 4 wide, 3 in from the 8 + 1 area before the gutter edge, rounded,
  1 in from line edges; deletion 2 × 5 − 2 high across the edge), `at` (`isBlockUnderY`, ± a third of a
  line for a deletion), `next`/`previous` (`getNextRange`/`getPrevRange`), `popupRows`.
- ClientSession: `RawHighlight.changeType`, `EditorFile.changeMarkers`, stripe colour from DIFF_*,
  probe log of each marker, `changeMarkerOldContent`, `changeMarkerActionsEnabled` (updateAll),
  `changeMarkerAction` (runAction at place `Toolbar`).
- EditorView: markers drawn per line (MAIN_EDITOR only), hovered marker 3 wider and hand pointer, click →
  `ChangeMarkerPopup` (new ChangeMarkerPopup.kt) under the clicked line at gutter − 3: toolbar (Previous,
  Next local; Rollback, Show Diff backend, enabled from update; Copy, IntelliJ's local popup's
  `CopyLineStatusRangeAction`), old text block (CHANGED_LINES_POPUP background, border
  VersionControl.MarkerPopup.borderColor). Esc or any editor click closes it. Opening the popup moves the
  caret to the range's first line so the backend actions find the range (the client passes the range in
  its data context instead).
- Live (backend 5999): marker on line 5, popup with the old line, Prev/Next disabled (one change),
  Rollback and Show Diff enabled (not pressed), Copy put the old line on the clipboard, Esc closed it.

### Left

- Merging touching ranges into one block (`getRanges` merge, id −1) and the framing border.
- Word diff in the popup, syntax colours of the old text, horizontal scroll alignment of the popup.
- Rollback / Show Diff not pressed live; Show Diff's result (a diff window) unchecked.
- Deleted and added markers not seen live (vcs-demo has only the modified line).

## Addendum (2026-12-03, 00:22 IST): group D, folding

### Protocol confirmed (javap of JetBrains Client 263.7307.200, live log)

- Regions arrive as markup highlighters `FoldingHighlighterModel` (placeholderText, collapsedByDefault,
  groupId: Long?, neverExpands) on the **editor** markup. The backend sends no expanded state: the client
  starts each region at `!collapsedByDefault` (`FoldingInfo`, `FrontendEditorFoldingModelAdapter`,
  expanded callback from `FrontendCodeFoldingManager`) and keeps its own state after that.
- `FrontendCodeFoldingModelSupport.createHandler` finds the markup's `CodeFoldingEventsModel`
  (`CODE_FOLDING_EVENTS_MODEL_EXTENSION_KEY`), adds `MyFoldingListener` to the editor's folding model and
  gives `foldInitializationInProgress` to the adapter. `MyFoldingListener.onFoldRegionStateChange` adds
  `FoldRegionStateChangeEvent(backendId, isExpanded)` (backendId = the highlighter id) unless the change
  came from the backend (`foldingStateChangeFromBackend` flag); `onFoldProcessingEnd` fires
  `foldRegionsStatesChanged` with the whole list and clears it.
- Live, vcs-demo Circle.java: ids 66/67/68, one-line method bodies `{...}`, collapsedByDefault false, no
  group. Main.java: ids 114 (`' { '`, 75..82) and 115 (`' }'`, 118..122), collapsedByDefault true,
  group 1 (IntelliJ's one-line method folding: two regions that toggle together).

### Where lines map to rows (EditorView), and what changed

| Place | Before | Now |
|---|---|---|
| List items | `items(lines.count)` | `items(visual.rowCount)`, row → `visual.row(row)` (first line, pieces) |
| Drawing a row | `EditorLine` with the line's text | folded row: pieces text + placeholder (`FOLDED_TEXT_ATTRIBUTES` colour, background, rounded border in its effect colour else `FOLDED_TEXT_BORDER_COLOR`); highlights of all joined lines; every column through `Row.columnOf` |
| Line numbers, gutter icons, change markers | per line | the row's first line (hidden lines skipped) |
| Caret up/down | ± 1 line, `preferredColumn` per line | ± 1 row, `Row.offsetAt(preferredColumn)`; `preferredColumn` is the row column |
| Line end | `lines.end(line)` | `row.end` |
| Click → offset (`offsetAt`) | line start + column | `visual.offsetAt(row, column)` |
| `overText`, `gutterIconHit` | item index as line | row text length; `lineOfRow` |
| Caret scroll-into-view, caret popups (lookup, Alt+Enter, parameter info), caretFromTop, caretToShow | `lineOf(caret)` as item | `visualRowOf(caret)` |
| Find bar `showMatch`, scrollbar mark click | line as item | row |
| Change marker hit / popup top | item index × height | row → line, then marker geometry |
| Sticky lines | scope lines | scope rows; pinned row drawn from its first line |
| Error stripe (scrollbar marks) | lines over the track | **unchanged**: still document lines (IntelliJ uses visual lines; off by the folded lines) |
| Hover fragment (stripe hover) | lines | unchanged (shows document lines, right for a preview) |
| Sideways scroll to caret, caret indent guide | caret line column | unchanged; off on the tail of a folded row only |
| Minimap | none | — |

### Built

- `session/Folding.kt`: `FoldRegion` (id, start, end, placeholder, expanded, groupId, neverExpands);
  `VisualLines(lineStarts, textLength, regions)`: outermost collapsed regions, `rows` (`Row` with
  `pieces`, `text`, `columnOf`, `offsetAt`, `placeholderAt`, `placeholderColumns`, `end`, `isFolded`),
  `rowCount`, `rowOfLine`, `visualRowOf`, `lineOfRow`, `isHidden`. `Folding.toggle` (groups together,
  neverExpands stays), `toExpandForCaret`, `collapseAt`/`expandAt` (⌘- / ⌘=), `all`, `anchors`.
- ClientSession: `RawHighlight.fold`, `EditorFile.foldRegions` (expanded = user state else
  `!collapsedByDefault`), log of every region once, `foldEvents` (the markup's CodeFoldingEventsModel),
  `foldStates`, `setFoldsExpanded(changes)`: stores, republishes, fires one `foldRegionsStatesChanged`
  unless `foldInitializationInProgress` is true. `EditorActions.setFoldsExpanded`.
- EditorView: rows as above; caret moving into a collapsed region expands it; click on a placeholder
  expands it; gutter anchors in the folding column (gutter − 17 dp, 11 wide): `expui/gutter/unfold.svg`
  always for a collapsed region, `fold.svg` for an expanded one only while the pointer is over the gutter
  (new UI); click toggles. `CollapseRegion`, `ExpandRegion`, `CollapseAllRegions`, `ExpandAllRegions`
  run locally in `performEditorAction`, as JetBrains Client runs them on its own folding model.
- Tests: `FoldingTest` (8).

### Left

- Reconnect/reopen: not checked live. The backend sends no expanded state, so a region the user collapsed
  comes back at `!collapsedByDefault` after a reconnect unless Ideate saves it (JetBrains Client keeps
  `FoldingRestoreRecord`s per file); state here lives in ClientSession only, keyed by highlighter id.
- The editor menu's local Folding submenu (fallback list) stays greyed; the backend's `EditorPopupMenu`
  Folding entries run on the backend's folding model, and whether the backend then sends state back was
  not checked.
- Error stripe in visual rows; hover highlight of a region's lines; end-line anchors (off by default in
  IntelliJ); hand pointer over anchors; ⇧⌘- / ⇧⌘= live (only ⌘- seen live).

### Addendum (2026-12-03, 00:31 IST): stripe marks and gutter items in rows

Scrollbar (error stripe) marks are now placed by visual row (`ErrorStripe.spots` gets
`visualRowOf` and `rowCount`; hover `lineAt` gives a row, the fragment shows its first line). A mark on a
line hidden in a fold sits at the fold's row, as `EditorImpl.offsetToVisualLine`. A mark click moves the
caret to the mark's offset, and the caret listener expands a region the offset is inside. Gutter icons
are grouped by `visualRowOf(offset)`, and change markers go through `VisualLines.rowRange` (a hidden line
goes to its fold's row; a deletion stays empty), so Main.java's modified line 5 draws on the folded
row 4. Live: Main.java opened folded with the marker on row 4 and its stripe marks level with row 4. A
click on the stripe there landed on a visible warning on row 4: the change mark overlaps those warnings,
so the hidden-line click was not shown live (the offset-inside-fold expansion is covered by
`FoldingTest.caretInsideACollapsedRegionExpandsIt`). Test: `FoldingTest.hiddenLinesMapToTheFoldsRowForStripeAndGutter`.

## Addendum (2026-12-03, 00:42 IST): group E, Git blame

### Protocol found (javap of JetBrains Client 263.7307.200, live log on vcs-demo)
- `RdGutterModel` is an ext of `TextControlModel` (`rdGutterModel`, intellij.platform.split.protocol.jar). Its
  `textAnnotationsModel: IOptProperty<EditorGutterTextAnnotationsModel>` is set by the **client**:
  `ThinClientEditorGutterManager.performPostInitiationActivities` makes the model, advises it, and sets it. Not a
  markup extension; `FileAnnotationHighlighterModel` (ERROR/WARN/INFO + description) is unrelated to blame.
- Backend → client: `onProviderAdded(id)`, `onProviderRemoved(id)`, `customLineNumbers` (NONE/PRIMARY/BOTH; not
  fired for Main.java). Client → backend: `getLinesAnnotations(DocumentPositionInfo(docVersion, RdTextRange))` returns
  `LinesAnnotationsModel.lineList` of `LineAnnotationStateModel(providerId, LineAnnotationPersistenceModel(
  annotationText, colorKey, backgroundColor, tooltip), startOffset, endOffset)` for **all** providers;
  `doProviderAction(DoProviderActionData(providerId, DocumentPositionInfo(version, line start..end)))` on a click;
  `onProviderClosed(id)` (the client provider's `gutterClosed` is empty; not used).
- Annotate with Git Blame on Main.java (8 lines): providers 0..5 added at once (IntelliJ's blame columns: revision,
  date, author, … — only the ones on by default have text), 48 lines (6 × 8). Shown text "01/12/26 demo", colour
  key `ANNOTATIONS_COLOR` (no default), background `RgbaColor(40,55,84)` (age colour), tooltip
  "commit 2ecff64… Author: demo <demo@local> Date: 01/12/26, 1:06 AM init". Close (Annotate with Git Blame,
  checked, in EditorGutterPopupMenu) fires onProviderRemoved for 0..5.
- The annotation column's menu: JetBrains Client's TextAnnotationPopupExpansionInterceptor runs backend action
  `getTextAnnotationPopupActions` at place `EditorAnnotationsAreaPopup` with the mouse event.

### Built
- `session/TextAnnotations.kt`: `LineAnnotation`, `TextAnnotations.columns` (pure: IntelliJ's createNewUILayout
  + calcAnnotationsSize: gap, each column text width + GAP_BETWEEN_ANNOTATIONS 5, gap before numbers; empty
  providers take no room), `Columns.columnAt`, `lineStarts`/`lineOf`; `TextAnnotationsTest`.
- `ClientSession.attachTextAnnotations` (per file tab), `loadTextAnnotations` (whole document),
  `resolveAnnotations` (into `EditorFile.annotations`; colour from the scheme key, background with the theme),
  `annotationAction` (doProviderAction), `annotationMenu`; `EditSession.backendDocumentVersion`.
- `EditorView`: columns left of the numbers (UI font 13, as JBFont.regular in the new UI), the gutter widens and
  narrows; per visual row the row's first line (a folded row shows its first line's annotation); hand cursor,
  tooltip after the delay (gutter tooltip popup), click → annotationAction, right-click → annotationMenu.
- Live (5999): column shown, tooltip shown, closed through the gutter menu → column gone (shots r155f-shots/).

### Left
- Right-click on the column: `getTextAnnotationPopupActions` runs ("ran") but no popup came; the backend likely
  needs the annotation line / gutter component in the data context. Close works via the gutter menu.
- Click → commit details: wired (doProviderAction) but not checked live.
- Lines are loaded once for the whole document; no re-request after edits (the client re-asks visible lines).
- customLineNumbers (PRIMARY/BOTH line-number converters) not drawn.

## Addendum (2026-12-03, 01:01 IST): group F, breakpoints

### API found (IC platform/xdebugger-impl rpc/frontend/backend, live log on vcs-demo, backend 5999)

- Not gutter marks and not the `ToggleLineBreakpoint` action: JetBrains Client's debugger frontend talks Fleet RPC to
  `com.intellij.platform.debugger.impl.rpc.XDebuggerManagerApi` and `XBreakpointTypeApi`. Order: at start
  `initialize(projectId, {"canShowImages": …})` (FrontendXDebuggerManager.initCapabilities), then
  `getBreakpoints(projectId)` (FrontendXBreakpointManager). A click: `getBreakpointsInfo(projectId, fileId, line, line)`
  (FrontendEditorLinesBreakpointsInfoManager, cached per line there) for the line's types, then
  `toggleLineBreakpoint(projectId, request)`; a click on a line that has a breakpoint removes it locally and calls
  `removeBreakpoint(XBreakpointId)` (XBreakpointUIUtil.selectBreakpointVariantWithPopup → removeBreakpointIfPossible →
  FrontendXBreakpointManager.removeBreakpoint; a default breakpoint is disabled instead; a condition or log expression
  asks for confirmation first).
- `RpcFlow` on the wire is only a stream UID string (`"state":"4lar51lenk2o0rikhi6j"`); the RPC client opens the stream
  only when that field is read with `FlowSerializer` while it decodes the result. So a plain `JsonElement` result loses
  the stream. `JsonWithFlowsSerializer` (kernel/DebuggerKernel.kt) reads the JSON and opens every field named
  `breakpointEvents` / `state` that way, also inside stream elements (an added breakpoint's own `state`).
- `getBreakpoints` on vcs-demo: two default `java-exception` breakpoints ("Any exception", `isDefault` true,
  `enabled` false, `lineBreakpointInfo` null), no line breakpoints. Shape:
  `{"initialBreakpoints":[XBreakpointDto…],"breakpointEvents":"<uid>"}`; `XBreakpointDto` =
  `{"id":{"uid":4},"initialState":{…},"initialCustomPresentation":null,"initialCurrentSessionCustomPresentation":null,
  "state":"<uid>","editorsProviderDto":{"id":{"uid":5},"fileTypeId":"JAVA"},"typeId":{"id":"java-line"}}`.
- `XBreakpointDtoState` (initialState and each `state` element): `{"displayText":"Main.java:5","sourcePosition":{"line":4,
  "offset":78,"fileId":{"serializedValue":"…"},"textRangeDto":null},"isDefault":false,"logMessage":false,"logStack":false,
  "isLogExpressionEnabled":true,"logExpression":null,"isConditionEnabled":true,"conditionExpression":null,"enabled":true,
  "isTemporary":false,"suspendPolicy":"ALL","userDescription":null,"group":null,"shortText":"Main.java:5",
  "generalDescription":"Line breakpoint","tooltipDescription":"<html>…","timestamp":1,"lineBreakpointInfo":{"line":4,
  "fileUrl":"file:///…/vcs-demo/src/demo/Main.java","placement":"ON_LINE","highlightingRange":null,"file":{…}},
  "requestId":0,"hasCustomCondition":false}`.
- `VirtualFileId` = `virtualFileIdJson(RdFileIdNew)` (ProblemQuickFixes.kt) works here too; the backend sent the same
  `serializedValue` back.
- `getBreakpointsInfo` for Main.java line 5 (index 4): `[{"availableTypes":[{"id":"java-line"}],"singleBreakpointVariant":true}]`.
- `XLineBreakpointInstallationRequest` sent: `{"types":[{"id":"java-line"}],"position":{"line":4,"offset":78,
  "fileId":{…},"textRangeDto":null},"placement":"ON_LINE","isTemporary":false,"isLogging":false,"logExpression":null,
  "hasBreakpoints":false}` → `{"type":"…XLineBreakpointInstalledResponse","breakpointId":{"uid":4}}`, then the event
  `{"type":"…XBreakpointEvent.BreakpointAdded","breakpointDto":{…}}` and the state element. Removing:
  `{"type":"…XBreakpointEvent.BreakpointRemoved","breakpointId":{"uid":4}}`.
- Where a click toggles (FrontendXLineBreakpointVisualizationManager.MyEditorMouseListener, new UI,
  `showBreakpointsOverLineNumbers` on by default): a left click (no drag with a selection) on the line numbers, or on
  the line markers area off an icon. EditorImpl with `clickOnBreakpointOverLineNumbers`: a press on a number neither
  moves the caret nor selects; a drag selects lines; a click without a drag sets/unsets the breakpoint.
- Drawing (XBreakpointVisualRepresentation): a persistent line highlighter with `BREAKPOINT_ATTRIBUTES` (no background
  when disabled or suspend policy NONE); the gutter renderer's alignment is LINE_NUMBERS, so the icon covers the number.

### Built

- `kernel/DebuggerKernel.kt`: `JsonWithFlows`, `JsonWithFlowsSerializer` (flow keys; channel keys closed at once),
  `DebuggerJsonApi`, `XDebuggerManagerApiDescriptor` (initialize, getBreakpoints), `XBreakpointTypeApiDescriptor`
  (getBreakpointsInfo, toggleLineBreakpoint, removeBreakpoint). `SearchKernel`: `breakpoints`, `collect`,
  `breakpointsInfo`, `toggleLineBreakpoint`, `removeBreakpoint`.
- `session/Breakpoints.kt`: `LineBreakpoint`, `GutterArea`, `BreakpointClick`, `Breakpoints.click` (pure: area, line,
  existing breakpoint → Install / Remove / None), `fromState`, `iconPath` (expui `breakpoints/breakpoint.svg`,
  `breakpointDisabled.svg`, else the custom presentation icon), `installationRequest`. Test: `BreakpointsTest` (3).
- ClientSession: `startBreakpoints` (after the kernel starts), `followBreakpoint` (each state flow),
  `breakpointClick`; `SessionState.breakpoints` by id. EditorView: `breakpoints` parameter,
  `EditorActions.breakpointClick`, `breakpointAreaAt` / `breakpointClickAt`; a line-number press now follows the new
  UI (click toggles, drag selects, ⇧-press extends as before; group B's press-selects is gone); an empty icons-area
  click toggles instead of moving the caret; the icon is drawn centred over the number column (the number hidden), the
  line gets BREAKPOINT_ATTRIBUTES' background over the text. Main editor only.
- Live (5999, Main.java line 5): click → red dot and red line (r155g-shots/01-added.png); click again → gone
  (02-removed.png); added again, app and backend restarted with a fresh link → shown from `getBreakpoints`
  (03-after-reconnect.png); removed (04-cleaned.png).

### Left

- Right-click breakpoint popup (Enabled / Condition / More): not a Lux popup or backend action the client gets; IntelliJ
  builds it on the frontend (XLightBreakpointPropertiesPanel / BreakpointsDialog) on top of `XBreakpointApi`
  (`setEnabled`, `setConditionExpression`, `createDocument` for the condition editor, …). Needs an Ideate popup and
  those calls; a right click on a breakpoint opens the gutter menu today.
- Several variants on a line (`XLineBreakpointMultipleVariantResponse`, e.g. lambdas): the `selectionCallback` channel
  is closed at once, so no breakpoint is set there; needs the variant list popup and sending `VariantSelectedResponse`.
  Inline breakpoints (`computeInlineBreakpointVariants`) not built.
- Removal confirmation for breakpoints with a condition; default breakpoints (disable instead of remove); Alt-click
  (temporary), ⇧-click (logging), inter-line placement; drag a breakpoint to another line; middle click.
- Muted, temporary, unsuspending icons (from `getBreakpointTypeList` icons); tooltip (`tooltipDescription`); hand
  pointer and the hover "ghost" breakpoint; breakpoint line moves after edits are the backend's (updatePosition not sent).

## Addendum (2026-12-03, 01:17 IST): review fixes

Fixes from the review of 77ec1d3..1bf2ce7:

1. **Collapse with the caret inside.** `Folding.caretAfterCollapse(regions, changes, caret)` gives the start of the outermost region collapsed after `changes` that holds the caret strictly inside (IntelliJ's `FoldingModelImpl.onFoldProcessingEnd`, `offsetToUse = collapsedAtSaved.getStartOffset()`). EditorView's `foldKeepingCaret` moves the caret there before `setFoldsExpanded`; the key actions (⌘-, ⌘=, Collapse/Expand All) and the anchor or placeholder click all go through it. Before, the caret effect (`Folding.toExpandForCaret`) expanded the region again at once. Live: Circle.java, caret in `main`'s body, ⌘- stays collapsed with the caret at 6:34 (the `{`); Main.java, caret inside the body, anchor click stays collapsed with the caret before the placeholder.
2. **Annotation columns are not line numbers.** `Breakpoints.areaAt(x, numbersLeft, lineNumbersRight, iconsLeft, iconsRight)` starts the line numbers at `annotationColumns.numbersLeft`; `breakpointAreaAt` and `overLineNumbers` use it. Live with Git blame on: a click on an annotation sets no breakpoint and runs the provider action (status "Searching commit 2ecff640 in the log", then the Git Log opens with the `init` commit selected); a click on line number 4 toggles the breakpoint, on blank line 2 the backend answers "No breakpoint possible here".
3. **Caret popups on a folded row** (completion, caret popup, usages, horizontal scroll to the caret) take x from `VisualLines.columnOf(caretRow, caret)` instead of the offset in the logical line.
4. **Breakpoints after a reconnect:** a new initial set empties `SessionState.breakpoints` before following the new ones.
5. **Per-document fold and VCS maps:** `foldEvents`, `foldStates`, `loggedFolds` and `loggedVcsMarkers` (now keyed by document) are cleared when the document's lifetime ends.
6. Islands.kt: the `VersionControl.MarkerPopup.*` entries moved above the `// JBColor.PanelBackground` comment.

## Addendum (2026-12-10, 13:54 IST): issue 321 B, the line-number right-click menu

Issue 321 B: "the gutter menu's actions get the caret's line, not the clicked line." Research and one live run (scratch backend, `Main.java`, right click on line number 4 with the caret on line 1).

**What JetBrains Client shows.** `EditorGutterComponentImpl.getPopupActionGroup` builds the line-number menu from two parts:

| Part | Group | Where it runs | Items |
|---|---|---|---|
| 1 | `XDebugger.Hover.Breakpoint.Context.Menu`, taken from the gutter property `line.number.hover.icon.context.menu` | frontend only (`AddLineBreakpointAction` implements `SplitDebuggerAction`, behaviour `FrontendOnly`) | Add Line Breakpoint, Add Conditional Breakpoint, Add Logging Breakpoint |
| — | separator | | |
| 2 | `EditorGutterPopupMenu` (`IdeActions.GROUP_EDITOR_GUTTER`) | backend | Add Bookmark, Add Mnemonic Bookmark…, Soft-Wrap, Appearance |

Part 1 is there only in the new UI, only over `LINE_NUMBERS_AREA`, and only while `BreakpointPromoterEditorListener` has set the hover icon. It sets it on mouse hover once `FrontendEditorLinesBreakpointsInfoManager.getBreakpointsInfoForLine(editor, line).types` finds a breakpoint type, which is the RPC `XBreakpointTypeApi.getBreakpointsInfo` that Ideate already calls (`FindKernel.breakpointsInfo`). The same listener sets `active.line.number` and the hover icon (the "hover ghost" of issue 321 F).

**Why sending the line to the backend is not the fix.** The client also sends the line to the backend as `GutterActiveLineTimestampModel(activeLine)` (`GutterActiveLineTimestampProvider`). The backend's `GutterActiveLineTimestamp` turns it into `DebuggerUIUtil.ACTIVE_LINE_NUMBER`. In the 263.7307.200 sources only `AddLineBreakpointAction` reads that key, and the backend never shows that action because it is `FrontendOnly`. I tried it live: Ideate sent the timestamp for line 3 (0-based) after `getBreakpointsInfo` answered `[{"availableTypes":[{"id":"java-line"}],"singleBreakpointVariant":true}]`, and the backend menu still had the same four items. That change was not committed.

**Fix plan.**
1. On a right click on a line number, call `breakpointsInfo` for that line (as `breakpointClick` does). When `availableTypes` is not empty, put three local items, then a separator, above the backend's `EditorGutterPopupMenu` items, in the same menu code (`ActionMenus`, fit width, hover, selection).
2. Add Line Breakpoint: the same install as `ClientSession.breakpointClick` with `BreakpointClick.Install(line)` (`Breakpoints.installationRequest` → `toggleLineBreakpoint`).
3. Add Conditional Breakpoint and Add Logging Breakpoint: install the breakpoint, then open the breakpoint editor balloon (`DebuggerUIUtil.showXBreakpointEditorBalloon`) with the condition field or "log message" on. Ideate has no breakpoint editor yet, so these two wait for it (a separate issue).
4. Test: a unit test that the menu gets the three items for a line with a type and none for a line without, failing without the change. Then check live that Add Line Breakpoint on line 4 adds the breakpoint on line 4 while the caret stays on line 1.

## Addendum (2026-12-16, 08:56 IST): issue 321 B built (task 101)

- **Built:** `Breakpoints.lineNumberMenuRows(area, line, info, addBreakpoint)` gives JetBrains Client's `XDebugger.Hover.Breakpoint.Context.Menu` rows (Add Breakpoint, Add Conditional Breakpoint…, Add Logging Breakpoint…, separator) only on the line numbers of a line whose `getBreakpointsInfo` has `availableTypes`. The two "…" rows are disabled until Ideate has a breakpoint editor. `ClientSession.gutterAreaMenu(area, line)` asks `breakpointsInfo` and `ActionMenus.expand("EditorGutterPopupMenu")` together and shows the menu when both are in; the info job's completion stands in for a failed call (no rows then). Add Breakpoint calls `breakpointClick(BreakpointClick.Install(line))`. Off the line numbers the menu is `show` as before.
- **Reshow:** `expand` is called without `reshow`; nothing is lost, as `KEEP_POPUP_ACTIONS` holds only the run configurations toggle.
- **Live check** (backend on 127.0.0.1:6010, `~/Files/Projects/Java/JBR/live-backend/backend.sh`, a one-module Java project without a JDK): right click on line number 5 of `Main.java` showed the four new rows over Add Bookmark, Add Mnemonic Bookmark…, Soft-Wrap and Appearance, the two "…" rows greyed out. Add Breakpoint put a breakpoint on line 5 with the caret on line 1 (log: "Breakpoints info line 4: [{"availableTypes":[{"id":"java-line"}]…", "XLineBreakpointInstalledResponse"). On the empty line 10 only the backend's rows showed.
- **Not built:** the hover ghost icon and the breakpoint editor.

## Addendum (2026-12-16, 09:06 IST): issue 321, the hover ghost breakpoint

- **JetBrains Client** (`BreakpointPromoterEditorListener`, `XDebuggerLineChangeHandler`, `EditorGutterComponentImpl.paintLineNumbers`): a mouse move onto a new line number of the main editor drops the ghost and asks `getBreakpointsInfo` for that line. If the line has a type, the type's `enabledIcon` is painted over the number at `Breakpoint.iconHoverAlpha` (0.5), the number hidden, with the hand cursor and the tooltip "Add Breakpoint" (`xbreakpoint.add.hover.tooltip`). A line that already shows a breakpoint paints that instead. Leaving the line numbers clears it.
- **Built:** `EditorActions.lineTakesBreakpoint(line, answer)`, given by `ClientSession.lineTakesBreakpoint` through `FindKernel.breakpointsInfo` and `Breakpoints.takesBreakpoint` (shared with the 321 B menu rows). `EditorView` keeps `breakpointGhost` (line and pointer place), asks once per line change and drops late answers for another line. `EditorLine` paints `Breakpoints.HOVER_ICON` at alpha 0.5 in the breakpoint's place. The tooltip is the gutter tooltip after `TOOLTIP_DELAY_MS`. The Exit that a popup's opening sends (the tooltip itself) does not clear the ghost; without this the tooltip cleared and re-asked in a loop (caught by `BreakpointHoverTest`).
- **Left out:** the Shift variant (`ON_LINE_AS_FALLBACK`, the suspend-none icon), because Ideate's click has no Shift handling to match; the inter-line placement; the per-line info cache of `FrontendEditorLinesBreakpointsInfoManager` (one call per line change); the ghost staying while the gutter menu is open. The icon is always `breakpoint.svg`, the line types' `enabledIcon` for Java.
- **Live check** (6010 backend, `Main.java`): over line number 5 the ghost showed at half strength and "Add Breakpoint" showed after the delay. A click added the solid breakpoint. Empty line 10 showed no ghost and no tooltip, and leaving the gutter cleared the ghost.

## Addendum (2026-12-16, 09:11 IST): issue 321, the breakpoint editor balloon (plan)

First version as agreed with intellij-head. The expression code editors (`XBreakpointApi.createDocument`), the per-type panels and More are issue 444.

**JetBrains Client** (`DebuggerUIUtil.showXBreakpointEditorBalloon`, `XLightBreakpointPropertiesPanel`, `XSuspendPolicyPanel`, `XBreakpointActionsPanel`, `BreakpointEditor`):
- **Opened by:** a right click on a breakpoint icon (`BreakpointGutterIconRenderer.getRightButtonClickAction` = `EditBreakpointAction.ContextAction`); Add Conditional Breakpoint / Add Logging Breakpoint after the install (`AddLineBreakpointAction.WithCondition`: condition enabled, the editor selection as condition; `WithLogging`: suspend NONE, then log expression = selection, else "Breakpoint hit" message on). The balloon goes below the point at the line numbers' centre and the line's middle.
- **Rows, top to bottom:**
  1. The breakpoint's `displayText` in bold, e.g. `Main.java:5`.
  2. `Enabled`, 5 px above it.
  3. `Suspend` with radios `All` and `Thread`. These are greyed while Suspend is off, and the line types say whether they show (`isSuspendThreadSupported`).
  4. The condition. A `Condition:` label when the breakpoint has none, a `Condition:` checkbox when it has one, then the expression box under it.
  5. Unchecking Suspend (or a breakpoint loaded with suspend NONE) adds the actions rows: `Log:` with `"Breakpoint hit" message` and `Stack trace`, `Evaluate and log:` (label or checkbox, as the condition) with its box, and `Remove once hit`.
  6. `More (⇧⌘F8)` link left and `Done` right. Esc, Enter and Ctrl+Enter mean Done.
- **Saving:** Enabled is sent at once. Everything else is sent when the balloon closes (Done, Esc, click outside). Each setter is sent only when its value changed (`FrontendXBreakpointProxy.updateStateIfNeeded`). A blank expression is sent as null with its "enabled" flag true. Each call carries a new `requestId` from one counter that only goes up (`BreakpointRequestCounter`).

**Ideate:**
- **`Breakpoints.kt`:**
  - `LineBreakpoint` gains `displayText`, `suspendPolicy`, `conditionEnabled`, `condition` (`XExpressionDto` JSON), `logMessage`, `logStack`, `logExpressionEnabled` and `logExpression`, read by `fromState`.
  - New `BreakpointSettings` (the balloon's fields), `Breakpoints.settingsOf(breakpoint)` and `Breakpoints.changes(breakpoint, settings): List<BreakpointChange>` (setter name and JSON value, in `saveProperties` order).
  - `Breakpoints.expressionDto(text, previous)` keeps the old DTO's language and mode.
  - `Breakpoints.withCondition` and `Breakpoints.withLogging` give the first changes after an Add Conditional or Add Logging install.
- **`DebuggerKernel.kt`:** `XBreakpointApiDescriptor` (setEnabled, setSuspendPolicy, setConditionEnabled, setConditionExpression, setLogMessage, setLogStack, setLogExpressionEnabled, setLogExpressionObject, setTemporary), and `SearchKernel.setBreakpoint(method, id, requestId, value)`.
- **`ClientSession`:**
  - A `requestIds` counter.
  - `SessionState.breakpointEditor: BreakpointEditorRequest?` (breakpoint key, path, line, show actions rows).
  - `editBreakpoint(key)`, `setBreakpointEnabled` and `closeBreakpointEditor(settings)`.
  - The 321 B rows 2 and 3 are enabled: install, then the `withCondition` / `withLogging` changes, then the balloon.
- **`ui/BreakpointEditorBalloon.kt`:** the rows above, using `CheckboxRow`, `RadioButtonRow`, `TextField`, `Link` and `OutlinedButton`.
  - The two expression boxes are one-line `TextField`s for now (issue 444).
  - More is disabled.
  - Fill `Panel.background`, border `DebuggerPopup.borderColor`, with the balloon's pointer.
- **`EditorView`:** a right click on the line numbers of a line with a breakpoint calls `actions.editBreakpoint` instead of the gutter menu. The balloon shows in an `AppPopup` below that line's number.
- **Thread radios:** `isSuspendThreadSupported` is not in the state, so the All and Thread radios always show (true for Java lines).
- **Make Default:** the button is left out.
- **Tests:**
  - `BreakpointsTest`: `fromState` with the new fields; `changes` with nothing changed, Enabled, Suspend off (NONE), Thread, a condition typed, a blank condition, and the logging fields.
  - `BreakpointEditorTest` (UI): the rows; unchecking Suspend shows the actions rows; Done gives the settings; Esc gives them too.
  - An `EditorView` test: a right click on a breakpoint's number opens the editor, not the gutter menu.

## Addendum (2026-12-16, 09:44 IST): issue 321, measured against JetBrains Client

Measured with the intellij-inspector MCP on JetBrains Client 263.7307.200 (scratch config, dark theme,
normal density), same backend and project as Ideate. All values are in window units (one unit is two
pixels on this screen). Client values come from `component_tree` of `BalloonImpl$MyComponent` and the
gutter, `ui_color` and the component's own picture. Ideate values come from the agent MCP picture of
the running app (PID 20122) and the code.

### Breakpoint editor balloon

The client opened it with `EditBreakpoint` at the caret on line 7 (same panel as the gutter's right click).

| Value | JetBrains Client | Ideate before | Difference / action |
|---|---|---|---|
| Title text | `generalDescription` ("Line breakpoint"), plain 13 | `displayText` ("Main.java:7"), bold | Use `generalDescription` from the state, plain (`getBreakpointNameLabel`, editor balloon case) |
| Body width × height | 416 × 252 (suspend rows only) | 330 × 170 | Content width 400 fixed; sizes below |
| Body insets (left, top, right, bottom) | 8, 5, 8, 5 (panel insets 8/21/8/5 minus the 16 pointer) | 5, 5, 5, 5 | 8, 5, 8, 5 |
| Gap between rows | 5 | 4 | 5 |
| Title row height | 21 | text only | 21 |
| Enabled row | y 26, height 32, check box at x 4 (+4 inner inset) | y about 26 | height 32, start 4 |
| Suspend row | y 68, height 33; All at x 103, Thread at x 155 | radios spaced 8 after the label | height 33; radio x from the row as the client |
| Condition label row | y 106, height 21, label x 4 | label at x 0 | height 21, start 4 |
| Condition field | x 6, y 132, 391 × 34 (combo with expand and history arrow) | x 0, 320 wide, one-line field | x 6, 391 wide; the code editor combo stays issue 444 |
| Bottom row | y 202, height 40; More link x 0 (89 × 17, y 12); Done x 102, 78 × 34 incl. focus inset 3 | More left, Done at the right end | Done follows More with the client's gap (x 102), not pushed right |
| Fill | `#191A1C` (Panel.background) | Panel.background | same |
| Border | `#C0C0C0` at alpha 75 (DebuggerPopup.borderColor unset, toAlpha(Gray._192, 75)) | `0x4BC0C0C0` | same |
| Corner arc | 6 (`BalloonImpl.DIALOG_ARC`), measured about 5 to 6 | 0 | 6 |
| Pointer | on top, 24 wide, 16 long (`DIALOG_TOPBOTTOM_POINTER_*`), tip at the middle of the body | none | Draw it |
| Placement | tip at the line numbers' centre and the line's middle; body centred on the tip, below it | popup's left edge at that point, no pointer | Centre the balloon on the point; body starts 16 below it |

### Breakpoint icon in the gutter (task 101 and 06707b1)

| Value | JetBrains Client | Ideate | Difference |
|---|---|---|---|
| Icon box | 14 × 14 svg, 12 circle | 14 dp box, 12 circle | none |
| Circle x against the line number's right edge | right edge 6 left of the number's right edge (9..21, number ends 21+) | same (6) | none |
| Vertical | centred on the line (line 194..216, circle 199..211) | centred (22 high lines) | none |
| No-suspend breakpoint | `breakpointUnsuspendent.svg` (`#F2C55C`), no line background | red icon and red line | fixed: `Breakpoints.iconPath`, `Breakpoints.paintsLine` (tests) |

### Gutter menu rows (task 101)

The inspector `click` hits only a component's centre, which fell below the file's end, so the menu had no
breakpoint rows; its rows are the same `ActionMenuItem` type: height 26, insets 1/13/1/13, menu border
1 and 6 top and bottom, separators 9, 13 font. Ideate's 101 rows use the shared menu row, already sized by
the layout table of the menu work; no change here.

### Not measured

- The hover ghost (alpha 0.5, `Breakpoint.iconHoverAlpha`) and its tooltip: the inspector can't send mouse
  moves, so they stay as read from the sources in the 09:06 addendum.
- The client's logging breakpoint shows an inline "Log:" expression box under its line; it is not in the
  community sources. Separate issue.

## Addendum (2026-12-16, 09:52 IST): issue 321, balloon rebuilt to the measured table, results

- The balloon now uses the measured sizes from the table above: content 400 wide, insets 8/5/8/5, 5 between
  rows, rows 21, 32, 10 + 33, the condition block 21 + 5 + 40 with the field at x 9, y 6, 385 wide, 30 before
  the 40 bottom row, and Done at x 105. The title is `generalDescription`, plain. The outline is
  `BalloonImpl`'s dialog shape: a pointer 24 wide and 16 long on top, quadratic corners of 6, fill
  Panel.background, a 1 border in DebuggerPopup.borderColor. The popup is centred on the pointer's tip:
  `BREAKPOINT_BALLOON_WIDTH` / 2 left of the line numbers' centre, at the line's middle.
- Test `BreakpointEditorTest.sizesAsJetBrainsClient`: 416 wide, 16 + 252 high, the field 385 wide and 17 from
  the left. It failed on the old layout (330 wide).
- Live (Ideate PID 34621, same project): the balloon window was 416 × 268, its centre at x 430 against the
  numbers' centre 429, its top at line 7's middle. Ink bands against the client's picture, body-relative
  (top, bottom, left): title 10.5/23/13 against 10/22.5/12; Enabled 39/55/16 against 39/55/16; Suspend
  row 81/98/16..233 against 80.5/98/16..233; Condition 114.5/124.5/12.5 against 114/124/12.5; Done's text
  right edge 164.5 against 164. The pixels beside the pointer are transparent.
- Left as they are: the check box label starts 5 earlier than the client's (shared `ToggleRow` gap, issue
  449); More is shown disabled and the field is a one-line text field (issue 444); the logging rows' spacing
  was not measured (the client showed only the suspend rows), so they use the same 5 gap and 4 start.
- Found live and fixed with tests: a no-suspend breakpoint draws `breakpointUnsuspendent.svg` and no line
  background (`Breakpoints.iconPath`, `Breakpoints.paintsLine`). A breakpoint's state that arrived after
  `BreakpointRemoved` added it back (line 5 stayed drawn after a click removed it). Now the removal cancels
  its state stream, as the frontend proxy's scope ends, and `Breakpoints.withState` ignores a key that is
  gone (test `aStateAfterTheRemovalDoesNotBringTheBreakpointBack`). Checked live: removed, it stayed gone.
- The client's inline "Log:" box for a logging breakpoint is issue 450.

## Addendum (2026-12-16, 10:25 IST): hover ghost, measured (issue 454 tools)

Scratch JetBrains Client, `Main.java`, a `mouse_move` to (20, 161) of `EditorGutterComponentImpl` (line 5's number, line y 150–172). Window screenshots before and after:

| Item | JetBrains Client (measured) | Ideate before | Ideate now |
|---|---|---|---|
| Ghost place | ink x 9–21, y 5–17 in the line: the same as a real breakpoint (line 7) | same place | same |
| Ghost colour | (92, 49, 50) where the real one is (219, 92, 92) on the gutter's (25, 26, 28): alpha 0.35 | alpha 0.5 | theme's `Breakpoint.iconHoverAlpha` |
| `Breakpoint.iconHoverAlpha` | Islands Dark / Dark 0.35, Islands Light / Light 0.3 (theme JSON), 0.5 when unset (`EditorGutterComponentImpl.java:987`) | — | same table values |
| Tooltip text | gutter client property `line.number.hover.tooltip` = "Add Breakpoint" | "Add Breakpoint" | same |
| Tooltip place | not measured | — | — |

- Fix: `Islands.breakpointHoverAlpha` reads the key, and the gutter draws the ghost with it. Tests:
  `theGhostFadesTo35PercentInIslandsDark` and `theGhostFadesTo30PercentInIslandsLight` compare the ghost
  with a real breakpoint on the next line. Without the fix both read 0.5.
- The tooltip didn't show for posted moves while the scratch window was inactive. The gutter queued it
  (`TooltipController.showTooltipByMouseMove`), but no balloon appeared. Measuring its place would mean
  focusing the client window and taking focus from the user, so it stays unmeasured.

## Addendum (2026-12-16, 10:39 IST): density

The JetBrains Client measurements written today were made at the default (normal) density. The scratch config has no density setting saved. See check-box-gap-and-icon-button-focus.md.

## Addendum (2026-12-24, 18:47 IST): breakpoints move with their code (issue 719)

This replaces the earlier note that the line moves after an edit are the backend's: the backend never moves a breakpoint.

How JetBrains Client does it: `FrontendXLineBreakpointVisualizationManager.MyDocumentListener` calls `updatePosition()` on
every document change. `FrontendXLineBreakpointProxy.positionChanged` then sends `XBreakpointApi.setLine(id, requestId, line,
documentPatchVersion, highlightRange)`, or `updatePosition` when the line is the same. The backend answers false while its
document isn't at that version and committed (`awaitDocumentIsInSyncAndCommitted`), and the client asks again
(`retryUntilVersionMatchWithRange`). So a new line is never applied to the old text. `BreakpointRequestCounter` drops the
states that answer older requests. A breakpoint whose range is gone, or a second one on a line, is removed
(`cleanUpBreakpoints`).

Ideate does the same: `Breakpoints.moved` works out the new lines, `BreakpointMoves` sends them (one request per breakpoint at a
time; several quick moves go as one). A whole-text change (a file changed on disk) goes through a line diff, as
`DocumentLineDiff.translateLine`.

Checked live with a scratch backend, breakpoint on `Thread.sleep` in line 7:

| Case | Result |
|---|---|
| Two Enters above, then debug | the backend has line 9, and the program stops in line 9 |
| Undo of one Enter | line 8 |
| The line above deleted | line 7 |
| The breakpoint's own line deleted | the breakpoint is removed |
| Two Enters above without a connection | line 9 at once; the backend has line 9 0.4 s after the reconnect |
| File changed on disk: two lines at the top, one at the end | moved once by two lines, 55 to 57 |

After an edit during a debug session or right before one, the class must be compiled again: with the old class the
moved line has no code, and the breakpoint shows as invalid.

Limits:

- `highlightRange` is sent as null.
- An inter-line breakpoint whose line was deleted stays on that line without asking the backend (`canPutAt`).
- When a connection is replaced between an edit's confirmation and the answer to `setLine`, that move is lost.
  JetBrains Client has no handling for this either.

## Addendum (2026-12-24, 23:07 IST): Next Change and Previous Change (issue 760)

`VcsShowNextChangeMarker` (⌃⌥⇧↓) and `VcsShowPrevChangeMarker` (⌃⌥⇧↑) work from the keys, the main menu (Navigate | Navigate
in File) and Find Action. The popup's two arrows run the same code (`showChangeAt` in EditorView.kt), so they scroll now, too.

JetBrains Client's flow, from the bytecode of `FrontendShowChangeMarkerAction` in `intellij.platform.vcs.frontend.split.jar`:

| Step | JetBrains Client | Example: caret on line 1, lines 51 to 53 changed |
|---|---|---|
| find | the first range that ends after the caret's line and doesn't contain it | lines 51 to 53 |
| move | `LineStatusMarkerRendererWithPopup.moveToRange`: the start of the range's last line; for a deletion, the line after it | caret to 53:1 |
| scroll | `ScrollType.CENTER`, which puts the line a third of the way down | line 53 at 100 of 300 px |
| popup | `showHintAt` without a mouse position, once the scrolling has ended | under line 53 |

The two menu rows are grey when there is no change in that direction (`On.NEXT_CHANGE`, `On.PREVIOUS_CHANGE`). A click on a
marker is as before: the caret goes to the range's first line and nothing scrolls.

## Addendum (2026-12-24, 23:40 IST): Android's Back closes the change popup (issue 777)

Seen on the tablet: Back with the popup open left the session. The popup leaves the editor the focus, so no window of its own
takes the key. Escape and Back now ask the same `closeHint` in EditorView.kt, which closes one hint at a time:

| Order | Hint | Closed by |
|---|---|---|
| 1 | change popup | `hover.changePopup = null` |
| 2 | usages list | `usagesKey(CANCEL)` |
| 3 | completion list | `lookupKey(CANCEL)` |
| 4 | Parameter Info | `closeParameterInfo` |

With none of them open, Back is the session's as before. Lists at the caret (Select In…, Quick Documentation, the backend's
popups) take the focus and have closed on Back already. With the soft keyboard up, Android closes the keyboard first.

## Addendum (2026-12-28, 14:40 IST): the More link's shortcut (issue 957)

"More (⇧⌘F8)" had the Mac's shortcut in its text on every system. As in IntelliJ's `BreakpointEditor` constructor, the text is "More" plus the first keyboard shortcut of `ViewBreakpoints` in the keymap in use, for example "More (Ctrl+Shift+F8)", and only "More" if it has none.

## Addendum (2026-12-28, 21:48 IST): the square for a colour (issue 1049)

A line with a colour in it, for example `new Color(255, 0, 0)` in Java, has a square of that colour in the gutter. The backend
sends it as a `ColorIconModel`; IntelliJ paints it as `ColorIcon(16, 13)`. Measured in JetBrains Client, dark theme:

| What | JetBrains Client | Ideate |
|---|---|---|
| size | 13 × 13 in a box of 16 | 13 × 13 in the box of 14 that all gutter icons have |
| from the left | 29; the other icons begin at 28 | 1 to the right of the other icons |
| from the top of a line 22 high | 4 | 4 |
| colour | `#FF0000`, no border, square corners; the colour is the same in every theme | the same |

`bgcolor="#ff0000"` in an HTML file gets no square there either. In JetBrains Client a click opens the colour chooser. Ideate's
square takes no click until it has a chooser (issue 1004). With several icons in one line the next one stands 2 closer than in
JetBrains Client, because of the smaller box.
