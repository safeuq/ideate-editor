# Plan: split tool windows stacked on a phone held upright (pending row 64)

Plan, 2026-12-02 02:39 IST, by runtime. No code yet: fable reads this first.

## 1. What the user asked

Pending row 64, user's words (2026-11-30): "make that change a standard for all toolwindows with a draggable
vertical divider: Git, Build, Services, Run, etc." "That change" is the Build tab on a phone held upright
(ideate-editor 979922a, 0df4599, fc1f086; `docs/terminal-and-consoles-spec.md`, addendum "the Build tab in
phone portrait"). It has two parts:

1. **The split.** The two panes, left and right, become top and bottom, with a draggable divider (a 1 px line, at
   least 12 dp to grab).
2. **The toolbar split.** The console's controls (Soft-Wrap, Scroll to the End, Clear All) go in a row above the
   console pane, and the action controls (Rerun, Stop, Pin, Filter) in a row above the other pane.

For Git the user said which pane goes where: the top pane holds the branches and the commits, with the branches
sidebar kept inside it; the bottom pane holds today's right pane, which is the changes tree over the commit
details. This applies only to a phone held upright (`ScreenLayout.PORTRAIT` and narrower than 600 dp, as for
Build: `ClientScreen.kt` `phoneWidth`). Wide layouts stay as they are.

## 2. Which windows have such a split today, and how Ideate draws them

| Window | Split in IntelliJ | How Ideate draws it now | Row 64 work |
|---|---|---|---|
| Build, and Run for a Gradle or Maven task (`BuildView`) | tree, then console | Lux panel; the tree (`PanelBuildTree`) and the console (`PanelConsole`) are drawn by Ideate | done (`stackedBuildView`, `LuxDialogView.kt`) |
| Run for an application (`Main`) | none: a toolbar strip on the left, then the console | Lux panel plus `PanelConsole` | none: there is no split. The left strip is not part of the standard ("windows with a draggable vertical divider") |
| Version Control, Log tab (`MainFrame`) | branches sidebar, then toolbar and commit table, then the changes tree over the commit details | the whole panel is a Lux bitmap; no client-drawn pieces | **the only real work now**, see 4 |
| Services | service tree, then the selected service's content | not built (terminal-and-consoles-plan, phase 5, "needs a probe; later") | the phase 5 brief follows section 5 |
| Debug | frames, then variables (Threads & Variables tab), plus the console tab | not built (phase 6, "needs a probe; later") | the phase 6 brief follows section 5 |

So of the windows named, only Git needs building now. Services and Debug get the standard when they are built.

## 3. Why Git can't simply be laid out again

Read in `intellij-community-263.7307.200`:

- `platform/vcs-log/impl/src/com/intellij/vcs/log/ui/frame/MainFrame.java:172-178`:
  `myDetailsSplitter = new OnePixelSplitter(true, DETAILS_SPLITTER_PROPORTION, 0.7f)` (changes tree over details,
  already top-bottom) and `myChangesBrowserSplitter = new OnePixelSplitter(false, CHANGES_SPLITTER_PROPORTION, 0.7f)`
  (table left, details right). The `false` is fixed in code.
- `MainVcsLogUiProperties` has no setting that turns that splitter. The one orientation setting,
  `Window.DiffPreviewVerticalSplit` (`DIFF_PREVIEW_VERTICAL_SPLIT`, `FrameDiffPreview.kt:91`), only moves the
  diff preview.
- Lux sends no component tree (`docs/lux-protocol.md` section 1). It sends draw commands and the few pieces
  Ideate draws itself (`PanelLocal`: console, build tree, changes list, editor). For Build the panes were
  found from those pieces' bounds (`buildStrips`). Git has none.

So for Git, Ideate has to cut the backend's picture into two pieces and draw one above the other, as it already
cuts the Build toolbar buttons (`BuildCellView` in `ui/lux/BuildToolbarCells.kt`: it draws a rectangle of the
panel's bitmap and sends taps back with the rectangle's offset).

## 4. Git: the design

### 4.1 Finding the split in general

`OnePixelDivider.paint` (`platform/platform-api/.../OnePixelDivider.java:64-81`) fills its bounds with
`JBColor.border()`, which is `Borders.color` in the UI table. So a split side by side shows in the bitmap as a
1 dp wide column of `Borders.color` that runs from the panel's top (below any toolbar row of the whole panel) to
its bottom.

- New `internal fun verticalDividers(frame: LuxFrame, color: Int): List<Int>` in a new file
  `ui/lux/StackedSplit.kt`: the x positions (dp) where every pixel of the column from the panel's toolbar row
  down to the bottom is `color`. It scans one row of pixels first and checks only the columns that match there,
  so it costs about a row plus a few columns.
- For Git the split is the **rightmost** such column. The branches sidebar's own divider sits further left and
  stays inside the top pane, as the user asked. ponytail: if the diff preview is on (`SHOW_DIFF_PREVIEW`), its
  divider becomes the rightmost one and the cut is wrong; then turn the preview off or take the second from the
  right.
- The same scan serves Services and Debug if they come as bitmaps. Build keeps `buildStrips`, because its pieces
  have bounds.

### 4.2 Sizes told to the backend

The pane on screen is `w × h` dp (for example 393 × 700 on a Pixel 3a upright, with the tool window header taken
off).

| What | Value (example) | Why |
|---|---|---|
| Panel width told to the backend | `2w + 1` (787) | each side gets the phone's width; 1 is the divider |
| Backend divider position | `x = w` (393) | the left pane is exactly the top pane's width |
| Panel height told to the backend | see 4.3 | both panes share one height in the backend |

The backend keeps its own divider at `CHANGES_SPLITTER_PROPORTION` (0.7 by default, so x = 551 at 787). To move
it to `w`, Ideate sends a drag on the divider (Lux press at the found x, move to `w`, release). **The backend
saves that proportion** in its own settings (the splitter's proportion key, `PropertiesComponent`). If the
backend runs on the user's IntelliJ settings (row 72), their desktop Git log changes too. Ideate therefore
remembers the x it found first, and drags back to it when the phone leaves upright or the window closes.
ponytail: a backend killed in between keeps the moved divider.

### 4.3 The one choice that needs the user

The backend lays both panes out at the **same height**, which is the panel's height. Ideate's stacked panes are
`h1` (top) and `h2` (bottom), and `h1 + 1 + h2 = h`. Only one height can be told to the backend:

| Option | Backend height | What the user sees | Divider |
|---|---|---|---|
| A. Fixed halves | `(h − 1) / 2` (349) | both panes whole: the full commit table and the full changes tree with details | not draggable (it goes against "the same draggable divider") |
| B. Draggable, taller pane wins | `max(h1, h2)` | the taller pane whole; the shorter pane shows only its top part. Example: top 500, bottom 199: the backend lays the right pane out 500 high, so its commit details (the lower part of it) are not seen | draggable |
| C. Git log drawn by Ideate | none | the commit table, changes tree and details drawn by Ideate from the VCS log's data, as the Commit window's changes list (`PanelChangesView`) is | draggable, as Build |

**Recommendation: A now, C later if the user wants the divider.** A is a small step on top of what exists:
`BuildCellView` twice, plus the scan and the drag. B hides content without telling the user. C is the size of the
Commit window work (rows 62 and 63) and needs its own probe of the VCS log's RPCs.

This is parked in pending row 64 as the question for the user.

### 4.4 The toolbar split for Git

`MainFrame` already puts the log's toolbar above the commit table (`toolbarsAndTable`, line 163-168), and the
changes browser has its own toolbar above the changes tree. Cutting by panes therefore gives each pane its own
toolbar row with no more work. The window's tabs (Log, Console) stay in Ideate's header as now.

### 4.5 Code, by name (for option A)

- `ui/lux/StackedSplit.kt` (new):
  - `internal fun verticalDividers(frame: LuxFrame, color: Int): List<Int>` (4.1);
  - `internal data class StackedPanes(val split: Int, val paneWidth: Int, val height: Int)`, where `split` is the
    backend divider's x and the two cells are `BuildCell("Top", 0, 0, paneWidth, height)` and
    `BuildCell("Bottom", split + 1, 0, paneWidth, height)`.
- `ui/lux/LuxDialogView.kt` `LuxPaneView`:
  - a new flag `stackedBitmap = portrait && panel.locals.isEmpty() && toolWindowId == "Version Control"`
    (passed in from `ClientScreen` as `stackSplit: Boolean`, so the Project view's Lux pane is never cut);
  - `panelWidth()` returns `2 * area.width + 1` when stacked;
  - draws a `Column` of the top cell, a 1 dp `Borders.color` line (as `SplitPane`'s gap), and the bottom cell,
    each with `BuildCellView` and the existing `anchor` so popups open under the cut-out.
- The drag on the backend divider and the drag back: `LxMouseEvent` press, drag and release, built as
  `luxPointer` builds them; sent once when the found x is not `w`.
- Taps: `BuildCellView` already adds the cell's offset (`origin = IntOffset(cell.x, cell.y)`).

### 4.6 Tests and live checks

- `StackedSplitTest` (jvmTest): a bitmap with two 1 px `Borders.color` columns of full height and one of half
  height; `verticalDividers` returns the two full-height columns; the rightmost one is the split.
- Live, on a scratch backend with a git project (never the user's settings; `-PjetbrainsConfig`,
  `-PideateData` scratch): Version Control, Log tab, phone upright on the Pixel 3a emulator. The top shows the
  branches, toolbar and commits; the bottom shows the changes tree and details. A tap on a commit selects it and
  the bottom pane follows. Turning the phone sideways restores the side-by-side panel, and the backend divider
  is back at its old x (read from the bitmap). Before/After shots for the page.

## 5. The standard for windows built later (Services, Debug)

Every brief for a tool window with a side-by-side split includes:

1. On a phone held upright, the two panes are stacked with a draggable 1 px divider (`SplitPane(stacked = true,
   gap = 1.dp, gapColor = Borders.color)`), when Ideate draws the panes itself. When they are a backend bitmap,
   use section 4.
2. Each pane gets its own toolbar row above it, cut out as `BuildToolbarRow` does.
3. Which pane goes on top. Best guess, to confirm with the user when each is built: **Services**: the content
   (console) on top and the service tree below, as Build (console on top); **Debug**: frames on top, variables
   below (left on top, as Git). The rule behind both: the pane the user reads most goes on top.

## 6. Steps

| Step | What | Who |
|---|---|---|
| 1 | The user picks A, B or C (4.3) | user, through fable |
| 2 | A: `StackedSplit.kt`, the `LuxPaneView` branch, test, live check, Before/After | ui (owner of row 64) |
| 3 | The phase 5 and 6 briefs carry section 5 | whoever writes them |

## Addendum (2026-12-29, 03:36 IST): how narrow the backend's left pane gets

Tried in the desktop client with the Git log in a wide window, by dragging the backend's divider to the left:

| Branches list | Left pane stops at |
|---|---|
| open (72 dp wide) | about 459 dp |
| folded to the "Branches" strip | reached 412 dp; narrower was not tried |

So `x = w` from section 4 works at 412 dp only with the branches list folded. With it open, options A and B need
another answer. 393 dp was not tried, nor was a divider position sent by the client instead of a drag.
