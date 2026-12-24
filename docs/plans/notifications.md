# Notifications as balloons (issues 664 and 587)

Written 2026-12-24, 15:05 IST. Built; what is left is at the end.

One component shows three things: the backend's notifications, "Shortcuts conflicts with macOS shortcuts", and the ports that were refused to the backend.

## What JetBrains Client does

- The backend sends `NewNotificationsModel` (Code With Me model): `notificationsGroups` (id, display type, title) and `notifications`, a map from an id to `NewNotificationModel` (group, type, title and message as HTML, icon, actions, `isExpired`, `hyperlinkUpdate`, time, `suppressShowingPopup`).
- `ThinClientNotificationsHost` makes a `ThinClientNotification` of each and gives it to IntelliJ's own `NotificationsManagerImpl`, which draws the balloon. The group's display type decides: `BALLOON` goes after 10 s, `STICKY_BALLOON` after 300 s, `NONE` shows nothing.
- `BalloonLayoutImpl` puts at most 2 balloons at the bottom right. A new one of the same group takes the old one's place and says "1 more".
- Closing a balloon (`hide(ok = true)`) doesn't expire the notification and tells the backend nothing. Only `isExpired`, set by the backend, does.
- An action needs its notification in the context: `NotificationTimestampModelProvider` sends `NotificationTimestampModel(id)`. Without it the backend fails in `Notification.get` with a `NullPointerException`, and nothing happens on the screen. Seen live with Git's "Choose upstream branch".
- `SystemShortcuts` (macOS) reads the system's shortcuts and tells once per run, when a key was pressed that both use.

## Sizes (from the sources)

| What | Size | Where in IntelliJ |
|---|---|---|
| Width | 360, in a narrower window its width less 20 | `BalloonLayoutConfiguration.FixedWidth`, `BalloonLayoutImpl` |
| Insets of the content | 4 top, 4 left, 6 bottom, 0 right. The "N more" strip lies inside them, so its gaps are uneven there too | `Notification.borderInsets` |
| Icon | 16, 10 from the left | `BalloonLayoutConfiguration` |
| Text | 34 from the left | `iconPanelWidth` 32 and a gap of 2 |
| Top, title to text, text to actions, bottom | 11, 5, 5, 14 up to two lines; 7, 3, 7, 8 above that | `twoLines`, `treeLines` |
| Close button | 9 from the top right corner, hover square 20 | `rightActionsOffset`, `paintHover` |
| Lines before the arrow | 4 with the title and the actions; opened at most 10, then it scrolls | `createBalloon` |
| "N more" | 22 high, font one smaller | `createMergeAction` |

## How Ideate does it

- `session/NotificationBalloons.kt`: `NotificationsHost` reads the model, `BalloonLayout` holds the balloons (2, "N more" per group), `NotificationBalloon` is one of them, whoever it comes from.
- `ui/NotificationBalloons.kt` draws them, below dialogs and popups. They never take the keyboard focus.
- The text goes through the same HTML reader as the hover's documentation. No picture and no address is loaded. A link goes to the backend (`hyperlinkUpdate`), as in the client. Titles and messages aren't logged.
- The time to fade stands still while the pointer is on the balloon and while Ideate's window isn't the active one.
- After a reconnect the backend sends its notifications again. Group, time, title and message of the last 500 are remembered, and none of them pops up twice.
- Refused ports are one balloon that lists each port with its reason, stays until it is closed and doesn't count among the 2. The question whether the backend may reach a port stays a dialog (D58).

What differs on purpose is D63 in [`deviations.md`](../deviations.md).

## Checked live (2026-12-24, macOS, backend 263.7307.200)

- "Built-in Server" (sticky) at the bottom right and under the Settings dialog; none for the build's group `Compiler`, whose type is `NONE`.
- ⌃→: "Shortcuts conflicts…", Modify Shortcuts opens Settings, Keymap. "Change System Shortcuts" wasn't pressed: it brings System Settings to the front.
- ⌘T in a project without a remote: "Update canceled" and "Cannot update" with "Choose upstream branch", which opens Git's dialog. Once more: "1 more" on both. Close: the other one moves down.
- The connection cut for 25 s and for 100 s: the balloons stay, nothing comes twice. Both cuts kept the session; a new session is covered by `aReconnectShowsNoOldOnes` only.
- 420 wide: one balloon.
- Redmi (Android 15): the balloon lay one status bar too low, over the tool window bar, since its area counts from the window's top and the layer starts below the status bar. Fixed; `balloonsStackInTheCornerAndFade` covers it. When "Update canceled" fades, "Cannot update" follows. With the keyboard open the balloon lies above it, and goes to the top when the caret comes to a line under it.

## Left

- Issue 673: the gear ("Don't show again", settings of the group).
- Issue 687: the Notifications tool window. JetBrains Client builds it itself, the backend doesn't send it. Until then "N more" is only text.

## Addendum (2026-12-24, 16:02 IST): Alt on the close button, and long cuts

Seen live: an Alt-click on Close closed only one balloon. The button read Alt from the window's state, which follows
the key events the window gets; a click's own modifiers aren't in it. It now reads the click
(`NotificationBalloonsUiTest.closeWithAltClosesAll`).

A connection cut for 100 s and one that lost a message were both resumed (`WIRE_EXIST = 1`): the balloons stayed and
none came twice.

## Addendum (2026-12-24, 16:57 IST): ten minutes without a connection

A cut of ten minutes (16:01 to 16:12) was resumed as well (`WIRE_EXIST = 1`), again with nothing shown twice. So a lost
line alone never led to a new session here; that case is still covered by `aReconnectShowsNoOldOnes` only.

## Addendum (2026-12-24, 18:35 IST): Alt on the close button and a refused session

- Seen live on macOS with two balloons ("Shortcuts conflicts" and "Built-in Server"): one Alt-click on Close closes both.
- A backend that no longer has the old wire: `NotificationBalloonsTest.aNewSessionAfterARefusedOneShowsOnlyWhatIsNew`.
  The new session gets every notification again with its first values. The one shown before stays away, one fired during
  the cut shows. With `WireResumeTest.aBackendWithoutOurWireEndsIt` for the refusal itself, the case is covered.

## Addendum (2026-12-24, 19:10 IST): correction of a name

The second balloon above isn't called "Built-in Server". It has no title; its text starts with "Cannot start built-in HTTP
server on custom port".
