package io.github.safeuq.ideate.client.ui.dialog

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.connect.folderChooserStyle
import kotlin.test.Test
import kotlin.test.assertEquals

/** Row 170: the button row against JetBrains Client's "Open File or Project" (drawn 15 / 11). */
class DialogLookTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/195
   *
   * South padding is the client's 12 by 8 slot plus the button's 3.
   */
  @Test
  fun `south padding is the client's 12 by 8 slot plus the button's 3`() {
    val padding = DialogLook.southPadding
    assertEquals(15.dp, padding.calculateLeftPadding(LayoutDirection.Ltr))
    assertEquals(15.dp, padding.calculateRightPadding(LayoutDirection.Ltr))
    assertEquals(11.dp, padding.calculateTopPadding())
    assertEquals(11.dp, padding.calculateBottomPadding())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/192 Bug:
   * https://github.com/safeuq/ideate-editor/issues/195
   *
   * Folder chooser has no line above its buttons, as FileChooserDialogImpl.
   */
  @Test
  fun `folder chooser has no line above its buttons, as FileChooserDialogImpl`() {
    assertEquals(DialogStyle.NO_STYLE, folderChooserStyle)
  }
}
