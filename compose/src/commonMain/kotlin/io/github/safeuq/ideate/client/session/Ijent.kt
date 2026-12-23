package io.github.safeuq.ideate.client.session

import com.intellij.platform.ijent.impl.proto.IjentGrpcGrpc
import com.intellij.platform.ijent.impl.proto.IjentInfoResponse
import com.intellij.platform.ijent.impl.proto.Nothing as ProtoNothing
import com.intellij.platform.ijent.impl.proto.ParentProcessToWatch
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.kernel.IjentConnectionResult
import io.github.safeuq.ideate.client.kernel.IjentTlsServerBootstrap
import io.github.safeuq.ideate.client.kernel.SearchKernel
import io.github.safeuq.ideate.client.session.terminal.IjentMachine
import io.grpc.ChannelCredentials
import io.grpc.ManagedChannel
import io.grpc.ManagedChannelBuilder
import io.grpc.TlsChannelCredentials
import io.grpc.okhttp.OkHttpChannelBuilder
import java.math.BigInteger
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.Date
import java.util.UUID
import java.util.concurrent.CompletableFuture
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
 * (step 3). [outcome] ends with the machine once all of that has worked, or with null when any of
 * it fails: the terminal then keeps its classic session, and the log says why. The channel closes
 * with [lifetime].
 */
internal class RdProtocolEelMachine(
  private val lifetime: Lifetime,
  private val log: (String) -> Unit,
  certificates: () -> MutualTlsCertificates = {
    MutualTlsCertificatesFactory.generateCertificates()
  },
) {
  private val started = AtomicBoolean()

  /** The client's certificates; their keys never leave this object but for [deploy]'s call. */
  val tlsCertificates: MutualTlsCertificates by lazy(certificates)

  /**
   * The backend's machine once IJent is connected; null when the deploy or the connection failed,
   * the project has no kernel ([unavailable]), or [lifetime] ended first. A new tab waits for it
   * with no timer, as JetBrains Client's `eelDescriptor.toEelApi()` does: each step ends on its own
   * (the deploy call answers or fails, or the session closes; each handshake call has a 30 s
   * deadline; docs/plans/ijent.md, step 7).
   */
  val outcome = CompletableFuture<IjentMachine?>()

  init {
    // The kernel's scope is cancelled with the session, and then the deploy calls back neither way.
    if (!lifetime.onTerminationIfAlive { outcome.complete(null) }) outcome.complete(null)
  }

  /** IJent won't be deployed on this connection: [reason] goes to the log. */
  fun unavailable(reason: String) {
    if (outcome.isDone) return
    log("IJent: $reason, the terminal keeps its classic session")
    outcome.complete(null)
  }

  /**
   * Deploys IJent through [kernel] and connects, once per connection: a second call does nothing.
   */
  fun deploy(kernel: SearchKernel) {
    if (!started.compareAndSet(false, true)) return
    kernel
      .deployIjent(
        IjentTlsServerBootstrap(tlsCertificates.serverBootstrapPem()),
        onFailure = { failure ->
          log("IJent: deploy failed, the terminal keeps its classic session: $failure")
          outcome.complete(null)
        },
      ) { deployed ->
        log(
          "IJent: deployed on ${deployed.osFamily}/${deployed.arch}, " +
            "reachable at 127.0.0.1:${deployed.forwardedPort}",
        )
        // The handshake's calls block; the kernel's dispatcher must not wait for them.
        thread(name = "IJent connect", isDaemon = true) { connect(deployed) }
      }
      // The kernel lives with the project, which can close before the connection does.
      .invokeOnCompletion { cancelled -> if (cancelled != null) outcome.complete(null) }
  }

  internal fun connect(deployed: IjentConnectionResult) {
    val opened =
      try {
        legacyTcpChannelBuilder(deployed.forwardedPort, tlsCertificates).build()
      } catch (failure: Exception) {
        // Only the class: the exception is about our keys.
        val algorithm = certificateFromPem(tlsCertificates.clientCertificatePem).publicKey.algorithm
        log(
          "IJent: no channel with $algorithm keys (${failure::class.simpleName}), " +
            "the terminal keeps its classic session",
        )
        outcome.complete(null)
        return
      }
    if (!lifetime.onTerminationIfAlive { opened.shutdownNow() }) {
      opened.shutdownNow()
      return
    }
    try {
      val info = handshake(opened, deployed.parentPidToWatch)
      outcome.complete(
        IjentMachine(opened, deployed.osFamily, info.pid.pid, deployed.parentPidToWatch),
      )
      log(
        "IJent: connected, pid ${info.pid.pid}, ${info.architecture}, " +
          "protocol ${info.buildInfo.protocolHash.take(12)}",
      )
    } catch (failure: Exception) {
      opened.shutdownNow()
      log("IJent: connection failed, the terminal keeps its classic session: $failure")
      outcome.complete(null)
    }
  }
}

