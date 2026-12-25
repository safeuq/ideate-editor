package io.github.safeuq.ideate.client.session

import com.intellij.platform.ijent.impl.proto.CloseFileRequest
import com.intellij.platform.ijent.impl.proto.CloseFileResponse
import com.intellij.platform.ijent.impl.proto.FileCreationPolicy
import com.intellij.platform.ijent.impl.proto.FileInfo
import com.intellij.platform.ijent.impl.proto.FileType
import com.intellij.platform.ijent.impl.proto.IjentGrpcGrpc
import com.intellij.platform.ijent.impl.proto.OpenFileErrorType
import com.intellij.platform.ijent.impl.proto.OpenFileRequest
import com.intellij.platform.ijent.impl.proto.OpenFileResponse
import com.intellij.platform.ijent.impl.proto.StatRequest
import com.intellij.platform.ijent.impl.proto.StatResult
import com.intellij.platform.ijent.impl.proto.SymlinkPolicy
import com.jetbrains.codeWithMe.model.RdFileProperties
import com.jetbrains.codeWithMe.model.RdFileSnapshot
import com.jetbrains.codeWithMe.model.userPermissionModel
import com.jetbrains.codeWithMe.model.vfsModel
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdFileType
import com.jetbrains.rd.ide.model.RdLanguage
import io.github.safeuq.ideate.client.session.terminal.IjentMachine
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.grpc.InsecureChannelCredentials
import io.grpc.InsecureServerCredentials
import io.grpc.okhttp.OkHttpChannelBuilder
import io.grpc.stub.StreamObserver
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** What the merge window's Apply does before its edit: a file again, or a writable one. */
class CreateFileTest {
  private val fakeBackend = FakeBackend()
  private val requests = CopyOnWriteArrayList<OpenFileRequest>()
  @Volatile private var isClosed = false
  @Volatile private var inTheWay: OpenFileErrorType? = null
  @Volatile private var typeThere: FileType? = null
  /** Whether a link was asked about itself, not about what it leads to. */
  @Volatile private var asLink = false

  private val ijent =
    object : IjentGrpcGrpc.IjentGrpcImplBase() {
      override fun openFile(request: OpenFileRequest, response: StreamObserver<OpenFileResponse>) {
        requests += request
        val answer = OpenFileResponse.newBuilder()
        inTheWay?.let { answer.setErrorType(it) } ?: answer.setOpenedFileId(7)
        response.onNext(answer.build())
        response.onCompleted()
      }

      override fun closeFile(
        request: CloseFileRequest,
        response: StreamObserver<CloseFileResponse>,
      ) {
        isClosed = request.openedFileId == 7L
        response.onNext(CloseFileResponse.getDefaultInstance())
        response.onCompleted()
      }

      override fun stat(request: StatRequest, response: StreamObserver<StatResult>) {
        asLink = request.path.symlinkPolicy == SymlinkPolicy.DO_NOT_RESOLVE
        response.onNext(
          StatResult.newBuilder().setFileInfo(FileInfo.newBuilder().setType(typeThere)).build(),
        )
        response.onCompleted()
      }
    }
  private val server =
    loopbackServerBuilder(InsecureServerCredentials.create()).addService(ijent).build().start()
  private val channel =
    OkHttpChannelBuilder.forAddress("127.0.0.1", server.port, InsecureChannelCredentials.create())
      .build()

  @AfterTest
  fun stop() {
    fakeBackend.close()
    channel.shutdownNow()
    server.shutdownNow()
  }

