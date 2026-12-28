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

## Addendum 2026-12-23 19:22 IST: the phone's times, the default on a phone, and step 3 as built

**Decision (user, 2026-12-23):** long lines are not wrapped by default on a phone. JetBrains Client's default holds everywhere (`*.md; *.txt; *.rst; *.adoc`), and "Soft-Wrap" switches it on for one editor. So nothing here deviates from the client. "Soft-Wrap" must be reachable by touch, in the gutter's menu and in View | Active Editor (step 5).

**Times on the Redmi** (23076RN4BI, Android 15, screen off, `app_process`, 45 columns, the middle of 60 runs):

| Text | Compare the texts, before | now | Key press, before | now | All lines |
|---|---|---|---|---|---|
| 20,000 lines of code | not measured alone | 2.6 ms | 21.0 ms | 20.2 ms | 56.5 ms |
| the same, a hint in every line | not measured alone | 3.8 ms | 30.6 ms | 30.0 ms | 61.2 ms |
| 5,000 lines of prose | not measured alone | 2.2 ms | 10.2 ms | 9.4 ms | 36.8 ms |
| the same, a hint in every line | not measured alone | 2.4 ms | 11.9 ms | 10.3 ms | 36.9 ms |

The edit's place is not passed in, as the addendum before this one proposed: undo, the backend's patches and a reset change the text too, and one missed place would give wrong rows. The texts are compared in blocks of 4,096 characters instead (`Unchanged.sameCharacters`): 0.3 ms instead of 2.9 ms on the Mac. On the phone the key press hardly got shorter, because most of its time goes into building the rows. Single runs take up to about 280 ms there; the same happens to a run without any wrapping, so the wrapping is not the cause.

**An editor that isn't wrapped** makes no `SoftWraps` and compares no texts: a key press builds the same `VisualLines` as before (0.3 ms on the Mac, 2.9 ms on the Redmi for 20,000 lines).

**As built, where it differs from "Places that assume one line is one row":**

- An icon in the gutter and a fold's arrow stand on the row of their own offset (`EditorGutterComponentImpl`: `offsetToVisualLine(getStartOffset())`), which is not always the line's first row.
- The gutter's width comes from the rows without soft wraps, so a wrap can't change the width it was made for.
- A guide of the indentation is left out beside a wrapped row that starts further left, unless it is the caret's (`IndentGuideRenderer`).
- The signs are drawn at the bottom of the row, and in the text's colour when the scheme has no `SOFT_WRAP_SIGN_COLOR` (the dark ones), as the client shows them.
- When the rows change without the text (a new width, "Soft-Wrap"), the caret's row stays where it is on the screen if it was visible, else the top row does.
- Until step 4 a caret never stands before a wrap: a click past the end of a row, End, Up and Down take the last character's start instead (`VisualLines.lastOffset`).
- Every character counts as one column wide, as everywhere in Ideate's editor. Chinese, Japanese and Korean characters and emoji are wider, so a row full of them reaches past the right edge.

## Addendum 2026-12-23 19:32 IST: step 4 as built, the caret's two sides

