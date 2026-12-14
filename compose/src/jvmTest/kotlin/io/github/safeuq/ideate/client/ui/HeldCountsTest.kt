package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.StatusItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Row 138: the counter's 3 s hold keeps a file's own last counts, never another file's. */
class HeldCountsTest {
  private val threeErrors = listOf(StatusItem("ERROR", emptyList(), 3, "3 errors"))
  private val lastFinished = "/p/A.java" to threeErrors

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/311
   *
   * Another files counts are not held.
   */
  @Test
  fun anotherFilesCountsAreNotHeld() {
    assertNull(heldItems(lastFinished, "/p/B.java", emptyRun = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/311
   *
   * The same files counts are held while its new run has found nothing.
   */
  @Test
  fun theSameFilesCountsAreHeldWhileItsNewRunHasFoundNothing() {
    assertEquals(threeErrors, heldItems(lastFinished, "/p/A.java", emptyRun = true))
    assertNull(heldItems(lastFinished, "/p/A.java", emptyRun = false))
  }
}
