# Tests against a fake backend, and the test rows around them (pending rows 113, 116, 118 part 2, 122, 143)

Started 2026-12-02 18:14 IST, on the user's request "Research & plan for 113 and related entities". This file is
the plan for row 113 and says what changes for the rows around it. It builds on
[`regression-tests.md`](regression-tests.md) (the first proposal, and the addendum listing the 15 live tests) and
does not replace it. **Nothing here is built.** Everything under "Checked" was read or run; everything else is a
plan and says so.

## What the user asked for, in their words

- 2026-12-01, after row 112: "Are we actively adding unit test so the failure doesn't happen again?"
- 2026-12-02, row 114: "Make sure when fixing this, this cannot be broken again".
- 2026-12-02: "would a mock backend solve this?" Answer given: partly. A mock keeps a fixed bug fixed. It cannot
  tell us whether the real backend accepts what Ideate sends.

## The rows this covers

| Row | What it is | What this plan does with it |
|---|---|---|
| 113 | Tests that replay backend message sequences | Phases 1 to 4: the fake backend and the first cases |
| 118 part 2 | A test with two project sessions on one connection that runs the whole of `createModels` | Phase 1's first test |
| 122 | Nothing runs on Android's own runtime | Phase 5: two desktop-side checks first, an emulator test last |
| 143 | Four live desktop tests that already failed before 2026-12-02 | Phase 6 |
| 116 | Backend tests with a downloaded backend | Phase 7, last; the licence question first |

## Checked (2026-12-02)

1. **Two rd protocols in one process work with Ideate's models.** A test (written, run, then removed; its code is
   below) made a client `Protocol` (`IdKind.Client`) and a second one as the backend (`IdKind.Server`), joined by a
   wire that copies each message's bytes to the other side. The backend side did
   `backend.solutionModel.solutions[1] = Solution(RdProjectId("p-alpha"), RdOpenSolution(RdCodeWithMeProject("alpha",
   "user", "kernel-alpha", "/work/alpha", "/work/alpha"), false), emptyList())` and then removed it. The client's
   `solutionModel.solutions.view` saw `added 1 p-alpha /work/alpha` and then `removed 1`. Run:
   `./gradlew :compose:jvmTest --tests '*FakeBackendSpikeTest*'`, 1 test, 0 failures, 0.09 s.
2. **The pieces come from jars the build already has** (`intellij.libraries.rd.framework.jar`,
   `intellij.libraries.rd.core.jar`, `intellij.rd.ide.model.generated.jar`): `WireBase` is public with an abstract
   `send(RdId, (AbstractBuffer) -> Unit)` and a protected `messageBroker` whose `dispatch(id, buffer, null)` hands a
   message to the protocol; `SynchronousScheduler` and `SingleThreadScheduler` are there; `Solution` has a public
   constructor `(RdProjectId, RdSolutionOpenStrategy, List<SolutionModelExtension>)`; the generated models are the
   same classes on both sides, so the fake backend uses the API the real backend uses.
3. **Where Ideate makes its protocol**: `BackendConnection.open` (session/BackendConnection.kt, lines 162 to 195)
   opens the socket (`Connection.open`), wraps it in `SplitWire`, makes a `SingleThreadScheduler(lifetime, "rd")`
   and `Protocol("ThinClient", Serializers(ProtocolMarshallers), Identities(IdKind.Client), rdScheduler, wire,
   lifetime)`, and stores `protocol` and `scheduler` in private fields. Nothing else can set them.
4. **How a session gets the protocol**: `ClientSession.connect()` (ClientSession.kt, near line 1910). With
   `sharedConnection != null` it calls `sharedConnection.attach(lifetime, lost) { protocol -> runStartStep(
   "createModels") { createModels(protocol) } }`; otherwise `connection.open(onAccepted, lost) { … }` with the same
   body. `createModels` is about 670 lines and binds, among others, `solutionModel.solutions`, `asyncActionsModel`,
   `documentsOperationModel`, `vfsModel`, `clipboardModel`, `fleetRpcModel`, `uIAutomationInteractionModel`.
5. **Tests today build a `ClientSession` without connecting** (`StartStepTest`, `ShortcutAnswerTest`,
   `ProjectFailedTest`: `ClientSession(JoinLink("127.0.0.1", 1, "token", "AB", "tcp://127.0.0.1:1"), initialFile =
   null)`), and test functions pulled out of it (`recordComposite`, `failureStep`, `adviseActionRegistrations`).
   None runs `createModels`.
