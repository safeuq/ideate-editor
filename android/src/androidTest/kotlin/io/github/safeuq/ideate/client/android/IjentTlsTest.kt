package io.github.safeuq.ideate.client.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.intellij.platform.ijent.impl.proto.IjentBuildInfo
import com.intellij.platform.ijent.impl.proto.IjentGrpcGrpc
import com.intellij.platform.ijent.impl.proto.IjentInfoResponse
import com.intellij.platform.ijent.impl.proto.Nothing as ProtoNothing
import com.intellij.platform.ijent.impl.proto.ParentProcessToWatch
import com.intellij.platform.ijent.impl.proto.Pid
import io.github.safeuq.ideate.client.session.IJENT_PROTOCOL_HASH
import io.github.safeuq.ideate.client.session.MutualTlsCertificatesFactory
import io.github.safeuq.ideate.client.session.handshake
import io.github.safeuq.ideate.client.session.keyManagers
import io.github.safeuq.ideate.client.session.legacyTcpChannelBuilder
import io.github.safeuq.ideate.client.session.trustManagers
import io.grpc.TlsServerCredentials
import io.grpc.okhttp.OkHttpServerBuilder
import io.grpc.stub.StreamObserver
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

/**
 * IJent's channel on Android's own TLS (Conscrypt), with JetBrains Client's Ed25519 certificates:
 * the device reads the Ed25519 keys and signs and checks the mutual TLS handshake with them. The
 * JVM twin is IjentDeployTest.theChannelHandshakesOverMutualTls; this one runs on an emulator
 * (connectedDebugAndroidTest), since the desktop JVM never touches Conscrypt.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/492
 */
@RunWith(AndroidJUnit4::class)
class IjentTlsTest {
  @Ignore("No Ed25519 KeyFactory on Android 14; P-256 there is next (#492)")
  @Test
  fun theChannelHandshakesOverMutualTlsWithEd25519() {
    val certificates = MutualTlsCertificatesFactory.generateCertificates()
    val watched = LinkedBlockingQueue<Long>()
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
              .setBuildInfo(IjentBuildInfo.newBuilder().setProtocolHash(IJENT_PROTOCOL_HASH))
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
    val server = OkHttpServerBuilder.forPort(0, credentials).addService(service).build().start()
    val channel = legacyTcpChannelBuilder(server.port, certificates).build()
    try {
      assertEquals(4711, handshake(channel, parentPidToWatch = 52257).pid.pid)
      assertEquals(52257, watched.poll(10, TimeUnit.SECONDS))
    } finally {
      channel.shutdownNow()
      server.shutdownNow()
    }
  }
}
