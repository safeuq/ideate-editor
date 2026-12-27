# Groups in SessionState (issue 810)

Plan, 2026-12-27, 20:16 IST. `SessionState` has 110 fields and its `copy` needs 223 of the 255 registers a method may have on
Android. A new field costs about 2 registers in `copy` and in every method with `mutableState.update { it.copy(…) }`
written out in it. Fields that belong together and change together move into a class of their own, one group per
commit, with no change in behaviour. Aim: under 80 fields, and `copy` under 180 registers.

| Order | Group | Fields that move | Into | Fields fewer | Uses (main / tests) |
|---|---|---|---|---|---|
| 1 | `project` | projectName, projectWidget, openProjects, shownProject, projectId, welcomeProject, projectClosing | new `ProjectState` | 6 | 76 / 75 |
| 2 | `toolWindows` | toolWindows, backendViews, toolWindowFocus, windowsWithHiddenTabs, showRequest, focusedPane, buildTrees | new `ToolWindowsState` (`SessionState.toolWindowsState`) | 6 | 56 / 41 |
| 3 | `connection` | failure, connectionLost, disconnected, editedWhileDisconnected, startFailure | new `ConnectionState` | 4 | 40 / 42 |
| 4 | `breakpoints` | breakpoints, projectBreakpoints, breakpointTypes, masterBreakpoints, defaultBreakpointGroup, breakpointsDialog, logpointBoxes, addedLogpointBox, breakpointEditor | new `BreakpointsState` | 8 | 104 / 71 |
| 5 | `debug` | debugConsoles, executionPoint, evaluateDialog, evaluateEditor, watchEditor, inlineWatchField | `DebugState`, which exists | 6 | 71 / 10 |
| 6 | `problems` | severities, problemFixes, problemsOptions, projectErrors | new `ProblemsState` | 3 | 21 / 2 |
| 7 | `projectViews` | projectBehavior, projectRowsDrag, projectViewGroups | `ProjectViews`, which exists | 3 | 25 / 8 |

That leaves 74 fields and an estimated 150 registers (223 less 2 for each of the 36 fields).

Further groups if they are needed: status bar (4 fields), structure (3), previews (3), editor strips (3), diffs (3), run
toolbar (3), documentation (3), questions (5).

Rules for each commit:

- Only the place of the fields changes; the names inside the group stay, and so do their comments.
- The group gets one function in `ClientSession` that changes it, such as `updateTree`, instead of `it.copy(…)` in each
  method.
- The full suites run, and the commit message has the register count before and after.
- New state goes into a group. A new field in `SessionState` needs a reason.
- Inside `mutableState.update { }` the group is built from `it.<group>`, never from a value read before, and what was one
  update stays one.
- Where the UI or a flow watches one field, it still gets that field and not the whole group, so nothing is drawn more
  often than before.

## Addendum, 2026-12-27, 20:23 IST: group 1 is in

The seven project fields are in `ProjectState` (`SessionState.project`), changed through `ClientSession.updateProject`.
`SessionState` has 104 fields and `copy` 211 registers instead of 223: exactly 2 for each field fewer.

## Addendum, 2026-12-27, 20:27 IST: group 2 is in

The seven tool window fields are in `ToolWindowsState` (`SessionState.toolWindowsState`), changed through
`ClientSession.updateToolWindows`. Updates that also set the debug sessions or the documentation window stay one update.
`SessionState` has 98 fields and `copy` 199 registers.

## Addendum, 2026-12-27, 20:49 IST: group 3 is in

The five connection fields are in `ConnectionState` (`SessionState.connectionState`), changed through
`ClientSession.updateConnection`. `SessionState` has 94 fields and `copy` 191 registers, against 110 and 223 before.
Groups 4 to 7 follow once the branches that use breakpoints and the debugger are in.

## Addendum, 2026-12-27, 22:39 IST: groups 1 to 3 looked at

In the desktop app and on a tablet emulator, against a scratch backend: a second project opened and back to the first,
tool windows opened and hidden, the backend stopped and joined again. All of it behaves as before. Not seen on the
emulator: a reconnect without restarting the app, and one project closed while another stays open.

Found on the way, older than the groups: the wide layout's screen keeps the first project's session for Recent Files
and Recent Locations (issue 962).

## Addendum, 2026-12-28, 01:58 IST: group 6 is in

The severities and the three fields about the Problems window are in `ProblemsState` (`SessionState.problems`), changed
through `ClientSession.updateProblems`. `SessionState` has 91 fields and `copy` 185 registers instead of 191. Groups 4 and
5 are still open.

## Addendum, 2026-12-28, 02:11 IST: group 7 is in

The three fields about the Project window's options are in `ProjectViews`, changed through
`ClientSession.updateProjectViews`. `plans/tree-row-dragging.md` still calls one of them `SessionState.projectRowsDrag`;
it is `ProjectViews.projectRowsDrag` now. `SessionState` has 88 fields and `copy` 179 registers, under the aim of 180.
Groups 4 and 5 are still open.

The panes and the options come from different messages of the backend. So what replaces the panes keeps the options
(`ProjectViews.withPanes`), in two places: when the backend sends the panes again, and after a reconnect, where the old
session's panes stay on screen for a moment. The old session's menu rows would run on a closed connection.

## Addendum, 2026-12-28, 02:21 IST: group 4 is in

The nine breakpoint fields are in `BreakpointsState` (`SessionState.breakpoints`), changed through
`ClientSession.updateBreakpoints`. The line breakpoints are `state.breakpoints.breakpoints` now, so a `remember` that
follows only them needs both names. `SessionState` has 80 fields and `copy` 163 registers instead of 179.

## Addendum, 2026-12-28, 02:27 IST: group 5 is in, all seven are done

The six debugger fields are in `DebugState`, changed through `ClientSession.updateDebug`. `SessionState` has 74 fields and
`copy` 151 registers, against 110 and 223 at the start.

As in group 7, the tabs and the other fields come from different places: `DebugSessions` publishes the tabs, and the
session sets the rest. `DebugState.withSessions` takes only the tabs' part. After a reconnect the old tabs and consoles
stay on screen for a moment, while the program's line and the editors of the fields come from the new session.

Checked by tests only; not looked at in the running app, except groups 1 to 3 (above).
