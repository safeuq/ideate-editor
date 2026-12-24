package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.InlineValue

/** `AllIcons.General.LinkDropTriangle`: room for it is kept behind each value. */
internal const val INLINE_ARROW_WIDTH = 16

/** From a value's left edge to its text, in characters: a space and twice a quarter's margin. */
internal const val INLINE_VALUE_INSET = 1.5f

/** What a value takes besides its text, in characters: the space before and the arrow's place. */
internal const val INLINE_VALUE_GAP = 5

/** What an inline watch's icon takes before its text, in characters: 16 dp and half a one. */
internal const val INLINE_ICON_GAP = 3

/** `total: 3`, as [InlineValue] shows it. */
internal fun inlineText(value: InlineValue): String =
  nameOf(value) + value.pieces.joinToString("") { it.text }

private fun nameOf(value: InlineValue) =
  if (value.pieces.isEmpty()) value.name else "${value.name}: "

/** `LinePainter`: the name and what didn't change in one colour, what changed in another. */
internal fun inlineText(
  value: InlineValue,
  scheme: EditorScheme,
  isExecutionLine: Boolean,
  isHovered: Boolean = false,
): AnnotatedString = buildAnnotatedString {
  val hover = if (isHovered) SpanStyle(hoverColor(scheme, isExecutionLine)) else null
  val normal = hover ?: SpanStyle(color = inlineStyle(scheme, isExecutionLine).color)
  val changed =
    hover ?: SpanStyle(color(scheme, "DEBUGGER_INLINED_VALUES_MODIFIED") ?: normal.color)
  withStyle(normal) { append(nameOf(value)) }
  for (piece in value.pieces) withStyle(if (piece.changed) changed else normal) {
    append(piece.text)
  }
}

/**
 * `InlineDebugRendererBase.getAttributes`, for a value under the pointer;
 * `REFERENCE_HYPERLINK_COLOR`.
 */
private fun hoverColor(scheme: EditorScheme, isExecutionLine: Boolean) =
  color(scheme, if (isExecutionLine) "EXECUTIONPOINT_ATTRIBUTES" else "CTRL_CLICKABLE")
    ?: Color(scheme.foreground)

/**
 * Where a value was drawn, px in the row's unscrolled content: from [left] to [right] it is a link,
 * the arrow or cross behind [textEnd] too. An inline watch's icon is at [start], before the link.
 */
internal class PlacedInlineValue(
  val value: InlineValue,
  val start: Float,
  val left: Float,
  val textEnd: Float,
  val right: Float,
)

/** The colour and the font of an unchanged value. */
internal fun inlineStyle(scheme: EditorScheme, isExecutionLine: Boolean): SpanStyle {
  val key =
    if (isExecutionLine) "DEBUGGER_INLINED_VALUES_EXECUTION_LINE" else "DEBUGGER_INLINED_VALUES"
  val fontType = scheme.style(listOf(listOf(key))).fontType
  return SpanStyle(
    // LinePainter.getNormalAttributes, for a scheme without the key.
    color = color(scheme, key) ?: Color(0xFF878787),
    fontStyle = if (fontType and 2 != 0) FontStyle.Italic else FontStyle.Normal,
    fontWeight = if (fontType and 1 != 0) FontWeight.Bold else FontWeight.Normal,
  )
}

private fun color(scheme: EditorScheme, key: String) =
  scheme.style(listOf(listOf(key))).foreground?.let { Color(it) }
