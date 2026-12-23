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

/** What a value takes besides its text, in characters: the space before and the arrow's place. */
internal const val INLINE_VALUE_GAP = 5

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
): AnnotatedString = buildAnnotatedString {
  val normal = SpanStyle(color = inlineStyle(scheme, isExecutionLine).color)
  val changed = SpanStyle(color = color(scheme, "DEBUGGER_INLINED_VALUES_MODIFIED") ?: normal.color)
  withStyle(normal) { append(nameOf(value)) }
  for (piece in value.pieces) withStyle(if (piece.changed) changed else normal) {
    append(piece.text)
  }
}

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
