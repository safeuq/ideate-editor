package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.DebugFrame
import io.github.safeuq.ideate.client.session.DebugPause
import io.github.safeuq.ideate.client.session.TextFragment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonPrimitive

@OptIn(ExperimentalTestApi::class)
class FrameListTest {
  private fun frame(id: Int, name: String) =
    DebugFrame(JsonPrimitive(id), listOf(TextFragment(name, 0, null)))

  private fun pause(context: Int, vararg frames: DebugFrame) =
    DebugPause(
      JsonPrimitive(context),
      null,
      frame = frames.first().id,
      frames = frames.toList(),
      framesLoading = false,
    )

  /**
   * The list grows from one frame to three at the next pause, and a click gives that row's frame.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun theNextPausesFramesAllShow() = runComposeUiTest {
    var pause by mutableStateOf(pause(1, frame(1, "main:5, Main")))
    val chosen = mutableListOf<DebugFrame>()
    setContent { FrameList(pause, chosen::add, Modifier.size(400.dp, 200.dp)) }
    onNodeWithText("main:5, Main").assertIsDisplayed()
    pause =
      pause(2, frame(2, "lambda:11, Main"), frame(3, "2 hidden frames"), frame(4, "main:10, Main"))
    onNodeWithText("2 hidden frames").assertIsDisplayed()
    onNodeWithText("main:10, Main").performClick()
    assertEquals(listOf(pause.frames[2]), chosen)
  }

  /**
   * A step that took longer than 100 ms emptied the list, and the focus went with it: the next F8
   * went nowhere.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun theFocusStaysWhileTheProgramRuns() = runComposeUiTest {
    var pause by mutableStateOf<DebugPause?>(pause(1, frame(1, "main:5, Main")))
    setContent { FramesView(pause, {}, Modifier.size(400.dp, 200.dp)) { _, _ -> } }
    onNodeWithText("main:5, Main").performClick()
    onNode(isFocused()).assertExists()
    pause = null
    mainClock.advanceTimeBy(500)
    onNodeWithText("Frames are not available").assertIsDisplayed()
    onNode(isFocused()).assertExists()
    pause = pause(2, frame(2, "main:4, Main"))
    onNodeWithText("main:4, Main").assertIsDisplayed()
    onNode(isFocused()).assertExists()
  }
}
