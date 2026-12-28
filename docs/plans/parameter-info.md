# Parameter Info (Cmd+P), row 45

Written 2026-12-01 04:41 IST.

## Why nothing shows today

`ParameterInfo` is in `ActionMenus.UNSHOWN_ACTIONS`. In the action check (docs/action-protocol.md, "View ▸ … Parameter Info") the action ran on the backend but nothing reached Ideate. The cause: the backend sends the popup's data through an rd extension on the editor's `TextControlModel`, and an rd extension only connects once both sides have created it. Ideate never creates it.

## What the backend sends

From `intellij.rd.ide.model.generated.jar` (`ParameterInfoModel.Generated.kt`) of the JetBrains Client 263.7307.200 that Ideate already builds against:

| Class | Fields |
|---|---|
| `ParameterInfoModel` (ext `"parameterInfoModel"` on `TextControlModel`, hash -5865886351916777609, threading Default) | `parameterInfo: IProperty<ParameterInfoContextsModel?>` |
| `ParameterInfoContextsModel` (bindable) | `initialContext: ParameterInfoContext`, `context: IOptProperty<ParameterInfoContext>` (later updates), `hintContextuallyDisposed: ISignal<Unit>` |
| `ParameterInfoContext` | `items: List<SignatureItemModel>`, `matchedSignature: Int?`, `range: Range(from, to)`, `suppressSuggestion`, `isForcedByUser` |
| `SignatureItemModel` (abstract) | `currentArgumentIdx: Int`, `isDeprecated`, `isDisabled` |
| `SignatureItem` | `text`, `startParamOffsets: List<Int>`, `endParamOffsets: List<Int>` |
| `HtmlRawSignatureItem` | `htmlText` |
| `RichTextRawSignatureItem` | `signature`, `description: RichAttributedTextBlockModel(lines)` |
| `RawSignaturePresentationItem` | `parameters: List<RawParameterPresentationItem(nameAndTypeHtml, defaultValueHtml, isMismatched)>`, `separator` |

Example of what to expect for `builder.append(|)` (a guess at the values; the live check writes the real ones here):

```
ParameterInfoContext(
  items = [SignatureItem(text = "Object obj", startParamOffsets = [0], endParamOffsets = [10], currentArgumentIdx = 0, …),
           SignatureItem(text = "String str", …), …],
  matchedSignature = null, range = Range(from = 120, to = 121), suppressSuggestion = false, isForcedByUser = true)
```

## How JetBrains Client shows it

From `intellij.rd.client.jar` (closed source, read with javap):

- `FrontendParameterInfoHost.FrontendParameterInfoTextControlListener`: for each editor, `textControlModel.parameterInfoModel.parameterInfo.viewNotNull(lifetime) { lt, contexts -> FrontendParameterInfoMediator.new(lt, editor, project, contexts, host) }`.
- `FrontendParameterInfoMediator`: shows the platform's own `ParameterInfoController` through `ShowParameterInfoContext` and `FrontendParameterInfoHandler`, starting from `initialContext`, then `update(context)` for each `context` change. It fires `hintContextuallyDisposed` when the controller closes the hint itself (the caret left the call).
- So the look is IntelliJ's own `ParameterInfoComponent` (platform/lang-impl `codeInsight/hint`): one row per signature, the current parameter in bold, deprecated rows struck through, disabled rows grey, the matched signature with the highlighted background, shown above the call.

## What Ideate needs

