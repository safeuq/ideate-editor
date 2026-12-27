package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.framework.impl.RdTask
import com.jetbrains.rd.ide.model.FileTransmissionChunk
import com.jetbrains.rd.ide.model.RemoteFileAddress
import com.jetbrains.rd.ide.model.SplitIde
import com.jetbrains.rd.ide.model.fileTransmissionModel
import com.jetbrains.rd.ide.model.remoteFileDownloadModel
import com.jetbrains.rd.ide.model.solutionModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Download File to Local Machine: the backend names files, the client fetches them (issue 869). */
class FileDownloadsTest {
  private val fakeBackend = FakeBackend()
  private val scratch = Files.createTempDirectory("downloads-test").toFile()
  private val target = scratch.resolve("target").apply { mkdirs() }
  private val unfinished = scratch.resolve("unfinished")

  private var closed = 0
  private val intoTarget =
    object : DownloadTarget {
      override fun save(name: String, file: File) {
        moveInto(target, name, file)
      }

      override fun close() {
        closed++
      }
    }

  /** What the backend sends of each file by name; a null chunk: nothing more, and no end. */
  private val sent = mutableMapOf<String, List<FileTransmissionChunk?>>()

  @BeforeTest
  fun keepUnfinishedInScratch() {
    start()
  }

  private fun start() =
    DownloadFolders.start(unfinished, ProcessHandle.current().pid()) {
      ProcessHandle.of(it).isPresent
    }

  @AfterTest
  fun close() {
    DownloadFolders.unfinished = null
    DownloadFolders.missed.value = null
    fakeBackend.close()
    target.setWritable(true)
    // Plain files only, no links.
    scratch.deleteRecursively()
  }

  private fun chunk(bytes: ByteArray) = FileTransmissionChunk(bytes, false, null)

  private val end = FileTransmissionChunk(ByteArray(0), true, null)

  /** The session after the backend asked to download the files in [sent]. */
  private fun askedToDownload(): ClientSession {
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.remoteFileDownloadModel
      val model = protocol.fileTransmissionModel
      model.fetchFile.set { _, request ->
        RdTask.fromResult(request.takeIf { it.name in sent })
      }
      model.sessions.view(protocol.lifetime) { lifetime, request, session ->
        val chunks = sent.getValue(request.name).iterator()
        fun sendNext() = chunks.next()?.let(session.chunk::fire)
        session.ack.advise(lifetime) { sendNext() }
        sendNext()
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      val files = sent.keys.map { RemoteFileAddress(it, UUID.randomUUID(), SplitIde.Host) }
      protocol.solutionModel.solutions[1]!!
        .remoteFileDownloadModel
        .chooseTargetDirectoryAndDownloadFile
        .fire(files)
    }
    fakeBackend.settle()
    return session
  }

  private fun waitUntil(what: String, condition: () -> Boolean) {
    val deadline = System.nanoTime() + 5_000_000_000
    while (!condition()) {
      check(System.nanoTime() < deadline) { "Not within 5 s: $what" }
      Thread.sleep(5)
    }
  }

  private fun waitForEnd(session: ClientSession) =
    waitUntil("the download's end") {
      closed == 1 &&
        session.state.value.tasks.isEmpty() &&
        unfinished.listFiles().orEmpty().isEmpty()
    }

