package io.github.safeuq.ideate.client.session

import androidx.compose.ui.unit.IntRect
import com.jetbrains.codeWithMe.model.AbstractRdProjectViewDndAction
import com.jetbrains.codeWithMe.model.DndEmptyResult
import com.jetbrains.codeWithMe.model.DndItemsInsideSelf
import com.jetbrains.codeWithMe.model.RdProjectViewAsyncPane
import com.jetbrains.rd.ide.model.ProjectViewTimestampModel
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.RdDndActionType
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addProjectPane
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerToolbarGroups
import io.github.safeuq.ideate.client.testing.projectRow
import io.github.safeuq.ideate.client.testing.recordActionCalls
import io.github.safeuq.ideate.client.ui.MenuItem
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Several selected rows in the Project tree: which of them an action gets. */
class ProjectTreeSeveralRowsTest {
  private val fakeBackend = FakeBackend()
  private val calls = CopyOnWriteArrayList<RdCallActionRequest>()
  private lateinit var pane: RdProjectViewAsyncPane

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/842
   *
   * A menu on a selected row is for all selected rows, on another row for that row only.
   */
  @Test
  fun aMenuOnASelectedRowIsForAllOfThem() {
    val session = session()
    session.selectRows(ProjectTree(selected = C, alsoSelected = setOf(A)))
    fakeBackend.settle()
    assertEquals(C, pane.selection.value, "the backend's pane knows the row the keys start from")
    chooseDelete(session, on = A)
    assertEquals(listOf(listOf(A, C)), sentRows())
    chooseDelete(session, on = B)
    assertEquals(listOf(B), sentRows().last())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/842
   *
   * One selected row: the backend gets its id alone. Closed, its folder takes its place (issue
   * 1137): an action isn't about a file out of sight.
   */
  @Test
  fun oneSelectedRowIsSentAlone() {
    val session = session()
    session.select(A)
    fakeBackend.settle()
    chooseDelete(session, on = A)
    session.toggle(ROOT)
    fakeBackend.settle()
    assertEquals(listOf(ROOT), session.state.value.tree.selectedRows)
    assertEquals(ROOT, pane.selection.value)
    assertEquals(listOf(listOf(A)), sentRows())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/842
   *
   * Files that disappear while the menu is open aren't sent; with none left Delete does nothing.
   */
  @Test
  fun deleteLeavesOutFilesThatDisappearedWhileTheMenuWasOpen() {
    val session = session()
    session.selectRows(ProjectTree(selected = B, alsoSelected = setOf(A)))
    fakeBackend.settle()
    val delete = openMenu(session, on = A)
    fakeBackend.backend { pane.items.remove(B) }
    fakeBackend.settle()
    choose(delete)
    assertEquals(listOf(listOf(A)), sentRows())
    val again = openMenu(session, on = A)
    fakeBackend.backend { pane.items.remove(A) }
    fakeBackend.settle()
    choose(again)
    assertEquals(1, calls.size, "nothing is left to delete")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/842
   *
   * Another sort order: the rows go and come back with new ids. They stay selected, and in between
   * no action gets them.
   */
  @Test
  fun rowsThatMoveStaySelected() {
    val session = session()
    session.selectRows(ProjectTree(selected = C, alsoSelected = setOf(A, B)))
    fakeBackend.settle()
    fakeBackend.backend {
      pane.items.remove(A)
      pane.items.remove(C)
    }
    fakeBackend.settle()
    assertEquals(listOf(B), session.state.value.tree.selectedRows)
    fakeBackend.backend {
      pane.items[12] = projectRow(ROOT, "A.java", false)
      pane.items[14] = projectRow(ROOT, "C.java", false)
    }
    fakeBackend.settle()
    val tree = session.state.value.tree
    assertEquals(setOf(12, B, 14), tree.selectedRows.toSet())
    assertEquals(14, tree.selected)
    fakeBackend.settle()
    assertEquals(14, pane.selection.value)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/842
   *
   * A file made later with the name of a deleted one isn't selected.
   */
  @Test
  fun aFileMadeLaterWithADeletedOnesNameIsNotSelected() {
    val session = session()
    session.selectRows(ProjectTree(selected = B, alsoSelected = setOf(A)))
    fakeBackend.settle()
    fakeBackend.backend { pane.items.remove(A) }
    fakeBackend.settle()
    Thread.sleep(2_100)
    fakeBackend.backend { pane.items[12] = projectRow(ROOT, "A.java", false) }
    fakeBackend.settle()
    assertEquals(listOf(B), session.state.value.tree.selectedRows)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/842
   *
   * A folder that closes over selected rows takes their place.
   */
  @Test
  fun aClosedFolderTakesThePlaceOfItsSelectedRows() {
    val session = session()
    session.selectRows(ProjectTree(selected = B, alsoSelected = setOf(A)))
    fakeBackend.settle()
    session.toggle(ROOT)
    fakeBackend.settle()
    assertEquals(listOf(ROOT), session.state.value.tree.selectedRows)
    assertEquals(ROOT, pane.selection.value)
    session.toggle(ROOT)
    fakeBackend.settle()
    assertEquals(listOf(ROOT), session.state.value.tree.selectedRows, "the files don't come back")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/842
   *
   * The only selected row was deleted: New runs again once its folder is selected, for that folder.
   * Before that the backend would take the row it has selected itself (issue 1137).
   */
  @Test
  fun anActionStillRunsAfterTheSelectedRowWasDeleted() {
    val session = session()
    session.select(A)
    fakeBackend.settle()
    fakeBackend.backend { pane.items.remove(A) }
    fakeBackend.settle()
    session.newProjectElement(IntRect(100, 10, 122, 32))
    fakeBackend.settle()
    assertEquals(emptyList(), sentRows())
    waitForRestoring()
    session.newProjectElement(IntRect(100, 10, 122, 32))
    fakeBackend.settle()
    assertEquals(listOf(listOf(ROOT)), sentRows())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/810
   *
   * Project's rows can still be dragged after its views were sent again.
   */
  @Test
  fun chosenViewKeepsTheProjectWindowsOptions() {
    val session = session()
    val option = session.state.value.projectViews.options.first()
    session.chooseProjectView(option)
    fakeBackend.settle()
    assertTrue(session.state.value.projectViews.projectRowsDrag)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/866
   *
   * Rows dropped on another one: the backend gets their ids, the target's and what to do. A row
   * that went during the drag is left out; without a target nothing is sent.
   */
  @Test
  fun droppedRowsGoToTheBackend() {
    val drops = CopyOnWriteArrayList<AbstractRdProjectViewDndAction>()
    val session = session()
    assertTrue(session.state.value.projectViews.projectRowsDrag)
    fakeBackend.backend {
      pane.dnd.set { action ->
        drops += action
        DndEmptyResult()
      }
    }
    session.dropRows(listOf(A, B), ROOT, copy = false)
    session.dropRows(listOf(A), C, copy = true)
    fakeBackend.settle()
    fakeBackend.backend { pane.items.remove(B) }
    fakeBackend.settle()
    session.dropRows(listOf(A, B), ROOT, copy = false)
    session.dropRows(listOf(A), B, copy = false)
    session.dropRows(listOf(B), ROOT, copy = false)
    fakeBackend.settle()
    assertEquals(
      listOf(
        Triple(listOf(A, B), ROOT, RdDndActionType.Move),
        Triple(listOf(A), C, RdDndActionType.Copy),
        Triple(listOf(A), ROOT, RdDndActionType.Move),
      ),
      drops.filterIsInstance<DndItemsInsideSelf>().map {
        Triple(it.source, it.target, it.actionType)
      },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/936
   *
   * All selected rows were deleted: their folder is selected, not a neighbour, as JetBrains Client
   * does (`RestoreSelectionListener`). While one is left, the selection stays there.
   */
  @Test
  fun theFolderIsSelectedAfterItsSelectedRowsWereDeleted() {
    val session = session()
    session.selectRows(ProjectTree(selected = C, alsoSelected = setOf(A, B)))
    fakeBackend.settle()
    fakeBackend.backend { pane.items.remove(C) }
    waitForRestoring()
    assertEquals(listOf(A, B), session.state.value.tree.selectedRows)
    fakeBackend.backend {
      pane.items.remove(A)
      pane.items.remove(B)
    }
    waitForRestoring()
    assertEquals(listOf(ROOT), session.state.value.tree.selectedRows)
    assertEquals(ROOT, pane.selection.value)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/936
   *
   * A row that moves slowly: its folder was selected meanwhile, then the row is again.
   */
  @Test
  fun aRowThatComesBackLateIsSelectedAgain() {
    val session = session()
    session.select(A)
    fakeBackend.settle()
    fakeBackend.backend { pane.items.remove(A) }
    waitForRestoring()
    assertEquals(ROOT, session.state.value.tree.selected)
    fakeBackend.backend { pane.items[12] = projectRow(ROOT, "A.java", false) }
    fakeBackend.settle()
    assertEquals(12, session.state.value.tree.selected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/936
   *
   * The folders went too: the nearest one that is left is selected, else the first row.
   */
  @Test
  fun theNearestFolderInSightIsSelected() {
    fun node(id: Int, parentId: Int?, path: String) =
      TreeNode(id, parentId, emptyList(), emptyList(), true, true, path, id)
    val rows = listOf(node(1, null, "/p"), node(2, 1, "/p/src"), node(3, 2, "/p/src/one"))
    val tree = ProjectTree(rows.associateBy { it.id }, setOf(1, 2), selected = 9)
    val gone = node(9, 8, "/p/src/gone/A.java")
    assertEquals(2, tree.withSelectionRestored(gone).selected)
    assertEquals(1, tree.copy(expanded = emptySet()).withSelectionRestored(gone).selected)
    assertEquals(1, tree.withSelectionRestored(node(9, 8, "/other/A.java")).selected)
    assertEquals(9, ProjectTree(selected = 9).withSelectionRestored(gone).selected)
  }

  private fun waitForRestoring() {
    fakeBackend.settle()
    Thread.sleep(400)
    fakeBackend.settle()
  }

  /** A project with the open folder `src`, and `A.java`, `B.java` and `C.java` in it. */
  private fun session(): ClientSession {
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      pane =
        addProjectPane(
          solution,
          rows = mapOf(ROOT to projectRow(null, "src", true)),
          children =
            mapOf(
              ROOT to
                mapOf(
                  A to projectRow(ROOT, "A.java", false),
                  B to projectRow(ROOT, "B.java", false),
                  C to projectRow(ROOT, "C.java", false),
                ),
            ),
          dndEnabled = true,
        )
      protocol.recordActionCalls(calls)
      protocol.answerToolbarGroups(mapOf("ProjectViewPopupMenu" to listOf("\$Delete")))
    }
    fakeBackend.settle()
    return fakeBackend.session("/home/demo").also {
      fakeBackend.settle()
      assertEquals(setOf(ROOT, A, B, C), it.state.value.tree.nodes.keys)
    }
  }

  private fun openMenu(session: ClientSession, on: Int): MenuItem {
    session.projectMenu(on)
    fakeBackend.settle()
    return session.state.value.contextMenu?.entries.orEmpty().filterIsInstance<MenuItem>().single {
      it.id == "\$Delete"
    }
  }

  private fun choose(item: MenuItem) {
    item.onClick()
    fakeBackend.settle()
  }

  private fun chooseDelete(session: ClientSession, on: Int) = choose(openMenu(session, on))

  private fun sentRows() = calls.map { call ->
    call.timestampSetModel.models
      .filterIsInstance<ProjectViewTimestampModel>()
      .single()
      .selectedNodeIds
  }

  private companion object {
    const val ROOT = 1
    const val A = 2
    const val B = 3
    const val C = 4
  }
}
