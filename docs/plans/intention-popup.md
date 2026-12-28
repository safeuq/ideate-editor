# The Alt+Enter list (pending row 102)

Started 2026-12-01 07:26 IST.

## What happens (seen on be33, 263.7307.200)

Alt+Enter, the editor menu's "Show Context Actions" and the hover popup's "More actions" all run the backend action
`ShowIntentionActions` at the caret (`ClientSession.runEditorAction`). The backend answers with a list popup, a
`BeAbstractPopup` with `WizardPopupContent` / `StepPopupContent` and one `BeListPopupLine` per row, which Ideate's
`BackendPopups.showList` already turns into a `PopupList`:

```
Backend list popup '': Initialize variable 'gre', Create switch statement, Enable option 'Inferred annotations' for 'Annotations' inlay hints
```

This is also JetBrains Client's path: the list is not a frontend popup, it comes through `ThinClientPopupsHost` and
`WizardPopupProvider` / `DefaultLineStep` (`intellij.rd.ui.jar`) [bytecode].

So the list existed already. Three things were wrong:

| # | Problem | Cause | Change |
|---|---|---|---|
| 1 | The list showed at the top of the window, not at the caret | the popup's `context` is `BePopupPositionEditorContext(editorId, position)` (or `BePopupPositionEditorAnchorContext(anchor, editorId, position)`), which `anchorOf` didn't know, so the no-anchor fallback (top centre) was used | `BackendPopup.atCaret`; `ClientScreen` passes such popups to the main `EditorView` (`caretPopup`), which draws them under the caret line at the caret column as the usages popup is drawn (`CaretBackendPopups` in `popup/BackendPopupView.kt`), and a click outside cancels |
| 2 | A click on "Initialize variable 'gre'" opened an empty submenu and ran nothing | every intention row has a submenu (its options: fix all, edit inspection settings, …), `hasSubstep = true`, and Ideate opened the submenu for any row that had one | as IntelliJ's `ListPopupImpl.handleFinalChoices`: a click on the row or Enter is a final choice even with a submenu (only the row's arrow opens it), so `BackendPopups.choose` fires the row's `signal`; if the backend answers with a `nextStep` (a row that is only a group) that step is shown |
| 3 | "Show Context Actions" disabled in the editor menu | it was in `ActionMenus.UNSHOWN_ACTIONS` (its popup was thought not to reach Ideate), and the local fallback menu had `enabled = false` | removed from the set; the local item runs `ShowIntentionActions` |

Also: the hover popup's "More actions ⌥⏎" link is back (row 44 C had left it out on the wrong belief that there was
no list).

## Checked live (be33, Main.java, `gre` with "Variable 'gre' might not have been initialized")

- Alt+Enter: the list opened in its own popup at the editor (no "placed by" log line, so the context was an editor
  one), rows "Initialize variable 'gre'" (red bulb), separator, "Create switch statement", "Enable option …".
- A click on "Initialize variable 'gre'": `chose 'Initialize variable 'gre''`, and the backend's file got
  `Object gre = null;`.
- The run widget's More Actions and the project widget's list still open and list their rows (neither has a row with
  a submenu, so the group-row case of change 2 is not checked live; noted below).

## Open

- A list row that is only a submenu (an action group, `hasSubstep` with no action of its own): now its signal fires
  first and its `nextStep` is shown if the backend sends one. Not seen live; if such a row stops opening its
  submenu, set `isExpanded` for it as before (the old code in `choose`).
- The row's arrow (open the options submenu without running the row) isn't drawn; IntelliJ shows ▸ at the right.
- Keys in the list (Up, Down, Enter) need the popup window to have the keyboard; the agent MCP sends keys to the main
  window, so they were not checked by the agent.
- Step 2 of row 102: the light bulb in the gutter at the caret line.

## Addendum 2026-12-01 07:29 IST: rows that are only a submenu (checked in the backend's bytecode)

Fable asked whether a click on a row that must open its submenu still does. Read with javap from
`intellij.platform.backend.split.jar` (`BeWizardPopupContentProvider`) and IntelliJ's `ActionPopupStep` source:

