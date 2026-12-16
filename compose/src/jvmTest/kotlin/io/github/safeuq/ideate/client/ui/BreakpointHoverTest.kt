package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/321
 *
 * The pointer over the line number of a line that takes a breakpoint shows JetBrains Client's ghost
 * breakpoint (BreakpointPromoterEditorListener) and, after the tooltip delay, the "Add Breakpoint"
 * tooltip; over a line that takes none, nothing.
 */
class BreakpointHoverTest {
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

  private fun hoverSecondLineNumber(takes: Boolean, tooltips: Int) {
    val asked = mutableListOf<Int>()
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { _, _ -> },
        undo = {},
        redo = {},
        lookupKey = {},
        lineTakesBreakpoint = { line, answer ->
          asked += line
          answer(takes)
        },
      )
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(file, scheme, actions, Modifier.size(300.dp, 200.dp).testTag("editor"))
        }
      },
    ) {
      onNodeWithTag("editor").performMouseInput {
        // Line 2's number: the numbers column is 8..22 dp from the left, a line about 21 dp high.
        moveTo(Offset(15.dp.toPx(), 32.dp.toPx()))
      }
      mainClock.advanceTimeBy(2_000)
      assertEquals(listOf(1), asked)
      onAllNodesWithText("Add Breakpoint").assertCountEquals(tooltips)
    }
  }

  @Test fun aLineThatTakesABreakpointShowsTheAddTooltip() = hoverSecondLineNumber(true, 1)

  @Test fun aLineThatTakesNoBreakpointShowsNothing() = hoverSecondLineNumber(false, 0)
}
