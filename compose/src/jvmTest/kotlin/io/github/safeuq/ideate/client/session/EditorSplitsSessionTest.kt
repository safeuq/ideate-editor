package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.fileEditorsModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addGutterIcon
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.openSecondEditor
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.solutionFor
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** A session with one file open in two parts of the window (docs/plans/editor-splits.md). */
class EditorSplitsSessionTest {
  private val fakeBackend = FakeBackend()
  private val path = "/home/demo/Main.java"
  private val text = "class Main {}"
  private lateinit var project: RdProjectId
  private lateinit var documentId: RdDocumentId
  private lateinit var composite: RdFileEditorCompositeId
  private lateinit var session: ClientSession

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun openFile() {
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      project = solution.projectId
      composite = protocol.answerFileOpen(project, path, 7, 24)
    }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo", initialFile = path)
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      documentId =
        protocol.openDocument(
          project,
          path,
          text,
          fileId = RdFileIdNew(7, 7, 0),
          withCaret = true,
          withMarkup = true,
        )
      protocol.setCompositeEditor(composite, 24)
    }
    fakeBackend.settle()
  }

  private fun openSecond(): () -> Unit {
    lateinit var close: () -> Unit
    fakeBackend.backend { close = it.openSecondEditor(project, documentId, text, 25) }
    fakeBackend.settle()
    return close
  }

  private fun addIcon(id: Long, start: Int) {
    fakeBackend.backend { it.addGutterIcon(documentId, text, id, start, "icon.svg") }
    fakeBackend.settle()
  }

  private fun iconOffsets(): List<Int> {
    // Published after a short wait, with the marks that come right after.
    Thread.sleep(300)
    fakeBackend.settle()
    return session.state.value.editors.single().gutterIcons.map { it.offset }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * Each editor has its own markup. The marks of both were drawn in the one that is shown, twice
   * where they are the same, and closing one editor took the other's marks along.
   */
  @Test
  fun anEditorShowsOnlyItsOwnMarks() {
    openFile()
    addIcon(1, 0)
    assertEquals(listOf(0), iconOffsets())
    val close = openSecond()
    // The ids are counted for each editor.
    addIcon(1, 6)
    assertEquals(listOf(6), iconOffsets())
    fakeBackend.backend { close() }
    assertEquals(listOf(0), iconOffsets())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * The kept copy and the merge window take the edits from here: one document, each letter once.
   */
  @Test
  fun unconfirmedTextOfAFileInTwoEditorsIsKeptOnce() {
    openFile()
    openSecond()
    session.type('x')
    session.type('y')
    fakeBackend.settle()
    assertEquals("xy$text", session.state.value.editors.single().text)
    var unconfirmed: List<UnconfirmedFile>? = null
    fakeBackend.connection.askUnconfirmedEdits { unconfirmed = it }
    fakeBackend.settle()
    val file = checkNotNull(unconfirmed).single()
    assertEquals(path, file.path)
    assertEquals(listOf("xy"), file.edits.map { it.text })
    assertEquals(text, file.base)
    assertEquals("xy$text", file.result)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * The backend runs Backspace and other actions only in the editor of the selected composite, so
   * it must hear which of a file's composites is used now, also when the tab stays the same.
   */
  @Test
  fun theBackendHearsWhichEditorOfTheFileIsUsed() {
    openFile()
    val selected = CopyOnWriteArrayList<Int?>()
    val second = composite.copyWithIndex(25)
    fakeBackend.backend { protocol ->
      val fileEditors = protocol.solutionFor(project).fileEditorsModel
      fileEditors.selectionChanged.advise(Lifetime.Eternal) { event ->
        selected += event.newEditorId?.compositeId?.index
      }
      protocol.addComposite(composite.fileId, second)
    }
    fakeBackend.settle()
    openSecond()
    fakeBackend.backend { it.setCompositeEditor(second, 25) }
    fakeBackend.settle()
    assertEquals(25, selected.lastOrNull())
    fakeBackend.backend {
      it.solutionFor(project).fileEditorsModel.backendDeferredComposites.remove(second)
    }
    fakeBackend.settle()
    assertEquals(24, selected.last())
  }

  private fun RdFileEditorCompositeId.copyWithIndex(index: Int) =
    RdFileEditorCompositeId(fileId, clientId, index, projectId)
}
