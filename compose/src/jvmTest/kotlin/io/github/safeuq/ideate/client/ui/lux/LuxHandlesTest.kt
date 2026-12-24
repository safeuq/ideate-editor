package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.jetbrains.rd.ide.model.LxPathShape
import com.jetbrains.rd.ide.model.LxRectShape
import com.jetbrains.rd.ide.model.LxRoundRectShape
import com.jetbrains.rd.ide.model.LxShape
import kotlin.test.Test
import kotlin.test.assertEquals

/** The numbers are what the backend painted for its merge window (docs/lux-protocol.md). */
class LuxHandlesTest {
  private val handles = LuxHandles()
  private val bar = Rect(322f, 464f, 510f, 478f)
  private val rounded = LxRoundRectShape(0.0, 0.0, 1.0, 1.0, 1.0, 1.0)
  private val rectangle = LxRectShape(0.0, 0.0, 1.0, 1.0)
  private val polygon = LxPathShape(0, emptyArray())

  private fun paint(shape: LxShape, place: Rect, alpha: Float = 1f, clip: Rect? = bar) =
    handles.filled(shape, place, clip, alpha)

  private fun thumbAt(x: Float) = Offset(x, 470f) in handles

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/780
   *
   * The text scrolls, so its bar is painted again with the thumb somewhere else.
   */
  @Test
  fun aThumbIsWhereItWasPaintedLast() {
    paint(rounded, Rect(324f, 467f, 420f, 474f), alpha = 0.55f)
    assertEquals(true to false, thumbAt(330f) to thumbAt(430f))
    paint(rectangle, bar)
    paint(rounded, Rect(360f, 467f, 456f, 474f), alpha = 0.55f)
    assertEquals(false to true, thumbAt(330f) to thumbAt(430f))
    paint(rectangle, Rect(400f, 467f, 410f, 469f))
    assertEquals(true, thumbAt(430f), "a mark painted over a part of it")
    paint(rectangle, bar)
    assertEquals(false, thumbAt(430f), "nothing left to scroll")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/780
   *
   * A Mac's thumb fades away after scrolling, over a text whose background isn't painted whole.
   */
  @Test
  fun aThumbThatFadedAwayIsNone() {
    paint(rounded, Rect(324f, 467f, 420f, 474f), alpha = 0.55f)
    paint(rounded, Rect(324f, 467f, 420f, 474f), alpha = 0f)
    assertEquals(false, thumbAt(330f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/780
   *
   * `DarculaSliderUI`'s thumb is a polygon; a thumb elsewhere is a see-through rectangle.
   */
  @Test
  fun aSlidersThumbAndASquareOneCount() {
    paint(polygon, Rect(330f, 460f, 345f, 480f), clip = Rect(322f, 455f, 510f, 485f))
    assertEquals(true, thumbAt(335f))
    paint(rectangle, Rect(600f, 464f, 700f, 478f), 0.28f, clip = Rect(600f, 464f, 900f, 478f))
    assertEquals(true to true, thumbAt(335f) to thumbAt(650f), "each in its own control")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/780
   *
   * Rows, line numbers' borders, the caret and buttons are no thumbs.
   */
  @Test
  fun whatScrollsIsNoThumb() {
    paint(rectangle, Rect(322f, 460f, 510f, 480f), alpha = 0.3f)
    paint(polygon, Rect(330f, 300f, 331f, 700f))
    paint(polygon, Rect(330f, 461f, 332f, 479f))
    paint(rounded, Rect(322f, 456f, 400f, 484f))
    assertEquals(false, thumbAt(331f))
  }
}
