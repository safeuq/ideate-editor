# Coverage marks in the editor's gutter (issue 881)

Written 2026-12-28 05:21 IST. After Run with Coverage the lines of a covered file get a green, yellow or red bar in IntelliJ's gutter. Ideate shows none. The rules below are from the sources in intellij-community; what the backend sends was read on the desktop from a run of a small Java class. Not measured in JetBrains Client yet.

## What the backend sends

One `LineMarkerHighlighterModel` for each line that has code, in the document's markup. Example, `size(3)` was called once:

| Line | Text | Key |
|---|---|---|
| 3 | `public class Cover {` | `LINE_NONE_COVERAGE` |
| 5 | `if (sides > 3 \|\| sides < 0) {` | `LINE_PARTIAL_COVERAGE` |
| 6 | `return 4;` | `LINE_NONE_COVERAGE` |
| 8 | `return sides;` | `LINE_FULL_COVERAGE` |
| 12, 13 | a method that nothing calls | `LINE_NONE_COVERAGE` |
| 17, 18 | the body and the end of `main` | `LINE_FULL_COVERAGE` |

| Field | Value |
|---|---|
| `renderer` | `FillingLineMarkerRendererModel`: `rendererTextAttributesKey` (the key above), `icon` null, `maxWidth` 8 |
| `position` | `LEFT` |
| `isActive` | true: a click does something |
| `start`, `end` | equal, at the line's first letter; the mark belongs to the line |
| `textAttributesKey` | null |
| `layer` | 5999 |
| `properties.isVisibleIfFolded` | false |

- Every mark came twice, with two ids and the same place and key. Painting both gives the same picture.
- They come again after a new connection to the same backend, without another run.
- All open files get them, also files that weren't run (all `LINE_NONE_COVERAGE`).
- Ideate reads them today as highlights without a key, which paint nothing.

## What IntelliJ paints

`FillingLineMarkerRenderer.paint`: a rectangle over the line's whole height, in the key's background colour, or its foreground colour when it has none; as wide as the area, at most `maxWidth`; then the icon, if there is one.

| Key | Light scheme | Dark scheme |
|---|---|---|
| `LINE_FULL_COVERAGE` | `ccffcc` | `485848` |
| `LINE_PARTIAL_COVERAGE` | `ffffcc` | `80805a` |
| `LINE_NONE_COVERAGE` | `ffcccc` | `715353` |

These are the foreground colours of `DefaultColorSchemesManager.xml`. A theme's scheme can have its own.

Where: the left free painters' area (`EditorGutterComponentImpl`).

| Column, left to right | Width |
|---|---|
| annotations, line numbers, gap | as today |
| **left free painters' area** | **8 + 2 = 10**, and 0 while the editor has no visible mark at `LEFT` (`calcLineMarkerAreaWidth`, `getLeftFreePaintersAreaWidth`) |
| icons, gap, folding, change markers | as today, 10 further to the right |

So the text moves 10 to the right when the first mark comes, and back when the last one goes.

A mark in the middle of a collapsed fold isn't painted and doesn't count for the area (`isLineMarkerVisible`).

## Part 1: the marks

After the docked popups are on main. About 80 lines and two tests.

| File | Change |
|---|---|
| `session/ClientSession.kt`, `HighlighterElement.toRaw` | for a `LineMarkerHighlighterModel` with a `FillingLineMarkerRendererModel` at `LEFT`: the key chain is that of `rendererTextAttributesKey`, and a new field `gutterFillWidth` has its `maxWidth`. Other renderers and positions stay as they are |
| `session/ClientSession.kt`, `RawHighlight` and `Highlight` | the field `gutterFillWidth: Int?` |
| `MarkKind` (issue 928) | a kind for these marks, so that typing asks `highlights.ofKind(…)` and doesn't go through the whole list |
| `ui/EditorView.kt`, where `iconAreaLeft` is computed | 10 dp more while a mark is visible; the area's left edge goes into `EditorMetrics` |
| `ui/EditorView.kt`, the line's drawing | the rectangle at the area's left edge, before the icons, in `style.background ?: style.foreground` |

The mark must paint nothing in the text, though its style now has a foreground colour. Its range is empty, so no letter has it; a test holds that.

Tests: a file with three marks has three bars of the right colour and its text 10 dp further right; without marks nothing moves.

No method may get more than 255 registers in the APK (run-suites.sh checks it): the new column is computed in a function of its own.

## Part 2: a click on a mark (issue 990)

IntelliJ shows a hint with a small toolbar (previous and next mark, the tests that cover the line, the bytecode, the colours, hide) and a line on how often the line was run (`CoverageLineMarkerRenderer`). The click goes to the backend through `LineMarkerActionModel.click` (`LINE_MARKER_ACTIONS_KEY`), an extension Ideate has registered and doesn't use. What the backend answers isn't known yet.

## Not checked yet

