package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.StickyRange
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * `ScrollingModelImpl.stickyPanelAdjust`: the sticky lines don't count as view for the caret, and
 * the line above it is visible under them ([CaretScrollOffsetTest]).
 */
@OptIn(ExperimentalTestApi::class)
class CaretUnderStickyLinesTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
      listOf(mapOf("CARET_COLOR" to 0xFFFF0000)),
      emptyMap(),
    )
  private val places = EditorPlaces()

  // Lines of 5 characters: line 150 starts at 750. Lines 0 and 1 stay pinned further down.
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
        stickyRanges = listOf(StickyRange(0, 1499), StickyRange(5, 1494)),
      ),
    )

  private val listState
    get() = places.of(file.path).listState

  private fun showEditor(check: ComposeUiTest.() -> Unit) =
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
              moveCaret = { _, _, _ -> },
              undo = {},
              redo = {},
            ),
            Modifier.requiredSize(600.dp).testTag("editor"),
            places = places,
          )
        }
      },
    ) {
      onNodeWithTag("editor").performMouseInput { click() }
      check()
    }

  private fun ComposeUiTest.scrollTo(line: Int) {
    runOnIdle { runBlocking { listState.scrollToItem(line) } }
    waitForIdle()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/975 */
  @Test
  fun typingAboveTheViewShowsTheLineUnderTheStickyLines() = showEditor {
    scrollTo(200)
    file = file.copy(text = file.text.replaceRange(750, 750, "a"), caret = 751)
    waitForIdle()
    assertEquals(
      147 to 0,
      listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset,
    )
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/975 */
  @Test
  fun aCaretThatMovesBehindTheStickyLinesComesOut() = showEditor {
    scrollTo(148)
    file = file.copy(caret = 745)
    waitForIdle()
    assertEquals(
      146 to 0,
      listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset,
    )
  }

  /**
   * The scope that starts just above the caret's line is pinned only once the view is there.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/975
   */
  @Test
  fun aStickyLineThatComesWithTheScrollDoesNotHideTheCaretsLine() = showEditor {
    file = file.copy(stickyRanges = file.stickyRanges + StickyRange(735, 760))
    scrollTo(200)
    file = file.copy(text = file.text.replaceRange(750, 750, "a"), caret = 751)
    waitForIdle()
    assertEquals(
      147 to 0,
      listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset,
    )
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/975 */
  @Test
  fun aNavigationToALineBehindTheStickyLinesShowsIt() = showEditor {
    scrollTo(148)
    file = file.copy(caret = 745, caretToShow = 2, caretMakeVisible = true)
    waitForIdle()
    val top = listState.firstVisibleItemIndex
    assertTrue(top < 147, "the caret's line 149 is in the middle: $top")
  }
}
