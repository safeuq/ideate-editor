package io.github.safeuq.ideate.client.ui.popup

import io.github.safeuq.ideate.client.session.LuxDialog
import io.github.safeuq.ideate.client.session.PopupLabel
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupLux
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PopupWidthTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1
   *
   * Run Anything (double Ctrl) is one Lux panel 670 wide (row 197). Held to New ▸ File's 300, its
   * bitmap was drawn squeezed sideways to less than half.
   */
  @Test
  fun aLuxPanelPopupTakesThePanelsWidth() {
    val runAnything = LuxDialog(7, false, true, true, "", 670, 80)
    assertTrue(sizesToContent(listOf(listOf(PopupLux(runAnything)))))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/118
   *
   * A list popup (More Actions) is as wide as its longest row, as ListPopupImpl is, not cut at 300.
   */
  @Test
  fun aListPopupFitsItsRows() {
    assertTrue(sizesToContent(listOf(listOf(PopupList(emptyList(), listPopup = true)))))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1
   *
   * A label popup keeps the cap.
   */
  @Test
  fun aLabelPopupKeepsTheCap() {
    assertFalse(sizesToContent(listOf(listOf(PopupLabel("Name")))))
  }
}
