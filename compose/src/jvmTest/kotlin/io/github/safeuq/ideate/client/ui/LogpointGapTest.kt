package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.BreakpointClick
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.LineBreakpoint
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonPrimitive

/**
 * A logpoint whose box shows gets a block inlay above its line, as JetBrains Client's
 * `XLogpointEditor`: the "Log:" box plus 8 high, with the breakpoint's icon centred on it in the
 * gutter.
 */
@OptIn(ExperimentalTestApi::class)
class LogpointGapTest {
  private val file =
    EditorFile(
      "/Main.java",
      "class Main {\n  int a;\n}\n",
      emptyList(),
      emptyList(),
      editable = true,
    )
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(emptyMap()),
      emptyMap(),
    )
  private val logpoint =
    LineBreakpoint(
      JsonPrimitive("b2"),
      "/Main.java",
      1,
      enabled = true,
      temporary = false,
      suspendPolicy = "NONE",
      logMessage = true,
      typeId = """{"id":"java-line"}""",
      supportsInterLinePlacement = true,
    )

  private fun withLogpoint(
    moved: MutableList<Int> = mutableListOf(),
    saved: MutableList<Pair<String, String>> = mutableListOf(),
    clicks: MutableList<BreakpointClick> = mutableListOf(),
    typed: MutableList<Char> = mutableListOf(),
    check: ComposeUiTest.() -> Unit,
  ) {
    val actions =
      EditorActions(
        type = { typed += it },
        key = {},
        moveCaret = { offset, _ -> moved += offset },
        undo = {},
        redo = {},
        breakpointClick = { clicks += it },
        saveLogpointExpression = { key, text -> saved += key to text },
      )
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            actions,
            Modifier.size(300.dp, 200.dp).testTag("editor"),
            breakpoints = listOf(logpoint),
            logpointBoxes = setOf(logpoint.id.toString()),
          )
        }
      },
      check,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/460
   *
   * The logpoint's icon sits in the gutter centred on the gap above its line, not on the line.
   */
  @Test
  fun theIconIsCentredOnTheGapAboveTheLine() = withLogpoint {
    val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
    // The no-suspend icon's red ring: the red pixels in the line numbers column.
    val red =
      (0 until (30 * density.density).toInt())
        .flatMap { x -> (0 until pixels.height).map { y -> y to pixels[x, y] } }
        .filter { (_, color) -> color.red - color.blue > 0.3f }
        .map { (y, _) -> y / density.density }
    val centre = (red.min() + red.max()) / 2
    // Line 1 ends at about 21; the gap is about 21 + 40 high, so its centre is near 51.5.
    assertEquals(51.5f, centre, 2.5f, "red from ${red.min()} to ${red.max()}")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/460
   *
   * A click below the gap lands on the logpoint's line: the gap pushes it down.
   */
  @Test
  fun aClickBelowTheGapLandsOnTheLogpointsLine() {
    val moved = mutableListOf<Int>()
    withLogpoint(moved) {
      onNodeWithTag("editor").performMouseInput { click(Offset(60.dp.toPx(), 92.dp.toPx())) }
      waitForIdle()
      // "  int a;" runs from offset 13 to 21.
      assertEquals(true, moved.isNotEmpty() && moved.last() in 13..21, "moved to $moved")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/450
   *
   * The gap holds the "Log:" box: caption, placeholder, and the box starts at the line's first
   * non-space character (`XLogpointInlayLayoutManager.getXOffsetPosition`).
   */
  @Test
  fun theGapHoldsTheLogBoxAtTheLinesIndent() = withLogpoint {
    onNodeWithText("Log:").assertExists()
    onNodeWithText("Enter expression to log").assertExists()
    val box = onNodeWithTag("logpointBox").getBoundsInRoot()
    val line = onNodeWithTag("editor").getBoundsInRoot()
    // Line 1 is "  int a;": two spaces in, right of the gutter.
    val textLeft = box.left - line.left
    assertEquals(true, textLeft.value > 20f, "box at $textLeft")
    // The box's measured height is the layout's: the field's line plus the fixed parts.
    val field = onNodeWithTag("logpointField").getBoundsInRoot()
    val fieldHeight = (field.bottom - field.top).value.roundToInt()
    assertEquals(
      LogpointBoxLayout.boxHeight(fieldHeight).toFloat(),
      (box.bottom - box.top).value,
      0.5f,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/450
   *
   * The gap is the box's own height plus 8 (`XLogpointInlayLayoutManager.preferredLayoutSize`), at
   * any editor line height: 62 at 22 and 64 at 24, as measured in JetBrains Client.
   */
  @Test
  fun theGapIsTheBoxPlus8AtEveryLineHeight() {
    assertEquals(62, LogpointBoxLayout.inlayHeight(22, 1f))
    assertEquals(64, LogpointBoxLayout.inlayHeight(24, 1f))
    assertEquals(54, LogpointBoxLayout.boxHeight(22))
    assertEquals(56, LogpointBoxLayout.boxHeight(24))
    assertEquals(11, LogpointBoxLayout.labelX)
    assertEquals(1, LogpointBoxLayout.labelY)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/450
   *
   * A click in the gap belongs to the box's panel: the caret stays.
   */
  @Test
  fun aClickInTheGapMovesNoCaret() {
    val moved = mutableListOf<Int>()
    withLogpoint(moved) {
      onNodeWithTag("editor").performMouseInput { click(Offset(250.dp.toPx(), 24.dp.toPx())) }
      waitForIdle()
      assertEquals(emptyList(), moved)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/450
   *
   * Typing in the box saves the text (`setupSaveTypedExpressionEvery(500)`).
   */
  @Test
  fun typingInTheBoxSavesTheExpression() {
    val saved = mutableListOf<Pair<String, String>>()
    withLogpoint(saved = saved) {
      onNodeWithTag("logpointField").performClick()
      onNodeWithTag("logpointField").performTextInput("total")
      mainClock.advanceTimeBy(600)
      waitForIdle()
      assertEquals(listOf(logpoint.id.toString() to "total"), saved)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/450
   *
   * Keys typed in the box go to the box only: the editor around it (whose key handler sees them
   * first) types nothing into the document.
   */
  @Test
  fun keysInTheBoxDoNotReachTheDocument() {
    val typed = mutableListOf<Char>()
    withLogpoint(typed = typed) {
      onNodeWithTag("logpointField").performClick()
      onNodeWithTag("logpointField").performKeyInput { pressKey(Key.A) }
      waitForIdle()
      assertEquals(emptyList(), typed)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/450
   *
   * Esc in a box nothing was typed into removes the breakpoint (`shouldRemoveLogpointOnEscape`);
   * after typing it keeps it.
   */
  @Test
  fun escapeInAnUntouchedBoxRemovesTheLogpoint() {
    val clicks = mutableListOf<BreakpointClick>()
    withLogpoint(clicks = clicks) {
      onNodeWithTag("logpointField").performClick()
      onNodeWithTag("logpointField").performKeyInput { pressKey(Key.Escape) }
      waitForIdle()
      assertEquals(listOf<BreakpointClick>(BreakpointClick.Remove(logpoint)), clicks)
    }
    clicks.clear()
    withLogpoint(clicks = clicks) {
      onNodeWithTag("logpointField").performClick()
      onNodeWithTag("logpointField").performTextInput("i")
      onNodeWithTag("logpointField").performKeyInput { pressKey(Key.Escape) }
      waitForIdle()
      assertEquals(emptyList(), clicks)
    }
  }
}
