package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/** Find Next between two presses of Add Selection for Next Occurrence. */
class NextOccurrenceFindTest {
  private var file by mutableStateOf(EditorFile("/a.txt", TEXT, emptyList(), emptyList()))
  private val pressed = mutableListOf<Boolean>()

  private fun select(from: Int, to: Int) {
    file = file.copy(caret = to, selectionStart = from, selectionEnd = to)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/622
   *
   * Find Next goes on with the occurrence, in whole words (`FindManager.setFindNextModel`), and the
   * press after it is a repeated one; after a click it isn't.
   */
  @Test
  fun `find next between two presses`() {
    lastOccurrence = null
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { caret, anchor, _ -> select(minOf(caret, anchor), maxOf(caret, anchor)) },
        undo = {},
        redo = {},
        moveCarets = { _, _ -> },
        caretAction = { _, _, repeated, _ ->
          pressed += repeated
          if (pressed.size == 1) select(0, 3)
        },
      )
    showUi(
      400,
      240,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(file, SCHEME, actions, Modifier.size(400.dp, 240.dp).testTag("editor"))
        }
      },
    ) {
      val editor = onNodeWithTag("editor")
      fun next() {
        editor.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.G) } }
        waitForIdle()
      }
      editor.performMouseInput { click(Offset(120.dp.toPx(), 10.dp.toPx())) }
      waitForIdle()
      next()
      next()
      editor.performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.G) } }
      waitForIdle()
      assertEquals(TEXT.lastIndexOf("one"), file.selectionStart)
      next()
      editor.performMouseInput { click(Offset(120.dp.toPx(), 10.dp.toPx())) }
      waitForIdle()
      next()
      assertEquals(listOf(false, true, true, false), pressed)
    }
    lastOccurrence = null
  }

  private companion object {
    const val TEXT = "one two three\nbone\none"
    val SCHEME =
      EditorScheme(
        "Test",
        listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
        listOf(mapOf("CARET_ROW_COLOR" to 0xFF1E1F22, "SELECTION_BACKGROUND" to 0xFF00FF00)),
        emptyMap(),
      )
  }
}
