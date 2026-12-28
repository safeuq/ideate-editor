package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.ui.EditorCoordinateMapper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChangeMarkersTest {
  private val lines20 = EditorCoordinateMapper(lineHeight = 20, visibleLineCount = 100)

  // Lines of 10 characters each: line n starts at 10 n.
  private val lineOf = { offset: Int -> offset / 10 }

  private fun range(id: Long, start: Int, end: Int, type: Byte) =
    ChangeMarkers.lines(ChangeMarker(id, start, end, type), lineOf)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Kinds take IntelliJ's colour keys.
   */
  @Test
  fun kindsTakeIntelliJsColourKeys() {
    assertEquals("MODIFIED_LINES_COLOR", ChangeMarkers.colorKey(ChangeMarkers.MODIFIED))
    assertEquals("ADDED_LINES_COLOR", ChangeMarkers.colorKey(ChangeMarkers.INSERTED))
    assertEquals("DELETED_LINES_COLOR", ChangeMarkers.colorKey(ChangeMarkers.DELETED))
    assertEquals("WHITESPACES_MODIFIED_LINES_COLOR", ChangeMarkers.colorKey(ChangeMarkers.EQUAL))
    assertEquals("DIFF_MODIFIED", ChangeMarkers.stripeKey(ChangeMarkers.MODIFIED))
    assertEquals("DIFF_INSERTED", ChangeMarkers.stripeKey(ChangeMarkers.INSERTED))
    assertEquals("DIFF_DELETED", ChangeMarkers.stripeKey(ChangeMarkers.DELETED))
    assertNull(ChangeMarkers.stripeKey(ChangeMarkers.EQUAL))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Ranges become lines as the client.
   */
  @Test
  fun rangesBecomeLinesAsTheClient() {
    // Line 4 (0-based) modified: the highlighter covers its text, 40..49.
    val modified = range(1, 40, 49, ChangeMarkers.MODIFIED)
    assertEquals(4 to 5, modified.line1 to modified.line2)
    // A deletion before line 6: no lines, drawn on the edge.
    val deleted = range(2, 60, 60, ChangeMarkers.DELETED)
    assertEquals(6 to 6, deleted.line1 to deleted.line2)
    assertEquals(5..6, ChangeMarkers.paintedLines(deleted))
    assertEquals(4..4, ChangeMarkers.paintedLines(modified))
    // Line height 20, 1 px unit: a bar 1 in from its lines' edges; a deletion 2 × 5 − 2 high.
    assertEquals(81f..99f, ChangeMarkers.paintedSpan(modified, lines20, 1f, 5))
    assertEquals(116f..124f, ChangeMarkers.paintedSpan(deleted, lines20, 1f, 5))
    // A deletion at the top stays inside the document.
    assertEquals(
      1f..9f,
      ChangeMarkers.paintedSpan(range(3, 0, 0, ChangeMarkers.DELETED), lines20, 1f, 5),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Clicks hit their marker.
   */
  @Test
  fun clicksHitTheirMarker() {
    val modified = range(1, 40, 49, ChangeMarkers.MODIFIED)
    val deleted = range(2, 100, 100, ChangeMarkers.DELETED)
    val ranges = listOf(modified, deleted)
    assertEquals(modified, ChangeMarkers.at(ranges, 80f, lines20))
    assertEquals(modified, ChangeMarkers.at(ranges, 99f, lines20))
    assertNull(ChangeMarkers.at(ranges, 100f, lines20))
    // A deletion: a third of a line (6) either side of its edge at 200.
    assertEquals(deleted, ChangeMarkers.at(ranges, 194f, lines20))
    assertEquals(deleted, ChangeMarkers.at(ranges, 205f, lines20))
    assertNull(ChangeMarkers.at(ranges, 193f, lines20))
    assertNull(ChangeMarkers.at(ranges, 206f, lines20))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Previous and next follow the tracker.
   */
  @Test
  fun previousAndNextFollowTheTracker() {
    val first = range(1, 10, 19, ChangeMarkers.MODIFIED)
    val second = range(2, 50, 69, ChangeMarkers.INSERTED)
    val ranges = listOf(second, first)
    assertEquals(second, ChangeMarkers.next(ranges, first.line1))
    assertNull(ChangeMarkers.next(ranges, second.line1))
    assertEquals(first, ChangeMarkers.previous(ranges, second.line1))
    assertNull(ChangeMarkers.previous(ranges, first.line1))
    // One change only: neither.
    assertNull(ChangeMarkers.next(listOf(first), first.line1))
    assertNull(ChangeMarkers.previous(listOf(first), first.line1))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/760
   *
   * The menu rows of Next and Previous Change are on exactly when the action finds a change, on
   * every line and with every kind of change.
   */
  @Test
  fun theMenuRowsAreOnWhenThereIsAChangeToGoTo() {
    val text = "123456789\n".repeat(10)
    val markers =
      listOf(
        ChangeMarker(1, 20, 39, ChangeMarkers.MODIFIED),
        ChangeMarker(2, 60, 60, ChangeMarkers.DELETED),
        ChangeMarker(3, 80, 89, ChangeMarkers.INSERTED),
      )
    val ranges = markers.map { ChangeMarkers.lines(it, lineOf) }
    fun on(caret: Int, vararg changes: ChangeMarker): List<String?> {
      val file =
        EditorFile("/a.txt", text, emptyList(), emptyList(), changeMarkers = changes.toList())
          .copy(caret = caret)
      val state = SessionState(editors = listOf(file), selectedEditor = "/a.txt")
      return listOf("VcsShowNextChangeMarker", "VcsShowPrevChangeMarker").filter {
        MainMenuClientItems.isOn(it, state)
      }
    }
    for (line in 0..9) for (column in listOf(0, 5, 9)) {
      val expected =
        listOfNotNull(
          "VcsShowNextChangeMarker".takeIf { ChangeMarkers.next(ranges, line) != null },
          "VcsShowPrevChangeMarker".takeIf { ChangeMarkers.previous(ranges, line) != null },
        )
      assertEquals(expected, on(line * 10 + column, *markers.toTypedArray()), "$line:$column")
    }
    assertEquals(emptyList(), on(45), "a file without changes")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Popup shows the old lines.
   */
  @Test
  fun popupShowsTheOldLines() {
    val modified = range(1, 40, 49, ChangeMarkers.MODIFIED)
    assertEquals(
      listOf("        System.out.println(\"Hello, world\");"),
      ChangeMarkers.popupRows(modified, "        System.out.println(\"Hello, world\");\n"),
    )
    assertEquals(listOf("a", "b"), ChangeMarkers.popupRows(modified, "a\nb\n"))
    // An added range has no old text: the toolbar alone.
    assertEquals(
      emptyList(),
      ChangeMarkers.popupRows(range(2, 50, 59, ChangeMarkers.INSERTED), "x"),
    )
    assertEquals(emptyList(), ChangeMarkers.popupRows(modified, null))
  }
}
