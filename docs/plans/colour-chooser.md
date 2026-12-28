# Colour chooser (issue 1004)

Research and plan, 2026-12-28, 21:15 IST. No code yet. Names in `code` are IntelliJ's, read in the community
sources 263.7307.200, or messages of the protocol, unless "Ideate" stands before them. "Not checked" says what nobody has looked at live.

## Who opens a chooser

Everything goes through `ColorChooserService`, which has two ways:

| Way | Looks like | Used by |
|---|---|---|
| `showPopup` | a balloon with a pointer, not modal; the colour applies while it is dragged | every `ColorPanel` (the colour fields in Editor, Color Scheme, Diff & Merge, File Status Colors), "Custom" in File Colors' small dialog, the colour square in the gutter (e.g. at `new Color(255, 0, 0)`), "Custom color…" of the project's header, the image editor's background |
| `showDialog` | a modal dialog, "Choose Color", with Choose and Cancel | Mark Object's button, "Custom" in File Colors' table, `CheckBoxWithColorChooser`, the intention for a colour in HTML and XML, the GUI designer |

On the Mac there is **no native colour panel**: both are drawn by IntelliJ itself, the same on macOS, Windows
and Linux. Only the pipette differs (on macOS the dialog's can use the system's own).

`showPopup` falls back to the dialog when the registry key `ide.new.color.picker` is off (it is on), or when
the dialog that has the focus is narrower or lower than 500.

## The popup (`ColorPickerPopupProviderImpl`)

300 wide, from top to bottom. Sizes are from the sources and still have to be measured in JetBrains Client.

| Part | Size | What it does |
|---|---|---|
| `SaturationBrightnessComponent` | 300 × 150 | saturation from left to right, brightness from bottom to top; a ring of radius 4 at the colour, white on dark and black on light; press and drag |
| `ColorAdjustPanel` | 300 × 80, margin 14 left and right | pipette 45 × 45, the chosen colour in a circle 45 × 45 with a border of 6, the hue slider (22 high) and, with opacity, the opacity slider under it |
| `ColorValuePanel` | 300 × 50, margin 14 | three number fields, with opacity a fourth, and Hex; a click on the labels changes R G B to H° S% B%, and A% to A |
| `RecentColorsPalette` | up to 2 rows of 10, each 28 × 28 with a border of 6 | only when there are recent colours |

- Balloon: background #FCFCFC, dark #404040; border `JBColor.border()`; 10 below the last part.
- Fields: the text is selected when a field gets the focus. ↑ and ↓ change a number by 1, with ⇧ by 10, and the
  mouse wheel by its steps. A number out of range isn't taken. What is typed applies after 300 ms. A colour
  pasted into Hex replaces the whole text, also with "#".
- Enter closes the popup and keeps the colour as a recent one. Escape closes it too, but **doesn't bring the old
  colour back**: every change was already applied.
- Up to 20 recent colours, the newest first (`ColorPicker.saveRecentColor`, key `ColorChooser.RecentColors`).

## The dialog (`ColorPicker`, `ColorPickerDialog`)

The older look: pipette and a preview (100 × 32) at the top, R, G, B fields with a list RGB/HSB and "#" with the
hex field, a colour wheel (300 × 300) with a slider for the brightness beside it and, with opacity, one for that,
and the recent colours (313 × 65). It can't be resized. Its button is "Choose".

## What a remote client gets

The chooser is not drawn by the backend. The backend sends a request of its own, `ColorChooserModel`:

```
ColorChooserModel.colorChooserSessions: list of ColorChooserSession
  projectId     the project, or null
  param         caption = "Choose Color", preselectedColor, enableOpacity, opacityInPercent,
                pickerType = POPUP or DIALOG
  colorChanged  client → backend, for every change
  closed        client → backend, once: the chosen colour, or null for Cancel
```

The client shows its own chooser and answers with the two signals. The backend removes the session after `closed`.
The request has **no place in it**: the popup comes up at the mouse pointer.