| Client side | Backend | Step's answer |
|---|---|---|
| `line.isExpanded = true` (the old click, now unused) | `addElement$lambda$0` → `doAction(collapse = false, finalChoice = false)` → `executeOrOpenChildPopup` → `step.onChosen(value, false)` | a group's sub-step |
| `line.signal.fire()` (the click now) | `getPopupLine$lambda$2` → `doAction(collapse = false, finalChoice = true)` → `step.onChosen(value, true)` | `ActionPopupStep.onChosen`: for an `ActionGroup` that isn't `isPerformGroup` it still returns the sub-step (`!finalChoice \|\| !item.isPerformGroup()`); for an action or an intention, `FINAL_CHOICE` |

When the answer isn't `FINAL_CHOICE`, `executeOrOpenChildPopup` calls `openChildPopup`, which sets `line.nextStep`;
`BackendPopups.choose` advises `nextStep` for rows with `hasSubstep` and shows it. So a group row opens its submenu
on a click as before, and an intention row runs, as in IntelliJ. Live, none of be33's lists has a group row (the run
widget's More Actions, the project widget, Alt+Enter); the Git branch popup isn't reachable from Ideate's toolbar
(no branch widget), and "Current File" is Ideate's own menu, not a backend list.

## Addendum 2026-12-01 07:31 IST: step 2, the light bulb: research, parked

What the JetBrains Client jars hold [bytecode, constant pools]:
- `FrontendActionPopupHost` (`intellij.rd.client.jar`) draws a bulb gutter icon (`FrontendBulbRenderer`, package
  `…gutterMarks.dotnet.bulbs`) from `solution.actionPopupSession.popupAction: IProperty<PopupActionModel?>`
  (`PopupActionModel`: textControlId, startOffset, endOffset, displayOffset, icon, caption, anchoring, timestamps,
  actionExecuted, escapeAndHighlight). `FrontendIntentionMenuContributor` (an `IntentionMenuContributor`) and
  `AltEnterModel.altEnterPopup` belong to the same path.
- Live probe on be33 (an advise on `popupAction`, removed again): only the initial `null`, also with the caret on
  `gre` (error with fixes) for several seconds. So the IntelliJ backend doesn't fill it; the package name
  (`dotnet`) says it is Rider's path.
- No class in `intellij.platform.backend.split.jar` or the remdev plugin refers to `IntentionHintComponent` or a bulb;
  neither log shows one.

Open: whether JetBrains Client shows a bulb at all with an IntelliJ backend, and if so through what (a Lux overlay, a
backend editor hint, a gutter mark in the markup model). That needs one trace of a real JetBrains Client on be33's
kind of backend with the caret on an error; ui's implementer is using JetBrains Client on 5999 now, so it waits.

## Addendum (2026-12-01, 09:11 IST): JetBrains Client's light bulb (row 105)

One traced run of the real JetBrains Client 263.7307.200 against its own backend on 5999, vcs-demo, with its own config folders. In main() I typed `int x = undefinedName;` and clicked inside `undefinedName`.

**What shows.** A red quick-fix bulb (`expui/codeInsight/quickfixBulb.svg`) appears on that line, in the text area just left of `int` at the indent, not in the gutter column. The editor's code is shifted right to make room; this is IntelliJ's in-text bulb.

**Where it comes from.** It comes from neither a highlighter, an inlay, nor a bulb model. The client asks for it:

| Time | Direction | What |
|---|---|---|
| 47.780 | SEND | `UiContextModel.caret` (the click) |
| 48.057 (+280 ms) | SEND call | `documents.[doc].textControls.[tc].altEnterModel.altEnterPopup(RdPopupMenuSessionParameters(offset = 137))`, the caret offset |
| 48.085 | RECV | `InternId … = expui/codeInsight/quickfixBulb.svg`, then `Success :: RdPopupMenuModel` |

