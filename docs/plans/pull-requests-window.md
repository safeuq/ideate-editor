# The Pull Requests tool window (issue 270)

Issue 270: the user reported "The Github pull request window is buggy" (2026-11-30, on xtool), with no details. A
logged-in check needs a GitHub account on a backend; the user's own backend is not used without asking, and no
GitHub token goes into a scratch config. So this first check is logged out only.

## Logged-out comparison (2026-12-16 12:15 IST)

Setup: own backend (IntelliJ IDEA 263.7307.200 on 6022, scratch config/system/log/plugins, no GitHub account), a
git project whose `origin` is `https://github.com/safeuq/ideate-editor.git`. JetBrains Client 263.7307.200 with
its own idea.config/system/log/plugins paths, read with intellij-inspector; Ideate main 67c23243 in a desktop
live test at 1728 × 1084 (scratch driver, not committed). Pull Requests opened from the ⋯ menu in both.

| Part | JetBrains Client | Ideate |
|---|---|---|
| Window content (a Lux panel, `BeneluxView`): repository combo `safeuq/ideate-editor origin` with ▾, account icon, Log In via GitHub…, Log in with Token…, "Change repository or account later under the More icon" | as listed | the same, once the test sets `pngDecoder` (without it the ▾ and the account icon are blank; the app sets it) |
| Header: title "Pull Requests", one tab "Pull Requests", Options, Hide | title 113 × 41 bold, tab 107 wide | the same parts |
| Stripe button while the window is open | added after Commit, highlighted | none; the window stays under ⋯ (issue 468) |
| Left stripe order | Project, Air, Commit, separator, Structure, ⋯ | Project, Commit, ⋯, separator, Structure (issue 469) |
| Air (AI agents) window | stripe button, and its welcome page in the editor area | not on the stripe |

Screens: [client, open](pull-requests-window/270-client-open.png),
[client stripe before opening](pull-requests-window/270-client-stripe-before.png) (no Pull Requests button
until it is shown), [Ideate, open](pull-requests-window/270-ideate-open.png).

Where IntelliJ does it:
- `ToolWindowManagerImpl.showToolWindowImpl` sets `isShowStripeButton = true` and an `order` on every show, so a
  window opened from ⋯ keeps a button from then on.
- `ToolWindowToolbar.initMoreButton` adds the More button to the top stripe's parent (`BorderLayout.CENTER`),
  after every group of the top stripe.

Not checked: anything after login (the pull request list, a pull request's details, the diff and review
comments), which is most likely where the report's bug is. Waiting for the user (head is asking).

## Addendum (2026-12-16, 17:29 IST): a window opened from ⋯ keeps its button (#468)

JetBrains Client: `ToolWindowManagerImpl.showToolWindowImpl` sets `isShowStripeButton = true` on every
window it shows, and when the window has no `order` yet (`-1`) it takes `layoutState.getNextOrder(paneId,
anchor)` (`DesktopLayout.getNextOrder`: the largest order on that side + 1, or 0). So a window opened from ⋯
gets a stripe button after the ones already there, and keeps it after it closes.

Ideate before: `toolWindowButtons` puts a window on the stripe only when it is open, listed in the saved
layout and not hidden, in `DEFAULT_LAYOUT`, or `onStripe`. A window opened from ⋯ was only open, so its
button never showed, and it stayed under ⋯ after closing.

Fix: `SavedLayout?.shown(window)` (ToolWindows.kt) lists the window's place and takes it out of
`hiddenButtons`; `ClientScreen` applies it to `buttonsLayout` for every window that turns open, whichever
way it was opened (⋯, Activate…ToolWindow, the backend's show request). No `order` is given: the button
goes after the ordered ones, and the file gets `order="-1"`, which JetBrains Client turns into the next
order the next time it shows the window. Test: `ToolWindowButtonsTest.aShownWindowGetsItsButtonForGood`.

Live check (backend 6010, project `project`):

| Step | Before (origin/main) | After |
|---|---|---|
| Left stripe at connect | Project, ⋯, Structure | Project, ⋯, Structure |
| ⋯ ▸ Bookmarks | Bookmarks opens at LEFT_BOTTOM, no button | Bookmarks opens, its button after Structure, highlighted |
| Bookmarks' button clicked (closed) | — | Bookmarks closes, its button stays |

Air (the comment on #468): not the same cause. This backend loads `com.intellij.air` and logs "The Agent
Sessions window availability is true", but the window is not in `toolWindowModel.availableToolWindows`:
Ideate has it neither on a stripe nor under ⋯ (⋯ lists Bookmarks, Coverage, Database Output, Endpoints,
Learn, Profiler, Spring). JetBrains Client must register it on its own side. Filed as its own issue.

## Addendum (2026-12-16, 17:36 IST): ⋯ after the whole top of the left stripe (#469)

`ToolWindowToolbar.initMoreButton` adds the More button to the top stripe's parent
(`BorderLayout.CENTER`), so it comes after every group of the top stripe. Ideate put it after the
LEFT_TOP group. Now `ToolWindowButtons.morePlace()` picks the group ⋯ closes: LEFT_BOTTOM when it has
buttons, else LEFT_TOP. The phone bars, which show every group in one bar, use the same rule. Test:
`ToolWindowButtonsTest.moreGoesAfterTheWholeTopOfTheLeftStripe`.

| Left stripe | Before (origin/main) | After |
|---|---|---|
| Top part | Project, ⋯, separator, Structure | Project, separator, Structure, Bookmarks, ⋯ |
| JetBrains Client (270 screen) | Project, Air, Commit, separator, Structure, ⋯ | |

Bookmarks is on the After stripe because it was opened in the #468 check and its button is saved.
