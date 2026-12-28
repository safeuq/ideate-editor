# A library tab reopened after a restart (issue 301 (b))

Started 2026-12-16, 11:00 IST. The research for issue 301 (b): after Ideate restarts, Ctrl+B / ⌘B into a library class. On the phone it seemed to open nothing.

## What happens on desktop

This was run with a Mac backend on port 6030, using JDK 21.0.6-tem with `lib/src.zip` as the JDK's sources and a project with one `Main.java`. The app ran at 7ffdd886.

| Step | Ideate | JetBrains Client 263.7307.200 |
| --- | --- | --- |
| Main.java, caret on `String`, ⌘B | String.java from src.zip, line 142, no errors | the same, green check, Reader Mode |
| Restart with both tabs open | both reopen ("Reopening 2 editors") | both reopen |
| The reopened String.java | **192 errors** at the editor's corner (still 192 after 45 s); the view stays at line 1 while the caret is at 142:20; the Problems view's File tab says "No problems in String.java" | green check, scrolled to line 142 |
| ⌘B again from Main.java | selects the reopened tab, line 142 | — |
| Close the tab, ⌘B again | a fresh String.java, no errors | — |

So ⌘B works on desktop. What is broken is the reopened library tab. That may be what the phone showed.

## What JetBrains Client sends on reconnect

From the protocol trace (`-Didea.log.trace.categories=protocol.SEND,protocol.RECV`). The default 10 MB × 12 rotation loses the start within 6 s, so the run used `-Didea.log.limit=2000000000 -Didea.log.count=2` (the limit is in bytes).

1. There is no `VfsModel.findFile`. JetBrains Client already knows the file ids (`frontendId` = `backendId`), and it sends `fileEditorsModel.requestComposite` for both tabs within 3 ms:
   - `RequestCompositeQuery(RdFileIdNew(274, 274, …), "file:///…/project/src/Main.java")`
   - `RequestCompositeQuery(RdFileIdNew(94006, 94006, …), "jar:///…/21.0.6-tem/lib/src.zip!/java.base/java/lang/String.java")`

   These are the same URL and file id that Ideate's `findFileParams` path ends with.
2. Both are answered with `SuccessfulRequestComposite`: Main.java gets composite index 1 and String.java index 2.
3. For each document it adds `markups[RdMarkupKey(null)]`, then `markups[RdMarkupKey(<project id>)]`. Ideate does the same (`ClientSession`, `documentsModel.documents.view`).
4. After that come `backendDeferredComposites[…].model.$.visible`, `visibleChangedFromFrontend`, `focusChangedFromFrontend` and `selectionChanged`.

On the backend, Ideate's reopen arrives as `FileEditorOpenOptions(selectAsCurrent=false, reuseOpen=false, openMode=null)`, plus a select for 94006 about 40 ms before `beforeFileOpened` ("Attempt to select already gone editor").

## Where the 192 comes from

The counter's items are Ideate's own count (`ProblemsView.statusItems`): highlighters whose `info.severity` is 12 or more, grouped by severity. The Problems File tab lists none, so the reopened editor holds highlighters that the ⌘B-opened one does not. The next step is to log which highlighters (severity id, layer, markup key) the reopened String.java holds, then compare them with a ⌘B open.

## How the trace was taken

- Scratch client `jbc301`: a fresh config with nothing imported, the inspector plugin, `$CLAUDE_CLIENT_JVM`.
- JetBrains Client saves its tabs (`config/workspace/<id>.xml`) only on Exit. A kill doesn't save them, and neither does SaveAll.
- Exit asks "Stop the IDE Backend or Keep It Running". intellij-head allowed one exception to the inspector's no-buttons rule: click "Close and Keep Running" once, in the scratch client on my own backend, with "Don't ask again" left unticked.
- A join link works once. `remote-dev-server.sh status <project>`, run with the backend's own `idea.*.path` values and `$CLAUDE_BACKEND_JVM`, prints a top-level `joinLink` with a new token each time. Each reconnect used a new one, and no backend restart was needed for it. (The first trace run restarted the backend before this was known.)

