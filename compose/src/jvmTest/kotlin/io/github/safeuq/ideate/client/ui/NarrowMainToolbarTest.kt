package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.width
import io.github.safeuq.ideate.client.session.ConnectionWidgetLook
import io.github.safeuq.ideate.client.session.RunSelector
import io.github.safeuq.ideate.client.session.RunToolbarButton
import io.github.safeuq.ideate.client.testing.assertScreenshot
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.TooltipHover
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val LONG_NAME = "a-longer-name"

/** The main toolbar with too little room (`CompressingLayoutStrategy`). */
@OptIn(ExperimentalTestApi::class)
class NarrowMainToolbarTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/916
   *
   * The names get shorter; Run, More and the magnifier keep their size and stay in the window.
   */
  @Test
  fun iconsKeepTheirSize() {
    for (width in listOf(1000, 393, 360, 330)) toolbar(width, LONG_NAME.repeat(5)) {
      for (button in listOf("Run", "Debug", "More", "Search Everywhere")) {
        val bounds = onNodeWithContentDescription(button).getUnclippedBoundsInRoot()
        val expected =
          if (button == "Search Everywhere") Islands.toolbarButton else Islands.runButtonWidth
        assertEquals(expected, bounds.width, "$button at $width")
        assertTrue(bounds.right <= width.dp, "$button at $width ends at ${bounds.right}")
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/916
   *
   * The stored picture is of the row before this change.
   */
  @Test
  fun aWideWindowLooksAsBefore() =
    toolbar(800, LONG_NAME) { assertScreenshot("main-toolbar-wide", maxDifferent = 0.0) }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/916
   *
   * Only a cut name has a tooltip with all of it.
   */
  @Test
  fun aCutNameShowsInATooltip() {
    for (width in listOf(1000, 360)) toolbar(width, LONG_NAME) {
      mainClock.autoAdvance = false
      onNodeWithText(LONG_NAME, useUnmergedTree = true).performMouseInput { moveTo(center) }
      mainClock.advanceTimeBy(1500)
      onAllNodesWithText(LONG_NAME, useUnmergedTree = true)
        .assertCountEquals(if (width == 360) 2 else 1)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/916
   *
   * When the window gets narrow and a name goes, its place is empty before the row hears that there
   * is no text to shorten any more.
   */
  @Test
  fun aNameThatIsAlreadyGoneLeavesTheRowStanding() =
    showUi(
      60,
      40,
      {
        val measurer = rememberTextMeasurer()
        CompressingRow(Modifier.size(60.dp, 40.dp)) {
          Box(Modifier.compressible(measurer, LONG_NAME, TextStyle.Default))
          Box(Modifier.size(100.dp, 20.dp).testTag("button"))
        }
      },
    ) {
      onNodeWithTag("button").assertExists()
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/916
   *
   * While nothing runs, Stop's empty place goes before the names get illegible.
   */
  @Test
  fun theEmptySlotGoesBeforeTheNames() {
    val run = RunToolbarButton("Run", "Run", null, "expui/run/run.svg", true)
    val slot = RunToolbarButton("InactiveStopActionPlaceholder", null, null, null, false)
    fun widthOfName(width: Int, buttons: List<RunToolbarButton>): Dp {
      var name = 0.dp
      toolbar(width, LONG_NAME, buttons) {
        name = onNodeWithText(LONG_NAME, useUnmergedTree = true).getUnclippedBoundsInRoot().width
      }
      return name
    }
    assertEquals(widthOfName(250, listOf(run)), widthOfName(250, listOf(run, slot)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1162
   *
   * No sliver of a letter beside an icon; without an icon the letters that fit stay.
   */
  @Test
  fun aNameWithoutRoomForALetterLeavesItsIcon() {
    fun isDrawn(width: Int, hasIcon: Boolean): Boolean {
      var colors = 0
      showUi(
        60,
        40,
        {
          Row(Modifier.width(width.dp).background(Color.Black).testTag("row")) {
            CompressibleText(
              LONG_NAME,
              TextStyle(color = Color.White),
              remember { TooltipHover() },
              hasIcon,
            )
          }
        },
      ) {
        val pixels = onNodeWithTag("row").captureToImage().toPixelMap()
        colors = pixels.buffer.toSet().size
        onNodeWithText(LONG_NAME).assertExists()
      }
      return colors > 1
    }
    assertEquals(false, isDrawn(9, hasIcon = true))
    assertEquals(true, isDrawn(9, hasIcon = false))
    assertEquals(true, isDrawn(50, hasIcon = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1162
   *
   * The mouse over the button's icon shows the name that isn't drawn.
   */
  @Test
  fun theIconOfANameThatIsGoneHasItsTooltip() =
    toolbar(250, LONG_NAME) {
      mainClock.autoAdvance = false
      val name = onNodeWithText(LONG_NAME, useUnmergedTree = true).getUnclippedBoundsInRoot()
      assertTrue(name.width < 12.dp, "${name.width}")
      onNodeWithText(LONG_NAME).performMouseInput { moveTo(Offset(12f, centerY)) }
      mainClock.advanceTimeBy(1500)
      onAllNodesWithText(LONG_NAME, useUnmergedTree = true).assertCountEquals(2)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1097
   *
   * The gear takes no room from the others: it goes before a name gets shorter.
   */
  @Test
  fun theGearGoesBeforeANameGetsShorter() {
    var narrowest = Int.MAX_VALUE
    for (width in 800 downTo 330 step 10) {
      var hasGear = false
      val places =
        listOf(true, false).map { withGear ->
          lateinit var bounds: List<DpRect>
          toolbar(width, LONG_NAME, withGear = withGear) {
            val gear = onAllNodesWithContentDescription("IDE and Project Settings")
            // One without room is composed but has no place.
            if (withGear && gear.onFirst().getUnclippedBoundsInRoot().width.isSpecified) {
              hasGear = true
              assertEquals(Islands.toolbarButton, gear.onFirst().getUnclippedBoundsInRoot().width)
              assertTrue(gear.onFirst().getUnclippedBoundsInRoot().right <= width.dp)
            }
            bounds =
              listOf(
                onNodeWithText(LONG_NAME, useUnmergedTree = true).getUnclippedBoundsInRoot(),
                onNodeWithText("Current File", useUnmergedTree = true).getUnclippedBoundsInRoot(),
                onNodeWithContentDescription("Search Everywhere").getUnclippedBoundsInRoot(),
              )
          }
          bounds
        }
      assertEquals(places[1].map { it.width }, places[0].map { it.width }, "at $width")
      if (hasGear) {
        assertEquals(narrowest, if (narrowest == Int.MAX_VALUE) narrowest else width + 10)
        narrowest = width
      } else assertEquals(places[1], places[0], "at $width")
    }
    assertTrue(narrowest in 340..700, "the gear is there down to $narrowest")
  }

  private fun toolbar(
    width: Int,
    name: String,
    buttons: List<RunToolbarButton> =
      listOf("Run", "Debug", "More").map {
        RunToolbarButton(it, it, null, "expui/run/run.svg", true)
      },
    file: FilenameWidgetLook? = null,
    withGear: Boolean = false,
    check: ComposeUiTest.() -> Unit,
  ) =
    showUi(
      width,
      60,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          MainToolbar(
            name,
            null,
            true,
            connection = ConnectionWidgetLook(null, "127.0.0.1"),
            runSelector = RunSelector("Current File"),
            runButtons = buttons,
            onSearch = {},
            settings = if (withGear) ({ emptyList() }) else null,
            file = file,
          )
        }
      },
      check,
    )

  /** Bug: https://github.com/safeuq/ideate-editor/issues/916 */
  @Test
  fun theWidestShrinksFirst() {
    assertEquals(
      listOf(100, 30, 60),
      compressedWidths(200, listOf(100, 30, 60), listOf(40, 30, 40)),
    )
    assertEquals(listOf(70, 30, 60), compressedWidths(160, listOf(100, 30, 60), listOf(40, 30, 40)))
    assertEquals(listOf(50, 30, 50), compressedWidths(130, listOf(100, 30, 60), listOf(40, 30, 40)))
    assertEquals(listOf(40, 30, 40), compressedWidths(90, listOf(100, 30, 60), listOf(40, 30, 40)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1019
   *
   * The open file stands in the middle of a wide toolbar. On a narrow one the names are cut, the
   * widest first, and every button stays whole and inside the window.
   */
  @Test
  fun theOpenFileLeavesTheButtonsInTheWindow() {
    val file =
      FilenameWidgetLook("Second.java", "expui/fileTypes/java.svg", null, { emptyList() }, {})
    toolbar(1000, "project", file = file) {
      val button = onNodeWithText("Second.java").getUnclippedBoundsInRoot()
      // The row has 6 dp at its right end and the islands' gap at its left one.
      assertEquals(500f, (button.left + button.right).value / 2, 3f)
    }
    for (width in listOf(393, 360)) toolbar(width, LONG_NAME, file = file) {
      for (button in listOf("Run", "Debug", "More", "Search Everywhere")) {
        val bounds = onNodeWithContentDescription(button).getUnclippedBoundsInRoot()
        val expected =
          if (button == "Search Everywhere") Islands.toolbarButton else Islands.runButtonWidth
        assertEquals(expected, bounds.width, "$button at $width")
        assertTrue(bounds.right <= width.dp, "$button at $width ends at ${bounds.right}")
      }
      val names = listOf(LONG_NAME, "Second.java", "Current File")
      val buttons = names.map { onNodeWithText(it).getUnclippedBoundsInRoot() }
      // The file's button keeps its icon and its arrow, and none covers the next one.
      assertTrue(buttons[1].width >= 40.dp, "${buttons[1].width} at $width")
      buttons.zipWithNext { left, right -> assertTrue(left.right <= right.left, "at $width") }
    }
  }
}
