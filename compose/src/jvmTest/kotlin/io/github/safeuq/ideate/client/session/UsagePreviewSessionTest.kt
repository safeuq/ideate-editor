package io.github.safeuq.ideate.client.session

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.TextControlLocation
import com.jetbrains.rd.ide.model.documentsOperationModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addDiffMark
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.addTextControl
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.openSecondEditor
import io.github.safeuq.ideate.client.testing.resetDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.lux.UsagePreview
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Find window's preview (`UsagePreviewPanel`) of a file that gets a tab afterwards. */
class UsagePreviewSessionTest {
  private val fakeBackend = FakeBackend()
  private val projectId = RdProjectId("p-alpha")

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun previewing(isReadonly: Boolean = false): Pair<ClientSession, RdDocumentId> {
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
          withCaret = true,
          withMarkup = true,
        )
      protocol.documentsOperationModel.documents[documentId]!!
        .textControls
        .values
        .single()
        .isReadonly
        .set(isReadonly)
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
    // One that can be typed into asks for the path at once.
    val (session, _) = previewing(isReadonly = true)
    assertEquals(listOf("document-7"), session.state.value.previewFiles.values.toList())
    session.open(PATH)
    fakeBackend.settle()
    assertEquals(listOf(PATH), session.state.value.previewFiles.values.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/971
   *
   * A match of Find in Files opens in a tab: the file's path is known before the tab's editor is
   * there, and the caret meant for the tab went to the preview.
   */
  @Test
  fun theTabGetsTheCaretOfTheMatch() {
    val (session, documentId) = previewing(isReadonly = true)
    session.openSelected(PATH, offset = 2, length = 2)
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.openSecondEditor(projectId, documentId, TEXT, tabIndex = 1)
      protocol.setCompositeEditor(
        RdFileEditorCompositeId(RdFileIdNew(7, 7, 0), "c", 1, projectId),
        1,
      )
    }
    fakeBackend.settle()
    val tab = session.state.value.editors.single()
    assertEquals(Triple(4, 2, 4), Triple(tab.caret, tab.selectionStart, tab.selectionEnd))
    assertEquals(1, tab.caretToShow)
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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/827
   *
   * The preview is typed into: without a tab, beside the file's tab, which has the same text and
   * its own caret, and after the tab was closed.
   */
  @Test
  fun thePreviewIsTypedIntoWithAndWithoutATab() {
    val (session, documentId) = previewing()
    fun inPreview() = session.state.value.embeddedEditors.getValue("kernel:preview")
    session.focusEmbedded("kernel:preview")
    session.type('x')
    fakeBackend.settle()
    assertEquals(listOf("xa one", 1, true), inPreview().run { listOf(text, caret, canUndo) })
    assertEquals(listOf(PATH to "xa one"), unconfirmed())

    fakeBackend.backend { protocol ->
      protocol.addTextControl(documentId, projectId, "tab", TextControlLocation.EditorTab)
    }
    fakeBackend.settle()
    session.type('y')
    fakeBackend.settle()
    val inTab = session.state.value.editors.single()
    assertEquals(listOf("xya one", 2), inPreview().run { listOf(text, caret) })
    assertEquals(listOf("xya one", true), inTab.run { listOf(text, canUndo) })

    fakeBackend.backend { protocol ->
      val document = protocol.documentsOperationModel.documents[documentId]!!
      document.textControls.remove(
        document.textControls.keys.single { it.kind == TextControlLocation.EditorTab },
      )
    }
    fakeBackend.settle()
    session.type('z')
    fakeBackend.settle()
    assertEquals(listOf("xyza one", 3), inPreview().run { listOf(text, caret) })
    assertEquals(listOf(PATH to "xyza one"), unconfirmed())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/827
   *
   * Another usage is chosen right after a letter: the preview's editor closes before the backend
   * confirmed the letter, which is kept until then. The next preview of the file shows it.
   */
  @Test
  fun aLetterOutlivesItsPreview() {
    val (session, documentId) = previewing()
    session.focusEmbedded("kernel:preview")
    session.type('x')
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.documentsOperationModel.documents[documentId]!!.textControls.clear()
    }
    fakeBackend.settle()
    assertEquals(emptyMap(), session.state.value.embeddedEditors)
    assertEquals(listOf(PATH to "xa one"), unconfirmed())
    fakeBackend.backend { protocol ->
      protocol.addTextControl(documentId, projectId, "next", TextControlLocation.Preview)
    }
    fakeBackend.settle()
    assertEquals("xa one", session.state.value.embeddedEditors["kernel:next"]?.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/827
   *
   * A click into the preview's text, then the keyboard's keys.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun thePreviewTakesKeys() {
    val (session, _) = previewing()
    fun text() = session.state.value.embeddedEditors.getValue("kernel:preview").text
    showUi(
      600,
      400,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          UsagePreview(
            "kernel:preview",
            session.state.collectAsState().value,
            session,
            Modifier.fillMaxSize(),
          )
        }
      },
    ) {
      fun settle() {
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
        fakeBackend.settle()
        waitForIdle()
      }
      settle()
      onRoot().performMouseInput { click(Offset(400f, 200f)) }
      settle()
      assertEquals("kernel:preview", session.state.value.focusedEmbedded)
      onNode(isFocused()).performKeyInput { pressKey(Key.X) }
      settle()
      assertEquals("a onex", text())
      onNode(isFocused()).performKeyInput { pressKey(Key.Backspace) }
      settle()
      assertEquals("a one", text())
    }
  }

  private fun unconfirmed(): List<Pair<String, String?>> {
    var files: List<UnconfirmedFile>? = null
    fakeBackend.connection.askUnconfirmedEdits { files = it }
    fakeBackend.settle()
    return checkNotNull(files).map { it.path to it.result }
  }

  private companion object {
    const val PATH = "/demo/Main.java"
    const val TEXT = "a one"
    /** Highlights are published a little later than they come (`MARKUP_DELAY_MS`). */
    const val MARKUP_SETTLE_MS = 300L
  }
}
