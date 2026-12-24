package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.jetbrains.ide.model.uiautomation.BeButton
import com.jetbrains.ide.model.uiautomation.BeButtonStyle
import com.jetbrains.ide.model.uiautomation.BeEmptyAction
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeProgressColor
import com.jetbrains.ide.model.uiautomation.BeTextBox
import com.jetbrains.ide.model.uiautomation.BeTextBoxSettings
import com.jetbrains.ide.model.uiautomation.UpdateSourceTrigger
import io.github.safeuq.ideate.client.session.ConnectionDetails
import io.github.safeuq.ideate.client.session.ConnectionPopupState
import io.github.safeuq.ideate.client.session.ConnectionWidgetLook
import io.github.safeuq.ideate.client.session.PanelButton
import io.github.safeuq.ideate.client.session.PanelButtonRoom
import io.github.safeuq.ideate.client.session.PanelCell
import io.github.safeuq.ideate.client.session.PanelGrid
import io.github.safeuq.ideate.client.session.PanelMargin
import io.github.safeuq.ideate.client.session.PanelMeter
import io.github.safeuq.ideate.client.session.PanelNode
import io.github.safeuq.ideate.client.session.PanelReadOnlyText
import io.github.safeuq.ideate.client.session.PanelTab
import io.github.safeuq.ideate.client.session.PanelText
import io.github.safeuq.ideate.client.session.PanelTextField
import io.github.safeuq.ideate.client.session.PopupTextField
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.PopupHost
import io.github.safeuq.ideate.client.ui.component.WindowLayerPopupHost
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.UiDensity
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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

  private val heapSize =
    PopupTextField("", BeTextBox(BeTextBoxSettings(UpdateSourceTrigger.TextChanged)))

  private fun button(text: String) =
    PanelButton(text, BeButton(BeEmptyAction(), BeLabel(false), BeButtonStyle.DEFAULT))

  private val settings =
    PanelMargin(
      25,
      25,
      25,
      25,
      column(
        PanelText("", "Heap ".repeat(40), wraps = true),
        PanelMargin(
          0,
          20,
          0,
          10,
          row(PanelText("", "Size:"), PanelTextField(heapSize), PanelText("", "MiB")),
        ),
        PanelText("", "Tip", secondary = true, small = true),
        row(button("Save"), button("Save and restart")),
      ),
    )

  private fun popup(
    width: Int = 1000,
    disconnected: Boolean = false,
    fontScale: Float = 1f,
    host: PopupHost = WindowLayerPopupHost,
    details: ConnectionDetails = this.details,
    currentDetails: () -> ConnectionDetails = { details },
    onSelect: (PanelTab) -> Unit = {},
    onClick: (PanelButton) -> Unit = {},
    check: ComposeUiTest.() -> Unit,
  ) =
    showUi(
      width,
      600,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalPopupHost provides host,
          LocalDensity provides Density(1f, fontScale),
        ) {
          MainToolbar(
            "demo",
            null,
            true,
            disconnected = disconnected,
            connection = ConnectionWidgetLook(null, "mac.local"),
            connectionDetails = {
              ConnectionDetailsPopup(
                currentDetails(),
                disconnected,
                narrow = width < 600,
                onSelect = onSelect,
                onType = { field, text -> field.text = text },
                onClick = onClick,
              ) {
                8L
              }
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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/571
   *
   * The title's pin is there only where popups have windows of their own, so not on Android. A
   * click pins the popup, and it is still pinned when it is opened again.
   */
  @Test
  fun thePinIsInTheTitleWhereAPopupCanMove() {
    popup { onAllNodesWithContentDescription("Pin").assertCountEquals(0) }
    try {
      popup(host = FramingHost) {
        onNodeWithContentDescription("Pin").performClick()
        waitForIdle()
        assertTrue(ConnectionPopupState.isDetached)
        val pin = onNodeWithContentDescription("Unpin").fetchSemanticsNode().boundsInRoot
        val title = boundsOfText("Backend Status Details")
        // The title is in the middle of the room left of the pin's panel, 32 wide.
        assertEquals(500f - 12, pin.right - ((title.left + title.right).value - (500 - 32)) / 2, 1f)
      }
      popup(host = FramingHost) { onAllNodesWithContentDescription("Unpin").assertCountEquals(1) }
    } finally {
      ConnectionPopupState.loadState(null)
    }
  }

  private object FramingHost : PopupHost by WindowLayerPopupHost {
    override val framesPopups = true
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
   * Bug: https://github.com/safeuq/ideate-editor/issues/567
   *
   * The places of the Settings tab's rows, as measured in JetBrains Client: the field is 226 × 34
   * with the 3 around it, the buttons 34 high.
   */
  @Test
  fun theSettingsAreWhereTheyAreInJetBrainsClient() {
    val clicked = mutableListOf<String>()
    popup(
      details = ConnectionDetails(null, listOf(PanelTab("Settings", settings))),
      onClick = { clicked += it.text },
    ) {
      onNode(hasSetTextAction()).performTextInput("3000")
      assertEquals("3000", heapSize.text)
      val text = boundsOfText("Heap ".repeat(40))
      val field = onNode(hasSetTextAction()).getBoundsInRoot()
      val label = boundsOfText("Size:")
      val tip = boundsOfText("Tip")
      val save = onNodeWithText("Save").getBoundsInRoot()
      val restart = onNodeWithText("Save and restart").getBoundsInRoot()
      assertEquals(true, text.bottom - text.top > 30.dp, "The text is on one line")
      // 5 between the rows and the margin's 20; the label is in the middle of the row's 34.
      val middle = (label.top + label.bottom) / 2 - text.bottom
      assertEquals(true, middle in 41.5.dp..42.5.dp, "The field's row is $middle below")
      assertEquals(text.left + 3.dp, tip.left)
      assertEquals(text.left + 3.dp, save.left)
      assertEquals(28.dp, save.bottom - save.top)
      // 34 of the row, its margin 10, 5, the tip's 20, 5 and the button's 3.
      assertEquals(
        5.dp + 20.dp + 34.dp + 10.dp + 5.dp + 20.dp + 5.dp + 3.dp,
        save.top - text.bottom,
      )
      assertEquals(11.dp, restart.left - save.right)
      assertEquals(true, field.left > label.right)
      onNodeWithText("Save and restart").performClick()
      assertEquals(listOf("Save and restart"), clicked)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/569
   *
   * As measured in JetBrains Client: 8 from the popup's side (its border 3), rows of 22. The
   * backend sends the text again every two seconds, which must not scroll it back to the top.
   */
  @Test
  fun theOutputIsAnEditorThatStaysWhereItWasScrolled() {
    fun output(lines: Int) =
      ConnectionDetails(
        PanelText("", "Header"),
        listOf(PanelTab("Output", PanelReadOnlyText((1..lines).joinToString("\n") { "Line $it" }))),
      )
    var shown by mutableStateOf(output(40))
    popup(currentDetails = { shown }) {
      val first = boundsOfText("Line 1")
      assertEquals(8.dp, first.left - boundsOfText("Header").left)
      assertEquals(22.dp, boundsOfText("Line 2").top - first.top)
      onNodeWithText("Line 40").performScrollTo()
      val scrolled = boundsOfText("Line 40").top
      shown = output(41)
      waitForIdle()
      assertEquals(scrolled, boundsOfText("Line 40").top)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/567
   *
   * The backend fills a tab once it hears that it is selected, the first one too.
   */
  @Test
  fun theBackendHearsWhichTabShows() {
    val shown = mutableListOf<Int>()
    val empty = PanelGrid(vertical = true, emptyList())
    popup(
      details =
        ConnectionDetails(null, listOf(PanelTab("One", empty, 0), PanelTab("Two", empty, 3))),
      onSelect = { shown += it.index },
    ) {
      onNodeWithText("Two").performClick()
      waitForIdle()
      assertEquals(listOf(0, 3), shown)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/567
   *
   * On a phone the field gives way, so the unit after it stays in the popup. Without a connection
   * nothing can be saved.
   */
  @Test
  fun aPhoneShowsTheWholeSettingsRow() {
    val long =
      row(PanelText("", "Maximum heap size:"), PanelTextField(heapSize), PanelText("", "MiB -Xmx"))
    val details =
      ConnectionDetails(null, listOf(PanelTab("Settings", PanelMargin(25, 0, 25, 0, long))))
    var unitWidth = 0.dp
    popup(details = details) {
      unitWidth = boundsOfText("MiB -Xmx").let { it.right - it.left }
    }
    popup(width = 392, details = details) {
      val unit = boundsOfText("MiB -Xmx")
      assertEquals(unitWidth, unit.right - unit.left, "The unit is cut off")
      assertEquals(true, unit.right <= (392 - 41).dp)
      assertEquals(boundsOfText("Maximum heap size:").top, unit.top)
    }
    popup(
      disconnected = true,
      details = ConnectionDetails(null, listOf(PanelTab("Settings", settings))),
    ) {
      onNodeWithText("Save").assertIsNotEnabled()
    }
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
