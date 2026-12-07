package io.github.safeuq.ideate.client.ui.popup

import io.github.safeuq.ideate.client.session.LuxDialog
import io.github.safeuq.ideate.client.session.PopupLabel
import io.github.safeuq.ideate.client.session.PopupLux
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PopupWidthTest {
  /**
   * Run Anything (double Ctrl) is one Lux panel 670 wide (row 197). Held to New ▸ File's 300, its
   * bitmap was drawn squeezed sideways to less than half.
   */
  @Test
  fun aLuxPanelPopupTakesThePanelsWidth() {
    val runAnything = LuxDialog(7, false, true, true, "", 670, 80)
    assertTrue(sizesToContent(listOf(listOf(PopupLux(runAnything)))))
  }

  @Test
  fun aLabelPopupKeepsTheCap() {
    assertFalse(sizesToContent(listOf(listOf(PopupLabel("Name")))))
  }
}
