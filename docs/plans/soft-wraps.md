# Soft wraps in the editor (issue 602)

IntelliJ can break a long line into several rows on the screen without changing the text. Ideate shows one row per document line (or per fold) and scrolls sideways. On a phone held upright about 45 characters fit, so most code lines need sideways scrolling. This plan says how the client wraps, what crosses the connection, which places in Ideate assume "one line is one row", and in which steps it can land.

Sources: `platform-impl/…/openapi/editor/impl` of 263.7307.200, and the client's own jars.

## Who decides

The client does, alone. The backend never hears where a line is wrapped:

| What | Where it is | Needed from the backend? |
|---|---|---|
| wrap positions | `SoftWrapEngine` in the client's own `EditorImpl`, from the view's width and font | no: no rd model names a soft wrap |
| caret, selection, edits | `DocOffsetAndVirtualModel(offset, virtualDelta, logicalLeansForward)` | document offsets, as today |
| visible part | `VisibleRange(startOffset, endOffset, collapsedRegions)` | document offsets, as today |
| on or off for an editor | property `myUseSoftWraps` of `EditorSettingsState`; `FrontendEditorSettingsUtilsKt.startSyncEditorSettingsFromModel` copies `TextControlModel.editorSettings.properties` (name → text) into it | yes |
| indent of the rows after a wrap | `myUseCustomSoftWrapIndent` (default true), `myCustomSoftWrapIndent` (default 0) | yes, the same map |

So folding and visual positions stay our own matter. Two carets at one offset (the end of a row and the start of the next) differ only on our side, see "The two sides of a wrap".

To measure first (step 1), not known from the sources: whether the backend puts these three names in the map for an ordinary file, and when "Soft-Wrap" is switched, whether the action runs in the backend and the new value comes back through the map. If they are not in the map, the values come from the saved editor settings Ideate reads already (`JetBrainsWorkspace.editorShown`): `USE_SOFT_WRAPS`, `SOFT_WRAP_FILE_MASKS`, `USE_CUSTOM_SOFT_WRAP_INDENT`, `CUSTOM_SOFT_WRAP_INDENT`.

## When a file is wrapped

