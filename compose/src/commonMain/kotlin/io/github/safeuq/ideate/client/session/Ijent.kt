package io.github.safeuq.ideate.client.session

import com.intellij.platform.ijent.impl.proto.IjentGrpcGrpc
import com.intellij.platform.ijent.impl.proto.IjentInfoResponse
import com.intellij.platform.ijent.impl.proto.Nothing as ProtoNothing
import com.intellij.platform.ijent.impl.proto.ParentProcessToWatch
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.kernel.IjentConnectionResult
import io.github.safeuq.ideate.client.kernel.IjentTlsServerBootstrap
import io.github.safeuq.ideate.client.kernel.SearchKernel
import io.grpc.ChannelCredentials
import io.grpc.ManagedChannel
import io.grpc.ManagedChannelBuilder
import io.grpc.TlsChannelCredentials
import io.grpc.okhttp.OkHttpChannelBuilder
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.Date
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.KeyManager
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import kotlin.concurrent.thread
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x500.X500NameBuilder
import org.bouncycastle.asn1.x500.style.RFC4519Style
import org.bouncycastle.asn1.x509.BasicConstraints
import org.bouncycastle.asn1.x509.ExtendedKeyUsage
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.asn1.x509.KeyPurposeId
import org.bouncycastle.asn1.x509.KeyUsage
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder

/**
 * JetBrains Client's `RdProtocolEelMachine` (intellij.rd.eel.frontend): the backend's machine as
 * IJent sees it, one per connection. On connect it makes the mutual TLS certificates, deploys IJent
 * (`RdIjentDeployingStrategy.deploy`, docs/plans/ijent.md, step 2) and opens the gRPC channel to it
 * (step 3). [channel] is null until all of that has worked, and stays null when any of it fails:
 * the terminal then keeps its classic session, and the log says why. The channel closes with
 * [lifetime].
 */
internal class RdProtocolEelMachine(
  private val lifetime: Lifetime,
  private val log: (String) -> Unit,
) {
  private val started = AtomicBoolean()

  /** The client's certificates; their keys never leave this object but for [deploy]'s call. */
  val tlsCertificates: MutualTlsCertificates by lazy {
    MutualTlsCertificatesFactory.generateCertificates()
  }

  @Volatile
  var result: IjentConnectionResult? = null
    private set

  /** IJent's gRPC channel, open and past the handshake. */
  @Volatile
  var channel: ManagedChannel? = null
    private set

  /**
   * Deploys IJent through [kernel] and connects, once per connection: a second call does nothing.
   */
  fun deploy(kernel: SearchKernel) {
    if (!started.compareAndSet(false, true)) return
    kernel.deployIjent(
      IjentTlsServerBootstrap(tlsCertificates.serverBootstrapPem()),
      onFailure = { failure ->
        log("IJent: deploy failed, the terminal keeps its classic session: $failure")
      },
    ) { deployed ->
      result = deployed
      log(
        "IJent: deployed on ${deployed.osFamily}/${deployed.arch}, " +
          "reachable at 127.0.0.1:${deployed.forwardedPort}",
      )
      // The handshake's calls block; the kernel's dispatcher must not wait for them.
      thread(name = "IJent connect", isDaemon = true) { connect(deployed) }
    }
  }

  private fun connect(deployed: IjentConnectionResult) {
    val opened = legacyTcpChannelBuilder(deployed.forwardedPort, tlsCertificates).build()
    if (!lifetime.onTerminationIfAlive { opened.shutdownNow() }) {
      opened.shutdownNow()
      return
    }
    try {
      val info = handshake(opened, deployed.parentPidToWatch)
      channel = opened
      log(
        "IJent: connected, pid ${info.pid.pid}, ${info.architecture}, " +
          "protocol ${info.buildInfo.protocolHash.take(12)}",
      )
    } catch (failure: Exception) {
      opened.shutdownNow()
      log("IJent: connection failed, the terminal keeps its classic session: $failure")
    }
  }
}

/**
 * The protocol hash of the IJent messages Ideate uses, from the same JetBrains Client build as the
 * proto jar (`GrpcIjentSessionProviderKt.checkProtocolHash`); an IJent of another build answers
 * with another hash and is refused, as JetBrains Client refuses it.
 */
internal const val IJENT_PROTOCOL_HASH =
  "be00bfab7e33f5bf0cf4014e7f83afd0668964914e86f95d292de1fa027835e7"

/**
 * JetBrains Client's handshake on a new channel (`GrpcIjentSessionProviderKt.createLegacyImpl`):
 * `IjentInfo`, the protocol hash checked, then `SetParentProcessToWatch`, so IJent ends with the
 * backend (without it, IJent kept running after the backend stopped). Each call waits at most 30 s.
 */
