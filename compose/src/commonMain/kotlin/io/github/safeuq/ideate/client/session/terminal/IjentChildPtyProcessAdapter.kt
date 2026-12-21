package io.github.safeuq.ideate.client.session.terminal

import com.google.protobuf.ByteString
import com.intellij.platform.ijent.impl.proto.ExitStatus
import com.intellij.platform.ijent.impl.proto.IjentGrpcGrpc
import com.intellij.platform.ijent.impl.proto.MessageFromProcess
import com.intellij.platform.ijent.impl.proto.MessageFromProcessStream
import com.intellij.platform.ijent.impl.proto.MessageToProcess
import com.intellij.platform.ijent.impl.proto.Nothing as ProtoNothing
import com.intellij.platform.ijent.impl.proto.Path
import com.intellij.platform.ijent.impl.proto.Pid
import com.intellij.platform.ijent.impl.proto.Pty
import com.intellij.platform.ijent.impl.proto.ResizePtyRequest
import com.intellij.platform.ijent.impl.proto.ResizePtyResponse
import com.intellij.platform.ijent.impl.proto.StartProcessRequest
import com.intellij.platform.ijent.impl.proto.UnixSignal
import com.intellij.platform.ijent.impl.proto.UnixSignalRequest
import com.jediterm.core.util.TermSize
import io.grpc.ManagedChannel
import io.grpc.StatusRuntimeException
import io.grpc.stub.StreamObserver
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * JetBrains Client's `ShellStartupOptions`, the fields a start uses: `[/bin/zsh, -l]` in
 * `/Users/me/project` with `TERM=xterm-256color` at 120×30.
 */
internal data class ShellStartupOptions(
  val shellCommand: List<String>,
  val workingDirectory: String?,
  val envVariables: Map<String, String>,
  val initialTermSize: TermSize,
)

/**
 * JetBrains Client's `IjentChildPtyProcessAdapter`: a process IJent runs on the backend's machine,
 * as a [Process]. JetBrains Client spreads this over the adapter,
 * `IjentChildProcessAdapterDelegate` and `GrpcIjentChildProcessDelegate` (one per Eel layer);
 * Ideate has no Eel layer, so the gRPC calls are here (docs/plans/ijent.md, step 4):
 * - [start]: the `StartProcess` stream's first message, answered by `start_success` with the pid;
 * - output: `AttachProcessStdout(pid)` (with a PTY, stderr comes on it too);
 * - input: `stdin` messages on the same stream, `stdin_eof` on close;
 * - [setWindowSize]: `ResizePty`; [destroy]: SIGTERM; [destroyForcibly]: `KillProcess`;
 * - the exit: the stream's last message, `exit_status`, as JetBrains Client reads it (a signal is
 *   128 + its Linux number, e.g. SIGKILL 137).
 */
