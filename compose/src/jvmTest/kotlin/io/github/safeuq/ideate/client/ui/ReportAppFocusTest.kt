package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ReportAppFocusTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * Going from one window of Ideate to another told the backend that the focus was lost and gained.
   */
  @Test
  fun `the focus is lost only when it stays away`() = runComposeUiTest {
    var hasFocus by mutableStateOf(true)
    val reported = mutableListOf<Boolean>()
    mainClock.autoAdvance = false
    setContent {
      CompositionLocalProvider(LocalAppHasFocus provides { hasFocus }) {
        ReportAppFocus { reported += it }
      }
    }
    fun change(focused: Boolean, wait: Long) {
      hasFocus = focused
      waitForIdle()
      mainClock.advanceTimeBy(wait)
      waitForIdle()
    }
    change(true, 50)
    assertEquals(listOf(true), reported)
    change(false, FOCUS_SETTLES_MS / 2)
    change(true, FOCUS_SETTLES_MS * 2)
    assertEquals(listOf(true), reported)
    change(false, FOCUS_SETTLES_MS * 2)
    change(true, 50)
    assertEquals(listOf(true, false, true), reported)
  }
}
