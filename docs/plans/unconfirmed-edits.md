# Unconfirmed edits go back into the file by themselves (issue 689)

Written 2026-12-24, 15:18 IST, before any code. Read from the code and IntelliJ's sources; what still has to be tried live is marked **to try**.

## What is kept

| Kept for each file | Example | Why |
|---|---|---|
| address and path | `ssh:build-server`, `/home/me/demo/src/Main.java` | finds the same file again |
| base | the whole text as the backend last confirmed it | the common side of a merge |
| result | the whole text with the edits | what the user saw last |
| hash of the saved text | SHA-256 of the text when it was last known to be on disk | see "After a kill" |

- **The base costs nothing while typing.** The oldest unanswered edit already holds the text before it (`Pending.undoState.text` in `EditSession`), a reference to the same string. When the backend changes the document in between, the pending edits are undone and run again, so that text is then the new base.
- **Written only when 530 writes today:** a look each second, at once while disconnected or in the background, else only for an edit unconfirmed at two looks. The base is written once for as long as it stays the same, the result only when it changed.
- **Where:** a folder `unconfirmed/` beside `lost-edits.json`: `noBackupFilesDir` on Android, the data folder on the desktop, mode 600, through `PrivateText`. Deleted when the edits are in the file, or on OK.
- **Limit:** base and result together at most 1,000,000 characters for a file and 4,000,000 for all. Above it 530's message stays: only the typed text, at most 20,000 characters.
- **No old format to read:** a file of 530 has none of this and is shown as today.

## The four questions

**1. A document that isn't open.** The protocol has a document's text only while an editor shows it. Replace in Files has the same limit (D48), and its way is used here: `FindFile` first, for "is gone" and "is read-only", since the backend answers a patch for a read-only file with success and doesn't apply it; then `openAt` opens the tab and `EditSession.replace` changes the text. The file had an open tab when the edits were made, so it is usually reopened anyway.

**2. After a kill of the backend.** Its documents are in memory. IntelliJ saves them when its window loses the focus, which a backend's never does, and "save when idle" is off by default. JetBrains Client sends `RdSaveAllRequest` for it; Ideate doesn't (issue 693). So the file on disk can be *older* than the base:

| Text | Example |
|---|---|
| on disk after the kill | `a` |
| base: confirmed, never saved | `a b` |
| result | `a b c` |

A merge would see "`b` was deleted by someone" and leave `b` out without a word. The hash of the saved text recognises this case: the file is exactly as last saved, so the whole result goes in. **To try:** what is on disk after typing and `kill -9`, and whether the saved version arrives in the patches (JetBrains Client reads it there: `FrontendSavedVersionListener.tryApplySavedVersionFromPatchEvent`). Without that version the text at opening is the only one known to be saved.

**3. The same file in the new session.** Not by `RdFileIdNew.backendId`: a number counted anew by each backend. Not by the project id: a backend that was only ever killed makes a new one at each start (`plans/tool-window-layout.md`). By address and absolute path, the same pair `WindowBoundsStore` uses. An address without a stable name, a join link's `127.0.0.1:5990`, can be another machine next time, and two machines can hold the same project at the same path. So the text goes in silently only for a stable address: SSH host and user, or This device. Else 530's message shows it with "Restore" beside Copy, which runs the table below.

**4. Two edits, a second client.** All unconfirmed edits of a file are one change from base to result, so their number doesn't matter. The comparison and the edit run on the rd thread in one step, so nothing comes in between here. On the backend another client can be faster: then our edit is undone and run again on the new text. `replace` would run it with its old offsets, so this one compares anew at each run and makes no change when the text fits no row any more; the kept copy then stays and the table below starts over.

## What happens

Per file, once the project is connected and the file's editor has its text; with a join link only after "Restore". The first row that fits:

| The file's text now | What happens |
|---|---|
| is the result | the kept copy is deleted, nothing is shown |
| is the base, or has the hash of the saved text | the result goes in as one edit |
| is something else, no place changed on both sides | the merged text goes in as one edit |
| changed in the same places | `showConflict(edit, base, result, now)`: 530's message until #690 |
| can't be written | IntelliJ's question to make it writable, then from the top; on No the copy stays, with 530's message |
| the file is gone | 530's message with "Create File" beside Copy |

