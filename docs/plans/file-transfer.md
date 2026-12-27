# Files between Ideate's computer and the backend (issues 938, 869)

Plan, 2026-12-27 19:18 IST. Nothing here is built yet, and JetBrains Client's behaviour below was not tried live yet, see
"To check". The version is 263.7307.200.

Three ways to start a copy, one transfer behind them:

| The user does | Direction |
|---|---|
| drops files from the file manager on a row in Project | to the backend |
| drags rows from Project out of the window | from the backend |
| chooses Download File to Local Machine in a file's menu (issue 869) | from the backend |

## What JetBrains Client does

### Files dropped on a row

| Step | JetBrains Client |
|---|---|
| Accepted | a system drag that carries a list of files; the target row is marked as for dragged rows |
| Before sending | each file gets a random id and is noted as allowed; the backend may only fetch noted files |
| Sent | `pane.dnd.start(DndFileFromClientFsToBackend(files, targetNodeId, actionType, orderType))`, each file as `RemoteFileAddress(name, id, SplitIde.Client)` |
| Target | the row must stand for exactly one folder. A file's row, or a package that lies in several folders: nothing happens |
| Dialog | the backend's own Copy dialog (`CopyFilesOrDirectoriesDialog`): the folder, a new name for a single file, Open in editor |
| Existing file | the backend asks whether to overwrite |
| Progress, undo | a background task on the backend that can be cancelled; Undo removes the files again |
| Move or copy | always a copy, whichever key is held |
| Folders | not copied: a folder can't be opened as a file, so its transfer ends with an error |

### Rows dragged out of the window

It is not a drag the system takes part in, so the Finder folder under the pointer doesn't count. When nothing took
the drop and the pointer is outside the window:

1. The client sends `DndFileFromBackendToClientFs(ids, Copy, None)`.
2. The backend answers `DndFileFromBackendToClientFsResult(remoteFiles)`. It leaves folders out.
3. The client asks for a folder with IntelliJ's own folder chooser. Title: "Choose Where to Download Files from
   Host". It starts in the folder chosen last, else in the home folder.
4. The files are fetched into it. A name that is taken becomes `name_1.txt`, `name_2.txt` and so on;
   nothing is overwritten.
5. Progress title: "Loading 3 files to the client file system".

### Download File to Local Machine

The backend runs the action and fires `RemoteFileDownloadModel.chooseTargetDirectoryAndDownloadFile` with the
files, folders left out. The client goes on with step 3 above.

### The transfer

`FileTransmissionModel`, one per connection, the same in both directions:

| Step | Receiver | Sender |
|---|---|---|
| 1 | calls `fetchFile(request)` | answers with the request, or null when the file isn't noted or is gone |
| 2 | adds a `FileTransmissionSession` to `sessions` | sees it and sends the first `chunk` |
| 3 | writes the bytes to a temporary file, fires `ack` | sends the next chunk only after the `ack` |
| 4 | at the chunk with `eof`: removes the session, moves the file into place | the last chunk is empty, with `eof`; after a fault it carries the `error` text |

The client sets four values when it connects: chunk 512 KB,
packet 16 KB, acknowledgement 1024 KB, experimental mode off. With that mode off only the chunk size counts. The
faster mode (many small packets, one acknowledgement for each 1024 KB) needs no code as long as Ideate sets it to
false.

Copying is switched off on the backend with `INTELLIJ_BLOCK_REMOTE_COPY`: a drop then does nothing, and the menu
entry isn't there.

## What Ideate has

| Needed | There already |
|---|---|
| a row under the pointer, its mark, scrolling at the edge | `TreeRowDrag`, `TreeRowDrops` (`ui/TreeRowDrag.kt`) |
| a drop outside the tree | `TreeRowDrops.outside(rows, position)` |
| whether another Ideate window lies under the pointer | `EditorTabDrag.toScreen`, `fromScreen`, `dropAt` |
| the call to the backend | `ClientSession.dropRows` does it for rows |
| the folder chooser | `connect/FolderChooser.kt`, with `listFolders` for the client's own folders |
| the Copy dialog, the overwrite question, the backend's progress | shown today like every backend dialog and task |

Missing: the transfer, a progress line for a task of the client's own, the system's drag, and folders on Android.

## The order of the pushes

The first three are issue 869, the last two are issue 938. The first shows nothing by itself, so it may land
together with the second.

