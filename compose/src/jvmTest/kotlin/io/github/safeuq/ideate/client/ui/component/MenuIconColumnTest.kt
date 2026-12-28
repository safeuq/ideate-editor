package io.github.safeuq.ideate.client.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.IconProvider
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.Side
import io.github.safeuq.ideate.client.ui.SubMenu
import io.github.safeuq.ideate.client.ui.resizeMenu
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The labels' places are measured in JetBrains Client 263.7307.200 (docs/intellij-look.md). */
@OptIn(ExperimentalTestApi::class)
class MenuIconColumnTest {
  private val wholeWidths = mutableMapOf<String, Dp>()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1051
   *
   * A menu has an icon column only when a row has an icon or is a toggle, also one that is off
   * (`IdeaPopupMenuUI.hideEmptyIcon`). The shortcuts end at the same distance either way.
   */
  @Test
  fun theLabelsStartWhereTheClientsDo() {
    val expand = MenuItem("Expand", "⌘+")
    assertPlace(18.dp, listOf(expand, MenuItem("Collapse")))
    assertPlace(18.dp, listOf(expand, SubMenu("Expand to Level", emptyList())))
    assertPlace(36.dp, listOf(expand, MenuItem("Paste", iconPath = "expui/general/paste.svg")))
    assertPlace(36.dp, listOf(expand, SubMenu("Diagrams", emptyList(), iconPath = "a.svg")))
    assertPlace(36.dp, listOf(expand, MenuItem("Float", checked = false)))
    assertPlace(36.dp, listOf(expand, MenuItem("Dock Pinned", checked = true)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1051
   *
   * The main menu keeps the column without icons too (`IdeaPopupMenuUI.isUnderPopup`).
   */
  @Test
  fun theMainMenuKeepsTheColumn() =
    assertPlace(36.dp, listOf(MenuItem("Expand", "⌘+")), keepsIconColumn = true)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1051
   *
   * A submenu that opens in place has the row to go back, with its arrow, so its labels start below
   * that row's.
   */
  @Test
  fun aSubmenuInPlaceIsLevelWithTheRowToGoBack() {
    val menu = SubMenu("Folding", listOf(MenuItem("Expand")))
    showUi(400, 300, { Menu({ listOf(menu) }, close = {}) }) {
      onNodeWithText("Folding").performClick()
      waitForIdle()
      assertNear(36.dp, onNodeWithText("Folding", useUnmergedTree = true).getBoundsInRoot().left)
      assertNear(36.dp, onNodeWithText("Expand", useUnmergedTree = true).getBoundsInRoot().left)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1051
   *
   * In the row that gives the menu its width, 42 dp are between the label and the shortcut.
   */
  @Test
  fun theWidestRowHasTheClientsGapBeforeTheShortcut() {
    val label = "Fold Selection / Remove Region"
    showUi(400, 300, { Menu({ listOf(MenuItem(label, "⌘.")) }, close = {}) }) {
      val labelEnd = onNodeWithText(label, useUnmergedTree = true).getBoundsInRoot().right
      val shortcut = onNodeWithText("⌘.", useUnmergedTree = true).getBoundsInRoot().left
      assertNear(42.dp, shortcut - labelEnd, tolerance = 1.05f)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1051
   *
   * The client's context menus have no least width (View Mode is 157 dp wide); the main menu has.
   */
  @Test
  fun onlyTheMainMenuHasALeastWidth() {
    for (mainMenu in listOf(true, false)) showUi(
      400,
      300,
      { Menu({ listOf(MenuItem("Undock")) }, keepsIconColumn = mainMenu, close = {}) },
    ) {
      val row = onNodeWithText("Undock").getBoundsInRoot()
      val width = row.left + row.right
      if (mainMenu) assertNear(180.dp, width) else assertTrue(width < 100.dp, "$width")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1051
   *
   * On a screen 360 dp wide the editor's widest rows, in the menu and in Folding opened in place,
   * have their whole label and shortcut on the screen.
   */
  @Test
  fun theEditorsMenusFitANarrowPhone() {
    measureWhole("Column Selection Mode", "Alt+Shift+Insert", "Expand Recursively")
    measureWhole("Ctrl+Alt+NumPad +", "Fold Selection / Remove Region", "Ctrl+Period")
    val folding =
      SubMenu(
        "Folding",
        listOf(
          MenuItem("Expand Recursively", "Ctrl+Alt+NumPad +"),
          MenuItem("Fold Selection / Remove Region", "Ctrl+Period"),
        ),
      )
    val columns = MenuItem("Column Selection Mode", "Alt+Shift+Insert", checked = false)
    showUi(360, 640, { Menu({ listOf(columns, folding) }, close = {}) }) {
      assertWhole("Column Selection Mode", "Alt+Shift+Insert", 42.dp)
      onNodeWithText("Folding").performClick()
      waitForIdle()
      assertWhole("Fold Selection / Remove Region", "Ctrl+Period", 42.dp)
      assertWhole("Expand Recursively", "Ctrl+Alt+NumPad +", 42.dp)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1051
   *
   * On a screen 10 dp narrower than the menu, the gap gives up the 10 dp, not the label.
   */
  @Test
  fun theGapShrinksBeforeTheLabelIsCut() {
    val label = "Fold Selection / Remove Region"
    val shortcut = "Ctrl+Period"
    measureWhole(label, shortcut)
    val menu: @Composable () -> Unit = { Menu({ listOf(MenuItem(label, shortcut)) }, close = {}) }
    var width = 0
    showUi(360, 300, menu) {
      assertNear(42.dp, gap(label, shortcut), tolerance = 1.05f)
      val row = onNodeWithText(label).getBoundsInRoot()
      width = (row.left + row.right).value.roundToInt()
    }
    showUi(width - 10, 300, menu) {
      assertWhole(label, shortcut, 32.dp)
      assertNear(32.dp, gap(label, shortcut), tolerance = 2.05f)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1051
   *
   * A tool window's Resize has no toggle (`MaximizeToolWindowAction`), so it has no icon column.
   */
  @Test
  fun resizeHasNoToggle() {
    for (maximized in listOf(true, false)) {
      val rows = resizeMenu(Side.LEFT, maximized, {}, {}).entries.filterIsInstance<MenuItem>()
      assertEquals(emptyList(), rows.filter { it.checked != null }.map { it.label })
    }
  }

  private fun ComposeUiTest.gap(label: String, shortcut: String): Dp {
    val row = onNodeWithText(label).getBoundsInRoot()
    val labelStart = onNodeWithText(label, useUnmergedTree = true).getBoundsInRoot().left
    val shortcutStart = onNodeWithText(shortcut, useUnmergedTree = true).getBoundsInRoot().left
    assertTrue(row.left >= 0.dp && row.right <= 360.dp, "$label: $row")
    return shortcutStart - labelStart - wholeWidths.getValue(label)
  }

  /** The label isn't cut: it has [leastGap] after its whole width, and the shortcut is whole. */
  private fun ComposeUiTest.assertWhole(label: String, shortcut: String, leastGap: Dp) {
    val place = onNodeWithText(label, useUnmergedTree = true).getBoundsInRoot()
    val room = place.right - place.left
    assertTrue(room >= wholeWidths.getValue(label) - 1.05.dp, "$label is cut to $room")
    assertTrue(gap(label, shortcut) >= leastGap - 1.05.dp, "$label: gap ${gap(label, shortcut)}")
    val shown = onNodeWithText(shortcut, useUnmergedTree = true).getBoundsInRoot()
    assertTrue(shown.right <= 360.dp, "$shortcut: $shown")
    assertNear(wholeWidths.getValue(shortcut), shown.right - shown.left, tolerance = 1.05f)
  }

  /** The texts' widths in a menu with all the room it wants. */
  private fun measureWhole(vararg texts: String) =
    showUi(900, 300, { Menu({ texts.map { MenuItem(it) } }, close = {}) }) {
      for (text in texts) {
        val shown = onNodeWithText(text, useUnmergedTree = true).getBoundsInRoot()
        wholeWidths[text] = shown.right - shown.left
      }
    }

  private fun assertPlace(start: Dp, rows: List<MenuEntry>, keepsIconColumn: Boolean = false) {
    val icons = IconProvider { ColorPainter(Color.Red) }
    for (cascade in listOf(true, false)) showUi(
      400,
      300,
      {
        CompositionLocalProvider(LocalIcons provides icons) {
          Menu({ rows }, cascade = cascade, keepsIconColumn = keepsIconColumn, close = {})
        }
      },
    ) {
      assertNear(start, onNodeWithText("Expand", useUnmergedTree = true).getBoundsInRoot().left)
      val shortcut = onNodeWithText("⌘+", useUnmergedTree = true).getBoundsInRoot().right
      // `stringWidth`: the text itself can be up to a dp wider than its place.
      val row = onNodeWithText("Expand").getBoundsInRoot()
      assertNear(row.left + row.right - 14.dp, shortcut, tolerance = 1.05f)
    }
  }

  private fun assertNear(expected: Dp, actual: Dp, tolerance: Float = 0.5f) =
    assertTrue(abs((expected - actual).value) <= tolerance, "expected $expected, was $actual")
}