- JetBrains Client: the bar's place, the 10 dp, and the colours in Islands Light and Islands Dark.
- Whether marks for a covered file also come with a thin stripe on the scrollbar, as in IntelliJ (`CoverageEditorAnnotatorImpl`). In this run no mark had `isThinErrorStripeMark`.
- A mark with an icon (`AllIcons.Gutter.Unique`, a line that only one test covers): needs a run with tests and tracking.

## Addendum (2026-12-28, 08:22 IST): measured in JetBrains Client, and part 1 built

This answers the first two points under "Not checked yet". Measured in JetBrains Client in Islands Dark at 22 dp a line:

| What | Measured |
|---|---|
| a bar | 8 dp wide, the whole line high; bars of neighbouring lines touch |
| its place | 4 dp right of the line numbers, left of the icons and the fold arrows |
| the gutter | 77 dp, without marks 67 |
| the colours | full #375239, partial #5E4D33, none #5E3838: the theme's own scheme, not the values of the table above |
| the scroll bar | no marks |
| a collapsed method (line 16, its lines 17 and 18 hidden) | one green bar on line 16 |

The last row follows from `isLineMarkerVisible`: a mark strictly inside a collapsed region is hidden, one exactly at the region's start or end shows on the region's row. `isVisibleIfFolded` isn't asked there.

What differs from the plan:

- The colour doesn't go into the highlight's style, so the text can't get it: `Highlight.gutterFill` has the colour (background, else foreground of the key) and the width. The session reads it from the scheme's key, so it fits every theme.
- `MarkKind.GUTTER_FILL` finds the marks, `rememberGutterFills` leaves out the hidden ones, and `EditorLineMarks.gutterFills` has them by row.
- The bar's place needs no field in `EditorMetrics`: it is `iconAreaLeft` less `GUTTER_FILL_AREA` (10 dp).
- Only a file's own editor shows them, not a diff.

Not measured: Islands Light.

## Addendum (2026-12-28, 10:12 IST): what the backend answers to a click (issue 990)

Read from one click on line 5's yellow mark, sent by a local test build. This answers "What the backend answers isn't known yet" in part 2.

The client sends `LineMarkerActionEvent(id, BUTTON1)` through `LineMarkerActionModel.click` of the markup the mark came in. `id` is the mark's highlighter id, e.g. 113965. The backend opens the hint itself and sends it 0.2 s later through `hintCollection`, the channel Ideate already shows hints from:

