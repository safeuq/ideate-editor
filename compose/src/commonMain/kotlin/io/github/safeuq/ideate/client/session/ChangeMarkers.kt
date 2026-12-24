package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.ui.EditorCoordinateMapper
import kotlinx.serialization.Serializable

/**
 * A VCS change marker: a `VcsGutterMarkHighlighterModel` (vcs protocol split jar) with its document
 * offsets and its `type`, one of IntelliJ's `Range` constants ([ChangeMarkers.MODIFIED], …).
 */
@Serializable data class ChangeMarker(val id: Long, val start: Int, val end: Int, val type: Byte)

/**
 * A marker's lines, as JetBrains Client's `FrontendVcsGutterMarkRenderer.createLstRange` builds its
 * `VcsLineRange`: [line1] until [line2] (exclusive); a deleted range has none ([line1] == [line2]),
 * drawn between lines.
 */
data class ChangeLines(val marker: ChangeMarker, val line1: Int, val line2: Int) {
  /** `Range.hasVcsLines`: there is old text (not an added range). */
  val hasOldText: Boolean
    get() = marker.type != ChangeMarkers.INSERTED

  val isEmpty: Boolean
    get() = line1 == line2
}

/** The VCS change markers in the gutter (row 155 group C, docs/plans/gutter-icons.md). */
object ChangeMarkers {
  /**
   * IntelliJ's `com.intellij.openapi.vcs.ex.Range` types, as `VcsGutterMarkHighlighterModel.type`.
   */
  const val EQUAL: Byte = 0
  const val MODIFIED: Byte = 1
  const val INSERTED: Byte = 2
  const val DELETED: Byte = 3

  /** The popup toolbar's actions, as `FrontendVcsGutterMarkRenderer.showHintAt` lists them. */
  const val ROLLBACK_ACTION = "Vcs.RollbackChangedLines"
  const val SHOW_DIFF_ACTION = "Vcs.ShowDiffChangedLines"

  /**
   * The marker column: IntelliJ's `gutter.vcs.changes.width` (4) in the last 8 + 1 of the gutter.
   */
  const val WIDTH = 4
  /** `getGutterArea`: 1 for brace highlighters, + 2 (IDEA-286352), from the extra area's left. */
  const val LEFT_IN_AREA = 3
  /**
   * The extra right free painters area (8) and the 1 gap after it, from the gutter's right edge.
   */
  const val AREA_FROM_RIGHT = 9
  /** `getTriangleHeight` in the new UI: a deleted range is 2 × 5 − 2 high around its line edge. */
  const val DELETED_HALF_HEIGHT = 5
  /** `getHoveredMarkerExtraWidth`: a hovered marker grows this much to the left. */
  const val HOVER_EXTRA_WIDTH = 3

  /** `LineStatusMarkerColorScheme.getColor`: the editor scheme's colour key of a marker. */
  fun colorKey(type: Byte): String =
    when (type) {
      INSERTED -> "ADDED_LINES_COLOR"
      DELETED -> "DELETED_LINES_COLOR"
      MODIFIED -> "MODIFIED_LINES_COLOR"
      EQUAL -> "WHITESPACES_MODIFIED_LINES_COLOR"
      else -> error("Unknown change type $type")
    }

  /**
   * `VcsMarkerTextAttributes.getErrorStripeColor` →
   * `LineStatusMarkerColorScheme.getErrorStripeColor`: the attributes key whose stripe colour marks
   * the scrollbar; none for a whitespace-only change.
   */
  fun stripeKey(type: Byte): String? =
    when (type) {
      INSERTED -> "DIFF_INSERTED"
      DELETED -> "DIFF_DELETED"
      MODIFIED -> "DIFF_MODIFIED"
      else -> null
    }

