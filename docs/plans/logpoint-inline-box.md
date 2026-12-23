# Logpoint inline "Log:" box (issue 450)

JetBrains Client 263.7307.200 shows a logging breakpoint as a box between the lines, with a "Log:" caption and an expression field ("Enter expression to log"). This plan records where it comes from, what it sends, and how it measures, before Ideate builds it.

## Where it comes from

The code is closed. It lives in the frontend module `intellij.debugger.logpoints.frontend`, at `plugins/java-plugin/lib/modules/intellij.debugger.logpoints.frontend.jar` in the client dist. It was read with `javap -c`. The strings are in `messages/XLogpointFrontendBundle.properties`:

| Key | Text |
|---|---|
| `xdebugger.logpoints.editor.label` | `Log:` |
| `xdebugger.logpoints.editor.placeholder` | `Enter expression to log` |
| `xdebugger.logpoints.add.tooltip` | `Add Logpoint` |
| `action.AddLogpoint.text` / `.description` | `Add Logpoint` / `Add a logpoint above the current line` (Ctrl+Alt+F8) |
| `action.EditLogpoint.text` | `Edit Logpoint` |

The classes, in the order they run:

1. `XLogpointPromptAttachmentProvider` (extension `xdebugger.frontendLineBreakpointAttachmentProvider`) gives every line breakpoint an `XLogpointPromptObserver`.
2. `XLogpointPromptObserver` decides whether the box shows. It owns one `XLogpointPrompt`.
3. `XLogpointPrompt` makes one `XLogpointEditor` per open editor of the file.
4. `XLogpointEditor` is the block inlay (an `Inlay<ComponentInlayRenderer<JPanel>>`). It holds the `LogpointLabel`, an `XLogpointExpressionEditor` (an `XDebuggerExpressionEditor`), and `XLogpointInlayLayoutManager`.
5. `XLogpointInterLinePlacementDetector` (extension `xdebugger.breakpointInterLinePlacementDetector`) tells the platform to draw such a breakpoint between lines.

## When the box shows

`XLogpointUtilsKt.canBeLogpoint(breakpoint)` is true when all of these hold:

- the type's `supportsInterLinePlacement` (`XBreakpointTypeDto.lineTypeInfo`, from `XBreakpointTypeApi.getBreakpointTypeList`) is true;
- `hasLogpointTraits`: `suspendPolicy == NONE`, `isLogExpressionEnabled`, and not `isTemporary`;
- `isSurelyFullLine`: `lineBreakpointInfo.highlightingRange == null` (a whole-line breakpoint, not a lambda one).

`XLogpointPromptObserver.shouldShowPrompt(initial)` is `canBeLogpoint && !hasLogpointAtSamePosition`, with one exception. When `initial` is false and there is no box yet, a breakpoint with `suspendPolicy == NONE` and a blank log expression gets no box.

- **At start**, and when the registry setting changes, `shouldShowPrompt(true)` runs. Every existing logpoint gets its box.
- **On each `breakpointChanged`**, `shouldShowPrompt(false)` runs. If it is true, the box shows. Otherwise, if a box is open and `canBeLogpoint` is now false, the box closes. So switching Suspend off in the balloon doesn't open a box on its own. A breakpoint gets one only once it has a log expression, or when the client starts.

Example values:

