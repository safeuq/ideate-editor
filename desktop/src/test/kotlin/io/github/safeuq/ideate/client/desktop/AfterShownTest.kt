package io.github.safeuq.ideate.client.desktop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class AfterShownTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * After a restart an editor window of its own opened before the main window, which then covered
   * it.
   */
  @Test
  fun aRestoredWindowWaitsForTheMainOne() = runDesktopComposeUiTest {
    var isMainShown = false
    var isOpened = false
    setContent { AfterShown({ isMainShown }) { isOpened = true } }
    mainClock.advanceTimeBy(500)
    assertEquals(false, isOpened)
    isMainShown = true
    mainClock.advanceTimeBy(100)
    waitForIdle()
    assertEquals(true, isOpened)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/738: Shift+F4 opens it at once. */
  @Test
  fun aNewWindowOpensAtOnce() = runDesktopComposeUiTest {
    var isOpened = false
    setContent { AfterShown({ true }) { isOpened = true } }
    assertEquals(true, isOpened)
  }
}
