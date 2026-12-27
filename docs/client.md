# Compose client

A native client for IntelliJ's split mode (remote development), written with Compose. It runs on the desktop JVM and, as an Android app, on a phone ([`android-app.md`](android-app.md)); both use the `compose` module, which holds everything but the platform pieces. It connects to a backend and shows IntelliJ's Project tree and an editor with the backend's highlighting that you can type in, in IntelliJ's Islands Dark look ([`intellij-look.md`](intellij-look.md)). How the protocol works: [`split-protocol.md`](split-protocol.md), sections "Connection setup", "Our own client (step 2)" and "Editing (step 4)"; the edit messages in detail: [`edit-protocol.md`](edit-protocol.md).

| Folder | What | Platform |
|---|---|---|
| `compose/src/commonMain/kotlin/…/connection/` | join link, client certificate (BouncyCastle), TLS 1.3, DEFLATE frames, handshake, the rd wire | JVM and Android |
| `compose/src/commonMain/kotlin/…/session/` | rd protocol and the models the editor needs; exposes a `StateFlow<SessionState>` | JVM and Android, with the rd jars |
| `compose/src/commonMain/kotlin/…/ui/` | Project tree, editor, window layout; common Compose APIs only. Fonts, icons and the editor's text input come in through `LocalClientFonts`, `LocalIcons`, `LocalEditorTextInput` | JVM and Android |
| `compose/src/commonMain/kotlin/…/connect/` | the connect screen (Gateway's welcome window), its logic (`ConnectController`), history, the port scan, the folder chooser, and the two windows' content: `ConnectApp` (connections window) and `EditorApp` (editor window). Termux and where history is stored come in through the `Termux` and `StoredText` interfaces | JVM and Android |
| `desktop/` | the JVM launcher: `Main.kt` (no Termux; history in `~/.ideate/`) and `desktop/`: fonts and icons read from the JetBrains Client install, off-screen snapshots | desktop only |
| `android/` | the Android app: activity, `AndroidTermux` (RUN_COMMAND), history in shared preferences, fonts and icons from assets, soft keyboard | Android only |

One Gradle build with three modules (`settings.gradle.kts`):

| Module | Plugin | Depends on |
|---|---|---|
| `:compose` | Kotlin Multiplatform with two targets, `jvm` and `android` (`com.android.kotlin.multiplatform.library`). All code is in `commonMain`, tests in `jvmTest` | JetBrains Compose foundation 1.12.2, BouncyCastle, kotlinx-serialization-json; the protocol jars as `compileOnly` |
| `:desktop` | Kotlin JVM + Compose Desktop (`application`, `run`) | `:compose`, the protocol jars as they are, `compose.desktop.currentOs` |
| `:android` | Android application | `:compose`, the protocol jars patched for ART ([`android-app.md`](android-app.md)) |

How the shared code builds (checked 2026-11-16 with Kotlin 2.3.21, AGP 9.5.1 and 9.3.0):
- `ConnectController` moves session callbacks to the UI thread with `Dispatchers.Main`. Android gets it from `kotlinx-coroutines-android` (through androidx Compose); Compose Desktop doesn't bring `kotlinx-coroutines-swing`, so `:desktop` adds it (1.9.0, the version of coroutines-core). Without it the first port scan failed with `Module with the Main dispatcher is missing`.
- AGP is held at **9.3.0**, the newest version IntelliJ 2026.3's Android support imports. With 9.5.1 the IDE refused the project: "The project is using an incompatible version (AGP 9.5.1) of the Android Gradle plugin. Latest supported version is AGP 9.3.0". AGP 9.3.0 builds `compileSdk = 37` without a warning, and the APK runs as before (emulator, Mac backend, 2026-11-16 18:02 IST). Raise it when the IDE supports a newer one.
- Kotlin's docs say a source set can't be shared between a JVM and an Android target. With only those two targets, though, Gradle prints `compileCommonMainKotlinMetadata SKIPPED` and compiles `commonMain` once per target, each with its full platform API. `java.io.File`, rd and BouncyCastle work in `commonMain`. The IDE may still mark JDK calls there as unresolved.
- The protocol jars are `compileOnly` in `:compose` because each app needs its own copy at run time: the desktop the original Java 25 jars, Android the jars lowered to Java 17 with the `Unsafe` shim.
- On Android, `org.jetbrains.compose.foundation:foundation:1.12.2` resolves to `androidx.compose.foundation:foundation:1.12.1`, so the app still runs on androidx Compose.

## Run

Needs:
- Java 25 or newer, because JetBrains Client's protocol jars are Java 25 class files. IntelliJ's bundled JBR works.
- JetBrains Client **263.7307.200**, the same build as the backend. Gateway downloads it.

Machine-specific paths go in `local.properties` at the repo root (not committed). Gradle and the IDE's sync both read it:

```properties
sdk.dir=/Users/you/Library/Android/sdk
jetbrains.client.lib=/Users/you/Library/Caches/JetBrains/JetBrainsClientDist/JetBrainsClient-263.7307.200-aarch64.sit-…/IntelliJ IDEA.app/Contents/lib
```

`-Pjetbrains.client.lib=…` and the `JETBRAINS_CLIENT_LIB` variable also work; the order is `-P`, then `local.properties`, then the variable. The variable alone is not enough for the IDE: an IDE started from the Dock doesn't see shell variables, and without `sdk.dir` it offers to install an Android SDK although one is there.

```sh
export JAVA_HOME="$HOME/Applications/IntelliJ IDEA.app/Contents/jbr/Contents/Home"
./gradlew :desktop:run                      # opens on the connect screen, like the app
./gradlew :desktop:run --args="'tcp://127.0.0.1:5990#jt=…&fp=…' [/absolute/path/on/the/backend/src/demo/Main.java]"
```

Hot reload ([Compose Hot Reload](https://github.com/JetBrains/compose-hot-reload) 1.3.0) changes the running desktop app without a restart or a new connection:

```sh
./gradlew :desktop:hotRunAsync -PjoinLink='tcp://127.0.0.1:5990#jt=…&fp=…'   # hotRun does the same and waits
# edit a file in :compose or :desktop, then
./gradlew :desktop:hotReloadMain                                              # or the IDE's reload button
```

`hotRun` has no `--args`, so the link goes in the `joinLink` property. It runs on the JetBrains Runtime of `JAVA_HOME` (the build stops if that is not a JBR 25 or newer), not on the JetBrains Client runtime that `:desktop:run` uses. Composables and calls made after the reload use the new code. Code that runs once when the connection opens, such as most of `ClientSession`'s protocol binding, keeps the old behaviour until you reconnect. The app's output goes to `desktop/build/run/main/hotRun.stdout.txt`. `:desktop:hotMcpServer` starts an MCP server for agents that can screenshot the window, read its semantics tree, click by node and trigger a reload.

Without arguments the window opens on the same connect screen as the Android app, with two pages:

| Page | Desktop | Android |
|---|---|---|
| This computer / This phone | open ports 5990 to 5999 on 127.0.0.1; a tap on one asks for its join link | the same, plus Termux: running and recent projects, Open, stop |
| Link | join link and file fields, history grouped by address | the same |

History (client identity per backend, so a used link works again after a restart) is in `~/.ideate/connection-history.json`, in a folder only the user can read; the last typed link and file are in `join-link.txt` and `open-file.txt` next to it. A link argument connects at once, as the app's `joinLink` extra does; the optional second argument opens that file at start, otherwise double-click a file in the tree. On a Mac with Gateway connected to the phone, port 5990 is Gateway's forward to the phone: connecting there takes the phone's backend over. Fonts (JetBrains Mono, Inter) and icons (`intellij.platform.icons.jar`) are read from the same JetBrains Client install. The UI density (compact or normal) follows IntelliJ IDEA's own setting on this computer, read from its `ui.lnf.xml`; `IDEATE_UI_DENSITY=normal` or `compact` overrides it ([`intellij-look.md`](intellij-look.md) section 11).

Debug aids, all off by default:

| Variable | Effect |
|---|---|
| `CLIENT_SNAPSHOT=/tmp/client.png` | renders the window off-screen into that PNG every 3 s (works with a locked or hidden screen) |
| `CLIENT_HIGHLIGHT_DUMP=/tmp/highlights.txt` | writes every highlight of the open file: range, layer, rd model class (`SyntaxHighlighterModel`, `FoldingHighlighterModel`, …), attribute keys, covered text |
| `CLIENT_EDIT_DEBUG=1` | prints every edit request, the backend's answer and whether it matched the local edit (`[edit] …` lines) |

The join link is the one the backend prints, with `0.0.0.0` replaced by its address. The join token in it works for one client only: the history entry (same identity) can use it again, any other client needs a restarted backend. Starting a backend on the Mac without disturbing a running IntelliJ: `split-protocol.md`, "Running a backend on the Mac for client work".

`./gradlew :compose:jvmTest` checks the frame encoding against the bytes in the protocol doc, and the version hashes against numbers recorded from the real client.

Code is formatted with Spotless: ktfmt in Google style (2-space indent, 100 columns) for `src/**/*.kt` and the Gradle scripts, trailing whitespace for `*.md`. `./gradlew spotlessApply` formats, `./gradlew spotlessCheck` fails on unformatted code. Plugin versions are in `gradle/libs.versions.toml`.

## Agent MCP server (2026-11-21)

The Compose Hot Reload MCP (`hotMcpServer`) clicks semantic nodes only. Ideate's backend-painted parts (the Run toolbar, Git windows, backend dialogs and their popups) are one drawn image with no nodes, so an agent needs input at points and hover. `AgentMcpServer.kt` (in `desktop`) is a small MCP server that does that on the running app, using `ComposeWindowInput`: it never moves the user's cursor and never takes keyboard focus.

Setting it up together with the Compose Hot Reload MCP, step by step: [`mcp/setup.md`](mcp/setup.md).

It is off by default. It starts only when the system property `ideate.agent.mcp.port` is set, and it listens on `127.0.0.1` only.

```sh
./gradlew :desktop:hotRunAsync -PjoinLink='tcp://127.0.0.1:5990#jt=…' -PagentMcpPort=5979   # :desktop:run takes -PagentMcpPort too
claude mcp add --transport http ideate-window http://127.0.0.1:5979/mcp
```

It speaks MCP over Streamable HTTP: `POST /mcp` with JSON-RPC 2.0, answered as `application/json`. A notification gets 202, `GET` gets 405, there are no sessions and no SSE. It drives the app's current editor window, or the connect window when no session is open.

Points are in the target window's content dp. `window` is optional: 0 is the main window (default), 1 and up are the popup windows in `popupWindows()` order (see `list_windows`). A popup has its own keyboard target: `press ESCAPE` with `window: 1` closes it, with the default it goes to the main window.

| Tool | Arguments |
|---|---|
| `list_windows` | none: index, kind (main or popup), title, bounds |
| `screenshot` | `window?`: PNG image content; no `window` gives one image per window |
| `move` | `x`, `y`, `window?` |
| `click` | `x`, `y`, `button` (left, right, middle), `count`, `window?` |
| `drag` | `fromX`, `fromY`, `toX`, `toY`, `window?` |
| `scroll` | `x`, `y`, `notches` (positive scrolls down), `window?` |
| `type` | `text`, `window?`: goes to what has Compose focus, so click it first |
| `press` | `key` (an AWT `VK_` name without the prefix: `ENTER`, `ESCAPE`, `F`), `modifiers` (shift, ctrl, alt, meta), `window?` |

A failure (no window, bad index, unknown key) is a tool result with `isError: true` and a plain message, not a protocol error. `AgentMcpServerTest` checks the JSON-RPC handling.

## Driving the desktop UI in tests (2026-11-20)

`desktop/src/test/.../DesktopDriverTest.kt` runs the real IDE screen (`ClientScreen` on a live `ClientSession`)
inside the test JVM with Compose's UI test layer (`compose.uiTest`, `runDesktopComposeUiTest`). It finds nodes
by text or content description, clicks them through Compose's own input, and renders PNGs. It uses no window
and no macOS accessibility, so nothing depends on focus or pixel positions.

```
DRIVER_LINK='tcp://127.0.0.1:5991#jt=…' DRIVER_OUT=/tmp/driver \
  ./gradlew :desktop:test --tests '*DesktopDriverTest*' --rerun-tasks
```

Without `DRIVER_LINK` the test is skipped. Against the Mac test backend on a small Gradle project it connected,
clicked the bar's "Gradle" button, then the toolbar's "Expand All", and wrote `1-connected.png`,
`2-gradle.png`, `3-expanded.png` and `semantics.txt` (every node: text, content description, actions) in
about 14 s. Steps name nodes as the user sees them: stripe buttons by their tool window title, toolbar buttons
by their action's text ("Sync All Gradle Projects"), tree rows by their text.

An icon without a content description can't be found this way; give it one (it also helps screen readers).
Compose Desktop also exposes the same semantics to macOS accessibility (the AX tree), which works for a real
window, but the in-process test is more reliable.

### Driving the real window (`WindowDriver`)

`desktop/src/test/.../WindowDriver.kt` opens the real window, set up as `Main.kt` does (`IdeateLocals`: a `ComposeWindow`, each popup in its own small OS window, fonts, icons), and drives it with synthetic AWT events. The input and screenshot code is `ComposeWindowInput` in the app's own sources (it takes any `java.awt.Window`, nothing Ideate specific); `WindowDriver` adds the Ideate window, `ClientSession` waits and the file output. Unlike `runDesktopComposeUiTest`, popups are real windows, so tests can check where they open. It never moves the user's cursor (no `java.awt.Robot`), never takes keyboard focus (the window is not focusable) and needs no macOS permission, so you can keep working while it runs.

| Variable | Meaning |
|---|---|
| `DRIVER_LINK` | join link of a backend, e.g. `tcp://127.0.0.1:5991#jt=…` (one use only: restart the backend before each run; without it the test is skipped) |
| `DRIVER_OUT` | folder for the screenshots (default `desktop/build/driver`) |

Use a backend port of your own (the self-test used 5991). Coordinates are in the window's content dp; the window is 1200 × 800 at (40, 40). `popupWindows()` lists the open popup windows; pass one as `inside =` to aim a click or key at it. Screenshots come from each window's Skia layer (`screenshot(name)` waits for every window's first frame, then writes `name-0.png` for the window and `name-1.png`, ... for popups) and work with the default Metal renderer, so `SKIKO_RENDER_API` is not needed.

```kotlin
val session = ClientSession(JoinLink.parse(link), initialFile = null)
session.start()
val driver = WindowDriver.open(session)
try {
  driver.waitUntil(description = "the project") { session.state.value.projectName != null }
  driver.click(75, 47) // the Project tool window's title: a menu opens in its own window
  driver.waitUntil(description = "a popup") { driver.popupWindows().isNotEmpty() }
  driver.screenshot("menu")
  driver.dismissPopups()
  driver.type("Q") // goes to whatever has Compose focus, so click it first
} finally {
  driver.close()
  session.stop()
}
```

`WindowDriverTest` is the full example (run, hover the Rerun button and check its tooltip window stays and does not blink, open a menu, click a tool window button, type into an editor):

```
DRIVER_LINK="$(cat link.txt)" DRIVER_OUT=/tmp/driver \
  ./gradlew :desktop:test --rerun --tests '*WindowDriverTest*'
```

Known limits: keys reach an editor only after a click gave it Compose focus (the window never has real focus). Escape and a click outside don't close a popup window, because a popup closes when its window loses real focus; `dismissPopups()` sends that event. A right click on a Project tree row opened no menu in the self-test.

## Addendum (2026-11-25, 11:16 IST): the build downloads JetBrains Client when none is named

`jetbrains.client.lib` is now optional on macOS. Without it, the build downloads JetBrains Client
itself, so a Mac with nothing from JetBrains installed can build the desktop app, the DMG and the
Android APK.

| Case | What `jetbrainsClientLib` becomes |
|---|---|
| `-Pjetbrains.client.lib=…`, `local.properties` or `JETBRAINS_CLIENT_LIB` is set (same order as before) | that folder; nothing is downloaded |
| none is set, on macOS | `~/.gradle/caches/<gradle version>/transforms/<hash>/transformed/jetbrains-client/IntelliJ IDEA.app/Contents/lib` |
| none is set, on Linux or Windows | the build fails at once and says to set `jetbrains.client.lib` |

How it works, in `ideate-gradle/` (an included build with our own Gradle plugins, applied in
`settings.gradle.kts` as `io.github.safeuq.ideate.jetbrains-client`; class
`JetBrainsClientPlugin`). It copies what the IntelliJ Platform Gradle Plugin does for an IDE:

1. An Ivy repository over `https://download.jetbrains.com` with the pattern
   `[organization]/[module]-[revision](-[classifier]).[ext]` and no metadata files.
2. The dependency `idea/code-with-me:JetBrainsClient:<build>:aarch64@sit`, which is the file
   `idea/code-with-me/JetBrainsClient-263.7307.200-aarch64.sit` (924 MB; an Intel Mac gets the one
   without `-aarch64`). `<build>` is `jetbrains.client.build` in `gradle.properties`.
3. An artifact transform, `ExtractJetBrainsClient`, that unpacks it once with `/usr/bin/unzip`
   (2.6 GB). `unzip` and not Gradle's `zipTree`, because the app bundle has symbolic links.

The download happens while Gradle configures the build, the first time only (about 2 minutes here).

Why this package and not another, all for build 263.7307.200:

| Package | Size | Has everything? |
|---|---|---|
| JetBrains Client for macOS (`.sit`) | 924 MB | yes: all 25 jars, the plugins' icons, and the macOS runtime with the fonts, in the layout the build already reads |
| JetBrains Client for Linux (`.tar.gz`) | 921 MB | the jars and icons, but a Linux runtime; the macOS runtime would be 98 MB more |
| IntelliJ IDEA Community (Maven `ideaIC` zip) | 662 MB | no: lacks `intellij.platform.split.protocol.jar` and `intellij.rd.ide.model.generated.jar`, has no runtime, and lacks 24 of the client's plugin folders (JavaScript, CSS, database, Docker and others), so their icons would be missing |
| IntelliJ IDEA Ultimate (Maven `ideaIU` zip) | 1,531 MB | the jars and icons, no runtime |

The 25 jars in the three complete packages are the same bytes as in the installed client (size and
CRC compared through each archive's file list).

Checked with `jetbrains.client.lib` removed from `local.properties`: `./gradlew help` downloaded and
unpacked the client; `:desktop:packageDmg` and `:android:assembleDebug` built; the app copied out of
that DMG drew the component gallery, the same image byte for byte as the one built from the
installed client; `:compose:jvmTest` passed. Not checked: an Intel Mac, and a machine that truly has
no JetBrains software (this Mac has IntelliJ installed, though the build did not read it).

Still needed on the machine: a JDK to run Gradle (a full JDK 25 for the DMG's `jpackage`), the
Android SDK for the APK, and Xcode's command line tools for the DMG.

## Addendum (2026-11-25): no open-port rows

The "This computer / This phone" Connections row no longer scans ports 5990 to 5999 on `127.0.0.1`.
The desktop page stays empty until step 4 of docs/local-backends.md is built. The phone page shows
the projects Termux reports (from `intellij-backend status --json`) and Termux history only. A
backend started by hand is reached with Link.

## Addendum (2026-11-25): This device

The first connection kind is now labelled "This device" on both platforms, in place of "This phone"
(Android) and "This computer" (desktop). Its icon still follows the platform: the phone outline
(`ideate/phone.svg`) on Android, `expui/nodes/desktop.svg` on the desktop. New Termux history
entries are named like `This device · smoke`; entries saved earlier keep their old names, such as
`This phone · smoke`.

## Addendum (2026-11-25): Connecting popup

When a connection starts (a link, a history entry, a Termux project or an SSH project), the connect window stays open and shows the "Connecting to <project>" popup, with Cancel, until the backend accepts the session. Only then does the session become the controller's `session`, so the editor window opens at that point (on Android, EditorActivity opens at that point). If the connection fails first, the error replaces the popup on the connect window ("Couldn't connect: …"), and the window never switches. Cancel stops the waiting session and returns to the plain connect screen without a message. In code, `ConnectController.startSession` keeps the new session in `pending` and watches it for `connectionLost`, like `reconnect` does.

## Addendum (2026-11-25): window title

Where the app draws the title bar itself (macOS windowed mode, Android desktop windowing), the connections window's title strip shows "Ideate", centred, in `JBFont.label()` with `Label.foreground`, like the macOS title of IntelliJ's welcome frame (the Islands themes set no `TitlePane.foreground`). `TitleBarSpacer(title)` in `ui/TitleBar.kt` only draws the text, so the strip still drags the window. In macOS full screen nothing is added. The editor window keeps its main toolbar.

Update (same day): the title now uses the tool window header title's style (`ClientFonts.toolWindowTitle()`: `JBFont.label()` at `ToolWindow.Header`'s font size, semibold, `Label.foreground`), the same style as "Project" in the Project tool window, so it stands out more.

## Addendum (2026-11-25): This device page on the desktop

Connections: on the desktop (macOS and Linux) the **This device** page lists this computer's IDE projects, the same
way the SSH page lists a host's: "Recent Projects" with Open (the folder browser; with several IDEs, Choose IDE and Project first), search, then one
**This device** group. Opening a project uses the backend's link without a port forward; **Running** rows have the
stop square. Windows keeps the old page with "Use SSH or Link." ([`local-backends.md`](local-backends.md)).

## Addendum (2026-11-25): connecting popup text

Update (2026-11-25): the popup reads "Establishing connection / Performing handshake with remote host".

## Addendum (2026-11-25): progress popup wording

Progress popups (all drawn by `StartProgress(title, detail, …)`) name no project, host, utility or script (user's request).

| Where (old text) | Title | Detail |
|---|---|---|
| startSession handshake | Establishing connection | Performing handshake with remote host |
| Termux "Asking Termux for the backend's link…" (step + busy) | Connecting to IDE Backend | Retrieving the link from the IDE Backend |
| Termux "Connecting…" (2 places) | Connecting to IDE Backend | Connecting… |
| Termux "Running intellij-backend start for X; this takes up to 3 minutes" | Connecting to IDE Backend | Initializing the IDE Backend. This can take up to 3 minutes |
| ConnectScreen busy popup | Connecting to IDE Backend | Retrieving the link from the IDE Backend |
| ConnectScreen stopping popup ("Running intellij-backend stop for X") | Stopping IDE Backend | Stopping the IDE Backend |
| SSH openProject initial ("$name on $hostName") | Connecting to IDE Backend | Connecting to the host |
| SSH "Checking for already running IDE Backend" | Connecting to IDE Backend | Checking for a running IDE Backend |
| SSH "Starting the remote IDE Backend" | Connecting to IDE Backend | Starting the IDE Backend |
| SSH "Waiting for the IDE Backend to start" | Connecting to IDE Backend | Waiting for the IDE Backend to start |
| SSH "Performing the SSH port forwarding" | Connecting to IDE Backend | Setting up port forwarding |
| Editor reconnect | No connection to IDE Backend | Trying to reconnect… (attempt N) (unchanged) |
| Editor switching ("Opening Project" / project path) | Opening Project | Reconnecting to the IDE Backend |

The Termux step popups keep `OpeningProgress.project` for Cancel and state; the screen no longer shows it.

## Addendum (2026-11-25): plain error messages

Error popups no longer show script or command names, exit codes or raw command output. Those
details go to the log only (`println`, the same full text as before).

| Where | Before | After |
|---|---|---|
| Termux `status` failed | intellij-backend status failed (exit N): &lt;stderr&gt; | Couldn't get the IDE Backend's status. |
| Termux `status` names no project | intellij-backend status names no project: &lt;stdout&gt; | The IDE Backend didn't name a project. |
| Termux `start` failed | intellij-backend start failed (exit N): &lt;stderr&gt; | Couldn't start the IDE Backend. |
| Termux `stop` failed | intellij-backend stop failed (exit N): &lt;stderr&gt; | Couldn't stop the IDE Backend. |
| SSH host `status` | &lt;host&gt;: remote-dev-server.sh status failed (exit 3): … | Couldn't check for a running IDE Backend. |
| SSH host `run` | &lt;host&gt;: remote-dev-server.sh run failed (exit N): … | Couldn't start the IDE Backend. |
| SSH host `stop` | Couldn't stop &lt;path&gt;: remote-dev-server.sh stop failed (exit N): … | Couldn't stop the IDE Backend. |
| SSH host HOME, uname, RemoteDev folder, host scripts, remove recent | &lt;what&gt; failed (exit N): … | Couldn't read this host's IDE Backends. |
| Folder list (SSH and Termux) | List &lt;path&gt; failed (exit N): … / Can't list &lt;path&gt;: exit N | Can't open the folder &lt;path&gt;. |
| Backend ended during launch | The IDE Backend stopped before it was ready (exit code N):\n&lt;output&gt; | The IDE Backend stopped before it was ready. |
| No IDE on a host | No IDE backend is installed on X. Register one with remote-dev-server.sh registerBackendLocationForGateway. | No IDE Backend is installed on this host. |
| Termux refused the command | Termux couldn't run the command: &lt;errmsg&gt; | Couldn't run the IDE Backend command. |
| Agent bridge without ssh-agent | … can't reach ssh-agent (run `intellij-backend ssh-agent start`) | … can't reach ssh-agent |

`ShellHost.checked(result, what, shown)` logs `what`, the exit code and the output, and throws
`RemoteHostException(shown)`. SSH-page errors no longer start with `<host>: `; the log keeps the
host.

## Addendum (2026-11-30): keyboard focus at start (row 46)

On a freshly opened client nothing had the focus, so no key event reached the root's `onPreviewKeyEvent` in `ClientScreen` and ⌘O (Go to Class) did nothing until something was clicked. The root box now has `.focusRequester(rootFocus).focusable()` after its key modifiers (a key modifier sees events only for focused nodes below it in the chain), and `LaunchedEffect(Unit)` asks for the focus once when the screen first shows. A focusable box opens no soft keyboard on Android. A click on the editor or the tree moves the focus there as before. Seen live: ⌘O before any click opens Search Everywhere on Classes; typing in the editor and arrows in the Project tree still work.

## Addendum 2026-11-30: the agent MCP server moved to the test sources

The agent MCP server is a test tool, so the shipped app no longer contains it. `AgentMcpServer.kt` and `ComposeWindowInput.kt` moved from `desktop/src/main/…/client/desktop/` to `desktop/src/test/…/client/desktop/` (same package), and `Main.kt` no longer has any hook for it. A new test-source file, `AgentMain.kt`, starts the server and then calls the app's own `main`. The server finds the window by itself: it listens for AWT window events and drives the last main window (a `Frame`) that opened, so the connect screen and the editor still hand over as before, and popups (dialogs) are never picked.

To run the app with the server, use the new `hotRunAgent` task:

```sh
./gradlew :desktop:hotRunAgentAsync -PjoinLink='tcp://127.0.0.1:5990#jt=…'
```

| Command | Agent MCP server |
|---|---|
| `hotRunAgentAsync -PjoinLink='…'` | on, port 5979 |
| `hotRunAgentAsync -PjoinLink='…' -PagentMcpPort=5978` | on, port 5978 |
| `hotRunAsync -PjoinLink='…' -PagentMcpPort=5979` | off (the flag does nothing now) |
| `:desktop:run -PagentMcpPort=5979` | off (the flag does nothing now) |

`hotRunAgent` uses the same main compilation as `hotRun`, so hot reload and `hotMcpServer` work the same. `kotlinx-serialization-json` is now a test-only dependency of `:desktop`.

## Addendum (2026-11-30, 19:46 IST): agent MCP port file and the stdio bridge

The app started by `hotRunAgentAsync` no longer listens on a fixed port. It takes any free port and writes that port, just the number, into `desktop/build/run/main/agent-mcp.port`, for example `51874`. The file is deleted when the app exits. The path is set once in `desktop/build.gradle.kts` and handed to the app and to the bridge as the system property `ideate.agent.mcp.portFile`; it is not written anywhere else.

`./gradlew :desktop:agentWindowMcp` is a stdio MCP server (`AgentWindowBridge.kt`, test sources). It answers `initialize` and `tools/list` itself, so the tool list is there before the app starts. For every `tools/call` it reads the port file again and forwards the call to `http://127.0.0.1:<port>/mcp`. With no port file, or a stale one from an app that stopped, the call returns a tool error: "The Ideate app isn't running in this worktree; start it with ./gradlew :desktop:hotRunAgentAsync". This copies how Compose Hot Reload's `hotMcpServer` finds the app through `main.pid`.

The fixed registration of `ideate-window` at `http://127.0.0.1:5979/mcp` is replaced by a second copy of the compose-hot-reload proxy:

| Step | Example |
|---|---|
| Register once | `claude mcp add ideate-window -s local -e JAVA_HOME=<a JBR 25> -e COMPOSE_HOT_RELOAD_TASK=:desktop:agentWindowMcp -- python3 <proxy clone>/compose_hot_reload_proxy.py` (proxy a3a2b60 or newer: it keeps this registration's tool list apart from compose-ui's) |
| Point it at a worktree | `use_project {"path": "<worktree>"}` (the task defaults to the one it was registered with) |
| Start the app | `./gradlew :desktop:hotRunAgentAsync -PjoinLink='<join link>'` |

Two apps in two worktrees no longer collide: each writes its own port file. `-PagentMcpPort=5979` still pins the port for anyone still using the old URL.

## Addendum (2026-11-30, 19:52 IST): the port file also names the app's process

`agent-mcp.port` now holds the port and the app's process id, for example `51874 98323`. A `kill -9` skips the delete on exit, so the file can stay behind; if another worktree's app later gets the same free port, the bridge would have sent clicks to that app. The bridge now checks that the process still exists before forwarding, and answers "The Ideate app isn't running in this worktree" when it doesn't. Each forwarded call also has a 30-second limit: an app whose window is stuck gets the tool error "The Ideate app didn't answer within 30 seconds" instead of stopping the bridge for every later call. Both points came from intellij-fable's review of 9da87d9.

## Addendum (2026-12-01, 01:25 IST): `:desktop:run -PjoinLink` (row 56)

`./gradlew :desktop:run -PjoinLink='tcp://…'` now hands the link to the app as its first argument, the same as `hotRun` and `--args`. Before, `run` had no such property, so the app opened on the connect page.

The property is added in a `doFirst`, because the Compose plugin sets `run`'s args (`application.args`, which are empty) after `desktop/build.gradle.kts` configures the task. If `--args` is given as well, `--args` wins.

Checked live on an own backend on port 5994. The app's command line ended in `MainKt tcp://127.0.0.1:5994#jt=…`, and the backend logged the new client's editor.

The note in the agent MCP section, "`:desktop:run` takes `-PagentMcpPort` too", is out of date: the agent MCP now starts only with `hotRunAgent` and `hotRunAgentAsync` (see the table further down).

## Addendum (2026-12-01, 09:42 IST): agent cursor and click ripple

The agent MCP server (`ideate-window`) now shows where the agent acts, the way cmux-cua's agent cursor does, without moving the real pointer. `AgentCursorOverlay.kt` (desktop test sources) opens one transparent, undecorated, non-focusable window per target window (`Window.Type.POPUP`, owned by the target, created on the first action there, following its bounds and closed with it). It paints with Java2D:

| What | Look | Timing |
|---|---|---|
| Cursor | cyan arrow (`#00FFFF`, 85 % opacity) with a dark outline, about 12 × 18 pt | stays at the last point |
| Glide (`click`) | the arrow moves from its old point to the new one, eased out | 200 ms; `click` waits for it, then sends the events |
| Ripple (`click`) | a ring growing from 4 to 24 pt across and fading out; orange for a right click | 350 ms; a double click gives two, 120 ms apart |
| `drag` | the arrow follows the ten drag steps | 15 ms a step, 150 ms in all |
| `move`, `scroll`, `type` | the arrow jumps to the point (`type`: stays where it was) | none |

The first action in a window puts the cursor there without a glide.

- The overlay never shows in `screenshot`: those come from each window's Skia layer. `screenshot` with `cursor: true` draws the arrow (no ripple) into each picture at the last point acted on in that window, scaled by the picture's pixels per point.
- Off switch: `./gradlew :desktop:hotRunAgentAsync -PagentCursor=false` passes `-Dideate.agentCursor=false` and nothing is drawn. On by default.
- The agent's own events go straight to components (`dispatchEvent`), so the overlay never gets in their way. For the real pointer, macOS AWT has no client property to make a window ignore mouse events (`CPlatformWindow` has none; `setIgnoresMouseEvents:` exists only inside the native library); fully transparent pixels of a non-opaque window let clicks through, so only the arrow's own pixels can catch a real click.
- Popup routing: a popup window shown after the overlay stacks above it (always-on-top did not change that), so when the point acted on (in any window) falls inside a showing popup's bounds, the cursor, glide and ripple are drawn in that popup's overlay at the point converted to its coordinates, and the other overlay hides its cursor; the glide starts from the last screen point. After a click, a timer watches for up to 1.5 s (without blocking `click`) for a popup that opens under the point, such as a right-click menu after its backend round trip, and moves the cursor and a fresh ripple onto it. The events still go to the window the tool names.

## Addendum (2026-12-01, 09:49 IST): agent cursor hides when idle

As cmux removes its cursor after an idle time, each agent cursor overlay is hidden (`setVisible(false)`, so it takes no real clicks at all) 10 s after the last agent action in its window (`AgentCursorLook.IDLE_HIDE_MILLIS`, one `javax.swing.Timer` per overlay, restarted on every action); the next action shows it again at its last point and glides from there as usual.

## Addendum (2026-12-01, 09:54 IST): test runs keep their own data folders (row 111)

The app reads and writes two kinds of user data: its own folder (laf.xml, keymap.xml,
connection-history.json, join-link.txt, open-editors.json, ssh-hosts.json, known_hosts, secrets/
and more), and JetBrains Client's per-project workspace files. Two system properties choose where
they go:

| Property | Plain run (`run`, the released app) | Agent runs (`hotRunAgent`, `hotRunAgentAsync`) | Override |
|---|---|---|---|
| `ideate.data` | unset, so `~/.ideate` | `desktop/build/agent-data` | `-PideateData=<folder>` |
| `ideate.jetbrains.config` | unset, so the newest `~/Library/Application Support/JetBrains/<product>` | `desktop/build/agent-jetbrains-config` | `-PjetbrainsConfig=<folder>` |

The agent tasks create both folders when they start. `run`, `hotRun`, `hotRunAsync` and the packaging
tasks set neither property, so the user's own app behaves as before.

Rule: no test run switches theme or keymap or writes into the user's `~/.ideate` or JetBrains
folders.

What can't be undone: earlier test runs, before this change, may have left join links (tokens for
backends that are now stopped) and connection history entries in `~/.ideate`. The user looks at
that folder; nobody else opens it.

## Addendum (2026-12-01, 09:59 IST): no glide onto the same point

After the cursor came in (row 108), a `click` always waited for its 200 ms glide. So two `click` calls about 150 ms apart at the same point, the agents' way of double-clicking, came about 350 ms apart and opened nothing: a Project tree double click only selected the file. A click on the point the cursor is already at now skips the glide and the wait. `click` with `count: 2` was never affected.

## Addendum (2026-12-01, 10:03 IST): a fresh agent data folder needs a fresh backend (row 111)

Found by intellij-android at 10:00. A hotRunAgent run with row 111's defaults starts with an empty `build/agent-data`, so Ideate presents itself to the backend as a new client. A backend that another client (with another data folder) has already joined keeps that client's seat, and refuses the new one with "Backend refused the connection: USER_DECLINED". JetBrains Client behaves the same way.

So a test run joins a backend that was started fresh for it, or one only that worktree's data folder has joined. For example, restart the backend with `backend.sh` before each run. Don't point `-PideateData` at the user's ~/.ideate to get around it.

Also seen: `build/agent-jetbrains-config` exists only once the app first saves a layout. A run that never gets past the connect page leaves it missing, which is harmless.

## Addendum (2026-12-01, 10:04 IST): agent click on a cascading submenu item (row 108)

- **Seen:** with the agent cursor on, `click` on a cascade item (Project's ⋮ → Resize → Stretch to Right) closed the cascade and did nothing; with `-PagentCursor=false` it worked.
- **Cause:** `click` drew the cursor first and sent the events after it: it created or showed the overlay window over the menu, then waited 200 ms for the glide, and only then sent move, press and release. Logging every AWT mouse event in a live run showed that the agent's own events are the only ones the menus get when the real pointer is away from them, and the click then works either way; so the extra window and the 200 ms gap were the only differences, and they let the OS move the menu's hover (with the real pointer over the menus) before the press. Not seen directly here, since the live check may not move the real pointer.
- **Fix (ComposeWindowInput.kt):** `click` and `move` send their events first and draw the cursor afterwards, as a picture of what happened: no wait at all, the glide plays after the press and the ripple starts when the glide ends. `showPointer` skips windows the click already closed. Two `click` calls at one point still make a double click.
- **Checked live (port 5999):** Stretch to Right widened Project 860 → 978 px with both menus closed; a right-click still opens the menu (the overlay above a popup is not in agent screenshots, so it was not seen); two `click` calls on notes-b.txt opened it.

## Addendum (2026-12-01, 16:05 IST): the app's log file (row 115)

The desktop app now writes everything it prints (System.out and System.err) to a log file as well as
to the console, so a packaged Ideate.app, whose console goes nowhere, still leaves a log for bug
reports. The code is `desktop/src/main/kotlin/io/github/safeuq/ideate/client/desktop/LogFile.kt`,
installed as the first step of `main` in Main.kt.

| Run | `ideate.data` | Log file |
|---|---|---|
| Packaged app on macOS | not set | `~/Library/Logs/Ideate/ideate.log` |
| Packaged app elsewhere | not set | `~/.ideate/logs/ideate.log` |
| Agent and test runs (row 111) | `-Dideate.data=/tmp/r115-data` | `/tmp/r115-data/logs/ideate.log` |

- Rolling, as JetBrains Client's idea.log (JulLogger.LOG_FILE_SIZE_LIMIT and LOG_FILE_COUNT): when the
  file reaches 10,000,000 bytes, `ideate.log` becomes `ideate.1.log`, `ideate.1.log` becomes
  `ideate.2.log` and so on up to `ideate.12.log`; the oldest is dropped. The size is also checked at start.
- Each start writes a first line with the time, the version and the data folder, e.g.
  `2026-12-01T16:04:18.217+05:30[Asia/Kolkata] Ideate 1.0.0 starts; data folder /tmp/r115-data`.
  The version is jpackage's `jpackage.app-version` (always `1.0.0`, see `jpackageVersion`; the real
  DMG version is only in Info.plist), or `dev` in a Gradle run.
- Join links never reach the file: per line, a `#name=` fragment and the non-spaces after it
  become `#<token>` (`tcp://127.0.0.1:5999#jt=abc&fp=def` → `tcp://127.0.0.1:5999#<token>`). Ids
  such as `text-editor#29` or `frames up to #12` stay. The console is not masked.
- Uncaught exceptions print their stack trace into the file; a handler set before is still called.
- To read it: `tail -f ~/Library/Logs/Ideate/ideate.log`, or open it in Console.app (Log Reports).
- To start the packaged app with a scratch data folder (the launcher passes no `-D` from `open`):
  `JAVA_TOOL_OPTIONS="-Dideate.data=<folder> -Dideate.jetbrains.config=<folder>/jb" Ideate.app/Contents/MacOS/Ideate '<join link>'`.

## Addendum (2026-12-02, 02:47 IST): cascade menus and double click under the agent cursor (rows 108, 117)

### Row 108: a cascade submenu closed by itself

The steps: open ⋮ on the Project tool window, open Move To (the cascade), wait W with one
`list_windows` call in the gap, then check whether the cascade is still there. "Fast" means Move To
was clicked about 150 ms after ⋮. "Slow" means it was clicked in a separate turn, seconds later.
Temporary logging (since removed) recorded overlay show and hide events, the popup watch, and
every window open, close and focus event.

| Variant | Fast, W ≈ 0.5–3 s | Slow, W ≈ 3 s | Slow, W ≈ 12 s |
|---|---|---|---|
| (a) origin/main | closed 3/3 (at 0.2–0.3 s) | kept 2/2 | closed 2/2 (at 7.1 s and 9.8 s) |
| (d) cursor off (no overlay window at all) | closed 1/1 (at 0.23 s) | kept 1/1 | closed 1/1 (at 12.2 s) |

Variants (b) (popup watch off) and (c) (idle hide off) were not run. Variant (d) still closed with
no overlay window and no timer at all, so neither the overlay nor its timers is the cause.

What the logs showed:

- Overlay ruled out: in (d), `showPointer` returns null, so no `AgentCursorOverlay` exists, and the
  cascade still closed. In (a), the idle hide of the menu's overlay came 185 ms *after* one close.
- WindowPopupHost focus handling ruled out: every close looked like a focus move (the cascade's
  `WINDOW_LOST_FOCUS` with opposite = parent menu, the parent's `WINDOW_GAINED_FOCUS`, then
  `WINDOW_CLOSED`). But with a change that kept the submenu on focus loss to a parent, it still
  closed, 19 s after it opened. Tracing showed that neither the cascade's `windowLostFocus` nor
  its `onDismissRequest` ran. The window was disposed by composition first, and the focus move was
  only the effect (`onDispose` calls `owner.toFront()` on the parent). That change was dropped.

**Cause.** `Menu` remembered the open submenu as `child: SubMenu?` and showed it while
`child == entry`. `SubMenu` is a data class whose `MenuItem`s hold `onClick` lambdas, and callers
build their entries in composition (the ⋮ menu, `DropDownMenu`). So any recomposition of the caller
(an analysis tick, the active tool window changing) made new lambdas, `child != entry`, and the
cascade left the composition. The 0.2–19 s spread is just when the next unrelated recomposition
happened. A real mouse user hits this too: any recomposition closes an open cascade. It was not
checked with the system mouse.

**Fix.** `Menu` keys the open submenu by its row index and label (`Pair<Int, String>`), not by
equality (compose/.../ui/component/Menu.kt). Two submenus with the same label stay apart.

**Test.** `PopupWindowTest.cascadeSubmenuSurvivesRebuiltEntries` builds a real `ComposeWindow`
with a cascade `Menu` holding two same-label submenus whose items carry a lambda. It clicks the
first one, makes the caller recompose, and asserts that the submenu window is still showing and
that only one is open. Without the fix it fails: "rebuilt entries closed the submenu".

**After the fix** (fast clicks, then `list_windows` at once and again after 12 s): with the cursor
on, kept 3/3 at both checks; with the cursor off, kept 3/3 at both checks.

Checked live after the fix:

- Closing the parent (Escape in it) closes the cascade too, so no cascade is left behind.
- Resting on another parent row (Resize) switches the cascade.
- A click on a cascade item closes everything. The ⋮ menu has no plain item of its own to click.
- Escape in the cascade closes only the cascade, as in IntelliJ.
- Known difference: Left in a local `Menu` cascade does nothing. IntelliJ (and
  `BackendPopupView`) close the submenu on Left.

Same pattern elsewhere:

- `BackendPopupView` matches the open submenu with `submenu?.first === row`. Its rows are session
  state from the backend and are not rebuilt by recomposition, so this is fine.
- Its keyboard selection is an index (`list.selected`), so this is fine.
- In phone mode, `Menu`'s `path` keeps `SubMenu` objects. It never compares them, so it cannot
  close a menu. After a rebuild it shows the entries from when the submenu was opened.

### Row 117: `click` with `count: 2` did not open a file

`ComposeWindowInput.click` sent the two press/release/click sets back to back on the event
thread, so both carried the same `System.currentTimeMillis()`. Compose's `detectTapGestures` does
not count a second press within `doubleTapMinTimeMillis` (40 ms, from Compose's default
`ViewConfiguration`) of the first release as a double tap, so the tree saw two single taps. The
fix makes `click` wait `AgentCursorLook.DOUBLE_CLICK_GAP_MILLIS` (120 ms, the ripple gap) between
the sets, off the event thread. That is longer than 40 ms and well under the 300 ms double-tap
timeout, and the events' timestamps move apart by the same gap.

**Test.** `ComposeWindowInputTest` opens a `ComposeWindow` with
`detectTapGestures(onDoubleTap = …)`, sends `click(count = 2)` and expects exactly one double tap.
It fails without the fix. Live: `click` with count 2 on Main in the Project tree opened Main.java
3/3.

## Addendum (2026-12-02, 03:10 IST): Left and Right in a cascade menu

IntelliJ (intellij-community 263.7307.200, platform/platform-impl/src/com/intellij/ui/popup/):

| Key | Source | What it does |
|---|---|---|
| Left | list/ListPopupImpl.java:356-372, 428-430 | `isClosableByLeftArrow()` is true for a popup with a parent, so Left calls `goBack()` |
| Left | WizardPopup.java:184-196, 216-222 | `goBack()` calls `myParent.disposeChildren()`: the submenu closes; the parent keeps its list selection on the submenu row |
| Right | list/ListPopupImpl.java:344-354, 582-584 | `handleRightKeyPressed` is `handleSelect(false)`: opens the selected row's submenu, chooses nothing |
| (show) | list/ListPopupImpl.java:212-223, 267 | a new list popup selects its first selectable row (`selectFirstSelectableItem`) |

Ideate's local `Menu` (compose/.../ui/component/Menu.kt) had no keys at all: Left and Right did nothing in a ⋮ → Move To cascade (the difference noted under row 108). Now each `Menu` keeps a keyboard selection (a row index; the pointer moves it too) and takes the keys in an `onPreviewKeyEvent` on its focusable column: Up/Down move it, Enter chooses, Right opens the selected submenu (cascade or in place), Left closes the cascade through the new `back` parameter (the parent sets its `child` to null) or drops the in-place submenu. The parent's selection stays on the submenu row, and it asks for focus again when its cascade closes, so a second Right opens the same submenu. A cascade selects its first row when it shows; the root menu starts with none, as before.

Test: `PopupWindowTest.leftClosesCascadeAndRightReopensIt` clicks Move To, presses Left in the cascade (asserts the cascade window is gone and the menu is still showing), presses Right in the menu (a cascade opens again), then Enter (the first item, "Left", is chosen). Without the fix it fails with "Left left the submenu open". BackendPopupView's own Left (backend submenus) is unchanged.

## Addendum (2026-12-02, 03:43 IST): focus after a menu closes (row 124)

**Was it 3c9ec7c?** No. The new test `PopupWindowTest.escapeGivesTheKeysBackToTheField` (a focused text field, a clickable button that opens a `Menu` in `AppPopup`) fails the same way on `3c9ec7c~1` and on origin/main (f8c6677): "typed keys did not reach the field, expected x but was empty". The menu's own `focusable()` is not the cause.

**The cause.** Compose's `Modifier.clickable` takes the focus on a mouse press. Clicking "Current File" moved the focus from the editor to the button before the menu opened; when the menu window closed, AWT gave the main window its focus back and Compose put it on the button, which had it last. The same test passes once the button has `focusProperties { canFocus = false }`.

**What IntelliJ does** (intellij-community 263.7307.200):
- `ActionButton.java:170-171`: `// Button should be focusable if screen reader is active` / `setFocusable(ScreenReader.isActive());`. A toolbar button never takes the focus, so the editor keeps it while a popup opens from the toolbar.
- `AbstractPopup.java` has no `FocusTrackback` any more (no match in platform/); `dispose()` (line 2219) only runs `myFinalRunnable` after `getFocusManager().doWhenFocusSettlesDown(...)`. The focus goes back because the popup is a separate window: AWT returns the frame's focus to its most recent focus owner, the editor.

**The fix.**
- Ideate's toolbar-style buttons are not focusable, as ActionButton: `IconButton` (tool window ⋮ and every icon button), `ToolbarDropdown` (run selector, project widget), stripe buttons, the tool window title's views dropdown and the toolbar overflow strip (ToolWindows.kt), the status bar widgets, task buttons and progress panel (StatusBar.kt), and the inspections widget. Chosen over remembering and restoring the focus owner in `Menu`: by the time the menu shows the click has already moved the focus to the button, so there is nothing right to restore; and it is what IntelliJ does.
- Status bar widgets and the project widget open backend popups (`BackendPopups`), drawn in the main window, which take the focus with `requestFocus`; when they close the focused node is gone and Compose focuses nothing. `ClientScreen` now notes (in a `SideEffect`, before the popup's focus request) whether the editor had the keys when a backend popup appeared, and asks for the editor focus (`editorFocusRequests++`) when the last one closes. No automated test for this part yet; checked live below.

**Tests.** `PopupWindowTest.escapeGivesTheKeysBackToTheField` and `choosingGivesTheKeysBackToTheField` (an `IconButton` opens the menu; Escape or a click on the item; then "x" must reach the field). Both fail without the `IconButton` change ("expected x but was empty") and pass with it. The brief's full command: 495 total, 491 passed, 4 skipped, 0 failed.

**Live** (vcs-demo, Main.java, a click on line 8, then the menu, then one typed character, then ⌘Z):

| Menu | Close way | Keys back to the editor |
|---|---|---|
| Run selector (Current File ▾) | Escape | yes |
| Run selector | choosing "Current File" | yes |
| Project tool window ⋮ (Options) | Escape | yes |
| Status bar LF (backend popup) | Escape | no before the ClientScreen change, yes after |
| Project widget (vcs-demo ▾, backend popup) | Escape | yes |
| Editor context menu | Escape | yes |

Not checked: choosing in the ⋮ menu and in the status bar lists (the items change settings or the file).

**Row 124 (b), the empty 180×12 menu window after a right click:** not reproduced in 5 right clicks in Main.java (with and without a word selected by a double click), each followed by Escape or a click away; after each, `list_windows` showed only the main window (the intention bulb's 16×16 popup is the only other window seen). Left open in the row.

## Addendum (2026-12-02, 04:31 IST): header click, terminal focus and connect page buttons (rows 130-132)

dd605fd (row 124) made the icon buttons unable to take focus, as IntelliJ's ActionButton is. That broke three things.

**Row 131: a header click no longer activated the tool window.** In Ideate a tool window becomes active only when focus moves into it, and the header's title and buttons no longer take the focus. IntelliJ activates the window on a header click itself. platform-impl `toolWindow/ToolWindowHeader.kt`, around line 206 (westPanel `mouseClicked`):

    toolWindow.fireActivated(ToolWindowEventSource.ToolWindowHeader)

and around line 228 (header `mouseReleased`, when it is not a close click):

    toolWindow.fireActivated(ToolWindowEventSource.ToolWindowHeader)
    val decorator = InternalDecoratorImpl.findNearestDecorator(this@ToolWindowHeader)
    decorator?.requestContentFocus()

Fix: `ToolWindowPanel` has a new `onHeaderPress` parameter. It is called on every press in the header, buttons included: an Initial-pass `awaitFirstDown(requireUnconsumed = false)` that consumes nothing, so the buttons still get their clicks. ClientScreen passes `{ focusRequest = window.id }`, which focuses the window's content and so makes it active. The buttons still can't take the focus.

**Row 132: the editor took the keys back from the terminal.** The row 124 effect gave the editor the focus whenever the last backend popup closed. The decision is now `focusBackToEditor(editorHadKeys, popupStillShown, somethingFocused)`. The root reports `focusInScreen = hasFocus && !isFocused`, and a Lux dialog that is showing also counts as something focused.

A live run showed that this alone was not enough. With the LF popup open, a click on the terminal still left the keys with the editor. Logging showed the cause (cause A in the diagnosis): the terminal never received the press. With no popup open, the same click gave the terminal down, tap and focus within 1 ms. With the popup open, there was no down and no tap, and the effect then saw `focusInScreen=false` and gave the keys to the editor.

The press was taken by `BackendPopups`' full-window `clickable` layer, which cancelled the popup and consumed the press. IntelliJ's PopupDispatcher.dispatchMouseEvent (platform-impl `ui/popup/PopupDispatcher.java` 72-106) cancels the popup on an outside MOUSE_PRESSED and returns false, so the press goes on to the component under it.

Fix (`PopupLayer` in BackendPopupView.kt): when the popup has `cancelOnClickOutside`, the layer is an empty sibling whose `PointerInputModifierNode` calls the cancel on a Main-pass press, consumes nothing, and returns `sharePointerInputWithSiblings() = true`. The popup sits in its own holder above the layer.

The popup can't simply be placed inside the sharing layer. Compose asks the child it hit whether it shares (`InnerNodeCoordinator` checks `child.outerCoordinator.shouldSharePointerInputWithSiblings()`), so a press inside the popup would then also reach the screen. A popup without `cancelOnClickOutside` keeps the old blocking layer.

**Row 130: the connect pages' icon buttons could not be reached with Tab.** IconButton has a new `focusable` parameter, false by default. When it is focusable and focused, the button shows a 2 dp `Islands.focusBorder` ring. It is set on the connect pages (`RowIconButton`: Open Project, Host Settings, Stop, More) and on the folder chooser's Home, Refresh and Show hidden.

**Tests.** Each fails without its fix:

- `HeaderAndIconButtonFocusTest`: a press on the header title and on a header button makes the window active, and Tab reaches a focusable IconButton.
- `FocusBackToEditorTest`: the focusBackToEditor rule.
- `PopupLayerTest`: an outside press cancels the popup and reaches the screen; a press inside the popup and a press under a modal popup do neither.

Totals on 8c55980, as total / passed / skipped / failed: `:compose:jvmTest` 506 / 502 / 4 / 0, and `:desktop:test` 57 / 42 / 15 / 0.

**Live check** (vcs-demo backend on 5999, agent MCP):

| Check | Expected | Seen |
|---|---|---|
| Click the Project title, then the Collapse All button, with the editor focused before each | Project becomes active | "Active tool window: Project" each time |
| LF popup open, click into the Terminal | The popup closes and the terminal has the keys | "Backend popup 1 cancelled", then "Active tool window: Terminal"; typed `echo r132` went to the terminal prompt |
| From the editor, open the LF popup and press Escape | The editor gets the keys back | The editor node is focused |
| Run widget menu, Edit Configurations…, then Cancel | The focus goes back to where it was | The Lux dialog "Run/Debug Configurations" opened inside the window; after Cancel the editor is focused again, as IntelliJ's dialog focus restore would do. This menu is Ideate's own, not a backend popup. |
| Connect page (This device), click Search, then Tab | An icon button takes the focus | "Open Project" is `focused: true` in the semantic tree |
| Project ⋮ menu: Down, Up, Down | The selection wraps at both ends | View Mode, then Resize, then View Mode |
| Enter on a disabled row | Nothing runs | Not reachable: the keys and hover both skip the disabled View Mode rows, so Enter can't land on one |
| Right on View Mode, then Left; hover over Move To, then Left | The cascade opens and closes | Opens and closes both times |

## Addendum (2026-12-02, 06:02 IST): a stopped backend no longer switches projects (row 144)

With two projects open on one backend, stopping the backend ends every project's lifetime. The shown
project's `solutionLifetime.onTermination` in `ClientSession.bindSolution` took that for a user closing
the project and switched to the other one, and `ConnectController.sessionFor` then built a
`ClientSession` on the dead connection: `IllegalStateException: Lifetime ... can't add termination
action` on AWT-EventQueue. Now `projectAfterShownClosed` switches only while the connection's lifetime
and the session's lifetime are alive (rd marks a parent not alive before it ends its children, and the
connection's lifetime is the protocol's, the parent of every solution lifetime), and `sessionFor`
returns null with one log line when the first session's connection is closed. Test:
`ShownProjectClosedTest`.

## Addendum (2026-12-02, 07:11 IST): library tabs reopen by their VFS URL (row 149)

The backend's `findFile` (`BackendVirtualFileSystemHost.bindToModel`) looks `RdFindFileParams.path` up on the local file system only (`StandardFileSystems.local().findFileByPath`). A JDK class tab saved as `/…/25.0.5.0+8-tem!/java.base/java/lang/String.class` was therefore not found at connect, logged "Backend has no file …" and dropped from the saved tabs. `RdFindFileParams.id` also takes `RdFileIdOld(protocol, path)`, which the backend resolves through `VirtualFileManager.getFileSystem(protocol).findFileByPath(path)`, so any file system works.

| Tab | Saved `<entry>` | findFile on reopen |
| --- | --- | --- |
| `/p/src/demo/Main.java` | `file="cwm:///p/src/demo/Main.java"` | `RdFindFileParams(null, "/p/src/demo/Main.java")` |
| JDK `String.class` | `file="cwm:///jdk!/java.base/java/lang/String.class" ideate-url="jrt:///jdk!/java.base/java/lang/String.class"` | `RdFindFileParams(RdFileIdOld("jrt", "/jdk!/java.base/java/lang/String.class"), null)` |

The URL comes from the findFile result's `properties.protocol` (`vfsUrl`, null for `file`). An entry without `ideate-url` (saved before this, or rewritten by JetBrains Client) is looked up by path as before. `RequestCompositeQuery` gets the same URL instead of `file://<path>`.

## Addendum (2026-12-02, 18:25 IST): agent cursor is a rounded pointer with a name tag, a colour and tick ripples

The user picked the look from six cursors and six ripples (page https://claude.ai/artifact/P9oYhzauspr2dV6UEwR5gF: cursor C3, ripple R5) and asked for the tag's text and the colour to come from the caller. This replaces the "Cursor" and "Ripple" rows of the 2026-12-01 09:42 table; glide, drag, idle hide and popup routing are unchanged.

| What | Look | Numbers (`AgentCursorLook`) |
|---|---|---|
| Cursor | a pointer without a tail, round corners, the colour as fill, a white rim and a faint shadow 1 pt lower | `POINTER` (0,0) (0,15.5) (4.4,11.4) (11,11.4); rim 3.4 pt wide |
| Name tag | a 14 pt high pill in the cursor's colour, 9 pt right and 14 pt below the tip, 9 pt bold text; dark text on a light colour, white on a dark one | text trimmed, at most 24 characters |
| Ripple | eight short ticks flying outward and fading, eased out; orange for a right click | 380 ms; a tick starts 5 pt from the tip and ends 14 pt out |

Two optional arguments on `move`, `click`, `drag` and `scroll`:

| Argument | Example | Without it |
|---|---|---|
| `name` | `"name": "intellij-ui"` | no tag is drawn |
| `color` | `"color": "#3574F0"` | cyan `#00FFFF`; anything but `#RRGGBB` is a tool error |

Both apply to that call only: a later call without them shows the cyan pointer with no tag. A right click stays orange whatever `color` says. `screenshot` with `cursor: true` draws the new pointer in the last call's colour, without the tag and the ripple.

Checked by painting the overlay into a picture over a dark and a white ground (no name, a name, a name with `#3574F0`, a right click with a name); not yet run through the MCP against a live app. `AgentCursorLookTest` and `AgentMcpServerTest` cover the numbers, the name and colour rules and the tool schemas.

## Addendum (2026-12-02, 18:33 IST): the click ripple is "press and release", not ticks

The user changed the pick from ripple R5 to R4 (same page). This replaces the "Ripple" row of the addendum above; the pointer, the tag, `name` and `color` are unchanged.

| What | Look | Numbers (`AgentCursorLook`) |
|---|---|---|
| Press | the pointer shrinks about its tip to 82 % and comes back | first half, 225 ms (`pressScale`) |
| Release | a 2 pt ring with a faint fill leaves the tip, eased out, and fades; orange for a right click | starts 112 ms in, radius 3 to 16 pt, over by 450 ms (`ripple`) |

The tag keeps its size during the press. A double click plays it twice, 120 ms apart, as before.

## Addendum (2026-12-04, 00:07 IST): the agent cursor's default colour is IntelliJ blue

The user asked (2026-12-04): "Make IntelliJ blue the default". `AgentCursorLook.FILL` is now `#3574F0` (53, 116, 240),
where it was cyan `#00FFFF`. So a `move`, `click`, `drag` or `scroll` call without `color` shows a blue
pointer, and its name tag has white text (cyan had dark text). Nothing else changes: `color` still applies to that
call only, anything but `#RRGGBB` is a tool error, and a right click stays orange. The tables above that say
"cyan" describe the state before this addendum. An app started before this change keeps cyan until it is restarted.

## Addendum (2026-12-04, 00:59 IST): the agent control code comes from compose-control (row 167)

The agent MCP server, the window input, the agent cursor and the stdio bridge no longer live in the desktop test sources. They are in the local repository `compose-control` at `/Users/safeuq/Files/Projects/Java/JBR/compose-control` (package `io.github.safeuq.composecontrol`). ideate-editor includes it as a Gradle included build, and the folder comes from the property `composeControl` in `~/.gradle/gradle.properties`:

```properties
composeControl=/Users/safeuq/Files/Projects/Java/JBR/compose-control
```

Without it the build stops at once with "Set composeControl=<path of the compose-control checkout> in ~/.gradle/gradle.properties". `AgentMain.kt` now only calls `AgentMcp.installFromProperties()` and then Ideate's `main`.

The system properties the app reads have new names:

| Old | New |
|---|---|
| `ideate.agent.mcp.port` | `compose.control.port` |
| `ideate.agent.mcp.portFile` | `compose.control.portFile` |
| `ideate.agentCursor` | `compose.control.cursor` |

What did not change: the MCP entry name `ideate-window`, the tool names (`list_windows`, `screenshot`, `move`, `click`, `drag`, `scroll`, `type`, `press`), the Gradle tasks `hotRunAgent`, `hotRunAgentAsync` and `agentWindowMcp`, and their `-P` options (`agentMcpPort`, `agentCursor`, `ideateData`, `jetbrainsConfig`). The server's `serverInfo` name is now `compose-control`.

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

## Addendum (2026-12-08, 23:16 IST)

Compose Multiplatform is 1.13.0 since da30697 (row 174). `:compose` now depends on JetBrains Compose foundation 1.13.0, and on Android `org.jetbrains.compose.foundation:foundation:1.13.0` resolves to `androidx.compose.foundation:foundation:1.13.0` (the `foundation-android` 1.13.0 Gradle module file names it). The 1.12.2 and 1.12.1 versions in the module table and the build notes above are from before the bump.

## Addendum (2026-12-23 08:33 IST): one history row per project (issue 490)

The Link page lists every project of a backend, under the backend's address. Example of the entries for three
projects opened over `127.0.0.1:5990`:

| `name` | `project` | `lastConnected` | `lastLink`, `fingerprint`, `identity` |
|---|---|---|---|
| `gamma · 127.0.0.1:5990` | `/work/gamma` | when gamma was last shown | the same on all three |
| `beta · 127.0.0.1:5990` | `/work/beta` | when beta was last shown | the same on all three |
| `alpha · 127.0.0.1:5990` | `/work/alpha` | when alpha was first listed, if never shown | the same on all three |

- `ConnectController.projectsOpen` saves the rows when the backend's list of open projects or the shown project
  changes. The welcome project (IntelliJ IDEA Home) gets none.
- `ConnectionHistory.save` and `renew` put the newest link and accepted identity on every row of the address, so no row
  keeps an identity from before another connection.
- An entry saved before this change has no `project`. It connects as before and shows the project the backend lists
  first; the row of the project it names (`gamma · …`) replaces it.
- Remove takes one row. Termux rows are unchanged.

**A row whose project isn't open.** After connecting, Ideate has the backend open it (`OpenOnBackend.kt`), through
IJent (docs/plans/ijent.md), as Gateway does over SSH:

| Step | Command on the backend's machine | Goes on when |
|---|---|---|
| 1 | IJent `stat` of the project path | it is a folder |
| 2 | `/bin/ps -o comm= -p <IJent's pid>` on a Mac, else `readlink /proc/<IJent's pid>/exe` | the path has `/lib/ijent/`; what comes before it is the IDE's folder |
| 3 | `<IDE>/bin/remote-dev-server.sh status <project>` | `appPid` is the backend Ideate is connected to; another one would mean other settings, and `run` would start a second backend |
| 4 | `<IDE>/bin/remote-dev-server.sh run <project>` | exit code 0: the running backend took the project |

Each command is an argument list, so no shell reads the path. When a step fails, or the project isn't listed within
3 minutes, a message says "beta couldn't be opened in this IDE Backend."; the open project and the row stay.

**Checked** in the desktop app on a Mac with a 263.7307.200 backend: an old one-row file became gamma's row; three
projects gave three rows, also after a restart of Ideate; beta, not open, was shown 3 seconds after the click on its
row, in the same backend; alpha with its folder moved away gave the message. Not checked: Linux and Android.
- After a restart of the backend every row fails until a new link is used, as before: the certificate is new. The new
  link then renews all rows.
- After a JetBrains Client had joined the same backend and was killed, a row was refused with USER_DECLINED; a new link
  worked.

**SSH:** a project opened over SSH stays listed after Cmd+Q, also with Close and Stop. That page keeps no history of
its own: it reads the host's `RemoteDev/recent` files each time. Checked with a scratch sshd on 127.0.0.1.

Tests: `ConnectionHistoryTest`, `SecondJoinTest`, `OpenOnBackendTest`.

## Addendum (2026-12-23 08:56 IST): a link that doesn't connect says what to do (issue 510)

| What happened | Failure | The message begins |
|---|---|---|
| Another client has connected since, or the link was already used | `USER_DECLINED` | "The IDE Backend at 127.0.0.1:5990 declined this link." |
| The backend was restarted | the server's fingerprint is not the link's `fp` | "… was restarted, so this link no longer works." |
| Nothing answers at that address | `ConnectException` | "Can't reach an IDE Backend at 127.0.0.1:5990." |

Each ends with how to get a new link. Any other failure keeps "Couldn't connect: …". Only for links: a Termux or SSH
entry gets its link from the launcher.

Checked in the desktop app with one row and all three cases. `remote-dev-server.sh status` without a project prints a
link that works, and another one after that link was used. Not checked: Android, and `intellij-backend link` in Termux.
Deviation D25. Test: `LinkFailedTextTest`.

## Addendum (2026-12-23, 10:45 IST): "No connection" while the connection is down (issue 516)

The "Editor reconnect" popup now shows only when a dropped connection can't be resumed. Before that, the toolbar has a
red icon and "No connection", and an edited file has a strip over it ([`android-app.md`](android-app.md), last
addendum). The full connection widget is issue 518.

## Addendum (2026-12-25, 01:34 IST): lists that stop following their data after a layout change (issue 781)

Seen on a tablet: after the window went from wide to narrow (the phone's pages), a folder opened in the Project tree showed its arrow open and no files. Another change of the window's size brought them. The backend had sent the files and the session had them.

The cause is in Compose's runtime, since 1.13.0 (Compose 1.12.2 is fine; androidx runtime 1.13.1 and 1.14.0-alpha03 have the same code):

1. Each window, and each popup or dialog layer, has one `SnapshotStateObserver`. It keeps one table (`ObservedScopeMap`) per kind of read, e.g. "read while measuring".
2. `clear(scope)` drops a table that has become empty. When a `BoxWithConstraints` swaps its whole content for another layout, that happens in the middle of a measurement, and the table can be the one in use.
3. `ensureMap` got a shortcut in 1.13.0: if the current table is for the same kind of read, use it. After step 2 that is the dropped table, so everything read in the rest of that measurement is written where no change is ever looked up. A `LazyColumn` reads its rows while measuring, so it keeps the rows it had.

It isn't tied to the tree: any list made in such a pass is affected. `KeepMeasureReads` (ui/theme/MeasureReads.kt) is a node of no size that reads a state while measuring, so the table never gets empty. It is in `ZoomedWindow` and `ZoomedLayer`, which every window, popup and dialog uses, and in the desktop's popups with a window of their own (`WindowPopupHost`; no test of its own). A new kind of window or layer needs one of these too. `MeasureReadsTest.composeStillForgetsWhatItReadWhenTheLayoutChanges` fails once Compose has fixed it; then the node can go.

## Addendum (2026-12-25, 06:48 IST): the status bar's lists in the window's corner (issue 832)

Only in an Ideate started with hot reload (`hotRunAsync`, `hotRunAgentAsync`); an app started with `:desktop:run` was right. Hot reload 1.3.0 puts layouts of its own round a window's content, and they were 0 × 0 while the content was 2760 × 1760 px. `KeepMeasureReads` (issue 781) was the window's first child and has no size; with it after the content the layouts have the window's size.

`boundsInWindow()` cuts a rectangle to the outermost layout, so every place taken with it became empty there:

| | LF's place, px | the list opens at |
|---|---|---|
| node first | `0, 0, 0, 0` (`positionInWindow` still said 2360, 1703) | the window's top left corner |
| node last | `2360, 1703, 2422, 1760` | over LF |

The Keymap page's find button, the button of a header's hidden tabs, the search history button and the drag of a watch use `boundsInWindow()` too, so a wrong place seen there in a hot reload run since 390742aa may have had this cause.

Checked with a Mac backend: Line Separator and File Encoding at 1400 dp, Indents Detection at 480 dp. Not checked: Language Level, which the test project doesn't show, and Android.

## Addendum (2026-12-26, 12:09 IST): New Project and Clone Repository on this computer

On the desktop the **This device** page has New Project, Open and Clone Repository. The first and the last join a running backend, or start
one without a project, and run the backend's own action there ([plans/this-device-projects.md](plans/this-device-projects.md), D108).
Android has Open only.

## Addendum (2026-12-27 15:30 IST): the keys go back to a tool window too when a popup closes (issue 892)

Until now only the editor got the focus back when a backend popup, File Structure, the Switcher or
Quick Switch Scheme closed. A tool window that had it, e.g. Project with New's list, lost it to the
root: no keys, and `Active tool window: null` to the backend. `FocusAfterPopup` (`EditorFrame.kt`, was
`FocusEditorAfterPopup`) now notes whichever had the focus and gives it back, as AWT does.

- It notes the focus while composing, before the popup in the tree: a `SideEffect` runs only after the
  popup has taken the focus.
- The rule of row 132 holds for both: nothing is given back when a click, a backend dialog or a tool
  window the popup opened has the focus (`focusBackAfterPopup`).
- Android's soft keyboard stays closed if it was closed when the popup opened.

## Addendum (2026-12-27 16:06 IST): typing composes neither the project tree nor the tabs (issue 921)

`SessionState` is a new object for each letter. Compose skips a function only when all its arguments
are equal to the last ones, and a lambda that uses `state` counts as another one for each new state.
`EditorTabs` took the whole state, and the lambdas `ToolWindowContent` gave to `ProjectTreeView` used it.
100 letters typed at once into a Java file, on the Mac:

| Composed | Before | Now |
|---|---|---|
| `EditorWindowView` (the editor itself) | 47 | 49 |
| `EditorTabs` | 47 | 0 |
| `ProjectTreeView` | 47 | 0 |
| Its rows | 235 | 0 |

- `EditorTabs` gets the tabs' paths, names and icons, and the state as a `State` it reads only when the
  tab menu opens.
- `ToolWindowContent` takes the single fields into vals before the Project tree's lambdas. The other
  tool windows were not changed.
- `ScreenCompositionTest.aTypedLetterDoesNotComposeTheTreeOrTheTabs` counts it.
