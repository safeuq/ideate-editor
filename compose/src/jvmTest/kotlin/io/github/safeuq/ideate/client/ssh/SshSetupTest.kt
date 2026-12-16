package io.github.safeuq.ideate.client.ssh

import com.hierynomus.sshj.userauth.agent.AgentProxy
import io.github.safeuq.ideate.client.connect.defaultLoginMethod
import io.github.safeuq.ideate.client.testing.MemorySecrets
import io.github.safeuq.ideate.client.testing.MemoryText
import java.security.KeyPairGenerator
import java.security.PublicKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SshSetupTest {

  private fun newKey(): PublicKey =
    KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair().public

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/439
   *
   * The SSH config takes the first value of each option and adds up the identity files.
   */
  @Test
  fun configTakesTheFirstValueAndAddsUpIdentityFiles() {
    val config =
      """
      |IdentityFile ~/.ssh/global
      |Host phone
      |  HostName 192.168.0.107
      |  Port 8022
      |  User u0_a404
      |  IdentityFile ~/.ssh/phone
      |Host phone *.lan
      |  Port 2222
      |  User someone
      |Match host phone
      |  Port 9999
      |Host * !phone
      |  User other
      """
        .trimMargin()
    val phone = OpenSshConfig.resolve(config, "phone")
    assertEquals(
      OpenSshHost("192.168.0.107", 8022, "u0_a404", listOf("~/.ssh/global", "~/.ssh/phone")),
      phone,
    )
    // `!phone` keeps the last block away from phone; for other hosts it applies.
    assertEquals(
      OpenSshHost(null, 2222, "someone", listOf("~/.ssh/global")),
      OpenSshConfig.resolve(config, "mac.lan"),
    )
    assertEquals("other", OpenSshConfig.resolve(config, "server").user)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/439
   *
   * Known hosts ask about an unknown key and refuse a changed one.
   */
  @Test
  fun knownHostsAskForUnknownKeysAndRefuseChangedOnes() {
    val storage = MemoryText()
    val knownHosts = KnownHosts(storage)
    val key = newKey()
    assertEquals(KnownHosts.Verdict.UNKNOWN, knownHosts.check("192.168.0.107", 8022, key))
    knownHosts.trust("192.168.0.107", 8022, key)
    assertTrue(storage.text!!.startsWith("[192.168.0.107]:8022 ecdsa-sha2-nistp256 "), storage.text)
    assertEquals(KnownHosts.Verdict.KNOWN, knownHosts.check("192.168.0.107", 8022, key))
    assertEquals(KnownHosts.Verdict.CHANGED, knownHosts.check("192.168.0.107", 8022, newKey()))
    // Another port is another host for OpenSSH.
    assertEquals(KnownHosts.Verdict.UNKNOWN, knownHosts.check("192.168.0.107", 22, key))
    knownHosts.forget("192.168.0.107", 8022)
    assertEquals(KnownHosts.Verdict.UNKNOWN, knownHosts.check("192.168.0.107", 8022, key))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/439
   *
   * Known hosts also trust the user's own known_hosts list.
   */
  @Test
  fun knownHostsAlsoTrustTheUsersOwnList() {
    val key = newKey()
    val userList = MemoryText()
    KnownHosts(userList).trust("server.lan", 22, key)
    val knownHosts = KnownHosts(MemoryText(), also = { userList.text })
    assertEquals(KnownHosts.Verdict.KNOWN, knownHosts.check("server.lan", 22, key))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/439
   *
   * Saved hosts are saved, replaced and removed together with their secrets.
   */
  @Test
  fun hostsAreSavedReplacedAndRemovedWithTheirSecrets() {
    val hosts = SshHosts(MemoryText())
    val secrets = MemorySecrets()
    val phone = SshHostEntry("1", "192.168.0.107", 8022, "u0_a404", LoginMethod.PASSWORD)
    val mac = SshHostEntry("2", "mac.lan", 22, "dev", LoginMethod.OPEN_SSH)
    hosts.save(phone)
    hosts.save(mac)
    hosts.save(phone.copy(port = 8023))
    assertEquals(
      listOf("u0_a404@192.168.0.107:8023", "dev@mac.lan"),
      hosts.entries().map { it.name },
    )
    secrets.write(SecretNames.password(phone), "secret")
    hosts.remove(phone, secrets)
    assertEquals(listOf(mac), hosts.entries())
    assertNull(secrets.read(SecretNames.password(phone)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/439
   *
   * Log-ins come from the saved secrets or from the user.
   */
  @Test
  fun loginsComeFromTheSavedSecretsOrTheUser() {
    val secrets = MemorySecrets()
    val generated = SshHostEntry("1", "phone", 8022, "u", LoginMethod.GENERATED_KEY)
    val first = SshLogins.resolve(generated, secrets, null, "Pixel 3a").logins.single()
    // The same key every time, made once.
    assertEquals(first, SshLogins.resolve(generated, secrets, null, "Pixel 3a").logins.single())
    assertTrue(secrets.read(SecretNames.IDEATE_PUBLIC_KEY)!!.endsWith(" Ideate on Pixel 3a"))

    val password = SshHostEntry("2", "phone", 8022, "u", LoginMethod.PASSWORD)
    assertFailsWith<SshLogins.MissingSecret> {
      SshLogins.resolve(password, secrets, null, "Pixel 3a")
    }
    assertEquals(
      SshLogin.Password("typed"),
      SshLogins.resolve(password, secrets, null, "Pixel 3a", typed = "typed").logins.single(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/91
   *
   * A new connection starts with OpenSSH only when Termux offers it and the user preferred it;
   * otherwise the generated key.
   */
  @Test
  fun newConnectionsStartWithOpenSshOnlyWhenOfferedAndPreferred() {
    assertEquals(
      LoginMethod.OPEN_SSH,
      defaultLoginMethod(offersOpenSsh = true, openSshIsDefault = true),
    )
    assertEquals(LoginMethod.GENERATED_KEY, defaultLoginMethod(true, openSshIsDefault = false))
    assertEquals(LoginMethod.GENERATED_KEY, defaultLoginMethod(false, openSshIsDefault = true))
  }

  private class FakeFiles(private val agentAvailable: Boolean = true) : OpenSshFiles {
    val reads = mutableListOf<String>()
    override val home = "/Users/dev"

    override fun agent(): AgentProxy? =
      if (agentAvailable) error("not connected in this test") else null

    override fun read(path: String): String? {
      reads += path
      return mapOf(
        "/Users/dev/.ssh/config" to
          "Host phone\n  HostName 192.168.0.107\n  Port 8022\n  User u0_a404\n",
        "/Users/dev/.ssh/id_ed25519" to "KEY",
      )[path]
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/439
   *
   * OpenSSH mode uses the SSH config, the agent and the identity files.
   */
  @Test
  fun openSshModeUsesTheConfigTheAgentAndTheIdentityFiles() {
    val files = FakeFiles()
    val entry = SshHostEntry("1", "phone", 22, "", LoginMethod.OPEN_SSH)
    val resolved = SshLogins.resolve(entry, MemorySecrets(), files, "Mac")
    assertEquals("192.168.0.107", resolved.host)
    assertEquals(8022, resolved.port)
    assertEquals("u0_a404", resolved.user)
    assertTrue(resolved.logins[0] is SshLogin.Agent)
    // The identity files are read only when that login is tried.
    assertEquals(listOf("/Users/dev/.ssh/config"), files.reads)
    assertEquals(
      listOf(SshLogin.PrivateKey("KEY")),
      (resolved.logins[1] as SshLogin.IdentityFiles).load(),
    )
    assertEquals(
      listOf(
        "/Users/dev/.ssh/config",
        "/Users/dev/.ssh/id_ed25519",
        "/Users/dev/.ssh/id_ecdsa",
        "/Users/dev/.ssh/id_rsa",
      ),
      files.reads,
    )
    // A port typed for the host wins over the config's.
    assertEquals(
      9022,
      SshLogins.resolve(entry.copy(port = 9022), MemorySecrets(), files, "Mac").port,
    )
  }
}
