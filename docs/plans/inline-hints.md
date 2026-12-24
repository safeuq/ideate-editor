# Inline hints in the editor (issue 601)

JetBrains Client 263.7307.200 shows small grey boxes inside a line of code: a parameter's name before an argument (`of(e1: 1)`) and an inferred type (`forEach(Integer item -> …`). Ideate draws nothing there. This plan records what the backend sends, how the client draws it, and what Ideate builds.

## What the backend sends

The hints come in the document's markup, as highlighters with their own rd classes. No request is needed: `MarkupExtensions` already attaches the extensions that go with them.

| Model | Example | Fields used |
|---|---|---|
| `HintInlayHighlighterModel` | `e1:` | `start`, `placement`, `relatesToPrecedingText`, `priority`, `text` (parts joined), `textAttributesKey`, `inlayProperties` |
| `MultipleDeclarativeHintsInlayModel` | `Integer` | `start`, `hints[].data`: bytes written by `RdInlayDataExternalizer` |

`data` holds, in order (`InlayData.kt`, `PresentationTreeExternalizer.kt`, `TinyTree.kt`):

1. position: a number, 0 inline (offset, related to the text before, priority), 1 end of line (line, priority), 2 above the line (offset, two priorities);
2. tooltip: a boolean, then the text when it is true;
3. format: three enum names, e.g. `Default`, `AsInEditor`, `OnlyPadding`;
4. the tree: its size, then three byte arrays (first child, next child, tag) and one value per node. The hint's text is the text nodes in tree order. A collapsed list shows its "collapsed" branch, an expanded one the other;
5. provider id and "disabled".

Numbers are IntelliJ's compressed ints (`DataInputOutputUtilRt.readINT`: one byte below 192), texts are `IOUtil.readUTF`.

## How the client draws them

The boxes are measured in the Breakpoints dialog's preview (editor font 13, line height 22, 2 px per dp; `out/601/client-preview.png` in the session's folder).

