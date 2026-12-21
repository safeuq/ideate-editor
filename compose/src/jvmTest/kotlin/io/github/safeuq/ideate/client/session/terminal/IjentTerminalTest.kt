package io.github.safeuq.ideate.client.session.terminal

import com.google.protobuf.ByteString
import com.intellij.platform.ijent.impl.proto.ExitStatus
import com.intellij.platform.ijent.impl.proto.IjentGrpcGrpc
import com.intellij.platform.ijent.impl.proto.MessageFromProcess
import com.intellij.platform.ijent.impl.proto.MessageFromProcessStream
import com.intellij.platform.ijent.impl.proto.MessageToProcess
import com.intellij.platform.ijent.impl.proto.Nothing as ProtoNothing
import com.intellij.platform.ijent.impl.proto.Pid
import com.intellij.platform.ijent.impl.proto.ResizePtyRequest
import com.intellij.platform.ijent.impl.proto.ResizePtyResponse
import com.intellij.platform.ijent.impl.proto.StartProcessRequest
import com.jediterm.core.util.TermSize
import com.jetbrains.rd.util.lifetime.LifetimeDefinition
import com.jetbrains.rd.util.threading.SynchronousScheduler
import io.grpc.InsecureChannelCredentials
import io.grpc.InsecureServerCredentials
import io.grpc.ManagedChannel
import io.grpc.Server
import io.grpc.okhttp.OkHttpChannelBuilder
import io.grpc.okhttp.OkHttpServerBuilder
import io.grpc.stub.StreamObserver
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A shell IJent runs, behind the terminal tab (docs/plans/ijent.md step 4), against a local gRPC
 * server that answers as IJent does.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/492
 */
class IjentTerminalTest {
  private val ijent = FakeIjent()
  private val server: Server =
    OkHttpServerBuilder.forPort(0, InsecureServerCredentials.create())
      .addService(ijent)
      .build()
      .start()
  private val channel: ManagedChannel =
    OkHttpChannelBuilder.forAddress("127.0.0.1", server.port, InsecureChannelCredentials.create())
      .build()
  private val lifetime = LifetimeDefinition()
  private val logLines = LinkedBlockingQueue<String>()
  private val tabs = AtomicReference<List<TerminalTabState>>(emptyList())
  private val sessions =
    TerminalSessions(
      SynchronousScheduler,
      { edit -> tabs.updateAndGet(edit) },
      { line -> logLines += line },
      measured = null,
    )
  private val options =
    ShellStartupOptions(
      shellCommand = listOf("/bin/zsh", "-l"),
      workingDirectory = "/Users/me/project",
      envVariables = mapOf("TERM" to "xterm-256color"),
      initialTermSize = TermSize(120, 30),
    )

