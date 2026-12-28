# Font ligatures in the editor and the terminal (row 169)

Written 2026-12-04 02:14 IST. Findings first, then the proposed change. No code is changed yet: the change waits for fable.

## What JetBrains Client does (measured)

JetBrains Client 263.7307.200 was run with its own four `idea.*` folders and a scratch backend. Each value was read
through client-inspector's `editor_metrics` (5fab455 and later): `useLigatures` is
`EditorColorsScheme.isUseLigatures()`, and `fontPreferencesUseLigatures` is
`getFontPreferences().useLigatures()`. The settings files were edited only in the scratch config folder before each
start, never through Apply in a running client.

| Run | Client `editor-font.xml` | Client `terminal-font.xml` | Backend `editor-font.xml` | File editor (scheme / font prefs) | Terminal (scheme / font prefs) | Terminal `->` |
|---|---|---|---|---|---|---|
| A | default | default | default | false / false | false / false | two characters |
| B | `USE_LIGATURES` true | default | default | true / true | true / **false** | two characters |
| C | default | default | `USE_LIGATURES` true | false / false | false / false | (not shot) |
| D | default | `USE_LIGATURES` true | default | false / false | false / **true** | arrow |

- **The setting is the client's own, not the backend's.** Run C: the backend's value does not reach the client.
  `editor-font.xml` is `AppEditorFontOptions`, component `DefaultFont`, `USE_LIGATURES`. `terminal-font.xml` is
  `TerminalFontSettingsService`, component `TerminalFontOptions`, with the same option. Both default to false
  (`FontPreferencesImpl` sets `myUseLigatures = false`).
  The terminal's line spacing works the same way: the backend's `terminal-font.xml` holds 1.2, while the client
  uses its own default of 1.0 (row 166).
- **The editor and the terminal are separate.** Run B: with ligatures on for the editor, the terminal still draws `->`
  as two characters. Run D: on for the terminal only, the terminal draws the arrow and the editor stays off.
- **Painting goes by the font preferences.** `ComplementaryFontsRegistry` and `EditorFontCacheImpl` read
  `fontPreferences.useLigatures()`. For the terminal, `TerminalColorScheme.isUseLigatures()` copies the global
  editor scheme (`globalScheme.isUseLigatures`, line 52), so it reads true in run B even though the terminal draws no
  ligature. The terminal's real value is `terminal-font.xml`.

## What Ideate does today

- Ideate reads neither file. The editor font is constants: `ui/theme/Islands.kt` (`EDITOR_FONT_SIZE` 12,
  `LINE_SPACING` 1.2) and `ui/theme/Typography.kt` (`ClientFonts.editor`, `LocalClientFonts`). There is no
  `fontFeatureSettings` anywhere in the code.
- Compose's text shaping turns on JetBrains Mono's `liga` and `calt` by default. So the editor and the terminal both
  draw ligatures. Row 166 saw this in the terminal (`->` as an arrow). The editor goes through the same text path, so it
  differs from the client too: the client's default is off for both.
- Ideate already reads one IntelliJ option file in the same way: `JetBrainsWorkspace.rememberSizeForEachToolWindow`
  reads `<root>/options/ui.lnf.xml`. The root is the user's JetBrains Client settings folder (`productRoots`), or
  Ideate's own when there is none.

## Proposed change (smallest)

1. `JetBrainsWorkspace`: one function, `useLigatures(projectId, file, component)`, written like
   `rememberSizeForEachToolWindow`. It reads `<root>/options/<file>`, the `<component name=…>`, and
   `<option name="USE_LIGATURES" value="true"/>`. A missing file or option is false, as in IntelliJ. It is called
   twice: `editor-font.xml` / `DefaultFont` and `terminal-font.xml` / `TerminalFontOptions`.
2. `ClientSession` gives the two values to the UI, the same way `rememberSizeForEachToolWindow()` is given today.
3. `EditorView`'s and `TerminalView`'s base `TextStyle` get `fontFeatureSettings = "liga 0, calt 0"` when the
   value is false, and no setting when true.
4. Tests: `JetBrainsWorkspaceTest` with the four cases of the table (missing file, missing option, false, true) for
   each file. The style choice as a pure function (`ligatureFeatures(on)` → `"liga 0, calt 0"` or null). One live
   check: the terminal's `->` drawn as two characters in Ideate, the same as the client's crop.

