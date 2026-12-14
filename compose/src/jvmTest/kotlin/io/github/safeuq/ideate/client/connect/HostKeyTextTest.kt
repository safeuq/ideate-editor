package io.github.safeuq.ideate.client.connect

import java.security.KeyPairGenerator
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertTrue

class HostKeyTextTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/18
   *
   * The unknown host question names the key type as OpenSSH and Gateway do (`ssh-rsa`, not `RSA`)
   * and gives the MD5 fingerprint in colon hex (not `SHA256:…`).
   */
  @Test
  fun theQuestionNamesTheKeyAsGatewayDoes() {
    val key = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.genKeyPair().public
    val text = unknownHostKeyText("mac", 22, key)
    assertContains(text, "The authenticity of host 'mac' cannot be established. ssh-rsa key ")
    assertTrue(
      Regex("""fingerprint is ([0-9a-f]{2}:){15}[0-9a-f]{2}\.""").containsMatchIn(text),
      "MD5 colon hex: $text",
    )
  }
}
