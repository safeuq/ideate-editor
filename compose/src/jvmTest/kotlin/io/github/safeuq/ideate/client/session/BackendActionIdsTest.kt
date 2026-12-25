package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.BeBackendIdeAction
import com.jetbrains.rd.ide.model.ActionBehaviourSpecificationModel
import com.jetbrains.rd.ide.model.ActionModel
import com.jetbrains.rd.ide.model.ActionRegistrationUpdate
import com.jetbrains.rd.ide.model.ActionStubModel
import com.jetbrains.rd.ide.model.AsyncActionGroupExpandResponse
import com.jetbrains.rd.ide.model.GroupIdAndChildrenModel
import com.jetbrains.rd.ide.model.OwnerAccessRequirementsModel
import com.jetbrains.rd.ide.model.PresentationModel
import com.jetbrains.rd.ide.model.asyncActionsModel
import com.jetbrains.rd.ide.model.toolWindowModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.addToolWindow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.fail

/** Which dynamic action ids the backend is told to keep, and when they are given back. */
class BackendActionIdsTest {
  private val backendActionIds = BackendActionIds()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/615
   *
   * The backend forgets an id it made up after 30 s unless the client says it uses it. The fixed
   * ids need no word.
   */
  @Test
  fun aDynamicIdIsConfirmedOnce() {
    val actions = listOf(action("d@:253:Forward"), action("CloseContent"))
    backendActionIds.registerActions(actions)
    val update = assertNotNull(backendActionIds.drainDynamicActionUpdates())
    assertEquals(listOf("d@:253:Forward"), update.added)
    assertEquals(emptyList(), update.removed)
    // The next answer brings the same id again.
    backendActionIds.registerActions(listOf(action("d@:253:Forward")))
    assertNull(backendActionIds.drainDynamicActionUpdates())
    assertEquals(2, actions.size) // Holds the actions until here.
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/615
   *
   * The backend keeps a confirmed action until the connection ends, so an id nothing holds any more
   * goes back. Not while one of two holders is left, e.g. a second project's menu.
   */
  @Test
  fun anIdGoesBackWhenNothingHoldsIt() {
    // In a list: a local variable can keep its object until the test returns.
    val holders = MutableList(2) { action("d@:253:Forward") }
    backendActionIds.registerActions(holders)
    assertEquals("d@:253:Forward", backendActionIds.drainDynamicActionUpdates()?.added?.single())

    holders.removeFirst()
    collectGarbage()
    assertNull(backendActionIds.drainDynamicActionUpdates())

    holders.clear()
    collectGarbage()
    val update = backendActionIds.drainDynamicActionUpdates()
    assertEquals(listOf("d@:253:Forward"), update?.removed)
    assertEquals(emptyList(), update?.added)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/615
   *
   * A tool window's header buttons come when the project opens, the run widget's in an answer. Both
   * are confirmed at once, also while the window is hidden.
   */
  @Test
  fun headerAndRunWidgetButtonsAreConfirmed() {
    FakeBackend().use { fakeBackend ->
      fakeBackend.backend { protocol ->
        protocol.asyncActionsModel.expandGroup.set { request ->
          if (request.place != RunToolbar.PLACE) error("no other menu in this test")
          AsyncActionGroupExpandResponse(
            emptyList(),
            listOf(
              GroupIdAndChildrenModel("RunToolbarMainActionGroup", listOf(button("d@:2:Run"))),
            ),
            emptyList(),
          )
        }
        val solution = protocol.addSolution(1, "/home/demo")
        addToolWindow(solution, "Database")
        solution.toolWindowModel.availableToolWindows["Database"]!!
          .headerToolbar
          .set(listOf(BeBackendIdeAction(button("d@:1:New"), false)))
      }
      fakeBackend.settle()
      fakeBackend.session("/home/demo")
      fakeBackend.settle()
      var update: ActionRegistrationUpdate? = null
      fakeBackend.client {
        update = fakeBackend.connection.backendActionIds.drainDynamicActionUpdates()
      }
      assertEquals(listOf("d@:1:New", "d@:2:Run"), update?.added?.sorted())
    }
  }

  private fun button(id: String) =
    ActionModel(
      PresentationModel(0x3, id, null, null, emptyList(), false),
      emptyList(),
      OwnerAccessRequirementsModel(),
      ActionBehaviourSpecificationModel.BackendOnly,
      false,
      false,
      false,
      id,
    )

  /** As the wire makes it: a string of its own, not the one in this class. */
  private fun action(id: String) = ActionStubModel("", String(id.toCharArray()))

  /** Runs the collector until it has collected an object made here. */
  private fun collectGarbage() {
    val canary = java.lang.ref.WeakReference(Any())
    repeat(100) {
      System.gc()
      if (canary.get() == null) return
      Thread.sleep(20)
    }
    fail("Nothing was collected")
  }
}