- **Undo:** one command, so one Undo takes it back.
- **Notification:** one in all: "Restored unconfirmed changes in Main.java" with a link to the place, or "… in 3 files" with a link for each.
- **The tab** is opened in the background if D48's way allows it: the focus and the user's caret stay.
- **The kept copy is deleted only when the backend has confirmed the edit**, never when it is sent.
- **The user types before the comparison is done:** the text is compared as it is then, so it's a merge.

## The merge

IntelliJ's flow is `ApplyPatchUtil.applyContent`: already applied, applied, else a merge request with patched, base and local text. One difference: IntelliJ opens the merge window whenever the patch doesn't fit exactly, also when nothing conflicts; the user decided on 2026-12-24 that such a merge is made without a question (gets a D row with step 2).

The comparison is IntelliJ's own, from `intellij.platform.util.diff.jar` (562 KB, in the client's `lib/`, plain Kotlin): `ByLineRt.merge` with `ComparisonPolicy.DEFAULT` for the ranges, `MergeRangeUtil` for the kind of each. Only a `CONFLICT` counts as one, also when IntelliJ could resolve it word by word. `DiffTooBigException` counts as a conflict. #690 needs the same jar. **To try:** that it runs on Android, in a unit test and once on the tablet.

## Steps

1. `UnconfirmedFile` gets base, result and address; `KeptEdits` stores them. Tests: written once per base, limits, mode 600, deleted when confirmed, nothing in a log.
2. `EditSession.applyKept`: the table's first three rows as a pure function `restoredText(now, base, result, savedHash)` and the edit that calls it at each run. Tests: every row; same path and text over another join link changes nothing until Restore; a second client's change while the edit is on its way, one Undo.
3. `ClientSession` runs it after connecting, with the notification, read-only and gone. Live on the desktop: kill -9 of the app, of the backend, of both; the file changed in between in another place and in the same place.
4. D28 changed: Ideate now does put the text back. Once on the tablet.

Before step 1, issue 693 (save when leaving Ideate): it makes the case in question 2 rare, and is what JetBrains Client does.

Decided by intellij-head, 2026-12-24: 693 first, the limits, opening the tab, the merge without a question, "Restore" for join links.

## Addendum (2026-12-24, 15:22 IST): reading a file without a tab

`VfsModel.findFile` and `getContent` read a file without opening it, as Find in Files' preview does. From the backend's code (`BackendVirtualFileSystemHost.contentsToByteArrayDecompileIfNeeded` → `VirtualFile.contentsToByteArray`), not tried live:

- **It is the saved file, never the backend's unsaved document.** With `a b` typed and only `a` saved, it answers `a`.
- **An error looks like an empty file:** when reading fails, the backend logs a warning and answers no bytes. So an empty answer decides nothing.
- It answers bytes: the encoding and `\r\n` have to be turned into the document's text before comparing.

What it may decide:

| Answer | Meaning |
|---|---|
| is the result | the edits are saved; the kept copy is deleted, and no tab is opened |
| anything else | open the tab and compare the document's text, which can be newer |

The hash row can't be answered by it alone: when only Ideate ended, the backend still runs, the file is as last saved, and the unsaved document already has the confirmed text or even the edits.

It is the way to get that hash, though: read after the file's first edit and again after each save, it is the saved text. The saved version in the patches is then not needed. Runtime's shared loader (issue 596) is used for the reading.

## Addendum (2026-12-24, 15:35 IST): what is on disk after a kill, measured (issue 693)

Scratch backend 263.7307, `Main.java`, text typed in Ideate on the desktop, confirmed by the backend:

| Moment | On disk without 693 | With 693 |
|---|---|---|
| 22 s after typing | nothing | nothing |
| Ideate is left (`RdSaveAllRequest`) | nothing | the text |
| more typed, 3 s later `kill -9` of the backend | nothing, and no message | the text up to the leave |

So question 2 is a real case: the file was older than the confirmed text, and nothing told the user. 693 makes it smaller, not impossible: what was typed since the last leave is still only in the backend's memory. The hash row stays needed.

