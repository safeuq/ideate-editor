# Typing many lines in one go (pending row 99)

Started 2026-12-01 06:25 IST. Report: ui's row 69 step 3 run sent one ideate-window `type` call with about 40
newlines into Main.java. The log then showed "Request N to be sent again: The offset was changed beyond recovering"
39 times, the newlines were lost, and the client and the backend ended up with different text (details below).

## What ui's run looked like

From ui's step 3 implementer (its app log is gone):

| Item | Value |
|---|---|
| Input | one `type` call: a newline, then `// line 1` … `// line 40` joined by newlines, about 520 characters; line 20 is long (wider than the view) |
| Caret | Main.java tab, end of line 3 `public class Main {` (click, End, then `type`) |
| Client | c9b62fc plus the uncommitted step 3 changes (`readOnly` in place of `isConsole` in the caret and typing checks, and the early-patch replay into a new session that 3aacb28 later changed) |
| Backend | 5999, restarted 2 to 3 minutes before; the app about a minute old |
| First retry | Request 22 at 05:45:19.344 IST; the others from 22578 (05:45:23.059) to 24237 (05:45:23.633) |
| Client after | line 3 `ss Main {// line 1`, lines 4 to 21 blank, line 22 ` a very long line that goes far to the right so th` |
| Backend's saved file | line 3 `public class Main {// line 1// line 2// … // line 36`: every character arrived, no newline did |

## Runs on be33 (ideate-editor 0100823 and 3aacb28, `CLIENT_EDIT_DEBUG=1`)

Each run compares the client's text (Select All, Copy) with the backend's file after Save All.

| # | Input in one `type` call | Where | "beyond recovering" | Answers that differed | Client = backend | Text right |
|---|---|---|---|---|---|---|
| 1 | 10 newlines | after `void run() {` | 0 (1 "Caret position was changed") | 1 | yes | yes |
| 2 | 40 newlines | same | 0 | 0 | yes | yes |
| 3 | 40 lines `int aN = N;` | same | 0 | 0 | yes | yes |
| 4 | 5 blocks `if (aN > 0) {` / `foo(aN);` / `}` | same | 10 | 25 | yes | yes |
| 5 | 13 such blocks with `bar(bN, "x");` (39 newlines) | inside `run()` | 26 | 105 | yes | yes, byte for byte the same as typing it one key every 0.25 s |
| 6 | Paste (Cmd+V) of 40 lines | inside `run()` | 0 (one request) | 0 | yes | yes |
| 7 | ui's exact input | end of `public class Second {`, file opened just before | 1 | 1 | yes | yes |
| 8 | ui's exact input | end of `public class Main {`, backend 3 minutes old, app new | 1 | 1 | yes | yes |
| 9 | same as 8, with a Diff tab of Main.java open | same | 1 | 1 | yes | yes |

