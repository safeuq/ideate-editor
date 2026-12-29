package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import io.github.safeuq.ideate.client.kernel.FindInFilesQuery
import io.github.safeuq.ideate.client.kernel.FindInFilesRow
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.documentText
import io.github.safeuq.ideate.client.ui.lux.usagePreview
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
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
    val row = FindInFilesRow(emptyList(), 0, 2, 3, JsonPrimitive("a"), "src/A", "A")
    fun preview(text: String) =
      previewOf(EditorFile("/p/src/A", text, emptyList(), emptyList()), listOf(row), scheme)
    val shown = preview("a one")
    assertEquals(listOf(2 to 5), shown.highlights.map { it.start to it.end })
    assertEquals(5, shown.caret)
    val shorter = preview("a on")
    assertEquals(emptyList(), shorter.highlights)
    assertEquals(0, shorter.caret)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1152
   *
   * The match covered the colour of the word at the caret, layer 5500 (`ELEMENT_UNDER_CARET`).
   */
  @Test
  fun theWordAtTheCaretKeepsItsColour() {
    val row = FindInFilesRow(emptyList(), 0, 2, 3, JsonPrimitive("a"), "src/A", "A")
    val atCaret = Highlight(7, 2, 5, 5500, TextStyle(background = 0xFF373B39))
    val file = EditorFile("/p/src/A", "a one", listOf(atCaret), emptyList())
    val shown = previewOf(file, listOf(row), scheme).highlights
    assertEquals(listOf(-2L, 7L), shown.map { it.id }, "drawn in this order")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/609
   *
   * A line with two matches has one row, and only its first match was marked.
   */
  @Test
  fun everyMatchOfTheLineIsMarked() {
    val row = FindInFilesRow(emptyList(), 0, 2, 3, JsonPrimitive("a"), "src/A", "A", listOf(2, 6))
    val shown =
      previewOf(EditorFile("/p/src/A", "a one one", emptyList(), emptyList()), listOf(row), scheme)
    assertEquals(listOf(2 to 5, 6 to 9), shown.highlights.map { it.start to it.end })
    assertEquals(5, shown.caret)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/609
   *
   * Several chosen rows of a file are all marked, whichever was chosen first; the caret is at the
   * end of the first one in the text.
   */
  @Test
  fun everyChosenRowIsMarked() {
    fun row(line: Int, offset: Int) =
      FindInFilesRow(emptyList(), line, offset, 3, JsonPrimitive("a"), "src/A", "A")
    val file = EditorFile("/p/src/A", "a one\none\none", emptyList(), emptyList())
    val shown = previewOf(file, listOf(row(2, 10), row(0, 2)), scheme)
    assertEquals(
      listOf(2 to 5, 10 to 13),
      shown.highlights.map { it.start to it.end }.sortedBy { it.first },
    )
    assertEquals(5, shown.caret)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/827
   *
   * With Regex on, the preview didn't show what "Replace" would write: a balloon with the new text,
   * above the match in the file's last two lines.
   */
  @Test
  fun aRegexReplacementIsShownInThePreview() {
    val text = "one two\none\nthree one\n"
    fun row(line: Int, offset: Int) =
      FindInFilesRow(emptyList(), line, offset, 3, JsonPrimitive("a"), "src/A", "A")
    val first = listOf(row(0, 0))
    val query = FindInFilesQuery("(o)ne", regex = true, replacement = "$1x")
    fun shown(rows: List<FindInFilesRow>, query: FindInFilesQuery) =
      replacementInPreview(text, rows, query)
    assertEquals(PreviewedReplacement(0..2, "ox", isAbove = false), shown(first, query))
    assertEquals(
      PreviewedReplacement(8..10, "ox", isAbove = false),
      shown(listOf(row(1, 8)), query),
    )
    assertEquals(
      PreviewedReplacement(18..20, "ox", isAbove = true),
      shown(listOf(row(2, 18)), query),
    )
    assertEquals("", shown(first, query.copy(replacement = ""))?.text)
    // No balloon: several matches, a malformed text, no Regex, only searching.
    assertNull(shown(listOf(row(0, 0), row(1, 8)), query))
    assertNull(shown(first, query.copy(replacement = "$2")))
    assertNull(shown(first, query.copy(query = "one", regex = false)))
    assertNull(shown(first, query.copy(replacement = null)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/608
   *
   * The Find window previews a file that has a tab (its text comes from there) and one that has
   * none, with every selected usage marked and the caret at the end of the first.
   */
  @Test
  fun theFindWindowPreviewsAFileWithAndWithoutATab() {
    fun mark(start: Int) = Highlight(start.toLong(), start, start + 3, 1, TextStyle())
    val file = EditorFile("/p/src/A", "a one one", emptyList(), emptyList(), caret = 9)
    val previewing =
      SessionState(
        previewFiles = mapOf("kernel:a" to file.path),
        diffMarks = mapOf("kernel:a" to listOf(mark(6), mark(2))),
      )
    assertNull(usagePreview("kernel:a", previewing))
    val withTab = requireNotNull(usagePreview("kernel:a", previewing.copy(editors = listOf(file))))
    assertEquals("a one one", withTab.text)
    assertEquals(listOf(2, 6), withTab.highlights.map { it.start })
    assertEquals(5, withTab.caret)
    val marked = file.copy(highlights = listOf(mark(2), mark(6)))
    val withoutTab =
      requireNotNull(
        usagePreview("kernel:a", previewing.copy(embeddedEditors = mapOf("kernel:a" to marked))),
      )
    assertEquals(marked.highlights, withoutTab.highlights)
    assertEquals(5, withoutTab.caret)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * The popup opens small, then grows with its first matches: it stays inside the window.
   */
  @Test
  fun aPopupThatGrowsMovesUp() {
    val position = SearchPosition(top = 48, bottomGap = 8)
    assertEquals(115, position.top(170))
    assertEquals(77, position.top(715))
    assertEquals(48, position.top(790))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/943
   *
   * A tablet's desktop window of 1360 px whose content ends 736 px down, at the soft keyboard:
   * Android gives the window's size without the keyboard, and the popup's buttons were under it.
   */
  @Test
  fun aPopupStaysAboveTheKeyboardOfADesktopWindow() {
    val position = SearchPosition(top = 88, bottomGap = 16)
    assertEquals(152, position.top(376, window = 1360), "opened before the keyboard")
    assertEquals(104, position.top(616, window = 1360, content = 736))
    assertEquals(152, position.top(616, window = 1360), "back with the keyboard closed")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/943
   *
   * In full screen the window's size already leaves the keyboard and the bars out, and the content
   * starts under the status bar: its bottom doesn't count.
   */
  @Test
  fun inFullScreenTheWindowsSizeCounts() {
    val position = SearchPosition(top = 88, bottomGap = 16)
    assertEquals(326, position.top(100, window = 1504, content = 1552))
    assertEquals(168, position.top(1320, window = 1504, content = 1552))
    assertEquals(200, position.top(600, window = 816, content = 864), "with the keyboard")
  }

  private fun SearchPosition.top(height: Int, window: Int = 800, content: Int = window) =
    calculatePosition(
        IntRect(0, 0, 1200, content),
        IntSize(1200, window),
        LayoutDirection.Ltr,
        IntSize(684, height),
      )
      .y
}
