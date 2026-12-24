# The windows open where they were left (issue 631)

2026-12-23. Both parts are built: the Mac, and Android's desktop windows (last section).

## What IntelliJ does (sources 263.7307.200, `platform-impl`)

| Topic | Rule | Where |
|---|---|---|
| Which values | the project's own from the recent projects; without them an empty `FrameInfo`, so the default. `defaultFrameInfoHelper` is read only by the LightEdit window | `IdeProjectFrameAllocator.resolveFrameSettings` |
| Default place | at most 1400 × 1000, at most the free width − 20 and the free height − 40, in the middle of the main screen. On a screen of 1728 × 1117: 1400 × 1000 at (164, 75), measured in JetBrains Client | `setDefaultSize` |
| Fitting | at least 350 × 150; the screen is the one with the window's middle; up to 10 beyond its free area. No such screen: the default | `FrameBoundsConverter.convertFromDeviceSpaceAndFitToScreen` |
| Maximized on macOS | only the location, with the default size, then `extendedState`: a frame that is too large may be un-maximized by the call | `createIdeFrame` |
| Full screen | after the frame is visible | `updateFullScreenState` |
| What is kept | position and size of the normal window; maximized and full screen as flags beside them. Moved to another screen while maximized: the normal bounds move and scale along | `FrameStateListener`, `updateFrameInfo`, `ScreenUtil.moveAndScale` |
| Another project in the same frame | the frame stays, and the project gets its bounds | `IdeProjectFrameAllocator` |
| Tool windows | their sizes wait until a frame about to be maximized is | `ToolWindowPane.setWeight`, `isAboutToBeMaximized` |
| Welcome window | 800 × 650, centred, a third of the free height from the top. The saved point only picks the screen | `FlatWelcomeFrame` |

## What Ideate does

`WindowBoundsStore` keeps the places in `window-bounds.json` in Ideate's data folder, `~/.ideate`. JetBrains' files are
not touched. Example:

```json
{
  "connections": {"x": 90, "y": 140, "width": 900, "height": 600, "maximized": false, "fullScreen": false},
  "projects": {"23888a6f-…:3Nr4…": {"x": 60, "y": 120, "width": 1300, "height": 850, "maximized": false, "fullScreen": false}},
  "opened": {"link:127.0.0.1:5990": "23888a6f-…:3Nr4…", "link:127.0.0.1:5990:/work/gamma": "23888a6f-…:3Nr4…"}
}
```