  private fun download(session: ClientSession) {
    session.downloadTo(intoTarget)
    waitUntil("the download's start") { session.state.value.filesToDownload.isEmpty() }
    fakeBackend.settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/869
   *
   * A file in several chunks and an empty one arrive whole; the question closes with the answer.
   */
  @Test
  fun filesArriveWhole() {
    val bytes = ByteArray(1_300_000) { (it % 251).toByte() }
    sent["big.bin"] = bytes.asList().chunked(512 * 1024) { chunk(it.toByteArray()) } + end
    sent["empty.txt"] = listOf(end)
    val session = askedToDownload()
    assertEquals(
      listOf("big.bin", "empty.txt"),
      session.state.value.filesToDownload.map { it.name },
    )
    download(session)
    waitUntil("both files") { target.list()!!.size == 2 }
    waitForEnd(session)
    assertContentEquals(bytes, target.resolve("big.bin").readBytes())
    assertEquals(0, target.resolve("empty.txt").length())
    assertEquals(null, DownloadFolders.missed.value)
    fakeBackend.settle()
    fakeBackend.backend { assertTrue(it.fileTransmissionModel.sessions.isEmpty()) }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/869
   *
   * An error halfway and a file the backend refuses leave nothing behind and are named; the others
   * arrive.
   */
  @Test
  fun aFailedFileLeavesNothingAndIsNamed() {
    sent["broken.txt"] =
      listOf(chunk("half".toByteArray()), FileTransmissionChunk(ByteArray(0), true, "read error"))
    sent["good.txt"] = listOf(chunk("good".toByteArray()), end)
    val session = askedToDownload()
    download(session)
    waitUntil("the message") { DownloadFolders.missed.value != null }
    waitForEnd(session)
    assertEquals(listOf("good.txt"), target.list()!!.toList())
    assertEquals("Not downloaded: broken.txt", DownloadFolders.missed.value)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/869
   *
   * Cancel in the status bar stops the file halfway: nothing stays, and no message.
   */
  @Test
  fun cancelLeavesNothing() {
    sent["slow.txt"] = listOf(chunk("half".toByteArray()), null)
    val session = askedToDownload()
    download(session)
    val task = session.state.value.tasks.single()
    assertEquals("Loading 1 file to the client file system", task.title)
    assertTrue(task.cancellable)
    session.cancelTask(task.id)
    waitForEnd(session)
    assertEquals(0, target.list()!!.size)
    assertEquals(null, DownloadFolders.missed.value)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/869
   *
   * The connection ends halfway: no half file, and a message that names what is missing.
   */
  @Test
  fun aLostConnectionIsNamed() {
    sent["slow.txt"] = listOf(chunk("half".toByteArray()), null)
    sent["next.txt"] = listOf(end)
    val session = askedToDownload()
    download(session)
    fakeBackend.connection.close()
    waitUntil("the message") { DownloadFolders.missed.value != null }
    waitForEnd(session)
    assertEquals(0, target.list()!!.size)
    assertEquals(
      "The connection ended. Not downloaded: slow.txt, next.txt",
      DownloadFolders.missed.value,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/869
   *
   * A folder that can't be written to: the message names the file.
   */
  @Test
  fun aFolderWithoutWritePermissionIsNamed() {
    sent["a.txt"] = listOf(end)
    val session = askedToDownload()
    target.setWritable(false)
    download(session)
    waitUntil("the message") { DownloadFolders.missed.value != null }
    waitForEnd(session)
    assertEquals("Not downloaded: a.txt", DownloadFolders.missed.value)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/869
   *
   * Cancel in the folder chooser fetches nothing.
   */
  @Test
  fun withoutAFolderNothingIsFetched() {
    sent["a.txt"] = listOf(end)
    val session = askedToDownload()
    session.cancelDownload()
    session.downloadTo(intoTarget)
    fakeBackend.settle()
    assertEquals(1, closed)
    assertEquals(emptyList(), session.state.value.tasks)
    assertEquals(0, target.list()!!.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/869
   *
   * A taken name gets a number, and a name can't lead out of the folder.
   */
  @Test
  fun namesStayInTheFolderAndOverwriteNothing() {
    fun move(name: String): String {
      val file = scratch.resolve("file").apply { writeText("new") }
      return moveInto(target, name, file).relativeTo(target).path
    }
    target.resolve("a.txt").writeText("old")
    assertEquals("a_1.txt", move("a.txt"))
    assertEquals("a_2.txt", move("a.txt"))
    assertEquals("old", target.resolve("a.txt").readText())
    assertEquals("Makefile", move("Makefile"))
    assertEquals("Makefile_1", move("Makefile"))
    assertEquals("b.txt", move("../b.txt"))
    assertEquals("etcpasswd", move("/etc/passwd"))
    for (name in listOf("", ".", "..", "../")) assertFailsWith<IOException> { move(name) }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/869
   *
   * The next start removes what a killed Ideate left, not what a running one is fetching.
   */
  @Test
  fun leftoversOfAKilledIdeateGo() {
    val running = DownloadFolders.newUnfinished()
    val ended = ProcessBuilder("true").start().also { it.waitFor() }.pid()
    val left = unfinished.resolve("$ended-1.tmp").apply { writeText("half") }
    start()
    assertFalse(left.exists())
    assertTrue(running.exists())
  }
}
