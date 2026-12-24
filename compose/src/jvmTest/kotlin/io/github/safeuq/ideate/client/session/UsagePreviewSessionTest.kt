package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.TextControlLocation
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addDiffMark
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.addTextControl
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.resetDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Find window's preview (`UsagePreviewPanel`) of a file that gets a tab afterwards. */
class UsagePreviewSessionTest {
  private val fakeBackend = FakeBackend()
  private val projectId = RdProjectId("p-alpha")

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun previewing(): Pair<ClientSession, RdDocumentId> {
    lateinit var documentId: RdDocumentId
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      protocol.addSolution(1, "/work/alpha")
      protocol.answerFileOpen(projectId, PATH, backendId = 7, index = 1)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      documentId =
        protocol.openDocument(
          projectId,
          PATH,
          TEXT,
          kind = TextControlLocation.Preview,
          fileId = RdFileIdNew(7, 7, 0),
          controlName = "preview",
          withMarkup = true,
        )
    }
    fakeBackend.settle()
    fakeBackend.backend { it.sendEditorSchemes() }
    fakeBackend.settle()
    return session to documentId
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/608
   *
   * The preview comes before the backend's file has a path here: it must follow to the real path,
   * or it looks for its text in a tab that doesn't exist and goes blank.
   */
  @Test
  fun thePathMayComeAfterThePreview() {
    val (session, _) = previewing()
    assertEquals(listOf("document-7"), session.state.value.previewFiles.values.toList())
    session.open(PATH)
    fakeBackend.settle()
    assertEquals(listOf(PATH), session.state.value.previewFiles.values.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/608
   *
   * Opening the previewed file in a tab loads the same text again; the marked usage stays in place.
   */
  @Test
  fun theMarkStaysWhenTheFileGetsATab() {
    val (session, documentId) = previewing()
    fakeBackend.backend { protocol ->
      protocol.addDiffMark(projectId, documentId, TEXT, id = 1, start = 2, end = 5)
    }
    fakeBackend.settle()
    val key = session.state.value.previewFiles.keys.single()
    fun marks() = session.state.value.diffMarks[key]?.map { it.start to it.end }
    Thread.sleep(MARKUP_SETTLE_MS)
    fakeBackend.settle()
    assertEquals(listOf(2 to 5), marks(), "without a tab")
    fakeBackend.backend { protocol ->
      protocol.addTextControl(documentId, projectId, "tab", TextControlLocation.EditorTab)
    }
    fakeBackend.settle()
    fakeBackend.backend { protocol -> protocol.resetDocument(documentId, TEXT) }
    Thread.sleep(MARKUP_SETTLE_MS)
    fakeBackend.settle()
    assertEquals(listOf(2 to 5), marks(), "with a tab")
  }

  private companion object {
    const val PATH = "/demo/Main.java"
    const val TEXT = "a one"
    /** Highlights are published a little later than they come (`MARKUP_DELAY_MS`). */
    const val MARKUP_SETTLE_MS = 300L
  }
}
