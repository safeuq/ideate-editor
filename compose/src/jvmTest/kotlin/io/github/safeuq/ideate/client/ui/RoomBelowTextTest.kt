package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKind
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.EditorShown
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.editorShown
import kotlin.math.roundToInt
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

/** The empty space below an editor's last line (`EditorSizeManager.getPreferredHeight`). */
@OptIn(ExperimentalTestApi::class)
class RoomBelowTextTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
      emptyList(),
      emptyMap(),
    )

  @AfterTest
  fun resetEditorShown() {
    editorShown = EditorShown()
  }

  /** Scrolls 40 lines to the end; the empty part of the view then, and the view, in lines. */
  private fun linesBelow(kind: EditorKind, height: Int = 400): Pair<Int, Float> {
    val listState = LazyListState()
    var result = 0 to 0f
    showUi(
      600,
      height,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            EditorFile(
              path = "A.txt",
              text = List(40) { "line $it" }.joinToString("\n"),
              highlights = emptyList(),
              indentGuides = emptyList(),
            ),
            scheme,
            EditorActions(type = {}, key = {}, moveCaret = { _, _, _ -> }, undo = {}, redo = {}),
            Modifier.size(600.dp, height.dp),
            kind = kind,
            sharedListState = listState,
          )
        }
      },
    ) {
      runOnIdle { runBlocking { listState.scrollToItem(39) } }
      waitForIdle()
      val layout = listState.layoutInfo
      val last = layout.visibleItemsInfo.last()
      assertEquals(39, last.index)
      val empty = layout.viewportEndOffset - last.offset - last.size
      result =
        (empty.toFloat() / last.size).roundToInt() to
          layout.viewportSize.height / last.size.toFloat()
    }
    return result
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1138
   *
   * A file scrolls until five empty lines are below its last one, a definition's popup until one
   * is, a console and a text field end with their text.
   */
  @Test
  fun emptyLinesFollowTheText() {
    assertEquals(5, linesBelow(EditorKind.MAIN_EDITOR).first)
    assertEquals(5, linesBelow(EditorKind.DIFF_SIDE).first)
    assertEquals(1, linesBelow(EditorKind.DEFINITION).first)
    assertEquals(0, linesBelow(EditorKind.CONSOLE).first)
    assertEquals(0, linesBelow(EditorKind.EMBEDDED).first)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1138
   *
   * With "Show virtual space at file bottom" on, a file scrolls until only its last two lines show,
   * and a text field still ends with its text.
   */
  @Test
  fun theSettingLeavesTwoLinesInView() {
    editorShown = EditorShown(spaceAtBottom = true)
    val (empty, view) = linesBelow(EditorKind.MAIN_EDITOR)
    assertEquals(view - 2, empty.toFloat(), 1f)
    assertEquals(0, linesBelow(EditorKind.EMBEDDED).first)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1138
   *
   * In a view of fewer lines than that, e.g. over an on-screen keyboard, the last line stays.
   */
  @Test
  fun theLastLineStaysInALowView() {
    val (empty, view) = linesBelow(EditorKind.MAIN_EDITOR, height = 70)
    assertEquals(view - 1, empty.toFloat(), 0.51f)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1138
   *
   * The key to the text's end centers its last line (`EditorActionUtil.moveCaretToTextEnd`): in a
   * high view all five empty lines show, in a low one the line is in the middle. A selection up to
   * there does the same.
   */
  @Test
  fun theKeyToTheEndShowsTheEmptyLines() {
    assertEquals(5, linesBelowAfterKey(height = 400, extend = false))
    assertEquals(5, linesBelowAfterKey(height = 400, extend = true))
    assertEquals(2, linesBelowAfterKey(height = 110, extend = false))
  }

  /** Meta+End on line 1 of 40; the empty part of the view then, in lines. */
  private fun linesBelowAfterKey(height: Int, extend: Boolean): Int {
    val listState = LazyListState()
    var file by
      mutableStateOf(
        EditorFile("A.txt", List(40) { "line $it" }.joinToString("\n"), emptyList(), emptyList()),
      )
    var result = 0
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
      )
    showUi(
      600,
      height,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            actions,
            Modifier.size(600.dp, height.dp).testTag("editor"),
            sharedListState = listState,
          )
        }
      },
    ) {
      onNodeWithTag("editor").performMouseInput { click(Offset(200f, 10f)) }
      waitForIdle()
      onNodeWithTag("editor").performKeyInput {
        withKeyDown(Key.MetaLeft) {
          if (extend) withKeyDown(Key.ShiftLeft) { pressKey(Key.MoveEnd) }
          else pressKey(Key.MoveEnd)
        }
      }
      waitForIdle()
      assertEquals(file.text.length, file.caret)
      // The click put the caret behind line 1, "line 0".
      assertEquals(if (extend) 6 else file.caret, file.selectionStart)
      val layout = listState.layoutInfo
      val last = layout.visibleItemsInfo.last()
      assertEquals(39, last.index)
      result =
        ((layout.viewportEndOffset - last.offset - last.size) / last.size.toFloat()).roundToInt()
    }
    return result
  }
}
