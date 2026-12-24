package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.theme.Islands
import kotlin.math.roundToInt

/** `DarculaSliderUI` with 200 of width: where the track starts, and its length. */
private const val TRACK_START = 11f
private const val TRACK_LENGTH = 178f

/**
 * IntelliJ's horizontal `JBSlider` with a tick for each of the values 0 to [last], drawn as
 * `DarculaSliderUI`. The thumb goes to the tick nearest to the pointer.
 */
@Composable
fun Slider(value: Int, last: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
  val change by rememberUpdatedState { next: Int ->
    val wanted = next.coerceIn(0, last)
    if (wanted != value) onChange(wanted)
  }
  var isFocused by remember { mutableStateOf(false) }
  val track = Islands.color("Slider.trackColor") { Color(0xFF666666) }
  val tick = Islands.color("Slider.tickColor") { Color(0xFF808080) }
  val button = Islands.color("Slider.buttonColor") { Color(0xFF9B9E9E) }
  val ring = Islands.color("Component.focusColor")
  val border =
    if (isFocused) Islands.color("Component.focusedBorderColor") { ring }
    else Islands.color("Slider.buttonBorderColor") { Color(0xFF393D3F) }
  Canvas(
    modifier
      .size(200.dp, 31.dp)
      .semantics {
        progressBarRangeInfo =
          ProgressBarRangeInfo(value.toFloat(), 0f..last.toFloat(), maxOf(0, last - 1))
        setProgress {
          change(it.roundToInt())
          true
        }
      }
      .onFocusChanged { isFocused = it.isFocused }
      .onKeyEvent { event ->
        val next =
          when (event.key) {
            Key.DirectionLeft,
            Key.DirectionDown -> value - 1
            Key.DirectionRight,
            Key.DirectionUp -> value + 1
            Key.MoveHome -> 0
            Key.MoveEnd -> last
            else -> return@onKeyEvent false
          }
        if (event.type == KeyEventType.KeyDown) change(next)
        true
      }
      .focusable()
      .pointerInput(last) {
        fun moveTo(x: Float) =
          change(((x / density - TRACK_START) / TRACK_LENGTH * last).roundToInt())
        awaitEachGesture {
          val down = awaitFirstDown()
          down.consume()
          moveTo(down.position.x)
          horizontalDrag(down.id) {
            it.consume()
            moveTo(it.position.x)
          }
        }
      },
  ) {
    fun x(step: Int) =
      TRACK_START + (TRACK_LENGTH * step / last).roundToInt().coerceAtMost(TRACK_LENGTH.toInt() - 1)
    fun at(x: Float, y: Float) = Offset(x * density, y * density)
    drawRect(track, at(TRACK_START, 10f), Size(TRACK_LENGTH * density, 3 * density))
    for (step in 0..last) drawRect(tick, at(x(step) + 1, 19f), Size(density, 4 * density))
    // `getHPath`: 15 wide and 18 high, with a point at the bottom.
    val thumb = Path()
    val left = x(value) - 7
    listOf(1f to 3f, 14f to 3f, 15f to 4f, 15f to 13f, 8f to 21f, 0f to 13f, 0f to 4f)
      .forEachIndexed { index, (x, y) ->
        val point = at(left + x, y)
        if (index == 0) thumb.moveTo(point.x, point.y) else thumb.lineTo(point.x, point.y)
      }
    thumb.close()
    if (isFocused) drawPath(thumb, ring, style = Stroke(4 * density))
    drawPath(thumb, button)
    drawPath(thumb, border, style = Stroke(density))
  }
}
