# Inspection results in the Problems window (issue 1044)

Written 2026-12-28, 21:45 IST; steps 1 and 2 built and checked the same evening. Seen with IntelliJ and JetBrains Client
263.7307.200 and a small Java project, on the Mac.

## What happened before

Code > Inspect Code… opens its dialog and the inspection runs. Then Problems opens with only its File and Project Errors
tabs: the results weren't there. The command was greyed out in Ideate's menus for that reason (`ActionMenus.UNSHOWN_ACTIONS`).

The backend did send the results. Ideate didn't look at the backend's tabs in this one window:

| Place in `ui/ClientScreen.kt` | What it does | Effect |
|---|---|---|
| `backendShown` | leaves out `ToolWindow.PROBLEMS.id` | the backend's tabs of Problems are never read |
| the header's `window == ToolWindow.PROBLEMS` branch | lists `ProblemsTab.entries` | always exactly File and Project Errors |
| the same branch of `ToolWindowContent` | draws `ProblemsToolWindow` | no place for another tab's content |

## What the backend sends when the inspection ends

It asks for the window `Problems View` to be shown and focused, and adds a tab and selects it:

| Tab | Can be closed | Content |
|---|---|---|
| `File` | no | one painted panel, empty ("Nothing to show") |
| `Project Errors` | no | not looked at |
| `Qodana` | no | one painted panel: an introduction with links and buttons |
| `Inspections on File '…/src/ShapeUser.java'` | yes | one painted panel: toolbar, tree, details, code preview |

The results are one panel the backend paints as a whole, of the kind Ideate already shows for Run and Build. No tree or
editor of our own is needed.

IntelliJ's side is `GlobalInspectionContextImpl.addView`: it adds an `InspectionResultsView` as a content, selects it and
activates the window. A new run from the same results first removes the old content. When nothing is found there is no
tab, only a notification of the group "Inspection Results" (`showNoProblemNotification`).

## What JetBrains Client shows

- The tabs are File, Project Errors, Qodana, and the results tab with a ×. Qodana is there before any inspection too.
- After the inspection the results tab is selected. Its × brings back the tab that was selected before (File).
- File and Project Errors are the client's own panels. `ProblemsViewToolWindowContentReplacer` replaces the content of a
  tab whose name starts with "File" (`FrontendHighlightingProblemsContentProvider.matchesTabName`) or contains
  "Project Errors" (`FrontendProjectErrorsProblemsContentProvider`). Every other tab keeps the backend's content.
- The window's ⋮ menu on the results tab: Close All, Group Tabs, View Mode, Move to, Resize, Remove from Sidebar.
  IntelliJ's own Autoscroll entries (`initAdditionalGearActions`) aren't in it.
- The File tab shows its number of problems behind the name ("File 8").

## Which commands end here

| Command | Ends in this tab | How it is known |
|---|---|---|
| Inspect Code… | yes | seen in both clients |
| Run Inspection by Name… | yes | seen in Ideate |
| Code Cleanup… | no: it applies its fixes, or a notification says there is nothing to do | read in the sources, not run |

So one change serves the first two.

## What was built (step 1)

1. The backend's tabs of Problems are read like those of every other window, and the header lists them with their ×.
2. `ProblemsTab.of(name)` is JetBrains Client's rule for a tab's name: one that starts with "File" is our File list, one
   that contains "Project Errors" is our Project Errors list, any other shows the backend's panel. "Inspections on File
   'A.java'" starts with neither, so it is the backend's.
3. The backend's selected tab is the only one kept; Ideate has no selection of its own any more.
4. The editor's problem counter selects the File tab, and hides the window only when File already shows
   (`ProblemsView.toggleCurrentFileProblems`).
5. Inspect Code… and Run Inspection by Name… aren't grey any more.

Two things were missing for every window the backend fills, and are now there:

- **Focus.** A backend that activates a window sets its state to `ActiveAndFocused`. Ideate ignored that when the window
  was open already, so after an inspection the keys still went to the editor. Now the window takes the focus. Ideate also
  says `ActiveAndFocused` itself while the focus is in a window, else the backend's next one would be no change and never
  arrive. Left out: Run, for which the backend always says focused (`RunContentManagerImpl` asks whether anything has the
  focus, and in the backend nothing has), and states from before the screen first showed its windows.
- **Closing the selected tab** goes to the tab selected before it, no longer to its neighbour
  (`ContentManagerImpl.doRemoveContent`, `mySelectionHistory`). Without it, closing the results showed Qodana.

