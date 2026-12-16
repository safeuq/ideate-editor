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
