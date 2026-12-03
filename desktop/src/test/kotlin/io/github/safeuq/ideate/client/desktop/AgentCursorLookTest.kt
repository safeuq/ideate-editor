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
    val quarter = AgentCursorLook.RIPPLE_MILLIS / 4
    assertNull(AgentCursorLook.ripple(0)) // the pointer is still shrinking
    assertNull(AgentCursorLook.ripple(quarter))
    assertNull(AgentCursorLook.ripple(-1))
    assertNull(AgentCursorLook.ripple(AgentCursorLook.RIPPLE_MILLIS))
    val (early, earlyAlpha) = AgentCursorLook.ripple(quarter + 5)!!
    val (late, lateAlpha) = AgentCursorLook.ripple(AgentCursorLook.RIPPLE_MILLIS - 1)!!
    assertTrue(early > 3f && early < 4f && earlyAlpha > 0.95f)
    assertTrue(late > 15.9f && lateAlpha < 0.01f)
  }

  @Test
  fun pointerShrinksAndComesBack() {
    assertEquals(1f, AgentCursorLook.pressScale(0))
    assertEquals(0.82f, AgentCursorLook.pressScale(quarter()), 0.001f)
    assertEquals(1f, AgentCursorLook.pressScale(AgentCursorLook.RIPPLE_MILLIS / 2 + 1))
    assertEquals(1f, AgentCursorLook.pressScale(-1))
  }

  private fun quarter() = AgentCursorLook.RIPPLE_MILLIS / 4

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
    // The default is IntelliJ blue; a bright colour such as cyan gets dark tag text.
    assertEquals(Color(53, 116, 240), AgentCursorLook.FILL)
    assertEquals(Color(17, 17, 17), AgentCursorLook.labelText(Color(0, 255, 255)))
  }
}