**Qodana** shows as a tab, as in JetBrains Client. To leave it out later, filter it where `ClientScreen` builds the
header's `HeaderTabList` for Problems; the indices given to select and close must then still be the backend's. That would
be a deviation.

## What was checked live (step 2)

On the Mac at 1400 × 1000, against a scratch project:

| Case | Result |
|---|---|
| Inspect Code…, Problems closed or open | the results tab is selected and has the focus; the arrow keys move in its tree |
| Run Inspection by Name… | the same |
| Rerun, Export to XML, the Suppress menu, the tree's right-click menu, the ⋮ menu | work |
| a quick fix from the details, then Undo | works |
| × or Close Tab on the results | back to the tab before |
| hide and show the window | the results stay selected |
| the next and previous tab shortcuts | the focus stays in the window |
| nothing found | a notification, no tab, the focus stays |
| running a program twice | the focus stays in the editor |
| starting Ideate with Problems open | File shows, no focus taken |
| light and dark | both fine |
| a window 412 wide | it opens as a page of its own and works, but the tree and the details share the width and most rows are cut off; the line between them can't be dragged, the page turns instead (issue 271) |

## Open

- The number of problems in the File tab's name: issue 1052.
- A click on the strip button or the problem counter opens a window without the focus: issue 1056. It was so before.
- After Ideate was restarted against a running backend in which an inspection had run, a new one shows no tab: issue
  1057. The backend fails while adding it (`InspectionManagerEx` keeps the old content manager).
- A phone (step 3): checked only in a narrow window on the Mac, not on a device.

## Not checked

What the backend's own Project Errors tab holds, and the links in Qodana: they may open the browser.

## Addendum 2026-12-28 23:15 IST: the number after a Problems tab's name (issue 1052)

`ProblemsViewPanel.getName` puts the number of the listed problems after the names of File and Project Errors. The
backend sends the names without it ("File ", "Project Errors "), so Ideate counts on its own side:
`ProblemsView.problemCount` for File (the severities hidden in View Options don't count, as in
`ProblemsViewHighlightingFileRoot.getProblemCount`), the rows for Project Errors.

| Measured in JetBrains Client, Islands Dark | Value |
|---|---|
| Text | "File", then "3" in the same font, 13 px plain |
| Distance | 8 px |
| Colour of the number | `Component.infoForeground` (#73767C) |
| File's tab with one digit | 65 px wide |
| Another tab selected | the number stays |
| No problems or no open file | only the name |

IntelliJ uses the same text for the grouped header (Group Tabs) and for the list of tabs, so the number is there too.
Read in the sources, not looked at in JetBrains Client: the grouped header, the list, and Project Errors with a number.
Tests: `ProblemsToolWindowTest.theTabsShowHowManyProblemsTheyList`, `aTabWithoutProblemsHasNoNumber`,
`groupedTabsShowTheNumberToo`.

## Addendum 2026-12-28 23:31 IST: a Problems tab without problems (issue 1067)

File and Project Errors are trees, and an empty one shows its `StatusText`: centred, a third of the free height above
it, lines 2 px apart, in `Component.infoForeground`. Project Errors has a second line from `setupEmptyStatusActions`:
"No errors found by the IDE." and below it "Build Project (⌘F9) or Inspect Code…", where the two names are links and
each has the first shortcut of the keymap, if it has one. The links run `CompileDirty` and `InspectCode` for the
project, as the main menu does. Test: `ToolWindowActionsTest.emptyProjectErrorsOffersToBuildAndToInspect`.

## Addendum 2026-12-28 23:39 IST: the width of the Problems tabs (issue 1066)

File and Project Errors are 4 dp wider than other tabs. `ProblemsViewPanel.getName` makes their names HTML, with or
without a number, and an HTML label keeps 2 dp more on each side of its text. A tab with a plain name, e.g. Qodana here
or a terminal's tab, stays as it was.

| Text starts, from the tab's left edge | JetBrains Client | Ideate before | Ideate now |
|---|---|---|---|
| File, Project Errors | 14 | 12 | 14 |
| Qodana, a terminal | 12 | 12 | 12 |

Not measured: the header with its tabs in one list, and compact mode. Between the two lines of an empty Project Errors
(addendum of issue 1067) are 6 dp: the 2 px of `StatusText`, and 2 px below and above the texts of
`SimpleColoredComponent`. Test: `ProblemsToolWindowTest.aProblemsTabHasMoreRoomThanAPlainOne`.

**Addendum, 28 Dec 2026, 23:40 IST.** Vulnerable Dependencies isn't one of the tabs that can come to Problems: a remote-development backend doesn't
have it, so JetBrains Client doesn't show it either (issue 1061, [action-protocol.md](../action-protocol.md)).

## Addendum 2026-12-29 00:49 IST: the strip button and the problem counter give the focus (issue 1056)

Measured in JetBrains Client: a click on the Problems button in the strip, or on the counter at the top right of the editor,
opens the window and gives it the focus. Down then moves the selection in the list, the caret stays where it was. Ideate does
the same now, for every window that a click on its button opens. With Problems open on another tab, the counter selects File and
gives the focus too (`ProblemsView.toggleCurrentFileProblems`, read, not measured).

The soft keyboard doesn't open by such a click, also where the window starts with a text field (Commit, a search field,
Terminal): it opens at a tap into the field. Closing the window by its button, or Escape, gives the focus back to the editor, and
the keyboard is then as it was before the click: `keyboardBeforeWindow` in `ClientScreen`, on top of `focusEditor` (issue 1065). A
tap into the editor forgets it. A window that the backend opens itself (Run, Debug, inspection results) keeps its own rule.

