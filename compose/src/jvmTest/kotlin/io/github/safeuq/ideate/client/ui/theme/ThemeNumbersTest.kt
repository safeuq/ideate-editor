package io.github.safeuq.ideate.client.ui.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ThemeNumbersTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/215
   *
   * Reads islands dark numbers.
   */
  @Test
  fun readsIslandsDarkNumbers() =
    inDensity(UiDensity.NORMAL) {
      assertEquals(40, ISLANDS_DARK.int("TabbedPane.tabHeight"))
      assertEquals(listOf(8, 12, 8, 12), ISLANDS_DARK.insets("Popup.Advertiser.borderInsets"))
      assertEquals(24, ISLANDS_DARK.int("List.rowHeight"))
      assertEquals(listOf(72, 28), ISLANDS_DARK.size("Button.minimumSize"))
      assertNull(ISLANDS_DARK.int("Made.Up.number"))
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/215
   *
   * Darcula keeps the old tab height.
   */
  @Test
  fun darculaKeepsTheOldTabHeight() =
    inDensity(UiDensity.NORMAL) { assertEquals(32, DARCULA.int("TabbedPane.tabHeight")) }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/218
   *
   * Insets fall back to the default when the key is missing.
   */
  @Test
  fun insetsFallBackToTheDefaultWhenTheKeyIsMissing() =
    inDensity(UiDensity.NORMAL) {
      assertEquals(listOf(6, 20, 6, 20), Islands.insets("Made.Up.insets", listOf(6, 20, 6, 20)))
      assertNull(DARCULA.insets("Popup.Advertiser.borderInsets"))
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/226
   *
   * `LafManagerImpl` copies `<key>.compact` onto `<key>` in compact density (row 75).
   */
  @Test
  fun compactDensityReadsTheCompactKeyFirst() {
    inDensity(UiDensity.NORMAL) { assertEquals(20, DARCULA.int("List.rowHeight")) }
    inDensity(UiDensity.COMPACT) {
      assertEquals(22, DARCULA.int("List.rowHeight"))
      assertEquals(22, ISLANDS_DARK.int("List.rowHeight"))
      assertEquals(36, DARCULA.int("TabbedPane.tabHeight"))
      assertEquals(listOf(4, 20, 5, 20), DARCULA.insets("Popup.Advertiser.borderInsets"))
      assertEquals(listOf(4, 20, 5, 20), ISLANDS_DARK.insets("Popup.Advertiser.borderInsets"))
      assertEquals(-1, ISLANDS_DARK.int("Popup.Advertiser.fontSizeOffset")) // no .compact key
    }
  }

  private fun inDensity(density: UiDensity, block: () -> Unit) {
    val saved = Islands.density
    Islands.density = density
    try {
      block()
    } finally {
      Islands.density = saved
    }
  }
}
