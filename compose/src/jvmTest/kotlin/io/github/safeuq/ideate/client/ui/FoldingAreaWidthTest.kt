package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.GutterIcons
import io.github.safeuq.ideate.client.session.LineNumeration
import kotlin.test.Test
import kotlin.test.assertEquals

/** The folding column's width (EditorGutterComponentImpl.getFoldingAreaWidth). */
class FoldingAreaWidthTest {

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/394
   *
   * Anchor width plus gap when shown.
   */
  @Test
  fun anchorWidthPlusGapWhenShown() {
    // The 9 dp fold icon plus its 2 dp gap; the icon alone with the outline off.
    assertEquals(11, foldingAreaWidth(true))
    assertEquals(9, foldingAreaWidth(false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/395
   *
   * Fold icons shown with or without hover.
   */
  @Test
  fun foldIconsShownWithOrWithoutHover() {
    // updateFoldingOutlineVisibility (EditorGutterComponentImpl.java:488-497): visible under the
    // pointer, or always with "only on hover" off.
    assertEquals(false, foldIconsShown(false, true))
    assertEquals(true, foldIconsShown(true, true))
    assertEquals(true, foldIconsShown(false, false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/396
   *
   * Displayed line number per numeration.
   */
  @Test
  fun displayedLineNumberPerNumeration() {
    // ABSOLUTE: the line's own number, 1-based.
    assertEquals(
      4,
      displayedLineNumber(LineNumeration.ABSOLUTE, row = 3, caretRow = 7, firstLine = 3),
    )
    // RELATIVE: the distance to the caret's row, the caret's row at 0.
    assertEquals(
      4,
      displayedLineNumber(LineNumeration.RELATIVE, row = 3, caretRow = 7, firstLine = 3),
    )
    assertEquals(
      0,
      displayedLineNumber(LineNumeration.RELATIVE, row = 7, caretRow = 7, firstLine = 7),
    )
    assertEquals(
      2,
      displayedLineNumber(LineNumeration.RELATIVE, row = 9, caretRow = 7, firstLine = 9),
    )
    // HYBRID: the caret's row shows its first line's number, the others their distance.
    assertEquals(
      13,
      displayedLineNumber(LineNumeration.HYBRID, row = 7, caretRow = 7, firstLine = 12),
    )
    assertEquals(
      2,
      displayedLineNumber(LineNumeration.HYBRID, row = 9, caretRow = 7, firstLine = 9),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/397
   *
   * Gutter right widths.
   */
  @Test
  fun gutterRightWidths() {
    fun right(
      gutterIcons: Boolean,
      foldingOutline: Boolean,
      isConsole: Boolean = false,
      isEmbedded: Boolean = false,
      pixelsPerDp: Float = 1f,
    ) =
      gutterRight(
        iconAreaLeft = 30f,
        maxGutterIcons = 1,
        gutterIcons = gutterIcons,
        foldingOutline = foldingOutline,
        isConsole = isConsole,
        isEmbedded = isEmbedded,
        gutterGapPx = 4f,
        pixelsPerDp = pixelsPerDp,
      )
    val iconsWidth = GutterIcons.iconsAreaWidth(1, GUTTER_ICON_SIZE, GUTTER_ICON_GAP).toFloat()
    // All on: line numbers' columns (30) + icons + the gap + folding 11 + 6.
    assertEquals(
      GutterRight(iconsWidth.toInt(), 30f + iconsWidth + 4f + 11f + 6f),
      right(true, true),
    )
    // "Show gutter icons" off: the icons column and the gap after it are both 0 (:1262, :1288;
    // :2180-2186).
    assertEquals(GutterRight(0, 47f), right(false, true))
    // "Show folding outline" off: the folding column alone, 9 (foldingAreaWidth).
    assertEquals(
      GutterRight(iconsWidth.toInt(), 30f + iconsWidth + 4f + 9f + 6f),
      right(true, false),
    )
    assertEquals(GutterRight(0, 45f), right(false, false))
    // A console keeps only the empty folding column, 11; an embedded editor an inset of 4.
    assertEquals(GutterRight(iconsWidth.toInt(), 11f), right(true, true, isConsole = true))
    // The icons column follows its own flag even when the console ignores the width.
    assertEquals(GutterRight(0, 11f), right(false, true, isConsole = true))
    assertEquals(GutterRight(iconsWidth.toInt(), 4f), right(true, true, isEmbedded = true))
    // Density 2: dp values double, the gap is already px.
    assertEquals(
      GutterRight(iconsWidth.toInt(), 30f + 2f * (iconsWidth + 11f + 6f) + 4f),
      right(true, true, pixelsPerDp = 2f),
    )
  }
}
