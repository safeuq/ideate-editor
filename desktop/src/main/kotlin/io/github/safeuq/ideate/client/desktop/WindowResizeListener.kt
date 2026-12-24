package io.github.safeuq.ideate.client.desktop

import java.awt.Cursor
import java.awt.Dimension
import java.awt.Insets
import java.awt.Point
import java.awt.Rectangle

/**
 * `WindowMouseListenerSupport.getResizeCursor`: the cursor for a mouse at [point] in a window of
 * [size], and with it the sides a drag from there moves; null away from the edges. A corner is
 * twice as long as [area] is wide.
 */
internal fun resizeCursor(point: Point, size: Dimension, area: Insets): Int? {
  val top = point.y
  val left = point.x
  val bottom = size.height - top
  val right = size.width - left
  return when {
    minOf(top, left, bottom, right) < 0 -> null
    top < area.top ->
      when {
        left < area.left * 2 -> Cursor.NW_RESIZE_CURSOR
        right < area.right * 2 -> Cursor.NE_RESIZE_CURSOR
        else -> Cursor.N_RESIZE_CURSOR
      }
    bottom < area.bottom ->
      when {
        left < area.left * 2 -> Cursor.SW_RESIZE_CURSOR
        right < area.right * 2 -> Cursor.SE_RESIZE_CURSOR
        else -> Cursor.S_RESIZE_CURSOR
      }
    left < area.left ->
      when {
        top < area.top * 2 -> Cursor.NW_RESIZE_CURSOR
        bottom < area.bottom * 2 -> Cursor.SW_RESIZE_CURSOR
        else -> Cursor.W_RESIZE_CURSOR
      }
    right < area.right ->
      when {
        top < area.top * 2 -> Cursor.NE_RESIZE_CURSOR
        bottom < area.bottom * 2 -> Cursor.SE_RESIZE_CURSOR
        else -> Cursor.E_RESIZE_CURSOR
      }
    else -> null
  }
}

/**
 * `WindowResizeListenerEx.defaultBorder`: a popup that can't be moved keeps its top left corner, so
 * only its right and bottom edges resize it.
 */
internal fun resizeArea(
  movable: Boolean,
  onMac: Boolean = System.getProperty("os.name").startsWith("Mac"),
): Insets {
  val zone = if (onMac) 8 else 4 // popup.resize.zone.macos, .windows and .x11
  return if (movable) Insets(zone, zone, zone, zone) else Insets(0, 0, zone, zone)
}

/**
 * `updateBounds` of `WindowResizeListener` and, for [Cursor.DEFAULT_CURSOR], `WindowMoveListener`:
 * [start] after a drag by [delta] that began with [cursor]; never smaller than [minimum].
 */
internal fun draggedBounds(
  start: Rectangle,
  cursor: Int,
  delta: Point,
  minimum: Dimension,
): Rectangle {
  if (cursor == Cursor.DEFAULT_CURSOR)
    return Rectangle(start.x + delta.x, start.y + delta.y, start.width, start.height)
  val movesLeft =
    cursor in setOf(Cursor.NW_RESIZE_CURSOR, Cursor.W_RESIZE_CURSOR, Cursor.SW_RESIZE_CURSOR)
  val movesRight =
    cursor in setOf(Cursor.NE_RESIZE_CURSOR, Cursor.E_RESIZE_CURSOR, Cursor.SE_RESIZE_CURSOR)
  val movesTop =
    cursor in setOf(Cursor.NW_RESIZE_CURSOR, Cursor.N_RESIZE_CURSOR, Cursor.NE_RESIZE_CURSOR)
  val movesBottom =
    cursor in setOf(Cursor.SW_RESIZE_CURSOR, Cursor.S_RESIZE_CURSOR, Cursor.SE_RESIZE_CURSOR)
  val wider = if (movesLeft) -delta.x else if (movesRight) delta.x else 0
  val higher = if (movesTop) -delta.y else if (movesBottom) delta.y else 0
  val width = maxOf(start.width + wider, minimum.width)
  val height = maxOf(start.height + higher, minimum.height)
  return Rectangle(
    if (movesLeft) start.x + start.width - width else start.x,
    if (movesTop) start.y + start.height - height else start.y,
    width,
    height,
  )
}
