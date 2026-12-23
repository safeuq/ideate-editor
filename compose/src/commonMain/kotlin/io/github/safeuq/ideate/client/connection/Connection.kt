package io.github.safeuq.ideate.client.connection

import io.github.safeuq.ideate.client.IdeateBundle
import java.io.EOFException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketException
import java.nio.ByteBuffer
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

/** A connected, accepted transport: TLS socket plus the frame channel on top of it. */
class Connection(
  val socket: Socket,
  val frames: FrameChannel,
  /** The number of our last frame the backend has; 0 on a new wire. */
  val confirmedByBackend: Int,
) : AutoCloseable {
  override fun close() = close(socket, frames)

  companion object {
    private const val HANDSHAKE_TIMEOUT_MILLIS = 15_000

    private fun close(socket: Socket, frames: FrameChannel) {
      // Closing TLS reads until the backend closes too, for as long as this timeout.
      runCatching { socket.soTimeout = 1 }
      frames.close()
      runCatching { socket.close() }
    }

    /** The highest transport index used so far: two connections in one second need two indexes. */
    private val lastTransportIndex = AtomicInteger()

    /**
     * TCP → TLS 1.3 with client certificate → frames → handshake, as in docs/split-protocol.md
     * ("Order of steps"): TRANSPORT_INDEX(0) → TRANSPORT_ACCEPTANCE(1) → WIRE_EXIST(0) →
     * (WIRE_EXIST, JOIN_PIN) → ACCEPTED → ACCEPTED.
     *
     * With [received], the number of the last frame an earlier connection of the same wire got, the
     * wire is resumed (WIRE_EXIST(1)), as `ThinClientSeamlessReconnectionHelper` does.
     *
     * The backend closes a connection whose handshake takes too long, e.g. the first one of a new
     * process on Android, 5.5 to 7 s. So a new wire is tried a second time when that happens; a
     * resume has its own tries (SplitWire).
     *
     * @throws WireMismatchException when the backend no longer has the wire to resume
     * @throws BackendClosedException when the backend closed both connections of a new wire
     */
    fun open(
      link: JoinLink,
      certificate: ClientCertificate,
      log: (String) -> Unit,
      received: Int? = null,
    ): Connection {
      if (received != null) return openOnce(link, certificate, log, received)
      try {
        return openOnce(link, certificate, log, received = null)
      } catch (closed: IOException) {
        if (!isClosedByBackend(closed)) throw closed
        log("The backend closed the connection during the handshake, trying again: $closed")
      }
      try {
        return openOnce(link, certificate, log, received = null, secondTry = true)
      } catch (closed: IOException) {
        throw if (isClosedByBackend(closed)) BackendClosedException(closed) else closed
      }
    }

    private fun openOnce(
      link: JoinLink,
      certificate: ClientCertificate,
      log: (String) -> Unit,
      received: Int?,
      secondTry: Boolean = false,
    ): Connection {
      // The backend counts transports per client id and declines an index it has seen ("Transport
      // index is
      // outdated"). A new identity starts at 0; a stored one, used again, needs a higher index than
      // its last
      // connection's, so seconds since 1970 (fits an Int until 2038).
      val transportIndex =
        if (certificate.isNew && received == null && !secondTry) 0
        else
          lastTransportIndex.updateAndGet { last ->
            maxOf(last + 1, (System.currentTimeMillis() / 1000).toInt())
          }
      val tcp = Socket()
      tcp.connect(InetSocketAddress(link.host, link.port), HANDSHAKE_TIMEOUT_MILLIS)
      tcp.soTimeout = HANDSHAKE_TIMEOUT_MILLIS
      tcp.tcpNoDelay = true
      log("TCP connected to ${link.host}:${link.port}")

      val socket =
        tlsContext(link, certificate).socketFactory.createSocket(tcp, link.host, link.port, true)
          as SSLSocket
      socket.enabledProtocols = arrayOf("TLSv1.3")
      socket.useClientMode = true
      try {
        socket.startHandshake()
      } catch (failure: IOException) {
        runCatching { tcp.close() }
        throw failure
      }
      log("TLS ${socket.session.protocol} done, server fingerprint matches fp")

      return overSocket(socket, transportIndex, received, log)
    }

    /** The handshake on a connected [socket]; closes it when that fails. */
    internal fun overSocket(
      socket: Socket,
      transportIndex: Int,
      received: Int?,
      log: (String) -> Unit,
    ): Connection {
      val frames = FrameChannel(socket.inputStream, socket.outputStream)
      try {
        return Connection(socket, frames, handshake(frames, transportIndex, received, log))
      } catch (failure: Exception) {
        close(socket, frames)
        throw failure
      }
    }

    /** Returns the number of our last frame the backend has. */
    private fun handshake(
      frames: FrameChannel,
      transportIndex: Int,
      received: Int?,
      log: (String) -> Unit,
    ): Int {
      frames.writeSystem(
        WireStatus.TRANSPORT_INDEX,
        ByteBuffer.allocate(4).putInt(transportIndex).array(),
      )
      val acceptance = readSystem(frames)
      check(
        acceptance.status == WireStatus.TRANSPORT_ACCEPTANCE &&
          acceptance.data.firstOrNull() == 1.toByte(),
      ) {
        "Backend did not accept the transport: $acceptance"
      }
      log("Transport accepted")

      frames.writeSystem(WireStatus.WIRE_EXIST, byteArrayOf(if (received == null) 0 else 1))
      while (true) {
        val frame = readSystem(frames)
        when (frame.status) {
          WireStatus.WIRE_EXIST -> {
            log("Backend WIRE_EXIST = ${frame.data.firstOrNull()}")
            if (received != null && frame.data.firstOrNull() != 1.toByte())
              throw WireMismatchException("The backend no longer has our wire")
          }
          WireStatus.JOIN_PIN -> log("Join PIN ${frame.data.joinToString("")}")
          WireStatus.SESSION_TOKEN,
          WireStatus.PRE_PROTOCOL_MESSAGE -> log("Ignored ${frame.status}")
          WireStatus.ACCEPTED -> break
          else -> error("Backend refused the connection: ${frame.status}")
        }
      }
      frames.writeSystem(WireStatus.ACCEPTED)
      log("Connection accepted")

      // Both sides then say which of the other's frames they already have, so either can resend the
      // rest
      // (ServiceMessageProcessor.attach). A new wire has received nothing: 0.
      frames.writeSystem(
        WireStatus.CURRENT_CONFIRMED_FRAME_ACK,
        ByteBuffer.allocate(4).putInt(received ?: 0).array(),
      )
      val confirmation = readSystem(frames)
      check(confirmation.status == WireStatus.CURRENT_CONFIRMED_FRAME_ACK) {
        "Expected the backend's CURRENT_CONFIRMED_FRAME_ACK, got $confirmation"
      }
      val confirmed = ByteBuffer.wrap(confirmation.data).getInt()
      log("Backend has confirmed our frames up to #$confirmed")
      return confirmed
    }

    private fun readSystem(frames: FrameChannel): Frame.System {
      while (true) {
        when (val frame = frames.read()) {
          is Frame.Ping -> continue
          is Frame.System -> return frame
          is Frame.Message -> error("rd message before the handshake finished: $frame")
        }
      }
    }

    private fun tlsContext(link: JoinLink, certificate: ClientCertificate): SSLContext =
      SSLContext.getInstance("TLSv1.3").apply {
        init(
          arrayOf(SingleKeyManager(certificate)),
          arrayOf(FingerprintTrustManager(link.fingerprint)),
          null,
        )
      }
  }
}

