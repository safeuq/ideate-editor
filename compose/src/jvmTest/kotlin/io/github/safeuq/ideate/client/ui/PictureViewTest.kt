package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.PictureFile
import io.github.safeuq.ideate.client.session.TextStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The zoom and the info text of a picture's tab, as in IntelliJ's `ImageEditorUI`. */
@OptIn(ExperimentalTestApi::class)
class PictureViewTest {
  private fun place(width: Int, height: Int) =
    PicturePlace().apply {
      resize(Size(804f, 604f))
      show(width, height)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/768
   *
   * A small picture opens larger, a large one fits the view, and any other has its own size.
   */
  @Test
  fun thePictureOpensAtTheSmartZoom() {
    assertEquals(2f, place(64, 64).zoom)
    assertEquals(1f, place(400, 300).zoom)
    assertEquals(0.5f, place(1600, 600).zoom)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/768
   *
   * The steps are 2 above the actual size and 1.5 below, stop at 1 on the way, and end at 32.
   */
  @Test
  fun theStepsStopAtTheActualSize() {
    val place = place(1600, 600)
    place.zoomIn()
    assertEquals(0.75f, place.zoom)
    place.zoomIn()
    assertEquals(1f, place.zoom)
    place.zoomIn()
    assertEquals(2f, place.zoom)
    repeat(9) { place.zoomIn() }
    assertEquals(32f, place.zoom)
    assertTrue(!place.canZoomIn)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/768
   *
   * The view's new size fits the picture again only until the user zooms.
   */
  @Test
  fun aZoomedPictureKeepsItsZoom() {
    val place = place(1600, 600)
    place.resize(Size(404f, 604f))
    assertEquals(0.25f, place.zoom)
    place.zoomIn()
    val zoomed = place.zoom
    place.resize(Size(804f, 604f))
    assertEquals(zoomed, place.zoom)
    place.fit()
    assertEquals(0.5f, place.zoom)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/768
   *
   * The pixel under the pointer stays there while zooming, and a small picture is in the middle.
   */
  @Test
  fun zoomingKeepsThePixelUnderThePointer() {
    val place = place(1600, 1200)
    assertEquals(Offset(2f, 2f), place.corner())
    place.magnify(4f, Offset(402f, 302f))
    assertEquals(Offset(-1198f, -898f), place.corner())
    assertEquals(Offset(338f, 238f), place(64, 64).corner())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/768
   *
   * A picture far larger than a phone's memory is read with fewer pixels.
   */
  @Test
  fun aLargePictureIsReadSmaller() {
    assertEquals(1, pictureSample(4000, 4000))
    assertEquals(4, pictureSample(12_000, 9_000))
    assertEquals(4, pictureSample(30_000, 10))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/768
   *
   * The info has a PNG's colour depth, and leaves it out for a file that doesn't say it.
   */
  @Test
  fun theInfoHasSizeKindAndDepth() = runComposeUiTest {
    val header = ByteArray(117)
    byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())
      .copyInto(header)
    header[24] = 8
    header[25] = 6
    var file by mutableStateOf(PictureFile.Loaded(header))
    setContent { View(file) { DecodedPicture(ImageBitmap(1, 1), 2000, 64, "png") } }
    waitUntil {
      onAllNodesWithText("2000x64 PNG (32-bit color) 117 B").fetchSemanticsNodes().size == 1
    }
    file = PictureFile.Loaded(ByteArray(117))
    waitUntil { onAllNodesWithText("2000x64 PNG 117 B").fetchSemanticsNodes().size == 1 }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/768
   *
   * A broken picture, or one the decoder fails on, shows a text.
   */
  @Test
  fun aBrokenPictureShowsAText() = runComposeUiTest {
    setContent { View(PictureFile.Loaded(ByteArray(3))) { error("broken") } }
    waitUntil { onAllNodesWithText("Image not loaded").fetchSemanticsNodes().size == 1 }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/768
   *
   * Two fingers moved apart to twice their distance make the picture twice as large around the
   * point between them, and one finger afterwards still moves it.
   */
  @Test
  fun twoFingersZoomThePicture() = runComposeUiTest {
    val place = PicturePlace()
    setContent {
      View(PictureFile.Loaded(ByteArray(3)), place) {
        DecodedPicture(ImageBitmap(1, 1), 2000, 2000, "png")
      }
    }
    waitUntil { onAllNodesWithText("2000x2000 PNG 3 B").fetchSemanticsNodes().size == 1 }
    val zoom = place.zoom
    onRoot().performTouchInput {
      down(0, center - Offset(100f, 0f))
      down(1, center + Offset(100f, 0f))
      repeat(10) {
        updatePointerBy(0, Offset(-10f, 0f))
        updatePointerBy(1, Offset(10f, 0f))
        move()
      }
      up(1)
      up(0)
    }
    waitForIdle()
    assertEquals(2 * zoom, place.zoom, 0.01f)
    val corner = place.corner()
    onRoot().performTouchInput {
      down(center)
      repeat(10) { moveBy(Offset(-10f, 0f)) }
      up()
    }
    waitForIdle()
    assertTrue(place.corner().x < corner.x)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * The picture of an SVG follows its text after a short pause; half-typed XML keeps the last good
   * picture, and an SVG that never was good says so.
   */
  @Test
  fun anSvgFollowsItsText() = runComposeUiTest {
    val drawn = mutableListOf<String>()
    val decoder =
      object : PictureDecoder {
        override fun decode(data: ByteArray): DecodedPicture? = error("not an SVG's")

        override fun decodeSvg(text: String): DecodedPicture? {
          drawn += text
          return text.toIntOrNull()?.let { DecodedPicture(ImageBitmap(it, it), it, it, SVG_FORMAT) }
        }
      }
    var text by mutableStateOf("<")
    val place = PicturePlace()
    setContent { View(PictureFile.Svg(text), place, decoder) }
    val problem = hasText("This SVG can't be drawn", substring = true)
    waitUntil(timeoutMillis = 5_000) { onAllNodes(problem).fetchSemanticsNodes().isNotEmpty() }
    text = "20"
    waitUntil(timeoutMillis = 5_000) { onAllNodes(problem).fetchSemanticsNodes().isEmpty() }
    onNodeWithText("20x20 SVG", substring = true).assertExists()
    mainClock.autoAdvance = false
    text = "3"
    mainClock.advanceTimeBy(PREVIEW_DELAY_MS / 2)
    text = "30<"
    mainClock.advanceTimeBy(PREVIEW_DELAY_MS * 2)
    mainClock.autoAdvance = true
    waitUntil(timeoutMillis = 5_000) { "30<" in drawn }
    waitForIdle()
    assertFalse("3" in drawn)
    onNodeWithText("20x20 SVG", substring = true).assertExists()
    onNode(problem).assertDoesNotExist()
  }

  @Composable
  private fun View(
    file: PictureFile,
    place: PicturePlace = remember { PicturePlace() },
    decoder: PictureDecoder,
  ) =
    CompositionLocalProvider(LocalPictureDecoder provides decoder) {
      PictureView(
        file,
        EditorScheme(
          "Test",
          listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
          listOf(mapOf("CARET_COLOR" to 0xFFFF0000)),
          emptyMap(),
        ),
        place,
      )
    }
}
