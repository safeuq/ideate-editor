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
}
