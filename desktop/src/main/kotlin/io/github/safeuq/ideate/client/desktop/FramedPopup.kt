package io.github.safeuq.ideate.client.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import io.github.safeuq.ideate.client.ui.component.PopupFrame
import io.github.safeuq.ideate.client.ui.component.isPlainPress
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Point
import java.awt.Rectangle
import java.awt.Window
import java.awt.event.MouseEvent
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.drop

/**
 * A popup's [window] with a [PopupFrame]: `AbstractPopup` with a `WindowResizeListenerEx` and,
 * while movable, a `WindowMoveListener` on its title. Sizes are in AWT points, as the window's.
 */
internal class FramedPopup(
  private val window: Window,
  private val owner: Window,
  private val frame: () -> PopupFrame,
) {
  /** Where a dialog was when it closed last, on the screens there are now. */
  // Saved from a window that kept its own minimum.
  val place: Rectangle? =
    frame().dialog?.bounds?.let { fitToScreen(it, screens(), minimum = Dimension()) }

  /** The size after the first drag of an edge. */
  private var draggedSize by mutableStateOf(place?.size)
  private var wasPinned: Boolean? = null

  /** The cursor over an edge that resizes the popup. */
  var cursor by mutableStateOf<Int?>(null)
    private set

  private val scale
    get() = window.graphicsConfiguration.defaultTransform.scaleX

  private fun Density.points(length: Dp) = (length.toPx() / scale).roundToInt()

  private fun Density.points(size: DpSize) = Dimension(points(size.width), points(size.height))

  /** The content's size in px. A stored size is cut to the screen the popup opens on. */
  fun size(density: Density): IntSize {
    val shown = draggedSize ?: density.storedSize()
    return IntSize((shown.width * scale).roundToInt(), (shown.height * scale).roundToInt())
  }

  private fun Density.storedSize(): Dimension {
    val minimum = points(frame().minimum)
    val stored = frame().size?.let { points(it) } ?: minimum
    val screen = usableScreen(owner)
    return Dimension(
      maxOf(stored.width, minimum.width).coerceAtMost(screen.width),
      maxOf(stored.height, minimum.height).coerceAtMost(screen.height),
    )
  }

  /**
   * The open popup takes a stored size that changes other than by a drag, e.g. Restore Popup Size
   * (`GitBranchesPopupBase.restoreDefaultSize` packs the popup).
   */
  suspend fun followStoredSize(density: Density) {
    snapshotFlow { frame().size }
      .drop(1)
      .collect {
        val stored = density.storedSize()
        val shown = window.size
        // After a drag the stored size is the window's, rounded to whole dp.
        val isDragged =
          abs(stored.width - shown.width) <= 2 && abs(stored.height - shown.height) <= 2
        if (!isDragged) {
          draggedSize = null
          window.size = stored
        }
      }
  }

  /** The popup opens with less than its size: there is no more room. The stored size stays. */
  fun openWith(size: Dimension) {
    draggedSize = size
  }

  /**
   * The popup is placed when it opens; a new size leaves it there. One that only moves while it is
   * pinned goes back when it is unpinned.
   */
  fun staysInPlace(): Boolean {
    val before = wasPinned
    wasPinned = frame().pinned
    return before != null && (frame().movable || !before)
  }

  suspend fun AwaitPointerEventScope.handleDrags() {
    while (true) {
      val event = awaitPointerEvent(PointerEventPass.Initial)
      val mouse = event.mouse ?: continue
      val frame = frame()
      val start = window.bounds
      val point = Point(mouse.xOnScreen - start.x, mouse.yOnScreen - start.y)
      cursor =
        if (event.type == PointerEventType.Exit) null
        else resizeCursor(point, start.size, resizeArea(movable = frame.movable))
      if (event.type != PointerEventType.Press || !isPlainPress(event)) continue
      val edge = cursor
      if (edge != null) {
        event.changes.forEach { it.consume() }
        drag(start, mouse.locationOnScreen, edge)
        draggedSize?.let { frame().onResized(inDp(it)) }
      } else if (frame.movable && point.y < points(frame.titleHeight)) {
        // The title's button gets the press first.
        val unused = awaitPointerEvent(PointerEventPass.Main).changes.none { it.isConsumed }
        if (unused) drag(start, mouse.locationOnScreen, Cursor.DEFAULT_CURSOR)
      }
    }
  }

  private suspend fun AwaitPointerEventScope.drag(start: Rectangle, from: Point, cursor: Int) {
    val minimum = points(frame().minimum)
    do {
      val event = awaitPointerEvent(PointerEventPass.Initial)
      event.changes.forEach { it.consume() }
      val mouse = event.mouse ?: continue
      val delta = Point(mouse.xOnScreen - from.x, mouse.yOnScreen - from.y)
      window.bounds = draggedBounds(start, cursor, delta, minimum)
      if (cursor != Cursor.DEFAULT_CURSOR) draggedSize = window.size
    } while (event.changes.any { it.pressed })
  }

  private fun AwaitPointerEventScope.inDp(size: Dimension) =
    DpSize((size.width * scale).toFloat().toDp(), (size.height * scale).toFloat().toDp())

  @OptIn(ExperimentalComposeUiApi::class)
  private val PointerEvent.mouse: MouseEvent?
    get() = awtEventOrNull
}

/** Lets the mouse resize [popup] by its edges and move it by its title. */
internal fun Modifier.framed(popup: FramedPopup): Modifier {
  val cursor = popup.cursor
  return pointerInput(popup) { awaitPointerEventScope { with(popup) { handleDrags() } } }
    .pointerHoverIcon(
      PointerIcon(Cursor.getPredefinedCursor(cursor ?: Cursor.DEFAULT_CURSOR)),
      overrideDescendants = cursor != null,
    )
}
