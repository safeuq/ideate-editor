package io.github.safeuq.ideate.client.ui.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ThemeNumbersTest {
  @Test
  fun readsIslandsDarkNumbers() {
    assertEquals(40, ISLANDS_DARK.int("TabbedPane.tabHeight"))
    assertEquals(listOf(8, 12, 8, 12), ISLANDS_DARK.insets("Popup.Advertiser.borderInsets"))
    assertEquals(24, ISLANDS_DARK.int("List.rowHeight"))
    assertEquals(listOf(72, 28), ISLANDS_DARK.size("Button.minimumSize"))
    assertNull(ISLANDS_DARK.int("Made.Up.number"))
  }

  @Test
  fun darculaKeepsTheOldTabHeight() {
    assertEquals(32, DARCULA.int("TabbedPane.tabHeight"))
  }

  @Test
  fun insetsFallBackToTheDefaultWhenTheKeyIsMissing() {
    assertEquals(listOf(6, 20, 6, 20), Islands.insets("Made.Up.insets", listOf(6, 20, 6, 20)))
    assertEquals(
      listOf(6, 20, 6, 20),
      DARCULA.insets("Popup.Advertiser.borderInsets") ?: listOf(6, 20, 6, 20),
    )
  }
}
