package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performMultiModalInput
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.RdCaretId
import io.github.safeuq.ideate.client.session.CaretPlace
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.LinePlace
import io.github.safeuq.ideate.client.session.TextPlace
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.blockSelection
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Selecting a rectangle with the mouse (`EditorImpl.processMouseDragged`), default keymap. */
class RectangleSelectionTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(mapOf("CARET_ROW_COLOR" to 0xFF26282E)),
      emptyMap(),
    )
  private var file by mutableStateOf(editorFile(LINES))
  private var places = emptyList<CaretPlace>()
  private var clicked = 0
  private var anchor = 0
  private var placedIn: EditorFile? = null

  private fun editorFile(text: String) =
    EditorFile("/a.txt", text, emptyList(), emptyList(), editable = true)

  private fun showEditor(text: String, check: ComposeUiTest.() -> Unit) {
    file = editorFile(text)
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { caret, kept, shown ->
          clicked = caret
          anchor = kept
          placedIn = shown
        },
        undo = {},
        redo = {},
        caretAction = { _, _, _, _ -> },
        placeCarets = { placed, _ -> places = placed },
      )
    showUi(
      400,
      240,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(file, scheme, actions, Modifier.size(400.dp, 240.dp).testTag("editor"))
        }
      },
      check = check,
    )
  }

  /** The offset a plain click at ([x], [y]) gives, in dp. */
  private fun ComposeUiTest.offsetAt(x: Int, y: Int): Int {
    onNodeWithTag("editor").performMouseInput { click(Offset(x.dp.toPx(), y.dp.toPx())) }
    waitForIdle()
    return clicked
  }

  private fun ComposeUiTest.drag(
    from: Pair<Int, Int>,
    to: Pair<Int, Int>,
    button: MouseButton = MouseButton.Primary,
    held: List<Key> = emptyList(),
  ): List<CaretPlace> {
    places = emptyList()
    onNodeWithTag("editor").performMultiModalInput {
      fun at(point: Pair<Int, Int>) = Offset(point.first.dp.toPx(), point.second.dp.toPx())
      key { held.forEach(::keyDown) }
      mouse {
        moveTo(at(from))
        press(button)
        moveTo((at(from) + at(to)) / 2f)
        moveTo(at(to))
        release(button)
      }
      key { held.forEach(::keyUp) }
    }
    waitForIdle()
    return places
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/610
   *
   * ⌥-drag and a drag with the middle button: a caret on each line where the rectangle has text.
   * The short line in between ends before it and gets none.
   */
  @Test
  fun `a drag selects a rectangle`() =
    showEditor(LINES) {
      val left = offsetAt(120, ROW)
      val right = offsetAt(200, ROW)
      assertTrue(left in 3 until right, "$left..$right")
      val expected = listOf(CaretPlace(right, left), CaretPlace(LAST + right, LAST + left))
      assertEquals(expected, drag(120 to ROW, 200 to 5 * ROW, held = listOf(Key.AltLeft)))
      assertEquals(expected, drag(120 to ROW, 200 to 5 * ROW, MouseButton.Tertiary))
      // To the left and up: the caret is at the left end, the topmost line's comes last.
      assertEquals(
        listOf(CaretPlace(LAST + left, LAST + right), CaretPlace(left, right)),
        drag(200 to 5 * ROW, 120 to ROW, held = listOf(Key.AltLeft)),
      )
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/923
   *
   * Letters typed above just before the press are drawn during the drag: the selection still starts
   * where the button went down, and the session hears which text the places are of.
   */
  @Test
  fun `a drag keeps its start when letters above are drawn`() =
    showEditor(LINES) {
      val start = offsetAt(120, 5 * ROW)
      assertEquals(file, placedIn)
      val editor = onNodeWithTag("editor")
      editor.performMouseInput {
        moveTo(Offset(120.dp.toPx(), 5 * ROW.dp.toPx()))
        press()
        moveTo(Offset(160.dp.toPx(), 5 * ROW.dp.toPx()))
      }
      waitForIdle()
      assertEquals(start, anchor)
      file = editorFile("abc$LINES")
      waitForIdle()
      editor.performMouseInput {
        moveTo(Offset(200.dp.toPx(), 5 * ROW.dp.toPx()))
        release()
      }
      waitForIdle()
      assertEquals(start + 3, anchor)
      assertEquals(file, placedIn)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/610
   *
   * Pressed behind a short line's end: the rectangle starts at that column, not at the line's end.
   */
  @Test
  fun `a rectangle starts behind a short line`() =
    showEditor(LINES) {
      val left = offsetAt(120, ROW)
      val right = offsetAt(200, ROW)
      assertEquals(
        listOf(CaretPlace(LAST + right, LAST + left)),
        drag(120 to 3 * ROW, 200 to 5 * ROW, held = listOf(Key.AltLeft)),
      )
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/610
   *
   * Ctrl Alt Shift and a drag (⌥⇧⌘ on a Mac) keeps the carets there are; ⌥⇧-drag adds one with an
   * ordinary selection.
   */
  @Test
  fun `a drag adds to the carets`() =
    showEditor(LINES) {
      val left = offsetAt(120, ROW)
      val right = offsetAt(200, ROW)
      file = file.copy(caret = 2, selectionStart = 0, selectionEnd = 2)
      waitForIdle()
      val altShift = listOf(Key.AltLeft, Key.ShiftLeft)
      assertEquals(
        listOf(CaretPlace(2, 0), CaretPlace(right, left), CaretPlace(LAST + right, LAST + left)),
        drag(
          120 to ROW,
          200 to 5 * ROW,
          held = altShift + if (IS_MAC) Key.MetaLeft else Key.CtrlLeft,
        ),
      )
      assertEquals(
        listOf(CaretPlace(2, 0), CaretPlace(LAST + right, left)),
        drag(120 to ROW, 200 to 5 * ROW, held = altShift),
      )
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/610
   *
   * The keys count at each move, not only at the press: ⌥ pressed during a drag makes the selection
   * a rectangle, let go it is an ordinary one again.
   */
  @Test
  fun `the keys can change during a drag`() =
    showEditor(LINES) {
      val left = offsetAt(120, ROW)
      val right = offsetAt(200, ROW)
      places = emptyList()
      onNodeWithTag("editor").performMultiModalInput {
        mouse {
          moveTo(Offset(120.dp.toPx(), ROW.dp.toPx()))
          press()
          moveTo(Offset(160.dp.toPx(), (3 * ROW).dp.toPx()))
        }
        key { keyDown(Key.AltLeft) }
        mouse { moveTo(Offset(200.dp.toPx(), (5 * ROW).dp.toPx())) }
        key { keyUp(Key.AltLeft) }
      }
      waitForIdle()
      assertEquals(listOf(CaretPlace(right, left), CaretPlace(LAST + right, LAST + left)), places)
      clicked = 0
      onNodeWithTag("editor").performMouseInput {
        moveTo(Offset(190.dp.toPx(), (5 * ROW).dp.toPx()))
        release()
      }
      waitForIdle()
      assertTrue(clicked in LAST + left..LAST + right, "$clicked")
    }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/610 — a rectangle up to the click. */
  @Test
  fun `a click makes a rectangle from the caret`() =
    showEditor(LINES) {
      val right = offsetAt(200, ROW)
      file =
        file.copy(caret = 3, selectionStart = 3, selectionEnd = 3, caretId = RdCaretId(true, 1))
      waitForIdle()
      onNodeWithTag("editor").performMultiModalInput {
        key { listOf(Key.AltLeft, Key.ShiftLeft).forEach(::keyDown) }
        mouse {
          moveTo(Offset(200.dp.toPx(), (5 * ROW).dp.toPx()))
          press(MouseButton.Tertiary)
          release(MouseButton.Tertiary)
        }
        key { listOf(Key.AltLeft, Key.ShiftLeft).forEach(::keyUp) }
      }
      waitForIdle()
      assertEquals(listOf(CaretPlace(right, 3), CaretPlace(LAST + right, LAST + 3)), places)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/610
   *
   * With nothing selected on any line, every line gets a caret.
   */
  @Test
  fun `a rectangle without a width`() {
    val ends = listOf(9, 12, 22)
    fun at(place: LinePlace) = TextPlace(minOf(ends[place.line], place.line * 10 + place.column))
    assertEquals(
      listOf(CaretPlace(5), CaretPlace(12), CaretPlace(22)),
      blockSelection(LinePlace(0, 5), LinePlace(2, 5), at = ::at),
    )
    assertEquals(
      listOf(CaretPlace(6, 5)),
      blockSelection(LinePlace(2, 5), LinePlace(0, 6), at = ::at),
    )
  }

  private companion object {
    /** Half a row, so that `n * ROW` for an odd n is the middle of a row. */
    const val ROW = 11
    const val LONG = "0123456789012345678901234567890123456789"
    const val LINES = "$LONG\nab\n$LONG\n"
    /** Where the third line starts. */
    const val LAST = LONG.length + 4
  }
}
