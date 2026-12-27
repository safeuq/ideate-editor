package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorFont
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.editorFont
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class LineSpacingTest {
  @AfterTest
  fun backToDefaults() {
    editorFont = EditorFont()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/509
   *
   * An open editor's rows follow a change of the line spacing alone: 22 px at 1.2, 11 px at 0.6
   * (size 13: 18 px of font height). The caret row's band is as high as a row.
   */
  @Test
  fun anOpenEditorFollowsTheLineSpacing() {
    val caretRow = 0xFF00FF00
    val scheme =
      EditorScheme(
        "Test",
        listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
        listOf(mapOf("CARET_ROW_COLOR" to caretRow)),
        emptyMap(),
      )
    val file = EditorFile("/A.java", "a\nb\n", emptyList(), emptyList(), editable = true)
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
      200,
      100,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(file, scheme, actions, Modifier.size(200.dp, 100.dp).testTag("editor"))
        }
      },
    ) {
      fun rowHeight(): Int {
        val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
        return (0 until pixels.height).count { pixels[150, it] == Color(caretRow) }
      }
      assertEquals(22, rowHeight())
      runOnIdle { editorFont = EditorFont(lineSpacing = 0.6f) }
      waitForIdle()
      assertEquals(11, rowHeight())
    }
  }
}