| Part of `BeHint` | Value |
|---|---|
| `context` | `BePopupPositionEditorGutterContext`: the editor, the line, a horizontal offset |
| `displayFlags` | `HideByAnyKey`, `HideByTextChange`, `HideByOtherHint`, `HideByScrolling` |
| `content` | a `BeIdeToolbar` (an action group, as in the backend's tool windows) and a `BeEditorFragment` (an editor of the kind `Preview`, the first and last line, fold column and gutter shown or not) |

The fragment's text comes as a document of its own just before the hint, 38 characters for line 5.

Ideate shows nothing today: `BackendPopups.showHint` knows neither of the two controls in a hint. It would also place the hint at the caret instead of the clicked line.

### What IntelliJ's hint has (`CoverageLineMarkerRenderer`)

| Entry of the toolbar | Shown | What it does |
|---|---|---|
| Previous Coverage Mark, ⌥⇧↑ | always; disabled when no line has another status | caret to the start of the nearest line above with another status, from the first line on to the last; that line in the middle of the view; the hint there |
| Next Coverage Mark, ⌥⇧↓ | the same | the same downwards |
| Show Covering Tests | only for a run that kept the coverage of each test | the list of those tests |
| Show Bytecode | when the plugin has the action | the bytecode window |
| Edit Coverage Colors | only for a line with coverage data | the colour page in Settings |
| Hide Coverage | always | takes the marks away |

Under the toolbar, after a line of 1: the report on the clicked line in the editor's font, with 4 above and below and 8 left and right. The border and the line are Gray 206 in a light theme, Gray 75 in a dark one.

A click counts between the coverage column's left edge and the icons' left edge.

Not measured yet: the hint's size and place in JetBrains Client.

## Addendum (2026-12-28, 10:16 IST): the hint's place, from the sources (issue 990)

A click on line 5's mark in JetBrains Client opened no hint in a test run with the client in the background. The likely reason: `LocalHintManager.showEditorHint` returns while the application isn't the active one. So the hint isn't measured; the place below is read from `LocalHintManager.showGutterHint` and `HintManagerImpl.getHintPosition`.

| | Rule |
|---|---|
| Left edge | the gutter's left edge + 8 |
| Top edge | the lower edge of the clicked line |
| No room below in the window | above the line, if it fits there |
| Focus | the toolbar's shortcuts belong to the editor, so the caret stays there |

The toolbar's height and the space around its icons need a look at a client in front.

## Addendum (2026-12-28, 10:50 IST): the hint measured in JetBrains Client (issue 990)

Seen with the window in front, Islands Dark, density 2, editor font size 13. The report's text was "Partially Covered" and "Covered 2/4 branches". All in dp:

| Part | Size |
|---|---|
| Whole hint | 188 × 100: 1 empty on each side, no line around it that can be seen |
| Toolbar | 34 high: 5 above and below, 7 at the sides, buttons 26 × 24 |
| Between toolbar and report | 5, and 1 more above the report |
| Report's box | 170 × 50 with 8 at the sides, 4 above and below; a line of 1 (#787878), 2 inside it |
| Text | 164 × 44: two lines of 22, on the caret row's colour (#1F2024) |

The report sets the hint's width, not the toolbar. Buttons that don't fit go behind a ">" at the right end: for the two-line report only "Hide coverage" (91 wide), for "Uncovered" all but the two arrows.

From the gutter's left edge: the hint starts at 7 (its empty 1), the toolbar at 8, the report's box at 16. Top: the lower edge of the clicked line.

"Next" puts the caret at the start of the next marked line (6:1 from line 5) and shows that line's hint. Shift alone leaves the hint open, an arrow key closes it. The caret stays where it was after a click on the mark.

Not tried: scrolling, a line with no room below it, and a click behind the ">".

## Addendum (2026-12-28, 12:39 IST): the hint is built (issue 990)

The three cases left open above, seen in JetBrains Client with a window 480 high, and what Ideate does:

| Case | JetBrains Client | Ideate |
|---|---|---|
| Scrolling | the hint closes | the same |
| Pointer on the ">" | the whole toolbar opens over the hint's upper left corner, without a click; "Hide coverage" has the width 0 in it, so it can't be seen or clicked | opens at the same place; "Hide coverage" is there and works |
| No room below (line 16, hint 78 high) | measured against the window, not the screen. The hint's top is at the clicked line's top: it covers the line and ends 12 below the window | the hint's bottom is at the line's top (deviation D127) |

The place without room below comes from `HintManagerImpl._getHintPosition`: it takes the hint's height off for a hint above the line only when `showByBalloon` is off, and `getHintPosition` passes `EDITOR_BALLOON_HINTS`, which is on.

How it works in Ideate:

- `EditorView` finds the mark with `gutterFillAt`; `ClientSession.lineMarkerClicked` sends the click through the markup the mark came in. The backend decides what opens.
- `BackendPopups.showHint` makes a `PopupToolbar` and a `PopupFragment` of the two controls. `BackendBalloonView` draws them at the line's gutter; `PopupPlacement` gets the window's top and bottom.
- The toolbar is asked for, and its buttons run, with the editor's context. With the toolbar's own context the backend runs nothing ("target component is not showing"), because it never shows the toolbar itself.
- "Hide coverage" has no text in its presentation. The text comes from the action's own component (`AsyncActionsModel.getComponent`, a `BeLink`).
- Show Bytecode is grey although the backend sends it enabled: it is on the list of actions whose result Ideate doesn't show yet (issue 870).

Only gutter hints are measured against the window. Hints at the caret go by the same rule in `HintManagerImpl`, but in Ideate they still go by the screen; that isn't measured.

Found on the way (issue 1015, there since 4 December): when any document closed, the marks of all documents were forgotten, because every document's own markup has the source name `document`. The hint's report is a document too, so the marks answered only until the first hint closed. `GutterMarkups.removeMarkup` now drops the entries of the one markup.

## Addendum (2026-12-28, 19:22 IST): a click goes on when the gutter changes (issue 1030)

`CoverageHintTest.theHintGoesWithAKeyAndAnotherHint` failed now and then in full runs: the arrow key didn't close the hint. Marks are shown 32 ms after their message, so the first one can arrive in the middle of the test's click. The app had the fault, not the test:

| The test | Before | Now |
|---|---|---|
| as it is, 40 times | 3 failures | none |
| the mark sent between press and release | fails at the same check | passes |

The editor's handlers for clicks, drags and the pointer were `pointerInput(file.path, metrics)`. Compose starts such a handler anew when a key changes, and the new one hasn't seen the press. `metrics` changes with the first coverage mark, with each line added or removed, with more icons side by side in the gutter, and with annotations.

| Between press and release | Before | Now |
|---|---|---|
| the first coverage mark arrives, click | no caret, no focus | the caret moves, the editor has the focus |
| lines are added, click | the same | the same |
| the first coverage mark arrives, drag | the selection stays as it was | the selection goes on |
| the first coverage mark arrives, a finger's tap | nothing | the caret moves |
| a long press | opens the menu | the same: `ContextMenuArea` never starts anew |

The handlers now read `EditorLatest.metrics` and `EditorLatest.actions`, which each composition sets. They start anew only for another file, text style, density or tab size. The actions are there too, because a diff's side makes new ones with each change and the handlers got them only when they started anew.

A pinned line's click had the same fault: its handler started anew with each scroll and each edit. It now runs as long as the line's place.
