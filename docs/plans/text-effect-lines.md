# The ⌘-hover underline and the other text effect lines (pending row 156)

Written 2026-12-03, 23:49 IST, by fable. Code reading and one measurement only; nothing was run in Ideate or in
JetBrains Client. The user's words (2026-12-02): "Make the Cmd+Hover highlight LAF match IntelliJ exactly. I think it
is also used for hyperlinks. Basically, the underline looks thin".

## Short answer

Ideate already draws the underline with IntelliJ's own arithmetic, and that arithmetic gives a line one screen pixel
thick for JetBrains Mono 12 on a Retina screen. So the rule is not what is wrong. Two things can still make Ideate's
line look thinner, and neither is confirmed:

1. **The baseline is not on a whole pixel (most likely).** IntelliJ's baseline is a whole number of its units, so its
   one-pixel line fills exactly one row of screen pixels. Ideate's baseline is `sample.firstBaseline + extra` in
   `EditorView`'s metrics, where `firstBaseline` is whatever the text layout reports, e.g. 24.48 px (a pattern, not
   measured). A one-pixel line drawn from there covers parts of two rows, each at part strength, which reads as a
   thinner and paler line.
2. **The font size in the user's IntelliJ is not 12.** Ideate has `Islands.EDITOR_FONT_SIZE = 12f` fixed. With 13
   the same arithmetic gives two screen pixels (table below).

## What IntelliJ does (read in the sources, 263.7307.200)

| Step | Where | What |
|---|---|---|
| The colours and kind | `platform-resources/src/themes/islands/IslandSchemeDark.xml` | `CTRL_CLICKABLE` and `HYPERLINK_ATTRIBUTES`: `FOREGROUND` 548af7, `EFFECT_COLOR` 548af7, `EFFECT_TYPE` 1 (`LINE_UNDERSCORE`). `FOLLOWED_HYPERLINK_ATTRIBUTES`: b189f5 for both, type 1. So ⌘-hover and hyperlinks do have the same look, as the user thought |
| The call | `EditorPainter.paintTextEffect` (line 965) | `EffectPainter.LINE_UNDERSCORE.paint(graphics, xStart, y, xEnd - xStart, myDescent, font)`: `y` is the baseline, `myDescent` is `EditorView.getDescent()`, both whole numbers; `xStart` and `xEnd` are cut to whole numbers too |
| The size | `EffectPainter2D.paintUnderline` and `maybeScaleFontMetricsThickness` (platform-api, `com.intellij.ui.paint`) | thickness = the larger of the font's underline thickness and the font scale (font size / 13 on macOS, `JBUIScale.DEF_SYSTEM_FONT_SIZE`), moved down onto a whole screen pixel, at least one screen pixel; offset under the baseline = the font's underline offset, moved down onto a whole screen pixel |

Java's numbers for the bundled `JetBrainsMono-Regular.ttf`, measured with the client's own Java runtime
(`Font.getLineMetrics`): size 12: underline thickness 0.6, offset 1.86; size 13: 0.65 and 2.015. They are the same
at scale 1 and 2, and equal Ideate's constants (`UNDERLINE_THICKNESS_EM = 0.05`, `UNDERLINE_OFFSET_EM = 0.155`).

What that gives, by the arithmetic (not seen on a screen):

| Font size | Screen | Thickness | Top of the line under the baseline |
|---|---|---|---|
| 12 | Retina (2 screen pixels per unit) | max(0.6, 12/13 = 0.92) → 0.5 unit = 1 screen pixel | 1.86 → 1.5 units = 3 screen pixels |
| 13 | Retina | max(0.65, 1.0) → 1 unit = 2 screen pixels | 2.015 → 2 units = 4 screen pixels |
| 12 | ordinary (1 per unit) | font scale rounded to 1 → 1 pixel | 1 pixel |

## What Ideate does

