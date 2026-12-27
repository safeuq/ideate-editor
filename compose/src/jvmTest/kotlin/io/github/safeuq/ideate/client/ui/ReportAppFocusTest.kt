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
        ReportAppFocus("alpha") { _, focused -> reported += focused }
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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/959
   *
   * The second open project never got the focus, so the backend never analysed its files: "Paused…"
   * in the editor and an empty Structure window.
   */
  @Test
  fun `another project on screen takes the focus over`() = runComposeUiTest {
    var hasFocus by mutableStateOf(true)
    var shown by mutableStateOf("alpha")
    val reported = mutableListOf<Pair<String, Boolean>>()
    setContent {
      CompositionLocalProvider(LocalAppHasFocus provides { hasFocus }) {
        ReportAppFocus(shown) { project, focused -> reported += project to focused }
      }
    }
    waitForIdle()
    shown = "beta"
    waitForIdle()
    assertEquals(listOf("alpha" to true, "alpha" to false, "beta" to true), reported)

    reported.clear()
    hasFocus = false
    waitForIdle()
    mainClock.advanceTimeBy(FOCUS_SETTLES_MS * 2)
    waitForIdle()
    shown = "alpha"
    waitForIdle()
    mainClock.advanceTimeBy(FOCUS_SETTLES_MS * 2)
    waitForIdle()
    hasFocus = true
    waitForIdle()
    assertEquals(listOf("beta" to false, "alpha" to false, "alpha" to true), reported)
  }
}
