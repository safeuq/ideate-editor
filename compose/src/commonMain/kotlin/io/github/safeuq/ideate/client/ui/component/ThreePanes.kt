package io.github.safeuq.ideate.client.ui.component

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.floor
import kotlin.math.round

/** Registry `ide.mainSplitter.min.size`: the least size of the editor and of a pane, in dp. */
internal const val LEAST_PANE = 30f

/**
 * The sizes [first] and [last] (0: none) get in [room], as `ThreeComponentsSplitter.doLayout`: with
 * too little room the middle goes down to [LEAST_PANE], then both shrink in proportion to their
 * sizes, each to [LEAST_PANE] at least. Example: 300 and 200 in 430 lack 100 → 240 and 160.
 */
internal fun squeezed(first: Float, last: Float, room: Float): Pair<Float, Float> {
  val lack = first + last - (room - LEAST_PANE)
  if (lack <= 0f || first + last <= 0f) return first to last
  val ratio = first.toDouble() / (first + last)
  fun less(size: Float, by: Double) =
    if (size > 0f) (size - floor(by).toFloat()).coerceAtLeast(LEAST_PANE) else 0f
  return less(first, lack * ratio) to less(last, lack * (1 - ratio))
}

/**
 * [size] kept as a pane may have it beside [other] (0: none) in [room], as
 * `ThreeComponentsSplitter.Divider.clamp` and `ToolWindowPane.stretch` do: [LEAST_PANE] for itself
 * and for the middle.
 */
internal fun allowedPaneSize(size: Float, other: Float, room: Float): Float =
  size.coerceAtMost(room - other - LEAST_PANE).coerceAtLeast(LEAST_PANE)

/**
 * Up to two panes of a fixed size with [inner] between them, which takes the rest, as IntelliJ's
 * `ThreeComponentsSplitter`. [stacked]: above each other. A null size: no such pane. [onFirst] and
 * [onLast] get a drag's new size, in whole dp.
 *
 * Sizes are those of IntelliJ's components, which touch: a component is one [gap] larger than what
 * is painted, half of it on each side. The room is therefore one gap larger than this layout, whose
 * outer halves its surroundings leave free. The borders look and work as [SplitPane]'s.
 */
@Composable
internal fun ThreePanes(
  stacked: Boolean,
  firstSize: Float?,
  lastSize: Float?,
  onFirst: (Float) -> Unit,
  onLast: (Float) -> Unit,
  modifier: Modifier = Modifier,
  first: @Composable () -> Unit = {},
  last: @Composable () -> Unit = {},
  inner: @Composable () -> Unit,
) {
  val gap = paneGap()
  val margin = maxOf(SplitLook.grabMargin, (SplitLook.touchGap - gap) / 2)
  // The border a finger drags has a wider gap, as in SplitPane.
  var firstTouched by remember { mutableStateOf(false) }
  var lastTouched by remember { mutableStateOf(false) }
  val wider = (SplitLook.touchGap - gap).coerceAtLeast(0.dp)
  val firstExtra by animateDpAsState(if (firstTouched) wider else 0.dp, label = "first gap")
  val lastExtra by animateDpAsState(if (lastTouched) wider else 0.dp, label = "last gap")
  val measured = remember { MeasuredPanes() }
  val density = LocalDensity.current
  val sizes by rememberUpdatedState((firstSize ?: 0f) to (lastSize ?: 0f))
  val reportFirst by rememberUpdatedState(onFirst)
  val reportLast by rememberUpdatedState(onLast)
  Layout(
    contents =
      listOf(
        { if (firstSize != null) Box { first() } },
        { Box { inner() } },
        { if (lastSize != null) Box { last() } },
        {
          if (firstSize != null)
            Border(
              stacked,
              line = paneGapColor(),
              lineThickness = gap + firstExtra,
              onPress = {
                val start = measured.first
                val drag = { delta: Float ->
                  val size = round(start + with(density) { delta.toDp() }.value)
                  reportFirst(allowedPaneSize(size, sizes.second, measured.room))
                }
                drag
              },
              pill = firstTouched,
              onTouchDrag = { firstTouched = it },
            )
        },
        {
          if (lastSize != null)
            Border(
              stacked,
              line = paneGapColor(),
              lineThickness = gap + lastExtra,
              onPress = {
                val start = measured.last
                val drag = { delta: Float ->
                  val size = round(start - with(density) { delta.toDp() }.value)
                  reportLast(allowedPaneSize(size, sizes.first, measured.room))
                }
                drag
              },
              pill = lastTouched,
              onTouchDrag = { lastTouched = it },
            )
        },
      ),
    modifier,
  ) { (firstPane, innerPane, lastPane, firstBorder, lastBorder), constraints ->
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val length = if (stacked) height else width
    val room = (length.toDp() + gap).value
    val (firstShown, lastShown) = squeezed(firstSize ?: 0f, lastSize ?: 0f, room)
    measured.first = firstShown
    measured.last = lastShown
    measured.room = room
    fun across(size: Int) =
      if (stacked) Constraints.fixed(width, size.coerceAtLeast(0))
      else Constraints.fixed(size.coerceAtLeast(0), height)
    // Where the borders' gaps start.
    val firstGap = firstShown.dp - gap
    val lastGap = room.dp - gap - lastShown.dp
    val innerStart =
      if (firstSize == null) 0
      else (firstGap - firstExtra / 2).roundToPx() + (gap + firstExtra).roundToPx()
    val innerEnd = if (lastSize == null) length else (lastGap - lastExtra / 2).roundToPx()
    val lastStart = innerEnd + (gap + lastExtra).roundToPx()
    val thickness = across((gap + margin * 2).roundToPx())
    val panes =
      firstPane.map { it.measure(across((firstGap - firstExtra / 2).roundToPx())) to 0 } +
        innerPane.map { it.measure(across(innerEnd - innerStart)) to innerStart } +
        lastPane.map { it.measure(across(length - lastStart)) to lastStart } +
        firstBorder.map { it.measure(thickness) to (firstGap - margin).roundToPx() } +
        lastBorder.map { it.measure(thickness) to (lastGap - margin).roundToPx() }
    layout(width, height) {
      for ((pane, start) in panes) if (stacked) pane.place(0, start) else pane.place(start, 0)
    }
  }
}

/** The sizes last laid out, read by a drag, in dp. */
private class MeasuredPanes {
  var first = 0f
  var last = 0f
  var room = 0f
}
