package io.github.safeuq.ideate.client.ui.dialog

import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.test.isRoot
import io.github.safeuq.ideate.client.testing.assertScreenshot
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test

class DialogScreenshotTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/164
   *
   * A dialog is IntelliJ's COMPACT dialog: a title bar with a line under it, the center panel, a
   * line above the buttons.
   */
  @Test
  fun aDialogHasATitleBarAndTwoLines() =
    showUi(
      700,
      400,
      {
        DialogWrapper(
          "Connect to SSH",
          listOf(DialogAction("OK") {}, DialogAction("Cancel") {}),
          onCancel = {},
        ) {
          BasicText("Host: me@mac.local")
        }
      },
    ) {
      assertScreenshot("dialog-compact", onAllNodes(isRoot())[1])
    }
}