internal fun handshake(channel: ManagedChannel, parentPidToWatch: Long): IjentInfoResponse {
  val stub = IjentGrpcGrpc.newBlockingStub(channel)
  val info =
    stub.withDeadlineAfter(30, TimeUnit.SECONDS).ijentInfo(ProtoNothing.getDefaultInstance())
  check(info.buildInfo.protocolHash == IJENT_PROTOCOL_HASH) {
    "IJent speaks protocol ${info.buildInfo.protocolHash}, Ideate $IJENT_PROTOCOL_HASH"
  }
  stub
    .withDeadlineAfter(30, TimeUnit.SECONDS)
    .setParentProcessToWatch(ParentProcessToWatch.newBuilder().setPid(parentPidToWatch).build())
  return info
}

/**
 * JetBrains Client's `legacyTcpChannelBuilder` and `withIjentKeepAlive`
 * (`GrpcIjentSessionProviderKt`): the forwarded port on 127.0.0.1, mutual TLS with [tlsData]'s
 * client half ([createClientTlsContext]), the server checked against
 * [MutualTlsCertificates.authority], keep-alive every 10 s with a 5 s timeout. On grpc-okhttp,
 * where JetBrains Client uses netty (head's call, docs/plans/ijent.md).
 */
internal fun legacyTcpChannelBuilder(
  port: Int,
  tlsData: MutualTlsCertificates,
): ManagedChannelBuilder<*> =
  OkHttpChannelBuilder.forAddress("127.0.0.1", port, createClientTlsContext(tlsData))
    .overrideAuthority(tlsData.authority)
    .keepAliveTime(10, TimeUnit.SECONDS)
    .keepAliveWithoutCalls(true)
    .keepAliveTimeout(5, TimeUnit.SECONDS)

/**
 * JetBrains Client's `createClientTlsContext`: the CA is the only trusted root, the client
 * certificate and key are this end's identity.
 */
internal fun createClientTlsContext(security: MutualTlsCertificates): ChannelCredentials =
  TlsChannelCredentials.newBuilder()
    .trustManager(*trustManagers(security.certificateAuthorityPem))
    .keyManager(*keyManagers(security.clientCertificatePem, security.clientPrivateKeyPem))
    .build()

/** Trust managers that trust only the CA certificate [caPem]. */
internal fun trustManagers(caPem: String): Array<TrustManager> {
  val trusted = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null) }
  trusted.setCertificateEntry("ca", certificateFromPem(caPem))
  return TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    .apply { init(trusted) }
    .trustManagers
}

/**
 * Key managers for the certificate [certificatePem] and its PKCS#8 Ed25519 key [privateKeyPem],
 * read with the platform's own `KeyFactory` (JDK or Conscrypt), which its TLS can sign with.
 */
internal fun keyManagers(certificatePem: String, privateKeyPem: String): Array<KeyManager> {
  val body = privateKeyPem.lines().filterNot { it.startsWith("-----") }.joinToString("")
  val key =
    KeyFactory.getInstance("Ed25519")
      .generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(body)))
  val keys = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null) }
  keys.setKeyEntry("key", key, CharArray(0), arrayOf(certificateFromPem(certificatePem)))
  return KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
    .apply { init(keys, CharArray(0)) }
    .keyManagers
}

internal fun certificateFromPem(pem: String): X509Certificate =
  CertificateFactory.getInstance("X.509").generateCertificate(pem.byteInputStream())
    as X509Certificate

/**
 * JetBrains Client's `MutualTlsCertificates` (intellij.platform.ijent, com.intellij.platform.ijent
 * .tcp), all PEM. [authority] is the host name the server certificate is for, `localhost`. Not a
 * data class: its `toString` must not print the keys.
 */
internal class MutualTlsCertificates(
  val authority: String,
  val certificateAuthorityPem: String,
  val serverCertificatePem: String,
  val serverPrivateKeyPem: String,
  val clientCertificatePem: String,
  val clientPrivateKeyPem: String,
) {
  /** What IJent's server is started with: its certificate, its key and the CA. */
  fun serverBootstrapPem(): String =
    serverCertificatePem + serverPrivateKeyPem + certificateAuthorityPem
}

/**
 * JetBrains Client's `MutualTlsCertificatesFactory` (intellij.platform.ijent.impl,
 * com.intellij.platform.ijent.impl.base.tcp): a CA `CN=ijent-ca-<uuid>`, a server certificate for
 * `localhost`, 127.0.0.1 and ::1, and a client certificate `CN=ijent-client-<uuid>`, all Ed25519,
 * valid from a day ago for 90 days. Keys and signatures come from BouncyCastle's provider, which
 * has Ed25519 on Android too.
 */
internal object MutualTlsCertificatesFactory {
  private val bouncyCastle = BouncyCastleProvider()
  private val random = SecureRandom()

