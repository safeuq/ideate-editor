package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.LocalDock
import io.github.safeuq.ideate.client.ui.component.keep

/**
 * Where the completion list goes, and where it went, for what opens beside it. As
 * `LookupUi.calculatePosition`: under the caret's line, or over it when it doesn't fit under it and
 * there is more room above; there it stays while it is open. It never covers the line: it is as
 * high as the room on its side at most ([LookupInRoom]).
 */
internal class LookupPlace : PopupPositionProvider {
  /** The list's left edge and the line's lower edge, from the parent's top left. */
  var offset = IntOffset.Zero
  var lineHeight = 0

  /** The list, and the area popups are kept in: the window, or the screen on the desktop. */
  var bounds by mutableStateOf<Pair<IntRect, IntSize>?>(null)
    private set

  /** The list is over the caret's line (`Lookup.isPositionedAboveCaret`). */
  var isAbove by mutableStateOf(false)
    private set

  /** The room on its side of the line, in px (`LookupUi.myMaximumHeight`). */
  var mostHeight by mutableIntStateOf(Int.MAX_VALUE)
    private set

  fun closed() {
    isAbove = false
    mostHeight = Int.MAX_VALUE
  }

  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset {
    val (x, under) = anchorBounds.topLeft + offset
    val above = under - lineHeight
    val below = windowSize.height - under
    if (popupContentSize.height > below && above > below) isAbove = true
    mostHeight = (if (isAbove) above else below).coerceAtLeast(0)
    val size = IntSize(popupContentSize.width, minOf(popupContentSize.height, mostHeight))
    val place = windowSize.keep(x, if (isAbove) above - size.height else under, size)
    bounds = IntRect(place, size) to windowSize
    return place
  }
}

/** The completion list, [content], no higher than the room at its [place]. */
@Composable
internal fun LookupInRoom(place: LookupPlace, content: @Composable () -> Unit) {
  DisposableEffect(place) { onDispose { place.closed() } }
  // On a small screen the popup around it has the limit.
  val isLimited = LocalDock.current == null
  Box(
    Modifier.layout { measurable, constraints ->
        val most = if (isLimited) place.mostHeight else Int.MAX_VALUE
        val placeable =
          measurable.measure(
            constraints.copy(
              minHeight = minOf(constraints.minHeight, most),
              maxHeight = minOf(constraints.maxHeight, most),
            ),
          )
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
      }
      // The room is known only once the whole list has its place: that one frame isn't drawn.
      .drawWithContent { if (!isLimited || size.height <= place.mostHeight) drawContent() },
    propagateMinConstraints = true,
  ) {
    content()
  }
}

/** `DocumentationHtmlUtil.lookupDocPopupWidth`, `lookupDocPopupMinHeight`, and the gap between. */
private val WIDTH = 450.dp
private val LEAST_HEIGHT = 300.dp
private val GAP = 5.dp

/**
 * Quick Documentation of the selected suggestion, beside the completion list (`LookupPopupContext`,
 * `LookupPopupBoundsHandler`): right of it, or left where the right has no room, and as high as the
 * list at most, or 300. It leaves the editor the focus until it [isFocused].
 */
@Composable
internal fun LookupDocumentation(
  list: LookupPlace,
  isFocused: Boolean,
  close: () -> Unit,
  content: @Composable () -> Unit,
) {
  val (bounds, area) = list.bounds ?: return
  val density = LocalDensity.current
  val (x, width) =
    with(density) { besideLookup(bounds, area.width, WIDTH.roundToPx(), GAP.roundToPx()) }
  AppPopup(
    BesideLookup(x, bounds, list.isAbove),
    close.takeIf { isFocused },
    focusable = isFocused,
  ) {
    with(density) {
      Box(
        Modifier.width(width.toDp()).heightIn(max = maxOf(LEAST_HEIGHT, bounds.height.toDp())),
        propagateMinConstraints = true,
      ) {
        content()
      }
    }
  }
}

/**
 * The left edge and the width of a popup beside [list], as `PositionAdjuster.adjustBounds` with
 * RIGHT and LEFT: where it fits, else on the side with more room, narrower.
 */
internal fun besideLookup(list: IntRect, areaWidth: Int, width: Int, gap: Int): Pair<Int, Int> {
  val right = areaWidth - list.right - gap
  val left = list.left - gap
  return when {
    right >= width -> list.right + gap to width
    left >= width -> left - width to width
    right >= left -> list.right + gap to right.coerceAtLeast(0)
    else -> 0 to left
  }
}

private class BesideLookup(
  private val x: Int,
  private val list: IntRect,
  private val isAbove: Boolean,
) : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ) =
    windowSize.keep(
      x,
      if (isAbove) list.bottom - popupContentSize.height else list.top,
      popupContentSize,
    )
}