1. **The transfer.** New `session/FileTransmission.kt`, bound beside
   `protocol.vfsModel` in `ClientSession`. It receives; the sending half comes with
   push 5, which is the first to need it. File work runs off the protocol's thread.
   - The bytes go to a temporary file. It is removed after an error, on Cancel, when the connection drops, and at
     the next start if Ideate was killed. Only a whole file is moved into place.
   - A short cut only pauses the transfer: the protocol resumes, and the file goes on where it stopped. When the
     session itself ends, the progress line goes and a message names the files that are missing.
   - The path is never logged.
   - A full disk, or a folder that can't be written to, gives a message with the file's name.

   Tests on `FakeBackend`: a file larger than one chunk arrives whole; an empty file; an `error`, Cancel and a
   connection lost midway each leave no file behind; a target that can't be written to gives the message; the four
   values are set.
2. **Download File to Local Machine.** Listen to `chooseTargetDirectoryAndDownloadFile`, show the folder chooser,
   fetch, and take `DownloadBackendFileToClient` off `ActionMenus.UNSHOWN_ACTIONS`. The name comes from the
   backend, so `/`, `\` and `..` are removed first, as the backend does with the client's names: a backend
   must not be able to write anywhere else on this computer. The final path must lie inside the chosen folder. Windows' reserved names (`CON`, `NUL`) aren't covered by that rule;
   such a file ends with the message for a file that can't be written. The chooser needs its entry
   in `PopupOwners.kt`.
   Tests: the entry is enabled; `a.txt` beside an `a.txt` becomes `a_1.txt`; `../a.txt` stays in the chosen
   folder; Cancel fetches nothing.
3. **The same on Android.** One file: the system's dialog to create a document, with the name filled in. Several:
   its dialog to choose a folder. Until then the entry stays grey there.
4. **Rows out of the window.** In `ClientScreen.projectRowDrops`: a drop outside every Ideate window sends
   `DndFileFromBackendToClientFs`; the answer goes into push 2's code.
   Tests: outside sends it once; over the editor or another Ideate window it isn't sent.
5. **Files onto a row.** `Modifier.dragAndDropTarget` on the Project tree; the files come from
   `awtTransferable`, which exists only on the desktop, so `IdeateLocals` supplies the reader as it does for
   `LocalPictureDecoder`. It marks the row through `TreeRowDrag`. Folders are left out before sending,
   with a balloon that names how many.
   The sending half of the transfer comes here: `offer(file)` notes a file and returns its address. An id is
   valid for the files of that one drop and for this connection only, and is gone after the fetch or when the
   connection ends.
   Tests: made-up drag events with two files send both ids and the row's id; text or folders only: not accepted;
   an id that wasn't offered, or is used a second time, gets null.

## Decided by the coordinator, 2026-12-27

| Question | Decision |
|---|---|
| Rows dragged into a Finder folder | Ideate asks for a folder, as JetBrains Client does |
| Dropped folders | left out, with a balloon that names how many: a deviation, D115 in `docs/deviations.md` with push 5 |
| Android | the system's file dialogs, in a push of their own |

## Left out

- A file dropped on an editor. In IntelliJ `FileDropManager` opens it as a file of the client's computer. What
  JetBrains Client does isn't known, and Ideate can't edit such files.
- Copying files in the file manager and pasting them in Project, and the reverse. It uses the same transfer
  and can follow later.
- Drops from other Android apps.

## To check

- Whether Compose goes on reporting the mouse when a row is dragged past the window's edge (push 4 rests on it).
- A file without an extension: the backend may add a trailing dot to the name (`Makefile.`).
- What the user sees in JetBrains Client when a folder is dropped.
- Compose offers a drop to the whole window: that the mark follows the row under the pointer.
- No tool of ours can start a system drag. Push 5 needs one drag by the user's hand; tests cover the rest.

## Pushes 1 and 2 are built (2026-12-27 19:44 IST)

The receiving half is `session/FileDownloads.kt`, the chooser `ui/DownloadFolderChooser.kt`. The folder chooser that
Open shares with it now scrolls to the folder it starts in. What didn't arrive is named in a balloon that stays until
it is closed; when the session has ended, the next one shows it.

Tried on the desktop with a scratch project and a scratch target folder:

| Case | Result |
|---|---|
| three selected files, one of 3 MB, one named `Makefile` | identical; no dot is added to `Makefile` |
| `note.txt` is there already | it stays as it is, the new one is `note_1.txt` |
| Cancel at about 50 MB of 2 GB | nothing is left, no message |
| connection cut for 6 seconds | the download pauses and goes on; all 2,000,000,000 bytes identical |
| backend stopped midway | the download waits; Cancel removes the unfinished file |
| the folder loses its write permission midway | "Not downloaded: huge.bin", nothing is left |

Not tried live: a session that ends midway and is followed by another (a test covers it), and a full disk.

## Push 3, Android, is built (2026-12-27 20:10 IST)

`DownloadDocuments.kt` in the Android app. `LocalDownloadChooser` picks the question for the platform, and its answer is
a `DownloadTarget`, which saves one whole file after another.

- The system must be told the type that belongs to the name's extension. With `application/octet-stream` for
  everything, a second `note.txt` became `note.txt (1)`; with the right type it is `note (1).txt`.
- The dialog for one file makes the document at once, empty. It is removed again when the download fails or is
  cancelled, unless the user chose to replace a file that has something in it. If Android ends the process midway,
  the empty document stays.
- Android has no `ProcessHandle` in every version Ideate runs on, so the start-up code passes the process's id.

Tried on an emulator (Pixel 3a, Android 14):

| Case | Result |
|---|---|
| one file | the dialog has its name; saved, identical |
| the window is made anew under the open dialog (font size changed) | one dialog only, its answer arrives |
| Cancel midway in a file of 600 MB | no document and no temporary file is left |
| four files into a folder, 603 MB | identical; `note.txt` that was there stays as it is |
| Back from the dialog | nothing is saved, and the entry asks again the next time |

Not tried: a real device, a cloud folder (Drive) as the target, a full storage.

## Push 4, rows out of the window, is built (2026-12-27 20:42 IST)

`ClientScreen.projectRowDrops` asks `EditorTabDrag.isOverAWindow`, which knows where each of Ideate's windows is on
the screen. Outside all of them `ClientSession.downloadRows` sends the rows, and the files in the answer go the way of
Download File to Local Machine: the same question, the same transfer.

Tried on the desktop with a scratch project; the drags were made by the test tool, inside the app:

| Rows let go | Result |
|---|---|
| a folder and three files, left of the window | the question comes; the three files arrive identical, the folder is left out |
| a folder alone, left of the window | nothing |
| over the tool window bar | nothing |
| beside the main window, over an editor in a window of its own | nothing |
| beside the main window, below that other window | the question comes |

- A window's title bar that the system draws counts as outside: only what Ideate draws is known. The question can be
  cancelled.
- On Android it is the same code, for a mouse in a window that doesn't fill the screen. Not tried.
- Not tried: a drag by hand. That the mouse is still reported past the window's edge is what dragging an editor tab
  out of its window rests on too.

## Push 5, files onto a row, is built (2026-12-27 21:10 IST)

`FileDrop.kt` in the desktop app takes files from the file manager over the rows of Project; `TreeRowDrag` marks the
row under them as it does for rows. `ClientSession.dropFiles` offers the files to the backend and names the row, and
`FileOffers` sends each file the backend then asks for. The Copy dialog, the question before a file is replaced, the
progress and its Cancel are the backend's.

- It is always a copy. Compose accepts the action the file manager proposes, often *move*, and after a move the file
  manager may delete the user's file. `FileDrop.kt` therefore accepts again, as copy; the last answer counts.
- Only dropped files can be asked for, each once, and only in this connection. An offer can't end with the drop's
  answer: the backend answers at once, shows its dialog, and asks for the files after OK. After Cancel in the dialog
  the offer stays until the connection ends.
- Folders are left out with a balloon (D115).
- The backend writes a name without an extension with a dot at the end: `Rakefile` becomes `Rakefile.`. It puts
  the name together from its two parts itself, so a client can't change it. In the dialog for one file the name can
  be edited; whether that helps wasn't tried.

Tried on the desktop with a scratch project. The files were handed to the drop target by a temporary trigger in the
app, because the test tools can't start a drag of the system:

| Dropped | Result |
|---|---|
| nothing yet, files over `src` | the row is marked |
| three files and a folder on `src` | balloon for the folder; Copy dialog; the three files arrive, two compared and identical, the third is `Rakefile.` |
| one file on the project's row, the name is taken | File-Transfer Conflict; Overwrite replaces it |
| a file of 1.5 GB, Cancel midway | nothing is left in the project, the file here is closed again |
| a file on a file's row | nothing |
| a file below the rows | not accepted |

The log holds no path of a dropped file.

Not tried: a drag by hand from the file manager; Windows and Linux; a connection that ends midway. The transfer's own
end stops the reading, which a test and the Cancel above cover, and it ends with the connection too. On Android files
can't be dropped.
