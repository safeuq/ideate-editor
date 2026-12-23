package io.github.safeuq.ideate.client.connection

import io.github.safeuq.ideate.client.session.MutualTlsCertificatesFactory
import io.github.safeuq.ideate.client.session.certificateFromPem
import io.github.safeuq.ideate.client.session.keyManagers
import java.net.InetAddress
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** [Connection.open] to a backend that closes the first connections, as the real one does. */
class HandshakeRetryTest {
  private val certificates = MutualTlsCertificatesFactory.generateCertificates()
  private val server =
    SSLContext.getInstance("TLSv1.3")
      .apply {
        init(
          keyManagers(certificates.serverCertificatePem, certificates.serverPrivateKeyPem),
          null,
          null,
        )
      }
      .serverSocketFactory
      .createServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
  private val link =
    JoinLink(
      "127.0.0.1",
      server.localPort,
      "token",
      ClientCertificate.fingerprint(certificateFromPem(certificates.serverCertificatePem)),
      "tcp://127.0.0.1:${server.localPort}",
    )
  /** The transport index of each connection that sent one; null for one closed before that. */
  private val indexes = CopyOnWriteArrayList<Int?>()

  @AfterTest fun stop() = server.close()

  /** Closes [count] connections, after the TLS handshake or [beforeTls], then accepts. */
  private fun closeFirst(count: Int, beforeTls: Boolean = false) {
    thread(isDaemon = true) {
      while (true) {
        val socket = runCatching { server.accept() as SSLSocket }.getOrNull() ?: return@thread
        if (indexes.size < count) {
          indexes += null
          if (!beforeTls) runCatching { socket.startHandshake() }
          // The plain close of a peer that gave up: no TLS goodbye is needed for the test.
          runCatching { socket.close() }
          continue
        }
        val frames = FrameChannel(socket.inputStream, socket.outputStream)
        indexes += ByteBuffer.wrap((frames.read() as Frame.System).data).getInt()
        frames.writeSystem(WireStatus.TRANSPORT_ACCEPTANCE, byteArrayOf(1))
        frames.read()
        frames.writeSystem(WireStatus.WIRE_EXIST, byteArrayOf(0))
        frames.writeSystem(WireStatus.ACCEPTED)
        frames.read()
        frames.writeSystem(WireStatus.CURRENT_CONFIRMED_FRAME_ACK, ByteArray(4))
      }
    }
  }

  private fun open(received: Int? = null) =
    Connection.open(link, ClientCertificate.create(link, "test"), {}, received)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/529
   *
   * The first handshake of a new Android process was too slow for the backend, which closed it. The
   * connect screen stayed with an EOFException, and a tap connected at once.
   */
  @Test
  fun aClosedFirstHandshakeIsTriedAgainOnce() {
    closeFirst(1)
    open().close()
    assertEquals(2, indexes.size)
    // An index the backend has seen is declined ("Transport index is outdated").
    assertEquals(true, indexes.last()!! > 0)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/529 */
  @Test
  fun aConnectionClosedBeforeTlsIsTriedAgain() {
    closeFirst(1, beforeTls = true)
    open().close()
    assertEquals(2, indexes.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/529
   *
   * Closed twice: no third try, and the message is a sentence, not the exception's name.
   */
  @Test
  fun aSecondCloseIsReportedReadably() {
    closeFirst(5)
    val failure = assertFailsWith<BackendClosedException> { open() }
    assertEquals("The IDE Backend closed the connection", failure.toString())
    assertEquals(2, indexes.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/529
   *
   * A backend with another certificate (restarted) is refused by us: not tried again.
   */
  @Test
  fun anotherCertificateIsNotTriedAgain() {
    closeFirst(0)
    val other = JoinLink(link.host, link.port, "token", "AB", link.address)
    val lines = CopyOnWriteArrayList<String>()
    val failure =
      assertFailsWith<Exception> {
        Connection.open(other, ClientCertificate.create(other, "test"), { lines += it })
      }
    assertEquals(true, isBackendRestart(failure.toString()), "$failure")
    assertEquals(1, lines.count { it.startsWith("TCP connected") })
  }
}
