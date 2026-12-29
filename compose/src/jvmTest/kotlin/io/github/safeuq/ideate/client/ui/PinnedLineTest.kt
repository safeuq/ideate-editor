package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.CodeVisionEntry
import io.github.safeuq.ideate.client.session.CodeVisionLayout
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.StickyRange
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** `StickyLineComponent`: a pinned line is the editor's own line, drawn once more at the top. */
@OptIn(ExperimentalTestApi::class)
class PinnedLineTest {
  private val places = EditorPlaces()
  private val carets = mutableListOf<Int>()
  private val entriesClicked = mutableListOf<Highlight>()

  // Lines of 5 characters. Lines 0 and 1 are pinned further down, line 3 has a warning.
  private val file =
    EditorFile(
      "/Main.java",
      "line\n".repeat(300),
      listOf(
        Highlight(1, 5, 9, 0, TextStyle(), codeVision = CodeVisionEntry("usages", "2 usages")),
        Highlight(2, 15, 19, 0, TextStyle(), errorStripeColor = 0xFFFF0000),
      ),
      emptyList(),
      editable = true,
      caret = 1_000,
      stickyRanges = listOf(StickyRange(0, 1499), StickyRange(5, 1494)),
    )

  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
      listOf(emptyMap()),
      emptyMap(),
    )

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
              moveCaret = { caret, _, _ -> carets += caret },
              undo = {},
              redo = {},
              codeVisionClicked = { entry, _, _ -> entriesClicked += entry },
            ),
            Modifier.requiredSize(600.dp).testTag("editor"),
            places = places,
            codeVision = CodeVisionLayout(afterLineByDefault = true),
          )
        }
      },
    ) {
      waitForIdle()
      check()
    }

  private fun ComposeUiTest.scrollTo(line: Int) {
    runOnIdle { runBlocking { places.of(file.path).listState.scrollToItem(line) } }
    waitForIdle()
  }

  private fun ComposeUiTest.markRows(): List<Int> {
    val pixels = onRoot().captureToImage().toPixelMap()
    return (0 until pixels.height).filter { pixels[pixels.width - 2, it] == Color.Red }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1139
   *
   * The usages stand behind a pinned line as behind the line itself; a click there is one on the
   * pinned line.
   */
  @Test
  fun aPinnedLineShowsItsUsages() = showEditor {
    val inRow = onNodeWithText("2 usages", useUnmergedTree = true).getUnclippedBoundsInRoot()
    scrollTo(100)
    assertEquals(
      inRow,
      onNodeWithText("2 usages", useUnmergedTree = true).getUnclippedBoundsInRoot(),
    )
    onNodeWithText("2 usages").performMouseInput { click() }
    waitForIdle()
    assertEquals(listOf(5), carets)
    assertEquals(emptyList(), entriesClicked)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1139
   *
   * A mark at the right edge stays in view over the pinned lines, and a click on it goes to it.
   */
  @Test
  fun theMarksAreOverThePinnedLines() = showEditor {
    val unpinned = markRows()
    assertTrue(unpinned.isNotEmpty() && unpinned.last() < 30, "at the pinned lines: $unpinned")
    scrollTo(100)
    assertEquals(unpinned, markRows())
    onNodeWithTag("editor").performMouseInput { click(Offset(598f, unpinned.first() + 1f)) }
    waitForIdle()
    assertEquals(listOf(15), carets)
  }
}
