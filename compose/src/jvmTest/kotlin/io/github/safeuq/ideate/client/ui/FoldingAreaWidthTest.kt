package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.LineNumeration
import kotlin.test.Test
import kotlin.test.assertEquals

/** The folding column's width (EditorGutterComponentImpl.getFoldingAreaWidth). */
class FoldingAreaWidthTest {

  @Test
  fun anchorWidthPlusGapWhenShown() {
    // The 9 dp fold icon plus its 2 dp gap; the icon alone with the outline off.
    assertEquals(11, foldingAreaWidth(true))
    assertEquals(9, foldingAreaWidth(false))
  }

  @Test
  fun foldIconsShownWithOrWithoutHover() {
    // updateFoldingOutlineVisibility (EditorGutterComponentImpl.java:488-497): visible under the
    // pointer, or always with "only on hover" off.
    assertEquals(false, foldIconsShown(false, true))
    assertEquals(true, foldIconsShown(true, true))
    assertEquals(true, foldIconsShown(false, false))
  }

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
}
