package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.boundsOfTag
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

/** A side-by-side split 400 dp wide with a 4 dp gap, pressed and dragged by a finger. */
@OptIn(ExperimentalTestApi::class)
class SplitPaneTouchTest {
  private fun split(check: ComposeUiTest.() -> Unit) =
    showUi(
      400,
      200,
      {
        var proportion by remember { mutableFloatStateOf(0.5f) }
        SplitPane(
          stacked = false,
          proportion = proportion,
          onProportion = { proportion = it },
          modifier = Modifier.fillMaxSize(),
          gap = 4.dp,
          first = { Box(Modifier.fillMaxSize().testTag("first")) },
          second = { Box(Modifier.fillMaxSize().testTag("second")) },
        )
      },
      check,
    )

  private fun ComposeUiTest.gap(): Dp = boundsOfTag("second").left - boundsOfTag("first").right

  /** The border's centre, in px. */
  private fun ComposeUiTest.border(): Offset {
    val right = boundsOfTag("first").right
    return with(density) { Offset((right + 2.dp).toPx(), 100.dp.toPx()) }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/39
   *
   * A finger pressing the border shows the pill (and the 12 dp gap) at once, before it moves.
   */
  @Test
  fun aPressWidensTheGapBeforeTheFingerMoves() = split {
    val at = border()
    onRoot().performTouchInput { down(at) }
    mainClock.advanceTimeBy(1_000)
    assertEquals(12.dp, gap())
    onRoot().performTouchInput { up() }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/38
   *
   * While a finger drags the border, the gap is 12 dp around the pill (the pill filled the 4 dp
   * gap).
   */
  @Test
  fun aFingerDragKeepsTheGapAt12Dp() = split {
    val at = border()
    onRoot().performTouchInput {
      down(at)
      moveTo(at + Offset(60f, 0f))
    }
    mainClock.advanceTimeBy(1_000)
    assertEquals(12.dp, gap())
    onRoot().performTouchInput { up() }
    mainClock.advanceTimeBy(1_000)
    assertEquals(4.dp, gap())
  }
}
