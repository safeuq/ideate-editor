package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.DialogResult
import com.jetbrains.ide.model.uiautomation.uIAutomationInteractionModel
import com.jetbrains.rd.ide.model.BeAbstractPopup
import com.jetbrains.rd.ide.model.BeListPopupLine
import com.jetbrains.rd.ide.model.BePopupPositionScreenPointContext
import com.jetbrains.rd.ide.model.WizardPopupContent
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showBackendListPopup
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * A choice in a list popup of the backend's ([BackendPopups]), e.g. New ▾ on the welcome project.
 */
class BackendListPopupTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/69
   *
   * A chosen row fires its signal and leaves the result to the backend; once the backend closes the
   * popup, the client removes it from `activePopups`, which is when the backend runs the action.
   */
  @Test
  fun aChoiceRunsOnceTheBackendClosesThePopup() {
    lateinit var popup: BeAbstractPopup
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/home/demo").projectId
      popup = protocol.showBackendListPopup(7, project, "New", "File", "Markdown File")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    val chosen = mutableListOf<Int>()
    fakeBackend.backend {
      val lines = (popup.content as WizardPopupContent).step.items
      lines.forEachIndexed { index, line ->
        (line as BeListPopupLine).signal.advise(Lifetime.Eternal) { chosen += index }
      }
      popup.loaded.fire(Unit)
    }
    fakeBackend.settle()
    val list = session.state.value.backendPopups.single().items.single() as PopupList
    session.popupSelect(list, list.rows.single { it.text == "Markdown File" })
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      assertEquals(listOf(1), chosen)
      assertNotEquals(DialogResult.OK, popup.result.valueOrNull, "the backend sets the result")
      assertTrue(7 in protocol.uIAutomationInteractionModel.activePopups)
      popup.result.set(DialogResult.CLOSE)
    }
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      assertFalse(7 in protocol.uIAutomationInteractionModel.activePopups, "the action runs now")
    }
    assertEquals(emptyList(), session.state.value.backendPopups)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/518
   *
   * On a phone held upright the run widget's ⋮ popup ends with a row of the client's own (Backend
   * Status Details). Only the popup the backend places at the click gets it, once; a choice closes
   * the popup and sends the backend no choice.
   */
  @Test
  fun thePopupOfAToolbarButtonEndsWithTheClientsRow() {
    lateinit var other: BeAbstractPopup
    lateinit var more: BeAbstractPopup
    lateinit var next: BeAbstractPopup
    fun atTheClick() = BePopupPositionScreenPointContext(300, 20)
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/home/demo").projectId
      other = protocol.showBackendListPopup(7, project, "Other", "First")
      more = protocol.showBackendListPopup(8, project, "", "Edit…", position = atTheClick())
      next = protocol.showBackendListPopup(9, project, "", "Second", position = atTheClick())
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    var opened = 0
    session.runToolbarAction(
      MORE_RUN_ACTIONS,
      clientRow = PopupRow(null, "Backend Status Details") { opened++ },
    )
    fakeBackend.settle()
    fakeBackend.backend { listOf(other, more, next).forEach { it.loaded.fire(Unit) } }
    fakeBackend.settle()
    fun lists() = session.state.value.backendPopups.map { it.items.single() as PopupList }
    assertEquals(
      listOf(listOf("First"), listOf("Edit…", "Backend Status Details"), listOf("Second")),
      lists().map { list -> list.rows.map { it.text } },
    )
    fakeBackend.backend { next.result.set(DialogResult.CLOSE) }
    fakeBackend.settle()
    val list = lists().last()
    session.popupSelect(list, list.rows.last())
    fakeBackend.settle()
    assertEquals(1, opened)
    assertEquals(listOf(listOf("First")), lists().map { each -> each.rows.map { it.text } })
  }
}
