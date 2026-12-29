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
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.RdCaretId
import io.github.safeuq.ideate.client.session.EditorCaret
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The keys that move carets, in an editor with one caret and with several. */
class MovingSeveralCaretsTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
      listOf(
        mapOf(
          "CARET_COLOR" to 0xFFFF0000,
          "SELECTION_BACKGROUND" to 0xFF00FF00,
          "SELECTION_BACKGROUND_INACTIVE" to 0xFF00FF00,
          "CARET_ROW_COLOR" to 0xFF0000FF,
        ),
      ),
      emptyMap(),
    )
  private var file by mutableStateOf(EditorFile("/A.java", "", emptyList(), emptyList()))

  private fun caret(number: Long, offset: Int, start: Int = offset, end: Int = offset) =
    EditorCaret(RdCaretId(number == 1L, number), offset, start, end)

  /** Puts [carets] into the file, the last one as the primary. */
  private fun place(carets: List<EditorCaret>) {
    val primary = carets.last()
    file =
      file.copy(
        caret = primary.offset,
        selectionStart = primary.selectionStart,
        selectionEnd = primary.selectionEnd,
        caretId = primary.id,
        otherCarets = carets - primary,
      )
  }

  /** The moves the session has not shown yet, while [slow]. */
  private val waiting = mutableListOf<List<EditorCaret>>()
  private var slow = false
  private var selected = emptyList<IntRange>()

  private fun moved(carets: List<EditorCaret>) {
    if (slow) waiting += carets else place(carets)
  }

  private fun showEditor(text: String, check: ComposeUiTest.() -> Unit) {
    file = EditorFile("/A.java", text, emptyList(), emptyList(), editable = true)
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { offset, anchor, _ ->
          moved(listOf(caret(1, offset, minOf(offset, anchor), maxOf(offset, anchor))))
        },
        undo = {},
        redo = {},
        moveCarets = { carets, _ -> moved(carets.sortedBy { it.id.number }) },
        selectRanges = { ranges, _ -> selected = ranges },
      )
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(file, scheme, actions, Modifier.size(300.dp, 200.dp).testTag("editor"))
        }
      },
    ) {
      // The keys go to the editor that was clicked.
      onNodeWithTag("editor").performMouseInput { click(Offset(100.dp.toPx(), 10.dp.toPx())) }
      waitForIdle()
      check()
    }
  }

  private fun ComposeUiTest.press(key: Key, shift: Boolean = false) {
    onNodeWithTag("editor").performKeyInput {
      if (shift) keyDown(Key.ShiftLeft)
      pressKey(key)
      if (shift) keyUp(Key.ShiftLeft)
    }
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — an arrow key moves every caret, each
   * with the column it keeps over a short line.
   */
  @Test
  fun eachCaretKeepsItsOwnColumn() =
    showEditor("abcdef\nabcdef\nx\nabcdef\nabcdef\n") {
      place(listOf(caret(1, 3), caret(2, 12)))
      waitForIdle()
      press(Key.DirectionDown)
      assertEquals(listOf(caret(1, 10), caret(2, 15)), file.carets)
      press(Key.DirectionDown)
      assertEquals(listOf(caret(1, 15), caret(2, 21)), file.carets)
      press(Key.DirectionDown)
      assertEquals(listOf(caret(1, 19), caret(2, 28)), file.carets)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — with Shift each caret extends its own
   * selection, and without it each goes to its own selection's edge.
   */
  @Test
  fun eachCaretHasItsOwnSelection() =
    showEditor("abcdef\nabcdef\n") {
      place(listOf(caret(1, 3), caret(2, 10)))
      waitForIdle()
      press(Key.DirectionLeft, shift = true)
      press(Key.DirectionLeft, shift = true)
      assertEquals(listOf(caret(1, 1, 1, 3), caret(2, 8, 8, 10)), file.carets)
      press(Key.DirectionRight)
      assertEquals(listOf(caret(1, 3), caret(2, 10)), file.carets)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/619 — Down went to the column of the last
   * move, not to the caret's own, after typing had moved the caret (`CaretImpl.myDesiredX` is reset
   * then).
   */
  @Test
  fun downAfterTypingKeepsTheNewColumn() =
    showEditor("abcdef\nabcdef\n") {
      place(listOf(caret(1, 1)))
      waitForIdle()
      press(Key.DirectionRight)
      // Typing: the text and the caret change without a move.
      file = file.copy(text = "abXYcdef\nabcdef\n", caret = 4, selectionStart = 4, selectionEnd = 4)
      waitForIdle()
      press(Key.DirectionDown)
      assertEquals(9 + 4, file.caret)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/620 — a key pressed again before the editor
   * drew the first press started from the old place, so one press was lost.
   */
  @Test
  fun quickPressesAllCount() =
    showEditor("abcdef\n\nabcdef\nabcdef\n") {
      place(listOf(caret(1, 5)))
      waitForIdle()
      slow = true
      press(Key.DirectionDown)
      press(Key.DirectionDown)
      assertEquals(listOf(7, 13), waiting.map { it.single().offset })
      // The first one shows; the next press still goes on from the second.
      place(waiting.first())
      waitForIdle()
      press(Key.DirectionDown)
      assertEquals(20, waiting.last().single().offset)
    }

  /** Where [keys] take [from] when each is drawn, and that they go there undrawn too. */
  private fun ComposeUiTest.sameWithoutFrames(
    from: List<EditorCaret>,
    keys: ComposeUiTest.() -> Unit,
  ): List<EditorCaret> {
    slow = false
    place(from)
    waitForIdle()
    keys()
    val drawn = file.carets
    place(from)
    waitForIdle()
    slow = true
    waiting.clear()
    keys()
    assertEquals(from, file.carets, "nothing is drawn")
    assertEquals(drawn, waiting.last())
    // Every move is drawn in the end.
    place(waiting.last())
    waitForIdle()
    return drawn
  }

  private fun ComposeUiTest.clickRow(row: Int) {
    onNodeWithTag("editor").performMouseInput {
      click(Offset(100.dp.toPx(), (row * 22 + 11).dp.toPx()))
    }
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/860 — after a click not drawn yet, Home
   * started from the caret before it, and once the click was drawn the next key from the click.
   */
  @Test
  fun keysRightAfterAClickStartFromIt() =
    showEditor("abcdef\nabcdef\nabcdef\nabcdef\nabcdef\n") {
      place(listOf(caret(1, 1)))
      waitForIdle()
      slow = true
      clickRow(2)
      val clicked = waiting.last()
      assertTrue(clicked.single().offset in 15..20, "$clicked")
      press(Key.MoveHome)
      assertEquals(listOf(caret(1, 14)), waiting.last())
      place(clicked)
      waitForIdle()
      press(Key.DirectionDown, shift = true)
      press(Key.MoveEnd, shift = true)
      assertEquals(listOf(caret(1, 27, 14, 27)), waiting.last())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/860 — a caret put back to where it was
   * before the last move was taken for a move not drawn yet, and the next key started from there.
   */
  @Test
  fun aCaretPutBackIsNoMoveOnItsWay() =
    showEditor("abcdef\nabcdef\nabcdef\n") {
      place(listOf(caret(1, 1)))
      waitForIdle()
      press(Key.DirectionDown)
      assertEquals(8, file.caret)
      place(listOf(caret(1, 1)))
      waitForIdle()
      press(Key.DirectionRight)
      assertEquals(2, file.caret)
    }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/860 — every move counts, for all keys. */
  @Test
  fun everyMoveCountsWithoutFrames() =
    showEditor((1..60).joinToString("\n") { "  word other$it end" }) {
      val start = listOf(caret(1, 30))
      val end = file.text.length
      val all =
        sameWithoutFrames(start) {
          onNodeWithTag("editor").performKeyInput {
            keyDown(Key.MetaLeft)
            pressKey(Key.A)
            keyUp(Key.MetaLeft)
          }
          waitForIdle()
          press(Key.DirectionLeft, shift = true)
        }
      assertEquals(listOf(caret(1, end - 1, 0, end - 1)), all)
      sameWithoutFrames(start) {
        clickRow(3)
        press(Key.MoveHome)
        press(Key.MoveHome)
        press(Key.DirectionDown, shift = true)
        press(Key.MoveEnd, shift = true)
      }
      val escaped =
        sameWithoutFrames(start) {
          clickRow(3)
          press(Key.MoveHome, shift = true)
          press(Key.Escape)
        }
      assertTrue(!escaped.single().hasSelection, "$escaped")
      sameWithoutFrames(start) {
        press(Key.PageDown)
        press(Key.PageDown, shift = true)
        press(Key.MoveEnd, shift = true)
        press(Key.PageUp, shift = true)
      }
    }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/860 — two carets, each from its own. */
  @Test
  fun severalCaretsCountWithoutFrames() =
    showEditor("abcdef\nabcdef\nx\nabcdef\nabcdef\nabcdef\n") {
      val moved =
        sameWithoutFrames(listOf(caret(1, 3), caret(2, 19))) {
          press(Key.DirectionDown)
          press(Key.DirectionDown, shift = true)
          press(Key.MoveEnd, shift = true)
        }
      assertEquals(listOf(caret(1, 15, 10, 15), caret(2, 36, 26, 36)), moved)
    }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/860 — over a collapsed region. */
  @Test
  fun aCollapsedRegionIsOneRowWithoutFrames() =
    showEditor("abcdef\nabcdef\nabcdef\nabcdef\nabcdef\n") {
      file = file.copy(foldRegions = listOf(FoldRegion(1, 9, 18, "...", expanded = false)))
      waitForIdle()
      val moved =
        sameWithoutFrames(listOf(caret(1, 1))) {
          press(Key.DirectionDown)
          press(Key.DirectionDown)
        }
      assertEquals(listOf(caret(1, 22)), moved)
    }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/860 — by the rows of a wrapped line. */
  @Test
  fun aWrappedLineGoesByRowsWithoutFrames() =
    showEditor("abcd ".repeat(40) + "\nabcdef\n") {
      file = file.copy(softWrap = true)
      waitForIdle()
      val moved =
        sameWithoutFrames(listOf(caret(1, 2))) {
          press(Key.DirectionDown)
          press(Key.DirectionDown)
          press(Key.MoveEnd, shift = true)
        }
      assertTrue(moved.single().selectionEnd in 20..199, "$moved")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — only the primary caret and its
   * selection were drawn. The band of the caret's row stays the primary's alone.
   */
  @Test
  fun everyCaretIsDrawn() =
    showEditor("abcdef\nabcdef\nabcdef\nabcdef\n") {
      place(listOf(caret(1, 3, 1, 3), caret(2, 10, 8, 10), caret(3, 17)))
      waitForIdle()
      val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
      fun rows(isShown: (Color) -> Boolean) =
        (0 until pixels.height)
          .filter { y -> (0 until pixels.width).any { isShown(pixels[it, y]) } }
          .fold(mutableListOf<IntRange>()) { found, y ->
            if (found.lastOrNull()?.last == y - 1) found += found.removeLast().first..y
            else found += y..y
            found
          }
      val drawn = rows { it.red > 0.9f && it.green < 0.1f && it.blue < 0.1f }
      assertEquals(3, drawn.size, "carets at $drawn")
      val selected = rows { it.green > 0.9f && it.red < 0.1f && it.blue < 0.1f }.single()
      val band = rows { it.blue > 0.9f && it.red < 0.1f && it.green < 0.1f }.single()
      assertTrue(drawn[0].first in selected && drawn[1].first in selected, "$selected")
      assertTrue(drawn[2].first in band && drawn[1].first !in band, "$band")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — the highlight of the word at the
   * caret hid the selection of the same word (`HighlighterLayer`: SELECTION is over
   * ELEMENT_UNDER_CARET).
   */
  @Test
  fun theSelectionIsOverTheWordsHighlight() =
    showEditor("abcdef\n") {
      place(listOf(caret(1, 6, 0, 6)))
      val word = TextStyle(background = 0xFFFF00FF)
      file = file.copy(highlights = listOf(Highlight(1, 0, 6, 5500, word)))
      waitForIdle()
      val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
      val shown =
        (0 until pixels.width).flatMap { x -> (0 until pixels.height).map { pixels[x, it] } }
      // The round corners of the selection leave some pixels of the word's.
      assertTrue(shown.count { it == Color(0xFFFF00FF) } < shown.count { it == Color.Green } / 20)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — the find bar's Select All Occurrences
   * was grey. ⌥Enter in its field does the same, and the bar closes.
   */
  @Test
  fun theFindBarSelectsAllMatches() =
    showEditor("abc\nab\nxab\n") {
      place(listOf(caret(1, 2, 0, 2)))
      waitForIdle()
      onNodeWithTag("editor").performKeyInput {
        keyDown(Key.MetaLeft)
        pressKey(Key.F)
        keyUp(Key.MetaLeft)
      }
      // The search runs in the background.
      waitUntil(timeoutMillis = 5_000) {
        onAllNodesWithText("1/3").fetchSemanticsNodes().isNotEmpty()
      }
      // On the text: the field's middle is a button in this narrow bar.
      onNode(hasSetTextAction()).performMouseInput { click(Offset(40f, 12f)) }
      waitForIdle()
      onNode(hasSetTextAction()).performKeyInput {
        keyDown(Key.AltLeft)
        pressKey(Key.Enter)
        keyUp(Key.AltLeft)
      }
      waitForIdle()
      assertEquals(listOf(0..1, 4..5, 8..9), selected)
      onNodeWithText("1/3").assertDoesNotExist()
    }
}
