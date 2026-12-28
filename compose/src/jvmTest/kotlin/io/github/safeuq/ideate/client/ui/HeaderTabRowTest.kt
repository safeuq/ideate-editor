package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseInjectionScope
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A header's tabs in the room there is (`TabContentLayout`).
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/515
 */
@OptIn(ExperimentalTestApi::class)
class HeaderTabRowTest {
  /** Project's eight tabs in JetBrains Client. */
  private val measured = listOf(67, 84, 99, 91, 58, 89, 89, 173)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/515
   *
   * The two states measured in JetBrains Client, 344 wide with 4 before the first tab: the buttons
   * hidden, and 209 wide.
   */
  @Test
  fun `the client's measured widths`() {
    assertEquals(listOf(67, 84, 99, 90, 0, 0, 0, 0), headerTabWidths(measured, 0, 340, 1))
    assertEquals(listOf(67, 0, 0, 0, 0, 0, 0, 0), headerTabWidths(measured, 0, 131, 1))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/515
   *
   * The tabs before the selected one go first, then the ones at the end; the selected one stays,
   * cut when it doesn't fit alone. Tabs that fit are left alone.
   */
  @Test
  fun `the selected tab stays`() {
    assertEquals(listOf(0, 0, 0, 0, 0, 89, 0, 0), headerTabWidths(measured, 5, 131, 1))
    assertEquals(listOf(0, 0, 0, 0, 0, 0, 0, 131), headerTabWidths(measured, 7, 131, 1))
    assertEquals(measured, headerTabWidths(measured, 7, 750, 1))
    assertEquals(emptyList(), headerTabWidths(emptyList(), 0, 131, 1))
  }

  private val names =
    listOf("Project", "Packages", "Project Files", "Production", "Tests", "Scratches and Consoles")
  private val chosen = mutableListOf<Int>()

  private fun window(place: Place, check: ComposeUiTest.() -> Unit) =
    showUi(
      600,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.width(344.dp)) {
            ToolWindowPanel(
              ToolWindow("Project", "Project", null, place),
              headerLine = true,
              title = null,
              headerContent = { isActive, _ ->
                HeaderTabs(HeaderTabList(names, 0) { chosen += it }, isActive, grouped = false)
              },
              onHide = {},
            ) {
              Box(Modifier.fillMaxSize())
            }
          }
        }
      },
      check,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/527
   *
   * Search Everywhere's tabs, in a row that scrolls sideways: each is as wide as its name.
   */
  @Test
  fun `tabs in a scrolling row show their names`() =
    showUi(
      600,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          SearchHeaderRow(
            Modifier.width(400.dp),
            tabCount = names.size,
            selected = 1,
            tab = { TabbedPaneHeaderTab(names[it], isSelected = it == 1, onSelect = {}) },
          ) {}
        }
      },
    ) {
      val widths = names.map { name ->
        onNodeWithText(name).fetchSemanticsNode().size.width
      }
      assertTrue(widths.all { it > 0 }, "$widths")
      assertTrue(widths[2] > widths[0], "$widths")
    }

  private fun ComposeUiTest.pointer(move: MouseInjectionScope.() -> Unit) {
    onRoot().performMouseInput(move)
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/515
   *
   * Without the pointer the buttons are gone and the tabs have the whole header. With it the
   * buttons take their room, and Show Hidden Tabs lists the tabs that went; a row selects its tab.
   */
  @Test
  fun `hidden buttons leave their room to the tabs`() =
    window(Place.LEFT_TOP) {
      onAllNodesWithContentDescription("Hide").assertCountEquals(0)
      onNodeWithText("Project Files").assertIsDisplayed()
      onNodeWithText("Scratches and Consoles").assertIsNotDisplayed()
      pointer { moveTo(Offset(100f, 100f)) }
      val hide = onNodeWithContentDescription("Hide").getBoundsInRoot()
      assertTrue(hide.right <= 344.dp)
      onNodeWithText("Project").assertIsDisplayed()
      onNodeWithText("Production").assertIsNotDisplayed()
      onNodeWithContentDescription("Show Hidden Tabs").performClick()
      waitForIdle()
      // The hidden tab without a size, then the list's row.
      onAllNodesWithText("Scratches and Consoles")[1].performClick()
      waitForIdle()
      assertEquals(listOf(5), chosen)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/515
   *
   * `ToolWindowHeader`'s toolbarPanel keeps the buttons' room in a window at the bottom.
   */
  @Test
  fun `a bottom window keeps the buttons' room`() =
    window(Place.BOTTOM_LEFT) {
      val hide = onNodeWithContentDescription("Hide").getBoundsInRoot()
      pointer { moveTo(Offset(100f, 100f)) }
      assertEquals(hide, onNodeWithContentDescription("Hide").getBoundsInRoot())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/732
   *
   * A finger has no hover, so the buttons always show then. A title that is too long is cut before
   * them, and before the buttons right after it.
   */
  @Test
  fun `a long title is cut before the buttons`() =
    showUi(
      600,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.width(200.dp)) {
            ToolWindowPanel(
              ToolWindow("Bookmarks", "Bookmarks", null, Place.LEFT_TOP),
              headerLine = true,
              title = "A window with a very long title that needs more room",
              actions = listOf(HeaderAction("expui/general/locate.svg", "Locate") {}),
              titleButtons = listOf(MenuItem("Add") {}),
              onHide = {},
              alwaysShowsButtons = true,
            ) {
              Box(Modifier.fillMaxSize())
            }
          }
        }
      },
    ) {
      val title = onNodeWithText("A window", substring = true).getBoundsInRoot()
      val locate = onNodeWithContentDescription("Locate").getBoundsInRoot()
      val hide = onNodeWithContentDescription("Hide").getBoundsInRoot()
      assertTrue(title.right < locate.left, "$title $locate")
      assertTrue(locate.right <= hide.left && hide.right <= 200.dp, "$locate $hide")
      assertTrue(locate.right - locate.left > 20.dp && hide.right - hide.left > 20.dp)
    }
}
