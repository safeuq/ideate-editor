package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.TypeState
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Search Everywhere header's type filter (row 29). */
class SearchFiltersTest {
  private val types =
    listOf(
      TypeState("Java", "expui/fileTypes/java.svg", true),
      TypeState("XML", "expui/fileTypes/xml.svg", false),
    )

  /**
   * `SearchEverywhereFiltersAction.isActive`: the funnel's badge shows while a type is unticked.
   */
  @Test
  fun funnelBadgeWhileATypeIsUnticked() {
    assertEquals(false, typeFilterActive(types, emptyList()))
    assertEquals(true, typeFilterActive(types, listOf("XML")))
    // A hidden name the backend no longer lists doesn't count.
    assertEquals(false, typeFilterActive(types, listOf("Kotlin")))
  }

  /** Each type row has the tick and the type's icon, as `ElementsChooser` draws it. */
  @Test
  fun typeRowsShowTheTickAndTheTypesIcon() {
    var hidden: List<String>? = null
    val rows = typeFilterEntries(types, listOf("XML")) { hidden = it }.filterIsInstance<MenuItem>()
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
