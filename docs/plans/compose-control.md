# compose-control: the agent window control code in its own repository (row 167)

Written 2026-12-04, 00:52 IST, by the coordinator (intellij-fable).

The user, 2026-12-04: "let's also move out ideate-window to its own repo called 'compose-control' -> it works for any compose app, tbh. VCS it too".

## What moves

Today the code that lets an agent move a pointer, click, type and take pictures inside the app's windows sits in ideate-editor's test sources, `desktop/src/test/kotlin/io/github/safeuq/ideate/client/desktop/`. None of these files imports Ideate code.

| File | Lines | What it is | After the move |
|---|---|---|---|
| `AgentMcpServer.kt` | 391 | `object AgentMcp { fun install(port) }` and the HTTP MCP server with the tools `list_windows`, `screenshot`, `move`, `click`, `drag`, `scroll`, `type`, `press` | compose-control |
| `ComposeWindowInput.kt` | 402 | sends pointer and key events into one Compose window, takes its Skia picture | compose-control |
| `AgentCursorOverlay.kt` | 255 | the drawn agent cursor with its name tag (`AgentCursorLook`) | compose-control |
| `AgentWindowBridge.kt` | 95 | the stdio MCP bridge that reads the port file and forwards over HTTP | compose-control |
| `AgentMain.kt` | 28 | `main` (starts the server, then Ideate's `main`) and `writePortFile` | `writePortFile` moves; `main` stays in ideate-editor |
| `AgentMcpServerTest.kt`, `AgentWindowBridgeTest.kt`, `AgentCursorLookTest.kt`, `ComposeWindowInputTest.kt` | 7 + 6 + 5 + 3 = 21 tests | | compose-control |

Stays in ideate-editor and uses the library: `WindowDriver.kt`, `PopupWindowTest.kt` (both use `ComposeWindowInput`), `AgentMain.kt`'s `main`, and the Gradle tasks `hotRunAgent`, `hotRunAgentAsync`, `agentWindowMcp` in `desktop/build.gradle.kts`.

## The new repository

- Folder: `/Users/safeuq/Files/Projects/Java/JBR/compose-control/`, a git repository of its own, branch `main`. Remote: `https://github.com/safeuq/compose-control.git` (public, like ideate-editor and compose-hot-reload-proxy; the code is already public in ideate-editor).
- Commits: author "Safeuq Mohamed <mohamedsafeuq@gmail.com>", no Claude lines, the same rule as ideate-editor.
- One Gradle project, no modules. `settings.gradle.kts`: `rootProject.name = "compose-control"`. `build.gradle.kts`: `group = "io.github.safeuq"`, plugins `kotlin("jvm")` 2.3.21, `kotlin("plugin.compose")` 2.3.21, `org.jetbrains.compose` 1.12.2, `com.diffplug.spotless` 8.11.0 with `ktfmt().googleStyle()` for `src/**/*.kt` and the Gradle files (the same setup as ideate-editor's root `build.gradle.kts`). Java and Kotlin target 21. The Gradle wrapper is copied from ideate-editor (9.6.0).
- Dependencies: `compileOnly(compose.desktop.currentOs)` (the app brings its own Compose), `implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")`, and for tests `kotlin("test")` and `compose.desktop.currentOs`.
- Package `io.github.safeuq.composecontrol`, sources in `src/main/kotlin/io/github/safeuq/composecontrol/`, tests in `src/test/kotlin/...`. File and class names stay as they are.

Names that change, and nothing else in the code:

| Today | In compose-control |
|---|---|
| package `io.github.safeuq.ideate.client.desktop` | `io.github.safeuq.composecontrol` |
| system property `ideate.agentCursor` (`false` hides the cursor) | `compose.control.cursor` |
| system property `ideate.agent.mcp.port` | `compose.control.port` |
| system property `ideate.agent.mcp.portFile` | `compose.control.portFile` |
| MCP `serverInfo` name `"ideate-window"` (`AgentMcpServer.kt` line 135) | `"compose-control"` |
| error text "No Ideate window is open" (and the two tests that check it) | "No Compose window is open" |
| KDoc that names `./gradlew :desktop:…` tasks or `docs/client.md` | says what the app must do instead |

One new function, so that another app needs one line: `AgentMcp.installFromProperties(): Int` in `AgentMcpServer.kt`. It reads `compose.control.port` (any free port when unset), calls `install`, and when `compose.control.portFile` is set calls `writePortFile` with this process's id. `writePortFile` moves here unchanged. One test for it: with the port file property set, the file holds "<port> <process id>".

`README.md` in the new repository: what it is, the eight tools with one example call each, the three properties, how an app turns it on (`AgentMcp.installFromProperties()` before its own `main`), how to run the stdio bridge, and that the server listens on 127.0.0.1 only.

## How ideate-editor uses it

A git submodule at `compose-control/` in the root of ideate-editor, pinned to a commit, and a Gradle included build.

- `settings.gradle.kts`: before `include(...)`, fail fast when the folder is empty, then include it:
  ```kotlin
  check(file("compose-control/settings.gradle.kts").exists()) {
    "compose-control/ is empty; run: git submodule update --init"
  }
  includeBuild("compose-control")
  ```
- `desktop/build.gradle.kts`: `testImplementation("io.github.safeuq:compose-control")` (Gradle swaps in the included build). `testImplementation(libs.kotlinx.serialization.json)` goes if nothing else in the desktop tests needs it. `hotRunAgent` keeps its main class `io.github.safeuq.ideate.client.desktop.AgentMainKt` and passes `-Dcompose.control.port`, `-Dcompose.control.cursor`, `-Dcompose.control.portFile`; the `-P` names (`agentMcpPort`, `agentCursor`, `ideateData`, `jetbrainsConfig`) do not change. `agentWindowMcp` gets main class `io.github.safeuq.composecontrol.AgentWindowBridgeKt` and `compose.control.portFile`.
- `AgentMain.kt` becomes: `AgentMcp.installFromProperties()` then `io.github.safeuq.ideate.client.main(arguments)`.
- The five moved source files and four tests are deleted from ideate-editor; `WindowDriver.kt` and `PopupWindowTest.kt` get one import each.
- Nothing changes for the people and sessions that use it: the MCP entry `ideate-window` in the Claude configuration still starts `:desktop:agentWindowMcp` through `compose_hot_reload_proxy.py`, and the tool names stay `mcp__ideate-window__*`.

Why a submodule and not something else:

| Way | Why not |
|---|---|
| `includeBuild("../compose-control")` | every session works in a scratch worktree, where `../compose-control` does not exist |
| publish to the local Maven folder | a fresh clone of the public ideate-editor could not build its tests |
| JitPack or Gradle's source dependencies | one depends on an outside service, the other is still marked incubating; neither was tried here |

The cost: after `git worktree add`, and after a pull that moves the pin, run `git submodule update --init` once. The check in `settings.gradle.kts` says so when it is forgotten. A change to the control code is two pushes: compose-control first, then the new pin in ideate-editor.

## Phases

1. **A, the new repository.** Build it in the folder above from ideate-editor's files at origin/main, local commits only. Checks: `./gradlew test spotlessCheck`, 22 tests (21 moved, 1 new), 0 failed. The coordinator reviews, then pushes.
2. **B, ideate-editor.** Needs the remote to exist. In a scratch worktree: add the submodule, make the changes above, append an addendum to `docs/client.md` and `docs/mcp/setup.md`. Checks: whole `:compose:jvmTest`, `:desktop:test` (expected 64 - 21 = 43 in total; say so if it differs), `spotlessCheck` on compose, desktop and android. Live: `:desktop:hotRunAgentAsync` with scratch `-PideateData` and `-PjetbrainsConfig`, then `list_windows` and one `move` through `:desktop:agentWindowMcp`; no picture of the connect page.
3. **C, the client inspector (row 165).** It keeps its own copy of the small HTTP and stdio plumbing for now, because `AgentMcpServer.kt` does not separate plumbing from the Compose tools. Split it out only if a third user appears.

## Not done, on purpose

- The MCP entry keeps the name `ideate-window`. Renaming it changes the user's Claude configuration, the `ideate-ui` agent definition and every brief that names the tools.
- No license file and no published artifact; the user has not asked for either.
- Loading the server into an app through `-javaagent`, with no line of code in the app, was not looked at.

## Addendum (2026-12-04, 00:55 IST): local version control only; one test stays; no submodule

By the coordinator (intellij-fable).

- The user: "No need to create gh repos for now. Local VCS is sufficient". So `compose-control` and `client-inspector` are local git repositories with no remote. The line above that names a GitHub remote does not apply for now.
- A submodule needs a remote, so phase B changes: ideate-editor includes the local folder as a Gradle included build, and the folder's path comes from the Gradle property `composeControl`, set once in the machine's own `~/.gradle/gradle.properties` (for example `composeControl=/Users/safeuq/Files/Projects/Java/JBR/compose-control`). `settings.gradle.kts`:
  ```kotlin
  val composeControl =
    checkNotNull(providers.gradleProperty("composeControl").orNull) {
      "Set composeControl=<path of the compose-control checkout> in ~/.gradle/gradle.properties"
    }
  check(file("$composeControl/settings.gradle.kts").exists()) { "No compose-control at $composeControl" }
  includeBuild(composeControl)
  ```
  Scratch worktrees need no extra step. What is lost: ideate-editor is not pinned to a commit of compose-control, and a clone on another machine cannot build the desktop tests until it has the folder. When a remote exists, the submodule plan above takes over.
- Found by the implementer: the test `press escape in a popup dialog dismisses it` in `ComposeWindowInputTest.kt` uses `WindowPopupHost`, which is Ideate's own code (same package, so no import showed it). That test stays in ideate-editor. compose-control gets 20 moved tests and 1 new one; ideate-editor's `:desktop:test` total after phase B is expected to be 64 - 20 = 44.

## Addendum (2026-12-05, 13:21 IST): the MCP entry `ideate-window` is renamed `compose-control`

The user, 2026-12-05: "Rename it everywhere", "To compose-control". The entry in Claude's MCP settings that was
called `ideate-window` is now `compose-control`, the same name as the repository and as the name the server
reports. Nothing else changed: the same proxy, the same task `:desktop:agentWindowMcp`, the same tools and
arguments, the same `-P` options and port file.

| | Before | Now |
|---|---|---|
| Entry name | `ideate-window` | `compose-control` |
| Tool names in a session | `mcp__ideate-window__click`, … | `mcp__compose-control__click`, … |
| Register once | `claude mcp add ideate-window …` | `claude mcp add compose-control -s local -e JAVA_HOME=<a JBR 25> -e COMPOSE_HOT_RELOAD_TASK=:desktop:agentWindowMcp -- python3 <proxy clone>/compose_hot_reload_proxy.py` |
| Remove | `claude mcp remove ideate-window -s local` | `claude mcp remove compose-control -s local` |
| Inline server in a subagent definition | `ideate-window:` | `compose-control:` |

A session started before the rename keeps the old tool names until it is restarted. Text in this repository written
before this addendum says `ideate-window`; read it as `compose-control`.
