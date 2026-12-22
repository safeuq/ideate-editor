package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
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
import kotlin.test.assertTrue

/**
 * Clicks on a link while the program asks for mouse reports, as IntelliJ's terminal orders its
 * listeners: the link handler first (`EditorTextDecorationApplierImpl` with
 * `consumeOnlyOnCtrlClick`), then `TerminalMouseEventsHandlerImpl`.
 */
@OptIn(ExperimentalTestApi::class)
class TerminalLinkReportingTest {
  private val path = "src/Main.java:3"

  private class Clicked(val followed: List<Long>, val reported: Int)

  private fun click(link: TerminalHyperlink, cmd: Boolean): Clicked {
    val followed = mutableListOf<Long>()
    var reported = 0
    val actions =
      TerminalActions(
        { _, _ -> },
        {},
        {},
        {},
        {},
        { followed += it },
        mouseReport = { _, _, _, _ ->
          reported++
          true
        },
      )
    val tab =
      TerminalTabState(
        "SessionId#1",
        "Local",
        TerminalScreen(
          listOf(TerminalScreenLine(listOf(TerminalRun(0, path.length, path)), false)),
          40,
          1,
          TerminalCursor(0, 0, false, TerminalCursorShape.BLOCK, false),
          false,
        ),
        listOf(link),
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
      waitForIdle()
      val modifier = if (IS_MAC) Key.MetaLeft else Key.CtrlLeft
      if (cmd) onRoot().performKeyInput { keyDown(modifier) }
      // The link on the first row, below the top inset and right of the left one.
      onRoot().performMouseInput { moveTo(Offset(40f, 12f)) }
      waitForIdle()
      reported = 0
      onRoot().performMouseInput { click(Offset(40f, 12f)) }
      waitForIdle()
      if (cmd) onRoot().performKeyInput { keyUp(modifier) }
    }
    return Clicked(followed, reported)
  }

  private val visibleLink = TerminalHyperlink(7, 0, path.length.toLong(), null, null, null)
  private val invisibleLink = visibleLink.copy(invisible = true)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A Cmd-click on a link is the link's (`consumeIfCtrlClickGuaranteesFollow`): it is followed and
   * the program gets neither the press nor the release.
   */
  @Test
  fun aCmdClickOnALinkGoesToTheLinkOnly() {
    val clicked = click(invisibleLink, cmd = true)
    assertEquals(listOf(7L), clicked.followed)
    assertEquals(0, clicked.reported, "reports sent")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A plain click on a visible link follows it and still reaches the program: IntelliJ's link
   * handler follows it without consuming the event.
   */
  @Test
  fun aPlainClickOnAVisibleLinkIsFollowedAndReported() {
    val clicked = click(visibleLink, cmd = false)
    assertEquals(listOf(7L), clicked.followed)
    assertTrue(clicked.reported >= 2, "reports sent: ${clicked.reported}")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A plain click on an invisible link only shows the hint in IntelliJ; the program gets it.
   */
  @Test
  fun aPlainClickOnAnInvisibleLinkGoesToTheProgram() {
    val clicked = click(invisibleLink, cmd = false)
    assertEquals(emptyList(), clicked.followed)
    assertTrue(clicked.reported >= 2, "reports sent: ${clicked.reported}")
  }
}
