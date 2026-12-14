package io.github.safeuq.ideate.client.ui.dialog

import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertTrue

class DialogErrorTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/165
   *
   * A dialog's error shows in an error popup over the dialog, with its own OK, not as red text
   * inside it; the popup's OK clears the error.
   */
  @Test
  fun anErrorShowsInAPopupWithItsOwnOk() {
    var closed = false
    showUi(
      800,
      600,
      {
        DialogWrapper(
          "New Project",
          listOf(DialogAction("Cancel") {}),
          onCancel = {},
          error = "The folder does not exist",
          onErrorClosed = { closed = true },
        ) {
          BasicText("Folder")
        }
      },
    ) {
      onAllNodesWithText("The folder does not exist").assertCountEquals(1)
      onNodeWithText("OK").performClick()
      waitForIdle()
      assertTrue(closed)
    }
  }
}
