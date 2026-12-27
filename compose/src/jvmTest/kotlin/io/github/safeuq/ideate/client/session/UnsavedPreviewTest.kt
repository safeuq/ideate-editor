package io.github.safeuq.ideate.client.session

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.jetbrains.codeWithMe.model.vfsModel
import com.jetbrains.rd.ide.model.CreationSide
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.MarkupDocumentExtension
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdResponses
import com.jetbrains.rd.ide.model.RdSuccessResponse
import com.jetbrains.rd.ide.model.SuccessfulRequestComposite
import com.jetbrains.rd.ide.model.TextControlLocation
import com.jetbrains.rd.ide.model.UndoParametersDocumentExtension
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.fileEditorsModel
import com.jetbrains.rd.ide.model.requestResponseModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.kernel.FindInFilesQuery
import io.github.safeuq.ideate.client.kernel.FindInFilesRow
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.resetDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.solutionFor
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.testing.textControlModel
import io.github.safeuq.ideate.client.ui.PopupPreview
import io.github.safeuq.ideate.client.ui.PopupPreviewView
import io.github.safeuq.ideate.client.ui.PreviewedFile
import io.github.safeuq.ideate.client.ui.rowsAfterTyping
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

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

  private val requests = mutableListOf<Long>()

  /** Whether the backend sends a document's text at once. */
  private var answers = true

  @AfterTest fun close() = fakeBackend.close()

  /** The file is saved as "class A {}"; the backend's document has [unsaved], or none if null. */
  private fun start(unsaved: String?) {
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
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
        requests += it.requests.map { holder -> holder.requestId }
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

  /** The "A" of "class A {}". */
  private val row =
    FindInFilesRow(
      emptyList(),
      0,
      6,
      1,
      virtualFileIdJson(RdFileIdNew(7, 7, 0)),
      "Main.java",
      "Main.java",
      null,
    )

  /** Runs [action] with the key of the popup's preview of the file, and closes it after that. */
  private fun inPreview(action: (key: String?) -> Unit) = runBlocking {
    val shown = CompletableDeferred<String?>()
    val preview = launch(Dispatchers.Default) { session.showPreviewEditor(row, shown::complete) }
    val key = withTimeout(5_000) { shown.await() }
    fakeBackend.settle()
    action(key)
    preview.cancelAndJoin()
    fakeBackend.settle()
  }

  private fun shown(key: String?) = session.state.value.embeddedEditors[key]

  /** The backend answers every edit so far with success. */
  private fun confirm() {
    fakeBackend.backend { protocol ->
      protocol.documentsOperationModel.requestResponseModel.responsesWithTime.fire(
        RdResponses(requests.map { RdSuccessResponse(null, it) }, 0),
      )
    }
    fakeBackend.settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/827
   *
   * The popup's preview was read-only. Its editor is the client's own, without a tab; a letter the
   * backend hasn't confirmed when the popup closes keeps the document until it is.
   */
  @Test
  fun thePopupsPreviewIsTypedInto() {
    start(unsaved = "class A {}")
    inPreview { key ->
      assertEquals(listOf("editor"), asked)
      session.showInPreview(checkNotNull(key), 7)
      fakeBackend.settle()
      val file = checkNotNull(shown(key))
      assertEquals(listOf<Any>("class A {}", 7, true), file.run { listOf(text, caret, editable) })
      assertTrue(file.caretToShow > 0)
      session.focusEmbedded(key)
      session.type('b')
      fakeBackend.settle()
      assertEquals(listOf<Any>("class Ab {}", 8), shown(key)!!.run { listOf(text, caret) })
      assertEquals(emptyList(), session.state.value.editors)
    }
    assertEquals(emptyMap(), session.state.value.embeddedEditors)
    var kept = emptyList<Pair<String, String?>>()
    fakeBackend.connection.askUnconfirmedEdits { files ->
      kept = files.map { it.path to it.result }
    }
    fakeBackend.settle()
    assertEquals(listOf<Pair<String, String?>>(path to "class Ab {}"), kept)
    assertEquals(setOf(documentId), documents())
    confirm()
    assertEquals(emptySet(), documents())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/827
   *
   * The preview shown again shows the file, and closing it without typing leaves nothing behind.
   */
  @Test
  fun aPopupsPreviewLeavesNoDocument() {
    start(unsaved = "class A {}")
    repeat(2) {
      inPreview { key -> assertEquals("class A {}", shown(key)?.text) }
      assertEquals(emptySet(), documents())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/827
   *
   * The backend takes the document of a file it has none for away: no editor, so the popup shows
   * the saved text.
   */
  @Test
  fun aFileWithoutADocumentHasNoEditor() {
    start(unsaved = null)
    inPreview { key -> assertEquals(null, shown(key)) }
    read()
    assertEquals(listOf<String?>("class A {}"), read)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/827
   *
   * The popup's preview starts with the caret behind the match. Typing leaves the caret where it is
   * and moves the match, also when a Replace runs at that moment.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun typingInThePopupsPreviewMovesTheMatch() {
    start(unsaved = "class A {}")
    fakeBackend.backend { it.sendEditorSchemes() }
    fakeBackend.settle()
    var rows by mutableStateOf(listOf(row))
    var isReplacing by mutableStateOf(false)
    val preview = PopupPreview()
    showUi(
      600,
      400,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          PreviewedFile(preview, rows.first(), rows, session, isReplacing) { id, change ->
            rowsAfterTyping(rows, id, change).also { rows = it }
          }
          PopupPreviewView(
            preview,
            rows,
            session.state.collectAsState().value.scheme,
            session,
            FindInFilesQuery("A"),
            Modifier.fillMaxSize(),
          )
        }
      },
    ) {
      fun file() = session.state.value.embeddedEditors[preview.key]
      fun settle() =
        repeat(3) {
          mainClock.advanceTimeBy(100)
          waitForIdle()
          fakeBackend.settle()
        }
      waitUntil(timeoutMillis = 5_000) {
        settle()
        file()?.caret == 7
      }
      onRoot().performMouseInput { click(Offset(400f, 300f)) }
      settle()
      assertEquals(preview.key, session.state.value.focusedEmbedded)
      session.showInPreview(checkNotNull(preview.key), 0)
      settle()
      onNode(isFocused()).performKeyInput { pressKey(Key.X) }
      settle()
      assertEquals(listOf<Any?>("xclass A {}", 1), file()?.run { listOf<Any?>(text, caret) })
      assertEquals(7, rows.single().navigationOffset)
      // Typed while a Replace runs: the match moves when that is done.
      isReplacing = true
      settle()
      onNode(isFocused()).performKeyInput { pressKey(Key.Y) }
      settle()
      assertEquals(7, rows.single().navigationOffset)
      isReplacing = false
      settle()
      assertEquals(8, rows.single().navigationOffset)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/942
   *
   * A drag in the preview without a click before it selected in the main editor's file, and the
   * next letter went there too.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun aDragInThePopupsPreviewSelectsThere() {
    start(unsaved = "class A {}")
    fakeBackend.backend { it.sendEditorSchemes() }
    fakeBackend.settle()
    fakeBackend.backend {
      it.openDocument(projectId, "/home/demo/Tab.java", "class Tab {}")
    }
    fakeBackend.settle()
    val preview = PopupPreview()
    showUi(
      600,
      400,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          PreviewedFile(preview, row, listOf(row), session, false) { _, _ ->
            listOf(row)
          }
          PopupPreviewView(
            preview,
            listOf(row),
            session.state.collectAsState().value.scheme,
            session,
            FindInFilesQuery("A"),
            Modifier.fillMaxSize(),
          )
        }
      },
    ) {
      fun file() = session.state.value.embeddedEditors[preview.key]
      fun mainFile() = session.state.value.editors.single()
      fun settle() =
        repeat(3) {
          mainClock.advanceTimeBy(100)
          waitForIdle()
          fakeBackend.settle()
        }
      waitUntil(timeoutMillis = 5_000) {
        settle()
        file()?.caret == 7
      }
      assertEquals(null, session.state.value.focusedEmbedded)
      val mainBefore = mainFile().run { listOf<Any>(text, selectionStart, selectionEnd) }
      // The first line, under the title: from behind its end to its start.
      onRoot().performMouseInput {
        moveTo(Offset(400f, 48f))
        press()
        moveTo(Offset(300f, 48f))
        moveTo(Offset(10f, 48f))
        release()
      }
      settle()
      assertEquals(listOf(0, 10), file()?.run { listOf(selectionStart, selectionEnd) })
      onNode(isFocused()).performKeyInput { pressKey(Key.X) }
      settle()
      assertEquals("x", file()?.text)
      assertEquals(
        mainBefore,
        mainFile().run { listOf<Any>(text, selectionStart, selectionEnd) },
      )
    }
  }
}
