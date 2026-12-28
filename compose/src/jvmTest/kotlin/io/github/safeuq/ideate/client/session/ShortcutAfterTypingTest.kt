package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.ide.model.ActionTimestampSetModel
import com.jetbrains.rd.ide.model.EditorTimestampModel
import com.jetbrains.rd.ide.model.PresentationModel
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdRequestHolder
import com.jetbrains.rd.ide.model.RdResponse
import com.jetbrains.rd.ide.model.RdResponses
import com.jetbrains.rd.ide.model.RdRetryResponse
import com.jetbrains.rd.ide.model.RdRetryTimestamp
import com.jetbrains.rd.ide.model.RdSuccessResponse
import com.jetbrains.rd.ide.model.asyncActionsModel
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.fleetRpcModel
import com.jetbrains.rd.ide.model.requestResponseModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A shortcut pressed right after typing runs once, also when the backend can't answer it at first
 * (docs/action-protocol.md, "A shortcut right after typing").
 */
class ShortcutAfterTypingTest {
  private val fakeBackend = FakeBackend()
  private val requests = CopyOnWriteArrayList<RdRequestHolder>()
  private val updates = CopyOnWriteArrayList<ActionTimestampSetModel>()
  private val answers = CopyOnWriteArrayList<Boolean>()

  @AfterTest fun closeBackend() = fakeBackend.close()

  private val runs
    get() = requests.filter { it.request is RdCallActionRequest }

  private fun caretOf(timestamps: ActionTimestampSetModel): Int {
    val editor = timestamps.models.filterIsInstance<EditorTimestampModel>().single()
    return editor.carets.single().offset.offset
  }

  /** A session with Main.java open, whose first [failures] updates fail. */
  private fun session(failures: Int): ClientSession {
    val projectId = RdProjectId("p-alpha")
    val fileId = RdFileIdOld("file", "Main.java")
    val composite = RdFileEditorCompositeId(fileId, "c", 1, projectId)
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha")
      protocol.asyncActionsModel.update.set { request ->
        if (request.actionId == "ReformatCode") {
          updates += request.timestampSetModel
          check(updates.size > failures) { "The offset was changed beyond recovering" }
        }
        PresentationModel(0x3, request.actionId, null, null, emptyList(), false)
      }
      protocol.documentsOperationModel.requestResponseModel.requestsWithTime.advise(
        protocol.lifetime,
      ) {
        requests += it.requests
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.addComposite(fileId, composite)
      protocol.openDocument(projectId, "/demo/Main.java", "class Main {}")
      protocol.setCompositeEditor(composite, 1)
    }
    fakeBackend.settle()
    session.moveCaret(3)
    fakeBackend.settle()
    return session
  }

  private fun press(session: ClientSession, wanted: Boolean = true) {
    session.runEditorAction(listOf("ReformatCode")) {
      answers += it
      wanted
    }
    fakeBackend.settle()
  }

  private fun respond(response: (IProtocol) -> RdResponse) {
    fakeBackend.backend { protocol ->
      protocol.documentsOperationModel.requestResponseModel.responsesWithTime.fire(
        RdResponses(listOf(response(protocol)), 0),
      )
    }
    fakeBackend.settle()
  }

