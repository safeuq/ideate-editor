package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

class ToolWindowBarTest {
  private fun window(title: String, place: Place) =
    ToolWindow(title, title, "expui/toolwindows/commit.svg", place)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/536
   *
   * At the foot of a side's bar the first button is the lowest, measured in JetBrains Client:
   * Terminal, Problems, Version Control from the top. The groups at the top keep their order.
   */
  @Test
  fun theFirstBottomWindowIsLowest() {
    val top = listOf("Project", "Commit").map { window(it, Place.LEFT_TOP) }
    val bottom =
      listOf("Version Control", "Problems", "Terminal").map { window(it, Place.BOTTOM_LEFT) }
    showUi(
      200,
      400,
      {
        ToolWindowBar(
          ToolWindowButtons(mapOf(Place.LEFT_TOP to top, Place.BOTTOM_LEFT to bottom), emptyList()),
          open = emptySet(),
          onClick = {},
          vertical = true,
          windowFocused = true,
          top = listOf(Place.LEFT_TOP, Place.LEFT_BOTTOM),
          foot = listOf(Place.BOTTOM_LEFT),
        )
      },
    ) {
      assertEquals(
        listOf("Project", "Commit", "Terminal", "Problems", "Version Control"),
        (top + bottom)
          .map { it.title }
          .sortedBy { onNodeWithContentDescription(it).getUnclippedBoundsInRoot().top },
      )
    }
  }
}
