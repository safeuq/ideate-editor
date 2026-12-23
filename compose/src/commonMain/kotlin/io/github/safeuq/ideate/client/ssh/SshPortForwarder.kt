package io.github.safeuq.ideate.client.ssh

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import net.schmizz.sshj.common.DisconnectReason
import net.schmizz.sshj.common.SSHException
import net.schmizz.sshj.connection.channel.OpenFailException
import net.schmizz.sshj.connection.channel.direct.DirectConnection
import net.schmizz.sshj.userauth.UserAuthException

/**
 * Forwards a local port to [remotePort] on the host's loopback, as Gateway's `SshPortForwarder`:
 * the listener takes [remotePort] locally when it's free (5990 to 5990), else a free one (57085),
 * and stays until [close]. Each accepted connection gets its own channel. When the SSH connection
 * is dead by then (the network changed, the computer slept), a new one is opened with the same
 * log-in; a failure closes the accepted connection and the next one tries again.
 */
class SshPortForwarder(
  private var ssh: SshSession,
  private val remotePort: Int,
  private val remoteHost: String,
  /** Asked when the connection is opened again; nobody may be there to answer a question. */
  private val hostKeys: HostKeyCheck,
) : Closeable {
  // No address reuse: on macOS it would let the bind succeed on a port another program listens on.
  private val listener = ServerSocket().apply { reuseAddress = false }
  private var reopened: SshSession? = null
  private var closed = false
  private val refusedBecause = MutableStateFlow<String?>(null)

  val localPort: Int
    get() = listener.localPort

  /**
   * Why the host doesn't take the connection back, e.g. `Exhausted available authentication
   * methods`: it refused the log-in, or its key isn't the known one. Final: it isn't asked again,
   * the user has to log in. Null while the port works, or may work again.
   */
  val refusal: StateFlow<String?> = refusedBecause.asStateFlow()

  init {
    runCatching { listener.bind(InetSocketAddress("127.0.0.1", remotePort)) }
      .onFailure { listener.bind(InetSocketAddress("127.0.0.1", 0)) }
    thread(name = "ssh-forward-$localPort", isDaemon = true) {
      while (true) {
        val accepted = runCatching { listener.accept() }.getOrNull() ?: break
        thread(name = "ssh-tunnel-$localPort", isDaemon = true) { transfer(accepted) }
      }
    }
  }

  private fun transfer(accepted: Socket) = accepted.use {
    val channel =
      try {
        openChannel()
      } catch (failure: IOException) {
        println("SSH tunnel to port $remotePort of ${ssh.host}: ${failure.message}")
        return
      }
    // The end of one direction ends both.
    channel.use {
      thread(name = "ssh-tunnel-out-$localPort", isDaemon = true) {
        copy(accepted.getInputStream(), channel.outputStream)
        runCatching { channel.close() }
        runCatching { accepted.close() }
      }
      copy(channel.inputStream, accepted.getOutputStream())
    }
  }

  private fun copy(from: InputStream, to: OutputStream) {
    val buffer = ByteArray(BUFFER_SIZE)
    try {
      while (true) {
        val count = from.read(buffer)
        if (count < 0) return
        to.write(buffer, 0, count)
        to.flush()
      }
    } catch (_: IOException) {
      // Closed, here or by the other side: the caller closes the rest.
    }
  }

  private fun openChannel(): DirectConnection {
    val current = connected()
    return try {
      current.openChannel(remoteHost, remotePort)
    } catch (refused: OpenFailException) {
      // The host answered: nothing listens on the port.
      throw refused
    } catch (_: IOException) {
      // Looked connected, but doesn't answer.
      runCatching { current.close() }
      connected().openChannel(remoteHost, remotePort)
    }
  }

  @Synchronized
  private fun connected(): SshSession {
    if (closed) throw IOException("The port forwarding has ended")
    refusedBecause.value?.let { throw IOException(it) }
    if (ssh.isConnected) return ssh
    val again =
      try {
        ssh.reopen(hostKeys)
      } catch (failure: SSHException) {
        if (isRefusal(failure)) refusedBecause.value = failure.message ?: failure.toString()
        throw failure
      }
    println("SSH connection to ${ssh.host} opened again")
    ssh = again
    reopened = again
    return again
  }

  /** Not when the network failed during the log-in, or the ssh-agent didn't answer. */
  private fun isRefusal(failure: SSHException) =
    failure.disconnectReason == DisconnectReason.HOST_KEY_NOT_VERIFIABLE ||
      failure is UserAuthException &&
        generateSequence(failure.cause) { it.cause }.all { it is UserAuthException }

  /** Ends the forwarding and the connection opened here; the first one belongs to the caller. */
  override fun close() {
    listener.close()
    synchronized(this) {
      closed = true
      reopened?.close()
    }
  }

  private companion object {
    const val BUFFER_SIZE = 32 * 1024
  }
}
