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
