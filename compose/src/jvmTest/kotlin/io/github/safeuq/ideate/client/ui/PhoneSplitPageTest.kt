package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.ExperimentalTestApi
import io.github.safeuq.ideate.client.testing.showUi
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A phone held upright with Project over Structure on one page. */
@OptIn(ExperimentalTestApi::class)
class PhoneSplitPageTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/68
   *
   * A sideways swipe asks only the window under the finger: a long name in Project (top) does not
   * keep a swipe that starts on Structure (bottom) from turning the page.
   */
  @Test
  fun aSwipeAsksOnlyTheWindowUnderTheFinger() {
    val project =
      SidewaysScroll().apply {
        bounds = Rect(0f, 0f, 400f, 300f)
        fit(contentWidth = 900f, viewportWidth = 400f)
      }
    val structure = SidewaysScroll().apply { bounds = Rect(0f, 300f, 400f, 600f) }
    val onStructure = Offset(200f, 450f)
    assertFalse(project.scrollsAt(onStructure, dragX = -50f), "the swipe is not Project's")
    assertFalse(structure.scrollsAt(onStructure, dragX = -50f))
    assertTrue(project.scrollsAt(Offset(200f, 150f), dragX = -50f), "Project scrolls under it")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/68
   *
   * The backend hears Structure hide 30 s late (a swipe to the editor and back keeps its tree), and
   * hears it show at once.
   */
  @Test
  fun structureHidesThirtySecondsLate() {
    val told = CopyOnWriteArrayList<Boolean>()
    var shown by mutableStateOf(true)
    showUi(400, 300, { StructureVisibility(shown) { told += it } }) {
      mainClock.autoAdvance = false
      assertEquals(listOf(true), told.toList())
      shown = false
      mainClock.advanceTimeBy(STRUCTURE_HIDE_DELAY_MS - 1_000)
      assertEquals(listOf(true), told.toList(), "not yet")
      mainClock.advanceTimeBy(2_000)
      assertEquals(listOf(true, false), told.toList())
      shown = true
      mainClock.advanceTimeByFrame()
      assertEquals(listOf(true, false, true), told.toList())
    }
  }
}
