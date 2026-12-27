package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import io.github.safeuq.ideate.client.ui.component.keep

/** The completion list's [place], which keeps where the list went, for what opens beside it. */
internal class LookupPlace : PopupPositionProvider {
  var place = PopupPlacement(IntOffset.Zero, 0)

  /** The list, and the area popups are kept in: the window, or the screen on the desktop. */
  var bounds by mutableStateOf<Pair<IntRect, IntSize>?>(null)
    private set

  /** The list is over the caret's line (`Lookup.isPositionedAboveCaret`). */
  var isAbove by mutableStateOf(false)
    private set

  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset {
    val offset =
      place.calculatePosition(anchorBounds, windowSize, layoutDirection, popupContentSize)
    bounds = IntRect(offset, popupContentSize) to windowSize
    isAbove = offset.y < place.top(anchorBounds)
    return offset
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