The call went out 26 times in the session, about once per caret stop. Nothing came under intention, lightBulb, gutter, `actionPopupSession` or `popupAction` names. In the same window: `markups…getTooltip` (hover tooltips such as "Cannot resolve symbol 'undefinedName'") and `daemon.highlightingProgressState` LOCAL_STAGES → OFF.

**For row 102.** Ideate can do the same:
- about 250 ms after the caret stops, call `altEnterPopup(offset)`;
- if the returned `RdPopupMenuModel` has items, draw its icon at the line's indent;
- the same model backs Alt+Enter.

The trace didn't print the model's children, so which property holds the icon id is still to be read from the protocol jar.

## Addendum 2026-12-01 09:33 IST: step 2, the light bulb, built

- How it is asked, as JetBrains Client (addendum 09:11 above): 280 ms after the caret stops, and again when the
  text or the problems change, `ClientSession.bulbAt(offset)` calls the tab's
  `textControls[…].altEnterModel.altEnterPopup(RdPopupMenuSessionParameters(offset))`. The first `items` value
  decides; the call's lifetime then ends (a `SequentialLifetimes`, so a newer caret stop also ends an older call).
  Only file tabs (EditorTab controls) ask; diff sides, previews and consoles don't.
- Icon (`bulbIcon`, IntelliJ's `LightBulbUtil.getIcon`): any `ErrorFix` row gives the red
  `expui/codeInsight/quickfixBulb.svg`, else `expui/codeInsight/intentionBulb.svg`; no rows, no bulb. Custom bulb
  icons (one intention with its own bulb) are left out.
- Place (`LightBulbUtil.getPositionMultiLine`): 6 dp right of the text area's left edge; centred in the caret line
  when the line's text starts right of the 28 dp panel (6 + 16 + 6), else on the line above.
- A click runs `ShowIntentionActions`: the same list as Alt+Enter, under the caret line.
- Live on be33, Main.java: caret in `gre` (line 6, unresolved): "4 rows, kinds [ErrorFix, Intention]", red bulb at
  the indent; a click listed Introduce local variable, Remove expression, Create switch statement, Enable option …
  Caret on `String` (line 3): "3 rows, kinds [Intention]", yellow bulb.
- Each answer is logged: `Bulb at 173: 4 rows, kinds [ErrorFix, Intention]`.
- Not done: IntelliJ moves the code right when there is no room left of the text (JetBrains Client's trace showed
  that); Ideate puts the bulb on the line above instead, which is IntelliJ's own fallback.
- Note for shots: the bulb is a popup, and the agent MCP's `screenshot` of window 0 doesn't include popup windows;
  shoot each popup window (`{"window": N}`, bounds from `list_windows`) and lay it over the main shot (ffmpeg
  `overlay`, at (popup − window) × 2).

## Addendum 2026-12-01 09:40 IST: the row's ▸ arrow, built

- A row whose `BeListPopupLine.hasSubstep` is true ends in `expui/general/chevronRight.svg` at the right
  (`PopupRow.hasSubmenu`, drawn in `PopupListView`), as `ListPopupImpl`'s renderer draws the menu arrow.
- A click on the arrow is not a choice. As JetBrains Client's `DefaultLineStep.onChosen(line, finalChoice = false)`
  (read in `intellij.rd.ui.jar`): every line gets `isExpanded = false` and `nextStep = null`, this line gets
  `isExpanded = true`, and the `nextStep` the backend sends is shown (`BackendPopups.expand`). A click on the rest
  of the row stays the final choice (signal), as step 1 made it.
- The step comes first with no items and its rows follow at once (seen: `nextStep` with `[]`, then three Adds
  1 ms later), so `showNextStep` shows the list again on each item while the popup is open. A group-only row's
  submenu (the `choose` path) uses the same function; before, it would have shown the empty step.
- Best guess, written down: the submenu replaces the rows in the same popup, as a group row's already did; IntelliJ
  opens it as a child popup beside the row. Not changed now.
- Live on be33, Main.java, caret in `gre`: of the four rows only "Create switch statement" has a submenu and the ▸.
  Its ▸ showed Edit intention settings, Disable 'Create switch statement', Assign shortcut…; Escape closed it.

## Addendum 2026-12-01 09:45 IST: the options open beside the row (fable's follow-up)

- What JetBrains Client does, from its classes and the protocol (no new trace: ui's scratch client holds 5999 for
  row 75): `DefaultLineStep.onChosen(line, finalChoice = false)` returns an `AsyncPopupStep` that resolves to the
  line's `nextStep`; `ListPopupImpl.handleNextStep` opens it as a child popup (`WizardPopup`'s child). The backend
  sends no separate popup for it: the options come as the row's own `nextStep`
  (`activePopups.[5].content.step.items.[2].nextStep`, seen in the arrow addendum), so the client places it.
