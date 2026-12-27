package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test

class ReadOnlyHintTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/595
   *
   * The hint after an edit in a read-only file goes with the next key, but not with a modifier.
   */
  @Test
  fun theHintGoesWithTheNextKey() {
    var shown by mutableStateOf(false)
    val file = EditorFile("/A.java", "a\nb\nc\n", emptyList(), emptyList(), editable = true)
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { _, _, _ -> },
        undo = {},
        redo = {},
        lookupKey = {},
      )
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            EditorScheme(
              "Test",
              listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
              emptyList(),
              emptyMap(),
            ),
            actions,
            Modifier.size(400.dp, 200.dp).testTag("editor"),
            closeReadOnlyHint = { shown = false }.takeIf { shown },
          )
        }
      },
    ) {
      fun hints(count: Int) = onAllNodesWithText("File is read-only").assertCountEquals(count)
      onNodeWithTag("editor").performMouseInput { click() }
      hints(0)
      runOnIdle { shown = true }
      waitForIdle()
      hints(1)
      onNodeWithTag("editor").performKeyInput { pressKey(Key.ShiftLeft) }
      waitForIdle()
      hints(1)
      onNodeWithTag("editor").performKeyInput { pressKey(Key.DirectionDown) }
      waitForIdle()
      hints(0)
    }
  }
}
