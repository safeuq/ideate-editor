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
