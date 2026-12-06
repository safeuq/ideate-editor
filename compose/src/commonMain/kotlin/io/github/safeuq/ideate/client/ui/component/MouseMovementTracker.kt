package io.github.safeuq.ideate.client.ui.component

import androidx.compose.ui.unit.IntOffset

/**
 * A rectangle defined by left edge, top edge, width and height (matching AWT `Rectangle`
 * semantics). `contains(x, y)` uses `x <= px && px < x + width && y <= py && py < y + height`; an
 * empty rectangle (width or height <= 0) contains nothing.
 *
 * Stands in for `java.awt.Rectangle`, which commonMain (also built for Android) cannot use.
 */
data class IntBounds(
  val x: Int,
  val y: Int,
  val width: Int,
  val height: Int,
) {
  /** Whether [x], [y] falls strictly inside this rectangle (AWT `Rectangle.contains` semantics). */
  fun contains(x: Int, y: Int): Boolean {
    if (width <= 0 || height <= 0) return false
    return this.x <= x && x < this.x + width && this.y <= y && y < this.y + height
  }
}

/**
 * Keeps a ring-buffer history of the last four mouse-location changes and decides whether the mouse
 * is currently moving towards a given rectangular region on screen.
 *
 * Port of `MouseMovementTracker`
 * (`intellij-community-263.7307.200/platform/util/ui/src/com/intellij/ui/MouseMovementTracker.java`).
 */
class MouseMovementTracker {
  companion object {
    private const val HISTORY_SIZE = 4
    private const val MOVEMENT_MARGIN_PX = 2
  }

  private val history = arrayOfNulls<IntOffset>(HISTORY_SIZE)
  private var currentIndex: Int = 0

  /** Clears the ring buffer so the next call has no previous reference point. */
  fun reset() {
    history.fill(null)
  }

  /**
   * Whether the mouse at [currentLocation] is moving towards [bounds], based on the furthest stored
   * previous location. Stores [currentLocation] if it differs enough from the last stored point.
   *
   * Port of `MouseMovementTracker.isMovingTowards`
   * (`intellij-community-263.7307.200/platform/util/ui/src/com/intellij/ui/MouseMovementTracker.java:28-48`).
   */
  fun isMovingTowards(currentLocation: IntOffset, bounds: IntBounds?): Boolean {
    // Finding some previous location distant enough from the current one.
    var previousLocation: IntOffset? = null
    for (i in 0 until HISTORY_SIZE) {
      val point = history[(currentIndex - i + HISTORY_SIZE) % HISTORY_SIZE]
      if (point != null && point.distance(currentLocation) >= MOVEMENT_MARGIN_PX) {
        previousLocation = point
        break
      }
    }

    // Store the current location if it differs enough from the previous one.
    val latestStored = history[currentIndex % HISTORY_SIZE]
    if (latestStored == null || currentLocation.distance(latestStored) >= MOVEMENT_MARGIN_PX) {
      currentIndex = (currentIndex + 1) % HISTORY_SIZE
      history[currentIndex] = currentLocation
    }

    return isMovementTowards(previousLocation, currentLocation, bounds)
  }
}

/** Euclidean distance between two screen points. */
private fun IntOffset.distance(other: IntOffset): Double {
  val dx = this.x - other.x
  val dy = this.y - other.y
  return kotlin.math.hypot(dx.toDouble(), dy.toDouble())
}

/**
 * Whether movement from [previousLocation] to [currentLocation] is towards the specified
 * rectangular area [bounds] in screen coordinates.
 *
 * Port of `ScreenUtil.isMovementTowards`
 * (`intellij-community-263.7307.200/platform/util/ui/src/com/intellij/ui/ScreenUtil.java:501-554`),
 * keeping `float` arithmetic to match rounding.
 */
internal fun isMovementTowards(
  previousLocation: IntOffset?,
  currentLocation: IntOffset,
  bounds: IntBounds?,
): Boolean {
  if (bounds == null) {
    return false
  }
  if (previousLocation == null || previousLocation == currentLocation) {
    return true
  }
  // Consider any movement inside a rectangle as a valid movement towards.
  if (bounds.contains(currentLocation.x, currentLocation.y)) {
    return true
  }

  val dx = previousLocation.x - currentLocation.x
  val dy = previousLocation.y - currentLocation.y

  // Check if the mouse goes out of the control.
  if (dx > 0 && bounds.x >= previousLocation.x) return false
  if (dx < 0 && bounds.x + bounds.width <= previousLocation.x) return false
  if (dy < 0 && bounds.y + bounds.height <= previousLocation.y) return false
  if (dy > 0 && bounds.y >= previousLocation.y) return false
  if (dx == 0) {
    return (currentLocation.x >= bounds.x && currentLocation.x < bounds.x + bounds.width) &&
      ((dy > 0) != (bounds.y > currentLocation.y))
  }
  if (dy == 0) {
    return (currentLocation.y >= bounds.y && currentLocation.y < bounds.y + bounds.height) &&
      ((dx > 0) != (bounds.x > currentLocation.x))
  }

  // Calculate line equation parameters - y = a * x + b.
  val a = dy.toFloat() / dx.toFloat()
  val b = currentLocation.y.toFloat() - a * currentLocation.x.toFloat()

  // Check if crossing point with any tooltip border line is within bounds.
  // Don't bother with floating point inaccuracy here.

  // Left border.
  var crossY = a * bounds.x + b
  if (crossY >= bounds.y && crossY < bounds.y + bounds.height) return true

  // Right border.
  crossY = a * (bounds.x + bounds.width) + b
  if (crossY >= bounds.y && crossY < bounds.y + bounds.height) return true

  // Top border.
  var crossX = (bounds.y - b) / a
  if (crossX >= bounds.x && crossX < bounds.x + bounds.width) return true

  // Bottom border.
  crossX = (bounds.y + bounds.height - b) / a
  if (crossX >= bounds.x && crossX < bounds.x + bounds.width) return true

  return false
}
