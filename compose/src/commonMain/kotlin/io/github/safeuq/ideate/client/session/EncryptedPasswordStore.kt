package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.ssh.SecretStore
import java.security.MessageDigest
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * The backend's saved logins on Android (docs/plans/saved-passwords.md), encrypted in [secrets].
 * One for the app: two connections may save at once.
 */
class EncryptedPasswordStore(private val secrets: SecretStore) : PasswordStore {
  /** The backend's name for a store that outlasts the connection. */
  override val providerType = "KEYCHAIN"

  /**
   * As `KeyChainCredentialStore`: one login per service, except for the bare prefix. A hash,
   * because the names in the file aren't encrypted and a service's name holds the account.
   */
  private fun name(entry: PasswordEntry, account: String?): String {
    val names =
      listOfNotNull(entry.serviceName, account.takeIf { entry.serviceName == SERVICE_NAME_PREFIX })
    val hash = MessageDigest.getInstance("SHA-256").digest(names.joinToString("\n").toByteArray())
    return Base64.getEncoder().encodeToString(hash)
  }

  @Synchronized
  override fun read(entry: PasswordEntry): SavedLogin? {
    val login =
      Json.parseToJsonElement(secrets.read(name(entry, entry.userName)) ?: return null).jsonObject
    fun text(field: String) = (login[field] as? JsonPrimitive)?.contentOrNull
    val account = text("userName")
    if (entry.userName != null && entry.userName != account) return null
    return SavedLogin(account, text("password")?.toByteArray())
  }

  @Synchronized
  override fun save(entry: PasswordEntry, login: SavedLogin) {
    val account = entry.userName ?: login.userName
    val password = login.password.takeUnless { entry.isPasswordMemoryOnly }
    val saved = buildJsonObject {
      put("userName", account)
      put("password", password?.toString(Charsets.UTF_8))
    }
    secrets.write(name(entry, account), saved.toString())
  }

  @Synchronized
  override fun remove(entry: PasswordEntry) {
    val login = read(entry) ?: return
    login.password?.fill(0)
    secrets.delete(name(entry, entry.userName))
  }
}