- Built: `BackendPopup.submenu` holds the row and the options' list; `PopupListView` draws them in an `AppPopup`
  anchored to that row with Menu's `SubmenuPosition` (`WizardPopup.show`): right of the list, 2 dp over its edge
  (`STEP_X_PADDING`), first row level with the row. The first list stays as it was, its row still selected.
- Keys in the submenu (`ClientListPopupView` with `onLeft`): Up, Down, Enter as in any list; Left or Escape closes
  only the submenu (`BackendPopups.closeSubmenu`, which also sets the row's `isExpanded` back to false); the first
  list then takes the keys again. A click outside the submenu closes it the same way.
- A group-only row (the `choose` path) now opens its step beside the row the same way.
- Live on be33: the list at x 440 to 870, the submenu at x 868, its first row level with "Create switch statement".
  Left in the submenu closed only it; the ▸ opened it again; Escape in it closed only it; Escape in the list closed
  the list.
- For live checks: the agent MCP's `press` goes to window 0 unless `window` names the popup, and popup window
  numbers change as popups open and close, so find each by its bounds in `list_windows` each time.

## Addendum (2026-12-16, 16:25 IST): the bulb on line 1 and in an editor without focus (#479)

Source: `IntentionHintComponent.getPositionMultiLine` and `IntentionsUIImpl.update` (intellij-community 263.7307.200,
platform/lang-impl).

| Case | IntelliJ | Ideate before | Ideate now (`bulbTop`, `EditorView.kt`) |
|---|---|---|---|
| Text starts right of the 28 px panel | centred in the caret line | same | same |
| No room left, panel fits above the visible top (`lineY - panelHeight >= visibleArea.y`) | on the line above | on the line above | on the line above |
| No room left, line 1 (does not fit) | under the line (`y = lineY + lineHeight`) | above, over the tab row | under the line |
| Editor without the focus (the focus is in its Log box) | `update` returns: no bulb is shown (`editor.getContentComponent().hasFocus()`) | asked and shown | not asked; asked again when the editor gets the focus |

Not copied: the inlay-height term (`getBlockElementsForVisualLine`) for block inlays above the caret line, and
`SHOW_INTENTION_BULB_ON_ANOTHER_LINE`. Live (6010, a scratch `Bulb1.java` with no package line, caret at 1:1): the red
bulb moved from the tab row to under line 1. Tests: `EditorBulbTest`.

## Addendum (2026-12-16, 16:47 IST): the bulb on a line with a logpoint box (#479)

A logpoint's box is a block inlay above its line, drawn inside the line's list item, so `item.offset` is the box's top,
not the text's. `bulbTop` now takes the text's top (`item.offset + logpointGaps[caretRow]`), `metrics.lineHeight` and
the inlay height, and copies `getPositionMultiLine`'s `panelAndInlayHeight = inlay + lineHeight - (inlay - panel) / 2`.

| Live (6010, scratch `Bulb1.java`, logpoint between lines 4 and 5, caret on line 5 `  int x = "s";`) | Bulb icon top (window y) |
|---|---|
| Before (fe2ce83f) | 150, over line 4's `void` |
| After | 173, above the box, left of "Log:"; IntelliJ's formula gives 234.5 − 67 + 6 = 173.5 (inlay 62, line 22, panel 28) |

`SHOW_INTENTION_BULB_ON_ANOTHER_LINE` is not a user setting: it is a project key (default 0, read with
`.get(project, 0)`) that only `InlayRunToCursorEditorListener` sets, to `ACTION_BUTTON_SIZE + ACTION_BUTTON_GAP`, while the
debugger's run-to-cursor button shows. Its issue is filed with that.

## Addendum (2026-12-27, 22:43 IST): a name in HTML (issue 875)

`int broken = "text";` with the caret in the string: the backend sends the second row's name as a `BeLabel` with
`<html>Migrate 'broken' type to 'String'</html>`; the other names come without tags. `BeRow.of` takes a label's text
through `swingText` now, as Swing's `JLabel` does: only a text that starts with `<html>` is HTML. That goes for every
backend list and tree with such labels. Bold or code inside a name is not drawn; this name has none.

Seen live on the Mac: the row reads `Migrate 'broken' type to 'String'`. Not compared with JetBrains Client live.

## Addendum (2026-12-29, 01:47 IST): a preview beside the list (issue 1018)

What the selected row would do stands beside Alt+Enter's list, as in IntelliJ (`IntentionPreviewPopupUpdateProcessor`,
`IntentionPreviewComponent`, `IntentionPreviewEditorsPanel`).

