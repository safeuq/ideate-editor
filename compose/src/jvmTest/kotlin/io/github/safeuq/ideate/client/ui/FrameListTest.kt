package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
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
}
