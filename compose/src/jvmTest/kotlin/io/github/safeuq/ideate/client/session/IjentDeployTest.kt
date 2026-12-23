package io.github.safeuq.ideate.client.session

import com.intellij.platform.ijent.impl.proto.IjentBuildInfo
import com.intellij.platform.ijent.impl.proto.IjentGrpcGrpc
import com.intellij.platform.ijent.impl.proto.IjentInfoResponse
import com.intellij.platform.ijent.impl.proto.Nothing as ProtoNothing
import com.intellij.platform.ijent.impl.proto.ParentProcessToWatch
import com.intellij.platform.ijent.impl.proto.Pid
import com.jetbrains.rd.util.lifetime.LifetimeDefinition
import io.github.safeuq.ideate.client.kernel.IjentConnectionResult
import io.github.safeuq.ideate.client.kernel.IjentTlsServerBootstrap
import io.github.safeuq.ideate.client.session.MutualTlsCertificatesFactory.KeyType
import io.grpc.ConnectivityState
import io.grpc.Server
import io.grpc.StatusRuntimeException
import io.grpc.TlsChannelCredentials
import io.grpc.TlsServerCredentials
import io.grpc.okhttp.OkHttpChannelBuilder
import io.grpc.stub.StreamObserver
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.spec.InvalidKeySpecException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class IjentDeployTest {
  /**
   * The channel to IJent as JetBrains Client opens it (`legacyTcpChannelBuilder`): against a local
   * gRPC server holding the server half of the certificates and requiring a client certificate, the
   * handshake gets `IjentInfo` and sends `SetParentProcessToWatch` with the backend's pid.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   */
  @Test
  fun theChannelHandshakesOverMutualTls() {
    // A desktop JVM reads Ed25519 keys, so it gets JetBrains Client's key type.
    assertEquals(KeyType.ED25519, KeyType.forPlatform())
    handshakeOverMutualTls(KeyType.ED25519)
  }

  /**
   * Android 17 has an Ed25519 `KeyFactory` that can't read our key; choosing by its presence alone
   * crashed the app as a project opened.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/546
   */
  @Test
  fun aPlatformThatCannotReadTheKeyGetsP256() {
    assertEquals(
      KeyType.P256,
      KeyType.forPlatform { throw InvalidKeySpecException("Error parsing private key") },
    )
  }

  /**
   * A key that can't be read leaves the classic terminal; the exception ended the app.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/546
   */
  @Test
  fun anUnreadableKeyLeavesTheClassicTerminal() {
    val good = MutualTlsCertificatesFactory.generateCertificates()
    val unreadable =
      MutualTlsCertificates(
        good.authority,
        good.certificateAuthorityPem,
        good.serverCertificatePem,
        good.serverPrivateKeyPem,
        good.clientCertificatePem,
        "-----BEGIN PRIVATE KEY-----\nAAAA\n-----END PRIVATE KEY-----\n",
      )
    val log = CopyOnWriteArrayList<String>()
    val machine = RdProtocolEelMachine(LifetimeDefinition(), log::add) { unreadable }
    machine.connect(IjentConnectionResult(1, "linux", "arm64", 1))
    assertNull(machine.outcome.get(1, TimeUnit.SECONDS))
    assertEquals(
      listOf(
        "IJent: no channel with EdDSA keys (InvalidKeySpecException), " +
          "the terminal keeps its classic session",
      ),
      log,
    )
  }

  /**
   * The same handshake with P-256 certificates, the key type Android gets (deviation D18): its
   * signatures, keys and certificate checks work on both ends.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   */
  @Test
  fun theChannelHandshakesOverMutualTlsWithP256() {
    handshakeOverMutualTls(KeyType.P256)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/516
   *
   * While the wire is down nothing passes the forwarded port, but its socket stays open. JetBrains
   * Client's keep-alive (10 s, then 5 s) closed the channel then, and with it every shell (D30).
   */
  @Test
  fun aLongSilenceKeepsTheChannel() {
    val certificates = MutualTlsCertificatesFactory.generateCertificates()
    val server = fakeIjent(certificates, IJENT_PROTOCOL_HASH, LinkedBlockingQueue())
    val passing = Semaphore(1)
    val forwarded = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
    fun pump(from: Socket, to: Socket) =
      thread(isDaemon = true) {
        runCatching {
          val bytes = ByteArray(8192)
          while (true) {
            val count = from.getInputStream().read(bytes)
            if (count < 0) break
            passing.acquire()
            passing.release()
            to.getOutputStream().write(bytes, 0, count)
          }
        }
        to.close()
      }
    thread(isDaemon = true) {
      runCatching {
        while (true) {
          val accepted = forwarded.accept()
          val target = Socket("127.0.0.1", server.port)
          pump(accepted, target)
          pump(target, accepted)
        }
      }
    }
    val channel = legacyTcpChannelBuilder(forwarded.localPort, certificates).build()
    try {
      handshake(channel, parentPidToWatch = 1)
      passing.acquire()
      Thread.sleep(17_000)
      assertEquals(ConnectivityState.READY, channel.getState(false))
      passing.release()
      handshake(channel, parentPidToWatch = 1)
    } finally {
      channel.shutdownNow()
      server.shutdownNow()
      forwarded.close()
    }
  }

  private fun handshakeOverMutualTls(keyType: KeyType) {
    val certificates = MutualTlsCertificatesFactory.generateCertificates(keyType)
    assertEquals("localhost", certificates.authority)
    assertEquals(
      keyType.keyAlgorithm.replace("Ed25519", "EdDSA"),
      certificateFromPem(certificates.clientCertificatePem).publicKey.algorithm,
    )
    val watched = LinkedBlockingQueue<Long>()
    val server = fakeIjent(certificates, IJENT_PROTOCOL_HASH, watched)
    try {
      val channel = legacyTcpChannelBuilder(server.port, certificates).build()
      try {
        val info = handshake(channel, parentPidToWatch = 52257)
        assertEquals(4711, info.pid.pid)
        assertEquals(52257, watched.poll(10, TimeUnit.SECONDS))
      } finally {
        channel.shutdownNow()
      }
    } finally {
      server.shutdownNow()
    }
  }

  /**
   * IJent refuses a client without the client certificate, and Ideate refuses an IJent of another
   * build (another protocol hash) before telling it what to watch.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   */
  @Test
  fun aClientWithoutTheCertificateOrAnotherIjentIsRefused() {
    val certificates = MutualTlsCertificatesFactory.generateCertificates()
    val watched = LinkedBlockingQueue<Long>()
    val server = fakeIjent(certificates, IJENT_PROTOCOL_HASH, watched)
    val anonymous =
      OkHttpChannelBuilder.forAddress(
          "127.0.0.1",
          server.port,
          TlsChannelCredentials.newBuilder()
            .trustManager(*trustManagers(certificates.certificateAuthorityPem))
            .build(),
        )
        .overrideAuthority(certificates.authority)
        .build()
    try {
      assertFailsWith<StatusRuntimeException> { handshake(anonymous, parentPidToWatch = 1) }
    } finally {
      anonymous.shutdownNow()
      server.shutdownNow()
    }

    val other = fakeIjent(certificates, "0".repeat(64), watched)
    val channel = legacyTcpChannelBuilder(other.port, certificates).build()
    try {
      assertFailsWith<IllegalStateException> { handshake(channel, parentPidToWatch = 1) }
      assertTrue(watched.isEmpty())
    } finally {
      channel.shutdownNow()
      other.shutdownNow()
    }
  }

  /**
   * `deployIjent`'s argument and answer as the backend sends them: `{"pem": …}` and the result
   * traced from JetBrains Client. Neither the bootstrap nor the certificates print a key.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   */
  @Test
  fun theDeployCallHasTheBackendsShape() {
    val certificates = MutualTlsCertificatesFactory.generateCertificates()
    val bootstrap = IjentTlsServerBootstrap(certificates.serverBootstrapPem())
    val json = Json.encodeToJsonElement(IjentTlsServerBootstrap.serializer(), bootstrap).jsonObject
    assertEquals(setOf("pem"), json.keys)
    assertEquals(
      IjentConnectionResult(64023, "darwin", "arm64", 52257),
      Json.decodeFromString(
        IjentConnectionResult.serializer(),
        """{"forwardedPort":64023,"osFamily":"darwin","arch":"arm64","parentPidToWatch":52257}""",
      ),
    )
    assertFalse("PRIVATE KEY" in bootstrap.toString())
    assertFalse("PRIVATE KEY" in certificates.toString())
  }

  /**
   * IJent's two handshake calls on 127.0.0.1, with the bootstrap half of [certificates] (as the
   * backend starts IJent with it), requiring a client certificate signed by their CA.
   */
  /**
   * A new tab waits for [RdProtocolEelMachine.outcome] with no timer, as JetBrains Client waits for
   * its machine, so each way the deploy ends must end the wait: connected gives the machine;
   * another IJent (a failed handshake), no kernel, and the session closing give null.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   */
  @Test
  fun eachWayTheDeployEndsEndsTheWait() {
    val lifetime = LifetimeDefinition()
    val log = LinkedBlockingQueue<String>()
    try {
      val connected = RdProtocolEelMachine(lifetime, log::add)
      val server = fakeIjent(connected.tlsCertificates, IJENT_PROTOCOL_HASH, LinkedBlockingQueue())
      try {
        connected.connect(IjentConnectionResult(server.port, "darwin", "arm64", 52257))
        assertEquals("darwin", connected.outcome.get(10, TimeUnit.SECONDS)?.osFamily)
      } finally {
        server.shutdownNow()
      }

      val refused = RdProtocolEelMachine(lifetime, log::add)
      val other = fakeIjent(refused.tlsCertificates, "another build", LinkedBlockingQueue())
      try {
        refused.connect(IjentConnectionResult(other.port, "darwin", "arm64", 52257))
        assertNull(refused.outcome.get(10, TimeUnit.SECONDS))
      } finally {
        other.shutdownNow()
      }

      val noKernel = RdProtocolEelMachine(lifetime, log::add)
      noKernel.unavailable("the project has no kernel id")
      assertNull(noKernel.outcome.get(1, TimeUnit.SECONDS))
      assertTrue(
        "IJent: the project has no kernel id, the terminal keeps its classic session" in log,
      )

      val closing = RdProtocolEelMachine(lifetime, log::add)
      assertFalse(closing.outcome.isDone)
      lifetime.terminate()
      assertNull(closing.outcome.get(1, TimeUnit.SECONDS))
      assertNull(RdProtocolEelMachine(lifetime, log::add).outcome.get(1, TimeUnit.SECONDS))
    } finally {
      lifetime.terminate()
    }
  }

  private fun fakeIjent(
    certificates: MutualTlsCertificates,
    protocolHash: String,
    watched: LinkedBlockingQueue<Long>,
  ): Server {
    val credentials =
      TlsServerCredentials.newBuilder()
        .keyManager(
          *keyManagers(certificates.serverCertificatePem, certificates.serverPrivateKeyPem),
        )
        .trustManager(*trustManagers(certificates.certificateAuthorityPem))
        .clientAuth(TlsServerCredentials.ClientAuth.REQUIRE)
        .build()
    val service =
      object : IjentGrpcGrpc.IjentGrpcImplBase() {
        override fun ijentInfo(request: ProtoNothing, response: StreamObserver<IjentInfoResponse>) {
          response.onNext(
            IjentInfoResponse.newBuilder()
              .setPid(Pid.newBuilder().setPid(4711))
              .setArchitecture("aarch64")
              .setBuildInfo(IjentBuildInfo.newBuilder().setProtocolHash(protocolHash))
              .build(),
          )
          response.onCompleted()
        }

        override fun setParentProcessToWatch(
          request: ParentProcessToWatch,
          response: StreamObserver<ProtoNothing>,
        ) {
          watched += request.pid
          response.onNext(ProtoNothing.getDefaultInstance())
          response.onCompleted()
        }
      }
    return loopbackServerBuilder(credentials).addService(service).build().start()
  }
}
