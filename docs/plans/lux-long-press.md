# A long press opens the context menu in a backend-painted panel (pending row 65)

Written 2026-12-01, 03:05 IST, by ui.

## The gap

`luxPointer` (ui/lux/LuxDialogView.kt) sends a finger's press to the backend as a left press
(`BUTTON1`). Only a mouse's right button sends `BUTTON3` with `popupTrigger = true`, which the
backend's `PopupHandler` opens its menu on. So on a phone or tablet, a commit row in the Git log (a
Lux panel) has no way to its context menu. Ideate's own trees already open theirs on a long press
(`ContextMenuArea`, ui/ContextMenu.kt).

JetBrains Client runs on a desktop and has no touch path to copy. This is a best guess, written down
as the night plan allows. AWT on macOS and Linux sends a right click as
`Pressed(BUTTON3, popupTrigger = true)`, `Released(BUTTON3)`, `Clicked(BUTTON3)`, and Ideate already
sends exactly that for a mouse.

## What Ideate does

In `luxPointer`, only for `PointerType.Touch`, only while the press hasn't been taken by a pan
(`panned` false), and only while the finger has stayed within 8 dp of `downAt`:

1. **Wait for the long press.** After the left `Pressed` goes out, the next
   `awaitPointerEvent(PointerEventPass.Final)` is wrapped in `withTimeoutOrNull(remaining)`, where
   `remaining = viewConfiguration.longPressTimeoutMillis - (now - lastPress)`. Use a local
   `pressDeadline: Long?` set on a touch press and cleared on release, pan or move past the slop.
   `AwaitPointerEventScope.withTimeoutOrNull` is the suspending one that works inside the scope.
2. **On timeout, the long press:**
   - Send `Released` for `BUTTON1` (clicks as today, modifiers 0) with no `Clicked`. The row is
     already selected by the left press, as a right click selects it first.
   - Set `button = BUTTON3` and send `Pressed(count 1, BUTTON3_DOWN, popupTrigger = true)`, then
     `Released(1, 0)` and `Clicked(1, 0)`, all at the press point.
   - Set `longPressed = true`.
3. **On the finger's release after a long press:** send only `Exited` (the finger leaves). No
   second `Released` or `Clicked`. Reset `longPressed` and `button = BUTTON1`. Moves after the long
   press are ignored until the release, so the menu that opens isn't dragged over.
4. **Feedback:** none in Ideate. The menu the backend opens is the feedback, as in Ideate's own
   trees.

Constants: no new one. Use `viewConfiguration.longPressTimeoutMillis` and the existing 8 dp slop.

Leave alone: a mouse's path, `dragScrolls` panning, and the double-click counting.

## Checks

- **Unit test:** pull the decision into
  `internal fun touchLongPressEvents(x: Int, y: Int, clicks: Int): List<Triple<LxMouseEventType, Int, Boolean>>`
  (or one similar), giving the type, the button and popupTrigger of each event in order. Assert it
  is Released(BUTTON1, false), Pressed(BUTTON3, true), Released(BUTTON3, false),
  Clicked(BUTTON3, false). The timing itself is checked live.
- **Live:** the desktop app has no finger. Check through the agent MCP if it can send a touch
  pointer, else on the Android emulator if one is already set up for this. If neither works,
  check only that a mouse right click still opens the Git log's commit menu, and say the touch path
  is unchecked.

Correction (2026-12-01, 04:41 IST): "Written 03:05 IST" above was not taken from the clock; it was written at about 02:45 IST (committed with adbde89 at 02:57).

## Addendum 2026-12-24 15:31 IST: issue 691, a long press also pressed the button

Step 2 above let go of the left button at the press point. A list keeps its row that way, but a button runs its action on the release: `ActionButton.processMouseEvent` does while `myRollover` is set, and Swing's `BasicButtonListener` while the button is armed. Seen on a tablet with Next Difference.

Tried with Swing itself, a `JButton` and a `JTextArea` in a window that isn't shown:

| How the left button is let go | The button | The text |
|---|---|---|
| at the press point (before) | runs its action | nothing selected |
| outside the window, at (-10000, -10000) | gets an exit first, no action | nothing selected |
| dragged there, then let go | no action | selected from its start to the press point |

Ideate now does the second. The right click after it brings the pointer back over the button. By the code its tooltip (`HelpTooltip.mouseEntered`) then comes while the finger still rests. Not looked at on a device yet.

## Addendum 2026-12-26 13:53 IST: issue 894, a swipe handled late was taken for a long press

Quick swipes over "Add New Configuration" on the tablet added the configuration on which a swipe began.

- The long press is a timer in `Modifier.luxPointer`. When the app is busy, the timer can run out while the finger's moves
  still wait to be handled. Then a left press and a right click went out at the swipe's start.
- That list is a `TreePopupImpl`, whose `mousePressed` chooses the row by the left press alone. `ListPopupImpl` chooses on
  the release.
- Now, when the timer runs out, `luxPointer` waits up to 32 ms more for an event and goes by the event's own time: before
  the long press was due, it is handled as usual; after it, the long press goes first.
- `LuxLateSwipeTest`: four swipes handled 500 ms late sent 8 presses before, none now; a finger held for 600 ms is still a
  long press.
- This is the likely cause, found by reading and with that test. The swipes haven't been repeated on the tablet with the fix.
