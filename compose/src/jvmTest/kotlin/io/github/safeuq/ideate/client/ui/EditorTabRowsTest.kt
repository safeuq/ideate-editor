package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.theme.DARK
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.UiDensity
import kotlin.math.roundToInt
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
@OptIn(ExperimentalTestApi::class)
class EditorTabRowsTest {
  private val before = Islands.density

  @BeforeTest fun desktopSizes() = run { Islands.density = UiDensity.NORMAL }

  @AfterTest fun reset() = run { Islands.density = before }

  private fun squeezed(natural: List<Int>, room: Int) =
    squeezedWidths(natural, room, natural.map { 17 })

  @Test
  fun tabsThatFitKeepTheirWidths() {
    assertEquals(listOf(130, 143), squeezed(listOf(130, 143), 273))
    assertEquals(emptyList(), squeezed(emptyList(), 273))
  }

  @Test
  fun aLittleTooLongEachGivesUpTheSame() {
    val natural = listOf(137, 143, 90, 203, 287)
    assertEquals(listOf(129, 135, 82, 195, 280), squeezed(natural, 821))
  }

  /** The short one only loses its room; the longer ones share the rest and their names are cut. */
  @Test
  fun muchTooLongTheLongestAreCut() {
    val natural = listOf(137, 143, 90, 203, 287, 150, 160, 170)
    val widths = squeezed(natural, 826)
    assertEquals(73, widths[2])
    assertEquals(setOf(107, 108), (widths - 73).toSet())
    assertEquals(826, widths.sum())
  }

  @Test
  fun noRoomAtAllIsNoFault() {
    assertEquals(listOf(0, 0), squeezed(listOf(100, 50), 0))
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
      assertEquals(17, tabSlack(hasClose = true, closesOnLeft = false, hasIcon = true))
      val insets = tabInsets(hasClose = true, closesOnLeft = false, hasIcon = true)
      assertEquals(TabInsets(12, 5, 2, 8), insets)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/349
   *
   * Without Islands: 6 between the name and the button, and 4 instead of 6 before the icon of a
   * compact tab.
   */
  @Test
  fun aTabsInsetsWithoutIslands() {
    fun insets() =
      Density(1f).run { tabInsets(hasClose = true, closesOnLeft = false, hasIcon = true) }
    val compactIslands = Islands.withCompact { insets() }
    LafManager.setCurrentLookAndFeel(DARK)
    try {
      assertEquals(TabInsets(12, 5, 6, 8), insets())
      val compact = Islands.withCompact { insets() }
      assertEquals(compactIslands.copy(cornerToText = 4), compact)
      assertEquals(6, compactIslands.cornerToText)
    } finally {
      LafManager.setCurrentLookAndFeel(LafManager.defaultDarkTheme)
    }
  }

  private fun <T> Islands.withCompact(action: () -> T): T {
    density = UiDensity.COMPACT
    return action().also { density = UiDensity.NORMAL }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1019
   *
   * A tab without a button has less room to give up; the longest name is cut instead.
   */
  @Test
  fun aTabWithoutAButtonGivesUpLess() {
    val natural = listOf(60, 100)
    assertEquals(listOf(50, 84), squeezedWidths(natural, 134, slacks = listOf(10, 17)))
    assertEquals(listOf(47, 87), squeezedWidths(natural, 134, slacks = listOf(17, 17)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1019
   *
   * The place kept for a dropped tab can be narrower than a tab's slack: it gives up all it has,
   * not more.
   */
  @Test
  fun noWidthIsNegative() {
    assertEquals(listOf(0, 80), squeezedWidths(listOf(7, 100), 80, slacks = listOf(17, 17)))
    assertEquals(listOf(0, 50), squeezedWidths(listOf(0, 100), 50, slacks = listOf(17, 17)))
  }

  /** The left edge and the width of the parts of a tab with a name 60 wide, in [room]. */
  private fun parts(room: Int, keepsClose: Boolean): Map<String, Pair<Int, Int>> {
    val found = mutableMapOf<String, Pair<Int, Int>>()
    @Composable
    fun part(name: String, width: Int) =
      Box(
        Modifier.onPlaced {
            found[name] = it.positionInRoot().x.roundToInt() to it.size.width
          }
          .size(width.dp, 16.dp),
      )
    showUi(
      200,
      50,
      {
        Box(Modifier.width(room.dp)) {
          EditorTabContent(
            closesOnLeft = false,
            { part("close", 20) },
            keepsClose,
            { part("icon", 16) },
            { part("name", 60) },
            Modifier.height(30.dp),
          )
        }
      },
    ) {}
    return found
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1019
   *
   * The name takes the close button's room; under the mouse and selected the button is back.
   */
  @Test
  fun aCutNameTakesTheButtonsRoom() {
    val away = parts(75, keepsClose = false)
    val here = parts(75, keepsClose = true)
    assertEquals(null, away["close"])
    assertEquals(20, here.getValue("close").second)
    assertEquals(20, away.getValue("name").second - here.getValue("name").second)
    assertEquals(16, here.getValue("icon").second)
    // It fits: nothing is cut, and the button keeps its place.
    val wide = parts(200, keepsClose = false)
    assertEquals(60 to 20, wide.getValue("name").second to wide.getValue("close").second)
    // A little too narrow for both: the whole name, no button.
    val enough = parts(95, keepsClose = false)
    assertEquals(60 to null, enough.getValue("name").second to enough["close"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1019
   *
   * Below 39, with 4 at each side that Ideate's tabs don't have, the icon is cut, to its half at
   * most.
   */
  @Test
  fun theIconOfAVeryNarrowTabIsCut() {
    fun icon(room: Int) = parts(room, keepsClose = false).getValue("icon").second
    assertEquals(listOf(16, 15, 11, 8), listOf(31, 30, 26, 18).map(::icon))
  }
}
