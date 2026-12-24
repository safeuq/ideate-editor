package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.VisualLines
import kotlin.test.Test
import kotlin.test.assertEquals

/** The editor find bar (row 161): sideways scroll past a fold, and find states of closed tabs. */
class FindRow161Test {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/331
   *
   * A match after acollapsed fold on its row is placed by drawn column.
   */
  @Test
  fun aMatchAfterACollapsedFoldOnItsRowIsPlacedByDrawnColumn() {
    // "ab{0123456789}cd" with the braces' body collapsed to "{...}": "cd" is drawn at column 7.
    val text = "ab{0123456789}cd"
    val fold = FoldRegion(1, 2, 14, "{...}", expanded = false)
    val visual = VisualLines(intArrayOf(0), text.length, listOf(fold))
    assertEquals(70f to 90f, matchXs(visual, 0, 14..15, RowColumns(10f, null)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/331
   *
   * Find states of closed tabs are dropped.
   */
  @Test
  fun findStatesOfClosedTabsAreDropped() {
    val places = EditorPlaces()
    for (path in listOf("a", "b")) places.of(path).find.open = true
    places.keep(setOf("a"))
    assertEquals(listOf(true, false), listOf("a", "b").map { places.of(it).find.open })
  }
}
