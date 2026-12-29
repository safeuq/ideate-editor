package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorCaret
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.SoftWrap
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.VisualLines
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SelectionShapeTest {
  /** Every character is 10 wide, and so is what a selected line's end adds. */
  private fun rowsOf(
    text: String,
    vararg selections: IntRange,
    regions: List<FoldRegion> = emptyList(),
    wrapAt: Int? = null,
    visions: Map<Int, Float?> = emptyMap(),
  ): SelectedRows {
    val starts = listOf(0) + text.indices.filter { text[it] == '\n' }.map { it + 1 }
    val visual =
      VisualLines(starts.toIntArray(), text.length, regions) { line, _, _, _ ->
        if (line == 0 && wrapAt != null) listOf(SoftWrap(wrapAt, 20f)) else emptyList()
      }
    fun indent(row: Int) = visual.row(row).wrap?.indent ?: 0f
    return SelectedRows(
      selections.map {
        EditorCaret(offset = it.last, selectionStart = it.first, selectionEnd = it.last)
      },
      visual,
      extension = 10f,
      wrapSignWidth = 5f,
      caretX = { row, column -> indent(row) + column * 10f },
      textEnd = { row -> indent(row) + visual.row(row).length * 10f },
      hasGapAbove = { it in visions },
      visionEnd = { visions[it] },
    )
  }

  private fun SelectedRows.parts(row: Int) = ofText(row).parts.map { it.left..it.right }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1128
   *
   * From the middle of a line to the middle of another: a line it goes on behind ends one letter
   * after its text, also an empty one.
   */
  @Test
  fun aSelectionIsAsWideAsTheText() {
    val rows = rowsOf("abcd\n\nabcdef\nabc", 2..9)
    assertEquals(listOf(20f..50f), rows.parts(0))
    assertEquals(listOf(0f..10f), rows.parts(1))
    assertEquals(listOf(0f..30f), rows.parts(2))
    assertEquals(emptyList(), rows.parts(3))
    assertEquals(
      rows.ofText(1),
      SelectedRow(rows.ofText(1).parts, rows.ofText(0).parts, rows.ofText(2).parts),
    )
    assertEquals(emptyList(), rows.ofText(0).above)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1128
   *
   * The line a selection only reaches the start of has none.
   */
  @Test
  fun aLineOnlyReachedHasNoSelection() =
    assertEquals(emptyList(), rowsOf("abcd\nabcd", 0..5).parts(1))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1128
   *
   * Several carets in a line: parts that touch are one.
   */
  @Test
  fun partsOfSeveralCaretsThatTouchAreOne() =
    assertEquals(listOf(0f..30f, 50f..60f), rowsOf("abcdefgh", 0..1, 1..3, 5..6).parts(0))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1128
   *
   * A soft wrap: the sign's place behind the first row and the second one's indent are selected,
   * also by a selection that ends at the wrap, but not by one that starts there.
   */
  @Test
  fun aSelectionOverASoftWrapHasItsSignAndIndent() {
    val rows = rowsOf("abcdef\nx", 1..7, wrapAt = 4)
    assertEquals(listOf(10f..45f), rows.parts(0))
    assertEquals(listOf(0f..50f), rows.parts(1))
    val before = rowsOf("abcdef\nx", 1..4, wrapAt = 4)
    assertEquals(listOf(10f..45f), before.parts(0))
    assertEquals(listOf(0f..20f), before.parts(1))
    val after = rowsOf("abcdef\nx", 4..5, wrapAt = 4)
    assertEquals(emptyList(), after.parts(0))
    assertEquals(listOf(20f..30f), after.parts(1))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1128
   *
   * A folded part counts with its placeholder's width.
   */
  @Test
  fun aFoldedPartCountsAsItsPlaceholder() {
    val fold = FoldRegion(id = 1, start = 2, end = 7, placeholder = "...", expanded = false)
    assertEquals(
      listOf(0f..80f),
      rowsOf("abcd\nabcd\nabcd", 0..10, regions = listOf(fold)).parts(0),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1128
   *
   * Code Vision above a line is selected only between two selected lines; anything else there parts
   * the lines.
   */
  @Test
  fun codeVisionBetweenSelectedLinesIsSelected() {
    val entries = listOf(SelectedPart(0f, 90f))
    val between = rowsOf("abcd\nabcd", 0..7, visions = mapOf(1 to 80f))
    assertEquals(entries, between.ofVisions(1).parts)
    assertEquals(entries, between.ofText(0).below)
    assertEquals(entries, between.ofText(1).above)
    val under = rowsOf("abcd\nabcd", 5..7, visions = mapOf(1 to 80f))
    assertEquals(emptyList(), under.ofVisions(1).parts)
    assertEquals(
      emptyList(),
      rowsOf("abcd\nabcd", 0..7, visions = mapOf(1 to null)).ofText(1).above,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1128
   *
   * `SelectionVisualModel.cornerType` with a radius of 4: into the part, out of it or straight.
   */
  @Test
  fun aCornerLooksAtTheNeighboursEdge() {
    val neighbour = listOf(SelectedPart(100f, 200f))
    fun right(x: Float) = cornerReach(neighbour, x, isLeft = false, radius = 4f)
    fun left(x: Float) = cornerReach(neighbour, x, isLeft = true, radius = 4f)
    assertEquals(listOf(4f, 3f, 0f, -3f, -4f), listOf(250f, 206f, 200f, 194f, 150f).map(::right))
    assertEquals(listOf(4f, 3f, 0f, -3f, -4f), listOf(50f, 94f, 100f, 106f, 150f).map(::left))
    assertEquals(4f, cornerReach(emptyList(), 0f, isLeft = true, radius = 4f))
  }

  private fun pixelsOf(columnMode: Boolean = false, check: (PixelMap) -> Unit) =
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            EditorFile(
              "/Main.java",
              "\n\nlonger line\nline\n\n",
              emptyList(),
              emptyList(),
              editable = true,
              caret = 0,
              selectionStart = 2,
              selectionEnd = 20,
              columnMode = columnMode,
            ),
            EditorScheme(
              "Test",
              listOf(
                mapOf("TEXT" to TextStyle(foreground = 0xFF000000, background = 0xFF000000)),
              ),
              listOf(
                mapOf(
                  "SELECTION_BACKGROUND" to 0xFF0000FF,
                  "SELECTION_BACKGROUND_INACTIVE" to 0xFF0000FF,
                ),
              ),
              emptyMap(),
            ),
            EditorActions(type = {}, key = {}, moveCaret = { _, _, _ -> }, undo = {}, redo = {}),
            Modifier.requiredSize(300.dp, 200.dp),
          )
        }
      },
    ) {
      waitForIdle()
      check(onRoot().captureToImage().toPixelMap())
    }

  /** By row of pixels, how far it is from the first selected one to the last. */
  private fun PixelMap.selectedWidths() =
    (0 until height)
      .map { y -> (0 until width).filter { this[it, y] == Color.Blue } }
      .filter { it.isNotEmpty() }
      .map { it.last() - it.first() + 1 }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1128
   *
   * Drawn: the long line, the short one and the empty one are each as wide as their text, and the
   * first pixels of the first line are shorter for its round corners.
   */
  @Test
  fun theSelectionIsDrawnWithRoundCorners() = pixelsOf { pixels ->
    val widths = pixels.selectedWidths()
    val full = widths.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(3)
    assertEquals(3, full.map { it.key }.distinct().size, "three widths: $widths")
    assertTrue(widths.max() < 200, "not to the right edge: $widths")
    assertTrue(widths.first() < widths.max(), "round at the top: $widths")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1128
   *
   * `EditorImpl.shouldUseNewSelection`: column selection mode keeps the plain one, to the right
   * edge.
   */
  @Test
  fun columnSelectionModeKeepsThePlainSelection() =
    pixelsOf(columnMode = true) { pixels ->
      val widths = pixels.selectedWidths()
      assertEquals(1, widths.distinct().size, "$widths")
      assertNotEquals(0, widths.size)
    }
}