## Addendum (2026-12-24, 15:54 IST): step 1 as built, and a gap in the table

**What is on disk** is learned as JetBrains Client does it: the topic `com.intellij.save.afterDocumentSaved` brings `DocumentSaveEvent` with the file and the saved document version (`BackendDocumentSaveListener`, `FrontendDocumentSaveListener`). Example: version 3 saved, and version 3 is the text confirmed last, so that text is on disk. The version's hash can't serve as the text's hash: it is made from the chain of changes, so the same text has another one in the next session. When the saved version isn't the confirmed one, and at a file's first edit, the file is read (`readFile`). `SavedTexts` keeps the result.

**The gap:** "no place changed on both sides: the merged text goes in" is only safe when the base itself was saved.

| Text | Example |
|---|---|
| saved | `a` |
| base: confirmed, never saved | `a b` |
| result | `a b c` |
| on disk now: the backend was killed, then `git pull` | `X a` |

Merged against the base, the missing `b` looks like a deletion by someone else, and it would go without a word. So: merged without a question only if the base has the hash of the saved text. Else, and when nothing is known of the saved text, it is `showConflict`.

**The store:** `KeptEdits`, the folder `unconfirmed/` with one file per text, named by its SHA-256, and `kept.json` naming them. A text whose hash doesn't fit is never used.

Step 1 goes to main together with step 3, as nothing uses the kept texts before.

## Addendum (2026-12-24, 16:44 IST): steps 2 and 3 as built

**The comparison** is `restoredEdits` (`session/RestoredEdits.kt`), a function of the four texts. It gives one change per changed place, so breakpoints between them stay. `EditSession.putBack` sends them as one command and compares anew at each run. A kept edit also has its project (`/work/demo`), what was typed, and whether the user pressed Restore.

**Different from the plan:**

| Plan | Built | Why |
|---|---|---|
| "Create File" when the file is gone | the message says that it is missing; Restore works once it exists again | the protocol has no call that creates a file (`VfsModel`) |
| IntelliJ's question to make a read-only file writable | the message says that it is read-only; Restore tries again | the user sees why, and nothing is asked twice |
| a merge over a join link after Restore | a conflict | the file can be another machine's |
| each text in both stores | a text is either in `kept.json` or, above the limits, in `lost-edits.json` | else the message would show it twice |

**The address of a kept edit** comes from the kind of the connection, not from the shown project: the editors key names the project the connection was opened with, also after a switch to another one.

**Checked live** on the desktop with a scratch backend, each time with text typed while the backend didn't answer, then `kill -9` of the backend and the end of the app:

| The file meanwhile | Result |
|---|---|
| unchanged | the text is back, one notification, one Undo takes it away |
| changed in line 3, edits in lines 5 and 10 | all three are there, the breakpoints too |
| confirmed text never saved | that text is back as well |
| changed in the same line | nothing goes in, the message says why |
| moved away | the message says that it is missing |
| read-only | the message says so; Restore after making it writable puts the text back |
| not open in a tab | it opens and gets the text |

The rows without a question ran over a join link that was made to count as a stable address for the check. Opening a project on the This device page of a test Ideate isn't safe: it runs `remote-dev-server.sh run`, which joins only a backend with the same settings folder and else starts one with the user's.

**OK deletes nothing** (intellij-head, 2026-12-24). Example: `// end` was confirmed but not saved, ` late` typed after it, and the file changed in that line. The message shows ` late`; OK used to delete `// end` too, which it never showed.

| | Now |
|---|---|
| OK | closes the message; the kept edit stays, and the connect page names it |
| Discard, on the connect page only | deletes what it shows; its text says when there is more |
| Copy | what was typed since the last confirmation |
| Copy File | the file's whole text with the edits; only when confirmed text may never have been saved (`KeptEdit.mayHaveUnsavedText`) |
| the next connection to the project | tries again and asks once (`ConnectController.readEdits`); OK on the connect page counts for the connection after it |

There is no "Later": OK does that.

Checked live too: Restore into a changed line, OK, the next start's message, OK there, the connect page's line, and Discard, which leaves no file.

## Addendum (2026-12-24, 18:46 IST): the copy stays until the file is saved (issues 722, 723)

