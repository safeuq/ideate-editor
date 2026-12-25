package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.terminal.TerminalCursor
import io.github.safeuq.ideate.client.session.terminal.TerminalCursorShape
import io.github.safeuq.ideate.client.session.terminal.TerminalKeyInput
import io.github.safeuq.ideate.client.session.terminal.TerminalRun
import io.github.safeuq.ideate.client.session.terminal.TerminalScreen
import io.github.safeuq.ideate.client.session.terminal.TerminalScreenLine
import io.github.safeuq.ideate.client.session.terminal.TerminalTabState
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TerminalPlaceTest {
  private fun tab(lines: Int) =
    TerminalTabState(
      "SessionId#1",
      "Local",
      TerminalScreen(
        List(lines) { TerminalScreenLine(listOf(TerminalRun(0, 4, "line")), false) },
        40,
        lines,
        TerminalCursor(0, 0, false, TerminalCursorShape.BLOCK, false),
        false,
      ),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/764
   *
   * A terminal scrolled up shows the same lines when its tab comes back, here or in another part of
   * the editor, also after more output.
   */
  @Test
  fun aTerminalComesBackWhereItWas() {
    var shown by mutableStateOf<TerminalTabState?>(tab(100))
    var hovered: Long? = null
    val place = TerminalPlace()
    val at = Offset(20f, 100f)
    val scheme =
      EditorScheme(
        "Test",
        listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
        emptyList(),
        emptyMap(),
      )
    val actions = TerminalActions({ _, _ -> }, {}, {}, {}, {}, {}, hoverLine = { hovered = it })
    showUi(
      400,
      300,
      content = {
        shown?.let {
          TerminalView(
            it,
            scheme,
            TerminalKeyInput({}, { _, _ -> }),
            actions,
            TerminalFocus(),
            place = place,
          )
        }
      },
    ) {
      fun lineUnderPointer(): Long {
        hovered = null
        onRoot().performMouseInput { moveTo(Offset(20f, 10f)) }
        onRoot().performMouseInput { moveTo(at) }
        waitForIdle()
        return assertNotNull(hovered)
      }
      val atTheEnd = lineUnderPointer()
      onRoot().performMouseInput { scroll(-10f) }
      waitForIdle()
      val scrolledTo = lineUnderPointer()
      assertTrue(scrolledTo < atTheEnd, "$scrolledTo, at the end $atTheEnd")

      shown = null
      waitForIdle()
      shown = tab(130)
      waitForIdle()
      assertEquals(scrolledTo, lineUnderPointer())
    }
  }
}
