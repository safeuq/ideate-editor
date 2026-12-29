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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performMultiModalInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.RdCaretId
import io.github.safeuq.ideate.client.session.CaretPlace
import io.github.safeuq.ideate.client.session.EditorCaret
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.InlineHint
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The mouse, the arrows and the painting in column selection mode (virtual space). */
class ColumnModeEditorTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(
        mapOf(
          "CARET_ROW_COLOR" to 0xFF1E1F22,
          "SELECTION_BACKGROUND" to 0xFF00FF00,
          "SELECTION_BACKGROUND_INACTIVE" to 0xFF00FF00,
          "CARET_COLOR" to 0xFFFF0000,
        ),
      ),
      emptyMap(),
    )
  private var file by mutableStateOf(EditorFile("/a.txt", LINES, emptyList(), emptyList()))
  private var places = emptyList<CaretPlace>()
  private var moved = emptyList<EditorCaret>()
  private val cloned = mutableListOf<Pair<Boolean, Boolean>>()
  private var toggled = 0
  private var overwriteToggled = 0
  private val shownEditor = ShownEditor()

  private fun showEditor(check: ComposeUiTest.() -> Unit) {
    file = EditorFile("/a.txt", LINES, emptyList(), emptyList(), editable = true, columnMode = true)
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { caret, anchor, _ -> places = listOf(CaretPlace(caret, anchor)) },
        undo = {},
        redo = {},
        moveCarets = { carets, _ -> moved = carets },
        caretAction = { _, _, _, _ -> },
        placeCarets = { placed, _ -> places = placed },
        toggleColumnMode = { toggled++ },
        toggleInsertMode = { overwriteToggled++ },
        cloneCarets = { above, _, repeated -> cloned += above to repeated },
      )
    showUi(
      400,
      240,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            actions,
            Modifier.size(400.dp, 240.dp).testTag("editor"),
            backendMenu = { BACKEND_MENU },
            shownEditor = shownEditor,
          )
        }
      },
      check = check,
    )
  }

  private fun ComposeUiTest.click(x: Int, y: Int): CaretPlace {
    onNodeWithTag("editor").performMouseInput { click(Offset(x.dp.toPx(), y.dp.toPx())) }
    waitForIdle()
    return places.single()
  }

  private fun ComposeUiTest.press(key: Key, shift: Boolean = false): EditorCaret? {
    moved = emptyList()
    onNodeWithTag("editor").performKeyInput {
      if (shift) withKeyDown(Key.ShiftLeft) { pressKey(key) } else pressKey(key)
    }
    waitForIdle()
    return moved.singleOrNull()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/610
   *
   * A click behind a line's end puts the caret there; without the mode at the end.
   */
  @Test
  fun `a click behind the line's end`() = showEditor {
    val column = click(200, ROW).offset
    assertEquals(CaretPlace(END, past = column - 2), click(200, 3 * ROW))
    file = file.copy(columnMode = false)
    waitForIdle()
    assertEquals(CaretPlace(END), click(200, 3 * ROW))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/610
   *
   * A plain drag selects a rectangle with every line in it, and ⇧-click goes on from its start.
   */
  @Test
  fun `a plain drag selects a rectangle`() = showEditor {
    val left = click(120, ROW).offset
    val right = click(200, ROW).offset
    onNodeWithTag("editor").performMouseInput {
      moveTo(Offset(120.dp.toPx(), ROW.dp.toPx()))
      press()
      moveTo(Offset(160.dp.toPx(), (3 * ROW).dp.toPx()))
      moveTo(Offset(200.dp.toPx(), (5 * ROW).dp.toPx()))
      release()
    }
    waitForIdle()
    val rectangle =
      listOf(
        CaretPlace(right, left),
        CaretPlace(END, END, right - 2, left - 2),
        CaretPlace(LAST + right, LAST + left),
      )
    assertEquals(rectangle, places)
    file = file.copy(caret = left, selectionStart = left, selectionEnd = left)
    places = emptyList()
    waitForIdle()
    onNodeWithTag("editor").performMultiModalInput {
      key { keyDown(Key.ShiftLeft) }
      mouse { click(Offset(200.dp.toPx(), (5 * ROW).dp.toPx())) }
      key { keyUp(Key.ShiftLeft) }
    }
    waitForIdle()
    assertEquals(rectangle, places)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/610 — `CaretImpl.moveCaretRelatively`. */
  @Test
  fun `the arrows go on behind the line's end`() = showEditor {
    click(120, ROW)
    fun at(offset: Int, past: Int) {
      file =
        file.copy(
          caret = offset,
          selectionStart = offset,
          selectionEnd = offset,
          caretPast = past,
          anchorPast = past,
        )
      waitForIdle()
    }
    fun place(caret: EditorCaret?) = caret?.let { it.offset to it.past }
    at(END, 0)
    assertEquals(END to 1, place(press(Key.DirectionRight)))
    at(END, 3)
    assertEquals(END to 2, place(press(Key.DirectionLeft)))
    at(END, 4)
    assertEquals(LAST + 6 to 0, place(press(Key.DirectionDown)))
    at(END, 5)
    assertEquals(7 to 0, place(press(Key.DirectionUp)))
    at(8, 0)
    assertEquals(END to 6, place(press(Key.DirectionDown)))
    at(END, 3)
    val selecting = press(Key.DirectionRight, shift = true)
    assertEquals(4 to 3, selecting?.let { it.past to it.anchorPast })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/610
   *
   * A hint at the line's end is a stop of its own (issue 612); the columns behind the text come
   * after it.
   */
  @Test
  fun `a hint at the line's end comes before the columns behind it`() = showEditor {
    click(120, ROW)
    val hint = InlineHint("e1:", InlineHint.Kind.PLAIN, relatesToPrecedingText = true)
    file =
      file.copy(
        highlights = listOf(Highlight(1, END, END, 0, TextStyle(null, null), hint = hint)),
        caret = END,
        selectionStart = END,
        selectionEnd = END,
      )
    waitForIdle()
    fun step(key: Key): Pair<Int, Int> {
      press(key)?.let { caret ->
        file =
          file.copy(
            caret = caret.offset,
            selectionStart = caret.offset,
            selectionEnd = caret.offset,
            caretPast = caret.past,
            anchorPast = caret.past,
          )
      }
      waitForIdle()
      return file.caret to file.caretPast
    }
    assertEquals(END to 0, step(Key.DirectionRight))
    assertEquals(END to 1, step(Key.DirectionRight))
    assertEquals(END to 0, step(Key.DirectionLeft))
    assertEquals(END to 0, step(Key.DirectionLeft))
    assertEquals(END - 1 to 0, step(Key.DirectionLeft))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/610
   *
   * ⇧↓ adds a caret below, and goes on from it only right after another one of its kind.
   */
  @Test
  fun `shift and an arrow add a caret`() = showEditor {
    click(120, ROW)
    press(Key.DirectionDown, shift = true)
    press(Key.DirectionUp, shift = true)
    press(Key.DirectionLeft)
    press(Key.DirectionUp, shift = true)
    assertEquals(listOf(false to false, true to true, true to false), cloned)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/610
   *
   * The selection of a short line in a rectangle is painted behind its end, and only between the
   * rectangle's sides.
   */
  @Test
  fun `the selection behind a line's end is painted`() = showEditor {
    val left = click(120, ROW).offset
    val right = click(200, ROW).offset
    file =
      file.copy(
        caret = END,
        selectionStart = END,
        selectionEnd = END,
        caretPast = right - 2,
        anchorPast = left - 2,
        otherCarets = listOf(EditorCaret(RdCaretId(true, 2), right, left, right)),
      )
    waitForIdle()
    val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
    val scale = pixels.width / 400
    fun green(row: Int) =
      (0 until pixels.width).filter {
        val color = pixels[it, row * ROW * scale + 9 * scale]
        color.green > 0.9f && color.red < 0.2f
      }
    val long = green(1)
    val short = green(3)
    assertTrue(long.isNotEmpty())
    assertEquals(long.first(), short.first())
    assertTrue(short.last() in long.last() - 3 * scale..long.last(), "$short, $long")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/610
   *
   * The backend leaves the item out of its menu: it goes below Copy / Paste Special, as in
   * IntelliJ, and the main menu's greyed row can be used.
   */
  @Test
  fun `both menus have the mode`() = showEditor {
    onNodeWithTag("editor").performMouseInput {
      rightClick(Offset(120.dp.toPx(), ROW.dp.toPx()))
    }
    waitForIdle()
    onNodeWithText("Column Selection Mode").performClick()
    waitForIdle()
    assertEquals(1, toggled)
    val greyed = MenuItem("Column Selection Mode", enabled = false)
    val row = shownEditor.menu?.invoke(listOf(greyed), true)?.single() as MenuItem
    assertEquals(true to true, row.enabled to row.checked)
    row.onClick()
    assertEquals(2, toggled)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/758
   *
   * An action from the main menu acts on the text as it is now, not as it was when the file opened.
   */
  @Test
  fun `an action from the main menu sees the current text`() = showEditor {
    file = file.copy(text = LINES + "more", columnMode = false)
    waitForIdle()
    assertEquals(true, shownEditor.perform?.invoke("\$SelectAll"))
    assertEquals(CaretPlace(LINES.length + 4, 0), places.single())
    assertEquals(false, shownEditor.perform?.invoke("ReformatCode"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/736
   *
   * Insert turns overwrite mode on, which shows a block for the caret
   * (`EditorUtil.isBlockLikeCaret`).
   */
  @Test
  fun `insert turns overwrite mode on and the caret is a block`() = showEditor {
    file = file.copy(columnMode = false)
    click(120, ROW)
    press(Key.Insert)
    assertEquals(1, overwriteToggled)
    fun caretWidth(): Int {
      val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
      return (0 until pixels.width).count { x ->
        (0 until pixels.height).any { pixels[x, it] == Color.Red }
      }
    }
    val bar = caretWidth()
    file = file.copy(insertMode = false)
    waitForIdle()
    val block = caretWidth()
    assertTrue(bar in 1 until block, "bar $bar, block $block")
  }

  private companion object {
    val BACKEND_MENU =
      listOf(
        MenuItem("Paste", id = "\$Paste"),
        SubMenu("Copy / Paste Special", emptyList(), id = "Copy.Paste.Special"),
        MenuItem("Generate…", id = "Generate"),
      )
    const val ROW = 11
    const val LONG = "0123456789012345678901234567890123456789"
    const val LINES = "$LONG\nab\n$LONG"
    const val END = LONG.length + 3
    const val LAST = END + 1
  }
}
