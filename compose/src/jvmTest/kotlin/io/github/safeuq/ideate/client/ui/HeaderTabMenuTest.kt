package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/** A tool window tab's right-click menu, measured in JetBrains Client 263.7307.200. */
@OptIn(ExperimentalTestApi::class)
class HeaderTabMenuTest {
  private val done = mutableListOf<String>()

  private fun menu(count: Int, closeable: List<Boolean>, index: Int = 0, selected: Int = 0) =
    headerTabMenu(
      HeaderTabList(
        List(count) { "Tab $it" },
        selected,
        closeable,
        onClose = { closed, kept -> done += "close $closed, select $kept" },
      ) {
        done += "select $it"
      },
      index,
    ) {
      done += "list"
    }

  private fun List<MenuEntry>.shown() = map {
    if (it is MenuItem) it.label + if (it.enabled) "" else " (off)" else "-"
  }

  private fun List<MenuEntry>.click(label: String) =
    filterIsInstance<MenuItem>().single { it.label == label }.onClick()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/787
   *
   * Problems has three tabs none of which can be closed, Find has one that can.
   */
  @Test
  fun `the rows are the ones of JetBrains Client`() {
    assertEquals(
      listOf(
        "Close All Tabs (off)",
        "Close Other Tabs (off)",
        "-",
        "Select Next Tab",
        "Select Previous Tab",
        "Show List of Tabs",
        "-",
      ),
      menu(3, emptyList()).shown(),
    )
    assertEquals(
      listOf(
        "Close Tab",
        "Close All Tabs",
        "Close Other Tabs (off)",
        "-",
        "Select Next Tab (off)",
        "Select Previous Tab (off)",
        "-",
      ),
      menu(1, listOf(true)).shown(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/787
   *
   * Only tabs that can be closed are closed; Close Other Tabs ends on the clicked one. Next and
   * Previous go from the selected tab, not from the clicked one.
   */
  @Test
  fun `each row does its part`() {
    val menu = menu(4, listOf(true, false, true, true), index = 2, selected = 3)
    menu.click("Close Tab")
    menu.click("Close All Tabs")
    menu.click("Close Other Tabs")
    menu.click("Select Next Tab")
    menu.click("Select Previous Tab")
    menu.click("Show List of Tabs")
    assertEquals(
      listOf(
        "close [2], select null",
        "close [0, 2, 3], select null",
        "close [0, 3], select 2",
        "select 0",
        "select 2",
        "list",
      ),
      done,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/787
   *
   * A right click or a long press with a finger opens the menu of the tab under it, with the ⋮
   * menu's rows at its end. The tab isn't selected by that.
   */
  @Test
  fun `a right click and a long press open the menu`() {
    for (byTouch in listOf(false, true)) {
      done.clear()
      val tabs =
        HeaderTabList(
          listOf("Main", "Slow"),
          0,
          listOf(true, true),
          onClose = { closed, _ -> done += "close $closed" },
        ) {
          done += "select $it"
        }
      showUi(
        600,
        500,
        {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            HeaderTabs(tabs, isActive = true, grouped = false, listOf(MenuItem("Resize")))
          }
        },
      ) {
        val slow = onNodeWithText("Slow")
        if (byTouch) slow.performTouchInput { longClick() }
        else slow.performMouseInput { rightClick() }
        waitForIdle()
        onNodeWithText("Resize").assertExists()
        onNodeWithText("Hide").assertExists()
        onNodeWithText("Close Tab").performClick()
        waitForIdle()
      }
      assertEquals(listOf("close [1]"), done, "by touch: $byTouch")
    }
  }
}
