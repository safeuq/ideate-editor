package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The logpoint box's shadow, as `ShadowJava2DPainter` paints the `NOTIFICATION` type. */
@OptIn(ExperimentalTestApi::class)
class NotificationShadowTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/467
   *
   * Islands Dark's colours (`#00000000` outside, `#00000010` inside) on white, 10 px insets: the
   * left side darkens step by step from nothing at the outer edge to about 16/255 at the body, and
   * the arc square under the body's corner has the full inner colour.
   */
  @Test
  fun eachSideFadesFromTheOuterEdgeToTheBody() = runComposeUiTest {
    setContent {
      Canvas(Modifier.size(200.dp, 100.dp).background(Color.White).testTag("shadow")) {
        drawNotificationShadow(10.dp.toPx(), 12.dp.toPx()) { key ->
          if (key.endsWith("0Color")) Color.Transparent else Color(0, 0, 0, 0x10)
        }
      }
    }
    val pixels = onNodeWithTag("shadow").captureToImage().toPixelMap()
    val scale = pixels.width / 200f
    val y = pixels.height / 2
    val left =
      (0 until 10).map { x -> (pixels[(x * scale + scale / 2).toInt(), y].red * 255).toInt() }
    assertTrue(left.zipWithNext().all { (a, b) -> b <= a }, "fades in towards the body: $left")
    assertTrue(left.first() >= 254, "nothing at the outer edge: $left")
    assertTrue(left.last() in 238..243, "about 16/255 next to the body: $left")
    val arcSquare = pixels[(15 * scale).toInt(), (15 * scale).toInt()]
    assertEquals(239, (arcSquare.red * 255).toInt(), "the arc square has the inner colour")
  }
}
