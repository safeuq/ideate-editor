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
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertTrue

class CaretRowBandTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/623
   *
   * The caret row covers the backgrounds of the layers below its own (syntax colours, 1000), as in
   * IntelliJ's `IterationState`: the band had a hole behind such text, e.g. in a Markdown file. A
   * layer above it, e.g. a warning, and the other rows keep theirs.
   */
  @Test
  fun theCaretRowCoversTheSyntaxBackgrounds() {
    val band = 0xFF00FF00
    val syntax = 0xFFFF0000
    val warning = 0xFF0000FF
    val scheme =
      EditorScheme(
        "Test",
        listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
        listOf(mapOf("CARET_ROW_COLOR" to band)),
        emptyMap(),
      )
    fun highlight(id: Long, start: Int, end: Int, layer: Int, background: Long) =
      Highlight(id, start, end, layer, TextStyle(background = background))
    val file =
      EditorFile(
        "/a.md",
        "aaaa bbbb\naaaa\n",
        listOf(
          highlight(1, 0, 4, 1000, syntax),
          highlight(2, 5, 9, 4000, warning),
          highlight(3, 10, 14, 1000, syntax),
        ),
        emptyList(),
        editable = true,
      )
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
      300,
      100,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(file, scheme, actions, Modifier.size(300.dp, 100.dp).testTag("editor"))
        }
      },
    ) {
      val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
      val rows =
        (0 until pixels.height).map { y ->
          (0 until pixels.width).map { x -> pixels[x, y] }.toSet()
        }
      val caretRow = rows.filter { Color(band) in it }
      assertTrue(caretRow.any { Color(warning) in it }, "the warning's background is gone")
      assertTrue(caretRow.none { Color(syntax) in it }, "the band has a hole")
      assertTrue(rows.any { Color(syntax) in it }, "the other row has no background")
    }
  }
}
