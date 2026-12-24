package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.terminal.TerminalPort
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The bar with the ports a terminal's programs listen on (`PortForwardingWidget`).
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/493
 */
@OptIn(ExperimentalTestApi::class)
class TerminalPortsBarTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(emptyMap()),
      emptyMap(),
    )
  private val calls = mutableListOf<String>()

  private fun bar(ports: List<TerminalPort>, check: ComposeUiTest.() -> Unit) =
    showUi(
      600,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Column {
            TerminalPortsBar(ports, scheme, { port, _ -> calls += "forward $port" }) {
              calls += "stop $it"
            }
            Box(Modifier.testTag("terminal").size(100.dp).focusable())
          }
        }
      },
      check,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/493
   *
   * A port's menu forwards that port or stops it, by the port's number on the backend. The focus
   * stays in the terminal, whose tool window looked inactive after a click in the bar.
   */
  @Test
  fun theMenusForwardAndStopAPort() =
    bar(listOf(TerminalPort(8080), TerminalPort(9000, localPort = 9001))) {
      onNodeWithTag("terminal").requestFocus()
      onNodeWithText("8080").performClick()
      onNodeWithTag("terminal").assertIsFocused()
      onNodeWithText("Forward Port").performClick()
      onNodeWithText("9001").performClick()
      onNodeWithText("Stop Forwarding").performClick()
      waitForIdle()
      assertEquals(listOf("forward 8080", "stop 9000"), calls)
    }
}
