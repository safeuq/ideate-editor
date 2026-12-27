# Mobile layout: phone, tablet, portrait, landscape

How the main window (`compose/src/commonMain/kotlin/io/github/safeuq/ideate/client/ui/ClientScreen.kt`, `ToolWindows.kt`) arranges
the editor, the tool windows and the bars on each screen shape. From the user's brainstorm of 2026-11-16
(`optimize-for-portrait.md` next to the repo) and the answers to its questions; the pane layout below was redone on
2026-11-18 from the user's spec, reviewed as a preview first (https://claude.ai/artifact/ChLM2aSm57qt7EESoPh3zR,
"Agreed details" at its end).

## Which layout

The layout is picked from the window's size in dp, measured with `BoxWithConstraints`, so a desktop window or a
split-screen app gets the layout that fits it:

| Window | Layout (`ScreenLayout`) | Example |
|---|---|---|
| taller than wide | portrait (phone and tablet upright) | Pixel 3a 393 × 807, the user's phone 411 × 891, a tablet 800 × 1280 |
| wider than tall, at least 600 dp tall | wide (desktop, tablet sideways) | desktop window 1200 × 800, emulator at `wm density 240` sideways 1480 × 720 |
| wider than tall, under 600 dp tall | compact (phone sideways) | phone sideways 891 × 411 |

600 dp is Android's own tablet line (`sw600dp`, `Configuration.smallestScreenWidthDp`). There is no reliable device
identifier for "tablet"; Android itself uses this size. A desktop window shorter than 600 dp gets the phone's
sideways rules.

The activity no longer pins `sensorLandscape`: it follows the sensor, and `configChanges` keeps the session alive
across a rotation.

## All layouts

- **Main toolbar on top** (32 high in compact mode, 40 in normal; sizes for both densities:
  [`intellij-look.md`](intellij-look.md) section 11), a reduced copy of IntelliJ's: the project widget (blue square with the
  project's initials, `smoke` → `SM`, and its name), then on the right the run widget ("Current File"), Build, Run,
  Debug and More. Only the project name is live; the others show "… isn't supported in this client yet" in the
  status line for 3 s.
- **Tool windows that work**: Project, and Structure ([`structure-protocol.md`](structure-protocol.md)): the tree
  of the selected file, all expanded; a tap selects and moves the caret (IntelliJ's "Navigate with Single Click"),
  a double tap also slides back to the editor on a phone held upright.
- **Six places.** Every tool window has a side (left, right, bottom) and IntelliJ's split flag (`BeToolWindow.sideTool`,
  `WindowInfo.isSplit`), which puts it in the second half of its side. Left and right split top/bottom, the bottom
  splits left/right (`ToolWindowAnchor.isSplitVertically`). `Place` in `ToolWindows.kt`:

  | Place | Windows by default | Upright | Desktop, tablet sideways | Phone sideways |
  |---|---|---|---|---|
  | left top | Project, Commit, Pull Requests | left page, upper half | left pane, upper half | left of the editor |
  | left bottom | Structure | left page, lower half | left pane, lower half | left of the editor |
  | bottom left | Version Control, Problems, Terminal, Services | middle page, in the editor's place, upper half | under the editor, left half | right of the editor |
  | bottom right | none (a bottom window marked split) | middle page, lower half | under the editor, right half | right of the editor |
  | right top | Notifications, AI Chat, Database, Gradle, Maven | right page, upper half | right pane, upper half | right of the editor |
  | right bottom | none (a right window marked split) | right page, lower half | right pane, lower half | right of the editor |

  One window per place is open at a time; opening another of the same place replaces it. A window alone in its
  side (or in the bottom area) takes all of it; two share it (`SplitPane`). Before 2026-11-18 Structure sat on the
  right so one window could be open on each side.