Two runs typed into code outside a class (after the class's closing brace). There IntelliJ itself turns
`if (b0 > 0) {` into `if (b0 > 0){` with an empty line below, also when the block is typed slowly. That is IntelliJ's
own typing behaviour on code that doesn't parse, not this bug; such runs are left out of the table.

So the bug did not reproduce on main. Fast typing gives the same text as slow typing; the only cost is retries.

## Why the retries happen (expected, as in JetBrains Client)

Example from run 5:

| Step | Client | Backend |
|---|---|---|
| 1 | sends `(` with the local guess `+'('`, then the next keys at once, each Enter carrying a caret timestamp at document version v595 as guessed locally | |
| 2 | | answers `(` with `+'('` and `+')'` (auto-close): v595 has another hash than the guess |
| 3 | rebase: undo the pending guesses, apply the answer, replay the later keys on the new text; their requests are updated but **not sent again** | already running the old requests |
| 4 | | the next Enter's timestamp names the old v595: not in its document log, "The offset was changed beyond recovering" |
| 5 | resends every pending request (the replayed ones, with the right versions) | runs them |

This is how JetBrains Client's `New` executor works (docs/edit-protocol-client.md 3 and 4.4): no limit on requests in
flight, a request sent at most twice, and on a retry every pending request is sent again. Characters are not affected
because `RdTypeKeyRequest` checks no version (docs/edit-protocol-backend.md 2.2); Enter, Backspace and paste are
editor actions, and their caret timestamp is shifted from the version it names (2.4, 3.2).

Cost seen: each differing answer replays every pending action. Run 5 wrote 44 575 debug lines for 13 blocks. Not a
correctness problem; noted for later, not changed now.

## Where ui's symptoms point

"Every character arrived, no newline did" is exactly what happens when the backend can't find the document version
that the Enter requests name, again and again:

1. The Enter's timestamp names version (value, hash) as the client counts it.
2. If that version never existed on the backend (the client's hash or value went wrong earlier), the shift fails:
   "beyond recovering". The client resends.
3. The resent Enter names the same wrong base, so it fails again. The second retry of the head request is a give-up
   (`EditSession.retry`, as JetBrains Client 4.4): its local change is undone and the request is dropped. The newline
   is gone.
4. The characters are typed by `RdTypeKeyRequest`, which checks no version, so they all land on the backend, on one
   line.
5. The client keeps its own guesses for whatever is still pending, so its text and the backend's differ.

JetBrains Client never gets here, because its versions come from the same document the backend's log records. Ideate
computes the hashes itself (`VersionHashes`), and on the day of the report the early-patch replay into a new session
was being changed (ui's uncommitted step 3 work, later 3aacb28). A wrong starting version for a freshly created
session would give exactly this picture from the first Enter on (the first retry was Request 22, right at the start).
Not proved: the app log is gone and main does not reproduce it.

## Plan

1. Safety net in `EditSession.retry`: a second "beyond recovering" for the same head request means the backend does not
   know the version the client names, which is the same as a failed version check. Instead of dropping the request
   (and then every later Enter the same way), call `outOfStep`, so the session takes the backend's text and caret
   (`getEditorStates`, docs/edit-protocol-client.md 6). The user then sees the backend's text, the same on both sides,
   and typing goes on in step. Other retry reasons ("Caret position was changed", "Selection was changed") keep
   JetBrains Client's give-up. `ClientSession` passes the retry message to `retry`.
2. Unit test in `EditSessionTest`: a session whose document hash differs from the backend's; type `a`, Enter, `b`;
   the backend answers `a`, then retries the Enter twice with "The offset was changed beyond recovering". Before the
   change the Enter is dropped and the text is `ab`; after it `outOfStep` is called.
3. Live: ui's exact input on a fresh backend, as run 8, to show nothing changed where it worked.
4. Open (pending row 99 stays open for it): if ui sees it again, keep the log with `CLIENT_EDIT_DEBUG=1`; the line
   "[edit] … ours V/v" against the backend's expected versions in the first retried request will show which side's
   version was wrong.

## Done (2026-12-01 06:24 IST)

- `EditSession.retry(requestId, message)`: a second retry of the head request whose message ends in "changed beyond
  recovering" calls `outOfStep` (the backend's state is taken) instead of dropping the request. Other second retries
  still drop it, as JetBrains Client does. `ClientSession` passes `RdRetryResponse.message`.
- Tests in `EditRetryTest`: `anEnterTheBackendCantPlaceTwiceTakesTheBackendsState` (type `a`, Enter, `b`; the
  Enter is retried with "The offset was changed beyond recovering" until the session would give up; fails without the
  change with "expected 1 but was 0") and `otherSecondRetriesStillDropTheEdit` (same with "Caret position was
  changed": the Enter is dropped, text `ab`).
- Live, be33 with the change: ui's exact input at the end of `public class Main {` with a Diff tab of Main.java
  open: one "beyond recovering" retry, client text = backend text, 127 lines (87 + 40), every newline kept.
- Full jvmTest: 432 total / 428 passed / 4 skipped / 0 failed.
- Still open (row 99): the cause of the wrong version in ui's run is not proved; see step 4 of the plan.

## Addendum 2026-12-01 06:25 IST: what the user sees, a log line for the next sighting, and ui's request ids

- What the user sees when the safety net acts: the editor shows the backend's text and caret; the key being
  retried and any keys still pending are lost (they were never applied on the backend). Nothing else is shown, as in
  JetBrains Client, which shows nothing when it gives a request up (docs/edit-protocol-client.md 4.4).
- The loss is now always logged (not only with `CLIENT_EDIT_DEBUG`), once, before the backend's state is taken.
  Example: `[edit] lost action EditorEnter: the backend can't place version 3/123456789 it was sent on (12 pending,
  expects [6, 3] leaves [8, 4] ours 30/15 [...])`. Comparing that version with the backend's log line
  "Base version … is newer than / older than …" shows which side's version was wrong.
- ui's failing run left no app log and was not run with `CLIENT_EDIT_DEBUG`; only these lines are known: Request 22
  at 05:45:19.344, then 23505, 23682, 23837, 23970, 24081, 24170, 24237 between 05:45:23.318 and 23.633, each "The
  offset was changed beyond recovering". The steps between the ids are 177, 155, 133, 111, 89, 67: each smaller by
  22. Each retry sends every pending request again, so the queue lost 22 requests per retry round. With a typed key
  and its marker being 2 requests, about 11 keys (one `// line N` plus its newline) were completed or dropped
  per round, which fits Enters being given up one by one while the characters of each line went through.

## Addendum 2026-12-01 07:08 IST: a wrong file editor id in edit requests (found under row 101)

Row 101 found that Ideate guessed the text editor's id (`RdFileEditorId(composite, "text-editor", composite.index)`)
and that the guess is wrong when tabs are reopened together: seen twice on be33, e.g. Main.java in composite 3 had
`text-editor#2`. The guess went into every edit command (`RdUndoMeta` with `RdFileEditorIdStrict` in each
`RdPatchCmdStart`/`RdPatchCmdFinish`), into undo and into the action timestamps (`FileEditorTimestampModel`).

Could that explain ui's run? Partly fits, not proved:
- ui's app had been restarted shortly before with tabs reopened, the case where the guess goes wrong.
- But the "beyond recovering" retry is about the **document version** the Enter's caret timestamp names, and that
  timestamp names the text control and the document, not the file editor. So a wrong file editor id alone would
  not make the backend fail to shift the offset. It may change what the backend does with the command's undo
  group or action context; not seen to.

Fixed anyway (docs/structure-protocol.md, addendum "one source for the file editor id"): the backend's id is the only
one sent, and user actions wait for it. ui's exact input re-run once on a tab whose id was swapped: no "beyond
recovering", client text = backend text. Row 99 stays open for the version question.

## Addendum (2026-12-01, 10:42 IST): a second composite for one file held every action (row 112)

**User's report.** Main.java open (restored at connect, composite 24). A diff opened from Version Control
(composite 28). Main.java opened again through Search Everywhere: the backend logged a new composite for the same file
(`Deferred composite … backendId = 222162 … index = 29: initialization required true`, then `Text control … kind
EditorTab`, then `Composite … index = 29 model: editors [text-editor#29 …]`). After that, a click in Main.java no
longer moved the caret.

**Cause.** Two places named the old composite:
- `backendDeferredComposites` handler: `compositeIds.putIfAbsent(path, 29)` kept 24 for the path.
- `createEditSession` built `EditorIdentity.of(document, control, compositeIds[path])`, so the session guessed
  `text-editor` in composite 24. `text-editor#29` arrived and `EditorIdentity.fileEditorArrived` refused it (other
  composite), so `EditSession.perform` held every action for ever (row 101's hold).

A second form of the same bug, found on the be r66 backend (port 5999, vcs-demo):
- A file opened through Search Everywhere that has no path yet (`documentPaths` doesn't know its backend id) had no
  `compositeIds` entry when its text control came, so the guess came from the control's tab index. Long.java got
  composite 3 and `text-editor#3`; the guess (not logged then, inferred) named another composite; click and typing did nothing (shot
  r112-before-new-file-crop.png: caret stays at 1:1, nothing typed).

**Why a second composite appears.** The backend makes a new composite each time a file is opened while it has no
open composite for it: seen live, Long.java composite 1 (restored) was closed and reopened as composite 5, Main.java
composite 2 was closed and reopened as composite 6. With the diff tab open and Main.java still open, the backend on
port 5999 reused the existing composite (no second one), both with a fresh tab and with a restored tab, so the user's
exact second composite while 24 was still open was **not reproduced** here. Most likely 24 had been closed on the
backend side; this could not be confirmed from the user's log.

**Fix** (ClientSession.kt, EditSession.kt):
- `MutableMap<K, RdFileEditorCompositeId>.recordComposite(key, compositeId, lifetime)`: sets the entry (newest wins)
  and, when that composite's lifetime ends, removes it only if it is still the recorded one.
- In the `backendDeferredComposites` handler, before the composite's model: `newestComposites[fileId]` (new map, keyed
  by `RdFileId`) and, if the path is known, `compositeIds[path]` take the new composite. The deferred composite comes
  before the text control, so the session is built with it.
- `createEditSession` uses `newestComposites[fileId] ?: compositeIds[path]`.
- The model handler's `putIfAbsent` became `recordComposite`.
- An EditSession built for composite 24 is replaced: a new EditorTab text control always builds a new session
  (`editSessions[documentId] = session`), and the old control's end only removes its own session.
- Safety net: `EditSession` logs `Holding actions until the file editor id arrives (have <id>)` once per hold and
  `Running N held actions with <id>` when they run. No time limit.

**Every reader of `compositeIds`** with two composites for one file:
- `closeEditor`: removes the path's (newest) composite and removes it from `backendDeferredComposites`.
- `showEditor` / select: tells the backend the newest composite is selected and visible.
- `followBackendSelection`: finds the path by composite value; only the newest is recorded, so a selection of the
  old composite finds no path and waits in `pendingBackendSelection` (as for any unknown composite).
- `textEditorIdOf(compositeId)`: keyed by composite, not path; unchanged.
- `openDiff` ("diff:…" keys): one key per diff composite, already removed on its own termination; unchanged.
- `nameDocument` / `unnamedComposites`: sets the path to the composite seen when the path was unknown; that is the
  newest one at that time. It has no lifetime there; `closeEditor` removes it.
- `requestComposite` answer: sets the path to the answered composite (newest); unchanged.
- closed-tab path (diff termination): removes only its diff key; unchanged.
- `saveEditors` (`tabOrder.filter { it in compositeIds }`): a path whose newest composite ended is no longer saved,
  as before for closed tabs.
- `loadProblemQuickFixes`: uses the composite's file id; same file either way.

**Test.** `TwoCompositesTest`: composite 24 then 29 for one file; the session built after 29 names 29, accepts
`text-editor#29` and sends the caret move at once; the old composite's end leaves 29, the new one's end removes it.
With `putIfAbsent` put back it fails (`expected index = 29 but was index = 24`). jvmTest: total 460, passed 456,
skipped 4, failed 0.

**Live, after the fix** (port 5999, app restarted with Main.java, Long.java and notes-a.txt restored):
- At connect each restored tab held one action about 200 ms, then ran it (`Composite …: text editor index 1, not 2`,
  `Running 1 held actions …`).
- Diff opened (composite 4), Main.java again through Search Everywhere (backend reused composite 2): click moved the
  caret, ` //r112` typed, undone (r112-after-main-typed-crop.png).
- Long.java, closed earlier, opened through Search Everywhere after the diff: composite 5, `text-editor#5`, no hold;
  click and typing worked, undone (r112-after-long-typed-crop.png). notes-a.txt (never opened): composite 4 before the
  restart, worked (r112-after-new-file-crop.png).
- Diff tab closed: click and typing in Main.java worked (r112-after-diff-closed-crop.png).
- Main.java closed and reopened: composite 6, click and typing worked (r112-after-main-reopened-crop.png).
- `Cmd+Z` through the agent window works only when the editor has focus; once, after Search Everywhere, it reported
  "$Undo is disabled here" and the backspaces sent to clean up deleted real text, which a second `Cmd+Z` restored.

## Addendum 2026-12-16 11:16 IST: how JetBrains Client sends a burst of typing (issue 278)

Read from JetBrains Client 263.7307.200 bytecode (`intellij.rd.client.jar`, `intellij.rd.client.base.jar`, javap).
JetBrains Client batches nothing; it sends one request per key, at once, and doesn't wait for the answer before the
next key:

| Step | Class and call | What it means for a burst |
|---|---|---|
| A key reaches the editor | `RdClientRawTypedHandlerBase.execute` → `lifetime.launch(Dispatchers.EDT + defaultModalityState, CoroutineStart.UNDISPATCHED) { … }` | the coroutine runs on the spot up to its first suspension, then `execute` returns and the next key is handled |
| A typed character | `FrontendAsyncRawTypedHandler.executeBackendTypedAction` → `withActionContinuation { TypeKeyRequestFactory.createRequest(…); FrontendAsyncRequestExecutor.executeRequest(request) }` | the local edit and its patch are recorded and the `RdTypeKeyRequest` is submitted at once; only the coroutine waits for the answer, not the key queue |
| Enter, Backspace, paste | `FrontendAsyncEditorActionHandler.doExecuteByStrategy` → `FrontendAsyncRequestExecutor.submitRequest(request)` | the same: submitted at once, not waited on |
| Sending | `New` executor (default): one `RdRequestHolder` per `RdRequests`, no limit in flight (section 0 of docs/edit-protocol-client.md) | 40 lines = about 560 requests in flight together |
| A string at once | `EditorImpl.type(String)` and input-method commit (`replaceInputMethodText`) call `processKeyTyped0(c)` per character; commit text skips control characters (`c >= 0x20 && c != 0x7F`) | a newline is never typed as a character; it comes as Enter |

Ideate already does the same: `EditorTextTarget.typeOne` sends a typed key per character and Enter for each `'\n'`,
and `EditSession` sends every request at once (same as the `New` executor). So there is no batching to copy.

Checked again on main ea6e1301 with `TypeManyLinesLiveTest` (desktop, IntelliJ IDEA 263.7307.200 backend on 6020,
fresh `src/Main.java`): ui's input (a newline, `// line 1` … `// line 40`, line 20 wider than the view) typed at the
end of `public class Main {` in one burst, the keyboard's way.

| Run | "beyond recovering" retries | Lines with `// line` in the saved file | Client text = backend file |
|---|---|---|---|
| 1 | 1 | 40 of 40 (file 45 lines) | yes |
| 2 | 1 | 40 of 40 | yes |
| 3 | 1 | 40 of 40 | yes |

Not reproduced, as in the twelve runs above. The safety net from 2026-12-01 (`EditSession.retry` takes the backend's
state after a second "beyond recovering") and the wrong-file-editor-id fix (2a8a6b0) stay. Remaining: ui's original
run left no log, so its cause can't be proved.
