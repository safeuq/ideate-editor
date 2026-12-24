package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.InlineHint
import io.github.safeuq.ideate.client.session.VisualLines
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * A hint's sizes in dp, from its left edge and the line's top: whole numbers, as Swing's.
 * [baseline] is the text's.
 */
internal data class HintSize(
  val width: Int,
  val boxLeft: Int,
  val boxTop: Int,
  val boxWidth: Int,
  val boxHeight: Int,
  val textLeft: Int,
  val baseline: Int,
) {
  companion object {
    fun of(
      hint: InlineHint,
      textWidth: Int,
      fontSize: Float,
      lineHeight: Int,
      lineBaseline: Int,
      spaceWidth: Int,
    ): HintSize =
      when (hint.kind) {
        InlineHint.Kind.PLAIN -> {
          // InlayTextMetrics: the drawn heights of "Albpq@" and "Alb", as parts of Inter's size.
          val textHeight = ceil(fontSize * TEXT_HEIGHT).toInt()
          val top = (lineHeight - textHeight) / 2
          val inset = textWidth + 2
          // adjustToNextTextEqualWidth: with the margins, a whole number of characters.
          val missing = (inset + 2 * MARGIN) % spaceWidth
          val extra = if (missing == 0) 0 else spaceWidth - missing
          HintSize(
            width = inset + extra + 2 * MARGIN,
            boxLeft = MARGIN,
            boxTop = top,
            boxWidth = inset + extra,
            boxHeight = textHeight + 2,
            textLeft = MARGIN + (extra + 1) / 2 + 1,
            baseline = top + 1 + ceil(fontSize * TEXT_ASCENT).toInt(),
          )
        }
        InlineHint.Kind.DECLARATIVE -> {
          val margin = if (hint.margin) MARGIN else 0
          val padding = if (hint.margin) 6 else 7
          HintSize(
            width = textWidth + 2 * (margin + padding),
            boxLeft = margin,
            boxTop = 1,
            boxWidth = textWidth + 2 * padding,
            boxHeight = lineHeight - 2,
            textLeft = margin + padding,
            baseline = lineBaseline - 1,
          )
        }
      }

    private const val MARGIN = 2
    private const val TEXT_HEIGHT = 0.932f
    private const val TEXT_ASCENT = 0.74f
  }
}

/** A hint on a visual row, before the character at [column]; [width] in px. */
internal data class PlacedHint(
  val column: Int,
  val hint: InlineHint,
  val width: Float,
  val size: HintSize,
  val text: TextLayoutResult,
  val background: Long?,
)

/**
 * The x of each column of a row's text, px from its start and without hints, as
 * `VisualLineFragmentsIterator.Fragment` has them (`visualColumnToX`, `xToVisualColumn`). [layout]
 * is null for a row whose characters are all [charWidth] wide; Chinese, Japanese and Korean ones,
 * emoji and tabs are not. Behind the text every column is [charWidth] wide.
 */
internal class RowColumns(private val charWidth: Float, private val layout: TextLayoutResult?) {
  private val length = layout?.layoutInput?.text?.length ?: 0

  fun x(column: Int): Float =
    if (layout == null) column * charWidth
    else
      layout.getHorizontalPosition(column.coerceIn(0, length), usePrimaryDirection = true) +
        (column - length).coerceAtLeast(0) * charWidth

  /**
   * The column at [x] with its fraction: rounded, the nearest place for a caret; rounded down, a
   * column of the character there.
   */
  fun at(x: Float): Float {
    if (layout == null || x < 0f) return x / charWidth
    val end = x(length)
    if (x >= end) return length + (x - end) / charWidth
    val nearest = layout.getOffsetForPosition(Offset(x, 0f))
    // Under a half, so that rounding never ends between the two halves of a surrogate pair.
    return nearest + ((x - x(nearest)) / charWidth).coerceIn(-0.49f, 0.49f)
  }

