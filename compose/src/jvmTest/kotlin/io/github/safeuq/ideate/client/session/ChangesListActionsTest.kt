package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.AsyncActionUpdateRequest
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.asyncActionsModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.recordActionCalls
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

/** The Commit window's changes list asks the backend for its diff and its context menu. */
class ChangesListActionsTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/201
   *
   * A double click on a changes file row runs the backend's `Diff.ShowDiff` at the changes
   * toolbar's place, with the list's selection (`CHANGES_VIEW_SELECTION`) in its context.
   */
  @Test
  fun showDiffRunsTheBackendsActionOnTheSelection() {
    val calls = CopyOnWriteArrayList<RdCallActionRequest>()
    fakeBackend.backend { protocol ->
      protocol.recordActionCalls(calls)
      protocol.addSolution(1, "/home/demo")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    session.changesShowDiff()
    fakeBackend.settle()
    val call = calls.single()
    assertEquals(
      "Diff.ShowDiff" to ClientSession.CHANGES_TOOLBAR_PLACE,
      call.actionId to call.actionPlace,
    )
    assertContains(call.timestampSetModel.toString(), ClientSession.CHANGES_VIEW_SELECTION_KEY)
  }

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
}