Session (mine):
1. `session/ParameterInfo.kt`, new: `class ParameterInfo(log)` with `fun attach(controlLifetime, path, control: TextControlModel)`. It does `control.parameterInfoModel.parameterInfo.viewNotNull(controlLifetime) { lifetime, contexts -> … }`: shows `contexts.initialContext`, follows `contexts.context.advise(lifetime)`, clears the state when `lifetime` ends.
2. `fun close()` (Escape, caret moved outside `range`, another editor focused): clears the state and fires `contexts.hintContextuallyDisposed`. Best guess, written down: JetBrains Client fires it only when the hint closes by itself; Ideate fires it on every close it makes, since Ideate has no backend-free way to know which case it is.
3. Mapping to plain data in `SessionState.kt`: `data class ParameterInfoState(path, offset = range.from, rows: List<SignatureRow>, matched: Int?)`, `data class SignatureRow(text, bold: IntRange?, deprecated, disabled)`.
   - `SignatureItem`: `bold = startParamOffsets[currentArgumentIdx] until endParamOffsets[currentArgumentIdx]` when the index is in range.
   - `HtmlRawSignatureItem`: tags removed, the `<b>…</b>` part bold.
   - `RawSignaturePresentationItem`: parameters' `nameAndTypeHtml` (tags removed) joined by `separator`, the `currentArgumentIdx` one bold.
   - `RichTextRawSignatureItem`: the signature lines' text, no bold (parked until one is seen).
   - Empty `items`: "No parameters" row, as IntelliJ shows `<no parameters>`.
