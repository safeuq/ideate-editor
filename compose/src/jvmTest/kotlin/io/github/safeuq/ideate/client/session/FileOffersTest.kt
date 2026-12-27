package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.AbstractRdProjectViewDndAction
import com.jetbrains.codeWithMe.model.DndEmptyResult
import com.jetbrains.codeWithMe.model.DndFileFromClientFsToBackend
import com.jetbrains.rd.framework.RdTaskResult
import com.jetbrains.rd.ide.model.FileTransmissionChunk
import com.jetbrains.rd.ide.model.FileTransmissionRequest
import com.jetbrains.rd.ide.model.FileTransmissionSession
import com.jetbrains.rd.ide.model.RdDndActionType
import com.jetbrains.rd.ide.model.SplitIde
import com.jetbrains.rd.ide.model.fileTransmissionModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addProjectPane
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.projectRow
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Files dropped on a row of Project: the client names them, the backend fetches (issue 938). */
class FileOffersTest {
  private val fakeBackend = FakeBackend()
  private val scratch = Files.createTempDirectory("offers-test").toFile()
  private val drops = CopyOnWriteArrayList<AbstractRdProjectViewDndAction>()
  private val chunks = CopyOnWriteArrayList<FileTransmissionChunk>()
  private lateinit var session: ClientSession

  @AfterTest
  fun close() {
    fakeBackend.close()
    // Plain files only, no links.
    scratch.deleteRecursively()
  }

  private fun file(name: String, bytes: ByteArray = name.toByteArray()) =
    scratch.resolve(name).apply { writeBytes(bytes) }

  /** The requests the backend can make after [files] were dropped on row 1. */
  private fun drop(vararg files: File): List<FileTransmissionRequest> {
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      protocol.fileTransmissionModel
      val rows = mapOf(1 to projectRow(null, "demo", true))
      addProjectPane(solution, rows, dndEnabled = true).dnd.set { action ->
        drops += action
        DndEmptyResult()
      }
    }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    session.dropFiles(files.toList(), 1)
    fakeBackend.settle()
    return drops
      .filterIsInstance<DndFileFromClientFsToBackend>()
      .flatMap { it.remoteFiles }
      .map {
        FileTransmissionRequest(it.name, it.uuid)
      }
  }

  /** What the client answers to `fetchFile`. */
  private fun fetch(request: FileTransmissionRequest): FileTransmissionRequest? {
    var result: RdTaskResult<FileTransmissionRequest?>? = null
    fakeBackend.backend { protocol ->
      protocol.fileTransmissionModel.fetchFile.start(protocol.lifetime, request).result.advise(
        protocol.lifetime,
      ) {
        result = it
      }
    }
    fakeBackend.settle()
    return assertNotNull(result, "no answer").unwrap()
  }

  /** The backend opens a session and acknowledges [acknowledged] chunks. */
  private fun receive(request: FileTransmissionRequest, acknowledged: Int = Int.MAX_VALUE) {
    fakeBackend.backend { protocol ->
      val transfer = FileTransmissionSession()
      transfer.chunk.advise(protocol.lifetime) { chunk ->
        chunks += chunk
        if (!chunk.eof && chunks.size <= acknowledged) transfer.ack.fire(Unit)
      }
      protocol.fileTransmissionModel.sessions[request] = transfer
    }
  }

  private fun waitUntil(what: String, condition: () -> Boolean) {
    val deadline = System.nanoTime() + 5_000_000_000
    while (!condition()) {
      check(System.nanoTime() < deadline) { "Not within 5 s: $what" }
      Thread.sleep(5)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/938
   *
   * The backend gets the names, the row and "copy"; a file in several chunks arrives whole.
   */
  @Test
  fun aDroppedFileIsSentWhole() {
    val bytes = ByteArray(1_300_000) { (it % 251).toByte() }
    val requests = drop(file("big.bin", bytes), file("empty.txt", ByteArray(0)))
    val action = drops.single() as DndFileFromClientFsToBackend
    assertEquals(1, action.target)
    assertEquals(RdDndActionType.Copy, action.actionType)
    assertEquals(listOf("big.bin", "empty.txt"), action.remoteFiles.map { it.name })
    assertTrue(action.remoteFiles.all { it.origin == SplitIde.Client })

    assertEquals(requests[0], fetch(requests[0]))
    receive(requests[0])
    waitUntil("the end") { chunks.lastOrNull()?.eof == true }
    assertTrue(chunks.all { it.error == null })
    assertContentEquals(bytes, chunks.map { it.bytes }.reduce(ByteArray::plus))

    chunks.clear()
    fetch(requests[1])
    receive(requests[1])
    waitUntil("the empty file") { chunks.lastOrNull()?.eof == true }
    assertEquals(0, chunks.single().bytes.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/938
   *
   * The backend can't get a file nobody dropped, one under another's id, or one a second time.
   */
  @Test
  fun onlyADroppedFileIsGivenAndOnce() {
    val request = drop(file("a.txt")).single()
    assertNull(fetch(FileTransmissionRequest("a.txt", UUID.randomUUID())))
    assertNull(fetch(FileTransmissionRequest("/etc/hosts", request.uuid)))
    assertNotNull(fetch(request))
    assertNull(fetch(request))
    // A session nobody asked for gets nothing.
    receive(FileTransmissionRequest("a.txt", UUID.randomUUID()))
    fakeBackend.settle()
    assertTrue(chunks.isEmpty())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/938
   *
   * Folders are left out, with their number in a balloon; folders alone aren't sent at all.
   */
  @Test
  fun foldersAreLeftOut() {
    val folders = listOf("one", "two").map { scratch.resolve(it).apply { mkdirs() } }
    fun balloon() = session.balloons.balloons.value.single().balloon.content
    assertEquals(listOf("a.txt"), drop(folders[0], file("a.txt"), folders[1]).map { it.name })
    assertEquals("2 folders were left out. Only files can be dropped here", balloon())
    session.dropFiles(folders.take(1), 1)
    fakeBackend.settle()
    assertEquals(1, drops.size)
    assertEquals("1 folder was left out. Only files can be dropped here", balloon())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/938
   *
   * A file that is gone when it is fetched ends with an error, which doesn't hold its path.
   */
  @Test
  fun aFileThatIsGoneEndsWithAnError() {
    val gone = file("gone.txt")
    val request = drop(gone).single()
    gone.delete()
    fetch(request)
    receive(request)
    waitUntil("the error") { chunks.isNotEmpty() }
    assertTrue(chunks.single().eof)
    assertFalse(scratch.name in assertNotNull(chunks.single().error))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/938
   *
   * The backend's Cancel takes its session away: nothing more is sent.
   */
  @Test
  fun aCancelledFileIsNotSentFurther() {
    val request = drop(file("big.bin", ByteArray(3_000_000))).single()
    fetch(request)
    receive(request, acknowledged = 1)
    waitUntil("two chunks") { chunks.size == 2 }
    fakeBackend.backend { it.fileTransmissionModel.sessions.remove(request) }
    fakeBackend.settle()
    assertEquals(2, chunks.size)
    assertNull(fetch(request))
  }
}
