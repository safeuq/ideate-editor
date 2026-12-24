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

## Addendum (2026-12-24, 20:41 IST): the Notifications tool window (issue 687) and the ⋯ (issue 673), measured

Seen in JetBrains Client 263.7307.200, dark theme, a window of 1400x1000. The client builds the window itself; it is
not a part the backend paints.

What the backend sends (`NewNotificationsModel`): for a group its display type, `isLogBeDefault`, tool window id, title
and `hideFromSettings`; for a notification also `isImportant`, `isSuggestionType` and `isImportantSuggestion`. So
both parts of the window, Suggestions and Timeline, can be filled. Not sent: the display id, the remind-later handler,
the context help and the collapse direction.

IntelliJ's classes (`com.intellij.notification`): `ApplicationNotificationsModel` (the list, unread, what goes into it),
`NotificationsToolWindowFactory` and `IdeNotificationArea.getActionCenterNotificationIcon` (the button's icon),
`impl/ui/NotificationsPanel.kt` (`NotificationsPanel`, `NotificationGroupComponent`, `NotificationComponent`,
`SearchController`), `NotificationBalloonActionProvider` (the balloon's ⋯), `DoNotAskManagerImpl`, `ActionCenter.showLog`.

| Part | Size or colour | From |
|---|---|---|
| Place | right, "Notifications", under the bell | seen |
| Part's title row | "Timeline" Inter 12, 15 high, 8 above and below, 18 left; "Clear all" a link, 20 right | seen |
| List | 8 left, 10 right, 10 between two entries, newest on top | seen |
| Entry | border 10 above, left and below; 326 wide in a window 344 wide; 2 lines of text make it 54 high, 6 lines 122 | seen |
| Icon | 16x16 at 10,10; the text starts 7 right of it | seen |
| Text | Inter 13, lines of 17; beside it 88 for ⋯ (22x22, 10 right of it) and the time | seen |
| Time | Inter 12, 3 from the top, 10 from the right, `Label.infoForeground`; "8:37 PM", "Yesterday", or the date | seen; the last two: source |
| Actions | 16 between them | source |
| Corner | `Notification.arc`, 12 by default (the arc, so a radius of 6) | source |
| New entry | background `NotificationsToolwindow.newNotification.background` #212326; hovered `….newNotification.hoverBackground` #17FFFFFF | seen |
| Read entry | no background; hovered `NotificationsToolwindow.Notification.hoverBackground` #212326 | seen; hovered: the colour only |
| ⋯ of an entry | only while the pointer is over the entry | seen |
| Its menu | 241x97: Settings…, line, Don't Show Again For This Project, Don't Show Again | seen |
| The window's ⋮ | Find… (⌘F), line, Clear All Notifications, Mark All Notifications as Read, line, then the tool window's own rows (View Mode, Move to, Resize, Remove from Sidebar) | seen |
| Empty | "Suggestions, events," and "and errors will appear here", centred, about 23 from line to line | seen |
| Balloon's ⋯ | left of Close with 12 between the icons, the same menu | source |

What was seen of its behaviour:

- "Build completed successfully in 2 sec, 373 ms" (group Compiler, display type NONE) had no balloon, but an entry.
- The balloon on screen went away when the window opened.
- While the window is open an entry stays new. Closing the window makes all of them read: the bell loses its mark and the
  entries their background.
- A part without entries isn't shown. No suggestion came up, so that part is known from the source only.
- The bell had a red mark for an unread error.

## Addendum 2026-12-24 21:00 IST: the window is built (issue 687, first part)

`NotificationsModel` holds the entries, `NotificationsToolWindow` draws them. `NotificationsHost` gives every logged
notification to the model with one call.

A correction: "closing says nothing to the backend" is true for a balloon only. When an entry ends in JetBrains Client,
`ThinClientNotificationsHost.doSendExpirationEvents` sets `isExpired` and removes the notification from the map, so the
backend forgets it. Ideate does the same. Example: 3 entries, "Clear all", then a new connection: none of the 3 is back.

| What the user does | Suggestions | Timeline | On the backend |
|---|---|---|---|
| "Clear all" (Timeline's title) | stay | go | the Timeline's are gone |
| Clear All Notifications (⋮) | go | go | all are gone |
| Mark All Notifications as Read (⋮) | go | stay, read, their actions are off | all are gone |
| Hide the window | stay, read | stay, read | nothing |

- A notification of a group with neither balloon nor log ends at once, as in `NotificationsManagerImpl`.
- After a reconnect the backend sends its notifications again. Those seen before are listed as read, without a balloon.
- IntelliJ has no upper limit. Ideate keeps 500 entries and drops the oldest read one first, an unread one only when no
  read one is left. A dropped entry isn't ended on the backend.
- Left out until they exist: "Settings…" (issue 750), ⋯ of an entry (issue 673).

## Addendum 2026-12-24 21:20 IST: checked in the running app (issue 687)

Dark theme, a window of 1400x1000. "All files are up-to-date" gave the bell a dot and an entry. Hiding the window made
the entries read and took the dot off. Find, "Clear all", the ⋮ menu and the empty text are as measured. Seen in tests
only: "N more" on a balloon, a suggestion.

## Addendum 2026-12-24 21:35 IST: the ⋯ and "Don't Show Again" (issue 673)

A turned-off group gets neither a balloon nor an entry in the window: IntelliJ asks `Notification.canShowFor` both in
`NotificationsManagerImpl.notifyByBalloon` and in `ApplicationNotificationsModel.addNotification`. Ideate does the same
(`NotificationsModel.isTurnedOff`). The notification the row was chosen on ends, on the backend too
(`NotificationBalloonActionProvider.handleDoNotAsk`); older entries of its group stay.

| Chosen | Kept as | Counts for |
|---|---|---|
| Don't Show Again | `Compiler` | every project on every host |
| Don't Show Again For This Project | `Compiler`, `ssh:me@build.example`, `/work/alpha` | that path on that host |

- The way back: Settings, Appearance & Behavior, Notifications. Select a row, Remove, then OK or Apply. The page takes
  the place of the backend's page with the same id (`reference.settings.ide.settings.notifications`).
- The list is the one of Trusted Domains, `AddEditDeleteListPanel`, here without Add and Edit.
- The protocol has no display id, so a whole group is turned off, listed by its title.
- Not there: "Remind me tomorrow" of a suggestion, as the backend doesn't send its handler.
- The differences are D76.

## Addendum 2026-12-24 21:50 IST: the ⋯ checked in the running app (issue 673)

Dark theme, a window of 1400x1000. The ⋯ shows on an entry under the mouse, with both rows. After "Don't Show Again For
This Project" the next run gave no entry. The settings page listed "Build finished (project, 127.0.0.1)"; after Remove
and OK the next run gave an entry again. Seen in tests only: the ⋯ of a balloon and of a suggestion, and by touch.

## Addendum 2026-12-25 01:25 IST: the settings page (issue 750)

Measured in JetBrains Client 263.7307.200, Settings 982x714, dark theme. Places are in the page's panel, in px.

| Part | Place and size |
|---|---|
| "Display balloon notifications" | check box at 12,7; 25 high, the next check box 29 below |
| List of groups | at 16; 386x213 with a 1 px frame; rows 24, selection rounded and 8 from the frame, text 16 from it |
| "Popup type:" | 17 right of the list, level with its top; the combo box 6 right of the label, 133x28 as drawn |
| "Show in tool window" | check box 44 below the top of the list |
| "Don't ask again notifications:" | at 16; 21 or so below the list, its box about 7 below the label, down to the page's end |

IntelliJ has the location's combo box and "Enable system notifications" above the list; Ideate leaves them out, so the
list moves up (issue 791).

| Setting | What it does (`NotificationsManagerImpl.showNotification`) |
|---|---|
| Display balloon notifications off | no balloons; entries come as before. Every popup type shows "No popup" and is disabled |
| No popup | no balloon |
| Balloon, Sticky balloon | 10 seconds, 5 minutes |
| Tool window balloon | only for a group with a tool window; in Ideate an ordinary balloon (D63) |
| Show in tool window off | no entry. With "No popup" too, the notification ends at once, on the backend as well |

- `BackendNotificationsHost.ensureGroupModelIsSent` sends `NotificationGroup.getDisplayType` and `isLogByDefault`: the
  group's default, not what the user set there. So Ideate's page starts with the defaults.
- Kept as `notifications.json`, e.g. `{"settings":{"Compiler":{"displayType":"STICKY_BALLOON","isShouldLog":false}}}`.
  A setting that equals the default isn't kept (`changeSettings`).
- "Settings…" in the ⋯ menu opens the page with the notification's group selected (`enableSearch`).
- Ideate's own groups in the list: "Unconfirmed changes" and "System shortcuts conflicts". Not in it, as they always
  show: refused ports, and the balloons that show text which couldn't be put back.

## Addendum 2026-12-25 01:31 IST: the settings page checked in the running app (issue 750)

Dark and light theme, a window of 1400x1000. The page is as measured. Typing "build fin" selected "Build finished",
whose default is No popup. With Sticky balloon and Apply, the next build gave a balloon. "Settings…" in its ⋯ menu opened
the page with "Build finished" selected. Seen in tests only: balloons turned off, no entry, "Unconfirmed changes", the
page on a phone's width.
