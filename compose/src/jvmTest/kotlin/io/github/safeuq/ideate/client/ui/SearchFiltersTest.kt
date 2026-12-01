package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.TypeState
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Search Everywhere header's type filter (row 29). */
class SearchFiltersTest {
  private val types = listOf(TypeState("Java", null, true), TypeState("XML", null, false))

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
}