Not covered: Ideate doesn't watch the files, so a change in the user's client shows only after Ideate's next start.
Ideate has no Settings page for fonts. Other font settings (family, size, line spacing, the terminal's column spacing)
are still constants; this change only reads the one flag.

## Addendum 2026-12-04 02:23 IST: built (5ef8340)

- `JetBrainsWorkspace.ligatures(projectId)` returns `Ligatures(editor, terminal)`. It reads `options/editor-font.xml`
  (`DefaultFont`) and `options/terminal-font.xml` (`TerminalFontOptions`), each with `USE_LIGATURES`, read only.
  It shares one helper, `optionIsTrue`, with `rememberSizeForEachToolWindow`. `OpenEditors.Slot.ligatures`
  (default off) and `ClientSession.ligatures()` pass the values on. `ClientScreen` reads them once per project into
  `ui/theme/Typography.kt`'s `ligatures` (a Compose state, off until read). `EditorView`'s and `TerminalView`'s
  base `TextStyle` set `fontFeatureSettings = ligatureFeatures(on)`, which is `"liga 0, calt 0"` when off.
- **Roots, the same ones and in the same order as `rememberSizeForEachToolWindow`:** `rootFor(projectId)` takes
  the first JetBrains settings folder that has `projects/<sha1 of the project id>`, else the first with a
  `projects` folder, else Ideate's own (`<ideate data>/jetbrains`). The settings folders are those of
  `~/Library/Application Support/JetBrains/` (and `~/.config/JetBrains`, `%APPDATA%\JetBrains`), newest version
  first, e.g. `~/Library/Application Support/JetBrains/IntelliJIdea2026.3/options/editor-font.xml`. On this
  computer only `IntelliJIdea2026.3` has a `projects` folder, and JetBrains Client shares the IntelliJ IDEA app's
  folder, so **the IntelliJ IDEA app's settings win**. With `-Dideate.jetbrains.config=<folder>` (`-PjetbrainsConfig`,
  test runs) only that folder is read. The order is unchanged.
- **Visible change:** anyone whose `editor-font.xml` has no `USE_LIGATURES` option now sees the editor without
  ligatures, which is the client's default. Before this, Ideate always drew them. The same goes for the terminal and
  `terminal-font.xml`.
- **`"liga 0, calt 0"` covers every form tried:** `->`, `!=`, `=>`, `==`, `>=` and `<=` were all plain with it,
  and all ligatures without it (`→ ≠ ⇒ ═ ≥ ≤`), in both the editor and the terminal. No other feature was involved.

Tests:
- `JetBrainsWorkspaceTest.readsLigaturesForTheEditorAndTheTerminalSeparately`: no file, no option, false, editor
  only, terminal only, and the option under another component.
- `IslandsTest.ligatureFeaturesFollowTheSetting`.
- With the old behaviour in place (reader always off, no features), both fail: "expected Ligatures(editor=true,
  terminal=false) but was Ligatures(editor=false, terminal=false)", and "expected liga 0, calt 0 but was null".

