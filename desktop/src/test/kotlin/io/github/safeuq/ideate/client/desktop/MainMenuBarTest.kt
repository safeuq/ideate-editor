package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.MenuSeparator
import io.github.safeuq.ideate.client.ui.SubMenu
import java.awt.Component
import java.awt.GraphicsEnvironment
import javax.swing.JCheckBoxMenuItem
import javax.swing.JFrame
import javax.swing.JMenu
import javax.swing.JMenuItem
import javax.swing.SwingUtilities
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.delay

class MainMenuBarTest {
  private val ran = mutableListOf<String>()

  /** As the editor's composition makes it: the same rows, each time with new click functions. */
  private fun menus(
    round: Int,
    pasteEnabled: Boolean = true,
    wrap: Boolean = false,
    recent: List<String> = listOf("one"),
  ) =
    listOf(
      SubMenu(
        "File",
        listOf(SubMenu("Recent", recent.map { MenuItem(it) { ran += "$it $round" } })),
      ),
      SubMenu(
        "Edit",
        listOf(
          MenuItem("Copy") { ran += "copy $round" },
          MenuSeparator,
          MenuItem("Paste", enabled = pasteEnabled) { ran += "paste $round" },
          MenuItem("Soft-Wrap", checked = wrap),
        ),
      ),
    )

  private fun MainMenuBar.rows(menu: Int): List<Component> =
    menuBar.getMenu(menu).menuComponents.toList()

  private fun onSwing(test: MainMenuBar.() -> Unit) = SwingUtilities.invokeAndWait {
    MainMenuBar {}.test()
  }

  private fun assertSameRows(expected: List<Component>, actual: List<Component>) {
    assertEquals(expected.size, actual.size)
    expected.zip(actual).forEach { (before, now) -> assertSame(before, now) }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/922
   *
   * Every typed letter gave the same menus with new click functions, and the whole native bar was
   * made again. The rows must stay, and a click must run the newest function.
   */
  @Test
  fun sameRowsWithNewClicksAreKept() = onSwing {
    show(menus(1))
    val before = rows(1)
    show(menus(2))
    assertSameRows(before, rows(1))
    (rows(1)[0] as JMenuItem).doClick()
    assertEquals(listOf("copy 2"), ran)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/922
   *
   * Each window has a bar of its own, and macOS shows the focused one's. An item that stays must
   * run its own window's newest function, also in a submenu.
   */
  @Test
  fun eachWindowsItemsRunItsOwnNewestClicks() = SwingUtilities.invokeAndWait {
    val first = MainMenuBar {}
    val second = MainMenuBar {}
    first.show(menus(1))
    second.show(menus(2))
    val copies = listOf(first, second).map { it.rows(1)[0] as JMenuItem }
    val recents = listOf(first, second).map { (it.rows(0)[0] as JMenu).getItem(0) }
    first.show(menus(3))
    (copies + recents).forEach { it.doClick() }
    second.show(menus(4))
    (copies + recents).forEach { it.doClick() }
    assertEquals(
      listOf("copy 3", "copy 2", "one 3", "one 2", "copy 3", "copy 4", "one 3", "one 4"),
      ran,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/922
   *
   * A changed state goes into the row that is there.
   */
  @Test
  fun aChangedStateIsSetInPlace() = onSwing {
    show(menus(1))
    val before = rows(1)
    show(menus(2, pasteEnabled = false, wrap = true))
    assertSameRows(before, rows(1))
    assertFalse(rows(1)[2].isEnabled)
    assertTrue((rows(1)[3] as JCheckBoxMenuItem).isSelected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/922
   *
   * A row more in one submenu fills that submenu again; the others stay.
   */
  @Test
  fun onlyTheMenuWithOtherRowsIsFilledAgain() = onSwing {
    show(menus(1))
    val edit = rows(1)
    val recent = rows(0).single() as JMenu
    val one = recent.menuComponents.single()
    show(menus(2, recent = listOf("two", "one")))
    assertSameRows(edit, rows(1))
    assertSame(recent, rows(0).single())
    assertEquals(listOf("two", "one"), recent.menuComponents.map { (it as JMenuItem).text })
    assertNotSame(one, recent.menuComponents[1])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/922
   *
   * ClientScreen composes inside the window's first layout, which leaves out a bar added in it.
   * When a Swing window was there before Compose set `apple.laf.useScreenMenuBar`, only a layout
   * gives the bar to macOS: without another one the app has no menus.
   */
  @Test
  fun aBarAddedInTheFirstLayoutReachesTheSystem() {
    if (!System.getProperty("os.name").startsWith("Mac") || GraphicsEnvironment.isHeadless()) return
    val before = System.getProperty(SCREEN_MENU_BAR)
    // AquaRootPaneUI reads the setting once, when its class loads: here before it is set.
    System.clearProperty(SCREEN_MENU_BAR)
    SwingUtilities.invokeAndWait { JFrame().dispose() }
    System.setProperty(SCREEN_MENU_BAR, "true")
    var shown: Int? = null
    try {
      val app =
        thread(name = "app") {
          application(exitProcessOnExit = false) {
            Window({}, focusable = false) {
              BoxWithConstraints { MacMenuBar(window, menus(1), {}, {}) }
              LaunchedEffect(Unit) {
                while (!window.isShowing) delay(1)
                delay(500)
                shown = window.menuBar?.menuCount
                exitApplication()
              }
            }
          }
        }
      app.join(20_000)
      assertEquals(2, shown)
    } finally {
      if (before == null) System.clearProperty(SCREEN_MENU_BAR)
      else System.setProperty(SCREEN_MENU_BAR, before)
    }
  }

  private companion object {
    const val SCREEN_MENU_BAR = "apple.laf.useScreenMenuBar"
  }
}