**Protocol.** The popup's own rows can't be asked for a preview. `altEnterModel.altEnterPopup` of the editor's text
control, with the caret's offset, gives the same rows with ids; `previewItem(id)` answers for one row. It is asked once
per list, when the first preview is wanted, and stays open as long as the list. Our rows find their ids by name, the
second of two equal names the second id. `previewItemFetchingFileType` has no handler and fails; the file's own
extension gives the language.

| Answer | Shown |
|---|---|
| `RdHtmlPreviewInfo` | the text, 345 wide with a 13 pt font, inset 6 and 10 |
| `RdCustomDiffPreviewInfo` (whole old and new text) | the changed places, cut and marked as `IntentionPreviewDiffResult.create` does |
| `RdIntentionPreviewDiffResult` (places cut already) | the same |
| null | no box |
| `RdDiffPreviewInfo`, `RdMultiFileDiffPreviewInfo`, `RdModernPreviewInfo` | no box; none of them came in five places of Java code |

**Behaviour.** A row is asked for once the selection has rested on it for 100 ms (IntelliJ asks at once and gives the
question up again; it has no network in between). The next selection cancels the question, answers are kept while the
list is open, and the list never waits. Rows of a submenu have none. Quick Documentation's keys (F1) hide and show it;
that is kept in Ideate's own settings (`SHOW_INTENTION_PREVIEW`), as IntelliJ's "Show preview for intention actions when
available". The line under the list names the first of those keys.

A click on the preview closes the list and runs nothing, as in JetBrains Client (tried there on a text and on code). In
Ideate it does so when the finger or the button goes up, so a long preview can be scrolled by touch.

**Place.** 5 from the list, upper edges in line: right of it, else left, else narrower on the wider side; under 300 wide
there is none. So it never covers the list, and a phone held upright has none.

**Sizes of the code.** 22 a line and 6 under each place, at most 300 high, then it scrolls; the code starts at 10, or 12
behind the widest number (`LINE_NUMBERS_COLOR`); a 1 px line in `METHOD_SEPARATORS_COLOR` between two places; long lines
wrap. Recent Locations draws its code with the same function (`CodeSnippet`).

A changed or removed text that runs over a line's end is marked up to the right edge, an empty line too. A text preview
is a plain text pane: 17 a line, with no more space between two paragraphs.

Compared live with JetBrains Client 263.7307.200 on the Mac, on the class `Cover`: "Create test" is 345 × 63 and
"Convert into compact source file" 300 × 123 in both, and the line under the list has the same place (8 under the last
row, then 31 high).

Not done: the previews of completion lists and of Surround With, and the same line under other lists, such as Related
Symbol's: F1 shows nothing there in Ideate yet. Not looked at on a tablet or a phone.
