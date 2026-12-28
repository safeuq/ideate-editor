package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.session.EditorFont
import io.github.safeuq.ideate.client.session.GutterIcons
import io.github.safeuq.ideate.client.session.LineNumeration
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import kotlin.math.roundToInt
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
    val scale = GutterScale.of(EditorFont(size = 12f))
    assertEquals(11, scale.foldingAreaWidth(true))
    assertEquals(9, scale.foldingAreaWidth(false))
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
        scale = GutterScale.of(EditorFont(size = 12f)),
      )
    val iconsWidth = GutterIcons.iconsAreaWidth(1, 14, GUTTER_ICON_GAP).toFloat()
    // All on: line numbers' columns (30) + icons + the gap + folding 11 + 9.
    assertEquals(
      GutterRight(iconsWidth.toInt(), 30f + iconsWidth + 4f + 11f + 9f),
      right(true, true),
    )
    // "Show gutter icons" off: the icons column and the gap after it are both 0 (:1262, :1288;
    // :2180-2186).
    assertEquals(GutterRight(0, 50f), right(false, true))
    // "Show folding outline" off: the folding column alone, 9 (foldingAreaWidth).
    assertEquals(
      GutterRight(iconsWidth.toInt(), 30f + iconsWidth + 4f + 9f + 9f),
      right(true, false),
    )
    assertEquals(GutterRight(0, 48f), right(false, false))
    // A console keeps only the empty folding column, 11; an embedded editor an inset of 4.
    assertEquals(GutterRight(iconsWidth.toInt(), 11f), right(true, true, isConsole = true))
    // The icons column follows its own flag even when the console ignores the width.
    assertEquals(GutterRight(0, 11f), right(false, true, isConsole = true))
    assertEquals(GutterRight(iconsWidth.toInt(), 4f), right(true, true, isEmbedded = true))
    // Density 2: dp values double, the gap is already px.
    assertEquals(
      GutterRight(iconsWidth.toInt(), 30f + 2f * (iconsWidth + 11f + 9f) + 4f),
      right(true, true, pixelsPerDp = 2f),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1003
   *
   * The gutter grows with the font as measured in JetBrains Client with two-digit numbers.
   */
  @Test
  fun gutterGrowsWithTheFont() {
    // Font size, the numbers' width (at size - 1), and what the client shows: the icon's left edge
    // and top, the fold icon's, and the gutter's width.
    for ((size, numbers, expected) in
      listOf(
        Triple(12f, 14, listOf(28, 3, 47, 6, 67)),
        Triple(13f, 14, listOf(28, 4, 47, 7, 67)),
        Triple(16f, 18, listOf(32, 4, 56, 8, 80)),
        Triple(20f, 23, listOf(37, 5, 66, 10, 95)),
      )) {
      val scale = GutterScale.of(EditorFont(size = size))
      val iconAreaLeft = 4 + 4 + maxOf(scale.iconWidth, numbers) + 4
      val gutter =
        gutterRight(
          iconAreaLeft.toFloat(),
          maxGutterIcons = 1,
          gutterIcons = true,
          foldingOutline = true,
          isConsole = false,
          isEmbedded = false,
          gutterGapPx = scale.width(4).toFloat(),
          pixelsPerDp = 1f,
          scale = scale,
        )
      val width = gutter.gutterWidth.toInt()
      assertEquals(
        expected,
        listOf(
          iconAreaLeft + 2,
          scale.iconTop,
          width - scale.foldingFromRight,
          scale.foldIconTop,
          width,
        ),
        "size $size",
      )
    }
    // The coverage marks' room: 8 and 2 at size 13, 12 and 2 at size 20.
    assertEquals(10, GutterScale.of(EditorFont(size = 13f)).fillArea)
    assertEquals(14, GutterScale.of(EditorFont(size = 20f)).fillArea)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1003
   *
   * Two digits of 14.4 have a column of 14, also at a density where 14.4 isn't whole pixels.
   */
  @Test
  fun numberColumnIsRoundedOnce() {
    val sizes = (20..40).map { it / 2f }
    var expected = emptyList<Float>()
    var actual = emptyList<Float>()
    showUi(
      400,
      240,
      {
        CompositionLocalProvider(LocalDensity provides Density(2f)) {
          val measurer = rememberTextMeasurer()
          val scale = GutterScale.of(EditorFont(size = 13f))
          val styles = sizes.map { TextStyle(fontFamily = testFonts.editor, fontSize = it.sp) }
          expected = styles.map {
            // Nearly unrounded, from 1000 digits; 2 px a dp.
            val twoDigits = measurer.measure("9".repeat(1000), it).size.width / 500f / 2
            maxOf(scale.iconWidth, twoDigits.roundToInt()) * 2f
          }
          actual = styles.map { LocalDensity.current.numberColumnWidth(20, measurer, it, scale) }
        }
      },
    ) {
      waitForIdle()
      assertEquals(expected, actual)
    }
  }
}