- Which carets stand before a wrap is kept in `KeptColumns.beforeWrap` (per caret, on the view's side), and is valid only while the caret is at that offset. `VisualLines.lastOffset` is gone.
- **Right and Left stop on both sides**, unlike the table in "The two sides of a wrap" says: `CaretImpl.moveCaretRelatively` goes from the last character to the end of the row, and with the next Right, at the same offset, to the start of the next row.
- **End** passes over a row's trailing spaces as at a line's end: first before the space, then the row's end, then the line's end.
- **Home** in a wrapped row: the row's start, then the first non-blank of the document's line. The stop left of the row's indent is left out (D52).
- Up, Down and the Page keys count a wrapped row's indent, so the caret goes straight down.
- Checked live with the backend answering: the caret stays where the key put it, also at the same offset on the other side.
- **Wide characters** (issue 624) were tried: rows of Chinese and Japanese are cut at the right edge, rows with emoji fit. Step 5 fixes it.

## Addendum 2026-12-23 19:47 IST: step 5 as built, the desktop part

- **Consoles and previews have their own setting.** `USE_SOFT_WRAPS` in editor.xml lists the places, by default only `MAIN_EDITOR`; `CONSOLE` and `PREVIEW` are read now too. A console also follows the "Soft-Wrap" button of its toolbar, and the backend keeps that for the next run. The sides of a diff and embedded editors are never wrapped.
- **Wide characters** (issue 624): Chinese, Japanese and Korean characters and emoji count with their own width, measured once per font (`SoftWraps.isWide`). A click inside such a row still lands too far right, with and without wraps (issue 625).
- **Very long lines:** a line over 100,000 characters is always wrapped. Each row gets only its own highlights (`splitByRow`); before, every row went through all of the line's highlights, about 20,000 in a line of 200,000 characters.
- **The first frame** of a wrapped editor shows no text, because the width isn't known yet. Before, the unwrapped lines showed for that frame.

Checked live on the desktop: a console with the button on, and in the next run; the preview of Find in Files, not wrapped by default; a JSON file with one line of 207,792 characters, opened, scrolled and typed in; Chinese, Japanese and Korean text and emoji. When only the width changes, the top line stays. When the window changes between the phone and the desktop layout, the editor jumps to its caret (issue 627, older than the wraps).

Not checked: a preview with its setting switched on (only in a test), and everything on a phone: "Soft-Wrap" by touch, the signs in Android's fonts, typing with the keyboard open, a breakpoint by a tap in a second row, and the time of a key press in the app.

## Addendum 2026-12-24 11:16 IST: checked on a phone, and the longest line

Checked on the Redmi (23076RN4BI, Android 15, the narrow layout), with 6fe5416d:

- Wrapped rows fit the width, also with emoji, Chinese, Japanese and Korean text, and both signs show in Android's font.
- Typing with the on-screen keyboard open works in a wrapped row.
- A tap in a wrapped row of Chinese text or emoji puts the caret where the tap was (issue 625).
- "Soft-Wrap" by touch: a long press on the gutter, and View | Active Editor. There it is greyed out while the Project tree has the focus, because the action needs an editor.
- A tap on the gutter beside any row of a wrapped line switches that line's one breakpoint.

**The longest line.** Since issue 625 the room to scroll sideways counts wide characters, which read the whole file at every key press in an editor that isn't wrapped: about 10 ms for 20,000 lines on the Redmi, beside 3 ms for the rows. `longestInColumns` now reads only the lines that could be the longest: a line whose length times a wide character's width is not over the longest length can't be. In a file whose lines are all about as long, that is still every line.

Not measured: a key press inside the running app. The times come from `app_process`, as described above.

## Addendum 2026-12-24 12:19 IST: a table of line starts and widths (issue 640)

`longestInColumns` is gone. `DocumentLines` keeps each line's start and its number of wide characters, as IntelliJ's `EditorSizeManager` keeps a width per visual line (`myLineWidths`). An edit reads only the lines it touches; the longest line is the largest of the kept widths, so shortening the longest line finds the next one too.

Where the edit is comes from `EditSession.change`, through `EditorFile.change`: `TextChange("ab", start = 1, removedLength = 0, insertedLength = 1)` for an `x` typed into "ab" after the a. The view uses it only when it starts from the very string the table was made from. Otherwise (undo taken back, a whole new text, a frame that skipped a text) the two texts are compared. `SoftWraps` takes the edit's place the same way.

One key press on the Redmi (screen off, `app_process`, 32 °C; median of 4 runs, each the middle of 60 presses; 3 runs for the older build), in ms:

| | 20,000 lines of code | 5,000 lines of prose |
|---|---|---|
| finding the lines, whole text (before) | 10.7 | 8.9 |
| finding the longest line in 6fe5416d (before) | 11.0 | 8.1 |
| both, with the edit's place | 0.1 | under 0.1 |
| both, by comparing the texts | 3.1 | 2.2 |

"Finding the lines, whole text" is this version's reading of a whole text; the one before also put every line start into a list first, which wasn't timed.

**Did the wrapping get slower with wide characters (issue 625)?** Making the rows after a key press, in ms, median and range:

| | 58aae827 (before) | 6fe5416d | this version |
|---|---|---|---|
| code | 18.2 (17.7 to 18.3) | 23.2 (22.1 to 27.6) | 21.0 (17.1 to 23.0) |
| code with hints | 25.2 (25.1 to 25.2) | 30.4 (29.7 to 36.1) | 24.6 (23.4 to 25.3) |
| prose | 6.6 | 6.4 | 7.0 |
| prose with hints | 7.9 | 7.9 | 8.2 |

This version is within about 3 ms of 58aae827 for code without hints and equal with them; not followed further. Five runs were planned; the phone's screen came on during the fourth.

## Addendum 2026-12-24 16:43 IST: the view also stays when folds change the rows (issue 679)

The place in the list is a row number. When folds above the view close, the same text gets a smaller row number, so the
view then shows text further down. Example: a file opens at row 137, 49 import lines fold, and the list stays at
row 137. The text that was there is now at row 88. The caret's line was above the view, and that place was also
saved for the next start.

IntelliJ keeps the view in both cases. `FoldingModelImpl` saves and restores the place with
`EditorScrollingPositionKeeper` around every fold change, as the soft wrap code does. In Ideate the `SideEffect` in
`EditorView` that uses `ShownRows` did this for soft wraps only; it now runs for every change of the rows while the
text is the same. The rule is the one above: the caret's row stays in place if it is in the view, else the top row.

Tests: `FoldsKeepThePlaceTest`.

## Addendum 2026-12-24 17:34 IST: the view also stays while the user types (issue 712)

Seen live: right after a start, while typing, the caret's line jumped to the top of the view.

`TypingWhileAFileLoadsTest` plays a typed letter, the folding of 49 import lines and three code vision entries in every
order and every grouping into frames, with and without focus: 48 cases.

| Version | Cases in which the caret's line moved |
|---|---|
| before issue 679 | 48 |
| with issue 679 | 38, e.g. a letter and the fold in one frame, with focus: from 286 px to 0 |
| now | 0 |

Causes:

- The view was not kept when the text changed in the same frame as the folds, and code vision was not kept when the rows
  changed in the same frame. IntelliJ can't have this case: it puts the keeper around each change by itself.
- The code that follows the caret read the list's layout, which still had the old rows. It took the caret's line for one
  out of the view and scrolled it to an edge.

Now:

- One `SideEffect` in `EditorView` keeps the place for wraps, folds and code vision. It compares pixels through
  `EditorCoordinateMapper`. When the text changed too, the place is carried over to the new text
  (`ShownRows.offsetIn`). Typing alone still doesn't scroll through it.
- If the caret's line is in the view, it stays. Else the first line stays; when only code vision changed, the middle one,
  as in `CodeVisionVisualVerticalPositionKeeper`.
- Following the caret waits for that, and does nothing when the caret's line is in the view by the new rows.

Tests: `TypingWhileAFileLoadsTest` (the 48 cases, and 48 with the caret out of view), `FoldsKeepThePlaceTest`,
`SoftWrappedEditorTest`.

## Addendum (2026-12-24, 18:30 IST): a text change away from the caret keeps the view (issue 712)

The live look at issue 712 showed one more case. The file changed on disk, the backend reloaded it, and the caret's line
moved by one row, because a fold above it opened. With three lines added above it would move by three.

IntelliJ keeps the view for this: `EditorImpl.beforeChangedUpdate` saves the place when the change isn't at the caret,
and a bulk update always does. Now `EditorView` does the same. `ShownRows.isChangedAtCaret` compares the two texts.
Typing at the caret still doesn't scroll through it.

| Seen live, caret's line in the middle of the view | Result |
|---|---|
| typing right after a cold start, while the usages arrive; folds and parameter hints were there | the line stays |
| three lines added above on disk | the line stays, its number goes from 69 to 72 |

Test: `TypingWhileAFileLoadsTest.aChangeAwayFromTheCaretKeepsTheView` (lines added above, removed above, a fold that gets
shorter, lines added below, and the caret out of view). Without the change the caret's line goes from 286 px to 330.

## Addendum (2026-12-24, 18:47 IST): redo of an Enter scrolled by one row (issue 712)

On a redo the backend's caret arrives a frame before its text, so the caret was no longer in the changed part of the old text,
and the view treated the change as one away from the caret. A caret that stays where it is and lies in the new part of the new text
now counts as "at the caret" too (`ShownRows.isChangedAtCaret`). Test: `aRedoneEnterDoesNotScroll`.

## Addendum 2026-12-28 08:24 IST: a selection that starts or ends at a wrap (issue 981)

Looked at in JetBrains Client 263.7307.200 with a wrapped text file, and in `EditorPainter`
(`paintSelectionOnFirstSoftWrapLineIfNecessary`, `paintSelectionOnSecondSoftWrapLineIfNecessary`): the place of a wrap counts to
the row after it.

| Selection | Row before the wrap | Row after it |
|---|---|---|
| starts at the wrap ("forest", first word of a row) | not coloured | the word |
| ends at the wrap ("cloud ", last word of a row) | to the row's end | its indent |

Ideate coloured the end of the row before in the first case, and in the second only the letters. It now does the same as the table.

Left as it is: IntelliJ ends the colour a little behind the row's text, Ideate at the editor's right edge, as for every line that a
selection goes past. And the caret's two sides of a wrap aren't told apart for a selection: one started with the caret shown at the end
of the row before is coloured from the next row on.