/**
 * The protocol hash of the IJent messages Ideate uses, from the same JetBrains Client build as the
 * proto jar (`GrpcIjentSessionProviderKt.checkProtocolHash`); an IJent of another build answers
 * with another hash and is refused, as JetBrains Client refuses it.
 */
const val IJENT_PROTOCOL_HASH = "be00bfab7e33f5bf0cf4014e7f83afd0668964914e86f95d292de1fa027835e7"

/**
 * JetBrains Client's handshake on a new channel (`GrpcIjentSessionProviderKt.createLegacyImpl`):
 * `IjentInfo`, the protocol hash checked, then `SetParentProcessToWatch`, so IJent ends with the
 * backend (without it, IJent kept running after the backend stopped). Each call waits at most 30 s.
 */
fun handshake(channel: ManagedChannel, parentPidToWatch: Long): IjentInfoResponse {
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
 * JetBrains Client's `legacyTcpChannelBuilder` (`GrpcIjentSessionProviderKt`): the forwarded port
 * on 127.0.0.1, mutual TLS with [tlsData]'s client half ([createClientTlsContext]), the server
 * checked against [MutualTlsCertificates.authority]. Without the client's keep-alive, so the shells
 * live as long as the wire that carries this port (docs/deviations.md D30). On grpc-okhttp, where
 * JetBrains Client uses netty (head's call, docs/plans/ijent.md).
 */
fun legacyTcpChannelBuilder(
  port: Int,
  tlsData: MutualTlsCertificates,
): ManagedChannelBuilder<*> =
  OkHttpChannelBuilder.forAddress("127.0.0.1", port, createClientTlsContext(tlsData))
    .overrideAuthority(tlsData.authority)

/**
 * JetBrains Client's `createClientTlsContext`: the CA is the only trusted root, the client
 * certificate and key are this end's identity.
 */
fun createClientTlsContext(security: MutualTlsCertificates): ChannelCredentials =
  TlsChannelCredentials.newBuilder()
    .trustManager(*trustManagers(security.certificateAuthorityPem))
    .keyManager(*keyManagers(security.clientCertificatePem, security.clientPrivateKeyPem))
    .build()

/** Trust managers that trust only the CA certificate [caPem]. */
fun trustManagers(caPem: String): Array<TrustManager> {
  val trusted = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null) }
  trusted.setCertificateEntry("ca", certificateFromPem(caPem))
  return TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    .apply { init(trusted) }
    .trustManagers
}

/**
 * Key managers for the certificate [certificatePem] and its PKCS#8 key [privateKeyPem] (Ed25519 or
 * P-256, as the certificate's key is), read with the platform's own `KeyFactory` (JDK or
 * Conscrypt), which its TLS can sign with.
 */
fun keyManagers(certificatePem: String, privateKeyPem: String): Array<KeyManager> {
  val certificate = certificateFromPem(certificatePem)
  val body = privateKeyPem.lines().filterNot { it.startsWith("-----") }.joinToString("")
  val key =
    KeyFactory.getInstance(certificate.publicKey.algorithm)
      .generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(body)))
  val keys = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null) }
  keys.setKeyEntry("key", key, CharArray(0), arrayOf(certificate))
  return KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
    .apply { init(keys, CharArray(0)) }
    .keyManagers
}

