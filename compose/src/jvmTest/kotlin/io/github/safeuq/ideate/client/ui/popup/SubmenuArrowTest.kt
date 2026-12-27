package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.rd.ide.model.BeListPopupLine
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SubmenuArrowTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/945
   *
   * A finger's tap on a row's ▸ also selects the row, as in `ListPopupImpl`.
   */
  @Test
  fun aTapOnTheArrowSelectsTheRow() {
    val withSubmenu = PopupRow(null, "Rename", BeListPopupLine(true, listOf(BeLabel(false))))
    val list = PopupList(listOf(PopupRow(null, "Extract"), withSubmenu), listPopup = true)
    val expanded = mutableListOf<PopupRow>()
    showUi(
      300,
      100,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          PopupListView(list, onExpand = { expanded += it }) {}
        }
      },
    ) {
      onNodeWithContentDescription(IdeateBundle.message("toolwindow.options")).performTouchInput {
        click()
      }
      waitForIdle()
      assertEquals(listOf(withSubmenu), expanded)
      assertEquals(1, list.selected)
    }
  }
}
