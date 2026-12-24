package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addGutterIcon
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The marks below the caret while text is typed: they move at once, not with the backend's echo.
 */
class TypingAboveMarksTest {
  private val fakeBackend = FakeBackend()
  private val path = "/home/demo/Main.java"
  private val text = "int a;\nint b;\n"
  private lateinit var session: ClientSession
  private lateinit var documentId: RdDocumentId

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun open() {
    lateinit var project: RdProjectId
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      project = solution.projectId
      composite = protocol.answerFileOpen(project, path, 7, 24)
    }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo", initialFile = path)
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.sendEditorSchemes()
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

  /** What the backend does to the marks, and the file as it is shown after that. */
  private fun backendSends(action: (IProtocol) -> Unit): EditorFile {
    fakeBackend.backend(action)
    fakeBackend.settle()
    // Highlights are published a little later than they come (`MARKUP_DELAY_MS`).
    Thread.sleep(300)
    fakeBackend.settle()
    return shown()
  }

  private fun shown() = session.state.value.editors.single { it.path == path }

  private fun type(character: Char): EditorFile {
    session.type(character)
    fakeBackend.settle()
    return shown()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/718
   *
   * The icon of `int b;` stayed at its old offset until the backend sent it again: after Enter it
   * was on the wrong line, and its late move composed the editor once more per letter.
   */
  @Test
  fun `a gutter icon moves with the text typed above it`() {
    open()
    val icon = "expui/gutter/extAnnotation.svg"
    val line = text.indexOf("int b;")
    val before = backendSends { it.addGutterIcon(documentId, text, 5, line, icon) }
    assertEquals(listOf(line), before.gutterIcons.map { it.offset })

    val typed = type('x')
    assertEquals(listOf(line + 1), typed.gutterIcons.map { it.offset })
    val echoed = backendSends {
      it.addGutterIcon(documentId, typed.text, 5, line + 1, icon, update = true)
    }
    assertEquals(typed, echoed)

    val entered = type('\n')
    assertEquals(entered.text.indexOf("int b;"), entered.gutterIcons.single().offset)
  }
}
