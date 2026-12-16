package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.theme.Islands
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/456
 *
 * A focused toolbar `ActionButton` is in its SELECTED state (`ActionButton.getPopState`), which
 * `ActionButtonLook.getStateBackground` fills with `ActionButton.hoverBackground`: no ring. A text
 * field's extension button (`TextFieldWithPopupHandlerUI.IconButton`, measured on Settings |
 * Terminal's Start directory) draws a 1 px `Component.focusColor` rounded rect and no press fill.
 */
class IconButtonFocusTest {
  private val ground = Color(0xFF191A1C)

  private fun showButton(inField: Boolean, check: ComposeUiTest.() -> Unit) =
    showUi(
      60,
      60,
      {
        Box(Modifier.background(ground).padding(10.dp)) {
          IconButton("expui/general/show.svg", "Show", {}, focusable = true, inField = inField)
        }
      },
      check,
    )

  /** The pixel [x] dp into the button (which starts 10 dp in), at its middle row. */
  private fun ComposeUiTest.pixel(x: Float): Color {
    val pixels = onRoot().captureToImage().toPixelMap()
    return pixels[((10 + x) * density.density).toInt(), ((10 + 11) * density.density).toInt()]
  }

  private fun assertNear(expected: Color, actual: Color) =
    assertTrue(
      abs(expected.red - actual.red) < 0.02f &&
        abs(expected.green - actual.green) < 0.02f &&
        abs(expected.blue - actual.blue) < 0.02f,
      "expected $expected, was $actual",
    )

  @Test
  fun aFocusedToolbarButtonFillsWithTheHoverBackground() =
    showButton(inField = false) {
      onNodeWithContentDescription("Show").requestFocus()
      waitForIdle()
      assertNear(Islands.color("ActionButton.hoverBackground").compositeOver(ground), pixel(0.5f))
      assertNear(Islands.color("ActionButton.hoverBackground").compositeOver(ground), pixel(2.5f))
    }

  @Test
  fun aFocusedFieldButtonDrawsAOnePixelRing() =
    showButton(inField = true) {
      onNodeWithContentDescription("Show").requestFocus()
      waitForIdle()
      assertNear(Islands.focusBorder.compositeOver(ground), pixel(0.5f))
      assertNear(ground, pixel(1.5f))
    }

  @Test
  fun aPressedFieldButtonOnlyShowsTheHover() =
    showButton(inField = true) {
      onNodeWithContentDescription("Show").performMouseInput {
        moveTo(Offset(11.dp.toPx(), 11.dp.toPx()))
        press()
      }
      waitForIdle()
      assertNear(Islands.color("ActionButton.hoverBackground").compositeOver(ground), pixel(2.5f))
    }
}