  fun generateCertificates(): MutualTlsCertificates {
    val authority = "localhost"
    val validityBackdate = Duration.ofDays(1)
    val (caCertificate, caKey) = generateCertificateAuthority(validityBackdate)
    val (serverCertificate, serverKey) =
      generateLeafCertificate(
        X500NameBuilder().addRDN(RFC4519Style.cn, authority).build(),
        caCertificate,
        caKey,
        KeyPurposeId.id_kp_serverAuth,
        validityBackdate,
        listOf(
          GeneralName(GeneralName.dNSName, authority),
          GeneralName(GeneralName.iPAddress, "127.0.0.1"),
          GeneralName(GeneralName.iPAddress, "::1"),
        ),
      )
    val (clientCertificate, clientKey) =
      generateLeafCertificate(
        X500NameBuilder().addRDN(RFC4519Style.cn, "ijent-client-${UUID.randomUUID()}").build(),
        caCertificate,
        caKey,
        KeyPurposeId.id_kp_clientAuth,
        validityBackdate,
        emptyList(),
      )
    return MutualTlsCertificates(
      authority,
      caCertificate.toPem(),
      serverCertificate.toPem(),
      serverKey.toPem(),
      clientCertificate.toPem(),
      clientKey.toPem(),
    )
  }

  private fun generateCertificateAuthority(
    validityBackdate: Duration,
  ): Pair<X509Certificate, PrivateKey> {
    val subjectName = X500Name("CN=ijent-ca-${UUID.randomUUID()}")
    val keyPair = generateKeyPair()
    val extensions = JcaX509ExtensionUtils()
    val builder =
      JcaX509v3CertificateBuilder(
        subjectName,
        nextSerialNumber(),
        notBefore(validityBackdate),
        notAfter(),
        subjectName,
        keyPair.public,
      )
    return builder.run {
      addExtension(
        Extension.subjectKeyIdentifier,
        false,
        extensions.createSubjectKeyIdentifier(keyPair.public),
      )
      addExtension(
        Extension.authorityKeyIdentifier,
        false,
        extensions.createAuthorityKeyIdentifier(keyPair.public),
      )
      addExtension(Extension.basicConstraints, true, BasicConstraints(true))
      addExtension(Extension.keyUsage, true, KeyUsage(KeyUsage.keyCertSign or KeyUsage.cRLSign))
      buildCertificate(keyPair.private) to keyPair.private
    }
  }

  private fun generateLeafCertificate(
    subjectName: X500Name,
    issuerCertificate: X509Certificate,
    issuerPrivateKey: PrivateKey,
    extendedKeyUsage: KeyPurposeId,
    validityBackdate: Duration,
    subjectAlternativeNames: List<GeneralName>,
  ): Pair<X509Certificate, PrivateKey> {
    val keyPair = generateKeyPair()
    val extensions = JcaX509ExtensionUtils()
    val builder =
      JcaX509v3CertificateBuilder(
        issuerCertificate,
        nextSerialNumber(),
        notBefore(validityBackdate),
        notAfter(),
        subjectName,
        keyPair.public,
      )
    return builder.run {
      addExtension(
        Extension.subjectKeyIdentifier,
        false,
        extensions.createSubjectKeyIdentifier(keyPair.public),
      )
      addExtension(
        Extension.authorityKeyIdentifier,
        false,
        extensions.createAuthorityKeyIdentifier(issuerCertificate),
      )
      addExtension(Extension.basicConstraints, true, BasicConstraints(false))
      addExtension(Extension.keyUsage, true, KeyUsage(KeyUsage.digitalSignature))
      addExtension(Extension.extendedKeyUsage, false, ExtendedKeyUsage(extendedKeyUsage))
      if (subjectAlternativeNames.isNotEmpty())
        addExtension(
          Extension.subjectAlternativeName,
          false,
          GeneralNames(subjectAlternativeNames.toTypedArray()),
        )
      buildCertificate(issuerPrivateKey) to keyPair.private
    }
  }

  private fun generateKeyPair(): KeyPair =
    KeyPairGenerator.getInstance("Ed25519", bouncyCastle).genKeyPair()

  private fun JcaX509v3CertificateBuilder.buildCertificate(
    signingKey: PrivateKey,
  ): X509Certificate =
    JcaX509CertificateConverter()
      .setProvider(bouncyCastle)
      .getCertificate(
        build(JcaContentSignerBuilder("Ed25519").setProvider(bouncyCastle).build(signingKey)),
      )

  private fun nextSerialNumber() = BigInteger(128, random)

  private fun notBefore(validityBackdate: Duration) =
    Date.from(Instant.now().minus(validityBackdate))

  private fun notAfter() = Date.from(Instant.now().plus(Duration.ofDays(90)))

  private fun X509Certificate.toPem() = toPem(encoded, "CERTIFICATE")

  private fun PrivateKey.toPem() =
    toPem(checkNotNull(encoded) { "Failed to encode private key" }, "PRIVATE KEY")

  private fun toPem(bytes: ByteArray, type: String) = buildString {
    append("-----BEGIN ").append(type).append("-----\n")
    append(Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(bytes)).append('\n')
    append("-----END ").append(type).append("-----\n")
  }
}
