package io.github.safeuq.ideate.client.session

import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BePosition
import com.jetbrains.ide.model.uiautomation.uIAutomationInteractionModel
import com.jetbrains.rd.ide.model.ActionReferenceModel
import com.jetbrains.rd.ide.model.AsyncActionGroupExpandResponse
import com.jetbrains.rd.ide.model.BeAbstractPopup
import com.jetbrains.rd.ide.model.BeActionMenu
import com.jetbrains.rd.ide.model.BePopupPositionDirectTransferContext
import com.jetbrains.rd.ide.model.LxPoint
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addLuxPanel
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showBackendPopup
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Where the backend's popups ([BackendPopups]) open. */
class BackendPopupPlaceTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/71
   *
   * A popup the backend placed at a point of a Lux panel (the welcome panel's New ▾: lux 3, (17,
   * 91)) opens there, at the panel's place in the window plus the point, not at the top.
   */
  @Test
  fun aPopupOpensWhereTheBackendPlacedIt() {
    lateinit var popup: BeAbstractPopup
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/home/demo").projectId
      protocol.addLuxPanel(3).position.set(LxPoint(40.0, 100.0))
      popup =
        protocol.showBackendPopup(
          7,
          project,
          BeLabel(false),
          BePopupPositionDirectTransferContext(3, 17, 91, BePosition.BOTTOM),
        )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { popup.loaded.fire(Unit) }
    fakeBackend.settle()
    assertEquals(
      listOf(LxPoint(57.0, 191.0)),
      session.state.value.backendPopups.map { it.anchor },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/180
   *
   * A menu the backend opens itself from a Lux panel outside any tool window (BeActionMenu with a
   * `BePopupPositionDirectTransferContext`) opens where the backend placed it, as its popups do,
   * not in the middle of the window.
   */
  @Test
  fun aBackendMenuFromAPanelOpensWhereTheBackendPlacedIt() {
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo")
      protocol.addLuxPanel(3).position.set(LxPoint(40.0, 100.0))
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.uIAutomationInteractionModel.contextMenu.set(
        BeActionMenu(
          ActionReferenceModel("WelcomeScreen.NewMenu"),
          AsyncActionGroupExpandResponse(emptyList(), emptyList(), emptyList()),
          "WelcomeScreen",
          BePopupPositionDirectTransferContext(3, 17, 91, BePosition.BOTTOM),
        ),
      )
    }
    fakeBackend.settle()
    assertEquals(DpOffset(57.dp, 191.dp), session.state.value.contextMenu?.anchor)
  }
}
