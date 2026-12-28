# The projects on the This device page, as on IntelliJ's welcome screen (issue 633)

Plan, 2026-12-24, 10:25 IST. The user wants the list on the desktop's **This device** page to look like the recent projects on
IntelliJ's welcome screen: icon, name, path, branch. Only this page; SSH and Link keep Gateway's look.

## IntelliJ

The welcome tab ("IntelliJ IDEA Home") and the welcome window use the same list,
`RecentProjectFilteringTree`; its row is `ProjectActionRenderer.RecentProjectComponent`. Measured on a scratch
IntelliJ IDEA 263.7307.200 with its own settings folders, Islands Dark, compact density, through the
intellij-inspector. The user's picture (738 × 850 at 2x) has the same sizes: rows of 72, the name 32 right of the
icon's left edge.

### Layout

x counts from the list's left edge, y from the row's top.

| Part | x | y | Size | Text and colour |
|---|---|---|---|---|
| Row with a branch | 8 | | height 72 | |
| Row without a branch | 8 | | height 52 | |
| Selection | 8, to 12 before the list's right edge | 0 | full row height, corners 4 | `Table.lightSelectionBackground`, here `#233558` |
| Icon | 18 | 10 | 20 × 20; an own icon file is 16 × 16 in the middle | |
| Name | 50 | 8 | height 17, baseline 13 | 13, `List.foreground` `#D1D3D9` |
| Status, right of the name | 4 after it | 8 | | 12, `Component.infoForeground` `#73767C` |
| Path | 50 | 29 | height 15 | 12, `Component.infoForeground` |
| Branch icon and name | 50 | 48 | height 16; icon 16, gap 4 | 12, `Component.infoForeground`, icon in the same colour |
| Last button | 22 wide, ends 12 before the selection's right edge | middle | 22 × 22, corners 4 | on hover `List.Button.hoverBackground` `#17FFFFFF` |
| Button before it | gap of 4 | middle | 22 × 22 | |
| Text's right edge | 4 before the first button | | cut off with … at the end | |

The list has 2 above its first row and no gaps between rows.

### Behaviour

- Hover and selection are one thing: moving the mouse over a row selects it, leaving the list clears the selection
  (`updateHoverAndSelection`, `mouseExited`). The buttons show on the selected row only.
- One click anywhere on the row opens it; the pointer is a hand.
- The search field has the focus. Up and Down in it move the selection (`FilteringTree.installSearchField`), Enter
  opens. The last opened project is selected at the start.
- Search looks in the path below the home folder and the name (`RecentProjectItem.searchName`), with the speed
  search's matcher. **Not** in the branch.
- Tooltip: the path from the home folder.
- A project whose folder is gone stays in the list: grey name, grey icon, "(unavailable)" in the tooltip, and a
  button that removes it.
- Icon: `.idea/icon_dark.svg`, `icon_dark.png`, `icon.svg`, `icon.png` in this order in a dark theme, the last two
  in a light one. A plain `icon.svg` isn't recoloured in a dark theme.
- Avatar colour: `RecentProjectColorInfo` in `recentProjects.xml`, which Ideate reads already. Example:
  `associatedIndex="4"` is `RecentProject.Color5`, blue; `customColor` is one colour of the user's own.
- Branch: `GitRecentProjectsBranchesService.loadBranch` reads `HEAD` of the nearest `.git` at or above the project.
  `ref: refs/heads/feature/x` shows `feature/x`; a commit hash (detached HEAD) shows no third line. A worktree's
  `.git` is a file with the real folder in it.

## Cost of the refresh

50 made-up projects, half of them with an own icon. The page refreshes every 10 s.

| | Time |
|---|---|
| Today's command | 35 ms |
| Reading icon and branch in the same command | 211 ms more (a new process for each size check and each base64) |
| Reading them in the app, with `java.nio.file` | 2 to 6 ms more |

So the icon and the branch are read in the app, in the background, after the list shows: one read per project, and
a project on a network folder that doesn't answer is asked only once and holds nothing up.

## Ideate

Each part is IntelliJ's, with its name:

| IntelliJ | Ideate (`connect/`) | What it does |
|---|---|---|
| `RecentProjectFilteringTree` | `RecentProjectFilteringTree.kt` | the list, its search and its one selection |
| `ProjectActionRenderer.RecentProjectComponent` | `RecentProjectComponent` in the same file | a row |
| `RecentProjectItem` | `RecentProjectItem`, `recentProjectItems` | a row's data, the name that searches look in |
| `RecentProjectIconHelper` | `RecentProjectIconHelper.kt` | which icon file |
| `GitRecentProjectsBranchesService` | `GitRecentProjectsBranchesService.kt` | the branch |
| `RecentProjectColorInfo` | `ProjectColor` in `ssh/RemoteHost.kt` | the avatar's colour |

- Icon files over 256 KB and PNGs over 1024 on a side are left out. A broken icon gives way to the next one, then
  to the avatar.