- **Tool window bars**: the places' buttons in groups, a 1 dp line between groups, ⋯ (windows without a button) at
  the end of the left top group. Empty groups and their lines are left out. Every bar scrolls when its buttons don't
  fit. Icons are IntelliJ's `expui/toolwindows/<name>.svg` at the same size as the main toolbar's, as in IntelliJ:
  16 in compact mode (buttons 32 in a 40-thick bar), 20 in normal (buttons 40, bar 48). Every window
  opens. Only Project and Structure have content; the rest show their header and "Tool window not implemented"
  (2026-11-18, before that a tap only showed "… isn't supported in this client yet").
  - Hover and press fill the same rounded shape as the selected highlight, as IntelliJ's
    `SquareStripeButtonLook` does: hover `#FFFFFF17`, pressed `#FFFFFF29` (the selected colour). Before, Compose's
    default press mark covered the whole square button.
  - A button's icon can come wrapped: with a badge (`BadgeIconModel`), an overlay (`IconWithOverlayModel`), an
    indicator, a tint, an offset, a crop or a rotation. Ideate shows the icon inside and leaves the extra out;
    before, such an icon was blank.
  - The backend can also set a window's icon to null after naming it. With xtool on the phone backend
    (2026-11-18 15:19 IST) Structure, Problems View, Bookmarks, Database Changes and Pull Requests each got
    `ImageIconModel(path = "expui/toolwindows/structure.svg", …)` and 0.2 s later `null`; their bar buttons
    were blank. Ideate keeps the last icon named (`BackendToolWindows`). JetBrains Client does the same:
    `FrontendToolWindowHost` calls `ToolWindow.setIcon` only for a non-null icon.
    - Why the backend sends null (`com.jetbrains.rdserver.toolWindow.BackendToolWindowHost`,
      `intellij.platform.backend.split.jar`, decompiled): these five are the tool windows the backend makes per
      client (`registerLazyClientToolWindow`). The model gets the icon from the plugin's `<toolWindow icon=…>`
      (`findIconFromBean`), but the window object, a `BackendToolWindow`, starts with `_icon = null`. Any tool
      window state change then runs `stateChanged` → `updateToolWindowProperties` for every window, which
      writes `BackendToolWindow.getIconModel()`, null until something calls `setIcon`, over the model's icon.
    - The Mac backend with the smoke project had no state change after the windows were registered, so its
      icons stayed. Which state change the phone backend makes 0.2 s after registering isn't known.
- **Header line:** when a tool window covers the editor (phone held upright), a 1 dp line in
  `ToolWindow.Header.borderColor` (`#26282C`) runs under its header.
- **Tapping an open window's button closes it**, as on IntelliJ's stripes.
- **Every split can be resized**: the border between two panes (the halves of a side, a side pane against the
  editor, the editor against the bottom area, bottom left against bottom right) drags. A finger shows a pill on the
  border while it moves; a mouse gets the resize pointer and no pill. Each pane keeps at least 60 dp. The sizes are
  IntelliJ's weights (`WindowInfoImpl`: a side or the bottom area 0.33 of the room, a split 0.5) and are kept per
  project (`PaneWeights`, `SplitPane`; [`intellij-look.md`](intellij-look.md) section 17).

The connect screen follows the same rule: upright, its connection kinds (This phone or This computer, Link) are tabs in a bar at
the bottom instead of Gateway's sidebar ([`intellij-look.md`](intellij-look.md) §10).

## Portrait (phone and tablet upright)

- One bar at the bottom, grouped left top | left bottom | bottom left | bottom right | right top | right bottom.
- Three pages side by side, each one screen wide: the left page (left top over left bottom), the middle page (the
  editor, or the bottom windows in its place: bottom left over bottom right) and the right page (right top over right
  bottom). Only one shows at a time.
- A button opens its window and shows its page. Tapping it again closes it; closing the last window of a side page
  goes back to the middle. A button of a window open on another page shows that page.
- **Back to the editor**: the main toolbar ends with a divider and a chevron while a side page or the bottom windows
  show (IntelliJ's `expui/general/chevronRight.svg` on the left page, `chevronLeft.svg` on the right page and on the
  bottom windows). It, and Back, go from a side page to the middle, and from the bottom windows to the editor
  (closing them). The run controls make room for it ("Current File" shortens first); the project widget keeps its
  width up to 200 dp. The tool window headers no longer have a back chevron.