  @AfterTest
  fun stop() {
    lifetime.terminate()
    channel.shutdownNow()
    server.shutdownNow()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The start sends the command, the folder, the environment and the PTY size; the shell's output
   * reaches the tab's screen and the keys reach the shell's stdin.
   */
  @Test
  fun theShellStartsWithItsOptionsAndItsOutputReachesTheTab() {
    val id = sessions.openIjent(channel, lifetime, options)

    val start = ijent.starts.poll(10, TimeUnit.SECONDS)!!
    assertEquals(listOf("/bin/zsh", "-l"), start.argvList)
    assertEquals("/Users/me/project", start.workingDirectory.path)
    assertEquals(mapOf("TERM" to "xterm-256color"), start.envMap)
    assertEquals(120, start.pty.columns)
    assertEquals(30, start.pty.rows)

    ijent.output("me@mac project % ")
    awaitTrue {
      tabs.get().singleOrNull { it.id == id }?.screen?.lines?.firstOrNull()?.text ==
        "me@mac project %"
    }
    sessions.tab(id)!!.sendText("ls\r")
    assertEquals("ls\r", ijent.stdin.poll(10, TimeUnit.SECONDS))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A new grid size goes to IJent as `ResizePty` for the shell's pid.
   */
  @Test
  fun aResizeSendsResizePty() {
    val id = sessions.openIjent(channel, lifetime, options)
    ijent.starts.poll(10, TimeUnit.SECONDS)!!

    sessions.resize(id, 100, 40)

    val resize = ijent.resizes.poll(10, TimeUnit.SECONDS)!!
    assertEquals(FakeIjent.SHELL_PID, resize.pid.pid)
    assertEquals(100, resize.columns)
    assertEquals(40, resize.rows)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The shell's exit status reaches the tab: the log has the exit code (a signal as 128 + its
   * number, as JetBrains Client reads it) and the tab closes.
   */
  @Test
  fun theExitStatusReachesTheTabAndClosesIt() {
    val id = sessions.openIjent(channel, lifetime, options)
    ijent.starts.poll(10, TimeUnit.SECONDS)!!
    awaitTrue { tabs.get().any { it.id == id } }

    ijent.exit(ExitStatus.newBuilder().setSignal("SIGKILL").build())

    awaitTrue { logLines.any { it == "Terminal $id: the shell exited with 137" } }
    awaitTrue { tabs.get().none { it.id == id } }
    assertEquals(null, sessions.tab(id))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Closing the tab runs `kill -HUP <pid>` through IJent, as JetBrains Client's
   * `terminateRemotePosixProcess` does.
   */
  @Test
  fun closingTheTabSendsSighup() {
    val id = sessions.openIjent(channel, lifetime, options)
    ijent.starts.poll(10, TimeUnit.SECONDS)!!

    sessions.close(id)

    val kill = ijent.starts.poll(10, TimeUnit.SECONDS)!!
    assertEquals(listOf("kill", "-HUP", FakeIjent.SHELL_PID.toString()), kill.argvList)
    assertTrue(kill.redirectStderr)
    awaitTrue { tabs.get().none { it.id == id } }
  }

  private fun awaitTrue(condition: () -> Boolean) {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
    while (!condition()) {
      check(System.nanoTime() < deadline) { "Timed out; log: $logLines, tabs: ${tabs.get()}" }
      Thread.sleep(20)
    }
  }
}

/**
 * IJent's process calls for one shell (pid [SHELL_PID]) and its helpers: the first `StartProcess`
 * is the shell, later ones (e.g. `kill -HUP`) exit at once, and a `kill -HUP` ends the shell.
 */
private class FakeIjent : IjentGrpcGrpc.IjentGrpcImplBase() {
  val starts = LinkedBlockingQueue<StartProcessRequest>()
  val stdin = LinkedBlockingQueue<String>()
  val resizes = LinkedBlockingQueue<ResizePtyRequest>()
  private val shell = AtomicReference<StreamObserver<MessageFromProcess>>()
  private val outputs = CopyOnWriteArrayList<StreamObserver<MessageFromProcessStream>>()
  private val attached = CountDownLatch(1)

  override fun startProcess(
    response: StreamObserver<MessageFromProcess>,
  ): StreamObserver<MessageToProcess> =
    object : StreamObserver<MessageToProcess> {
      override fun onNext(message: MessageToProcess) {
        when (message.messageCase) {
          MessageToProcess.MessageCase.START_PROCESS -> {
            val request = message.startProcess
            starts += request
            if (shell.compareAndSet(null, response)) {
              response.onNext(started(SHELL_PID))
            } else {
              response.onNext(started(SHELL_PID + 1))
              response.onNext(exited(ExitStatus.newBuilder().setCode(0).build()))
              response.onCompleted()
              if (request.argvList.take(2) == listOf("kill", "-HUP"))
                exit(ExitStatus.newBuilder().setSignal("SIGHUP").build())
            }
          }
          MessageToProcess.MessageCase.STDIN -> stdin += message.stdin.toStringUtf8()
          else -> Unit
        }
      }

      override fun onError(failure: Throwable) = Unit

      override fun onCompleted() = Unit
    }

  override fun attachProcessStdout(
    request: Pid,
    response: StreamObserver<MessageFromProcessStream>,
  ) {
    outputs += response
    attached.countDown()
  }

  override fun resizePty(request: ResizePtyRequest, response: StreamObserver<ResizePtyResponse>) {
    resizes += request
    response.onNext(ResizePtyResponse.newBuilder().setOk(true).build())
    response.onCompleted()
  }

  override fun killProcess(request: Pid, response: StreamObserver<ProtoNothing>) {
    exit(ExitStatus.newBuilder().setSignal("SIGKILL").build())
    response.onNext(ProtoNothing.getDefaultInstance())
    response.onCompleted()
  }

  fun output(text: String) {
    check(attached.await(10, TimeUnit.SECONDS)) { "Nothing attached to the shell's stdout" }
    outputs.forEach { output ->
      output.onNext(
        MessageFromProcessStream.newBuilder().setData(ByteString.copyFromUtf8(text)).build(),
      )
    }
  }

  fun exit(status: ExitStatus) {
    outputs.forEach { output ->
      output.onNext(
        MessageFromProcessStream.newBuilder().setEof(ProtoNothing.getDefaultInstance()).build(),
      )
      output.onCompleted()
    }
    shell.get()?.let { response ->
      response.onNext(exited(status))
      response.onCompleted()
    }
  }

  private fun started(pid: Long) =
    MessageFromProcess.newBuilder().setStartSuccess(Pid.newBuilder().setPid(pid)).build()

  private fun exited(status: ExitStatus) =
    MessageFromProcess.newBuilder().setExitStatus(status).build()

  companion object {
    const val SHELL_PID = 4711L
  }
}
