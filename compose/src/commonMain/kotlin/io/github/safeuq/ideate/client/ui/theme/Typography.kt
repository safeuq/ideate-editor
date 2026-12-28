package io.github.safeuq.ideate.client.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.session.CaretBlinking
import io.github.safeuq.ideate.client.session.EditorFont
import io.github.safeuq.ideate.client.session.EditorShown
import io.github.safeuq.ideate.client.session.FontShape
import io.github.safeuq.ideate.client.session.Ligatures
import io.github.safeuq.ideate.client.session.StripeNames
import io.github.safeuq.ideate.client.session.TerminalOptions
import io.github.safeuq.ideate.client.ui.UiLineBox
import kotlin.math.roundToInt

/**
 * Fonts the screens use; the platform supplies them (desktop: files in the JetBrains Client's JBR).
 */
data class ClientFonts(
  /** The bundled JetBrains Mono; a text in the font of the settings takes [family]. */
  val editor: FontFamily,
  val ui: FontFamily,
  /** A font of this computer by its family's name, null when there is none (always on Android). */
  val installed: (String) -> InstalledFont? = { null },
) {
  /** What [font] is drawn with. */
  fun family(font: EditorFont): FontFamily = font.family?.let(installed)?.family ?: editor

  /**
   * [font] with the measures of its family. One that isn't installed gives JetBrains Mono, as in
   * JetBrains Client (issue 497).
   */
  fun find(font: EditorFont): EditorFont {
    val found = font.family?.let(installed) ?: return font.copy(family = null)
    return font.copy(shape = found.shape)
  }
}

data class InstalledFont(val family: FontFamily, val shape: FontShape)

val LocalClientFonts = staticCompositionLocalOf {
  ClientFonts(FontFamily.Monospace, FontFamily.SansSerif)
}

/**
 * IntelliJ's "Enable ligatures" for the editor and the terminal, as read for the shown project
 * (`ClientScreen`); off, IntelliJ's default, until then.
 */
var ligatures by mutableStateOf(Ligatures())

/**
 * The editor's font size and line spacing, as read for the shown project (`ClientScreen`);
 * IntelliJ's defaults until then.
 */
var editorFont by mutableStateOf(EditorFont())

/**
 * The size for all editors, chosen with [changeEditorFontSize]; null after [resetEditorFontSize].
 */
data class ChosenFontSize(val size: Float?)

/** The last choice, null before the first; `ClientScreen` keeps it for the next start. */
var chosenEditorFontSize by mutableStateOf<ChosenFontSize?>(null)
  private set

/**
 * `ChangeEditorFontSizeAction` for all editors: [size], that of the editor with the focus, one step
 * further. Outside 8 to 40 (`EditorFontsConstants.getMaxEditorFontSize`) nothing changes.
 */
fun changeEditorFontSize(size: Float) {
  if (size !in 8f..40f) return
  editorFont = editorFont.copy(size = size)
  chosenEditorFontSize = ChosenFontSize(size)
}

/**
 * `ResetFontSizeAction` for all editors. `ClientScreen` removes the kept size and reads the fonts
 * again, so the size in the JetBrains folder applies, or IntelliJ's default.
 */
fun resetEditorFontSize() {
  chosenEditorFontSize = ChosenFontSize(null)
}

/**
 * The console's font size and line spacing, as read for the shown project (`ClientScreen`);
 * IntelliJ's defaults until then.
 */
var consoleFont by mutableStateOf(EditorFont())

/**
 * The line-number size delta, as read for the shown project (`ClientScreen`); IntelliJ's default
 * until then.
 */
var lineNumberFontSizeDelta by mutableStateOf(-1)

/**
 * The UI font size, as read for the shown project (`ClientScreen`); macOS's default 13 until then.
 */
var uiFontSize by mutableStateOf(13f)

/** The names under the tool windows' icons, as read for the shown project (`ClientScreen`). */
var stripeNames by mutableStateOf(StripeNames())

/** The names as chosen on the bar ([changeStripeNames]); `ClientScreen` keeps them. */
var chosenStripeNames by mutableStateOf<StripeNames?>(null)
  private set

fun changeStripeNames(names: StripeNames) {
  stripeNames = names
  chosenStripeNames = names
}

/**
 * The caret's blinking, as read for the shown project (`ClientScreen`); IntelliJ's defaults until
 * then.
 */
var caretBlinking by mutableStateOf(CaretBlinking())

/**
 * Whether editors show line numbers and indent guides, as read for the shown project
 * (`ClientScreen`); both shown until then.
 */
var editorShown by mutableStateOf(EditorShown())

/**
 * IntelliJ's terminal options, as read for the shown project (`ClientScreen`); IntelliJ's defaults
 * until then.
 */
var terminalOptions by mutableStateOf(TerminalOptions())

/**
 * The terminal's font size and line spacing, as read for the shown project (`ClientScreen`);
 * IntelliJ's defaults until then.
 */
var terminalFont by mutableStateOf(EditorFont(lineSpacing = 1f))

/**
 * The font features for IntelliJ's "Enable ligatures": none when on; off, JetBrains Mono's `liga`
 * and `calt` are turned off, which Compose turns on by default (`->`, `!=` and `=>` are `calt`).
 */
fun ligatureFeatures(on: Boolean): String? = if (on) null else "liga 0, calt 0"

/**
 * Kerning off, as Swing draws and measures text without `TextAttribute.KERNING`; Compose turns it
 * on. E.g. Inter 13 "Text" is 28 wide in JetBrains Client, 26 with kerning.
 */
const val NO_KERNING = "kern 0"

