package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.text.TextStyle as ComposeTextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKind
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.VisualLines
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Tabs drawn up to the next stop, as in JetBrains Client 263.7307.200. */
class TabStopsTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(
        mapOf(
          "CARET_ROW_COLOR" to 0xFF1E1F22,
          "SELECTION_BACKGROUND" to 0xFF00FF00,
          "SELECTION_BACKGROUND_INACTIVE" to 0xFF00FF00,
        ),
      ),
      emptyMap(),
    )

  private fun withColumns(tabSize: Int, check: (MeasuredColumns) -> Unit) {
    var columns: MeasuredColumns? = null
    showUi(
      400,
      240,
      {
        val measurer = rememberTextMeasurer(cacheSize = 0)
        val style = ComposeTextStyle(fontFamily = testFonts.editor, fontSize = 13.sp)
        val charWidth = measurer.measure("0".repeat(100), style).size.width / 100f
        columns = MeasuredColumns(charWidth, measurer, style, tabSize, LocalDensity.current)
      },
    ) {
      waitForIdle()
      check(columns!!)
    }
  }

  /**
   * A tab in a line is as wide as the room up to the next stop: measured in JetBrains Client, the
   * comments of these lines start at columns 20, 20 and 24.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/799
   */
  @Test
  fun aTabEndsAtTheNextStop() =
    withColumns(4) { columns ->
      fun commentColumn(line: String) = columns.columnOf(line, line.indexOf('/'))
      assertEquals(20, commentColumn("\t\tint c = 1;\t// one"))
      assertEquals(20, commentColumn("\t\tint dd = 2;\t// two"))
      assertEquals(24, commentColumn("\t\tint long1 = 3;\t// three"))
      assertEquals(listOf(0, 4, 8, 9), (0..3).map { columns.columnOf("\t\tab", it) })
      // A wide character before it: the stop is a place, not a count of characters.
      assertEquals(4, columns.columnOf("中\tb", 2))
    }

  /**
   * The file's own tab size is used, and a tab that already is at a stop gets a whole one.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/799
   */
  @Test
  fun theFilesTabSizeIsUsed() =
    withColumns(8) { columns ->
      assertEquals(listOf(0, 8, 9), (0..2).map { columns.columnOf("\tab", it) })
      assertEquals(16, columns.columnOf("12345678\tb", 9))
    }

  /**
   * A place in a tab belongs to its nearer end.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/799
   */
  @Test
  fun aPlaceInATabGoesToItsNearerEnd() =
    withColumns(4) { columns ->
      assertEquals(listOf(0, 0, 1, 1, 2), listOf(0, 1, 3, 4, 5).map { columns.indexAt("\tab", it) })
      // The tab reaches from column 9 to 12.
      val line = "\t\tx\t// one"
      assertEquals(listOf(3, 3, 4, 4, 5), (9..13).map { columns.indexAt(line, it) })
    }

  /**
   * What Find found behind two tabs is marked at column 8.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/799
   */
  @Test
  fun aFoundTextBehindTabsIsMarkedAtItsPlace() {
    var marked = 0f to 0f
    var charWidth = 0f
    showUi(
      400,
      240,
      {
        val measurer = rememberTextMeasurer(cacheSize = 0)
        val style = ComposeTextStyle(fontFamily = testFonts.editor, fontSize = 13.sp)
        charWidth = measurer.measure("0".repeat(100), style).size.width / 100f
        val text = "\t\tab"
        val row = RowColumns.of(text, charWidth, measurer, style, 4, LocalDensity.current)
        marked = matchXs(VisualLines(intArrayOf(0), text.length, emptyList()), 0, 2..3, row)
      },
    ) {
      waitForIdle()
      assertEquals(8f, marked.first / charWidth, 0.2f)
      assertEquals(10f, marked.second / charWidth, 0.2f)
    }
  }

  private fun editor(text: String, start: Int, end: Int, kind: EditorKind, check: EditorCheck) {
    var caret = -1
    val file =
      EditorFile(
        "/a.txt",
        text,
        emptyList(),
        emptyList(),
        caret = end,
        selectionStart = start,
        selectionEnd = end,
        editable = true,
      )
    showUi(
      400,
      240,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            EditorActions(
              type = {},
              key = {},
              moveCaret = { offset, _, _ -> caret = offset },
              undo = {},
              redo = {},
            ),
            Modifier.size(400.dp, 240.dp).testTag("editor"),
            kind = kind,
          )
        }
      },
    ) {
      waitForIdle()
      val image = onNodeWithTag("editor").captureToImage()
      val pixels = image.toPixelMap()
      val y = (image.height / 240f * 3).toInt()
      val green = (0 until image.width).filter { pixels[it, y].toArgb() == 0xFF00FF00.toInt() }
      check(green.map { it * 400f / image.width }) { x ->
        onNodeWithTag("editor").performMouseInput { click(Offset(x.dp.toPx(), 8.dp.toPx())) }
        waitForIdle()
        caret
      }
    }
  }

  /**
   * The selection of "ab" behind two tabs is drawn at column 8, and a click there puts the caret
   * behind the tabs.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/799
   */
  @Test
  fun theSelectionAndAClickBehindTabsAreAtTheirColumns() {
    var plain = emptyList<Float>()
    editor("        ab", 8, 10, EditorKind.MAIN_EDITOR) { selected, _ -> plain = selected }
    editor("\t\tab", 2, 4, EditorKind.MAIN_EDITOR) { selected, clickAt ->
      assertTrue(plain.isNotEmpty())
      assertTrue(abs(plain.first() - selected.first()) <= 1f, "$plain and $selected")
      assertTrue(abs(plain.last() - selected.last()) <= 1f, "$plain and $selected")
      assertEquals(2, clickAt(plain.first() + 1))
      assertEquals(3, clickAt(plain.first() + 8))
    }
  }

  /**
   * A console is an editor too: its tabs reach the same stops.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/799
   */
  @Test
  fun aConsolesTabReachesTheStop() {
    var plain = emptyList<Float>()
    editor("    ab", 4, 6, EditorKind.CONSOLE) { selected, _ -> plain = selected }
    editor("\tab", 1, 3, EditorKind.CONSOLE) { selected, _ -> assertEquals(plain, selected) }
  }
}

private typealias EditorCheck = (selected: List<Float>, clickAt: (Float) -> Int) -> Unit