`EditorSettingsState.myUseSoftWraps`: the setting "Soft-wrap these files" is on by default, with the masks `*.md; *.txt; *.rst; *.adoc`. The action "Soft-Wrap" (`EditorToggleUseSoftWraps`, in View | Active Editor and in the gutter's menu) switches one editor only. A file with a line of more than 100,000 characters is wrapped in any case (`forceSoftWraps`, advanced setting `editor.soft.wrap.force.limit`).

On a phone a Kotlin or Java file is therefore not wrapped until the user switches it on. Wrapping all files on a narrow screen by default would differ from JetBrains Client: intellij-head is asking the user. The decision is one function, `SoftWraps.isWrapped(…)`, so another default on a narrow screen is one line later.

## Where a line is wrapped

`SoftWrapEngine.generate`, with `visibleWidth` = the text area without the scroll bar, and `maxWidthAtWrap` = `visibleWidth` − the width of the sign before the break:

1. Go through the line's elements (characters, collapsed folds, inline hints) and add up their widths.
2. When the sum passes `visibleWidth`, the break lies between `min` (the end of the row's first element) and `max` (the start of the element that passed `maxWidthAtWrap`).
3. `findWrapPosition`: at `max` when the character there is a space, a tab or an East Asian one; else up to 10 characters back, right after such a character.
4. Else `GenericLineWrapPositionStrategy.calculateWrapPosition` with the default rules: after `,` `;` `)`, before `(` `.`, on both sides of a space or tab, with weight 10; before another sign that follows a letter or digit with weight 4. A heavier place further left wins only when weight × distance is larger.
5. Else at `max`, in the middle of a word.
6. The next row starts with an indent: the first row's leading blank + `myCustomSoftWrapIndent` spaces + the width of the sign after the break. All later rows of the line have the same indent. With "use custom indent" off: only the sign's width.

Example, 20 columns, both signs one column wide, custom indent 0:

```
    call(first, second);          the document's line
    call(first, ⤶               row 1
    ⤷second);                   row 2: 4 blanks and the sign's column
```

A fold is never broken: a break goes before or after it. A surrogate pair is not split. Python, Markdown and Groovy have rules of their own; Ideate uses the default ones for all (`shortcut:` comment).

The signs are drawn only on the caret's line (`isAllSoftWrapsShown` off, the default), in `SOFT_WRAP_SIGN_COLOR`; their room is kept on every wrapped line.

### Measured in JetBrains Client 263.7307 (2026-12-23)

A Markdown file, JetBrains Mono 13, characters 7.8 px wide, rows 22 px high, the text area 362 px wide with the scroll bar's 14 px.

| What | Value |
|---|---|
| width used for the text | 348 px |
| each sign's width | 7 px, whole px |
| signs | `⤦` (U+2926) at the end of a row, `⤥` (U+2925) before the next; IntelliJ tries `↲↳`, `⤶⤷`, `↩↪` when the fonts lack them |
| signs shown | on all rows of the caret's document line, none on other lines |
| caret row's background | only the caret's own row, not the whole line |
| line number | at the line's first row only |
| 300 times `x` | rows of 43, 42, 42, 42, 42, 42, 42 and 5 characters |

`SoftWrapsTest.theRowsAreThoseOfJetBrainsClient` holds the rows of the measured text; the engine gives the same ones.

### Which setting arrives

With the toggle action run from the gutter's menu:

| Moment | Properties of the tab's `editorSettings` |
|---|---|
| a `.java` or a `.md` file is opened | `myUseTabCharacter`, `myWrapWhenTypingReachesRightMargin`, `softMargins`, `rightMargin` |
| "Soft-Wrap" switched off, then on | `myUseSoftWraps` = `false`, then `true`, at once |

So the default isn't sent: Ideate works it out from `options/editor.xml` and the masks (`SoftWrapSettings.isWrapped`), and a toggle wins over it (`EditorFile.softWrap`). The menu's check mark comes from the backend and agrees.

## The two sides of a wrap

This is how IntelliJ's own code moves the caret (`EditorActionUtil`), and the plan for Ideate. JetBrains Client behaves differently: with the actions run through the inspector, Down goes from the first row of a wrapped line to the next document line (row 2 to row 14), End goes to the end of the document line, and Home to its start. The bytecode fits this: the client can run an editor action itself first and then on the backend (`FrontendAsyncEditorActionHandler`), and the backend doesn't know the rows. Not checked with real keys. Ideate sends the finished caret position, so its moves can go by rows.


At a wrap's offset the caret can stand at the end of row 1 or at the start of row 2.

| Key or action | Result |
|---|---|
| a click past the end of row 1, End | end of row 1 |
| End again | end of the document's line |
| typing, Right, a click at row 2's start | start of row 2 |
| Home in row 2 | start of row 2's text; again: before its indent; again: first non-blank of the document's line |
| Up, Down, Page keys | by rows, keeping the preferred column |

The caret needs one more bit, `beforeWrap`, kept next to the preferred column, on our side only; any move that doesn't set it clears it. With several cursors (#585) it belongs to each cursor. As agreed there, the mapping stays in `VisualLines` and the cursors call it.

## How Ideate gets it

`VisualLines` (`session/Folding.kt`) already separates rows from document lines, and the list, the mapper (`EditorCoordinateMapper`), the scroll bar marks, Up/Down and Page keys count rows. Wrapping makes more rows out of a line:

- `VisualLines.Row` gets `wrapIndent: Float` (0 for a line's first row) and `startsWithWrap` / `endsWithWrap`. Its `pieces` are the part of the line it shows.
- `VisualLines` gets the sorted wrap offsets. `visualRowOf(offset, beforeWrap = false)` looks in them; `rowOfLine` gives the line's first row, and a new `lastRowOfLine` its last.
- `session/SoftWraps.kt` (new, no Compose): `SoftWraps.of(text, line, maxWidth, …): IntArray`, the engine above. Widths come in as a function, so it is tested with plain numbers. The editor's font has one width for most characters; the column widths the hints use (`RowHints`) are reused, so there is one place that knows how wide a line is.
- All lines are wrapped at once, after each edit and at each new width, as `VisualLines` is built anew today. The scroll bar, the marks and "keep the top line" then have exact row numbers, and there is no cache.

Measured with `VisualLines` and `SoftWraps` on the Mac under load (45 columns; the middle of 60 runs, the slowest of the last 30, and the first run, before the JVM has compiled the code):

| Text | Rows | Middle | Slowest | First |
|---|---|---|---|---|
| 20,000 lines of code, 1.8 million characters, not wrapped | 20,000 | 1.2 ms | 1.5 ms | 13.5 ms |
| the same, wrapped | 60,044 | 9.4 ms | 10.9 ms | 65 ms |
| the same, a hint in every line | 63,621 | 29 ms | 48 ms | 65 ms |
| 5,000 lines of prose, 1.6 million characters, wrapped | 40,567 | 9.4 ms | 13.5 ms | 14.8 ms |

One key press and one step of a dragged window edge each cost one such run. These texts are far larger than usual ones, so this is enough on a computer. A phone is slower: measured in step 5. If it is too slow there, the results are kept per line and only changed lines are wrapped again.

The width must not depend on what wrapping changes. `visibleWidth` always leaves out the scroll bar, shown or not, and the gutter's width comes from the number of document lines, not rows. Otherwise a scroll bar that appears because of the wraps would wrap the text again and flicker.

## Places that assume one line is one row

Found by reading `EditorView.kt` at 8e704394:

| Place | Now | With wraps |
|---|---|---|
| `lineOfRow(row) == line` for block inlays (:1134) | each row starts a line | only the line's first row gets the block above it |
| line number, breakpoint, gutter icons, annotations, fold arrow | drawn for each row by `firstLine` | first row only; IntelliJ keeps the number at the top when the first row is scrolled out |
| `highlightsByLine[firstLine]` (:2638), `EditorLine` | highlight columns from the line's start | columns from the row's start, cut to the row |
| selection's last part to the right edge (:4041) | when it goes past the row's end | also at a wrap |
| values at line ends (#534), hints after the line, `isExecutionLine` | by `lastLine` | the line's last row; the execution line's colour on all its rows |
| `caretRow` background, sticky lines, change bars (`rowRange`), error stripe | one row per line | all rows of the line: `rowRange` ends at `lastRowOfLine` |
| indent guides, right margin | from the line's own blank | also on the wrapped rows |
| `homeColumn`, `endOffset` (`HomeKey.kt`) | "no soft wrap here" | the table above |
| `offsetAt`, `caretX`, `columnAt` | x from column 0 | x − `wrapIndent`, never past the row's end |
| `longestWithValues`, sideways scrolling | the longest line | nothing to scroll while wrapping is on |
| `find` bar jumps, `scrollToItem(visualRowOf(…))`, `caretFromTop` | rows | unchanged |

Dragging, double and triple click work on offsets and stay as they are; a triple click takes the whole document line.

## Keeping the place

When the width changes (phone turned, tool window opened) or wrapping is switched, the text at the top of the view must stay there. IntelliJ keeps the offset at the top left corner and scrolls by the difference in wraps before it. Ideate: remember the offset of the first visible row before the change, `scrollToItem` to its new row after it. If the caret was visible, it must still be: on a phone the keyboard changes the height at the same time.

## Steps

Each is one push, with the switch's default as in JetBrains Client. Until step 3 nothing changes on the screen.

1. **The setting arrives.** Read the three properties per editor, log their names only; measure the open points with a `.md` and a `.java` file and the "Soft-Wrap" action. Numbers go into this plan.
2. **`SoftWraps` and `VisualLines`** with tests, and the time for 20,000 lines. No caller passes wraps yet. Done, see the table above.
3. **Drawing and reading.** Rows wrapped in the main editor: text, highlights, hints, selection, gutter, marks, sticky lines, click, drag, the top line kept. The caret always takes the row after a wrap. The order with #585 (several cursors) is agreed before this step starts, since both change `EditorView.kt`, and later `HomeKey.kt`. Checked once each in a wrapped line, in a phone-sized window: Find, a breakpoint by a finger's tap (D41), the values at line ends, the hints of #601.
4. **The caret's two sides**: `beforeWrap`, Home, End, the signs on the caret's line.
5. **The rest**: files with a very long line, consoles and previews (each has its own setting), then a round on a phone.

Not planned: language rules for Python, Markdown and Groovy; custom wraps (`CustomWrapModel`); "show all signs" (`isAllSoftWrapsShown`); settings pages (the backend's own page is shown already).

## Before building

The layout is measured in JetBrains Client first and goes into a table here: a `.md` file with the view 400 and 800 wide: the break offsets of 5 lines, the x of a wrapped row's first letter, the width and colour of both signs, the number's row, and Home/End from three places.

## Tests

- `SoftWraps`: each rule of "Where a line is wrapped" with the numbers IntelliJ gives (the measured lines), a fold at the edge, a hint at the edge, a word longer than the row, a surrogate pair, a width smaller than one character (must end).
- `VisualLines`: offset → row and column → offset for every offset of a text with folds and wraps, both sides of a wrap; without wraps the results equal today's.
- the editor: a click in row 2 finds its character; the gutter has one number per line; a new width keeps the top line; a text that just fits without the scroll bar gives the same rows on every pass.

## Addendum 2026-12-23 18:52 IST: a key press wraps only the changed lines

This replaces "All lines are wrapped at once, after each edit" and "there is no cache" above. A width change still wraps all lines. After an edit, `SoftWraps(…, previous = <the wraps before it>)` keeps the breaks of every line whose text, folds and hints are the same, and moves their offsets. `SoftWraps.rows(…)` builds the `VisualLines`; the view keeps the last `SoftWraps` and hands it to the next one.

Measured on the Mac, 45 columns, one character typed in the middle of the text, the middle of 60 runs:

| Text | Key press | All lines |
|---|---|---|
| 20,000 lines of code, 1.8 million characters | 4.2 ms | 12.7 ms |
| the same, a hint in every line | 8.1 ms | 15.8 ms |
| 5,000 lines of prose, 1.6 million characters | 2.0 ms | 8.7 ms |
| the same, a hint in every line | 2.7 ms | 10.5 ms |

About 2.9 of the 4.2 ms go into comparing the old and the new text to find the edit (`SoftWraps.Unchanged`). The edit's place is known where the text changes, so step 3 can pass it in and leave most of that out.

Not measured yet: a phone. It must be done before step 3 is pushed, on the Redmi or an emulator, and needs no change to the app:

1. Put the measuring loop (the two texts above, with and without hints, `SoftWraps(…).rows(…)` timed with `System.nanoTime()`) into an object with a `@JvmStatic fun main` in `compose/src/jvmTest`, and compile it with `:compose:compileTestKotlinJvm`.
2. Put its classes and those of `SoftWraps`, `VisualLines`, `FoldRegion` and `Folding` into a jar, and run `d8 --release --min-api 29` on it together with the jars of `kotlin-stdlib` and `kotlinx-serialization-core-jvm`.
3. `adb push` the result to `/data/local/tmp`, run `CLASSPATH=/data/local/tmp/softwraps.jar app_process / <the object's full name>` in the adb shell, and delete the file.

`app_process` runs the code without the compilation an installed app gets, so the first runs are slower than in the app; the middle of the 60 runs is the number to compare.