fun certificateFromPem(pem: String): X509Certificate =
  CertificateFactory.getInstance("X.509").generateCertificate(pem.byteInputStream())
    as X509Certificate

/**
 * JetBrains Client's `MutualTlsCertificates` (intellij.platform.ijent, com.intellij.platform.ijent
 * .tcp), all PEM. [authority] is the host name the server certificate is for, `localhost`. Not a
 * data class: its `toString` must not print the keys.
 */
class MutualTlsCertificates(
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
 * `localhost`, 127.0.0.1 and ::1, and a client certificate `CN=ijent-client-<uuid>`, all of
 * [keyType], valid from a day ago for 90 days. Keys and signatures come from BouncyCastle's
 * provider.
 */
object MutualTlsCertificatesFactory {
  private val bouncyCastle = BouncyCastleProvider()
  private val random = SecureRandom()

  /**
   * The certificates' key type. Ed25519 as in JetBrains Client, where the platform can read Ed25519
   * keys for its TLS; P-256 where it can't, as on Android. Deviation D18 (docs/deviations.md).
   */
  enum class KeyType(val keyAlgorithm: String, val signatureAlgorithm: String) {
    ED25519("Ed25519", "Ed25519"),
    P256("EC", "SHA256withECDSA");

    companion object {
      /** [read] reads a PKCS#8 key; Android 17 has an Ed25519 reader that refuses ours. */
      fun forPlatform(
        read: (ByteArray) -> Unit = {
          KeyFactory.getInstance("Ed25519").generatePrivate(PKCS8EncodedKeySpec(it))
        },
      ): KeyType =
        try {
          read(generateKeyPair(ED25519).private.encoded)
          ED25519
        } catch (_: GeneralSecurityException) {
          P256
        }
    }
  }

  fun generateCertificates(keyType: KeyType = KeyType.forPlatform()): MutualTlsCertificates {
    val authority = "localhost"
    val validityBackdate = Duration.ofDays(1)
    val (caCertificate, caKey) = generateCertificateAuthority(keyType, validityBackdate)
    val (serverCertificate, serverKey) =
      generateLeafCertificate(
        keyType,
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
        keyType,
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
    keyType: KeyType,
    validityBackdate: Duration,
  ): Pair<X509Certificate, PrivateKey> {
    val subjectName = X500Name("CN=ijent-ca-${UUID.randomUUID()}")
    val keyPair = generateKeyPair(keyType)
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
      buildCertificate(keyType, keyPair.private) to keyPair.private
    }
  }

  private fun generateLeafCertificate(
    keyType: KeyType,
    subjectName: X500Name,
    issuerCertificate: X509Certificate,
    issuerPrivateKey: PrivateKey,
    extendedKeyUsage: KeyPurposeId,
    validityBackdate: Duration,
    subjectAlternativeNames: List<GeneralName>,
  ): Pair<X509Certificate, PrivateKey> {
    val keyPair = generateKeyPair(keyType)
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
      buildCertificate(keyType, issuerPrivateKey) to keyPair.private
    }
  }

  private fun generateKeyPair(keyType: KeyType): KeyPair =
    KeyPairGenerator.getInstance(keyType.keyAlgorithm, bouncyCastle)
      .apply { if (keyType == KeyType.P256) initialize(ECGenParameterSpec("secp256r1"), random) }
      .genKeyPair()

  private fun JcaX509v3CertificateBuilder.buildCertificate(
    keyType: KeyType,
    signingKey: PrivateKey,
  ): X509Certificate =
    JcaX509CertificateConverter()
      .setProvider(bouncyCastle)
      .getCertificate(
        build(
          JcaContentSignerBuilder(keyType.signatureAlgorithm)
            .setProvider(bouncyCastle)
            .build(signingKey),
        ),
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
