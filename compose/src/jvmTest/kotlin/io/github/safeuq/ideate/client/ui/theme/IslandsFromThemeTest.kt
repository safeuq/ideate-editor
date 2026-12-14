package io.github.safeuq.ideate.client.ui.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Islands' sizes from the current theme's merged table (`Island.arc`, `Island.borderWidth`). */
class IslandsFromThemeTest {
  private val density = Islands.density

  @AfterTest
  fun reset() {
    Islands.density = density
    LafManager.noStateLoaded()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/225
   *
   * IsIslands follows the merged Islands key.
   */
  @Test
  fun `isIslands follows the merged Islands key`() {
    assertEquals(
      mapOf(
        HIGH_CONTRAST to true,
        ISLANDS_DARK to true,
        ISLANDS_LIGHT to true,
        ISLANDS_DARCULA to true,
        DARK to false,
        LIGHT to false,
        LIGHT_WITH_LIGHT_HEADER to false,
        DARCULA to false,
      ),
      LafManager.themes.associateWith { it.isIslands },
    )
  }

  /**
   * radius, gap, panel line, stripe, header tab underline, island inset, for normal then compact
   * density.
   */
  private fun values(theme: UiTheme) =
    UiDensity.entries.map { uiDensity ->
      Islands.density = uiDensity
      LafManager.setCurrentLookAndFeel(theme)
      with(Islands) {
        listOf(
          islandRadius,
          islandGap,
          panelLine,
          stripeThickness,
          headerTabUnderlineHeight,
          islandInset,
        )
      }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/225
   *
   * High Contrast has square touching islands with a border line, Islands Dark round ones.
   */
  @Test
  fun `High Contrast has square touching islands with a border line, Islands Dark round ones`() {
    val islands =
      listOf(
        listOf(10.dp, 6.dp, 0.dp, 41.dp, 3.dp, 3.dp),
        listOf(8.dp, 4.dp, 0.dp, 35.dp, 3.dp, 2.dp),
      )
    assertEquals(islands, values(ISLANDS_DARK))
    assertEquals(islands, values(ISLANDS_LIGHT))
    assertEquals(
      listOf(
        listOf(0.dp, 0.dp, 1.dp, 38.dp, 5.dp, 0.dp),
        listOf(0.dp, 0.dp, 1.dp, 33.dp, 5.dp, 0.dp),
      ),
      values(HIGH_CONTRAST),
    )
    assertEquals(
      listOf(
        listOf(0.dp, 0.dp, 1.dp, 40.dp, 3.dp, 0.dp),
        listOf(0.dp, 0.dp, 1.dp, 35.dp, 3.dp, 0.dp),
      ),
      values(DARK),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/335
   *
   * The island edge is the area grown by half a unit, moved half a device px right and down.
   */
  @Test
  fun `the island edge is the area grown by half a unit, moved half a device px right and down`() {
    fun edge(density: Float) =
      Islands.islandEdge(100f, 50f, 20f, density).let {
        listOf(it.left, it.top, it.right, it.bottom, it.topLeftCornerRadius.x)
      }
    assertEquals(listOf(-0.5f, -0.5f, 101.5f, 51.5f, 21f), edge(2f))
    assertEquals(listOf(0f, 0f, 101f, 51f, 20.5f), edge(1f))
    assertEquals(listOf(-0.8125f, -0.8125f, 101.8125f, 51.8125f, 21.3125f), edge(2.625f))
  }
}

/** `EditorTabs.underlineHeight` from the table, with its `.compact` copy in compact density. */
class EditorTabUnderlineHeightTest {
  private val density = Islands.density

  @AfterTest
  fun reset() {
    Islands.density = density
    LafManager.noStateLoaded()
  }

  private fun height(theme: UiTheme, uiDensity: UiDensity): Dp {
    Islands.density = uiDensity
    LafManager.setCurrentLookAndFeel(theme)
    return Islands.editorTabUnderlineHeight
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/334
   *
   * EditorTabs.underlineHeight is 3 in Dark compact, 4 in Dark normal, 3 in Darcula and Light.
   */
  @Test
  fun `follows the theme and density`() {
    assertEquals(3.dp, height(DARK, UiDensity.COMPACT))
    assertEquals(4.dp, height(DARK, UiDensity.NORMAL))
    assertEquals(3.dp, height(DARCULA, UiDensity.COMPACT))
    assertEquals(3.dp, height(DARCULA, UiDensity.NORMAL))
    assertEquals(3.dp, height(LIGHT, UiDensity.COMPACT))
  }
}
