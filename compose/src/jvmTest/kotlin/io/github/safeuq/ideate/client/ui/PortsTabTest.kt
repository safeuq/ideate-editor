package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.jetbrains.ide.model.uiautomation.BeAlignment
import com.jetbrains.ide.model.uiautomation.BeBackendIdeAction
import com.jetbrains.ide.model.uiautomation.BeButtonStyle
import com.jetbrains.ide.model.uiautomation.BeChangeOwnerSize
import com.jetbrains.ide.model.uiautomation.BeColumnDefinition
import com.jetbrains.ide.model.uiautomation.BeCommonBehavior
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeDock
import com.jetbrains.ide.model.uiautomation.BeEmptyText
import com.jetbrains.ide.model.uiautomation.BeGrid
import com.jetbrains.ide.model.uiautomation.BeGridElement
import com.jetbrains.ide.model.uiautomation.BeIcon
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeLink
import com.jetbrains.ide.model.uiautomation.BeMargin
import com.jetbrains.ide.model.uiautomation.BeMarginItem
import com.jetbrains.ide.model.uiautomation.BeMarginModifier
import com.jetbrains.ide.model.uiautomation.BeMarginType
import com.jetbrains.ide.model.uiautomation.BePredefinedBehaviorButton
import com.jetbrains.ide.model.uiautomation.BeRichText
import com.jetbrains.ide.model.uiautomation.BeShowBorders
import com.jetbrains.ide.model.uiautomation.BeSizingType
import com.jetbrains.ide.model.uiautomation.BeStyleControl
import com.jetbrains.ide.model.uiautomation.BeTextBox
import com.jetbrains.ide.model.uiautomation.BeTextBoxSettings
import com.jetbrains.ide.model.uiautomation.BeToolbar
import com.jetbrains.ide.model.uiautomation.BeTreeConfiguration
import com.jetbrains.ide.model.uiautomation.BeTreeGrid
import com.jetbrains.ide.model.uiautomation.BeTreeGridLine
import com.jetbrains.ide.model.uiautomation.BeTreeSelection
import com.jetbrains.ide.model.uiautomation.BeUnitSize
import com.jetbrains.ide.model.uiautomation.BeUserAction
import com.jetbrains.ide.model.uiautomation.ChildOffsetSize
import com.jetbrains.ide.model.uiautomation.DoubleClickBehavior
import com.jetbrains.ide.model.uiautomation.GridOrientation
import com.jetbrains.ide.model.uiautomation.ToolbarStyle
import com.jetbrains.ide.model.uiautomation.UpdateSourceTrigger
import com.jetbrains.ide.model.uiautomation.ValidationResult
import com.jetbrains.ide.model.uiautomation.ValidationStates
import com.jetbrains.rd.ide.model.ActionBehaviourSpecificationModel
import com.jetbrains.rd.ide.model.ActionRegistrationUpdate
import com.jetbrains.rd.ide.model.EffectStyle
import com.jetbrains.rd.ide.model.FontStyle
import com.jetbrains.rd.ide.model.GroupModel
import com.jetbrains.rd.ide.model.IconUpdate
import com.jetbrains.rd.ide.model.ImageIconModel
import com.jetbrains.rd.ide.model.ImageIconModelId
import com.jetbrains.rd.ide.model.OwnerAccessRequirementsModel
import com.jetbrains.rd.ide.model.PresentationModel
import com.jetbrains.rd.ide.model.RichStringModel
import com.jetbrains.rd.ide.model.RichTextModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerToolbarGroups
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.connectionPanel
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.UiDensity
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The connection popup's Ports tab, with the controls `PortForwardingGatewayTab` builds. Its places
 * are JetBrains Client's (plans/connection-widget.md).
 */
@OptIn(ExperimentalTestApi::class)
class PortsTabTest {
  private val density = Islands.density
  private val fakeBackend = FakeBackend()
  private val clicked = CopyOnWriteArrayList<String>()
  private val root = BeTreeGridLine(emptyList())
  private val cancel = predefined(BeCommonBehavior.DIALOG_CANCEL_BUTTON, "Cancel")
  private val save = predefined(BeCommonBehavior.DIALOG_ACCEPT_BUTTON, "Apply")

  @BeforeTest fun desktopSizes() = run { Islands.density = UiDensity.NORMAL }

