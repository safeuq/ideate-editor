# Deviations from JetBrains Client and IntelliJ

Ideate's rule is to follow IntelliJ and JetBrains Client exactly. This file lists every place where Ideate does
something else **on purpose**. A difference that is not listed here is a bug or a gap (those live in
`intellij-backend-android` `docs/pending.md`), not a decision.

Rules for this file (the user's instruction, 2026-12-03: "Going forward, all deviations shall be noted here"):

- Every deliberate deviation gets a numbered entry here in the same commit as the code that makes it.
- An entry says what JetBrains Client or IntelliJ does (with the class or protocol field), what Ideate does, why,
  who decided and when, where the code is, and what would let us go back.
- The code at the deviation carries a comment that names the entry, e.g. `// Deviation D1 (docs/deviations.md)`.
- Entries are never edited after the fact; a change or a reversal is a dated addendum under the entry.
- Deviations made before 2026-12-03 are not collected here yet (pending row 159).

## D1: Ideate does not send its window size to the backend

| | |
|---|---|
| Decided | The user, 2026-12-03 ("Go with option 1"), pending row 72 |
| JetBrains Client | `FrontendIdeFrameSynchronizer` sets `solution.ideFrameSynchronizerModel.frameSize` to its window's size (e.g. `LxSize(1728, 1084)`), and again on every resize. The backend's `UnattendedHostFrameSyncProtocolListener` makes its own frame that size |
| Ideate | Sends no `frameSize`. It still sends `frameLocation` (0, 0) once and the focus `transferEvent`. The backend's frame stays at its own size, 1034 × 778 |
| Code | `ClientSession.setFrameSize` and the resend where the solution arrives (`ideFrameSynchronizerModel`); the caller in `ClientScreen` |

**Why.** Sending the size makes the backend shrink the saved tool window widths on every restart, and a backend
started from the IntelliJ install shares its layout file with IntelliJ
(`~/Library/Application Support/JetBrains/IntelliJIdea2026.3/workspace/<id>.xml`), so IntelliJ itself then opens
the project with thin tool windows. The user saw this in IntelliJ twice (2026-11-30 and 2026-12-03).

What happens, measured on an own backend (build 263.7307.200), values as `(pixels + 0.5) / total`:

| Client sends its size (1728 × 1084) | After start 1 | After start 2 | After start 3 |
|---|---|---|---|
| Left pane (Project) | 258.5 / 1728 | 154.5 / 1728 | 92.5 / 1728 |
| Bottom pane (Version Control) | 264.5 / 1084 | 189.5 / 1084 | 136.5 / 1084 |

| Client sends no size | After stop 1 | After stop 2 | After stop 3 |
|---|---|---|---|
| Left pane | 154.5 / 1034 | 154.5 / 1034 | 154.5 / 1034 |
| Bottom pane | 189.5 / 778 | 189.5 / 778 | 189.5 / 778 |

The backend restores the saved share into its own 1034 × 778 frame before any client is connected
(0.1496 × 1034 = 154 px). When the client's size arrives the backend keeps the pixels, and the stop saves
154.5 / 1728, a smaller share. Each restart multiplies the left width by 1034 / 1728 ≈ 0.6 and the bottom by
778 / 1084 ≈ 0.72, down to the panes' smallest size (30 px at the sides). With no size sent, share and frame stay
the same and nothing drifts.

**JetBrains Client has the same fault.** Two restarts with JetBrains Client 263.7307.200 gave the same numbers to
the last digit, and the user reproduced the thin tool window with only IntelliJ, its backend and JetBrains Client
(2026-12-03). So this is the backend's behaviour for every client that sends a size; Ideate deviates so that it
does not harm IntelliJ's layout.

**Cost of deviating.** The saved shares are shares of 1034 × 778 and not of the user's screen. A share is a
share, so IntelliJ opens a pane at the same part of its window as the backend had (154 / 1034 of 1728 is about
258 px); this was worked out, not seen in IntelliJ. Anything on the backend that depends on the client's real
window size (none known) gets 1034 × 778.

**Going back.** When a backend build keeps the share (not the pixels) on a frame resize, or restores the layout
after the client's size arrives. Check with the three restarts above.

All measurements and the earlier history: `docs/plans/tool-window-layout.md` (addenda of 2026-12-03).