6. **rd can print what it receives and sends**: `ConsoleLoggerFactory` (rd core) has `minLevelToLog` and
   `traceCategories`, and the reactive classes (`RdMap`, `RdSignal`, …) log `onWireReceived` lines with ` :: key =
   ` and ` :: value = `. Ideate does not turn this on anywhere. Not run yet: what the lines look like in Ideate's
   log.
7. The 15 live desktop tests, their fixtures and "one backend per test" are in the addendum of
   `regression-tests.md` (2026-12-02 05:31 IST).

The removed proof test, for the implementer of phase 1 (it is the seed of `PairedWire`):

```kotlin
private class PairedWire : WireBase() {
  lateinit var counterpart: PairedWire
  init { connected.set(true) }
  override fun send(id: RdId, writer: (AbstractBuffer) -> Unit) {
    val buffer = UnsafeBuffer(ByteArray(256))
    contexts.writeCurrentMessageContext(buffer)   // as SplitWire.send does
    writer(buffer)
    counterpart.receive(id, buffer.getArray().copyOf(buffer.position))
  }
  fun receive(id: RdId, bytes: ByteArray) = messageBroker.dispatch(id, UnsafeBuffer(bytes), null)
}
```

## The idea

Three kinds of test, cheapest first. A fix takes the first kind that can fail without it.

| Kind | What runs | Where | Example |
|---|---|---|---|
| 1. Function test (exists) | One function, no protocol | `:compose:jvmTest`, `:desktop:test` | `failureStep(...)`, `usage of recordComposite` in `TwoCompositesTest` |
| 2. Fake backend test (new, this plan) | A real `ClientSession` (or two) with its real `createModels`, joined in the test's process to a second rd protocol that the test drives as the backend | `:compose:jvmTest` | "the backend adds a second composite for Main.java; a click then moves the caret" |
| 3. Live test (exists, 15 of them) | The real app against a real backend | `:desktop:test` with `DRIVER_LINK` | `ConsoleRunTest.programOutputArrives` |

Why a second protocol and not recorded bytes: rd gives every model an id made from counters on both sides. A
recording of raw messages only replays while the client creates its models in exactly the recorded order, so any
unrelated change would break every recording. With a real second protocol the ids are made by rd itself, and a test
reads as what the backend does ("add a solution", "add a composite"), not as bytes.

What kind 2 cannot do, and kind 3 stays for: anything decided by the real backend's code. Examples from the night of
2026-12-02: row 101 (the backend refused a select with a guessed editor id), row 146 (Show Diff answered disabled
in the project's context), row 29 (an empty filter reset the user's hidden types). A fake backend only knows such
a rule after someone wrote it into the test.

## Phase 1: the seam, the harness, and the two-session test (rows 113 and 118 part 2)

Main code, one change. In `BackendConnection` split `open` in two:

- `internal fun openOn(wire: WireBase, rdScheduler: IScheduler, onReady: (IProtocol) -> Unit)`: makes the
  `Protocol` exactly as today, sets `scheduler` and `protocol`, queues `onReady`. No socket.
- `open(onAccepted, onLost, onReady)`: as today up to the `SplitWire`, then `lifetime.onTermination {
  wire.terminate() }`, `openOn(wire, SingleThreadScheduler(lifetime, "rd"), onReady)`, `wire.start()` in the order
  it has now. No behaviour change; the whole test suite must pass unchanged.

Test code, in `compose/src/jvmTest/kotlin/io/github/safeuq/ideate/client/testing/`:

| File | What it holds |
|---|---|
| `PairedWire.kt` | The class above, with one addition: each side delivers on its own protocol's scheduler (`scheduler.queue { messageBroker.dispatch(...) }`), so the client's handlers run on the client's rd thread as in the app |
| `FakeBackend.kt` | `class FakeBackend`: a `LifetimeDefinition`, the client `BackendConnection` opened with `openOn`, the backend `Protocol` (`IdKind.Server`, `Serializers(ProtocolMarshallers)`), and `fun backend(action: (IProtocol) -> Unit)` that runs `action` on the backend's scheduler |
| `FakeBackend.kt` | `fun settle()`: waits until both schedulers have nothing queued, by queueing a marker on the backend, then on the client, and repeating until one full round passes with no new message counted by the wires; fails after 5 s naming which side was still busy |
| `FakeBackend.kt` | `fun session(project: String): ClientSession`: `ClientSession(link, initialFile = null, project = project, sharedConnection = connection)` then `start()`; and `fun close()` ending the lifetime |
| `BackendScenes.kt` | Small functions that do what the backend does, added only when a test needs one. First: `fun IProtocol.addSolution(key: Int, hostPath: String): Solution` (the `Solution(...)` call from "Checked" 1) |

