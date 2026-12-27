package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.fileEditorsModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.saveTabs
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.solutionFor
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The remembered tabs, when the selected one's file is gone. */
class MissingTabTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/729
   *
   * The backend wasn't told of the tab the screen then showed: it stayed "Paused…" and Debug did
   * nothing.
   */
  @Test
  fun theFirstTabIsSelectedWhenTheSelectedOnesFileIsGone() {
    val left = "/home/demo/Main.java"
    val gone = "/home/demo/Gone.java"
    val slot =
      OpenEditors(
          MemoryText(),
          JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile()),
        )
        .slot("link")
    slot.saveTabs("p-demo", listOf(WorkspaceTab(left), WorkspaceTab(gone, current = true)))
    val selected = CopyOnWriteArrayList<RdFileEditorCompositeId?>()
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      composite = protocol.answerFileOpen(solution.projectId, left, 7, 24, missing = gone)
      solution.fileEditorsModel.selectionChanged.advise(protocol.lifetime) {
        selected += it.newEditorId?.compositeId
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo", savedEditors = slot)
    fakeBackend.settle()
    assertEquals(left, session.state.value.selectedEditor)
    assertEquals(listOf<RdFileEditorCompositeId?>(composite), selected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/937
   *
   * The file in front is deleted in Project: the backend takes its editor away, and hears of the
   * tab that is in front then. Without that the breadcrumbs stayed on the deleted file.
   */
  @Test
  fun theNextTabIsSelectedWhenTheBackendClosesTheOneInFront() {
    val project = RdProjectId("p-demo")
    val paths = listOf("/home/demo/Main.java", "/home/demo/Gone.java")
    val selected = CopyOnWriteArrayList<RdFileEditorCompositeId?>()
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      solution.fileEditorsModel.selectionChanged.advise(protocol.lifetime) {
        selected += it.newEditorId?.compositeId
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    val documents = mutableListOf<RdDocumentId>()
    val composites = mutableListOf<RdFileEditorCompositeId>()
    val known = mutableMapOf<String, Int>()
    paths.forEachIndexed { index, path ->
      fakeBackend.backend {
        composites += it.answerFileOpen(project, path, 7 + index, 24 + index, known = known)
      }
      session.open(path)
      fakeBackend.settle()
      fakeBackend.backend {
        documents += it.openDocument(project, path, "class A {}", fileId = composites[index].fileId)
        it.setCompositeEditor(composites[index], 24 + index)
      }
      fakeBackend.settle()
    }
    assertEquals(paths[1], session.state.value.selectedEditor)
    assertEquals(composites[1], selected.last())
    fakeBackend.backend { protocol ->
      protocol.solutionFor(project).fileEditorsModel.backendDeferredComposites.remove(composites[1])
      protocol.documentsOperationModel.documents.remove(documents[1])
    }
    fakeBackend.settle()
    assertEquals(paths[0], session.state.value.selectedEditor)
    assertEquals(composites[0], selected.last())
  }
}
