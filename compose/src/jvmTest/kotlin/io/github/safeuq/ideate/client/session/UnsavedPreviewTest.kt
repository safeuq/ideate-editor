package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.vfsModel
import com.jetbrains.rd.ide.model.CreationSide
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.MarkupDocumentExtension
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.SuccessfulRequestComposite
import com.jetbrains.rd.ide.model.TextControlLocation
import com.jetbrains.rd.ide.model.UndoParametersDocumentExtension
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.fileEditorsModel
import com.jetbrains.rd.ide.model.requestResponseModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.resetDocument
import io.github.safeuq.ideate.client.testing.solutionFor
import io.github.safeuq.ideate.client.testing.textControlModel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The text of a file without a tab, for a preview, when the backend hasn't saved its changes. */
class UnsavedPreviewTest {
  private val fakeBackend = FakeBackend()
  private var path = "/home/demo/Main.java"
  private val documentId: RdDocumentId = RdDocumentIdWithFileId(RdFileIdNew(7, 7, 0))
  private lateinit var projectId: RdProjectId
  private lateinit var session: ClientSession
  private val read = mutableListOf<String?>()

  /** What the client asked of the backend besides the text: edits, tabs, editors. */
  private val asked = mutableListOf<String>()

  /** Whether the backend sends a document's text at once. */
  private var answers = true

  @AfterTest fun close() = fakeBackend.close()

  /** The file is saved as "class A {}"; the backend's document has [unsaved], or none if null. */
  private fun start(unsaved: String?) {
    fakeBackend.backend { protocol ->
      projectId = protocol.addSolution(1, "/home/demo").projectId
      val composite = protocol.answerFileOpen(projectId, path, 7, 1, 10)
      protocol.solutionFor(projectId).fileEditorsModel.requestComposite.set { _ ->
        asked += "tab"
        SuccessfulRequestComposite(composite)
      }
      protocol.vfsModel.getContent.set { _ -> "class A {}".encodeToByteArray() }
      val documentsModel = protocol.documentsOperationModel
      documentsModel.requestResponseModel.requestsWithTime.advise(Lifetime.Eternal) {
        asked += "edit"
      }
      documentsModel.documents.view(Lifetime.Eternal) { documentLifetime, id, document ->
        if (document.creationSide != CreationSide.Frontend) return@view
        extensions = document.extensions.map { it::class }
        document.textControls.view(documentLifetime) { _, control, _ ->
          if (control.kind != TextControlLocation.EditorTab) asked += "editor"
        }
        // `invokeLater` in `synchronizeDocument`: not before the client's message is confirmed.
        if (unsaved == null) protocol.scheduler.queue { documentsModel.documents.remove(id) }
        else if (answers) protocol.resetDocument(id, unsaved)
      }
    }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    asked.clear()
  }

  private var extensions = emptyList<Any>()

  private fun read() {
    fakeBackend.client { session.readShownFile(path) { read += it?.text } }
    fakeBackend.settle()
  }

  private fun documents(): Set<RdDocumentId> {
    lateinit var ids: Set<RdDocumentId>
    fakeBackend.backend { ids = it.documentsOperationModel.documents.keys.toSet() }
    fakeBackend.settle()
    return ids
  }

  /**
   * The preview showed the saved text, so its lines were off until the backend saved the file. The
   * file is neither open nor edited for the backend, and its document doesn't stay.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/700
   */
  @Test
  fun aPreviewShowsUnsavedChanges() {
    start(unsaved = "// new\nclass A {}")
    read()
    assertEquals(emptySet(), documents())
    read()
    assertEquals(listOf<String?>("// new\nclass A {}", "// new\nclass A {}"), read)
    assertEquals(
      listOf<Any>(MarkupDocumentExtension::class, UndoParametersDocumentExtension::class),
      extensions,
    )
    assertEquals(emptyList(), asked)
    assertEquals(emptyList(), session.state.value.editors)
    assertEquals(emptySet(), documents())
  }

  /**
   * A file the backend has no document for still shows its saved text.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/700
   */
  @Test
  fun withoutADocumentItIsTheSavedText() {
    start(unsaved = null)
    read()
    assertEquals(listOf<String?>("class A {}"), read)
    assertEquals(emptySet(), documents())
  }

  /**
   * A click on a preview opens the file before its text is there: the backend puts the tab's editor
   * into the document the preview added, so that document stays.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/700
   */
  @Test
  fun aTabTakesThePreviewsDocument() {
    answers = false
    start(unsaved = "// new\nclass A {}")
    read()
    session.open(path)
    fakeBackend.settle()
    fakeBackend.backend { it.resetDocument(documentId, "// new\nclass A {}") }
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      val control =
        KernelAwareTextControlId(
          "editor",
          documentId,
          24,
          TextControlLocation.EditorTab,
          "c",
          projectId,
        )
      val document = protocol.documentsOperationModel.documents.getValue(documentId)
      document.textControls[control] = textControlModel(emptyArray())
    }
    fakeBackend.settle()
    read()
    assertEquals(setOf(documentId), documents())
    assertEquals("// new\nclass A {}", session.state.value.editors.single().text)
    assertEquals(listOf<String?>("// new\nclass A {}", "// new\nclass A {}"), read)
  }

  /**
   * A heading that isn't in the file opens nothing, as in JetBrains Client; one that is there opens
   * the file with the caret at it.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/809
   */
  @Test
  fun aLinkToAHeadingOpensTheFileOnlyWithIt() {
    path = "/home/demo/notes.md"
    start(unsaved = "# One\n\n# Two\n")
    session.openAtFragment(path, "three")
    fakeBackend.settle()
    assertEquals("Cannot find header to navigate to", session.state.value.notice?.text)
    assertEquals(emptyList(), asked)
    session.openAtFragment(path, "two")
    fakeBackend.settle()
    assertEquals(listOf("tab"), asked)
  }
}
