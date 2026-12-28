package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.terminal.TerminalCursor
import io.github.safeuq.ideate.client.session.terminal.TerminalCursorShape
import io.github.safeuq.ideate.client.session.terminal.TerminalHyperlink
import io.github.safeuq.ideate.client.session.terminal.TerminalKeyInput
import io.github.safeuq.ideate.client.session.terminal.TerminalRun
import io.github.safeuq.ideate.client.session.terminal.TerminalScreen
import io.github.safeuq.ideate.client.session.terminal.TerminalScreenLine
import io.github.safeuq.ideate.client.session.terminal.TerminalTabState
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * The view's pointer handlers run as long as the tab is shown; they must see the tab's latest
 * screen and links, not the ones from when they started.
 */
class TerminalPointerStateTest {
  private val path = "src/Main.java:3"

  private fun tab(lines: Int, links: List<TerminalHyperlink> = emptyList()) =
    TerminalTabState(
      "SessionId#1",
      "Local",
      TerminalScreen(
        List(lines) { TerminalScreenLine(listOf(TerminalRun(0, path.length, path)), false) },
        40,
        lines,
        TerminalCursor(0, 0, false, TerminalCursorShape.BLOCK, false),
        false,
      ),
      links,
    )

  @Composable
  private fun terminal(
    tab: TerminalTabState,
    actions: TerminalActions,
    takesFocus: Boolean = true,
  ) =
    TerminalView(
      tab,
      EditorScheme(
        "Test",
        listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
        emptyList(),
        emptyMap(),
      ),
      TerminalKeyInput({}, { _, _ -> }),
      actions,
      TerminalFocus(),
      takesFocus = takesFocus,
    )

  private fun showTab(
    first: TerminalTabState,
    actions: TerminalActions,
    check: (show: (TerminalTabState) -> Unit, input: (Offset) -> Unit) -> Unit,
  ) {
    var shown by mutableStateOf(first)
    showUi(
      400,
      300,
      content = {
        terminal(shown, actions)
      },
    ) {
      // Pointer handlers start at their first event; this one starts them before the state changes,
      // as the pointer over a tab does while it waits for output.
      onRoot().performMouseInput { moveTo(Offset(300f, 250f)) }
      waitForIdle()
      check(
        { tab ->
          shown = tab
          waitForIdle()
        },
        { position ->
          onRoot().performMouseInput { moveTo(position) }
          waitForIdle()
        },
      )
      // The first row's link, below the top inset and right of the left one.
      onRoot().performMouseInput { click(Offset(40f, 12f)) }
      waitForIdle()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/500
   *
   * A link that arrives after the tab was shown is followed on a click. The hovered line's links
   * come from the backend only after the pointer is over it, so a click handler holding the links
   * it started with never finds them.
   */
  @Test
  fun aLinkThatArrivesLaterIsFollowed() {
    val followed = mutableListOf<Long>()
    val actions = TerminalActions({ _, _ -> }, {}, {}, {}, {}, { followed += it })
    showTab(tab(1), actions) { show, _ ->
      show(tab(1, listOf(TerminalHyperlink(7, 0, path.length.toLong(), null, null, null))))
    }
    assertEquals(listOf(7L), followed)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/500
   *
   * The hovered line is found on the screen shown now: a row the output added after the tab was
   * shown is a line, not "no text".
   */
  @Test
  fun aRowAddedLaterIsAHoveredLine() {
    val hovered = mutableListOf<Long?>()
    val actions = TerminalActions({ _, _ -> }, {}, {}, {}, {}, {}, hoverLine = { hovered += it })
    showTab(tab(1), actions) { show, move ->
      show(tab(10))
      move(Offset(40f, 60f))
    }
    assertNotNull(hovered.firstOrNull { it != null && it > 0 }, "hovered lines: $hovered")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1125
   *
   * A right click gives the terminal the keyboard, as a left one.
   */
  @Test
  fun aRightClickFocusesTheTerminal() =
    showUi(
      400,
      300,
      content = { terminal(tab(1), TerminalActions({ _, _ -> }, {}, {}, {}, {}, {}), false) },
    ) {
      onAllNodes(isFocused()).assertCountEquals(0)
      onRoot().performMouseInput { rightClick(Offset(200f, 150f)) }
      waitForIdle()
      // The menu, and the terminal under it.
      onAllNodes(isFocused()).assertCountEquals(2)
    }
}
