package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Density
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.HintPart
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
  /** The hint's highlighter ([Highlight.id]). */
  val id: Long = 0,
) {
  /**
   * The part [x] px from the hint's left edge; null in its margin and padding (`findEntryAtPoint`).
   */
  fun partAt(x: Float, density: Float): HintPart? {
    val inText = x - size.textLeft * density
    if (inText < 0f || inText >= text.size.width) return null
    var end = 0
    return hint.parts.firstOrNull {
      end += it.text.length
      inText < text.getHorizontalPosition(end, usePrimaryDirection = true)
    }
  }

  /** The parts of [action], px from the text's left edge. */
  fun rangesOf(action: Int): List<ClosedFloatingPointRange<Float>> {
    var end = 0
    return hint.parts.mapNotNull {
      val start = end
      end += it.text.length
      if (it.action != action) null
      else text.getHorizontalPosition(start, true)..text.getHorizontalPosition(end, true)
    }
  }
}

/** The action under a pointer with ⌘ (Ctrl) held (`isHoveredWithCtrl`). */
internal data class HoveredHint(val id: Long, val action: Int)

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
    var nearest = layout.getOffsetForPosition(Offset(x, 0f))
    // In the middle of a line the layout gives a tab's left end for all of its width.
    val text = layout.layoutInput.text
    if (text[nearest.coerceAtMost(length - 1)] == '\t' && x >= (x(nearest) + x(nearest + 1)) / 2)
      nearest++
    else if (nearest > 0 && text[nearest - 1] == '\t' && x < (x(nearest - 1) + x(nearest)) / 2)
      nearest--
    // Under a half, so that rounding never ends between the two halves of a surrogate pair.
    return nearest + ((x - x(nearest)) / charWidth).coerceIn(-0.49f, 0.49f)
  }

  companion object {
    /** shortcut: without the row's bold and italic parts; add them when their widths differ. */
    fun of(
      text: String,
      charWidth: Float,
      measurer: TextMeasurer,
      style: TextStyle,
      tabSize: Int,
      density: Density,
      indent: Float = 0f,
    ) =
      RowColumns(
        charWidth,
        if (text.isPlain()) null
        else measurer.measureRow(AnnotatedString(text), style, charWidth, tabSize, density, indent),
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

  /**
   * To a caret at [column] behind [passed] of the hints there; null for the place a caret gets by
   * its offset alone (`EditorUtil.inlayAwareOffsetToVisualPosition`).
   */
  fun caretShift(column: Int, passed: Int? = null): Float {
    if (passed == null)
      return widthWhile {
        it.column < column || it.column == column && !it.hint.relatesToPrecedingText
      }
    var left = passed
    return widthWhile { it.column < column || it.column == column && left-- > 0 }
  }

  /** How many hints a caret at [column] can stand before or behind: none after the line's end. */
  fun stopsAt(column: Int): Int = hints.count { it.column == column && !it.hint.atLineEnd }

  /** How many of the hints at [column] a caret by its offset alone stands behind. */
  fun passedByDefault(column: Int): Int =
    hints
      .filter { it.column == column && !it.hint.atLineEnd }
      .takeWhile { !it.hint.relatesToPrecedingText }
      .size

  /** How many of the hints at [column] have their middle left of [x] px; null without hints. */
  fun passedAt(column: Int, x: Float, columns: RowColumns): Int? {
    if (stopsAt(column) == 0) return null
    var left = columns.x(column) + endShift(column)
    return hints.count {
      if (it.column != column || it.hint.atLineEnd) return@count false
      left += it.width
      x >= left - it.width / 2
    }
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

  /** The hint at [x] px from the row's start, and the px from the hint's left edge to there. */
  fun hintAt(x: Float, columns: RowColumns): Pair<PlacedHint, Float>? {
    var before = 0f
    for (hint in hints) {
      val left = columns.x(hint.column) + before
      if (x < left) return null
      if (x < left + hint.width) return hint to x - left
      before += hint.width
    }
    return null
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
                compareBy<PlacedHint>({ it.column }, { it.hint.atLineEnd }).thenBy(
                  InlineHint.ORDER,
                ) {
                  it.hint
                },
              ),
          )
        }
  }
}

/** Draws [placed] with its left edge at [left] px; the parts of [link] in [linkColor]. */
internal fun DrawScope.drawHint(
  placed: PlacedHint,
  left: Float,
  link: Int? = null,
  linkColor: Color = Color.Unspecified,
) {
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
  val topLeft =
    Offset(
      left + size.textLeft * density,
      (size.baseline * density - placed.text.firstBaseline).roundToInt().toFloat(),
    )
  val links = link?.let(placed::rangesOf).orEmpty()
  if (links.isEmpty()) return drawText(placed.text, topLeft = topLeft)
  val places =
    Path().apply {
      for (range in links) {
        val from = topLeft.x + range.start
        addRect(Rect(from, 0f, topLeft.x + range.endInclusive, this@drawHint.size.height))
      }
    }
  clipPath(places, ClipOp.Difference) { drawText(placed.text, topLeft = topLeft) }
  clipPath(places) { drawText(placed.text, color = linkColor, topLeft = topLeft) }
}

/** `HintRenderer.BACKGROUND_ALPHA`. */
internal const val HINT_BACKGROUND_ALPHA = 0.55f