Checks: spotless clean; compose 651 total, 4 skipped (647 + 2 from ui's DialogLookTest + 2); desktop 51 total, 15
skipped.

**Live** (scratch backend; `-PjetbrainsConfig` a scratch folder; the "on" files written only there):

| | JetBrains Client (defaults) | Ideate, no files (off) | Ideate, both `USE_LIGATURES` true |
|---|---|---|---|
| Editor, `// -> != => == >= <=` and `a != b` | plain | plain | `→ ≠ ⇒ ═ ≥ ≤`, `a ≠ b` |
| Terminal, `echo "-> != => == >= <="` and its output | plain (`->` in the prompt) | plain | ligatures in the prompt, the command and the output |

**Still not covered:**
- Ideate doesn't watch the files: a change made in the user's IntelliJ shows at Ideate's next project open.
- The other font settings (family, size, line spacing, the terminal's column spacing) are still constants.
- Consoles (`console-font.xml`) are not read.

## Addendum (2026-12-07, 19:53 IST): consoles (row 169's leftover)

The console (Run, Build output) no longer draws with the editor's flag unconditionally. IntelliJ's
rule (intellij-community 263.7307.200): the console uses the editor's font preferences unless
`options/console-font.xml` (component `ConsoleFont`, `AppConsoleFontOptions.java`) has
`USE_EDITOR_FONT` = `"false"` (its default is true, `ConsoleFontState.USE_EDITOR_FONT`), in which
case the console uses that file's own `USE_LIGATURES`
(`AbstractColorsScheme.getConsoleFontPreferences`, lines 813-816).

| `console-font.xml` (`ConsoleFont`) | editor-font.xml `USE_LIGATURES` | console |
|---|---|---|
| missing | true | on (follows the editor) |
| `USE_LIGATURES` true, no `USE_EDITOR_FONT` | false | off (follows the editor) |
| `USE_EDITOR_FONT` false | true | off (its own, default off) |
| `USE_EDITOR_FONT` false, `USE_LIGATURES` true | false | on |

Tests: `JetBrainsWorkspaceConsoleLigaturesTest`, `ConsoleLigaturesTest`.
Live check: by intellij-android-ui.

## Addendum (2026-12-08 13:28 IST): editor font size and line spacing (row 169)

The editor's font size and line spacing now come from the client's
`options/editor-font.xml` (`AppEditorFontOptions`, component `DefaultFont`) like the ligature
flag, and the editor draws with them (`EditorView`); the terminal keeps `Islands`' constants.
The size is `FONT_SIZE_2D` when it is not IntelliJ's default (13), otherwise `FONT_SIZE`
(`AppFontOptions.copyState`, lines 74-75 — a default 2D value is treated as "not set", so the
integer field wins); the line spacing is `LINE_SPACING`. A missing file, option or an unparsable
value gives IntelliJ's default for that field (`FontPreferences.java`:21, :23).

## Addendum (2026-12-08 13:40 IST): terminal font size and line spacing (row 169)

The terminal's font size and line spacing now come from the client's
`options/terminal-font.xml` (`TerminalFontOptions`) when that file exists — the shared size rule
and `LINE_SPACING` defaulting to 1.0, not the editor's 1.2 — and with no file the terminal takes
the console's font: the editor's unless `console-font.xml` has `USE_EDITOR_FONT` = "false", then
the console file's, with a line spacing of the default 1.2 becoming 1.0
(`TerminalFontSettingsService.kt`, lines 35, 96-106, 314-318, 327). `TerminalView` draws with
both; `terminalLine` takes the line spacing.

## Addendum (2026-12-08 14:33 IST): console font size and line spacing (row 169)

A console editor now draws with the console's font size and line spacing (`consoleFont`): the
editor's whole font unless `console-font.xml` (`ConsoleFont`) has `USE_EDITOR_FONT` = "false",
then the console file's own font, its `LINE_SPACING` missing defaulting to 1.2
(`AbstractColorsScheme.getConsoleFontPreferences`, lines 813-816). `fontFor(isConsole)` picks it
next to `usesLigatures`, and `terminalFont` takes the console's font from the same place.

## Addendum (2026-12-08 14:38 IST): line numbers and code popups (row 169)

Line numbers now use the editor's own font size (a console's for a console) at
`max(1f, size - 1)`, the -1 being `editor.gutter.linenumber.font.size.delta`'s default
(`EditorGutterComponentImpl.java` 885-889). `ClientFonts.editor` — the completion, parameter
info and usages popups — uses `editorFont.size` too; `Islands.EDITOR_FONT_SIZE` and
`Islands.LINE_NUMBER_FONT_SIZE` are gone.

## Addendum (2026-12-08 14:44 IST): the line-number size setting (row 169)

The line-number size delta is now read from `options/advancedSettings.xml` (component
`AdvancedSettings`, the `settings` map's `editor.gutter.linenumber.font.size.delta` entry),
default -1 when the file, entry, or value is missing or not a whole number. `lineNumberFontSize`
takes it as a parameter, so the gutter follows the setting.

## Addendum (2026-12-08 14:50 IST): the UI font size

The UI font size now comes from "Use custom font" (`options/other.xml`, component
`NotRoamableUiSettings`): the saved `fontSize` when `overrideLafFonts` is "true" and the size
is above 0, else macOS's default 13. Every `Islands.UI_FONT_SIZE` use reads the new `uiFontSize`
state with its offset kept, and the constant is deleted.

## Addendum (2026-12-08 14:59 IST): terminal column spacing (row 169)

`EditorFont` now carries the terminal's `COLUMN_SPACING` from `options/terminal-font.xml`
(default 1.0; `TerminalFontSettingsService.kt`:323, 328). The view side waits: `TerminalView.kt`
draws whole runs as one text (:540-553), so a wider cell would not spread the characters yet.

## Addendum (2026-12-08 15:08 IST): terminal text on widened cells (row 169)

The terminal's cell width is now `glyphWidth × columnSpacing` (`cellMetricsWidths`), and a run
with extra width is measured with that extra as `letterSpacing` and drawn `extra / 2` further
right, centring each glyph in its cell as `ComplexTextFragment.java`:78-110 does; wide
characters (CJK) are not handled specially.

## Addendum (2026-12-08 15:13 IST): caret blinking

The caret's blink loop now follows `options/editor.xml`'s `EditorSettings`: `IS_CARET_BLINKING`
(default true, only "false" turns it off — the caret then stays on) and `CARET_BLINKING_PERIOD`
(default 500, clamped to 10..1500 per `BLINKING_RANGE`).

## Addendum (2026-12-08 15:29 IST): line numbers and indent guides shown

"Show line numbers" off (`ARE_LINE_NUMBERS_SHOWN`) now hides the numbers and gives the
line-number column no width, narrowing the gutter; "Show indent guides" off
(`IS_INDENT_GUIDES_SHOWN`) draws no guides and no caret guide. Both default to true; only
"false" turns either off.

## Addendum (2026-12-08 15:34 IST): sticky lines settings

`SHOW_STICKY_LINES` off now empties the sticky panel and `STICKY_LINES_LIMIT` sets its limit
(default 5, unclamped), read with the rest of `EditorShown` from `editor.xml`'s
`EditorSettings`.

## Addendum (2026-12-08 15:43 IST): block caret

`IS_BLOCK_CURSOR` (default false) now replaces the 2 px bar with IntelliJ's block caret
(`paintCaretBlock`): a filled CARET_COLOR rectangle to the next column, one `charWidth` wide at
the end of a line, with the character under it redrawn in white or black by `ColorUtil.isDark`
(`caretTextColor`).

## Addendum (2026-12-08 15:55 IST): folding outline setting

`IS_FOLDING_OUTLINE_SHOWN` (default true) now hides the whole outline when off: the fold anchors
become an empty map, so no fold icons are drawn and clicks on the folding column find nothing,
while folded regions stay folded. The folding column narrows to the 9 dp fold icon
(`foldingAreaWidth`) for a real file editor; the consoles and embedded editors keep their widths.

## Addendum (2026-12-08 16:02 IST): gutter icons setting

`ARE_GUTTER_ICONS_SHOWN` (default true) now hides the gutter icons when off: `gutterIconsByLine`
becomes an empty map, so no icon is drawn or clickable and the icons column is 0 wide. The gap
after the icons column collapses to 0 as well; the gap before it (line markers) and the consoles
and embedded editors stay as they are.

## Addendum (2026-12-08 16:10 IST): which whitespace is shown

The five whitespace options of `options/editor.xml` (lines 109-113) are read into `Whitespaces`
on `EditorShown`, and `whitespaceMarks` ports `LineWhitespacePaintingStrategy`: before the
leading edge the leading setting decides, at or after the trailing edge the trailing one, between
them the inner one, with the selection setting reviving a hidden character inside the selection.
Drawing the marks is the next task; `EditorView` is untouched.

## Addendum (16:36 IST): whitespace marks drawn

`EditorLine` now draws the columns `whitespaceMarks` returns: a pixel-centred dot for a space, a
horizontal line for a tab (`featureSize(5, scale)` gap, `max(scale, 1 px)` stroke), an outline
rectangle for the ideographic space, with the scale `font.size / 13` (EditorPainter.java:1007-1100).

## Addendum (16:46 IST): full line height caret

`IS_FULL_LINE_HEIGHT_CURSOR` (`EditorSettingsExternalizable.java`:102) now reaches
`EditorShown.fullLineHeightCaret`, and `EditorLineMetrics.of` with it gives the caret a top of 0
and a height of the line height (EditorView.java:829, 847-850), for the bar and the block caret
alike. The terminal's caret is its own and unchanged.

## Addendum (16:51 IST): folding outline only on hover

`IS_FOLDING_OUTLINE_SHOWN_ONLY_ON_HOVER` (`EditorSettingsExternalizable.java`:89) now reaches
`EditorShown.foldingOutlineOnlyOnHover`, and `foldIconsShown(overGutter, onlyOnHover)` shows the
expanded regions' fold icons under the pointer or always with the setting off
(EditorGutterComponentImpl.java:488-497).

## Addendum (17:06 IST): Home key and Smart Home

Home now runs IntelliJ's `moveCaretToLineStart` (`EditorActionUtil.java`:440-488, ported in
`ui/HomeKey.kt`): inside the indent goes to column 0, at column 0 the smart indent column, and
the result is clamped to the line's length where IntelliJ relies on virtual space.
`SMART_HOME` (`EditorSettingsExternalizable.java`:99, on by default) turns the rule off to a
plain column 0.

## Addendum (17:12 IST): End key

End now runs IntelliJ's `moveCaretToLineEnd` (`EditorActionUtil.java`:604-660, ported as
`endOffset` in `ui/HomeKey.kt`): it stops before trailing spaces and tabs unless it is already
at one of the stops, as both End actions pass `ignoreTrailingWhitespace` for real editors
(`LineEndAction.java`:22, `LineEndWithSelectionAction.java`:30).

