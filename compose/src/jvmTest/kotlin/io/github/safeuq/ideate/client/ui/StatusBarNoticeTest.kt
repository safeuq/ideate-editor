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
import kotlin.test.assertEquals
import kotlin.test.assertSame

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

  /**
   * The log was a part of the session's state, so each line composed the whole screen again, about
   * twice per typed letter. The wide bar still shows the last line, a phone's bar doesn't.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/710
   */
  @Test
  fun aLogLineChangesOnlyTheStatusBar() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    val state = session.state.value
    var isNarrow by mutableStateOf(false)
    showUi(
      900,
      100,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          StatusBar(state, session, "", false, narrow = isNarrow, windowFocused = true)
        }
      },
    ) {
      session.log("first")
      waitForIdle()
      onNodeWithText("first", substring = true).assertExists()
      repeat(200) { session.log("line $it") }
      waitForIdle()
      onNodeWithText("line 199", substring = true).assertExists()
      assertEquals(200, session.logLines.value.size)
      assertSame(state, session.state.value)
      isNarrow = true
      waitForIdle()
      onNodeWithText("line 199", substring = true).assertDoesNotExist()
    }
  }
}