What the backend confirms is only in its memory until it saves, and its window is never left, so it may not save for long. A put-back text whose backend died a moment later was gone: neither in the file nor in the store.

| | Before | Now |
|---|---|---|
| the text goes back in | the copy is deleted when the backend confirms it | Ideate asks for a save (`RdSaveAllRequest`), and the copy is deleted when the file on disk has the text (`ClientSession.awaitSaved`) |
| the backend doesn't save (a modal dialog is open, or it doesn't save on switching applications) | | the copy stays until a later save, and the next connection finds the text there or puts it back |

**Colours after a put-back** (issue 723): a highlighter says which document version its places are for. One made before the backend had the edit came after it and was drawn at the old places. `ClientSession.arrived` moves it by the changes since, as `HighlighterRangeRepairer` does. One for a version that isn't here yet is taken as it is; JetBrains Client holds it back.

**Checked live over SSH** with a scratch sshd on 127.0.0.1 and a scratch backend:

| | Result |
|---|---|
| text typed while the backend was frozen, both killed, the project opened again | back in the file, one notification, the colours right; the copy was there until the file on disk had the text |
| the same line changed on disk meanwhile | nothing goes in, the message says why, the copy stays after OK |
| the backend restarted on another port with Ideate open (issue 540) | the project opens again by itself, 12 s after the kill |

## Addendum 2026-12-24 18:43 IST: a conflict opens the merge window

A conflict no longer ends in the message: the merge window of issue 690 opens (D71, `docs/plans/merge-window.md`, "step 2"). The message names a conflict only after the user closed that window. The kept text goes when the file on disk has the result (`ClientSession.awaitSaved`), or when the user takes the file's side.

## Addendum (2026-12-24, 19:27 IST): only the file on disk counts (issue 722)

The backend's word that it saved (`afterDocumentSaved`) comes before the write: IntelliJ 263 writes files in the background (`AsyncableLocalFileSystemImpl`, `ContentWriteTask`). When the write fails, e.g. for a read-only file or a full disk, it only logs that and loads the old text again. The addendum of 18:46 took such a save for a good one, deleted the copy, and the text was nowhere any more.

