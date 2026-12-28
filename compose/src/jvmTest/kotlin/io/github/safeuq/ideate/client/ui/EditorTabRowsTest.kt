package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.unit.Density
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.UiDensity
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The pinned tabs' own row (`CompressibleTabsRow`), with the widths measured in JetBrains Client
 * (docs/plans/editor-tabs.md).
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/853
 */
class EditorTabRowsTest {
  private val before = Islands.density

  @BeforeTest fun desktopSizes() = run { Islands.density = UiDensity.NORMAL }

  @AfterTest fun reset() = run { Islands.density = before }

  @Test
  fun tabsThatFitKeepTheirWidths() {
    assertEquals(listOf(130, 143), squeezedWidths(listOf(130, 143), 273, slack = 17))
    assertEquals(emptyList(), squeezedWidths(emptyList(), 273, slack = 17))
  }

  @Test
  fun aLittleTooLongEachGivesUpTheSame() {
    val natural = listOf(137, 143, 90, 203, 287)
    assertEquals(listOf(129, 135, 82, 195, 280), squeezedWidths(natural, 821, slack = 17))
  }

  /** The short one only loses its room; the longer ones share the rest and their names are cut. */
  @Test
  fun muchTooLongTheLongestAreCut() {
    val natural = listOf(137, 143, 90, 203, 287, 150, 160, 170)
    val widths = squeezedWidths(natural, 826, slack = 17)
    assertEquals(73, widths[2])
    assertEquals(setOf(107, 108), (widths - 73).toSet())
    assertEquals(826, widths.sum())
  }

  @Test
  fun noRoomAtAllIsNoFault() {
    assertEquals(listOf(0, 0), squeezedWidths(listOf(100, 50), 0, slack = 17))
  }

  /** First the room around the pin gets smaller, then all of it. */
  @Test
  fun theInsetsGetSmaller() {
    val insets = TabInsets(cornerToText = 12, iconGap = 5, actionsGap = 2, cornerToActions = 8)
    assertEquals(17, insets.slack(4))
    assertEquals(insets, insets.decreasedBy(0, 4))
    assertEquals(TabInsets(12, 5, 0, 6), insets.decreasedBy(4, 4))
    assertEquals(TabInsets(4, 2, 0, 4), insets.decreasedBy(17, 4))
    assertEquals(TabInsets(4, 2, 0, 4), insets.decreasedBy(90, 4))
    for (length in 0..17) assertEquals(27 - length, insets.decreasedBy(length, 4).sum, "$length")
  }

  /** The same room as before there were two rows: 8 before the icon, 5 after it, 2 and 2. */
  @Test
  fun aTabsInsetsAreTheMeasuredOnes() =
    with(Density(1f)) {
      assertEquals(17, tabSlack(closesOnLeft = false, hasIcon = true))
      val insets = tabInsets(hasClose = true, closesOnLeft = false, hasIcon = true)
      assertEquals(TabInsets(12, 5, 2, 8), insets)
    }
}