| | `e1:` (`FrontendInlayModelAdapter.createRenderer`, read with `javap -c`) | `Integer` (`InlayPresentationList.paint`) |
|---|---|---|
| text size | editor size − 1, UI font | editor size, or − 1 for `ABitSmallerThanInEditor` |
| box height | text height + 1 + 1: 14 | line height − 2 × gap: 20 (gap 1, or 2 when the line is at least 2 higher than the editor's own) |
| box width | text + 1 + 1, then widened (below): 20 | text + 7 + 7 (`OnlyPadding`) or 6 + 6 (`MarginAndSmallerPadding`): 58 |
| margin outside the box | 2 + 2 | 0, or 2 + 2 for `MarginAndSmallerPadding` |
| box top | (line height − text height) / 2 | gap |
| colours | the model's key, else `INLINE_PARAMETER_HINT` | `INLAY_DEFAULT`, `INLINE_PARAMETER_HINT` or `INLAY_TEXT_WITHOUT_BACKGROUND` (no box) |
| background | alpha 0.55, corners of arc 8 | the same |

"Text height" is `ceil` of the drawn height of `Albpq@`: 12 at size 12 (0.932 × the size for Inter); the baseline is 0.74 × the size below its top, rounded up.

Widening (`adjustToNextTextEqualWidth`): the hint takes a whole number of characters. With `width` = 18 (text 16 + 1 + 1) and a space of 8: `inset = 8 − (18 + 4) % 8 = 2`, 1 on each side, so the box is 20 and the hint 24 = 3 × 8. An inset of a whole space counts as 0.

Where the caret stands at a hint's offset (`EditorUtil.inlayAwareOffsetToVisualPosition`): after a hint that belongs to the text behind it (`e1:|1`), before one that belongs to the text in front of it (`name|: String`).

## What Ideate builds

1. `session/InlineHints.kt`: `InlineHint`, `InlineHints.of(model)` for the two models, and the reader of `data`. A hint travels as a `Highlight` with `hint` set and an empty range, so it follows local typing (`shiftHighlights`) and is styled by the scheme like every other highlight.
2. `ui/InlineHints.kt`: `RowHints`, the laid out hints of one visual row, with the only column → x and x → column of a row:
   - `textX(column)`: the left edge of the character at the column, after every hint there;
   - `endX(column)`: the right edge of the character before the column, before every hint there;
   - `caretX(column)`: by the caret rule above;
   - `columnAt(x)`: a point inside a hint gives the hint's column.
3. `ui/EditorView.kt`: every `column * metrics.charWidth` for text goes through `RowHints`. The text is laid out once, as before; each part between two hints is drawn moved right by the hints before it.

Rules kept: positions stay document offsets, so nothing sent to the backend changes; hint texts are never logged; a model that can't be read is skipped, with one log line per class.

Not in this step (issue 612):

- a click on a hint (go to the type, expand a collapsed list), hover and tooltip, and the hint's own menu;
- hints above a line (author, usages) and icons in hints;
- hints shown only while Ctrl is held (`inPushToHintMode`): not drawn at all;
- the arrow keys stepping over a hint: IntelliJ stops on both sides of it, Ideate on one.

## Tests

- the reader: bytes written the way `RdInlayDataExternalizer` writes them, for one text, for a collapsed list, and cut short;
- `RowHints`: the three x's and `columnAt` around a hint of each kind, and the widening's numbers above;
- the editor: with a hint, a click behind it puts the caret at the right offset.
- the editor: with two hints in a line the text is drawn once, moved apart (it stood there three times, because clipping with infinite edges clips nothing).

## Addendum 2026-12-24 11:41 IST: tooltip, clicks and the hint's menu (issue 612, step 1)

The first part of "Not in this step" is built. IntelliJ's classes: `DeclarativeInlayHintsMouseMotionListener` (hover), `DeclarativeInlayEditorMouseListener` and `DefaultInlayInteractionHandler` (clicks), `InlayPresentationList` (parts, opened lists), `PresentationEntryBuilder` (tree to parts); in JetBrains Client `FrontendDeclarativeInlayInteractionHandler` sends the events.

| The user does | On `List<Map<...>>` (declarative) | On `e1:` (plain) |
|---|---|---|
| rests the mouse on it | the tooltip in the hint's `data`, e.g. `@NotNull` for `!`; none for a Java type | `getTooltip(highlighter id)` of the provider `HINT_INLAY_HIGHLIGHTER_TOOLTIP_PROVIDER_MODEL_KEY`; nothing when blank |
| holds Cmd (Ctrl) over it | hand cursor, and the parts with that action (`List`) in the colour of `REFERENCE_HYPERLINK_COLOR` | nothing |
| Cmd-clicks (Ctrl-clicks) | `DeclarativeHintActionInvokedEvent(node index, mouse event, highlighter id, hint index)`: opens `List.class` | nothing |
| clicks | on `<...>`: opens the list, `List<Map<Integer, String>>`; nothing is sent | nothing |
| right-clicks, or presses long with a finger | `DeclarativeHintOpenMenuEvent(mouse event, highlighter id, hint index)` | the editor's menu |

- Every click also moves the caret, as in IntelliJ. "Go to Declaration" doesn't run: `EditorUtil.isPointOverText` is false over a hint.
- A node with an action has payload type 1 (with text) or 2 (a scope, tag 10, around several texts); the action itself isn't sent, only its node's index goes back.
- An opened list stays open when the backend sends the hint again (`InlayPresentationList.updateStateTree`). Ideate keeps the opened lists per highlighter id, so they close when the file is opened again.
- The menu is a list popup of the backend, e.g. "Disable 'Lambda parameter types' Inlay Hints". The backend places it by the editor (`BePopupPositionEditorContext`), so it stands at the caret, as `BestEditorPointShowPopupHandler` shows it in JetBrains Client. IntelliJ without a backend shows it at the click.
- The menu has no entry for the hint's action, so a finger can't run it, as in JetBrains Client.
- The tooltip stands over the line at the pointer (`PresentationFactory.showTooltip`), and goes with any key, a text change or scrolling.

Still open in issue 612:

- hints above a line. Author and usages are Code Vision, with a model and a click event of their own (`CodeVisionHighlighterModel`, `CodeVisionModel.clicked`); there a plain click runs the entry;
- icons in hints;
- the arrow keys stepping over a hint;
- hints shown only while Ctrl is held.

## Addendum 2026-12-24 12:45 IST: hints above a line, Code Vision (issue 612, step 2)

"2 usages" or an author above a method. IntelliJ's classes: `EditorCodeVisionContext` (groups the entries by line), `CodeVisionHost.getAnchorForProvider` (place), `CodeVisionListPainter` and `BlockCodeVisionInlayRenderer` (drawing), `CodeVisionInlayRendererBase` (mouse), `CodeVisionContextPopup` (menu), `FrontendCodeVisionHandler` (what JetBrains Client sends). In Ideate: `session/CodeVisions.kt` (data and place) and `ui/CodeVisionView.kt` (drawing and mouse).

| What | Value |
|---|---|
| Data | an ordinary highlighter with `CodeVisionHighlighterModel.codeVisionEntry`, e.g. provider `java.references`, text `1 usage` |
| Place | the group's position, else the provider's, else the default one: `Top` is a row above, `Right` is after the line's end. A new backend for Java sends `Right` |
| How many | at most 5 above and 5 after a line (from the backend's settings) |
| Row above | one line height, starts at the line's first character that isn't blank |
| After the line | 5 dp behind the last character; for a wrapped line behind its last row |
| Text | UI font, editor font size - 1, colour `INLAY_TEXT_WITHOUT_BACKGROUND`; the gap between two entries is that font size |
| Under the mouse | `Link.activeForeground`, underlined, hand cursor; the tooltip after 1000 ms |
| Click | `TextControlModel.codeVisionModel.clicked` when the provider has `useClickInfoEvents`, else `provider.clicked`. On `1 usage` the backend goes to it |
| Right click, long press | the entry's own actions, "Hide `Code Vision: Usages` Inlay Hints" (`!Hide`), "Hide All `Code Vision` Inlay Hints" (`!HideAll`), "Configure…" (opens the page `inlay.hints` in the client) |

- The row above shares its room with a logpoint's "Log:" box (`rowGaps` in `EditorView`), so clicks, the caret's Up and Down, the breakpoint spots and the bulb know it.
- When entries appear or go, the caret's line stays where it is in the view, or the middle line when the caret isn't in the view (`CodeVisionVisualVerticalPositionKeeper`).
- A line inside a collapsed region shows no entries.
- Left out: the "more" entry (off by default in IntelliJ, `editor.codeVision.more.inlay`), selecting the provider's row on the settings page, the mouse position in `provider.clicked` (`ClickPosition`, sent as null).

Still open in issue 612: icons in hints, the arrow keys stepping over a hint, hints shown only while Ctrl is held.

## Addendum 2026-12-24 13:20 IST: the caret beside a hint, and where a click's list opens (issue 612, step 3)

In IntelliJ every inline hint is one visual column, so an offset with one hint has two places for the caret. IntelliJ's code: `CaretImpl.moveCaretRelatively` (Left, Right), `EditorCoordinateMapper.xyToVisualPosition` (click, Up, Down), `EditorUtil.inlayAwareOffsetToVisualPosition` (a caret set by its offset). In Ideate: `CaretMove.hintsPassed` is how many of the hints at its offset the caret stands behind, `KeptColumns` keeps it per caret, `RowHints` knows the places.

| In `of(e1: 1)`, `e1:` being the hint | The caret |
|---|---|
| Right from behind `of` | `of(`, before the hint |
| Right again | behind the hint; the offset, 10:23, stays |
| Left from behind `1` | behind the hint, then before it |
| Shift+Right, Shift+Left | one character, the hint with it |
| click, Up, Down | the hint's left half: before it, its right half: behind it |
| End | behind the last hint of the row, e.g. behind `Stream<List<...>>` |

- Every caret moves by this rule. Hints behind the line's end (`atLineEnd`) have no place of their own.
- A step over a hint starts the caret's blink anew, though the offset stays.
- Not yet: text typed before a hint should push it to the right, and text typed behind it should leave it (`InlayModelImpl.beforeDocumentChange`). Until then only the hint's own side counts.

The list of "2 usages" opens at the click, not at the caret. The click sends `ClickPosition(x, y, text control)`, in dp of the editor's content; the backend sends the same point back in `RdShowUsagesSession.popupWindowContext` (`RdEditorScreenPositionPopupWindowContext`), and `FrontendShowUsagesManager.getPopupLocation` opens the list there. Without a point it opens at the caret, as for Cmd+B. This replaces "sent as null" in the addendum above. The keys stay with the editor after a click, so Up, Down, Enter and Escape work in the list. The author entry opens no popup: it turns "Annotate with Git Blame" on.

Still open in issue 612: icons in hints, typing beside a hint, hints shown only while Ctrl is held.

## Addendum 2026-12-24 13:42 IST: typing beside a hint (issue 612, step 4; issue 661)

IntelliJ's code: `InlayModelImpl.beforeDocumentChange` and `INLINE_ELEMENTS_COMPARATOR`; `EditorModificationUtilEx.insertStringAtCaret` for the caret afterwards. `|` is the caret, `<…>` a hint:

| Before | Type `a` |
|---|---|
| `of(\|<e1:>1)` | `of(a\|<e1:>1)`: the hint moves right |
| `of(<e1:>\|1)` | `of(<e1:>a\|1)`: the hint stays |
| `of(<e1:>\|<: int>1)` | `of(<e1:>a\|<: int>1)`: only the hints behind the caret move |

- Behind typed text the caret stands before every hint there, so the next letter goes to the same side.
- Text inserted where no caret stands: `e1:` stays, `: int` (a hint of the text before it) moves right. Step 1 had this the wrong way round.
- Two hints at one offset: `e1:` first, `: int` last. Step 1 had this the wrong way round, too.
- The view tells the session the side of each caret it moves (`EditorActions.hintsPassed`); the session moves the hints (`ClientSession.shiftHighlights`) and gives the caret's side after typing back in `EditorFile.hintsPassed`.
- Limit: text typed before the last caret move and not confirmed yet is typed again with the default side when a change of the backend's arrives. The hint is on the wrong side then until the backend sends it again.

Issue 661, found by this step's test: a backend change that arrives while typed text is unconfirmed takes the text back and types it again, but the highlights were not moved back (since e115015e). `EditSession.rollBackPending` now keeps its edits for the next report.

Still open in issue 612: icons in hints, hints shown only while Ctrl is held.

## Addendum 2026-12-24 14:05 IST: text typed at a hint, corrected (issue 612)

The table of step 4 above is wrong for JetBrains Client: it describes IntelliJ without a backend. The constructor of `FrontendInlayModelAdapter` calls `InlayModel.setConsiderCaretPositionOnDocumentUpdates(false)`, so the caret's side doesn't count. `|` is the caret, `<...>` a hint:

| Before | Type | After |
|---|---|---|
| `make(\|<size:>3)` | `1` | `make(<size:>1\|3)` |
| `make(<size:>\|3)` | `1` | `make(<size:>1\|3)` |
| `x\|<: int>` | `y` | `xy\|<: int>` |
| `make(\|<size:>3)` | a space | `make( \|<size:>3)` |

- Blank text (spaces, line breaks) goes to the hint's other side: `FrontendInlayDocumentWatcher.documentChanged`.
- Seen with a backend, 13:58 IST: Ideate had moved `size:` behind the digit typed before it, and it stayed there. The backend sent nothing (logged), because its own hint had not moved; after a reconnect it was in the right place. So a hint placed otherwise here than there is never corrected.
- The session no longer hears of the caret's side: `EditorActions.hintsPassed` is gone, and `EditorFile.typedAt` says where text was just typed. The limit named in step 4 is gone with it.
- Not taken over: with several hints of one kind at one offset the client moves only one of them for a blank, Ideate all.
- JetBrains Client sends the caret's side as `DocOffsetAndVirtualModel.logicalLeansForward` (`UtilKt.createModelCaret`); Ideate always sends false. No effect of it is known.

## Addendum 2026-12-24 14:15 IST: icons and push-to-hint need nothing (issue 612)

Read in IntelliJ 263.7307.200; an IntelliJ backend sends neither:

| Left open above | What the backend sends |
|---|---|
| Icon of a plain hint (`HintInlayHighlighterModel.icon`) | always null: `BackendHintInlayModelCreator.createModel` |
| Icon in a declarative hint (`InlayTags.ICON_TAG`) | never: `PresentationTreeBuilderImpl.icon` and its reader in `PresentationEntryBuilder` are commented out |
| Hints shown only while Ctrl is held (`InlayProperties.inPushToHintMode`) | always false, same `createModel`; IntelliJ's own sources have no push-to-hint |

JetBrains Client has code for both, most likely for Rider's backend. So nothing of issue 612 is left to build; a long press and a tap beside the menu are still to be checked on a touch device.

## Addendum 2026-12-24 14:54 IST: a hint's action by touch (issue 682)

A finger has no Cmd or Ctrl, so a type hint's long-press menu starts with "Go to Declaration" (deviation D62).

- The menu is the backend's popup. `ClientSession.hintMenu` hands the entry to `BackendPopups.nextEditorPopupStartsWith` before it asks for the menu, and the next list popup in the editor gets it as its first row, with a line under it.
- The row's number that goes back to the backend (`WizardPopupContent.selectedValueChanged`) counts the backend's rows only.
- `ContextMenuArea.onOpen` says whether a finger opened the menu. The editor's own `fingerPress` is one press behind at a right click, because the menu sees the press first.
- What an action can be: `InlayActionHandler` has four implementations in IntelliJ 263.7307.200 (`psi.pointer.navigation.handler`, `java.fqn.class`, `kotlin.fqn.class`, `py.pseudo.keyword.pattern`), and all four navigate. Opening a shortened list is not an action but the tap itself (`HintPart.list`), so it gets no entry.
- Checked on a phone (S24+), 15:10 IST: a long press on `Integer` in `forEach(Integer item ->` shows "Go to Declaration", the line, "Disable 'Lambda parameter types' Inlay Hints"; the entry opens `Integer.class` at its declaration.

## Addendum 2026-12-24 23:57 IST: several hints at one place (issue 681)

Ideate keeps moving all hints of one side around a typed blank: D81. `TypingBesideHintsTest.hintsOfOneSideStayTogetherAroundABlank` holds it.

## Addendum 2026-12-25 03:49 IST: a tap beside "2 usages" (issue 806)

On Android, Compose gives every clickable part smaller than 48 dp the touches around it too (`ViewConfiguration.minimumTouchTargetSize`, used in `NodeCoordinator.hitTest`). "2 usages" is one line high, so a tap on the text above or below it opened the usages instead of setting the caret. On the desktop that size is 0, and a mouse never gets it.

`ExactTouchBox` in `EditorView` sets it to 0 for everything in the editor's text area; nothing got larger. What it covers:

| Part | Before |
|---|---|
| Code vision entries, the bulb, the rows between the parts of a diff | clickable parts of their own: took touches beside them |
| Inlay hints, folded text, gutter icons with the run menu | found by their place in the editor's own hit test: were right |
| A diff's gutters and title | stand beside the text, where the direct hit in the editor wins: were right |