- **Running** stands in IntelliJ's status slot, Stop and ⋮ in its button slot. The tooltip has two lines more: the
  IDE, and when the project was last active. See D57 in [`deviations.md`](../deviations.md).
- This computer's line (state, Reconnect) shows only while connecting or after an error.
- Not there: the branch of a repository in git's reftable format (`GitReftableReader` reads a binary file).

## Addendum (2026-12-24, 11:54 IST): Android's page, without a new Termux command

`PhonePage` shows Termux's projects in the same `RecentProjectFilteringTree` (`termuxProjectItems`).

| Part of the row | Android |
|---|---|
| Name, path | the folder's name; the path below Termux's home, e.g. `~/work/ledger` |
| Avatar | its colour from the name, as IntelliJ picks it for a project whose saved colour it doesn't know |
| Running, last active | from `intellij-backend status` and the saved history, as before |
| Buttons | on every row (D57) |
| Branch, `.idea/.name` | next step: one read-only script in Termux's shell |
| Own icon | not on Android: issue 642 |

- The group header is gone as on the desktop. Its Refresh is now left of New Project, because Android's page doesn't poll.
- The search field doesn't take the focus by itself: that would bring up the phone's keyboard. The keys work once it has it.

## Addendum (2026-12-24, 12:04 IST): branch and name on Android

`Termux.READ_DETAILS` is one read-only script for all listed projects, run by Termux's `sh` when the page opens and on
Refresh, after `status`. The rows show before it; without its answer they only lack the branch.

```
start
0/name/Payments
0/head/ref: refs/heads/feature/payouts
2/head/9bba4a0c1d2e3f405162738495a6b7c8d9e0f112
end
```

- The number is the project's place in the arguments, so a path with any character can't mix up the rows.
- The desktop's code reads the two texts (`projectNameIn`, `GitRecentProjectsBranchesService.branchIn`), and a test
  compares the script with the desktop's reading.
