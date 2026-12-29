package io.github.safeuq.ideate.client.ui

/**
 * Visual line ↔ y in px, as IntelliJ's `EditorCoordinateMapper` (`visualLineToYRange`,
 * `visualLineToY`, `yToVisualLine`, reached through `EditorView`). A line starts at `line ×
 * lineHeight` plus the height of the block inlays before it
 * (`InlayModel.getHeightOfBlockElementsBeforeVisualLine`), and a y inside the inlays above a line
 * maps to that line.
 *
 * Every place that turns a line into a y, or a y into a line, goes through this class (issue 460),
 * so a block inlay such as the logpoint box (issue 450) moves all of them together.
 *
 * shortcut: inlays above a line only, which is all the logpoint box needs; add the inlays below a
 * line (`getInlaysHeight(line, false)`) when something sends them.
 */
class EditorCoordinateMapper(
  val lineHeight: Int,
  /** IntelliJ's `getVisibleLineCount`: the editor's visual rows. */
  val visibleLineCount: Int,
  /** Visual line → the total height of the block inlays shown above it. */
  private val blockInlaysAbove: Map<Int, Int> = emptyMap(),
  /** The height of the empty space below the last line ([roomBelowText]). */
  val roomBelow: Int = 0,
) {
  /** `EditorSizeManager.getPreferredHeight`: the text and the empty space below it. */
  val contentHeight: Int
    get() = visualLineToY(visibleLineCount) + roomBelow

  private val inlayLines = blockInlaysAbove.keys.sorted()

  /** `heightsThrough[i]`: the height of the inlays above `inlayLines[0..i]`. */
  private val heightsThrough =
    inlayLines.runningFold(0) { sum, line -> sum + blockInlaysAbove.getValue(line) }.drop(1)

  /** `InlayModel.getHeightOfBlockElementsBeforeVisualLine`: the inlays above lines up to [line]. */
  fun heightOfBlockInlaysBeforeVisualLine(line: Int): Int {
    val count = inlayLines.binarySearch(line).let { if (it >= 0) it + 1 else -it - 1 }
    return if (count == 0) 0 else heightsThrough[count - 1]
  }

  fun visualLineToYRange(line: Int): IntArray {
    val visualLine = maxOf(line, 0)
    val startY = visualLine * lineHeight + heightOfBlockInlaysBeforeVisualLine(visualLine)
    return intArrayOf(startY, startY + lineHeight)
  }

  fun visualLineToY(line: Int): Int = visualLineToYRange(line)[0]

  /**
   * Ideate's own, for its `LazyColumn` (IntelliJ scrolls one tall component instead): a line's item
   * also holds the block inlays above the line, so it starts that much higher than the line.
   */
  fun itemTop(line: Int): Int = visualLineToY(line) - (blockInlaysAbove[line] ?: 0)

  /** The list's scroll position, [firstIndex] at [firstOffset] px, as a y from the top. */
  fun scrollY(firstIndex: Int, firstOffset: Int): Int = itemTop(firstIndex) + firstOffset

  /** The item and the px into it that put [y] at the list's top: [scrollY]'s opposite. */
  fun scrollPosition(y: Int): Pair<Int, Int> {
    val line = yToVisualLine(maxOf(0, y))
    return line to maxOf(0, y) - itemTop(line)
  }

  fun yToVisualLine(y: Int): Int {
    if (y < lineHeight) return 0
    var lineMin = 0
    var yMin = 0
    var lineMax = visibleLineCount - 1
    var yMax = visualLineToY(lineMax + 1)
    if (y >= yMax) return lineMax + 1 + (y - yMax) / lineHeight
    while (lineMin < lineMax) {
      if (yMax - yMin == (lineMax - lineMin + 1) * lineHeight) {
        return lineMin + (y - yMin) / lineHeight
      }
      val lineMid = (lineMin + lineMax) / 2
      val (midStart, midEnd) = visualLineToYRange(lineMid)
      if (y < midStart) {
        val yMidMin = midStart - (blockInlaysAbove[lineMid] ?: 0)
        if (y >= yMidMin) return lineMid
        lineMax = lineMid - 1
        yMax = yMidMin
      } else {
        if (y < midEnd) return lineMid
        lineMin = lineMid + 1
        yMin = midEnd
      }
    }
    return lineMin
  }
}

/**
 * The empty space below an editor's last line (`EditorSizeManager.getPreferredHeight`):
 * [emptyLines] lines, or with [hasPage], "Show virtual space at file bottom", the view but two
 * lines. Never so much that the last line could leave the view.
 */
internal fun roomBelowText(emptyLines: Int, hasPage: Boolean, lineHeight: Int, viewHeight: Int) =
  if (hasPage) maxOf(viewHeight - 2 * lineHeight, 0)
  else (emptyLines * lineHeight).coerceAtMost(maxOf(viewHeight - lineHeight, 0))
