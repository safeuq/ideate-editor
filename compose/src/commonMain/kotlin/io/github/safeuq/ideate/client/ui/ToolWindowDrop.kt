package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

/*
 * Where a dragged tool window button lands: the arithmetic of IntelliJ's ToolWindowDragHelper,
 * AbstractDroppableStripe.recomputeBounds and ToolWindowDropArea, in dp and without any UI. Its
 * sizes were taken from the source (docs/plans/tool-window-layout.md, issue 536).
 */

/** `StripeButtonSeparator`'s preferred height: the line between a side's two halves. */
const val STRIPE_SEPARATOR = 11f

/** `StripeV2.getFirstVisibleToolWindowSize`: the width of a side with nothing open. */
const val DROP_SIDE_WIDTH = 350f

/** `getToolWindowDropAreaBounds`: the bottom area's least height; else a quarter of the panes. */
const val DROP_BOTTOM_LEAST = 200f

/** `StripeV2.containsPoint`: the foot takes drops up to this much above its buttons. */
const val DROP_FOOT_EXTRA = 40f

/**
 * One end of a bar while a button is dragged: the buttons of [groups] as drawn, without the dragged
 * one, e.g. `[(LEFT_TOP, [Project]), (LEFT_BOTTOM, [Structure])]`. [fromTheFoot]: the bottom group,
 * drawn with the first button lowest.
 */
data class BarSection(
  val groups: List<Pair<Place, List<ToolWindow>>>,
  val fromTheFoot: Boolean = false,
)

/**
 * A place for the dragged window: [place], in front of [before] in the side's order, or last there.
 * [index]: where the gap opens among the drawn buttons of its group.
 */
data class ToolWindowDrop(val place: Place, val before: ToolWindow?, val index: Int)

/**
 * The drop for a dragged button starting at [along], measured from the section's start. A button
 * gives way while the dragged one starts before its middle, as does the separator; an empty group
 * keeps one button's length open. Example, buttons 40 long: `[Project, Commit] | [Structure]`, 30
 * is between Project and Commit, 84 the end of the first group, 90 in front of Structure. [button]
 * is the dragged one's length, [length] each other's: with names they differ.
 */
fun BarSection.dropAt(
  along: Float,
  button: Float,
  length: (ToolWindow) -> Float = { button },
): ToolWindowDrop {
  fun drop(group: Pair<Place, List<ToolWindow>>, index: Int): ToolWindowDrop {
    val (place, drawn) = group
    // From the foot, the button drawn above the gap is the next one in the order.
    return ToolWindowDrop(place, drawn.getOrNull(if (fromTheFoot) index - 1 else index), index)
  }
  var at = 0f
  groups.forEachIndexed { number, group ->
    if (number > 0) {
      if (along < at + STRIPE_SEPARATOR / 2)
        return drop(groups[number - 1], groups[number - 1].second.size)
      at += STRIPE_SEPARATOR
    }
    group.second.forEachIndexed { index, window ->
      if (along < at + length(window) / 2) return drop(group, index)
      at += length(window)
    }
    if (group.second.isEmpty()) at += button
  }
  return drop(groups.last(), groups.last().second.size)
}

/**
 * The panes between the bars, as drop areas: [panes] is their whole rectangle, [open] each open
 * window's. An open side is its own area; a closed one lies at its edge.
 */
data class PaneAreas(val panes: Rect, val open: Map<Place, Rect>) {
  private fun openArea(side: Side): Rect? =
    open
      .filterKeys { it.side == side }
      .values
      .reduceOrNull { one, other ->
        Rect(
          minOf(one.left, other.left),
          minOf(one.top, other.top),
          maxOf(one.right, other.right),
          maxOf(one.bottom, other.bottom),
        )
      }

  private fun area(side: Side): Rect {
    openArea(side)?.let {
      return it
    }
    if (side == Side.BOTTOM)
      return panes.copy(top = panes.bottom - maxOf(DROP_BOTTOM_LEAST, panes.height / 4))
    // The sides end where an open bottom area starts (documentBounds).
    val above = panes.copy(bottom = openArea(Side.BOTTOM)?.top ?: panes.bottom)
    return if (side == Side.LEFT) above.copy(right = above.left + DROP_SIDE_WIDTH)
    else above.copy(left = above.right - DROP_SIDE_WIDTH)
  }

  /**
   * The rectangle [place] would take: its half of the side's area, by the divider if it has one.
   */
  fun target(place: Place): Rect {
    val area = area(place.side)
    val halves = Place.entries.filter { it.side == place.side }
    if (halves.all { it in open }) return open.getValue(place)
    return when {
      place.side == Side.BOTTOM && place.split -> area.copy(left = area.center.x)
      place.side == Side.BOTTOM -> area.copy(right = area.center.x)
      place.split -> area.copy(top = area.center.y)
      else -> area.copy(bottom = area.center.y)
    }
  }

  /** The place under [pointer]: [own] side first, then left, bottom, right; null: none. */
  fun placeAt(pointer: Offset, own: Side): Place? {
    val side =
      listOf(own, Side.LEFT, Side.BOTTOM, Side.RIGHT).firstOrNull { area(it).contains(pointer) }
        ?: return null
    val (first, second) = Place.entries.filter { it.side == side }
    val split = target(second)
    val inSecond = if (side == Side.BOTTOM) pointer.x >= split.left else pointer.y >= split.top
    return if (inSecond) second else first
  }
}
