package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.DiffChange
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.UnifiedLineNumbers
import io.github.safeuq.ideate.client.session.VisualLines
import kotlin.math.abs

/**
 * The folds over the unchanged parts of a diff. The client makes them itself, from the changed
 * ranges, as IntelliJ's `FoldingModelSupport` does under JetBrains Client's
 * `SideBySideHighlightingTracker.MyFoldingModel` and `UnifiedHighlightingTracker.MyFoldingModel`.
 */
internal object DiffFolds {
  /** `FoldingModelSupport.PLACEHOLDER`. */
  private const val PLACEHOLDER = "     "

  /** `getRangeShift`: up to three folds inside each other, each leaving more lines of context. */
  private val DEPTHS = listOf(1, 2, 4)

  /** Lines [start] until [end] of one side, 0-based. */
  data class Lines(val start: Int, val end: Int)

  /**
   * One fold (`FoldingModelSupport.FoldedBlock`): its lines on each side, null where a side has
   * under two. Its [id] is the fold region's on every side, so all sides fold together. The blocks
   * of one [group] are the unchanged lines between two changes, the longest first.
   */
  data class Block(val id: Long, val group: Int, val sides: List<Lines?>)

  /**
   * `FoldingBuilderBase.build`: the folds between [changes] for sides of [lineCounts] lines, with
   * [contextRange] lines left at each change; none for -1 ("Disable"). E.g. a change of line 21 in
   * 50 lines with 4 lines of context: 0–17 and 26–50, inside them 0–13 and 30–50, then 0–5 and
   * 38–50.
   */
  fun blocks(changes: List<DiffChange>, lineCounts: List<Int>, contextRange: Int): List<Block> {
    if (contextRange == -1) return emptyList()
    fun startOf(change: DiffChange, side: Int) = if (side == 0) change.start1 else change.start2
    fun endOf(change: DiffChange, side: Int) = if (side == 0) change.end1 else change.end2
    return (0..changes.size).flatMap { group ->
      DEPTHS.mapIndexedNotNull { depth, factor ->
        val shift = contextRange * factor
        val sides = lineCounts.mapIndexed { side, count ->
          val start = changes.getOrNull(group - 1)?.let { endOf(it, side) + shift } ?: 0
          val end = changes.getOrNull(group)?.let { startOf(it, side) - shift } ?: count
          Lines(start.coerceIn(0, count), end.coerceIn(0, count)).takeIf { it.end - it.start >= 2 }
        }
        Block((group * DEPTHS.size + depth).toLong(), group, sides).takeIf {
          sides.any { it != null }
        }
      }
    }
  }

  /**
   * The changed lines of a Unified pane, as changes of its one side: the lines that only one file
   * has. The empty line at the text's end is in neither, and no change.
   */
  fun unifiedChanges(numbers: UnifiedLineNumbers, lineCount: Int): List<DiffChange> = buildList {
    var start = -1
    for (line in 0..lineCount) {
      val isChanged =
        line < lineCount && (numbers.left(line) == null) != (numbers.right(line) == null)
      if (isChanged && start < 0) start = line
      if (!isChanged && start >= 0) {
        add(DiffChange(start, line, start, line))
        start = -1
      }
    }
  }

  /** The fold regions of one [side] over [text], whose lines start at [lineStarts]. */
  fun regions(
    blocks: List<Block>,
    side: Int,
    text: String,
    lineStarts: IntArray,
    isExpanded: (Long) -> Boolean,
  ): List<FoldRegion> = blocks.mapNotNull { block ->
    val lines = block.sides[side] ?: return@mapNotNull null
    val end = if (lines.end < lineStarts.size) lineStarts[lines.end] - 1 else text.length
    FoldRegion(block.id, lineStarts[lines.start], end, PLACEHOLDER, isExpanded(block.id))
  }

  /**
   * The start lines of the separators the divider joins (`MyPaintable.process`): in each group the
   * first fold that is collapsed on both sides.
   */
  fun joined(blocks: List<Block>, isExpanded: (Long) -> Boolean): List<Joined> =
    blocks
      .groupBy { it.group }
      .values
      .mapNotNull { group ->
        group.firstNotNullOfOrNull { block ->
          val left = block.sides[0] ?: return@firstNotNullOfOrNull null
          val right = block.sides[1] ?: return@firstNotNullOfOrNull null
          Joined(block.id, left.start, right.start).takeUnless { isExpanded(block.id) }
        }
      }

  data class Joined(val id: Long, val left: Int, val right: Int)

