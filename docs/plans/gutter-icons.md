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
