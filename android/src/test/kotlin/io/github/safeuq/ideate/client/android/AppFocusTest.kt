package io.github.safeuq.ideate.client.android

import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppFocusTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/891
   *
   * A menu or popup is a window of its own and takes the focus from the activity's. Told of that as
   * leaving the IDE, the backend closed the popup it had just opened.
   */
  @Test
  fun aPopupIsNotLeavingIdeate() {
    val window = Robolectric.buildActivity(EditorActivity::class.java).get()
    window.onTopResumedActivityChanged(true)
    window.onWindowFocusChanged(false)
    assertTrue(window.isTopResumed, "a popup has the focus")
    window.onTopResumedActivityChanged(false)
    assertFalse(window.isTopResumed, "another app is used")
  }
}