  /**
   * The states of [blocks] that the [old] ones give them (`FoldingModelSupport.ExpandSuggester`): a
   * fold inside lines that were collapsed is collapsed, one inside lines that were expanded is
   * expanded, and one neither side knows, or the sides differ on, is left out.
   *
   * shortcut: the old lines are not moved by the edit, as IntelliJ's fold regions are. The side
   * that wasn't edited still knows its lines; a Unified pane has no such side, so folds below an
   * edit there start again. Move them with the text's changes if that is a bother.
   */
  fun carried(
    old: List<Block>,
    isExpanded: (Long) -> Boolean,
    blocks: List<Block>,
  ): Map<Long, Boolean> {
    // FoldedGroupState: in each group the longest expanded and the longest collapsed fold.
    val groups = old.groupBy { it.group }.values
    fun stateOf(lines: Lines, side: Int): Boolean? = groups.firstNotNullOfOrNull { group ->
      fun holds(expanded: Boolean) =
        group
          .firstOrNull { it.sides[side] != null && isExpanded(it.id) == expanded }
          ?.sides
          ?.get(side)
          ?.let { it.start <= lines.start && it.end >= lines.end } == true
      if (holds(false)) false else if (holds(true)) true else null
    }
    return blocks
      .mapNotNull { block ->
        val states =
          block.sides.mapIndexedNotNull { side, lines -> lines?.let { stateOf(it, side) } }
        states.distinct().singleOrNull()?.let { block.id to it }
      }
      .toMap()
  }

  /** Where a line is, e.g. "ChangedC > method2()", whose first line is [anchorLine] (-1: none). */
  data class Description(val text: String, val anchorLine: Int)

  /**
   * `FoldingModelSupport.getRangeDescription`: what the fold's last line is in ([atEnd]), unless
   * its first line ([startLine], [atStart]) is in the same.
   */
  fun label(startLine: Int, atStart: Description?, atEnd: Description?): String? =
    when {
      atEnd == null -> null
      atStart == atEnd && !(atEnd.anchorLine != -1 && startLine <= atEnd.anchorLine) -> null
      else -> atEnd.text
    }

  /** [row]'s line; below the last row, as many lines below the last line. */
  fun lineOfRow(visual: VisualLines, row: Int): Int =
    if (row < visual.rowCount) visual.row(row).firstLine
    else visual.row(visual.rowCount - 1).lastLine + 1 + row - visual.rowCount

  /** [line]'s row; below the last line, as many rows below the last row. */
  fun rowOfLine(visual: VisualLines, line: Int): Int =
    visual.rowOfLine(line) + maxOf(0, line - visual.row(visual.rowCount - 1).lastLine)
}

/**
 * How an editor shows its collapsed folds as a diff's separators, in place of placeholders
 * (`FoldingModelSupport.MySeparatorPresentation`).
 */
class FoldSeparators(
  /**
   * The left side: its wave meets the divider at the right edge, this many px (its [DiffGutter])
   * right of the text. Null for the right side.
   */
  internal val mirroredGutter: Float?,
  /** The fold under the mouse pointer, on either side. */
  private val hovered: () -> Long?,
  internal val hover: (Long?) -> Unit,
  internal val expand: (Long) -> Unit,
  /** The label for the fold over lines first to last. */
  private val loadLabel: suspend (first: Int, last: Int) -> String?,
) {
  private val labels = mutableStateMapOf<Pair<Int, Int>, String>()

  internal fun isHovered(region: FoldRegion) = hovered() == region.id

  internal fun isAnyHovered() = hovered() != null

  internal fun label(row: VisualLines.Row): String? = labels[row.firstLine to row.lastLine]

  /** `LazyDescription.compute`: asked once, when the separator is first shown. */
  internal suspend fun load(row: VisualLines.Row) {
    val lines = row.firstLine to row.lastLine
    if (lines !in labels) loadLabel(row.firstLine, row.lastLine)?.let { labels[lines] = it }
  }
}

/**
 * A collapsed fold's row in a diff side (`DiffLineSeparatorRenderer`): a wave over the gutter and
 * the text, with [label] over it where the text starts ([textLeft] px, moved by the [scroll]). A
 * click anywhere on it expands the fold on every side.
 */
@Composable
internal fun SeparatorRow(
  row: VisualLines.Row,
  region: FoldRegion,
  separators: FoldSeparators,
  /** The label's text, in the font and colour of a parameter hint, and the box's colour. */
  label: (String) -> Pair<TextLayoutResult, Long?>,
  scheme: EditorScheme,
  /** px. */
  height: Float,
  textLeft: () -> Float,
  gutterWidth: Float,
  /** Where the wave starts, px. */
  waveLeft: Float,
) {
  LaunchedEffect(separators, region) { separators.load(row) }
  val text = separators.label(row)?.let(label)
  Canvas(
    Modifier.fillMaxWidth()
      .height(with(LocalDensity.current) { height.toDp() })
      .pointerHoverIcon(PointerIcon.Hand)
      .pointerInput(separators, region.id) {
        awaitPointerEventScope {
          while (true) {
            when (awaitPointerEvent().type) {
              PointerEventType.Enter -> separators.hover(region.id)
              PointerEventType.Exit -> separators.hover(null)
            }
          }
        }
      }
      .pointerInput(separators, region.id) {
        detectTapGestures {
          separators.hover(null)
          separators.expand(region.id)
        }
      },
  ) {
    val color = Color(waveColor(scheme))
    val stroke = waveStroke(separators.isHovered(region))
    val wave = wave(separators.mirroredGutter)
    if (text == null)
      return@Canvas clipRect(left = waveLeft) { drawPath(wave, color, style = stroke) }
    val (layout, background) = text
    // drawWithDescription: 5 after the text's start; HintRenderer: 7 on each side of the text, the
    // box 2 inside that.
    val left = textLeft() + 5.dp.toPx()
    val width = layout.size.width + 14.dp.toPx()
    clipRect(left = waveLeft, right = maxOf(left, gutterWidth)) {
      drawPath(wave, color, style = stroke)
    }
    clipRect(left = maxOf(left + width, gutterWidth)) { drawPath(wave, color, style = stroke) }
    clipRect(left = gutterWidth) {
      background?.let {
        drawRoundRect(
          Color(it),
          Offset(left + 2.dp.toPx(), 2.dp.toPx()),
          Size(width - 4.dp.toPx(), size.height - 4.dp.toPx()),
          CornerRadius(4.dp.toPx()),
          alpha = HINT_BACKGROUND_ALPHA,
        )
      }
      drawText(
        layout,
        topLeft = Offset(left + 7.dp.toPx(), (size.height - layout.size.height) / 2),
      )
    }
  }
}

