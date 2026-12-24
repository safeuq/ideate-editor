# Zoom IDE (issue 740)

Everything in Ideate's windows gets larger or smaller together: text, icons, rows and gaps, the editor and the terminal
too. The window itself keeps its size and place.

## The actions

| Action | macOS | Windows | Linux, Android | What it does |
|---|---|---|---|---|
| `ZoomInIdeAction` | ⌃⌥= | ⇧Alt+= | ⇧Ctrl+Alt+= | the next larger step |
| `ZoomOutIdeAction` | ⌃⌥- | ⇧Alt+- | ⇧Ctrl+Alt+- | the next smaller step |
| `ResetIdeScaleAction` | ⌃⌥0 | ⇧Alt+0 | ⇧Ctrl+Alt+0 | back to 100 % |
| `SwitchIdeScaleAction` | none | none | none | opens the list of steps |

- The steps are IntelliJ's: 70, 80, 90, 100, 110, 125, 150, 175 and 200 %. Zoom In is off at 200 %, Zoom Out at 70 %,
  Reset at 100 %.
- By mouse or finger: View ▸ Appearance ▸ "Zoom IDE (Current: 125%)…", the row Zoom in the Quick Switch list (⌃`), and
  all four in Find Action. The first and the last also work at 200 % on a phone.
- The list shows a selected step after half a second, as IntelliJ's does. Escape puts the zoom from before back; Enter
  or a click keeps the step.
- The keys also work with the focus in a terminal, in a dialog, in a painted Settings page, and in the window with the
  list of connections.

## Rules

- **Kept on this device.** Desktop: `ide-scale.txt` in Ideate's folder; Android: the stored text `ide-scale`. The text is
  the number, e.g. `125`. Anything that isn't a step counts as 100. JetBrains Client's own value isn't read.
- **The backend never hears of it** (deviation D84). A panel that has the focus gets every key, so it gives the zoom keys
  to Ideate first: sent on, they would zoom the user's own IntelliJ.
- **Panels painted by the backend stay sharp.** Ideate tells the backend a screen with more pixels to the unit, as it does
  for a device's larger font. Example: a screen of 1920 × 1200 at 2.0 becomes 1536 × 960 at 2.5 at 125 %. This goes out once,
  300 ms after the last of several quick steps.
- **Sizes don't grow.** Tool windows are kept as shares of the window, so they take the same part of it at each zoom and
  after each start. The window's own size and place are in the screen's units, without the zoom.
- **The layout goes by the room that is left.** A window of 1400 × 1000 at 175 % has 800 × 571, and shows the layout of a
  phone held sideways. The open tool windows aren't closed by that; at 100 % they are all back in their places.
- **On Android the zoom comes on top** of the system's font and display size, which stay as they are.

## How it is built

`IdeScale` (`ui/theme/IdeScale.kt`) holds the percentage. `ZoomedWindow` around each window's content multiplies the
density, so nothing else has to know about the zoom. A popup or dialog on Android starts with the device's density again;
`ZoomedLayer` gives it the window's.

What is measured once and kept (`remember`) needs the `TextMeasurer` or the density among its keys. Without it an open
editor kept its text at the size from before, while rows and hints moved: at 110 % after 125 %, `{}` stood in "no usages".
`IdeScaleTest.anOpenEditorIsMeasuredAnew` compares the pixels with an editor opened at that zoom.

## Still to come (second push)

- The balloon with the percentage and "Reset to 100%" after a step.
- A size of its own for each dialog at each zoom.
- The list stays under the pointer when a step changes its size.

## Addendum 2026-12-25 02:17 IST: the second push

- **Balloon** (`ui/IdeScaleIndicator.kt`): after Zoom In, Zoom Out and Reset, "Zoom to 125%" and the link "Reset to
  100%" stand at the bottom of the project's window. At 100 % the link is left out. The balloon goes after 4 s; while the
  pointer is on it, it is looked at again every second. The next step replaces it. The list shows none, since it shows
  the steps itself.

| Balloon, measured in IntelliJ in a frame of 1400 × 1000 | at 100 % | at 110 % |
|---|---|---|
| box | 116 × 39 | 238 × 40 |
| space around the text | 14 at the sides, 11 above and below | the same |
| gap between text and link | – | 18 |
| box above the frame's bottom | 50 | 50 |
| corners | 3 | 3 |

- **Dialogs** (`WindowBoundsStore`): a dialog's place is kept for each zoom, e.g. `…:BreakpointsDialog` at 100 % and
  `…:BreakpointsDialog.ideScale=125` at 125 %. A zoom without a place of its own starts with the one from 100 %. The
  numbers are the screen's units, so a dialog doesn't grow from one start to the next.
- **The list stays under the pointer** (`ZoomedUnderPointer` in `ui/QuickSwitchScheme.kt`): after a step the row the
  pointer is on is still under it. Example: the pointer is at (100, 200) in the list and the zoom goes from 100 to
  150 %; the list moves 50 to the left and 100 up. It never leaves the window.
- **A popup that is open** while the zoom changes grows with its window. On the desktop each popup is a window of its
  own and kept the zoom it was opened with, so the Zoom list stayed at 100 %. `WindowPopupHost` gives it the new one.
- **Only a moved mouse selects a row** (`MouseMoves` in `ui/popup/BackendPopupView.kt`, as `ListPopupImpl.isMouseMoved`):
  Compose repeats the last mouse event after a layout, with its old place in the window. The larger list has another row
  at that place, so the zoom went from 150 to 125 % and back every 0.7 s while the mouse rested.
