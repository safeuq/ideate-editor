package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.terminal.BelowAnchorCentre
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The shadow around `dialogBalloon`, as `ShadowBorderPainter.createShadow` paints it. */
@OptIn(ExperimentalTestApi::class)
class BalloonShadowTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/788
   *
   * On white, a soft shadow under the balloon that fades to nothing, at most a fifth black, and
   * stronger under it than over it.
   */
  @Test
  fun theShadowFadesAroundTheBalloon() =
    showUi(
      300,
      200,
      {
        Box(Modifier.fillMaxSize().background(Color.White).testTag("window").padding(50.dp)) {
          Box(
            Modifier.size(200.dp, 100.dp)
              .dialogBalloon(Color.Red, Color.Red, pointerLength = 0.dp, pointerWidth = 0.dp),
          )
        }
      },
    ) {
      val pixels = onNodeWithTag("window").captureToImage().toPixelMap()
      val scale = pixels.width / 300f
      fun grey(x: Int, y: Int) =
        (pixels[(x * scale).roundToInt(), (y * scale).roundToInt()].green * 255).roundToInt()
      val under = (152..185).map { grey(150, it) }
      assertTrue(under.zipWithNext().all { (near, far) -> near <= far }, "fades: $under")
      assertTrue(under.first() in 204..240, "a shadow next to the balloon: $under")
      assertEquals(255, under.last(), "nothing far from it: $under")
      assertTrue(grey(150, 153) < grey(150, 47), "stronger under it than over it")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/788
   *
   * The balloon stays where it was without a shadow, and has nothing beyond its pointer's tip,
   * which touches the replaced text; at the window's edge the shadow fits in too.
   */
  @Test
  fun theShadowsRoomDoesNotMoveTheBalloon() {
    fun balloonAt(tip: IntOffset, isAbove: Boolean = false): IntOffset {
      val pointer = BalloonPointer()
      val place =
        BesideShadow(BalloonPosition(tip, pointer, isAbove), 26, pointer::atBottom)
          .calculatePosition(
            IntRect(0, 0, 800, 600),
            IntSize(800, 600),
            LayoutDirection.Ltr,
            IntSize(100 + 52, 40 + 26),
          )
      return place + IntOffset(26, if (pointer.atBottom) 26 else 0)
    }
    assertEquals(IntOffset(350, 100), balloonAt(IntOffset(400, 100)))
    assertEquals(IntOffset(350, 60), balloonAt(IntOffset(400, 100), isAbove = true))
    assertEquals(IntOffset(26, 100), balloonAt(IntOffset(30, 100)))
    assertEquals(IntOffset(800 - 26 - 100, 100), balloonAt(IntOffset(790, 100)))
    assertEquals(IntOffset(350, 520), balloonAt(IntOffset(400, 560)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/788
   *
   * A press on the shadow closes the balloon, one in the balloon does not.
   */
  @Test
  fun aPressOnTheShadowIsOutsideTheBalloon() {
    var closes = 0
    showUi(
      300,
      200,
      {
        BalloonPopup(BelowAnchorCentre, onDismissRequest = { closes++ }) {
          Box(Modifier.size(100.dp, 50.dp).testTag("balloon"))
        }
      },
    ) {
      onNodeWithTag("balloon").performMouseInput { click(center) }
      waitForIdle()
      assertEquals(0, closes)
      onNodeWithTag("balloon").performMouseInput { click(Offset(-5f, height / 2f)) }
      waitForIdle()
      assertEquals(1, closes)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/788
   *
   * Docked at the lower edge of a phone's window, a balloon has no room for a shadow around it.
   */
  @Test
  fun aDockedBalloonHasNoRoomForAShadow() =
    showUi(
      400,
      800,
      {
        BalloonPopup(BelowAnchorCentre, docks = true) {
          Box(Modifier.fillMaxWidth().height(50.dp).testTag("balloon"))
        }
      },
    ) {
      val bounds = onNodeWithTag("balloon").getBoundsInRoot()
      assertEquals(0.dp, bounds.left)
      assertEquals(400.dp, bounds.right)
      assertEquals(800.dp, bounds.bottom)
    }
}
