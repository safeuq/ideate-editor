package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.jetbrains.ide.model.uiautomation.BeProgressColor
import io.github.safeuq.ideate.client.session.ConnectionDetails
import io.github.safeuq.ideate.client.session.ConnectionWidgetLook
import io.github.safeuq.ideate.client.session.PanelButtonRoom
import io.github.safeuq.ideate.client.session.PanelCell
import io.github.safeuq.ideate.client.session.PanelGrid
import io.github.safeuq.ideate.client.session.PanelMargin
import io.github.safeuq.ideate.client.session.PanelMeter
import io.github.safeuq.ideate.client.session.PanelNode
import io.github.safeuq.ideate.client.session.PanelTab
import io.github.safeuq.ideate.client.session.PanelText
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.UiDensity
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The connection widget's popup: its places are JetBrains Client's (plans/connection-widget.md).
 */
@OptIn(ExperimentalTestApi::class)
class ConnectionDetailsPopupTest {
  private val density = Islands.density

  @BeforeTest fun desktopSizes() = run { Islands.density = UiDensity.NORMAL }

  @AfterTest fun ownSizes() = run { Islands.density = density }

  private fun row(vararg nodes: PanelNode?) =
    PanelGrid(vertical = false, nodes.map { PanelCell(it, fill = it == null) })

  private fun column(vararg nodes: PanelNode) =
    PanelGrid(vertical = true, nodes.map { PanelCell(it, fill = false) })

  private val details =
    ConnectionDetails(
      column(
        PanelMargin(
          25,
          10,
          25,
          0,
          row(PanelText("", "IntelliJ IDEA 2026.3", bold = true), null, PanelButtonRoom),
        ),
        PanelMargin(25, 5, 25, 10, PanelText("UsernameAndHost", "user@host")),
      ),
      listOf(
        PanelTab(
          "Performance",
          PanelMargin(
            25,
            25,
            25,
            25,
            column(
              row(
                PanelText("NoConnectionLabel", "Lost"),
                PanelText("", "Total latency:"),
                PanelText("PingLabel", ""),
                null,
                PanelText("LoadAverageMainLabel", "3.21"),
              ),
              row(
                PanelMargin(0, 0, 25, 0, PanelText("", "First".repeat(4))),
                PanelText("", "Second".repeat(3)),
                PanelText("", "Third".repeat(3)),
              ),
              row(
                PanelText("", "Memory"),
                null,
                PanelText("MemoryControlProviderPercentage", "85%"),
              ),
              PanelMeter(85.0, BeProgressColor.Yellow),
            ),
          ),
        ),
      ),
    )

  private fun popup(
    width: Int = 1000,
    disconnected: Boolean = false,
    fontScale: Float = 1f,
    check: ComposeUiTest.() -> Unit,
  ) =
    showUi(
      width,
      600,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalDensity provides Density(1f, fontScale),
        ) {
          MainToolbar(
            "demo",
            null,
            true,
            disconnected = disconnected,
            connection = ConnectionWidgetLook(null, "mac.local"),
            connectionDetails = {
              ConnectionDetailsPopup(details, disconnected, narrow = width < 600) { 8L }
            },
          )
        }
      },
    ) {
      onAllNodesWithText("Total latency:").assertCountEquals(0)
      onNodeWithText("mac.local").performClick()
      waitForIdle()
      check()
    }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/518 */
  @Test
  fun aClickOpensThePopupWithTheMeasuredLatency() = popup {
    onAllNodesWithText("Backend Status Details").assertCountEquals(1)
    onAllNodesWithText("8ms").assertCountEquals(1)
    onAllNodesWithText("3.21").assertCountEquals(1)
    onAllNodesWithText("Lost").assertCountEquals(0)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/518 */
  @Test
  fun withoutAConnectionTheOldValuesAreGone() =
    popup(disconnected = true) {
      onAllNodesWithText("Lost").assertCountEquals(1)
      // The toolbar's label and PingLabel.
      onAllNodesWithText("No connection").assertCountEquals(2)
      for (old in listOf("8ms", "3.21", "85%")) onAllNodesWithText(old).assertCountEquals(0)
    }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/518 */
  @Test
  fun theRowsAreAsFarApartAsInJetBrainsClient() = popup {
    val name = boundsOfText("IntelliJ IDEA 2026.3")
    val user = boundsOfText("user@host")
    val latency = boundsOfText("Total latency:")
    val memory = boundsOfText("Memory")
    val load = boundsOfText("3.21")
    assertEquals(name.left, user.left)
    // The hidden "No connection" before it keeps its gap.
    assertEquals(name.left + 5.dp, latency.left)
    // 500 wide with 25 on both sides.
    assertEquals(450.dp, load.right - name.left)
    val first = boundsOfText("First".repeat(4))
    val second = boundsOfText("Second".repeat(3))
    assertEquals(5.dp, first.top - latency.bottom)
    assertEquals(5.dp, memory.top - first.bottom)
    assertEquals(first.right + 30.dp to first.top, second.left to second.top)
    // The user's text: 10 above the panel's end, then 5, the tabs' 29, their line and 25.
    assertEquals(70.dp, latency.top - user.bottom)
    // The header row is 24 high: 12 below its middle, then 5 and 5.
    // Half a dp either way: a 17 high text in the middle of 24.
    val fromMiddle = user.top - (name.top + name.bottom) / 2
    assertEquals(true, fromMiddle in 21.5.dp..22.5.dp, "The user is $fromMiddle below")
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/518 */
  @Test
  fun aPhoneShowsThePopupInsideItsWidth() =
    popup(width = 420) {
      val load = boundsOfText("3.21")
      // 16 to the window's side and the panel's 25.
      assertEquals(379.dp, load.right)
      val first = boundsOfText("First".repeat(4))
      assertEquals(41.dp, first.left)
      // No room beside it for the second and the third, which stay together.
      val second = boundsOfText("Second".repeat(3))
      assertEquals(first.left to first.bottom + 5.dp, second.left to second.top)
      assertEquals(second.top, boundsOfText("Third".repeat(3)).top)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/518
   *
   * The 70 between the user and the latency at 100 %: the tab grows by half of 13 × 1.21.
   */
  @Test
  fun theTabHasRoomForAPhonesLargerFont() =
    popup(fontScale = 1.5f) {
      val between = boundsOfText("Total latency:").top - boundsOfText("user@host").bottom
      assertEquals(true, between in 77.dp..79.dp, "$between between them")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/518
   *
   * On a phone held upright the widget took the run selector's room ("Cu…"). It shows only without
   * a connection; the ⋮ menu's row opens the popup, under the toolbar.
   */
  @Test
  fun aPhoneUprightHidesTheWidgetButNotItsPopup() {
    for (disconnected in listOf(false, true)) {
      val open = mutableStateOf(false)
      showUi(
        420,
        600,
        {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            MainToolbar(
              "demo",
              null,
              true,
              disconnected = disconnected,
              connection = ConnectionWidgetLook("expui/status/error.svg", "mac.local"),
              connectionNarrow = true,
              connectionOpen = open,
              connectionDetails = {
                ConnectionDetailsPopup(details, disconnected, narrow = true) { 8L }
              },
            )
          }
        },
      ) {
        onAllNodesWithContentDescription("mac.local").assertCountEquals(0)
        onAllNodesWithContentDescription("No connection")
          .assertCountEquals(if (disconnected) 1 else 0)
        open.value = true
        waitForIdle()
        val title = boundsOfText("Backend Status Details")
        assertEquals(true, title.top in 40.dp..60.dp, "The title is at ${title.top}")
      }
    }
  }
}