| Breakpoint state | Box |
|---|---|
| `suspend="NONE" log-message="true"`, no expression, logging on (the test project's line 5), at start | shown |
| same, after unchecking Suspend in the balloon (no box before) | not shown |
| `suspend="NONE"`, log expression `"i = " + i` | shown |
| `suspend="ALL"` | not shown |
| `isTemporary = true` | not shown |

## What it sends

| When | Call (`XLineBreakpointProxy`, then `XBreakpointApi`) | Ideate today |
|---|---|---|
| box shows (`showPrompt` → `ensureLogpointPlacement`) | `setPlacement(INTER_LINE)` if the placement is `ON_LINE` and the type supports inter-line | no `setPlacement` yet |
| box closes (`hidePrompt`) | `setPlacement(ON_LINE)` if the placement is `INTER_LINE` | no |
| typing (`setupSaveTypedExpressionEvery(500)`, `saveExpression`) | `setLogExpressionObject(text, or XExpressionImpl.EMPTY_EXPRESSION when blank)`, then `setLogExpressionEnabled(true)` if it was off | both exist (`DebuggerKernel` 180–181) |
| focus lost (`handleFocusLost`) | `saveCurrentExpressionInHistory` | — |
| Esc (`handleEscapeKey`) | hides the completion list if one is open. If focus never left and nothing was typed since the box opened (`shouldRemoveLogpointOnEscape`), it removes the breakpoint (`removeLogpointOnEsc`). Otherwise it moves focus back to the main editor | — |

Other parts of the module, left for later issues: Up/Down/Left/Right crossing between the main editor and the box (`XLogpointCaretBackForthHandler`), the Shift-hover "Add Logpoint" between lines (`XLogpointInterLineConfigurationProvider`: the `Db_no_suspend_breakpoint` icon at 0.75 alpha), the Add/Edit Logpoint actions, and error marks in the field (`XLogpointMarkupUpdater`).

## Measured against JetBrains Client

Measured 2026-12-16 with intellij-inspector in a scratch JetBrains Client (config jbc321). Islands Dark, **default (normal) density**, editor font JetBrains Mono 13, line height 22. The test project's `Main.java` line 5 is `      total += i;` (6 spaces).

| Part | JetBrains Client | Source |
|---|---|---|
| Place | a block inlay above the breakpoint's line. Line 4 ends at y 88 and line 5 starts at 150, so the gap is 62 | `XLineBreakpointVerticalPlacement.INTER_LINE`: "rendered above that line" |
| Panel | 0, 88, 903 × 62 (the editor's width). Insets 4 top and bottom | `XLogpointEditor` panel, `JBEmptyBorder` |
| Box x | 46, which is `offsetToXY(first non-space of the line).x` (6 × 7.8) | `XLogpointInlayLayoutManager.getXOffsetPosition` |
| Box width | `min(500, available)`, at least 200. Available is the editor width minus the box x, the gutter, the scroll bar and 8 | `layoutContainer`, `calculateAvailableWidth` |
| Box height | content + 8 (54 + 8 = 62) | `preferredLayoutSize` |
| Layered pane | 500 × 54. The label sits at 11, 1 (34 × 16); the box body at 0, 6 (500 × 48) | `LogpointEditorLayeredPane` |
| Box body | `ShadowJava2DBorder(arc 12, FIELD_BACKGROUND, FIELD_BORDER)`. Insets 5 (`ShadowJava2DPainter.Type.NOTIFICATION`). The rounded rect runs from inset − 1 (`LW`): a 1 px border, fill inside | `ShadowJava2DBorder.kt` (community) |
| Field background | dark 0x2B2D30, light 0xF7F8FA. Measured (43, 45, 48) | `LogpointEditorColors.FIELD_BACKGROUND` |
| Field border | dark 0x393B40, light 0xC9CCD6. Measured (57, 59, 64), 1 px. The box is 40 high, border to border | `LogpointEditorColors.FIELD_BORDER` |
| Shadow | about 2 px of (24, 25, 27) outside the border on the editor's (25, 26, 28) | notification shadow |
| Field padding | 8 top, 12 left, 8 bottom, 8 right. The expression editor is 470 × 22 | `createPanel`, `JBEmptyBorder(8, 12, 8, 8)` |
| Field text | the editor font (JetBrains Mono 13), one line 22 high. Text ink starts 2 in (`EditorComponent` inset left 2) | `XDebuggerExpressionEditor` |
| Placeholder | "Enter expression to log", (115, 118, 124) = 0x73767C | |
| "Log:" label | `UIUtil.ComponentStyle.SMALL` (Inter 11), border 1 / 6. On a `fillRoundRect` (arc 12) of the editor scheme's default background, so it cuts the top border. Centred on the border: label 216–232, border at 225 (window y) | `LogpointLabel` |
| Label colour | inactive `JBUI.CurrentTheme.ContextHelp.FOREGROUND`, measured (115, 118, 124). Active (field focused): dark 0xF2C55C, light 0xED820E | `LogpointLabel.setActive` |
| Gutter | the breakpoint's own icon (no-suspend, 12 × 12, (242, 197, 92)) centred on the gap (y 236–248 against the gap 211–273). The gap has no line number. The logpoint's line has no breakpoint line highlight | screenshot |

The focused state (label colour, any field focus ring) was not shown live. The inspector rules don't allow typing into the field, and Esc there would remove the breakpoint. The colours above come from the bytecode.

## Ideate's plan

1. **Block inlay rows in `EditorView`.** Today one `LazyColumn` item is one visual row of `lineHeight`. About 42 places assume that: paging, `scrollToItem`, `centerScrollY`, change markers, the error stripe, sticky lines, `HomeKey`, and diff geometry. The gap needs a shared row-to-y mapping (rows plus inlay heights above given lines), and those places have to use it. This is the large part.
2. **Breakpoint type info.** Call `XBreakpointTypeApi.getBreakpointTypeList` once per project, and keep `typeId → lineTypeInfo.supportsInterLinePlacement`. Read `lineBreakpointInfo.placement` and `highlightingRange` into `LineBreakpoint`.
3. **`LogpointPrompt`**, modelled on `XLogpointPromptObserver` and `XLogpointPrompt`: `canBeLogpoint`, `shouldShowPrompt(initial)`, `setPlacement` on show and hide.
4. **`LogpointBox`**, modelled on `XLogpointEditor`: the sizes in the table above, a save every 500 ms through the existing `setLogExpressionObject` / `setLogExpressionEnabled`, and Esc as in `handleEscapeKey`.
5. **Gutter**: the icon centred on the gap, no line number, and no line highlight for a logpoint.

Tests come first for each step: row-to-y with an inlay, `canBeLogpoint` against the example table, the calls sent on show, hide and typing, and the measured sizes.

_Measured and written 10:48 IST._

## Addendum (2026-12-16, 11:33 IST): step 1 part 3, the gap (issue 460)

- `XBreakpointTypeApi.getBreakpointTypeList(projectId)` answers on the live backend. Types with `lineTypeInfo.supportsInterLinePlacement`: `{"id":"kotlin-line"}` and `{"id":"java-line"}`. Ideate reads the list once and leaves `breakpointTypesFlow` unopened.
- `LineBreakpoint` now carries `typeId` (from `XBreakpointDto.typeId`), `placement` and `fullLine` (`highlightingRange == null`). `Breakpoints.canBeLogpoint` follows `XLogpointUtilsKt.canBeLogpoint`.
- The gap is `Breakpoints.logpointInlayHeight`: line height + 40, scaled. Live in Ideate at line height 22: line 4 to line 5 is 84 = 22 + 62, as JetBrains Client. The 40 is measured at one font size only.
- The gap is drawn in the line's `LazyColumn` item, above the line, and the mapper gets it as `blockInlaysAbove`. The no-suspend icon sits centred on the gap; the line keeps its number. No gap for a line inside a collapsed fold.
- Not done here (step 2 onward): the box itself, and Up/Down into it. A click in the gap moves the caret to the logpoint's line, as `yToVisualLine` maps it.

## Addendum (2026-12-16, 11:40 IST): where the inlay height comes from

Read with `javap -c` from `intellij.debugger.logpoints.frontend.jar` (263.7307.200), and checked against the inspector at editor font 13 (line height 22):

| Part | Code | At font 13 |
|---|---|---|
| Inlay height | `XLogpointInlayLayoutManager.preferredLayoutSize`: content height + `JBUI.scale(8)`; width `JBUIScale.scale(500)` | 54 + 8 = 62 |
| Content (`LogpointEditorLayeredPane`) | `getPreferredSize` = body's preferred height + `calculateTopOverflow()` | 48 + 6 = 54 |
| `calculateTopOverflow` | `max(0, ceil(labelHeight × 0.6) − JBUI.scale(4))` | ceil(16 × 0.6) − 4 = 6 |
| Body | `ShadowJava2DBorder` insets 5 + `JBEmptyBorder(8, 12, 8, 8)` + the field's preferred height | 5 + 8 + 22 + 8 + 5 = 48 |
| Field | `XDebuggerExpressionEditor`: one editor line in the scheme's editor font | 22 |
| Label | `LogpointLabel` (Inter 11, `UIUtil.ComponentStyle.SMALL`, border 1 / 6): 34 × 16 | — |
| Label place (`doLayout`) | x = `max(0, body insets.left + 12 − 6)`, y = `floor(topOverflow + body insets.top − labelHeight × 0.6)` | 11, 1 |
| Body place | 0, topOverflow, full width, height − topOverflow | 0, 6, 500 × 48 |

Only the field's line height follows the editor font; the label follows the UI font. So Ideate takes the gap from its own box's measured height + 8, not from "line height + 40".

A second editor font size could not be measured live: `EditorIncreaseFontSizeGlobal` (`ChangeEditorFontSizeAction`) is enabled only with `CommonDataKeys.EDITOR` in the data context, which needs a focused editor, and the inspector gives no focus.

## Addendum (2026-12-16, 11:41 IST): second font size, measured

The inspector runs `EditorIncreaseFontSize` with `under: "Editor for Main.java"`, which gives the action the editor's data context without focus. Then `EditorResetFontSize` the same way (back to 13 / 22).

| Editor font | Line height | Field | Body | Pane | Label | Gap (lineY[4] − lineY[3] − line height) |
|---|---|---|---|---|---|---|
| 13 | 22 | 470 × 22 | 500 × 48 | 500 × 54 | 34 × 16 at 11, 1 | 150 − 66 − 22 = 62 |
| 14 | 24 | 470 × 24 | 500 × 50 | 500 × 56 | 34 × 16 at 11, 1 | 160 − 72 − 24 = 64 |

Only the field follows the editor line height; everything else stays fixed. So gap = line height + 40 at both sizes, and the 40 is made up of 8 + 6 + 5 + 8 + 8 + 5 (inlay, label overflow, shadow, padding top, padding bottom, shadow).

## Addendum (2026-12-16, 11:54 IST): the box as built

The box follows `XLogpointPromptObserver` (when it shows) and `XLogpointEditor` (what it does).

| Part | Client | Ideate |
|---|---|---|
| When the box shows | `shouldShowPrompt(initial)`: on the first sight of a breakpoint, or on a change unless it went to suspend NONE with a blank expression; and the type `canBeLogpoint`, and no other box on the same line | `Breakpoints.shouldShowPrompt` / `Breakpoints.logpointBoxes`, kept in `SessionState.logpointBoxes` |
| When it closes | `breakpointChanged`: a breakpoint that can no longer be a logpoint | same, in `logpointBoxes` |
| Placement | the box opening sets `INTER_LINE`, closing sets `ON_LINE` | `Breakpoints.placementChanges` → `setPlacement` (`XBreakpointApi.setPlacement`) |
| Saving | `setupSaveTypedExpressionEvery(500)` and on focus loss; blank → `EMPTY_EXPRESSION`; `setLogExpressionEnabled(true)` if it was off | `LogpointBox` ticker + `onFocusChanged`; `Breakpoints.logpointExpressionChanges` |
| Esc | `shouldRemoveLogpointOnEscape`: nothing typed and focus never left → remove the breakpoint; else focus back to the editor | `LogpointBox` `onEscape(remove)` |
| Size | box = 6 + 5 + 8 + field + 8 + 5, inlay = box + 8 | `LogpointBoxLayout.boxHeight` / `inlayHeight`, tested at line heights 22 and 24 |
| Place | x at the line's first non-space column, width min(500, available), at least 200 | `LogpointBoxLayout.width`, `EditorView` |
| Caption | "Log:", small font, grey; yellow (dark) / orange (light) while the field has focus | `LogpointBox` |
| Clicks in the gap | belong to the box's panel; no caret move | `LogpointGap` consumes presses right of the gutter |

Found in the live check: the editor's `onPreviewKeyEvent` sits on an ancestor of the box, so keys typed into the box were typed into the document as well. The editor now skips its key handler while focus is in a child (`focusInChild`). Test: `LogpointGapTest.keysInTheBoxDoNotReachTheDocument`.

Live check on the scratch backend: the box shows on Main.java line 5, typing saves `total` and then `total+i` (seen in the breakpoint state from the backend), the document stays unchanged, and after a restart the box shows the saved text. Esc after typing keeps the breakpoint.

Not copied (asked head for a D entry): the field has no completion or highlighting (the client uses an `XDebuggerExpressionEditor`), no Up/Down between the editor and the box (`setupKeyStrokes`), and the notification shadow is one faint ring instead of `ShadowJava2DPainter`.

## Addendum (2026-12-16, 11:58 IST): the parts not copied are issues, not deviations

Head: these are gaps to close, so no D entry. The plain field is part of issue 444 (comment added there), Up/Down is issue 461, and the shadow is the new issue 467. `LogpointBox`'s KDoc names all three.

## Addendum (2026-12-16, 12:09 IST): arrow keys between the editor and the box (issue 461)

Copied from `XLogpointCaretBackForthHandler` (read from the bytecode; `setupKeyStrokes` registers it). Its base, `moveInsideOrOutsideLogpointEditor`, only acts with one caret and no selection. In Ideate the editor side is `LogpointArrows.intoBox`, called first in `performEditorAction`, and the box side is `LogpointArrows.outOfBox`, called from the field's `onPreviewKeyEvent` for plain arrows with no selection.

| Key | Editor → box | Box → editor |
|---|---|---|
| Down | box above line + 1, caret column ≥ that line's indent; field caret at column − indent | field caret on its last line → line of the breakpoint, column + indent |
| Up | box above the caret's line, same column rule; field caret at column − indent | field caret on line 0 → breakpoint line − 1, column + indent (none on line 0) |
| Left | caret at line start, box above that line → field end | field offset 0 → end of the previous line |
| Right | caret at line end, box above line + 1 → field start | field offset = length → start of the breakpoint line |

Example with `class Main {\n  int a;\n}` and the box above line 1 (indent 2): Down at offset 4 (line 0, column 4) puts the field caret at 2. From field column 2, Down goes to offset 17 (line 1 starts at 13; column 2 + 2) and Up to offset 4; a column past the line end is clamped to it (21).

While the box has focus the editor draws no caret, as an IntelliJ editor without focus draws none (`focusInChild`).

Tests: `LogpointArrowsTest` (the table), `LogpointGapTest.downEntersTheBoxAndUpLeavesIt` and `theEditorsCaretHidesWhileTheBoxHasFocus` (both fail without the fix). Checked live on backend 6010: Down/Up from `for (in|t` keep the column, Right at the line end enters the box, Left at its start returns to the line end, Down twice reaches line 5.

## Addendum (2026-12-16, 12:14 IST): the notification shadow (issue 467)

`drawNotificationShadow` in `LogpointBox.kt` copies `ShadowJava2DPainter.paintShadow` (community source, `platform/platform-impl/src/com/intellij/ui/ShadowJava2DPainter.kt`) for type `NOTIFICATION`, with arc 12 and no hidden sides. Colours are `Notification.Shadow.<side><0|1>Color` from the theme, falling back to `DEF_COLOR` (`Gray._200` at alpha 50).

| Theme | Insets | Outer colour (`…0Color`) | Inner colour (`…1Color`) |
|---|---|---|---|
| Islands Dark | 5 | `#00000000` | `#00000010` |
| Islands Light | 5 | `#FFFFFF00` | `#80808010` |

What it paints: each side is a linear gradient from the 0 colour at the outer edge to the 1 colour at the body; each 5 × 5 corner runs from its centre to the body's corner; the four 12 × 12 squares under the body's rounded corners are filled with the 1 colour.

Live check (Islands Dark, 2×): left and bottom sides show 2 dp of (24, 25, 27) on the editor's (25, 26, 28), the same as the JetBrains Client measurement in the table above. Test: `NotificationShadowTest`.

## Addendum (2026-12-16, 12:25 IST): Shift-hover "Add Logpoint" between lines (issue 462)

Measured from the sources, not live: the inspector cannot hover. Community 263.7307.200 sources plus the closed frontend jar (`javap -c`).

| What | JetBrains Client | Ideate |
|---|---|---|
| Provider | `XLogpointInterLineConfigurationProvider` (frontend jar) | `Breakpoints.spotAt` / `hoverType` |
| Hit area | registry `xdebugger.logpoints.suggestion.area`, default MEDIUM | MEDIUM only |
| Band | `min(shift, lineHeight / 4)`, shift = `(lineHeight − ascent) / 2`, 0 when block inlays under `y + lineHeight` reach 1.5 lines (`EditorUtil.yToLogicalLineWithInterLineDetection`) | same; at line height 22, ascent 16 → 3 px at a line's top and bottom; on-line check is `<=` |
| Modifiers | `BreakpointArea.from`: ⌘ (Ctrl off the Mac) → on the line; Shift alone → above the line from either half; line 0's top edge without Shift → nothing | same |
| Available | `availableFor(line)`: no INTER_LINE breakpoint at that line | `interLineLines` from `placement` |
| Hover type | `getBreakpointHoverType`: INTER_LINE_ONLY / ON_LINE_AS_FALLBACK (Shift, no Alt) / ON_LINE_ONLY | `BreakpointHoverType`, same rules |
| Icon | `Db_no_suspend_breakpoint` scaled 0.75, alpha `Breakpoint.iconHoverAlpha`, `iconX = right − width`, `iconY = lineTop − height / 2`; the number stays | `breakpointUnsuspendent.svg` 0.75 × 14 dp = 10.5 dp, right edge = full icon's right edge, centred on the line's top |
| Tooltip | `xdebugger.logpoints.add.tooltip` "Add Logpoint" | `logpoint.add` |
| Click | `XToggleLineBreakpointActionHandler`: INTER_LINE placement, `isLogging` true, no balloon; Shift-click → logging + balloon, never removes; placement falls back to ON_LINE when no type supports inter-line | `BreakpointClick.Install(interLine)`, `installationRequest(…, interLine)`; Shift-click → `BreakpointAdd.LOGGING` |
| Line-number Shift-click | `EditorImpl.clickOnBreakpointOverLineNumbers` ignores Shift: toggles | the Shift guard on the line-number branch is gone |

Not done: `InterLineShiftAnimationImpl` (300 ms EASE_IN_OUT, line numbers move apart while hovering between lines). Follow-up: issue 470.

## Addendum (2026-12-16, 12:34 IST): Add Logpoint and Edit Logpoint actions (issue 463)

From the frontend jar (`intellij.debugger.logpoints.frontend.xml`, `javap -c`) and community `XToggleLineBreakpointActionHandler` / `XDebuggerEditBreakpointActionHandler`.

| What | JetBrains Client | Ideate |
|---|---|---|
| Add Logpoint | `ToggleLogpointAction` = `XToggleLineBreakpointActionHandler(temporary = false, INTER_LINE)` | `EditorView.performEditorAction("AddLogpoint")` → `Breakpoints.addLogpoint` |
| Shortcut | `$default`: `control alt F8`; GNOME, KDE, XWin: remove it, add `control alt 8` | `KeymapShortcuts.PLUGIN_SHORTCUTS`: `$default` and XWin (GNOME and KDE inherit XWin); ⌘⌥F8 on macOS through the Ctrl/⌘ swap |
| Toggle | `findBreakpointAtLine(type, file, line, INTER_LINE)` → remove; else install; `canRemove` true from the keyboard | the file's INTER_LINE breakpoint at the caret line → `Remove`; else `Install(interLine, onLineFallback = false)` |
| Placement | keyboard: no ON_LINE fallback (`allowOnLineFallback` only for gutter clicks); `isEnabled` false where no type sits between lines | the session logs "No logpoint possible above line N" and sends nothing |
| Logging | `isInterLineAction` → `isLogging` true, no balloon; `logExpression ?: selectedText` | `isLogging` true; selected text → `logExpression` (`expressionDto`) |
| Edit Logpoint | `XDebuggerEditLogpointActionHandler`: `findSelectedBreakpoint(…, INTER_LINE)` → editor balloon; no shortcut, no menu group | `"EditLogpoint"` → `Breakpoints.logpointAt` → `editBreakpoint`; returns false with no logpoint, so the backend gets it |

Not done: one caret only (`getAllPositionsForBreakpoints` takes every caret's line). Ideate's editor has one caret here.

Found live: a new logpoint's box doesn't take focus (JetBrains Client: `XLogpointAddedEventTracker`). Issue 472.

## Addendum 2026-12-16 14:33 IST: a new logpoint's box takes focus (issue 472)

Read from the bytecode of `intellij.debugger.logpoints.frontend.jar` (JetBrains Client 263.7307.200).

- `XLogpointAddedEventTracker(wasAdded, isLogpoint)` does not move focus. `editorShown()` returns true once for a newly added logpoint, and `XLogpointPromptObserver.editorShown` then only calls `XLogpointUsageCollector.logAdded` (usage statistics).
- The focus comes from `XLogpointPromptObserver.createPrompt`, which runs when the observer decides a box should show (`shouldShowPrompt`). It ends with `XLogpointPrompt.createEditorsForOpenEditors(true)`. That makes a box in each open editor of the breakpoint's file, and calls `XLogpointEditor.focus()` on the first box only (the flag is cleared after one focus).
- A file opened later gets its box through `XLogpointPrompt.editorOpened`, which does not focus.
- The `xdebugger.navigate.to.breakpoint.expression` project remote topic (`NavigateToBreakpointExpressionRequest(breakpointId, breakpointSourceFileId, focusOnLoggingExpression)`) also calls `XLogpointPrompt.focus()`. But the backend sends it only from `BreakpointExpressionUsage.navigate` (Find Usages results inside breakpoint expressions), not when a logpoint is added. So it is not part of issue 472.

What Ideate does:

| Client | Ideate |
|---|---|
| `createPrompt` → `createEditorsForOpenEditors(true)` | `ClientSession.refreshLogpointBoxes` sets `SessionState.addedLogpointBox` (`AddedLogpointBox.next`) for a box that opened, e.g. `AddedLogpointBox("{\"uid\":4}", 3)` |
| `XLogpointEditor.focus()` on the first open editor | `EditorView` sets `logpointFocus = IntoBox(line, 0)` when `addedLogpointBox` changes while its breakpoint's file shows |
| `editorOpened` (no focus) | the `addedLogpointBox` value present when the view opened for a file is ignored |

A breakpoint just added reaches Ideate as `BreakpointAdded`, so it is "first seen" (`initial`) like the start-up ones; the client's observer is also created fresh for it, and `createPrompt` focuses in both cases. Only an open editor decides, so Ideate does not tell the two apart either.

Esc in a box that never lost focus and has no typed text then removes the logpoint (`shouldRemoveLogpointOnEscape`), which already worked once the box had focus.

## Addendum (2026-12-16, 17:19 IST): line numbers move apart between lines (issue 470)

JetBrains Client, read from the sources and the logpoints frontend jar:

| Step | JetBrains Client | Ideate |
|---|---|---|
| Trigger | `BreakpointPromoterEditorListener.updateActiveLineNumberIcon` sets `line.number.hover.between.lines` only for `INTER_LINE_ONLY` | `breakpointGhost` with `BreakpointHoverType.INTER_LINE_ONLY` |
| Rows | `EditorGutterComponentImpl.updateInterLineShiftState`: the active line's visual line below, the one before it above | `InterLineShift(rowBelow)`, `rowBelow = visual.visualRowOf(lines.starts[ghost.line])` |
| Size | `EditorUtil.calculateInterLineShift`: `(lineHeight − ascent) / 2`, 0 when block inlays above the lower line reach 1.5 lines | `Breakpoints.interLineShift` (also used by `spotAt`); line height 22, ascent 16 → 3 px |
| Animation | `InterLineShiftAnimationImpl`: 300 ms, `Easing.EASE_IN_OUT` = `bezier(.42, 0, .58, 1)`, `round(from + (to − from) · t)`; a new pair starts from 0; `stopShift` animates back to 0 | `Animatable` with `tween(300, CubicBezierEasing(.42f, 0f, .58f, 1f))`, rounded per frame; new row → `snapTo(0)` |
| What moves | `getShiftForVisualLine`: above −shift, below +shift; line numbers (`yShifted`), icon rows, fold anchors and icons | `EditorLine(gutterShift)`: numbers, breakpoint/ghost icon, gutter icons, fold mark |
| What stays | the between-lines hover icon (`iconY = y − height / 2`, unshifted) and the text | the inter-line ghost and the text |

Live check on Main.java, pointer on line 7's top edge: Before, 6 and 7 stay level with their text under the
ghost; After, 6 and its fold arrow move up 3 px and 7 moves down 3 px. Test:
`BreakpointsTest.hoverBetweenLinesMovesTheTwoNumbersApart`.

## Addendum 2026-12-23 08:03 IST: row backgrounds are painted before all rows (issue 485)

While the pointer is between two lines, the lower line's number and icons move down into the next row. Each row painted its own background, so the caret row's band covered the part that reached into it. IntelliJ paints every background first, then numbers and icons (`EditorGutterComponentImpl.paintComponent`).

- `drawRowBackgrounds` (`EditorView.kt`) paints a row's full-width backgrounds: the caret row, a breakpoint's line, a diff block. The list calls it for every visible row before it draws the rows; a sticky line calls it for itself.
- The numbers and icons stay in their rows. With no background left in the rows, nothing covers what reaches out of one, so a separate gutter layer isn't needed.
- This also holds without the hover: at a small line spacing a 14 dp icon is higher than its row.
- Test: `BreakpointHoverTest.aMovedIconStaysOverTheCaretRow` (13 pixel rows of the icon; 12 before the fix).
