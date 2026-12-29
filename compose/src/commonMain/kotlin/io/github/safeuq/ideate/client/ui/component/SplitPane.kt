package io.github.safeuq.ideate.client.ui.component

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.theme.Islands

/**
 * The resize pointers a mouse shows over a split's border, as IntelliJ's `Splitter` sets
 * `W_RESIZE_CURSOR` (panes side by side) and `N_RESIZE_CURSOR` (stacked). Common Compose has no
 * resize pointer, so each platform provides them: AWT cursors on the desktop, `PointerIcon` double
 * arrows on Android.
 */
data class ResizePointers(val sideBySide: PointerIcon, val stacked: PointerIcon)

val LocalResizePointers = staticCompositionLocalOf {
  ResizePointers(PointerIcon.Default, PointerIcon.Default)
}

/**
 * Two panes with a border between them that can be dragged, as IntelliJ's `Splitter`: [first] gets
 * [proportion] of the room (0..1, room = the size less the island gap), [second] the rest.
 * [stacked] puts [first] above [second]; otherwise side by side. A drag reports the new proportion
 * through [onProportion].
 * - The border takes presses over the island gap and [SplitLook.grabMargin] on each side of it; a
 *   mouse sees the resize pointer there.
 * - A finger pressing the border shows a pill on it and widens the gap to [SplitLook.touchGap]
 *   around it; a mouse's drag does neither.
 * - Each pane keeps at least [SplitLook.leastPane]; a split too small for that doesn't move.
 *
 * [gap] is the room between the panes, the island gap by default; [gapColor] paints it, e.g. a 1 px
 * line in a tool window's border colour, as IntelliJ's `OnePixelSplitter`. The border takes presses
 * over at least [SplitLook.touchGap] however thin the gap, and a finger's drag widens the painted
 * gap to show the pill on it.
 */
@Composable
fun SplitPane(
  stacked: Boolean,
  proportion: Float,
  onProportion: (Float) -> Unit,
  modifier: Modifier = Modifier,
  gap: Dp = paneGap(),
  gapColor: Color = paneGapColor(),
  /** The painted gap ends this far from both edges (`OnePixelSplitter.setBlindZone`). */
  gapInset: Dp = 0.dp,
  /**
   * The first pane's least size, as `Splitter.setHonorComponentsMinimumSize(true)` with
   * `HONOR_THE_FIRST_MIN_SIZE` keeps the first component's minimum (Settings' tree).
   */
  firstLeast: Dp = SplitLook.leastPane,
  /** Only this pane is seen, over the whole room. The other one stays composed. */
  only: SplitSide? = null,
  first: @Composable () -> Unit,
  second: @Composable () -> Unit,
) {
  // While a finger drags, the gap widens to SplitLook.touchGap so the pill has room around it;
  // each pane gives half, so the border's centre (and the proportion) stays where it was.
  var touchDrag by remember { mutableStateOf(false) }
  val extra by
    animateDpAsState(
      if (touchDrag) (SplitLook.touchGap - gap).coerceAtLeast(0.dp) else 0.dp,
      label = "split gap",
    )
  // Set by the measure below, read by a drag.
  val measured = remember { MeasuredSplit() }
  val margin = maxOf(SplitLook.grabMargin, (SplitLook.touchGap - gap) / 2)
  val density = LocalDensity.current
  val report by rememberUpdatedState(onProportion)
  // A plain layout, not BoxWithConstraints: that composes the panes while it is laid out, too late
  // for movable content that has already left its old place (a terminal's view, on a split).
  Layout(
    content = {
      Box { first() }
      Box { second() }
      // Painted on the border, over the panes, so a pane drawing past its edge can't hide it.
      Border(
        stacked,
        line = gapColor,
        lineThickness = gap + extra,
        lineInset = gapInset,
        onPress = {
          val start = with(density) { measured.first.toPx() }
          val room = with(density) { measured.room.toPx() }
          val least = with(density) { SplitLook.leastPane.toPx() }
          val drag = { delta: Float ->
            report(draggedProportion(start, delta, room, least))
          }
          drag
        },
        pill = touchDrag,
        onTouchDrag = { touchDrag = it },
      )
    },
    modifier,
  ) { (firstPane, secondPane, border), constraints ->
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    if (only != null) {
      val pane = (if (only == SplitSide.FIRST) firstPane else secondPane)
      val shown = pane.measure(Constraints.fixed(width, height))
      return@Layout layout(width, height) { shown.place(0, 0) }
    }
    val length = if (stacked) height else width
    val room = length.toDp() - gap
    val firstSize =
      (room * shownProportion(proportion, room.value, SplitLook.leastPane.value)).coerceAtLeast(
        minOf(firstLeast, room - SplitLook.leastPane),
      )
    measured.first = firstSize
    measured.room = room
    fun across(size: Int) =
      if (stacked) Constraints.fixed(width, size.coerceAtLeast(0))
      else Constraints.fixed(size.coerceAtLeast(0), height)
    val firstLength = (firstSize - extra / 2).roundToPx()
    val secondStart = firstLength + (gap + extra).roundToPx()
    val panes =
      listOf(
        firstPane.measure(across(firstLength)) to 0,
        secondPane.measure(across(length - secondStart)) to secondStart,
        border.measure(across((gap + margin * 2).roundToPx())) to (firstSize - margin).roundToPx(),
      )
    layout(width, height) {
      for ((pane, start) in panes) if (stacked) pane.place(0, start) else pane.place(start, 0)
    }
  }
}