## Addendum (17:33 IST): Left and Right with a selection

Left and Right now follow `MoveCaretLeftOrRightHandler` (`MoveCaretLeftOrRightHandler.java`:32-67,
ported as `leftRightTarget` in `ui/HomeKey.kt`): with the caret inside the selection, endpoints
included, the arrow drops the selection and goes to its edge; otherwise it steps one character.
The `…WithSelection` actions keep their own handlers.

## Addendum (17:38 IST): Up and Down with a selection

Up and Down now follow `MoveCaretUpOrDownHandler`
(`MoveCaretUpOrDownHandler.java`:23-33, ported as `upDownOrigin` in `ui/HomeKey.kt`): with a
selection the plain arrow starts at the selection's edge and keeps its column, IntelliJ's
`moveToOffset` reset. The `…WithSelection` actions keep today's code path.

## Addendum (17:51 IST): relative and hybrid line numbers

The gutter now reads `LINE_NUMERATION` (`EditorSettingsExternalizable.java`:53, 86, 362) into
`editorShown.lineNumeration` and draws each visual row's number through `displayedLineNumber` in
`ui/EditorView.kt`: absolute (default), the row's distance to the caret's row, or the caret's row
absolute with the others relative. Diff (unified) numbers keep priority, and the sticky-line call
site keeps the absolute default.