## Addendum 2026-12-16, 11:28 IST: the two causes, fixed

A per-document dump of the highlights (the `CLIENT_HIGHLIGHT_DUMP` debug switch, extended for this run only) and temporary logs in `restoreCaret` and `caretFromTop` showed two separate faults.

1. **The 192 errors** were 192 `ELEMENT_UNDER_CARET` (severity 401) highlights from the editor's own markup. They mark the occurrences of the word under the restored caret (`String` at 142:20). `TrafficLightRenderer` counts only `DocumentMarkupModel.forDocument(document, project)`, never an editor's markup, and 401 is just above ERROR's 400, so Ideate counted them as errors. `Highlight.editorMarkup` now marks highlights from the "editor" source, and `ProblemsView.statusItems` skips them. `ProblemsViewTest.theEditorsOwnHighlightsAreNotCounted` fails without the filter (an S401 item).
2. **The view at line 1** came from the reopen order. The backend kept String.java's editor from the last session, so its document and text control arrived before Ideate's `findFile` reply named the file. `restoreCaret` ran under `document-94006`, and the saved caret stayed waiting under the path for good. So the caret was never put back, the view never scrolled, and `caretFromTop` (`relative-caret-position`) was never saved again, which is why the saved entry had no scroll. The `findFile` reply now names the document through `nameDocument`, which renames the `document-<id>` editor and then calls `restoreCaretOnceNamed`. `ReconnectCaretTest.aTabTheBackendKeptGetsItsSavedCaret` fails without it (caret 0, not 10). JetBrains Client never has this wait: it saves `file-id` with the tab and reopens by it.

Checked live after both fixes: the reopened String.java shows the green check and is scrolled to line 142, as in JetBrains Client, and its entry now saves `relative-caret-position="220"`. Reader Mode, which the client turns on for library sources, is a separate matter and wasn't looked at here.

Found on the way: when a malformed link is in the field, the connect error shows the whole join link, token included. That is issue 466.

## Addendum 2026-12-24, 19:47 IST: the remembered selected tab's file is gone (issue 729)

Seen once: after connecting, the tab on the screen stayed "Paused…", had no run icons, and Debug did nothing.
The backend's log: `Action is not performed because target component is not showing`.

**Cause.** The tab that was selected last time was of a file deleted since. `findFile` has no answer for it, so
nothing was selected for the backend (`selectionChanged`, the composite's `visible`). The screen showed the first
tab whose text came, and the backend took that tab for hidden.

Read in one log with 26 starts, 20 of which reopened tabs:

- One start had a remembered tab whose file was gone, and that is the one that failed. Choosing another tab and
  this one again helped, because that selects a tab for the backend.
- "User focus: none" before the editor is there isn't the cause: at least 8 starts had that order and were analysed.
- The start at 17:15 also stayed paused, for its 71 s after reopening, with no file gone. It was a test of closing a
  project while the backend asked about a running program; the open question may be the reason, not checked.

**Now** the first tab that opened is selected once every remembered tab has its answer
(`ClientSession.selectFirstTabWithoutSelection`), as in IntelliJ (`FileEditorManagerImpl.openTabsOnStartup`:
`tabToSelect ?: tabs.first()`). Test: `MissingTabTest`.

Checked live at 19:49 IST with the remembered selected tab set to a file that doesn't exist: `ManyImports.java`, the
first tab, was shown and analysed, and Debug started the program.

## Addendum 2026-12-28 08:29 IST: no tab shows `document-<id>` any more (issue 1000)

Until the backend answers with its path, a file the backend kept open has the internal name `document-<id>`, and its
tab said so. The tab now shows its icon and no text for that moment (`EditorFile.name`). JetBrains Client never waits:
it saves the file's id with each tab. Ideate could do so too, but an id saved from another run can belong to another
file, and then the tab would have a wrong name, so this wasn't done.