Schedulers: both sides use a real `SingleThreadScheduler`, as the app does, not `SynchronousScheduler`:
`ClientSession` also calls `onRd` from its own timer threads (`markupTimer`, the breadcrumb delay), and with a
synchronous scheduler those would run rd code on two threads at once.

Tests (`compose/src/jvmTest/.../session/FakeBackendTest.kt`):

1. `oneSessionMakesItsModelsOnASilentBackend`: `FakeBackend().session("/work/alpha")`, `settle()`, then
   `state.value.startFailure == null`. This is the first time `createModels` runs in a test. Expect to find
   places that assume an answer; each is either fixed in the helper (the fake answers) or written into "Found
   while building" below.
2. `twoProjectsOnOneConnectionBothMakeTheirModels` (row 118 part 2): two solutions added, two sessions, `settle()`,
   both `startFailure == null`, and each session's `openProjects` lists both paths. **Failing-first check**: put
   `registerActions.advise(lifetime, KeymapShortcuts::backendRegistered)` back in place of
   `adviseActionRegistrations` (the bug of row 114, fixed in 9e3ddd1); the test must fail with "Duplicate handler".
3. `theConnectionEndingDoesNotSwitchProjects` (row 144): two sessions, the second shown, end the fake backend's
   lifetime; no `onProjectSwitch` call, no exception. Failing-first check: remove the `isAlive` gate of 7788468.

Done when: the three tests pass, each failing-first check was run and written into the commit message with its
failure text, `:compose:jvmTest` and `:desktop:test` totals reported, three spotless checks clean.

## Phase 2: editor cases (row 113's first cases)

Each test adds what it needs to `BackendScenes.kt`; nothing is added ahead of a test.

| Test | Scene functions it needs | Bug it guards | Failing-first check |
|---|---|---|---|
| `aSecondCompositeForOneFileIsUsed` | `openDocument(path, text)` (`documentsModel.documents`, a text control), `addComposite(fileId, compositeId)` (`fileEditorsModel.backendDeferredComposites`) | Row 112: Main.java had composite 24, then 29 after a diff tab; the click did nothing | `recordComposite` back to `putIfAbsent` (5ac8641) |
| `actionsWaitForTheFileEditorId` | `setCompositeModel(compositeId, editors)` arriving after the text control | Row 101: edit commands carried a guessed editor id | the hold removed (2a8a6b0) |
| `aLibraryTabIsFoundByItsUrl` | a `vfsModel` answer for `findFile` | Row 149: `String.class` dropped from the saved tabs | the URL lookup removed (f24df38) |

The fake answers calls (`findFile`, action updates) by setting a handler on the backend side's `RdCall`, the way
the backend does (`call.set { … }`); one helper, `answer(call) { request -> response }`.

Done when: as phase 1, per test.

## Phase 3: seeing what the real backend sends (so scenes are written from facts)

- A switch `CLIENT_PROTOCOL_TRACE=1` (read in `BackendConnection.open`): sets rd's
  `ConsoleLoggerFactory.traceCategories` to the receive and send categories and `minLevelToLog` to trace, so each
  message is one line in the app log (`~/Library/Logs/Ideate/ideate.log`, or `<ideate.data>/logs/ideate.log`). The
  log's masking of join links (row 115) already applies. First step: one logging-only run to see the real line
  format and write three example lines into this file.
- A section in this file, "From a trace to a scene": for each scene function, the trace lines it stands for.
- Standing rule for implementers: a bug that depends on message order is fixed with the trace of the failing run
  attached to the pending row (masked), and the scene written from it.

## Phase 4: the screen on a fake backend

`ClientScreen` composed in a desktop test (`:desktop:test`, as `PopupWindowTest` composes real windows) with a
`ClientSession` from `FakeBackend`. First case: a backend popup closes and the editor has the keys again (row 124's
second fix, which has no test today because "it needs a ClientSession with a backend popup model").

Not planned in detail; to be written as an addendum after phase 2 shows how much of the screen starts on a silent
backend.

## Phase 5: Android's own runtime (row 122)

Cheapest first; the first two need no device.

