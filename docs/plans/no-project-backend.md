# A backend with no project (issue 360)

The user can't try the welcome screen on the phone: Ideate always starts a backend for a project folder.
`ShellHost.launch(idePath, projectPath)` runs `remote-dev-server.sh run <projectPath>`, and Termux's
`intellij-backend start <project>` requires the folder. This file collects what the launcher does
without a project, so that a "start without a project" choice can be planned.

## Research (2026-12-10, 13:35 IST)

Checked on the Mac with IntelliJ IDEA 263.7307.200 (`remote-dev-server.sh` from the app), with scratch
settings, a scratch system folder and `-Didea.project.path=<scratch>/projects`, on port 5999. No client
joined.

### `run` with no path

`remote-dev-server.sh run --listenOn 127.0.0.1 --port 5999` starts a backend and prints a join link,
as found on 2026-11-19 (`local-test-backend.md` in the JBR folder, "Without a project folder"):
- The log says `Path to project isn't provided so project won't be opened`.
- When a client joins, the backend opens the welcome project `<projects folder>/IdeaHome`. The projects
  folder is `GeneralLocalSettings.defaultProjectDirectory`, else `-Didea.project.path`, else
  `~/IdeaProjects` (`docs/plans/project-widget-popup.md`, "IntelliJ IDEA Home").
- On the phone that is Termux's `~/IdeaProjects/IdeaHome`. On a desktop host it is the folder that
  the user's own IntelliJ uses for its welcome screen. That is the same thing Gateway does.

### `status` and `stop` with no path

The launcher finds the backend by its settings folder, not by a project:

| Command | Backend | What it prints (`STATUS:` JSON) |
|---|---|---|
| `status` | none running | `appPid` 37819 (the status command's own process), `unattendedMode: false`, no `joinLink`, no `projects` |
| `status` | no-project backend | `appPid` 37936 (the backend), `unattendedMode: true`, `joinLink: "tcp://127.0.0.1:5999#…"`, no `projects` |
| `status /some/other/path` | no-project backend | the same as `status` |
| `stop` | no-project backend | exit 0; the backend exits; `status` then prints the "none running" form |

`HostStatus.isReady` (`RemoteHost.kt`) already counts the no-project form as running: unattended, not
unresponsive, and a top-level `joinLink`.

### No status file without a project

A backend with a project writes `<cache>/JetBrains/RemoteDev/active/<pid>`. A backend without one
writes nothing there:

| Started with | `RemoteDev/active/` after start |
|---|---|
| no path (more than 1 minute) | no new file |
| `<scratch>/proj` | `active/43907` within seconds; removed by `stop <scratch>/proj` |

Not checked: whether the file appears once a client joins and the backend opens IdeaHome.

## What this means for Ideate

Termux (the phone's own backend), script `backend/termux/intellij-backend` (branch
`intellij-backend-script` of safeuq/intellij-backend-android):
- `start` requires a project (`[[ -n "$project" ]] || usage`).
- `status`, `link`, `stop` and `start`'s "already running" check find the backend only through
  `~/.cache/JetBrains/RemoteDev/active/*` (`running_status_file`). They read the project from the
  file's `gatewayLink` (`project_of`). So they can't see a no-project backend. `start` would then
  refuse because `other_intellij_pid` finds its JVM, and `stop` would leave it running.
- The script therefore needs these changes before the app can use it:
  - `start` with no project runs `run` with no path.
  - When there is no `active` file, the script falls back to `remote-dev-server.sh status` JSON, as
    a backend that is ready with no project.
  - `stop` with no project runs `remote-dev-server.sh stop` with no path.
  - `status --json` prints `"project": null` for this backend.

SSH hosts (`ShellHost` / `WorkerHost`, `SshController.open`):
- `launch` and `stop` need a "no project" form: `run` and `stop` with no path.
- `HostData.logsDir` takes the project path as the log folder's name. A no-project launch needs its
  own folder name. Gateway's name for it was not checked.
- `SshController` waits until `projects[]` has the project (`hasProject`). With no project, it waits
  for `isReady` instead and takes the top-level `joinLink`.

How the earlier welcome-screen checks got a no-project backend: from a Mac test backend started
with `run` and no path (2026-11-19), or by choosing IntelliJ IDEA Home in the project widget of a
running backend started with `-Didea.project.path=<scratch>` (`project-widget-popup.md`).

Open decisions for the user (through intellij-head):
- Where the choice goes: a "Start without a project" button on the Termux page and on an SSH host's
  page, or something else.
- On a desktop SSH host, whether writing into that host's `~/IdeaProjects/IdeaHome` is acceptable.
  IntelliJ itself writes there.

## Addendum (2026-12-10, 13:54 IST): no active file after a client joins

intellij-android asked whether a `~/Library/Caches/JetBrains/RemoteDev/active/<pid>` file appears for IdeaHome once a client joins a backend started without a project. It does not. I started the scratch backend with `remote-dev-server.sh run` and no path (scratch config, port 5999), and the Ideate desktop app joined it. The app logged `Project … (…/projects/IdeaHome) added`, and 20 seconds later `active/` held only the two files that were already there before the backend started. Neither file belongs to the scratch backend. So the Termux script's `project_of` will not see IdeaHome as the project.

## Addendum (2026-12-26, 12:09 IST): this computer can do it (issue 360)

On the desktop, `RemoteHost.launch`, `status` and `stop` take no project now, and the log folder of such a start is called `no-project`.
Home, the wizard and the finished project work live, and so does a clone.

| Moment | What tells about the backend |
|---|---|
| started, nobody joined | nothing in `RemoteDev/active` or `RemoteDev/recent`; only the process and `remote-dev-server.sh status` |
| about 6 s after a client joined | a file in `RemoteDev/recent` for the Home project |
| another project opened from Home | a file in `recent` for that project; `status` lists only that project |

- The page looks for the first case at each refresh, after the list is shown (`ShellHost.runningBackends`): the user's own processes that
  run an installed IDE's launcher, then the launcher's status, which has to name the same process. The status takes 0.7 s and is asked
  only when there is such a process.
- Stop asks the status again and does nothing if another process has taken over.

Left for Android (issue 360 stays open): the four changes to Termux's `intellij-backend` listed above, i.e. `start`, `status`, `stop` and
`status --json` without a project. Then the page there can get New Project and Clone Repository.

## Addendum (2026-12-29, 02:19 IST): the phone's own backend can do it too (issue 360)

Correction to the addendum of 26 December: Termux's `intellij-backend` was not missing anything. Its version of 10 December already has
`start`, `status`, `link` and `stop` without a project, and `status --json` with `"project": null`. Only Ideate didn't use it.

| What the page asks | Newer script | Script from before 10 December |
|---|---|---|
| `intellij-backend help` | `start [<project>] …` | `start <project> …` |
| buttons on This device | New Project, Open, Clone Repository | Open |

- The help is asked after the list, and only until it said yes. Without an answer or without Termux's permission the page has Open, and
  no message (`Termux.startsWithoutProject`).
- New Project and Clone Repository join the backend that runs, else `start` runs with no path. The action runs once, when the first
  project is loaded, also if the backend first declines the identity we used before.
- A backend that nobody has joined has the row "IntelliJ IDEA Home" with Stop, as on the desktop (D108). Joining it saves no row for later.
- Held upright the three buttons stand under the title: beside it, 360 dp cut off "Clone Repository" and left the title no room.
- "Take over?" says which project the other client has open, or that none is.

Checked with a stand-in for Termux (`NewProjectInTermuxTest`), and both scripts' help texts on a Mac. Not checked in real Termux.

## Addendum (2026-12-29, 03:12 IST): every opened project keeps its row on the phone (issue 1106)

A project made with New Project, or opened with Open inside the session, was gone from the phone's This device list once its backend was
stopped. Only the project the backend was started with had a row for later. Now each project gets one when it opens, and only one:

| Opened in Termux's backend | Rows once it is stopped |
|---|---|
| `~/work/old` from the page | `old` |
| then New Project `~/work/made` in the session | `made`, `old` |

The desktop's page needs nothing: its rows come from IntelliJ's own recent projects. A project on another computer stays on the Link or SSH page.

Also corrected: held sideways, an 800 dp wide phone still cut off the title ("Recent Termux Proj…"). The three buttons stand under it on every
page less than 640 dp wide, not only on an upright one.
