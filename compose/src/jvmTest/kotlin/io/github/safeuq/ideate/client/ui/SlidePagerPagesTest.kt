package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

/** What a page remembers, e.g. the Settings window of a project's screen. */
@OptIn(ExperimentalTestApi::class)
class SlidePagerPagesTest {
  private var project by mutableStateOf("alpha")
  private var slides by mutableStateOf(false)
  private var made = 0
  private var gone = 0

  @Composable
  private fun Pager() =
    SlidePager(
      current = project,
      neighbour = { null },
      order = { it.first().code },
      onShow = {},
      canSlide = { _, _ -> false },
      modifier = Modifier.fillMaxSize(),
      slides = slides,
    ) { shown, _ ->
      val number = remember { ++made }
      DisposableEffect(Unit) { onDispose { gone++ } }
      BasicText("$shown $number")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/550
   *
   * A turned tablet changes between the sliding pages of a phone's layout and the wide layout. The
   * page stays: it was built again, and an open Settings window did what Cancel does.
   */
  @Test
  fun `the page stays when the layout changes`() =
    showUi(400, 300, { Pager() }) {
      onNodeWithText("alpha 1").assertExists()
      for (sliding in listOf(true, false, true)) {
        slides = sliding
        waitForIdle()
        onNodeWithText("alpha 1").assertExists()
      }
      assertEquals(0, gone)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/550
   *
   * The wide layout has one screen for all projects, as before: another project keeps what it
   * remembers. On a phone each project has a page of its own.
   */
  @Test
  fun `another project keeps the wide screen and gets its own page on a phone`() =
    showUi(400, 300, { Pager() }) {
      project = "beta"
      waitForIdle()
      onNodeWithText("beta 1").assertExists()
      slides = true
      waitForIdle()
      onNodeWithText("beta 1").assertExists()
      project = "gamma"
      waitForIdle()
      onNodeWithText("gamma 2").assertExists()
      onNodeWithText("beta 1").assertDoesNotExist()
      assertEquals(1, gone)
    }
}
