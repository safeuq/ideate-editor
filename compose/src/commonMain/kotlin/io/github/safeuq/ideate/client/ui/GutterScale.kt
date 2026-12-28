package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.EditorFont
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The sizes of the gutter's parts for an editor's font, in dp. They follow the line's height as in
 * `EditorGutterComponentImpl`: `EditorImpl.getScale` is the height without the line spacing, over
 * 18 (`ide.new.ui.editor.normalized.line.height`). Icons and their columns keep their size up to a
 * tenth of difference (`EditorUIUtil.getEditorScaleFactor`); the gaps never change.
 *
 * Example, JetBrains Mono with line spacing 1.2: size 13 has lines of 22, so 1.02 and icons of 14;
 * size 20 has lines of 33, so 1.53 and icons of 21.4.
 */
internal data class GutterScale(
  private val line: EditorLineMetrics,
  private val lineSpacing: Float,
) {
  private val scale = line.lineHeight / lineSpacing / 18
  private val iconScale = if (abs(1 - scale) > 0.10f) scale else 1f

  /** A gutter icon as it is drawn, and the whole units it takes. */
  val iconSize = 14 * iconScale
  val iconWidth = ceil(iconSize).toInt()

  val foldIconSize = 9 * iconScale

  /** `FREE_PAINTERS_LEFT_AREA_WIDTH` and 2: the room left of the icons for coverage's marks. */
  val fillArea = scaled(8) + 2

  /** `getExtraRightFreePaintersAreaWidth`: the change markers' column, before the last 1. */
  val changesArea = scaled(8)
  val changesAreaFromRight = changesArea + 1

  /** `LineStatusMarkerDrawUtil.getGutterArea` and `getTriangleHeight`. */
  val changeWidth = scaled(4)
  val deletedHalfHeight = scaled(5)

  /** From the fold icons' column to the gutter's right edge. */
  val foldingFromRight = foldingAreaWidth(outlineShown = true) + changesAreaFromRight

  /** `EditorUIUtil.scaleWidth`. */
  fun width(units: Int): Int = (iconScale * units).toInt()

  /**
   * `getFoldingAreaWidth`: the fold icon, and 2 more while the outline is shown ("Show code folding
   * outline").
   */
  fun foldingAreaWidth(outlineShown: Boolean): Int = scaled(9) + if (outlineShown) 2 else 0

  /** `getTextAlignmentShift`: a gutter icon's top in its line. */
  val iconTop = max((line.lineHeight - iconWidth) / 2, line.baseline - iconWidth)

  /** `getFoldingIconY`. */
  val foldIconTop = ((line.lineHeight - ceil(foldIconSize)) / 2 + 0.5f).toInt()

  /** `EditorGutterComponentImpl.scaleWithEditor`. */
  private fun scaled(units: Int): Int = (units * scale).roundToInt()

  companion object {
    fun of(font: EditorFont): GutterScale =
      GutterScale(EditorLineMetrics.of(font.size, font.lineSpacing), font.lineSpacing)
  }
}