| Piece | Where | State |
|---|---|---|
| The arithmetic | `ui/EditorEffects.kt`: `underlineOf`, `scaledThickness`, `alignToPixel`, `drawTextEffect` | A line-for-line port of `paintUnderline`; same constants as Java reports. Right |
| The ⌘-hover style | `EditorView.kt`, `linkStyle`: the scheme's `CTRL_CLICKABLE`, with a plain underline in the text colour when the scheme has no effect | Right for Islands Dark |
| The baseline | `EditorView.kt`, the metrics block: `baseline = sample.firstBaseline + extra`; `extra` is a whole number of units, `firstBaseline` is not made whole | **Suspect.** IntelliJ's ascent is an `int` |
| The left and right ends | `drawTextEffect(…, x(from), x(to), …)` | Not cut to whole numbers as `paintTextEffect` does; a small difference at the ends |
| The descent given to the arithmetic | `(lineHeight - baseline) / density` | A fraction where IntelliJ gives an `int`; it only matters when the line does not fit under the baseline |
| The font size | `Islands.EDITOR_FONT_SIZE = 12f` | Fixed; not read from the backend or the user's settings |
| Other underlines | `ui/component/Link.kt`, `HtmlText.kt`, `terminal/TerminalView.kt` use Compose's `TextDecoration.Underline`, not this code | Not compared with IntelliJ |

## Plan

1. **Measure before changing anything.** In a scratch run (own backend, scratch config and data folders), log once
   `metrics.baseline`, `metrics.lineHeight` and the density. Hold ⌘ over a reference and take a screenshot; zoom to
   single screen pixels and count the rows the underline covers and their colour. Do the same in JetBrains Client
   (own config, system, log and plugins folders) with the same file, font size 12 and the same screen. Write both
   into this file as an addendum. If the rows and colours are the same, stop and say so: then the difference is the
   font size or something not listed here.
2. **If the baseline is a fraction:** make it whole as IntelliJ does. IntelliJ takes the ascent from the font metrics
   as an `int` (`EditorView.getAscent()`); read how it rounds (`EditorView`'s metrics snapshot) and do the same,
   in units, then times the density. The text itself is drawn from `metrics.baseline - layout.firstBaseline`, so the
   text moves by the same fraction: check a screenshot of plain text before and after against JetBrains Client.
3. **Cut the ends** of an effect to whole units as `paintTextEffect` does (`(int) xFrom`, `(int) xTo`).
4. **Test:** `underlineOf` has tests already; add one function test for the rounding of the baseline (a function
   that takes the font's ascent and returns the baseline), failing with a fraction passed through.
5. **Not in this row unless the user asks:** reading the editor font size from the backend, and the three places
   that use Compose's own underline.

## Not known

- The real value of `firstBaseline` at density 2 (step 1).
- The editor font size in the user's IntelliJ.
- Whether the user compared on the Retina screen or an external one.

## Addendum (2026-12-03, 23:58 IST): the user's font size is 12, and they compared with IntelliJ IDEA itself

The user: "My IntelliJ editor font size is 12 (not JB client, IntelliJ IDEA app)". So the second candidate of the
short answer (font size 13 in IntelliJ) is out: both sides use JetBrains Mono 12, and IntelliJ's arithmetic gives one
screen pixel on a Retina screen. What the user saw as thicker was IntelliJ IDEA, not JetBrains Client.

For step 1 this means: a JetBrains Client started with its own scratch config folder has the default editor font
size (13, not checked), which would draw two screen pixels and mislead the comparison. Set size 12 in that scratch
config before measuring (`options/editor-font.xml`, `FONT_SIZE`) and write the size the client really used into the
measurement.

## Addendum 2026-12-04 00:00 IST: step 1, Ideate measured; JetBrains Client not yet (runtime)

**Ideate** (origin/main 40688d5 with a temporary log line, not committed; desktop, Retina, density 2, Islands Dark,
JetBrains Mono 12; scratch backend on 5994; `Main.java` line 7, ⌘ held over `length`). The screenshot is the window's
own Skia picture at 2400 × 1600, so one picture pixel is one screen pixel.

| Value | Measured |
|---|---|
| `sample.firstBaseline` | 24.799927 px |
| `sample.size.height`, `fontHeight` | 32 px |
| `lineHeight` | 40 px |
| `extra` | 4 px |
| `metrics.baseline` | **28.799927 px = 14.4 units, not whole** |
| Rows the underline covers | **two**: one at #253048 (about 20 % of the way from the background #191a1c to the scheme's #548af7), the next at #4874cc (about 80 %); no row at full #548af7 |

This is what the arithmetic predicts from a baseline at 28.8: the offset under the baseline is 3 screen pixels, so the
one-pixel line runs from 31.8 to 32.8 px below the line's top and is shared 20 / 80 between two pixel rows. With a
whole baseline it would be one row at full #548af7. So the "thinner, paler" look is the fractional baseline, as the
plan's first candidate said.

**JetBrains Client: not measured.** It was started with its own folders (config path checked in its log:
`.../jbc156/config`; it runs on `jbc156/system/frontend/per_process_config_0`, where an `options/editor-font.xml` put
into `config/options` beforehand did not appear, so the size it used is not known). Background input from the
screen tool selects a tree row but no key or shortcut reaches the client, and a ⌘-hover needs the real pointer and
the real ⌘ key over its window. A native-resolution picture of an off-screen client window does work (the screen
tool with `max_image_dimension` 0 gave 2800 × 2000 for a 1400 × 1000 window; `screencapture -l` fails). Waiting for a
decision on how to drive the client before measuring it.

## Addendum (2026-12-04, 00:02 IST): IntelliJ's line metrics by code, and they differ from Ideate's by more than a fraction

Read by fable after runtime's measurement of Ideate (addendum above: baseline 28.8 px = 14.4 units, line height 40 px
= 20 units, the underline spread over two pixel rows at about 20 % and 80 %). Code and one measurement with the
client's Java runtime; JetBrains Client itself is still not measured.

IntelliJ's rule (`EditorView.java` lines 826 to 865, `getLineHeight`; registry defaults
`editor.text.xcode.vertical.spacing=false` and `editor.text.vertical.spacing.correct.rounding=false`, read in
`platform/util/resources/misc/registry.properties`; the same rule is in `docs/intellij-look.md` section 2.3):