`ClientSession.awaitSaved` now has the backend save this one file (`SaveDocument`, not `RdSaveAllRequest`, which saved the user's other files too). It reads the file one second later and up to three times, again after each further save, each time with `forceVfsRefresh`: the backend compares with the real disk first. A refresh during the write changes nothing, as `getAttributes` answers for the text being written.

| The file has | Then |
|---|---|
| the edits, whatever else changed; also without the trailing spaces or with the last line break that saving adds or takes | the copy goes |
| the text that the saved document version had, e.g. the user changed the line again | the copy goes |
| the same old text as the editor | the save failed: the copy stays, the message says so, and Restore tries again |
| anything else, e.g. it isn't written yet | the copy stays, and the next save is looked at; else the next connection |

Known limit: a write that takes longer than a second and then fails counts as done, since the backend answers with the text it is still writing.

**Checked live over SSH:**

| | Result |
|---|---|
| a normal file | on disk at 19:25:54, the copy gone at 19:25:55 |
| `chmod 444` before the save, with the backend's file watcher stopped | "Cannot save" in the backend's log, the copy stays, the message says "the file is read-only" |
| `chmod 644`, then Restore in that message | on disk at 19:27:25, the copy gone at 19:27:26 |

The backend removing trailing spaces is only tested, not seen live: it leaves the caret's line alone.

## Addendum (2026-12-24, 19:44 IST): a slow write that fails, and a copy that isn't needed (issue 722)

**A slow write.** While the backend still writes, it answers with the new text. The copy now goes only when a second read, 10 s after the first one that had the text, has it too. This replaces the known limit of the addendum before: only a write that fails after more than about 11 s still counts as done.

**A connection that ends in those 10 s.** The copy stays. The next connection finds the text in the file and deletes the copy after the same two reads, without a word. That was so only when the file was exactly the kept result. With more typed since, `ClientSession.putBack` opened a tab, or said "the file is read-only". It now asks `restoredEdits` first.

| Then | What the user sees |
|---|---|
| over SSH or on This device | nothing in the project; until then the connect page's line names the file |
| over a join link | the message with Restore, as for every kept text there (D68): Ideate can't know that it is the same machine |

**Checked live over SSH:** a read-only file that had the kept text and a change in another line. No message, no balloon; the copy was gone 11 s after the project opened.

## Addendum (2026-12-24, 20:10 IST): a confirmed line that was never saved (issue 744)

`awaitSaved` compared the file on disk with the kept edits by merging them, also when the text they
were typed on was never on disk itself. A confirmed line that was never saved then looked like
someone's deletion, and the kept copy went while nothing had been written:

| | Text |
|---|---|
| On disk | `1` |
| Confirmed, never saved | `X`, `1`, `foo` |
| Kept (`foo` deleted, not confirmed) | `X`, `1` |

It now has `putBack`'s condition (`restoredEdits`): it merges only when that text was on disk. Else
the whole text counts, or the text of a save the backend told of. Found by reading and shown with a
test, not seen in the running app.

## Addendum 2026-12-24 20:27 IST: no question without the window (issue 727)

The table of outcomes above still holds, but what it sends to the message now opens the merge window (`merge-window.md`, D71). Restore is gone: over a join link the window's Apply Changes is the yes. Where merging the kept text into the file on disk changes nothing, the text goes without a window, also over a join link. Text kept without its file's text can't be merged: a notification names the file, and its Show Text opens the typed text.

## Addendum 2026-12-24 20:41 IST: what the live look at issue 727 showed

| Seen | Reason | Now |
|---|---|---|
| Text put back into a file whose tab isn't selected wasn't saved; the copy stayed kept | `ActionManagerImpl.performWithActionCallbacks` skips an action whose editor isn't showing ("target component is not showing") | `SaveDocument` is sent with the place `TouchBarGeneral`, the only one that check lets through |
| A file made through IJent was unknown to the backend for 13.5 s | `BackendVirtualFileSystemHost`'s `findFile` refreshes only a file it finds, also with `forceVfsRefresh` | the nearest folder it knows is looked up first, which refreshes that folder |
| A folder with the file's name was shown as an empty file | the backend finds a folder like a file and reads it as empty | IJent is asked whether an empty file is a folder; then it counts as deleted, and Apply Changes says that the name is taken |

The first one was there since issue 722: earlier tries had the file's tab selected.

Seen again in the running app over a join link (2026-12-24, 20:51 IST), with the three changes: the new file had its text on disk 0.31 s after it was made; a deleted, a read-only and an unchanged file in tabs that weren't selected were saved and their copies dropped; for the folder, Apply Changes wrote nothing and said that the name is a folder or a link now. The wand joined `int second = 22;` and `long second = 2;` to `long second = 22;`.

## Addendum (2026-12-28, 20:16 IST): text the backend confirmed but hasn't saved to disk (issue 1033)

An edit the backend confirmed is in the backend's document, and not on disk until the backend saves.
What happened to such text, each time with the red error mark of the new text on screen, which shows
that it had reached the backend:

| What ended | Client | The text on disk afterwards |
|---|---|---|
| The backend, by `SIGTERM` | Ideate, 2 runs | no |
| The backend, by `SIGTERM` | JetBrains Client, 1 run | no |
| The backend, by `kill -9` | Ideate, 1 run | no |
| The backend, by `remote-dev-server.sh stop`, the command behind Ideate's Stop | Ideate, 1 run | yes |
| Ideate, by `kill -9`; the backend goes on | Ideate, 1 run | yes, seen after 5 s |

- **A client that goes away:** the backend saves all documents when the client's connection has
  ended (`RdServerConnectionManager.prepareWireBeforeAttach`). Leaving the app also asks for a save
  (`RdSaveAllRequest`), on the desktop and on Android.
- **A backend that is stopped from outside** saves nothing on `SIGTERM`, with either client.
- **Decision:** no change; Ideate does what IntelliJ does. Stop in Ideate saves first.
- **From the source only:** the save before a run or a build, and the save when idle
  (`autoSaveIfInactive`, off by default, 15 s).
- **Not tried:** a network that breaks while both sides go on.
