package io.github.safeuq.ideate.client.ui.dialog

import androidx.compose.ui.test.getBoundsInRoot

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import androidx.compose.runtime.CompositionLocalProvider
import kotlin.test.Test
import kotlin.test.assertEquals

class MessageDialogIconTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/459
   *
   * The icon is AlertDialog's 28 × 28 (`expui/general/informationDialog.svg` is 28 × 28), so the
   * text column starts 20 + 28 + 12 = 60 in from the dialog's edge, as JetBrains Client's
   * "Remote Development" window measured (text at x 40 inside the 20 inset).
   */
  @Test
  fun theTextStartsWhereAlertDialogsDoes() {
    showUi(
      1000,
      700,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          MessageDialog(
            "Remote Development",
            "Connection Declined by Host: User Declined",
            MessageKind.INFORMATION,
            listOf(DialogAction("Close") {}),
            onCancel = {},
          )
        }
      },
    ) {
      val title = onNodeWithText("Remote Development", useUnmergedTree = true).getBoundsInRoot()
      // The dialog (370 wide, the message is under 130 characters) is centred in the 1000 window.
      val dialogLeft = (1000.dp - 370.dp) / 2
      assertEquals(60.dp, title.left - dialogLeft)
    }
  }
}
