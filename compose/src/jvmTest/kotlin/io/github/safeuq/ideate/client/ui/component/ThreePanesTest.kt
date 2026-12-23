package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.boundsOfTag
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals

/** [ThreePanes] in a box that changes its size. */
@OptIn(ExperimentalTestApi::class)
class ThreePanesTest {
  private var length by mutableStateOf(800.dp)
  private var first by mutableFloatStateOf(300f)
  private var last by mutableFloatStateOf(200f)

  private fun panes(stacked: Boolean, check: ComposeUiTest.() -> Unit) =
    showUi(
      1000,
      1000,
      {
        Box(if (stacked) Modifier.size(400.dp, length) else Modifier.size(length, 400.dp)) {
          ThreePanes(
            stacked,
            first,
            last,
            { first = it },
            { last = it },
            first = { Box(Modifier.fillMaxSize().testTag("first")) },
            last = { Box(Modifier.fillMaxSize().testTag("last")) },
          ) {
            Box(Modifier.fillMaxSize().testTag("inner"))
          }
        }
      },
      check,
    )

  /** The painted sizes: first, inner, last. The island gap is 4 dp. */
  private fun ComposeUiTest.sizes(stacked: Boolean = false): List<Int> {
    waitForIdle()
    return listOf("first", "inner", "last").map {
      val bounds = boundsOfTag(it)
      (if (stacked) bounds.bottom - bounds.top else bounds.right - bounds.left).value.roundToInt()
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/630 — the middle takes the difference. */
  @Test
  fun theMiddleTakesTheDifference() =
    panes(stacked = false) {
      assertEquals(listOf(296, 300, 196), sizes())
      length = 1000.dp
      assertEquals(listOf(296, 500, 196), sizes())
      // 430 with the outer halves of the gaps: 100 lacking, 60 of them in the first.
      length = 426.dp
      assertEquals(listOf(236, 26, 156), sizes())
      length = 800.dp
      assertEquals(listOf(296, 300, 196), sizes())
    }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/630 — the same for the bottom area. */
  @Test
  fun stackedPanesKeepTheirHeight() =
    panes(stacked = true) {
      assertEquals(listOf(296, 300, 196), sizes(stacked = true))
      length = 600.dp
      assertEquals(listOf(296, 100, 196), sizes(stacked = true))
    }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/630 — a drag after a resize. */
  @Test
  fun aDragSetsTheSizeOfItsOwnPane() =
    panes(stacked = false) {
      length = 1000.dp
      waitForIdle()
      fun drag(from: Float, by: Float) {
        onRoot().performMouseInput {
          val at = with(density) { Offset(from.dp.toPx(), 200.dp.toPx()) }
          moveTo(at)
          press()
          moveBy(Offset(with(density) { (by / 2).dp.toPx() }, 0f))
          moveBy(Offset(with(density) { (by / 2).dp.toPx() }, 0f))
          release()
        }
        waitForIdle()
      }
      drag(from = 298f, by = 40f)
      assertEquals(340f to 200f, first to last)
      drag(from = 1004f - 200f - 2f, by = 60f)
      assertEquals(340f to 140f, first to last)
      // As far as the other pane and the editor's least size let it.
      drag(from = 338f, by = 900f)
      assertEquals(1004f - 140f - LEAST_PANE, first)
    }
}
