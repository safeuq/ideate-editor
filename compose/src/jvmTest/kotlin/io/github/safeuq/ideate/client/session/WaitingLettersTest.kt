package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.ChangeReason
import com.jetbrains.rd.ide.model.RdDocumentChange
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdPatch
import com.jetbrains.rd.ide.model.RdPatchDocumentVersion
import com.jetbrains.rd.ide.model.RdPatchWithMetadata
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdTextModificationKind
import com.jetbrains.rd.ide.model.RdTypeKeyRequest
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.requestResponseModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The letters that wait on the rd thread are shown together. A test keeps that thread busy with
 * [FakeBackend.client] while it types, as making the state of a very large file does.
 */
class WaitingLettersTest {
  private val fakeBackend = FakeBackend()
  private val path = "/home/demo/Main.java"
  private val text = "class Main {}"
  private lateinit var documentId: RdDocumentId
  private lateinit var session: ClientSession

  /** Each text the tab showed, in order. */
  private val shown = CopyOnWriteArrayList<String>()
  private val typed = CopyOnWriteArrayList<Char>()
  private val watching = CoroutineScope(Dispatchers.Unconfined)

  @AfterTest
  fun closeBackend() {
    watching.cancel()
    fakeBackend.close()
  }

  private fun file() = session.state.value.editors.single()

  private fun open() {
    lateinit var project: RdProjectId
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      project = solution.projectId
      composite = protocol.answerFileOpen(project, path, 7, 24)
      protocol.documentsOperationModel.requestResponseModel.requestsWithTime.advise(
        protocol.lifetime,
      ) { requests ->
        typed += requests.requests.mapNotNull { (it.request as? RdTypeKeyRequest)?.char }
      }
    }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo", initialFile = path)
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      documentId =
        protocol.openDocument(
          project,
          path,
          text,
          fileId = RdFileIdNew(7, 7, 0),
          withCaret = true,
        )
      protocol.setCompositeEditor(composite, 24)
    }
    fakeBackend.settle()
    watching.launch {
      session.state.collect { state ->
        val now = state.editors.singleOrNull()?.text ?: return@collect
        if (shown.lastOrNull() != now) shown += now
      }
    }
  }

  /** The backend puts [inserted] at the end of the text as it opened it. */
  private fun backendAppends(inserted: String) = fakeBackend.backend { protocol ->
    val before = RdDocumentVersion(0, VersionHashes.reset(text))
    val end = text.length
    val hash = VersionHashes.change(before.hash, end, end, end, "", inserted)
    val after = RdDocumentVersion(1, hash)
    val kind = RdTextModificationKind.NotSpecified
    protocol.documentsOperationModel.requestResponseModel.backendPatches.fire(
      RdPatchWithMetadata(
        RdPatch(
          listOf(
            RdDocumentChange(
              end,
              end,
              inserted,
              "",
              kind,
              end,
              null,
              false,
              documentId,
              after,
              before,
              "",
            ),
          ),
          emptyList(),
          listOf(RdPatchDocumentVersion(before, "", documentId)),
          listOf(RdPatchDocumentVersion(after, "", documentId)),
        ),
        ChangeReason.OTHER,
        "",
        0,
      ),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/927
   *
   * Letters typed while the state is made are shown together, with their caret, and each went to
   * the backend on its own.
   */
  @Test
  fun lettersThatWaitAreShownTogether() {
    open()
    fakeBackend.client { "abcde".forEach(session::type) }
    fakeBackend.settle()
    assertEquals(listOf(text, "abcde$text"), shown.toList())
    assertEquals(5, file().caret)
    assertEquals("abcde".toList(), typed.toList())
    // The view reads only these lines again, so they count from the text it has.
    assertEquals(text, file().change?.before)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/927
   *
   * Letters that come later don't wait for more, and Enter and Backspace go with the letters.
   */
  @Test
  fun eachLetterAloneIsShownAtOnce() {
    open()
    session.type('a')
    fakeBackend.settle()
    session.type('b')
    fakeBackend.settle()
    fakeBackend.client {
      session.type('c')
      session.key(EditorKey.BACKSPACE)
      session.type('d')
    }
    fakeBackend.settle()
    assertEquals(listOf(text, "a$text", "ab$text", "abd$text"), shown.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/927
   *
   * A click in the text without the waiting letters goes where it was meant, also when a state in
   * between was never drawn. What follows typing finds the letters in the state.
   */
  @Test
  fun aClickAfterWaitingLettersIsWhereItWasMeant() {
    open()
    val drawn = file()
    fakeBackend.client {
      "abc".forEach(session::type)
      session.moveCaret(6, shown = drawn)
      session.type('d')
    }
    fakeBackend.settle()
    assertEquals("abcclass dMain {}", file().text)
    assertEquals("abc$text", shown[1])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/927
   *
   * An edit of the backend between the letters: the state with it has the letters before it, and no
   * older text comes after a newer one.
   */
  @Test
  fun anEditOfTheBackendShowsTheWaitingLettersToo() {
    open()
    fakeBackend.client {
      session.type('a')
      session.type('b')
      backendAppends("!")
      session.type('c')
    }
    fakeBackend.settle()
    assertEquals(listOf(text, "ab$text!", "abc$text!"), shown.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/927
   *
   * A letter shown after its tab was closed would bring the tab back.
   */
  @Test
  fun aTabClosedRightAfterALetterStaysClosed() {
    open()
    fakeBackend.client {
      session.type('a')
      session.closeEditors(listOf(path))
    }
    fakeBackend.settle()
    assertEquals(emptyList(), session.state.value.editors.map { it.path })
    assertEquals("a$text", shown.last())
  }
}