  /**
   * `createLstRange`: line1 = the start's line; line2 = line1 for a deletion, else end's line + 1.
   */
  fun lines(marker: ChangeMarker, lineOf: (Int) -> Int): ChangeLines {
    val line1 = lineOf(marker.start)
    val line2 = if (marker.type == DELETED) line1 else lineOf(marker.end) + 1
    return ChangeLines(marker, line1, line2)
  }

  /**
   * The painted span, px from the document's top (`paintRect` / `paintTriangle`, new UI; the lines'
   * tops from `DiffDrawUtil.lineToY`, which is `visualLineToY`): a bar 1 in from its lines' edges,
   * or a deleted range's short bar across the edge above [ChangeLines.line1] (kept inside the
   * document at the top).
   */
  fun paintedSpan(
    range: ChangeLines,
    mapper: EditorCoordinateMapper,
    unit: Float,
  ): ClosedFloatingPointRange<Float> {
    val top = mapper.visualLineToY(range.line1).toFloat()
    if (!range.isEmpty) return top + unit..mapper.visualLineToY(range.line2) - unit
    val half = DELETED_HALF_HEIGHT * unit
    val y = maxOf(top, half)
    return y - half + unit..y + half - unit
  }

  /** The lines a marker paints on: its own, a deleted range's the two around its edge. */
  fun paintedLines(range: ChangeLines): IntRange =
    if (range.isEmpty) maxOf(0, range.line1 - 1)..range.line1 else range.line1 until range.line2

  /**
   * The marker under [y] (px from the document's top), as `LineStatusMarkerDrawUtil.isBlockUnderY`:
   * its lines, a deleted range a third of a line around its edge.
   */
  fun at(ranges: List<ChangeLines>, y: Float, mapper: EditorCoordinateMapper): ChangeLines? {
    val gap = mapper.lineHeight / 3
    return ranges.firstOrNull { range ->
      var top = mapper.visualLineToY(range.line1).toFloat()
      var bottom = mapper.visualLineToY(range.line2).toFloat()
      if (range.isEmpty) {
        top -= gap
        bottom += gap
      }
      top <= y && y < bottom
    }
  }

  /** `Block.isSelectedByLine`. */
  private fun ChangeLines.selectedBy(line: Int) =
    line in line1 until line2 || (isEmpty && line == line1)

  /** `getNextRange(line)`: the first range ending after [line] that [line] is not in. */
  fun next(ranges: List<ChangeLines>, line: Int): ChangeLines? =
    ranges.sortedBy { it.line1 }.firstOrNull { line < it.line2 && !it.selectedBy(line) }

  /** `getPrevRange(line)`: the last range starting before [line] that [line] is not in. */
  fun previous(ranges: List<ChangeLines>, line: Int): ChangeLines? =
    ranges.sortedBy { it.line1 }.lastOrNull { line > it.line1 && !it.selectedBy(line) }

  /**
   * Whether [next] finds one from the caret's line. By offsets, because the main menu asks at every
   * change of the state and the lines would have to be counted for it.
   */
  fun hasNext(file: EditorFile): Boolean {
    if (file.changeMarkers.isEmpty()) return false
    val lineEnd = file.text.indexOf('\n', file.caret)
    return lineEnd >= 0 && file.changeMarkers.any { it.start > lineEnd }
  }

  /** Whether [previous] finds one from the caret's line, as [hasNext]. */
  fun hasPrevious(file: EditorFile): Boolean {
    if (file.changeMarkers.isEmpty() || file.caret == 0) return false
    val lineStart = file.text.lastIndexOf('\n', file.caret - 1) + 1
    return file.changeMarkers.any { (if (it.type == DELETED) it.start else it.end) < lineStart }
  }

  /**
   * The popup's editor rows: the old text's lines (the backend's answer ends with the last line's
   * newline); none for an added range, whose popup is the toolbar alone.
   */
  fun popupRows(range: ChangeLines, oldText: String?): List<String> =
    if (!range.hasOldText || oldText == null) emptyList()
    else oldText.removeSuffix("\n").split("\n")
}