- The key is the backend's project id, `<uuid of the backend's installation>:<workspace id>`. So `/work/gamma` on two
  hosts has two places. The newest 100 projects are kept. No link and no token is in the file.
- `PlacedWindow` has the table's rules for one window; `KeepsItsPlace` saves 500 ms after the last move or resize, and
  when the window closes or the app quits. A start that moves nothing writes no place.
- The connections window opens exactly where it was left: D54 in `docs/deviations.md`.
- **A project without a place of its own opens at IntelliJ's default**, before it was always 1200 × 800. Every project
  is in that state the first time after this change, so its window is larger once.

### The project isn't known yet when the window opens

IntelliJ makes the frame for a project. Ideate's window opens when the backend accepts the link, a moment before the
backend names the project. So `EditorWindowPlace` opens the window for the project that the same address (host, port,
and the folder if known) showed last, and puts it right when the name comes:

| | The window |
|---|---|
| the project expected | stays |
| another one, within 2 s | goes to that project's place, once |
| another one, later than 2 s | stays; the place becomes that project's when the user moves the window |
| the user moved or resized it first | stays, and the place is that project's now |
| a reconnect, or another project in the same window | stays |

With only the address known and a maximized or full-screen place expected, the window opens at its normal bounds and is
maximized once the project is sure. The tool windows are laid out after that (`awaitWindowPlace` of `ClientScreen`),
at most 2 s after the opening, so their sizes come from the saved shares at the final size and the shares stay as they
were saved (issue 630).

The late move sets the AWT window's bounds directly. Through Compose's `WindowState` it went wrong twice, live: an
event of the opening set the state back to the first size (900 × 600 instead of 1100 × 750), and a size set after the
window was maximized took that back.

Closing reads the window's own bounds once more: a move in the same moment has not reached Compose's state yet, and
was lost before.

Checked live on a Mac with one screen, everything in the background: default place, a resize saved and kept over a
restart, maximized, a wrong guess to a normal and to a maximized place, a place on a screen that is gone, the
connections window, a resize right before "Close and Stop", and a reconnect (backend paused for 45 s); the tool
windows' saved shares were unchanged after each start. Tests only: full screen (it takes over the screen), two
screens, another project in the same window, the late and the moved-first cases, Cmd+Q, and the x right after a move.

## Android's desktop windows

Measured on Android 16 (API 36, `Tablet_API_36`, 2560 × 1600) with a small app that starts its windows as Ideate does:

| Question | Answer |
|---|---|
| Does the system follow `ActivityOptions.setLaunchBounds`? | The size yes (a very small one was made larger: 400 × 300 → 440 × 440). The position in 3 of 18 starts; otherwise the system put the window in a corner or in the middle, it seems by where the other window was |
| `WindowMetrics` | In screen coordinates. In `onCreate` still the bounds asked for, a moment later the system's |
| What does the system restore? | Nothing seen: a window moved and closed opened at the default place again |
| Moving an open window | `AppTask.moveTaskTo`, from API 37 and with `REPOSITION_SELF_WINDOWS`; not used |
| Window, split screen, full screen | `isInMultiWindowMode` is true for the first two; the caption bar's inset is 80 px in a window and 0 in the others. It comes a moment after the window |
| Maximized | the display without the status bar and the taskbar, (0, 48) to (2560, 1488), still with a caption bar |
| A move without a resize | no configuration change, but new insets and a layout |

What Ideate does (`AndroidWindowPlace`, `DesktopWindow.kt`, `EditorActivity`):

- The editor window starts with the place of the project that the address showed last. So its size comes back; the
  position is asked for, and the system decides: D56 in `docs/deviations.md`.
- The place it has once it has settled (500 ms without a layout) is the system's, not the user's. Only a change after
  that is saved, and then what is on screen, 500 ms after the change and in `onStop`.
- Another project than expected: the window stays. Its place is saved when the user changes it.
- Maximized: the place before is kept; it isn't opened maximized again.
- Full screen or split screen: nothing is saved and nothing asked for.
- The bounds are pixels, so each display has its own: the key is the project id and e.g. `@2560x1600@320` (size and
  density). A turned tablet and an external screen count as other displays. They are in the app's preferences, under
  `window-bounds.json`.
- The connections window is left to the system.

Checked live there: the size came back for two projects on one address and from the history; the system's place did not
replace the user's; maximize and restore; a move right before the x; the editor moved into a split screen and one
started from a split screen saved nothing; full screen looks as before. Not checked: DeX, an external screen, a turned
tablet, other makers' desktops.

## Addendum (2026-12-24, 12:37 IST): a Samsung tablet with Android 14, and moving a window from API 37

**`AppTask.moveTaskTo` is not for Ideate.** It needs `REPOSITION_SELF_WINDOWS`. Its protection level is `signature|role` (Android's reference, and the platform 37.1 manifest), and it is "only extended to the default browser and OEM specific signature apps". An ordinary app can't get it, so D56 stays as it is for API 37 too.

**SM-P619, Android 14, One UI 6.1**, app windows without DeX, 2000 × 1200:

| Question | Answer |
|---|---|
| Is a place saved? | Not before `#654`: Samsung draws the window's bar outside the app's frame, so there was no caption bar inset and the window counted as a split screen |
| What does the system restore? | Position and size, also after the app was stopped, but one place for each activity: alpha opened at gamma's (300, 220), 1200 × 780 |
| The bar | dark grey with white buttons, above the app's content; Ideate can't change it before API 35 |
| Split screen | (0, 36) to (994, 1128): the narrow layout. Samsung also splits a half again, e.g. (1006, 588) to (2000, 1128) |
| 1800, 1500, 1200, 700 and 1800 px wide | the Project window keeps its pixels and is back after the narrow layout; the editor stays at the same lines |

**Fixed with `#654`:**

- A window is a desktop window with a caption bar, or when the configuration's text says `mWindowingMode=freeform`. The mode has no public getter. Its text reads `fullscreen` for full screen, also turned, and `multi-window` for a split.
- A project without a place asks for IntelliJ's default (`setDefaultSize`): at most 1400 × 1000 dp, at most the free width − 20 and the free height − 40, in the middle. Without that Samsung opened it at the last project's place. On this tablet: (15, 66) to (1985, 1098).
- Checked there with two projects on two addresses: gamma left at (300, 220) with 1200 × 780 and alpha at (240, 200) with 1400 × 840 both opened exactly there after the app was stopped. Samsung follows the position too, not only the size. Full screen saved nothing.
