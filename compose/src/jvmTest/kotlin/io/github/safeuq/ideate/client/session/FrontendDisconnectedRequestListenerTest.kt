package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals

/** When a file's "Changes in the document might be lost" shows, as in JetBrains Client. */
class FrontendDisconnectedRequestListenerTest {
  private val delays = mutableListOf<() -> Unit>()
  private var shown = emptySet<String>()
  private val listener =
    FrontendDisconnectedRequestListener({ _, action -> delays += action }, { shown = it })

  /** Bug: https://github.com/safeuq/ideate-editor/issues/516 */
  @Test
  fun onlyFilesEditedDuringALongOutageShowIt() {
    listener.edited("/before")
    listener.connectionChanged(true)
    listener.edited("/a")
    assertEquals(emptySet(), shown)
    delays.single()()
    assertEquals(setOf("/a"), shown)
    listener.edited("/b")
    assertEquals(setOf("/a", "/b"), shown)
    listener.connectionChanged(false)
    assertEquals(emptySet(), shown)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/516
   *
   * The delay of an outage that is over must not show the strip early in the next one.
   */
  @Test
  fun aShortOutageShowsNothing() {
    listener.connectionChanged(true)
    listener.edited("/a")
    listener.connectionChanged(false)
    listener.connectionChanged(true)
    listener.edited("/a")
    delays.first()()
    assertEquals(emptySet(), shown)
  }
}
