package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** The Search Everywhere header's type filter (row 29). */
class SearchFiltersTest {
  private val types =
    listOf(
      FilterChoice("Java", "Java", "expui/fileTypes/java.svg"),
      FilterChoice("XML", "XML", "expui/fileTypes/xml.svg"),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * `SearchEverywhereFiltersAction.isActive`: the funnel's badge shows while a type is unticked.
   */
  @Test
  fun funnelBadgeWhileATypeIsUnticked() {
    assertEquals(false, filterActive(types, emptyList()))
    assertEquals(true, filterActive(types, listOf("XML")))
    // A hidden name the backend no longer lists doesn't count.
    assertEquals(false, filterActive(types, listOf("Kotlin")))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * Each type row has the tick and the type's icon, as `ElementsChooser` draws it.
   */
  @Test
  fun typeRowsShowTheTickAndTheTypesIcon() {
    var hidden: List<String>? = null
    val rows = filterEntries(types, listOf("XML")) { hidden = it }.filterIsInstance<MenuItem>()
    assertEquals(
      listOf(
        Triple("Java", true, "expui/fileTypes/java.svg"),
        Triple("XML", false, "expui/fileTypes/xml.svg"),
      ),
      rows.take(2).map { Triple(it.label, it.checked, it.labelIconPath) },
    )
    rows[0].onClick()
    assertEquals(listOf("XML", "Java"), hidden)
  }
}
