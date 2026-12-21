package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TerminalOptions
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.terminal.TerminalCursor
import io.github.safeuq.ideate.client.session.terminal.TerminalCursorShape
import io.github.safeuq.ideate.client.session.terminal.TerminalKeyInput
import io.github.safeuq.ideate.client.session.terminal.TerminalScreen
import io.github.safeuq.ideate.client.session.terminal.TerminalScreenLine
import io.github.safeuq.ideate.client.session.terminal.TerminalTabState
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.LocalBeep
import io.github.safeuq.ideate.client.ui.theme.terminalOptions
import kotlin.test.Test
import kotlin.test.assertEquals

class TerminalBellTest {
  private fun tab(bells: Int) =
    TerminalTabState(
      "SessionId#1",
      "Local",
      TerminalScreen(
        listOf(TerminalScreenLine(emptyList(), false)),
        10,
        1,
        TerminalCursor(0, 0, false, TerminalCursorShape.BLOCK, false),
        false,
      ),
      bells = bells,
    )

  private fun beepsFor(options: TerminalOptions): Int {
    val saved = terminalOptions
    terminalOptions = options
    var beeps = 0
    var shown by mutableStateOf(tab(3))
    try {
      showUi(
        200,
        60,
        content = {
          CompositionLocalProvider(LocalBeep provides { beeps++ }) {
            TerminalView(
              shown,
              EditorScheme(
                "Test",
                listOf(
                  mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000)),
                ),
                emptyList(),
                emptyMap(),
              ),
              TerminalKeyInput({}, { _, _ -> }),
              TerminalActions({ _, _ -> }, {}, {}, {}, {}, {}),
              TerminalFocus(),
            )
          }
        },
      ) {
        assertEquals(0, beeps, "a tab shown with 3 old bells rang")
        shown = tab(4)
        waitForIdle()
      }
    } finally {
      terminalOptions = saved
    }
    return beeps
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A BEL beeps once, as `TerminalSessionController` beeps on `TerminalBeepEvent`; bells from
   * before the tab was shown don't ring.
   */
  @Test
  fun aBellBeepsOnce() {
    assertEquals(1, beepsFor(TerminalOptions()))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * With "Audible bell" off (`mySoundBell` false) a BEL is silent.
   */
  @Test
  fun aBellIsSilentWithAudibleBellOff() {
    assertEquals(0, beepsFor(TerminalOptions(audibleBell = false)))
  }
}