So on a settings page drawn by the backend (Editor, Color Scheme), a click on a colour field sends `POPUP`, and each
`colorChanged` makes the backend draw the field and the preview anew. The page needs nothing else from the client.

**Ideate doesn't listen to `ColorChooserModel`.** Tried on 2026-12-28 at 21:06 IST, Ideate on a Mac with a scratch backend:

- `POPUP`: a click on the colour field in Version Control, File Status Colors does nothing. The page goes on working.
- `DIALOG`: "Choose color" on `bgcolor="#ff0000"` in an HTML file shows nothing, and **the backend's event thread waits
  for `closed` from then on** (seen in a thread dump), with one processor core fully busy.
  Closing Ideate doesn't end the wait. After connecting again the project opens, but typing and Duplicate Line do
  nothing and "Saving … settings" stays in the status bar. On a freshly started backend the same typing works and is
  saved (issue 1048).
- The square for a colour in the gutter doesn't come up at all: the backend sends it as a `ColorIconModel`, which
  Ideate doesn't draw yet (issue 1049).

## Mark Object

The client's own dialog, so no request is needed. The button (`FixedSizeButton`, as high as the preview) opens
`showDialog` with the title "Choose Label Color"; Choose changes the preview, and OK sends the colour with the mark.
Ideate can send any colour already; it always sends red (`MarkObjectDialog`).

## The smallest useful version

0. **Answer `DIALOG` at once with `closed(null)`**, as Cancel does, so that the backend never waits (issue 1048). A few
   lines and a test with the fake backend. It doesn't need the chooser and should come first.
1. **One body for both ways**, the popup's: the field for saturation and brightness, the hue slider, the
   number fields and Hex. As a popup it stands at the last press; for `DIALOG` the same body stands in a dialog
   with Choose and Cancel. With opacity, when the request asks for it, as the gutter's square does.
2. **Listen to `ColorChooserModel`** in the session: a request shows the chooser, changes go back as
   `colorChanged`, the end as `closed`. This makes the colour pages, File Colors and the gutter work together.
3. **Mark Object's button**, which opens the same dialog.
4. **Recent colours**, kept by Ideate. They can come later.

Left out, with the reason:

- **The pipette.** On Android an app can't read other apps' pixels; on macOS it needs the permission to
  record the screen. IntelliJ also shows the popup without it when it can't read the screen.
- **The colour wheel.** It only does what the field and the slider do.

By touch the field and the sliders are dragged like on the desktop. The sliders keep IntelliJ's 22. The popup is 300
wide, so it fits a phone held upright; it is about 280 high without recent colours, and 340 or so with them.

## To decide first

1. The popup's body in the dialog instead of the colour wheel: a deviation from IntelliJ, needs a D number.
2. No pipette: also a deviation.
3. How the popup stands on a small screen when the keyboard is open.

## Names for the work

| What | Where |
|---|---|
| Request, answer, state | new `session/ColourChoosers.kt`, bound where the session binds `BackendPopups`; an entry in the state, and in `PopupOwners.kt` (`SINGLES`), so that it shows in one window only |
| Body, popup, dialog | new `ui/ColourChooser.kt`; the popup through `AppPopup`, the dialog through the parts that `MarkObjectDialog` uses |
| Texts | IntelliJ's `dialog.title.choose.color`, `button.choose`, `colorpanel.label.*`, `colorpicker.colorvaluepanel.hexlabel` in Ideate's bundle |
| Tests | colour ↔ HSB ↔ hex, a number out of range, a drag past the edge; with the fake backend: `POPUP` sends `colorChanged` for each change and one `closed`; `DIALOG` sends one `closed`, null after Cancel and also when the session ends |

Before building: measure popup and dialog in JetBrains Client (the table above) and look which way the client's own
Mark Object takes there.

## Addendum (2026-12-28, 21:48 IST): decided, and the popup measured

Step 0 is done (issue 1048), and the square in the gutter is drawn (issue 1049). Decided by the coordinator:

1. The popup's body is used in the dialog too (D136).
2. No pipette for now (D137, or in one entry with D136).
3. On a small screen the chooser is a dialog, docked at the bottom above the keyboard like the other dialogs.

