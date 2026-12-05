# Reading JetBrains Client's layout from inside its Java process (pending row 165)

Written 2026-12-04, 00:36 IST, by fable. Code reading and a look into the client's folders only; nothing was started.

## What the user asked for, in their words

"Why does new changes always miss out on the layout properties like margin, padding, spacing, baseline, etc, and I
have to give a followup prompt to fix it?" and then: "Can we not do it via java's swing/skia or any internal layout
inspecting instrumentation library? The app is just a java app, must be possible".

## Short answer

Yes, and most of it is already inside JetBrains Client. The client (and the backend) ship JetBrains' own test
driver in the bundled `performanceTesting` plugin. Started with five JVM options, the client accepts calls from
another process on this machine: run an action by id, call any public method of any object (a Swing component's
bounds, insets, baseline; an editor's line height), and read the whole component tree. No mouse, no keyboard, no
screen capture, and the window may be hidden behind others. What Ideate needs to add is a small command line tool
that connects, asks, and writes the answers as data and pictures.

## Why sizes were missed until now

Sizes were read from IntelliJ's code and checked by "does it draw and work". Swing adds insets, borders and
rounding in layout managers and the theme, so one class's code does not show what ends up on screen. Measuring the
real client needed real mouse input, so it was skipped and reports said "not compared with the client". Examples
of 2026-12-04: the editor's line height 20 units for 21 and baseline 14.4 for 15 (row 156, found only by measuring); the
Settings tree's rows 22, unmeasured (row 157).

## What is in the client already (seen)

Folder: `JetBrainsClient-263.7307.200-aarch64…/IntelliJ IDEA.app/Contents/plugins/performanceTesting/lib`.
Sources: `intellij-community-263.7307.200/platform/remote-driver` (README.md is the manual) and
`plugins/performanceTesting`.

| Piece | Where | What it does |
|---|---|---|
| The switch | `plugins/performanceTesting/core/…/ProjectLoaded.kt` line 315 | `if (System.getProperty("com.sun.management.jmxremote") == "true")` it registers `InvokerService` |
| The server side | `InvokerService.kt` (`ObjectName("com.intellij.driver:type=Invoker")`), `platform/remote-driver/core` (`Invoker`, `InvokerMBean`), jar `intellij.driver.impl.jar` | Runs calls that arrive over JMX. In the client it knows it is the frontend (`RdTarget.FRONTEND`) and can pass calls on to the backend (`RemoteDevInvoker`) |
| The caller's side | `platform/remote-driver/client`, jars `intellij.driver.client.jar` and `intellij.driver.model.jar` in the same folder | `Driver.create(JmxHost(null, null, "127.0.0.1:7777"))`; an interface with `@Remote("java.awt.Component")` and the wanted methods becomes a proxy for the real object; `driver.service<…>()`, `driver.withContext { }` keeps references alive |
| Helpers | `platform/remote-driver/test-sdk` (`intellij.driver.sdk`; sources only, the jar is not in the client) | `driver.invokeAction("ShowSettings")`, `driver.ui` with XPath lookups of components |
| The component tree as a page | `plugins/performanceTesting/remote-driver/…/webservice/UiHierarchyWebService.kt`, jar `modules/intellij.performanceTesting.remoteDriver.jar` | With registry key `expose.ui.hierarchy.url` on, the IDE's built-in web server answers `/api/remote-driver/` with the hierarchy of all windows |
| Backend-drawn parts | `modules/intellij.driver.frontend.split.jar`: `LuxXpathDataModelExtension`, `BeControlXpathDataModelExtension` | The hierarchy also describes Lux panels and backend controls shown in the client |
| Pictures | `performanceTesting.jar`: `TakeScreenshotCommand` (`captureComponent`, `takeScreenshotOfAllWindows`) | A component paints itself into a picture |

The JVM options from the README:

```
-Dcom.sun.management.jmxremote=true
-Dcom.sun.management.jmxremote.port=7777
-Dcom.sun.management.jmxremote.rmi.port=5000
-Dcom.sun.management.jmxremote.authenticate=false
-Dcom.sun.management.jmxremote.ssl=false
-Djava.rmi.server.hostname=127.0.0.1
```

Runtime's start script passes JVM options through the `IJ_JAVA_OPTIONS` environment variable (seen in the client's
log under "JVM options"), so these can be added there without touching a `.vmoptions` file. The client's Java
runtime has the modules `jdk.management.agent`, `jdk.attach`, `java.instrument` and `jdk.httpserver`
(`java --list-modules`).

## Standing rules for this tool

- Only for a JetBrains Client or backend that a session started itself, with its own `idea.config.path`,
  `idea.system.path`, `idea.log.path` and `idea.plugins.path`. Never the user's IntelliJ, never ports 5993 or 5996.
- The JMX port has no password (`authenticate=false`): any program on this machine could run code in that client
  while it is up. So: bound to 127.0.0.1 only (`java.rmi.server.hostname=127.0.0.1` and
  `com.sun.management.jmxremote.host=127.0.0.1`; check with `lsof` that the port does not listen on another
  address), a port of the session's own, and the client is stopped as soon as the reading is done.
- The tool only reads and opens screens. It never clicks Apply or OK and never changes a setting. An action that
  changes state (anything but opening a window, a file or a tool window) needs fable's word first.
- No join link in any output; the hierarchy can contain a path or a link in a text field, so output is checked
  before it is shown or sent on.

## Plan

### Phase 0: prove it, logging only (one run)

1. Start the scratch backend and the scratch client as for row 156, with the six options above added to the
   client's `IJ_JAVA_OPTIONS` (ports of the session's own; `jmxremote.host` as well), and
   `-Dexpose.ui.hierarchy.url=true`.
2. In the client's log find the line that the invoker was registered, or the error. Check with `lsof` which
   address the JMX port listens on.
3. From a scratch Kotlin file run with the client's own Java and the two client jars on the class path:
   `Driver.create(JmxHost(null, null, "127.0.0.1:<port>"))`, `isConnected`, `getProductVersion()`.
4. One `@Remote("java.awt.Window")` call: list `Window.getWindows()` with class, title and bounds.
5. `GET /api/remote-driver/` on the client's built-in web server (its port is in the log) and save the answer to
   the scratchpad; say what it contains per component (class, bounds, text, and whether insets or fonts are there).

Done when this file has an addendum with: registered or not and the log line; connected or not; the window list;
what the hierarchy page holds; and what did not work. If the invoker does not register in the client, the fallback
is our own Java agent (`-javaagent`, `Window.getWindows()`, `jdk.httpserver`); write why before building it.

### Phase 1: the tool

A small command line program in ideate-editor's test sources (`desktop/src/test/…/inspect/ClientInspector.kt`,
run by a Gradle task `:desktop:inspectClient`, with the two driver jars taken from `jetbrains.client.lib/../plugins/
performanceTesting/lib`, as the protocol jars are taken today). Commands, each printing JSON or writing a file:

| Command | What it returns |
|---|---|
| `action <id>` | runs the action (`ShowSettings`, `ShowProjectStructureSettings`, `ActivateProjectToolWindow`) |
| `open <path>` | opens a file in the editor (through `FileEditorManager`, or the action the client itself uses; phase 0's answer decides) |
| `windows` | every showing window: class, title, bounds, screen scale |
| `tree <window> [--under <text or class>]` | the component tree: class, bounds in the window, insets, border class and its insets, font (family, size, style), baseline (`Component.getBaseline(width, height)`), preferred, minimum and maximum size, text or accessible name, visible |
| `editor` | the selected editor's line height, ascent, descent, char width, the y of each visible line, the caret's rectangle (`EditorImpl`, `EditorView`) |
| `picture <window or component> <file.png>` | the component painted into a picture at the screen's scale (`paint` into a `BufferedImage` on the event thread) |
| `backend …` | the same commands against the backend's process, for the components behind Lux panels |

Where a wanted method is not public, the driver cannot call it: list such cases and fall back to what the public
tree gives (the README says only public methods can be called).

### Phase 2: the rule

Every UI change carries a layout table in its plan addendum, one row per margin, padding, gap, row height,
baseline and size: the client's value from the tool, Ideate's value measured (the semantic tree's bounds, or the
window's own Skia picture), and "same" or the difference. The change is not done while a row differs or is
unmeasured. The Before/After entry shows the client's picture beside Ideate's. Fable does not accept "not compared
with the client" for anything visual. Briefs say so.

### Phase 3: use it on what is open

In this order: the Settings window (row 157: tree rows, top inset, breadcrumb, dialog size, search field), the
terminal and Lux text baselines (row 166), then the rows that say "not measured" (row 120, the popup menu row
height).

## Not known

- Whether the invoker registers in the thin client as it does in the full IDE (phase 0, step 2).
- Whether a call to the client is passed on to the backend by itself (`RemoteDevInvoker` needs the backend's JMX
  port in a property; not read).
- Whether `expose.ui.hierarchy.url` can be set as a system property (registry keys usually can).
- Whether `intellij.driver.sdk` (the helpers) can be used without building it; the tool may only need the client
  jar and its own few `@Remote` interfaces.
- How a file is opened in the thin client through the driver.

## Addendum (2026-12-04, 00:37 IST): what exists elsewhere, and reusing Ideate's agent MCP code

The user (2026-12-04): "Write the plan and build it. Search the internet for existing solutions, if any. This should also
avoid the dedicated screen time for mouse control, I assume? If possible, reuse the existing mcp code we wrote for
app controls wherever possible".

**Existing solutions, from a web search (three queries; pages not opened, only the search summaries read):**

| What | State | Use for us |
|---|---|---|
| JetBrains Driver (with IDE Starter), documented in the IntelliJ Platform SDK as "Integration Tests: UI Testing" and "API Interaction" | JetBrains' current way; the docs say the log prints `localhost:63343/api/remote-driver/`, an HTML view of the Swing component tree, and that only public methods can be called | **Take this.** It is the driver already found inside the client (above) |
| Remote Robot (`JetBrains/intellij-ui-test-robot`, a plugin serving the hierarchy over HTTP, default port 8580) | Last release 2024-05-25 by a Maven listing; a JetBrains team member wrote in the platform forum that there are no plans for it and that their teams use Starter and Driver | No: an extra plugin to install, not kept up, and the same idea as the Driver |
| IntelliJ's own UI Inspector (internal mode) | Works, by hand, with the mouse | No: needs the pointer |
| General Swing inspectors (Swing Explorer, Marple, Swingspector, JSpy, `jaccesswalker`) | Tools for a person at the screen | No |

**Mouse and screen time.** Yes, this removes it: actions run by id, components are read and painted through calls
into the client's process, and the window does not have to be in front. One thing stays: a started client shows its
window on the screen for as long as it runs (it is a desktop app); it takes no pointer and no keys.

**Reuse of our MCP code** (`desktop/src/test/…/desktop/AgentMcpServer.kt`, 391 lines: the HTTP server, the
JSON-RPC handling, `initialize`, `tools/list`, `tools/call`, the tool descriptions; `AgentMcp.install(port)`; the
port file `agent-mcp.port`; `AgentWindowBridge.kt`): the tool does not become a new command line program as phase
1 above said. It becomes a second set of tools behind the same server class.

- `AgentMcpServer` takes its tools as a parameter: an interface with `descriptions()` and `run(name, arguments)`.
  Today's `Tools` (over `ComposeWindowInput`) is the first implementation, unchanged in behaviour.
- The second implementation, `ClientDriverTools`, talks to JetBrains Client through the Driver. Same tool names
  where the meaning is the same, so a session drives both apps the same way:

| Tool | In Ideate today | For JetBrains Client |
|---|---|---|
| `list_windows` | Ideate's windows | the client's showing windows: class, title, bounds, scale |
| `screenshot` | the window's Skia picture | the window or one component painted into a picture (`window`, optional `component`) |
| `component_tree` | (Ideate has `get_semantic_tree` in the compose-ui server) | class, bounds, insets, border and its insets, font, baseline, preferred / minimum / maximum size, text; `under` narrows it |
| `run_action` | none | an action id, e.g. `ShowSettings` |
| `open_file` | none | a path in the project |
| `editor_metrics` | none | line height, ascent, descent, char width, each visible line's y, the caret's rectangle |
| `select` | none | a tree path or list row by its text, through the component's own public methods (`JTree.setSelectionPath`) |
| `move`, `click`, `drag`, `scroll`, `type`, `press` | events put into the window's own queue, no real pointer | not in the first version; only if `select` and `run_action` turn out not to be enough, and then also as events inside the client's process, never the real pointer |

- It is started by a Gradle task beside `hotRunAgent` (`:desktop:inspectClient -PclientJmx=127.0.0.1:<port>`), takes
  any free port and writes it to `build/run/client-inspect-mcp.port`, as `agent-mcp.port` is written.
- A second instance with the backend's JMX port gives the same tools for the backend's process.

If phase 0 shows the Driver does not register in the thin client, the fallback changes too: the same
`AgentMcpServer` with a third tool set, loaded into the client by `-javaagent`, in a class loader of its own so its
Kotlin does not mix with the client's.

## Addendum (2026-12-04, 00:41 IST): the tool gets a module of its own, not a place inside AgentMcpServer.kt

The user asked: "Why does it have to sit with AgentMcpServer.kt?" It does not. The addendum above put the client's
tools behind the same server class only to reuse the server's plumbing, and that tied two unrelated things together:

| | Ideate's agent server | The client inspector |
|---|---|---|
| Runs in | the Ideate app's own process (`AgentMcp.install`) | a process of its own, which calls JetBrains Client over JMX |
| Needs | Compose, the app's windows (`ComposeWindowInput`) | the two driver jars; no Compose, no Ideate code |
| Lives in | `desktop`'s test sources | (was: the same file) |

What is really shared is about a hundred lines: the HTTP server, the JSON-RPC handling, `initialize`,
`tools/list`, `tools/call` and the way a tool is described. So, replacing the reuse design above:

- A new Gradle module `:inspector` (folder `inspector/`), plain Kotlin on the JVM, no Compose.
- It holds the shared plumbing as `McpServer` (moved out of `AgentMcpServer.kt`, which keeps its name, its tools
  and its behaviour and now builds on `McpServer`; `desktop`'s test sources depend on `:inspector` for it).
- It holds the client inspector: `ClientDriverTools` and a `main` started by `:inspector:run
  -PclientJmx=127.0.0.1:<port>`, writing its port to `inspector/build/run/client-inspect-mcp.port`.
- The tools and their names stay as in the table above.

Everything else in the plan stands.

## Addendum (2026-12-04, 00:44 IST): no module; the tool lives outside this repository, in the JBR folder

The user: "No module-schmodule, keep it outside ideate repo, in the JBR folder". This replaces the two addenda above
on where the code goes. The tools and their names stay.

- The tool is a small project of its own at `/Users/safeuq/Files/Projects/Java/JBR/client-inspector/`, beside the
  two checkouts. It is not a Gradle module of ideate-editor and nothing in ideate-editor depends on it.
- `AgentMcpServer.kt` and the rest of ideate-editor are not touched by this row.
- "Reuse the existing MCP code" now means: the plumbing (the HTTP server, JSON-RPC, `initialize`, `tools/list`,
  `tools/call`, the tool description shape) is copied from `AgentMcpServer.kt` into the tool, with a comment naming
  the file and commit it came from. A copy, since two builds cannot share a source file without a module.
- It is built and run by itself (its own small build file, the client's two driver jars on the class path, the
  client's Java runtime), started with the JMX address, and writes its port to a file in its own `build` folder.
- Only the plan, the findings and the layout tables stay in this repository's `docs`, as for every row.
- It is not put under version control unless the user asks; the JBR folder is the user's own and lasting, unlike
  the scratchpad.

## Addendum 2026-12-04 00:47 IST: phase 0 done (runtime)

Scratch backend on 5994 and JetBrains Client 263.7307.200 with its own four `idea.*` folders. The log showed
`idea.config.path=<scratch>/jbc156/system/frontend/per_process_config_0` each time. The plan's JMX options were
added to `IJ_JAVA_OPTIONS` with ports 7781 (registry) and 7782 (RMI), `jmxremote.host` and
`java.rmi.server.hostname` both 127.0.0.1, and `-Dexpose.ui.hierarchy.url=true`. No pointer and no keys were used.
The client and the backend were stopped after the reading.

| Step | Result |
|---|---|
| 2. Registered? | **Yes.** The log has no line for it, but a plain JMX query lists `com.intellij.driver:type=Invoker` (30 MBeans in all). The plugin is loaded as "Performance Diagnostics" (`com.jetbrains.performancePlugin`). |
| 2. JMX addresses | 7781 and 7782 listen on 127.0.0.1 only. **But one more port listens on all addresses** (`*:57524`, `*:57811`, `*:58055` in three runs), only when the JMX options are on (a run without them listens on 127.0.0.1 only). Its thread is `RMI TCP Accept-0`, the JDK's RMI on an anonymous port. Most likely the JMX agent's local connector, whose `LocalRMIServerSocketFactory` binds every address but refuses connections that do not come from this machine's own addresses. Not verified; fable decides whether that is acceptable. |
| 3. Driver | `new DriverImpl(new JmxHost(null, null, "127.0.0.1:7781"), false, beforeCall)` (this version has no `Driver.create`). `isConnected` true, `getProductVersion()` `JBC-263.7307.200`. Class path: `intellij.driver.client.jar`, `intellij.driver.model.jar` and the client's `lib/util-8.jar` (it holds the Kotlin runtime); run from source with the client's own Java. |
| 3. Needed option | **The first real call failed** with `InvalidClassException: filter status: REJECTED` inside the client's `RMIConnectionImpl.unwrap`. JDK 25's JMX agent only deserializes the classes in `com.sun.management.jmxremote.serial.filter.pattern` (`jbr/…/conf/management/management.properties`), which do not include the driver's `RemoteCall`. Fix: pass that property with the JBR's default list plus `com.intellij.driver.model.**` before the closing `!*`. Nothing else is widened. |
| 4. Windows | `@Remote("java.awt.Window")` with `getWindows()` through `driver.utility(…, RdTarget.FRONTEND)`, and `driver.cast` to a `@Remote("java.awt.Component")` for `toString()`. Three windows: `SwingUtilities$SharedOwnerFrame` (hidden), `DialogWrapperPeerImpl$MyDialog` "JetBrains Client" (hidden, 0×0), and `IdeFrameImpl` "smoke" showing at 164,75 1400×1000. |
| 5. Hierarchy page | `GET http://127.0.0.1:63343/api/remote-driver/` answered 200, 227 KB of HTML, for the showing frame: 151 components. Per component it gives `class`, `classhierarchy`, `asString` (Swing's `toString`: bounds in the parent, alignment, border **class**, and preferred/minimum/maximum size only where set), `accessiblename`, and for 44 of them `javaclass`, `refId`, `rdTarget`, `visible`, `enabled`. It holds **no insets values, no fonts and no baselines**, and the frame title holds a local path. So the page finds components (by `refId`), and the numbers come from Driver calls on them. The built-in server is on 127.0.0.1 only. |

**What this means for phase 1:**
- The tool connects with the three jars above.
- The client needs the plan's options plus the serial filter.
- Sizes are read through `@Remote` interfaces with only public methods: `getInsets()`, `getBorder().getBorderInsets(c)`, `getFont()`, `getBaseline(w, h)`, `getBounds()`, and `EditorImpl.getLineHeight()` and its siblings.
- Output must hide local paths, because window titles hold them.
- Not tried yet: running an action, opening a file, a call passed on to the backend, and painting a component into a picture.

## Addendum (2026-12-04, 00:52 IST): the tool gets version control; decisions after phase 0

By the coordinator (intellij-fable).

- The user, after the addendum that said the folder is not put under version control: "Enable VCS". So `/Users/safeuq/Files/Projects/Java/JBR/client-inspector/` is a git repository of its own from its first file. Commits: author "Safeuq Mohamed <mohamedsafeuq@gmail.com>", no Claude lines. A remote on GitHub does not exist yet (creating one was not permitted for this session); push as soon as the user has made it.
- The serial filter option from phase 0 (the Java runtime's default list plus `com.intellij.driver.model.**`) is accepted.
- The extra port that listens on all addresses when the JMX options are on: accepted on one condition. It is most likely the Java agent's local connector (`sun.management.jmxremote.LocalRMIServerSocketFactory`), which from memory refuses any connection that does not come from one of this machine's own addresses. That is not verified for this runtime: the client's Java has no `javap`, and this machine has no other JDK registered. Phase 1 reads that class in the client's runtime (any `javap` with `--system <the client's Java home>`) and writes the result here. Until then the rule from the plan stands: scratch clients only, stopped right after reading.
- The agent control code moves to its own repository, `compose-control` (row 167, [`compose-control.md`](compose-control.md)). The inspector keeps its own copy of the HTTP and stdio plumbing.

## Addendum 2026-12-04 01:05 IST: phase 1 built and checked live (runtime)

**Where:** `/Users/safeuq/Files/Projects/Java/JBR/client-inspector/`, a local git repository with no remote (the
user's word), first commit 0e76429. Nothing in ideate-editor changed or depends on it. The README there says how to
start a scratch client with the JMX options, how to start the tool, and has one example call per tool.

**The local connector port (the condition of the 3cce146 addendum), checked:** javap of the client's
`jdk.management.agent` (JBR 25.0.4.1). `LocalRMIServerSocketFactory$1.accept()` takes the connection and:
- closes it with "only accept connections from clients running on the host where the RMI remote objects have been
  exported" when the remote address is null;
- keeps it when `InetAddress.isLoopbackAddress()`;
- otherwise walks `NetworkInterface.getNetworkInterfaces()` and keeps it only if the remote address equals one of
  this machine's own interface addresses, else closes it with the same message.

`ConnectorBootstrap.startLocalConnectorServer` builds its socket with this factory (offset 266), and
`jdk.internal.agent.Agent` starts it whenever `com.sun.management.jmxremote` is set. So the all-address port takes
connections from this machine only.

**Build: a small Gradle project, not the client's `util-8.jar`.** No Kotlin compiler is installed. Running from
source would mean rewriting the copied MCP plumbing in Java with hand-made JSON. Gradle (the same wrapper and Kotlin
2.3.21 as ideate-editor) keeps the copy close to word for word, with kotlinx-serialization and Spotless (ktfmt
Google style). The class path is the two driver jars plus the client's `lib/util_rt.jar` (the exception classes a
failed call sends back). The plumbing is copied from compose-control's `AgentMcpServer.kt` at 9a73036 (the same code
as ideate-editor d80dec5, only the server name differs). The tools come in as a `ToolSet`.

**Tools:**
- `list_windows`, `run_action` and `open_file` (through the backend's own driver; `--backend-jmx`).
- `editor_metrics`.
- `component_tree`: class, bounds, insets, border class and insets, font, baseline, preferred/minimum/maximum
  size, accessible name, visible; a JTree's first 50 rows (text, y, height).
- `screenshot` (the window or a component painted into a PNG in the client at the screen's scale), `select`
  (a tree row by text) and `close_window` (`WINDOW_CLOSING`, as the X button; no Apply, no OK).

The plan's `move`, `click` and `type` are not in this version. Outputs mask local paths and join links.

**Found while building:**
- The driver passes only `java.awt.Point` and `java.awt.Rectangle` by value (the only AWT names in
  `intellij.driver.model.jar`). Insets, Font, Dimension and AffineTransform come back as references and are read
  through their getters; Insets through its `toString`, as it has only public fields.
- The client's Settings (⌘,) is a `NonModalWindowWrapper$FloatDialog`, not a DialogWrapper, so
  `DialogWrapper.findInstance` gives null; `close_window` sends `WINDOW_CLOSING`, which runs its `close()`.
- A file opens through the backend: `LocalFileSystem.refreshAndFindFileByPath` and `FileEditorManager.openFile` on
  its event thread; the client then shows the editor.
- Not reachable as data: the caret's painted rectangle (no public getter; the caret's line, column and x/y are given).

**Live check** (scratch backend on 5994 with JMX 7783/7784, the client with JMX 7781/7782, all four on 127.0.0.1;
no pointer, no keys):

| Measured by hand earlier | Through the tool alone |
|---|---|
| Editor line height 21, baseline 15 at size 12 (row 156) | `editor_metrics`: `lineHeight` 21, `ascent` 15, `descent` 6, lines at y 0, 21, 42, … |
| Settings tree rows 25 apart (row 157) | `component_tree` of `SettingsTreeView$MyTree`: rows at y 0, 25, 50, … each 25 high; the tree is 244 wide, Inter 13, baseline 13 |

Also checked: `run_action ShowSettings` opened Settings; `select` "System Settings" picked row 4 in 0.17 s; the whole
Settings dialog's tree (158 components) in 0.86 s with no path or link left; a `screenshot` of the dialog (1800×1400)
and of the tree alone (488×1298, its 244×649 at scale 2); `close_window` closed it with nothing changed.

Tests (in client-inspector): 12 total, 12 passed, 0 skipped, 0 failed; spotlessCheck clean.

## Addendum (2026-12-04, 10:18 IST): `component_properties`, IntelliJ's own UI Inspector list through the driver (row 177)

By the coordinator (intellij-fable); the live check was run by runtime. client-inspector commit 0a8440e.

**What the user asked:** IntelliJ has its own UI Inspector (Tools > Internal Actions > UI); can it be read through
the driver instead of opening its window. It can.

**From the source (263.7307.200):**
- The inspector's table is filled by `ComponentPropertiesCollector.collect(Component)`
  (`platform/platform-impl/ui-inspector/src/com/intellij/internal/inspector/ComponentPropertiesCollector.java`
  line 109), a public static method that returns `List<PropertyBean>` (`propertyName`, `propertyValue`, `changed`).
- Its module, `intellij.platform.ide.ui.inspector`, is a content module of the plugin `com.intellij.dev`
  (DevKit Runtime, `plugins/dev/intellij.dev/resources/META-INF/plugin.xml`). The JetBrains Client ships it:
  `plugins/dev/lib/modules/intellij.platform.ide.ui.inspector.jar`. So the driver interface is
  `@Remote("com.intellij.internal.inspector.ComponentPropertiesCollector", plugin = "com.intellij.dev/intellij.platform.ide.ui.inspector")`.
- `added-at` is a client property written by `UiInspectorUtil`'s `AddedAtStacktracesCollector` when a component is
  added, only when `UiInspectorUtil.isSaveStacktraces()`: the registry key `ui.inspector.save.stacktraces`
  (restart needed). Internal mode is not needed; `-Dui.inspector.save.stacktraces=true` at start is enough.
- `collect` has two one-argument forms (Component and Accessible). The driver's `Invoker` takes the first form
  whose parameter type fits (`Invoker.java` 442–452), so a component that is also Accessible could get the
  accessibility list. The tool refuses a list with no `baseline` row (the Component form always adds one).
- Values: a String, Boolean or number comes by value; anything else is a reference, and the driver's `Ref`
  already carries the client's `toString()` (`Ref.asString`), a list comes as `RefList`. `PropertyBean` is
  declared twice in `Remotes.kt` for that reason (`getPropertyValue(): Any?` and `: Ref?`).

**The tool:** `component_properties {window, under}` gives `{class, properties:[{name, value, changed}]}` for the
window or the first component under it matching `under`. `changed` is written only when true. Values go through
the path and link masking and are cut at 4000 characters.

**Live check** (runtime: scratch backend 5994, scratch client with JMX 7781/7782 and
`-Dui.inspector.save.stacktraces=true`; no pointer, no keys; both stopped after):

| Component | Read |
|---|---|
| `SettingsTreeView$MyTree` | border `ViewBorder{myInsets=JBInsets[0,0,0,0], myBorder=null}`, font Inter bold 13 (set explicitly), preferredSize 230×649, baseline 13, added-at `JBViewport.setView(JBViewport.java:188)` / `GradientViewport.<init>` / `SettingsTreeView$2.<init>(SettingsTreeView.java:206)` |
| a `TitledSeparator` label (JBLabel) in Settings | border null, font Inter plain 13 (set explicitly), preferredSize 65×17, baseline 13, added-at `TitledSeparator.addComponents(:140)` |
| first `JLabel` under the main frame | a hidden 0×0 toolbar loading label (`ActionToolbarImpl.addLoadingIcon(ActionToolbarImpl.kt:1147)`): `under` takes the first match even when hidden |

- The class loads through that plugin and module id.
- For the labels the driver picked the Component form.
- `added-at` is filled with the option (38 lines for the label) and null without it (one run without).
- No output held a local path or a link. One call took 0.05 to 0.94 s.
- None of the three components had a layout-constraint row (their parents use no MigLayout or GridLayout); that
  part of the collector is not seen live yet.

**Found in the check and fixed before the commit:** the first version refused a list with no `ui` row, which a
window (not a JComponent) never has, so the frame and the Settings dialog were refused wrongly. It checks `baseline`
now. That fix is not run live again; runtime's refused frame list did hold `baseline`.

**Limits (also in the tool's README):** `under` can hit a hidden component; after a client restart the tool must be
restarted (it keeps the old JMX connection); the client's frame was the active window right after its start without
anyone asking for it.

Tests in client-inspector: 13 total, 13 passed, 0 skipped, 0 failed; spotlessCheck clean.

## Addendum (2026-12-05, 11:05 IST): rename to `intellij-inspector`, and a stdio bridge so it is a registered MCP server (row 178)

By the coordinator (intellij-fable). The user: "Let's do that. Also rename it to intellij-inspector. Ask runtime
session to do it". "That" is registering the tool with Claude the way `ideate-window` is. Built by runtime.

**Today:** the tool is an HTTP MCP server on a port that changes on each start
(`build/run/client-inspect-mcp.port`), so sessions call it with `curl`. `ideate-window` has the same problem and
solves it with a stdio bridge: `AgentWindowBridge.kt` in compose-control (98 lines) answers `initialize` and
`tools/list` itself and forwards every `tools/call` to the port read from the port file at that moment; Claude starts
it through `compose_hot_reload_proxy.py` with `COMPOSE_HOT_RELOAD_TASK=:desktop:agentWindowMcp`.

**Part 1, rename** (text written before this addendum keeps the old name; docs are append-only):

| What | From | To |
|---|---|---|
| Folder (local git repository, no remote) | `JBR/client-inspector` | `JBR/intellij-inspector` |
| `settings.gradle.kts` `rootProject.name` | client-inspector | intellij-inspector |
| Kotlin package and source folders | `client.inspector` | `intellij.inspector` |
| `application.mainClass` | `client.inspector.MainKt` | `intellij.inspector.MainKt` |
| MCP `serverInfo.name` (`McpServer`'s `serverName`) | client-inspector | intellij-inspector |
| Port file | `build/run/client-inspect-mcp.port` | `build/run/intellij-inspector-mcp.port` |
| README title and every mention | client-inspector | intellij-inspector |

Class names (`ClientDriverTools`, `McpServer`) and tool names stay. The options `-PclientJmx`, `-PbackendJmx`,
`-PclientApp` stay.

**Part 2, the bridge** (in intellij-inspector):
- `Main.kt` writes `"<port> <its own process id>"` into the port file (today only the port), the same form
  compose-control's port file has.
- The tool descriptions move out of the `ClientDriverTools` instance (to its companion or a top-level value), so
  they can be listed without a driver.
- New `Bridge.kt`, a copy of `AgentWindowBridge.kt` (compose-control 9a73036) with these differences: its local
  server is `McpServer` over a `ToolSet` that has the descriptions and whose `run` is never reached; the property
  is `intellij.inspector.portFile`; the two error texts say "intellij-inspector isn't running: start it with
  `./gradlew run -PclientJmx=127.0.0.1:<port>` against a scratch client" and "intellij-inspector didn't answer
  within 30 seconds". It keeps the dead-process check and the soft path (a tool error, never a dead server).
- New Gradle task `mcpBridge` (`JavaExec`, `standardInput = System.\`in\``, main `intellij.inspector.BridgeKt`,
  `-Dintellij.inspector.portFile=<the port file>`), modelled on `:desktop:agentWindowMcp` in ideate-editor
  `desktop/build.gradle.kts`.
- Tests: the bridge answers `tools/list` with all tools and no port file; a `tools/call` with no port file is a
  tool error with the "isn't running" text; a `tools/call` with a port file pointing at a local test HTTP server
  comes back unchanged.

**Part 3, the entry** (the coordinator adds it after reading the diff; nobody else edits Claude's settings): local
scope of `/Users/safeuq/Files/XFlow/Claude`, name `intellij-inspector`, `python3
…/compose-hot-reload-proxy/compose_hot_reload_proxy.py` with `COMPOSE_HOT_RELOAD_PROJECT=<…/JBR/intellij-inspector>`,
`COMPOSE_HOT_RELOAD_TASK=mcpBridge` and the same `JAVA_HOME` as the `ideate-window` entry. No `use_project` call is
needed, as there is one folder. The tools then appear as `mcp__intellij-inspector__<tool>` after a session restart.

**Unchanged:** the tool itself is still started by hand against a scratch client (`./gradlew run -PclientJmx=…`),
and every standing rule above holds (scratch clients only, 127.0.0.1, stop after reading, reads and opens only).

## Addendum (2026-12-05, 11:15 IST): rows 177 and 178 done; `component_properties` no longer calls `collect`

By the coordinator (intellij-fable); built and checked live by runtime.

**Row 178, done.** The tool is `intellij-inspector` in `JBR/intellij-inspector` (db478a9, local git, history kept).
`Bridge.kt` is a copy of compose-control's `AgentWindowBridge.kt`; the task is `mcpBridge`; the port file
`build/run/intellij-inspector-mcp.port` holds `<port> <process id>`; the tool list is `ClientDriverTools.DESCRIPTIONS`.
Live through the bridge (`./gradlew --no-daemon --quiet --console=plain mcpBridge`, the proxy's own arguments):
`initialize` names intellij-inspector, `tools/list` gives 11 tools, stdout holds only JSON lines, and with the tool
stopped a call is a tool error ("intellij-inspector isn't running: …") while the bridge stays up. The entry is in
Claude's local MCP settings for `/Users/safeuq/Files/XFlow/Claude` (`claude mcp get intellij-inspector`: Connected),
through `compose_hot_reload_proxy.py` with `COMPOSE_HOT_RELOAD_PROJECT` and `COMPOSE_HOT_RELOAD_TASK=mcpBridge`.
A session sees `mcp__intellij-inspector__…` after a restart.

**Row 177's fault, found in that live run.** Which of `collect(Component)` and `collect(Accessible)` the driver
takes is fixed within one client run but changes from one run to the next (`Class.getMethods` has no fixed order,
and `Invoker` takes the first form that fits). On 2026-12-04 the client gave the Component list; on 2026-12-05 it
gave the accessibility list for every component, 9 calls in 3 tool runs, so the `baseline` check refused them all.

**The fix (1cdc262).** `component_properties` calls
`HierarchyTree$ComponentNode.createComponentNode(component, false)` (the only two-argument form; it builds the
component's whole subtree in the client) and `ComponentTreeJsonExporter.export(node)`
(`ui-inspector/src/com/intellij/internal/inspector/components/`), and returns the root's `property` rows as
`{name, value}`. Values are the inspector's own text (`ValueCellRenderer.getToStringValue`); an unset one is `-`.
The `changed` mark is gone, as the export does not carry it. `PropertiesCollectorRef` and the two `PropertyBean`
interfaces are removed.

**Live, two client starts** (scratch backend 5994, scratch client, `-Dui.inspector.save.stacktraces=true`):

| Component | Rows | Time | Read |
|---|---|---|---|
| `IdeFrameImpl` (whole subtree built) | 51 | 0.67 s, then 0.36 s; 8 KB | font Lucida Grande plain 13, preferredSize 768×441, a "BorderLayout constraints" row, added-at `IdeFrameImpl.kt:116`; no border row (not a JComponent) |
| first `JLabel` (the hidden loading label) | 55 | 1.35 s (first call) | border `ActionToolbarImpl$ActionButtonBorder`, Inter plain 13, 26×24 |
| `SettingsTreeView$MyTree` | 61 | 0.21 s | baseline 13, `ViewBorder{JBInsets[0,0,0,0]}`, Inter bold 13, 230×649, added-at `SettingsTreeView.java:206` |
| a `JBLabel` in Settings | 56 | 0.60 s | baseline 13, border `-`, Inter plain 13, 65×17 |

The second client start gave the same rows. No reply held a local path or a link.

**Not checked:** a call through the registered entry from a restarted session (curl and the bridge only); a client
run that would have picked the Accessible form under the old code (it cannot be forced); the frame's time in a big
project; the bridge's 30-second no-answer path live.

Tests in intellij-inspector: 17 total, 17 passed, 0 skipped, 0 failed; spotlessCheck clean.

## Addendum (2026-12-05, 13:16 IST): the plan's in-process events are now needed: `click` and `type_text` (row 186)

By the coordinator (intellij-fable). Built by runtime.

**Why now.** The plan kept `click`, `type` and `press` for later, "only if `select` and `run_action` turn out
not to be enough, and then also as events inside the client's process, never the real pointer". They are not
enough:
- Row 173: Gateway's Connect to SSH dialog opens only from the welcome screen's "New Connection" button; no action
  id reaches `SshConnectionDialog`.
- Row 185: a context-menu row, a Search Everywhere row and a search field's text cannot be shown.
The user asked why a new tool was needed when the client had been driven before. The other ways are worse: cmux-cua's
clicks only select tree rows in the client (row 156), System Events needs the app in front and sends real keys, and
the Swift tools use the user's pointer.

**What to build, in intellij-inspector:**

| Tool | Arguments | Does |
|---|---|---|
| `click` | `window`, `under`, optional `text` (a row of the first tree or list under it), `button` (left, right; default left), `count` (1 or 2) | posts `MOUSE_PRESSED`, `MOUSE_RELEASED` and `MOUSE_CLICKED` for the component's centre (or the row's centre) into the client's event queue (`Toolkit.getDefaultToolkit().getSystemEventQueue().postEvent`), and returns at once; a right button sets the popup trigger as macOS does (on press) |
| `type_text` | `window`, `under`, `text` | puts `text` into the first text component under `under` through its document (`JTextComponent.getDocument().insertString` at the end), not as key events, so it needs no keyboard focus |

- Events are posted, not dispatched inside the driver call: a button that opens a modal dialog would otherwise hold
  the call until the dialog closes.
- `click` refuses a component that is not showing or is 0 × 0 (the hidden-first-match case), and names what it
  clicked (class, accessible name, bounds) in its answer.
- No key events, no `press` of keys, no `drag`, no `scroll`, no `move`: not needed yet.
- If a posted mouse event turns out not to open a popup or a menu in a window that is not the active one, report
  what happens; do not make the window active and do not add another way without fable's word.

**Standing rules, unchanged and now more important** (they go into the tool descriptions too):
- Scratch apps only. Never Apply, OK, Connect, Next, Yes or any button that confirms or changes something; never a
  settings control (check box, combo box, field on a settings page). `click` is for what opens or shows a screen: a
  button that opens a dialog, a row, a tab, a right click for a menu. `type_text` is for search fields only.
- A session that is not sure whether a control changes state asks fable first.
- Tests: the event triple and its coordinates for a component and for a row (pure function), the popup trigger on
  a right press, the refusal of a hidden component; the tools themselves need a running client.

## Addendum (2026-12-05, 14:45 IST): intellij-inspector becomes a plugin inside the app, with every tool in it (row 186)

By the coordinator (intellij-fable). The user, 2026-12-05: "Plugin with everything, reusing client's lib". This
replaces the addendum before it (`click` and `type_text` posted through the test driver): that one is not built.

**Why.** The tool calls in from outside over JMX through JetBrains' test driver. That has three limits: only public
methods can be called (the Settings tree's row renderer could not be read, row 171), Gateway does not ship the
driver (row 173), and input would need a second place for code. A plugin in the scratch app's own plugins folder
runs inside the app, calls anything directly, and needs no JMX port. JetBrains' own `performanceTesting` plugin
loaded that way in Gateway on 2026-12-05.

**Facts read from the client (263.7307.200), not from memory:**

| Fact | Value | Where |
|---|---|---|
| Kotlin in the client | 2.4.21, in `lib/util-8.jar` | `kotlin.KotlinVersion.CURRENT` run with the client's Java |
| JSON library | kotlinx-serialization-json 1.11.0, `lib/intellij.libraries.kotlinx.serialization.json.jar` (core in `…serialization.core.jar`) | the jar's manifest |
| Libraries are plugin modules | a plugin names each in `<dependencies><module name="intellij.libraries.kotlinx.serialization.json"/>…` | the performanceTesting plugin's `plugin.xml` |
| A custom plugins folder is read in the frontend too | `ModuleBasedProductLoadingStrategy.loadCustomPluginDescriptors` (lines 230–252) reads every entry of `idea.plugins.path` | community sources |
| Platform classes to compile against | `AppLifecycleListener` in `lib/intellij.platform.ide.core.jar`, `ActionManager` and `Editor` in `lib/intellij.platform.editor.ui.jar`, `ToolWindowManager` in `lib/intellij.platform.ide.jar` | `unzip -l` of the client's `lib` |
| UI Inspector classes | module `intellij.platform.ide.ui.inspector` of the bundled plugin `com.intellij.dev` | row 177 |

**Shape.** One Gradle project, the same repository (`JBR/intellij-inspector`, local git).
- The plugin jar holds only our classes and `META-INF/plugin.xml`. Kotlin and the JSON library are the client's:
  `compileOnly` against the client's jars (as today for the driver jars), `kotlin.stdlib.default.dependency=false`,
  nothing packed, no relocation. The `plugin.serialization` Gradle plugin goes (only `JsonObject` builders are
  used). If the Kotlin 2.3.21 compiler cannot read the client's 2.4.21 library, move the Kotlin Gradle plugin to
  2.4.x; do not pack a second standard library.
- `plugin.xml`: id `io.github.safeuq.intellij.inspector`, name "intellij-inspector", vendor "Safeuq Mohamed"
  (never a JetBrains vendor name), `since-build="263"`, the library modules above as dependencies, the dev plugin's
  inspector module as an optional one (the property tool says so when it is missing), and one application listener
  on `com.intellij.ide.AppLifecycleListener`.
- The listener starts the server only when the system property `intellij.inspector.portFile` is set (added to the
  scratch app's `IJ_JAVA_OPTIONS`). Without it the plugin does nothing at all. With it: `McpServer` on 127.0.0.1,
  any free port, and `<port> <process id>` written to that file, as today.
- Installed by a Gradle task, `installPlugin -PpluginsDir=<the scratch idea.plugins.path>`, which copies
  `intellij-inspector/lib/intellij-inspector.jar` there. Never into an app bundle, never into a folder of the user's.
- The stdio bridge (`mcpBridge`, `Bridge.kt`) and the Claude entry `intellij-inspector` stay. The bridge runs
  outside the app with its own copies of Kotlin and the JSON library, so it becomes a second source set or
  subproject; it is not in the plugin jar.

**Tools.** Same names and arguments as today, so briefs do not change; each becomes direct code on the event thread
in place of a chain of remote calls: `list_windows`, `component_tree`, `component_properties` (the collector is
called directly as `collect(component as Component)`, so the choice between its two forms is made by the compiler),
`editor_metrics`, `screenshot`, `ui_color`, `run_action`, `show_tool_window`, `select`, `close_window`.
New, with compose-control's names and argument shapes where they overlap:

| Tool | Arguments | Does |
|---|---|---|
| `click` | `window`, `under`, optional `text` (a row of the first tree or list under it), `button` (left, right), `count` (1, 2) | queues `MOUSE_PRESSED`, `MOUSE_RELEASED`, `MOUSE_CLICKED` for the component's or the row's centre with `SwingUtilities.invokeLater` and returns at once (a button that opens a modal dialog must not hold the call); a right press is the popup trigger, as on macOS; refuses a component that is not showing or is 0 × 0; answers with what it clicked |
| `type` | `window`, `under`, `text` | inserts `text` at the end of the first text component under `under` through its document; no key events, no focus needed |

- `component_tree` gains one thing the driver could not do: for a tree or list, the row renderer's own parts
  (`getTreeCellRendererComponent` for a row, then its children's bounds), which answers row 171's open width.
- `open_file` needs the backend. The same plugin goes into the scratch backend's plugins folder with its own port
  file, and the bridge sends `open_file` there (`-Dintellij.inspector.backendPortFile`). Last phase; until then
  `open_file` answers that it is not available.
- No key presses, no drag, no scroll, no move: not needed yet.

**Rules, unchanged, and written into the tool descriptions:** scratch apps only, each with its own four `idea.*`
folders; never the user's IntelliJ or Gateway settings, never ports 5993 or 5996; never Apply, OK, Connect, Next,
Yes or a settings control; `type` for search fields only; a session that is not sure whether a control changes
state asks fable first. The server has no password, as the JMX port had none: 127.0.0.1 only, and the app is
stopped right after reading.

**Phases, each reported before the next:**
0. A plugin that only starts the server with `list_windows`. Load it in a scratch JetBrains Client, a scratch
   backend and a scratch Gateway. Answer: does it load in each (the log's "Loaded custom plugins" line); does any
   consent or third-party-plugin dialog show (`ProductPluginInitContext` has a privacy note for third-party
   plugins; if one shows, stop and report, press nothing); do the client's Kotlin and JSON library resolve; is the
   port file written; does `AppLifecycleListener` fire in all three, and at which callback.
1. The reading tools, with the tests that exist today moved over; live parity against the numbers in the addenda
   above (Settings tree rows 25 apart, `component_properties` of the tree, `editor_metrics` 21 / 15).
2. `click`, `type` and the renderer parts, with the five live checks of the withdrawn addendum (a button that
   opens a screen, a double click that expands a folder, a right click's menu in a window that is not active,
   Search Everywhere with typed text, and whether the frame ever becomes active).
3. `open_file` through the backend's copy; then the driver code, the JMX options in the README and the
   `clientJmx` options are removed, and the README says how to install and start.

## Addendum 2026-12-05 15:03 IST: plugin phases 0 and 1 built and checked live (runtime, row 186)

**Phase 0, intellij-inspector a19bad2.** A `plugin/` subproject next to the driver tool. Its jar holds only our
classes and `META-INF/plugin.xml`. It is compiled `compileOnly` against every jar of the client's `lib`, and Gradle's
own `kotlin-stdlib` is excluded from the four classpaths. (Excluding it from *all* configurations broke the Kotlin
compiler's own classpath snapshots: "kotlin/jvm/internal/Intrinsics".) The Kotlin 2.3.21 compiler builds against
the client's 2.4.21 with no warning, so the Gradle plugin stays at 2.3.21. `installPlugin -PpluginsDir=<…>`
refuses a folder outside a scratchpad.

**The plan's descriptor was refused.** `<dependencies><module name="intellij.platform.ide.core"/><module
name="intellij.libraries.kotlinx.serialization.json"/>` gave this, in the client and in the backend:

```
SEVERE … io.github.safeuq.intellij.inspector isn't loaded: it has no namespace specified and depends on module
'intellij.platform.ide.core' which is registered in 'com.intellij' plugin with internal visibility in namespace 'jetbrains'
```

The JSON library's own descriptor also says `visibility="internal"`. Declaring the `jetbrains` namespace would pose
as JetBrains, so that was not done. The fix is the old form `<depends>com.intellij.modules.platform</depends>`:
`ProductPluginInitContext.kt` (`contentModulesExtractedInCorePluginWhichCanBeUsedFromExternalPlugins`) adds the core
modules to any plugin that depends on the platform this way, and the core class loader has Kotlin and the JSON
library. Nothing is packed. Confirmed by the coordinator.

| App | Loads ("Loaded custom plugins") | Dialog at start | Callbacks, in order | Server starts at | list_windows |
|---|---|---|---|---|---|
| Scratch JetBrains Client 263.7307.200 | yes | none | appFrameCreated, appStarted | appFrameCreated, +1.8 s | IdeFrameImpl "smoke", scale 2.0, active false |
| Scratch backend (IntelliJ 263.7307.200, remote-dev-server) | yes | none | appFrameCreated, appStarted | appFrameCreated, +1.3 s | IdeFrameImpl "smoke", scale 1.0, active false |
| Scratch Gateway 263.7307.184 (own four folders, ui's r173 options without JMX) | yes | none | appFrameCreated, appStarted, welcomeScreenDisplayed | appFrameCreated, +0.7 s | GatewayWelcomeFrame "Welcome to JetBrains Gateway", scale 2.0, active false |

- Without `-Dintellij.inspector.portFile`, all three load the plugin and log "…, intellij.inspector.portFile not
  set" at each callback. No port file is written, and only the app's own ports listen.
- The port file holds `<port> <process id>`, and the server listens on 127.0.0.1 only.
- Gateway's settings folder `JetBrainsGateway2026.3` had mtime 1796315442 before and after. No Gateway of the user's
  was running, and nothing was pressed.

**Not checked in phase 0:**
- the plugin in an app whose window is active;
- whether 263's third-party-plugin privacy note shows in Gateway without ui's two options
  (`-Djb.consents.confirmation.enabled=false`, `-Djb.privacy.policy.text=<!--999.999-->`), which were used here.

**Phase 1, intellij-inspector c172cf6.** These tools are now in the plugin, read directly on the event thread:
- `list_windows`, `component_tree`, `component_properties`, `editor_metrics`;
- `screenshot` (the PNG is made in memory, with no file);
- `ui_color`, `run_action`, `show_tool_window`, `select`, `close_window`.

`open_file` answers that it comes in phase 3.

- **Shared code.** The tool list (`ToolDescriptions.kt`) and what the tools report (`Model.kt`) moved out of
  `ClientDriverTools.kt`, so both tools use the same code until phase 3.
- **The UI Inspector.** `component_properties` reaches it the way the driver's `Invoker` does:
  `PluginManagerCore.getPlugin("com.intellij.dev")`, then that `PluginMainDescriptor`'s content module
  `intellij.platform.ide.ui.inspector`, then its `pluginClassLoader`. No namespace is needed. It then calls
  `HierarchyTree$ComponentNode.createComponentNode(Component, boolean)` and
  `ComponentTreeJsonExporter.export(Object)` by their exact parameter types, so the two-forms problem cannot come
  back. If the dev plugin or the module is missing, the answer says so.

Live parity: both tools ran against one scratch client (the plugin in the client and the backend, the driver tool
over JMX 7781/7783), comparing the answers' raw bytes:

| Call | Plugin | Driver tool | Same bytes |
|---|---|---|---|
| `component_tree` Settings `SettingsTreeView$MyTree`, depth 0 | 0.02 s | 0.43 s | yes; rows 25 apart ("Appearance & Behavior" y 0, "Appearance" y 25, "Accessibility" y 50) |
| `component_properties` of that tree | 0.04 s | 0.26 s | yes (5172 bytes) |
| `component_tree` of the whole frame | 0.03 s | 1.64 s | yes (126991 bytes) |
| `component_properties` of the frame | — | — | yes |
| `editor_metrics` (Main.java, opened with the driver's open_file) | — | — | yes: lineHeight 21, ascent 15, descent 6 |
| `editor_metrics` under Terminal | — | — | yes: lineHeight 17, ascent 13 |
| `ui_color` (3 keys and one unknown) | — | — | yes |
| `screenshot` of the Settings tree | — | — | yes: 488 × 1298, 82780 bytes |
| `select` "Appearance" | — | — | both "selected row 1" |

**Found and fixed in both tools:** the frame's `component_tree` showed a local path. An editor component's class
name comes from its `toString()`, `EditorComponent file=RdProtocolFile: /private/…`, and was not masked.
`NodeInfo.toJson` now masks the class like every other text, with a test that failed first. Tests: 23 total,
23 passed, 0 skipped, 0 failed (driver tool 18, plugin 5); spotlessCheck passes.

**Not checked in phase 1:**
- the plugin's tools in Gateway or in the backend beyond `list_windows`;
- `component_properties` in an app without `com.intellij.dev`;
- `run_action` / `show_tool_window` / `close_window` in a window that is active.

## Addendum 2026-12-05 15:11 IST: plugin phase 2 built and checked live (runtime, row 186)

**intellij-inspector ddaff8c and a7ddad2.**
- `click` posts press, release and click into the app's event queue (`Toolkit.systemEventQueue.postEvent`) for a
  component's centre, or for the centre of the row `text` of the first tree or list under it, once or twice (the
  second triple has click count 2). It answers at once and names what it clicked. A right press is the popup
  trigger. It refuses a component that is not showing or is 0 × 0.
- `type` inserts text at the end of the first showing text field, through its document.
- `run_action` is now queued with `invokeLater`, as the coordinator asked, and answers "queued <id> (not waited
  for)".
- `component_tree`: each tree row carries `parts`, the row renderer's component laid out at the row's size and
  its children down to depth 3, named by class. (a7ddad2 fixed this: IntelliJ's renderers answer `toString()`
  with their text, so the first live run showed "smoke" as the class.)
- The tool list has 13 tools, with the standing rules in the descriptions of `click` and `type`.

Tests: 31 total, 31 passed, 0 skipped, 0 failed. spotlessCheck passes.

The five live checks: a scratch client on scratch backend 5994, and a scratch Gateway (own four folders). No real
pointer, no keys, no menu item picked, no file opened from a list.

| Check | Result |
|---|---|
| 1. A button that opens a screen | Gateway's "New Connection" (`JButton`): the welcome frame switched to "Connect to SSH" (Connection, Username, Host, Port 22). The frame stayed **inactive**. Nothing on that screen was pressed; Gateway was stopped by PID. The settings folder's mtime is unchanged (1796315442). |
| 2. A double click that expands a folder | Project tree row "6: src", count 2: `src` expanded and `demo` with its four files showed. Done once with the frame active and once inactive (the second double click collapsed `src` again). |
| 3. A right click's menu in a window that is not active | Row "12: Main", right: the context menu opened (a `Popup$HeavyWeightWindow`, 321 × 943) with the frame **inactive**, and the frame stayed inactive. It also opens with the frame active. |
| 4. Search Everywhere with typed text | `run_action SearchEverywhere`, then `type` "Slow": the results showed "Slow of demo", the class Slow, "public class Slow {" and others. It works with the frame active and with it inactive. |
| 5. Does the frame ever become active? | Not through any of our calls. The client's frame was **active from its own launch** (as in rows 177 and 178) until the user switched apps. After that it stayed inactive through clicks, the menu, Search Everywhere and `type`. Gateway's frame was inactive throughout. |

**Found, not changed (for the coordinator):**
- `close_window` does not close a popup menu. A `HeavyWeightWindow` ignores WINDOW_CLOSING. A `click` on empty
  space (the project tree's centre, below its rows) closed it, with the frame active and with it inactive. The
  Search Everywhere popup *does* close with `close_window`.
- Search Everywhere restores the last query, and `type` appends to it. The second search read
  "SlowForeverForever", found nothing, and the IDE itself then ticked "Include non-project items" (we did not touch
  it). A `type` that replaces the text would need a decision: the plan says "at the end".
- `click` and `type` are in the shared tool list, so the driver tool now lists them but answers "Unknown tool"
  until phase 3 removes it.

**Not checked in phase 2:**
- the renderer-parts class-name fix live (only its test, which failed first);
- `parts` on the Settings tree (row 171's case); only the project tree was read live;
- rows of a list in `component_tree` (only trees carry rows; `click` finds list rows);
- `click` with `count` 2 on a button.

## Addendum 2026-12-05 15:18 IST: plugin phase 3, open_file and the parity run before the driver goes (runtime, row 186)

**intellij-inspector c870c74 and 5084d64.**
- `open_file` runs in the app the plugin is in. The bridge sends it to the backend's port file
  (`mcpBridge -PbackendPortFile=<file>`, property `intellij.inspector.backendPortFile`) and every other tool to
  the app's. Without a backend port file, `open_file` is a tool error that says so.
- The coordinator's three decisions after phase 2:
  - `close_window` closes a Swing popup menu's window with `MenuSelectionManager.clearSelectedPath()` and answers
    "not closed: a click on empty space closes it" if the window stays;
  - `type` sets the field's whole text (its test failed first: expected "Slow" but was "ForeverSlow");
  - driver tool listing `click`/`type`: nothing to do.
- Lists carry rows in `component_tree` too, with their renderer's parts.
- 5084d64: reading a row's `parts` lays out the tree's own shared renderer, which left its bounds at 241 × 25. The
  same run's `component_properties` of the tree then showed `cellRenderer …[,0,0,241x25…]` where the driver
  tool showed `[,-241,-25,0x0…]`. A reading tool must leave the app as it found it, so the renderer's bounds are
  now put back (its test failed first).

Tests: 36 total, 36 passed, 0 skipped, 0 failed. spotlessCheck passes.

**Parity, one run of both against the same scratch client** (after 5084d64; `parts` left out of the comparison,
as the driver tool has none):

| Call | Same bytes |
|---|---|
| `list_windows` (frame and Settings) | yes |
| `component_tree` Settings `SettingsTreeView$MyTree`, depth 0 | yes, 2404 bytes |
| `component_properties` of that tree | yes, 5215 bytes |
| `ui_color` (3 keys) | yes |
| `screenshot` of the Settings tree | yes, 110372 bytes |
| `component_tree` of the whole frame | yes, 133930 bytes |
| `editor_metrics` (Main.java) | yes: lineHeight 21, ascent 15, descent 6 |

**Row 171, the Settings row "Build, Execution, Deployment".** The tree gives the row x 3, width 241, height 25.
Its renderer `SettingsTreeView$MyRenderer` is laid out at 241 × 25 with insets left 10 and right 10 (preferred
227 × 25):

| Part | x | width | preferred width |
|---|---|---|---|
| node icon `JLabel` | 10 | 16 | 16 |
| text `SimpleColoredComponent` | 30 | 201 | 187 |
| right `JLabel` (9 × 9 preferred) | 222 | 9 | 9 |

So the text starts 4 units after the icon ends (10 + 16 = 26, text at 30).

**Plugin-only checks in the same run:**
- A list's rows: Search Everywhere's `SeResultJBList` rows are 24 high, 700 wide, at y 4, 28, 52, …, and their
  parts are `RendererPanel`, `GroupHeaderSeparator`, `SelectablePanel`. A list row's text is its element's
  `toString()`, here `SeResultListItemRow(presentation=…)`, not the text shown.
- `type` "Slow" left the field holding exactly "Slow" (screenshot); "Include non-project items" stayed unticked.
  `type` "Forever" over it gave exactly "Forever".
- Right click on the project tree's "1: smoke" opened the context menu; `close_window` on it answered "closed the
  menu", and only the frame was left.
- `open_file` "src/demo/Slow.java" through `mcpBridge -PbackendPortFile`: the backend's copy answered "opened
  1 editor(s)". The client's `editor_metrics` then read it (21 / 15), and the frame's title named the file
  (masked). The bridge listed 13 tools.

**Not checked:**
- `open_file` in Gateway (it has no backend);
- `close_window` on a JBPopup that is not a Swing menu (only the Search Everywhere popup, which closes with
  WINDOW_CLOSING).

The driver path is removed in the next commit, after telling intellij-android-ui.

## Addendum 2026-12-05 15:20 IST: the JMX driver path is removed; the plugin is the tool (runtime, row 186)

**intellij-inspector ed2b918**, after the parity run above and after intellij-android-ui said it was not mid-run.
- Removed: `ClientDriverTools.kt`, `Remotes.kt`, the JMX tool's `Main.kt`, the driver jars and `run
  -PclientJmx`.
- The root project is now the stdio bridge plus the shared tool list (`ToolDescriptions.kt`, 13 tools) and model
  (`Model.kt`); `plugin/` is the plugin.
- The README now says how to install and start: `./gradlew :plugin:installPlugin -PpluginsDir=<scratch
  idea.plugins.path>`, then the app with `-Dintellij.inspector.portFile=<repo>/build/run/intellij-inspector-mcp.port`
  (the file the registered bridge reads). For `open_file`, the backend gets its own file and the bridge gets
  `-PbackendPortFile`.

Tests: 36 total, 36 passed, 0 skipped, 0 failed. spotlessCheck passes.

**Final live run, the README's way.** A scratch client and backend wrote `build/run/intellij-inspector-mcp.port`
and `…-backend.port`. Everything went through `./gradlew --no-daemon --quiet --console=plain mcpBridge
-PbackendPortFile=…`:
- initialize gave intellij-inspector, and the bridge listed 13 tools;
- `list_windows` gave the frame "smoke";
- `open_file` "src/demo/Main.java" gave "opened 1 editor(s)" from the backend's copy;
- `editor_metrics` gave 21 / 15 / 6;
- `component_properties` under `EditorComponent` gave `PsiAwareTextEditorComponent` with its rows.

Stdout held only the JSON lines, with no local path or link. Afterwards the apps were stopped, the plugin was
removed from the scratch folders, and both port files were deleted.

**For the coordinator (part 3 of row 178, the settings entry):**
- The two `intellij-inspector` bridges already running for other sessions (started 11:16 and 11:22 IST) are
  the older build. They still forward to the same port file. Only a restarted bridge has `open_file` routing.
- The entry needs `-PbackendPortFile=<repo>/build/run/intellij-inspector-backend.port` among the proxy's Gradle
  arguments for `open_file` to work.

## Addendum 2026-12-05 15:21 IST: correction, the backend's port file needs no entry change (runtime, row 186)

The addendum above said the registered entry needs `-PbackendPortFile`. That was wrong:
`compose_hot_reload_proxy.py` passes a fixed `GRADLE_ARGUMENTS = ["--no-daemon", "--quiet", "--console=plain"]`,
so the entry cannot add one. intellij-inspector 01993ed gives `mcpBridge` a default,
`build/run/intellij-inspector-backend.port` (`-PbackendPortFile` still names another). So the entry stays as it is,
and the scratch backend is started with `-Dintellij.inspector.portFile=<repo>/build/run/intellij-inspector-backend.port`.

Checked: `mcpBridge` with no options, with no backend running, answered `open_file` with "The backend's
intellij-inspector isn't running: no live backend wrote its port file". Tests: 36 total, 36 passed, 0 skipped,
0 failed.
