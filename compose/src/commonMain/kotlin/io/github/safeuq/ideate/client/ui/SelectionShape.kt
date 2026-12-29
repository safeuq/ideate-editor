package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import io.github.safeuq.ideate.client.session.DiffMarks
import io.github.safeuq.ideate.client.session.EditorCaret
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.VisualLines
import kotlin.math.abs
import kotlin.math.roundToLong

/** A selected part of a row, px from the text's left edge. */
internal data class SelectedPart(val left: Float, val right: Float)

/** The selected [parts] of a row, and those of what touches it [above] and [below]. */
@Immutable
internal data class SelectedRow(
  val parts: List<SelectedPart>,
  val above: List<SelectedPart>,
  val below: List<SelectedPart>,
)

/**
 * The selection as the Islands themes show it: as wide as the text, with round corners
 * (`EditorPainter.paintBackground` with `shouldUseNewSelection`, which collects the parts for
 * `SelectionVisualModel`). Asked only for the rows in view; each looks at its two neighbours.
 */
internal class SelectedRows(
  private val carets: List<EditorCaret>,
  private val visual: VisualLines,
  /**
   * `selectionExtensionWidth`: how far a selected line's end reaches, so that empty lines show too.
   */
  private val extension: Float,
  /** The room of the sign behind a row that a soft wrap ends. */
  private val wrapSignWidth: Float,
  /** The x of a caret at a column of a row. */
  private val caretX: (row: Int, column: Int) -> Float,
  /** The x behind a row's text and the hints in it. */
  private val textEnd: (row: Int) -> Float,
  /** What stands above a row's text, as Code Vision's entries. */
  private val hasGapAbove: (row: Int) -> Boolean,
  /** The x behind the Code Vision entries above a row; null when something else is there. */
  private val visionEnd: (row: Int) -> Float?,
) {
  /** For the text of [row]. */
  fun ofText(row: Int) =
    SelectedRow(
      textParts(row),
      if (hasGapAbove(row)) visionParts(row) else textParts(row - 1),
      if (hasGapAbove(row + 1)) visionParts(row + 1) else textParts(row + 1),
    )

  /** For the Code Vision entries above [row]. */
  fun ofVisions(row: Int) = SelectedRow(visionParts(row), textParts(row - 1), textParts(row))

  private fun textParts(row: Int): List<SelectedPart> {
    if (row !in 0 until visual.rowCount) return emptyList()
    val visualRow = visual.row(row)
    val start = visualRow.start
    val end = visualRow.end
    fun column(offset: Int) = visualRow.columnOf(offset).coerceIn(0, visualRow.length)
    val parts = carets.mapNotNull { caret ->
      if (!caret.hasSelection || caret.selectionStart > end || caret.selectionEnd < start)
        return@mapNotNull null
      // The place of a soft wrap is on the row after it.
      val atWrap = visualRow.endsWithWrap
      if (atWrap && caret.selectionStart == end) return@mapNotNull null
      // Over a soft wrap: the sign's place behind the row, and the wrapped row's indent
      // (paintSelectionOnSecondSoftWrapLineIfNecessary, …OnFirst…).
      val left =
        if (visualRow.wrap != null && caret.selectionStart < start) 0f
        else caretX(row, column(maxOf(caret.selectionStart, start)))
      val right =
        when {
          atWrap && caret.selectionEnd >= end -> textEnd(row) + wrapSignWidth
          caret.selectionEnd > end -> textEnd(row) + extension
          else -> caretX(row, column(caret.selectionEnd))
        }
      if (right > left) SelectedPart(left, right) else null
    }
    return joined(parts)
  }

  /**
   * `SelectionInlayQueries`: only when the text before them and the text under them is selected.
   */
  private fun visionParts(row: Int): List<SelectedPart> {
    if (row !in 0 until visual.rowCount) return emptyList()
    val start = visual.row(row).start
    if (carets.none { it.selectionStart < start && it.selectionEnd > start }) return emptyList()
    val end = visionEnd(row) ?: return emptyList()
    return listOf(SelectedPart(0f, end + extension))
  }
}

