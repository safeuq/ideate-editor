# IntelliJ's look: Islands Dark editor and Project tree

Reference values for `client/` (used by `compose/src/commonMain/kotlin/io/github/safeuq/ideate/client/ui/IslandsDark.kt` and `EditorView.kt`). Researched 2026-11-15. The client takes editor text colors from the backend's color scheme at run time; the tables below are for the chrome around it and for checking.


Legend: **Seen** = read in an installed file or in source at tag `idea/263.7307.200`. **Inferred** = computed from Seen code/values, or not readable without running the IDE.
All lengths are logical px (dp). On Retina (scale 2) multiply by 2 for device px.
Install root: `IDE=<IntelliJ IDEA.app>/Contents`. GH = github.com/JetBrains/intellij-community at tag `idea/263.7307.200`.
Values were read from the installed IDE's jars and from the IntelliJ Community sources at the tag above.

Things I could NOT read (user config is off limits) and that change numbers; confirm with the user:
1. Editor line spacing (default 1.2, `FontPreferences.DEFAULT_LINE_SPACING`). The user may have changed it.
2. Compact mode (IntelliJ's default is off). The user's IntelliJ runs in compact mode (`UI_DENSITY = COMPACT`, seen 2026-11-17), and so does Ideate by default. Both densities are in section 11; values below marked "compact" are the same pairs.
3. Whether line numbers / folding outline / git change markers / breadcrumbs are shown (assumed default: line numbers on, folding outline on, gutter icons on, left free painters (git markers) shown in a git project).

---------------------------------------------------------------------

## 0. How the theme resolves (Seen)

| Layer | File | Notes |
|---|---|---|
| LaF "Islands Dark" | `$IDE/lib/intellij.platform.resources.jar` `themes/islands/ManyIslandsDark.theme.json`; registered in `lib/intellij.platform.ide.impl.jar` plugin xml: `<themeProvider id="Islands Dark" path="/themes/islands/ManyIslandsDark.theme.json" targetUi="islands"/>` | `"parentTheme": "ExperimentalDark"`, `"editorScheme": "Islands Dark"`, `ui.Islands = 1` (many-islands mode on) |
| parent LaF | same jar `themes/expUI/expUI_dark.theme.json` (id ExperimentalDark) then `themes/darcula.theme.json` | provides keys the child does not override |
| color names | `colors` map in ManyIslandsDark.theme.json (gray-10..160, blue-.., etc.) and aliases such as `layer-0-bg` | resolved values in tables below |
| `ui."*"` wildcard | ManyIslandsDark.theme.json `ui["*"]` | rewrites EVERY existing key ending in `.background`, `.foreground`, `.selectionBackground`, `.selectionInactiveBackground`, `.hoverBackground`, `.infoForeground` ... (GH `platform/platform-impl/src/com/intellij/ide/ui/UITheme.kt` `applyTheme`: for key `*.x` all keys ending `.x` are overwritten, specific keys later in the file win). This is why `Tree.background` is NOT Darcula's `#3C3F41` |
| Editor scheme "Islands Dark" | `lib/intellij.platform.resources.jar` `themes/islands/IslandSchemeDark.xml` (registered `lib/intellij.platform.projectModel.impl.jar` `<bundledColorScheme id="Islands Dark" path="/themes/islands/IslandSchemeDark.xml"/>`) | `parent_scheme="Darcula"` |
| parent scheme "Darcula" | `lib/intellij.platform.resources.jar` `DefaultColorSchemesManager.xml` (second `<scheme name="Darcula" ... default_scheme="true">`, line 1562 on) | **Darcula does NOT inherit "Default"**: schemes with `default_scheme="true"` get `parentScheme = null` (GH `platform/editor-ui-ex/src/com/intellij/openapi/editor/colors/impl/AbstractColorsScheme.java` `readScheme`: `if (!isDefault) parentScheme = ...`). So the chain is Islands Dark -> Darcula only; the light-ish `Default` values (e.g. `INSTANCE_FIELD_ATTRIBUTES 660e7a`) are never used |
| attribute lookup rule | GH `.../colors/impl/EditorColorsSchemeImpl.java getAttributes` + `AbstractColorsScheme.getFallbackAttributes` | own scheme, then Darcula; entry with empty `<value>` = "inherit"; if no entry: follow `TextAttributesKey` fallback key (`DefaultLanguageHighlighterColors`, `JavaHighlightingColors` in GH `platform/core-api/.../DefaultLanguageHighlighterColors.java`, `java/java-frontback-psi-impl/.../JavaHighlightingColors.java`) |

Editor `FONT_TYPE`: 0 plain, 1 bold, 2 italic, 3 bold italic. Editor `EFFECT_TYPE` (GH `AttributesFlyweight.toEffectType`): 0 BOXED, 1 LINE_UNDERSCORE, 2 WAVE_UNDERSCORE, 3 STRIKEOUT, 4 BOLD_LINE_UNDERSCORE, 5 BOLD_DOTTED_LINE.

## 1. Fonts (Seen)

All inside the bundled JBR: `$IDE/jbr/Contents/Home/lib/fonts/`
| Use | File | Metrics (Seen, parsed from head/hhea/OS2) |
|---|---|---|
| Editor regular | `JetBrainsMono-Regular.ttf` | unitsPerEm 1000, ascent 1020, descent 300, lineGap 0, advance 600 (monospace, 0.6 em) |
| Editor bold (`FONT_TYPE` 1) | `JetBrainsMono-Bold.ttf` | |
| Editor italic (`FONT_TYPE` 2) | `JetBrainsMono-Italic.ttf` | JetBrains Mono has a true italic |
| Editor bold italic (3) | `JetBrainsMono-BoldItalic.ttf` | |
| other weights present | Thin, ExtraLight, Light, Medium, SemiBold, ExtraBold (+Italic each) | not used by the scheme |
| UI regular | `Inter-Regular.otf` | unitsPerEm 2816, ascent 2728, descent 680, lineGap 0 (0.969 / 0.241 em) |
| UI semibold | `Inter-SemiBold.otf` | used for "bold" UI text; there is no Inter Bold/Medium file |
| UI italic | `Inter-Italic.otf`, `Inter-SemiBoldItalic.otf` | |

Editor font size 12 -> char advance = 0.6 * 12 = **7.2 px** (fractional; fractional metrics are ON on macOS, see section 7). Line number font = editor font size + `editor.gutter.linenumber.font.size.delta` (default -1, `intellij.platform.ide.impl.xml` advancedSetting) = **11** -> advance 6.6 px.
Ligatures: **off** by default (`FontPreferencesImpl.myUseLigatures = false`, `AppEditorFontOptions.USE_LIGATURES = false`). Default family is JetBrains Mono; default size would be 13, user has 12 (GH `FontPreferences.java`).

## 2. Editor

### 2.1 Colors (Islands Dark scheme resolved through Darcula)

| Item | Value | Key | Source |
|---|---|---|---|
| Editor background | `#191A1C` | `TEXT` attr BACKGROUND (= `layer-0-bg`) | Seen `IslandSchemeDark.xml` |
| Default foreground | `#BCBEC4` | `TEXT` attr FOREGROUND; `DEFAULT_IDENTIFIER` also `#BCBEC4` | Seen |
| Caret color | `#CED0D6` | `CARET_COLOR` | Seen |
| Caret width | **2 px** logical (4 device px), bar caret, blinking | registry `editor.caret.width=2` (GH `platform/util/resources/misc/registry.properties`), `EditorCaretPainter` uses `JBUIScale.scale(settings.getLineCursorWidth()) * editor scale` | Seen |
| Caret height | = font metrics height (17 px at JBM 12), centered in the line, i.e. 2 px shorter than the 21 px line at top and bottom (full-line-height caret is off by default) | `EditorView.createNewMetrics` (caretHeight = lineHeight + topOverhang + bottomOverhang) | Inferred (arithmetic in 2.3) |
| Caret row background | `#1F2024` (spans full width, also painted across the gutter) | `CARET_ROW_COLOR`; `EditorGutterComponentImpl.getCaretRowColor/paintBackground` | Seen |
| Selection background (focused) | `#214283` | `SELECTION_BACKGROUND` (Darcula; Islands does not override) | Seen `DefaultColorSchemesManager.xml` |
| Selection background (inactive editor) | `#4C4F56` | `SELECTION_BACKGROUND_INACTIVE` (Darcula) | Seen |
| Selection foreground | none (text keeps its own colors) | `SELECTION_FOREGROUND` empty | Seen |
| Line number | `#4B5059` | `LINE_NUMBERS_COLOR` | Seen |
| Current line number (caret line) | `#A1A3AB` | `LINE_NUMBER_ON_CARET_ROW_COLOR` | Seen |
| Gutter background | = editor background `#191A1C` | New UI uses `EDITOR_GUTTER_BACKGROUND`; Islands sets it empty -> null -> `editor.getBackgroundColor()` (GH `EditorGutterColor.getEditorGutterBackgroundColor`). Darcula `GUTTER_BACKGROUND 313335` is NOT used in New UI | Seen |
| Gutter / editor separator | 1 px vertical line at x = gutterWidth - 3 (+1 on Retina), color `INDENT_GUIDE_COLOR` `#323438`; the last 3 px of the gutter are editor background | `EditorGutterComponentImpl.paint` (`isNewUI` branch), `getWhitespaceSeparatorOffset` = width - 3 | Seen (very low contrast, verify against a screenshot) |
| Indent guide | `#323438`, 1 px solid vertical line at the indent column start, moved 2 px left (`EditorPainter.getIndentGuideShift` = −round(5 × fontSize / 13) / 2); selected (caret on that column inside the block) `#4E5157` | `INDENT_GUIDE`, `SELECTED_INDENT_GUIDE`; `IndentGuideRenderer`, `IndentsModelImpl.getCaretIndentGuide` (Community source 263.7307.200) | Seen |
| Right margin line | `#323438` | `RIGHT_MARGIN_COLOR` | Seen |
| Whitespace symbols | `#6F737A` | `WHITESPACES` | Seen |
| Matched brace | background `#43454A`, bold | `MATCHED_BRACE_ATTRIBUTES` | Seen |
| Folded text | fg `#868991`, bg `#393B40`; border `#2B2D30` | `FOLDED_TEXT_ATTRIBUTES`, `FOLDED_TEXT_BORDER_COLOR` | Seen |
| Identifier under caret | bg `#373B39` | `IDENTIFIER_UNDER_CARET_ATTRIBUTES` | Seen |
| Search result | bg `#2D543F` | `SEARCH_RESULT_ATTRIBUTES` | Seen |
| Scrollbar (Mac overlay) | thumb `#FFFFFF26`, hover `#FFFFFF4D` | `ScrollBar.Mac.thumbColor` | Seen |
| VCS gutter stripes | added `#549159`, modified `#375FAD`, deleted `#868A91` | `ADDED_LINES_COLOR`, `MODIFIED_LINES_COLOR`, `DELETED_LINES_COLOR` | Seen |
| File status text (project tree + tabs) | modified `#70AEFF`, added `#73BD79`, unknown/untracked `#E88F89`, ignored `#D69A6B`, deleted `#6F737A`, merged `#CF84CF`, conflict `#DE6A66`, renamed `#70AEFF` | `FILESTATUS_*` | Seen |

### 2.2 Text attributes, Java, fully resolved

Columns: foreground / background / font style / effect (type + color). "inherits" = no own foreground, uses `#BCBEC4`. The last column shows the scheme and fallback chain that supplied the value (all Seen: resolved against the scheme XML plus the key fallback map from the GH sources).

| Item | Key | Foreground | Background | Font | Effect | Resolved via |
|---|---|---|---|---|---|---|
| Keyword | `JAVA_KEYWORD` | #CF8E6D |  | plain |  | Islands Dark via JAVA_KEYWORD>DEFAULT_KEYWORD |
| String | `JAVA_STRING` | #6AAB73 |  | plain |  | Islands Dark via JAVA_STRING>DEFAULT_STRING |
| Number | `JAVA_NUMBER` | #2AACB8 |  | plain |  | Islands Dark via JAVA_NUMBER>DEFAULT_NUMBER |
| Line comment | `JAVA_LINE_COMMENT` | #7A7E85 |  | plain |  | Islands Dark via JAVA_LINE_COMMENT>DEFAULT_LINE_COMMENT |
| Block comment | `JAVA_BLOCK_COMMENT` | #7A7E85 |  | plain |  | Islands Dark via JAVA_BLOCK_COMMENT>DEFAULT_BLOCK_COMMENT |
| Doc comment | `JAVA_DOC_COMMENT` | #5F826B |  | italic |  | Islands Dark via JAVA_DOC_COMMENT>DEFAULT_DOC_COMMENT |
| Doc tag (@param) | `JAVA_DOC_TAG` | #67A37C |  | plain | LINE_UNDERSCORE (no color: not drawn) | Islands Dark via JAVA_DOC_TAG>DEFAULT_DOC_COMMENT_TAG |
| Doc tag value | `DOC_COMMENT_TAG_VALUE` | #ABADB3 |  | plain |  | Islands Dark via DOC_COMMENT_TAG_VALUE>DEFAULT_DOC_COMMENT_TAG_VALUE |
| Doc markup (<p>) | `JAVA_DOC_MARKUP` | #68A67E |  | plain |  | Islands Dark via JAVA_DOC_MARKUP>DEFAULT_DOC_MARKUP |
| Valid string escape | `JAVA_VALID_STRING_ESCAPE` | #CF8E6D |  | plain |  | Islands Dark via JAVA_VALID_STRING_ESCAPE>DEFAULT_VALID_STRING_ESCAPE |
| Invalid string escape | `JAVA_INVALID_STRING_ESCAPE` | #CF8E6D |  | plain | WAVE_UNDERSCORE #FA6675 | Islands Dark via JAVA_INVALID_STRING_ESCAPE>DEFAULT_INVALID_STRING_ESCAPE |
| Operator | `JAVA_OPERATION_SIGN` | #BCBEC4 |  | plain |  | Islands Dark via JAVA_OPERATION_SIGN>DEFAULT_OPERATION_SIGN |
| Parentheses | `JAVA_PARENTH` | #BCBEC4 |  | plain |  | Islands Dark via JAVA_PARENTH>DEFAULT_PARENTHS |
| Brackets | `JAVA_BRACKETS` | #BCBEC4 |  | plain |  | Islands Dark via JAVA_BRACKETS>DEFAULT_BRACKETS |
| Braces | `JAVA_BRACES` | #BCBEC4 |  | plain |  | Islands Dark via JAVA_BRACES>DEFAULT_BRACES |
| Comma | `JAVA_COMMA` | #BCBEC4 |  | plain |  | Islands Dark via JAVA_COMMA>DEFAULT_COMMA |
| Dot | `JAVA_DOT` | #BCBEC4 |  | plain |  | Islands Dark via JAVA_DOT>DEFAULT_DOT |
| Semicolon | `JAVA_SEMICOLON` | #BCBEC4 |  | plain |  | Islands Dark via JAVA_SEMICOLON>DEFAULT_SEMICOLON |
| Local variable | `LOCAL_VARIABLE_ATTRIBUTES` | #BCBEC4 |  | plain |  | Islands Dark via LOCAL_VARIABLE_ATTRIBUTES>DEFAULT_LOCAL_VARIABLE>DEFAULT_IDENTIFIER |
| Parameter | `PARAMETER_ATTRIBUTES` | #BCBEC4 |  | plain |  | Islands Dark via PARAMETER_ATTRIBUTES>DEFAULT_PARAMETER>DEFAULT_IDENTIFIER |
| Lambda parameter | `LAMBDA_PARAMETER_ATTRIBUTES` | #BCBEC4 |  | plain |  | Islands Dark via LAMBDA_PARAMETER_ATTRIBUTES>PARAMETER_ATTRIBUTES>DEFAULT_PARAMETER>DEFAULT_IDENTIFIER |
| Reassigned local | `REASSIGNED_LOCAL_VARIABLE_ATTRIBUTES` | #BCBEC4 |  | plain | LINE_UNDERSCORE #84868C | Islands Dark via REASSIGNED_LOCAL_VARIABLE_ATTRIBUTES>DEFAULT_REASSIGNED_LOCAL_VARIABLE |
| Reassigned parameter | `REASSIGNED_PARAMETER_ATTRIBUTES` | #BCBEC4 |  | plain | LINE_UNDERSCORE #84868C | Islands Dark via REASSIGNED_PARAMETER_ATTRIBUTES>DEFAULT_REASSIGNED_PARAMETER |
| Instance field | `INSTANCE_FIELD_ATTRIBUTES` | #C77DBB |  | plain |  | Islands Dark via INSTANCE_FIELD_ATTRIBUTES>DEFAULT_INSTANCE_FIELD |
| Instance final field | `INSTANCE_FINAL_FIELD_ATTRIBUTES` | #C77DBB |  | plain |  | Islands Dark via INSTANCE_FINAL_FIELD_ATTRIBUTES>INSTANCE_FIELD_ATTRIBUTES>DEFAULT_INSTANCE_FIELD |
| Static field | `STATIC_FIELD_ATTRIBUTES` | #C77DBB |  | italic |  | Islands Dark via STATIC_FIELD_ATTRIBUTES>DEFAULT_STATIC_FIELD |
| Static final field (constant) | `STATIC_FINAL_FIELD_ATTRIBUTES` | #C77DBB |  | italic |  | Islands Dark via STATIC_FINAL_FIELD_ATTRIBUTES>STATIC_FIELD_ATTRIBUTES>DEFAULT_STATIC_FIELD |
| Class name | `CLASS_NAME_ATTRIBUTES` | #BCBEC4 |  | plain |  | Islands Dark via CLASS_NAME_ATTRIBUTES>DEFAULT_CLASS_NAME>DEFAULT_IDENTIFIER |
| Interface name | `INTERFACE_NAME_ATTRIBUTES` | #BCBEC4 |  | plain |  | Islands Dark via INTERFACE_NAME_ATTRIBUTES>DEFAULT_INTERFACE_NAME>DEFAULT_IDENTIFIER |
| Enum name | `ENUM_NAME_ATTRIBUTES` | #BCBEC4 |  | plain |  | Islands Dark via ENUM_NAME_ATTRIBUTES>CLASS_NAME_ATTRIBUTES>DEFAULT_CLASS_NAME>DEFAULT_IDENTIFIER |
| Abstract class name | `ABSTRACT_CLASS_NAME_ATTRIBUTES` | #BCBEC4 |  | plain |  | Islands Dark via ABSTRACT_CLASS_NAME_ATTRIBUTES>CLASS_NAME_ATTRIBUTES>DEFAULT_CLASS_NAME>DEFAULT_IDENTIFIER |
| Type parameter | `TYPE_PARAMETER_NAME_ATTRIBUTES` | #16BAAC |  | plain |  | Islands Dark |
| Method call | `METHOD_CALL_ATTRIBUTES` | #BCBEC4 |  | plain |  | Islands Dark via METHOD_CALL_ATTRIBUTES>DEFAULT_FUNCTION_CALL>DEFAULT_IDENTIFIER |
| Static method call | `STATIC_METHOD_ATTRIBUTES` | (inherits text #BCBEC4) |  | italic |  | Darcula |
| Method declaration | `METHOD_DECLARATION_ATTRIBUTES` | #56A8F5 |  | plain |  | Islands Dark via METHOD_DECLARATION_ATTRIBUTES>DEFAULT_FUNCTION_DECLARATION |
| Constructor call | `CONSTRUCTOR_CALL_ATTRIBUTES` | #BCBEC4 |  | plain |  | Islands Dark via CONSTRUCTOR_CALL_ATTRIBUTES>DEFAULT_FUNCTION_CALL>DEFAULT_IDENTIFIER |
| Constructor declaration | `CONSTRUCTOR_DECLARATION_ATTRIBUTES` | #56A8F5 |  | plain |  | Islands Dark via CONSTRUCTOR_DECLARATION_ATTRIBUTES>DEFAULT_FUNCTION_DECLARATION |
| Annotation name | `ANNOTATION_NAME_ATTRIBUTES` | #BBB529 |  | plain | LINE_UNDERSCORE (no color: not drawn) | Darcula |
| Annotation attribute name | `ANNOTATION_ATTRIBUTE_NAME_ATTRIBUTES` | (inherits text #BCBEC4) |  | plain | LINE_UNDERSCORE (no color: not drawn) | Islands Dark |
| Default text / identifier | `TEXT` | #BCBEC4 | #191A1C | plain |  | Islands Dark |
| Error (ERRORS_ATTRIBUTES) | `ERRORS_ATTRIBUTES` | (inherits text #BCBEC4) |  | plain | WAVE_UNDERSCORE #FA6675 | Islands Dark |
| Warning (WARNING_ATTRIBUTES) | `WARNING_ATTRIBUTES` | (inherits text #BCBEC4) |  | plain | WAVE_UNDERSCORE #F2C55C | Islands Dark |
| Unused (NOT_USED_ELEMENT_ATTRIBUTES) | `NOT_USED_ELEMENT_ATTRIBUTES` | #6F737A |  | plain |  | Islands Dark |
| Matched brace | `MATCHED_BRACE_ATTRIBUTES` | (inherits text #BCBEC4) | #43454A | bold |  | Islands Dark |
| Unmatched brace | `UNMATCHED_BRACE_ATTRIBUTES` | #F75464 |  | plain |  | Islands Dark |
| Deprecated | `DEPRECATED_ATTRIBUTES` | (inherits text #BCBEC4) |  | plain | STRIKEOUT #BCBEC4 | Islands Dark |
| Bad character | `BAD_CHARACTER` | #F75464 |  | plain | WAVE_UNDERSCORE (no color: not drawn) | Islands Dark |
| TODO | `TODO_DEFAULT_ATTRIBUTES` | #8BB33D |  | italic |  | Islands Dark |
| Folded text | `FOLDED_TEXT_ATTRIBUTES` | #868991 | #393B40 | plain |  | Islands Dark |
| Identifier under caret | `IDENTIFIER_UNDER_CARET_ATTRIBUTES` | (inherits text #BCBEC4) | #373B39 | plain | LINE_UNDERSCORE (no color: not drawn) | Islands Dark |
| Write identifier under caret | `WRITE_IDENTIFIER_UNDER_CARET_ATTRIBUTES` | (inherits text #BCBEC4) | #402F33 | plain | LINE_UNDERSCORE (no color: not drawn) | Islands Dark |
| Search result | `SEARCH_RESULT_ATTRIBUTES` | (inherits text #BCBEC4) | #2D543F | plain |  | Islands Dark |

Notes on the table:
- Error and warning use `EFFECT_TYPE 2` = **WAVE_UNDERSCORE** (error `#FA6675`, warning `#F2C55C`; error stripe `#D64D5B` / `#C29E4A`). No foreground change: the text keeps its syntax color and the wave is drawn under it.
- Unused element (grey variable, `NOT_USED_ELEMENT_ATTRIBUTES`): foreground `#6F737A`, no effect (Islands Dark has no strike/underline there).
- Deprecated: `EFFECT_TYPE 3` = STRIKEOUT in `#BCBEC4`.
- `ANNOTATION_NAME_ATTRIBUTES`, `JAVA_DOC_TAG` have `EFFECT_TYPE 1` with no `EFFECT_COLOR`: nothing is drawn (effect needs a color).
- `STATIC_METHOD_ATTRIBUTES` is an explicit Darcula entry that only sets italic, so the static call is italic in the default text color (the `DEFAULT_STATIC_METHOD #57AAF7` fallback is not reached, because the explicit entry has a non-empty value). Inferred from the lookup rule.
- Parameters, locals, class names, interface names, method calls all end at `DEFAULT_IDENTIFIER #BCBEC4`. Only declarations (`#56A8F5`), fields (`#C77DBB`), constants/static fields (`#C77DBB` italic), type parameters (`#16BAAC`) and annotations (`#BBB529`) are colored. Semantic highlighting (rainbow) is off by default.
- Java class/interface/enum/record icons in the Project tree use the node icons in section 4, not text colors.

Wave painting (Inferred from GH `platform/platform-api/src/com/intellij/ui/paint/EffectPainter2D.java`, registry `ide.text.effect.new=true`): drawn from baseline y, available height = font descent of the line (6 px with the metrics in 2.3); height is capped to 3 px (`getMaxHeight`: descent <= 7 -> 3), period = 2 px zig-zag, amplitude 2 px, stroke width 0.7 px (`THIN_STROKE` when height < 6), antialiased; occupies y+3 .. y+6 below the baseline.

### 2.3 Line height (Seen code, Inferred numbers)

Rule (GH `platform/platform-impl/src/com/intellij/openapi/editor/impl/view/EditorView.java createNewMetrics/getLineHeight`; registries `editor.text.xcode.vertical.spacing=false`, `editor.text.vertical.spacing.correct.rounding=false`):

```
fontMetricsHeight = FontMetrics.getHeight()     // int: ascent + descent + leading, each rounded up by Java2D
lineHeight        = ceil(fontMetricsHeight * lineSpacing)       // lineSpacing default 1.2 (FontPreferences.DEFAULT_LINE_SPACING)
descent'          = descent + (lineHeight - fontMetricsHeight) / 2   // integer division
ascent'           = lineHeight - descent'                         // baseline = lineTop + ascent'
```
JetBrains Mono 12: ascent 1.02*12 = 12.24 -> 13, descent 0.30*12 = 3.6 -> 4, leading 0 -> fontMetricsHeight **17**.
- spacing 1.2: lineHeight = ceil(20.4) = **21**; descent' = 4 + (21-17)/2 = 6; ascent' = 15; caret height 17 (2 px margin above and below).
- spacing 1.0: lineHeight 17, ascent' 13, descent' 4.
Verify the FontMetrics rounding on a real run (JBR on macOS can differ by 1 px); the formulas are exact, the integer 17 is computed.
Text x: char i at x0 + i * 7.2 (fractional advances; do not round to ints).

### 2.4 Gutter geometry (New UI layout, logical px; GH `EditorGutterLayout.createNewUILayout` + `EditorGutterComponentImpl`)

Left to right, defaults (non-compact; compact values in parentheses come from `darcula.theme.json` `Editor.Gutter.*.compact`):

| # | Area | Width | Source |
|---|---|---|---|
| 1 | empty annotation area | 4 (compact 0) | `JBUI.CurrentTheme.Editor.Gutter.emptyAnnotationAreaWidth` default 4 |
| 2 | gap before line numbers (`gapAfterVcsMarkersWidth`) | 4 (2) | JBUI.java default 4 |
| 3 | line numbers | `max(14, ceil(stringWidth(maxLineNumber at 11 px JBM)))` -> 14 for up to 2 digits, 20 for 3 digits (6.6 px per digit), 27 for 4 digits. 14 = width of the breakpoint placeholder icon `expui/breakpoints/breakpoint.svg` (14x14) | `getInitialLineNumberWidth`, `calcLineNumbersAreaWidth` |
| 4 | gap after line numbers (`gapAfterLineNumbersWidth`) | 4 (2) | |
| 5 | left free painters (git change stripe lives here) | 10 when shown (8 + 2), else 0 | `getLeftFreePaintersAreaWidth`, `FREE_PAINTERS_LEFT_AREA_WIDTH 8` |
| 6 | icons area (breakpoints, run/override markers) | 17 (`START_ICON_AREA_WIDTH`), grows with wider icons | `myStartIconAreaWidth` |
| 7 | gap after icons (`gapAfterIconsWidth`) | 4 (2) | |
| 8 | right free painters | 0 | New UI: `myRightFreePaintersAreaReserveWidth` |
| 9 | folding area | 11 = fold icon width 9 (`expui/gutter/fold.svg`, 9x9) + 2 | `getFoldingAreaWidth` |
| 10 | extra right free painters + gap | 8 + 1 = 9 | `FREE_PAINTERS_EXTRA_RIGHT_AREA_WIDTH 8`, `areaGap(1)` |

Total (git project, markers shown) = 4+4+L+4+10+17+4+0+11+9 = **63 + L**: 77 with L=14, 83 with L=20, 90 with L=27. Without git markers (item 5 = 0): 67 + L - 4.
Line numbers are **right-aligned**: right edge x = 4 + 4 + L (left of "gap after line numbers"), font 11 px JBM plain, baseline = line top + the editor's ascent' (not the 11 px font's), color per 2.1. Text area starts at gutter width (separate component, no extra padding; the 3 px strip before the separator is inside the gutter). Fold chevron icon `expui/gutter/fold(_dark).svg` is only drawn on hover (alpha context) in New UI.
Line numbers area on a non-real editor without numbers: 14 wide.

Ideate (`EditorView`, 2026-11-19): items 1, 2, 4 and 7 follow the density (`IslandsDark.gutterEmptyAnnotationArea`,
`gutterGap`); before that the numbers started at the island's edge (items 1 and 2 left out) and items 4 and 7 were
always 4. Items 5 (no git markers yet), 8 and 10 are not drawn; the folding area is 11 + 6. Normal density, two-digit
numbers: numbers from 8, text at 64; compact: numbers from 2, text at 54. The desktop takes the density from the
newest `IntelliJIdea*/options/ui.lnf.xml`; JetBrains Client keeps its own settings and runs at normal density when
it has none, so it can show the normal gaps while the desktop IntelliJ (and Ideate) is compact.

## 3. Project tool window (Islands Dark colors resolved)

### 3.1 Colors (Seen, aliases resolved from `colors` in ManyIslandsDark.theme.json)

| Item | Value | Key / alias | Source |
|---|---|---|---|
| Tree background | `#191A1C` | `Tree.background` <- wildcard `*.background` = `tool-window-bg` = `layer-0-bg` | Seen (wildcard rule in `UITheme.kt`) |
| Tree foreground | `#D1D3D9` | `*.foreground` = `text-default` = `gray-130` | Seen |
| Selection background, tree focused | `#2A4371` | `selection-bg-active` = `blue-50` | Seen |
| Selection background, tree not focused | `#33353B` | `selection-bg-inactive` = `gray-40` (`selectionInactiveBackground`) | Seen |
| Selection foreground (focused and not) | `#D1D3D9` | `selectionForeground`/`selectionInactiveForeground` = `text-default`; `Tree.forceFocusedSelectionForeground=false` (Islands) | Seen |
| Hover background (unselected row) | `#FFFFFF10` (white, alpha 0x10 = 6.3%) | `Tree.hoverBackground` = `selection-bg-hovered`; same for inactive tree | Seen |
| Indent guides | off (`Tree.paintLines=false`); if enabled `#33353B` | `Tree.hash` = `tree-indent-guide-border` | Seen |
| Grayed text (e.g. path after module name) | `#73767C` | `SimpleTextAttributes.GRAYED_ATTRIBUTES` -> `Component.infoForeground` <- `*.infoForeground` = `text-secondary` = `gray-80` | Inferred from `NamedColorUtil.getInactiveTextColor` + wildcard |
| Disabled text | `#4C4F56` | `text-disabled` | Seen |
| Directory / module / package / excluded node text | same `#D1D3D9`, no special color, regular weight (excluded folders only change the icon to orange); VCS file status colors apply (section 2.1) | | Inferred (no special attributes found in `ProjectViewRenderer`, `NodeRenderer`) |
| Font | Inter Regular 13 (`Tree.font` = default label font; ide font size 13) | | Seen setting, Inferred mapping |
| Scrollbar | macOS overlay, same as editor | | |

### 3.2 Metrics (logical px)

| Item | Value | Source |
|---|---|---|
| Row height | **24** (compact 22) | `Tree.rowHeight` in ManyIslandsDark.theme.json (`rowHeight`, `rowHeight.compact`) |
| Tree insets (`Tree.border`) | top 4, left 12, bottom 4, right 12 (compact 2,8,2,8) | ManyIslandsDark.theme.json `Tree.border`; applied as Swing component border (Inferred; check `ProjectViewTree` does not override) |
| Indent per level | **19** = `max(controlWidth/2 = 8, Tree.leftChildIndent 7)` + `Tree.rightChildIndent 11` | GH `ClassicPainter.getRendererOffset/getLeftIndent`, `darcula.theme.json` `leftChildIndent 7`, `rightChildIndent 11` |
| Chevron (control) | 16x16 icon box; x = 12 + (depth-1)*19; vertically centered in the row; shown only for non-leaf rows; depth 1 = first visible node (project root; root is hidden, root handles shown) | `ClassicPainter.getControlOffset`, `TreeUtil.getNodeDepth` |
| Renderer origin (icon+text cell) | x = 12 + depth*19 (leaf and non-leaf; for depth d: (d-1)*19 + 19) | `ClassicPainter.getRendererOffset` |
| Node icon | 16x16, at renderer.x + `ipad.left` (2) (+/-1 from the 1 px component border, Inferred) | `SimpleColoredComponent` ipad `(1,2)`, border `empty(1)` |
| Icon-to-text gap | **2** (`JBUIScale.scale(2)`) | `SimpleColoredComponent.myIconTextGap` |
| Resulting text x for depth d | 12 + 19*d + 2 + 16 + 2 = 19*d + 32 (depth 1 -> 51, depth 2 -> 70, depth 3 -> 89) | Inferred |
| Selection / hover highlight | rounded rect from x = 12 (`HORIZONTAL_SELECTION_OFFSET`, = tree left inset) to width - 12, full row height (24); not per-indent, always the same left edge | GH `DefaultTreeUI.paint` (`borderOffset = 12`, `min(helper.getX()+12, insets.left + controlOffset)`); registry `ide.experimental.ui.tree.selection=true` |
| Selection corner | `Tree.Selection.arc = 8` (JBUI default 8, no theme override) is passed as RoundRectangle2D arcWidth/arcHeight, so corner **radius = 4**. Adjacent selected rows merge: top corners squared if the row above is selected, bottom if the row below is | `JBUI.CurrentTheme.Tree.ARC`, `RectanglePainter2D.FILL` (arc diameter), `DefaultTreeUI` lines 361-400. Inferred conclusion (radius vs diameter) |
| Chevron colors | `expui/general/chevronRight_dark.svg` / `chevronDown_dark.svg`: stroke `#B4B8BF`, 1 px, round caps, same icon when selected (`collapsedSelectedIcon` = same path) | Seen |

### 3.3 Tool window header (the "Project" title row)

| Item | Value | Source |
|---|---|---|
| Height | **41** (compact 31); 1 px of it is the bottom line when drawn | `JBUI.CurrentTheme.ToolWindow.defaultHeaderHeight` 41, `darcula.theme.json` `ToolWindow.Header.height.compact 31` |
| Background | `#191A1C` (`ToolWindow.Header.inactiveBackground` = `tool-window-bg`; New UI always uses the "inactive" color) | ManyIslandsDark.theme.json `ToolWindow.Header` |
| Bottom line | only drawn when the content is scrolled / tabbed / has a top toolbar; color `ToolWindow.Header.borderColor` = `tool-window-border` = `#26282C` | `ToolWindowHeader.paintComponent` |
| Title font | Inter Regular 13 (`ToolWindow.Header.font.size.offset = 0`, `JBFont.label()`); color `#D1D3D9` | Inferred from `JBUI.CurrentTheme.ToolWindow.headerFont`, `defaultHeaderFont` |
| Title label insets | left 12, right 16 (`ToolWindow.Header.labelLeftRightInsets` default `0,12,0,16`) | JBUI.java |
| Toolbar insets (right side actions) | left 12, right 8; component border `empty(2,0)` | JBUI.java, `ToolWindowHeader.kt` |

### 3.4 Islands (Seen)

| Item | Value | Source |
|---|---|---|
| Mode | many islands: `ui.Islands = 1` | ManyIslandsDark.theme.json |
| Window background behind islands (`MainWindow.background`, toolbar, stripes, status bar) | `#26282C` (`main-window-bg` = `layer-1-bg`) | Seen |
| Island body (tool windows, editor area) | `#191A1C` (`layer-0-bg`) | Seen |
| Island border color (`Island.borderColor`) | `#191A1C` (`tool-window-bg`); the `alt` variant `#212326` is only for the alternate look | Seen |
| Island corner | `Island.arc = 20` -> corner radius **10** (`arcSizeF = scale(arc / 2)`); compact `arc.compact = 16` -> 8 | `IslandsUICustomization.paintIslandAreaRaw` |
| Gap between islands | `Island.borderWidth = 6` (compact 4): each island leaves `borderWidth/2 = 3` px of window background on every side, so adjacent islands are 6 px apart. Component border insets: tool window `Island.ToolWindow.insets` default 3, editor `Island.Editor.insets` default 2 (not overridden in the theme) | `paintIslandAreaRaw` (`offset = borderWidth / 2`), `createToolWindowBorderPainter`, `createEditorBorderPainter`. Inferred: visual gap ~6, verify with screenshot |
| Outer gap when a stripe is hidden | `Islands.emptyGap` default 4 on the side without stripe | `configureToolWindowPane` |
| Corner fillets | the 4 corner pieces are painted in window background `#26282C` with quadratic curves of size 10 on top of the island rect, plus a border line of `Island.borderColor` with `borderArcLength = 14` (compact 10) | `paintIslandAreaRaw` |
| Inactive window | islands are dimmed with `Island.inactiveAlpha = 0.56` | ManyIslandsDark.theme.json, `islandsInactiveAlpha` |
| Island gradient | window gradient background image `images/gradientBackground-islands-dark.svg` in `lib/intellij.platform.ide.impl.jar` is only used when the islands gradient setting is on (default off for the default Islands themes: Inferred) | |
| Editor tab bar background | `#191A1C` (`EditorTabs.background` = `editor-bg`) | Seen |

## 4. Icons (Seen unless marked)

All in `$IDE/lib/intellij.platform.icons.jar`. In New UI the loader asks for old `AllIcons` paths and `PlatformIconMappings.json` (same jar) redirects to `expui/...`. In a dark theme the loader first tries `<name>_dark.svg`, then `<name>.svg`. Nodes have `_dark` for nearly all; only ~15 nodes (e.g. `folder.svg`) differ in color. Then `icons.ColorPalette` of the theme recolors: ManyIslandsDark maps SVG color `#CED0D6` -> `icon-default-stroke` = `#C3C5CB` (this changes the grey strokes/fills in `_dark` icons: folder stroke, package, text lines). Colors below are the `_dark` file values before that remap.

| Node | Jar path (dark file; light file is the same name without `_dark`) | Main colors in `_dark` | Size |
|---|---|---|---|
| Folder, `.idea` folder, plain dir | `expui/nodes/folder_dark.svg` | fill `#43454A`, stroke `#CED0D6` (-> `#C3C5CB`) | 16x16 |
| Source root (blue folder) `src/main/java` | `expui/nodes/sourceRoot_dark.svg` (mapped from `modules/sourceRoot.svg`) | fill `#25324D`, stroke `#548AF7` | 16 |
| Test root (green folder) | `expui/nodes/testRoot_dark.svg` | fill `#253627`, stroke `#57965C` | 16 |
| Resources root | `expui/nodes/resourcesRoot_dark.svg` | folder + three `#F2C55C` bars | 16 |
| Test resources root | `expui/nodes/testResourcesRoot_dark.svg` | green + `#DB5C5C`/`#F2C55C` bars | 16 |
| Excluded folder (`out`, `target`) | `expui/nodes/excludeRoot_dark.svg` (from `modules/excludeRoot.svg`) | fill `#45322B`, stroke `#C77D55` (orange-brown) | 16 |
| Generated sources root | `expui/nodes/generatedSource_dark.svg` | `#25324D`/`#3574F0` + gear | 16 |
| Package | `expui/nodes/package_dark.svg` | folder outline with dot, `#43454A` fill, `#CED0D6` outline | 16 |
| Module / project root node | `expui/nodes/module_dark.svg` (folder with small blue rounded square, bottom right: `#25324D` fill, `#548AF7` stroke); IDEA project icon `expui/nodes/ideaProject_dark.svg`; Java module `expui/nodes/moduleJava_dark.svg` (blue rounded square) | | 16. Which of the three the root row uses is Inferred (module node: `module_dark`) |
| Java class (also used for a `.java` file that declares a public class, which is what the Project tree shows) | `expui/nodes/class_dark.svg` | circle fill `#25324D`, stroke `#548AF7`, "C" glyph `#548AF7` | 16 |
| Interface | `expui/nodes/interface_dark.svg` | circle `#253627`/`#57965C`, "I" glyph | 16 |
| Enum | `expui/nodes/enum_dark.svg` | `#2F2936`/`#A571E6` | 16 |
| Record | `expui/nodes/record_dark.svg` | `#25324D`/`#548AF7` | 16 |
| Annotation | `expui/nodes/annotation_dark.svg` | `#253627`/`#57965C` | 16 |
| Abstract class | `expui/nodes/classAbstract_dark.svg` | `#25324D`/`#548AF7` + dashed | 16 |
| Java file type (when not shown as a class, e.g. outside sources) | `expui/fileTypes/java_dark.svg` | fill `#45322B`, stroke `#C77D55`, base bar `#C77D55` (a mug) | 16 |
| `.class` file | `expui/fileTypes/javaClass_dark.svg` | `#CED0D6` | 16 |
| `.iml` module file | `expui/fileTypes/ideaModule_dark.svg` (mapping: `fileTypes/ideaModule.svg -> nodes/ideaModule.svg` means this new file replaces the old `nodes/ideaModule`) | fill `#43454A`, stroke `#CED0D6` + small bar | 16 |
| XML | `expui/fileTypes/xml_dark.svg` | fill `#C77D55` (angle brackets) | 16 |
| Text / `.txt` / `.md` fallback | `expui/fileTypes/text_dark.svg` (4 lines, `#CED0D6`); markdown `expui/fileTypes/markdown_dark.svg` (`#548AF7`) | | 16 |
| `.properties` | `expui/fileTypes/properties_dark.svg` | `#CED0D6` | 16 |
| JSON / YAML | `expui/fileTypes/json_dark.svg` (`#B589EC`), `expui/fileTypes/yaml_dark.svg` | | 16 |
| Unknown file | `expui/fileTypes/unknown_dark.svg` | `#43454A`/`#CED0D6` + "?" | 16 |
| Library / JDK | `expui/nodes/library_dark.svg`, `expui/nodes/jdk_dark.svg`, `expui/nodes/libraryFolder_dark.svg` | | 16 |
| Chevron right (collapsed) | `expui/general/chevronRight_dark.svg`: `<path d="M6 11.5L9.5 8L6 4.5" stroke="#B4B8BF" stroke-linecap="round"/>` in 16x16 | | 16 |
| Chevron down (expanded) | `expui/general/chevronDown_dark.svg`: `<path d="M11.5 6.25L8 9.75L4.5 6.25" stroke="#B4B8BF" stroke-linecap="round"/>` | | 16 |
| Tree icon keys | `Tree.collapsedIcon` / `Tree.collapsedSelectedIcon` = `/expui/general/chevronRight.svg`, `Tree.expandedIcon` / `Tree.expandedSelectedIcon` = `/expui/general/chevronDown.svg` | | Seen in ManyIslandsDark/expUI_dark.theme.json |
| Gutter fold chevron | `expui/gutter/fold_dark.svg` 9x9, stroke `#6F737A` (`foldBottom_dark.svg` for the end marker) | | 9 |
| Breakpoint (gutter) | `expui/breakpoints/breakpoint.svg` 14x14 fill `#E55765` | | 14 |

Variant markers on node icons (visibility lock, final, static, test/run mark) are overlay layers drawn on top; use `expui/nodes/finalMark_dark.svg`, `staticMark_dark.svg`, `junitTestMark_dark.svg`, `runnableMark_dark.svg`, `locked_dark.svg` if needed. 

## 5. Rendering details that affect "looks identical"

| Item | Value | Source |
|---|---|---|
| Fractional metrics | ON on macOS Catalina or later (editor and IDE text): glyph advances are not rounded, so JBM 12 advance is 7.2 px, not 7 | `UISettings.getPreferredFractionalMetricsValue` (`isMacOSCatalina`), registry `*.text.fractional.metrics=Auto` | 
| Antialiasing | `UISettingsState.editorAAType/ideAAType` default SUBPIXEL; macOS has no LCD smoothing, so effectively grayscale antialiasing with gamma of Core Text/JBR. Use grayscale AA, no hinting | Seen default, Inferred effect |
| Ligatures | off | section 1 |
| Line spacing | 1.2 default; line height 21 px at JBM 12 (section 2.3) | |
| Caret | 2 px bar, blinks (default 500 ms), color `#CED0D6` | section 2.1 |
| Editor text left edge | char grid starts at gutter width; no extra text padding | section 2.4 |
| Line numbers | right aligned, 11 px, ascent shared with the editor baseline | section 2.4 |
| Tree selection | rounded 4 px radius, inset 12 px left/right, not full width | section 3.2 |
| HiDPI | all values logical, Retina doubles them; separators are `alignToInt` (1 px logical = 2 device px); gutter separator moves +1 logical px on scale > 1 | |
| Window layout | 26282C window, 191A1C islands with 10 px radius and ~6 px gaps | section 3.4 |
| Dark icons | pick `_dark.svg`, then remap `#CED0D6 -> #C3C5CB` | section 4 |
| Text colors with no key | fall back to the default foreground `#BCBEC4` (editor) / `#D1D3D9` (UI) | |
| Static, doc-comment and constant styles | italic comes from real `JetBrainsMono-Italic.ttf` (not synthesized) | section 1 |

## 6. Open items worth one screenshot check
1. Real FontMetrics height for JBM 12 on JBR macOS (expected 17 -> line height 21 at spacing 1.2).
2. ~~Whether the 1 px gutter separator line is visible in 2026.3 Islands Dark~~: yes, see section 12.
3. Whether the user's Project tree uses compact mode (row 22 vs 24) and the gutter has git markers (width +10).
4. Selection corner radius 4 vs 8 (code passes arc 8 as RoundRectangle2D arc width).
5. Icon x inside the renderer (2 or 3 px) from ipad/border.

## 7. Measured against the real JetBrains Client (2026-11-15)

Pixel measurements of the real client (263.7307.200, Islands Dark, default settings, `smoke` project without git) on the Mac. Where these differ from the sections above, these win; `IslandsDark.kt` and `EditorView.kt` use them.

| Item | Code reading above | Measured |
|---|---|---|
| Project tree row height | 24 (compact 22) | **22** |
| Tree selection | inset 12, radius 4 | inset 12, radius 4, fill `#2A4371` (focused) / `#2B4371` |
| Gutter width, 10-line file (L = 14) | 63 + L = 77 with git markers | **56** = line numbers 14 + 4 + icons 17 + 4 + folding 11 + 6; no git markers, no annotation gap before the numbers |
| Text start | right after the gutter | right after the gutter |
| Gutter icon (run triangle) | 17 px icon area | 14 px icon centred in the 17 px area |
| Editor tab | (not covered) | a pill: height 24, fill `#233657`, 1 px border `#2C4A82`, radius 6, in a 32 px row |
| Editor tab close button (added 2026-11-17, not measured) | `UISettings.showCloseButton` and `closeTabButtonOnTheRight` default true: on every tab, on the right | `expui/general/closeSmall.svg` 16 (`closeSmallHovered.svg` under the pointer) in a 20 box, 2 after the name, 4 to the pill's right edge (`EditorTabs.tabInsets.compact` right 4) |
| Line height | 21 | 21 (JetBrains Mono 12, char width 7.2) |

Open item 3 of section 6 is answered: rows are 22 and there are no git markers in a non-git project.

These measurements were most likely taken in compact mode: the row height (22) and the empty annotation area (0) match only the compact values (normal: 24 and 4), and none of them matches only a normal value. The user's IntelliJ is set to compact (2026-11-17). Section 11 uses them as compact values.


## 8. Completion popup, measured (2026-11-15)

From a screenshot of the real client's popup at 2× (`compose/src/commonMain/kotlin/io/github/safeuq/ideate/client/ui/LookupPopup.kt` uses these):

| Item | Value |
|---|---|
| Background, border | `#26282C` (`Popup.background` = `layer-1-bg`), 1 px `#33353B` (`layer-1-border`), radius 6 (arc 12) |
| Row | height 22; item text in the editor font (JetBrains Mono 12), `#BCBEC4` (`CompletionPopup.foreground`) |
| Typed letters in the item text | `#538AF9` (`CompletionPopup.matchForeground`) |
| Tail ("(String s)"), type on the right, group header, footer | `#73767C` (`text-secondary`); header and footer in Inter |
| Selection | inset 3 from the border; `#33353B` grey while the autopopup has not been navigated (SEMI_FOCUSED), `#2A4371` once it has (FOCUSED) |
| Horizontal | icon 16 at 11 from the border, item text at 32, type text ends 17 before the right border |
| Vertical | 2 between border and first row; groups ("Commands") get a 1 px separator 4 below the previous row, then a 22 high header |
| Footer tip | 12 from the left border (`Popup.Advertiser borderInsets 6,12,6,12`) |
| Position | just under the caret line; the item text starts 6.5 to the right of the typed prefix |

## 9. Folder chooser, measured (2026-11-16)

From a 2x screenshot of IntelliJ's "Open File or Project" dialog (`FileChooserDialogImpl`, Islands Dark, macOS), browsing Termux's home. Values in pt (= dp in the app). Used by the Android app's project folder picker (`compose/.../connect/FolderChooser.kt`).

| Part | Value |
|---|---|
| Dialog | 475 × 482, background `#191A1C` (same as the islands) |
| Toolbar | icons 16, one every 26, first box 21 from the left; separator `#363738`; "Hide path" link on the right, 13.5 from the edge |
| Path field | 14.5 from both sides, 68 below the dialog's top, 24 high; focused ring `#4670DA`; a drop-down (path history) at its right end |
| Tree panel | 12.5 from both sides; rows 22, indent 19 (as the Project tree); selection `#33353A`, inset 12 from both panel sides |
| Icons | `expui/nodes/folder.svg`; a folder with `.idea` gets `expui/nodes/ideaProject.svg` (folder with a small badge); toolbar `expui/nodes/homeFolder.svg`, `expui/general/refresh.svg`, `expui/actions/toggleVisibility.svg` |
| Buttons | OK `#4670DA` filled, Cancel outlined `#414349`; each 72 × 24, 12 apart, 15 from the right, 11 from the bottom |
| Browse icon in a text field (`TextFieldWithBrowseButton`) | `expui/inline/browse.svg` |

Left out in the app: Desktop, New Folder, Delete, the path history drop-down, the help button, and the drag-and-drop hint.

**Expand arrows (2026-11-17).** A folder gets ">" only when it holds folders, decided before it is expanded, so an empty folder never shows an arrow that disappears on expand. Until then every folder had an arrow until its own listing came back, which the user saw in "Select Project Folder" ("Expanding an empty dir seems to remove the > icon next to it"). The app can't read Termux's files, so one RUN_COMMAND per expanded folder runs `Termux.LIST_FOLDERS` in Termux's `sh`. For each sub-folder it prints the kind, then whether that sub-folder itself holds visible and hidden folders, then the name:

| Line | Folder | Arrow |
|---|---|---|
| `folder/00/Desktop` | no sub-folders (files only, or empty) | none |
| `folder/10/IdeaProjects` | visible sub-folders | yes |
| `project/01/IdeaHome` | an IntelliJ project (has `.idea`) whose only folder is `.idea` | only when "Show hidden files" is on |
| `folder/11/.gradle` | both | yes |

A folder the shell can't read is printed as `11`, so it keeps its arrow and the error shows when it is expanded. Once a folder's own listing is loaded, that listing decides its arrow (`hasChildFolders` in `FolderChooser.kt`); the top folder `/data/data/com.termux/files` has no parent listing and keeps its arrow until loaded. Checked on the phone over SSH: the lines above are its real output for `~` and `~/IdeaProjects`. `FolderListingTest` also runs the script with the Mac's `/bin/sh` on a temporary folder.

## 10. Connect screen: Gateway's welcome window

The connect screen copies JetBrains Gateway 2026.3's "Welcome to JetBrains Gateway" window and its project ⋮ menu,
measured on 2x screenshots (pt = dp). Code: `compose/.../connect/ConnectScreen.kt`, object `Gateway`.

Row menus (2026-11-17): a project row's ⋮ and its right-click / long-press menu (ContextMenuArea, section 13) show the same items: Open, Stop (a running Termux backend), Remove from Recent Projects, and Gateway's Collect Host and Client Logs greyed out (it needs the host's log folders zipped). An SSH host line has the gear menu's items. Rows of an unreachable host have no menu, as in Gateway.

| Part | Gateway | Ours |
|---|---|---|
| Sidebar | 224 wide; "Connections" label, rows 33 high, icon 17 in; selected row full width `#2E436E` | Same; 32 % of the width, at least 132, on a narrow screen. Rows: This phone (`expui/nodes/ssh.svg`), divider, Link (Markdown plugin's chain icon) |
| Header | Title 25 in, centred 37.5 down, divider at 63.5; New Project 133 × 27, 27.5 from the right | "Recent Termux Projects" / "Connect by Link"; New Project without the drop-down |
| Search | 44 high, `searchHistory` icon 7.5 in, text at 32 | Same; filters the rows by path |
| Host group | Bold host 25 in, centred 31 below the search divider; icons every 25.5, last centred 44.5 from the right | "This phone" with + (New Project) and Refresh; link hosts as `host:port` |
| Project row | 39 high; product icon 25 in, path in link blue at 50; status 18 after the path: "Running" green with a red stop square, or "Last active: 17 minutes ago"; ⋮ | Same, `expui/nodes/ideaProject.svg`; paths under Termux's home shortened to `~/…` |
| ⋮ menu | 237 wide, radius 8, `#2B2D30`, rows 24, text 20 in; Open With, Remove from Recent Projects, Collect Host and Client Logs | Remove from Recent Projects only |

Left out: the logo and version, All Providers, the settings gear, New Project's drop-down, Open With and log collection.

**Portrait** (window taller than wide). Gateway has no portrait layout, and the sidebar took a third of a phone's
411 dp for two entries, squeezing the paths. Upright, the sidebar becomes a tab bar at the bottom, like the main
window's tool window bar ([`mobile-layout.md`](mobile-layout.md)): 40 high, two equal tabs (icon and label), the
selected one on a 32-high `#393B40` pill with radius 6. Project rows put the status under the path (rows 48 high).
Landscape keeps the sidebar, now always 224 wide.

## 11. UI density: normal and compact (2026-11-17)

IntelliJ's Settings | Appearance | UI density has two values, `DEFAULT` and `COMPACT` (`com.intellij.ide.ui.UIDensity`). In compact mode `LafManagerImpl` copies every theme key ending in `.compact` over the key without it, e.g. `Tree.rowHeight.compact` 22 over `Tree.rowHeight` 24; a key without a `.compact` twin stays the same. The setting is saved in `<config>/options/ui.lnf.xml` as `<option name="UI_DENSITY" value="COMPACT" />`; at `DEFAULT` the option is left out.

Ideate has one setting, `IslandsDark.density`, and every size below that Ideate draws reads it. The default is compact. The desktop app reads it at start (never writes) from the newest `IntelliJIdea<version>/options/ui.lnf.xml` (macOS `~/Library/Application Support/JetBrains`, Linux `~/.config/JetBrains`, Windows `%APPDATA%\JetBrains`): option present means that value, a settings folder without the file means normal, and no IntelliJ settings means compact. `IDEATE_UI_DENSITY=normal` or `compact` overrides it. The Android app uses compact.

Key values from `darcula.theme.json` → `expUI_dark.theme.json` → `ManyIslandsDark.theme.json` (each overrides the one before), and code defaults from `JBUI.CurrentTheme` where the theme has only the compact key.

| What | Key | Normal | Compact | In Ideate (`IslandsDark` unless named) |
|---|---|---|---|---|
| Main toolbar button | `MainToolbar.Button.size` | 30,30 (code) | 26,26 | `toolbarButton` |
| Main toolbar icon | `MainToolbar.Button.iconSize` | 20 (code) | 16 | `toolbarIcon`; the project badge too (`RecentProject.Avatar.iconSize` falls back to it) |
| Main toolbar icon insets | `MainToolbar.Icon.insets` | 6,5,4,5 | 3,4,3,4 | `toolbarHeight` = button + top + bottom: 40 / 32 |
| Main toolbar font | `MainToolbar.fontSizeOffset` | 0 | -1 | `toolbarFontSize` 13 / 12 |
| Main toolbar button arc | `MainToolbar.Button.arc` | (code) | 8 | not drawn (no button background) |
| Tool window bar button | `StripeToolbar.Button.size` | 37,40 | 32,32 | `stripeButton` 40 / 32 (square, so normal takes 40) |
| Tool window bar icon | `StripeToolbar.Button.iconSize` | 20 (code) | 16 | `stripeIcon` |
| Tool window bar thickness | `ToolBar.verticalToolbarInsets` | (code 5,7) | 2,4,2,4 | `stripeThickness` = button + 8: 48 / 40 |
| Tool window header height | `ToolWindow.Header.height` | 41 (code) | 31 | `headerHeight` |
| Tool window header font | `ToolWindow.Header.fontSizeOffset` | 0 | -1 | `headerFontSize` 13 / 12 |
| Tree row | `Tree.rowHeight` | 24 | 22 (measured 22) | `treeRowHeight`; also the folder chooser |
| Tree border | `Tree.border` | 4,12,4,12 | 2,8,2,8 | `treeTopInset` 4 / 2. The sides stay 12 (`treeSideInset`): measured 12 in compact (section 7) |
| List row (completion popup) | `List.rowHeight` | 24 | 22 (measured 22) | `Lookups.rowHeight` in `LookupPopup.kt` |
| Completion footer | `CompletionPopup.Advertiser.borderInsets` | 6,12,6,12 | 2,12,2,8 | `Lookups.footerVerticalPadding`, `footerInset` (left), `footerRightInset` |
| Island gap | `Island.borderWidth` | 6 | 4 | `islandGap` |
| Island corner | `Island.arc` | 20 (radius 10) | 16 (radius 8) | `islandRadius` |
| Island border arc | `Island.borderArcLength` | 14 | 10 | not drawn |
| Gutter, empty annotation area | `Editor.Gutter.emptyAnnotationAreaWidth` | 4 (code) | 0 (measured 0) | `gutterEmptyAnnotationArea`; `EditorView.kt` still uses 0 |
| Gutter gaps after VCS markers, line numbers, icons | `Editor.Gutter.gapAfter*Width` | 4 (code) | 2 | not used: the gutter in `EditorView.kt` follows section 7's measurements |
| Editor tabs | `EditorTabs.tabInsets` | -6,8,-6,8 | -2,6,-2,4 | not used: `tabRowHeight`/`tabHeight` are measured (section 7) |
| Editor tabs font | `EditorTabs.fontSizeOffset` | 0 | -1 | not used yet |
| Component arc, button and field heights | `Component.arc`, `Button.minimumSize`, `TextField.minimumSize`, `ComboBox.minimumSize` | 8, 28 | 6, 24 | not used (connect screen sizes are Gateway's, section 10) |

Other `.compact` keys in those themes (popups, find, search everywhere, status bar, run widget, VCS log, diff, debugger tabs, title pane) are for parts Ideate doesn't draw.

Checked 2026-11-17 on the desktop against a Mac backend (snapshots with `CLIENT_SNAPSHOT`): in compact mode the main toolbar and the tool window bar both have 16 px icons, the toolbar is 32 high, tree rows 22, the header 31; with `IDEATE_UI_DENSITY=normal` the icons are 20 in both bars, the toolbar 40, rows 24, the header 41. Before this, the bar used compact sizes, the toolbar a mix (30 buttons with 16 icons), and the tree, header and islands the normal ones.

## 12. Gutter border line and sticky lines (2026-11-17)

**Gutter border line.** New UI (`EditorGutterComponentImpl.paint`, IntelliJ Community 263.7307.200): after the gutter backgrounds, a vertical line the editor's full height, 1 px wide, in the scheme's `INDENT_GUIDE` color (`EditorColors.INDENT_GUIDE_COLOR`), at `getWhitespaceSeparatorOffset()` = gutter width − 3 (+1 px when the IDE scale is above 1; on a Mac it is 1). It is not drawn on the sticky lines panel. Seen in the user's IntelliJ 2026.3 (Islands Dark, a screenshot of the `ideate-editor` window): a thin line between the line numbers and the text, past the last line. In Ideate: `EditorView`'s `drawWithContent`, x = gutter width − 3 dp, drawn over the caret row; the sticky panel covers it.

**Sticky lines.** When the start line of a class, method, … has scrolled out of view, IntelliJ pins it at the top of the editor (`StickyLinesPanel`, `VisualStickyLines`):

| Part | IntelliJ | Ideate |
|---|---|---|
| Scopes | the backend's `STICKY_LINE_MARKER` highlighters in the document markup; start offset = the name (`Big` in `public class Big {`), end offset = the closing brace | `EditorFile.stickyRanges`; `Big.java` (500 methods with nested `if`/`for`) gets 501: the class and each method, none for the `if`/`for` blocks |
| Which ones | scopes of at least 5 lines; of scopes on the same start line, one; sorted by start line (longer scope first); pinned while the start line is above the panel's next row and the end line reaches it; a scope ending under the panel pushes its line up by the overlap and ends the list | `stickyPanel()` in `StickyLines.kt`, a port of `VisualStickyLines.setYLocation`; `StickyLinesTest` |
| Limit | `EditorSettingsExternalizable.STICKY_LINES_LIMIT` 5; the panel stays under half the editor minus two lines | the same |
| A line | the editor's own painting of that line: gutter (line number, icons) and text with highlighting and indent guides | `EditorLine` for that line, without caret and selection |
| Background | `STICKY_LINES_BACKGROUND`, else the editor background; hovered: `STICKY_LINES_HOVERED_COLOR`, else `CARET_ROW_COLOR` | background as IntelliJ; no hover color yet |
| Border | 1 px under the panel in `STICKY_LINES_BORDER_COLOR`, else `RIGHT_MARGIN_COLOR`, else the background (`StickyLineShadowBorder`: `LineBorder(null, 1)`, one IntelliJ pixel, as the gutter's line) | the same colour; drawn as the gutter's line is (`EditorBorder`, a 1 dp stroke). It was a 1 dp box, 3 solid pixels on the S24+ (2.625) against the gutter line's two and a part (user report, 2026-11-20). While the panel shows, the line under the tab row is left out (user request), as the panel starts right under it |
| Shadow | under the border, `0.25 × line height` in a dark scheme (0.17 light), black alpha 32 (8 light) fading to transparent | the dark values |
| Click | caret to the scope's start offset, `scrollToCaret(RELATIVE)` | caret there, then the line is scrolled to just under the pinned lines above it; the editor takes focus once the session has the new caret |

Checked on the desktop against the Mac backend (port 5992), `Big.java`: scrolled into `method1`, `public class Big {` (line 3) and `int method1(final int value) {` (line 16) were pinned, with the border under them. Tapping the pinned `method3` line put the caret on `method3` with line 40 right under the pinned class line. Tapping the class line put line 3 at the top.

## 13. Context menus (2026-11-17)

`ContextMenuArea` in `ui/ContextMenu.kt` gives any composable IntelliJ's popup menu. When it opens:

| Trigger | Where the menu opens |
|---|---|
| Right click (desktop, Android with a mouse) | at the pointer; moved left or up when there's no room, like a desktop menu |
| Right click on a phone (smallest window side under 600 dp, Android's `sw600dp` line) | in the middle of the window, as there is little room |
| Long press with a finger (phone and tablet) | in the middle of the window |

Rows are IntelliJ's 24 dp however the menu was opened. Until 2026-11-20 a menu opened by a finger had 40 dp
rows, the tool window dropdowns always had them, and New ▸ Java Class's kinds were 32 dp; the user asked for
IntelliJ's sizes everywhere, with no extra padding for touch, now and in anything new.

Addendum (2026-12-25 IST, issue 803): whether the window is a phone's is asked of `LocalWindowInfo`, e.g. 1400 x 900. Before,
it was the size of the layout's root, which is 0 x 0 in the desktop's real window, so every right-click menu opened in
the middle of the screen. Test: `TouchMenuRowsTest`.

The gesture is watched in Compose's `Initial` pass, before the content sees it. A right click or a long press is
consumed, so it doesn't also become a tap, a drag or a text selection underneath. A long press is a touch held for
the long-press time (`viewConfiguration.longPressTimeoutMillis`) without moving past the touch slop.

Look, Islands Dark (theme keys from `darcula.theme.json` → `expUI_dark` → `ManyIslandsDark`, code defaults from
`JBUI.CurrentTheme.PopupMenu`):

| Part | Value | Key |
|---|---|---|
| Background | `#26282C` | `PopupMenu.background` = `popup-bg` |
| Border | 1 px `#33353B`, radius 8 | `Popup.borderColor` = `popup-border`, `PopupMenu.borderCornerRadius` 8 |
| Space above and below the items | 6 | `PopupMenu.borderInsets` 6,1,6,1 |
| Hovered row | a band inset 1 top and bottom and 7 from the sides, radius 4, `#2A4371` (was `#2E436E`, not measured; now the theme's, docs/ui-components.md) | `PopupMenu.Selection.outerInsets` 1,7, `.arc` 8; `*.selectionBackground` = selection-bg-active |
| Item text | 6 inside the band, after an 18 px icon column; 13 px Inter | `PopupMenu.Selection.innerInsets` 0,6 (New UI), `Menu.maxGutterIconWidth` 18 |
| Shortcut | right-aligned, `#73767C` | |
| Disabled item | `#4C4F56` (was `#777777`, Darcula's value, which Islands Dark's `*` wildcard replaces) | `MenuItem.disabledForeground` → `*.disabledForeground` = text-disabled |
| Separator | 9 high, a 1 px line in the border color, 10 from the sides | `PopupMenuSeparator.height` 9, `.withToEdge` 10 |

Submenus open in place of the menu, with a row at the top to go back. IntelliJ opens them to the side instead;
in place also works with a finger and in a centred menu. Items are plain data (`MenuItem`, `SubMenu`,
`MenuSeparator`), so they can come from the backend later. `entries` is read while the menu shows, and null shows
"Loading…".

**The editor's menu** (IntelliJ's `EditorPopupMenu`, New UI order). A right click or long press first moves the
caret to that point, unless it is inside the selection, as IntelliJ does.

| Item | In Ideate |
|---|---|
| Cut ⌘X | works: copies the selection, or the caret's whole line with its line break, then deletes it (the backend's `EditorBackSpace`) |
| Copy ⌘C | works: the selection, or the whole line with its line break, to the system clipboard and the backend's `ClipboardModel` |
| Copy / Paste Special ▸ Copy Absolute Path, Copy File Name, Copy as Plain Text | work |
| Paste ⌘V | works: the clipboard goes to the backend's `ClipboardModel`, then its `EditorPaste` runs, as in JetBrains Client (docs/edit-protocol.md, "Paste and the clipboard") |
| Copy / Paste Special ▸ Paste as Plain Text | works: the same, with `EditorPasteSimple` |
| Copy / Paste Special ▸ Paste from History… | greyed out: the backend shows the history in its own popup (the actions protocol) |
| Show Context Actions, Copy Reference, Copy as Rich Text, Column Selection Mode, Find Usages, Go To ▸, Folding ▸, Refactor ▸, Generate…, Run…, Debug…, More Run/Debug ▸, Open In ▸, Local History ▸, Git ▸, Compare with Clipboard | greyed out: they need the backend's actions (see below) |

**The editor tab's menu** (`EditorTabPopupMenu`):

| Item | In Ideate |
|---|---|
| Close ⌘W, Close Other Tabs, Close All Tabs, Close Tabs to the Left, Close Tabs to the Right | work (each tab closes as with its close button); greyed out when there is no such tab |
| Copy Absolute Path, Copy File Name | work |
| Pin Tab, Unpin Tab with a check mark, Close All but Pinned | work (`#851`, docs/plans/editor-splits.md) |
| Split Right, Split Down, Split and Move Right, Split and Move Down, Select In…, Open In ▸, Configure Editor Tabs… | greyed out: no split editors or settings in Ideate yet |

JetBrains Client probably fills these menus from the backend: the rd model has an actions protocol
(`ActionPopupSession`, `ActionPopupContent`, `ActionExecuteRequest`, …). That would bring every greyed item at
once. The menu takes its items as data, so backend items can replace the local lists.

Checked 2026-11-17 against the Mac backend (port 5992):
- **Desktop:** a right click on `greeting` (line 6) opened the menu at the pointer and moved the caret there.
  Copy put `String greeting = "just a simple greeting";` and its line break on the clipboard. A right click on
  the `Main.java` tab opened the tab menu; with one tab, the Close Other/Left/Right items are greyed. Copy File
  Name gave `Main.java`.
- **Emulator (Pixel 3a):** a long press on line 8 opened the editor menu in the middle of the screen with
  40 dp rows and moved the caret to line 8. "Copy / Paste Special" opened in place with its back row.
- **"A right click into an unfocused desktop window doesn't move the caret"** (seen while testing paste) is the
  test tool, not Ideate. The cmux-cua click arrived at (412, 132) px instead of (994, 300): its first click into a
  window that isn't in front converts the screenshot point with the Retina scale (÷ 2) instead of the
  screenshot's 1.307 (1100 ÷ 2 × 1.307 ≈ 719, where the menu opened). Ideate put both the menu and the caret at
  that wrong point (line 4, `main`), as it should for the position it got. A real click goes to the right place.
- **Labels:** on the first version, labels shared the row's free space with the gap before the shortcut, so a
  long label was cut at half the width ("Remove from Recent Pr…", seen by the UI session). Now the label takes
  the room the menu has, and the shortcut sits at the right end.

## 14. Tool window bar, tree indent and headers, measured against Gateway (2026-11-17)

The user compared Gateway (JetBrains Client) with Ideate on the same phone backend, both in compact density, both
screenshots at 2x. Measured in pixels, halved here to dp; code reading from IntelliJ 263 sources.

**Tool window bar** (`SquareStripeButton`, `SquareStripeButtonLook`). IntelliJ paints the highlight inside the
button minus the stripe's icon padding, not over the whole button:

| | IntelliJ / Gateway | Ideate before | Key |
|---|---|---|---|
| Button | 37×40, compact 32×32; no gap between buttons | 40×40 / 32×32 plus 2 on each side (36 apart) | `StripeToolbar.Button.size` |
| Highlight | button minus 5,5,5,2 (top, left, bottom, right), compact 4,5,4,3: 30×30, compact 24×24 | the whole button | `StripeToolbar.Button.leftStripeIcon.padding(.compact)` |
| Corners | arc 12, compact 8 (diameters): radius 6 / 4 | radius 6 | `Button.ToolWindow.arc` (`JBUI.CurrentTheme.Toolbar.stripeButtonArc`) |
| Colour of a shown window | `#FFFFFF29`, `#4A4A4F` on the bar | `#393B40` (hover's shade) | `ActionButton.pressedBackground` = `toolbar-bg-pressed` = `transparent-white-40` |
| Bar width | 35 in compact: the button against the window edge, then 3 to the islands | 40, buttons centred | measured |
| With names (Show Tool Window Names) | bar 59, button 57 high, 71 with two lines of text | no names | `docs/plans/tool-window-layout.md`, issue 557 |
| Separator | 1 dp `#FFFFFF21` (`#43454A` on the bar), as long as the highlight and lined up with it, 5 from the buttons on either side (an 11 gap) | `#393B40`, 20 long, 6 from the buttons | `toolbar-border`; measured |

A focused tool window's button uses `ToolWindow.Button.selectedBackground` (`toolbar-selected-bg` = blue-60)
instead; Ideate has no tool window focus yet, so every shown window gets the pressed colour, as Gateway showed.

**Tree indent** (Project and Structure share `ProjectTreeView`). From the island's left edge, in px at 2x:

| Row part | Gateway | Ideate before | Ideate now |
|---|---|---|---|
| Top-level chevron glyph | 26 | 32 | 26 |
| Second-level chevron glyph | 67 | 73 | 67 |
| Icon after the chevron | +33 | +33 | +33 |
| Text after the chevron | +71 | +69 | +71 |

So the chevron box starts at 9 dp in compact (Tree.border's 8 plus 1; normal assumed 13 = 12 + 1, not measured),
not 12, and the text is 3 dp after the icon, not 2. The per-level step (19) was right. The selection band keeps
its measured 12 dp inset (section 7).

**Tool window title.** Bold in the new UI: `ComboContentLayout` and `TabContentLayout` create the name label as
`BaseLabel(ui, ExperimentalUI.isNewUI())`, and `BaseLabel.getFont()` derives `Font.BOLD`. Drawn with Inter
SemiBold (Inter has no Bold file), at the header size (13, compact 12).

**Project avatar** (`AvatarUtils.generateColoredAvatar`, `AvatarUtils.initials`):

| Part | Value |
|---|---|
| Letters | two capitals from camel case (`MyProject` → `MP`); else the first and last word split at the first of space, comma, `-`, `_`, `.`, quotes that gives two words (`xtool-web-app` → `XA`); else the camel case letters, one for a single lower-case word (`xtool` → `X`) |
| Corners | `arcRatio` 0.4 of the size as arc diameter: radius 0.2 × size (3.2 at 16) |
| Font | JetBrains Mono SemiBold (`WEIGHT_DEMIBOLD`) at `13 * size / 20` (16 → 10, 20 → 13) |
| Colour | unchanged: `projectAvatarBrush` (theme gradients, picked like a non-local project) |

**Git status and file colours.** See docs/split-protocol.md, "Project view rows: file status and scope colour".

Not done here: the backend's own tool window list and the ⋯ button, the "Project ▾" view selector (docs/pending.md
#14, #15). The title bar and the project-colour tint are section 15.

## 15. Title bar and project gradient (2026-11-17)

The user asked for Gateway's title bar: no separate title bar, the window's buttons inside the main toolbar row.

**macOS** (`desktop/MacTitleBar.kt`), as IntelliJ's `MacToolbarFrameHeader` and Jewel's `TitleBar.MacOS.kt` do it:

| Step | Call | Value |
|---|---|---|
| Make the title bar transparent and as tall as the toolbar | `JBR.getWindowDecorations().createCustomTitleBar()`, `height =`, `setCustomTitleBar(window, bar)` | `IslandsDark.toolbarHeight`: 40, compact 32 (`CustomHeader` uses the same 40 / 32) |
| Leave the traffic lights their room | `bar.leftInset` (JBR's own figure; IntelliJ hard-codes 78 = 52 + 26) | 0 in full screen, where they are hidden |
| Drag the window, double-click to zoom | nothing: JBR does it for the title bar area | |
| Let the toolbar's controls take clicks | `bar.forceHitTest(true)` while the pointer is over one; set on every press, release, move and drag | the areas come from `TitleBarArea.control`, in window px; the mouse point is scaled by `defaultTransform` (2 on Retina) |

The JBR API comes from `intellij.libraries.jbr.jar` in the same JetBrains Client install as the protocol jars.
On another Java runtime, `JBR.isWindowDecorationsSupported()` is false and the window keeps its native title bar.
So `:desktop:run` runs the app on that install's own JetBrains Runtime (`Contents/jbr/Contents/Home` on macOS,
`jbr` on Linux and Windows; `compose.desktop.application.javaHome`), whatever JDK Gradle runs on. The user ran it
from Gradle on another JDK and still got the native title bar. A standard JDK can only put the content under a
transparent title bar (`apple.awt.fullWindowContent`, `apple.awt.transparentTitleBar`): the bar stays 28 pt with
the traffic lights at their usual place, Java's content view takes the mouse so the window can't be dragged there,
and there is no hit test for the toolbar's buttons.
The connect screen has no toolbar, so it gets an empty strip of the toolbar's height that drags the window
(`TitleBarSpacer`).

Checked on the desktop (2026-11-17): the traffic lights sit in the toolbar row; a click on "Current File" reaches
the app ("Run configurations isn't supported"). Not checked: dragging and double-click zoom (the window left the
screen when the user changed Spaces), full screen.

The user's earlier attempt in another project moved the traffic lights by hand through AppKit (`setFrameOrigin`
on `standardWindowButton:` via JNA and `AWTAccessor`) with `apple.awt.fullWindowContent` and
`apple.awt.transparentTitleBar`. It had no title bar height, no hit test and no full-screen handling. AppKit resets
hand-moved buttons on resize and full screen, and Compose content over a transparent title bar takes the drag.

**Android desktop windowing** (API 35+, `android/CaptionBar.kt`), from
[Customizable header insets](https://developer.android.com/develop/adaptive-apps/guides/support-desktop-windowing#customizable_header_insets):

| Step | Call |
|---|---|
| Draw under the caption bar; light caption buttons over the dark toolbar | `setSystemBarsAppearance(APPEARANCE_TRANSPARENT_CAPTION_BAR_BACKGROUND, … or APPEARANCE_LIGHT_CAPTION_BARS)` |
| Toolbar at least the caption bar's height; the rest of the app below it | `WindowInsets.captionBar` top; the app's padding is `safeDrawing.exclude(captionBar)` |
| Keep clear of the system's parts (window buttons, app chip) | `rootWindowInsets.getBoundingRects(Type.captionBar())`: each rect counts against the nearer window edge |
| Taps on the toolbar's controls reach the app, the rest drags the window | `Modifier.systemGestureExclusion()` as `TitleBarArea.control` |

Outside desktop windowing the caption bar is 0 and nothing changes. Checked on the API 34 emulator that the phone
layout is unchanged apart from the gradient.

Checked on Android 16 (2026-11-17, emulator `Tablet_API_36`: Pixel Tablet, `system-images;android-36;
google_apis_tablet;arm64-v8a`, port 5558). Desktop windowing on: `adb root`, `setprop
persist.wm.debug.desktop_mode_enabled true`, `settings put global enable_freeform_support 1` and
`force_resizable_activities 1`, reboot; then `adb shell wm shell desktopmode moveTaskToDesk <taskId>` (the id from
`am stack list`). Result:
- the toolbar is in the caption bar, between the system's app menu (left) and minimise, maximise, close (right),
  with light caption icons over the project gradient;
- a tap on "Current File" reaches the app ("Run configurations isn't supported in this client yet");
- a swipe from the empty part of the toolbar, (896, 178) to (1196, 378) px, moved the window by the same 300, 200.

**Project gradient** (`drawProjectGradient` in `ui/TitleBar.kt`; `IslandsGradientPainter.renderFrameGradientImage`):
painted on the window background behind the islands, so it tints the toolbar and the top of the tool window bar.

| Part | Value |
|---|---|
| Across | `main-window-bg` `#26282C` at x = 0 → the project colour blended in at 85% under the project widget's icon centre → `#26282C` 600 dp further right (`RecentProject.MainToolbarGradient.width` 600) |
| Down | fades to `#26282C` over 300 dp (`.height` 300) |
| Project colour | `RecentProject.ColorN.MainToolbarGradientStart`, same index as the avatar: `#664832`, `#5E4724`, `#45522F`, `#335661` (`smoke`), `#394773`, `#613861`, `#503D70`, `#325959`, `#365439` |
| Inactive window | IntelliJ fades it; Ideate doesn't yet |

**Addendum 2026-12-24 10:50 IST, light or dark icons (issue 632).** The window buttons were always light, so on a light
theme they were nearly invisible, and the status bar's icons followed the system's mode, so a dark theme chosen by hand
on a light system had dark icons on a dark bar. Now both follow the colour that is painted behind them (`DarkBars`,
`ui/SystemBars.kt`), judged as `ColorUtil.isDark` does:

| Window | Top (status bar, window buttons) | Bottom (navigation bar) |
|---|---|---|
| Editor, Islands themes | `MainWindow.background` | `MainWindow.background` |
| Editor, other themes | `MainToolbar.background` (Light: dark toolbar, so light icons) | `MainWindow.background` |
| Connections | `ToolWindow.background` | `ToolWindow.background` |

The project's tint isn't counted. Seen on the API 36 tablet emulator, before and after: the connections window with a
light and a dark theme and switched while open, the editor window with Light, the status bar with a dark theme on a
light system. Not seen: the editor window with Islands Light on the desktop (test only), DeX.

## 16. Toolbar dropdowns, toolbar start and selection band, measured (2026-11-17)

From the user's screenshots of Gateway and Ideate (with and without JBR's title bar), 2x pixels:

| Item | Gateway | Ideate before | Now |
|---|---|---|---|
| Project widget | a box 25 dp high (the toolbar button's 26 in compact), 10 dp before the avatar, ~8 after the chevron; `toolbar-bg-hovered` `#FFFFFF17` under the pointer | no box: the avatar right after the row's 6 dp padding | `ToolbarDropdown`: `MainToolbar.Dropdown.borderInsets` new UI 5,10,5,6, `toolbarButton` high, radius 4 (`MainToolbar.Button.arc.compact` 8), hover fill. "Current File" uses it too |
| Toolbar start, own title bar, landscape | the row under the title bar starts at the islands' left edge (71 px = the tool window bar) | 6 dp from the window edge | the project widget's box starts at the islands' left edge: `stripeThickness` in landscape, `islandGap` otherwise; after JBR's left inset when the traffic lights share the row |
| Tree selection band, left | 18 px (9 dp) inside the island, so 6 dp before the root's chevron glyph | 24 px (12 dp): no space before the chevron | 9 dp (`treeChevronInset`); the right inset stays 12 |

The traffic lights in Gateway's screenshot are spaced wider (46 px apart, ours 41): JBR spaces them by the title
bar height, so Gateway's bar may be taller than our 32 dp. The crop cut the window's top, so its height couldn't
be measured; IntelliJ's own rule is 40, compact 32 (`CustomWindowHeaderUtil.getPreferredWindowHeaderHeight`).

## 17. Resizable splits (2026-11-18)

`component/SplitPane.kt`, from IntelliJ's `Splitter`, `ThreeComponentsSplitter` and `ToolWindowPane`:

| Rule | IntelliJ | Ideate |
|---|---|---|
| Proportion | first pane ÷ (first + second), 0..1 (`Splitter.myProportion`) | same; room = the split less the island gap |
| Drag | the proportion follows the pointer along the splitter (`DividerImpl.processMouseMotionEvent`) | the first pane grows by the pointer's travel since the press |
| Least size | each pane's minimum size (`getMinProportion`) | 60 dp each; a split under 120 dp doesn't move |
| Out-of-range weight | `ToolWindowPane.normalizeWeight`: ≤ 0 → 0.33, ≥ 1 → 0.67 | same, for given and saved values |
| Mouse zone | 6 px around a 1 px divider (`ide.splitter.mouseZone`) | the island gap plus 4 dp each side (12 dp in compact), wide enough for a finger |
| Pointer | `W_RESIZE_CURSOR` side by side, `N_RESIZE_CURSOR` stacked | the same AWT cursors on the desktop; `PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW` / `TYPE_VERTICAL_DOUBLE_ARROW` on Android (`LocalResizePointers`) |
| Finger | (desktop only) | a pill 32 × 4 dp in `#9DA0A8` on the border from the moment a finger presses it until it lifts (not only once the drag passes the touch slop); the gap widens to 12 dp meanwhile (4 dp each side of the pill; was the 4 dp island gap, which the pill filled), each pane giving half so the border's centre stays put, and narrows again on release (animated) |

The pane weights (`ui/PaneWeights.kt`, IntelliJ's `WindowInfoImpl` weight 0.33 and side weight 0.5) are saved
per project next to the open editors (`OpenEditors`, `"panes": {"left": 0.28, …}`), 500 ms after the last change,
so a drag writes once.

Checked on the desktop with a throwaway two-split window: the side-by-side border dragged 204 px went from 0.33
to 0.445 (204 px of 1768 px room), the stacked one from 0.50 to 0.28; each border followed the pointer. Not
checked: the pill (needs a finger on Android, once `ClientScreen` uses the split) and the pointer shapes
(screenshots don't show the pointer).

## 18. Android system bars (2026-11-18)

The theme was `Theme.Material.NoActionBar` and the app never drew behind the system bars. On Android 14 and older
both bars were black; Android 15+ forces drawing behind them, so they showed the IDE window's grey there.

| Part | Before (API 34 emulator) | Now |
|---|---|---|
| Status and navigation bars | black `#000000` | transparent on every version (`enableEdgeToEdge` with `SystemBarStyle.dark(TRANSPARENT)`), light icons; no grey contrast overlay under 3-button navigation (`isNavigationBarContrastEnforced = false`) |
| Behind them, connect screen | `#26282C` on Android 15+ (the IDE window's colour) | the connect screen's own `#191A1C` (`ConnectApp` paints `Gateway.background` before the insets padding) |
| Behind them, IDE screen | `#26282C` | `#26282C`: the bottom tool window bar runs into the navigation bar |
| Camera cutout, phone sideways | black strip | the background fills it (`enableEdgeToEdge` lays out into short-edge cutouts); content keeps clear (`safeDrawing`) |
| Before the first frame | `Theme.Material`'s black | `Theme.Ideate`: window background and launch splash `#191A1C`, the connect screen's colour |

Measured on the API 34 emulator (1080 × 2220): status bar rows 0–65 and navigation bar rows 2154–2219 were
`#000000`; now `#191A1C` on the connect screen and `#26282C` on the IDE screen. Not checked: a cutout (the
emulator has none).

The project tint behind the status bar (ideate-editor, same day, after the layout rewrite): `ClientScreen` takes
the insets (`insets = Modifier.windowInsetsPadding(appInsets())` through `EditorApp`) and applies them inside its
background, so the window colour and `drawProjectGradient` start at the screen's top. The gradient's 300 dp fade
then runs from behind the status bar, as on macOS it runs from behind the merged title bar. The connect screen
keeps the insets on its own column; the reconnect popup centres on the whole screen.

## 19. Two windows: connections and editor (2026-11-18)

IntelliJ has a welcome frame and a project frame; Gateway has its own window and JetBrains Client's. Ideate had one
window that showed the connect screen and then the IDE screen.

| | Connections window | Editor window |
|---|---|---|
| Content | `ConnectApp` (connect/ConnectController.kt) | `EditorApp` |
| Desktop size | 800 × 650 dp, `FlatWelcomeFrame`'s default (`MAX_DEFAULT_WIDTH` 800, `DEFAULT_HEIGHT` 650) | 1200 × 800 dp, as before |
| Title bar | an empty strip, then a 1 dp line in `WelcomeScreen.separatorColor` (`Gateway.divider`) | the main toolbar |
| Closing it | quits (desktop); ends the session and the app's task (Android) | leaves the session; the backend keeps running |

- **Desktop** (`Main.kt`): one window at a time. The connections window shows while there is no session, the editor
  window while there is one. One controller holds one session, so the connections window has nothing to do
  meanwhile.
- **Android** (`MainActivity`, `EditorActivity`): `MainActivity` starts `EditorActivity` when a session opens, and
  `EditorActivity` finishes when it ends.
  - On a phone both are in one task: the editor covers the connect screen, and Back leaves the session.
  - Under desktop windowing (`isInMultiWindowMode`) the editor starts with `FLAG_ACTIVITY_NEW_TASK |
    FLAG_ACTIVITY_MULTIPLE_TASK`, so it is a second window. Both stay open; closing the editor's window leaves the
    session (`onDestroy` while finishing).
  - The controller, fonts and icons are shared through `IdeateProcess`. A dropped connection is retried while
    either activity is started.
- **Checked:**
  - Desktop: connections window 800 × 650 with the divider; a join link opens only the 1200 × 800 editor window;
    its close button brings the connections window back.
  - Phone emulator (Android 14): editor on top in the same task; Back returns; a History tap opens it again.
  - Tablet emulator (Android 16, desktop windowing): two tasks, two windows; the editor's X leaves the session.
- **Not checked:** split-screen (also `isInMultiWindowMode`, so the editor also starts as its own task there), and
  the system recreating `EditorActivity` after the process ended (it goes back to `MainActivity`).

## 20. Text effects in the editor (2026-11-18)

Underlines, waves, strikeouts and boxes are ported from IntelliJ's painter, not approximated: `ui/EditorEffects.kt`
follows `EffectPainter2D` (IC `platform/platform-api/src/com/intellij/ui/paint`) as `EditorPainter.paintTextEffect`
calls it, with the default registry values `ide.text.effect.new`, `ide.text.effect.new.metrics` and
`ide.text.effect.new.scale`, all `true`.

- **Inputs.** The baseline `y`, the room under it (`EditorView.getDescent()`, 5 px for JetBrains Mono 12 at line
  spacing 1.2), the font's line metrics and the screen scale. JetBrains Mono's tables: `underlinePosition` -155,
  `underlineThickness` 50, `yStrikeoutPosition` 320, `yStrikeoutSize` 50 of 1000 units per em.
- **Thickness.** `factor × max(font's underline thickness, fontSize / 13)`, moved onto a whole device pixel
  (`PaintUtil.alignToInt`): down, except the wave on a HiDPI screen, which goes up. Factors: line 1, bold line 2,
  dotted 2, wave 3.
- **Offset under the baseline.** The font's underline offset (1.86 at size 12), on a device pixel the same way, and
  never so low that the effect leaves the line.

| Effect | JetBrains Mono 12, 2x screen | 1x screen | Before (Ideate) |
|---|---|---|---|
| `LINE_UNDERSCORE` | 0.5 thick, 1.5 under the baseline | 1 thick at 1 | 1 thick, centred 1.5 under |
| `BOLD_LINE_UNDERSCORE` | 1.5 thick at 1.5 | 2 thick at 1 | 2 thick, centred 1.5 under |
| `BOLD_DOTTED_LINE` | round dots 1.5 wide, every 3, at 1.5 | square dots 2 wide, every 4, at 1 | dashes 2 long, every 4 |
| `WAVE_UNDERSCORE` | zig-zag from 2 to 4 under the baseline, a step every 2, stroke 0.7 | from 1 to 3, a step every 2 | from 3 to 5, a step every 1 |
| `STRIKEOUT` | 0.5 thick, 3.5 above the baseline | 1 thick, 3 above | 1 thick, 3.5 above |
| `BOXED` | 1-unit frame around the whole line height (`drawSimpleBorder`) | the same | frame around the caret's height |

- The wave and the dots start at multiples of their period from the editor's left, so two ranges next to each
  other join up (IntelliJ tiles one cached image the same way).
- A wave taller than 4 units (large fonts) is drawn with curves, as in IntelliJ; at the editor's sizes it is the
  zig-zag.
- The protocol sends only these six (`IdeaEffectType`); IntelliJ's `ROUNDED_BOX`, `SEARCH_MATCH`,
  `SLIGHTLY_WIDER_BOX` and `FADED` never arrive.
- **Checked:** unit tests for the geometry at 1x and 2x (`EditorEffectsTest`); on the desktop (2x) the error,
  warning and typo waves against IntelliJ's Color Scheme preview. Not seen on screen: strikeout, dotted line and
  box (the test file showed none).
- **Not done:** IntelliJ joins a box that spans several lines into one outline; Ideate frames each line's part.

## 21. Search Everywhere popup (2026-11-19)

IntelliJ's sources (`platform/searchEverywhere/frontend/src/ui`, `JBUI.CurrentTheme.BigPopup`, `Popup.Selection`)
and ManyIslandsDark.theme.json; not measured on the real client (its popup is a window of its own that the
automation used here cannot capture).

| Part | Value | Source |
|---|---|---|
| Width | 700, less 8 on each side when the window is narrower | registry `search.everywhere.new.minimum.width` |
| Place | centred; top at a quarter of the window's height less half the popup's, not above the main toolbar; fixed once shown, so it grows downward | `SeFrontendService.calcPopupPositionAndShow` |
| Frame | `Popup.background` `#26282C`, 1 px `#33353B`, radius 8 | `PopupContainer` |
| Header | insets 2, 4, 0, 9; tabs 24 high, 12 each side; the selected one filled `#233558` with white text, radius 4 | `SearchEverywhere.Header.insets`, `BigPopup.tabInsets`, `SearchEverywhere.Tab.*` |
| Field | Ideate's `SearchTextField` undecorated, 14 each side (12 + the input insets' 2); the search-with-history icon (`AllIcons.Actions.SearchWithHistory`, magnifier with ▾), 6 to the text; a click lists the tab's earlier searches | `ComplexPopup.TextField.borderInsets`, `textFieldInputInsets`, `SePopupContentPane.addHistoryExtensionToTextField` |
| Separators | 1 px `#33353B` under the tabs and under the field | `customLineBottom` |
| Rows | 24 high (22 compact); selection band 8 in from the sides, radius 4, `#2A4371`; then 8 inside | `List.rowHeight`, `Popup.Selection.leftRightInset`, `innerInsets` |
| Row | icon 16, gap 6, name (never cut), gap 6, folder in `#73767C` shortened to row − name − 16 − location − 20 by `SETextShortener.getShortenContainerText` (`of org.junit.jupiter.api.function` → `of org....api.function`; kept whole when that room is negative), the location and its icon at the right end, cut at the row's end when nothing is left | `SeTargetItemPresentationRenderer` |
| Match | only on the selected row: the matched ranges on `#BA9752` in black | `SearchMatch.startBackground` = `search-match-bg` |
| List | at most 600 high, and at most 60% of the window | `BigPopup.maxListHeight` |
| Nothing found | "Nothing found." in `#73767C` | `SeEmptyResultInfo` |

## 22. Editor tab row: one scrolling row and the hidden-tabs list (2026-11-19)

IntelliJ's default editor tab placement is one row (`ScrollableSingleRowLayout`): tabs keep their full width and the
row scrolls sideways; JBTabsImpl scrolls the selected tab into view. When some tabs don't fully show, a ▾
(`TabListAction`, `AllIcons.Toolbar.Expand` = `expui/general/chevronDownLarge.svg`) appears at the row's right end;
in the new UI it opens a list popup (`JBTabsImpl.showListPopup`, `HiddenInfosListPopupStep`) of the hidden tabs with
their icons, a separator between those cut off on the left and those on the right. Choosing one selects it.

Ideate (`ClientScreen.EditorTabs`):
- the row scrolls with a finger, a trackpad or the wheel; names stay on one line (they wrapped before, and the last
  tab lost its ×);
- a tab counts as hidden when any part of it is outside the visible row, measured on a wrapper around each tab (the
  context menu area would otherwise be the parent and every tab would read as at 0);
- on a phone held upright, a sideways drag that starts on the tab row scrolls the tabs until they reach that end;
  only then does it switch pages (`TabRowScroll`, given to the page swiper with the drag's start point);
- the tab's icon comes from the backend, as JetBrains Client does it: `VfsModel.getFileIcon(RdFileIconParams(projectId,
  fileId, flags = 2))`, IntelliJ's `IconUtil.computeFileIcon(file, Iconable.ICON_FLAG_READ_STATUS, project)` for
  tabs (`EditorsSplitters`). Before 2026-11-19 a tab took its icon from the Project tree and fell back to the plain
  text icon for a file the tree hadn't loaded (Big.java opened from Search Everywhere). The read-only lock layer
  is dropped, like other overlays (`iconPaths`);
- not yet: the × on hover in the list, and the ⋮ after the ▾ (IntelliJ's editor tab actions). Desktop: checked
  only on the emulator; the mouse wheel on the row is untested.
Row widths (Ideate, from the renderer's rules): the name in full; the location's icon only while the name and the
folder leave room; then the folder; the location's text gets what is left and is cut at the row's end. Checked
with a copy of the xtool repo (876 files): Classes "Execu", Files "build.gradle".
History: `SearchHistoryList`, per tab, newest first, at most 50, kept while the app runs; the query is saved when the
popup closes (`SeFrontendService`). Before 2026-11-19 a long folder took the row and left the name no room (the name
had the row's weight, the folder didn't, so the folder was measured first).


## 23. Mouse pointer over the editor (2026-11-20)

| Where | IntelliJ | Ideate |
|---|---|---|
| Text area | `TEXT_CURSOR`, the I-beam (`EditorImpl`, `getDefaultCursor`) | `PointerIcon.Text` |
| Gutter (line numbers, icons) | `DEFAULT_CURSOR`, the arrow (`EditorGutterComponentImpl`) | `PointerIcon.Default` left of `gutterWidth` |
| ⌘ (Ctrl) held over a symbol | `HAND_CURSOR` | `PointerIcon.Hand` |
| Over the selection, no button down | the arrow, because the selection can be dragged | not done: Ideate has no drag and drop of the selection yet |
| Over a folded placeholder | `HAND_CURSOR` | not done: Ideate doesn't fold |

Only a mouse or trackpad shows a pointer; touch is unchanged.

## 24. Popups past the window's edge (2026-11-20)

IntelliJ's popups are their own windows (`JBPopup` on a heavyweight window), so a menu or the usages popup
opened near the window's edge goes past it and stays inside the screen. The desktop app does the same.

**First try, replaced the same day (5d3b06e):** Compose's `compose.layers.type=WINDOW` gives each popup its own
window, but in Compose 1.12.2 that window is only drawn where it overlaps the main window, because the layer's
drawing area is the main window's size (`WindowComposeSceneLayer`: `sceneBoundsInPx = windowContainer.sizeInPx`).
The user saw a menu whose part above the window was black, and in a small window the menu was cut and misplaced.

**Now:** every app popup goes through `AppPopup` and `LocalPopupHost` (`ui/component/PopupPlacement.kt`).

| Host | Where | What it does |
|---|---|---|
| `WindowLayerPopupHost` (default) | Android, tests | Compose's `Popup`, inside the window, as before |
| `WindowPopupHost` | desktop (`desktop/WindowPopupHost.kt`) | an undecorated, transparent `ComposeDialog` owned by the main window, type `POPUP` |

The desktop host:
- Measures the content against the screen's usable area (no menu bar, no Dock), not the window.
- Runs the popup's `PopupPositionProvider` with that area as `windowSize` and the anchor moved into it. So the
  providers' "keep inside the window" keeps the popup on screen, with no change to them. Example, 2x screen of
  1512 × 982 points with a 33 point menu bar, window content at (200, 100): a menu asked for at (40, 600) in the
  window gets anchor `(400 + 80, 134 + 1200)` px and `windowSize` `3024 × 1898` px.
- Closes the popup when its window loses the focus (a click on the main window or another app) and on Escape.
- Leaves a non-focusable popup (completion, usages) unfocused, so typing stays in the editor.

Using it: Context menu, tool window dropdowns, breadcrumb lists, the search history list, completion and
usages. Usages and the history list go above their line when there is no room below (`PopupPlacement`);
completion goes to the side with more room and is no higher than that (`LookupPlace`). The context menu's anchor is now relative to the menu area, not the window.

Not using it (inside the window, as before): Search Everywhere and the Processes popup (placed against the
window by design), Lux dialogs' combo lists, backend popups (New ▾), the connect screen's menu.

Checked: `PopupWindowTest` opens real windows and reads the screen with `Robot`:

| Case | Popup window | Centre pixel |
|---|---|---|
| 200 dp popup above a 400 × 300 window at y 400 | y 190–390, all above the window | red, as drawn |
| 200 dp popup under a 160 × 120 window | 200 points tall, not cut to the window | red, as drawn |

A popup composed in a window's very first frame isn't tested; the test opens its popup after the window shows,
as menus open.

## 25. Full screen keeps the window's buttons (2026-11-23)

The user asked for IntelliJ's full screen on macOS: the window's buttons stay where they are, and no title bar
slides down when the pointer reaches the top of the screen. Before this change, macOS hid the buttons in full
screen and slid its own title bar down at the top edge, and section 15's table gave the buttons no room
("0 in full screen").

IntelliJ does it with two JetBrains Runtime properties, set by `MacFullScreenControlsManager` (found by
disassembling `intellij.platform.ide.impl.jar` from JetBrains Client 263.7307.200):

| Property | IntelliJ's value | Ideate's value |
|---|---|---|
| `apple.awt.newFullScreenControls` | registry key of the same name, default `true` (in `util-8.jar`'s registry properties) | `true` |
| `apple.awt.newFullScreenControls.background` | `JBColor.namedColor("MainWindow.FullScreeControl.Background", 0x7A7B80 light / 0x57595C dark)` | `0x57595C` (Islands Dark doesn't set the key) |

JBR reads them when a window enters full screen (`libawt_lwawt.dylib`: `setWindowFullScreenControls`,
`updateFullScreenButtons`), so `useMacFullScreenControls()` in `desktop/MacTitleBar.kt` sets them once from
`main`, before any window opens. IntelliJ also calls `updateFullScreenButtons` / `updateColors` on the window
delegate through Objective-C when the setting or theme changes at run time; Ideate has neither, so it doesn't.
`rememberMacTitleBar` now keeps `bar.leftInset` in full screen as well.

Checked on the Mac (2026-11-23, connect window): in full screen the close and full-screen buttons stay at the
toolbar's left; minimize is gone, as in IntelliJ, because macOS can't minimize a full-screen window.

## 26. Full screen, corrected: buttons visible at rest, on the toolbar's centre line (2026-11-24)

Section 25's version had three faults the user found: the buttons showed only on hover, minimize was missing
instead of grey, and the buttons sat above the line of the other title bar items. Each had its own cause.

| Fault | Cause | Fix |
|---|---|---|
| Buttons only on hover, no minimize | `rememberMacTitleBar` called `setCustomTitleBar` again when `fullScreen` changed. JBR's `updateCustomTitleBar` then runs `setWindowControlsHidden:NO`, which hides its full-screen `AWTButtonsView` and brings back macOS's own buttons (hover only, no minimize) | Set the title bar once per window and height, as `MacToolbarFrameHeader` does; the `fullScreen` parameter is gone |
| Circles invisible at rest | `AWTButtonsView.configureColors` reads the background as ARGB; `0x57595C` has alpha `00` | `0xFF57595C`, as IntelliJ's `JBColor.getRGB()` gives (`IslandsDark.fullScreenControlBackground`); code moved to `MacFullScreenControlsManager` (`configureEnable`, `configureColors`), IntelliJ's names |
| Buttons 2 pt high | macOS 26 lays out the title bar by the SDK the app's executable was built with (below) | Run on a `java` launcher marked as built with SDK 26 |
| Toolbar under the green button | JBR reports `leftInset` 0 in full screen | `GAP_FOR_BUTTONS` = 26 + 52 = 78 always, as `MacToolbarFrameHeader.updateBorders` |

**The 2 pt.** Measured inside both processes with a read-only probe (objc_msgSend through Java's foreign
function API: `frame` of the window's views; for IntelliJ loaded with the attach API):

| | IntelliJ (`Contents/MacOS/idea`, SDK 26.0) | Ideate on JBR's `java` (SDK 13.3) | Ideate on `java` marked SDK 26 |
|---|---|---|---|
| title bar height given to JBR | 32 | 32 | 32 |
| window: close button | 14 × 14 at (9, 9) in a 32 pt bar | 20 × 21 at (6, 5.5) in a 32 pt bar | 14 × 14 at (9, 9) |
| full screen: `AWTButtonsView` | 74 × 32 | 74 × 28 | 74 × 32 |
| full screen: close button centre from the top | 16 | 14 | 16 |

JBR places the full-screen buttons at `(titleBarHeight − h) / 2` from the top, where `h` is the height of the
view macOS put the original buttons in (`AWTWindow.updateFullScreenButtons`). With SDK 13.3 linkage macOS gives
the older 28 pt bar, so the buttons land 2 pt high; with SDK 26 it gives 32 pt and 14 pt buttons, as IntelliJ
gets. Both apps run the same JBR (25.0.4.1+1-b635.79).

`:desktop:prepareSdk26Jbr` (desktop/build.gradle.kts) builds `desktop/build/jbr-sdk26/Home`: links to every
entry of the client's JBR except `bin/java`, which is a copy re-marked with
`xcrun vtool -set-build-version macos 11.0 26.0 -replace` and signed ad hoc. `run` and the Compose packaging
tasks depend on it, and `javaHome` points there on macOS. A packaged app will need its own launcher built
with SDK 26; jpackage's launcher comes from the JDK, so it would get the old layout.

**Mistake on the way.** The first version of that task cleared its folder with Kotlin's
`File.deleteRecursively()`, which follows symbolic links to folders: on its second run it emptied `lib`, `conf`,
`include` and `legal` of the JetBrains Client's JBR (2026-11-24 00:08 IST). They were restored from a full copy
made at 00:03 the same night (`ditto`, signatures checked). The task now removes only the links it made
(`removeWithoutFollowingLinks`) and declares just `bin/java` as its output, so Gradle never cleans the folder
either.

Not changed: hot reload (`hotRun`) runs on JAVA_HOME's runtime, which has the old layout (2 pt high in full
screen).

## Addendum (2026-11-24): themes, step 1: Islands Light next to Islands Dark, and a current theme

Request (user, via the runtime session): Ideate gets a light theme that follows the OS, built the way IntelliJ builds it. This first step adds the theme model. Ideate still shows Islands Dark. Following the OS is switched on once the app chrome (`IslandsDark.kt`) reads its colours from the current theme; until then a light OS would show light Lux panels inside dark chrome.

| IntelliJ | Ideate (`ui/theme/UiTheme.kt`) |
|---|---|
| `UIThemeLookAndFeelInfo`: id, name, `isDark`, `editorSchemeId` | `UiTheme(id, name, isDark, editorSchemeId, colours)` |
| the theme's `UIManager` table | the generated `ISLANDS_DARK` / `ISLANDS_LIGHT` (`IslandsDarkUiColors.kt`, `IslandsLightUiColors.kt`) |
| `JBColor.namedColor(key, fallback)` | `ThemeKeys.color(key) ?: fallback`, which reads `LafManager.currentTheme.color(key)` |
| `LafManager.getCurrentUIThemeLookAndFeel()` | `LafManager.currentTheme` (Compose snapshot state, so what reads it redraws) |
| `LafManager.setCurrentLookAndFeel(…)` | `LafManager.setCurrentLookAndFeel(theme)` |
| `LafManagerListener` | `LafManager.addListener { theme -> … }`, which returns the function that removes it |
| `getDefaultDarkLaf()` / `getDefaultLightLaf()` | `LafManager.defaultDarkTheme` / `defaultLightTheme` |

- **Values from JetBrains Client 263.7307.200:**

  | Theme | id | `isDark` | editor scheme | `UIManager` colours | `*` suffixes |
  |---|---|---|---|---|---|
  | Islands Dark | "Islands Dark" | true | "Islands Dark" | 1,603 | 29 |
  | Islands Light | "Islands Light" | false | "Light" (not "Islands Light") | 1,708 | 29 |

  Examples in Islands Light: `Panel.background` #F7F8F9, `ActionButton.pressedBackground` #20000000, `Borders.color` #E9EAEE.
- **The dump records the theme too.** Its first line is `#theme<TAB>id<TAB>name<TAB>isDark<TAB>editorSchemeId`, read from the client's own `LafManager`, so none of these values is copied by hand. To dump another theme, set it in the client's `options/laf.xml` (`<component name="LafManager"><laf themeId="Islands Light"/></component>`) before starting the client. Generate with `java tools/ui-colors/GenerateUiColors.java <table.tsv> <Out.kt> <build> <Kotlin val name>`, e.g. `ISLANDS_LIGHT`. A fresh Islands Dark dump matched the f48390d table line for line.
- **Editor scheme:** `ClientSession` no longer names "Islands Dark". It picks `LafManager.currentTheme.editorSchemeId` from the schemes the backend sends, and again on each theme change, through a listener that is queued on the rd thread, where the schemes live.

## Addendum (2026-11-24): themes, step 2 — the chrome follows the theme and the OS

`IslandsDark` is now `Islands` (ui/theme/Islands.kt), because it serves both themes. Each chrome color is a getter that reads its `UIManager` key in `LafManager.currentTheme`, so a theme change redraws it. Every key was checked in both JetBrains Client dumps (263.7307.200):

| Islands getter | Key | Islands Dark | Islands Light |
|---|---|---|---|
| `windowBackground` | `MainWindow.background` | `#26282C` | `#E9EAEE` |
| `islandBackground` | `ToolWindow.background` | `#191A1C` | `#FFFFFF` |
| `text` | `Label.foreground` | `#D1D3D9` | `#000000` |
| `selectionBackground` | `Tree.selectionBackground` | `#2A4371` | `#D0DFFE` |
| `toolbarHover` | `ActionButton.hoverBackground` | `#17FFFFFF` | `#12000000` |
| `tabSelectedBackground` | `EditorTabs.underlinedTabBackground` | `#233558` | `#E3EBFE` |
| `tabSelectedBorder` | `EditorTabs.underlinedBorderColor` | `#2E4D89` | `#A7C5FF` |

The rest are listed in `IslandsTest`. Two dark values moved slightly, because they used to be measured from screenshots and now come from the key: the selected tab `#233657` → `#233558` and its border `#2C4A82` → `#2E4D89`. `fullScreenControlBackground` moved from `#57595C` to `#575A5C`.

The color literals outside ui/theme/ became keys as well: `SearchEverywhere.Tab.*`, `SearchMatch.startBackground`, `CompletionPopup.foreground` / `matchForeground`, `StatusBar.Widget.*`, `TextField.background`, `Component.disabledBorderColor`, `Button.focusedBorderColor` / `disabledBorderColor`, `ProgressBar.*`, `Slider.buttonColor`, `MainWindow.Tab.selectedInactiveBackground` (the connect screen's tab), and `RecentProject.ColorN.MainToolbarGradientStart` / `Avatar.Start` / `Avatar.End` (N = `abs(name.hashCode() % 9) + 1`). One literal is left: `DialogLook.outline` `#393B40`, which was measured on macOS's own window border and has no key.

Project tree scope colors (Settings | Appearance | File Colors) are resolved as JetBrains Client does (`ProjectScopeUtils.getScopeColor`). The scope's color name goes through `FileColorManager.getColor`, which maps `Orange` to `JBColor.namedColor("FileColor.Orange", …)`. Only after that does it fall back to the ARGB the backend sent. The backend uses its own dark theme, so the excluded `.gradle` row used to stay `#45322B` in Islands Light. It is now light orange.

`SyncThemeWithOs()` is IntelliJ's "Sync with OS". It sits at the top of both `IdeateWindow`s (Android and desktop) and sets `defaultDarkTheme` or `defaultLightTheme` from `isSystemInDarkTheme()`. It does this only when that window's own reading changes. On Android, the connect screen stays alive behind the editor and does not get the uiMode change until it shows again. When every composition set the window's reading, the two windows flipped the theme between dark and light every frame. The log showed "Color scheme Light ready" and "Color scheme Islands Dark ready" alternating every 16 ms.

On Android, the bar icons use `SystemBarStyle.auto` and are set again when the theme changes, because uiMode is in `configChanges` and the activity is not recreated. The launch window color is `#FFFFFF`, with `#191A1C` in `values-night`.

## 27. The traffic lights in an unfocused window follow the theme (2026-11-24)

An unfocused Ideate window showed black circles in a dark theme where IntelliJ, Firefox and other
apps show grey ones. macOS draws the window buttons for the window's appearance, and Ideate never set
one, so every window stayed light (`effectiveAppearance` = `NSAppearanceNameAqua`); light-appearance
inactive buttons are dark outlines, black on a dark title bar.

IntelliJ (JetBrains Client 263.7307.200) does two things, both read from its files:

| Where | What | Ideate |
|---|---|---|
| `bin/jetbrains_client.vmoptions` | `-Dapple.awt.application.appearance=system`: AWT's own parts follow the OS | `Main.kt` sets the same property before AWT starts |
| `ComponentUtil.decorateWindowHeader(rootPane)` (intellij.platform.util.ui.jar), called by `ProjectFrameCustomHeaderHelper` when it builds the frame and again on each UI settings change | root pane property `apple.awt.windowAppearance` = `NSAppearanceNameVibrantDark` when `StartupUiUtil.isDarkTheme`, else `NSAppearanceNameVibrantLight`; JBR's `CPlatformWindow` applies it to the NSWindow live | `MacTitleBar.kt` `decorateWindowHeader`, run again whenever `LafManager.currentTheme.isDark` changes |

Measured with a read-only probe on the NSWindow, dark OS, Islands Dark:

| | `apple.awt.windowAppearance` | `effectiveAppearance` | Unfocused buttons |
|---|---|---|---|
| Before | null | `NSAppearanceNameAqua` | black |
| After | `NSAppearanceNameVibrantDark` | `NSAppearanceNameVibrantDark` | grey, as IntelliJ |

The full-screen buttons (`MacFullScreenControlsManager`, §26) are JBR's own view with their own
colour and are not affected.

## Addendum (2026-11-24): a row's selection band scrolls with the content

IntelliJ paints a tree row's selection across the tree's width, which is the wider of the viewport
and the widest row, inset at both ends, and the viewport clips it. Ideate's band was right-anchored to
the viewport (`size.width - treeSideInset`), so the left end was cut square when scrolled but the
right end always showed a rounded corner and a gap. `drawRowBand` (SidewaysScroll.kt) now places
both ends on the content: `left = start - x`, `right = viewport + max - end - x`.

| Panel 163 dp, deep row | Left end | Right end |
|---|---|---|
| fits (no scroll) | rounded, 9 | rounded, 12 |
| not scrolled | rounded, 9 | square at the panel edge |
| scrolled 40 | square | square |
| scrolled to the end | square | rounded, 12 |

Every tree draws its rows through `ProjectTreeView`, so this covers Project, Structure, the folder
chooser and the backend dialogs' trees. A future list that scrolls sideways should call
`drawRowBand` too.

## 28. A popup without focus closes on a press outside it (2026-11-24)

After a ⌘-click on a declaration, the usages popup stayed open wherever you clicked next. On the
desktop each popup is its own borderless window (`WindowPopupHost`, §24), and it closed only when that
window lost the focus. The usages list and completion are shown with `focusable = false`, so their
window never had the focus and never lost it.

IntelliJ cancels such popups on any mouse press outside them (`AbstractPopup` built with
`setCancelOnClickOutside(true)`, closed by `IdePopupManager` on `MOUSE_PRESSED`). `WindowPopupHost`
now does the same for a popup that doesn't take the focus: an AWT listener on mouse presses closes it
when the press is in any window it doesn't own. Focusable popups still close on focus loss.

| Press | Before | After |
|---|---|---|
| on the usages popup | stays | stays |
| elsewhere in the editor or another pane | stays | closes, and the press also reaches what was clicked, as in IntelliJ |

`PopupWindowTest.pressOutsideClosesAPopupWithoutFocus` checks both with posted events.

## Addendum (2026-11-24, 19:15 IST): the window's own background follows the theme

Dragging a desktop window's edge showed a white strip along the edge being dragged. While a window
grows, AWT fills the newly uncovered area with the window's own background before Compose has drawn
the new size, and AWT's default background is white.

`IdeateWindow` in `desktop/.../Main.kt` now sets `window.background` and
`window.contentPane.background` to `Islands.windowBackground` (theme key `MainWindow.background`,
the colour behind the islands). It is set in a `SideEffect` that reads the colour during
composition, so it is applied again when the theme changes (`SyncThemeWithOs`), for both the
connections window and the editor window.

Checked: the app started from Gradle with the change, and its window was resized to 1100 by 800 and
back to 700 by 500 through System Events with no exception in the log. The strip's colour during a
live drag was not looked at, because a screen capture cannot catch it.

## Addendum (2026-11-25, 23:55 IST): marks on the editor's scrollbar (error stripe)

The editor now paints IntelliJ's marks at its right edge for every highlighter that has a stripe
color. From `EditorMarkupModelImpl.kt` and `ErrorStripeMarkersModel.java` (intellij-community
master) and `HighlightInfo.getErrorStripeMarkColor`:

| What | IntelliJ | Ideate |
|---|---|---|
| Which highlighters | `getErrorStripeMarkColor(scheme) != null` (`isErrorStripeHighlighter`), not only problems | `Highlight.errorStripeColor != null` |
| Wide mark | x = `minMarkHeight` + `thinGap` (2), width `Editor.scrollBarWidth` (14) | 14 dp wide at the right edge (`ErrorStripe.SCROLLBAR_WIDTH`) |
| Thin mark (`isThinErrorStripeMark`) | x = 0, width `minMarkHeight` | 2 dp wide, left of a 2 dp gap |
| Least height | `DaemonCodeAnalyzerSettings.errorStripeMarkMinHeight` = 2 | `ErrorStripe.MIN_MARK_HEIGHT` = 2 dp |
| Position | first line's top to last line's top; scaled to the track only when the text is taller than the track (`offsetsToYPositions`) | `ErrorStripe.spots` |

Where the color comes from: the backend sets it on its own highlighter but does not send it
(`HighlighterModel` has `isThinErrorStripeMark` and the text attributes key, no stripe color). So
Ideate applies `HighlightInfo.getErrorStripeMarkColor` itself: the stripe color of the
highlighter's text attributes, else the severity's attributes:

| Severity id | Scheme key (external name) |
|---|---|
| `ERROR` | `ERRORS_ATTRIBUTES` |
| `WARNING` | `WARNING_ATTRIBUTES` |
| `WEAK WARNING`, `INFO` | `INFO_ATTRIBUTES` |
| `SERVER PROBLEM` | `GENERIC_SERVER_ERROR_OR_WARNING` |

Seen live (scratch backend, Islands Dark): a yellow mark at line 5 for `Variable 'unused' is never
used`, a red one at line 6 for `Cannot resolve symbol 'Strin'`, none for the INFORMATION hint on
line 7. Before the severity rule, only the identifier under the caret had a mark.

Not done: a click on a mark (IntelliJ goes to the nearest highlighter), the hover preview, and
`HighlightInfo.suppressOnErrorStripe`, which is read but not applied. Spots are painted in layer
order instead of merged first; the result differs only for see-through colors.

## Addendum (2026-11-26, 00:05 IST): a problem's text when the pointer rests on it

In the editor, a mouse pointer resting 500 ms (`EditorSettingsExternalizable.tooltipsDelay`) on a
range that has a problem shows the problem's text in a tooltip box under that line, at the pointer's
x. The text is `HighlightInfo.toolTip` (HTML, through `htmlText`), else `description`. Code:
`ProblemsView.problemAt` (`session/ProblemsView.kt`), `hovered` / `hoverShown` in
`ui/EditorView.kt`, the box is `TooltipPanel` (`ui/component/HelpTooltip.kt`).

Seen live: the pointer on `Strin` shows `Cannot resolve symbol 'Strin'`, 10 dp under the line's
bottom edge at the pointer's x (window point 510, 185 for a pointer at 510, 175).

Differences from IntelliJ, still open. IntelliJ's hover (`EditorMouseHoverPopupManager`) is a
larger popup: every problem at the offset, most severe first, a row with the first quick fix and
"More actions…", and the documentation of the symbol below. Ideate shows one problem's text (the
most severe) in the small tooltip box, with no actions. The look of IntelliJ's popup was not
compared side by side. Touch has no hover, so nothing shows on a phone.

## Addendum (2026-11-26, 00:05 IST): a click on a scrollbar mark

As `EditorMarkupModelImpl.doClick`: a click in the marks' strip moves the caret to the start of the
nearest mark's highlighter and centres that line.

| IntelliJ | Ideate |
|---|---|
| `getThickness()` = `SCROLLBAR_WIDTH + thinGap + getMinMarkHeight()` | `ErrorStripe.THICKNESS` = 14 + 2 + 2 = 18 dp from the editor's right edge |
| `addNearestHighlighters`: marks with `y` between `top - 2 × minMarkHeight` and `bottom + 2 × minMarkHeight` | `ErrorStripe.nearest(spots, y, minMarkHeight)`, same bounds (4 dp each way) |
| `getNearestRangeHighlighter`: of those, the one whose top is closest to `y` | the same; of marks equally close, the one painted last (on top) |
| `caretModel.moveToOffset(marker.startOffset)`, `scrollToCaret(ScrollType.CENTER)` | `moveTo(mark.offset)`, then `listState.scrollToItem(line - lines in view / 2)` |
| no mark near: nothing (the scrollbar handles the click) | no mark near: the tap moves the caret as anywhere else in the text (Ideate has no scrollbar there) |

`ErrorStripeSpot` now carries `offset`, its highlighter's start. The code is in the tap handler of
`ui/EditorView.kt` (`onTap`), with the spots from the local `errorStripeSpots`, which the drawing
uses too.

The tie rule differs from IntelliJ on purpose: IntelliJ takes whichever of two equally close
highlighters its hash set yields first. Seen live before the rule: a click on the red mark of
`Strin broken = null;` put the caret on `broken` (100:9), the unused-field warning under the red
mark, not on the error.

Checked live (120-line `Tall.java`, an unresolved type on line 100, a warning on every field):

| Click at | Result |
|---|---|
| a yellow mark near the top (window point 1158, 180 dp) | caret 21:7 on `field21`, line 21 in the middle of the view |
| the red mark (1158, 644 dp) | caret 100:3 on `Strin`, lines 84 to 117 in view |

Not done: the preview that shows when the pointer rests on a mark, and the mark's tooltip.

## Addendum (2026-11-26): submenus open to the side in a window

Built from the main menu plan's addendum of 2026-11-26, 11:20 IST (`docs/plans/main-menu.md`).

| Case | Where the submenu goes | Example (screen points) |
|---|---|---|
| A window, room on the right | right of the parent minus 2 (`WizardPopup.STEP_X_PADDING`), top 6 above the row (`Menus.verticalInset`) so its first row is level with the row | parent at x 608, width 237: submenu at x 843; Refactor row at y 475: submenu at y 469 |
| A window, no room on the right | left of the parent plus 2 | parent at x 1198: submenu (width 323) at x 877 |
| A phone (smallest side under 600 dp) or a long press | in place, with the back row, as before | |

- `Menu(cascade = true)` opens the submenu as a second `Menu` in an `AppPopup`, placed by
  `SubmenuPosition` (in `Menu.kt`), which keeps it on screen with the existing `keep` helper.
  `ContextMenu` passes `cascade = !centered`; `DropDownMenu` (main menu button, run selector)
  passes the same phone test.
- 250 ms of hover on a submenu row opens it (`ListPopupImpl`'s timer); a click opens it at once.
  250 ms on a plain row closes it. One submenu per menu; the row that opened it stays selected.
- Choosing an item closes every level. Escape in the submenu, or a click on its parent, closes the
  submenu only; a click anywhere else closes all of them.
- Found: on the desktop each popup is its own window owned by the main window, and its anchor was
  measured from the main window. A popup opened inside a popup was therefore placed wrongly, and
  when it took the focus its parent closed. `WindowPopupHost` now gives the popups inside a popup a
  host owned by that popup's window (anchor measured from there), with the chain of parent popups:
  losing the focus to a parent closes only the submenu, losing it anywhere else closes the parents
  too, and a submenu that closes hands the focus back to its parent.
- Found: the agent tools listed only windows owned directly by the main window, so submenu windows
  were missing; `ComposeWindowInput.popupWindows` now lists every level.
- IntelliJ's "moving towards the submenu" test (`ListPopupImpl.isMovingToSubmenu`) is not built: a
  diagonal move from Refactor across Generate… into the submenu kept it open in the live check,
  because the pointer passes the other row in under 250 ms.

## Addendum (2026-11-26): tool window header tabs (Terminal, Run, Build, Problems)

The tabs after a tool window's title are ContentTabLabels. In Islands with many islands, IntelliJ
paints each one with `IslandsTabPainter.paintTab` (`IslandsUICustomization.toolWindowTabPainter`),
called by `TabContentLayout.paintComponent`. Ideate's `HeaderTab` (`ui/HeaderTabs.kt`) now does the
same for all three callers (Terminal, `BackendHeaderTabs` for Run and Build, the Problems tabs).

| Value | IntelliJ source | Normal | Compact |
| --- | --- | --- | --- |
| Pill inset from the label, each side (hOffset) | `IslandsTabPainter.getHOffsetUnscaled` | 4 | 2 |
| Pill height | label height − max(label height − 28, 8) (compact 24, 4) | 41 → 28 | 31 → 24 |
| Corner radius | `MainToolbar.Button.arc` 12 (compact 8), a diameter | 6 | 4 |
| Outline | `RectanglePainter2D.DRAW` | 1 | 1 |
| Label left / right inset | `ContentLabel.getPreferredSize`, new UI: `ToolWindow.HeaderTab.leftRightInsets` (0, 12) | 12 / 12 | 12 / 12 |
| Text to close icon | icon x = `size.width − 4`, so 12 − 4 | 8 | 8 |
| Close icon (16) to label end | `ICONS_GAP` 3 + 4 | 7 | 7 |
| Title to first label | `BaseLabel`: `ToolWindow.Header.labelLeftRightInsets` (0, 12, 0, 16) | 16 | 16 |

So inside the pill: 8 from its edge to the text, 8 from the text to the ×, 3 from the × to the
edge (8 at the end with no ×). Labels touch; the gap between pills is the two hOffsets (8, compact
4). Title text to the first pill edge is 16 + hOffset (20, compact 18).

Colours (`IslandsTabPainter.getColors`; "active" is `ui.window.isActive() && ui.isActive()`, the
focus is in the tool window):

| State | Fill | Border |
| --- | --- | --- |
| selected, active | `EditorTabs.underlinedTabBackground` | `EditorTabs.underlinedBorderColor` |
| selected, not active, hovered | `EditorTabs.hoverBackground` | `EditorTabs.inactiveUnderlinedTabBorderColor` |
| selected, not active | `EditorTabs.inactiveUnderlinedTabBackground` | `EditorTabs.inactiveUnderlinedTabBorderColor` |
| not selected, hovered | `EditorTabs.hoverBackground` | `EditorTabs.hoverBorderColor` (not in Islands: none) |
| not selected | `EditorTabs.regularBackground` (none) | `EditorTabs.regularBorderColor` (none) |

`ToolWindow.HeaderTab.*` colours are not used by this painter. The close icon is on every tab
whose content can be closed (`CloseContentTabAction.getAvailable` = `ContentTabLabel.canBeClosed`),
not only the selected or hovered one; it switches to the hovered icon only while the pointer is
over it (`ContentAdditionalIcon.getActive`).

What changed in Ideate:
- `Islands.headerTabHOffset`, `headerTabFullHeight`, `headerTabMinVOffset`, `headerTabRadius`,
  `headerTabTextInset`, `headerTabCloseGap`, `headerTabCloseEndInset`, `headerTitleEndInset` and
  `headerTabColors(selected, active, hovered)` hold the values above.
- `HeaderTab` takes `isActive`; it fills the hovered unselected tab, uses the inactive colours when
  the window has no focus, and always shows × when `onClose` is set.
- `ToolWindowPanel` tracks focus inside its own panel (`onFocusChanged { hasFocus }`), Compose's
  counterpart of `window.isActive()`, and passes it to `headerContent`. The title-to-tabs gap is 16
  (was 12).
- Live check (compact density, 2x): pill 24 high, 8 + 1 glyph bearing to the text, 3 from × to the
  edge, 4 between pills, about 19 from the title text to the first pill.
- Hover-while-popup-open (`isPopupOpenedForContent`) is not built: header tabs have no popup yet.

## Addendum (2026-11-29, 23:50 IST): the problem counter at the editor's corner

Seen on a real JetBrains Client 263.7307.200 (own backend on port 5997, scratch project
`problems-demo`, `Main.java` with one error, one warning and one weak warning), read through
accessibility (`cmux-cua`) and a window screenshot, and matched against
`platform/platform-impl/src/com/intellij/openapi/editor/impl/EditorMarkupModelImpl.kt` and
`EditorInspectionsActionToolbar.kt`.

- The client shows the classic look (`TrafficLightAction` with its `TrafficLightButton`), not the
  redesigned `InspectionsGroup`. The items are plain labels, the two arrows are buttons.
- Order, left to right: error, warning, weak warning (most severe first), each as icon and count,
  then Previous Highlighted Error (chevron up) and Next Highlighted Error (chevron down).

| Part | Measured on screen (pt) | From the sources |
|---|---|---|
| Whole toolbar | flush with the editor's top right corner, over the text | `JBScrollPane.setStatusComponent`; `toolbar.setBorder(JBUI.Borders.empty(2))` |
| One item (icon, gap, one digit) | 22 wide, 18 high | icon, `iconTextGap` 1, label font 2 smaller than the default |
| Step from item to item | 28, so 6 between items | `INTER_GROUP_OFFSET = 6` |
| Before the first and after the last item | 5 | `LEFT_RIGHT_INDENT = 5`; the button's insets are 2, 2, 2, 0 while the arrows show |
| Button height | 22 | `statusIconSize` 18 plus insets 2 and 2 |
| Previous arrow | 21 wide, 22 high | 18 plus insets 1 left, 2 right (`ToolbarActionButton.getInsets`) |
| Next arrow | 20 wide, 22 high | 18 plus insets 1 and 1 |
| Arrow icons | | `expui/general/chevronUp.svg`, `expui/general/chevronDown.svg` (`FindAndShowPrevMatchesSmall`, `FindAndShowNextMatchesSmall`) |
| Count colour | | `ActionButton.iconTextForeground`, default the context help grey (`ICON_TEXT_COLOR`) |
| While the analysis runs | | the items at half opacity (`TRANSLUCENT_STATE`) |

Behaviour checked live on the real client:

- A click on the items opened the Problems tool window on its File tab; a second click closed it
  (`TrafficLightAction.actionPerformed` → `toggleProblemsView`).
- With the pointer on the items, a rounded grey background shows behind the items only, not behind
  the arrows (`EditorToolbarButtonLook`).
- A click sent in the background (without bringing the window to the front) does nothing in the
  Swing client; the click has to be a foreground one.

Not checked on the real client: the hover popup (`TrafficLightPopup`), the single-icon states (no
problems, analysing, paused, off) and the arrows' effect.

What Ideate draws (`ui/InspectionsWidget.kt`, used in `EditorIsland` in `ui/ClientScreen.kt`):
the same parts with the numbers above, the item icon at 14 dp (22 minus the gap and one digit),
`IconButtonLook`'s hover and pressed backgrounds. Checked live against the same backend: the three
items show with their counts, a click toggles Problems on the File tab, the next arrow ran the
backend's `GotoNextError` and the caret went from 10:1 to 6:5 (the error), and the backend then
sent its own hover popup for that problem ("Cannot resolve symbol 'Strin'", "Set variable type to
'String'", "More actions…"), which Ideate drew as a backend popup.

Differences left:

- The weak warning's icon is white in Ideate and yellow in the client: the tint of an icon that
  arrives as an rd `IconModel` is still lost (already listed in pending row 44).
- The backend sends no icon paths for the error and warning severities, so both the counter and the
  Problems rows use `expui/status/error.svg` and `expui/status/warning.svg`
  (`ProblemsView.severityIconPaths`, now shared by the two).
- The single-icon states draw the icon only; IntelliJ adds "Analyzing…", "Paused" or "Off".
- No tooltip on an item and no `TrafficLightPopup` on hover.
- The backend's hover popup after the arrow was drawn near the editor's top, over the tab row, not
  under the problem's line. Its place was not looked into.

## Addendum (2026-11-30): a dialog's parts and sizes

IntelliJ's `COMPACT` dialog (Settings, Run/Debug Configurations), as Ideate's `DialogWrapper` now
draws every dialog. Top to bottom, in dp:

| Part | Size | Colour (Islands Dark) |
|---|---|---|
| Title bar | 32 high on a Mac; 40 elsewhere, 32 in compact density. Title left, 12 from the edge, regular label font | `TitlePane.background`, else the dialog's `#191A1C` |
| Line | 1 | `Separator.separatorColor` `#33353B` |
| Center panel | 12 above and below (Ideate's own number), 14 at the sides | the dialog's |
| Error text | 8 above, 12 below, 14 at the sides | `textError` |
| Line | 1 | `DialogWrapper.southPanelDivider`, else `Borders.color` `#26282C` |
| South panel | 8 above and below the buttons, 12 at the sides, buttons 12 apart | the dialog's |

Sources: `DialogWrapper.createSouthPanel` (`JBUI.Borders.empty(8, 12)` under a one pixel line),
`CustomHeader.H` = 12, `CustomWindowHeaderUtil` (`HEADER_HEIGHT_NORMAL` 40,
`HEADER_HEIGHT_COMPACT` 32). The two lines differ in colour in IntelliJ too. A modal dialog does
not close on a click outside it.

## Addendum 2026-12-04 00:32 IST: editor line metrics measured (row 156)

The 17 and 21 in section 2.3 (line 159 to 162) and open item 1 of the list at line 312 are now measured, not only
computed. JetBrains Client 263.7307.200, JetBrains Mono 12, density 2, has a line pitch of 42 px = 21 units and a
baseline 30 px = 15 units under the line's top (docs/plans/text-effect-lines.md, addenda of 2026-12-04). Java's
`FontMetrics` rounding constant, `sun.font.FontDesignMetrics.roundingUpValue`, is 0.95f in JBR 25.0.4.1 (javap of its
static initializer), so the ascent is `(int)(0.95 + 12.24)` = 13 and the descent `(int)(0.95 + 3.6)` = 4. Ideate now
works these out in `ui/EditorLineMetrics.kt` (ideate-editor, row 156) and draws the caret 17 units high, 2 under the
line's top, as line 59 says.

## Addendum (2026-12-06, 14:53 IST): a cascade submenu stays open while the pointer moves towards it (task 27)

Cascade menus (submenus beside their parent) now follow `ListPopupImpl.MyMouseMotionListener.mouseMoved` (ListPopupImpl.java:746-775). On each pointer move, the row under the pointer is selected only if it is a new row and the pointer is not moving towards the open submenu (`isMovingToSubmenu`, 802-812, through `MouseMovementTracker`). The 250 ms rest then opens that row's submenu or closes the open one. Pointer and submenu bounds are compared on screen in logical pixels, because the submenu is its own popup window. Menus that open submenus in place are unchanged.

Checked live in the Project tool window's options menu (View Mode, Move To, Resize):

| Pointer path | Result |
|---|---|
| Rest on View Mode | its submenu opens at y 156 |
| Down-right across Move To towards that submenu, with a 400 ms stop on Move To | View Mode stays selected, its submenu stays open |
| Left, away from the submenu, onto Move To | Move To is selected, its submenu opens at y 180 |

Review note: qwen's version crashed with "Cannot round NaN value" in three desktop tests: `positionOnScreen()` is NaN until the popup window is placed, so both screen values are now skipped until they are valid. Totals: compose 742 / 738 passed / 4 skipped / 0 failed, desktop 57 / 42 / 15 / 0.

## Addendum (2026-12-07, 15:12 IST): shortcut text (task 34)

`KeyStrokes.text` is now a port of `KeymapTextContext.getKeystrokeText` (KeymapTextContext.java:155-169) with `MacKeymapUtil.getKeyStrokeText` (MacKeymapUtil.java:108-121) on a Mac, replacing a hand-written table. Fixed choices: `isNativeShortcutSymbolsDisabled()` false, `MacKeymapUtil.get` returns the symbol, `isSimplifiedMacShortcuts` false. Keys whose text changed:

| Key | Platform | Old | New | Source |
|---|---|---|---|---|
| Enter | Mac | ↩ (U+21A9) | ⏎ (U+23CE) | `MacKeymapUtil.RETURN`, MacKeymapUtil.java:32, 85 |
| Comma | Mac | , | , (unchanged; macOS toolkit text) | `KeyEvent.getKeyText` under LWCToolkit (awtosx.properties) |
| Comma | other | , | Comma | `KeyEvent.getKeyText`, awt.properties default |
| Quote | Mac | ' | ' (unchanged; macOS toolkit text) | `KeyEvent.getKeyText` under LWCToolkit (awtosx.properties) |
| Quote | other | ' | Quote | `KeyEvent.getKeyText`, awt.properties default |
| Minus | Mac | - | - (unchanged) | MacKeymapUtil.java:88 |
| Modifiers | other | Ctrl+Alt+Shift+Meta order | Meta+Ctrl+Alt+Shift order, AWT names | `KeymapTextContext.getModifiersText` → `KeyEvent.getKeyModifiersText`, KeymapTextContext.java:219 |

AWT strings were checked with the JetBrains JBR's toolkits: the non-Mac names from `awt.properties` (`KeyEvent.getKeyText`: Backspace, Tab, Enter, Escape, Space, Page Up, Page Down, End, Home, Left, Up, Right, Down, Comma, Minus, Period, Slash, Semicolon, Equals, Delete, Insert, Quote) and `getKeyModifiersText` (`Meta+Ctrl+Alt+Shift`); the Mac punctuation from the LWCToolkit's `awtosx.properties` (`,` `'` `-`). Everything else renders as before.

## Addendum (2026-12-23, 09:22 IST): label widths and kerning (issue 501)

Measured in JetBrains Client 263.7307.200 with the inspector, Inter 13, density NORMAL.

**Kerning.** Swing neither draws nor measures UI text with kerning; Compose kerns by default. UI text now has `fontFeatureSettings = "kern 0"` (`NO_KERNING`, `theme/Typography.kt`). Skiko takes only this form: `"kern" 0`, `-kern` and `kern=0` change nothing. The editor font is not touched.

**Rounding.** A label is a whole number of dp wide, but Swing has two rules:

| Component | Rule | Example |
|---|---|---|
| `JLabel`, tabs, buttons, menus (`FontMetrics.stringWidth`) | nearest | "Project" 43 |
| `SimpleColoredComponent` (SimpleColoredComponent.java:487) | `Math.ceil`, plus 1 on each side | text 101.156 → 102 |

The second rule is why the list popup is 108 wide and not 107: 102 + 6 = 108.

In Ideate, `TextMeasurer.stringWidth` and `Modifier.stringWidth` are the first rule, `TextMeasurer.settingsTreeTextWidth` the second. The width is measured at density 512: at 64, "Project" (43.5 unrounded there) came out as 44.

| Place | Before | Now, as the client |
|---|---|---|
| Header tabs Project, Packages, Project Files, Production | up to 2 wider | 67, 84, 99, 91 |
| Dialog button "Add Keyboard Shortcut" | 183 | 182 |
| Settings tree | 185 | 187 |

**Not changed:**

- `calcShownText` (`component/TextCut.kt`): it decides whether the drawn text fits, so it needs the drawn width. Swing's rounded one could cut the last letter.
- The completion popup (`LookupPopup.kt`): it uses the editor font, and it doesn't open in a client window without focus, so its widths weren't measured.
- Swing makes a menu item's even width odd (+1). Ideate's menus don't.

## Addendum (2026-12-23, 21:01 IST): closing the editor window (issue 629)

On the phone, Back does what the window's close button does: it asks first, and the answer can also stop the backend.
"Leaves the session; the backend keeps running" in the table of the two windows holds for "Close and Keep Running".

## Addendum, 2026-12-23: the two windows open where they were left (issue 631)

The sizes in section 19 are the first ones only. Both windows open where they were left; without a saved place the
connections window is 800 × 650 a third from the top, and the editor window at most 1400 × 1000 in the middle of the
screen (IntelliJ's default, not 1200 × 800 any more). See `docs/plans/window-bounds.md`.

## Addendum 2026-12-24 19:20 IST: the caret row and the light bulb (issues 623, 713)

- `IterationState.setAttributes` puts the caret row (layer 2000) over highlights of a lower layer and under the others,
  whatever their colours. In a Markdown file `MARKDOWN_TEXT` comes once, at 1000, and lies under the row; a code span
  comes twice, at 1000 and 3000, so its box stays visible on the caret's row.
- The light bulb is drawn inside the editor, not as a popup: on a phone a popup stayed over the tool window that covers
  the editor.

## Addendum (2026-12-25, 05:30 IST): a problem's mark has its severity's color

The rule above ("the stripe color of the highlighter's text attributes, else the severity's") was the wrong way
round for problems (issue 820). JetBrains Client 263.7307.200 sets the color in
`FrontendDefaultHighlighterModelHandler.initialize`: for a `HighlightInfo` above `INFORMATION` it is the
severity's (`HighlightersUtilKt.getErrorStripeColor`), and the highlighter's own key counts only without one.

| Mark in Islands Light | Its key's color | Its severity's color | Shown |
|---|---|---|---|
| "Private field 'a' is never used", `NOT_USED_ELEMENT_ATTRIBUTES`, `WARNING` | `#EBC700` yellow | orange | orange |
| identifier under the caret, no severity | the key's | none | the key's |

Seen in JetBrains Client in Islands Light, a class with about 60 unused fields: every mark orange. Ideate mixed orange and
yellow, because each field has two highlighters on one layer that arrive in changing order.

## Addendum 2026-12-28 09:12 IST: the text's baseline at every font size (issue 850)

JetBrains Client draws the letters' bottom at the line's ascent (`EditorLineMetrics`) times the density. Measured at size 13 and density 2, from the top of the line:

| Where | Line height | Ascent | Letters' bottom |
|---|---|---|---|
| editor | 22 | 16 | 32 px |
| terminal | 18 | 14 | 28 px |

Ideate placed a text by the baseline its layout reports, cut down to a pixel. That is the drawn one at size 12, but not at 13, so the terminal's text was 1 px too low. JetBrains Mono at density 2, in px:

| Size | Reported | Cut down | Drawn |
|---|---|---|---|
| 12 | 24.8 | 24 | 24 |
| 13 | 26.2 | 26 | 27 |
| 14 | 28.6 | 28 | 29 |
| 16 | 32.4 | 32 | 33 |
| 18 | 37.2 | 37 | 37 |

The drawn one is the font's ascent (1.02 em) rounded to a pixel. The layout reports the rounded line height less the descent. `textTop` works the ascent out from that. It fits all 60 cases measured on the desktop: sizes 9 to 20 at the densities 1, 1.5, 2, 2.625 and 3. Cutting down was wrong in 31 of them, by 1 px each.

Not measured: Android, and a fallback font. The author hints beside the line numbers are in the UI font and keep the old rule.

Checked in the running app with a real backend (09:46 IST), size 13, density 2, before and after the change:

| Part of a line | Moves | Afterwards |
|---|---|---|
| editor text, also selected and folded | 1 px up | plain text on the same rows as JetBrains Client; selected and folded text not compared |
| text in a diff, console and terminal | 1 px up | not compared again with JetBrains Client |
| line numbers, in the editor and a diff | no, they were right before | the same rows as JetBrains Client in the editor |
| hints in the UI font ("1 usage", "sides:") | no | "1 usage" on the same rows as JetBrains Client |
| selection, caret row and the terminal's caret | no | |

An input method's word has no drawing of its own on the desktop: it is typed into the line and is part of its text.

## Addendum (2026-12-28, 09:55 IST): the gutter grows with the font (issue 1003)

JetBrains Client, Islands Dark, density 2, a file with two-digit line numbers, a run icon and a fold arrow, no coverage marks. All in dp from the gutter's left edge or the line's top:

| Font size | Line height | Gutter | Run icon: left, top, size | Fold arrow: left, top |
|---|---|---|---|---|
| 12 | 21 | 67 | 28, 3, 14 | 47, 6 |
| 13 | 22 | 67 | 28, 4, 14 | 47, 7 |
| 16 | 27 | 80 | 32, 4, 17.5 | 56, 8 |
| 20 | 33 | 95 | 37, 5, 21.4 | 66, 10 |

The rules behind it, from `EditorGutterComponentImpl` and `EditorUIUtil` in intellij-community. The scale is the line height without its line spacing, over 18: 1.02 at size 13, 1.25 at 16, 1.53 at 20.

| Part | Size at scale 1 | Rounding |
|---|---|---|
| gutter icons, breakpoints | 14 | drawn unrounded, their room rounded up; unchanged up to a tenth of difference |
| icons' column, the gap after it | 17, 4 | cut down; unchanged up to a tenth of difference |
| line numbers | the text, at least a breakpoint's icon | rounded |
| fold arrow and its column | 9, and 2 more | rounded, the 2 stay |
| coverage marks' column | 8, and 2 more | rounded, the 2 stay |
| change markers' column | 8, and 1 more | rounded, the 1 stays |
| change bar, half a deletion's mark | 4, 5 | rounded |
| all other gaps, a hovered bar's extra 3 | | never change |

Ideate had fixed sizes for all of them, and 6 instead of 9 after the fold arrows, so its gutter was 3 narrower at every size: 64 at size 13. The 6 came from an older measurement in compact mode, which took the gaps there as 4 instead of 2. By the rules the gutter in compact mode is 57; it wasn't measured again.

Ideate's console keeps only the fold arrows' column, which grows in the same way. Not measured: the console, the change bars and the coverage marks at other sizes.

## Addendum (2026-12-28, 11:24 IST): where a breakpoint's icon is (issue 1008)

A breakpoint's icon takes the place of the line number and ends where the numbers end. It isn't
centred in the number column. In a file with up to 9 lines one can't see the difference, with 100
lines and more one can. The same holds for the pale icon under the pointer and for the one between
two lines.

Measured on a file of 292 lines, in pixels at scale 2, counted from the left of each picture:

| | Icon | Last digit ends at |
|---|---|---|
| JetBrains Client | 34 to 57 | 57 to 58 |
| Ideate before | 22 to 45 | 54 |
| Ideate now | 30 to 53 | 53 |

The icon between two lines ends at 56 in JetBrains Client and at 53 in Ideate now, so there it is at
most one point further right than in JetBrains Client, measured from the digits.

## Addendum (2026-12-28, 22:05 IST): a menu without icons has no icon column (issue 1051)

Measured in JetBrains Client 263.7307.200 in the dark theme, in dp from the menu's left edge:

| Menu | Rows | Labels start at |
|---|---|---|
| the editor's context menu | icons in some rows | 36 |
| its Git | icons in some rows | 36 |
| its Folding, its Copy / Paste Special | no icons | 18 |
| Options of the Project window | icons in two rows | 36 |
| its View Mode, its Sort By | toggles only, one or two of them on | 36 |
| its Resize | no icons | 18 |
| the terminal's list of shells (a popup list) | an icon in one row | 36 |

The rule is `IdeaPopupMenuUI.hideEmptyIcon`: a menu has the column of 18 dp when at least one of its rows has an icon,
also an empty one, and a toggle that is off has an empty one. Each submenu decides for itself. Ideate's `Menu` does the same.

- **Main menu:** it always has the column (`IdeaPopupMenuUI.isUnderPopup` is false for it). This was read in the
  source; on macOS the client uses the system's menu bar.
- **Popup lists:** these are drawn by `PopupListElementRenderer`, not as menus. Three of Ideate's lists use `Menu`:
  a search field's history, the terminal's ports and the views in a tool window's title. How the client draws those
  three without icons isn't measured, so they keep the column.
- **A submenu that opens in place** (phones): its row to go back has an arrow, so it has the column.

Resize had a check mark beside Restore Tool Window Size while the window was maximized. The client has none:
`MaximizeToolWindowAction` isn't `Toggleable`, only its text changes. Without the mark Resize has no column either.

The frame has a border of 1 dp at the sides too (`PopupMenu.borderInsets` 6,1,6,1), which Ideate left out. With it the
places are the client's: icons from 15 to 31, labels at 36, the lines of a separator 11 from the edges, the shortcuts'
right end 14 from the edge. A menu is 2 dp wider for it, and 18 dp narrower without the column.

In the row that gives a menu its width, 42 dp are between the label and the shortcut; Ideate had 24. With 42 the menus are as
wide as the client's: the editor's context menu 271 dp, Folding 285 dp.

Different and left as it was: a row in a menu of the client is 26 dp high, in its popup lists 24 dp; Ideate's rows are 24 dp
in both.

A context menu has no least width (the client's View Mode is 157 dp wide). The 180 dp come from the main menu button
(`menuPopupMinWidth`); Ideate had them in every menu. Now only the main menu and the lists that weren't measured have them.

A menu gets 360 dp wide at most, on a narrow phone as wide as the screen. The editor's menu (271 dp) and Folding in place
(303 dp, with the column) fit. In a row that doesn't fit, the gap shrinks from 42 to 24 dp before the label is cut; the
shortcut is never cut.

## Addendum (2026-12-29, 01:23 IST): disabled icons outside a button (issue 1083)

An icon that is off is flat grey, not a paler version of itself. Measured in JetBrains Client 263.7307.200:

| Place | Islands Dark | Islands Light |
|---|---|---|
| an action that is off in Search Everywhere | 5A5A5A | not measured |
| the arrow of the file mask in Find in Files | 5A5A5A | not measured |
| Edit Shortcut in Keymap, pencil and arrow | 5A5A5A | not measured |
| Run and Debug in the main toolbar | 56575A on 26282C | C7C7CA on E9EAEE |

The main toolbar has a filter of its own (`HeaderToolbarButtonLook.getDisabledIcon`, `GrayFilter(0, 0, 30)`): a grey as
bright as the icon, at 30 % opacity. It starts from `RunWidget.iconColor`, so Run isn't green while it is off.

- The keys above the keyboard (Undo, Redo and the terminal's) exist in Ideate only and take the usual grey.
- The scope buttons in Find in Files are never off in IntelliJ and have no icon; they are left as they were.

**Addendum, 29 Dec 2026, 03:29 IST.** The table of the editor tab's menu above is out of date: its rows come from the backend now
(issue 1094, [action-protocol.md](action-protocol.md)).

A disabled menu row's icon is grey, as `ActionMenuItem` draws it (issue 1111). Not checked for the changes of this addendum: a phone and a tablet.

**Addendum, 29 Dec 2026, 03:43 IST.** The gear at the right end of the main toolbar (issue 1097), as `SettingsEntryPointAction`: Run
Anything… | Project Structure… (when the backend has it), Settings… | Theme… (grey while the theme follows the system's), Keymap….
Left out, because Ideate can't run them: Plugins…, View Mode…, Backup and Sync…, Customize Main Toolbar…. When the header has no
room, the gear goes first, before a name gets shorter. Not checked: a phone and a tablet.

## Addendum (2026-12-29, 03:50 IST): keys that inherit their style, and a boxed mark's frame (issues 1118, 1117)

An entry of a color scheme can say "the same as my base key" instead of a style:
`<option name="STATIC_FIELD_ATTRIBUTES" baseAttributes="DEFAULT_STATIC_FIELD"/>`. IntelliJ keeps that as
`AbstractColorsScheme.INHERITED_ATTRS_MARKER`, and `EditorColorsSchemeImpl.getAttributes` then takes the base key's style
and never the parent scheme's. Ideate dropped such entries while reading the scheme, so the parent scheme's older style
won. For these keys of the bundled schemes that made a difference:

| Scheme | Keys that got the parent scheme's style |
|---|---|
| Light (also the theme Islands Light) | annotation name, instance field and static final field (both were bold), static field, Groovy keyword, custom keyword 1, custom number, custom string |
| Dark, Islands Dark | annotation name, HTML attribute value, six regular expression keys (braces, brackets, parentheses, escaped character, quote character, meta character), JavaScript global function, Kotlin type parameter, default function call, custom string, custom valid escape |
| High contrast | annotation name, HTML tag name (and the CSS identifier, which falls back to it), HTML attribute value, XML attribute name, CSS URL, Kotlin type parameter, invalid escape in properties, template language (and Qute's background), custom string, custom valid escape |

The order is now IntelliJ's: per scheme, from the chosen one to its parents, the key and then its base keys; a scheme that
has the key answers, also when it only says "inherited".

The frame of a boxed mark (`EffectType.BOXED`) isn't cut to whole units: `EditorPainter.drawSimpleBorder` takes the
position as it is, while the lines under and through a text cut it (`(int) xFrom`). Ideate cut both, so the frame stood up
to one device pixel too far left at scale 2.

Checked for the whole table: all 397 text keys and 151 colors a backend sent for Darcula, Light, Dark, High contrast and
Islands Dark, looked up by Ideate and by IntelliJ's own `EditorColorsSchemeImpl`. Every text key is the same. One color
differs: "Light" says that selected text has no color of its own (`SELECTION_FOREGROUND`), and Ideate takes the parent's;
nothing in Ideate asks for it. No console or diff key changed. Not covered: styles that only a key's own code gives.

Seen in both programs, Islands Dark and Light: fields, constants and annotations look the same now. The other keys of the
table and the frame weren't looked at in both; the comparison and tests cover them.

Still different, and kept so (D142 in [deviations.md](deviations.md), issue 1124): in Islands Dark the brackets of a
regular expression in a string, and the character after an escape's backslashes, are green in JetBrains Client, as the
string around them. Their entries say "inherited", and the client paints nothing for them there. By IntelliJ's own lookup
they have the color of brackets and of an escape, as in Ideate. In Light, where the scheme has no such entry, the client
paints the whole escape.

## Addendum (2026-12-29, 04:15 IST): the folded part of a line (issue 1121)

A folded part, e.g. `{...}`, is a plain rectangle in the background of `FOLDED_TEXT_ATTRIBUTES`, as high as its line
(measured in JetBrains Client, Islands Dark and Light: 22 of 22 high, square corners, one color). Ideate drew it 2 lower, with
round corners and a border. This also replaces what [plans/gutter-icons.md](plans/gutter-icons.md) says about the border.

- `FOLDED_TEXT_BORDER_COLOR` is only for a folded part that hides a mark which shows while folded and has a background
  (`EditorPainter.paintFoldingBackground`). Ideate draws no such marks on a folded part, so it doesn't use the color.
- The effect of `FOLDED_TEXT_ATTRIBUTES` is painted as on any text. High contrast has a boxed one and no background: a
  square frame. Read in the source, not compared live.
- A selected folded part has the selection's color (`IterationState` puts the selection over the fold). Seen in both
  programs, Islands Dark.

**Addendum, 29 Dec 2026, 04:01 IST.** Where a menu opens and how high it is (issues 1113 and 1110):

- On the desktop a menu is a window of its own, so it opens at the pointer in a narrow window too, e.g. 412 x 900. The rule for
  windows under 600 dp in the table of section 13 is for Android only.
- A menu is as high as its rows and scrolls only when the screen is lower. It stopped at 560 dp before. On Android the height is
  the window's without the bars and the soft keyboard.
- A list that opens under a resting mouse keeps its own selection until the mouse moves, as in `ListPopupImpl.isMouseMoved`
  (issue 1119). Context menus select the row under the mouse at once, as IntelliJ's do.
- A press with any mouse button makes the split under it the current one and gives its editor the focus, as
  `EditorImpl.MyMouseAdapter.mousePressed` (issue 1125). Before, a right click opened the menu of the other split. The terminal
  takes the focus on a right click too. Trees' empty areas and tool window headers still wait for the left button (issue 1126).

Not checked: a phone and a tablet.

## Addendum (2026-12-29, 05:06 IST): the branch button and the branches popup (issue 1104)

Measured in JetBrains Client, Islands Dark, in dp.

| Part | Size |
|---|---|
| Button | after the project; icon 16 (6 after it), the branch, an arrow down for commits to pull and an arrow up for commits to push (12 each), chevron 16 |
| Popup | right under the button, left edges equal; 375 wide, at least 312 high; as high as the rows it starts with (at most 20) |
| Parts from the top | 12 to drag it by, 36 with the search field and Fetch, 5 empty, then the rows |
| Row | 24 high; selection 12 from both edges, radius 4 |
| Action | icon at 22, text at 44, shortcut ends 20 before the edge |
| Local, Remote, Tags | handle at 24, text at 44 |
| Branch | icon at 61, text at 83; each folder 19 further right, its handle 19 left of its icon |
| Commits to pull and push | 10 after the name; the number in the small font, `99+` from 100 on |
| Tracked branch | grey, right-aligned, the arrow after it |

How it behaves (`GitBranchesPopupBase`):

- The current branch is selected at the start, its section open. The folders that were open are open again the next time.
- Typing searches in the actions and the branches; the best match is selected. Escape clears the search first, then closes.
- Up and Down go round; Right opens a folder or a branch's actions, Left closes the folder.
- The size is kept once the user has changed it.
- The arrow of a pull without a number: there are new commits on the remote that aren't fetched yet.
- The search field has a frame, 13 before the left edge and 30 high; the glass is 6 before the text.
- A long name gets shorter and leaves room for the counts and the arrow; the tracked branch gives up its room first.
- With a tag or a commit checked out the first row is selected and no section is opened for it. The button shows the tag's name, or a warning icon and the commit's short hash.
- Git > Branches… in the main menu opens the backend's own popup, on a small screen too. JetBrains Client does the same.
- The open folders last as long as the window; JetBrains Client keeps them in the workspace.

Not in Ideate yet: the gear beside Fetch with its options, and the branches grouped by repository (issue 1109). Not checked: a project that isn't trusted, phone and tablet.

## Addendum (2026-12-29, 05:56 IST): the selection has round corners (issue 1128)

In the Islands themes a selection is as wide as the text, not as the editor (`EditorImpl.shouldUseNewSelection`,
`EditorPainter`, `SelectionVisualModel`). Other themes and column selection keep the plain one. Measured in JetBrains
Client at scale 2, editor font 13:

| What | How it looks |
| --- | --- |
| A line the selection goes on behind | ends one letter after its text; an empty line shows that one letter |
| The first and the last line | start and end at the caret's place, as before |
| A corner | round, with a radius of a sixth of the line's height |
| A corner beside a longer line | round to the inside |
| Two lines with ends closer than two radii | a smaller curve between them; none at the same place |
| A soft wrap | the wrap sign's place, and the next row's indent, are selected too |
| Code Vision above a selected line | selected as wide as its entries and one letter |
| Marks with a background, search results too | under the selection |
| Several carets in a line | parts that touch are one |

The run console, diffs and the terminal have the same selection. The terminal's blank cells at the end of a row aren't text,
but blanks with a background are; a row that a long line wraps at has nothing behind its text.

Compared in both programs: whole file, middle of a line, folds, hints, soft wraps, several carets, find, diff in Islands Dark;
whole file and middle of a line in Islands Light. The edges are at the same pixel or the one beside it. Code Vision above a
line is only covered by tests. Not checked: a line scrolled sideways beside the client, High contrast, a phone and a tablet.
Ideate takes the width of a digit for "one letter", IntelliJ that of an M; they differ only in a proportional font.

## Addendum (2026-12-29, 05:56 IST): the selection without the focus (issue 1132)

`SelectionModelImpl.getTextAttributes`: the selection has `SELECTION_BACKGROUND` only where the focus is, else
`SELECTION_BACKGROUND_INACTIVE`. A scheme without that gets a mix: its background and 0.3 of the first color, made paler.
Seen in JetBrains Client, the first and the last two in both Islands themes, the popups in Islands Dark:

| Focus | Selection in the editor |
| --- | --- |
| Editor, its find bar, completion list open | blue |
| Context menu or the list of Alt+Enter open | grey |
| Another tool window; another program (by the source) | grey |
| Any, in the lines pinned at the top | grey |

- The terminal does the same, but its find bar floats over it and isn't a part of it: with the focus there it is grey.
- A press on a grey selection leaves it grey until the click has cleared it
  (`EditorImpl.shouldKeepSelectionInactiveOnMousePress`). Read in the source, not seen live.
- Pinned lines had no selection in Ideate before. In themes without round corners theirs ends with the text.
- The color is asked for while drawing, so a change of the focus lays out nothing.
- A drag in the terminal takes the focus with its press (`EditorImpl.mousePressed`); before, only a click did.

Compared in both programs, both Islands themes: editor, pinned lines and terminal, with and without the focus; for Ideate with a
build that ignores whether its window is in front. That a menu and the list of Alt+Enter take the focus, and the completion list
doesn't, is read in Ideate's code. On touch Ideate has no selection handles or copy bar, and closing the keyboard leaves the focus
in the editor (by the code). Not checked: a phone and a tablet.

## Addendum (2026-12-29, 06:37 IST): the empty lines below the text (issue 1138)

An editor scrolls past its last line, so that the end of a file needn't be read at the window's lower edge
(`EditorSizeManager.getPreferredHeight`):

| Where | Below the last line |
|---|---|
| A file, a diff, the preview in Problems, the code in Breakpoints | 5 lines (`editor.virtual.lines`) |
| The same with "Show virtual space at file bottom" (`ADDITIONAL_PAGE_AT_BOTTOM` in `editor.xml`, off by default) | the view but two lines |
| Find in Files' preview (`UsagePreviewPanel`) | nothing, or the view but two lines with the setting |
| Quick Definition's popup (`ImplementationViewComponent`) | 1 line, or the view but two lines with the setting |
| A console, a text field such as the commit message | nothing, also with the setting |

- The marks at the right edge count the empty lines too (`EditorMarkupModelImpl.recalcEditorDimensions`), so in a file longer
  than the view they are a little higher than before.
- Page Down and Scroll to Center go down into the empty lines.
- The key to the end of the text centers the last line (`EditorActionUtil.moveCaretToTextEnd`), which shows the empty lines at
  once. Moving there with the arrows doesn't.
- In a view lower than six lines, e.g. above a soft keyboard, Ideate leaves out as many empty lines as it takes to keep the last
  line in view.
- A completion list docked below the last line still gets the room it needs. When it closes, up to five empty lines stay in view.

## Addendum (2026-12-29, 07:14 IST): the find bar's frames, and marks inside a folded part (issues 1133 and 1127)

Every match of the find bar has the same background (`TEXT_SEARCH_RESULT_ATTRIBUTES`). A frame tells which one is meant
(`EditorLivePreviewPresentation`, `LivePreview`), drawn 2 dp thick with round outer corners (`EditorPainter.getBorderShape`):

| Match | Frame |
|---|---|
| The current one | `CARET_COLOR` |
| Another one that is selected, also in part (`LivePreview.isInSelection`) | `JBColor.WHITE`: white in a light theme, the lists' background in a dark one |

A match left out of a replace is struck out and has no background.

Only the find bar has frames. The previews of Find in Files and of the Find window have none, and neither have the usages of
what the caret is on.

A folded part shows the marks in it that are "visible if folded" (`EditorPainter.paintFoldingBackground`,
`getInnerHighlighterAttributes`): the topmost mark's background, and a 2 dp border in `FOLDED_TEXT_BORDER_COLOR`. Without such
a mark, or when the whole part is selected, it has neither. Seen in JetBrains Client:

| Theme | Border | Inside, with a usage of what the caret is on | Inside, with a match of the find bar |
|---|---|---|---|
| Islands Light | `add9c7` | `edebfc` | `fcd47e` |
| Islands Dark | `2b2d30` | `373b39` | `114957` |
| High contrast | `b3b3b3` | `003b0a` | `001133` |

- The find bar's matches and the usages at the caret are such marks. The backend sends the usages as not visible, so Ideate
  goes by their attribute keys (`HighlightInfoType.VISIBLE_IF_FOLDED`).
- That list has errors, warnings and unresolved names too. The backend sends no such flag for them, and Ideate shows none in a
  folded part. Not compared with JetBrains Client.
- Not done: a match over several lines has a frame in each of them, IntelliJ draws one around all.

## Addendum (2026-12-29, 05:55 IST): the gear of the branches popup (issue 1104)

`Git.Branches.Popup.Settings`, 26 wide and 24 high, right of Fetch and 8 before the edge. With one repository its menu has, in this order:

| Entry | Setting of the backend | When off |
|---|---|---|
| Show Actions in Search Results | `FILTER_BY_ACTION_IN_POPUP` | a search finds only branches; the field says "Search for branches" |
| Group by Directory | `branchSettings`, e.g. `{"branch-grouping":[]}` | no folders: `feature/one` in one row, sorted by the whole name |
| Show Recent Branches | `SHOW_RECENT_BRANCHES` | no Recent section |
| Show Tags | `SHOW_TAGS` | no Tags section |
| Restore Popup Size | none | grey until the user has changed the size |

All four are on at first, and a choice shows at once in the open popup. The settings belong to the project and are the same on both sides (component `Git-Settings`): the backend sends all of them after a change, and Ideate sends only what the user chooses. No value means on.

Git has another plugin id on each side (`GitRemoteSettingsInfoProvider`), and each side names its own:

| Sender | Plugin in the change |
|---|---|
| Backend | `Git4Idea` |
| Client | `com.intellij.jetbrains.client.git` |

A change from the client under `Git4Idea` is ignored without a word, and the backend's next change sets the option back.

Two options are requests to the backend instead (`GitUiSettingsApi`); the new value comes back as a setting:

- Group by Directory, `setGroupingByPrefix`: the value of `branchSettings` has the favourite branches in it as well.
- Show Tags, `setShowTags`: the backend loads or hides the tags with it (`TagsLoaded`, `TagsHidden`). JetBrains Client also leaves this action to the backend.

**A join alone brings no values.** The backend (263.7307.200) sends all of Git's options when it saves the project's settings after a change, and after a request for Group by Directory also if that changes nothing. Joined between two changes, Ideate gets none: IntelliJ looks for the component as `Git.Settings`, but Git registered it as `Git-Settings`. JetBrains Client then shows the copy in its own settings, which it keeps for each project (`GitVcsSettings`, in the workspace file). Ideate also keeps the last values for each project, in its own `ui-choices.properties` (on Android in its preferences), and shows them until the backend sends new ones. Showing them sends nothing. The very first join has no copy, so every option shows as on, e.g.:

| Group by Directory | backend | Ideate |
|---|---|---|
| after the first join | off | on |
| after a click on it (a request for "off") | off | off |
| after the next join | off | off, from the copy |
| turned on in IntelliJ meanwhile, after the next join | on | off, until the backend's next values |

A change of Show Recent Branches or Show Actions in Search Results in that state leaves the backend's other options as they are.

Restore Popup Size resizes the open popup at once (`GitBranchesPopupBase.restoreDefaultSize`), e.g. from 455 × 543 to 375 × 473.

In a project that isn't trusted the backend sends `NoVcs` with `trustedProject` false. The button shows "Version Control" without an icon and opens a popup with the heading "Safe mode, Version Control is not available" and the row Trust Project… (`getPopupForRepoSetup`). The row asks the backend's question. After Trust Project the button shows the branch, without a new join.

Not checked: phone and tablet.

IntelliJ's entries for several repositories (Repositories in the search, Group by Repository, Execute Branch Operations on All Roots) are not in Ideate yet (issue 1109).

## Addendum (2026-12-29, 07:23 IST): the pinned lines show what the line itself shows (issue 1139)

`StickyLineComponent.paintText` prints the editor's own line into the pinned one. So the usages behind the text ("2 usages")
stand there too, at the same place. They are only a picture: a click there is a click on the pinned line, which goes to the
scope's start.

The marks at the right edge belong to the scroll bar, which lies over the pinned lines. So a mark near the top stays visible,
and a click on it goes to its place in the code, not to the pinned line.

The line under the tabs, corrects section 12's "left out". Measured on a screen with two pixels in a dp, Islands Dark, the top
of the digits of the first line number:

| | JetBrains Client | Ideate before | Ideate now |
|---|---|---|---|
| nothing pinned | y 183 | y 182 | as before |
| lines pinned | y 183 | y 180 | as with nothing pinned |
| line under the tabs, lines pinned | `26282C` | gone, with its 1 dp, so the text moved up | keeps its 1 dp, in the pinned lines' background |

That it can't be seen there is what the user asked for (D143). With the find bar open, or a banner over the text, the pinned
lines aren't right under the tabs, and the line looks as always.

## Addendum (2026-12-29, 08:05 IST): the lines of found text (issue 1152)

The backend sends each line in parts with their colours. Measured in JetBrains Client and in Ideate with the same search, and
read in `FindPopupPanel.UsageTableCellRenderer`, `TextSearchListAgnosticRenderer` and `UsageViewTreeCellRenderer`. `UsageLine.kt`
draws the first two rows of the table.

| | the match | the rest, not selected | the rest, selected |
|---|---|---|---|
| Find in Files | on the search match's box in every row, not bold | the code's colours | the selection's text colour |
| Search Everywhere, Text | on the box in the selected row only, never bold | the code's colours | the selection's text colour |
| Find window (was right) | bold, no box | the code's colours | the code's colours |
| usages popup (was right) | bold | plain, no colours are sent | plain |

| | Islands Dark | Islands Light | High contrast |
|---|---|---|---|
| box (`SearchMatch`) | `BA9752` | `FEE6B1` | `FFD333` |
| text on the box | `000000` | `323232` | `000000` |
| text of the selected row | `D1D3D9` | `000000` | `FFFFFF` |
| file and line number | `73767C` | `73767C` | `E0861F` |

- **The file is at half its opacity** when the row above has the same one; the line number and the selected row aren't.
- **Find in Files' rows have no icon.** Ideate kept an empty place of 22 dp for one.
- **The selection keeps its focused colour** in both popups, because the search field has the focus.
- **No shade under the mouse.** Ideate drew Compose's own one, 10 % black, over the row.
- **In the preview the match lies below the highlighting at the caret** (`HighlighterLayer.ADDITIONAL_SYNTAX`, 3000, under
  `ELEMENT_UNDER_CARET`, 5500; `UsagePreviewPanel.highlight`). `EditorFile.highlights` is drawn in its order, so the match
  has to be sorted in, its layer alone does nothing.
- **Not checked:** Android, and the popups while another window is in front.
- The preview's other differences are in issue 1161.

## Addendum, 29 December 2026, 08:50 IST: the window of Find in Files (issue 1163)

Measured in JetBrains Client, 649 wide, from the window's outer edge, in dp. None of the differences came from a test
window without the focus. Sources: `FindPopupPanel`, `DarculaTextBorder.paintDarculaSearchArea`, `ActionButtonWithText`,
`IdeaActionButtonLook`.

| Part | JetBrains Client | Ideate before | Ideate now |
|---|---|---|---|
| header | 42 high, line at 42, `ComplexPopup.Header.background` | the popup's background | as the client |
| search field | frame 7 to 642 and 46 to 80, 2 thick, `Component.focusColor`; a plain frame without the focus | no frame | as the client |
| field's background | filled only in light themes | none | as the client |
| icon to text | glyph at 15, text at 45 | glyph at 10, text at 32 | as the client |
| between the toggles | 4 | 0 | 4 |
| empty place under the field | 4, none in Replace in Files | 0 | as the client |
| scope buttons | 23 high from 96, first one from 21, 4 between, `ActionButton.pressed…`, 12 pt font | tabs in blue with a frame | as the client |
| letters | P, M, D, S underlined; Ctrl+Alt+letter on a Mac, else Alt+letter | none | as the client |
| under the scopes | no line | a line | no line |
| line over the preview | from 13 to 13 before the edge, `Separator.separatorColor` | over the whole width | as the client |
| file name over the preview | text at 24 | 16 | 24 |
| lowest row | `Popup.Advertiser.background`, no line above, check box at 23, button ends 22 before the edge | a line, the popup's background | as the client |

- **Ctrl+Alt+C, W and X** (Alt alone elsewhere) switch the field's toggles here too, as their hints already said.
- **A key that types a character stays typing:** AltGr is Ctrl+Alt on Windows and a key of its own on Linux, so neither
  is taken as Alt. On Android it arrives as Alt, so there a letter counts only when it types nothing.
- **Left as they are:** the client has a line, 1 thick and nearly the background's colour, inside the field's frame. Its
  clear button is 3 further from the one beside it. A row's text starts 1 further in.
- **The list ends in the middle of a row** in the client too: 8.9 rows fit.
- **Tablet popup and docked window:** only the colours of the header, the lines and the lowest row changed; both keep
  their own sizes, and tabs in blue without letters.
- **High contrast:** the check box and the disabled field differ in every window (issue 1167).
