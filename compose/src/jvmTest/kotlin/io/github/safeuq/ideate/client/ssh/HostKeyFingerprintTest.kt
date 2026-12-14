package io.github.safeuq.ideate.client.ssh

import java.security.KeyPairGenerator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HostKeyFingerprintTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/18
   *
   * A host key is named as Gateway names it: its type as `ssh-rsa`, its fingerprint as the MD5 in
   * colon-separated hex (it was `SHA256:<base64>`).
   */
  @Test
  fun aHostKeyIsNamedAsGatewayDoes() {
    val key =
      KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair().public
    assertEquals("ssh-rsa", SshSession.keyType(key))
    val fingerprint = SshSession.fingerprint(key)
    assertTrue(Regex("([0-9a-f]{2}:){15}[0-9a-f]{2}").matches(fingerprint), fingerprint)
  }
}
