package io.github.safeuq.ideate.client.ui.component

import androidx.compose.ui.unit.IntOffset
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MouseMovementTrackerTest {

  private val bounds = IntBounds(100, 0, 50, 100)

  // ---------------------------------------------------------------------
  // isMovementTowards tests
  // ---------------------------------------------------------------------

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/424
   *
   * Null previous returns true when bounds present.
   */
  @Test
  fun `null previous returns true when bounds present`() {
    assertTrue(
      isMovementTowards(null, IntOffset(10, 10), bounds),
      "null previous means no history — always true",
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/424
   *
   * Null bounds always returns false.
   */
  @Test
  fun `null bounds always returns false`() {
    assertFalse(isMovementTowards(IntOffset(10, 50), IntOffset(20, 52), null))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/424
   *
   * Movement right towards box is true.
   */
  @Test
  fun `movement right towards box is true`() {
    // dx = 10, dy = -2 — mouse moves right (away from x=0) and slightly up.
    // Line through (20, 52): a = -2/10 = -0.2, b = 52 - (-0.2)*20 = 56
    // Left border crossY = (-0.2)*100 + 56 = 36, inside [0, 100) -> true
    assertTrue(
      isMovementTowards(IntOffset(10, 50), IntOffset(20, 52), bounds),
      "heading right towards the submenu",
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/424
   *
   * Movement left away from box is false.
   */
  @Test
  fun `movement left away from box is false`() {
    // dx = 10, dy = 0 — mouse moves left, bounds are to the right of prevLocation.
    // dx > 0 && bounds.x (100) >= prevLocation.x (10) -> false
    assertFalse(
      isMovementTowards(IntOffset(10, 50), IntOffset(0, 50), bounds),
      "heading left, bounds are to the right",
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/424
   *
   * Straight right along y=50 (inside height) is true.
   */
  @Test
  fun `straight right along y=50 (inside height) is true`() {
    // dy == 0 branch: location.y (50) in [0, 100) && dx>0 xor bounds.x(100) > location.x(20)
    // dx=10>0, 100 > 20 is true -> 10>0 xor true = false? Wait, XOR: true xor true = false
    // Re-check: dx > 0 is true, bounds.x > location.x is 100 > 20 = true
    // true xor true = false. That can't be right — let me re-verify.
    // Actually the formula: (dx > 0 xor bounds.x > location.x)
    // The bounds start to the right (100 > 20), so we expect true.
    // dx = 10 > 0 = true; bounds.x(100) > location.x(20) = true
    // true xor true = false... but the algorithm should return true.
    // Let me re-check the Java: `dx > 0 ^ bounds.x > location.x`
    // With dx = prev.x - loc.x = 10 - 20 = -10? Wait, dx = prev.x - loc.x = 10 - 20 = -10
    // So dx = -10, not +10! I had this backwards.
    // dx = -10 < 0, so we check: bounds.x + bounds.width (150) <= prev.x (10)? No -> continue
    // dy = 50 - 50 = 0
    // dy == 0: location.y (50) in [0, 100) = true
    // dx < 0, bounds.x(100) > location.x(20) = true
    // dx<0 xor true = false xor true = true -> true ✓
    assertTrue(
      isMovementTowards(IntOffset(10, 50), IntOffset(20, 50), bounds),
      "straight right along y=50 (inside submenu height)",
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/424
   *
   * Straight right along y=150 (outside height) is false.
   */
  @Test
  fun `straight right along y=150 (outside height) is false`() {
    // dy == 0: location.y (150) >= bounds.y + bounds.height (100) -> not in [0, 100)
    // -> false
    assertFalse(
      isMovementTowards(IntOffset(10, 50), IntOffset(20, 150), bounds),
      "straight right along y=150, outside submenu height",
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/424
   *
   * Point inside bounds is always true.
   */
  @Test
  fun `point inside bounds is always true`() {
    // bounds.contains(120, 50) -> true regardless of previous
    assertTrue(
      isMovementTowards(IntOffset(10, 50), IntOffset(120, 50), bounds),
      "destination point (120, 50) is inside bounds [100,150) x [0,100)",
    )
  }

  // ---------------------------------------------------------------------
  // MouseMovementTracker tests
  // ---------------------------------------------------------------------

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/424
   *
   * Step below margin is not stored.
   */
  @Test
  fun `step below margin is not stored`() {
    // (10, 50) -> (11, 50): distance = 1 < 2, not stored.
    // No far-enough previous point in history, so true.
    val tracker = MouseMovementTracker()
    tracker.reset()
    tracker.isMovingTowards(IntOffset(10, 50), bounds)
    tracker.isMovingTowards(IntOffset(11, 50), bounds)
    // (11, 50) distance from (10, 50) = 1 < 2, NOT stored. Tracker still has only (10, 50).
    // Now calling with (20, 52): distance from (10, 50) = ~10.05 >= 2 -> stored.
    // Previous = (10, 50). isMovementTowards((10,50), (20,52), bounds) = true.
    assertTrue(tracker.isMovingTowards(IntOffset(20, 52), bounds))
    // (20, 52) -> (10, 60): distance ~11.31 >= 2 -> stored.
    // Previous = (20, 52). dx = 10 > 0 && bounds.x(100) >= 20 -> false (heading away).
    assertFalse(tracker.isMovingTowards(IntOffset(10, 60), bounds))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/424
   *
   * Tracker right then away.
   */
  @Test
  fun `tracker right then away`() {
    val tracker = MouseMovementTracker()
    tracker.reset()

    // Feed (10, 50): no previous -> true, stored.
    assertTrue(tracker.isMovingTowards(IntOffset(10, 50), bounds))

    // Feed (11, 50): distance 1 < 2, not stored. isMovingTowards: prevHistory=(10,50),
    // distance = 1 < 2 -> NOT stored. Tracker still has only (10,50).
    // But isMovingTowards still computes: previous=null (only stored point is distance 1 < 2)
    // -> isMovementTowards(null, ...) = true
    assertTrue(tracker.isMovingTowards(IntOffset(11, 50), bounds))

    // Feed (20, 52): distance from (10, 50) = 10.05 >= 2 -> stored.
    // Previous = (10, 50). isMovementTowards((10,50), (20,52), bounds) = true (see above).
    assertTrue(tracker.isMovingTowards(IntOffset(20, 52), bounds))

    // Feed (10, 60): distance from (20, 52) = sqrt(100+64) = ~11.31 >= 2 -> stored.
    // Previous = (20, 52) (distance ~11.31 >= 2, only non-null stored point).
    // dx = 20-10 = 10, dy = 52-60 = -8.
    // dx > 0 && bounds.x(100) >= prevLocation.x(20) -> true -> return false.
    assertFalse(tracker.isMovingTowards(IntOffset(10, 60), bounds))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/424
   *
   * Reset returns true on first call.
   */
  @Test
  fun `reset returns true on first call`() {
    val tracker = MouseMovementTracker()
    tracker.reset()
    tracker.isMovingTowards(IntOffset(10, 50), bounds)
    tracker.reset()
    // After reset, history is all null -> previousLocation = null -> true
    assertTrue(tracker.isMovingTowards(IntOffset(120, 50), bounds))
  }
}