  @AfterTest
  fun close() {
    Islands.density = density
    fakeBackend.close()
  }

  private fun click(name: String) =
    BeUserAction().also { action -> action.click.advise(Lifetime.Eternal) { clicked += name } }

  private fun icon(id: Long, path: String) =
    ImageIconModel(ImageIconModelId(id, path, "com.intellij", ""), 16, 16, 2, null)

  private fun label(value: String) = BeLabel(false).apply { text.set(value) }

  private fun predefined(behavior: BeCommonBehavior, name: String) =
    BePredefinedBehaviorButton(behavior, click(name), label(name), BeButtonStyle.DEFAULT)

  private fun rich(value: String) =
    RichTextModel(
      listOf(RichStringModel(value, null, null, null, EffectStyle.None, FontStyle.Regular)),
    )

  private fun prefix(value: String) =
    BeStyleControl(BeRichText(false).apply { text.set(rich(value)) }).apply {
      fun item(size: Int) = BeMarginItem(BeMarginType.OnePx, size)
      margin.set(BeMarginModifier(BeMargin(item(20), item(0), item(20), item(0))))
    }

  private fun grid(orientation: GridOrientation, vararg cells: BeControl) =
    BeGrid(orientation, BeMarginType.DefaultIntercellSpacing).apply {
      items.set(
        cells.map { BeGridElement(it, BeUnitSize(BeSizingType.Fit, 1), BeAlignment.Left) },
      )
    }

  private fun box() = BeTextBox(BeTextBoxSettings(UpdateSourceTrigger.TextChanged))

  /** A row as `ForwardedPortUiData` builds it; [to] stands in Forwarded To. */
  private inner class Port(state: String, val to: BeControl = box()) {
    val from = box()
    val line =
      BeTreeGridLine(
        listOf(
          BeIcon().apply {
            icon.set(
              icon(1, "expui/status/info.svg"),
            )
            tooltip.set(state)
          },
          prefix("Remote"),
          from,
          BeRichText(false).apply { text.set(rich("→")) },
          prefix("local"),
          grid(GridOrientation.Horizontal, to),
          box(),
        ),
      )
  }

  private fun tab(): BeControl {
    fun column(unit: BeSizingType, alignment: BeAlignment = BeAlignment.Left) =
      BeColumnDefinition("", BeUnitSize(unit, 1), alignment, false)
    val fit = BeSizingType.Fit
    val fill = BeSizingType.Fill
    val table =
      BeTreeGrid(
        root,
        BeTreeConfiguration(
          listOf(
            column(fit),
            column(fit, BeAlignment.Right),
            column(fill),
            column(fit),
            column(fit, BeAlignment.Right),
            column(fill),
            column(fill),
          ),
          BeTreeSelection.Single,
          false,
          ChildOffsetSize.DEFAULT,
          true,
          false,
          BeShowBorders.All,
          true,
          null,
          false,
          DoubleClickBehavior.DEFAULT_IDE,
          0,
          BeChangeOwnerSize.NONE,
        ),
      )
    table.emptyText.set(BeEmptyText(rich("No ports forwarded"), rich(""), emptyList(), emptyList()))
    val add =
      GroupModel(
        false,
        PresentationModel(
          0x3,
          "Add",
          IconUpdate(
            icon(2, "expui/general/add.svg"),
          ),
          null,
          emptyList(),
          false,
        ),
        emptyList(),
        OwnerAccessRequirementsModel(),
        ActionBehaviourSpecificationModel.BackendOnly,
        false,
        false,
        false,
        ADD,
      )
    val toolbar = BeToolbar(table, BeDock.TOP, ToolbarStyle.DEFAULT)
    toolbar.leftItems.add(BeBackendIdeAction(add, false))
    toolbar.leftItems.add(predefined(BeCommonBehavior.TABLE_DELETE, "Delete"))
    cancel.enabled.set(false)
    return BeStyleControl(
        grid(
          GridOrientation.Vertical,
          toolbar,
          grid(GridOrientation.Horizontal, cancel, save),
        ),
      )
      .apply {
        fun item(size: Int) = BeMarginItem(BeMarginType.OnePx, size)
        margin.set(BeMarginModifier(BeMargin(item(10), item(0), item(10), item(5))))
      }
  }

