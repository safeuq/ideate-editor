package io.github.safeuq.ideate.client.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

/** The app menu's Settings… never points at a closed window (row 157). */
class PreferencesHandlersTest {
  private var handler: (() -> Unit)? = null
  private val handlers = PreferencesHandlers { handler = it }
  private val alpha = {}
  private val beta = {}

  @Test
  fun closingTheFocusedWindowHandsTheItemToTheOther() {
    handlers.opened(alpha)
    handlers.opened(beta)
    handlers.focused(beta)
    handlers.closed(beta)
    assertSame(alpha, handler)
  }

  @Test
  fun closingTheLastWindowClearsTheItem() {
    handlers.opened(alpha)
    handlers.closed(alpha)
    assertNull(handler)
  }

  @Test
  fun closingAnotherWindowKeepsTheFocusedOne() {
    handlers.opened(alpha)
    handlers.opened(beta)
    handlers.focused(alpha)
    handlers.closed(beta)
    assertSame(alpha, handler)
    assertEquals(true, handler != null)
  }
}
