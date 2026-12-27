package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * `ScrollPositionCalculatorImpl.getVerticalOffset` with IntelliJ's `verticalScrollOffset` of 1: a
 * line stays visible above and below a caret that a key moved. A click never scrolls.
 */
@OptIn(ExperimentalTestApi::class)
class CaretScrollOffsetTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
      listOf(mapOf("CARET_COLOR" to 0xFFFF0000)),
      emptyMap(),
    )
  private val places = EditorPlaces()

  // Lines of 5 characters.
  private var file by
    mutableStateOf(
      EditorFile(
        "/Main.java",
        "line\n".repeat(300),
        emptyList(),
        emptyList(),
        editable = true,
        caret = 750,
        caretToShow = 1,
      ),
    )

  private val listState
    get() = places.of(file.path).listState

  private val lineHeight
    get() = listState.layoutInfo.visibleItemsInfo.first().size

  private val scrollY
    get() = listState.firstVisibleItemIndex * lineHeight + listState.firstVisibleItemScrollOffset

  /** Where the click asks for the caret; the backend's answer comes later. */
  private var askedCaret = -1

  private var height by mutableStateOf(600)

  private fun showEditor(isFocused: Boolean = true, check: ComposeUiTest.() -> Unit) =
    showUi(
      600,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            EditorActions(
              type = {},
              key = {},
              moveCaret = { offset, _, _ ->
                askedCaret = offset
                if (isFocused) file = file.copy(caret = offset)
              },
              undo = {},
              redo = {},
            ),
            Modifier.requiredSize(600.dp, height.dp).testTag("editor"),
            places = places,
          )
        }
      },
    ) {
      if (isFocused) onNodeWithTag("editor").performMouseInput { click() }
      check()
    }

  /** The view starts in the middle of line 100, so its first line is cut off. */
  private fun ComposeUiTest.scrollToCutLine() {
    runOnIdle { runBlocking { listState.scrollToItem(100, lineHeight / 2) } }
    waitForIdle()
  }

  private fun ComposeUiTest.caretTo(line: Int) {
    file = file.copy(caret = line * 5)
    waitForIdle()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/979 */
  @Test
  fun aKeyLeavesALineBelowTheCaret() = showEditor {
    scrollToCutLine()
    caretTo(100 + 600 / lineHeight)
    assertEquals((102 + 600 / lineHeight) * lineHeight - 600, scrollY)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/979 */
  @Test
  fun aKeyLeavesALineAboveTheCaret() = showEditor {
    scrollToCutLine()
    caretTo(101)
    assertEquals(100 * lineHeight, scrollY)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/979 */
  @Test
  fun aCaretOutOfViewComesWithTheLineNextToIt() = showEditor {
    scrollToCutLine()
    caretTo(50)
    assertEquals(49 * lineHeight, scrollY)
    caretTo(200)
    assertEquals(202 * lineHeight - 600, scrollY)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/979 */
  @Test
  fun aClickOnACutLineLeavesTheViewAlone() = showEditor {
    scrollToCutLine()
    val before = scrollY
    onNodeWithTag("editor").performMouseInput { click(Offset(120f, 3f)) }
    waitForIdle()
    assertEquals(100, file.caret / 5)
    assertEquals(before, scrollY)
    // The next key brings the room back, along the line too.
    file = file.copy(caret = file.caret - 1)
    waitForIdle()
    assertEquals(99 * lineHeight, scrollY)
  }

  /**
   * In a view too low for the lines above and below, a key puts the caret's line into the middle;
   * IntelliJ calls a third of the view the middle when the line above fits there. Example: a phone
   * held sideways with the keyboard open.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/979
   */
  @Test
  fun aKeyInALowViewPutsTheLineIntoTheMiddle() = showEditor {
    val row = lineHeight
    height = row * 5 / 2
    waitForIdle()
    val view = listState.layoutInfo.viewportEndOffset - listState.layoutInfo.viewportStartOffset
    assertTrue(view in row * 2..<row * 3, "a view of $view px, a line of $row px")
    caretTo(100)
    assertEquals(100 * row - (view - row) / 2, scrollY)
    caretTo(101)
    assertEquals(101 * row - (view - row) / 2, scrollY)
  }

  /**
   * With soft wraps the start of the line before and the first row of the line after stay visible.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/979
   */
  @Test
  fun aKeyLeavesAWrappedLineOfRoom() {
    val line = "word ".repeat(40) + "\n"
    file = file.copy(path = "/Notes.txt", text = line.repeat(60), softWrap = true)
    showEditor {
      val rows = listState.layoutInfo.totalItemsCount / 60
      assertTrue(rows in 2..6, "rows of a line: $rows")
      file = file.copy(caret = 40 * line.length)
      waitForIdle()
      assertEquals((41 * rows + 1) * lineHeight - 600, scrollY)
      file = file.copy(caret = 10 * line.length + line.length - 1)
      waitForIdle()
      assertEquals(9 * rows * lineHeight, scrollY)
    }
  }

  /**
   * The focus comes with the click, the caret a moment later. The caret before that was put back
   * without the focus, so the view hasn't followed it.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/979
   */
  @Test
  fun aClickThatAlsoFocusesLeavesTheViewAlone() =
    showEditor(isFocused = false) {
      caretTo(200)
      scrollToCutLine()
      val before = scrollY
      onNodeWithTag("editor").performMouseInput { click(Offset(120f, 3f)) }
      waitForIdle()
      assertEquals(before, scrollY, "the old caret")
      file = file.copy(caret = askedCaret)
      waitForIdle()
      assertEquals(100, file.caret / 5)
      assertEquals(before, scrollY)
    }

  /**
   * The soft keyboard may cover the line next, so it comes into view, without the room.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/979
   */
  @Test
  fun aTapOnACutLineShowsThatLine() = showEditor {
    scrollToCutLine()
    onNodeWithTag("editor").performTouchInput { click(Offset(120f, 3f)) }
    waitForIdle()
    assertEquals(100, file.caret / 5)
    assertEquals(100 * lineHeight, scrollY)
  }

  /**
   * The first and the last line have no line next to them.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/979
   */
  @Test
  fun theEndsOfTheFileNeedNoRoom() = showEditor {
    caretTo(0)
    assertEquals(0, scrollY)
    caretTo(300)
    assertEquals(301 * lineHeight - 600, scrollY)
  }
}