```
fontMetricsHeight = FontMetrics.getHeight()                          whole number
lineHeight        = ceil(fontMetricsHeight × lineSpacing)            lineSpacing 1.2
descent'          = FontMetrics.getDescent() + (lineHeight - fontMetricsHeight) / 2     whole-number division
ascent'           = lineHeight - descent'                            the baseline, from the line's top
```

Java's `FontMetrics` for JetBrains Mono 12, measured (the same at scale 1 and 2): ascent 13, descent 4, leading 0,
height 17. (`LineMetrics` gives 12.24 and 15.84; `FontMetrics` rounds ascent and descent up separately.)

| | IntelliJ, by the rule | Ideate, measured by runtime |
|---|---|---|
| Font height | 17 units | 16 units (32 px: the text layout's 15.84 rounded up once) |
| Line height | ceil(17 × 1.2) = 21 units | ceil(16 × 1.2) = 20 units (40 px) |
| Baseline from the line's top | 21 - (4 + (21 - 17) / 2) = 15 units | 14.4 units (28.8 px) |
| Room under the baseline (`myDescent`) | 6 units | 5.6 units |

So, if the rule is what the client really does, Ideate differs in two ways: its lines are 1 unit shorter (40 lines
are 40 units, 80 screen pixels, shorter), and its baseline is a fraction. Making only the baseline whole (step 2 of
the plan) would fix the underline but leave the line height different. Taking IntelliJ's whole-number metrics
(font height 17 from the two rounded-up parts, then the rule) fixes both, and changes every editor line's height,
so it must not be done on the code reading alone.

**Not known, and to measure before any code change:** the client's real line height and baseline at font size 12.
One screenshot of a JetBrains Client editor with a few lines of text at native resolution gives both (the distance
between two baselines, and where the baseline sits in the caret row). With the registry key
`editor.text.vertical.spacing.correct.rounding` on, the rule would give 20 units (the height of the font at 14.4),
so the measurement decides, not the reading.

## Addendum 2026-12-04 00:04 IST: the client's font file, and opening a file without keys (runtime)

- **Font size file.** The editor font is `AppEditorFontOptions`: `@State(name = "DefaultFont")`, storage
  `editor-font.xml` (`editor.xml` deprecated), `FONT_SIZE` and `FONT_SIZE_2D`; the default is 13 for JetBrains Mono
  (`FontPreferences.DEFAULT_FONT_SIZE`). The client's `per_process_config_0` holds only files written directly:
  `FrontendProcessPathCustomizer` → `CustomConfigFiles.prepareConfigDir` copies just the disabled-plugins file and
  `options/jdk.table.xml` there; other settings go through the stream provider to the shared config folder. So
  `<config>/options/editor-font.xml` with `FONT_SIZE` 12 before start is the right place by the sources. Not yet
  seen on screen, since no editor could be opened (next item).
- **Opening a file without the user's keys or pointer: did not work.** On the client started with `jbc156`
  folders (00:03 IST), on the Project tree's `smoke.iml` file row: an accessibility double-click (no AXOpen on the
  row; the tool fell back to a pixel double-click at the row's centre) and a pixel double-click on the on-screen
  window both only selected the row. Background keys (Right arrow, ⌘⇧O) did not land, as before. The backend's own
  launcher was not tried: the scratch backend's system folder has no single-instance port file, so it would start a
  second IDE rather than hand the file over.
- So the client's line pitch and baseline at size 12 are still not measured.

## Addendum 2026-12-04 00:18 IST: JetBrains Client measured at font size 12 (runtime)

The user allowed one foreground slot for this measurement only. JetBrains Client 263.7307.200 ran with its own four
`idea.*` folders in the scratchpad and the scratch `editor-font.xml` (FONT_SIZE 12) from ba112c2. Its log showed
`idea.config.path=<scratch>/jbc156/system/frontend/per_process_config_0` before any click. The client window was
brought forward, and `src/demo/Main.java` was opened with real double-clicks posted through the HID event tap. The
cmux-cua clicks before that only selected rows, as in the last attempt. The picture is the window at the screen's own
scale (2 pixels per unit, 2800 × 2000).

**Font size the client used: 12.** Two checks agree, and neither depends on the log, which lists metrics for sizes 12,
13 and 14:

| Check | Size 12 would give | Size 13 would give | Measured |
|---|---|---|---|
| Width of the 6-letter `String` highlight on the caret row | 6 × 7.2 units = 86.4 px | 6 × 7.8 units = 93.6 px | 87 px (14.5 px each) |
| Line pitch (IntelliJ's rule, earlier addendum) | 21 units = 42 px | more than 21 units | 42 px |

**Line pitch:** baselines in the picture are at pixel rows 47, 131, 173, 215, 257 and 299 (lines 1, 3, 4, 5, 6 and 7;
line 2 is empty). From line 1 to line 7: (299 − 47) / 6 = **42 px = 21 units**. Ideate has 40 px (20 units).

**Baseline in the caret row:** the caret row's background runs over pixel rows 186 to 227, so it is 42 px high. The
lowest row of the glyphs on it is 215, so the baseline (the bottom edge of that row) is 216 − 186 = **30 px = 15 units
from the top of the row**, a whole number. Ideate has 28.8 px (14.4 units).

So the client matches the plan's earlier reading of `EditorView.createNewMetrics`: line height 21 and baseline 15 at
size 12. Ideate is 1 unit shorter per line, and its baseline is a fraction. No code change in this addendum; the fix
is for fable to decide.

Settings picture (asked for row 157 step B): the same slot opened the client's own Settings with ⌘, and selected
Appearance & Behavior ▸ System Settings with one real click. One picture was taken at scale 2 (1800 × 1400; the dialog
is 900 × 700 units, and tree rows are 50 px = 25 units apart). Then Escape closed it; nothing was applied or changed.
The client and the backend were stopped afterwards.

## Addendum 2026-12-04 00:32 IST: the fix, built and checked live (runtime)

**What changed (ideate-editor, row 156):**
- `ui/EditorLineMetrics.kt`: `EditorLineMetrics.of(fontSize, lineSpacing)` returns the line height, baseline,
  descent, caret top and caret height in whole units, by `EditorView.createNewMetrics`. Size 12, spacing 1.2:
  ascent 13, descent 4, font height 17, line height 21, descent' 6, baseline 15, caret top 2, caret height 17. Size 13:
  18, 22, 6, 16, 2, 18. The rounding constant 0.95f is `FontDesignMetrics.roundingUpValue`, read with javap from the
  JBR's static initializer.
- `EditorView`'s metrics block takes the four values from it, times the density, each rounded to a whole pixel (the
  same at density 2; at 2.625 this gives whole pixels, not whole units, and was not compared with IntelliJ). The
  descent `drawTextEffect` gets is now (lineHeight − baseline) = 6 units, IntelliJ's `myDescent`.
- `drawTextEffect` cuts both ends to whole units (`toWholeUnit`), as `EditorPainter.paintTextEffect` does.
- **Found in the live check, not in the brief:** with the new baseline the glyphs still sat 1 px too high. The
  heaviest glyph-bottom row of line 5 was 28 px under the row's top, against 29 in the client, with the same shape row
  for row. Skia draws the glyphs on a whole pixel, the layout's first baseline cut down (24 px for the reported
  24.8), so `baseline - firstBaseline` put the layout's top at 5.2 and the glyphs 1 px high. `textTop(baseline,
  firstBaseline)` = `baseline - floor(firstBaseline)` is now used for the editor text, the annotation columns and the
  line numbers (all three used the same placement, so the numbers stay level with the text).

**Tests:** `EditorLineMetricsTest` (size 12 and 13 rows, and `textTop(30, 24.799927)` = 6, which gave 5.2 before),
`EditorEffectsTest.endsAreCutToWholeUnits` (10.6 px → 10 at density 2; fails with "expected 10.0 but was 10.6"
without the cut). Totals: compose 617 total, 613 passed, 4 skipped, 0 failed; desktop 65 total, 50 passed, 15 skipped,
0 failed; spotlessCheck clean on all three modules.

**Live check** (Ideate, scratch backend on 5994 and scratch config and data folders, density 2, `Main.java`, ⌘-hover
on `greeting` in line 7 through a temporary local change that sets the ⌘ mask on agent moves, not committed):

| | JetBrains Client | Ideate before | Ideate now |
|---|---|---|---|
| Line pitch | 42 px | 40 px | 42 px (caret row 314 to 355) |
| Baseline under the row's top | 30 px | 28.8 px | 30 px (underline at 431 = line 7 top 398 + 30 + 3) |
| Heaviest glyph-bottom row under the row's top | 29 | (28 with a 40 px line) | 29, the same profile row for row |
| ⌘-hover underline | (not measured) | two rows, ~20 % and ~80 % of #548af7 | one row (431) of full #548af7, 116 px, 3 px under the baseline |
| Caret | 17 units by the rule | 32 px from 4 px | 34 px from 4 px under the row's top |
| Line number "5" | | | its lowest row 29 under the top, level with the text |

**Readers of the metrics** (grep of `metrics.lineHeight`, `metrics.baseline`, `caretTop`, `caretHeight` and
other line-height code):
- Change with this, since they read `EditorMetrics`: text, effects, caret, line numbers, annotation columns,
  gutter icons and change markers (`ChangeMarkers`), the error stripe (`errorStripeSpots`), sticky lines (given
  `metrics.lineHeight`), the fragment preview (`ChangeMarkerPopup`, given `metrics.lineHeight`), inline problem
  labels, the console and the embedded commit message editor (same metrics block, other `EditorKind`), and the
  diff's two sides (`DiffPanes` follows the measured row size of the lead side).
- Own metrics, not changed: `terminal/TerminalView.kt`, `lux/LuxPainter.kt`, `UsagesPopup.kt` and `LookupPopup.kt`
  (popups, not editors). The caret position saved with the tab reads the row size from the list, so it follows too.

## Addendum 2026-12-04 01:16 IST: terminal and Lux text measured against JetBrains Client (row 166)

Measured before any change. The client side was read through client-inspector (5fab455: `editor_metrics` now takes
`under`, so it reads the terminal's editor). The Ideate side is origin/main 4367746, read from screenshots through the
agent MCP. Both ran on the same scratch backend, `smoke` project, density 2, Islands Dark, JetBrains Mono 12. Pixel
rows were counted on the pictures (`ink` = rows that differ from the background).

**Terminal**

| | JetBrains Client | Ideate | Same? |
|---|---|---|---|
| Line height | 17 units (`editor_metrics`: `lineHeight` 17; lines at y 6, 23, 40, …), 34 px apart | 16 units: lines 32 px apart (ink tops 1439, 1471) | **no**, 1 unit short |
| Baseline from the line top | 13 units (`ascent` 13, `descent` 4) = 26 px | 12 units: `floor(firstBaseline)` = `floor(24.8)` = 24 px | **no**, 1 unit high |
| Glyph ink, top to baseline | 21 px rows (451–471 for line top 446) | 21 px rows (1439–1459) | yes |
| Font, line spacing | JetBrains Mono 12, 1.0 | JetBrains Mono 12, 1.0 | yes |

Cause: `TerminalView` takes the line height from Compose's own measured height,
`ceil(sample.size.height)` = `ceil(31.68)` = 32 px. The client's terminal is an IntelliJ editor with line spacing
1.0, which rounds the ascent and the descent up separately, as in `EditorLineMetrics.of(12f, 1f)`: ascent 13 +
descent 4 = line height 17, baseline 13. The text is drawn at the line top, so Skia puts the baseline at
`floor(24.8)` = 24 px, not 26.

The planned fix, not made yet: build `CellMetrics` from `EditorLineMetrics.of(EDITOR_FONT_SIZE, 1f)` in whole
pixels, as `EditorView` does, and draw each run at `textTop(lineTop + baseline, layout.firstBaseline)`. The test is a
pure function of the cell numbers (17/13 at size 12), as in `EditorLineMetricsTest`.

**Lux (Git log, backend-painted)**

| | JetBrains Client | Ideate | Same? |
|---|---|---|---|
| Row pitch | 48 px (24 units) | 48 px | yes |
| "smoke" ink from the selected rows' band top | +14 to +34 px (band 66, ink 80–100) | +14.2 to +34.2 px (band from 1214.85, ink 1229–1249) | yes, within 0.2 px |
| Band edges | whole pixels (66, 257) | part pixels: row 1214 is about 15 % band colour, row 1406 is a blend | **no** |

So Lux text does not sit 1 px high, against what row 166 expected from the code. The text's
`-layout.firstBaseline` (24.8 px) and Skia's floor (24) together keep the ink on the client's rows, because the
panel itself starts at a part pixel. What differs is that the Lux panel's origin is not on a whole pixel: band
edges and fills blend over two pixel rows where the client has one. That is a separate item, not row 166's
baseline. Cause not looked for yet (likely the panel's dp offset × density).

## Addendum 2026-12-04 01:24 IST: terminal line fixed (row 166)

`TerminalView.kt`: the one `CellMetrics` now takes its line height and baseline from
`terminalLine(fontSize, density)`, which is `EditorLineMetrics.of(fontSize, 1f)` in whole pixels (size 12 at
density 2: 34 and 26 px). Each run, and the letter under a block cursor, is drawn at
`textTop(lineTop + baseline, layout.firstBaseline)`. Compose's measured height is no longer used; only the cell
width still comes from the measured `"0" × 100` sample.

Every place that depends on the cell height, after the change:
- content height, so the scroll range (`contentHeight()`, line 158): uses CellMetrics
- keeping a scrolled-up view still when lines arrive (`knownLines`, 170): uses CellMetrics
- rows sent to the shell on resize (`terminalRows`, 177): uses CellMetrics
- click and drag hit-testing (`cellAt`, 192): uses CellMetrics
- first and last painted line, and each line's top (`drawScreen`, 491, 493, 498): uses CellMetrics
- run backgrounds and the selection (514, 523): uses CellMetrics
- text baseline (545, 589): uses CellMetrics (`baseline`)
- the cursor: underline, bar, hollow and block (564, 566, 571, 575): uses CellMetrics
- scroll step: the wheel's pixel delta goes straight into `distanceFromBottom` and does not depend on the cell
  height (unchanged)

**The row count also changed:** IntelliJ's terminal takes its rows from `CharacterGridImpl.rows`, which is the
editor's visible height ÷ line height. It does not take the 6 + 6 insets off. Ideate took them off, so for the
client's 566 px it would have given 15 rows where the client's shell gets 16 (`stty size` 16 181). This is now
`terminalRows(height, lineHeight)`.

**Where the font size and the spacing come from:** `Islands.EDITOR_FONT_SIZE` (12, a copy of the user's editor
setting) and a fixed spacing of 1.0. Ideate doesn't receive or read the terminal's own font settings (Settings ▸
Tools ▸ Terminal: font, size, line spacing, column spacing), as the `TerminalView` KDoc already says. Not built now.

**Tests:** `TerminalLineTest`:
- `matchesTheClientsTerminal` checks 34/26 at size 12 and 36/28 at size 13. Run once with the old rule (Compose's
  height rounded up, baseline floored) in place, it failed with "expected (34.0, 26.0) but was (32.0, 24.0)".
- `rowsAreTheWholeHeightOverTheLineHeight` checks 566 px ÷ 34 = 16. With the old rule (insets taken off), it
  failed with "expected 16 but was 15".

Checks: spotless clean; compose 631 total, 4 skipped (base 629 + 2); desktop 45 total, 15 skipped.

**Live, after the fix** (same scratch backend; density 2; JetBrains Mono 12):

| | JetBrains Client | Ideate before | Ideate after |
|---|---|---|---|
| Line pitch | 34 px (`lineHeight` 17) | 32 px | 34 px (ink tops 1435, 1469) |
| Baseline from the line top | 26 px (`ascent` 13) | 24 px | 26 px (line top 1430, baseline 1456) |
| Glyph ink rows | 21 | 21 | 21 |
| First line top | 12 px (`lineY` 6) | 12 px (inset 6 dp) | 12 px; scrolled to the end, so measured as the 12 px gap under the last line (1532 to 1544) |
| Rows for the terminal's height | 566 px → 16 (`stty` 16 × 181) | 566 px → 15 by the old rule | 395 px → 11 (`stty` 11 × 153); 566 px → 16 by `terminalRows` |

The windows were not the same height (the client's terminal is 566 px, Ideate's 395 px), so the row line compares
the rule, with each side's `stty size` read from the shell's tty.

Also seen: the client's terminal shows `->` as two characters, while Ideate's draws the arrow ligature. The
terminal follows the global scheme's `isUseLigatures` (`TerminalColorScheme`), which is off in the scratch
client. Not changed here; pending row 169.

## Addendum (2026-12-05, 11:21 IST): why a Lux panel's fills land on part pixels (row 168)

Diagnosis by the coordinator (intellij-fable), read from the code; not confirmed in a live run. Nothing is built.

**Seen (runtime, 2026-12-04):** in the Git log the selected rows' band started at 1214.85 px, 15 % into pixel row
1214, where the client's band edges are whole.

**Cause: the panel's picture is one pixel larger or smaller than the place it is drawn into, so it is stretched.**
- `LuxDialogView.kt` lines 871–887: the pane's area on screen is turned into backend units with
  `size.height.toDp().value.roundToInt()`. An area 1001 px high at scale 2 is 500.5 units and is sent as 501 (or
  500).
- Line 262–266: the bitmap is `dialog.height × density` = 1002 px.
- `LuxCanvas` (lines 614–633): `Modifier.size(dialog.height.dp)` asks for 1002 px, but the parent only has 1001,
  so the canvas is 1001 px, and `drawImage(bitmap, dstSize = IntSize(size…))` draws 1002 rows into 1001.
- A stretch by 1001 / 1002 moves a row at 150 px from the panel's top by 0.15 px, and more further down. That is
  the 0.15 px of the measurement, and why the second edge (192 px lower) blends by a different amount.
- `LuxPainter.paint` itself draws on whole pixels (the leftover scale is `density / luxScreenScale` = 1), and
  Compose places layouts on whole pixels; neither is the cause. My first guess in the row (a transform in
  `LuxPainter`) was wrong.
- It only happens when the pane's width or height in pixels is odd at scale 2 (any size that is not a whole number
  of units). JetBrains Client never has that, as Swing sizes are whole units.
- The same `drawImage(…, dstSize = …)` is in `BackendPopupView.kt` `LuxSurface` (line 515); a popup is sized by
  the backend in whole units, so it is not expected to stretch there.

**Proposed fix (ui builds, after row 175):**
1. Send the pane's size rounded down (the largest whole number of units that fits), so the picture is never larger
   than the area.
2. In `LuxCanvas`, when `fit` is 1, draw the bitmap at its own size from the top left corner, with no `dstSize`.
   The strip of less than one unit that is left at the right or bottom edge shows the panel's background. With
   `fit` below 1 (a dialog fitted to a phone) the scaling stays.
3. Test first: a pane area with an odd pixel height at density 2 and a bitmap with one hard horizontal edge; read
   the drawn pixels; the edge must be one row, not a blend. It must fail before the change.
4. Before building, confirm the cause once in a live run by logging the area's pixel size beside the bitmap's
   (logging only): they must differ by one when the band is blended.
