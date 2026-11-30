package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import io.github.safeuq.ideate.client.ui.theme.Islands
import kotlinx.coroutines.delay

/**
 * IntelliJ's spinning progress icon (`SpinningProgressIcon` in platform/ide-core
 * `com/intellij/ui/SpinningProgressIcon.kt`; at 32 dp it is `bigSpinningProgressIcon`): 8 rounded
 * bars on a 16-unit grid, scaled to [size], their opacities moving round one bar every 125 ms.
 */
@Composable
fun SpinningProgress(size: Dp, modifier: Modifier = Modifier) {
  val frame by
    produceState(0) {
      while (true) {
        delay(FRAME_MILLIS)
        value = (value + 1) % BARS.size
      }
    }
  val color = Islands.progressIcon
  Canvas(modifier.size(size)) {
    val unit = this.size.width / 16f
    scale(unit, unit, pivot = Offset.Zero) {
      BARS.forEachIndexed { index, bar ->
        val draw = {
          drawRoundRect(
            color,
            Offset(bar.x, bar.y),
            Size(bar.width, bar.height),
            CornerRadius(1f),
            alpha = barOpacity(index, frame),
          )
        }
        if (bar.rotation == 0f) draw() else rotate(bar.rotation, Offset(bar.x, bar.y)) { draw() }
      }
    }
  }
}

/** The opacity of [bar] at [frame], as `SpinningProgressIcon.paintIcon` picks it. */
internal fun barOpacity(bar: Int, frame: Int): Float = OPACITIES[(bar + frame) % OPACITIES.size]

private class Bar(
  val x: Float,
  val y: Float,
  val width: Float,
  val height: Float,
  val rotation: Float = 0f,
)

// SpinningProgressIcon's bars, starting at the top.
private val BARS =
  listOf(
    Bar(7f, 1f, 2f, 4f),
    Bar(2.34961f, 3.76416f, 2f, 4f, -45f),
    Bar(1f, 7f, 4f, 2f),
    Bar(5.17871f, 9.40991f, 2f, 4f, 45f),
    Bar(7f, 11f, 2f, 4f),
    Bar(9.41016f, 10.8242f, 2f, 4f, -45f),
    Bar(11f, 7f, 4f, 2f),
    Bar(12.2383f, 2.3501f, 2f, 4f, 45f),
  )

private val OPACITIES = floatArrayOf(1.0f, 0.93f, 0.78f, 0.69f, 0.62f, 0.48f, 0.38f, 0.3f)

/** `ProgressIcon.delay`. */
private const val FRAME_MILLIS = 125L
