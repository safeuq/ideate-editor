package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/** [PaneSizes]: the areas of tool windows keep their size in dp when the window is resized. */
class PaneSizesTest {
  private val all = setOf(Pane.LEFT, Pane.RIGHT, Pane.BOTTOM)
  private val start = PaneWeights(left = 0.25f, right = 0.2f, bottom = 0.25f)
  private val saved = mutableStateOf(start)
  private val panes = PaneSizes(saved)

  /** The sizes in a window of [width] × [height] with 80 beside and above the panes; then saved. */
  private fun show(
    width: Int,
    height: Int,
    open: Set<Pane> = all,
    sizes: PaneSizes = panes,
  ): Map<Pane, Float> {
    val window = DpSize(width.dp, height.dp)
    return sizes.shown(open, window, DpSize((width - 80).dp, (height - 80).dp)).also {
      sizes.saveShown(it, window)
    }
  }

  private fun sizes(left: Float, right: Float, bottom: Float) =
    mapOf(Pane.LEFT to left, Pane.RIGHT to right, Pane.BOTTOM to bottom)

  /** The project opened again with the shares saved now. */
  private fun startedAgain() = PaneSizes(mutableStateOf(saved.value))

  /** Bug: https://github.com/safeuq/ideate-editor/issues/630 — every area grew with the window. */
  @Test
  fun aResizeKeepsTheSizes() {
    val sizes = sizes(300f, 240f, 200f)
    assertEquals(sizes, show(1200, 800))
    assertEquals(start, saved.value, "the first layout saves nothing")
    for ((width, height) in listOf(1600 to 800, 1000 to 800, 1000 to 1100, 1000 to 600)) {
      assertEquals(sizes, show(width, height))
      assertEquals(sizes, show(width, height, sizes = startedAgain()), "$width x $height")
    }
    assertEquals(start.leftSplit, saved.value.leftSplit)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/630 — ThreeComponentsSplitter.doLayout. */
  @Test
  fun tooLittleRoomDoesNotChangeTheWantedSizes() {
    show(1200, 800)
    // 480 less the editor's 30: 90 are lacking, 50 of them on the left.
    assertEquals(sizes(250f, 200f, 200f), show(560, 800))
    // The share on screen is saved, so a start in a large window gives what that share says.
    assertEquals(715f, show(1600, 800, sizes = startedAgain())[Pane.LEFT])
    assertEquals(sizes(300f, 240f, 200f), show(1200, 800))
    assertEquals(sizes(300f, 240f, 200f), show(1200, 800, sizes = startedAgain()))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/630 — a phone's layout in between. */
  @Test
  fun theWideSizesSurviveAPhoneLayout() {
    show(1200, 800)
    val before = saved.value
    assertEquals(mapOf(Pane.COMPACT to 297f), show(900, 400, setOf(Pane.COMPACT)))
    assertEquals(emptyMap(), show(400, 900, emptySet()))
    assertEquals(before, saved.value)
    assertEquals(sizes(300f, 240f, 200f), show(1300, 800))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/630 — what gives an area a new size. */
  @Test
  fun aDragAShareAndAnotherProjectSetTheSize() {
    show(1200, 800)
    panes.resize(Pane.LEFT, 360f)
    assertEquals(sizes(360f, 240f, 200f), show(1200, 800))
    assertEquals(sizes(360f, 240f, 200f), show(1500, 800))
    // Remember size for each tool window: another window's own share.
    panes.weights = panes.weights.copy(left = 0.2f)
    assertEquals(sizes(300f, 240f, 200f), show(1500, 800))
    // Another project in the same window, and back after a resize.
    panes.changeProject("one", "two")
    panes.weights = PaneWeights(left = 0.1f)
    assertEquals(150f, show(1500, 800, setOf(Pane.LEFT))[Pane.LEFT])
    panes.weights = PaneWeights(left = 0.2f, right = 0.16f, bottom = 0.25f)
    panes.changeProject("two", "one")
    assertEquals(sizes(300f, 240f, 200f), show(1800, 900))
    // Opened again after closing: from the share, as ToolWindowPane.setWeight.
    show(900, 900, setOf(Pane.RIGHT))
    panes.forget(Pane.LEFT)
    assertEquals(150f, show(900, 900)[Pane.LEFT])
  }
}
