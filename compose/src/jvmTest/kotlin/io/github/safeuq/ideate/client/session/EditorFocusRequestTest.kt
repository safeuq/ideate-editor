package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.OpenModeModel
import com.jetbrains.rd.ide.model.OpenWithFocusRequest
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.fileEditorsModel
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

/** The backend's `OpenWithFocusRequest`s and the focus in the editor. */
class EditorFocusRequestTest {
  private val fakeBackend = FakeBackend()
  private val projectId = RdProjectId("p-alpha")
  private val fileId = RdFileIdNew(7, 7, 0)
  private val composite = RdFileEditorCompositeId(fileId, "c", 1, projectId)

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun session(): ClientSession {
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha")
      protocol.answerFileOpen(projectId, PATH, backendId = 7, index = 1)
    }
    fakeBackend.settle()
    return fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
  }

  private fun openFile() {
    fakeBackend.backend { protocol ->
      protocol.openDocument(projectId, PATH, "class Main {}", fileId = fileId)
      protocol.setCompositeEditor(composite, 1)
    }
    fakeBackend.settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/359
   *
   * The Structure window the backend paints: a click asks for the caret only, a double click also
   * for the focus. A tab restored at connect asks for the focus without being the shown one.
   */
  @Test
  fun `only a double click in a painted window asks for the focus`() {
    val session = session()
    fakeBackend.backend { protocol -> protocol.addComposite(fileId, composite) }
    openFile()
    assertEquals(PATH, session.state.value.selectedEditor)
    fun requestsAfter(id: Int, focus: Boolean, select: Boolean): Int {
      fakeBackend.backend { protocol ->
        protocol
          .solutionFor(projectId)
          .fileEditorsModel
          .backendDeferredComposites[composite]!!
          .model
          .valueOrNull!!
          .openWithFocus
          .set(OpenWithFocusRequest(id, focus, select, OpenModeModel.DEFAULT, false, false, false))
      }
      fakeBackend.settle()
      return session.state.value.editorFocusRequests
    }
    assertEquals(0, requestsAfter(1, focus = true, select = false), "restored tab")
    assertEquals(0, requestsAfter(2, focus = false, select = true), "click")
    assertEquals(1, requestsAfter(3, focus = true, select = true), "double click")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/359
   *
   * A file the backend opens for the navigation: its editor takes the focus once its tab shows, not
   * before, when there is nothing to focus yet.
   */
  @Test
  fun `a file just opened takes the focus once it shows`() {
    val session = session()
    fakeBackend.backend { protocol ->
      protocol.addComposite(fileId, composite, requestFocus = true, selectAsCurrent = true)
    }
    fakeBackend.settle()
    assertEquals(0, session.state.value.editorFocusRequests, "no tab yet")
    openFile()
    assertEquals(PATH, session.state.value.selectedEditor)
    assertEquals(1, session.state.value.editorFocusRequests)
  }

  private companion object {
    const val PATH = "/demo/Main.java"
  }
}
