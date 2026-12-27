# Editor focus told to the backend (issue 448)

## Problem

In Ideate on the phone, Ctrl+S strips the trailing space of the caret line, `// note ` + one space
becomes `// note`. IntelliJ keeps it (`TrailingSpacesStripper`, `KEEP_TRAILING_SPACE_ON_CARET_LINE`).

| Case | IntelliJ | Ideate before |
|---|---|---|
| `// note ` + Ctrl+S, caret on that line, editor focused | kept | stripped |
| same, after the window lost the focus | stripped | stripped |

## How the backend decides

`TrailingSpacesStripper.getActiveEditors` (platform-impl) counts a remote client's editor only when
`UIUtil.hasFocus(editor.getContentComponent())` holds on the backend. For a remote editor that
means the client property `Component.hasFocus` set by `UIUtil.markAsFocused`.

Backend callers of `markAsFocused` (IntelliJ IDEA 263.7307.200, `remdev-plugin/lib/modules/intellij.platform.backend.split.jar`):

| Class | When |
|---|---|
| `com.jetbrains.rdserver.fileEditors.GuestFileEditorManager.updateFocusedEditor` | marks the selected editor's component and content component focused when `isEditorAreaFocused()`: `BackendUserFocusHost.getCurrentFocus() is RdEditorAreaFocusLocation` |
| `com.jetbrains.rdserver.ui.BackendUserFocusHost.markBackendComponentAsFocused` | on every change of `userFocusModel.currentFocus`: marks the tool window component (`UserFocusManager.findComponent`) for an `RdToolWindowFocusLocation`, unmarks the last one otherwise |

So the backend learns that the editor has focus from `solution.userFocusModel.currentFocus`
(`com.jetbrains.codeWithMe.model.UserFocusModel`, in `intellij.platform.split.protocol.jar`). The
per-editor `TextControlModel.focusChangedFromFrontend` that Ideate already fires is not read by the
backend for this.

## What JetBrains Client sends

`com.jetbrains.thinclient.focus.ThinClientUserFocusManagerSessionListener.projectSessionInitialized`
flows `UserFocusManager.currentFocus` into `userFocusModel.currentFocus`.
`com.jetbrains.rd.platform.codeWithMe.focus.UserFocusManager.updateCurrentFocus` runs on every
`KeyboardFocusManager` focus owner change:

| Focus owner | `currentFocus` |
|---|---|
| inside `EditorsSplitters` | `RdEditorAreaFocusLocation()` |
| inside a tool window (`InternalDecoratorImpl`) | `RdToolWindowFocusLocation(toolWindowId, selected content's tab name, component path)` |
| none (the window lost the focus) or elsewhere | `null` |

## Change

`ClientSession` keeps the window's focus (`setFrameFocused`) and the focused tool window
(`setActiveToolWindow`, null = the editor) and sends `currentFocus` from both, as the table above.

- `focusedToolWindow == null` and window focused → `RdEditorAreaFocusLocation()`.
- A tool window → `RdToolWindowFocusLocation(id, contentName, emptyList())`. The component path
  (`collectNodesPath`) is not sent (D14): Ideate has no Swing tree to describe. The backend then marks
  the tool window's own component.
- The window not focused → `null`.

Test: `UserFocusTest.theBackendIsToldWhereTheFocusIs` (fails without the change).

The screen reports the focus on its first frame, before the project's `Solution` is bound, so
`bindSolution` sends the current focus as well. Test: `UserFocusTest.theFocusKnownBeforeTheProjectIsSentWithIt`.

## Check

| Run | `note.txt` after typing `x` and a space after `// note`, then Save All |
|---|---|
| `SaveCaretLineLiveTest`, focus sent only on change (no send at `bindSolution`) | `// notex` (stripped; log has no "User focus" line) |
| `SaveCaretLineLiveTest`, with the change | `// notex ` (kept; log "User focus: editor area") |

Backend: IntelliJ IDEA 263.7307.200 remote-dev-server, a one-file scratch project.

## Addendum (2026-12-24, 15:51 IST): issue 699, a jump to a far line

A jump scrolls the line to the middle, but the rule that keeps a focused caret in view ran before those rows were
laid out. It compared the new first line with the old layout and moved the line to the bottom edge. It now skips a
caret that was just scrolled to (`EditorPlace.caretScrolledTo`). A caret far below the view is brought in by one
scroll that puts its line at the bottom edge; before, line 728 of 728 stayed out of view. A soft-wrapped file (e.g.
`.txt`) waits a frame there and never showed the first fault, so the test uses a `.java` file.

## Addendum (2026-12-27 15:42 IST): on Android the app has the focus while one of its popups does (issue 891)

An Android menu or popup that takes the focus is a window of its own, so the activity's window loses
it. `ReportAppFocus` took that for leaving Ideate and sent `LostFocus`; IntelliJ then closes its popups
(`IdePopupManager`, `cancelOnWindowDeactivation`). Go To > Test on a tablet emulator, soft keyboard closed:

| | Before, 3 of 3 tries | Now, 3 of 3 tries |
|---|---|---|
| Menu closes, popup comes | `GainedFocus` | nothing sent |
| Popup's window takes the focus | `LostFocus`, the backend closes it 10 to 22 ms later | nothing sent, it stays |

`EditorActivity` now provides `LocalAppHasFocus`: true while it is the top resumed activity. Going to
the home screen still sends `LostFocus`. Not tried: another app beside Ideate in split screen.
