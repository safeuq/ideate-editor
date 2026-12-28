package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.SWING_TOOLTIP_DELAY_MILLIS
import io.github.safeuq.ideate.client.ui.component.TooltipAlignment
import io.github.safeuq.ideate.client.ui.component.TooltipHover
import io.github.safeuq.ideate.client.ui.component.tooltipHover
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The tooltip of an editor tab: the file's path, below the point where the mouse came in.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/992
 */
@OptIn(ExperimentalTestApi::class)
class EditorTabTooltipTest {
  private val belowMouse = if (IS_MAC) 17f else 20f

  private fun tooltip(check: ComposeUiTest.() -> Unit) =
    showUi(
      400,
      200,
      {
        val hover = remember { TooltipHover() }
        Box(Modifier.fillMaxSize().testTag("tab").tooltipHover(hover)) {
          HelpTooltip(
            hover,
            AnnotatedString("path"),
            TooltipAlignment.CURSOR,
            SWING_TOOLTIP_DELAY_MILLIS,
          )
        }
      },
      check,
    )

  private fun ComposeUiTest.shown() = onAllNodesWithText("path").fetchSemanticsNodes()

  /** The box's top left; its text is 12 dp and 8 dp inside. */
  private fun ComposeUiTest.place() = shown().single().positionOnScreen - Offset(12f, 8f)

  private fun ComposeUiTest.moveTo(x: Float, y: Float) =
    onNodeWithTag("tab").performMouseInput { moveTo(Offset(x, y)) }

  @Test
  fun comesAfterHalfASecondWhereTheMouseCameIn() = tooltip {
    mainClock.autoAdvance = false
    moveTo(100f, 50f)
    mainClock.advanceTimeBy(300)
    moveTo(104f, 52f)
    assertEquals(0, shown().size)
    mainClock.advanceTimeBy(300)
    assertEquals(Offset(100f, 50f + belowMouse), place())
    mainClock.advanceTimeBy(10_100)
    assertEquals(0, shown().size)
  }

  @Test
  fun goesAboveTheMouseWhereItWouldCoverIt() = tooltip {
    moveTo(100f, 190f)
    mainClock.advanceTimeBy(600)
    val bottom = place().y + shown().single().size.height + 8 + 9
    assertEquals(185f, bottom)
  }

  @Test
  fun aFingerShowsNone() = tooltip {
    onNodeWithTag("tab").performTouchInput { down(center) }
    mainClock.advanceTimeBy(600)
    assertEquals(0, shown().size)
  }

  @Test
  fun saysPreviewTabInItalicsBeforeThePath() {
    val home = CLIENT_HOME
    assertEquals("~/demo/A.java", fileTooltipText("$home/demo/A.java", isPreview = false)?.text)
    val preview = checkNotNull(fileTooltipText("/work/A.java", isPreview = true))
    assertEquals("Preview Tab /work/A.java", preview.text)
    val italic = preview.spanStyles.single { it.item.fontStyle == FontStyle.Italic }
    assertEquals("Preview Tab ", preview.text.substring(italic.start, italic.end))
    assertNull(fileTooltipText("terminal", isPreview = false))
  }
}
