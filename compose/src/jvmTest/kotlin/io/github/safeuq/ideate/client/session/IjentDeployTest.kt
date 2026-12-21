package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.kernel.IjentConnectionResult
import io.github.safeuq.ideate.client.kernel.IjentTlsServerBootstrap
import java.io.ByteArrayInputStream
import java.net.InetAddress
import java.security.KeyFactory
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class IjentDeployTest {
  /**
   * The certificates JetBrains Client's `MutualTlsCertificatesFactory` makes for IJent: a server
   * with the bootstrap half and a client with the client half finish a mutual TLS handshake to
   * `localhost`, and a client without a certificate is refused.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   */
  @Test
  fun theCertificatesAuthenticateBothEnds() {
    val certificates = MutualTlsCertificatesFactory.generateCertificates()
    assertEquals("localhost", certificates.authority)
    val ca = certificate(certificates.certificateAuthorityPem)
    val server =
      context(
        certificate(certificates.serverCertificatePem),
        certificates.serverPrivateKeyPem,
        ca,
      )
    val client =
      context(
        certificate(certificates.clientCertificatePem),
        certificates.clientPrivateKeyPem,
        ca,
      )
    val loopback = InetAddress.getLoopbackAddress()
    (server.serverSocketFactory.createServerSocket(0, 1, loopback) as SSLServerSocket).use {
      listener ->
      listener.needClientAuth = true
      val executor = Executors.newSingleThreadExecutor()
      try {
        val accepted =
          executor.submit<Int> {
            (listener.accept() as SSLSocket).use { it.inputStream.read() }
          }
        (client.socketFactory.createSocket(loopback, listener.localPort) as SSLSocket).use {
          it.sslParameters = it.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
          it.outputStream.write(7)
          it.outputStream.flush()
        }
        assertEquals(7, accepted.get(10, TimeUnit.SECONDS))

        val refused =
          executor.submit<Unit> { (listener.accept() as SSLSocket).use { it.inputStream.read() } }
        val anonymous = context(null, null, ca)
        assertFailsWith<Exception> {
          (anonymous.socketFactory.createSocket(loopback, listener.localPort) as SSLSocket).use {
            it.outputStream.write(7)
            it.outputStream.flush()
            it.inputStream.read()
          }
          refused.get(10, TimeUnit.SECONDS)
        }
      } finally {
        executor.shutdownNow()
      }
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

  private fun certificate(pem: String) =
    CertificateFactory.getInstance("X.509")
      .generateCertificate(ByteArrayInputStream(pem.toByteArray())) as X509Certificate

  private fun context(
    certificate: X509Certificate?,
    keyPem: String?,
    ca: X509Certificate,
  ): SSLContext {
    val keys = KeyStore.getInstance("PKCS12").apply { load(null) }
    if (certificate != null && keyPem != null) {
      val body = keyPem.lines().filterNot { it.startsWith("-----") }.joinToString("")
      val key =
        KeyFactory.getInstance("Ed25519")
          .generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(body)))
      keys.setKeyEntry("key", key, CharArray(0), arrayOf(certificate, ca))
    }
    val trust =
      KeyStore.getInstance("PKCS12").apply {
        load(null)
        setCertificateEntry("ca", ca)
      }
    return SSLContext.getInstance("TLSv1.3").apply {
      init(
        KeyManagerFactory.getInstance("PKIX").apply { init(keys, CharArray(0)) }.keyManagers,
        TrustManagerFactory.getInstance("PKIX").apply { init(trust) }.trustManagers,
        null,
      )
    }
  }
}
