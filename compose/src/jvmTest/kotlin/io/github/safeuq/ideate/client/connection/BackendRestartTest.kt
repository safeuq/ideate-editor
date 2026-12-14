package io.github.safeuq.ideate.client.connection

import java.security.cert.CertificateException
import javax.net.ssl.SSLHandshakeException
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackendRestartTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/94
   *
   * A backend that restarted has a new certificate. The reconnect stops at once on the trust
   * manager's fingerprint failure, as it reaches the session's lost reason (`failure.toString()`),
   * instead of retrying a link that can never work again. Other failures keep retrying.
   */
  @Test
  fun aNewServerCertificateReadsAsABackendRestart() {
    val link =
      JoinLink.parse("tcp://127.0.0.1:5990#jt=584c7a19-0df1-4798-be5c-7af786a00846&fp=ABCD")
    val serverCertificate = ClientCertificate.create(link, "android").chain.last()
    val mismatch =
      assertFailsWith<CertificateException> {
        FingerprintTrustManager("ABCD").checkServerTrusted(arrayOf(serverCertificate), "RSA")
      }
    assertTrue(isBackendRestart(SSLHandshakeException(mismatch.message).toString()))
    assertFalse(isBackendRestart("java.net.ConnectException: Connection refused"))
    assertFalse(isBackendRestart(null))
  }
}
