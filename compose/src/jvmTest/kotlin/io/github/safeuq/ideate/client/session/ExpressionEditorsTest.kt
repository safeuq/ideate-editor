package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.vfsModel
import com.jetbrains.rd.ide.model.CreationSide
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.MarkupTextControlExtension
import com.jetbrains.rd.ide.model.PermanentHeaderComponentTextControlExtension
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.TextControlLocation
import com.jetbrains.rd.ide.model.TextControlModel
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.reactive.IViewableMap
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addExpressionDocument
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.resetDocument
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The breakpoint expression editors' backend documents (ExpressionEditors). */
class ExpressionEditorsTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/605
   *
   * An expression typed into an empty field was never analysed. The text control had no header
   * extension: the backend threw while it set up its editor and never said it was ready. And
   * "visible" and "focused" are signals, so they are lost when sent before it is ready.
   */
  @Test
  fun theEditorIsReportedVisibleOnceTheBackendHasMadeIt() {
    fakeBackend.backend { it.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.client { session.expressionEditors.expect("box") {} }
    val received = mutableListOf<String>()
    lateinit var control: TextControlModel
    fakeBackend.backend { protocol ->
      val documentId = protocol.addExpressionDocument("box", "")
      protocol.documentsOperationModel.documents.getValue(documentId).textControls.view(
        Lifetime.Eternal,
      ) { lifetime, _, model ->
        control = model
        model.visibleChangedFromFrontend.advise(lifetime) { received += "visible $it" }
        model.focusChangedFromFrontend.advise(lifetime) { received += "focused $it" }
      }
    }
    fakeBackend.settle()
    fakeBackend.backend {
      assertTrue(control.extensions.any { it is PermanentHeaderComponentTextControlExtension })
      assertEquals(emptyList(), received)
    }

    fakeBackend.backend { control.backendReadyForEvents.set(true) }
    fakeBackend.settle()
    fakeBackend.backend { assertEquals(listOf("visible true", "focused true"), received) }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/444
   *
   * The document createDocument makes gets the client's own text control, as JetBrains Client adds
   * it, and shows as an embedded editor, not a tab.
   */
  @Test
  fun theExpressionDocumentGetsTheClientsOwnTextControl() {
    fakeBackend.backend { it.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    var shownKey: String? = null
    fakeBackend.client {
      session.expressionEditors.expect("8rginu2qkk8kps6rb0cu") { shownKey = it }
    }
    lateinit var documentId: RdDocumentId
    fakeBackend.backend { documentId = it.addExpressionDocument("8rginu2qkk8kps6rb0cu", "") }
    fakeBackend.settle()

    lateinit var control: KernelAwareTextControlId
    fakeBackend.backend { protocol ->
      val controls = protocol.documentsOperationModel.documents.getValue(documentId).textControls
      val (id, model) = controls.entries.single()
      control = id as KernelAwareTextControlId
      assertEquals(CreationSide.Frontend, model.creationSide)
      assertEquals(1, model.extensions.count { it is MarkupTextControlExtension })
      val caret = assertNotNull(model.initialState).caretState.carets.single()
      assertTrue(caret.id.isClient)
      assertEquals(1, caret.id.number)
      assertEquals(0, caret.offset.offset)
    }
    assertEquals(documentId, control.documentId)
    assertEquals(1, control.tabIndex)
    assertEquals(TextControlLocation.Unknown, control.kind)
    // The client id the fake connection was opened with, as the backend knows this client.
    assertEquals("c", control.clientId)
    assertEquals(RdProjectId("p-demo"), control.projectId)
    assertEquals(20, control.kernelEditorId.length)

    assertEquals(embeddedEditorKey(control), shownKey)
    val state = session.state.value
    assertEquals("", state.embeddedEditors[shownKey]?.text)
    assertTrue(state.editors.isEmpty(), "no tab: ${state.editors.map { it.path }}")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/444
   *
   * A document Ideate didn't ask for (another client's, or no extension) gets no control from it.
   */
  @Test
  fun aDocumentNotAskedForGetsNoControl() {
    fakeBackend.backend { it.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.client { session.expressionEditors.expect("mine") {} }
    lateinit var documentId: RdDocumentId
    fakeBackend.backend { documentId = it.addExpressionDocument("someone-else", "") }
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      assertTrue(
        protocol.documentsOperationModel.documents.getValue(documentId).textControls.isEmpty(),
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/444
   *
   * Closing the editor removes the client's text control, then the document, as JetBrains Client
   * does (no RPC), and the embedded editor goes.
   */
  @Test
  fun closingRemovesTheControlThenTheDocument() {
    fakeBackend.backend { it.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    var shownKey: String? = null
    fakeBackend.client { session.expressionEditors.expect("box") { shownKey = it } }
    lateinit var documentId: RdDocumentId
    val removals = mutableListOf<String>()
    fakeBackend.backend { protocol ->
      documentId = protocol.addExpressionDocument("box", "")
      val documents = protocol.documentsOperationModel.documents
      documents.getValue(documentId).textControls.advise(Lifetime.Eternal) { event ->
        if (event is IViewableMap.Event.Remove) removals += "control"
      }
      documents.advise(Lifetime.Eternal) { event ->
        if (event is IViewableMap.Event.Remove) removals += "document"
      }
    }
    fakeBackend.settle()
    val key = assertNotNull(shownKey)
    session.closeExpressionEditor(key)
    fakeBackend.settle()
    fakeBackend.backend { assertEquals(listOf("control", "document"), removals.toList()) }
    assertNull(session.state.value.embeddedEditors[key])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/444
   *
   * The editor's latest `expressionFlow` value is kept for the save, until it closes.
   */
  @Test
  fun theLatestExpressionIsKeptUntilClose() {
    fakeBackend.backend { it.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    var shownKey: String? = null
    val editors = session.expressionEditors
    fakeBackend.client { editors.expect("box") { shownKey = it } }
    fakeBackend.backend { it.addExpressionDocument("box", "") }
    fakeBackend.settle()
    val key = assertNotNull(shownKey)
    val first = buildJsonObject { put("expression", "a") }
    val latest = buildJsonObject { put("expression", "ab") }
    fakeBackend.client {
      editors.expressionChanged("box", first)
      editors.expressionChanged("box", latest)
      assertEquals(latest, editors.expression(key))
      editors.close(key)
      assertNull(editors.expression(key))
    }
  }

  /**
   * After a restart the logpoint's field showed on the saved text, before the backend had sent the
   * file's: looking for its line in the empty text threw.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/528
   */
  @Test fun aFieldOpensWhenItsFilesTextIsThere() = fieldWaitsForText(namedBeforeText = true)

  /**
   * The file's path can come after its text: a field waiting under the path must open then.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/528
   */
  @Test fun aFieldOpensWhenItsFilesPathIsThere() = fieldWaitsForText(namedBeforeText = false)

  private fun fieldWaitsForText(namedBeforeText: Boolean) {
    val path = "/home/demo/Main.java"
    lateinit var projectId: RdProjectId
    lateinit var documentId: RdDocumentId
    fakeBackend.backend {
      projectId = it.addSolution(1, "/home/demo").projectId
      it.answerFileOpen(projectId, path, 7, 1)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    val texts = mutableListOf<String>()
    fakeBackend.backend {
      documentId = it.openDocument(projectId, path, text = null, fileId = RdFileIdNew(7, 7, 0))
    }
    fakeBackend.settle()
    val name = { session.open(path) }
    val sendText = { fakeBackend.backend { it.resetDocument(documentId, "class A {}") } }
    val (first, second) = if (namedBeforeText) name to sendText else sendText to name
    first()
    fakeBackend.settle()
    fakeBackend.client { session.whenTextIsThere(path, texts::add) }
    assertEquals(emptyList(), texts)
    second()
    fakeBackend.settle()
    assertEquals(listOf("class A {}"), texts)
    fakeBackend.client { session.whenTextIsThere(path, texts::add) }
    assertEquals(2, texts.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/596
   *
   * The Breakpoints dialog's expression fields were plain for a file without a tab, as they need
   * its id and text. Both come from the backend, and no tab opens.
   */
  @Test
  fun aFileIsReadWithoutATab() {
    val path = "/home/demo/Main.java"
    val read = mutableListOf<ClientSession.BackendFile?>()
    var present = true
    fakeBackend.backend { protocol ->
      protocol.answerFileOpen(protocol.addSolution(1, "/home/demo").projectId, path, 7, 1, 11)
      protocol.vfsModel.getContent.set { _ ->
        if (present) "class A {\r\n}".encodeToByteArray() else ByteArray(0)
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.client { session.readFile(path, onRead = read::add) }
    fakeBackend.settle()
    assertEquals("class A {\n}", read.single()?.text)
    assertEquals(RdFileIdNew(7, 7, 0), read.single()?.id)
    assertEquals(emptyList(), session.state.value.editors)
    present = false
    fakeBackend.client { session.readFile(path, onRead = read::add) }
    fakeBackend.settle()
    assertEquals(2, read.size)
    assertNull(read.last())
  }
}
