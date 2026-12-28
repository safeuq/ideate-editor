package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.session.DocumentLines
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.IndentGuides
import io.github.safeuq.ideate.client.ui.theme.editorFont

/**
 * [text]'s lines in [style], for [CodeSnippet]. One wider than [wrapAt] px goes on under itself.
 *
 * shortcut: a line with a tab isn't wrapped, measure its parts when a user sees one cut off.
 */
@Composable
internal fun rememberCodeRows(
  text: String,
  highlights: List<Highlight>,
  style: TextStyle,
  tabSize: Int = IndentGuides.TAB_SIZE,
  wrapAt: Int = Int.MAX_VALUE,
): List<TextLayoutResult> {
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  return remember(text, highlights, style, density, tabSize, wrapAt) {
    val charWidth = measurer.measure("0".repeat(100), style).size.width / 100f
    val lines = DocumentLines.of(text)
    lines.starts.indices.map { line ->
      val styled = styledLine(lines.text(line), lines.starts[line], highlights)
      val row = measurer.measureRow(styled, style, charWidth, tabSize, density)
      if (row.size.width <= wrapAt || '\t' in styled) row
      else measurer.measure(styled, style, constraints = Constraints(maxWidth = wrapAt))
    }
  }
}

/** The numbers of [count] lines from [firstLine] (0-based) on. */
@Composable
internal fun rememberLineNumbers(
  firstLine: Int,
  count: Int,
  style: TextStyle,
  color: (line: Int) -> Color?,
): List<TextLayoutResult> {
  val measurer = rememberTextMeasurer()
  return remember(measurer, firstLine, count, style) {
    List(count) { line ->
      measurer.measure(
        (firstLine + line + 1).toString(),
        style.copy(
          color = color(line) ?: style.color,
          fontSize = lineNumberFontSize(editorFont).sp,
        ),
      )
    }
  }
}

/** A piece of code to read, without a caret: its [rows], the [marks] behind them, its [numbers]. */
@Composable
internal fun CodeSnippet(
  rows: List<TextLayoutResult>,
  numbers: List<TextLayoutResult>,
  marks: List<Pair<IntRange, Color>>,
  style: TextStyle,
  modifier: Modifier = Modifier,
  /** Px; those of the snippets under each other have the same. */
  numbersWidth: Int = numbers.maxOfOrNull { it.size.width } ?: 0,
) {
  val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
  Box(
    modifier
      .height(lineHeight * rows.sumOf { it.lineCount } + CodeSnippetLook.bottom)
      .clip(RoundedCornerShape(0.dp))
      .drawBehind {
        val height = lineHeight.toPx()
        val numbersRight = CodeSnippetLook.left.toPx() + numbersWidth
        val left = if (numbers.isEmpty()) 0f else numbersRight + CodeSnippetLook.numberGap.toPx()
        var start = 0
        var top = 0f
        for ((line, row) in rows.withIndex()) {
          numbers.getOrNull(line)?.let { number ->
            drawText(
              number,
              topLeft =
                Offset(
                  numbersRight - number.size.width,
                  top + row.firstBaseline - number.firstBaseline,
                ),
            )
          }
          for ((range, color) in marks) {
            for (part in 0 until row.lineCount) {
              val from = maxOf(range.first - start, row.getLineStart(part))
              val to = minOf(range.last + 1 - start, row.getLineEnd(part))
              // As in the editor, a mark over the line's end goes on to the right edge.
              val isOverEnd =
                part == row.lineCount - 1 &&
                  from <= row.getLineEnd(part) &&
                  range.last - start >= row.layoutInput.text.length
              if (from >= to && !isOverEnd) continue
              val markLeft = row.getHorizontalPosition(from, true)
              // The place of the end of a wrapped line is the start of the next one.
              val markRight =
                if (isOverEnd) size.width - left
                else if (to == row.getLineEnd(part)) row.getLineRight(part)
                else row.getHorizontalPosition(to, true)
              drawRect(
                color,
                Offset(left + markLeft, top + part * height),
                Size(markRight - markLeft, height),
              )
            }
          }
          drawText(row, topLeft = Offset(left, top))
          start += row.layoutInput.text.length + 1
          top += row.lineCount * height
        }
      },
  )
}

internal object CodeSnippetLook {
  /** Left of the numbers. */
  val left = 4.dp
  val numberGap = 12.dp
  val bottom = 6.dp
}
