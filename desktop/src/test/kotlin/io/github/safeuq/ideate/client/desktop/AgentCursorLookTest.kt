package io.github.safeuq.ideate.client.desktop

import java.awt.Point
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AgentCursorLookTest {
  @Test
  fun glideStartsAtFromAndEndsAtTo() {
    val from = Point(0, 0)
    val to = Point(100, 40)
    assertEquals(from, AgentCursorLook.glide(from, to, 0))
    assertEquals(Point(87, 35), AgentCursorLook.glide(from, to, AgentCursorLook.GLIDE_MILLIS / 2))
    assertEquals(to, AgentCursorLook.glide(from, to, AgentCursorLook.GLIDE_MILLIS * 2))
  }

  @Test
  fun rippleGrowsAndFades() {
    assertEquals(2f to 1f, AgentCursorLook.ripple(0))
    assertNull(AgentCursorLook.ripple(-1))
    assertNull(AgentCursorLook.ripple(AgentCursorLook.RIPPLE_MILLIS))
  }
}
