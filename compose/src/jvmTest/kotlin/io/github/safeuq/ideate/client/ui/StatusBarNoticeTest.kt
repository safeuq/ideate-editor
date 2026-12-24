package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import io.github.safeuq.ideate.client.session.BackgroundTask
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class StatusBarNoticeTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/677
   *
   * While a task ran, the notice about a key (⌘E, not in Ideate yet) wasn't shown at all.
   */
  @Test
  fun aNoticeGoesBeforeARunningTask() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    val state = session.state.value.copy(tasks = listOf(BackgroundTask(1, "Indexing")))
    var isNotice by mutableStateOf(true)
    showUi(
      480,
      100,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          StatusBar(state, session, "Not yet", false, isNotice, narrow = true, windowFocused = true)
        }
      },
    ) {
      onNodeWithText("Not yet").assertExists()
      isNotice = false
      waitForIdle()
      onNodeWithText("Not yet").assertDoesNotExist()
    }
  }
}
