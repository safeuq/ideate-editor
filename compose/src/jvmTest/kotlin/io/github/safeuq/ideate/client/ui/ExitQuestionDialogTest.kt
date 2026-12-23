package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ExitAnswer
import io.github.safeuq.ideate.client.session.ExitQuestion
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.dialog.alertDialogWidth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExitQuestionDialogTest {
  private val question =
    ExitQuestion(
      "DefaultGatewayExitMsg",
      "Stop the IDE Backend or Keep It Running",
      "You are about to close the JetBrains Client. Do you also want to stop the IDE backend or " +
        "keep it running on the host?",
      "Close and Stop",
      "Close and Keep Running",
      null,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/455
   *
   * The question is laid out as JetBrains Client's AlertDialog (measured, default density): one row
   * Cancel, Close and Keep Running, Close and Stop on a Mac, and the "Don't ask again" box goes
   * with the answer.
   */
  @Test
  fun theQuestionShowsAsTheClientsAlertDialog() {
    var answer: Pair<ExitAnswer, Boolean>? = null
    showUi(
      800,
      400,
      { ExitQuestionDialog(question) { given, doNotAsk -> answer = given to doNotAsk } },
    ) {
      val cancel = boundsOfText("Cancel")
      val keep = boundsOfText("Close and Keep Running")
      val stop = boundsOfText("Close and Stop")
      if (IS_MAC) assertTrue(cancel.left < keep.left && keep.left < stop.left)
      assertEquals(cancel.top, keep.top)
      assertEquals(keep.top, stop.top)
      onNodeWithText("Don't ask again").performClick()
      onNodeWithText("Close and Keep Running").performClick()
      waitForIdle()
      assertEquals(ExitAnswer.SECONDARY to true, answer)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/629
   *
   * On a phone held upright the three buttons don't fit side by side: the last one had no width at
   * all, so there was no Cancel. It goes to a second row.
   */
  @Test
  fun aPhoneShowsAllThreeButtons() {
    var answer: ExitAnswer? = null
    showUi(384, 700, { ExitQuestionDialog(question) { given, _ -> answer = given } }) {
      for (label in listOf(question.primary, question.secondary!!, "Cancel")) {
        val bounds = boundsOfText(label)
        assertTrue(bounds.left > 0.dp && bounds.right < 384.dp, "$label: $bounds")
        assertTrue(bounds.right - bounds.left > 30.dp, "$label: $bounds")
      }
      onNodeWithText("Cancel").performClick()
      waitForIdle()
      assertEquals(ExitAnswer.CANCEL, answer)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/455
   *
   * `AlertDialog.calculateInitialSize`: buttons over 348 wide set the text column (the client's
   * three buttons are 442), up to 450; else 370, or 440 for a long message or buttons over 278.
   */
  @Test
  fun theDialogGrowsWithItsButtons() {
    // Issue 465: the 20 inset, the 28 icon, its 12 gap and the 17 right inset; 519 as the client.
    assertEquals(519.dp, alertDialogWidth("short", 442.dp))
    // The message stops at 450, the buttons row doesn't.
    assertEquals(577.dp, alertDialogWidth("short", 500.dp))
    assertEquals(370.dp, alertDialogWidth("short", 200.dp))
    assertEquals(440.dp, alertDialogWidth("short", 300.dp))
    assertEquals(440.dp, alertDialogWidth("x".repeat(131), 200.dp))
  }
}
