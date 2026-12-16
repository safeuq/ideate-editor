package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.LineBreakpoint
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonPrimitive

/**
 * A logpoint (no suspend, logging on, a type that may sit between lines) gets a block inlay above
 * its line, as JetBrains Client's `XLogpointEditor`: the line height plus 40 high, with the
 * breakpoint's icon centred on it in the gutter.
 */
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
    check: ComposeUiTest.() -> Unit,
  ) {
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { offset, _ -> moved += offset },
        undo = {},
        redo = {},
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
}