  private fun ports(
    vararg rows: Port,
    width: Int = 1000,
    disconnected: Boolean = false,
    check: ComposeUiTest.(ClientSession) -> Unit,
  ) {
    fakeBackend.backend { protocol ->
      protocol.answerToolbarGroups(mapOf(ADD to listOf(DIRECT, REVERSE)))
      protocol.connectionPanel(protocol.addSolution(1, "/work/alpha"), ports = tab())
      rows.forEach { root.children.add(it.line) }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    showUi(
      width,
      600,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalDensity provides Density(1f),
        ) {
          val details by session.connectionDetails.collectAsState()
          details?.let {
            ConnectionDetailsPopup(
              it,
              disconnected,
              narrow = width < 600,
              onType = session::popupType,
              onClick = session::clickPanelButton,
              onLink = session::clickPanelLink,
              onSelectRow = session::selectPanelRow,
              onToolbarButton = session::panelMenu,
            ) {
              8L
            }
          }
        }
      },
    ) {
      onNodeWithText("Ports").performClick()
      settle()
      check(session)
    }
  }

  private fun ComposeUiTest.settle() {
    waitForIdle()
    fakeBackend.settle()
    waitForIdle()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/568 */
  @Test
  fun anEmptyTabIsAsInJetBrainsClient() = ports {
    val add = onNodeWithContentDescription("Add").getBoundsInRoot()
    val delete = onNodeWithContentDescription("Delete").getBoundsInRoot()
    val panel = boundsOfText("Backend Status Details")
    assertEquals(26.dp to 24.dp, (add.right - add.left) to (add.bottom - add.top))
    assertEquals(26.dp, delete.left - add.left)
    assertEquals(true, panel.top < add.top)
    val empty = boundsOfText("No ports forwarded")
    val cancel = onNodeWithText("Cancel").getBoundsInRoot()
    val apply = onNodeWithText("Apply").getBoundsInRoot()
    // The table goes from 5 under the buttons to 5 and the focus ring's 3 above Cancel.
    val top = add.bottom + 5.dp
    val height = cancel.top - 8.dp - top
    val middle = (empty.top + empty.bottom) / 2 - top
    assertEquals(true, middle > height / 3 && middle < height * 0.4f, "$middle of $height")
    assertEquals(72.dp, cancel.right - cancel.left)
    assertEquals(11.dp, apply.left - cancel.right)
    // The popup's 430, the panel's 5 and the focus ring's 3.
    assertEquals(422.dp, cancel.bottom)
    onNodeWithText("Cancel").assertIsNotEnabled()
    onNodeWithText("Apply").performClick()
    settle()
    assertEquals(listOf("Apply"), clicked)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/568
   *
   * Both ways are offered, also this device's ports to the backend (issue 607).
   */
  @Test
  fun addOffersTheBackendsTwoWays() = ports {
    onNodeWithContentDescription("Add").performClick()
    settle()
    onAllNodesWithText(DIRECT).assertCountEquals(1)
    onNodeWithText(DIRECT).assertIsEnabled()
    onNodeWithText(REVERSE).assertIsEnabled()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/568
   *
   * The backend forgets Add's id 30 s after it sent it unless the client says it uses it; Add's
   * menu was empty then.
   */
  @Test
  fun theBackendHearsThatAddIsInUse() = ports {
    var update: ActionRegistrationUpdate? = null
    fakeBackend.client {
      update = fakeBackend.connection.backendActionIds.drainDynamicActionUpdates()
    }
    assertEquals(listOf(ADD), update?.added)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/568
   *
   * The backend adds the row; its first field takes what is typed at once, and Cancel is enabled.
   */
  @Test
  fun aNewRowTakesThePort() = ports {
    val port = Port("Port is not forwarded yet.")
    fakeBackend.backend {
      root.children.add(port.line)
    }
    settle()
    fakeBackend.backend {
      port.line.isSelected.set(true)
      cancel.enabled.set(true)
      save.enabled.set(false)
    }
    settle()
    onAllNodesWithText("No ports forwarded").assertCountEquals(0)
    onNodeWithContentDescription("Port is not forwarded yet.").assertExists()
    onNodeWithText("Cancel").assertIsEnabled()
    onNodeWithText("Apply").assertIsNotEnabled()
    val fields = onAllNodes(hasSetTextAction())
    fields.assertCountEquals(3)
    fields[0].assertIsFocused()
    fields[0].performTextInput("18123")
    settle()
    fakeBackend.backend { assertEquals("18123", port.from.text.value) }

    // JetBrains Client's columns: the three fields share what the others leave.
    val from = fields[0].getBoundsInRoot()
    val to = fields[1].getBoundsInRoot()
    val name = fields[2].getBoundsInRoot()
    assertEquals(24.dp, from.bottom - from.top)
    assertEquals(from.right - from.left, to.right - to.left)
    // 4 inside each cell's edge.
    assertEquals(to.right + 8.dp, name.left)
    val remote = boundsOfText("Remote")
    val local = boundsOfText("local")
    assertEquals(26.dp, from.left - remote.right)
    assertEquals(true, local.left > from.right && to.left - local.right == 26.dp)

    fakeBackend.backend {
      port.from.validationResult.set(
        ValidationResult(ValidationStates.validationError, "Invalid port"),
      )
    }
    settle()
    onNodeWithText("Invalid port").assertExists()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/617
   *
   * The backend checks a port only when asked to: when its cell opens and after each change. The
   * check of the empty port is what disables Apply.
   */
  @Test
  fun anOpenedCellAsksForTheCheck() = ports {
    val port = Port("Port is not forwarded yet.")
    val checked = mutableListOf<String>()
    fakeBackend.backend {
      root.children.add(port.line)
    }
    settle()
    fakeBackend.backend { protocol ->
      port.from.revalidate.advise(protocol.lifetime) {
        checked += port.from.text.value
        save.enabled.set(port.from.text.value.isNotEmpty())
      }
      port.line.isSelected.set(true)
    }
    settle()
    fakeBackend.backend { assertEquals(listOf(""), checked) }
    onNodeWithText("Apply").assertIsNotEnabled()
    onAllNodes(hasSetTextAction())[0].performTextInput("18123")
    settle()
    fakeBackend.backend { assertEquals(listOf("", "18123"), checked) }
    onNodeWithText("Apply").assertIsEnabled()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/568
   *
   * Delete removes the backend's selected row, so only one may be selected.
   */
  @Test
  fun aClickSelectsOneRow() {
    val first = Port("Forwarded")
    val second = Port("Forwarded")
    first.line.isSelected.set(true)
    first.from.text.set("8001")
    second.from.text.set("8002")
    ports(first, second) {
      onNode(hasSetTextAction() and hasText("8002")).requestFocus()
      settle()
      fakeBackend.backend {
        assertEquals(listOf(false, true), root.children.map { it.isSelected.value })
      }
      onNodeWithContentDescription("Delete").performClick()
      settle()
      assertEquals(listOf("Delete"), clicked)
      fakeBackend.backend { root.children.remove(second.line) }
      settle()
      onAllNodesWithText("8002").assertCountEquals(0)
      onAllNodesWithText("Remote").assertCountEquals(1)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/568
   *
   * A forwarded port can't be edited and has a link; one that failed says why in its row.
   */
  @Test
  fun aForwardedPortHasALinkAndAFailedOneItsReason() {
    val forwarded =
      Port("Forwarded", BeLink(label(""), "localhost:8001", label(""), click("link"), false, false))
    forwarded.from.text.set("8001")
    forwarded.from.enabled.set(false)
    ports(forwarded, Port("Error", label("Address already in use")), width = 400) {
      onNodeWithText("8001").assertIsNotEnabled()
      onNodeWithText("localhost:8001").performClick()
      settle()
      assertEquals(listOf("link"), clicked)
      val reason = boundsOfText("Address already in use")
      assertTrue(reason.right <= 400.dp && reason.right - reason.left > 20.dp)
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/568 */
  @Test
  fun withoutAConnectionNothingCanBeChanged() {
    val port = Port("Forwarded").apply { from.text.set("8001") }
    ports(port, disconnected = true) {
      onNodeWithText("Apply").assertIsNotEnabled()
      onNodeWithText("8001").assertIsNotEnabled()
      onNodeWithContentDescription("Delete").performClick()
      settle()
      assertEquals(emptyList(), clicked)
    }
  }

  private companion object {
    const val ADD = "d@:1:DefaultActionGroup:0"
    const val DIRECT = "d@:2:PortForwardingGatewayTab\$actionDirectForward\$1:0"
    const val REVERSE = "d@:3:PortForwardingGatewayTab\$actionReverseForward\$1:0"
  }
}