  companion object {
    /** shortcut: without the row's bold and italic parts; add them when their widths differ. */
    fun of(text: String, charWidth: Float, measurer: TextMeasurer, style: TextStyle) =
      RowColumns(
        charWidth,
        if (text.all { it in ' '..'~' }) null else measurer.measure(text, style, softWrap = false),
      )
  }
}

/**
 * The hints of one visual row, by place. Every x of the row's text is the plain one ([RowColumns])
 * plus one of the three shifts here, and every column under a pointer comes from [columnAt].
 */
internal data class RowHints(val hints: List<PlacedHint>) {
  /** To the left edge of the character at [column]: every hint there is before it. */
  fun textShift(column: Int): Float = widthWhile { it.column <= column }

  /** To the right edge of the character before [column]: every hint there is after it. */
  fun endShift(column: Int): Float = widthWhile { it.column < column }

  /** To a caret at [column] (`EditorUtil.inlayAwareOffsetToVisualPosition`). */
  fun caretShift(column: Int): Float = widthWhile {
    it.column < column || it.column == column && !it.hint.relatesToPrecedingText
  }

  /** The column at [x] px from the row's start, with its fraction; a hint is all one column. */
  fun columnAt(x: Float, columns: RowColumns): Float {
    var before = 0f
    for (hint in hints) {
      val left = columns.x(hint.column) + before
      if (x < left) break
      if (x < left + hint.width) return hint.column.toFloat()
      before += hint.width
    }
    return columns.at(x - before)
  }

  // Loops, not sumOf over a filtered list: drawing asks for many x's per row.
  private inline fun widthWhile(isBefore: (PlacedHint) -> Boolean): Float {
    var width = 0f
    for (hint in hints) {
      if (!isBefore(hint)) break
      width += hint.width
    }
    return width
  }

  companion object {
    val NONE = RowHints(emptyList())

    /** The hints of [highlights] by visual row; one inside a collapsed region does not show. */
    fun byRow(
      highlights: List<Highlight>,
      visual: VisualLines,
      place: (column: Int, Highlight, InlineHint) -> PlacedHint,
    ): Map<Int, RowHints> =
      highlights
        .filter { highlight ->
          highlight.hint != null &&
            visual.collapsed.none { highlight.start > it.start && highlight.start < it.end }
        }
        .groupBy {
          val row = visual.visualRowOf(it.start)
          // After the line, so behind the last row of a wrapped one.
          if (it.hint?.atLineEnd == true) visual.lastRowOfLine(visual.lineOfRow(row)) else row
        }
        .mapValues { (row, onRow) ->
          RowHints(
            onRow
              .map { highlight ->
                val hint = requireNotNull(highlight.hint)
                val offset = if (hint.atLineEnd) visual.row(row).end else highlight.start
                place(visual.columnOf(row, offset), highlight, hint)
              }
              .sortedWith(
                compareBy(
                  { it.column },
                  { !it.hint.relatesToPrecedingText },
                  { -it.hint.priority },
                ),
              ),
          )
        }
  }
}

/** Draws [placed] with its left edge at [left] px. */
internal fun DrawScope.drawHint(placed: PlacedHint, left: Float) {
  val size = placed.size
  placed.background?.let {
    drawRoundRect(
      Color(it),
      Offset(left + size.boxLeft * density, size.boxTop * density),
      Size(size.boxWidth * density, size.boxHeight * density),
      // fillRoundRect's arc of 8 is the corner's diameter.
      CornerRadius(4 * density),
      alpha = HINT_BACKGROUND_ALPHA,
    )
  }
  drawText(
    placed.text,
    topLeft =
      Offset(
        left + size.textLeft * density,
        (size.baseline * density - placed.text.firstBaseline).roundToInt().toFloat(),
      ),
  )
}

/** `HintRenderer.BACKGROUND_ALPHA`. */
private const val HINT_BACKGROUND_ALPHA = 0.55f
