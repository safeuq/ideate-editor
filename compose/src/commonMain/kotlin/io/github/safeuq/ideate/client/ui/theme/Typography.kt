package io.github.safeuq.ideate.client.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.session.CaretBlinking
import io.github.safeuq.ideate.client.session.EditorFont
import io.github.safeuq.ideate.client.session.EditorShown
import io.github.safeuq.ideate.client.session.Ligatures
import io.github.safeuq.ideate.client.ui.UiLineBox

/**
 * Fonts the screens use; the platform supplies them (desktop: files in the JetBrains Client's JBR).
 */
data class ClientFonts(val editor: FontFamily, val ui: FontFamily)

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
 * IntelliJ's terminal "Copy to clipboard on selection", as read for the shown project
 * (`ClientScreen`); off until then.
 */
var terminalCopyOnSelection by mutableStateOf(false)

/**
 * IntelliJ's terminal "Mouse reporting", as read for the shown project (`ClientScreen`); on until
 * then, IntelliJ's default.
 */
var terminalMouseReporting by mutableStateOf(true)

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

// IntelliJ's JBFont (platform/util/ui/src/com/intellij/util/ui/JBFont.java): every UI size is
// label() plus or minus a few points, e.g. small() = label().lessOn(2) = 11 next to label()'s 13.

/** `JBFont.label()`: the UI font at the user's size (Inter 13). */
fun ClientFonts.label(color: Color = Islands.text) =
  TextStyle(color = color, fontFamily = ui, fontSize = uiFontSize.sp)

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
  label(color).copy(fontSize = (uiFontSize + 1).sp, fontWeight = FontWeight.Bold)

/** `JBFont.h3()` = `label().biggerOn(3)`. */
fun ClientFonts.h3(color: Color = Islands.text) = label(color).copy(fontSize = (uiFontSize + 3).sp)

/** The editor font at the user's size, for code, paths and the code popups. */
fun ClientFonts.editor(color: Color = Islands.text) =
  TextStyle(color = color, fontFamily = editor, fontSize = editorFont.size.sp)
