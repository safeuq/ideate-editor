package io.github.safeuq.ideate.client.ui.dialog

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.alertButtonWidth
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AlertButtonsTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/465
   *
   * `AlertDialog.createJButtonForAction` widens a button so its text starts 20 from the edge. With
   * JetBrains Client's text widths (Cancel 42, Close and Stop 94, Close and Keep Running 150) that
   * gives the measured 80, 132 and 188, a 442 buttons panel and a 519 dialog.
   */
  @Test
  fun buttonsAreAsWideAsTheClients() {
    assertEquals(80.dp, alertButtonWidth(42.dp))
    assertEquals(132.dp, alertButtonWidth(94.dp))
    assertEquals(188.dp, alertButtonWidth(150.dp))
    assertEquals(442.dp, alertButtonsWidth(listOf(42.dp, 150.dp, 94.dp)))
    assertEquals(519.dp, alertDialogWidth("short", alertButtonsWidth(listOf(42.dp, 150.dp, 94.dp))))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/465
   *
   * The dialog's buttons stand 18 apart (the panel's 12 plus the buttons' 3 insets) and Cancel is
   * wider than the bare 72 minimum, as in the client's exit question.
   */
  @Test
  fun theDialogDrawsThoseWidths() {
    showUi(
      1000,
      700,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          MessageDialog(
            "Stop the IDE Backend or Keep It Running",
            "Closing the last project.",
            MessageKind.QUESTION,
            listOf(
              DialogAction("Close and Stop") {},
              DialogAction("Close and Keep Running") {},
              DialogAction("Cancel") {},
            ),
            onCancel = {},
          )
        }
      },
    ) {
      // The merged tree: each clickable button with its label.
      val cancel = onNodeWithText("Cancel").getBoundsInRoot()
      val keep = onNodeWithText("Close and Keep Running").getBoundsInRoot()
      val stop = onNodeWithText("Close and Stop").getBoundsInRoot()
      println("cancel $cancel keep $keep stop $stop")
      val cancelWidth = cancel.right - cancel.left
      assertTrue(cancelWidth > 72.dp, "Cancel is $cancelWidth")
      val row = listOf(cancel, keep, stop).sortedBy { it.left }
      assertEquals(18.dp, row[1].left - row[0].right)
      assertEquals(18.dp, row[2].left - row[1].right)
    }
  }
}
