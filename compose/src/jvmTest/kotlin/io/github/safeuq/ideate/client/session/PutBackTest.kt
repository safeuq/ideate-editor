package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.vfsModel
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdSaveAllRequest
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.fileEditorsModel
import com.jetbrains.rd.ide.model.requestResponseModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.recordActionCalls
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.solutionFor
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** What [ClientSession.putBack] opens (docs/plans/unconfirmed-edits.md). */
class PutBackTest {
  private val fakeBackend = FakeBackend()
  private val path = "/home/demo/Main.java"
  private lateinit var composite: RdFileEditorCompositeId
  @Volatile private var onDisk = ""
  /** What the file has after the next read of it. */
  @Volatile private var onDiskAfterRead: String? = null

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun session(saved: String): ClientSession {
    onDisk = saved
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/home/demo").projectId
      composite = protocol.answerFileOpen(project, path, 7, 1, saved.length.toLong())
      protocol.vfsModel.getContent.set { _ ->
        val text = onDisk
        onDiskAfterRead?.let { onDisk = it }
        text.encodeToByteArray()
      }
    }
    fakeBackend.settle()
    return fakeBackend.session("/home/demo").also {
      it.writeMillis = 20
      fakeBackend.settle()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * A file that has the edits on disk opens no tab, and neither does one that is gone.
   */
  @Test
  fun onlyAFileThatNeedsTheEditsOpens() {
    val session = session("a b")
    fun putBack() = runBlocking { session.putBack(path, "a", "a b", null, mayMerge = true) }
    assertEquals(PutBack.Already, putBack())
    fakeBackend.backend { it.vfsModel.findFile.set { _ -> null } }
    assertEquals(PutBack.Missing, putBack())
    assertEquals(emptyList(), session.state.value.editors)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * The others open in a tab the user isn't taken to, and get the edits; the answer waits for the
   * backend.
   */
  @Test
  fun theTabIsNotSelected() {
    val session = session("a")
    fakeBackend.backend { it.openDocument(composite.projectId, "/home/demo/notes.md", "") }
    fakeBackend.settle()
    val shown = checkNotNull(session.state.value.selectedEditor)
    runBlocking {
      val answer =
        async(Dispatchers.Default) { session.putBack(path, "a", "a b", null, mayMerge = true) }
      val deadline = System.nanoTime() + 10_000_000_000
      // The file is read first and opened after that: only the composite tells of the opening.
      var isOpened = false
      while (!isOpened && System.nanoTime() < deadline) {
        Thread.sleep(10)
        fakeBackend.backend {
          val composites = it.solutionFor(composite.projectId).fileEditorsModel
          isOpened = composite in composites.backendDeferredComposites
        }
      }
      fakeBackend.backend { protocol ->
        protocol.openDocument(
          composite.projectId,
          path,
          "a",
          fileId = composite.fileId,
          withCaret = true,
        )
        protocol.setCompositeEditor(composite, 1)
      }
      fakeBackend.settle()
      assertEquals("a b", session.state.value.editors.single { it.path == path }.text)
      assertEquals(shown, session.state.value.selectedEditor)
      assertTrue(answer.isActive)
      answer.cancel()
    }
  }

  private fun open(text: String) {
    fakeBackend.backend { protocol ->
      protocol.addComposite(composite.fileId, composite)
      protocol.openDocument(
        composite.projectId,
        path,
        text,
        fileId = composite.fileId,
        withCaret = true,
      )
      protocol.setCompositeEditor(composite, 1)
    }
    fakeBackend.settle()
  }

  /** The backend tells of a save, which it does before it writes the file. */
  private fun ClientSession.saved(text: String) {
    val event = buildJsonObject {
      put("fileId", virtualFileIdJson(composite.fileId as RdFileIdNew))
      putJsonObject("savedVersion") {
        put("value", 0)
        put("hash", VersionHashes.reset(text))
      }
    }
    fakeBackend.client { documentSaved(DocumentSaved(event)) }
    fakeBackend.settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/722
   *
   * Only this file is saved, and the wait ends once the edits are on disk, whatever the user typed
   * since. The backend's word that it saved is not enough: it comes before the write.
   */
  @Test fun waitsUntilTheTextIsOnDisk() = waitsUntilTheTextIsOnDisk(sha256("a"))

  /** Bug: https://github.com/safeuq/ideate-editor/issues/744 */
  @Test fun waitsForATextThatWasNeverSavedToo() = waitsUntilTheTextIsOnDisk(null)

  private fun waitsUntilTheTextIsOnDisk(savedHash: String?) {
    val session = session("a")
    val calls = CopyOnWriteArrayList<RdCallActionRequest>()
    val others = CopyOnWriteArrayList<Any>()
    fakeBackend.backend { protocol ->
      protocol.recordActionCalls(calls)
      protocol.documentsOperationModel.requestResponseModel.requestsWithTime.advise(
        protocol.lifetime,
      ) { requests ->
        others.addAll(requests.requests.map { it.request }.filterIsInstance<RdSaveAllRequest>())
      }
    }
    open("a b")
    session.type('c')
    runBlocking {
      val waiting = async(Dispatchers.Default) { session.awaitSaved(path, "a", "a b", savedHash) }
      val deadline = System.nanoTime() + 10_000_000_000
      while (calls.isEmpty() && System.nanoTime() < deadline) Thread.sleep(10)
      assertEquals(listOf("SaveDocument"), calls.map { it.actionId })
      // The only place whose actions IntelliJ also runs for a tab that isn't selected (issue 727).
      assertEquals(listOf("TouchBarGeneral"), calls.map { it.actionPlace })
      assertEquals(emptyList(), others.toList())
      session.saved("a b")
      Thread.sleep(300)
      assertTrue(waiting.isActive)
      onDisk = "a b"
      session.saved("a b")
      assertEquals(PutBack.Already, withTimeout(10_000) { waiting.await() })
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/722
   *
   * What the save made of the text counts too: the user took the edits out again and saved that.
   */
  @Test
  fun theTextOfALaterSaveCounts() {
    val session = session("a")
    open("x")
    runBlocking {
      val waiting = async(Dispatchers.Default) { session.awaitSaved(path, "a", "a b", sha256("a")) }
      Thread.sleep(300)
      assertTrue(waiting.isActive)
      onDisk = "x"
      session.saved("x")
      assertEquals(PutBack.Already, withTimeout(10_000) { waiting.await() })
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/722
   *
   * The write failed after the backend told of the save, and it loaded the old text again: the kept
   * copy was deleted, and the text was nowhere any more.
   */
  @Test
  fun aFailedWriteIsNotASave() {
    val session = session("a")
    open("a")
    fun awaitSaved() = runBlocking {
      withTimeout(10_000) { session.awaitSaved(path, "a", "a b", sha256("a")) }
    }
    assertEquals(PutBack.Refused, awaitSaved())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/722 */
  @Test
  fun aSavedFileIsNotWaitedFor() {
    val session = session("a b")
    val outcome = runBlocking {
      withTimeout(10_000) { session.awaitSaved(path, "a", "a b", sha256("a")) }
    }
    assertEquals(PutBack.Already, outcome)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/722
   *
   * While the backend still writes, it answers with the new text. When that write failed later, the
   * kept copy was gone already.
   */
  @Test
  fun aSlowWriteThatFailsIsNotASave() {
    val session = session("a")
    open("a")
    onDisk = "a b"
    onDiskAfterRead = "a"
    val outcome = runBlocking {
      withTimeout(10_000) { session.awaitSaved(path, "a", "a b", sha256("a")) }
    }
    assertEquals(PutBack.Refused, outcome)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/722
   *
   * A kept copy whose text is in the file already goes without a word, also when more was typed
   * since: no tab opens, and a read-only file gives no message.
   */
  @Test
  fun aFileWithTheEditsAndMoreOpensNoTab() {
    val session = session("a b\n\nc d")
    val outcome = runBlocking {
      withTimeout(10_000) {
        session.putBack(path, "a\n\nc", "a b\n\nc", sha256("a\n\nc"), mayMerge = true)
      }
    }
    assertEquals(PutBack.Already, outcome)
    assertEquals(emptyList(), session.state.value.editors)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/744
   *
   * `X` was confirmed but never on disk, so its absence there is no deletion: the kept copy went
   * although nothing had been written.
   */
  @Test
  fun aConfirmedLineThatWasNeverSavedIsWaitedFor() {
    val session = session("1")
    open("X\n1")
    runBlocking {
      val waiting =
        async(Dispatchers.Default) {
          session.awaitSaved(path, "X\n1\nfoo", "X\n1", sha256("1"))
        }
      Thread.sleep(1_000)
      assertTrue(waiting.isActive)
      onDisk = "X\n1"
      session.saved("X\n1")
      assertEquals(PutBack.Already, withTimeout(10_000) { waiting.await() })
    }
  }
}
