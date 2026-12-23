package io.github.safeuq.ideate.client.connection

import io.github.safeuq.ideate.client.session.MutualTlsCertificates
import io.github.safeuq.ideate.client.session.MutualTlsCertificatesFactory
import io.github.safeuq.ideate.client.session.keyManagers
import io.github.safeuq.ideate.client.session.trustManagers
import java.net.InetAddress
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertTrue

class ConnectionCloseTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/516
   *
   * The backend that refuses to resume keeps its socket open. Closing ours waited for it, 15 s, so
   * the full reconnect started that late.
   */
  @Test
  fun closingDoesNotWaitForTheBackend() {
    val certificates = MutualTlsCertificatesFactory.generateCertificates()
    val server =
      tls(certificates, certificates.serverCertificatePem, certificates.serverPrivateKeyPem)
        .serverSocketFactory
        .createServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
    val accepted = CompletableFuture<SSLSocket>()
    thread(isDaemon = true) {
      accepted.complete((server.accept() as SSLSocket).apply { startHandshake() })
    }
    val socket =
      tls(certificates, certificates.clientCertificatePem, certificates.clientPrivateKeyPem)
        .socketFactory
        .createSocket("127.0.0.1", server.localPort) as SSLSocket
    socket.soTimeout = 10_000
    socket.startHandshake()
    val host = accepted.get(10, TimeUnit.SECONDS)
    // As after the handshake's frames: nothing is left to read, not even TLS's session tickets.
    host.outputStream.write(1)
    socket.inputStream.read()
    val connection = Connection(socket, FrameChannel(socket.inputStream, socket.outputStream), 0)
    val start = System.nanoTime()
    connection.close()
    val millis = (System.nanoTime() - start) / 1_000_000
    host.close()
    server.close()
    assertTrue(millis < 5_000, "Closing took $millis ms")
  }

  private fun tls(certificates: MutualTlsCertificates, certificate: String, key: String) =
    SSLContext.getInstance("TLSv1.3").apply {
      init(
        keyManagers(certificate, key),
        trustManagers(certificates.certificateAuthorityPem),
        null,
      )
    }
}
