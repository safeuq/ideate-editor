package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.RdFileIconParams
import com.jetbrains.codeWithMe.model.vfsModel
import com.jetbrains.rd.ide.model.AsyncActionUpdateRequest
import com.jetbrains.rd.ide.model.ImageIconModel
import com.jetbrains.rd.ide.model.ImageIconModelId
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.asyncActionsModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerToolbarGroups
import io.github.safeuq.ideate.client.testing.recordActionCalls
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.fileIconPath
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** The Commit window's changes list asks the backend for its context menu. */
class ChangesListActionsTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/200
   *
   * A right click or long press on a changes row asks the backend for `ChangesViewPopupMenuShared`
   * at the changes list's popup place, with the list's selection (`CHANGES_VIEW_SELECTION`) in its
   * context.
   */
  @Test
  fun theRowMenuIsTheBackendsChangesPopupOnTheSelection() {
    val asks = CopyOnWriteArrayList<AsyncActionUpdateRequest>()
    fakeBackend.backend { protocol ->
      protocol.asyncActionsModel.expandGroup.set { request ->
        asks += request
        error("no menu in this test")
      }
      protocol.addSolution(1, "/home/demo")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    asks.clear()
    session.changesMenu()
    fakeBackend.settle()
    val ask = asks.single()
    assertEquals(
      ClientSession.CHANGES_POPUP_GROUP to ClientSession.CHANGES_POPUP_PLACE,
      ask.actionId to ask.place,
    )
    assertContains(ask.timestampSetModel.toString(), ClientSession.CHANGES_VIEW_SELECTION_KEY)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1140
   *
   * With the focus last in Commit, Find Action's Rollback and the main menu are about the list's
   * selection, not about the file in the editor. In Structure they aren't any more.
   */
  @Test
  fun afterCommitHadTheFocusTheMenuAndFindActionAreAboutItsSelection() {
    val asks = CopyOnWriteArrayList<AsyncActionUpdateRequest>()
    val calls = CopyOnWriteArrayList<RdCallActionRequest>()
    fakeBackend.backend { protocol ->
      protocol.answerToolbarGroups(emptyMap(), asks)
      protocol.recordActionCalls(calls)
      protocol.addSolution(1, "/home/demo")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fun menuContext() = asks.last { it.actionId == "MainMenu" }.timestampSetModel.toString()
    session.toolWindowFocused(ToolWindowFocus("Commit"))
    session.runFoundAction("ChangesView.Revert")
    fakeBackend.settle()
    assertContains(menuContext(), ClientSession.CHANGES_VIEW_SELECTION_KEY)
    assertContains(
      calls.single().timestampSetModel.toString(),
      ClientSession.CHANGES_VIEW_SELECTION_KEY,
    )
    session.toolWindowFocused(ToolWindowFocus("Structure"))
    session.runFoundAction("ChangesView.Revert")
    fakeBackend.settle()
    assertFalse(ClientSession.CHANGES_VIEW_SELECTION_KEY in menuContext())
    assertFalse(
      ClientSession.CHANGES_VIEW_SELECTION_KEY in calls.last().timestampSetModel.toString(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/636
   *
   * Show Diff of the list's toolbar and row menu shows the list's one preview; every other entry
   * still runs on the backend.
   */
  @Test
  fun showDiffOfTheMenusOpensTheListsPreview() {
    val ran = mutableListOf<String>()
    fun item(id: String) = MenuItem(id, id = id, onClick = { ran += "backend $id" })
    val entries = listOf(item("Diff.ShowDiff"), item("Diff.ShowStandaloneDiff"))
    withDiffPreview(entries) { ran += "preview" }.forEach { (it as MenuItem).onClick() }
    assertEquals(listOf("preview", "backend Diff.ShowStandaloneDiff"), ran)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/641
   *
   * A file shown in the changes list gets its icon from the backend though it was never opened, and
   * is asked for once.
   */
  @Test
  fun aFileOfTheListGetsItsIconWithoutBeingOpened() {
    val asks = CopyOnWriteArrayList<RdFileIconParams>()
    fakeBackend.backend { protocol ->
      protocol.vfsModel.getFileIcon.set { request ->
        asks += request
        ImageIconModel(
          ImageIconModelId(1, "expui/nodes/class.svg", "com.intellij", ""),
          16,
          16,
          2,
          null,
        )
      }
      protocol.addSolution(1, "/home/demo")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    repeat(2) {
      session.fetchFileIcon("/home/demo/Main.java")
      fakeBackend.settle()
    }
    assertEquals(
      RdFileIdOld("file", "/home/demo/Main.java") to 0,
      asks.single().let { it.fileId to it.flags },
    )
    assertEquals("expui/nodes/class.svg", fileIconPath(session.state.value, "/home/demo/Main.java"))
  }
}