// IntelliJ's JBFont (platform/util/ui/src/com/intellij/util/ui/JBFont.java): every UI size is
// label() plus or minus a few points, e.g. small() = label().lessOn(2) = 11 next to label()'s 13.

/** `JBFont.label()`: the UI font at the user's size (Inter 13). */
fun ClientFonts.label(color: Color = Islands.text) =
  TextStyle(
    color = color,
    fontFamily = ui,
    fontSize = uiFontSize.sp,
    fontFeatureSettings = NO_KERNING,
  )

/**
 * Swing's line box for UI text that wraps (row 171): lines [UiLineBox] apart, e.g. Inter 13 17
 * apart, as in JetBrains Client. Single-line text keeps Compose's box (label() and the rest),
 * except [toolWindowTitle].
 */
fun ClientFonts.uiWrappedText(
  size: Float = uiFontSize,
  weight: FontWeight? = null,
  color: Color = Islands.text,
) =
  TextStyle(
    color = color,
    fontFamily = ui,
    fontSize = size.sp,
    fontWeight = weight,
    fontFeatureSettings = NO_KERNING,
    lineHeight = UiLineBox.of(size).height.sp,
    lineHeightStyle = UiLineBox.lineHeightStyle(size),
  )

/**
 * A tool window header's title, e.g. "Project": ToolWindow.Header's size, semibold, in Swing's line
 * box (Inter 13: 17 high), so that centring it in the 41 high header puts the baseline 25 below the
 * header's top, as JetBrains Client's label does (row 182).
 */
fun ClientFonts.toolWindowTitle(color: Color = Islands.text) =
  uiWrappedText(size = Islands.headerFontSize, weight = FontWeight.SemiBold, color = color)

/** `JBFont.medium()` = `label().lessOn(1)`. */
fun ClientFonts.medium(color: Color = Islands.text) =
  label(color).copy(fontSize = (uiFontSize - 1).sp)

/** `JBFont.small()` = `label().lessOn(2)`: comment text under a field. */
fun ClientFonts.small(color: Color = Islands.text) =
  label(color).copy(fontSize = (uiFontSize - 2).sp)

/** `JBFont.h4()` = `label().biggerOn(1).asBold()`. */
fun ClientFonts.h4(color: Color = Islands.text) =
  uiWrappedText(size = uiFontSize + 1, weight = FontWeight.Bold, color = color)

/** `JBFont.h3()` = `label().biggerOn(3)`. */
fun ClientFonts.h3(color: Color = Islands.text) = label(color).copy(fontSize = (uiFontSize + 3).sp)

/** The editor font at the user's size, for code, paths and the code popups. */
fun ClientFonts.editor(color: Color = Islands.text) =
  TextStyle(color = color, fontFamily = family(editorFont), fontSize = editorFont.size.sp)

/**
 * `FontMetrics.stringWidth` in dp: the text's exact advance, rounded. Compose's own width rounds
 * each glyph to a device pixel first, e.g. Inter 13 SemiBold "Session name:" is 92 dp at density 1
 * and 183 px (91.5 dp) at density 2, where JetBrains Client's label is 91 (exactly 91.42).
 * [density] is the screen's (`LocalDensity`): its font size setting makes the text wider in dp.
 */
fun TextMeasurer.stringWidth(text: String, style: TextStyle, density: Density): Int =
  textAdvance(text, style, density).roundToInt()

/**
 * Lays a one-line text out [TextMeasurer.stringWidth] wide, as a Swing label, where Compose's own
 * width can be up to a dp more. The text itself is drawn as before; with less room than that it is
 * laid out in the room there is, so its overflow still applies.
 */
@Composable
fun Modifier.stringWidth(text: String, style: TextStyle): Modifier {
  val measurer = rememberTextMeasurer()
  val exact = style.copy(color = Color.Unspecified)
  val density = LocalDensity.current
  val width = remember(text, exact, density) { measurer.stringWidth(text, exact, density) }
  return layout { measurable, constraints ->
    val wanted = width.dp.roundToPx()
    val fits = wanted <= constraints.maxWidth
    val placeable =
      measurable.measure(
        if (fits) constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity) else constraints,
      )
    val laidOut = constraints.constrainWidth(if (fits) wanted else placeable.width)
    layout(laidOut, placeable.height) { placeable.placeRelative(0, 0) }
  }
}

/**
 * The text's exact advance in dp, as `TextLayout.getAdvance` with fractional metrics. [density]
 * gives the font's size in dp; Android enlarges small text more than large text, so it can't be a
 * factor on the result.
 */
fun TextMeasurer.textAdvance(text: String, style: TextStyle, density: Density): Float {
  val shown = style.copy(fontSize = with(density) { style.fontSize.toDp() }.value.sp)
  return measure(text, shown, density = EXACT_DENSITY).multiParagraph.maxIntrinsicWidth /
    EXACT_DENSITY.density
}

/**
 * The height of a control IntelliJ draws this high around one line of label text, grown with that
 * line at the phone's font size, so the room around the text stays. E.g. a field of 28 is 36 at 150
 * %; at 100 % it is 28.
 */
@Composable
internal fun Dp.withLargerText(): Dp {
  val shown = with(LocalDensity.current) { uiFontSize.sp.toDp() }
  return this + ((shown - uiFontSize.dp) * LINE_TO_FONT_SIZE).coerceAtLeast(0.dp)
}

/** Inter's line height for its size. */
private const val LINE_TO_FONT_SIZE = 1.21f

/**
 * A density high enough that the glyphs' rounding to a pixel doesn't add up: at 64, "Project" came
 * to 43.5 and rounded to 44, where its exact 43.49 is JetBrains Client's 43.
 */
private val EXACT_DENSITY = Density(512f)
