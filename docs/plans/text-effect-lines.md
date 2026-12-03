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
