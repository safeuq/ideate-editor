package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.kernel.IjentConnectionResult
import io.github.safeuq.ideate.client.kernel.IjentTlsServerBootstrap
import io.github.safeuq.ideate.client.kernel.SearchKernel
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.Date
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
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
 * IJent sees it, one per connection. On connect it makes the mutual TLS certificates and deploys
 * IJent (`RdIjentDeployingStrategy.deploy`, docs/plans/ijent.md, step 2). [result] is null until
 * the deploy has answered, and stays null when it fails: the terminal then keeps its classic
 * session, and the log says why.
 */
internal class RdProtocolEelMachine(private val log: (String) -> Unit) {
  private val started = AtomicBoolean()

  /** The client's certificates; their keys never leave this object but for [deploy]'s call. */
  val tlsCertificates: MutualTlsCertificates by lazy {
    MutualTlsCertificatesFactory.generateCertificates()
  }

  @Volatile
  var result: IjentConnectionResult? = null
    private set

  /** Deploys IJent through [kernel], once per connection: a second call does nothing. */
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
    }
  }
}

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
