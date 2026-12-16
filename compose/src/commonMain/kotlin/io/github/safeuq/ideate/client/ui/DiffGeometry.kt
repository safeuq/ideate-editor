package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.geometry.Offset
import com.jetbrains.rd.ide.model.DiffMarkerType
import io.github.safeuq.ideate.client.session.DiffChange

/**
 * The pure parts of a diff tab's divider and synced scrolling (docs/plans/diff-viewer.md, 05:38
 * addendum): IntelliJ's `DiffDrawUtil.drawCurveTrapezium` and `BaseSyncScrollable.transferLine`.
 */
object DiffGeometry {
  /**
   * `DiffDrawUtil.CTRL_PROXIMITY_X`: the curves' control points sit at 30 % and 70 % of the width.
   */
  private const val CONTROL_PROXIMITY = 0.3f

  fun type(change: DiffChange): DiffMarkerType =
    when {
      change.start1 == change.end1 -> DiffMarkerType.INSERTED
      change.start2 == change.end2 -> DiffMarkerType.DELETED
      else -> DiffMarkerType.MODIFIED
    }

  /** [change] seen from the right side: its left and right swapped. */
  fun swapped(change: DiffChange) =
    DiffChange(change.start2, change.end2, change.start1, change.end1)

  /**
   * The line on the other side matching [line] (`BaseSyncScrollable.transferLine`), through the
   * change at or before it, or unchanged when there is none. With `DiffChange(7, 7, 7, 9)` (two
   * lines inserted after line 7): 7 → 7, 8 → 10, 3 → 3.
   */
  fun transferLine(line: Int, changes: List<DiffChange>): Int {
    val change = changes.lastOrNull { it.start1 <= line } ?: return line
    return when {
      line == change.start1 -> change.start2
      line == change.end1 -> change.end2
      line > change.end1 -> line - change.end1 + change.end2
      else -> minOf(change.start2 + (line - change.start1), change.end2)
    }
  }

  /**
   * The y of [line]'s top in a side, from its first visible line ([firstIndex] at [firstOffset]
   * px): every line has the same height, so lines off screen are counted on from it. It does not go
   * through [EditorCoordinateMapper] because diff sides get no block inlays.
   */
  fun lineY(line: Int, firstIndex: Int, firstOffset: Float, lineHeight: Float): Float =
    firstOffset + (line - firstIndex) * lineHeight

  /**
   * `drawCurveTrapezium` in a divider [width] wide: the outline from the left top to the right top
   * by a cubic curve, down the right edge, and back along the bottom curve. Eight points: start,
   * two control points, end, for the top curve, then the same for the bottom curve.
   */
  fun curveTrapezium(
    width: Float,
    leftTop: Float,
    leftBottom: Float,
    rightTop: Float,
    rightBottom: Float,
  ): List<Offset> =
    curve(width, leftTop, rightTop) + curve(width, leftBottom, rightBottom).reversed()

  /** The 1 px middle curve, so a steep shape never vanishes. */
  fun middleCurve(
    width: Float,
    leftTop: Float,
    leftBottom: Float,
    rightTop: Float,
    rightBottom: Float,
  ): List<Offset> = curve(width, (leftTop + leftBottom) / 2, (rightTop + rightBottom) / 2)

  private fun curve(width: Float, left: Float, right: Float) =
    listOf(
      Offset(0f, left),
      Offset(width * CONTROL_PROXIMITY, left),
      Offset(width * (1 - CONTROL_PROXIMITY), right),
      Offset(width, right),
    )
}
