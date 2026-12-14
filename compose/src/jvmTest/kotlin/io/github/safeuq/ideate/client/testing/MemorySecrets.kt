package io.github.safeuq.ideate.client.testing

import io.github.safeuq.ideate.client.ssh.SecretStore

/** A [SecretStore] kept in memory, for tests. */
internal class MemorySecrets : SecretStore {
  val values = mutableMapOf<String, String>()

  override fun read(name: String) = values[name]

  override fun write(name: String, value: String) {
    values[name] = value
  }

  override fun delete(name: String) {
    values.remove(name)
  }
}
