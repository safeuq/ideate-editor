package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.OpenProject
import io.github.safeuq.ideate.client.ui.theme.DARK
import io.github.safeuq.ideate.client.ui.theme.HIGH_CONTRAST
import io.github.safeuq.ideate.client.ui.theme.ISLANDS_DARK
import io.github.safeuq.ideate.client.ui.theme.ISLANDS_LIGHT
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.UiDensity
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProjectTabsTest {
  private val density = Islands.density

  @AfterTest
  fun reset() {
    Islands.density = density
    LafManager.noStateLoaded()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/339
   *
   * Insets follow configureToolWindowPane with Islands, the stripe without.
   */
  @Test
  fun `insets follow configureToolWindowPane with Islands, the stripe without`() {
    val islands = listOf(listOf(39.dp, 40.dp, 2.dp), listOf(34.dp, 35.dp, 2.dp))
    assertEquals(
      mapOf(
        "Islands Dark" to islands,
        "Islands Light" to islands,
        "High Contrast" to islands,
        "Dark" to listOf(listOf(41.dp, 42.dp, 2.dp), listOf(36.dp, 37.dp, 2.dp)),
      ),
      mapOf(
          "Islands Dark" to ISLANDS_DARK,
          "Islands Light" to ISLANDS_LIGHT,
          "High Contrast" to HIGH_CONTRAST,
          "Dark" to DARK,
        )
        .mapValues { (_, theme) ->
          listOf(UiDensity.NORMAL, UiDensity.COMPACT).map { uiDensity ->
            Islands.density = uiDensity
            LafManager.setCurrentLookAndFeel(theme)
            val padding = projectTabsPadding()
            listOf(
              padding.calculateStartPadding(LayoutDirection.Ltr),
              padding.calculateEndPadding(LayoutDirection.Ltr),
              padding.calculateBottomPadding(),
            )
          }
        },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/126
   *
   * Last tab takes the remainder.
   */
  @Test
  fun lastTabTakesTheRemainder() {
    assertEquals(listOf(333, 333, 334), projectTabWidths(1000, 3))
    assertEquals(listOf(450, 450), projectTabWidths(900, 2))
    assertEquals(emptyList(), projectTabWidths(10, 0))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/129
   *
   * Neighbour stops at both ends.
   */
  @Test
  fun neighbourStopsAtBothEnds() {
    val projects = listOf(OpenProject("alpha", "/work/alpha"), OpenProject("beta", "/work/beta"))
    assertEquals("/work/beta", neighbourProject(projects, "/work/alpha", 1))
    assertEquals("/work/alpha", neighbourProject(projects, "/work/beta", -1))
    assertNull(neighbourProject(projects, "/work/beta", 1))
    assertNull(neighbourProject(projects, "/work/alpha", -1))
    assertNull(neighbourProject(projects, "/work/gone", 1))
  }
}