/** The backend closed the connection before it accepted us; shown to the user as it is. */
class BackendClosedException(cause: IOException) :
  IOException(IdeateBundle.message("connection.closed.by.backend"), cause) {
  override fun toString() = message.orEmpty()
}

/** Whether the other side ended the connection, seen as its end or as a reset. */
private fun isClosedByBackend(failure: IOException) =
  generateSequence<Throwable>(failure) { it.cause }
    .any { it is EOFException || it.javaClass == SocketException::class.java }

/**
 * Always offers our one client certificate, whatever issuers the server asks for (our CA is random,
 * it can't match).
 */
private class SingleKeyManager(private val certificate: ClientCertificate) :
  X509ExtendedKeyManager() {
  override fun chooseClientAlias(
    keyTypes: Array<out String>?,
    issuers: Array<out Principal>?,
    socket: Socket?,
  ) = ALIAS

  override fun chooseEngineClientAlias(
    keyTypes: Array<out String>?,
    issuers: Array<out Principal>?,
    engine: SSLEngine?,
  ) = ALIAS

  override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(ALIAS)

  override fun getCertificateChain(alias: String?): Array<X509Certificate> = certificate.chain

  override fun getPrivateKey(alias: String?): PrivateKey = certificate.privateKey

  override fun chooseServerAlias(
    keyType: String?,
    issuers: Array<out Principal>?,
    socket: Socket?,
  ) = null

  override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?) = null

  private companion object {
    const val ALIAS = "client"
  }
}

private const val FINGERPRINT_MISMATCH = "does not match fp"

/**
 * Whether a lost connection's reason is [FingerprintTrustManager]'s: the backend restarted with a
 * new certificate, so its saved link can never work again.
 */
internal fun isBackendRestart(connectionLost: String?) =
  FINGERPRINT_MISMATCH in connectionLost.orEmpty()

/**
 * Trusts exactly one server certificate whose SHA3-256 fingerprint equals the join link's `fp`; no
 * CA, date or host checks.
 */
internal class FingerprintTrustManager(private val expectedFingerprint: String) : X509TrustManager {
  override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
    if (chain.size != 1)
      throw CertificateException("Expected exactly 1 server certificate, got ${chain.size}")
    val fingerprint = ClientCertificate.fingerprint(chain.single())
    if (fingerprint != expectedFingerprint)
      throw CertificateException(
        "Server fingerprint $fingerprint $FINGERPRINT_MISMATCH $expectedFingerprint",
      )
  }

  override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) =
    throw CertificateException("This side is the client")

  override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}
