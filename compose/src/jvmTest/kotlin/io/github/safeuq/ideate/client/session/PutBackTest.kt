package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.vfsModel
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking

/** What [ClientSession.putBack] opens (docs/plans/unconfirmed-edits.md). */
class PutBackTest {
  private val fakeBackend = FakeBackend()
  private val path = "/home/demo/Main.java"
  private lateinit var composite: RdFileEditorCompositeId
  @Volatile private var isAskedFor = false

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun session(saved: String): ClientSession {
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/home/demo").projectId
      composite = protocol.answerFileOpen(project, path, 7, 1, saved.length.toLong())
      protocol.vfsModel.getContent.set { _ ->
        isAskedFor = true
        saved.encodeToByteArray()
      }
    }
    fakeBackend.settle()
    return fakeBackend.session("/home/demo").also { fakeBackend.settle() }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * A file that has the edits on disk opens no tab, and neither does one that is gone.
   */
  @Test
  fun onlyAFileThatNeedsTheEditsOpens() {
    val session = session("a b")
    fun putBack() = runBlocking { session.putBack(path, "a", "a b", null, mayMerge = true) }
    assertEquals(PutBack.Already, putBack())
    fakeBackend.backend { it.vfsModel.findFile.set { _ -> null } }
    assertEquals(PutBack.Missing, putBack())
    assertEquals(emptyList(), session.state.value.editors)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * The others open in a tab the user isn't taken to, and get the edits; the answer waits for the
   * backend.
   */
  @Test
  fun theTabIsNotSelected() {
    val session = session("a")
    fakeBackend.backend { it.openDocument(composite.projectId, "/home/demo/notes.md", "") }
    fakeBackend.settle()
    val shown = checkNotNull(session.state.value.selectedEditor)
    runBlocking {
      val answer =
        async(Dispatchers.Default) { session.putBack(path, "a", "a b", null, mayMerge = true) }
      val deadline = System.nanoTime() + 10_000_000_000
      while (!isAskedFor && System.nanoTime() < deadline) Thread.sleep(10)
      fakeBackend.backend { protocol ->
        protocol.openDocument(
          composite.projectId,
          path,
          "a",
          fileId = composite.fileId,
          withCaret = true,
        )
        protocol.setCompositeEditor(composite, 1)
      }
      fakeBackend.settle()
      assertEquals("a b", session.state.value.editors.single { it.path == path }.text)
      assertEquals(shown, session.state.value.selectedEditor)
      assertTrue(answer.isActive)
      answer.cancel()
    }
  }
}
