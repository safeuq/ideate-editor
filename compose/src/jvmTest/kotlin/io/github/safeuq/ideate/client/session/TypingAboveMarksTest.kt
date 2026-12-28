package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.ide.model.ColorIconModel
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RgbColor
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addCodeVision
import io.github.safeuq.ideate.client.testing.addGutterFill
import io.github.safeuq.ideate.client.testing.addGutterIcon
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.removeHighlighters
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.ui.IconJar
import io.github.safeuq.ideate.client.ui.theme.ISLANDS_DARK
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1049
   *
   * The colour of a line's code is a square in the gutter, in just that colour in every theme. It
   * takes no click, as there is nothing to choose a colour with.
   */
  @Test
  fun `the colour in a line is a square in the gutter`() {
    open()
    // A colour the dark theme changes in its own icons.
    val colour = ColorIconModel(RgbColor(0x6C, 0x70, 0x7E))
    val icon = backendSends {
      it.addGutterIcon(documentId, text, 5, 0, icon = "", model = colour)
    }
      .gutterIcons
      .single()

    val clientLib = checkNotNull(System.getProperty("jetbrainsClientLib"))
    val iconJar = IconJar(File(clientLib, "intellij.platform.icons.jar"))
    val square = iconJar.svg(icon.iconPaths.single(), ISLANDS_DARK)!!
    assertTrue(
      """x="1" y="0" width="13" height="13" fill="#6c707e" fill-opacity="1.0"""" in square,
      square,
    )
    assertFalse(icon.hasLeftAction)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/881
   *
   * A line's coverage comes as a bar in the gutter in its key's background colour. The text and the
   * scroll bar get nothing of it.
   */
  @Test
  fun `a coverage mark is a bar in the gutter`() {
    open()
    val mark = backendSends {
      it.addGutterFill(documentId, text, 1, 0, "LINE_FULL_COVERAGE")
    }
      .highlights
      .single()
    assertEquals(0xFF1E1F22 to 8, mark.gutterFill?.run { color to maxWidth })
    assertEquals(TextStyle(), mark.style)
    assertEquals(null, mark.errorStripeColor)
  }

  private fun EditorFile.visions() = highlights.mapNotNull { highlight ->
    highlight.codeVision?.let { highlight.id to it.text }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/710
   *
   * After about every second letter the backend removes all Code Vision entries and adds them again
   * with new ids. Nothing to see changes, but the new ids composed the editor once more. An entry
   * with another text or place is a new one; the backend changes and removes an entry by its new
   * id.
   */
  @Test
  fun `code vision that comes back unchanged changes nothing`() {
    open()
    val a = 0..5
    val b = 7..12
    val before = backendSends {
      it.addCodeVision(documentId, text, 1, a, "1 usage")
      it.addCodeVision(documentId, text, 2, a, "1 usage")
      it.addCodeVision(documentId, text, 3, b, "2 usages")
    }
    assertEquals(listOf(1L to "1 usage", 2L to "1 usage", 3L to "2 usages"), before.visions())

    val again = backendSends {
      it.removeHighlighters(documentId, 1, 2, 3)
      it.addCodeVision(documentId, text, 11, a, "1 usage")
      it.addCodeVision(documentId, text, 12, a, "1 usage")
      it.addCodeVision(documentId, text, 13, b, "2 usages")
    }
    assertEquals(before, again)

    val changed = backendSends {
      it.addCodeVision(documentId, text, 13, b, "3 usages", update = true)
      it.removeHighlighters(documentId, 12)
    }
    assertEquals(listOf(1L to "1 usage", 3L to "3 usages"), changed.visions())

    val others = backendSends {
      it.removeHighlighters(documentId, 11, 13)
      it.addCodeVision(documentId, text, 21, b, "1 usage")
      it.addCodeVision(documentId, text, 23, b, "4 usages")
    }
    assertEquals(listOf(21L to "1 usage", 23L to "4 usages"), others.visions())
  }
}
