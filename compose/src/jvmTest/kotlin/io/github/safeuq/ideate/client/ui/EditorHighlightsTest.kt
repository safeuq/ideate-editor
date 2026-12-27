package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorFont
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class EditorHighlightsTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
      listOf(emptyMap()),
      emptyMap(),
    )

  private fun highlight(start: Int, color: Long) =
    Highlight(start.toLong(), start, start + 4, 1, TextStyle(foreground = color))

  private var file by mutableStateOf(EditorFile("/A.java", "", emptyList(), emptyList()))

  private fun showEditor(check: ComposeUiTest.() -> Unit) =
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            EditorActions({}, {}, { _, _, _ -> }, {}, {}),
            Modifier.size(400.dp, 200.dp).testTag("editor"),
          )
        }
      },
      check,
    )

  /** The colours of the first three lines: "red", "green" or "none". */
  private fun ComposeUiTest.lineColours(): List<String> {
    waitForIdle()
    val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
    val line = EditorLineMetrics.of(EditorFont().size, EditorFont().lineSpacing).lineHeight
    val height = (line * density.density).toInt()
    fun shows(row: Int, isShown: (Color) -> Boolean) =
      (0 until pixels.width).any { x ->
        (row * height until (row + 1) * height).any { isShown(pixels[x, it]) }
      }
    return (0..2).map { row ->
      when {
        shows(row) { it.red > 0.6f && it.green < 0.3f } -> "red"
        shows(row) { it.green > 0.6f && it.red < 0.3f } -> "green"
        else -> "none"
      }
    }
  }

  /**
   * The editor compares the list of highlights by identity: a changed, a removed and a moved
   * highlight still show at once.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/710
   */
  @Test
  fun aChangedHighlightShowsAtOnce() {
    file =
      file.copy(text = "MMMM\nMMMM\n\n", highlights = listOf(highlight(0, RED), highlight(5, RED)))
    showEditor {
      assertEquals(listOf("red", "red", "none"), lineColours())
      file = file.copy(highlights = listOf(highlight(0, RED), highlight(5, GREEN)))
      assertEquals(listOf("red", "green", "none"), lineColours(), "changed")
      file = file.copy(highlights = listOf(highlight(5, GREEN)))
      assertEquals(listOf("none", "green", "none"), lineColours(), "removed")
      file = file.copy(text = "MMMM\n\nMMMM\n", highlights = listOf(highlight(6, GREEN)))
      assertEquals(listOf("none", "none", "green"), lineColours(), "moved with a typed line")
      file = file.copy(highlights = emptyList())
      assertEquals(listOf("none", "none", "none"), lineColours(), "all removed")
    }
  }

  /**
   * Each key press compared the contents of all highlights four times. In a file with thousands of
   * them that took a phone longer than the change itself.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/710
   */
  @Test
  fun aKeyPressComparesTheHighlightsOnce() {
    var comparisons = 0
    class Counted(private val list: List<Highlight>) : List<Highlight> by list {
      override fun equals(other: Any?): Boolean {
        if (other !== this) comparisons++
        return other is Counted && other.list == list
      }

      override fun hashCode() = list.hashCode()
    }
    val highlights = listOf(highlight(0, RED))
    file = file.copy(text = "MMMM\n\n", highlights = Counted(highlights))
    showEditor {
      waitForIdle()
      comparisons = 0
      file = file.copy(text = "MMMM\na\n", highlights = Counted(highlights), caret = 6)
      waitForIdle()
      assertEquals(1, comparisons)
    }
  }

  private companion object {
    const val RED = 0xFFFF0000
    const val GREEN = 0xFF00FF00
  }
}
