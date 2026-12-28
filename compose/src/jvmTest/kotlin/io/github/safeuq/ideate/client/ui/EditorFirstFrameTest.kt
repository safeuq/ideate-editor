package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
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

@OptIn(ExperimentalTestApi::class)
class EditorFirstFrameTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
      listOf(emptyMap()),
      emptyMap(),
    )

  private var shownFile by mutableStateOf<EditorFile?>(null)
  private var width by mutableStateOf(400)
  private val places = EditorPlaces()

  private fun file(path: String) =
    EditorFile(path, ("MMMM ".repeat(40) + "\nMMMM\n").repeat(20), emptyList(), emptyList())

  private fun showWindow(check: ComposeUiTest.() -> Unit) =
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.size(400.dp, 200.dp).testTag("window")) {
            shownFile?.let {
              EditorView(
                it,
                scheme,
                EditorActions({}, {}, { _, _, _ -> }, {}, {}),
                Modifier.size(width.dp, 200.dp),
                places = places,
              )
            }
          }
        }
      },
      check,
    )

  private fun ComposeUiTest.show(file: EditorFile?) {
    shownFile = file
    waitForIdle()
  }

  /** How many pixels of the text each row of pixels has. */
  private fun ComposeUiTest.textPixels(): List<Int> {
    val pixels = onNodeWithTag("window").captureToImage().toPixelMap()
    return (0 until pixels.height).map { y ->
      (0 until pixels.width).count { x -> pixels[x, y].red > 0.6f }
    }
  }

  /**
   * The width a file's lines are wrapped at was known from the second frame on, so the first one
   * had no text and no line numbers.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/859
   */
  @Test
  fun aWrappedFileHasItsTextInTheFirstFrameAfterAnotherKindOfTab() = showWindow {
    show(file("/first.md"))
    val shown = textPixels()
    show(null)
    assertEquals(0, textPixels().sum())
    mainClock.autoAdvance = false
    shownFile = file("/second.md")
    mainClock.advanceTimeByFrame()
    assertEquals(shown, textPixels())
  }

  /**
   * The window can be narrower than when it last showed a file: text in the first frame, wrapped at
   * the new width in the next one, and the file stays where it was scrolled to.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/859
   */
  @Test
  fun aWidthChangedMeanwhileIsRightInTheSecondFrameAndTheFileStaysInPlace() = showWindow {
    show(file("/first.md"))
    val place = places.of("/first.md")
    val lineStart = shownFile!!.text.indexOf('\n', 1000) + 1
    // The caret in the view, a few rows down: the top row stays, not the caret's.
    shownFile = shownFile!!.copy(caret = lineStart + 150)
    waitForIdle()
    place.listState.requestScrollToItem(place.rows!!.visual.visualRowOf(lineStart), 0)
    waitForIdle()
    assertEquals(lineStart.toFloat(), place.topOffset())
    val scrolled = shownFile
    show(null)
    width = 300
    mainClock.autoAdvance = false
    shownFile = scrolled
    mainClock.advanceTimeByFrame()
    assertTrue(textPixels().sum() > 0, "The first frame has text")
    mainClock.advanceTimeByFrame()
    val second = textPixels()
    mainClock.autoAdvance = true
    waitForIdle()
    assertEquals(textPixels(), second)
    assertEquals(lineStart.toFloat(), place.topOffset())
  }
}