4. `ClientSession.kt`: call `parameterInfo.attach(controlLifetime, path, control)` in `document.textControls.view` for `EditorTab` controls, next to the markup extension; expose the state in `SessionState.parameterInfo`.
5. `ActionMenus.kt`: take `"ParameterInfo"` out of `UNSHOWN_ACTIONS`, so the View menu item and Cmd+P (the keymap's own shortcut) run it.
6. Test `ParameterInfoTest`: the mapping for each item kind, the bold range, the index out of range, and close() firing the signal (with a plain `ParameterInfoContextsModel` built in the test).

UI (I tell ui which files I touch):
7. `ui/ParameterInfoPopup.kt`, new: a popup above the line of `offset`, left edge at that column, colours and font from `Islands` the way `LookupPopup` does; rows as in `ParameterInfoComponent`.
8. `ui/EditorView.kt`: show the popup when `parameterInfo?.path` is this editor; Escape closes it (before the editor's own Escape); a caret move outside the range closes it.

Not in this row: the autopopup of Parameter Info after a completed method (`AutoPopupControllerRpc.autoPopupParameterInfo`, docs/completion-protocol.md), and moving between signatures (`ParameterInfoListView.NextSignatureAction`, which is for the completion summary).

Live check: on my own backend, `builder.append(` then Cmd+P; write the real `ParameterInfoContext` here; Before/After shots for haiku; JetBrains Client with its own folders for the reference shot.

## Addendum 2026-12-01 04:53 IST: built, live check

Done as planned, with these findings and changes:

- **What the backend really sent** (Cmd+P inside `builder.insert(0, greeting)` with the caret on `greeting`): first a placeholder context with no items, range 0..0 and matched 0; then the real one: 12 `SignatureItem`s, `currentArgumentIdx = 1` on each, `range = 158..171`, `matchedSignature = null`. For example `SignatureItem(text = "int offset, @Nullable Object obj", startParamOffsets = [0, 11], endParamOffsets = [11, 32])`. So the placeholder shows nothing, and the bold part skips the space that the offsets take in after the comma (12..32). The trailing comma stays bold, as IntelliJ shows it for Java.
- **The autopopup comes free:** typing `greeting.indexOf(` opened it without Cmd+P (6 signatures, range 193..195). It opens next to the completion popup, above the line, with the lookup under it.
- **Placement:** `PopupPlacement(above = true)` puts it above the call's line, at the column of `range.from`, and under the line when there is no room above. That happened for line 5 of the demo file: a 240 dp popup with about 145 dp above it.
- **Closing:** Escape closes it, and so does a caret outside `from..to` for 300 ms. Each close fires `hintContextuallyDisposed` (the best guess above).
- **Look**, as ui advised: the `tooltipBox` modifier (taken out of `TooltipPanel`), the `ParameterInfo.*` theme keys through new `Islands.parameterInfo*` getters, and the editor font.
- **Phone** (Pixel 3a emulator, 393 dp): typing `builder.insert(` opened it at full width, with the long `int dstOffset, @Nullable CharSequence s, int start, int end` wrapped onto two lines and the popup under the line.
- `matchedSignature` was null in every context seen, so the `currentOverloadBackground` row has not been seen live.
- Not checked: a JetBrains Client reference shot. The look comes from `ParameterInfoComponent`'s source (paddings 2/10, separator line, colours).

Tests: `ParameterInfoTest` covers each item kind, the bold range, an index past the parameters, the no-parameters text and the context-to-state mapping.

## Addendum (2026-12-28, 14:20 IST): hints at the caret stay in the window (issue 1017)

`HintManagerImpl.getHintPosition` and `ParameterInfoController.chooseBestHintPosition` compare a hint with the
window (the layered pane's height, and 0 at the top), not with the screen. Parameter Info, the hints at the
caret and the balloons at the caret now do the same through `PopupPlacement.window`, as the coverage hint does
since issue 990. A hint that wants to be above the line goes under it when the window has no room above, and
the other way round. If it fits on neither side it stays in the window, on the side with more room.

Read from the source, not measured: in the scratch JetBrains Client "Select Next Occurrence" showed no hint in
the window without the focus, and at 1000 high a hint of one line fits under the last line anyway.

Test: `PopupPlacementTest.aHintAboveTheLineStaysInsideItsWindow`.

## Addendum (2026-12-28, 14:40 IST): beside the completion list (issue 953)

Parameter Info called with the completion list open closed the list, because `ClientSession.runEditorAction` closes it before every action. In IntelliJ `BaseCodeInsightAction.update` turns most actions off while a list is open, but not this one (`ShowParameterInfoAction.isValidForLookup`), and its handler leaves the list open. `runEditorAction` does the same now for `ParameterInfo` only.

The hint's place while the list is open is `BesideList`, after `ParameterInfoController.chooseBestHintPosition`:

| The list is | The hint goes | If that has no room |
|---|---|---|
| under the caret's line | over the call's line, with 70 to spare in the window | 10 under the list; if that is off the screen, over the line |
| over the caret's line | under the call's line, with 50 to spare in the window | 10 over the list |

Before, with no room over the line it went under it, on top of the list's first rows.

On a small screen the list fills everything under the line, so the hint always goes over the line there, moved down to the window's top edge if it is too high.

Read from IntelliJ's source, not measured in JetBrains Client.

Checked live on the Mac at 1400 × 900, Ctrl+Space and then ⌘P in `System.out.println()`:

| Line | List (y in dp) | Hint |
|---|---|---|
| in the middle | 679 to 972 | 447 to 657, right over the line |
| near the top | 261 to 554 | 564 to 774, 10 under the list |

The list over the caret's line and a small screen have not been looked at live. The hint closes when several letters are typed quickly, with and without the list: issue 1026.

## Addendum (2026-12-28, 15:05 IST): only the backend closes the hint when the caret leaves the call (issue 1026)

Ideate closed the hint itself when the caret was outside the range the backend had sent last, for 300 ms. The backend sends a new range 200 ms after the last letter (`ParameterInfoControllerBase.DELAY`) plus its own work and the way there and back, so letters typed quickly lost that race. For example: range 180..186, three letters typed, caret at 189, the hint is gone before 180..189 arrives.

`FrontendParameterInfoMediator` has no such check. `BackendParameterInfoController.updateComponent` runs after each letter and each caret move and ends its context when the caret has left the call; the hint goes away with it. Ideate does the same now: its own check, the delay and `ParameterInfoState.to` are gone. Escape still closes it in Ideate.

Checked live on the Mac: ten letters typed quickly into `System.out.println()` leave the hint open, also five letters over a connection with 300 ms added each way, and Home closes it both times. In `Math.max(1, 2)` the four overloads show with the second parameter in bold. No row is highlighted, because the backend sends no matching signature (`matchedSignature` = null, issue 362).

## Addendum (2026-12-29, 01:00 IST): no hint in a file opened for the first time in a session (issue 1073)

The hint is kept with its file's path, and a tab shows only the hint of its own file. That path was taken once, when the editor's `TextControlModel` arrived. For a file opened for the first time in a session, the control comes before the file's name, so the path was the temporary name:

| File | Path of the hint | Path of the tab | Seen |
|---|---|---|---|
| had a tab at connect | `/home/demo/Main.java` | `/home/demo/Main.java` | yes |
| opened first in this session | `document-7` | `/home/demo/Main.java` | no |

`ParameterInfo.attach` takes a function now and asks for the path with each hint. The log also says who closed a hint: "closed by the backend" or "closed here".
