package io.github.safeuq.ideate.client.kernel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** [SessionSlot]: a session made for a popup that closed meanwhile is not kept (row 136). */
class SessionSlotTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/296
   *
   * A session made after the close is not kept.
   */
  @Test
  fun aSessionMadeAfterTheCloseIsNotKept() {
    val slot = SessionSlot<String>()
    val started = slot.closes
    assertNull(slot.end()) // the popup closes before the call made its session
    assertFalse(slot.keep(started, "late"))
    assertNull(slot.current)
    // The next popup's session is kept, and handed back when that popup closes.
    assertTrue(slot.keep(slot.closes, "next"))
    assertEquals("next", slot.end())
    assertNull(slot.current)
  }
}
