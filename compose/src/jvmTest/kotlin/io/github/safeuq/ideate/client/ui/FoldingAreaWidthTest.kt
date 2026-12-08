package io.github.safeuq.ideate.client.ui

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
}