- Termux returns the last 102,400 characters of an output and cuts the start off without a mark (`ResultSender.java`,
  `DataUtils.java` in termux-app's master, read on 2026-12-24; not compared with the installed version). So output without
  both `start` and `end` isn't used. At most 512 bytes of a file are read.

## Addendum (2026-12-24, 16:21 IST): even space, Running beside Stop (issue 707, D65)

The user's wish, on the desktop and on Android. The first table's other values stay.

| Part | IntelliJ | Ideate |
|---|---|---|
| Space above the first row and below the last | 2 | 8 |
| Space left and right of the selection | 8 and 12 | 8 and 8 |
| Last button's right edge to the selection's | 12 | 12, so 4 further right than before |
| Status | 4 after the name | in the row's middle, 4 left of Stop |
| Stop | on the selected row | on every running row |
| ⋮ | on the selected row | the same; its 22 stay free while it is hidden |

Example, 392 wide: a row goes from 8 to 384, ⋮ ends at 372, Stop at 346, Running at 320.

## Addendum (2026-12-24, 17:05 IST): the check for a gone folder moved into the background (issue 644)

The page's one shell command also ran `[ -d <folder> ]` for each project. On a network drive that no longer answers,
that check can wait for minutes, and the whole list with it. IntelliJ checks each folder on a thread of its own, with a
time limit (`RecentProjectPanel.FilePathChecker`).

| Folder | Before | Now |
|---|---|---|
| there | listed | listed |
| gone | left out by the shell command | left out by `recentProjectItems`: `readProjectDetails` finds it gone (`ProjectDetails.isGone`) |
| doesn't answer | the list waited for it | listed after 0.5 s at most, without icon and branch; asked only once |
| gone, but its backend runs | listed | listed, so that it can be stopped |

- The list waits up to 0.5 s for the folders the first time (`FOLDER_ANSWER_MILLIS`). Otherwise every gone project would
  show for a moment.
- A project that only the backend's status files name is left out too now when its folder is gone (D57).
- Hosts reached by SSH keep the check in the command (`ShellHost.leavesOutGoneFolders`): there it is one more round trip
  otherwise. A dead drive on such a host still holds up that host's list.
- Not tried with a real dead drive; the tests stand in a folder that doesn't answer.

## Addendum (2026-12-24, 18:56 IST): the same for hosts reached by SSH (issue 716)

The check stays in the host's one command, so it costs no extra round trip. But each folder is now asked in a process of its own,
all at the same time, and the command waits 2 s for the answers at most (`ShellHost.RECENT_IDE_PROJECTS`).

| Folder on the host | Before | Now |
|---|---|---|
| there | listed | listed |
| gone | left out | left out |
| doesn't answer | the host's list waited for it | listed; the first list takes 2 s, the next ones don't ask for it again |

- "Not asked again" lasts as long as the connection to the host (`ShellHost.notAnswering`). Each question would leave one more waiting
  process on the host, and the page asks every 10 s.
- A folder that comes back stays listed. One that is found gone later stays listed too, until the next connection.
- The waiting process holds only a pipe inside the script. If it held the script's output, the SSH channel would stay open.
- The script gave the same answers in dash, bash, zsh (sh mode) and ksh, with a folder check that hangs.
- Not tried with a real dead drive or on a phone.

## Addendum (2026-12-26, 11:42 IST): Open instead of New Project (issue 905, D105)

The button opened an existing folder, but was called New Project. IntelliJ's welcome screen calls that **Open**.

| IDEs found on this computer | Open shows |
|---|---|
| none | Choose IDE and Project with its error, as before |
| one | the folder chooser at once |
| several | Choose IDE and Project, as before |

- On Android, Open shows the folder chooser, as New Project did.
- A folder that is in the list already opens as a click on its row does. Example: `/Users/me/work/alpha/` typed, with
  `/Users/me/work/alpha` in the list as a PyCharm project: PyCharm opens `/Users/me/work/alpha`. In Choose IDE and Project
  the row's IDE gets chosen with the folder; another one can still be picked.
- On Android the chosen folder goes the way of a tapped row now: the backend's status first, and `start` only when the project
  isn't open yet. Before, `start` always ran. Cancel can therefore no longer stop a backend that already serves another project.
- The page for SSH hosts keeps Gateway's New Project.

## Addendum (2026-12-26, 12:09 IST): New Project and Clone Repository (issue 360, D108)

The page on the desktop has the three buttons of IntelliJ's welcome screen (`ProjectsTabFactory`), in its order.
Measured in IntelliJ's welcome window, 800 × 650:

| Part | Size in dp |
|---|---|
| New Project | 103 × 28 |
| Open | 72 × 28 |
| Clone Repository | 133 × 28 |
| Between two buttons | 6 |
| All three | 320 |
| Right edge of the last button to the window's edge | 22 |
| Text | Inter 13 |

- The sizes are the same in Ideate. The buttons stay in the header beside the title, where Open was; in IntelliJ they stand beside the
  search field.
- From about 730 dp of window width the title is there in full. Below that it is shortened: "Recent P…" at 680, gone at 620.
- Below about 600 dp, in a window that is wider than high, the buttons themselves are cut. IntelliJ's window can't get narrower than 800.

What New Project and Clone Repository do:

| IDEs found | Backends running | What happens |
|---|---|---|
| one | none | it is started with no project |
| one | its own | it is used, whatever project it has open |
| several | of one IDE | that one is used |
| several | none, or of more than one IDE | Choose IDE and Project, without the field for the folder |

- After joining, the backend runs its own action (`NewProject`, `Vcs.VcsClone`) once its project has loaded. It isn't run again after a
  reconnect. Cancel in its dialog leaves the user on IntelliJ IDEA Home.
- If another client is connected to any project of that backend, the question about taking over comes first.

IntelliJ IDEA Home in the list:

- IntelliJ hides its Home project from recent projects (`WelcomeScreenProjectProvider.doIsHiddenInRecentProjects`). The page does the
  same, in its search too, but shows it while it runs, so that it can be stopped.
- It is recognised by the name IntelliJ writes into its `.idea/.name`, e.g. "IntelliJ IDEA Home". A project of the user's in a folder
  called `IdeaHome` stays in the list.

Checked on a Mac with scratch settings: New Project with no backend running, Cancel, Clone Repository on the running backend after the
question about the other client, Stop. A computer with several IDEs is covered by tests only.

## Addendum (2026-12-28, 13:50 IST): a project's own icon on Android (issue 642)

`Termux.READ_DETAILS` also returns the icon files of each project's `.idea`, in Base64. It stays one read-only script for all projects.

```
start
0/name/Payments
0/head/ref: refs/heads/main
0/icon.svg/PHN2ZyB4bWxucz0i…
end
```

- Which files count, their order and a PNG's largest side (1024) are the desktop's: both go through
  `RecentProjectIconHelper.getCustomIcons`, and a test compares the script with the desktop's reading.
- An answer without icon lines still works: the row shows the avatar.

| Limit | Value | Why |
|---|---|---|
| What Termux returns | 102,400 characters | the same in termux-app v0.118.0, v0.118.3 and master; longer output loses its start |
| One icon | 15 KB, 20,480 characters | on the desktop 256 KB |
| All icons together | 61,440 characters | leaves about 40,000 for names and branches, which a longer output would lose for every project |

- An icon over a limit is left out and the row shows the avatar, without a message. The projects come in the page's order, the running
  ones first, so with many large icons the later rows go without. A smaller icon further down can still fit.
- 50 projects with an icon of 1,500 bytes each: 428 ms instead of 308 ms for the script on a Mac, in dash. Not measured on a phone.
- A broken SVG threw in `AndroidResources`; now the row shows the avatar. An SVG that names a huge size is drawn with at most 2048
  pixels a side, and one with entities of its own isn't drawn, as in the picture view.

`Termux.LIST_FOLDERS`, the folder chooser's script, ends each folder with `/` and a line break, e.g. `project/11/xtool/`. A name can hold
a line break but no `/`. Before, one such folder made the whole list fail. SSH hosts use the same script.

Tested with `/bin/sh` and `/bin/dash` on a Mac. Not checked on a device yet.
