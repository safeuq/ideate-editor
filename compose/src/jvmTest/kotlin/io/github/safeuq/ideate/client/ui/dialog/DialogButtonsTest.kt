package io.github.safeuq.ideate.client.ui.dialog

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ExitAnswer
import io.github.safeuq.ideate.client.session.ExitQuestion
import io.github.safeuq.ideate.client.session.PasswordAccessAnswer
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.ExitQuestionDialog
import io.github.safeuq.ideate.client.ui.PasswordAccessDialog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The buttons of a dialog that is too narrow for them (docs/deviations.md D110). */
@OptIn(ExperimentalTestApi::class)
class DialogButtonsTest {
  private val exitQuestion =
    ExitQuestion(
      "DefaultGatewayExitMsg",
      "Stop the IDE Backend or Keep It Running",
      "You are about to close the JetBrains Client. Do you also want to stop the IDE backend or " +
        "keep it running on the host?",
      "Close and Stop",
      "Close and Keep Running",
      null,
    )
  private val arrow = "Show drop-down menu"

  private fun ComposeUiTest.isShown(text: String) =
    onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

  private fun ComposeUiTest.arrows() =
    onAllNodes(hasContentDescription(arrow)).fetchSemanticsNodes().size

  private fun ComposeUiTest.press(key: Key) {
    // With a list open its own layer has a focused node too, the last one.
    onAllNodes(isFocused()).onLast().performKeyInput { pressKey(key) }
    waitForIdle()
  }