- **Swipes** (the user's answer to question 1):

  | From | Finger moves right | Finger moves left |
  |---|---|---|
  | middle page | left page slides in | right page slides in |
  | left page | nothing | back to the middle |
  | right page | back to the middle | nothing |

  The content follows the finger, like a pager: the left page is to the left of the middle, so dragging right
  pulls it in. A swipe to a side page with nothing open opens the windows last open there (Project at first); a side
  that never had a window doesn't slide in.
- A drag counts as a swipe once it has moved the touch slop and is at least twice as far sideways as up or down.
  Past a third of the width, or a flick faster than 1000 px/s, it moves one page; otherwise it springs back.
- **On the editor, a sideways drag scrolls the editor first** (since 2026-11-17, user report "sideways scrolling
  always switches to tool windows"). The editor scrolls sideways like IntelliJ's: the gutter stays, the text area
  moves, up to the longest line plus two columns. The pager takes a sideways drag only when the editor is already
  at that edge: at the left edge a drag to the right opens the left tool window, at the right edge a drag to the
  left opens the right one. The pager decides once, when the drag passes the touch slop, and keeps that decision
  for the whole gesture. So one swipe either scrolls or switches: a scroll that reaches the edge stops there, and
  the next swipe switches (`SidewaysScroll.canScroll`, `SwipePager`).
  Checked on the emulator (Pixel 3a, `Big.java` with a 360-character line), 2026-11-17 12:06 IST: a drag left
  scrolled the text with the gutter fixed. A long drag right that crossed back to the left edge mid-gesture stayed
  on the editor; the next drag right opened Project. Flinging to the right edge, then one more drag left, opened
  Structure.
- **Tool windows scroll sideways the same way** (since 2026-11-17, user report "A lengthy file name in the project
  window cannot be revealed by scrolling"). The Project and Structure trees scroll sideways when a row is wider than
  the panel: the row's content moves. The selection band stays 12 dp from the right side; its left side follows the
  content (12 dp minus the scroll, going negative), so after a scroll it still covers the shifted icon and name (user
  report with a screenshot, 2026-11-17: the band had stayed 12 dp in and left the icon outside it). The row's edge
  clips it, so the side touching the edge is square, not rounded, as the viewport clips IntelliJ's tree (user
  report, 2026-11-17: the band stopped at 0 with its rounded corners at the edge). Example: scroll 40 dp draws the
  band from -28 dp. The scroll range is
  the widest row seen so far plus the 12 dp side inset. Each tool window keeps its own `SidewaysScroll`, and the
  pager asks the one on the current page with the same rule as the editor:
  | Page | Finger moves left | Finger moves right |
  |---|---|---|
  | left page (Project, Structure) | tree scrolls on; at its right edge, back to the middle | tree scrolls back; at its left edge, nothing |
  | right page | tree scrolls on; at its right edge, nothing | tree scrolls back; at its left edge, back to the middle |

  With two windows on a page, the swipe is the trees' when either can still scroll that way. The sideways layouts
  have no pager; the trees scroll sideways there too (touch drag, trackpad or
  Shift+wheel). Checked on the emulator (Pixel 3a) and the desktop, 2026-11-17 against the Mac backend:
  `AVeryLongClassNameThatDoesNotFitInTheProjectToolWindowAtAllEvenOnTablets` in `src/demo`; a drag left on Project
  scrolled to the name's end and stayed on Project, the next drag left went back to the editor.
- **Flush when alone** (since 2026-11-18, user request): a page at rest with one island (the editor alone, one tool
  window, one bottom window) draws it square and flush with the screen's sides; with no side bars upright, the gap
  and corners only waste room. The 6 dp gap and the rounded corners come back, animated, as soon as the pages move
  (a swipe passes the touch slop, or a bar button slides to another page) and while the page shows two islands
  (a split). When a swipe or slide settles on a page with one island, it goes flush again. The pages' position is
  kept in pages, not px, so the gap growing or shrinking doesn't move them (`SwipePager`, `LocalIslandRadius`).
  Wide and compact keep IntelliJ's gaps and corners. Checked on the emulator, 2026-11-18 ~00:51 IST: editor and
  Project flush; mid-swipe both islands rounded with the gap; released on the editor, flush again; Project over
  Structure rounded with gaps.
- One page is the screen width plus the island gap (0 when flush), so two islands keep their gap and rounded corners
  while sliding (before 2026-11-17, they touched mid-swipe).
- Opening a file from the Project tool window (double tap) slides back to the editor, closing the bottom windows if
  they were in its place.
- The swipe takes the touch events in Compose's `Initial` pass, before the editor sees them.
- **Dragging selects text only with a mouse.** On touch a drag scrolls. Before 2026-11-17 the editor also had a
  touch drag-to-select handler whose start moved the caret; it competed with scrolling for the same drag and,
  depending on timing, moved the caret to where a scroll began (user report "scroll sometimes registers as a
  click"). A tap that only stops a fling doesn't move the caret either. Checked: caret placed on line 6, seven
  vertical flings, caret still on line 6.
- The editor now moves the caret and takes focus on **tap**, not on press. On press, every swipe that started on
  the editor focused it and opened the keyboard. When a tool window covers the editor, focus is cleared, so the
  keyboard closes.

## Wide (desktop, tablet sideways)

- A bar on each side, as in IntelliJ's new UI: the left bar has left top and left bottom, with the bottom-left
  windows at its foot; the right bar has right top and right bottom, with the bottom-right windows at its foot.
- One side pane at a time, split when both of its halves are open. Opening a window on the other side closes this
  side's pane.
- The bottom area sits under the editor, as wide as the editor: bottom left and bottom right side by side. It is
  open or closed on its own, whatever the side panes do. Any mix works, from the editor alone to a split side pane
  plus both bottom halves.
- Project is open at start.

## Compact (phone sideways)

- One bar on the left with every group, separated by lines (scrolls up and down).
- The editor keeps its full height with at most one tool window beside it, never split: left windows on its left,
  right and bottom windows on its right (a bottom window under the editor would leave each about 180 dp of a 411 dp
  screen). Opening any window replaces the open one.

After a rotation the open windows are cut to what the new layout shows (`ToolWindowState.fit`): wide keeps the left
side over the right, compact keeps the first window by place.

## Checked

On the Mac's Android emulator (Pixel 3a, API 34) against the isolated Mac backend, 2026-11-18 ~00:30–00:40 IST, and
on the desktop:
- Upright: the bar's groups Project ⋯ | Structure | Version Control, Problems | Database. Project then Structure
  split the left page; › went back to the editor; a swipe right brought the split page back; closing Structure and
  then Project went back to the editor. Dragging the border between Project and Structure moved it and showed the
  pill; it went on release.
- Sideways (891 × 411): one left bar; Project left of the editor; Structure replaced it.
- `wm density 240` sideways (1480 × 720, wide): bars on both sides, Version Control and Problems at the left bar's
  foot, Database on the right; Project over Structure in the left pane.
- Desktop (1200 × 800, wide): the same bars and the left pane.
- With a throwaway build that let every window open: upright, Version Control took the editor's place with ‹ in the
  toolbar, and Back closed it; wide, Version Control under the editor, then Database closed the left pane and kept
  the bottom area.

Earlier layout:

On the Mac's Android emulator (Pixel 3a, API 34) against the isolated Mac backend, 2026-11-16 ~14:20 IST: landscape
with Project open; phone portrait editor, swipe right → Project, swipe left twice → editor → Structure; tablet
portrait (`adb shell wm density 240`) with Project and Structure side by side under the editor; Structure showed
`Main.java › Main › main(String[]): void`, a tap on `main` moved the caret to line 4, and typing `int count` added
`count: int`. Not yet on the user's phone.

## Touch in the trees (2026-11-19)

- **Rows select when the finger lifts.** They used to select on touch-down, so every scroll that started on a row selected it; in Structure that also moved the caret.
  - Now a row selects only when the finger lifts and the list didn't scroll.
  - A tap that just stops a fling selects nothing.
  - The chevron works the same way (`TreeRow` in `ProjectTreeView.kt`).
- **A sideways swipe asks only the window under the finger.** On a split side page (Project above Structure), the page used to stay put if *either* window could still scroll sideways. Now only the window under the finger counts (`SidewaysScroll.bounds`, `scrolls` in `ClientScreen.kt`).
- **A double tap on a Structure row goes to it**, even on a row with children such as a class. Before, it folded the row, as a Project folder does. On a phone held upright it then slides back to the editor (`opensParents` in `ProjectTreeView.kt`).

## Testing notes

- The emulator rotates only when the app allows it. `adb shell wm user-rotation lock 0` holds portrait;
  `adb emu rotate` turns the emulator. While the activity pinned `sensorLandscape`, the window stayed landscape
  whatever the emulator's setting (`dumpsys window` showed `mCurrentAppOrientation=SCREEN_ORIENTATION_SENSOR_LANDSCAPE`).
- `adb shell wm density 240` on the 1080-px-wide emulator gives a 720-dp-wide window; sideways it is 720 dp tall,
  enough for the wide layout. `adb shell wm density reset` undoes it.
- `adb shell settings put system user_rotation 1` (with `accelerometer_rotation` 0) turns the emulator sideways.
- `adb shell input motionevent DOWN|MOVE|UP x y` holds a drag open for a screenshot (the split's pill).
- `adb shell input swipe 200 1200 900 1200 200` is a 700-px swipe right in 200 ms.

## Addendum (2026-11-23): both side panes and a full-width bottom area in the wide layout

User request: in `ScreenLayout.WIDE` (desktop, tablet held sideways) match IntelliJ's default layout.

- **Both side panes can be open together.** Opening a left window no longer closes the right ones, or the other way round; `ToolWindowState.open` and `fit` keep every window in WIDE. PORTRAIT and COMPACT are unchanged.
- **The bottom area spans the full width** between the two bars, under the left pane, the editor and the right pane. Before, it sat under the editor only. `PaneWeights.bottom` is now a share of the whole pane area's height.

```
[left bar] [ left pane | editor | right pane ]  [right bar]
           [ bottom area: bottom left | bottom right ]
```

- With both sides open the splits nest as left | (editor | right). `weights.left` and `weights.right` are both shares of the whole width, so dragging one border leaves the other pane's width as it is (the inner editor share is `(1 - left - right) / (1 - left)`). Each split is the existing `SplitPane`, so its gap, border and least size are unchanged.

## Addendum (2026-11-24): a touch drag scrolls both ways at once

User request: the console only scrolled straight up-and-down or straight sideways; a diagonal drag should move both ways together.

**Cause.** The editor and console (`EditorView`) and the trees (`ProjectTreeView`, used by Project and Structure) each had two one-axis scrollers: the `LazyColumn`'s own vertical one and our `.scrollable(scroll.scrollable, Orientation.Horizontal)`. Each waits until the finger has moved past the touch slop along its own axis, then takes the whole gesture, so a drag could only ever go one way.

**Change.** `Modifier.touchPan(lines, sideways)` (SidewaysScroll.kt) handles touch drags itself in the initial pass and feeds both scrollers. `pannedAxes` decides the axes once, when the drag passes the slop:

| Travelled at the slop (x, y px) | Moves |
|---|---|
| (30, 4), (-30, 15) | sideways only |
| (4, -30), (0, 9) | up and down only |
| (20, 15), (-12, -20) | both |

- **Axis rule:** one axis must have moved at least `ONE_AXIS_RATIO` = 2 times the other (about 27° either side). The page swiper uses the same constant for "mostly sideways".
- **Scrolling and fling:** each axis scrolls inside its own `scroll(MutatePriority.UserInput)`, so a new drag stops a fling and `isScrollInProgress` is true while dragging (tap-to-stop and the console's follow-the-end still read it). The fling uses `ScrollableDefaults.flingBehavior()` on each moving axis.
- **Mouse and trackpad:** the existing scrollers still handle these.
- **Page swiper:** a drag the pager consumed first (sideways at an edge) is left alone.

Checked on the emulator (Pixel 3a, Wide.java at 123 lines × about 330 columns):
- A 45° drag moved 7 lines and about 360 px together.
- A drag of (40, -500) moved only lines.
- A drag of (500, 40) moved only sideways.
- A right swipe with the text at its left edge still opened the Project page.
- A tap still selected a tree row.

**Pitfall:** read `positionChange()` before `consume()`, because a consumed change reports zero. The first build had them the other way round and moved only by the fling.

## Addendum (2026-11-24, 12:45 IST): `SwipePager` is now `SlidePager`

`SwipePager` (private, in `ui/ClientScreen.kt`) no longer exists. The island pages of a phone held
upright are slid by the generic `SlidePager` in `ui/SlidePager.kt`, which also slides the open
projects on a phone. The behaviour described above is unchanged; its parameters and how each of
the two uses fills them are in `docs/plans/project-tabs.md`, the addendum of 2026-11-24, 12:40 IST.

## Addendum (2026-11-24, 13:10 IST): an island page keeps its width while it is swiped

User request, after the same fix for the project screens (`docs/plans/project-tabs.md`,
addendum of 12:47 IST) and an interactive preview: the island pages on a phone held upright
no longer get narrower during a swipe.

`SlidePager` no longer pads its pages, and its short-lived `inset` parameter is gone: the gap
always stands outside a page. On a 420 dp screen with the 6 dp gap:

| | Page width while sliding | Distance between pages |
|---|---|---|
| Before | 408 dp (the gap was taken out of the page on both sides) | 414 dp |
| Now | 420 dp | 426 dp |

A page with two stacked islands (for example Project above Structure) still has the gap on its
left and right, at rest and while sliding. That padding moved from the pager into the page:
`ClientScreen`'s local `twoIslands(target: Page)` decides it per page, so it is constant and
resizes nothing. Between such a page and its neighbour the space while sliding is 12 dp (the
page's own 6 dp plus the pager's 6 dp).

Checked live at 420 × 800 dp with alpha: mid-swipe from the editor to Project, the Project
header's hide button stands 19 dp from the page's right edge, the same as at rest; with
Structure opened under Project, both islands are inset by the gap and rounded at rest. Not
checked: a held drag (the window tool's `drag` lifts at once) and a phone.

## Addendum (2026-11-25): This device

The first connection kind is now labelled "This device" on both platforms, in place of "This phone"
(Android) and "This computer" (desktop). Its icon still follows the platform: the phone outline
(`ideate/phone.svg`) on Android, `expui/nodes/desktop.svg` on the desktop. New Termux history
entries are named like `This device · smoke`; entries saved earlier keep their old names, such as
`This phone · smoke`.

## Addendum (2026-12-16, 10:14 IST): tapping an open window's button closes it again (issue 447)

On the S24+ held upright, a tap on the bar button of an open window (Project, Structure, Git) left it open; the header's Hide button closed it. `barClick` decides from `barAction(open, window in shown)`, and `shown` (the windows on screen) is a plain value of the composition. The bar kept the `barClick` from before the tap that opened the window, so the second tap saw:

| Tap | `page` (a state) | `shown` it read | Action |
| --- | --- | --- | --- |
| 1st, editor showing | MIDDLE | `[]` | SHOW (opens Project) |
| 2nd, before the fix | LEFT | `[]` (stale) | SHOW again: nothing changes |
| 2nd, after the fix | LEFT | `[Project]` | CLOSE: back to the editor page |

`barClick` now reads `shown` through `rememberUpdatedState`. Header Hide always worked because its lambda is made again with the window. Test: `PhoneScreenTest.tappingAnOpenWindowsButtonClosesIt`, where a finger taps Project twice.

## Addendum (2026-12-23, 15:12 IST): the screen stays when the layout changes (issue #550)

The window of a tablet that is turned, a foldable that is opened or a resized desktop window changes between
the phone layouts and the wide one. The whole screen was built again then, and an open Settings window went
away as with Cancel, so changes that weren't applied were lost.

- Both layouts go through `SlidePager` now, the wide one with `slides = false`: only the current project, nothing moves. Each page is a `movableContentOf`, so the page that is there moves over with all it remembers.
- As before, the wide layout keeps one screen for all projects and over a reconnect; on a phone each project has a page of its own.
- In Settings, a window that gets narrow shows the page that was beside the tree, with its search and selection; Back shows the tree. A wide window counts as having the page open (`SettingsPanes`).
- Seen on the desktop, 1200 × 800 → 420 × 800 → 1200 × 800: a shortcut removed on the Keymap page and not applied, the page's search and the selected row all stayed, and the log has one "Settings window opened". Not looked at on a tablet or a foldable.

## Addendum (2026-12-24, 11:11 IST): the editor stays at its place when the layout changes (issue #627)

Each layout of the screen builds its own `EditorView`, and so does an upright phone when its bottom window makes room
for the editor again. A new view ran two things again that the old one had done: it centred the caret of the last
navigation, and it followed the caret when it got the focus. In IntelliJ the place belongs to the file's `Editor`
(`ScrollingModelImpl`), which lives as long as the tab.

- `EditorPlaces` (`ui/EditorPlaces.kt`) keeps each open file's place outside of the view, in `ClientScreen`: the list's
  position, the rows it counts in, the last `caretToShow` that was scrolled to, and the caret that was followed last. A
  closed tab's place is forgotten.
- A new view keeps the top line, also when the caret was in view. In a wrapped file the rows are other ones after a turn:
  the text at the start of the top row stays in the top row.
- When only the width of the same view changes, the rule from issue 602 stays (`EditorScrollingPositionKeeper`: the
  caret's row if it is in view, else the top one).
- The caret is followed when it moves, and when the view gets shorter and covers it (the soft keyboard). Focus alone
  doesn't scroll any more, and neither does a shorter view when the caret was out of view before.
- A selected tab also goes back to its own place. Before, it was centred on the caret again after any navigation in it.

## Addendum (2026-12-25, 01:06 IST): the soft keyboard doesn't change the layout (790)

The layout was chosen from the room the app gets, which the soft keyboard makes less tall. A phone of 360 × 800 dp with a
450 dp keyboard had 360 × 350 left and got the layout of a phone held sideways; a tablet held sideways, 1200 × 750 with a
350 dp keyboard, had 1200 × 400 left and got it too. The change of layout took the focus from the editor, so nothing
could be typed (seen in tests, not on a device).

`screenLayout()` (`ToolWindows.kt`) now takes the window's own size (`LocalWindowInfo.containerSize`), which has the
keyboard and the system bars in it, as Android's `sw600dp` has. Adding the keyboard's height to the room left was tried
first and isn't enough: when the keyboard closes, the inset is 0 one frame before the room has grown, and that one frame
of the other layout loses the focus.

## Addendum (2026-12-27, 16:55 IST): the toolbar's names share the shortage (issue 916)

Replaces "the run controls make room for it" and "the project widget keeps its width up to 200 dp" above. The main
toolbar gets narrower as IntelliJ's (`CompressingLayoutStrategy`), on every device:

| Part | When room is short |
|---|---|
| connection, project, run configuration | the widest name is cut first, down to 4 letters and "…" (run configuration 5) |
| Run, Debug, ⋮, Search Everywhere, the way back to the editor, every ⌄ | keep their size |

- Still too narrow, where IntelliJ's row runs out of the window (D114): the empty place Stop has while nothing runs goes
  first, then the names get even shorter. Without room for a letter and "…" the first letters are drawn alone. Example: a
  desktop window of 360 dp, where the window buttons take 78, shows "ga" and "Cu" for `gamma` and `Current File`.
- With enough room nothing changes; a project's name is still cut where its widget would be wider than 200 dp.
- The whole name of a cut one: the mouse shows it after 1.2 s; on a phone it is in the widget's popup.

## Addendum (2026-12-27, 17:18 IST): where the connection's name shows (issue 916)

On a phone held upright and in a desktop window as narrow, the connection's name isn't shown (D42), so it takes no room
from the project's. The rows with a connection name at 360 and 393 dp in the pictures of issue 916 are test cases only.

## Addendum (2026-12-27, 17:18 IST): a file chosen by finger gets the focus (issue 939)

A file, place or element tapped in Recent Files, the Switcher, Recent Locations or File Structure gives its editor the
focus, whichever view had it before. The soft keyboard stays as it was before the popup opened
(`EditorFrame.focusChosenEditor`). Before, a finger's choice left the focus in the tool window, because the editor's
focus opens the soft keyboard; `SoftKeyboard.giveFocus` (issue 900) closes it again. Tried on the phone emulator with
Recent Files and File Structure, keyboard closed, and with Recent Files, keyboard open.

## Addendum (2026-12-27, 17:21 IST): the caret's line after the keyboard closes sideways (issue 915)

On a phone held sideways the soft keyboard slides over the whole editor, so for a moment the view is lower than one line.
The effect that keeps the caret's line on screen scrolled in that moment too, which left the line partly above the view.
From then on it counted as out of view and wasn't brought back when the keyboard closed. Now a view lower than one line
is left alone, like one without height.

## Addendum (2026-12-27, 17:24 IST): no caret in the editor behind a popup with the focus (issue 914)

A popup with the focus (Find in Files, Recent Files) is a window of its own, and the editor behind it keeps its Compose
focus. The editor draws its caret only while its own window has the focus too, as IntelliJ (`EditorImpl.isCaretShown`).
Popups that leave the editor the focus, such as code completion, leave it the caret.

## Addendum (2026-12-27, 18:45 IST): the caret under the usages, Paste in a list popup (issues 914, 946)

Under the usages popup the editor keeps the focus, so that a soft keyboard stays open, but the popup has the keys. The
editor draws no caret then either. What counts is that a popup takes the keys, not that one is open: code completion and
Parameter Info leave the caret.

Paste in a list popup with the focus is typed into its search, as `ListPopupImpl.replacePasteAction` does; `listKey` in
`BackendPopupView.kt` handles it for the backend's lists and the client's own. A line break becomes a space.

## Addendum (2026-12-27, 18:30 IST): completion closes when another window takes the focus (issue 941)

In IntelliJ the completion list is a popup of its own (`LookupImpl` forces it) that closes when another window gets
the focus: `AbstractPopup.Canceller` for a window of the IDE, `IdePopupManager` for another app. In Ideate it stayed
open behind Find in Files, on a phone with its first rows showing above it, and was there again afterwards. The editor
now closes it when its window loses the focus, not only when it loses the focus within the window. That covers every
popup and dialog that takes the focus, except Quick Documentation: in IntelliJ that opens beside the list without the
focus (`LookupPopupContext`), so the list stays under it here as well.

Seen on the tablet emulator: the list closes for Find in Files; it stays with the soft keyboard opened or closed, under
Quick Documentation, beside Parameter Info, and until a tap on a row takes the suggestion. Turning the tablet closes it,
as before this change.

Note (2026-12-27, 19:54 IST): "under it" is now true only where popups dock. Elsewhere Quick Documentation opens beside the list without
the focus, see the addenda on issue 947 in [plans/quick-documentation.md](plans/quick-documentation.md).

IntelliJ's part comes from its sources. A client in the background shows no list at all
(`LocalHintManager.showEditorHint` returns while the application isn't active), so it can't be measured there.

## Addendum (2026-12-27, 19:03 IST): popups above the soft keyboard in a desktop window (issue 943)

Android tells windows about the soft keyboard in two ways:

| Window mode | Main window is told | Popup with the focus is told |
|---|---|---|
| full screen, split screen | 736 px | 736 px |
| desktop window, bottom at 1488 px | 0 | what the keyboard covers of the popup |

So in a desktop window the main window kept its height, and the buttons of Replace in Files were under the keyboard.
While a popup has the focus and the keyboard is open, `PopupKeyboard` now tells the main window what the keyboard covers
of it. The height comes from the activity's window metrics, e.g. 624 px for a window that ends at 1488 px and a keyboard
that starts at 864 px, and 0 for a window above the keyboard. What Android tells the main window itself comes first.

Find in Files and Search Everywhere are placed by `SearchPosition`, which used the window's size alone. It now also ends
at the bottom of the area the main window draws in.

Seen on the tablet emulator with Replace in Files: desktop windows of five sizes and places, turned, light and dark, in
split screen and in full screen. The caret's line is in view after the popup closes. The search in Recent Files opens no
soft keyboard, neither by typing nor by a tap into its field.

Not checked: a phone, a popup that was dragged, an activity that Android creates again while the popup is open, and the
usages popup's own search field.