1. `RegexSourceTest` in `:compose:jvmTest`: reads every `.kt` file under `compose/src/commonMain`,
   `android/src/main` and `desktop/src/main`, takes each `Regex("…")`, `"…".toRegex()` and `Regex("""…""")`
   literal, and fails on a `}` that is not escaped and does not close a `{n}`, `{n,}` or `{n,m}` quantifier. This
   is the exact pattern that crashed Android in 2ce588c (ICU rejects it, the JVM accepts it). Failing-first check:
   put the lone `}` of `ProblemsView.countMessage` back (00bea06).
2. `ApkContentsTest` as a Gradle check on `:android:assembleDebug`: the APK holds
   `messages/IdeateBundle.properties` and the theme and keymap files the app reads by name.
3. An instrumented test task (`:android:connectedDebugAndroidTest`) that starts the app on an emulator and reads
   the connect page's title. Only on demand; it needs an emulator.

Not known: whether more ICU-only differences exist than the brace (possessive quantifiers, named groups,
`\R`). Item 1 only guards the one that bit us; write others in when found.

## Phase 6: the four live tests that already failed (row 143)

From the addendum of `regression-tests.md`: `runTabs` (a fixed-pixel Rerun click), `closeRunningTab` and
`terminateRunningTab` (the backend's "process running" dialog never comes), `buildTree` (successful steps already
show). Fix each, or delete it and say why in the row. Then a script `scripts/live-tests.sh` that starts one scratch
backend per test (own port, `-Didea.project.path=<scratch folder>`, own `idea.*` paths), reads the join link into
a variable only, runs the one test, and stops the backend; it prints total / passed / failed. Run before each
release DMG.

## Phase 7: the downloaded backend (row 116), last

Unchanged from `regression-tests.md` ("Downloading the backend"), with two corrections from 2026-12-02:

- "One backend is shared by all tests of a run" is wrong: a backend refuses a second new client. One backend per
  test, as `scripts/live-tests.sh` does.
- It is only needed on a machine with no IntelliJ IDEA 263.7307.200; on the user's Mac the live tests use the
  installed copy with scratch folders. So it waits until such a machine exists.
- First step stays the licence check: whether a downloaded IntelliJ IDEA with an empty config folder accepts a
  client.

## Left out on purpose

- **A fake at the socket level** (a server the app really connects to). It would also cover `Connection.open`,
  the handshake and `SplitWire`, but it must speak the frame format and the join handshake, and those parts have
  not been a source of bugs. Add it if one appears there.
- **Fleet RPC and Lux.** Search Everywhere, completion and the backend-drawn panels talk over `fleetRpcModel` and
  the Lux protocol. On a silent fake backend they get no answer. Not looked into: whether a fake for the Fleet
  kernel is cheap. `SearchEverywhere` and `SearchKernel` keep their function tests until then.

## Not known yet

- Whether `createModels` finishes on a silent backend, or waits somewhere for an answer. Phase 1's first test
  finds out.
- Whether a session made with `sharedConnection` differs from the first session of a connection in a way that
  matters for a test (it takes the `attach` path, not `open`). If it does, `ClientSession` gets a second seam;
  write it here.
- The trace's line format (phase 3).
- How long the fake backend tests take in total; the proof test took 0.09 s.

## The rule for fixes, updated