  private fun retry(requestId: Long) = respond {
    RdRetryResponse("Caret position was changed", null, RdRetryTimestamp(1, 0), requestId)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/520
   *
   * The backend can't place the caret at first: the update is asked for again, and the action runs
   * once. Before, the key was lost.
   */
  @Test
  fun aFailedUpdateIsAskedForAgain() {
    val session = session(failures = 2)
    press(session)
    assertEquals(3, updates.size)
    assertEquals(listOf(true), answers.toList())
    assertEquals(1, runs.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/520
   *
   * An update that keeps failing ends: the key is answered once, and nothing runs.
   */
  @Test
  fun anUpdateThatKeepsFailingEnds() {
    press(session(failures = Int.MAX_VALUE))
    assertEquals(ActionMenus.UPDATE_TRIES, updates.size)
    assertEquals(listOf(false), answers.toList())
    assertEquals(0, runs.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/520
   *
   * A key given up meanwhile (the answer came after the wait) runs nothing.
   */
  @Test
  fun aKeyGivenUpRunsNothing() {
    press(session(failures = 0), wanted = false)
    assertEquals(listOf(true), answers.toList())
    assertEquals(0, runs.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/520
   *
   * The backend refuses the run ("Caret position was changed") and drops what was sent after it.
   * The typed letter goes out again before the action, both with the new retry timestamp, and the
   * action runs at the caret after the letter. A success then ends it.
   */
  @Test
  fun aRefusedRunIsRepeatedAfterThePendingEdits() {
    val session = session(failures = 0)
    session.type('a')
    press(session)
    val refused = runs.single().requestId
    val before = requests.size
    retry(refused)
    val again = requests.drop(before)
    assertTrue(again.size > 1, "The typed letter was not sent again: $again")
    assertEquals(1, again.count { it.request is RdCallActionRequest })
    assertTrue(again.last().request is RdCallActionRequest, "The action went before the letter")
    assertEquals(List(again.size) { RdRetryTimestamp(1, 0) }, again.map { it.retryTimestamp })
    assertEquals(4, caretOf((again.last().request as RdCallActionRequest).timestampSetModel))
    respond { RdSuccessResponse(null, runs.last().requestId) }
    assertEquals(2, runs.size)
    assertEquals(listOf(true), answers.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/526
   *
   * A letter typed before the refusal came stays behind the action, which runs at the caret it was
   * pressed at. Before, the letter went first.
   */
  @Test
  fun aLetterTypedAfterARefusedRunStaysBehindIt() {
    val session = session(failures = 0)
    session.type('a')
    press(session)
    session.type('b')
    fakeBackend.settle()
    val sent = requests.toList()
    val run = sent.indexOf(runs.single())
    retry(runs.single().requestId)
    val again = requests.drop(sent.size)
    assertEquals(
      sent.takeLast(again.size).map { it.request::class },
      again.map { it.request::class },
    )
    val runAgain = again.indexOfFirst { it.request is RdCallActionRequest }
    assertTrue(runAgain in 1 until again.lastIndex, "Not between the letters: $again")
    assertEquals(sent.size - run, again.size - runAgain)
    assertEquals(
      4,
      caretOf((again[runAgain].request as RdCallActionRequest).timestampSetModel),
    )
    assertEquals(1, updates.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/520
   *
   * A letter typed after the action is refused: the action, sent earlier, was processed already and
   * must not run a second time.
   */
  @Test
  fun anActionSentBeforeARefusedEditIsNotRepeated() {
    val session = session(failures = 0)
    press(session)
    session.type('a')
    fakeBackend.settle()
    retry(requests.last().requestId)
    assertEquals(1, runs.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/953
   *
   * Parameter Info leaves the completion list open, as `ShowParameterInfoAction.isValidForLookup`;
   * another action closes it.
   */
  @Test
  fun parameterInfoLeavesTheCompletionListOpen() {
    val commands = CopyOnWriteArrayList<String>()
    fakeBackend.backend { protocol ->
      protocol.fleetRpcModel.outgoing.advise(protocol.lifetime) { commands += it.message }
    }
    val session = session(failures = 0)
    // Completion waits for the caret's answer.
    requests.toList().forEach { respond { _ -> RdSuccessResponse(null, it.requestId) } }
    fun sent(command: String) = commands.count { command in it }
    session.complete()
    fakeBackend.settle()
    assertEquals(1, sent("OpenSession"))
    session.runEditorAction(listOf("ParameterInfo"))
    fakeBackend.settle()
    assertEquals(1, runs.size)
    assertEquals(0, sent("RpcLookupElementEvent.Cancel"))
    press(session)
    assertEquals(1, sent("RpcLookupElementEvent.Cancel"))
  }
}
