package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.Solution
import com.jetbrains.rd.ide.model.SuccessfulRequestComposite
import com.jetbrains.rd.ide.model.fileEditorsModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** [ClientSession.open] for a file that is already on its way. */
class OpenFileTwiceTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   *
   * After a reconnect a debugger's pause opened the file the tabs were just being reopened for. The
   * backend made two editors for it, and the edit session of the second had no text, so every
   * action update came back cancelled: the main toolbar kept its buttons from before, and Debug did
   * nothing.
   */
  @Test
  fun aFileBeingOpenedIsAskedForOnce() {
    lateinit var solution: Solution
    val asked = CopyOnWriteArrayList<Int>()
    fakeBackend.backend { protocol ->
      solution = protocol.addSolution(1, "/home/demo")
      val composite = protocol.answerFileOpen(solution.projectId, "/home/demo/Main.java", 7, 1)
      solution.fileEditorsModel.requestComposite.set { query ->
        asked += (query.fileId as RdFileIdNew).backendId
        SuccessfulRequestComposite(composite)
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    // Both in one go on the client's thread, so the second finds the first without its answer.
    fakeBackend.client {
      session.open("/home/demo/Main.java")
      session.open("/home/demo/Main.java")
    }
    fakeBackend.settle()
    assertEquals(listOf(7), asked)
    assertEquals("/home/demo/Main.java", session.state.value.selectedEditor)

    // Answered, but the backend hasn't sent the editor yet.
    assertEquals(emptyList(), session.state.value.editors)
    session.open("/home/demo/Main.java")
    fakeBackend.settle()
    assertEquals(listOf(7), asked)
  }
}