Checked in the desktop app: after Terminal's button the next letters go into the terminal; after the counter, Down moves in the
list. The first time Problems opens in a session, its tabs come from the backend: keys pressed before they are there still go to
the editor. Not checked on a phone yet.

## Addendum 2026-12-29 01:27 IST: File stayed selected once after an inspection (issue 1087)

Seen once in four runs on the tablet, and the app's log of that run was still there. After the inspection the backend listed the
tabs and said which one is selected:

| Run | Tabs | Selected, as the backend said |
|---|---|---|
| the faulty one | File, Project Errors, Qodana, Inspections on … | 0, File, for 18 s, until a tap on the results |
| the good ones | the same | 3, the results |

Ideate had selected nothing itself, so it showed what it was told. A test replays the new tab and its selection in both orders;
the results show in both. Nothing was changed: guessing from a new tab would also move the user away from a tab they had chosen.

## Addendum 2026-12-29 01:47 IST: strip buttons and the toolbar on the tablet (issues 1056, 1071)

By touch, with the focus in a file:

| Window | Soft keyboard before | With the window open | After its button again |
|---|---|---|---|
| Problems | closed | closed | closed, caret in the editor |
| Problems | open | closed, it has no text | open, typing goes on in the file |
| Terminal | closed | closed, Terminal has the focus | closed |
| Terminal | open | open, Terminal has the focus | not checked |

Problems' toolbar is there with an empty File tab, and View Options opens by a tap. Still not checked: a phone.

## Addendum 2026-12-29 01:47 IST: an empty Problems window has the focus (issue 1090)

JetBrains Client, three fresh starts: Down, ⌘6 and three more Downs at once, the first opening of Problems. The caret moved for
the first Down only, so no key after ⌘6 reached the editor. IntelliJ gives the focus to the window's container while it has no
content (`getShowingComponentToRequestFocus`), and holds no keys back (`IdeEventQueue.flushDelayedKeyEvents` does nothing).

Ideate does the same: when a window that is to take the focus has nothing on screen after three frames, `EmptyWindowFocus` in
`ClientScreen` takes it, and the list gets it when the tabs arrive. Keys pressed in between do nothing. This holds for every tool
window, by its button, its key or the problem counter. Checked in the desktop app, each at its first opening: Git by ⌘9
and Problems by the counter; the caret stayed where it was, and the content had the focus once it came. Not checked: a phone or
tablet, where an open soft keyboard may close for a moment before Terminal's text is there.

## Addendum 2026-12-29 02:25 IST: the focus waits while the soft keyboard is open (issues 1090, 1088)

A phone showed the fault the last addendum named: at the first opening of Terminal with the soft keyboard open, the keyboard slid
away after 0.2 to 0.5 s and was back at 1.3 s, because `EmptyWindowFocus` takes no text. While the soft keyboard is open the
focus now stays in the editor until the content is there, as before issue 1090; without it the empty window still takes the focus.
A test holds each case. Not checked on a phone yet with this change.

On the same phone, for issue 1088: a tap on a line number sets a breakpoint, a tap on its icon removes it, and the soft keyboard
stays as it was, closed or open. A tap in the text opens it. The run icon in the gutter was not tried.
