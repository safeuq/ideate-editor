package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.kernel.FindInFilesRow

/**
 * Find in Files paging, as IntelliJ's `FindPopupSearchState` plus the row routing of
 * `FindPopupResultsAutoloadHandler` (platform/lang-impl/src/com/intellij/find/impl): a fresh search
 * asks for [pageSize] matches; each load-more pass runs the same query again from the start with
 * the cap half a page larger, keeps the rows already shown in place and adds only the new ones.
 * Confined to the UI thread.
 */
internal class FindInFilesPaging(private val pageSize: Int) {
  /** Per-pass cap; `pageSize` on a fresh search, half a page more on each load-more pass. */
  var currentMaxUsages = pageSize
    private set

  /** The last pass ended below its cap: there are no more matches. */
  var isExhausted = false
    private set

  /** The last load-more pass added no row, so autoload stops; scrolling still loads more. */
  var autoloadStalled = false
    private set

  /** Rows kept at the head of the list from earlier passes. */
  var frozenRowCount = 0
    private set

  private val filePaths = HashSet<String>()
  private val rowKeys = HashSet<String>()
  private var firstResultPath: String? = null
  private var countedBeforePass = 0

  /** The cumulative "N matches" of the label. */
  var matchCount = 0
    private set

  /** The cumulative "in M files" of the label. */
  val fileCount: Int
    get() = filePaths.size

  fun resetForFreshSearch() {
    currentMaxUsages = pageSize
    isExhausted = false
    autoloadStalled = false
    frozenRowCount = 0
    filePaths.clear()
    rowKeys.clear()
    firstResultPath = null
    matchCount = 0
    countedBeforePass = 0
  }

  /** Pins the [rowCount] rows shown and grows the cap by half a page. */
  fun beginLoadMorePass(rowCount: Int) {
    frozenRowCount = rowCount
    currentMaxUsages += pageSize / 2
  }

  /** Call when any pass starts: matches with a lower ordinal were counted by earlier passes. */
  fun beginPass() {
    countedBeforePass = matchCount
  }

  /**
   * `handleIncomingRow`: puts [row], the pass's [ordinal]-th result (0-based), into [rows]. Rows
   * before [frozenRowCount] keep their place; a row already there (by key) is skipped; others go
   * sorted into the rest. Answers where a new row is now, else null.
   */
  fun addRow(rows: MutableList<FindInFilesRow>, row: FindInFilesRow, ordinal: Int): Int? {
    filePaths += row.presentablePath
    if (ordinal >= countedBeforePass) matchCount++
    val key = rowKey(row)
    if (rows.isEmpty()) {
      rows += row
      firstResultPath = row.presentablePath
      rowKeys += key
      return 0
    }
    val frozen = frozenRowCount
    if (frozen > 0 && frozen <= rows.size) {
      if (key in rowKeys) return null
      val at = rows.subList(frozen, rows.size).binarySearch(row, rowComparator)
      if (at >= 0) return null
      rows.add(frozen - (at + 1), row)
      rowKeys += key
      return frozen - (at + 1)
    }
    val at = rows.binarySearch(row, rowComparator)
    if (at >= 0) {
      rows[at] = row
      return null
    }
    rows.add(-(at + 1), row)
    rowKeys += key
    return -(at + 1)
  }

  /** Replace took a row away and moved others: [rows] are the ones to know again when more load. */
  fun rowsMoved(rows: List<FindInFilesRow>) {
    rowKeys.clear()
    rows.mapTo(rowKeys, ::rowKey)
  }

  /** A pass that ended by itself: [occurrences] results came for a cap of [maxUsages]. */
  fun recordPassFinished(loadMore: Boolean, rowCount: Int, occurrences: Int, maxUsages: Int) {
    isExhausted = occurrences < maxUsages
    if (loadMore && rowCount == frozenRowCount) autoloadStalled = true
  }

  /** `rowComparator`: the first result's file first, then path, line, offset. */
  private val rowComparator =
    Comparator<FindInFilesRow> { a, b ->
      val first = firstResultPath
      when {
        a.presentablePath == first && b.presentablePath != first -> -1
        a.presentablePath != first && b.presentablePath == first -> 1
        else -> compareValuesBy(a, b, { it.presentablePath }, { it.line }, { it.navigationOffset })
      }
    }

  private fun rowKey(row: FindInFilesRow) =
    "${row.presentablePath}|${row.line}|${row.navigationOffset}"

  companion object {
    /**
     * `ShowUsagesAction.getUsagesPageSize()`. ponytail: fixed at the default of the advanced
     * setting `ide.usages.page.size` (100); Ideate does not read the backend's advanced settings.
     */
    const val PAGE_SIZE = 100
  }
}

/**
 * `FindPopupPanel.isUserAtBottomWithValue`: less than max(viewport / 2, 50) px is left to scroll.
 */
internal fun nearListEnd(yetToScroll: Int, viewportHeight: Int): Boolean =
  yetToScroll < maxOf(maxOf(viewportHeight, 1) / 2, 50)
