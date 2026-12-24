package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.fileEditorsModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.saveTabs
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
}