/** Parts that touch are one (`SelectionLine.add`). */
internal fun joined(parts: List<SelectedPart>): List<SelectedPart> {
  if (parts.size < 2) return parts
  val result = mutableListOf<SelectedPart>()
  for (part in parts.sortedBy { it.left }) {
    val last = result.lastOrNull()
    if (last != null && part.left <= last.right + SAME_PLACE)
      result[result.lastIndex] = SelectedPart(last.left, maxOf(last.right, part.right))
    else result += part
  }
  return result
}

/**
 * How far (px) the round corner of an edge at [x] reaches sideways: into the part (positive), out
 * of it over the neighbour's edge (negative), or 0 for a straight edge that goes on in the
 * [neighbour] row (`SelectionVisualModel.cornerType`).
 */
internal fun cornerReach(
  neighbour: List<SelectedPart>,
  x: Float,
  isLeft: Boolean,
  radius: Float,
): Float {
  val distance =
    neighbour
      .map { (if (isLeft) it.left else it.right) - x }
      .filter { abs(it) < 2 * radius }
      .minByOrNull { abs(it) }
  return when {
    distance != null && abs(distance) < SAME_PLACE -> 0f
    distance != null -> (if (isLeft) distance else -distance) / 2
    neighbour.any { x > it.left + SAME_PLACE && x < it.right - SAME_PLACE } -> -radius
    else -> radius
  }
}

/** Draws [row] over the whole height; x = 0 is the text's left edge. */
internal fun DrawScope.drawSelectedRow(row: SelectedRow, color: Color, lineHeight: Float) {
  val radius = lineHeight / 6
  for (part in row.parts) {
    val path = Path()
    fun corner(neighbour: List<SelectedPart>, isLeft: Boolean, isTop: Boolean) {
      val x = if (isLeft) part.left else part.right
      val y = if (isTop) 0f else size.height
      val inward = cornerReach(neighbour, x, isLeft, radius).let { if (isLeft) it else -it }
      val side = Offset(x, if (isTop) y + radius else y - radius)
      val across = Offset(x + inward, y)
      // Clockwise: a left top and a right bottom corner come from the side.
      val (from, to) = if (isLeft == isTop) side to across else across to side
      if (path.isEmpty) path.moveTo(from.x, from.y) else path.lineTo(from.x, from.y)
      path.quadraticTo(x, y, to.x, to.y)
    }
    corner(row.above, isLeft = true, isTop = true)
    corner(row.above, isLeft = false, isTop = true)
    corner(row.below, isLeft = false, isTop = false)
    corner(row.below, isLeft = true, isTop = false)
    path.close()
    drawPath(path, color)
  }
}

/**
 * `SelectionModelImpl.getTextAttributes`: the selection is grey where the focus isn't. A scheme
 * without a colour for that gets one mixed from the other and its background.
 */
internal fun EditorScheme.selectionBackground(isActive: Boolean): Color? {
  val active = color("SELECTION_BACKGROUND")
  val shown =
    if (isActive) active
    else
      color("SELECTION_BACKGROUND_INACTIVE")
        ?: active?.let { DiffMarks.mix(background, desaturated(it), 0.3) }
  return shown?.let { Color(it) }
}

/** `ColorUtil.desaturate` by two tones, each a saturation divided by 1.1. */
private fun desaturated(color: Long): Long {
  val channels = listOf(16, 8, 0).associateWith { (color shr it) and 0xFF }
  val brightest = channels.values.max()
  return channels.entries.fold(color and 0xFF000000) { result, (shift, channel) ->
    result or ((brightest - ((brightest - channel) / (1.1 * 1.1)).roundToLong()) shl shift)
  }
}

private const val SAME_PLACE = 0.01f
