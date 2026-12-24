package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdSaveAllRequest
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.requestResponseModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.stopOrKeepRunningQuestion
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The backend saves its files when the user leaves Ideate. */
class SaveAllDocumentsTest {
  private val fakeBackend = FakeBackend()
  private val fired = CopyOnWriteArrayList<String>()

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun open(): ClientSession {
    fakeBackend.backend { protocol ->
      protocol.documentsOperationModel.requestResponseModel.requestsWithTime.advise(
        protocol.lifetime,
      ) { requests ->
        requests.requests.filter { it.request is RdSaveAllRequest }.forEach { _ -> fired += "save" }
      }
      protocol.stopOrKeepRunningQuestion(protocol.addSolution(1, "/work/alpha"), fired)
    }
    fakeBackend.settle()
    return fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/693
   *
   * The user switches to another app: the backend's own window never loses the focus, so without
   * the request typed text stays in its memory only.
   */
  @Test
  fun switchingToAnotherAppSaves() {
    val session = open()
    session.saveAllDocuments()
    fakeBackend.settle()
    assertEquals(listOf("save"), fired)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/693
   *
   * Leaving saves before the backend hears the answer, which may stop it; Cancel saves nothing.
   */
  @Test
  fun leavingSavesBeforeTheAnswer() {
    val session = open()
    session.exitApplication {}
    fakeBackend.settle()
    session.answerExit(ExitAnswer.CANCEL, doNotAsk = false)
    fakeBackend.settle()
    assertEquals(listOf("exitCall"), fired)

    session.exitApplication {}
    fakeBackend.settle()
    session.answerExit(ExitAnswer.PRIMARY, doNotAsk = false)
    fakeBackend.settle()
    assertEquals(listOf("exitCall", "exitCall", "save", "primary"), fired)
  }
}
