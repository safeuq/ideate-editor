package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.rd.ide.model.BeIntentionPopupLine
import com.jetbrains.rd.ide.model.BeListPopupLine
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.RowInsets
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.LastPress
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/877
   *
   * In Alt+Enter's list only the selected row has the button for its submenu, with a mouse. For a
   * finger, whose tap chooses a row, each row with a submenu has it (D130).
   */
  @Test
  fun anIntentionOpensItsSubmenuWithTheButtonAtItsEnd() {
    fun row(text: String, hasSubmenu: Boolean) =
      PopupRow(
        null,
        text,
        BeIntentionPopupLine(hasSubmenu, listOf(BeLabel(false))),
        insets = RowInsets(left = 16, right = 8, iconGap = 4),
      )
    val rows = listOf(row("Split", true), row("Convert", true), row("Add", false))
    val list = PopupList(rows, listPopup = true)
    val expanded = mutableListOf<PopupRow>()
    val chosen = mutableListOf<PopupRow>()
    LastPress.isFinger = false
    showUi(
      300,
      100,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          PopupListView(list, onExpand = { expanded += it }) { chosen += it }
        }
      },
    ) {
      val buttons = onAllNodesWithContentDescription(IdeateBundle.message("editor.more.actions"))
      fun rowTops() = buttons.fetchSemanticsNodes().map { it.boundsInRoot.top }
      buttons.assertCountEquals(1)
      val first = rowTops().single()
      val place = buttons.fetchSemanticsNodes().single().boundsInRoot
      assertEquals(268f to 300f, place.left to place.right)
      list.selected = 1
      waitForIdle()
      assertTrue(rowTops().single() > first)
      list.selected = 2
      waitForIdle()
      buttons.assertCountEquals(0)
      LastPress.isFinger = true
      waitForIdle()
      buttons.assertCountEquals(2)
      buttons[1].performTouchInput { click() }
      waitForIdle()
      assertEquals(listOf(rows[1]) to emptyList<PopupRow>(), expanded.toList() to chosen.toList())
      assertEquals(1, list.selected)
    }
  }

  @AfterTest
  fun forgetTheFinger() {
    LastPress.isFinger = false
  }
}
