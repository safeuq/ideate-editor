package io.github.safeuq.ideate.client.session

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import com.jetbrains.codeWithMe.model.codeWithMeExternalSystemNotificationModel
import com.jetbrains.rd.ide.model.AsyncActionUpdateRequest
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.Solution
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerToolbarGroups
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.recordActionCalls
import io.github.safeuq.ideate.client.ui.showsFloatingToolbar
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The editor's floating toolbar (`EditorFloatingToolbar`; JetBrains Client's
 * `FrontendFloatingToolbarProvider` for Load Maven/Gradle Changes): the boxes from the backend's
 * groups, docs/plans/editor-floating-toolbar.md.
 */
class FloatingToolbarTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  private val refreshGroup = "ExternalSystem.ProjectRefreshActionGroup"
  private val refreshActions =
    listOf("ExternalSystem.ProjectRefreshAction", "ExternalSystem.HideProjectRefreshAction")

  private fun openBuildFile(
    groups: Map<String, List<String>>,
    asked: MutableList<AsyncActionUpdateRequest> = CopyOnWriteArrayList(),
    calls: MutableList<RdCallActionRequest> = CopyOnWriteArrayList(),
  ): Pair<Solution, ClientSession> {
    lateinit var solution: Solution
    fakeBackend.backend { protocol ->
      solution = protocol.addSolution(1, "/home/demo")
      protocol.recordActionCalls(calls)
      protocol.answerToolbarGroups(groups, asked)
      protocol.openDocument(solution.projectId, "/home/demo/build.gradle.kts", "plugins {}\n")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    return solution to session
  }

  private fun ClientSession.boxes() =
    state.value.floatingToolbars.map { box -> box.autoHide to box.items.map { it.label } }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/443
   *
   * The Load Changes box shows while the backend's `isNotificationVisible` is true, as
   * `FrontendFloatingToolbarProvider` does, and goes when it turns false.
   */
  @Test
  fun theLoadChangesBoxFollowsTheBackendsNotification() {
    val (solution, session) = openBuildFile(mapOf(refreshGroup to refreshActions))
    assertEquals(emptyList(), session.boxes())
    fakeBackend.backend {
      solution.codeWithMeExternalSystemNotificationModel.isNotificationVisible.set(true)
    }
    fakeBackend.settle()
    assertEquals(listOf(false to refreshActions), session.boxes())
    fakeBackend.backend {
      solution.codeWithMeExternalSystemNotificationModel.isNotificationVisible.set(false)
    }
    fakeBackend.settle()
    assertEquals(emptyList(), session.boxes())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/443
   *
   * The open-in-browser group is asked for in the editor's context; with actions it gives a box
   * that hides by itself, and an empty group (`EditorContextBarMenu`) gives none.
   */
  @Test
  fun aBrowserGroupWithActionsGivesAnAutoHidingBox() {
    val asked = CopyOnWriteArrayList<AsyncActionUpdateRequest>()
    val (_, session) =
      openBuildFile(mapOf("OpenInBrowserEditorContextBarGroup" to listOf("Chrome")), asked)
    assertEquals(listOf(true to listOf("Chrome")), session.boxes())
    val request = asked.single { it.actionId == "OpenInBrowserEditorContextBarGroup" }
    assertEquals("ContextToolbar", request.place)
    assert("build.gradle.kts" in request.timestampSetModel.toString()) {
      request.timestampSetModel.toString()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/443
   *
   * A click on a box's button runs the backend action in the `ContextToolbar` place.
   */
  @Test
  fun aClickRunsTheActionInTheContextToolbarPlace() {
    val calls = CopyOnWriteArrayList<RdCallActionRequest>()
    val (solution, session) = openBuildFile(mapOf(refreshGroup to refreshActions), calls = calls)
    fakeBackend.backend {
      solution.codeWithMeExternalSystemNotificationModel.isNotificationVisible.set(true)
    }
    fakeBackend.settle()
    session.state.value.floatingToolbars.single().items.first().onClick()
    fakeBackend.settle()
    assertEquals(
      listOf("ExternalSystem.ProjectRefreshAction" to "ContextToolbar"),
      calls.map { it.actionId to it.actionPlace },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/443
   *
   * Compose's repeated Move at the same spot (the box's own layout change) must not keep it shown.
   */
  @Test
  fun onlyAMoveToANewSpotShowsTheBox() {
    val spot = Offset(10f, 20f)
    assertTrue(
      showsFloatingToolbar(PointerEventType.Move, PointerType.Mouse, spot, Offset(9f, 20f)),
    )
    assertFalse(showsFloatingToolbar(PointerEventType.Move, PointerType.Mouse, spot, spot))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/443
   *
   * D12: a touch press shows the box, a mouse press does not (IntelliJ shows it on moves only).
   */
  @Test
  fun aTouchPressShowsTheBoxButAMousePressDoesNot() {
    val spot = Offset(10f, 20f)
    assertTrue(showsFloatingToolbar(PointerEventType.Press, PointerType.Touch, spot, spot))
    assertFalse(showsFloatingToolbar(PointerEventType.Press, PointerType.Mouse, spot, spot))
  }
}
