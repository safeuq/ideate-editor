# The notes over and under an editor (issue 752)

2026-12-24, 21:56 IST. IntelliJ shows notes over a file's text, e.g. `JDK "missing-sdk" is missing`
with the link `Configure…`, or `File has unresolved merge conflicts` with `Resolve conflicts…`.
Ideate showed none of them.

## What the backend sends

Traced with the backend 263.7307.200 and three files:

- The text editor's model in the file's composite has `topBottomComponentsUpdates`. For each file
  opened there was one `TopBottomComponentUpdate(updateType = ADD, componentId, beControl, isTop =
  true)`. `REMOVE` takes the component with that `componentId` away.
- `beControl` is a `BeneluxView`: a panel the backend paints. All notes of one side are in that one
  panel, because the registry key `remoteDev.editor.toolbar.lux.container` is on.
- The panel's layout is the client's (`LuxLayoutSource.Frontend`): the client gives it a size, and
  the panel says what it wants in `preferredSize`.

## IntelliJ's classes

| Part | Class |
|---|---|
| Sends the updates (backend) | `BackendFileEditorSynchronizer` |
| Takes them (JetBrains Client) | `FrontendFileEditorHost` |
| Places them | `EditorComposite.addTopComponent`, `addBottomComponent`; `EditorTopPanel`, `EditorBottomPanel` |
| Shows the painted panel | `BeneluxViewControl` |
| What is painted in it | `EditorNotificationPanel` |

`EditorComposite` puts no border around a component that comes from the backend. When a strip
appears, nothing corrects the scroll position, so the text moves down by the strip's height; this is
from the source and was not tried.

## Measured in JetBrains Client

A window of 1400 × 1000, the editor 858 wide, both files with two notes. Sizes in dp.

| What | `Merge.java` | `gen/Made.java` |
|---|---|---|
| Panel in `EditorTopPanel` | 0, 0, 858 × 82 | 0, 0, 858 × 81 |
| `preferredSize` | 431 × 82 | 716 × 81 |
| First note | 0 to 38 high, 7 from both edges | 0 to 37 |
| Second note | 44 to 82, 6 below the first | 43 to 80 |
| Text starts, link ends | 49, 831 | 49, 831 |
| The editor starts | 82 | 81 |

A panel can change its height after it shows: the one of `gen/Made.java` was 39 high at first, with
the second note cut, and 81 when its tab was opened again 10 seconds later.

## What Ideate does

- `EditorStrips` (session) follows the updates of each composite as `FrontendFileEditorHost` does.
  A file with two composites, as after a reconnect, shows the strips of the newest one only.
- The composable of the same name shows them right over and under the text, below the "No
  connection" note, each with the height its panel wants, and follows that height.
- Clicks go through `PanelMouse`, so a click on a link without a connection is dropped (D78).
- In the phone's layout a strip wider than the window scrolls sideways (D79). The thin scroll bar
  has the size of `ThinScrollBarUI`: 3 high, no track.

## Left out

- A long press on a strip is a right click, as on every painted panel. IntelliJ's tooltip with the
  whole text of a cut note doesn't show for a finger.
- Diff tabs and editors that aren't text editors, e.g. a picture: their composites are not followed.
- A bottom strip was not seen live: none of the three files had one.

## Addendum, 2026-12-24 22:34 IST: a strip is shown once it has its size

Seen live with the first build: the strips of `Merge.java` and `gen/Made.java` stayed 39 high, with
empty note boxes. The traces of both sides show why:

| Step | `Merge.java` | `gen/Made.java` |
|---|---|---|
| The backend asks for one note, then for two | 347 × 39, 431 × 81 | 716 × 39, 716 × 84 |
| Ideate sends | position, then size 820 × 81 | position 0, 0 and visible, before any size |
| The backend's window, still 39 high, asks for the size it has | 347 × 39 | 716 × 39 |
| Ideate gives the strip | 820 × 39 | 820 × 39 |

- `LuxWindowPeer.setBounds` and `setVisible` send the window's size to the client
  (`LuxPanelAdapter.sendSizeToClientIfNeeded`), unless it is the panel's `size` already.
- So a strip gets its size first. Its position and `visible` follow once the backend has answered a
  `requestRepaint` sent after the size (`LuxPanelHost`, `showWhenSized`). JetBrains Client, too, sets
  `visible` when it sizes such a panel (`LuxFrontendPanelAdapter.updateSizeForModel`).
- Only strips do this. The other painted panels get their size from Ideate's layout, not from
  `preferredSize`, and keep the old order.
- Two notes in `Merge.java` need 82 and the backend asks for 81, so the lower edge of the second one
  can lose a pixel.

Seen live with this order: both files show their two notes whole, with text, icons and links, in a
window 1400 wide and in one 420 wide, where the thin scroll bar shows. With the build before,
`Resolve conflicts…` opened the merge window and the note changed to "Resolving merge conflicts is
in progress" while it was open. A mouse wheel turned up or down, or a drag with the mouse, doesn't
scroll a strip sideways. Not tried yet: the swipe with a finger on a phone; only a test covers it.

## Addendum, 2026-12-24, 23:38 IST: a strip can stay 3 px short, as the backend asks (issue 775)

Seen on a phone by finger: the strips fit, a swipe scrolls the wide one and clicks nothing, and a tap
opens `Configure…` and `Resolve conflicts…`. After `Resolve conflicts…` and Cancel the strips of
`Merge.java` are 3 px shorter than before, and the first note's text loses its lower edge. The same
on the desktop, with the backend's trace of `LuxComponentAdapter` on:

| Moment | The backend asks for | Ideate gives |
|---|---|---|
| `Merge.java` opened | 431 × 84 (39 + 6 + 39) | 820 × 84 |
| The merge window is open | 644 × 81 | 820 × 81 |
| After Cancel | 431 × 81, and no other size later | 820 × 81 |

- `BackendFileEditorSynchronizer.updateLuxContainer` copies the height only when a note is added or
  removed. By the numbers, a note added just then counts 36 instead of 39; the note itself was not
  traced.
- JetBrains Client uses the number unchanged, too (`LuxFrontendPanelAdapter` sets it as the panel's
  `preferredSize`); the table above measured 82 and 81 there for two notes. It was not looked at
  after a Cancel.
- So Ideate keeps the backend's number. Rounding up to whole notes would be a guess: the client isn't
  told how many notes there are, or whether a strip is a note.
