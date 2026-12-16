package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.CreationSide
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.MarkupTextControlExtension
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.TextControlLocation
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.reactive.IViewableMap
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addExpressionDocument
import io.github.safeuq.ideate.client.testing.addSolution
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
      assertTrue(model.extensions.single() is MarkupTextControlExtension)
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
}
