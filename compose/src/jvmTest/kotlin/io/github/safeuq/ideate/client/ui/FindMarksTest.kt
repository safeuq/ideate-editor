package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorCaret
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextEffect
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class FindMarksTest {
  private val found =
    TextStyle(
      foreground = 0xFF000001,
      background = 0xFF000002,
      effect = TextEffect.BOXED,
      effectColor = 0xFF000003,
      errorStripeColor = 0xFF000004,
    )
  private val scheme =
    EditorScheme(
      "Test",
      listOf(
        mapOf(
          "TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000),
          "TEXT_SEARCH_RESULT_ATTRIBUTES" to found,
        ),
      ),
      listOf(mapOf("CARET_COLOR" to 0xFF000005)),
      emptyMap(),
    )
  private val matches = listOf(0..2, 10..12, 20..22)

  private fun frame(color: Long) = TextStyle(effect = TextEffect.ROUNDED_BOX, effectColor = color)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1133
   *
   * `EditorLivePreviewPresentation`: every match has its colours and its frame, the current one a
   * frame in the caret's colour too; an excluded one is only struck out.
   */
  @Test
  fun everyMatchHasItsFrameAndTheCurrentOneTheCaretsColour() {
    val marks = findMarks(matches, 1, setOf(20..22), scheme)
    assertEquals(listOf(0 to 3, 10 to 13, 20 to 23, 10 to 13), marks.map { it.start to it.end })
    assertEquals(
      listOf(
        found,
        found,
        TextStyle(effect = TextEffect.STRIKEOUT, effectColor = 0xFFFFFFFF),
        frame(0xFF000005),
      ),
      marks.map { it.style },
    )
    assertEquals(listOf(0xFF000004, null, null, null), marks.map { it.errorStripeColor })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1133
   *
   * `LivePreview.isInSelection`: a match that is partly selected has a frame, for the selection of
   * each caret; one the selection only touches has none, and the current one has its own.
   */
  @Test
  fun aSelectedMatchHasAFrame() {
    fun framed(current: Int, vararg selections: Pair<Int, Int>) =
      findMarksInSelection(
          matches,
          current,
          selections.map { (start, end) -> EditorCaret(offset = end, selectionStart = start) },
          7,
        )
        .onEach { assertEquals(frame(7), it.style) }
        .map { it.start }
    assertEquals(listOf(0, 20), framed(1, 0 to 30))
    assertEquals(listOf(10), framed(-1, 12 to 14))
    assertEquals(emptyList(), framed(-1, 13 to 20), "only touched")
    assertEquals(listOf(0, 20), framed(-1, 1 to 2, 19 to 21))
    assertEquals(emptyList(), framed(-1, 11 to 11), "no selection")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1133
   *
   * `EditorPainter.getBorderShape`: 1 dp thick inside the line's height, with only the outer
   * corners cut.
   */
  @Test
  fun aRoundedFrameHasItsOuterCornersCut() =
    showUi(
      40,
      20,
      {
        Canvas(Modifier.size(40.dp, 20.dp)) {
          drawRect(Color.Black)
          drawBorder(Color.White, 0f, size.width, size.height, 4f, corner = 4f)
        }
      },
    ) {
      val pixels = onRoot().captureToImage().toPixelMap()
      assertNotEquals(Color.White, pixels[0, 0])
      assertEquals(Color.White, pixels[3, 3])
      assertEquals(Color.White, pixels[0, 10])
      assertEquals(Color.Black, pixels[4, 4])
    }
}
