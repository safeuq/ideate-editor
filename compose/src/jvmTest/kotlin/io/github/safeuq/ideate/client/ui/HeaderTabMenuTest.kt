package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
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
   * Bug: https://github.com/safeuq/ideate-editor/issues/802
   *
   * Pin Tab stands between the close and the select rows. A pinned tab's row is Unpin Tab with a
   * check mark, and it can be closed like any other: by Close Tab, Close All Tabs and, from another
   * tab, Close Other Tabs.
   */
  @Test
  fun `a pinned tab has Unpin Tab and can still be closed`() {
    fun menu(index: Int) =
      headerTabMenu(
        HeaderTabList(
          listOf("A", "B"),
          0,
          listOf(true, true),
          onClose = { closed, kept -> done += "close $closed, select $kept" },
          pinned = listOf(true, false),
          onPin = { tab, pinned -> done += "pin $tab $pinned" },
        ) {},
        index,
      ) {}
    val labels = menu(0).shown()
    assertEquals(
      listOf("Close Other Tabs", "-", "Unpin Tab", "-", "Select Next Tab"),
      labels.subList(2, 7),
    )
    assertEquals("Pin Tab", menu(1).shown()[4])
    assertEquals(
      listOf(true, false),
      listOf(0, 1).map { (menu(it)[4] as MenuItem).checked },
    )
    menu(0).click("Unpin Tab")
    menu(1).click("Pin Tab")
    menu(0).click("Close Tab")
    menu(0).click("Close All Tabs")
    menu(1).click("Close Other Tabs")
    assertEquals(
      listOf(
        "pin 0 false",
        "pin 1 true",
        "close [0], select null",
        "close [0, 1], select null",
        "close [0], select 1",
      ),
      done,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/802
   *
   * A pinned tab shows a pin in place of its close button, and a click on it takes the pin away
   * (`ContentTabLabel.CloseContentTabAction`). A pinned tab that can't be closed shows none.
   */
  @Test
  fun `the pin stands in place of the close button`() {
    val tabs =
      HeaderTabList(
        listOf("A", "B", "C"),
        0,
        listOf(true, true, false),
        onClose = { closed, _ -> done += "close $closed" },
        pinned = listOf(true, false, true),
        onPin = { tab, pinned -> done += "pin $tab $pinned" },
      ) {}
    showUi(
      600,
      500,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          HeaderTabs(tabs, isActive = true, grouped = false)
        }
      },
    ) {
      onNodeWithContentDescription("Close A").assertDoesNotExist()
      onNodeWithContentDescription("Unpin tab").performClick()
      onNodeWithContentDescription("Close B").performClick()
      waitForIdle()
    }
    assertEquals(listOf("pin 0 false", "close [1]"), done)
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
