package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.session.nextTabStop

/**
 * [text], one row, with every tab as wide as IntelliJ's `TabFragment`: up to the next stop. Compose
 * has no tab size: a tab is one character wide on the desktop and ends at stops of 20 px on
 * Android. So a placeholder of the right width stands for it, and the offsets stay the text's.
 *
 * shortcut: a tab behind an inline hint in the middle of a line ignores the hint's width; pass the
 * hints when a user sees it.
 *
 * @param indent how far right (px) the part of a line after a soft wrap starts
 */
internal fun TextMeasurer.measureRow(
  text: AnnotatedString,
  style: TextStyle,
  charWidth: Float,
  tabSize: Int,
  density: Density,
  indent: Float = 0f,
): TextLayoutResult {
  if ('\t' !in text) return measure(text, style, softWrap = false)
  var x = indent
  var from = 0
  val tabs =
    text.indices
      .filter { text[it] == '\t' }
      .map { tab ->
        val before = text.subSequence(from, tab)
        x +=
          if (before.isPlain()) before.length * charWidth
          else measure(before, style, softWrap = false).getLineRight(0)
        val stop = nextTabStop(x, charWidth, tabSize)
        val width = with(density) { (stop - x).toSp() }
        x = stop
        from = tab + 1
        AnnotatedString.Range(
          Placeholder(width, 1.sp, PlaceholderVerticalAlign.AboveBaseline),
          tab,
          tab + 1,
        )
      }
  return measure(text, style, softWrap = false, placeholders = tabs)
}

/** Only characters that are one column wide. */
internal fun CharSequence.isPlain() = all { it in ' '..'~' }
