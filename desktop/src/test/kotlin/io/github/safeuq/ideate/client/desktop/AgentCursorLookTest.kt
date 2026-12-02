package io.github.safeuq.ideate.client.desktop

import java.awt.Color
import java.awt.Point
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
    assertEquals(AgentCursorLook.Tick(5f, 9f, 1f), AgentCursorLook.ripple(0))
    val late = AgentCursorLook.ripple(AgentCursorLook.RIPPLE_MILLIS - 1)!!
    assertTrue(late.inner > 13.9f && late.outer - late.inner < 0.1f && late.alpha < 0.01f)
    assertNull(AgentCursorLook.ripple(-1))
    assertNull(AgentCursorLook.ripple(AgentCursorLook.RIPPLE_MILLIS))
  }

  @Test
  fun labelIsTheCallersNameOrNothing() {
    assertNull(AgentCursorLook.label(null))
    assertNull(AgentCursorLook.label("  "))
    assertEquals("ui", AgentCursorLook.label(" ui "))
    assertEquals(24, AgentCursorLook.label("x".repeat(40))!!.length)
  }

  @Test
  fun colorIsHexOrRefused() {
    assertNull(AgentCursorLook.color(null))
    assertEquals(Color(53, 116, 240), AgentCursorLook.color("#3574F0"))
    assertFailsWith<IllegalArgumentException> { AgentCursorLook.color("blue") }
    assertEquals(Color.WHITE, AgentCursorLook.labelText(Color(53, 116, 240)))
    assertEquals(Color(17, 17, 17), AgentCursorLook.labelText(AgentCursorLook.FILL))
  }
}
