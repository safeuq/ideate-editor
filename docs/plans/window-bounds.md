# The windows open where they were left (issue 631)

2026-12-23. The Mac part is built; Android's desktop windows follow (last section).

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

Checked live on a Mac with one screen, everything in the background: default place, a resize saved and kept over a
restart, maximized, a wrong guess to a normal and to a maximized place, a place on a screen that is gone, the
connections window; the tool windows' saved shares were unchanged after each start. Tests only: full screen (it takes
over the screen), two screens, another project in the same window, the late and the moved-first cases, and quitting.

## Android's desktop windows

Open: whether the system follows `ActivityOptions.setLaunchBounds`, whether `WindowMetrics` gives screen coordinates,
and what it restores by itself. To be found out on the tablet emulator first.