/** One of a [SplitPane]'s two panes. */
enum class SplitSide {
  FIRST,
  SECOND,
}

/** The room between two panes: the island gap; without Islands a 1 dp line (`OnePixelDivider`). */
@Composable
internal fun paneGap(): Dp =
  if (Islands.panelLine > 0.dp) Islands.panelLineWidth() else Islands.islandGap

internal fun paneGapColor(): Color =
  if (Islands.panelLine > 0.dp) Islands.panelLineColor else Color.Unspecified

/** A split's last measured sizes: its first pane with the plain gap, and the panes' room. */
private class MeasuredSplit {
  var first = 0.dp
  var room = 0.dp
}

/** Sizes of a split's border; the colours follow the theme. */
object SplitLook {
  /** Each pane's least size. */
  val leastPane = 60.dp

  /**
   * How far past the gap the border takes presses, on each side, at least: 4 dp, so 12 dp in all
   * over the compact island gap; a thinner gap gets more, up to [touchGap] in all. IntelliJ's mouse
   * zone is 6 px around a 1 px divider (`ide.splitter.mouseZone`); a finger needs more.
   */
  val grabMargin = 4.dp

  /** The pill a finger's drag shows: Android's split-screen handle, across the border. */
  val pillLength = 32.dp
  val pillThickness = 4.dp

  /** The gap while a finger drags: the pill with 4 dp on each side. A mouse leaves it as it is. */
  val touchGap = 12.dp
  val pill
    get() = Islands.color("Slider.buttonColor")
}

/**
 * [proportion] as the split shows it: IntelliJ's `ToolWindowPane.normalizeWeight` for values out of
 * range (0 or less → 0.33, 1 or more → 0.67), then kept so both panes get [least] of [room] (when
 * the room allows). Sizes in any one unit, e.g. dp.
 */
internal fun shownProportion(proportion: Float, room: Float, least: Float): Float {
  val normal =
    when {
      proportion <= 0f -> DEFAULT_WEIGHT
      proportion >= 1f -> 1f - DEFAULT_WEIGHT
      else -> proportion
    }
  if (room < least * 2) return normal
  return normal.coerceIn(least / room, 1f - least / room)
}

/**
 * The proportion after dragging the border by [delta] from where the first pane was [startFirst]
 * long, as `Splitter.DividerImpl` sets it from the pointer, clamped by [shownProportion].
 */
internal fun draggedProportion(startFirst: Float, delta: Float, room: Float, least: Float): Float =
  shownProportion(((startFirst + delta) / room).coerceIn(0.001f, 0.999f), room, least)

private const val DEFAULT_WEIGHT = 0.33f // WindowInfoImpl.DEFAULT_WEIGHT

/**
 * The draggable border over the gap, placed by [SplitPane] and [ThreePanes]. [onPress] is called at
 * the press and returns what takes the drag: the distance from there in px. [line], when given,
 * paints the gap ([lineThickness], wider while a finger drags). [pill] shows while a finger drags;
 * [onTouchDrag] reports when one starts and ends.
 */
@Composable
internal fun Border(
  stacked: Boolean,
  line: Color,
  lineThickness: Dp,
  onPress: () -> (delta: Float) -> Unit,
  pill: Boolean,
  onTouchDrag: (Boolean) -> Unit,
  lineInset: Dp = 0.dp,
) {
  val pointers = LocalResizePointers.current
  val press by rememberUpdatedState(onPress)
  val touchDrag by rememberUpdatedState(onTouchDrag)
  // The border moves with the drag, so a pointer's place on it is turned into one on the screen.
  var border by remember { mutableStateOf<LayoutCoordinates?>(null) }
  Box(
    Modifier.onPlaced { border = it }
      .pointerHoverIcon(if (stacked) pointers.stacked else pointers.sideBySide)
      .pointerInput(stacked) {
        awaitEachGesture {
          fun along(change: PointerInputChange): Float {
            val position = border?.localToRoot(change.position) ?: change.position
            return if (stacked) position.y else position.x
          }

          val down = awaitFirstDown()
          val report = press()
          val downAt = along(down)
          // A finger sees the pill (and the wider gap) as soon as it presses the border; it goes
          // again if the finger lifts without dragging or another gesture (the pager) takes over.
          val touch = down.type == PointerType.Touch
          if (touch) touchDrag(true)
          val slopped = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
          if (slopped == null) {
            if (touch) touchDrag(false)
            return@awaitEachGesture
          }
          report(along(slopped) - downAt)
          drag(slopped.id) { change ->
            change.consume()
            report(along(change) - downAt)
          }
          if (touch) touchDrag(false)
        }
      },
    contentAlignment = Alignment.Center,
  ) {
    if (line.isSpecified) {
      Box(
        (if (stacked) Modifier.fillMaxWidth().padding(horizontal = lineInset).height(lineThickness)
          else Modifier.fillMaxHeight().padding(vertical = lineInset).width(lineThickness))
          .background(line),
      )
    }
    if (pill) {
      Box(
        Modifier.size(
            if (stacked) SplitLook.pillLength else SplitLook.pillThickness,
            if (stacked) SplitLook.pillThickness else SplitLook.pillLength,
          )
          .background(SplitLook.pill, RoundedCornerShape(SplitLook.pillThickness / 2)),
      )
    }
  }
}
