package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.kernel.FindInFilesRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonPrimitive

/** Find in Files paging (row 161), as IntelliJ's FindPopupSearchState and its test. */
class FindInFilesPagingTest {
  private val pageSize = 100

  private fun row(path: String, line: Int, offset: Int = line * 10) =
    FindInFilesRow(emptyList(), line, offset, 1, JsonPrimitive(path), path, path, null)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/331
   *
   * The cap grows by half apage per load more pass.
   */
  @Test
  fun theCapGrowsByHalfAPagePerLoadMorePass() {
    val paging = FindInFilesPaging(pageSize)
    assertEquals(100, paging.currentMaxUsages)
    paging.beginLoadMorePass(rowCount = 100)
    assertEquals(150, paging.currentMaxUsages)
    paging.beginLoadMorePass(rowCount = 150)
    assertEquals(200, paging.currentMaxUsages)
    assertEquals(150, paging.frozenRowCount)
    paging.resetForFreshSearch()
    assertEquals(100, paging.currentMaxUsages)
    assertEquals(0, paging.frozenRowCount)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * After Replace moved a match, loading more finds it at its new place and doesn't add it twice.
   */
  @Test
  fun aMovedRowIsNotAddedTwice() {
    val paging = FindInFilesPaging(pageSize)
    val rows = mutableListOf<FindInFilesRow>()
    paging.beginPass()
    paging.addRow(rows, row("a", 1, 10), 0)
    paging.addRow(rows, row("a", 1, 20), 1)
    rows.removeAt(0)
    rows[0] = row("a", 1, 23)
    paging.rowsMoved(rows)
    paging.beginLoadMorePass(rows.size)
    paging.beginPass()
    paging.addRow(rows, row("a", 1, 23), 0)
    assertEquals(listOf(23), rows.map { it.navigationOffset })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/331
   *
   * A pass that stops short of its cap has found everything.
   */
  @Test
  fun aPassThatStopsShortOfItsCapHasFoundEverything() {
    val paging = FindInFilesPaging(pageSize)
    paging.recordPassFinished(loadMore = false, rowCount = 3, occurrences = 3, maxUsages = 100)
    assertTrue(paging.isExhausted)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/331
   *
   * A pass that reaches its cap has more to find.
   */
  @Test
  fun aPassThatReachesItsCapHasMoreToFind() {
    val paging = FindInFilesPaging(pageSize)
    paging.recordPassFinished(loadMore = false, rowCount = 100, occurrences = 100, maxUsages = 100)
    assertFalse(paging.isExhausted)
    assertFalse(paging.autoloadStalled)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/331
   *
   * A load more pass that added rows is worth chaining into another.
   */
  @Test
  fun aLoadMorePassThatAddedRowsIsWorthChainingIntoAnother() {
    val paging = FindInFilesPaging(pageSize)
    paging.beginLoadMorePass(rowCount = 100)
    paging.recordPassFinished(loadMore = true, rowCount = 104, occurrences = 150, maxUsages = 150)
    assertFalse(paging.autoloadStalled)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/331
   *
   * A load more pass that added no row stops the chain but is not exhausted.
   */
  @Test
  fun aLoadMorePassThatAddedNoRowStopsTheChainButIsNotExhausted() {
    val paging = FindInFilesPaging(pageSize)
    paging.beginLoadMorePass(rowCount = 1)
    paging.recordPassFinished(loadMore = true, rowCount = 1, occurrences = 150, maxUsages = 150)
    assertTrue(paging.autoloadStalled)
    assertFalse(paging.isExhausted)
    paging.resetForFreshSearch()
    assertFalse(paging.autoloadStalled)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/331
   *
   * A load more pass keeps shown rows skips them by key and counts only new matches.
   */
  @Test
  fun aLoadMorePassKeepsShownRowsSkipsThemByKeyAndCountsOnlyNewMatches() {
    val paging = FindInFilesPaging(pageSize)
    val rows = mutableListOf<FindInFilesRow>()
    paging.beginPass()
    listOf(row("b", 1), row("a", 2), row("a", 1)).forEachIndexed { at, it ->
      paging.addRow(rows, it, at)
    }
    // The first result's file first, then path and line.
    assertEquals(listOf("b" to 1, "a" to 1, "a" to 2), rows.map { it.presentablePath to it.line })
    assertEquals(3, paging.matchCount)

    paging.beginLoadMorePass(rows.size)
    paging.beginPass()
    listOf(row("b", 1), row("a", 1), row("a", 2), row("c", 5), row("a", 0)).forEachIndexed { at, it
      ->
      paging.addRow(rows, it, at)
    }
    assertEquals(
      listOf("b" to 1, "a" to 1, "a" to 2, "a" to 0, "c" to 5),
      rows.map { it.presentablePath to it.line },
    )
    assertEquals(5, paging.matchCount)
    assertEquals(3, paging.fileCount)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/331
   *
   * Load more starts within half the viewport or fifty pixels of the end.
   */
  @Test
  fun loadMoreStartsWithinHalfTheViewportOrFiftyPixelsOfTheEnd() {
    assertTrue(nearListEnd(yetToScroll = 199, viewportHeight = 400))
    assertFalse(nearListEnd(yetToScroll = 200, viewportHeight = 400))
    assertTrue(nearListEnd(yetToScroll = 49, viewportHeight = 40))
    assertFalse(nearListEnd(yetToScroll = 50, viewportHeight = 40))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/331
   *
   * The label follows find bundle.
   */
  @Test
  fun theLabelFollowsFindBundle() {
    assertEquals("100+ matches in 7+ files", matchCountText(100, 7, incomplete = true))
    assertEquals("1+ match in 1+ file", matchCountText(1, 1, incomplete = true))
    assertEquals("42 matches in 7 files", matchCountText(42, 7, incomplete = false))
    assertEquals("1 match in 1 file", matchCountText(1, 1, incomplete = false))
  }
}
