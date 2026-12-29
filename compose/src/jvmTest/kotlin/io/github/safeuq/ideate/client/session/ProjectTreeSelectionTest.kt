package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.RdProjectViewAsyncPane
import com.jetbrains.codeWithMe.model.projectViewModel
import com.jetbrains.rd.ide.model.ActionBehaviourSpecificationModel
import com.jetbrains.rd.ide.model.ActionModel
import com.jetbrains.rd.ide.model.ActionTimestampSetModel
import com.jetbrains.rd.ide.model.AsyncActionUpdateRequest
import com.jetbrains.rd.ide.model.OwnerAccessRequirementsModel
import com.jetbrains.rd.ide.model.PresentationModel
import com.jetbrains.rd.ide.model.ProjectTimestampModel
import com.jetbrains.rd.ide.model.ProjectViewTimestampModel
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.Solution
import com.jetbrains.rd.ide.model.asyncActionsModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addProjectPane
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerToolbarGroups
import io.github.safeuq.ideate.client.testing.projectRow
import io.github.safeuq.ideate.client.testing.recordActionCalls
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The row the Project window shows as selected is the one the backend has selected, and without one
 * no action reaches the backend as Project's: it would take its own selection, the project's
 * folder, and delete that.
 */
class ProjectTreeSelectionTest {
  private val fakeBackend = FakeBackend()
  private val calls = CopyOnWriteArrayList<RdCallActionRequest>()
  private val asked = CopyOnWriteArrayList<AsyncActionUpdateRequest>()
  private lateinit var pane: RdProjectViewAsyncPane
  private lateinit var solution: Solution

