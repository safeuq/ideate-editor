package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.SuccessfulRequestComposite
import com.jetbrains.rd.ide.model.fileEditorsModel
import io.github.safeuq.ideate.client.kernel.FindInFilesQuery
import io.github.safeuq.ideate.client.kernel.FindInFilesRow
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.solutionFor
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking

/** [ClientSession.replaceInFile] for a file that isn't open. */
class ReplaceInFileTest {
  private val fakeBackend = FakeBackend()
  private val path = "/home/demo/Main.java"
  @Volatile private var isAskedFor = false

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/609
   *
   * With rows of many files chosen each file took the user to its tab. The tab opens behind the one
   * they are in, and all the file's chosen matches are replaced there.
   */
  @Test
  fun theTabOpensInTheBackground() {
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/home/demo").projectId
      composite = protocol.answerFileOpen(project, path, 7, 1)
      protocol.solutionFor(project).fileEditorsModel.requestComposite.set { _ ->
        protocol.addComposite(composite.fileId, composite)
        isAskedFor = true
        SuccessfulRequestComposite(composite)
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { it.openDocument(composite.projectId, "/home/demo/notes.md", "") }
    fakeBackend.settle()
    val shown = checkNotNull(session.state.value.selectedEditor)
    val fileId = virtualFileIdJson(composite.fileId as RdFileIdNew)
    fun row(line: Int, offset: Int) =
      FindInFilesRow(emptyList(), line, offset, 3, fileId, "Main.java", "Main.java", null)
    runBlocking {
      val answer =
        async(Dispatchers.Default) {
          session.replaceInFile(
            listOf(row(0, 0), row(1, 8)),
            FindInFilesQuery("one", replacement = "three"),
          )
        }
      val deadline = System.nanoTime() + 10_000_000_000
      while (!isAskedFor && System.nanoTime() < deadline) Thread.sleep(10)
      fakeBackend.backend { protocol ->
        protocol.openDocument(
          composite.projectId,
          path,
          "one one\none",
          fileId = composite.fileId,
          withCaret = true,
        )
        protocol.setCompositeEditor(composite, 1)
      }
      fakeBackend.settle()
      val editor = session.state.value.editors.single { it.path == path }
      assertEquals("three one\nthree", editor.text)
      assertEquals(shown, session.state.value.selectedEditor)
      assertTrue(answer.isActive, "it waits for the backend's answer")
      answer.cancel()
    }
  }
}
