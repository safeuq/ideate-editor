package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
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
      slot.readTabs(project.value)?.single { it.path == path }?.caret?.position,
    )
  }
}