  @AfterTest fun closeBackend() = fakeBackend.close()

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1137 */
  @Test
  fun theProjectsFolderIsSelectedFromTheStart() {
    val session = session()
    assertEquals(listOf(ROOT), session.state.value.tree.selectedRows)
    assertEquals(ROOT, pane.selection.value)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1137 */
  @Test
  fun theRowTheBackendHasSelectedIsShown() {
    val session = session(selectedOnTheBackend = A)
    assertEquals(listOf(A), session.state.value.tree.selectedRows)
    assertEquals(A, pane.selection.value)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1137
   *
   * The backend selects a file in a closed folder, e.g. one it has just made.
   */
  @Test
  fun aRowTheBackendSelectsLaterIsShownInItsOpenFolder() {
    val session = session()
    session.toggle(FOLDER)
    fakeBackend.settle()
    session.toggle(FOLDER)
    session.select(A)
    fakeBackend.settle()
    fakeBackend.backend { pane.selection.set(INNER) }
    fakeBackend.settle()
    val tree = session.state.value.tree
    assertEquals(listOf(INNER), tree.selectedRows)
    assertEquals(true, tree.visibleRows().any { it.first.id == INNER })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1137
   *
   * The backend's choice arrives before the row it is about.
   */
  @Test
  fun aRowSelectedBeforeItArrivesIsShownOnceItIsThere() {
    val session = session()
    fakeBackend.backend { pane.selection.set(NEW) }
    fakeBackend.settle()
    assertEquals(ROOT, session.state.value.tree.selected)
    fakeBackend.backend { pane.items[NEW] = projectRow(ROOT, "New.java", false) }
    fakeBackend.settle()
    assertEquals(listOf(NEW), session.state.value.tree.selectedRows)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1137
   *
   * ⌘+click on the only selected row: none is selected, on the backend neither.
   */
  @Test
  fun theBackendHearsThatNoRowIsSelected() {
    val session = session()
    session.select(A)
    fakeBackend.settle()
    session.selectRows(session.state.value.tree.clicked(A, extend = false, toggle = true))
    fakeBackend.settle()
    assertNull(pane.selection.value)
    assertEquals(emptyList(), session.state.value.tree.selectedRows)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1137
   *
   * The Delete key in Project without a selected row: the backend hears of the project only, not of
   * the Project window. With a row it gets that row.
   */
  @Test
  fun deleteWithoutASelectedRowIsNotAboutTheProjectWindow() {
    val session = session()
    session.toolWindowFocused(ToolWindowFocus("Project"))
    session.select(A)
    fakeBackend.settle()
    session.runWindowAction(listOf("\$Delete")) { true }
    fakeBackend.settle()
    assertEquals(
      listOf(A),
      models(calls.last()).filterIsInstance<ProjectViewTimestampModel>().single().selectedNodeIds,
    )
    session.selectRows(session.state.value.tree.clicked(A, extend = false, toggle = true))
    fakeBackend.settle()
    calls.clear()
    session.runWindowAction(listOf("\$Delete")) { true }
    fakeBackend.settle()
    assertEquals(
      listOf(ProjectTimestampModel::class.simpleName),
      calls.flatMap(::models).map { it::class.simpleName },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1137
   *
   * Structure has the focus after Project: the main menu, whose shortcuts macOS runs itself, isn't
   * about Project's row.
   */
  @Test
  fun theMainMenuOfAnotherToolWindowIsNotAboutTheProjectTreesRow() {
    val session = session()
    session.paneFocused(FocusedPane.PROJECT)
    session.select(A)
    fakeBackend.settle()
    assertEquals(listOf(A), mainMenuRows())
    session.toolWindowFocused(ToolWindowFocus("Structure"))
    fakeBackend.settle()
    assertNull(mainMenuRows())
    session.paneFocused(FocusedPane.PROJECT)
    fakeBackend.settle()
    assertEquals(listOf(A), mainMenuRows())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1137
   *
   * The backend has a row selected that never comes, e.g. in a closed folder: the first row is
   * selected on both sides then.
   */
  @Test
  fun aBackendRowThatNeverComesLeavesItsPlaceToTheFirstRow() {
    val session = session(selectedOnTheBackend = 99)
    assertEquals(listOf(ROOT), session.state.value.tree.selectedRows)
    assertEquals(ROOT, pane.selection.value)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1137
   *
   * Delete right after a click or an arrow key, before the backend answered anything: it is about
   * the row just marked, and the backend hears of that row first.
   */
  @Test
  fun deleteRightAfterAnotherRowWasSelectedIsAboutThatRow() {
    val session = session()
    session.toolWindowFocused(ToolWindowFocus("Project"))
    session.select(A)
    fakeBackend.settle()
    val order = CopyOnWriteArrayList<String>()
    fakeBackend.backend { protocol ->
      pane.selection.advise(protocol.lifetime) { order += "row $it" }
      protocol.asyncActionsModel.update.set { request ->
        order += "delete ${rows(request.timestampSetModel)}"
        PresentationModel(0x3, request.actionId, null, null, emptyList(), false)
      }
    }
    order.clear()
    session.select(FOLDER)
    session.runWindowAction(listOf("\$Delete")) { true }
    fakeBackend.settle()
    assertEquals(listOf("row $FOLDER", "delete [$FOLDER]"), order)
    assertEquals(listOf(FOLDER), rows(calls.last().timestampSetModel))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1137
   *
   * The selected file and its folder go, deleted outside or hidden by a filter: at first no action
   * is about them or the Project window, then the nearest folder is selected on both sides.
   */
  @Test
  fun aSelectedRowThatGoesLeavesItsPlaceToTheNearestFolder() {
    val session = session()
    session.toolWindowFocused(ToolWindowFocus("Project"))
    session.toggle(FOLDER)
    fakeBackend.settle()
    session.select(INNER)
    fakeBackend.settle()
    fakeBackend.backend {
      pane.items.remove(INNER)
      pane.items.remove(FOLDER)
    }
    fakeBackend.settle()
    session.runWindowAction(listOf("\$Delete")) { true }
    fakeBackend.settle()
    assertNull(calls.lastOrNull()?.let { rows(it.timestampSetModel) })
    waitForTheTimer()
    assertEquals(listOf(ROOT), session.state.value.tree.selectedRows)
    assertEquals(ROOT, pane.selection.value)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1137
   *
   * `JTree.setExpandedState`: the closed folder takes the place of the selected rows in it only.
   */
  @Test
  fun aClosedFolderTakesThePlaceOfTheSelectedRowsInItOnly() {
    val session = session()
    session.toggle(FOLDER)
    fakeBackend.settle()
    session.selectRows(session.state.value.tree.copy(selected = INNER, alsoSelected = setOf(A)))
    fakeBackend.settle()
    session.toggle(FOLDER)
    fakeBackend.settle()
    assertEquals(setOf(FOLDER, A), session.state.value.tree.selectedRows.toSet())
    assertEquals(FOLDER, pane.selection.value)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1137
   *
   * After a reconnect the backend sends the pane anew, with other ids: the same row is selected on
   * both sides.
   */
  @Test
  fun aPaneSentAnewHasTheSameRowSelected() {
    val session = session()
    session.select(A)
    fakeBackend.settle()
    fakeBackend.backend {
      solution.projectViewModel.panes.remove(pane)
      pane =
        addProjectPane(
          solution,
          rows = mapOf(11 to projectRow(null, "demo", true)),
          children = mapOf(11 to mapOf(13 to projectRow(11, "A.java", false))),
        )
    }
    fakeBackend.settle()
    waitForTheTimer()
    assertEquals(listOf(13), session.state.value.tree.selectedRows)
    assertEquals(13, pane.selection.value)
  }

  /** The Project rows the main menu was last asked for with; null: none, not even the window. */
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1140
   *
   * An action found by name is about what had the focus before the popup: Project's row, and not
   * that row any more once Structure had the focus.
   */
  @Test
  fun aFoundActionIsAboutTheRowOfTheFocusedProject() {
    val session = session()
    session.paneFocused(FocusedPane.PROJECT)
    session.select(A)
    session.runFoundAction("Move")
    fakeBackend.settle()
    assertEquals(listOf(A), rows(calls.last().timestampSetModel))
    session.toolWindowFocused(ToolWindowFocus("Structure"))
    session.runFoundAction("Move")
    fakeBackend.settle()
    assertEquals(2, calls.size)
    assertEquals(
      listOf(ProjectTimestampModel::class.simpleName),
      models(calls.last()).map { it::class.simpleName },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1140
   *
   * Find Action asks whether an action is on with that same context.
   */
  @Test
  fun findActionAsksAboutTheRowOfTheFocusedProject() {
    val updates = CopyOnWriteArrayList<AsyncActionUpdateRequest>()
    val session = session()
    fakeBackend.backend { protocol ->
      protocol.asyncActionsModel.update.set { request ->
        updates += request
        PresentationModel(0x3, request.actionId, null, null, null, false)
      }
    }
    session.actionSearch.backendRegistered(
      listOf(
        ActionModel(
          PresentationModel(0x3, "Move", null, null, null, false),
          emptyList(),
          OwnerAccessRequirementsModel(),
          ActionBehaviourSpecificationModel.BackendOnly,
          false,
          false,
          false,
          "Move",
        ),
      ),
    )
    session.paneFocused(FocusedPane.PROJECT)
    session.select(A)
    fakeBackend.settle()
    updates.clear()
    session.searchActions("Move", includeDisabled = false, withOptions = false) {}
    fakeBackend.settle()
    assertEquals(listOf(A), rows(updates.first { it.actionId == "Move" }.timestampSetModel))
  }

  private fun mainMenuRows() =
    asked.last { it.actionId == "MainMenu" }.let { rows(it.timestampSetModel) }

  private fun rows(context: ActionTimestampSetModel) =
    context.models.filterIsInstance<ProjectViewTimestampModel>().singleOrNull()?.selectedNodeIds

  private fun models(call: RdCallActionRequest) = call.timestampSetModel.models

  /** The project's folder [ROOT], open, with the folder [FOLDER] and `A.java` in it. */
  /** The first row and the place of a row that went are selected a moment later (`ROW_GONE_MS`). */
  private fun waitForTheTimer() {
    Thread.sleep(400)
    fakeBackend.settle()
  }

  private fun session(selectedOnTheBackend: Int? = null): ClientSession {
    fakeBackend.backend { protocol ->
      solution = protocol.addSolution(1, "/home/demo")
      pane =
        addProjectPane(
          solution,
          rows = mapOf(ROOT to projectRow(null, "demo", true)),
          children =
            mapOf(
              ROOT to
                mapOf(
                  FOLDER to projectRow(ROOT, "src", true),
                  A to projectRow(ROOT, "A.java", false),
                ),
              FOLDER to mapOf(INNER to projectRow(FOLDER, "Inner.java", false)),
            ),
        )
      if (selectedOnTheBackend != null) pane.selection.set(selectedOnTheBackend)
      protocol.recordActionCalls(calls)
      protocol.answerToolbarGroups(mapOf("ProjectViewPopupMenu" to listOf("\$Delete")), asked)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    waitForTheTimer()
    return session
  }

  private companion object {
    const val ROOT = 1
    const val FOLDER = 2
    const val A = 3
    const val INNER = 4
    const val NEW = 5
  }
}