The user decides on the look, from pictures (desktop and phone width, light and dark), before anything lands.

Measured in JetBrains Client: a click on the square at `new Color(255, 0, 0)`, with opacity, dark theme. The whole body is 300 × 280.

| Part | x, y, width × height | Notes |
|---|---|---|
| `SaturationBrightnessComponent` | 0, 0, 300 × 147 | wants 150; the layout takes 3 off |
| `ColorAdjustPanel` | 0, 147, 300 × 72 | wants 80; margins 4, 14, 0, 14 |
| pipette | 19, 162, 45 × 45 | |
| colour circle | 73, 162, 45 × 45 | border 6, so 33 across |
| hue slider | 123, 162, 162 × 22 | border 0, 16, 8, 16 |
| opacity slider | 123, 184, 162 × 22 | border 8, 16, 0, 16 |
| labels R, G, B, A% | 15, 67, 119, 171 from the left; 219; 52 × 17 | centred, 13 px |
| their fields | below, at 236; 52 × 34 | border 3, text centred |
| label and field of Hex | 223 from the left; 62 wide | has the focus at the start, all its text selected |
| below the fields | 10 | |

- With opacity Hex has eight digits (`FF0000FF`), and the field is too narrow for them: only `000FF` is to be seen.
- The popup came up at the mouse pointer, not at the square.
- Not looked at in the light theme. The colours of both themes are in the open sources:

| Colour | Light | Dark |
|---|---|---|
| background | `#FCFCFC` | `#404040` (measured) |
| labels | `#BABABA` | `#BABABA` |
| slider's knob, its border | `#FFFFFF`, `#646464` | `#FFFFFF`, `#404040` |
| circle's border | black, 10 % | white, 10 % |

Not checked: the `DIALOG` request in JetBrains Client, and the client's own Mark Object there.

## Addendum, 2026-12-28, 22:40 IST: the colours the backend sends as data (issue 1054)

Such a colour is a serialized `RgbaColor`: the type's id (8 bytes), the size 16, then red, green, blue and alpha, 4 bytes each, little-endian. The reader (`colorRef`) looked only for four numbers up to 255 with the last one 255. With a blue of 255 it began one number too early, at the size: `#0080FF` was read as `#100080`. It starts after the type's id and size now, and searches as before when they aren't there. It serves Recent Files, Find in Files, Search Everywhere, and the debugger's frames and marks.

## Addendum, 2026-12-28, 22:40 IST: colours that follow the theme (issue 1053)

Seen with a program paused on a breakpoint, and the theme changed meanwhile:

| Theme when the frames came, then | JetBrains Client | Ideate before |
|---|---|---|
| light, then dark | light text | black text on the dark list |
| dark, then light | pale text, except in the selected row | pale text |

The backend sends such a colour as a `DualColor`: the type's id, the size 32, then a light and a dark `RgbaColor` without ids of their own. For a frame's text that is `#000000` and `#BBBBBB`. While the backend's theme is dark, both halves are `#BBBBBB`, so nobody can get the black back from it; the next pause brings it. Ideate leaves that as JetBrains Client does.

`colorRef` keeps both halves now, and `ColorRef.color()` takes the one for the current theme unless there is a theme key. So Search Everywhere, Recent Files and Find in Files follow too. The debugger had kept only the first number: the text of a frame, its background and the label of a marked object keep the whole `ColorRef` now (`TextFragment.themed`). The colours of variables come from the editor's scheme and followed already.

## Addendum, 2026-12-28, 22:59 IST: the selected frame's text (issue 1053)

IntelliJ draws the text of a selected row in the selection's colour, with the focus and without it (`ColoredListCellRenderer.append`; `XDebuggerFramesList` sets that colour for both). In Ideate the grey "(first)" kept its own colour while the list had no focus; now the whole row has one colour.

Only the frames change. Read in the sources, not seen side by side: the tree of the variables keeps its own colours without the focus (`ColoredTreeCellRenderer`), Find in Files paints its selection as focused always, and Search Everywhere has the focus while it is open.