  /** [labels] are in one row inside a window [width] wide, and nothing lies over another. */
  private fun ComposeUiTest.assertOneRow(width: Int, vararg labels: String) {
    val bounds = labels.map { boundsOfText(it) }.sortedBy { it.left }
    assertEquals(1, bounds.map { it.top }.toSet().size, "$bounds")
    assertTrue(bounds.first().left > 0.dp && bounds.last().right < width.dp, "$bounds")
    for ((one, next) in bounds.zipWithNext()) assertTrue(one.right < next.left, "$bounds")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   *
   * Both ways to allow share one button; "Always" is in its list and Deny stays a button.
   */
  @Test
  fun thePasswordQuestionKeepsOneRowOnAPhone() {
    for (width in listOf(360, 413)) {
      var answer: PasswordAccessAnswer? = null
      showUi(width, 700, { PasswordAccessDialog { answer = it } }) {
        assertOneRow(width, "Deny", "Allow for This Session")
        assertTrue(!isShown("Always Allow for This Backend"))
        onNodeWithContentDescription(arrow).performClick()
        waitForIdle()
        val option = boundsOfText("Always Allow for This Backend")
        assertTrue(option.top > boundsOfText("Deny").bottom, "$option")
        onNodeWithText("Always Allow for This Backend").performClick()
        waitForIdle()
        assertEquals(PasswordAccessAnswer.ALWAYS, answer)
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   *
   * Both ways to close share one button, Cancel stays, and the dialog's keys still work.
   */
  @Test
  fun theExitQuestionKeepsOneRowOnAPhone() {
    for (width in listOf(360, 413)) {
      val answers = mutableListOf<ExitAnswer>()
      showUi(
        width,
        700,
        { ExitQuestionDialog(exitQuestion) { given, _ -> answers += given } },
      ) {
        assertOneRow(width, "Cancel", "Close and Stop")
        assertTrue(!isShown("Close and Keep Running"))
        press(Key.DirectionDown)
        press(Key.Enter)
        press(Key.Enter)
        onNodeWithText("Cancel").performClick()
        assertEquals(listOf(ExitAnswer.SECONDARY, ExitAnswer.PRIMARY, ExitAnswer.CANCEL), answers)
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   *
   * Escape with the list open closes only the list; the button has the focus again, and the next
   * Escape cancels the dialog.
   */
  @Test
  fun escapeClosesTheListAndThenTheDialog() {
    val answers = mutableListOf<ExitAnswer>()
    showUi(360, 700, { ExitQuestionDialog(exitQuestion) { given, _ -> answers += given } }) {
      press(Key.DirectionDown)
      assertTrue(isShown("Close and Keep Running"))
      val list = onAllNodes(isFocused()).onLast().getBoundsInRoot()
      val option =
        onNodeWithText("Close and Keep Running", useUnmergedTree = true).getBoundsInRoot()
      assertTrue(list.right - option.right >= 16.dp, "$option in $list")
      press(Key.Escape)
      assertTrue(!isShown("Close and Keep Running"))
      assertEquals(emptyList(), answers)
      onNodeWithText("Close and Stop").assertIsFocused()
      press(Key.Escape)
      assertEquals(listOf(ExitAnswer.CANCEL), answers)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   *
   * An action that is no variant of another goes behind an arrow button of its own, directly left
   * of Cancel. Tab reaches it, and Enter, Space and Down open its list.
   */
  @Test
  fun anUnrelatedActionGoesBehindAnArrowLeftOfCancel() {
    var resets = 0
    showUi(
      360,
      700,
      {
        val cancel = DialogAction("Cancel", isCancel = true) {}
        MessageDialog(
          "Update Project",
          "Update the current branch?",
          MessageKind.QUESTION,
          listOf(
            DialogAction("OK") {},
            cancel,
            DialogAction("Reset to the Remote Branch") { resets++ },
          ),
          onCancel = {},
          focused = cancel,
        )
      },
    ) {
      assertOneRow(360, "Cancel", "OK")
      assertTrue(!isShown("Reset to the Remote Branch"))
      val button = onNodeWithContentDescription(arrow).getBoundsInRoot()
      assertEquals(28.dp, button.right - button.left)
      val cancel = boundsOfText("Cancel")
      assertEquals(18f, (cancel.left - button.right).value, 0.5f)
      repeat(3) { if (!isArrowFocused()) press(Key.Tab) }
      for (key in listOf(Key.Enter, Key.Spacebar, Key.DirectionDown)) {
        onNodeWithContentDescription(arrow).assertIsFocused()
        press(key)
        assertTrue(isShown("Reset to the Remote Branch"), "$key")
        press(Key.Escape)
      }
      press(Key.DirectionDown)
      press(Key.Enter)
      assertEquals(1, resets)
    }
  }

  private fun ComposeUiTest.isArrowFocused() =
    onAllNodes(hasContentDescription(arrow) and isFocused()).fetchSemanticsNodes().isNotEmpty()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   *
   * With room for all of them the buttons are as before: no arrow, 18 apart.
   */
  @Test
  fun aWideWindowShowsAllButtons() {
    showUi(1000, 700, { PasswordAccessDialog {} }) {
      assertOneRow(1000, "Deny", "Allow for This Session", "Always Allow for This Backend")
      assertEquals(0, arrows())
    }
    showUi(1000, 700, { ExitQuestionDialog(exitQuestion) { _, _ -> } }) {
      assertOneRow(1000, "Cancel", "Close and Keep Running", "Close and Stop")
      assertEquals(0, arrows())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   *
   * With no room below, the list opens above its button.
   */
  @Test
  fun theListOpensUpwardsWithoutRoomBelow() =
    showUi(360, 200, { PasswordAccessDialog {} }) {
      onNodeWithContentDescription(arrow).performClick()
      waitForIdle()
      val option = boundsOfText("Always Allow for This Backend")
      assertTrue(option.bottom < boundsOfText("Deny").top, "$option")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   *
   * No more goes behind the arrow than needed, a variant goes with its action, and the default and
   * Cancel stay.
   */
  @Test
  fun onlyWhatDoesNotFitGoesBehindTheArrow() {
    val ok = DialogAction("OK") {}
    val cancel = DialogAction("Cancel", isCancel = true) {}
    val apply = DialogAction("Apply") {}
    val reset = DialogAction("Reset") {}
    val resetAll = DialogAction("Reset All", variantOf = reset) {}
    val actions = listOf(ok, cancel, apply, reset, resetAll)
    fun shown(room: Int) =
      buttonsThatFit(actions, room, 10) { if (it.action == null) 20 else 100 }
        .map { button -> (button.action?.label ?: "▾") + button.options.map { it.label } }
    assertEquals(listOf("OK[]", "Cancel[]", "Apply[]", "Reset[]", "Reset All[]"), shown(540))
    assertEquals(listOf("OK[]", "Cancel[]", "Apply[]", "Reset[Reset All]"), shown(539))
    assertEquals(listOf("OK[]", "Cancel[]", "Apply[]", "▾[Reset, Reset All]"), shown(429))
    val least = listOf("OK[]", "Cancel[]", "▾[Apply, Reset, Reset All]")
    assertEquals(least, shown(349))
    assertEquals(least, shown(50))
    assertEquals(listOf(30, 60, 60), cutToFit(listOf(30, 70, 90), 150))
    assertEquals(listOf(30, 70, 90), cutToFit(listOf(30, 70, 90), 190))
  }
}