internal class IjentChildPtyProcessAdapter
private constructor(
  private val channel: ManagedChannel,
  /** The pid on the backend's machine. Not [pid], which is for local processes. */
  val remotePid: Long,
  private val requests: StreamObserver<MessageToProcess>,
  /** Completes with the exit code once the process ends. */
  val exitCode: CompletableFuture<Int>,
) : Process() {
  private val blocking = IjentGrpcGrpc.newBlockingStub(channel)
  private val pidMessage = Pid.newBuilder().setPid(remotePid).build()

  private val stdout = MessageStreamInputStream(blocking.attachProcessStdout(pidMessage))

  private val stdin =
    object : OutputStream() {
      override fun write(byte: Int) = write(byteArrayOf(byte.toByte()))

      override fun write(bytes: ByteArray, offset: Int, length: Int) =
        send(MessageToProcess.newBuilder().setStdin(ByteString.copyFrom(bytes, offset, length)))

      override fun close() =
        send(MessageToProcess.newBuilder().setStdinEof(ProtoNothing.getDefaultInstance()))
    }

  // A StreamObserver takes one call at a time.
  private fun send(message: MessageToProcess.Builder) {
    if (exitCode.isDone) throw IOException("The process has exited")
    synchronized(requests) { requests.onNext(message.build()) }
  }

  override fun getOutputStream(): OutputStream = stdin

  override fun getInputStream(): InputStream = stdout

  override fun getErrorStream(): InputStream = InputStream.nullInputStream()

  override fun waitFor(): Int =
    try {
      exitCode.get()
    } catch (failure: ExecutionException) {
      throw IOException("Can't wait for the process", failure.cause)
    }

  override fun waitFor(timeout: Long, unit: TimeUnit): Boolean =
    try {
      exitCode.get(timeout, unit)
      true
    } catch (_: TimeoutException) {
      false
    } catch (failure: ExecutionException) {
      throw IOException("Can't wait for the process", failure.cause)
    }

  override fun exitValue(): Int =
    if (exitCode.isDone && !exitCode.isCompletedExceptionally) exitCode.get()
    else throw IllegalThreadStateException()

  override fun isAlive(): Boolean = !exitCode.isDone

  // Android's Process has only the Java 8 methods, so this class overrides none of the Java 9 ones
  // (onExit, pid, supportsNormalTermination). Callers wait on exitCode; pid() keeps the JDK
  // default, which throws, as JetBrains Client's does for a remote process.

  /** `EelPosixProcess.terminate`: SIGTERM. */
  override fun destroy() {
    blocking.sendUnixSignal(
      UnixSignalRequest.newBuilder().setPid(remotePid).setSignal(UnixSignal.SIGTERM).build(),
    )
  }

  override fun destroyForcibly(): Process = apply { blocking.killProcess(pidMessage) }

  /** `PtyProcessControl.setWindowSize`: anything but `ok` throws, as JetBrains Client's does. */
  fun setWindowSize(columns: Int, rows: Int) {
    val response =
      blocking.resizePty(
        ResizePtyRequest.newBuilder().setPid(pidMessage).setColumns(columns).setRows(rows).build(),
      )
    check(response.responseCase == ResizePtyResponse.ResponseCase.OK) {
      "ResizePty for pid $remotePid: $response"
    }
  }

  override fun toString() = "IjentChildPtyProcessAdapter(pid $remotePid)"

  companion object {
    /**
     * `GrpcIjentApiPosix.spawnProcess`: starts [command] with a PTY of [ptySize] (null: none, with
     * stderr on stdout) and waits for IJent's answer. A `start_failure` throws [IOException] with
     * its errno and message.
     */
    fun start(
      channel: ManagedChannel,
      command: List<String>,
      workingDirectory: String?,
      environment: Map<String, String>,
      ptySize: TermSize?,
    ): IjentChildPtyProcessAdapter {
      val started = CompletableFuture<Long>()
      val exitCode = CompletableFuture<Int>()
      val responses =
        object : StreamObserver<MessageFromProcess> {
          override fun onNext(message: MessageFromProcess) {
            when (message.messageCase) {
              MessageFromProcess.MessageCase.START_SUCCESS ->
                started.complete(message.startSuccess.pid)
              MessageFromProcess.MessageCase.START_FAILURE ->
                started.completeExceptionally(
                  IOException(
                    "IJent couldn't start $command: errno ${message.startFailure.errno}, " +
                      message.startFailure.message,
                  ),
                )
              MessageFromProcess.MessageCase.EXIT_STATUS ->
                exitCode.complete(exitCodeOf(message.exitStatus))
              else -> Unit
            }
          }

          override fun onError(failure: Throwable) {
            started.completeExceptionally(failure)
            exitCode.completeExceptionally(failure)
          }

          // JetBrains Client logs "Received incorrect exit code" and uses -1.
          override fun onCompleted() {
            started.completeExceptionally(IOException("IJent ended the stream before the start"))
            exitCode.complete(-1)
          }
        }
      val requests = IjentGrpcGrpc.newStub(channel).startProcess(responses)
      val request =
        StartProcessRequest.newBuilder().addAllArgv(command).putAllEnv(environment).apply {
          workingDirectory?.let { setWorkingDirectory(Path.newBuilder().setPath(it)) }
          if (ptySize == null) setRedirectStderr(true)
          else setPty(Pty.newBuilder().setColumns(ptySize.columns).setRows(ptySize.rows))
        }
      requests.onNext(MessageToProcess.newBuilder().setStartProcess(request).build())
      val pid =
        try {
          started.get(30, TimeUnit.SECONDS)
        } catch (failure: ExecutionException) {
          requests.onError(failure)
          throw failure.cause as? IOException ?: IOException(failure.cause)
        }
      exitCode.whenComplete { _, _ -> synchronized(requests) { requests.onCompleted() } }
      return IjentChildPtyProcessAdapter(channel, pid, requests, exitCode)
    }

    /** `GetUserLoginShell`: the backend user's login shell, e.g. `/bin/zsh`. */
    fun userLoginShell(channel: ManagedChannel): String =
      IjentGrpcGrpc.newBlockingStub(channel)
        .withDeadlineAfter(30, TimeUnit.SECONDS)
        .getUserLoginShell(ProtoNothing.getDefaultInstance())
        .path

    internal fun exitCodeOf(status: ExitStatus): Int =
      when (status.statusCase) {
        ExitStatus.StatusCase.CODE -> status.code
        ExitStatus.StatusCase.SIGNAL ->
          LINUX_SIGNALS.indexOf(status.signal.uppercase().removePrefix("SIG")).let { index ->
            if (index > 0) 128 + index else -1
          }
        else -> -1
      }

    /** `UnixSignal`'s Linux numbers (JetBrains Client reads exit signals with `isBSD = false`). */
    private val LINUX_SIGNALS =
      ("_ HUP INT QUIT ILL TRAP ABRT BUS FPE KILL USR1 SEGV USR2 PIPE ALRM TERM _ CHLD CONT STOP " +
          "TSTP TTIN TTOU URG XCPU XFSZ VTALRM PROF WINCH IO _ SYS")
        .split(' ')
  }
}

/**
 * The `data` chunks of an `AttachProcessStdout` stream as an [InputStream]; `eof` (or the stream's
 * end) is the end. Read from one thread, the terminal's.
 */
private class MessageStreamInputStream(private val chunks: Iterator<MessageFromProcessStream>) :
  InputStream() {
  private var chunk = ByteString.EMPTY
  private var at = 0
  private var ended = false

  override fun read(): Int {
    val one = ByteArray(1)
    return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
  }

  override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
    if (length == 0) return 0
    while (at >= chunk.size()) {
      if (ended || !hasNext()) return -1
      val message = chunks.next()
      if (message.messageCase == MessageFromProcessStream.MessageCase.DATA) {
        chunk = message.data
        at = 0
      } else if (message.messageCase == MessageFromProcessStream.MessageCase.EOF) {
        ended = true
      }
    }
    val count = minOf(length, chunk.size() - at)
    chunk.copyTo(buffer, at, offset, count)
    at += count
    return count
  }

  override fun available(): Int = chunk.size() - at

  // The stream's failure (the channel closed, IJent gone) as the IOException a reader expects.
  private fun hasNext(): Boolean =
    try {
      chunks.hasNext()
    } catch (failure: StatusRuntimeException) {
      throw IOException("IJent's output stream failed", failure)
    }
}