  private fun session(path: String): ClientSession {
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/work/demo").projectId
      protocol.answerFileOpen(project, path, 7, 1)
    }
    fakeBackend.connection.backendMachine.outcome.complete(IjentMachine(channel, "darwin"))
    fakeBackend.settle()
    return fakeBackend.session("/work/demo").also { fakeBackend.settle() }
  }

  private fun snapshot(path: String, isWritable: Boolean) =
    RdFileSnapshot(
      RdFileIdNew(7, 7, 0),
      RdFileProperties(
        path.substringAfterLast('/'),
        path,
        "file",
        true,
        0,
        0,
        0,
        null,
        isWritable,
        RdFileType("JAVA", "Java", "java", null, false, false, RdLanguage("JAVA")),
        false,
      ),
    )

  private fun ClientSession.create(path: String) = runBlocking {
    withTimeout(10_000) { createFile(path, "/work/demo") }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/727
   *
   * Nothing that is there may be overwritten, and folders are only made in the project, not in one
   * whose name only starts the same.
   */
  @Test
  fun onlyAMissingFileIsMadeAndFoldersOnlyInTheProject() {
    val session = session("/work/demo/src/A.java")
    assertEquals(CreatedFile.THERE, session.create("/work/demo/src/A.java"))
    assertTrue(isClosed)
    assertEquals(CreatedFile.THERE, session.create("/work/demo2/A.java"))
    assertEquals(
      listOf(FileCreationPolicy.ONLY_CREATE to true, FileCreationPolicy.ONLY_CREATE to false),
      requests.map { it.creationPolicy to it.createParents },
    )
    assertFalse(requests.any { it.truncate || it.append })
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/727 */
  @Test
  fun whatIsInTheWayIsTold() {
    val session = session("/work/demo/A.java")
    fun error(set: OpenFileErrorType.Builder.() -> Unit) {
      inTheWay = OpenFileErrorType.newBuilder().apply(set).build()
    }
    error { setErrorAlreadyExists(true) }
    for ((type, outcome) in
      listOf(
        FileType.SYMLINK to CreatedFile.NAME_TAKEN,
        FileType.DIRECTORY to CreatedFile.NAME_TAKEN,
        // Made by someone else meanwhile: its text is merged with.
        FileType.REGULAR to CreatedFile.THERE,
      )) {
      typeThere = type
      assertEquals(outcome, session.create("/work/demo/A.java"), "$type")
      assertTrue(asLink)
    }
    error { setErrorDoesNotExist(true) }
    assertEquals(CreatedFile.NO_FOLDER, session.create("/work/other/A.java"))
    error { setErrorPermissionDenied(true) }
    assertEquals(CreatedFile.FAILED, session.create("/work/demo/A.java"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/727
   *
   * The backend's `findFile` refreshes only what it finds. So a new file is found once the nearest
   * folder the backend knows was looked at.
   */
  @Test
  fun theBackendIsShownTheNewFile() {
    val path = "/work/demo/new/deep/A.java"
    val session = session(path)
    val lookedUp = CopyOnWriteArrayList<Pair<String?, Boolean>>()
    fakeBackend.backend { protocol ->
      protocol.vfsModel.findFile.set { params ->
        lookedUp += params.path to params.forceVfsRefresh
        snapshot(params.path!!, isWritable = true).takeIf {
          lookedUp.any { it.first == "/work/demo" }
        }
      }
    }
    fakeBackend.settle()
    assertEquals(CreatedFile.THERE, session.create(path))
    assertEquals(
      listOf("/work/demo/new/deep", "/work/demo/new", "/work/demo", path).map { it to true },
      lookedUp.toList(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/727
   *
   * The backend finds a folder like a file, and reads it as an empty one.
   */
  @Test
  fun aFolderIsNoFile() {
    val session = session("/work/demo/A.java")
    fakeBackend.backend { it.vfsModel.getContent.set { _ -> ByteArray(0) } }
    fakeBackend.settle()
    fun now() = runBlocking { withTimeout(10_000) { session.fileNow("/work/demo/A.java") } }
    typeThere = FileType.DIRECTORY
    assertEquals(FileNow.Missing, now())
    typeThere = FileType.REGULAR
    assertEquals("", (now() as FileNow.Text).onDisk)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/727
   *
   * The backend asks the user, whose answer shows in the file itself.
   */
  @Test
  fun theFileSaysWhetherItIsWritableNow() {
    val session = session("/work/demo/A.java")
    fun setWritable(isWritable: Boolean) {
      fakeBackend.backend { protocol ->
        val files = protocol.vfsModel
        protocol.userPermissionModel.requestWriting.set { _ ->
          files.findFile.set { _ -> snapshot("/work/demo/A.java", isWritable) }
        }
      }
      fakeBackend.settle()
    }
    setWritable(false)
    assertFalse(runBlocking { withTimeout(10_000) { session.makeWritable("/work/demo/A.java") } })
    setWritable(true)
    assertTrue(runBlocking { withTimeout(10_000) { session.makeWritable("/work/demo/A.java") } })
  }
}