Every bug fix lands with a test that fails without the fix (user, 2026-12-01). Take the first that can fail:
a function test; a fake backend test (from phase 1 on); a live test. If none can, the pending row says why in one
sentence. "The test fails only because the function is new" does not count (row 150's first test); say so and add
the live check.

## Found while building

(Empty. Implementers append here, dated, what phase 1's first test turns up.)

### 2026-12-03 23:37 IST, phase 1 built (runtime)

- **`createModels` finishes on a silent backend.** `oneSessionMakesItsModelsOnASilentBackend` passes with no
  answer from the fake: no place in `createModels` waits for one. "Not known yet" item 1 is answered.
- **The jvmTest classpath lacked the Fleet jars.** The app has them at run time (desktop `implementation`, compose
  `compileOnly`); jvmTest did not, and binding a solution failed on the rd thread with `NoClassDefFoundError:
  fleet/util/UID` (from `SearchKernel`'s initialiser). compose/build.gradle.kts now adds `fleetJars` to
  `jvmTest.dependencies`. Build file only, no main code.
- **`PairedWire` dispatches at once, not through `scheduler.queue`.** rd's `MessageBroker.dispatch` already queues
  each message on the scheduler of the model it is for, as it does for SplitWire's reader thread. Queueing the
  dispatch as well (this plan's first text) put the handlers one step behind `settle()`'s marker: `settle()`
  returned with the solutions still on their way, and the two-project test saw one project.
- **`settle()` needs two quiet rounds in a row**, not one: a handler can queue more work before it sends.
- **`close()` waits for `LifetimeStatus.Terminated`.** `isAlive` is false as soon as termination starts, while the
  solutions' termination actions (row 144's project switch) still run. Waiting on `isAlive` let the row 144 check
  pass with the bug put back (the log said "switching to /work/alpha", the assertion had already run).
- **The `sharedConnection` path.** Every `FakeBackend.session` attaches (`BackendConnection.attach`), as a second
  project's session does in the app. The first session of a real connection goes through `open` instead; inside
  `createModels` the differences are the `projectId` lookup at the start, `projectClosed` on a solution's end and
  `stop()`. None mattered for the three tests, so there is no second seam. A test about the first session's own
  path would need one.
- **`openOn` order.** `open` now sets `scheduler` and `protocol` and queues `onReady` before `wire.start()`; before,
  `wire.start()` came first. A message that arrives before its model is bound is kept by the broker until it binds,
  so nothing changes; the whole suite passes unchanged.
- **Both sides use the client's generated classes.** On the fake backend `solutionModel.solutions` reports
  `master = false`. The solutions map works this way; a later scene for a map or property where the real backend
  is the master side may need `master` set on the backend side.
- Time: the three tests take 0.24 to 0.31 s together (5 runs).

### 2026-12-03 23:39 IST, correction: `open` keeps its old order (runtime, after fable's review)

The phase 1 text above ("then `lifetime.onTermination { wire.terminate() }`, `openOn(...)`, `wire.start()`") and
the 23:37 addendum's "`openOn` order" item describe the order of 9c968fe, which started the wire after `onReady`
was queued. That is withdrawn. `open` again does, as before phase 1: make the `Protocol`, `wire.start()`, set
`scheduler` and `protocol`, queue `onReady`. `openOn` has a fourth parameter, `started: () -> Unit = {}`, called
right after the `Protocol` is made and before the fields are set; `open` passes `wire::start`, and the fake
backend passes nothing. Reason: in 9c968fe `onReady` could run before `SplitWire.start()` had set `connected`,
the socket's idle timeout and the reader and ping threads, and phase 1 was to change no behaviour.

### 2026-12-03 23:44 IST, Settings scenes for row 157 steps C and D (runtime)

Agreed with ui before writing (ui's step C implementer writes the RemoteSettings tests on them):

- `FakeBackend.client { }`: runs on the client's rd thread and waits, for calls such as RemoteSettings that must
  run there.
- `BackendScenes.kt`: `settingsPages(projectId)` and `settingsGroups()` (four real pages from
  `settings-host-pages.tsv`: preferences.general with http.proxy under it, editor.breadcrumbs, preferences.pluginManager;
  groups appearance and editor), `IProtocol.addSettingsSession(projectId, pages, groups)`, and
  `RemoteSettingsSession.answerSettings(lifetime, content)` giving a `SettingsBackend`: it answers every new
  `contentComponent` with `BeControlConfigurableComponentContent` (a `BeLabel`, no Lux panel), `setModified(id,
  value)`, and `seen`, the order the backend saw ("model added", "content asked", "content released",
  "checkIsModified", "page apply", "page reset", "session show", "session apply", "session cancel", "model removed").
- They are written against the generated model, not RemoteSettings' method names, and checked the same way:
  `SettingsScenesTest` drives the client's `ConfigurableModel` directly. Answering only the first content request
  fails it.

## Addendum (2026-12-09, 00:02 IST)

Phase 5 status (2026-12-09): item 1 is built as `RegexSourceTest` in `:compose:jvmTest` (939aac1): it reads
every regex literal under `compose/src/commonMain`, `android/src/main` and `desktop/src/main` (37 read, 3 with
unescaped templates skipped), and fails on a `}` that Android's ICU rejects and the JVM accepts, the 00bea06
bug. Item 2 is built as the Gradle task `checkApkResources` (cbeba38), a verification task finalized by
`:android:assembleDebug`, not as a test class: it fails when `ideate-debug.apk` lacks any file under
`compose/src/commonMain/resources` and lists the missing paths. Item 3 (the instrumented emulator test) is
still not built.
