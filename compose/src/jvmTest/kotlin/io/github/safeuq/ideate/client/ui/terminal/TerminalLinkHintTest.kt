package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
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
import io.github.safeuq.ideate.client.ui.IS_MAC
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The "Open ⌘Click" hint on a plain click on an invisible link (`InvisibleHyperlinkHintManager`)
 * and the URI tooltip over an OSC 8 link (`installOsc8HyperlinksProcessing`).
 */
@OptIn(ExperimentalTestApi::class)
class TerminalLinkHintTest {
  private val text = "src/Main.java:3"
  private val linkAt = Offset(40f, 12f)
  private val hintText = "Open\u00A0" + (if (IS_MAC) "⌘" else "Ctrl+") + "Click"

  /** [link] from the backend, or the line's text as an OSC 8 link to [osc8Uri]. */
  private fun showTerminal(
    link: TerminalHyperlink?,
    osc8Uri: String? = null,
    check: ComposeUiTest.(List<Any>) -> Unit,
  ) {
    // The followed backend link ids and the opened OSC 8 file targets.
    val followed = mutableListOf<Any>()
    val actions =
      TerminalActions(
        { _, _ -> },
        {},
        {},
        {},
        {},
        { followed += it },
        openFile = { followed += it.path },
      )
    val tab =
      TerminalTabState(
        "SessionId#1",
        "Local",
        TerminalScreen(
          listOf(
            TerminalScreenLine(
              listOf(TerminalRun(0, text.length, text, linkUri = osc8Uri)),
              false,
            ),
          ),
          40,
          1,
          TerminalCursor(0, 0, false, TerminalCursorShape.BLOCK, false),
          false,
        ),
        listOfNotNull(link),
      )
    showUi(
      400,
      300,
      content = {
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
        )
      },
    ) {
      check(followed)
    }
  }

  private val invisibleLink =
    TerminalHyperlink(7, 0, text.length.toLong(), null, null, null, invisible = true)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A plain click on an invisible link shows "Open ⌘Click" after the multi-click delay
   * (`editor.invisible.hyperlink.popup.delay.ms`, 180), and "Open" follows the link and closes it.
   */
  @Test
  fun aPlainClickOnAnInvisibleLinkShowsTheOpenHint() =
    showTerminal(invisibleLink) { followed ->
      onRoot().performMouseInput { click(linkAt) }
      mainClock.advanceTimeBy(100)
      onAllNodesWithText(hintText).assertCountEquals(0)
      mainClock.advanceTimeBy(200)
      onAllNodesWithText(hintText).assertCountEquals(1)
      assertEquals(emptyList(), followed)
      onNodeWithText(hintText).performMouseInput { click(Offset(6f, centerY)) }
      waitForIdle()
      assertEquals(listOf<Any>(7L), followed)
      onAllNodesWithText(hintText).assertCountEquals(0)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * An OSC 8 link is invisible too: a plain click shows the hint, and on touch, where there is no
   * Cmd, its "Open" is the only way to the target. A `file:` target opens in the editor.
   */
  @Test
  fun theHintOpensAnOsc8FileTarget() =
    showTerminal(null, osc8Uri = "file:///p/Main.java") { followed ->
      onRoot().performMouseInput { click(linkAt) }
      mainClock.advanceTimeBy(300)
      onNodeWithText(hintText).performMouseInput { click(Offset(6f, centerY)) }
      waitForIdle()
      assertEquals(listOf<Any>("/p/Main.java"), followed)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A typed key closes the hint (`HintManager.HIDE_BY_ANY_KEY`: `LocalHintManager` hides it when an
   * action runs or the caret moves); a modifier alone, such as the Cmd of a Cmd-click, doesn't.
   */
  @Test
  fun aTypedKeyClosesTheOpenHint() =
    showTerminal(invisibleLink) { _ ->
      onRoot().performMouseInput { click(linkAt) }
      mainClock.advanceTimeBy(300)
      onAllNodesWithText(hintText).assertCountEquals(1)
      // The hint is a second root; keys go to the terminal's window.
      onAllNodes(isRoot()).onFirst().performKeyInput { pressKey(Key.ShiftLeft) }
      waitForIdle()
      onAllNodesWithText(hintText).assertCountEquals(1)
      onAllNodes(isRoot()).onFirst().performKeyInput { pressKey(Key.A) }
      waitForIdle()
      onAllNodesWithText(hintText).assertCountEquals(0)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Resting the pointer on an OSC 8 link shows its URI after `ide.tooltip.initialDelay` (1200 ms).
   */
  @Test
  fun hoveringAnOsc8LinkShowsItsUri() =
    showTerminal(null, osc8Uri = "https://example.com/docs") { _ ->
      onRoot().performMouseInput { moveTo(linkAt) }
      mainClock.advanceTimeBy(600)
      onAllNodesWithText("https://example.com/docs").assertCountEquals(0)
      mainClock.advanceTimeBy(1_000)
      onAllNodesWithText("https://example.com/docs").assertCountEquals(1)
      onAllNodes(isRoot()).onFirst().performMouseInput { moveTo(Offset(300f, 200f)) }
      waitForIdle()
      onAllNodesWithText("https://example.com/docs").assertCountEquals(0)
    }
}
