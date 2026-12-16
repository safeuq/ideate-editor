package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Row 157: the Settings window's sizes against JetBrains Client 263.7307.200's dialog (Inter 13,
 * normal density), docs/plans/settings-and-project-structure.md's layout table.
 */
class SettingsLookTest {
  private fun PaddingValues.vertical() = calculateTopPadding() + calculateBottomPadding()

  private fun PaddingValues.start() = calculateLeftPadding(LayoutDirection.Ltr)

  private fun PaddingValues.end() = calculateRightPadding(LayoutDirection.Ltr)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/193 Bug:
   * https://github.com/safeuq/ideate-editor/issues/194
   *
   * Dialog is the client's 900 by 700 with a 29 title bar.
   */
  @Test
  fun `dialog is the client's 900 by 700 with a 29 title bar`() {
    assertEquals(900.dp, SettingsLook.width)
    assertEquals(700.dp, SettingsLook.height)
    // The title strip and its 1 line under it.
    assertEquals(29.dp, SettingsLook.titleBarHeight + 1.dp)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/193 Bug:
   * https://github.com/safeuq/ideate-editor/issues/194
   *
   * Tree side is 244 wide with 25 rows and the text baseline 17 below the row top.
   */
  @Test
  fun `tree side is 244 wide with 25 rows and the text baseline 17 below the row top`() {
    assertEquals(244.dp, SettingsLook.treeWidth)
    assertEquals(25.dp, SettingsLook.treeRowHeight)
    assertEquals(17.dp, SettingsLook.treeTextBaseline)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/193 Bug:
   * https://github.com/safeuq/ideate-editor/issues/194
   *
   * Search row is 47 high around a 228 wide box at x 8.
   */
  @Test
  fun `search row is 47 high around a 228 wide box at x 8`() {
    val padding = SettingsLook.searchPadding
    assertEquals(47.dp, padding.vertical() + 28.dp)
    assertEquals(8.dp, padding.start())
    // 29 title + 10 above the box: the box's top at y 39.
    assertEquals(39.dp, 29.dp + padding.calculateTopPadding())
    assertEquals(228.dp, SettingsLook.treeWidth - padding.start() - padding.end())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/193 Bug:
   * https://github.com/safeuq/ideate-editor/issues/194
   *
   * Banner is 36 high with the breadcrumb baseline 22 below its top.
   */
  @Test
  fun `banner is 36 high with the breadcrumb baseline 22 below its top`() {
    assertEquals(36.dp, SettingsLook.bannerHeight)
    assertEquals(22.dp, SettingsLook.crumbBaseline)
    assertEquals(6.dp, SettingsLook.bannerPadding.start())
    assertEquals(10.dp, SettingsLook.bannerPadding.end())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/193 Bug:
   * https://github.com/safeuq/ideate-editor/issues/194
   *
   * Button row is 51 high and OK's drawn edge 15 from the dialog's.
   */
  @Test
  fun `button row is 51 high and OK's drawn edge 15 from the dialog's`() {
    val padding = SettingsLook.southPadding
    // The 1 line, the padding and the drawn 28 high buttons.
    assertEquals(51.dp, 1.dp + padding.vertical() + 28.dp)
    assertEquals(15.dp, padding.end())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * The Settings title names the project after an en dash.
   */
  @Test
  fun `title names the project with an en dash`() {
    assertEquals("Settings – vcs-demo", IdeateBundle.message("settings.title.project", "vcs-demo"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/194
   *
   * Tree minimum is the widest row as SettingsTreeView sizes it, 244 for this install.
   */
  @Test
  fun `tree minimum is the widest row as SettingsTreeView sizes it, 244 for this install`() {
    // "Build, Execution, Deployment", level 0, 187 wide, scroll bar showing.
    assertEquals(244.dp, settingsTreeRowWidth(0, 186.4.dp, SettingsLook.treeScrollBar))
    // A level 1 row: 16 further right; no scroll bar, none added.
    assertEquals(80.dp, settingsTreeRowWidth(1, 21.dp, 0.dp))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/194
   *
   * A longer name widens the tree past 244, capped at 300.
   */
  @Test
  fun `a longer name widens the tree past 244, capped at 300`() {
    val rows = listOf(244.dp, settingsTreeRowWidth(0, 200.dp, SettingsLook.treeScrollBar))
    assertEquals(257.dp, settingsTreeLeastWidth(rows, 0.dp))
    assertEquals(300.dp, settingsTreeRowWidth(2, 400.dp, SettingsLook.treeScrollBar))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/194
   *
   * Tree minimum never shrinks.
   */
  @Test
  fun `tree minimum never shrinks`() {
    assertEquals(257.dp, settingsTreeLeastWidth(listOf(120.dp), 257.dp))
  }
}
