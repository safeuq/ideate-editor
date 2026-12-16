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
