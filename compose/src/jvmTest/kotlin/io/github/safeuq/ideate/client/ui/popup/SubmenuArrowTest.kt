package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.width
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.rd.ide.model.BeAbstractPopup
import com.jetbrains.rd.ide.model.BeListPopupLine
import com.jetbrains.rd.ide.model.StepPopupContent
import com.jetbrains.rd.ide.model.WizardPopupContent
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.RowInsets
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showBackendListPopup
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.LastPress
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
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
        BeListPopupLine(hasSubmenu, listOf(BeLabel(false))),
        insets = RowInsets(left = 16, right = 8, iconGap = 4),
        isIntention = true,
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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1037
   *
   * Right opens the selected row's submenu, whose first row is selected; Left and Escape close only
   * the submenu, and the first list has the keys again. On a row without one Right does nothing.
   */
  @Test
  fun rightOpensTheSubmenuAndLeftClosesIt() {
    lateinit var popup: BeAbstractPopup
    val opened = CopyOnWriteArrayList<Boolean>()
    val fakeBackend = FakeBackend()
    fakeBackend.use {
      fakeBackend.backend { protocol ->
        val project = protocol.addSolution(1, "/home/demo").projectId
        popup = protocol.showBackendListPopup(9, project, "", "Add")
        val items = (popup.content as WizardPopupContent).step.items
        val line = BeListPopupLine(true, listOf(BeLabel(false).also { it.text.set("Split") }))
        items.add(0, line)
        line.isExpanded.advise(Lifetime.Eternal) { expanded ->
          opened += expanded
          if (expanded)
            line.nextStep.set(StepPopupContent("").also { it.items.add(line("Fix all")) })
        }
      }
      fakeBackend.settle()
      val session = fakeBackend.session("/home/demo")
      fakeBackend.settle()
      fakeBackend.backend { popup.loaded.fire(Unit) }
      fakeBackend.settle()
      showUi(
        400,
        400,
        {
          val state by session.state.collectAsState()
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            BackendPopups(state.backendPopups, session)
          }
        },
      ) {
        // The keys go to what has the focus in the window of the row [shown].
        fun press(shown: String, key: Key) {
          onNodeWithText(shown).performKeyInput { pressKey(key) }
          waitForIdle()
          fakeBackend.settle()
          waitForIdle()
        }
        fun rows(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().size
        for (closing in listOf(Key.DirectionLeft, Key.Escape)) {
          press("Split", Key.DirectionRight)
          assertEquals(1, rows("Fix all"))
          press("Fix all", closing)
          assertEquals(0 to 1, rows("Fix all") to rows("Split"), "$closing")
        }
        opened.clear()
        press("Split", Key.DirectionDown)
        press("Split", Key.DirectionRight)
        assertEquals(emptyList(), opened.toList())
        assertEquals(1, rows("Split"))
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1041
   *
   * The list is as wide as its widest row; that row's open submenu adds nothing.
   */
  @Test
  fun anOpenSubmenuLeavesTheListsWidth() {
    for (isIntention in listOf(true, false)) {
      val row =
        PopupRow(
          null,
          "A row that is wider than the narrowest list of all",
          BeListPopupLine(true, listOf(BeLabel(false))),
          insets = RowInsets(left = 16, right = 8, iconGap = 4),
          isIntention = isIntention,
        )
      val list = PopupList(listOf(row), listPopup = true)
      var isOpen by mutableStateOf(false)
      showUi(
        600,
        100,
        {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            Box(Modifier.width(IntrinsicSize.Max).testTag("list")) {
              val submenu: Pair<PopupRow, @Composable () -> Unit> = row to {}
              PopupListView(list, submenu = submenu.takeIf { isOpen }, onExpand = {}) {}
            }
          }
        },
      ) {
        fun width() = onNodeWithTag("list").getBoundsInRoot().width
        val closed = width()
        isOpen = true
        waitForIdle()
        assertEquals(closed, width(), "isIntention = $isIntention")
      }
    }
  }

  private fun line(text: String) =
    BeListPopupLine(false, listOf(BeLabel(false).also { it.text.set(text) }))

  @AfterTest
  fun forgetTheFinger() {
    LastPress.isFinger = false
  }
}
