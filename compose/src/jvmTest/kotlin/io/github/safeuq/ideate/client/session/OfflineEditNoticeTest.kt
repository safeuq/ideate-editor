package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals

/** When a file's "Changes in the document might be lost" shows, as in JetBrains Client. */
class OfflineEditNoticeTest {
  private val delays = mutableListOf<() -> Unit>()
  private var shown = emptySet<String>()
  private val notice = OfflineEditNotice({ _, action -> delays += action }, { shown = it })

  /** Bug: https://github.com/safeuq/ideate-editor/issues/516 */
  @Test
  fun onlyFilesEditedDuringALongOutageShowIt() {
    notice.edited("/before")
    notice.connectionChanged(true)
    notice.edited("/a")
    assertEquals(emptySet(), shown)
    delays.single()()
    assertEquals(setOf("/a"), shown)
    notice.edited("/b")
    assertEquals(setOf("/a", "/b"), shown)
    notice.connectionChanged(false)
    assertEquals(emptySet(), shown)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/516
   *
   * The delay of an outage that is over must not show the strip early in the next one.
   */
  @Test
  fun aShortOutageShowsNothing() {
    notice.connectionChanged(true)
    notice.edited("/a")
    notice.connectionChanged(false)
    notice.connectionChanged(true)
    notice.edited("/a")
    delays.first()()
    assertEquals(emptySet(), shown)
  }
}
