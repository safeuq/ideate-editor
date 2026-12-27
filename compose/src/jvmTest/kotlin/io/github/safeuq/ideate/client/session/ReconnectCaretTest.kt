package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.saveTabs
import io.github.safeuq.ideate.client.testing.savedTabs
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** A reconnect from the history puts the saved editors back as they were. */
class ReconnectCaretTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/103
   *
   * The file a history reconnect opens (`initialFile`) gets its saved caret and selection back, as
   * the other reopened tabs do.
   */
  @Test
  fun theFileAReconnectOpensGetsItsSavedCaret() {
    val path = "/home/demo/Main.java"
    val slot =
      OpenEditors(
          MemoryText(),
          JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile()),
        )
        .slot("link")
    val caret = WorkspaceCaret(TextPosition(0, 10), TextPosition(0, 6), TextPosition(0, 10))
    slot.saveTabs("p-demo", listOf(WorkspaceTab(path, current = true, caret = caret)))
    lateinit var project: RdProjectId
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      project = solution.projectId
      composite = protocol.answerFileOpen(project, path, 7, 24)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo", initialFile = path, savedEditors = slot)
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.openDocument(
        project,
        path,
        "class Main {}",
        fileId = RdFileIdNew(7, 7, 0),
        withCaret = true,
      )
      protocol.setCompositeEditor(composite, 24)
    }
    fakeBackend.settle()
    val editor = session.state.value.editors.single { it.path == path }
    assertEquals(
      Triple(10, 6, 10),
      Triple(editor.caret, editor.selectionStart, editor.selectionEnd),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/27
   *
   * A caret move is saved a second later, with no tab change, so the file reopens with the caret
   * where it was left.
   */
  @Test
  fun aCaretMoveIsSavedASecondLater() {
    val path = "/home/demo/Main.java"
    val slot =
      OpenEditors(
          MemoryText(),
          JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile()),
        )
        .slot("link")
    lateinit var project: RdProjectId
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      project = solution.projectId
      composite = protocol.answerFileOpen(project, path, 7, 24)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo", initialFile = path, savedEditors = slot)
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.openDocument(
        project,
        path,
        "class Main {}",
        fileId = RdFileIdNew(7, 7, 0),
        withCaret = true,
      )
      protocol.setCompositeEditor(composite, 24)
    }
    fakeBackend.settle()
    session.moveCaret(10)
    fakeBackend.settle()
    Thread.sleep(ClientSession.SAVE_DELAY_MS + 500)
    fakeBackend.settle()
    assertEquals(
      TextPosition(0, 10),
      slot.savedTabs(project.value)?.single { it.path == path }?.caret?.position,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/301
   *
   * The backend kept String.java's editor from the last session, so its document came before the
   * VFS's answer named it: the saved caret waited under the path while the session asked for
   * `document-94006`, and never came back. The view stayed at line 1 and the scroll was never saved
   * again. The caret is now put back once the path is known.
   */
  @Test
  fun aTabTheBackendKeptGetsItsSavedCaret() {
    val path = "/home/demo/Main.java"
    val slot =
      OpenEditors(
          MemoryText(),
          JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile()),
        )
        .slot("link")
    val caret = WorkspaceCaret(TextPosition(0, 10), TextPosition(0, 10), TextPosition(0, 10))
    slot.saveTabs("p-demo", listOf(WorkspaceTab(path, current = true, caret = caret)))
    lateinit var project: RdProjectId
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      project = solution.projectId
      val composite = protocol.answerFileOpen(project, path, 7, 24)
      // The editor the backend kept: its document and composite are there before the client asks.
      protocol.addComposite(RdFileIdNew(7, 7, 0), composite)
      protocol.openDocument(
        project,
        path,
        "class Main {}",
        fileId = RdFileIdNew(7, 7, 0),
        withCaret = true,
      )
      protocol.setCompositeEditor(composite, 24)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo", savedEditors = slot)
    fakeBackend.settle()
    val editor = session.state.value.editors.single { it.path == path }
    assertEquals(10, editor.caret)
  }

  /** The editor of a file the backend opened with the caret at 10; [saved] are the tabs before. */
  private fun openedAtTen(
    vararg saved: WorkspaceTab,
    beforeTheEditorIsNamed: ((EditorFile) -> Unit)? = null,
  ): EditorFile {
    lateinit var composite: RdFileEditorCompositeId
    val path = "/home/demo/Main.java"
    val slot =
      OpenEditors(
          MemoryText(),
          JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile()),
        )
        .slot("link")
    slot.saveTabs("p-demo", saved.toList())
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      composite = protocol.answerFileOpen(solution.projectId, path, 7, 24)
      protocol.addComposite(RdFileIdNew(7, 7, 0), composite)
      protocol.openDocument(
        solution.projectId,
        path,
        "class Main {}",
        fileId = RdFileIdNew(7, 7, 0),
        withCaret = true,
        caretOffset = 10,
      )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo", savedEditors = slot)
    fakeBackend.settle()
    fun editor() = session.state.value.editors.single { it.path == path }
    beforeTheEditorIsNamed?.invoke(editor())
    fakeBackend.backend { it.setCompositeEditor(composite, 24) }
    fakeBackend.settle()
    return editor()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/971
   *
   * Go to File with `Main.java:80` in a file never opened before: the editor comes with its caret
   * there, no move follows, and the view stayed at line 1. It now shows the caret's line.
   */
  @Test
  fun theViewShowsTheCaretANewEditorComesWith() {
    val editor = openedAtTen()
    assertEquals(10 to 1, editor.caret to editor.caretToShow)
    assertEquals(null, editor.caretFromTop)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/971
   *
   * A restored tab comes back where it was, also when the backend's editor has a caret already: the
   * saved distance from the view's top counts, not the middle. The caret moves only once the
   * backend named the editor, and the view isn't told to scroll before that.
   */
  @Test
  fun aRestoredTabKeepsItsSavedPlace() {
    val place = TextPosition(0, 6)
    val editor =
      openedAtTen(
        WorkspaceTab(
          "/home/demo/Main.java",
          current = true,
          caret = WorkspaceCaret(place, place, place),
          relativeCaretPosition = 60,
        ),
      ) {
        assertEquals(Triple(10, 1, null), Triple(it.caret, it.caretToShow, it.caretFromTop))
      }
    assertEquals(2, editor.caretToShow)
    assertEquals(6 to 60, editor.caret to editor.caretFromTop)
  }
}
