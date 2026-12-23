# A second join link while a session is open (issue 457)

## Research (2026-12-16, 10:27 IST)

On the S24+ (2bcd291e), a join link for the backend Ideate was already on was refused with `DECLINED`, and the open session ended too.

**What JetBrains Client does.** Checked on a Mac backend on 6030. JetBrains Client 263.7307.200 was started twice with the same link and the same scratch config, system, log and plugins paths:

| | First client | Second client |
| --- | --- | --- |
| Process | pid 62973, log folder `…_at_10-18-45` | its own pid 65588, log folder `…_at_10-20-03_1`; no hand-off to the first |
| Backend log | accepted | `Declining invalid token from safeuq`, `No valid token, declining safeuq`, then `USER_DECLINED` |
| Client log | no state change; stays connected | `Connection declined. Reason: UserDeclined. Terminate reconnection.`, `TERMINATED (code: 181, message: Connection Declined by Host: User Declined)` |
| Screen | unchanged | a window "Remote Development", 370 × 133 at (679, 509); its text is not readable through accessibility |

The join token in a link works once. A second join with the same link is declined whichever client sends it, and the first session is not affected.

**What Ideate did.** `ConnectController.startSession` sets `accepted = false` and replaces `attempt`. When the new session failed, `connectionLost` ran `stopSessions()` and `endSession()`, so the open session ended and the editor window closed.

## Decisions (intellij-head, 2026-12-16, 10:27 IST)

1. Keep the open session when a new connection fails before it is accepted, and show only the failure. This doesn't apply to a reconnect (`reconnectJob` active), whose session is already lost.
2. Show the failure over the IDE screen as a copy of JetBrains Client's "Remote Development" window. On desktop it is a window of its own, like Ideate's popups. Measure its text, size, buttons and insets with the inspector first and write them here. Any part that can't match gets a D entry; phone-only differences don't need one.
3. Test seam: `ConnectController.newSession`, internal, with one use (the real `ClientSession` by default).

## Done

- Keep-session part: `startSession` remembers the accepted session and, if the new one fails, restores `attempt` and `accepted` and shows the failure. Test: `SecondJoinTest.aFailedLinkKeepsTheOpenSession`; it failed before the fix with "the open session stays … but was: null".
- Not yet: the "Remote Development" window. Until it exists, the failure shows on the connect screen, which is hidden while a session is open.
- Separate: issue 458, an accepted new link leaves the old session running.

## Addendum (2026-12-16, 10:36 IST): the "Remote Development" window, measured

Measured with the inspector on JetBrains Client 263.7307.200 (scratch config, imported in compact density, heap capped). The client was started on a link Ideate had already used, so the backend declined it. The window is IntelliJ's `AlertDialog` (`DialogWrapperPeerImpl$MyDialog`), the dialog Ideate's `MessageDialog` already copies.

| Part | JetBrains Client | Ideate `MessageDialog` |
| --- | --- | --- |
| Window | 370 × 133 at scale 2, no title bar, `PopupBorder` | 370 wide, `dialogFrame` |
| Content insets | `JBEmptyBorder` 20 top, 20 left, 17 bottom, 17 right; the button's `DarculaButtonBorder` adds 3, so 20 shows on every side | 20 all round |
| Icon | information icon in a 28 × 28 `JLabel`; text column starts 40 px in (12 gap) | 32 dp icon, 12 gap |
| Title | "Remote Development", Inter 14 bold, 18 high | `h4` |
| Message | "Connection Declined by Host: User Declined", Inter 13, 17 high, 8 below the title | `uiWrappedText`, 8 gap |
| Buttons | one, "Close", 78 × 34 with the border, panel top inset 11 (22 visible between message and button) | 8 + 14 = 22 |

Height: 20 + 18 + 8 + 17 + 8 + 45 + 17 = 133.