/** The separator's wave in the left side's own gutter, up to the divider. */
internal fun DrawScope.drawSeparatorWave(
  isHovered: Boolean,
  height: Float,
  scheme: EditorScheme,
) = drawPath(wave(0f, height), Color(waveColor(scheme)), style = waveStroke(isHovered))

/** `getStepSize`: a quarter of a wave, a sixth of the divider's width. */
private const val WAVE_STEP = 4

/** `getHeight`: half the wave's height. */
private const val WAVE_HEIGHT = 3

/** `getWaveColor`. */
private fun waveColor(scheme: EditorScheme): Long =
  scheme.color("DIFF_SEPARATOR_WAVE") ?: scheme.color("DIFF_SEPARATORS_BACKGROUND") ?: 0xFF808080

private fun DrawScope.waveStroke(isHovered: Boolean) = Stroke((if (isHovered) 2 else 1).dp.toPx())

/**
 * `DiffLineSeparatorRenderer.createImage`, repeated over the row: high, middle, low, middle, one
 * step apart. At the divider it is in the middle, on its way up from the right side's left edge and
 * down to the left side's right edge, where the connector goes on ([separatorConnector]).
 */
private fun DrawScope.wave(mirroredGutter: Float?, rowHeight: Float = size.height): Path {
  val step = WAVE_STEP.dp.toPx()
  val height = WAVE_HEIGHT.dp.toPx()
  val middle = rowHeight / 2
  // Where a high point is: three steps before the left edge, or one before the right edge.
  val high =
    if (mirroredGutter == null) -3 * step
    else (size.width + mirroredGutter - step) % (4 * step) - 4 * step
  return Path().apply {
    moveTo(high, middle - height)
    var x = high
    while (x < size.width) {
      quadraticTo(x + step / 2, middle - height, x + step, middle)
      quadraticTo(x + step * 1.5f, middle + height, x + step * 2, middle + height)
      quadraticTo(x + step * 2.5f, middle + height, x + step * 3, middle)
      quadraticTo(x + step * 3.5f, middle - height, x + step * 4, middle - height)
      x += step * 4
    }
  }
}

/**
 * `DiffLineSeparatorRenderer.drawConnectorLine`: joins two separators across the divider, from
 * [left] to [right], the y of their middles.
 */
internal fun DrawScope.drawSeparatorConnector(
  left: Float,
  right: Float,
  isHovered: Boolean,
  scheme: EditorScheme,
) {
  val step = WAVE_STEP.dp.toPx()
  val height = WAVE_HEIGHT.dp.toPx()
  val width = size.width
  val path =
    Path().apply {
      moveTo(0f, left)
      if (abs(right - left) / width < 0.2f) {
        val middle = (left + right) / 2
        quadraticTo(step * 0.5f, left + height, step, left + height)
        quadraticTo(step * 1.5f, left + height, step * 2, middle)
        quadraticTo(step * 2.5f, middle - height, width / 2, middle - height)
        quadraticTo(width - step * 2.5f, middle - height, width - step * 2, middle)
        quadraticTo(width - step * 1.5f, right + height, width - step, right + height)
        quadraticTo(width - step * 0.5f, right + height, width, right)
      } else if (left > right) {
        cubicTo(
          step * 0.125f,
          left + height * 0.125f,
          step * 0.125f,
          left + height * 0.5f,
          step * 0.5f,
          left + height * 0.5f,
        )
        cubicTo(
          width - step * 2,
          left + height * 0.5f,
          width - step * 2,
          right + height * 4,
          width,
          right,
        )
      } else {
        cubicTo(
          step * 2,
          left + height * 4,
          step * 2,
          right + height * 0.5f,
          width - step * 0.5f,
          right + height * 0.5f,
        )
        cubicTo(
          width - step * 0.125f,
          right + height * 0.5f,
          width - step * 0.125f,
          right + height * 0.125f,
          width,
          right,
        )
      }
    }
  drawPath(path, Color(waveColor(scheme)), style = waveStroke(isHovered))
}
