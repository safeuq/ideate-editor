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

  /** radius, gap, panel line, stripe, header tab underline, for normal then compact density. */
  private fun values(theme: UiTheme) =
    UiDensity.entries.map { uiDensity ->
      Islands.density = uiDensity
      LafManager.setCurrentLookAndFeel(theme)
      with(Islands) {
        listOf(islandRadius, islandGap, panelLine, stripeThickness, headerTabUnderlineHeight)
      }
    }

  @Test
  fun `High Contrast has square touching islands with a border line, Islands Dark round ones`() {
    assertEquals(
      listOf(listOf(10.dp, 6.dp, 0.dp, 40.dp, 3.dp), listOf(8.dp, 4.dp, 0.dp, 35.dp, 3.dp)),
      values(ISLANDS_DARK),
    )
    assertEquals(
      listOf(listOf(0.dp, 0.dp, 1.dp, 38.dp, 5.dp), listOf(0.dp, 0.dp, 1.dp, 33.dp, 5.dp)),
      values(HIGH_CONTRAST),
    )
    assertEquals(
      listOf(listOf(0.dp, 0.dp, 1.dp, 40.dp, 3.dp), listOf(0.dp, 0.dp, 1.dp, 35.dp, 3.dp)),
      values(DARK),
    )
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

  @Test
  fun `follows the theme and density`() {
    assertEquals(3.dp, height(DARK, UiDensity.COMPACT))
    assertEquals(4.dp, height(DARK, UiDensity.NORMAL))
    assertEquals(3.dp, height(DARCULA, UiDensity.COMPACT))
    assertEquals(3.dp, height(DARCULA, UiDensity.NORMAL))
    assertEquals(3.dp, height(LIGHT, UiDensity.COMPACT))
  }
}
