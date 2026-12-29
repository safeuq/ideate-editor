package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ScrollWheel
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performMultiModalInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.RdCaretId
import io.github.safeuq.ideate.client.session.CodeVisionEntry
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.SoftWraps
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.editorFont
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** An editor whose long lines are broken into rows: a Markdown file, by the default masks. */
class SoftWrappedEditorTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
      listOf(
        mapOf(
          "CARET_COLOR" to 0xFFFF0000,
          "LINE_NUMBERS_COLOR" to 0xFFFFFF00,
          "LINE_NUMBER_ON_CARET_ROW_COLOR" to 0xFFFFFF00,
          "SOFT_WRAP_SIGN_COLOR" to 0xFF00FFFF,
          "SELECTION_BACKGROUND" to 0xFF00FF00,
          "SELECTION_BACKGROUND_INACTIVE" to 0xFF00FF00,
        ),
      ),
      emptyMap(),
    )
  private var file by mutableStateOf(EditorFile("/notes.md", "", emptyList(), emptyList()))
  private var width by mutableStateOf(WIDTH)

  private fun showEditor(
    text: String,
    path: String = "/notes.md",
    check: ComposeUiTest.() -> Unit,
  ) {
    file = EditorFile(path, text, emptyList(), emptyList(), editable = true)
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { offset, anchor, _ ->
          file =
            file.copy(
              caret = offset,
              selectionStart = minOf(offset, anchor),
              selectionEnd = maxOf(offset, anchor),
            )
        },
        undo = {},
        redo = {},
        // As CaretActions: the new caret has the next number and is the primary one.
        caretAction = { _, offset, _, _ ->
          val id = RdCaretId(true, file.carets.maxOf { it.id.number } + 1)
          val at = requireNotNull(offset)
          file =
            file.copy(
              caret = at,
              selectionStart = at,
              selectionEnd = at,
              caretId = id,
              otherCarets = file.carets,
            )
        },
      )
    showUi(
      WIDTH,
      HEIGHT,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(file, scheme, actions, Modifier.size(width.dp, HEIGHT.dp).testTag("editor"))
        }
      },
    ) {
      waitForIdle()
      check()
    }
  }

  private val rowHeight =
    EditorLineMetrics.of(editorFont.size, editorFont.lineSpacing, false).lineHeight

  /** Clicks in [row] of the view, at its right or left end; gives the caret's offset. */
  private fun ComposeUiTest.clickRow(row: Int, atEnd: Boolean): Int {
    val x = if (atEnd) width - 25 else 60
    onNodeWithTag("editor").performMouseInput {
      click(Offset(x.dp.toPx(), (row * rowHeight + rowHeight / 2).dp.toPx()))
    }
    waitForIdle()
    return file.caret
  }

  private fun ComposeUiTest.press(key: Key) {
    onNodeWithTag("editor").performKeyInput { pressKey(key) }
    waitForIdle()
  }

  /** Text's edges are smoothed, so few of its pixels have the full colour. */
  private fun Color.isShadeOf(color: Color) =
    listOf(red to color.red, green to color.green, blue to color.blue).all { (own, full) ->
      if (full == 0f) own < 0.1f else own > 0.4f
    }

  /** The rows of the view with [color] in them. */
  private fun ComposeUiTest.rowsWith(color: Color): List<Int> {
    val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
    val height = pixels.height / HEIGHT * rowHeight
    return (0 until pixels.height / height).filter { row ->
      (row * height until (row + 1) * height).any { y ->
        (0 until pixels.width).any { x -> pixels[x, y].isShadeOf(color) }
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/625 — every character counted as one
   * column, but a Chinese one is wider: a click landed too far right, Up and Down went sideways,
   * and the end of a long line could not be scrolled into view.
   */
  @Test
  fun wideCharactersKeepTheirPlaces() =
    showEditor("中文字符测试文本内容很长\nabcdefghijklmnopqrstuvwxyz\na😀😀b\n" + "中".repeat(200), "/A.java") {
      fun clickAt(x: Float, row: Int): Int {
        onNodeWithTag("editor").performMouseInput {
          click(Offset(x, ((row + 0.5f) * rowHeight).dp.toPx()))
        }
        waitForIdle()
        return file.caret
      }
      /** The left edge of the caret drawn in [row]. */
      fun caretX(row: Int): Float {
        val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
        val y = (row + 0.5f) * rowHeight * pixels.height / HEIGHT
        return (0 until pixels.width).first { pixels[it, y.toInt()] == Color.Red }.toFloat()
      }
      clickRow(0, atEnd = false)
      // Where a caret is drawn, a click puts it.
      press(Key.MoveHome)
      val start = caretX(0)
      repeat(6) { press(Key.DirectionRight) }
      val sixth = caretX(0)
      clickAt(sixth + 100f, 1)
      assertEquals(6, clickAt(sixth + 1f, 0))
      // Down goes straight down, to a narrower character with a higher column.
      press(Key.DirectionDown)
      val below = file.caret - 13
      assertTrue(below > 7, "column $below")
      assertTrue(abs(caretX(1) - sixth) <= (sixth - start) / 6 / 2 + 1)
      press(Key.DirectionUp)
      assertEquals(6, file.caret)
      // No click ends up inside an emoji, which is two Chars.
      val emoji = file.text.indexOf("a😀")
      for (step in 0..60) {
        val at = clickAt(start + step, 2)
        assertTrue(at - emoji !in setOf(2, 4), "inside an emoji at +$step")
      }
      // The end of a long line comes into view.
      clickAt(start + 1f, 3)
      press(Key.MoveEnd)
      assertEquals(file.text.length, file.caret)
      assertTrue(caretX(3) > start)
    }

  /**
   * When the longest line gets shorter or is deleted, the room to scroll sideways shrinks with it.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/602
   */
  @Test
  fun theLongestLineDecidesTheScrollRoom() {
    val letters = "x".repeat(150)
    /** The column at the left edge in the last line, scrolled as far right as possible. */
    fun ComposeUiTest.farthestColumn(): Int {
      val row = file.text.count { it == '\n' }
      onNodeWithTag("editor").performMouseInput {
        moveTo(center)
        scroll(1_000f, ScrollWheel.Horizontal)
      }
      waitForIdle()
      onNodeWithTag("editor").performMouseInput {
        click(Offset(60.dp.toPx(), ((row + 0.5f) * rowHeight).dp.toPx()))
      }
      waitForIdle()
      return file.caret - file.text.lastIndexOf('\n') - 1
    }
    var alone = 0
    showEditor("a\n$letters", "/A.java") { alone = farthestColumn() }
    assertTrue(alone in 1 until letters.length, "column $alone")
    for (shorter in listOf("a\n$letters", "中中中\n$letters")) {
      showEditor("中".repeat(150) + "\n$letters", "/A.java") {
        assertEquals(letters.length, farthestColumn())
        file = file.copy(text = shorter, caret = 0, selectionStart = 0, selectionEnd = 0)
        waitForIdle()
        assertEquals(alone, farthestColumn())
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/626 — a caret added behind a wrapped row's
   * end was drawn at the start of the next row.
   */
  @Test
  fun anAddedCaretStaysInTheRowClicked() =
    showEditor("word ".repeat(60)) {
      fun addCaret(row: Int) {
        onNodeWithTag("editor").performMultiModalInput {
          key { listOf(Key.AltLeft, Key.ShiftLeft).forEach(::keyDown) }
          mouse {
            moveTo(Offset((width - 25).dp.toPx(), ((row + 0.5f) * rowHeight).dp.toPx()))
            press()
            release()
          }
          key { listOf(Key.AltLeft, Key.ShiftLeft).forEach(::keyUp) }
        }
        waitForIdle()
      }
      clickRow(4, atEnd = false)
      addCaret(0)
      assertEquals(2, file.carets.size)
      assertEquals(listOf(0, 4), rowsWith(Color.Red))
      // The first one keeps its row when another is added.
      addCaret(2)
      assertEquals(listOf(0, 2, 4), rowsWith(Color.Red))
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/602 — a long line fills several rows, and a
   * click in the second finds the character drawn there.
   */
  @Test
  fun aLongLineFillsRowsThatClicksFind() =
    showEditor("word ".repeat(30) + "\nnext") {
      val firstRowEnd = clickRow(0, atEnd = true)
      assertTrue(firstRowEnd in 10..60, "the first row ends at $firstRowEnd")
      assertEquals(firstRowEnd, clickRow(1, atEnd = false))
      assertTrue(clickRow(1, atEnd = true) > firstRowEnd + 10)
      assertEquals(listOf(0), rowsWith(Color.Yellow).take(1))
      assertTrue(1 !in rowsWith(Color.Yellow), "a second row has no line number")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/602 — signs only while the caret is there.
   */
  @Test
  fun theCaretsLineShowsTheSigns() =
    showEditor("next\n" + "word ".repeat(12)) {
      clickRow(0, atEnd = true)
      assertEquals(emptyList(), rowsWith(Color.Cyan))
      clickRow(1, atEnd = false)
      assertTrue(rowsWith(Color.Cyan).containsAll(listOf(1, 2)), "${rowsWith(Color.Cyan)}")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/602 — Down and Up go from row to row of a
   * wrapped line and never stand still.
   */
  @Test
  fun upAndDownGoThroughTheRows() =
    showEditor("word ".repeat(30) + "\n" + "x".repeat(200)) {
      val places = mutableListOf(clickRow(0, atEnd = true))
      while (places.last() < file.text.length && places.size < 40) {
        press(Key.DirectionDown)
        places += file.caret
      }
      assertEquals(places.sorted().distinct(), places)
      assertEquals(file.text.length, places.last())
      var before = file.text.length + 1
      while (file.caret > 0) {
        assertTrue(file.caret < before, "Up stands still at ${file.caret}")
        before = file.caret
        press(Key.DirectionUp)
      }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/602 — the caret is drawn on the side of the
   * wrap it was moved to, and Home and End go by the row first.
   */
  @Test
  fun homeAndEndGoByTheRowFirst() =
    showEditor("  " + "word ".repeat(20)) {
      val rowEnd = clickRow(0, atEnd = true)
      assertEquals(listOf(0), rowsWith(Color.Red), "a click behind the row")
      press(Key.DirectionRight)
      assertEquals(rowEnd to listOf(1), file.caret to rowsWith(Color.Red))
      press(Key.DirectionLeft)
      assertEquals(rowEnd to listOf(0), file.caret to rowsWith(Color.Red))
      press(Key.MoveEnd)
      assertEquals(file.text.trimEnd().length, file.caret)
      clickRow(1, atEnd = true)
      press(Key.MoveHome)
      assertEquals(rowEnd to listOf(1), file.caret to rowsWith(Color.Red))
      press(Key.MoveHome)
      assertEquals(2, file.caret)
      press(Key.MoveEnd)
      assertEquals(rowEnd - 1, file.caret, "before the row's last space")
      press(Key.MoveEnd)
      assertEquals(rowEnd to listOf(0), file.caret to rowsWith(Color.Red))
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/981 — a selection that starts at a soft
   * wrap coloured the end of the row before too, and one that ends there stopped at the last
   * letter.
   */
  @Test
  fun aSelectionAtAWrapIsOnTheRightRows() =
    showEditor("word ".repeat(40) + "\nnext") {
      // For each row, how many pixels are selected in a line below its letters and above the round
      // corners.
      fun selectedPixels(start: Int, end: Int): List<Int> {
        file = file.copy(caret = end, selectionStart = start, selectionEnd = end)
        waitForIdle()
        val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
        val height = pixels.height / HEIGHT * rowHeight
        return (0 until pixels.height / height).map { row ->
          (0 until pixels.width).count {
            pixels[it, (row + 1) * height - 1 - height / 6] == Color.Green
          }
        }
      }
      clickRow(0, atEnd = false)
      press(Key.MoveEnd)
      press(Key.MoveEnd)
      val wrap = file.caret
      assertEquals(0, wrap % 5, "a word's start")

      val word = selectedPixels(wrap, wrap + 4)
      assertEquals(listOf(1), word.indices.filter { word[it] > 0 }, "a word behind the wrap")

      val before = selectedPixels(wrap - 5, wrap)
      assertEquals(listOf(0, 1), before.indices.filter { before[it] > 0 }, "a word before it")
      assertTrue(
        before[0] > word[1] * 5 / 4,
        "only the letters: ${before[0]}, a word is ${word[1]}",
      )
      assertTrue(before[1] < word[1], "more than the indent: ${before[1]}")

      val lineEnd = file.text.indexOf('\n')
      val lineBreak = selectedPixels(lineEnd, lineEnd + 1)
      assertEquals(1, lineBreak.count { it > 0 }, "a line break is selected on its own row")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/602 — each row gets its own highlights
   * only, also behind a fold over several lines, where the text is from a later line.
   */
  @Test
  fun eachRowHasItsOwnHighlights() {
    val text = "ab {\n  body\n} " + "word ".repeat(6)
    val fold = FoldRegion(1, 3, 13, "{...}", expanded = false)
    val visual = SoftWraps(text, 14f, 1f, 1f).rows(intArrayOf(0, 5, 12), listOf(fold))
    assertTrue(visual.rowCount > 3)
    val wrap = visual.row(1).start
    fun highlight(id: Long, start: Int, end: Int, wholeLines: Boolean = false) =
      Highlight(id, start, end, 0, TextStyle(), wholeLines = wholeLines)
    val highlights =
      listOf(
        highlight(1, 0, 2),
        highlight(2, wrap - 2, wrap),
        highlight(3, wrap, wrap + 2),
        highlight(4, wrap - 1, wrap + 1),
        highlight(5, 1, 2, wholeLines = true),
      )
    val rows =
      splitByRow(highlights, visual, 0 until visual.rowCount).map { row -> row.map { it.id } }
    assertEquals(listOf(listOf(1L, 2L, 4L, 5L), listOf(3L, 4L, 5L), listOf(5L)), rows.take(3))

    val red = Highlight(1, 15, text.length, 0, TextStyle(foreground = 0xFFFF0000))
    val code = "ab {\n  body\n} " + "word ".repeat(20)
    showEditor(code) {
      file =
        file.copy(
          foldRegions = listOf(fold),
          highlights = listOf(red.copy(end = code.length)),
          caret = 0,
        )
      waitForIdle()
      assertTrue(rowsWith(Color.Red).containsAll(listOf(0, 1, 2)), "${rowsWith(Color.Red)}")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/602 — "Soft-Wrap" switched or another width
   * keeps the text at the top of the view.
   */
  @Test
  fun theTopLineStaysWhenTheRowsChange() {
    val text = (0 until 200).joinToString("\n") { "$it " + "word ".repeat(20) }
    /** The line at the top after a scroll and then [change]; the caret is far above or in view. */
    fun topAfter(isCaretShown: Boolean, change: ComposeUiTest.() -> Unit): Int {
      var line = 0
      showEditor(text, "/A.java") {
        clickRow(0, atEnd = false)
        onNodeWithTag("editor").performMouseInput { scroll(40f) }
        waitForIdle()
        if (isCaretShown) clickRow(0, atEnd = false)
        change()
        waitForIdle()
        line = file.text.take(clickRow(0, atEnd = false)).count { it == '\n' }
        file = file.copy(softWrap = null)
        width = WIDTH
      }
      return line
    }
    for (isCaretShown in listOf(true, false)) {
      val top = topAfter(isCaretShown) {}
      assertTrue(top in 10..150, "top line $top")
      assertEquals(top, topAfter(isCaretShown) { file = file.copy(softWrap = true) })
      assertEquals(
        top,
        topAfter(isCaretShown) {
          file = file.copy(softWrap = true)
          waitForIdle()
          width = WIDTH - 60
          waitForIdle()
          file = file.copy(softWrap = false)
        },
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/602 — a line that just fits, or just
   * doesn't, has the same rows on every pass: the width doesn't depend on what the wraps change.
   */
  @Test
  fun aLineAtTheLimitKeepsItsRows() {
    var fits = 0
    for (length in 10..45) {
      showEditor(("x".repeat(length) + "\n").repeat(12)) {
        val rows = List(3) { clickRow(1, atEnd = true).also { mainClock.advanceTimeBy(100) } }
        assertEquals(1, rows.distinct().size, "$length: $rows")
        if (rows[0] == 2 * length + 1) fits = length
      }
    }
    assertTrue(fits in 11..44, "the longest line that fits has $fits characters")
  }

  private fun usages(id: Long, offset: Int, text: String) =
    Highlight(id, offset, offset + 1, 0, TextStyle(), codeVision = CodeVisionEntry("usages", text))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/612 — an entry above a wrapped line stands
   * over its first row; clicks below it find the rows, and Up and Down go past it as if it were not
   * there.
   */
  @Test
  fun anEntryAboveAWrappedLineTakesNoRowOfTheText() {
    val places = { ui: ComposeUiTest ->
      val found = mutableListOf(ui.clickRow(0, atEnd = false))
      while (found.last() < file.text.length && found.size < 20) {
        ui.press(Key.DirectionDown)
        found += file.caret
      }
      while (file.caret > 0 && found.size < 40) {
        ui.press(Key.DirectionUp)
        found += file.caret
      }
      found
    }
    val text = "one\n" + "word ".repeat(18) + "\nlast"
    showEditor(text) {
      val rows = listOf(clickRow(1, atEnd = false), clickRow(2, atEnd = false))
      val without = places(this)
      file = file.copy(highlights = listOf(usages(1, 4, "2 usages")))
      waitForIdle()
      val top = onNodeWithText("2 usages").fetchSemanticsNode().boundsInRoot.top
      assertEquals(rowHeight.dp.value * density.density, top, 1f)
      assertEquals(rows, listOf(clickRow(2, atEnd = false), clickRow(3, atEnd = false)))
      assertEquals(without, places(this))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/612 — the caret's line stays where it is
   * when entries appear above it, and when they go again.
   */
  @Test
  fun theCaretsLineStaysWhenEntriesAppear() =
    showEditor((0 until 200).joinToString("\n") { "line $it" }, "/A.java") {
      onNodeWithTag("editor").performMouseInput { scroll(40f) }
      waitForIdle()
      val caret = clickRow(4, atEnd = false)
      val line = file.text.take(caret).count { it == '\n' }
      val starts = file.text.lines().runningFold(0) { start, text -> start + text.length + 1 }
      val entries = listOf(line - 1, line).map { usages(it.toLong(), starts[it], "usages of $it") }
      file = file.copy(highlights = entries)
      waitForIdle()
      onNodeWithText("usages of $line").assertExists()
      assertEquals(caret, clickRow(4, atEnd = false))
      file = file.copy(highlights = emptyList())
      waitForIdle()
      assertEquals(caret, clickRow(4, atEnd = false))
    }

  private companion object {
    const val WIDTH = 300
    const val HEIGHT = 200
  }
}
