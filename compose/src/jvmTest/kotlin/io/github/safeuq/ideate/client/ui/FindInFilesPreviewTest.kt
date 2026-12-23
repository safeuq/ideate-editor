package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import io.github.safeuq.ideate.client.kernel.FindInFilesRow
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.documentText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonPrimitive

class FindInFilesPreviewTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(emptyMap()),
      emptyMap(),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * The backend's places count a line end as one character, and no byte order mark.
   */
  @Test
  fun aFilesBytesBecomeItsDocumentsText() {
    assertEquals("a\nb\nc\né", documentText("\uFEFFa\r\nb\rc\né".encodeToByteArray()))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * The match is marked with the caret at its end; a file that is shorter now has no mark.
   */
  @Test
  fun theMatchIsMarkedInItsFile() {
    val row = FindInFilesRow(emptyList(), 0, 2, 3, JsonPrimitive("a"), "src/A", "A", null)
    fun preview(text: String) =
      previewOf(EditorFile("/p/src/A", text, emptyList(), emptyList()), row, scheme)
    val shown = preview("a one")
    assertEquals(listOf(2 to 5), shown.highlights.map { it.start to it.end })
    assertEquals(5, shown.caret)
    val shorter = preview("a on")
    assertEquals(emptyList(), shorter.highlights)
    assertEquals(0, shorter.caret)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * The popup opens small, then grows with its first matches: it stays inside the window.
   */
  @Test
  fun aPopupThatGrowsMovesUp() {
    val position = SearchPosition(top = 48, bottomGap = 8)
    fun top(height: Int) =
      position
        .calculatePosition(
          IntRect.Zero,
          IntSize(1200, 800),
          LayoutDirection.Ltr,
          IntSize(684, height),
        )
        .y
    assertEquals(115, top(170))
    assertEquals(77, top(715))
    assertEquals(48, top(790))
  }
}