## Addendum (2026-12-28 20:25 IST): the font family (issue 497)

Measured in JetBrains Client 263.7307.200 on macOS with scratch settings, size 13:

| Client's file | Backend's file | Drawn | Line height | Baseline |
|---|---|---|---|---|
| `editor-font.xml`: Menlo | Monaco | Menlo, spacing 1.2 | 21 | 15 |
| `terminal-font.xml`: Courier New | PT Mono | Courier New, spacing 1.0 | 15 | 11 |
| `editor-font.xml`: a family that isn't installed | Monaco | JetBrains Mono | 22 | 16 |
| `terminal-font.xml`: a family that isn't installed, editor in Menlo | PT Mono | JetBrains Mono, not the editor's | 18 | 14 |

So the client's own files count and the backend's don't; the editor and the terminal count each for
itself; a missing family is JetBrains Mono.

Ideate does the same: `JetBrainsWorkspace` reads `FONT_FAMILY` (editor, console, terminal),
`ClientFonts.find` in `ui/theme/Typography.kt` looks it up, and `EditorFont.shape` carries the font's own
measures to `EditorLineMetrics`, the text effects and `textTop`. On the desktop the measures are Java's
`LineMetrics`, as IntelliJ asks for them. For a font installed on macOS Java reports the same underline for
every family (1/18 of the size under the baseline, 1/12 thick) and a strikeout at 0.4 of the ascent; only a
font read from a file, as the bundled JetBrains Mono, gives the numbers of its own tables. JetBrains Mono
keeps the fixed numbers it had.

Android finds no family by name and keeps the bundled font.

Not read: `FONT_REGULAR_SUB_FAMILY` and `FONT_BOLD_SUB_FAMILY` (another weight than regular and bold),
`SECONDARY_FONT_FAMILY` (the font for characters the first one lacks) and `CHARACTER_VARIANTS`.
