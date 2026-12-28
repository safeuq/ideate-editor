package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.ClipboardContent
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.clipboardModel
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.requestResponseModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.recordActionCalls
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The backend's actions that read the clipboard get the client's one first. */
class ClipboardActionsTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1060
   *
   * Compare with Clipboard and the others ran with what the backend had, without a text copied in
   * another app. The clipboard is read only for them.
   */
  @Test
  fun theClipboardGoesBeforeAnActionThatReadsIt() {
    val seen = CopyOnWriteArrayList<String>()
    val projectId = RdProjectId("p-alpha")
    val fileId = RdFileIdOld("file", "Main.java")
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha")
      protocol.clipboardModel.content.advise(protocol.lifetime) { content: ClipboardContent? ->
        content?.let { seen += "${it.text}, internal ${it.internal}" }
      }
      protocol.recordActionCalls(CopyOnWriteArrayList())
      protocol.documentsOperationModel.requestResponseModel.requestsWithTime.advise(
        protocol.lifetime,
      ) { requests ->
        seen +=
          requests.requests
            .map { it.request }
            .filterIsInstance<RdCallActionRequest>()
            .map {
              it.actionId
            }
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      val composite = RdFileEditorCompositeId(fileId, "c", 1, projectId)
      protocol.addComposite(fileId, composite)
      protocol.openDocument(projectId, "/demo/Main.java", "class Main {}")
      protocol.setCompositeEditor(composite, 1)
    }
    fakeBackend.settle()
    var reads = 0
    session.systemClipboard = {
      reads++
      "made up\r\ntext"
    }
    fun run(actionId: String) {
      session.runEditorAction(listOf(actionId)) { true }
      fakeBackend.settle()
    }
    run("ReformatCode")
    assertEquals(0, reads)
    run("CompareClipboardWithSelection")
    // The same text isn't sent twice.
    run("Unscramble")
    assertEquals(
      listOf(
        "ReformatCode",
        "made up\ntext, internal false",
        "CompareClipboardWithSelection",
        "Unscramble",
      ),
      seen.toList(),
    )
  }
}
