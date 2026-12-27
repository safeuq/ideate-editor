package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdInMem
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.TextControlLocation
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What a session says while its connection is down, and when it is lost for good (issue 516). */
class DisconnectedSessionTest {
  private val fakeBackend = FakeBackend()
  private val path = "/home/demo/Main.java"

  @AfterTest fun closeBackend() = fakeBackend.close()

  private lateinit var project: RdProjectId

  private fun sessionWithAFile(): ClientSession {
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      project = solution.projectId
      composite = protocol.answerFileOpen(project, path, 7, 24)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo", initialFile = path)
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
    return session
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/516 */
  @Test
  fun anEditWhileDisconnectedWarnsUntilTheConnectionIsBack() {
    val session = sessionWithAFile()
    assertFalse(session.state.value.connectionState.disconnected)
    fakeBackend.connectionDown(true)
    assertTrue(session.state.value.connectionState.disconnected)
    session.type('x')
    fakeBackend.settle()
    val deadline = System.nanoTime() + 8_000_000_000
    while (
      session.state.value.connectionState.editedWhileDisconnected.isEmpty() &&
        System.nanoTime() < deadline
    ) Thread.sleep(20)
    assertEquals(setOf(path), session.state.value.connectionState.editedWhileDisconnected)
    fakeBackend.connectionDown(false)
    assertFalse(session.state.value.connectionState.disconnected)
    assertEquals(emptySet(), session.state.value.connectionState.editedWhileDisconnected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/516
   *
   * JetBrains Client drops these edits without a word; Ideate keeps the text (D28).
   */
  @Test
  fun aLostConnectionNamesTheFilesWithUnconfirmedEdits() {
    val session = sessionWithAFile()
    session.type('x')
    fakeBackend.settle()
    val lostWith = mutableListOf<List<LostEdit>>()
    fakeBackend.connection.connectionLost(IOException("gone")) {
      lostWith += fakeBackend.connection.lostFiles.flatMap { it.edits }
    }
    fakeBackend.settle()
    assertEquals(listOf(listOf(LostEdit("Main.java", 1, "x"))), lostWith)
    assertTrue("gone" in session.state.value.connectionState.connectionLost.orEmpty())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/516 */
  @Test
  fun aCaretMoveIsNoLostEdit() {
    val session = sessionWithAFile()
    session.moveCaret(3)
    fakeBackend.settle()
    fakeBackend.connection.connectionLost(IOException("gone")) {}
    fakeBackend.settle()
    assertEquals(emptyList(), fakeBackend.connection.lostFiles)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/530
   *
   * A text control without a file, e.g. a password field or the commit message box, which look the
   * same: what is typed there is never kept, also when the backend gives it a file id.
   */
  @Test
  fun textTypedIntoAFieldIsNeverKept() {
    val session = sessionWithAFile()
    for (fileId in listOf(RdFileIdInMem("password"), RdFileIdNew(8, 8, 0))) {
      val before = session.state.value.embeddedEditors.keys
      fakeBackend.backend { protocol ->
        protocol.openDocument(
          project,
          "password",
          "",
          TextControlLocation.Unknown,
          fileId,
          withCaret = true,
          controlName = "field-$fileId",
        )
      }
      fakeBackend.settle()
      val key = (session.state.value.embeddedEditors.keys - before).single()
      session.focusEmbedded(key)
      "secret".forEach(session::type)
      fakeBackend.settle()
      assertEquals("secret", session.state.value.embeddedEditors.getValue(key).text)
    }
    var unconfirmed: List<UnconfirmedFile>? = null
    fakeBackend.connection.askUnconfirmedEdits { unconfirmed = it }
    fakeBackend.settle()
    assertEquals(emptyList(), unconfirmed)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/814
   *
   * A connection closed on purpose is no failure: the log says it closed, without a stack trace.
   */
  @Test
  fun aCloseOnPurposeIsNotLoggedAsAFailure() {
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    fakeBackend.close()
    // As BackendConnection.open's onLost when the wire ends.
    session.fail(IllegalStateException("Connection closed"), connectionLost = true)
    assertTrue(session.logLines.value.any { it.endsWith(" Connection closed") })
    assertTrue(session.logLines.value.none { "FAILED" in it }, "${session.logLines.value}")
  }
}