**Build:** when a new connection fails while a session is open, show `MessageDialog(title = "Remote Development", kind = INFORMATION, one button "Close")` over the IDE screen; Close and Escape dismiss it. Its text, for the backend's `DECLINED`, is JetBrains Client's "Connection Declined by Host: User Declined". Any other failure keeps Ideate's own text, because JetBrains Client's text for it wasn't measured. On desktop `DialogWindow` already is a window of its own.

**Open:** the icon is 28 in this client but 32 dp in `MessageDialog`. The client was in compact density, so this needs checking at the default density before the shared dialog changes; it isn't changed for 457.

## Addendum (2026-12-16, 10:51 IST): measured again in a fresh config

intellij-head asked for the density behind the first table. Both measurements:

| Client config | UI density | Dialog | Content insets | Icon label | Text column | Title / message / buttons |
| --- | --- | --- | --- | --- | --- | --- |
| `jbc457` (first table) | no density setting in its `options` (taken as compact by mistake; the folder has no density key) | 370 × 133 | 20 / 20 / 17 / 17 | 28 × 28 | x 40, 293 wide | 18 / 17 at y 26 / 45 at y 51, top inset 11 |
| `jbc301`, made fresh for this, nothing imported | default | 370 × 133 | 20 / 20 / 17 / 17 | 28 × 28 | x 40, 293 wide | 18 / 17 at y 26 / 45 at y 51, top inset 11 |

The two match, so the first table holds at the default density. The icon is 28, and Ideate's `MessageDialog` draws it at 32 dp, which is issue 459.

## Addendum 2026-12-16, 11:03 IST: the message dialog icon is 28 (issue 459)

The measurements above give AlertDialog's icon as 28 × 28, with the text at x 40 inside the 20 inset. That is 28 + 12, so `MessageDialog` drew its icon at 32 and put the text 4 too far right. The icon files are 28 × 28 themselves (`expui/general/informationDialog.svg` in `intellij.platform.icons.jar`), and AlertDialog shows them in a plain `JLabel` at their own size. `MessageDialog` now draws the icon at 28. All the dialogs go through this one composable: `DialogWrapper`, `ConnectController`'s join-failed and `MessageDialogOk` dialogs, `SshPage`, `ConnectScreen` and the desktop `ComponentGallery`. `MessageDialogIconTest` checks that the title starts 60 in from the dialog's edge (20 + 28 + 12). Before the fix it was 64.

## Addendum 2026-12-23, 07:58 IST: the open session's own link (issue 487)

`connectLink` gave a used link the identity saved with it, which was the open session's. The backend takes a known client id that reports no wire (`WIRE_EXIST` = 0) as that client starting again.

| Link sent again while its session is open | Client id | Backend | Open session |
| --- | --- | --- | --- |
| Before | the open session's, e.g. `326D…-1797423459826` | "Local wire exist for client: true", "Terminate wire", then DECLINED (the token was used) | lost 3 to 4 s later, back through a reconnect |
| Now | a new one | DECLINED | stays connected |

JetBrains Client makes a new `ThinClientId` for each connection. The saved identity is still used when its session isn't open (from the history, after Back) and by a reconnect.

Tests: `SecondJoinTest.theOpenSessionsLinkConnectsAsAnotherClient`, and `SecondJoinLiveTest` (desktop, needs `DRIVER_LINK`), run against an IntelliJ IDEA 263.7307.200 backend: fails before the fix, passes after. Not run on Android, where the issue was seen; both use this code.

## Addendum 2026-12-23, 08:09 IST: an accepted link ends the connection before (issue 458)

| A second link while a session is open | Before | Now |
| --- | --- | --- |
| The backend accepts it | the new session is shown; the old one stayed connected with no screen, and nothing could close it | the new session is shown, and every session of the old connection stops; its backend keeps running |
| It fails (used, wrong, unreachable) | the old session stays (issue 457) | the same |

No exit question is asked, because the backend isn't stopped. This departs from JetBrains Client, where the first window stays connected: docs/deviations.md D23.

Test: `SecondJoinTest.anAcceptedLinkEndsTheConnectionBefore`, which fails without the change. Not checked by hand with two backends.
